package ar.casa.olimpo

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import okio.BufferedSink
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

class SinPermiso : IOException("token inválido")
class ErrorApi(val codigo: Int, mensaje: String) : IOException(mensaje)
class RedCaida(mensaje: String, causa: Throwable? = null) : IOException(mensaje, causa)

private val JSON_MEDIA = "application/json".toMediaType()

/** Una conexión de dictado abierta. Lo que se manda antes de que conecte espera en la cola. */
class ConexionDictado internal constructor() {
    internal lateinit var ws: WebSocket
    /** El texto final, o por qué no lo hubo. */
    val final = CompletableDeferred<String>()

    fun mandar(audio: ByteArray, largo: Int) { ws.send(audio.toByteString(0, largo)) }
    fun terminar() { ws.send("{\"tipo\":\"fin\"}") }
    fun enCola(): Long = ws.queueSize()
    fun cancelar() = ws.cancel()

    /** Falló de una forma que no se arregla insistiendo: token anulado, o el servidor no lo tiene. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun sinRemedio(): Boolean {
        val e = if (final.isCompleted) final.getCompletionExceptionOrNull() else null
        return e is SinPermiso || (e is ErrorApi && e.codigo < 500)
    }
}

/** Cliente HTTP de la API administrativa de Olimpo. */
class RedOlimpo(private val base: HttpUrl, private val token: String) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // Con latido: si se corta la red sin avisar, se nota enseguida.
    private val httpDictado by lazy { http.newBuilder().pingInterval(10, TimeUnit.SECONDS).build() }

    @Volatile
    private var llamadaEventos: Call? = null

