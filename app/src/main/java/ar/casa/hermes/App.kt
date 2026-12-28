package ar.casa.hermes

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.webkit.MimeTypeMap
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.IOException
import java.util.UUID

class App : Application() {
    override fun onCreate() { super.onCreate(); Avisos.canales(this); Nucleo.iniciar(this) }
}

enum class Conexion { SIN_CUENTA, CONECTANDO, LISTA, SIN_RED }
enum class Pantalla { CHAT, BOTONES, EDITOR, AJUSTES }

data class Adjunto(val uri: Uri, val nombre: String, val mime: String) { val esImagen get() = mime.startsWith("image/") && mime != "image/svg+xml" }

/** Un mensaje que todavía no salió. `voz`: el audio, hasta que Hermes lo pasa a texto. `tarjeta`: la que la persona tenía a la vista al mandarlo; nulo si el chat no estaba cargado. */
private class Pendiente(var texto: String, val adjuntos: List<Adjunto>, var voz: File?, val tarjeta: String?)

/** El estado de toda la app y la conversación con Hermes. Todo corre en el hilo principal; la red, aparte. */
object Nucleo {
    lateinit var app: Context; private set
    private val prefs by lazy { app.getSharedPreferences("hermes", Context.MODE_PRIVATE) }
    private val cookies by lazy { Cookies(prefs) }
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var conexion by mutableStateOf(Conexion.SIN_CUENTA); private set
    var problema by mutableStateOf<String?>(null)          // por qué no conecta
    var aviso by mutableStateOf<String?>(null)             // cartelito que se va solo
    var pantalla by mutableStateOf(Pantalla.CHAT)
    var editando by mutableStateOf<Int?>(null)
    var charlas by mutableStateOf<Map<String, Charla>>(emptyMap()); private set
    var lista by mutableStateOf<List<Resumen>>(emptyList()); private set
    var actual by mutableStateOf<String?>(null); private set
    var borrador by mutableStateOf(TextFieldValue())
    var adjuntos by mutableStateOf<List<Adjunto>>(emptyList())
    var boton by mutableStateOf<Boton?>(null)
    var botones by mutableStateOf(emptyList<Boton>()); private set
    var pedirTeclado by mutableIntStateOf(0)
    var oscuro by mutableStateOf(true); private set
    var segundoPlano by mutableStateOf(false); private set
    /** Mensajes de un chat que todavía no existe en el servidor. */
    var enCreacion by mutableStateOf<List<Item>>(emptyList()); private set

    val servidor get() = prefs.getString("servidor", "").orEmpty()
    val usuario get() = prefs.getString("usuario", "").orEmpty()
    private var red: Red? = null
    private var cable: Red.Cable? = null
    private var ciclo: Job? = null
    private var despertar = CompletableDeferred<Unit>()
    private val suscriptas = mutableSetOf<String>()
    /** Chats a los que se les sumó algo en pleno turno: al terminar se releen, porque en vivo Hermes no separa bien las dos respuestas. */
    private val sumados = mutableSetOf<String>()
    private val pendientes = mutableMapOf<String, Pendiente>()
    private var refresco: Job? = null
    var visible = false; private set

