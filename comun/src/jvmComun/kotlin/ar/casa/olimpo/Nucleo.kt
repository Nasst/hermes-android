package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

enum class EstadoConexion { SIN_CONFIG, CONECTANDO, EN_VIVO, RECONECTANDO, ERROR_TOKEN }

private class SenalRefresco : Exception()

/** Estado global de la app y conexión SSE con Olimpo. Todo se actualiza en el hilo principal. */
object Nucleo {
    private lateinit var plataforma: Plataforma
    val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var servidor by androidx.compose.runtime.mutableStateOf("")
        private set
    var tieneToken by androidx.compose.runtime.mutableStateOf(false)
        private set
    var segundoPlano by androidx.compose.runtime.mutableStateOf(true)
        private set
    var conexion by androidx.compose.runtime.mutableStateOf(EstadoConexion.SIN_CONFIG)
        private set
    var problema by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set
    var datos by androidx.compose.runtime.mutableStateOf(EstadoDatos())
        private set
    var ultimaActualizacion by androidx.compose.runtime.mutableStateOf<Long?>(null)
        private set
    var aviso by androidx.compose.runtime.mutableStateOf<String?>(null)
    var visible by androidx.compose.runtime.mutableStateOf(false)
    var chat by androidx.compose.runtime.mutableStateOf<ChatDatos?>(null)
        private set
    /** El servidor contestó y no hay ninguna sesión de asistente. */
    var sinAsistente by androidx.compose.runtime.mutableStateOf(false)
        private set

    /** La charla elegida; el chat puede tardar un momento más en llegar. */
    var charla by androidx.compose.runtime.mutableStateOf<String?>(null)
        private set
    /** Charlas con una respuesta que llegó mientras se miraba otra cosa. */
    var sinLeer by androidx.compose.runtime.mutableStateOf<Set<String>>(emptySet())
        private set
    /** La del último aviso. En Android, la del aviso que se tocó. */
    var charlaAvisada: String? = null
    /** El dictado en curso, o el que terminó y el chat todavía no recogió. */
    var dictado by androidx.compose.runtime.mutableStateOf<Dictado?>(null)
        private set

    private var iniciado = false
    private var red: RedOlimpo? = null
    private var trabajo: Job? = null
    private var refresco: Job? = null
    private var cargaChat: Job? = null
    private var chatCambio = false
    private var envioMarcas: Job? = null
    /** Marcas que faltan mandar: sin señal esperan acá, también si se cierra la app. */
    var marcasPendientes by androidx.compose.runtime.mutableStateOf(emptyList<MarcaPendiente>())
        private set
    private val notificadas = mutableSetOf<String>()

    val version: String get() = plataforma.version
    val actualizador: Actualizador? get() = plataforma.actualizador

    val configurado: Boolean get() = servidor.isNotBlank() && tieneToken

    fun iniciar(p: Plataforma) {
        if (iniciado) return
        iniciado = true
        plataforma = p
        servidor = p.leer("servidor").orEmpty()
        segundoPlano = p.leer("segundo_plano") != "false"
        charla = p.leer("charla")
        marcasPendientes = marcasDeTexto(p.leer("marcas_pendientes"))
        intento = intentoDeTexto(p.leer("intento"))
        notificadas.clear()
        notificadas.addAll(p.leer("notificadas").orEmpty().split("\n").filter { it.isNotEmpty() })
        tieneToken = leerToken() != null
        if (configurado) {
            iniciarConexion()
            if (segundoPlano) plataforma.ajustarSegundoPlano()
        } else {
            conexion = EstadoConexion.SIN_CONFIG
        }
    }

    private fun leerToken(): String? = runCatching { plataforma.leerToken() }.getOrNull()

    fun mensajeError(e: Throwable?): String = when (e) {
        is SinPermiso -> tx(Res.string.token_rechazado)
        is NoSeLee -> tx(Res.string.archivo_no_se_lee)
        is MuyGrande -> tx(Res.string.archivo_muy_grande, textoTamano(e.maximo))
        is ErrorApi -> if (e.codigo == 401) tx(Res.string.token_rechazado) else (e.message ?: tx(Res.string.error_http, e.codigo))
        is IOException -> tx(Res.string.error_red)
        else -> e?.message ?: tx(Res.string.error_red)
    }

    // ---- configuración

