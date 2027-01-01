@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package ar.casa.olimpo

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.*
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** El envío y la conexión de verdad, contra un Olimpo falso y sin abrir ventanas. */
class NucleoTest {
    private val hilos = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    private val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = hilos }
    private val mensajes = CopyOnWriteArrayList<Pair<String, String>>()
    private val eventos = CopyOnWriteArrayList<Long>()
    private val demoras = CopyOnWriteArrayList<Long>()
    @Volatile private var demora = 0L
    @Volatile private var perderRespuesta = false
    @Volatile private var andan = true
    private val encargos = CopyOnWriteArrayList<Pair<String, String>>()
    @Volatile private var terminada = false
    @Volatile private var avisosDespertador = ""

    private fun HttpExchange.dar(texto: String, codigo: Int = 200) {
        val b = texto.toByteArray()
        sendResponseHeaders(codigo, b.size.toLong())
        responseBody.use { it.write(b) }
    }

    /** Como el de verdad: un id repetido no entra dos veces. */
    private fun recibir(x: HttpExchange) {
        val m = Json.parseToJsonElement(x.requestBody.readBytes().decodeToString()).jsonObject
        val id = m.txt("id")!!
        demoras += m.txt("demora_seg")?.toLong() ?: 0
        if (mensajes.none { it.first == id }) mensajes += id to m.txt("texto")!!
        Thread.sleep(demora)
        if (perderRespuesta) x.dar("{}", 502) else x.dar("""{"id":"$id","sesion_id":"s1","texto":"${m.txt("texto")}"}""")
    }

    private fun tarea() = """{"sesion_id":"t1","plantilla":"comparar","plantilla_nombre":"Comparar","accesos":"y","tarea":"${encargos[0].second}","estado":"${if (terminada) "termino" else "trabajando"}","informe":"listo","archivos":[]}"""

    private fun atender(x: HttpExchange) {
        val ruta = x.requestURI.path
        when {
            ruta == "/v1/salud" -> x.dar("{}")
            ruta == "/v1/estado" -> x.dar("""{"api":3,"ultimo_seq":5,"sesiones":[{"id":"s1","tipo":"asistente","entorno_id":"e","estado":"activa","actualizada_en":"2026-12-31T00:00:00Z"}${if (encargos.isEmpty()) "" else ",{\"id\":\"t1\",\"tipo\":\"teseo\",\"entorno_id\":\"e2\",\"titulo\":\"termo\",\"actualizada_en\":\"2026-12-31T01:00:00Z\"}"}],
                "teseo":{"prendido":true,"plantillas":[{"id":"comparar","nombre":"Comparar","para":"x","accesos":"y"}],"tareas":[${if (encargos.isEmpty()) "" else tarea()}]},
                "despertadores":{"activos":1,"avisos":[$avisosDespertador]}}""")
            ruta == "/v1/teseos" -> {
                val m = Json.parseToJsonElement(x.requestBody.readBytes().decodeToString()).jsonObject
                if (encargos.none { it.first == m.txt("id") }) encargos += m.txt("id")!! to m.txt("tarea")!!
                Thread.sleep(demora)
                if (perderRespuesta) x.dar("{}", 502) else x.dar(tarea(), 201)
            }
            ruta == "/v1/teseos/t1/pasar" -> x.dar("""{"charla":{"id":"s1"},"archivos":[{"id":"arc_${System.nanoTime()}","nombre":"informe.md","tipo":"text/markdown","tamano":9,"vista":false}]}""", 201)
            ruta == "/v1/sesiones/t1" -> x.dar("""{"id":"t1","entorno_id":"e2","cabeza":{"estado":"idle"},"entries":[],"pendientes":[],"teseo":${tarea()}}""")
            ruta == "/v1/eventos" -> {
                eventos += System.nanoTime() / 1_000_000
                if (!andan) return x.dar("{}", 503)
                x.sendResponseHeaders(200, 0)
                x.responseBody.write(": hola\n\n".toByteArray())
                x.responseBody.flush()
                while (andan) Thread.sleep(20)
                x.close()
            }
            ruta.endsWith("/mensajes") -> recibir(x)
            else -> x.dar("""{"id":"s1","entorno_id":"e","cabeza":{"estado":"idle"},"entries":[],"pendientes":[${mensajes.joinToString { (id, t) -> """{"id":"$id","texto":"$t"}""" }}]}""")
        }
    }

    private fun conectado(prueba: suspend CoroutineScope.() -> Unit) = runBlocking {
        withContext(Dispatchers.Main) {
            http.createContext("/") { x -> runCatching { atender(x) } }
            http.start()
            cargarTextos()
            Nucleo.iniciar(PlataformaEscritorio(carpeta.root.toPath()))
            val listo = CompletableDeferred<String?>()
            Nucleo.configurar("http://127.0.0.1:${http.address.port}", "tok${System.nanoTime()}", false) { listo.complete(it) }
            assertNull(listo.await())
            hasta { Nucleo.chat != null && Nucleo.conexion == EstadoConexion.EN_VIVO }
            // Sin una ventana nadie avisa de los cambios de estado.
            val avisos = launch { while (true) { delay(5); Snapshot.sendApplyNotifications() } }
            try { prueba() } finally { avisos.cancel(); Nucleo.detenerConexion() }
        }
    }

    private suspend fun hasta(ms: Long = 5000, que: () -> Boolean) = withTimeout(ms) { while (!que()) delay(10) }

    @After fun fin() { andan = false; http.stop(0); hilos.shutdownNow() }

    companion object {
        /** `Nucleo` es uno solo y se queda con la primera carpeta. */
        @ClassRule @JvmField val carpeta = TemporaryFolder()
    }

    private inner class Pantalla(texto: String, alcance: CoroutineScope) {
        var borrador by mutableStateOf(texto)
        var ver by mutableStateOf(true)
        private var t = 0L
        private val escena = ImageComposeScene(400, 800, coroutineContext = alcance.coroutineContext) {
            TemaOlimpo { if (ver) PantallaChat(borrador, { borrador = it }, {}, {}, {}, null) }
        }
        suspend fun cuadros(n: Int) = repeat(n) { t += 16_000_000; escena.render(t); delay(16) }
        fun enter() = escena.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
        fun cerrar() = escena.close()
    }

    @Test fun `salir del chat mientras manda no lo devuelve ni lo repite`() = conectado {
        demora = 400
        val p = Pantalla("comprar pan", this)
        p.cuadros(10)
        repeat(2) { p.enter() } // dos veces antes de que se redibuje
        p.cuadros(5)
        assertEquals("", p.borrador)
        p.ver = false
        p.cuadros(5)
        hasta { Nucleo.envio == null }
        p.ver = true
        p.cuadros(5)
        assertEquals("", p.borrador)
        assertEquals(listOf("comprar pan"), mensajes.map { it.second })
        p.cerrar()
    }

    @Test fun `lo que se le escribe a cada agente le llega a ese`() = conectado {
        val p = Pantalla("un termo", this)
        Nucleo.paraTeseo = true
        perderRespuesta = true
        p.cuadros(10)
        p.enter()
        hasta { Nucleo.envio == null && Nucleo.errorEnvio != null }
        assertEquals("un termo", p.borrador)
        perderRespuesta = false
        p.cuadros(5)
        p.enter()
        hasta { Nucleo.charla == "t1" && Nucleo.chat != null }
        p.cuadros(5)
        assertEquals("", p.borrador)
        assertEquals(listOf("un termo"), encargos.map { it.second }) // insistir no lanzó otra
        assertTrue(mensajes.isEmpty())

        // Compartir desde otra app va a Atenea, no a la tarea abierta.
        Nucleo.irAAtenea()
        assertEquals("s1", Nucleo.charla)
        // Pasar dos veces no repite lo adjunto, y no manda nada.
        terminada = true
        repeat(2) { Nucleo.pasarAAtenea("t1") }
        assertEquals(listOf("informe.md"), Nucleo.adjuntos.map { it.local.nombre })
        assertTrue(mensajes.isEmpty())
        Nucleo.sacarAdjunto(Nucleo.adjuntos.single())

        // La charla dejó de estar vacía mientras se escribía para Teseo: no sale para Atenea.
        hasta { Nucleo.chat?.sesionId == "s1" }
        Nucleo.paraTeseo = true
        mensajes += "cmd_otro" to "desde la PC"
        Nucleo.elegirCharla("s1")
        hasta { Nucleo.chat?.pendientes?.isNotEmpty() == true }
        p.borrador = "otro termo"
        p.cuadros(5)
        p.enter()
        p.cuadros(5)
        assertEquals("otro termo", p.borrador)
        assertEquals(1, mensajes.size)
        p.cerrar()
    }

    @Test fun `lo que no le llego a una tarea vuelve sólo en su charla`() = conectado {
        encargos += "x" to "un termo"
        Nucleo.nuevaCharla() // trae la lista de nuevo
        Nucleo.textoDevuelto = "t1" to "que sea rojo"
        val p = Pantalla("", this)
        p.cuadros(10)
        assertEquals("", p.borrador) // está abierta la de Atenea
        Nucleo.elegirCharla("t1")
        hasta { Nucleo.chat?.sesionId == "t1" }
        p.cuadros(10)
        assertEquals("que sea rojo", p.borrador)
        p.cerrar()
    }

    @Test fun `si no se sabe si llego vuelve al campo y al insistir entra una vez`() = conectado {
        perderRespuesta = true
        val p = Pantalla("comprar pan", this)
        p.cuadros(10)
        p.enter()
        hasta { Nucleo.envio == null }
        p.cuadros(5)
        assertEquals("comprar pan", p.borrador)
        assertNotNull(Nucleo.errorEnvio)
        assertTrue("queda por si se cierra la app", (carpeta.root.walk().filter { it.isFile }.any { "comprar pan" in it.readText() }))
        perderRespuesta = false
        delay(1100)
        p.enter()
        hasta { Nucleo.envio == null }
        assertEquals(1, mensajes.size)
        assertTrue("$demoras", demoras[0] == 0L && demoras[1] >= 1)
        p.borrador = "comprar pan" // ahora sí es otro
        p.cuadros(5)
        p.enter()
        hasta { mensajes.size == 2 && Nucleo.envio == null }
        assertEquals(0L, demoras.last())
        p.cerrar()
    }

    @Test fun `un refresco antes de la respuesta no lo muestra dos veces`() = conectado {
        demora = 400
        Nucleo.mandar("hola") {}
        delay(150)
        Nucleo.elegirCharla("s1") // refresca, como hace cada evento
        hasta { Nucleo.chat!!.pendientes.isNotEmpty() }
        hasta { Nucleo.envio == null }
        assertEquals(1, Nucleo.chat!!.pendientes.size)
        val repetido = Nucleo.chat!!.let { it.copy(pendientes = it.pendientes + it.pendientes) }
        assertEquals(1, itemsChat(repetido).size)
    }

    @Test fun `lo que conto un despertador con la app cerrada se ve al volver, una vez`() = conectado {
        Nucleo.detenerConexion()
        avisosDespertador = """{"seq":4,"sesion_id":"s9","nombre":"Mails","texto":"Hay corte de luz","estado":"listo"}"""
        Nucleo.asegurarConexionActiva()
        hasta { "s9" in Nucleo.sinLeer }
        Nucleo.elegirCharla("s9")
        assertFalse("s9" in Nucleo.sinLeer)
        Nucleo.elegirCharla("s1")
        Nucleo.detenerConexion()
        val antes = eventos.size
        Nucleo.asegurarConexionActiva()
        hasta { eventos.size > antes && Nucleo.conexion == EstadoConexion.EN_VIVO }
        assertFalse("s9" in Nucleo.sinLeer)
    }

    @Test fun `sin conexion espera cada vez mas y no dice en vivo`() = conectado {
        Nucleo.visible = true
        andan = false
        hasta { Nucleo.conexion == EstadoConexion.RECONECTANDO }
        val desde = eventos.size
        val vistos = mutableSetOf<EstadoConexion>()
        val mirar = launch { while (true) { vistos += Nucleo.conexion; delay(2) } }
        hasta(12_000) { eventos.size >= desde + 4 }
        mirar.cancel()
        val esperas = eventos.drop(desde).zipWithNext { a, b -> b - a }
        assertTrue("$esperas", esperas.zipWithNext().all { (a, b) -> b > a * 1.5 })
        assertEquals(setOf(EstadoConexion.RECONECTANDO), vistos)
        // Al volver a mirarla no hay que esperar lo que falte.
        Nucleo.visible = false
        delay(100)
        val antes = eventos.size
        andan = true
        Nucleo.visible = true
        hasta(1500) { Nucleo.conexion == EstadoConexion.EN_VIVO }
        assertTrue(eventos.size > antes)
    }
}