    private fun url(vararg segmentos: String, query: Map<String, String> = emptyMap()): HttpUrl =
        base.newBuilder().apply {
            segmentos.forEach { addPathSegment(it) }
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()

    private fun pedido(url: HttpUrl): Request.Builder =
        Request.Builder().url(url).header("Authorization", "Bearer $token").header("Accept", "application/json")

    suspend fun salud(): JsonObject = pedir(pedido(url("v1", "salud")).build())

    suspend fun estado(): JsonObject = pedir(pedido(url("v1", "estado")).build())

    suspend fun tarjeta(id: String): JsonObject = pedir(pedido(url("v1", "tarjetas", id)).build())

    suspend fun accion(id: String): JsonObject = pedir(pedido(url("v1", "acciones", id)).build())

    suspend fun sesion(id: String, desdeSeq: Long): JsonObject =
        pedir(pedido(url("v1", "sesiones", id, query = mapOf("desde_seq" to desdeSeq.toString()))).build())

    /** Con el mismo [id], Olimpo lo toma una sola vez: si no se supo si llegó, se puede mandar de nuevo. [demoraSeg]: cuánto hace del primer intento. */
    suspend fun escribir(sesion: String, texto: String, archivos: List<String> = emptyList(), id: String? = null, demoraSeg: Long = 0): JsonObject {
        val cuerpo = buildJsonObject {
            if (id != null) put("id", id)
            if (demoraSeg > 0) put("demora_seg", demoraSeg)
            put("texto", texto)
            if (archivos.isNotEmpty()) putJsonArray("archivos") { archivos.forEach { add(it) } }
        }
        return pedir(pedido(url("v1", "sesiones", sesion, "mensajes")).post(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

    /** Con el mismo [id] no lanza dos, aunque no se haya sabido si llegó. */
    suspend fun lanzarTeseo(plantilla: String, tarea: String, id: String): JsonObject {
        val cuerpo = buildJsonObject { put("plantilla", plantilla); put("tarea", tarea); put("id", id) }
        return pedir(pedido(url("v1", "teseos")).post(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

    /** Una charla con Atenea y copias de lo que entregó Teseo, para adjuntar. */
    suspend fun pasarDeTeseo(sesion: String): JsonObject =
        pedir(pedido(url("v1", "teseos", sesion, "pasar")).post("{}".toRequestBody(JSON_MEDIA)).build())

    suspend fun capturaTeseo(sesion: String, ref: String): ByteArray = bytes(url("v1", "teseos", sesion, "capturas", ref))

    suspend fun nuevaCharla(): JsonObject = pedir(pedido(url("v1", "charlas")).post("{}".toRequestBody(JSON_MEDIA)).build())

    suspend fun cambiarCharla(sesion: String, titulo: String?, archivada: Boolean?) {
        val cuerpo = buildJsonObject {
            titulo?.let { put("titulo", it) }
            archivada?.let { put("archivada", it) }
        }
        pedir(pedido(url("v1", "sesiones", sesion)).patch(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

    suspend fun marcar(p: MarcaPendiente) {
        val req = pedido(url("v1", "sesiones", p.sesion, "marcas", p.entry))
        if (p.marca == null) {
            pedir(req.delete().build())
            return
        }
        // Lo que no se eligió no se manda: así no pisa lo que se haya agregado desde otro equipo.
        val cuerpo = buildJsonObject {
            p.marca.motivo?.let { put("motivo", it) }
            p.marca.comentario?.let { put("comentario", it) }
        }
        pedir(req.put(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

    suspend fun memoria(): List<JsonObject> =
        (pedirElemento(pedido(url("v1", "memoria")).build()) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    suspend fun despertadores(): List<JsonObject> = pedir(pedido(url("v1", "despertadores")).build()).lista("despertadores")

    suspend fun pausarDespertador(id: String, pausado: Boolean) {
        pedir(pedido(url("v1", "despertadores", id)).patch(buildJsonObject { put("pausado", pausado) }.toString().toRequestBody(JSON_MEDIA)).build())
    }

    suspend fun borrarDespertador(id: String) {
        pedir(pedido(url("v1", "despertadores", id)).delete().build())
    }

    suspend fun olvidar(hecho: String) {
        pedir(pedido(url("v1", "memoria", hecho)).delete().build())
    }

    suspend fun prenderAgenda(que: String, valor: Boolean): JsonObject =
        pedir(pedido(url("v1", "agenda")).put(buildJsonObject { put(que, valor) }.toString().toRequestBody(JSON_MEDIA)).build())

    suspend fun elegirUsuarioAgenda(usuario: String): JsonObject =
        pedir(pedido(url("v1", "agenda", "usuario")).put(buildJsonObject { put("usuario", usuario) }.toString().toRequestBody(JSON_MEDIA)).build())

    suspend fun prenderMail(valor: Boolean): JsonObject =
        pedir(pedido(url("v1", "mail")).put(buildJsonObject { put("prendido", valor) }.toString().toRequestBody(JSON_MEDIA)).build())

    suspend fun prenderWhatsapp(valor: Boolean): JsonObject =
        pedir(pedido(url("v1", "whatsapp")).put(buildJsonObject { put("prendido", valor) }.toString().toRequestBody(JSON_MEDIA)).build())

    suspend fun whatsapp(): JsonObject = pedir(pedido(url("v1", "whatsapp")).build())

    suspend fun vincularWhatsapp(telefono: String): JsonObject =
        pedir(pedido(url("v1", "whatsapp", "vinculo")).post(buildJsonObject { put("telefono", telefono) }.toString().toRequestBody(JSON_MEDIA)).build())

    suspend fun desvincularWhatsapp(): JsonObject = pedir(pedido(url("v1", "whatsapp", "vinculo")).delete().build())

    suspend fun abortar(sesion: String): JsonObject =
        pedir(pedido(url("v1", "sesiones", sesion, "abortar")).post("{}".toRequestBody(JSON_MEDIA)).build())

    suspend fun decidir(id: String, decision: String, comentario: String?): JsonObject {
        val cuerpo = buildJsonObject {
            put("decision", decision)
            if (!comentario.isNullOrBlank()) put("comentario", comentario.trim())
        }
        return pedir(pedido(url("v1", "tarjetas", id, "decidir")).post(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

    suspend fun revocarPermiso(id: String, motivo: String?): JsonObject {
        val cuerpo = buildJsonObject {
            if (!motivo.isNullOrBlank()) put("motivo", motivo.trim())
        }
        return pedir(pedido(url("v1", "permisos", id, "revocar")).post(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

    suspend fun secretos(): List<JsonObject> =
        (pedirElemento(pedido(url("v1", "secretos")).build()) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    suspend fun guardarSecreto(nombre: String, valor: String, descripcion: String) {
        val cuerpo = buildJsonObject {
            put("valor", valor)
            put("descripcion", descripcion)
        }
        pedir(pedido(url("v1", "secretos", nombre)).put(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

    suspend fun borrarSecreto(nombre: String) {
        pedir(pedido(url("v1", "secretos", nombre)).delete().build())
    }

    // ---- archivos

    suspend fun subirArchivo(a: ArchivoLocal, alAvanzar: (Long) -> Unit): JsonObject {
        val cuerpo = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = a.tamano ?: -1L
            // Sin esto OkHttp podría mandarlo de nuevo por su cuenta, y se vería retroceder.
            override fun isOneShot() = true
            override fun writeTo(sink: BufferedSink) {
                val bloque = ByteArray(65_536)
                var van = 0L
                leyendo { a.abrir() }.use { entrada ->
                    while (true) {
                        val n = leyendo { entrada.read(bloque) }
                        if (n < 0) break
                        sink.write(bloque, 0, n)
                        van += n
                        alAvanzar(van)
                    }
                }
            }
        }
        val req = pedido(url("v1", "archivos", query = mapOf("nombre" to a.nombre))).post(cuerpo).build()
        return contestacion(req) { leer(it) as? JsonObject ?: JsonObject(emptyMap()) }
    }

    /** Android tira SecurityException si no deja leerlo, y OkHttp cierra la app con lo que no sea IOException. */
    private inline fun <T> leyendo(accion: () -> T): T = try { accion() } catch (e: Exception) { throw NoSeLee(e) }

    suspend fun archivos(): JsonObject = pedir(pedido(url("v1", "archivos")).build())

    suspend fun borrarArchivo(id: String) {
        pedir(pedido(url("v1", "archivos", id)).delete().build())
    }

    suspend fun vista(id: String): ByteArray = bytes(url("v1", "archivos", id, "vista"))

    private suspend fun bytes(de: HttpUrl): ByteArray = contestacion(pedido(de).build()) { r ->
        if (!r.isSuccessful) leer(r)
        r.body.bytes()
    }

    /** Lo deja en [destino] recién cuando está completo. */
    suspend fun bajarArchivo(id: String, destino: File): Unit = contestacion(pedido(url("v1", "archivos", id)).build()) { r ->
        if (!r.isSuccessful) leer(r)
        destino.parentFile.mkdirs()
        val parcial = File.createTempFile("baja", null, destino.parentFile)
        try {
            parcial.outputStream().use { r.body.byteStream().copyTo(it) }
            if (!parcial.renameTo(destino)) throw IOException("no se pudo guardar")
        } finally {
            parcial.delete()
        }
    }

    /**
     * Se puede cancelar: corta la conexión en vez de esperar a que termine.
     * [leer] corre en el hilo de OkHttp, así la respuesta nunca queda abierta ni se cierra en el hilo principal.
     */
    private suspend fun <T> contestacion(req: Request, leer: (Response) -> T): T = suspendCancellableCoroutine { c ->
        val llamada = http.newCall(req)
        c.invokeOnCancellation { llamada.cancel() }
        llamada.enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) = c.resumeWith(runCatching { response.use(leer) })
            override fun onFailure(call: Call, e: IOException) = c.resumeWithException(e as? NoSeLee ?: RedCaida(e.message ?: "red", e))
        })
    }

    /** Con [grabado], el audio ya está completo y se manda todo junto. */
    fun dictar(grabado: Boolean, alTexto: (String) -> Unit): ConexionDictado {
        val c = ConexionDictado()
        val req = pedido(url("v1", "dictado", query = if (grabado) mapOf("grabado" to "1") else emptyMap())).build()
        c.ws = httpDictado.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
                when (m.txt("tipo")) {
                    "texto" -> alTexto(m.txt("texto").orEmpty())
                    "final" -> c.final.complete(m.txt("texto").orEmpty())
                    "error" -> c.final.completeExceptionally(ErrorApi(502, m.txt("mensaje") ?: "HTTP 502"))
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                c.final.completeExceptionally(RedCaida("conexión cortada"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val codigo = response?.code ?: 101
                c.final.completeExceptionally(when (codigo) {
                    101 -> RedCaida(t.message ?: "conexión cortada", t)
                    401 -> SinPermiso()
                    else -> ErrorApi(codigo, detalle(runCatching { response?.body?.string() }.getOrNull().orEmpty(), codigo))
                })
            }
        })
        return c
    }

    private fun detalle(texto: String, codigo: Int): String {
        val msg = runCatching {
            val raiz = Json.parseToJsonElement(texto) as? JsonObject
            raiz?.obj("error")?.txt("mensaje") ?: raiz?.txt("detail")
        }.getOrNull()
        return msg?.takeIf { it.isNotBlank() } ?: "HTTP $codigo"
    }

    private suspend fun pedir(req: Request): JsonObject = pedirElemento(req) as? JsonObject ?: JsonObject(emptyMap())

    private suspend fun pedirElemento(req: Request): JsonElement? = withContext(Dispatchers.IO) {
        try {
            http.newCall(req).execute().use(::leer)
        } catch (e: SinPermiso) {
            throw e
        } catch (e: ErrorApi) {
            throw e
        } catch (e: IOException) {
            throw RedCaida(e.message ?: "red", e)
        }
    }

    private fun leer(r: Response): JsonElement? {
        val texto = r.body.string()
        if (r.code == 401) throw SinPermiso()
        if (!r.isSuccessful) throw ErrorApi(r.code, detalle(texto, r.code))
        return runCatching { Json.parseToJsonElement(texto) }.getOrNull()
    }

    fun urlEventos(desdeSeq: Long?): HttpUrl =
        url("v1", "eventos", query = if (desdeSeq != null) mapOf("desde_seq" to desdeSeq.toString()) else emptyMap())

    /** Abre `/v1/eventos` (SSE) y llama `alEvento` por cada evento hasta que se cancele o se corte. */
    suspend fun leerEventos(desdeSeq: Long?, alAbrir: suspend () -> Unit, alEvento: suspend (EventoSse) -> Unit) {
        withContext(Dispatchers.IO) {
            val req = pedido(urlEventos(desdeSeq))
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .build()
            val call = http.newCall(req)
            llamadaEventos = call
            try {
                call.execute().use { r ->
                    if (r.code == 401) throw SinPermiso()
                    if (!r.isSuccessful) throw ErrorApi(r.code, detalle(r.body?.string().orEmpty(), r.code))
                    val fuente = r.body?.source() ?: throw IOException("sin cuerpo")
                    alAbrir()
                    val lector = LectorSse()
                    while (isActive) {
                        val linea = fuente.readUtf8Line() ?: break
                        lector.linea(linea)?.let { alEvento(it) }
                    }
                }
            } catch (e: IOException) {
                if (e is SinPermiso || e is ErrorApi) throw e
                throw RedCaida(e.message ?: "conexión cortada", e)
            } finally {
                llamadaEventos = null
                call.cancel()
            }
        }
    }

    fun cancelarEventos() {
        llamadaEventos?.cancel()
    }
}