    fun configurar(direccion: String, tokenNuevo: String, avisosSegundoPlano: Boolean, fin: (String?) -> Unit) {
        val texto = direccion.trim().trimEnd('/')
        val normalizada = if ("://" in texto) texto else "http://$texto"
        val url = normalizada.toHttpUrlOrNull()
        if (url == null) {
            fin(tx(Res.string.url_invalida))
            return
        }
        val token = tokenNuevo.trim().ifEmpty { leerToken().orEmpty() }
        if (token.isBlank()) {
            fin(tx(Res.string.token_invalido))
            return
        }
        alcance.launch {
            fin(try {
                val prueba = RedOlimpo(url, token)
                prueba.salud()
                val tokenAnterior = leerToken()
                val cambioConexion = servidor != url.toString() || (tokenNuevo.isNotBlank() && tokenNuevo.trim() != tokenAnterior)
                if (cambioConexion) limpiarEstadoLocal()
                if (tokenNuevo.isNotBlank()) plataforma.guardarToken(tokenNuevo.trim())
                plataforma.guardar("servidor" to url.toString(), "segundo_plano" to avisosSegundoPlano.toString())
                servidor = url.toString()
                tieneToken = true
                segundoPlano = avisosSegundoPlano
                problema = null
                iniciarConexion()
                plataforma.ajustarSegundoPlano()
                null
            } catch (e: Throwable) {
                mensajeError(e)
            })
        }
    }

    fun ponerSegundoPlano(v: Boolean) {
        segundoPlano = v
        plataforma.guardar("segundo_plano" to v.toString())
        plataforma.ajustarSegundoPlano()
        if (v && configurado) asegurarConexionActiva()
    }

    private fun limpiarEstadoLocal() {
        soltarAdjuntos()
        detenerConexion()
        datos = EstadoDatos()
        ultimaActualizacion = null
        chat = null
        charla = null
        charlaAvisada = null
        sinLeer = emptySet()
        sinAsistente = false
        marcasPendientes = emptyList()
        notificadas.clear()
        plataforma.guardar("notificadas" to null, "chat_visto" to null, "charla" to null, "secretos_visto" to null, "teseo_visto" to null, "despertar_visto" to null, "marcas_pendientes" to null)
        plataforma.borrarAvisos()
    }

    fun cerrarSesion() {
        soltarAdjuntos()
        detenerConexion()
        plataforma.borrarToken()
        plataforma.guardar("servidor" to null, "notificadas" to null, "chat_visto" to null, "charla" to null, "secretos_visto" to null, "teseo_visto" to null, "despertar_visto" to null, "marcas_pendientes" to null)
        servidor = ""
        tieneToken = false
        datos = EstadoDatos()
        ultimaActualizacion = null
        chat = null
        charla = null
        charlaAvisada = null
        sinLeer = emptySet()
        sinAsistente = false
        marcasPendientes = emptyList()
        notificadas.clear()
        conexion = EstadoConexion.SIN_CONFIG
        problema = null
        plataforma.borrarAvisos()
        plataforma.ajustarSegundoPlano()
    }

    // ---- conexión SSE

    fun iniciarConexion() {
        if (!configurado) return
        detenerConexion()
        val url = servidor.toHttpUrlOrNull() ?: return
        val token = leerToken() ?: return
        red = RedOlimpo(url, token)
        conexion = EstadoConexion.CONECTANDO
        problema = null
        trabajo = alcance.launch { bucleConexion() }
    }

    fun asegurarConexionActiva() {
        if (configurado && trabajo?.isActive != true) iniciarConexion()
    }

    fun detenerConexion() {
        soltarDictado()
        refresco?.cancel()
        refresco = null
        cargaChat?.cancel()
        cargaChat = null
        envioMarcas?.cancel()
        envioMarcas = null
        trabajo?.cancel()
        trabajo = null
        red?.cancelarEventos()
        red = null
    }

