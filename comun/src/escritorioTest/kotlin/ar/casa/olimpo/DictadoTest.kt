package ar.casa.olimpo

import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class DictadoTest {
    private fun json(texto: String): JsonObject = Json.parseToJsonElement(texto).jsonObject
    private val servidor = MockWebServer()
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var recibido = 0

    @Before fun antes() = servidor.start()
    @After fun despues() { alcance.cancel(); servidor.close() }

    /** Un micrófono que da un bloque lleno cada 10 ms. */
    private class MicFalso : Microfono {
        @Volatile var bytes = 0
        @Volatile var cerrado = false
        override fun leer(destino: ByteArray): Int { Thread.sleep(10); destino.fill(8); bytes += destino.size; return destino.size }
        override fun close() { cerrado = true }
    }

    private fun contestar(alAudio: (WebSocket) -> Unit = {}, alFin: (WebSocket) -> Unit) = servidor.enqueue(
        MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { recibido = 0 }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { recibido += bytes.size; alAudio(webSocket) }
            override fun onMessage(webSocket: WebSocket, text: String) { assertEquals("""{"tipo":"fin"}""", text); alFin(webSocket) }
        }).build(),
    )

    private fun final(ws: WebSocket, texto: String) { ws.send("""{"tipo":"final","texto":"$texto"}"""); ws.close(1000, null) }

    private fun dictar(mic: () -> Microfono) = Dictado(RedOlimpo(servidor.url("/"), "clave"), alcance, mic)

    private fun esperar(que: String, listo: () -> Boolean) = runBlocking {
        assertNotNull(que, withTimeoutOrNull(10_000) { while (!listo()) delay(10); true })
    }

    @Test fun `el texto se ve mientras se habla y al final queda el definitivo`() {
        contestar({ it.send("""{"tipo":"texto","texto":"hola"}""") }) { final(it, "Hola, Olimpo.") }
        val mic = MicFalso()
        val d = dictar { mic }
        esperar("texto en vivo") { d.texto == "hola" }
        assertEquals(FaseDictado.ESCUCHANDO, d.fase)
        d.terminar()
        esperar("final") { d.fase == FaseDictado.LISTO }
        assertEquals("Hola, Olimpo.", d.texto)
        assertTrue(mic.cerrado)
        assertEquals("llegó todo el audio", mic.bytes, recibido)
        val p = servidor.takeRequest()
        assertEquals("/v1/dictado", p.url.encodedPath)
        assertEquals("Bearer clave", p.headers["Authorization"])
    }

    @Test fun `si se corta mientras se habla, sigue grabando y manda todo al terminar`() {
        contestar({ it.cancel() }) {}
        contestar { final(it, "Todo.") }
        val mic = MicFalso()
        val d = dictar { mic }
        esperar("sigue escuchando") { mic.bytes > 100_000 }
        assertEquals(FaseDictado.ESCUCHANDO, d.fase)
        d.terminar()
        esperar("final") { d.fase == FaseDictado.LISTO }
        assertEquals("Todo.", d.texto)
        assertEquals(mic.bytes, recibido)
        servidor.takeRequest()
        assertEquals("1", servidor.takeRequest().url.queryParameter("grabado"))
    }

    @Test fun `si no se pudo pasar a texto, el audio queda para reintentar`() {
        contestar { it.send("""{"tipo":"error","mensaje":"no queda saldo"}""") }
        contestar { it.send("""{"tipo":"error","mensaje":"no queda saldo"}""") }
        val mic = MicFalso()
        val d = dictar { mic }
        esperar("algo de audio") { mic.bytes > 0 }
        d.terminar()
        esperar("falla") { d.fase == FaseDictado.FALLO }
        assertEquals("no queda saldo", d.error?.message)
        assertTrue(d.puedeReintentar)
        contestar { final(it, "Ahora sí.") }
        d.reintentar()
        esperar("final") { d.fase == FaseDictado.LISTO }
        assertEquals("Ahora sí.", d.texto)
        assertEquals(mic.bytes, recibido)
    }

    @Test fun `con el token anulado corta enseguida`() {
        servidor.enqueue(MockResponse(code = 401))
        val mic = MicFalso()
        val d = dictar { mic }
        esperar("falla") { d.fase == FaseDictado.FALLO }
        assertTrue(d.error is SinPermiso)
        assertTrue(mic.cerrado)
        assertEquals(1, servidor.requestCount)
    }

    @Test fun `sin micrófono no se conecta ni ofrece reintentar`() {
        val d = dictar { error("no hay") }
        esperar("falla") { d.fase == FaseDictado.FALLO }
        assertFalse(d.puedeReintentar)
        assertEquals(0, servidor.requestCount)
    }

    @Test fun `descartar cierra el micrófono`() {
        contestar { fail("no tenía que terminar") }
        val mic = MicFalso()
        val d = dictar { mic }
        esperar("algo de audio") { recibido > 0 }
        d.descartar()
        esperar("cierre") { mic.cerrado }
        assertNotEquals(FaseDictado.LISTO, d.fase)
    }

    @Test fun `se suma a lo que ya estaba escrito`() {
        assertEquals("Hola.", sumarDictado(" ", "Hola."))
        assertEquals("Che, ¿venís?", sumarDictado("Che, ", "¿venís?"))
        assertEquals("Che", sumarDictado("Che", ""))
    }

    @Test fun `el servidor dice si se puede dictar`() {
        assertTrue(estadoDesdeSnapshot(json("""{"ultimo_seq":1,"dictado":true}""")).dictado)
        assertFalse(estadoDesdeSnapshot(json("""{"ultimo_seq":1}""")).dictado)
    }
}
