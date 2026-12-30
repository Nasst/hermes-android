package ar.casa.olimpo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class SinPermiso : IOException("token inválido")
class ErrorApi(val codigo: Int, mensaje: String) : IOException(mensaje)
class RedCaida(mensaje: String, causa: Throwable? = null) : IOException(mensaje, causa)

private val JSON_MEDIA = "application/json".toMediaType()

/** Cliente HTTP de la API administrativa de Olimpo. */
class RedOlimpo(private val base: HttpUrl, private val token: String) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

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

    suspend fun escribir(sesion: String, texto: String): JsonObject {
        val cuerpo = buildJsonObject { put("texto", texto) }
        return pedir(pedido(url("v1", "sesiones", sesion, "mensajes")).post(cuerpo.toString().toRequestBody(JSON_MEDIA)).build())
    }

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

    suspend fun olvidar(hecho: String) {
        pedir(pedido(url("v1", "memoria", hecho)).delete().build())
    }

    suspend fun prenderAgenda(que: String, valor: Boolean): JsonObject =
        pedir(pedido(url("v1", "agenda")).put(buildJsonObject { put(que, valor) }.toString().toRequestBody(JSON_MEDIA)).build())

    suspend fun elegirUsuarioAgenda(usuario: String): JsonObject =
        pedir(pedido(url("v1", "agenda", "usuario")).put(buildJsonObject { put("usuario", usuario) }.toString().toRequestBody(JSON_MEDIA)).build())

    suspend fun prenderMail(valor: Boolean): JsonObject =
        pedir(pedido(url("v1", "mail")).put(buildJsonObject { put("prendido", valor) }.toString().toRequestBody(JSON_MEDIA)).build())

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
            http.newCall(req).execute().use { r ->
                val texto = r.body?.string().orEmpty()
                if (r.code == 401) throw SinPermiso()
                if (!r.isSuccessful) throw ErrorApi(r.code, detalle(texto, r.code))
                runCatching { Json.parseToJsonElement(texto) }.getOrNull()
            }
        } catch (e: SinPermiso) {
            throw e
        } catch (e: ErrorApi) {
            throw e
        } catch (e: IOException) {
            throw RedCaida(e.message ?: "red", e)
        }
    }

    fun urlEventos(desdeSeq: Long?): HttpUrl =
        url("v1", "eventos", query = if (desdeSeq != null) mapOf("desde_seq" to desdeSeq.toString()) else emptyMap())

    /** Abre `/v1/eventos` (SSE) y llama `alEvento` por cada evento hasta que se cancele o se corte. */
    suspend fun leerEventos(desdeSeq: Long?, alEvento: suspend (EventoSse) -> Unit) {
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