    private suspend fun bucleConexion() {
        var espera = 900L
        while (currentCoroutineContext().isActive) {
            val r = red ?: return
            try {
                if (conexion == EstadoConexion.CONECTANDO || datos.ultimoSeq == 0L || datos.necesitaRefresco) {
                    val snap = r.estado()
                    aplicarSnapshot(estadoDesdeSnapshot(snap))
                }
                val alAbrir = suspend {
                    withContext(Dispatchers.Main.immediate) {
                        conexion = EstadoConexion.EN_VIVO
                        problema = null
                        espera = 900L
                        mandarMarcas()
                    }
                }
                r.leerEventos(datos.ultimoSeq, alAbrir) { ev ->
                    if (ev.evento == "resync") throw SenalRefresco()
                    withContext(Dispatchers.Main.immediate) { procesarEvento(ev) }
                }
                conexion = EstadoConexion.RECONECTANDO
                delay(700)
            } catch (e: SenalRefresco) {
                try {
                    val snap = r.estado()
                    aplicarSnapshot(estadoDesdeSnapshot(snap))
                    conexion = EstadoConexion.EN_VIVO
                } catch (e2: CancellationException) {
                    throw e2
                } catch (e2: Throwable) {
                    conexion = EstadoConexion.RECONECTANDO
                    problema = mensajeError(e2)
                    espera = esperar(espera)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SinPermiso) {
                conexion = EstadoConexion.ERROR_TOKEN
                problema = tx(Res.string.token_rechazado)
                return
            } catch (e: Throwable) {
                conexion = EstadoConexion.RECONECTANDO
                problema = mensajeError(e)
                espera = esperar(espera)
            }
        }
    }

    /** Cada vez más, así sin señal no gasta batería; al mirar la app no se espera. Devuelve cuánto esperar la próxima. */
    private suspend fun esperar(ms: Long): Long {
        val laAbrieron = withTimeoutOrNull(ms) { snapshotFlow { visible }.dropWhile { it }.first { it } } != null
        return if (laAbrieron) 900L else (ms * 2).coerceAtMost(15_000)
    }

    private fun procesarEvento(ev: EventoSse) {
        val nuevo = aplicarEvento(datos, ev)
        datos = nuevo
        val payload = ev.data
        val sesion = payload?.txt("sesion_id")
        if (ev.evento.startsWith("sesion.") && sesion != null) {
            if (sesion == charla) refrescarChat()
            else if (sesion !in datos.teseo.tareas && ev.evento == "sesion.entry" && payload.txt("rol") == "asistente") alcance.launch { mirarOtraCharla(sesion, payload.seq()) }
        }
        if (ev.evento.startsWith("tarjeta.") && payload?.txt("id") != null) {
            val id = payload.txt("id")!!
            if (payload.txt("estado") == "pendiente") notificarSiNueva(payload) else cancelarNotificada(id)
        }
        if (ev.evento == "resync" || nuevo.necesitaRefresco) programarRefresco()
    }

    private fun aplicarSnapshot(nuevo: EstadoDatos) {
        datos = nuevo.copy(necesitaRefresco = false)
        sinAsistente = nuevo.charlas.none { it.teseo == null }
        val actual = charlaAMostrar(nuevo.charlas, charla)
        if (actual != null && actual != charla) elegirCharla(actual)
        if (compartiendo) irAAtenea()
        avisarSecretoAjeno(nuevo)
        avisarTeseos(nuevo)
        nuevo.despertadores?.let(::avisarDespertadores)
        refrescarChat()
        ultimaActualizacion = System.currentTimeMillis()
        val pendientes = nuevo.pendientes.filter { it.txt("id") != null }
        val idsPendientes = pendientes.mapNotNull { it.txt("id") }.toSet()
        for (card in pendientes) notificarSiNueva(card)
        val sobran = notificadas.filter { it !in idsPendientes }
        for (id in sobran) {
            notificadas.remove(id)
            plataforma.cancelarTarjeta(id)
        }
        guardarNotificadas()
    }

    private fun avisarSecretoAjeno(nuevo: EstadoDatos) {
        val visto = plataforma.leer("secretos_visto")?.toLongOrNull()
        cambioAjenoSinVer(nuevo, visto)?.let {
            val quien = it.por ?: tx(Res.string.secreto_por_terminal)
            plataforma.avisarSecreto(tx(if (it.borrado) Res.string.notif_secreto_borrado else Res.string.notif_secreto_guardado, it.nombre, quien))
        }
        val ultimo = nuevo.secretos.cambio?.seq ?: 0L
        if (ultimo != visto) plataforma.guardar("secretos_visto" to ultimo.toString())
    }

    private fun avisarDespertadores(nuevo: EstadoDespertadores) {
        val visto = plataforma.leer("despertar_visto")?.toLongOrNull()
        for (a in nuevo.sinVer(visto)) {
            if (a.charla != charla) sinLeer = sinLeer + a.charla
            if (!visible) avisar(a.charla, if (a.fallo) tx(Res.string.notif_despertador_fallo) else a.texto, a.nombre)
        }
        if (nuevo.ultimo != visto) plataforma.guardar("despertar_visto" to nuevo.ultimo.toString())
    }

    private fun avisar(deCharla: String, texto: String, titulo: String = tx(Res.string.notif_respuesta)) {
        charlaAvisada = deCharla
        plataforma.avisarRespuesta(deCharla, texto, titulo)
    }

    private fun avisarTeseos(nuevo: EstadoDatos) {
        val visto = plataforma.leer("teseo_visto")
        for (t in terminadasSinVer(nuevo.teseo, visto)) {
            if (t.sesion != charla && nuevo.charlas.any { it.id == t.sesion && !it.archivada }) sinLeer = sinLeer + t.sesion
            if (!visible) {
                avisar(t.sesion, nuevo.charlas.firstOrNull { it.id == t.sesion }?.titulo.orEmpty(), tx(if (t.estado == "termino") Res.string.notif_teseo else Res.string.notif_teseo_no_pudo))
            }
        }
        val ultima = maxOf(ultimaTerminada(nuevo.teseo), visto.orEmpty())
        if (ultima != visto) plataforma.guardar("teseo_visto" to ultima)
    }

    private fun notificarSiNueva(card: JsonObject) {
        val id = card.txt("id") ?: return
        if (debeNotificar(card, notificadas)) {
            notificadas.add(id)
            guardarNotificadas()
            plataforma.avisarTarjeta(card)
        }
    }

    private fun cancelarNotificada(id: String) {
        val estaba = notificadas.remove(id)
        if (estaba) guardarNotificadas()
        plataforma.cancelarTarjeta(id)
    }

    private fun guardarNotificadas() {
        plataforma.guardar("notificadas" to notificadas.joinToString("\n"))
    }

    private fun programarRefresco(retraso: Long = 250) {
        if (!configurado) return
        refresco?.cancel()
        refresco = alcance.launch {
            delay(retraso)
            refrescarAhora()
        }
    }

    fun refrescar() {
        if (!configurado) return
        refresco?.cancel()
        refresco = alcance.launch { refrescarAhora() }
    }

    private suspend fun refrescarAhora() {
        val r = red ?: return
        var intentos = 0
        while (intentos < 4 && currentCoroutineContext().isActive) {
            intentos++
            val snap = try {
                r.estado()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SinPermiso) {
                conexion = EstadoConexion.ERROR_TOKEN
                problema = tx(Res.string.token_rechazado)
                return
            } catch (e: Throwable) {
                problema = mensajeError(e)
                return
            }
            val est = estadoDesdeSnapshot(snap)
            if (est.ultimoSeq >= datos.ultimoSeq) {
                aplicarSnapshot(est)
                return
            }
            delay(120)
        }
        datos = datos.copy(necesitaRefresco = false)
    }

    // ---- dictado

    fun dictar() {
        val r = red ?: return
        if (dictado == null) dictado = Dictado(r, alcance, plataforma::abrirMicrofono)
    }

    /** Ya no hace falta: se usó el texto o se descartó. */
    fun soltarDictado() {
        dictado?.descartar()
        dictado = null
    }

    // ---- chat

    fun elegirCharla(id: String) {
        if (id != charla) {
            charla = id
            chat = null
            paraTeseo = false
            plataforma.guardar("charla" to id)
        }
        sinLeer = sinLeer - id
        plataforma.cancelarRespuesta(id)
        refrescarChat()
    }

    /** Al tocar el aviso de una respuesta: la charla de donde vino, si no era la que estaba abierta. */
    fun abrirCharlaAvisada() {
        charlaAvisada?.let(::elegirCharla)
        charlaAvisada = null
    }

    private var compartiendo = false

    /** Llegó algo de otra app: va a una charla con Atenea, aunque lo último abierto o avisado sea una tarea de Teseo. */
    fun irAAtenea() {
        charlaAvisada = null
        compartiendo = datos.charlas.isEmpty() // recién abierta: cuando se sepa qué charlas hay
        if (datos.charlas.any { it.id == charla && it.teseo != null }) charlaAMostrar(datos.charlas.filter { it.teseo == null }, null)?.let(::elegirCharla)
        paraTeseo = false
    }

    suspend fun nuevaCharla() {
        val id = (red ?: throw RedCaida("sin conexión")).nuevaCharla().txt("id") ?: return
        refrescarAhora() // para que ya esté en la lista
        elegirCharla(id)
        paraTeseo = false // puede ser la misma, sin usar
    }

    // ---- Teseo

    /** En una charla nueva: lo que se escriba es una tarea para Teseo y no un mensaje para Atenea. */
    var paraTeseo by androidx.compose.runtime.mutableStateOf(false)
    private var plantillaElegida by androidx.compose.runtime.mutableStateOf<String?>(null)
    val plantilla: PlantillaTeseo? get() = datos.teseo.plantillas.let { ps -> ps.firstOrNull { it.id == plantillaElegida } ?: ps.firstOrNull() }
    fun elegirPlantilla(id: String) { plantillaElegida = id }

    suspend fun otraDeTeseo(plantilla: String) {
        nuevaCharla()
        plantillaElegida = plantilla
        paraTeseo = true
    }

    private data class Encargo(val plantilla: String, val tarea: String, val id: String)
    private var encargo: Encargo? = null

    /** Lo lanza y abre su charla. Si no se supo si llegó, al mandar lo mismo no se lanza otro. */
    fun lanzarTeseo(tarea: String, vaciar: () -> Unit) {
        val p = plantilla ?: return
        if (envio != null || tarea.isBlank()) return
        errorEnvio = null
        val e = encargo?.takeIf { it.plantilla == p.id && it.tarea == tarea } ?: Encargo(p.id, tarea, "pedido-${java.util.UUID.randomUUID()}")
        encargo = e
        val desde = charla
        val trabajo = alcance.launch(start = CoroutineStart.LAZY) {
            try {
                val id = (red ?: throw RedCaida("sin conexión")).lanzarTeseo(e.plantilla, e.tarea, e.id).txt("sesion_id") ?: throw ErrorApi(502, "HTTP 502")
                encargo = null
                vaciar()
                refrescarAhora()
                if (charla == desde) elegirCharla(id) // si ya se fue a mirar otra, no se lo trae de vuelta
            } catch (x: CancellationException) {
                throw x
            } catch (x: Throwable) {
                errorEnvio = mensajeError(x)
            } finally {
                envio = null
            }
        }
        envio = trabajo
        trabajo.start()
    }

    /** Abre una charla con Atenea con lo que entregó Teseo ya adjunto. La persona escribe qué quiere y lo manda. */
    suspend fun pasarAAtenea(sesion: String) {
        val r = (red ?: throw RedCaida("sin conexión")).pasarDeTeseo(sesion)
        val id = r.obj("charla")?.txt("id") ?: return
        val entregados = r.lista("archivos").mapNotNull(::archivoDe)
        // Tocarlo de nuevo no los repite.
        adjuntos.filter { a -> entregados.any { it.nombre == a.local.nombre && it.tamano == a.local.tamano } }.forEach(::sacarAdjunto)
        adjuntos = adjuntos + entregados.map { a ->
            Adjunto(ArchivoLocal(a.nombre, a.tamano) { throw IOException("ya está en Olimpo") }, { red }, Long.MAX_VALUE, alcance, a)
        }
        refrescarAhora()
        elegirCharla(id)
        paraTeseo = false
    }

    suspend fun capturaTeseo(sesion: String, ref: String): ByteArray? = vistas[ref]
        ?: try { red?.capturaTeseo(sesion, ref)?.also { vistas[ref] = it } } catch (_: IOException) { null }

    suspend fun cambiarCharla(id: String, titulo: String? = null, archivada: Boolean? = null) {
        (red ?: throw RedCaida("sin conexión")).cambiarCharla(id, titulo, archivada)
        refrescarAhora()
        if (archivada == true && id == charla) charlaAMostrar(datos.charlas, null)?.let(::elegirCharla)
    }

    /** Llegó algo a una charla que no está abierta: si es la respuesta final, se marca y se avisa. */
    private suspend fun mirarOtraCharla(id: String, seq: Long) {
        val r = red ?: return
        if (datos.charlas.none { it.id == id }) return // la atiende otro agente
        val vista = try {
            r.sesion(id, seq - 1)
        } catch (_: IOException) {
            return // al abrirla se ve igual
        }
        val entry = vista.lista("entries").firstOrNull { it.seq() == seq }
        if (entry == null || !esRespuestaFinal(entry) || id == charla || entry.txt("entry_id") in deDespertadores(vista)) return
        sinLeer = sinLeer + id
        if (!visible) avisar(id, entry.obj("datos")?.txt("texto").orEmpty())
    }

    suspend fun memoria(): List<JsonObject> = (red ?: throw RedCaida("sin conexión")).memoria()
    suspend fun despertadores(): List<Despertador> = (red ?: throw RedCaida("sin conexión")).despertadores().mapNotNull(::despertadorDe)
    suspend fun pausarDespertador(id: String, pausado: Boolean) = (red ?: throw RedCaida("sin conexión")).pausarDespertador(id, pausado)
    suspend fun borrarDespertador(id: String) = (red ?: throw RedCaida("sin conexión")).borrarDespertador(id)

    suspend fun olvidar(hecho: String) = (red ?: throw RedCaida("sin conexión")).olvidar(hecho)

    suspend fun prenderAgenda(que: String, valor: Boolean) {
        val agenda = estadoAgenda((red ?: throw RedCaida("sin conexión")).prenderAgenda(que, valor))
        datos = datos.copy(agenda = agenda)
    }

    suspend fun prenderMail(valor: Boolean) {
        val mail = estadoMail((red ?: throw RedCaida("sin conexión")).prenderMail(valor))
        datos = datos.copy(mail = mail)
    }

    suspend fun prenderWhatsapp(valor: Boolean) {
        val whatsapp = estadoWhatsapp((red ?: throw RedCaida("sin conexión")).prenderWhatsapp(valor))
        datos = datos.copy(whatsapp = whatsapp)
    }

    suspend fun verWhatsapp(): VinculoWhatsapp = anotarWhatsapp((red ?: throw RedCaida("sin conexión")).whatsapp())

    /** Nulo si la persona canceló la confirmación. */
    suspend fun vincularWhatsapp(telefono: String): VinculoWhatsapp? {
        if (!plataforma.confirmarIdentidad()) return null
        return anotarWhatsapp((red ?: throw RedCaida("sin conexión")).vincularWhatsapp(telefono))
    }

    suspend fun desvincularWhatsapp(): VinculoWhatsapp? {
        if (!plataforma.confirmarIdentidad()) return null
        return anotarWhatsapp((red ?: throw RedCaida("sin conexión")).desvincularWhatsapp())
    }

    private fun anotarWhatsapp(json: JsonObject): VinculoWhatsapp {
        datos = datos.copy(whatsapp = estadoWhatsapp(json))
        return vinculoWhatsapp(json)
    }

    /** Con qué entran las apps de calendario. Lo nulo queda como está. Falso si la persona canceló la confirmación. */
    suspend fun guardarAgenda(usuario: String?, clave: String?): Boolean {
        if (!plataforma.confirmarIdentidad()) return false
        val r = red ?: throw RedCaida("sin conexión")
        usuario?.let { datos = datos.copy(agenda = estadoAgenda(r.elegirUsuarioAgenda(it))) }
        clave?.let {
            r.guardarSecreto(AGENDA_CLAVE, it, "")
            datos = datos.copy(agenda = datos.agenda.copy(clave = true))
        }
        return true
    }

    /** Trae lo nuevo de la conversación. Si ya se está trayendo, lo repite al terminar. */
    private fun refrescarChat() {
        chatCambio = true
        if (cargaChat?.isActive == true) return
        cargaChat = alcance.launch {
            var espera = 1000L
            while (chatCambio) {
                chatCambio = false
                val r = red ?: return@launch
                val id = charla ?: run { chat = null; return@launch }
                val antes = chat?.takeIf { it.sesionId == id }
                try {
                    val nuevo = sumarSesion(antes, r.sesion(id, antes?.ultimoSeq ?: 0L))
                    if (id != charla) { // se eligió otra mientras tanto
                        chatCambio = true
                        continue
                    }
                    chat = nuevo
                    marcarVistoOAvisar()
                    espera = 1000L
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SinPermiso) {
                    return@launch // lo informa la conexión de eventos
                } catch (_: IOException) {
                    delay(espera)
                    espera = (espera * 2).coerceAtMost(15_000)
                    chatCambio = true
                }
            }
        }
    }

    private fun marcarVistoOAvisar() {
        val c = chat ?: return
        val visto = plataforma.leer("chat_visto")?.toLongOrNull()
        if (!visible && c.teseo == null) respuestaSinVer(c, visto)?.let { avisar(c.sesionId, it.obj("datos")?.txt("texto").orEmpty()) }
        // Lo avisado también cuenta como visto: no se avisa dos veces.
        if (visto == null || c.ultimoSeq > visto) plataforma.guardar("chat_visto" to c.ultimoSeq.toString())
    }

    /** Un mensaje que todavía no se sabe si llegó. Al mandarlo igual otra vez va con el mismo id, y Olimpo sabe desde cuándo se intenta. */
    private data class Intento(val sesion: String, val texto: String, val van: List<Adjunto>, val id: String, val desde: Long)
    private var intento: Intento? = null
        set(v) {
            field = v
            // El texto sin mandar puede sobrevivir a que Android cierre la app; los adjuntos, no.
            if (::plataforma.isInitialized) plataforma.guardar("intento" to v?.takeIf { it.van.isEmpty() }?.let {
                buildJsonObject { put("sesion", it.sesion); put("texto", it.texto); put("id", it.id); put("desde", it.desde) }.toString()
            })
        }

    private fun intentoDeTexto(texto: String?): Intento? =
        (runCatching { Json.parseToJsonElement(texto.orEmpty()) }.getOrNull() as? JsonObject)?.let {
            Intento(it.txt("sesion") ?: return null, it.txt("texto") ?: return null, emptyList(), it.txt("id") ?: return null, it.txt("desde")?.toLongOrNull() ?: return null)
        }

    /** Se borró lo que no había salido: si vuelve a escribir lo mismo, es otro mensaje. */
    fun olvidarIntento() {
        if (envio != null) return
        if (intento != null) intento = null
        encargo = null
    }

    private suspend fun escribir(i: Intento, archivos: List<Archivo>) {
        val r = red ?: throw RedCaida("sin conexión")
        val id = i.sesion
        val mensaje = r.escribir(id, i.texto, archivos.map { it.id }, i.id, (System.currentTimeMillis() - i.desde).coerceAtLeast(0) / 1000)
        intento = null
        // Se muestra enseguida; al tomarlo la cabeza pasa a ser una entrada con el mismo id.
        if (chat?.sesionId == id) chat = chat?.let { it.copy(pendientes = it.pendientes.filter { p -> p.txt("id") != mensaje.txt("id") } + mensaje, estadoCabeza = "idle", detalleCabeza = null) }
        refrescarChat()
    }

    // ---- archivos

    /** Lo que va a ir en el próximo mensaje. */
    var adjuntos by androidx.compose.runtime.mutableStateOf(emptyList<Adjunto>())
        private set
    /** Texto que llegó desde otra app con «Compartir»; el chat lo pasa al campo. */
    var textoCompartido by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** El mensaje que está saliendo. */
    var envio by androidx.compose.runtime.mutableStateOf<Job?>(null)
        private set
    /** Lleva archivos: puede tardar en subirlos, y se puede cancelar. */
    var subiendo by androidx.compose.runtime.mutableStateOf(false)
        private set
    /** Texto que no pudo salir y su charla; al verla, vuelve al campo. */
    var textoDevuelto by androidx.compose.runtime.mutableStateOf<Pair<String, String>?>(null)
    var errorEnvio by androidx.compose.runtime.mutableStateOf<String?>(null)

    fun adjuntar(archivos: List<ArchivoLocal>) {
        errorEnvio = null
        adjuntos = adjuntos + archivos.map { Adjunto(it, { red }, datos.archivos?.maximo ?: Long.MAX_VALUE, alcance) }
    }

    fun sacarAdjunto(a: Adjunto) {
        a.sacar()
        adjuntos = adjuntos - a
        errorEnvio = null
    }

    /**
     * Manda el mensaje, cuando terminó de subir todo. Si algo falla no sale nada, y los adjuntos quedan donde estaban.
     * Va acá y no en la pantalla: se puede ir a mirar otra cosa mientras sale.
     * [vaciar] borra el campo: enseguida o, si lleva archivos, recién al salir.
     */
    fun mandar(texto: String, vaciar: () -> Unit) {
        val sesion = chat?.sesionId ?: return
        val van = adjuntos
        if (envio != null || (texto.isBlank() && van.isEmpty())) return
        errorEnvio = null
        subiendo = van.isNotEmpty()
        val i = intento?.takeIf { it.sesion == sesion && it.texto == texto && it.van == van }
            ?: Intento(sesion, texto, van, "cmd_${java.util.UUID.randomUUID()}", System.currentTimeMillis())
        intento = i
        if (van.isEmpty()) vaciar()
        val trabajo = alcance.launch(start = CoroutineStart.LAZY) {
            try {
                if (van.map { it.esperar() }.all { it }) {
                    // Ya empezó a salir: cancelar ahora podría perder el mensaje o mandarlo dos veces.
                    withContext(NonCancellable) {
                        escribir(i, van.mapNotNull { it.archivo })
                        adjuntos = adjuntos - van.toSet()
                        if (van.isNotEmpty()) vaciar()
                    }
                } else errorEnvio = tx(Res.string.archivo_sin_subir)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorEnvio = mensajeError(e)
                if (van.isEmpty()) textoDevuelto = sesion to texto
            } finally {
                envio = null
                subiendo = false
            }
        }
        envio = trabajo // antes de arrancar: puede terminar en el momento
        trabajo.start()
    }

    fun cancelarEnvio() {
        envio?.cancel()
        envio?.invokeOnCompletion { alcance.launch { olvidarIntento() } } // lo frenó a propósito: no es una demora
    }

    private fun soltarAdjuntos() {
        envio?.cancel()
        adjuntos.forEach { it.sacar() }
        adjuntos = emptyList()
        errorEnvio = null
        textoDevuelto = null
        intento = null
        vistas.clear()
        if (::plataforma.isInitialized) plataforma.carpetaTemporal.deleteRecursively()
    }

    suspend fun listarArchivos(): List<Archivo> = (red ?: throw RedCaida("sin conexión")).archivos().lista("archivos").mapNotNull(::archivoDe)

    suspend fun borrarArchivo(id: String) {
        (red ?: throw RedCaida("sin conexión")).borrarArchivo(id)
        vistas.remove(id)
        java.io.File(plataforma.carpetaTemporal, id).deleteRecursively()
        refrescarAhora()
    }

    private val vistas = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > 40
    }