    fun iniciar(c: Context) {
        app = c.applicationContext
        textos = { id, a -> app.getString(id, *a) }; botones = deFabrica()
        oscuro = prefs.getBoolean("oscuro", true)
        segundoPlano = prefs.getBoolean("segundoPlano", false)
        prefs.getString("botones", null)?.let(::leerBotones)?.let { botones = it }
        actual = prefs.getString("ultimo", null)
        app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { alcance.launch { apurar() } }
        })
        val url = servidor.toHttpUrlOrNull()
        if (url != null && prefs.contains("cookies")) { cookies.cargar(url); red = Red(url, cookies); arrancar() }
    }

    fun ponerOscuro(v: Boolean) { oscuro = v; prefs.edit().putBoolean("oscuro", v).apply() }
    fun ponerSegundoPlano(v: Boolean) { segundoPlano = v; prefs.edit().putBoolean("segundoPlano", v).apply(); Servicio.ajustar(app) }

    // ---- Entrar y salir

    fun entrar(direccion: String, usuario: String, clave: String, fin: (String?) -> Unit) {
        val d = direccion.trim().trimEnd('/').let { if ("://" in it) it else "http://$it" }
        val url = d.toHttpUrlOrNull() ?: return fin(tx(R.string.dir_invalida))
        alcance.launch {
            fin(try {
                val r = Red(url, cookies)
                cookies.borrar()
                val prov = r.get("api/auth/providers").lista("providers").firstOrNull { it.si("supports_password") } ?: throw IOException(tx(R.string.sin_clave))
                r.post("auth/password-login", buildJsonObject { put("provider", prov.txt("name")); put("username", usuario.trim()); put("password", clave) })
                if (url.toString() != servidor || usuario.trim() != this@Nucleo.usuario) {  // otro Hermes: nada del anterior sirve
                    charlas = emptyMap(); lista = emptyList(); enCreacion = emptyList(); pendientes.clear(); elegir(null)
                    botones = deFabrica(); prefs.edit().remove("botones").apply(); Avisos.borrarTodo(app)
                }
                prefs.edit().putString("servidor", url.toString()).putString("usuario", usuario.trim()).apply()
                red = r; arrancar(); null
            } catch (e: SinPermiso) { tx(R.string.no_coinciden) }
            catch (e: ErrorHermes) { if (e.codigo == 429) tx(R.string.muchos_intentos) else e.message }
            catch (e: IOException) { tx(R.string.no_llego) }
            catch (e: IllegalArgumentException) { tx(R.string.no_es_hermes) })
        }
    }

    fun salir() {
        val r = red
        alcance.launch { runCatching { r?.post("auth/logout") }; cookies.borrar() }
        parar(); charlas = emptyMap(); lista = emptyList(); elegir(null); pantalla = Pantalla.CHAT
        Avisos.borrarTodo(app); conexion = Conexion.SIN_CUENTA; problema = null
        ponerSegundoPlano(false)
    }

    private fun parar() { ciclo?.cancel(); ciclo = null; cable?.cerrar(); cable = null; suscriptas.clear() }

    // ---- Conexión

    private fun arrancar() {
        parar(); conexion = Conexion.CONECTANDO; problema = null
        ciclo = alcance.launch {
            var falla = 0
            while (isActive) {
                despertar = CompletableDeferred()
                try {
                    val c = red!!.abrir(); cable = c
                    try {
                        for (ev in c.eventos) {
                            if (ev.txt("type") == "gateway.ready") { conexion = Conexion.LISTA; problema = null; falla = 0; launch { alConectar(c) } }
                            else evento(ev)
                        }
                    } finally { c.cerrar(); cable = null; suscriptas.clear() }
                    problema = tx(R.string.se_corto)
                } catch (e: SinPermiso) {
                    conexion = Conexion.SIN_CUENTA; problema = tx(R.string.sesion_vencida); ciclo = null; return@launch
                } catch (e: IOException) { problema = e.message }
                catch (e: IllegalArgumentException) { problema = tx(R.string.no_es_hermes) }
                conexion = Conexion.SIN_RED
                val espera = listOf(1, 2, 4, 8, 15, 30)[falla.coerceAtMost(5)]; falla++
                withTimeoutOrNull(espera * 1000L) { despertar.await() }
            }
        }
    }

    private fun apurar() { despertar.complete(Unit) }
    fun reintentarConexion() { conexion = Conexion.CONECTANDO; apurar() }

    private suspend fun alConectar(c: Red.Cable) {
        try {
            actual?.let { traer(it) }
            // Chats que estaban en marcha cuando se cortó: traerlos enteros para saber si terminaron.
            charlas.values.filter { it.corriendo && it.sid != actual }.forEach { traer(it.sid) }
            refrescar()
            c.pedir("session.list") { put("scope", "live") }.lista("sessions").filter { it.si("running") }.mapNotNull { it.txt("session_id") }
                .filter { it !in suscriptas }.take(10).forEach { mirar(it) }
            traerBotones()
        } catch (e: IOException) { /* el ciclo reconecta */ }
    }

    private suspend fun refrescar() {
        try { lista = resumenes(red!!.get("api/sessions", "limit" to "100")) } catch (e: IOException) { }
    }

    suspend fun buscar(q: String): List<Resumen> {
        val local = lista.filter { it.titulo.contains(q, true) }
        val r = try { resumenes(red!!.get("api/sessions/search", "q" to q)) } catch (e: IOException) { emptyList() }
        return (local + r).distinctBy { it.sid }
    }

    /** Trae un chat entero y queda escuchándolo. */
    private suspend fun traer(sid: String) {
        val antes = charlas[sid]
        val s = try { pedir("session.resume") { put("session_id", sid) } } catch (e: ErrorHermes) {
            charlas = charlas - sid
            if (sid == actual) { elegir(null); aviso = tx(R.string.chat_perdido) }
            return
        }
        suscriptas += sid
        val c = (charlas[sid] ?: Charla(sid)).conFoto(s)
        guardar(c)
        c.tarjetas.forEach { avisar(c, it) }
        if (antes?.corriendo == true && !c.corriendo) c.items.lastOrNull { it is Suyo }?.let { avisarRespuesta(c, it as Suyo) }
    }

    /** Escucha un chat sin traer sus mensajes: alcanza para enterarse de aprobaciones y respuestas. */
    private suspend fun mirar(sid: String) {
        suscriptas += sid
        try {
            val c = (charlas[sid] ?: Charla(sid)).conFoto(pedir("session.resume") { put("session_id", sid); put("omit_messages", true) })
            guardar(c); c.tarjetas.forEach { avisar(c, it) }
        } catch (e: IOException) { suscriptas -= sid }
    }

    private suspend fun pedir(m: String, espera: Long = 30_000, f: JsonObjectBuilder.() -> Unit) = (cable ?: throw IOException(tx(R.string.sin_conexion))).pedir(m, espera, f)
    private fun guardar(c: Charla) { charlas = charlas + (c.sid to c) }
    private inline fun cambiar(sid: String, f: (Charla) -> Charla) { charlas[sid]?.let { guardar(f(it)) } }

    private fun evento(ev: JsonObject) {
        val tipo = ev.txt("type")
        if (tipo == "sessions.changed") {
            refresco?.cancel()
            refresco = alcance.launch { delay(400); refrescar() }
            val ids = ev.obj("payload")?.lista("changes").orEmpty().flatMap { it.textos("session_ids") }.filter { it !in suscriptas }
            if (ids.isNotEmpty()) alcance.launch { ids.take(5).forEach { mirar(it) } }
            return
        }
        val sid = ev.txt("session_id")?.ifEmpty { null } ?: return
        val antes = charlas[sid] ?: return
        val c = antes.aplicar(ev, System.currentTimeMillis())
        if (c === antes) return
        guardar(c)
        when (tipo) {
            "approval.request", "clarify.request" -> c.tarjetas.lastOrNull()?.let { avisar(c, it) }
            "approval.settled", "clarify.settled" -> Avisos.borrar(app, ev.obj("payload")?.txt("prompt_id"))
            "message.complete" -> {
                if (sumados.remove(sid)) alcance.launch { try { traer(sid) } catch (e: IOException) { } }
                antes.tarjetas.forEach { Avisos.borrar(app, it.id) }
                if (ev.obj("payload")?.txt("status") != "interrupted") (c.items.lastOrNull { it is Suyo } as? Suyo)?.let { avisarRespuesta(c, it) }
            }
        }
    }

    private fun mirando(sid: String) = visible && actual == sid && pantalla == Pantalla.CHAT
    private fun titulo(c: Charla) = c.titulo.ifBlank { lista.find { it.sid == c.sid }?.titulo ?: "Hermes" }
    private fun avisar(c: Charla, t: Tarjeta) { if (!mirando(c.sid)) Avisos.tarjeta(app, c.sid, titulo(c), t) }
    private fun avisarRespuesta(c: Charla, s: Suyo) { if (!mirando(c.sid)) Avisos.respuesta(app, c.sid, titulo(c), s.texto) }

    fun alMostrar(v: Boolean) {
        // Se va sin contestar: queda un aviso mudo para retomarlo.
        if (!v) charlas[actual]?.let { c -> c.tarjetas.forEach { Avisos.tarjeta(app, c.sid, titulo(c), it) } }
        visible = v
        if (v) { if (conexion == Conexion.SIN_RED) reintentarConexion(); actual?.let { alVer(it) } }
    }
    private fun alVer(sid: String) { Avisos.borrar(app, sid); charlas[sid]?.tarjetas?.forEach { Avisos.borrar(app, it.id) } }

    // ---- Moverse entre chats

    private fun elegir(sid: String?) { actual = sid; prefs.edit().putString("ultimo", sid).apply() }

    fun nuevo(teclado: Boolean = true) { pantalla = Pantalla.CHAT; elegir(null); enCreacion = emptyList(); if (teclado) pedirTeclado++ }

    fun abrir(sid: String) {
        pantalla = Pantalla.CHAT; elegir(sid); alVer(sid)
        val c = charlas[sid]
        if (c?.cargada != true || sid !in suscriptas) alcance.launch { try { traer(sid) } catch (e: IOException) { if (cable != null) aviso = e.message } }
    }

    fun archivar(sid: String) = alcance.launch {
        try {
            val s = pedir("session.resume") { put("session_id", sid); put("omit_messages", true) }
            pedir("session.mutate") {
                put("session_id", sid); put("request_id", UUID.randomUUID().toString()); put("expected_revision", s["revision"]!!)
                put("expected_generation", s["execution_generation"]!!); put("operation", "archive"); putJsonObject("payload") { put("archived", true) }
            }
            if (actual == sid) nuevo(false)
            refrescar(); aviso = tx(R.string.archivado)
        } catch (e: IOException) { aviso = tx(R.string.no_archive, e.message) }
    }

    // ---- Escribirle

    fun tocarBoton(b: Boton) {
        if (b.directo) mandar(b.pedido, emptyList()) else { boton = b; pedirTeclado++ }
    }

    fun puedeEnviar() = borrador.text.isNotBlank() || adjuntos.isNotEmpty()

    fun enviar() {
        if (!puedeEnviar()) return
        val t = listOfNotNull(boton?.pedido, borrador.text.trim().ifEmpty { null }).joinToString("\n")
        mandar(t, adjuntos); borrador = TextFieldValue(); adjuntos = emptyList(); boton = null
    }

    fun enviarVoz(f: File) { mandar(boton?.pedido.orEmpty(), emptyList(), voz = f); boton = null }

    /** La voz es otra forma de escribir: Hermes la pasa a texto y a partir de ahí es un mensaje como cualquiera. */
    private suspend fun transcribir(f: File): String {
        val datos = withContext(Dispatchers.IO) { Base64.encodeToString(f.readBytes(), Base64.NO_WRAP) }
        val r = (red ?: throw IOException(tx(R.string.sin_conexion))).post("api/audio/transcribe", buildJsonObject { put("data_url", "data:audio/mp4;base64,$datos"); put("mime_type", "audio/mp4") })
        return r.txt("transcript").orEmpty().trim()
    }

    suspend fun aTexto(f: File) {
        try {
            val t = transcribir(f)
            if (t.isEmpty()) aviso = tx(R.string.no_entendi)
            else { val x = listOf(borrador.text.trimEnd(), t).filter { it.isNotEmpty() }.joinToString(" "); borrador = TextFieldValue(x, TextRange(x.length)); pedirTeclado++ }
        } catch (e: IOException) { aviso = tx(R.string.no_texto, e.message) }
        finally { f.delete() }
    }

    private fun mandar(texto: String, adj: List<Adjunto>, voz: File? = null, sid: String? = actual) {
        val id = UUID.randomUUID().toString()
        pendientes[id] = Pendiente(texto, adj, voz, charlas[sid]?.let { it.tarjetas.lastOrNull()?.id.orEmpty() })
        val m = Mio(id, texto, adj.map { if (it.esImagen) it.uri.toString() else it.nombre } + listOfNotNull(voz?.name), Envio.SALIENDO)
        val destino = sid?.takeIf { it in charlas } ?: sid?.also { guardar(Charla(it)) }
        if (destino == null) enCreacion = enCreacion + m else cambiar(destino) { it.copy(items = it.items + m) }
        alcance.launch { despachar(id, destino) }
    }

    fun reintentar(m: Mio) {
        if (m.id !in pendientes) return
        marcar(actual, m.id, Envio.SALIENDO)
        alcance.launch { despachar(m.id, actual) }
    }

    private fun marcar(sid: String?, id: String, e: Envio) {
        val f = { l: List<Item> -> l.map { if (it is Mio && it.id == id && it.envio != Envio.LISTO) it.copy(envio = e) else it } }
        if (sid == null) enCreacion = f(enCreacion) else cambiar(sid) { it.copy(items = f(it.items)) }
    }

    /** El mensaje de voz pasa a mostrar lo que se entendió. */
    private fun mostrarTexto(sid: String, id: String, texto: String) =
        cambiar(sid) { c -> c.copy(items = c.items.map { if (it is Mio && it.id == id) it.copy(texto = texto, adjuntos = emptyList()) else it }) }

    private suspend fun despachar(id: String, destino: String?) {
        val p = pendientes[id] ?: return
        var sid = destino
        try {
            // Recién abierta, la app todavía puede estar conectando: esperar un poco antes de decir que no salió.
            withTimeoutOrNull(12_000) { while (conexion != Conexion.LISTA || cable == null) delay(100) }
            if (sid == null) {
                val s = pedir("session.create") { put("request_id", id); put("source", "gui"); putJsonObject("client") { put("name", "hermes-android"); put("kind", "mobile") } }
                val nuevo = s.txt("session_id") ?: throw IOException(tx(R.string.no_creo))
                sid = nuevo; suscriptas += nuevo
                guardar(Charla(nuevo, cargada = true).conFoto(s).let { c -> c.copy(items = c.items + enCreacion.filter { i -> c.items.none { it.id == i.id } }) })
                val seguiaAca = actual == null && enCreacion.any { it.id == id }
                enCreacion = emptyList()
                if (seguiaAca) elegir(nuevo)
            } else if (sid !in suscriptas) traer(sid)

            // Con el chat ya creado: si esto tarda o falla, el mensaje queda ahí para reintentar.
            p.voz?.let { f ->
                val t = transcribir(f).ifEmpty { throw IOException(tx(R.string.no_entendi)) }
                p.texto = listOf(p.texto, t).filter { it.isNotEmpty() }.joinToString("\n"); p.voz = null; f.delete()
                mostrarTexto(sid, id, p.texto)
            }

            val lineas = mutableListOf<String>()
            for (a in p.adjuntos) {
                val (datos, mime, nombre) = Archivos.leer(app, a)
                // Las fotos también van como archivo: por `image.attach_bytes` quedan donde Hermes, con la terminal por SSH, no las puede abrir.
                val r = pedir("file.attach", 120_000) { put("session_id", sid); put("name", nombre); put("data_url", "data:$mime;base64,$datos") }
                lineas += r.txt("ref_text").orEmpty()
            }
            var texto = (listOf(p.texto) + lineas).filter { it.isNotEmpty() }.joinToString("\n")

            val c = charlas[sid]!!
            // Si Hermes espera una aprobación o una respuesta, lo mandado es la respuesta a eso. No, si la tarjeta apareció después, mientras se pasaba la voz a texto.
            val abierta = c.tarjetas.lastOrNull()?.takeIf { p.tarjeta == null || it.id == p.tarjeta }
            if (abierta != null && abierta.esPregunta) {
                contestar(sid, abierta, texto, id = null, visible = p.texto.ifEmpty { p.adjuntos.joinToString { it.nombre } }); marcar(sid, id, Envio.LISTO); pendientes -= id; return
            }
            if (abierta != null && !abierta.esPregunta) { contestar(sid, abierta, "deny", id = null); texto += "\n\n" + AVISO_CAMBIO }
            if (c.corriendo && steer(sid, texto)) { marcar(sid, id, Envio.LISTO); pendientes -= id; return }
            pedir("prompt.submit") {
                put("session_id", sid); put("text", texto); put("submission_id", id)
            }
            marcar(sid, id, Envio.LISTO); pendientes -= id
            cambiar(sid) { it.copy(corriendo = true) }
        } catch (e: IOException) {
            marcar(sid, id, Envio.FALLO); if (conexion == Conexion.LISTA) aviso = e.message
        } catch (e: SecurityException) { marcar(sid, id, Envio.FALLO); aviso = tx(R.string.sin_permiso_archivo) }
    }

    /** Suma un mensaje a lo que Hermes está haciendo ahora. Falso: no llegó a nadie, hay que mandarlo como mensaje nuevo. */
    private suspend fun steer(sid: String, texto: String): Boolean = try {
        val r = pedir("session.steer") {
            put("session_id", sid); put("execution_generation", charlas[sid]!!.generacion); put("text", texto)
        }
        // «rejected» sin `delivered: false` pudo haber llegado igual: no se repite.
        val llego = !(r.txt("status") == "rejected" && r["delivered"] == JsonPrimitive(false))
        if (llego) sumados += sid
        llego
    } catch (e: ErrorHermes) { false }

    fun frenar() {
        val c = charlas[actual ?: return] ?: return
        alcance.launch {
            try { pedir("session.interrupt") { put("session_id", c.sid); put("execution_generation", c.generacion) } }
            catch (e: IOException) { aviso = tx(R.string.no_frene, e.message) }
        }
    }

    // ---- Aprobar y contestar

    fun decidir(sid: String, t: Tarjeta, eleccion: String) = alcance.launch {
        try { contestar(sid, t, eleccion, t.id) } catch (e: IOException) { aviso = tx(R.string.no_llego_por, e.message) }
    }

    private suspend fun contestar(sid: String, t: Tarjeta, eleccion: String, id: String?, visible: String = eleccion) {
        pedir(if (t.esPregunta) "clarify.respond" else "approval.respond") {
            put("session_id", sid); put("execution_generation", t.generacion); put("prompt_id", t.id)
            put(if (t.esPregunta) "answer" else "choice", eleccion)
        }
        cambiar(sid) { it.resuelta(t.id, visible, System.currentTimeMillis()) }
        Avisos.borrar(app, t.id)
    }

    /** Rechazar o responder desde un aviso, con la app cerrada o no. Espera la conexión lo que haga falta, dentro de lo que Android permite. */
    suspend fun desdeAviso(sid: String, tarjeta: String?, generacion: Int, texto: String?): Boolean {
        withTimeoutOrNull(8_000) { while (conexion != Conexion.LISTA || cable == null) delay(100) } ?: return false
        return try {
            if (tarjeta != null) contestar(sid, Tarjeta(tarjeta, false, "", null, emptyList(), 0, generacion), "deny", tarjeta)
            else { mandar(texto!!, emptyList(), sid = sid); Avisos.borrar(app, sid) }
            true
        } catch (e: IOException) { false }
    }

    // ---- Botones: viven en Hermes (app/botones.json), así él también los puede cambiar.

    private suspend fun traerBotones() {
        try {
            val r = red!!.get("api/files/read", "path" to "app/botones.json")
            val l = leerBotones(String(Base64.decode(r.txt("data_url")!!.substringAfter(','), Base64.DEFAULT))) ?: return
            botones = l; prefs.edit().putString("botones", escribirBotones(l)).apply()
        } catch (e: ErrorHermes) { if (e.codigo == 404) guardarBotones(botones, false) }
    }

    fun guardarBotones(l: List<Boton>, avisar: Boolean = true) {
        botones = l
        val j = escribirBotones(l); prefs.edit().putString("botones", j).apply()
        alcance.launch {
            try {
                red!!.post("api/files/upload", buildJsonObject {
                    put("path", "app/botones.json"); put("overwrite", true); put("data_url", "data:application/json;base64," + Base64.encodeToString(j.toByteArray(), Base64.NO_WRAP))
                })
            } catch (e: IOException) { if (avisar) aviso = tx(R.string.quedo_local) }
        }
    }

    // ---- Archivos que manda Hermes

    suspend fun imagen(ruta: String): ByteArray? = try {
        Base64.decode(red!!.get("api/media", "path" to ruta).txt("data_url")!!.substringAfter(','), Base64.DEFAULT)
    } catch (e: IOException) { null }

    suspend fun bajar(ruta: String): File {
        val f = File(app.cacheDir, "fotos").apply { mkdirs() }.resolve(ruta.substringAfterLast('/'))
        red!!.bajar("api/files/download", "path" to ruta, a = f); return f
    }

    /** Lo compartido desde otra app entra a un chat nuevo. */
    fun compartido(texto: String?, uris: List<Uri>) {
        nuevo()
        borrador = if (texto.isNullOrBlank()) TextFieldValue() else TextFieldValue("\n" + texto, TextRange(0))
        adjuntos = uris.map { Archivos.describir(app, it) }
    }
}

