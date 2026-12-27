package ar.casa.hermes

import android.content.SharedPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class SinPermiso : IOException(tx(R.string.hay_que_entrar))
class ErrorHermes(val codigo: Int, mensaje: String) : IOException(mensaje)

/** Las cookies de la sesión quedan en la carpeta privada de la app. La contraseña no se guarda nunca. */
class Cookies(private val prefs: SharedPreferences) : CookieJar {
    private val m = LinkedHashMap<String, Cookie>()

    @Synchronized fun cargar(url: HttpUrl) {
        m.clear(); prefs.getStringSet("cookies", emptySet())!!.forEach { t -> Cookie.parse(url, t)?.let { m[it.name] = it } }
    }
    @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { if (it.expiresAt < System.currentTimeMillis()) m.remove(it.name) else m[it.name] = it }
        prefs.edit().putStringSet("cookies", m.values.map { it.toString() }.toSet()).apply()
    }
    @Synchronized override fun loadForRequest(url: HttpUrl) = m.values.filter { it.matches(url) && it.expiresAt > System.currentTimeMillis() }
    @Synchronized fun borrar() { m.clear(); prefs.edit().remove("cookies").apply() }
}

private val JSON = "application/json".toMediaType()

class Red(private val base: HttpUrl, cookies: Cookies) {
    private val http = OkHttpClient.Builder().cookieJar(cookies).connectTimeout(10, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS).followRedirects(false).build()

    private suspend fun <T> llamar(req: Request, leer: (Response) -> T): T = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { r ->
            if (r.code == 401 || r.code == 403 && req.url.encodedPath.startsWith("/api/auth")) throw SinPermiso()
            if (!r.isSuccessful) throw ErrorHermes(r.code, detalle(r.body.string()) ?: tx(R.string.contesto_codigo, r.code))
            leer(r)
        }
    }
    private fun detalle(t: String) = runCatching { (Json.parseToJsonElement(t) as JsonObject).txt("detail") }.getOrNull()
    private fun objeto(r: Response) = Json.parseToJsonElement(r.body.string()) as? JsonObject ?: throw IOException(tx(R.string.respuesta_rara))
    private fun url(ruta: String, q: Map<String, String>) = base.newBuilder().addPathSegments(ruta).apply { q.forEach { (k, v) -> addQueryParameter(k, v) } }.build()

    suspend fun get(ruta: String, vararg q: Pair<String, String>) = llamar(Request.Builder().url(url(ruta, q.toMap())).build(), ::objeto)
    suspend fun post(ruta: String, cuerpo: JsonObject = JsonObject(emptyMap())) =
        llamar(Request.Builder().url(url(ruta, emptyMap())).post(cuerpo.toString().toRequestBody(JSON)).build(), ::objeto)
    suspend fun bajar(ruta: String, vararg q: Pair<String, String>, a: java.io.File) = llamar(Request.Builder().url(url(ruta, q.toMap())).build()) { r ->
        a.outputStream().use { r.body.byteStream().copyTo(it) }
    }

    /** Un cable abierto con Hermes. `eventos` se cierra cuando se corta. */
    inner class Cable(ticket: String) : WebSocketListener() {
        val eventos = Channel<JsonObject>(Channel.UNLIMITED)
        private val ids = AtomicLong()
        private val esperas = ConcurrentHashMap<Long, CompletableDeferred<JsonObject>>()
        @Volatile private var cortado: IOException? = null
        private val ws = http.newWebSocket(Request.Builder().url(url("api/ws", mapOf("ticket" to ticket))).build(), this)

        override fun onMessage(webSocket: WebSocket, text: String) {
            val m = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
            if ("method" !in m) {
                val e = esperas.remove(m.num("id")?.toLong() ?: return) ?: return
                val err = m.obj("error")
                if (err != null) e.completeExceptionally(ErrorHermes(err.num("code")?.toInt() ?: 0, err.txt("message") ?: tx(R.string.error_hermes)))
                else e.complete(m.obj("result") ?: JsonObject(emptyMap()))
            } else if (m.txt("method") == "event") m.obj("params")?.let { eventos.trySend(it) }
            else if ("id" in m) // Pedidos que esta app no atiende: contestar enseguida, para que Hermes no espere.
                ws.send("""{"jsonrpc":"2.0","id":${m["id"]},"error":{"code":-32601,"message":"no soportado"}}""")
        }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); cortar(IOException(tx(R.string.se_cerro))) }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = cortar(IOException(t.message ?: tx(R.string.se_corto), t))

        private fun cortar(e: IOException) {
            cortado = e; eventos.close()
            esperas.keys.toList().forEach { esperas.remove(it)?.completeExceptionally(e) }
        }
        fun cerrar() { ws.close(1000, null); cortar(IOException(tx(R.string.conexion_cerrada))) }

        suspend fun pedir(metodo: String, espera: Long = 30_000, armar: JsonObjectBuilder.() -> Unit): JsonObject {
            val id = ids.incrementAndGet(); val d = CompletableDeferred<JsonObject>()
            esperas[id] = d
            cortado?.let { esperas.remove(id); throw it }
            ws.send(buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("method", metodo); put("params", buildJsonObject(armar)) }.toString())
            return withTimeoutOrNull(espera) { d.await() } ?: run { esperas.remove(id); throw IOException(tx(R.string.no_contesto)) }
        }
    }

    suspend fun abrir(): Cable = Cable(post("api/auth/ws-ticket").txt("ticket") ?: throw IOException(tx(R.string.no_ticket)))
}