    /** Nula si no se pudo traer: se muestra como un archivo cualquiera. */
    suspend fun vista(id: String): ByteArray? = vistas[id]
        ?: try { red?.vista(id)?.also { vistas[id] = it } } catch (_: IOException) { null }

    private suspend fun bajar(a: Archivo): java.io.File {
        val destino = java.io.File(java.io.File(plataforma.carpetaTemporal, nombreDeArchivo(a.id)), nombreDeArchivo(a.nombre))
        if (!destino.isFile || destino.length() != a.tamano) (red ?: throw RedCaida("sin conexión")).bajarArchivo(a.id, destino)
        return destino
    }

    suspend fun abrirArchivo(a: Archivo) = bajar(a).let { plataforma.abrirArchivo(it, a.tipo) }

    /** Devuelve con qué nombre quedó en Descargas. */
    suspend fun guardarArchivo(a: Archivo): String = bajar(a).let { withContext(Dispatchers.IO) { plataforma.guardarEnDescargas(it, a.tipo) } }

    val puedeCompartir: Boolean get() = plataforma.compartir != null
    suspend fun compartirArchivo(a: Archivo) { bajar(a).let { plataforma.compartir?.invoke(it, a.tipo) } }

    suspend fun abortar() {
        val r = red ?: throw RedCaida("sin conexión")
        r.abortar(chat?.sesionId ?: return)
    }