object Archivos {
    const val TOPE = 25L * 1024 * 1024

    fun describir(c: Context, u: Uri): Adjunto {
        val mime = c.contentResolver.getType(u) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(u.lastPathSegment.orEmpty().substringAfterLast('.')) ?: "application/octet-stream"
        val n = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        return Adjunto(u, n ?: u.lastPathSegment ?: "archivo", mime)
    }

    /** Datos en base64, tipo y nombre. Las fotos grandes se achican: el modelo no aprovecha más y suben mucho más rápido. */
    suspend fun leer(c: Context, a: Adjunto): Triple<String, String, String> = withContext(Dispatchers.IO) {
        val datos = (runCatching { c.contentResolver.openInputStream(a.uri) }.getOrNull() ?: throw IOException(tx(R.string.no_lei, a.nombre))).use { it.readNBytes((TOPE + 1).toInt()) }
        if (datos.size > TOPE) throw IOException(tx(R.string.muy_grande, a.nombre))
        if (a.esImagen && a.mime != "image/gif" && datos.size > 700_000) {
            val bmp = Fotos.decodificar(datos, 2048) ?: throw IOException(tx(R.string.foto_ilegible))
            val o = java.io.ByteArrayOutputStream(); bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, o)
            Triple(Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP), "image/jpeg", a.nombre.substringBeforeLast('.') + ".jpg")
        } else Triple(Base64.encodeToString(datos, Base64.NO_WRAP), a.mime, a.nombre)
    }
}

object Fotos {
    /** ImageDecoder respeta la rotación de la cámara. */
    fun decodificar(b: ByteArray, lado: Int): android.graphics.Bitmap? = runCatching {
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(b))) { d, i, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val m = maxOf(i.size.width, i.size.height)
            if (m > lado) d.setTargetSize((i.size.width * lado / m).coerceAtLeast(1), (i.size.height * lado / m).coerceAtLeast(1))
        }
    }.getOrNull()
}