    // ---- marcas

    /** Marca una respuesta de la charla abierta, la completa, o la saca si `marca` es nula. Nunca espera a la red. */
    fun marcar(entry: String, marca: Marca?) {
        val sesion = chat?.sesionId ?: return
        ponerPendientes(sumarPendiente(marcasPendientes, MarcaPendiente(sesion, entry, marca)))
        mandarMarcas()
    }

    private fun ponerPendientes(cola: List<MarcaPendiente>) {
        marcasPendientes = cola
        plataforma.guardar("marcas_pendientes" to marcasATexto(cola))
    }

    /** Si falla la red se vuelve a probar al reconectar o con la próxima marca. */
    private fun mandarMarcas() {
        if (envioMarcas?.isActive == true) return
        envioMarcas = alcance.launch {
            while (true) {
                val r = red ?: return@launch
                val p = marcasPendientes.firstOrNull() ?: return@launch
                try {
                    r.marcar(p)
                } catch (e: ErrorApi) {
                    if (e.codigo >= 500) return@launch
                    aviso = mensajeError(e) // Olimpo no la acepta: insistir no sirve
                } catch (_: IOException) {
                    return@launch
                }
                chat = chat?.let { c -> if (c.sesionId == p.sesion) c.copy(marcas = c.marcas?.let { aplicarMarca(it, p) }) else c }
                // Si mientras tanto se cambió, queda lo nuevo para la próxima vuelta.
                ponerPendientes(marcasPendientes - p)
                refrescarChat()
            }
        }
    }

    // ---- acciones puntuales

    suspend fun traerTarjeta(id: String): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val card = r.tarjeta(id)
        datos = datos.copy(tarjetas = datos.tarjetas + (id to card))
        if (card.txt("estado") != "pendiente") cancelarNotificada(id)
        return card
    }

    suspend fun traerAccion(id: String): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val accion = r.accion(id)
        datos = datos.copy(acciones = datos.acciones + (id to accion))
        return accion
    }

    suspend fun decidir(id: String, decision: String, comentario: String? = null): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val card = r.decidir(id, decision, comentario)
        datos = datos.copy(tarjetas = datos.tarjetas + (id to card))
        if (card.txt("estado") != "pendiente") cancelarNotificada(id)
        return card
    }

    suspend fun revocarPermiso(id: String, motivo: String? = null): JsonObject {
        val r = red ?: throw RedCaida("sin conexión")
        val permiso = r.revocarPermiso(id, motivo)
        datos = datos.copy(permisos = datos.permisos + (id to permiso))
        return permiso
    }

    suspend fun listarSecretos(): List<JsonObject> = (red ?: throw RedCaida("sin conexión")).secretos()

    /** Falso si la persona canceló la confirmación. */
    suspend fun guardarSecreto(nombre: String, valor: String, descripcion: String): Boolean {
        if (!plataforma.confirmarIdentidad()) return false
        (red ?: throw RedCaida("sin conexión")).guardarSecreto(nombre, valor, descripcion)
        return true
    }

    suspend fun borrarSecreto(nombre: String): Boolean = borrarSecretos(listOf(nombre))

    /** Varios que van juntos, con una sola confirmación. */
    suspend fun guardarSecretos(valores: Map<String, String>): Boolean {
        if (!plataforma.confirmarIdentidad()) return false
        val r = red ?: throw RedCaida("sin conexión")
        valores.forEach { (nombre, valor) -> r.guardarSecreto(nombre, valor, "") }
        return true
    }

    suspend fun borrarSecretos(nombres: List<String>): Boolean {
        if (!plataforma.confirmarIdentidad()) return false
        val r = red ?: throw RedCaida("sin conexión")
        nombres.forEach { r.borrarSecreto(it) }
        return true
    }

    suspend fun rechazarDesdeAviso(id: String): Boolean = try {
        decidir(id, "rechazar", null)
        true
    } catch (_: Throwable) {
        false
    }
}
