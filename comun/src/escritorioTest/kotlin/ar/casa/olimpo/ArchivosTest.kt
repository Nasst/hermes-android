package ar.casa.olimpo

import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class ArchivosTest {
    private fun json(texto: String): JsonObject = Json.parseToJsonElement(texto).jsonObject
    private val servidor = MockWebServer()
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val carpeta: File = Files.createTempDirectory("archivos").toFile()

    @Before fun antes() = servidor.start()
    @After fun despues() { alcance.cancel(); servidor.close(); carpeta.deleteRecursively() }

    private fun red() = RedOlimpo(servidor.url("/"), "clave")
    private fun contestar(codigo: Int, cuerpo: String = "", demora: Long = 0) =
        servidor.enqueue(MockResponse.Builder().code(codigo).body(cuerpo).headersDelay(demora, TimeUnit.MILLISECONDS).build())
    private val guardado = """{"id":"arc_1","nombre":"informe ñ.pdf","tipo":"application/pdf","tamano":300000,"vista":true}"""
    private fun local(bytes: Int = 300_000, tamano: Long? = bytes.toLong()) = ArchivoLocal("informe ñ.pdf", tamano) { ByteArray(bytes) { 7 }.inputStream() }
    private fun adjunto(a: ArchivoLocal = local(), maximo: Long = 1_000_000) = red().let { r -> Adjunto(a, { r }, maximo, alcance) }

    @Test fun `sube apenas se elige y queda listo`() = runBlocking {
        contestar(201, guardado)
        val a = adjunto()
        assertTrue(a.esperar())
        assertEquals("arc_1", a.archivo?.id)
        assertEquals(1f, a.avance, 0f)
        val p = servidor.takeRequest()
        assertEquals("informe ñ.pdf", p.url.queryParameter("nombre"))
        assertEquals("Bearer clave", p.headers["Authorization"])
        assertEquals(300_000, p.body?.size)
    }

    @Test fun `sin tamano conocido tambien sube`() = runBlocking {
        contestar(201, guardado)
        val a = adjunto(local(tamano = null))
        assertTrue(a.esperar())
        assertTrue(a.avance < 0)
        assertEquals(300_000, servidor.takeRequest().body?.size)
    }

    @Test fun `si falla se puede reintentar y si no entra no`() = runBlocking {
        contestar(507, """{"detail":{"mensaje":"No queda lugar."}}""")
        val a = adjunto()
        assertFalse(a.esperar())
        assertTrue(a.puedeReintentar)
        contestar(201, guardado)
        a.reintentar()
        assertEquals(FaseAdjunto.SUBIENDO, a.fase)
        assertTrue(a.esperar())

        val grande = adjunto(maximo = 10)
        assertFalse(grande.esperar())
        assertFalse(grande.puedeReintentar)
        assertEquals("no se llegó a mandar", 2, servidor.requestCount)
        contestar(413)
        val rechazado = adjunto()
        assertFalse(rechazado.esperar())
        assertFalse(rechazado.puedeReintentar)
    }

    @Test fun `lo que no se puede leer falla sin insistir ni cerrar la app`() = runBlocking {
        val a = adjunto(ArchivoLocal("x", 10) { throw SecurityException("sin permiso") })
        withTimeout(1_400) { assertFalse(a.esperar()) }
        assertTrue(a.error is NoSeLee)
    }

    @Test fun `sacarlo corta la subida, o lo borra si ya estaba`() = runBlocking {
        contestar(201, guardado, demora = 5_000)
        val a = adjunto()
        servidor.takeRequest(5, TimeUnit.SECONDS)
        a.sacar()
        withTimeout(1_000) { assertFalse(a.esperar()) }

        contestar(201, guardado)
        val b = adjunto()
        assertTrue(b.esperar())
        servidor.takeRequest()
        contestar(204)
        b.sacar()
        val p = servidor.takeRequest(5, TimeUnit.SECONDS)
        assertEquals("DELETE /v1/archivos/arc_1", "${p?.method} ${p?.url?.encodedPath}")
    }

    @Test fun `el mensaje lleva los archivos y sin archivos queda como antes`() = runBlocking {
        repeat(2) { contestar(200, """{"id":"cmd_1"}""") }
        red().escribir("ses_1", "mirá", listOf("arc_1", "arc_2"))
        red().escribir("ses_1", "hola", id = "cmd_a")
        assertEquals("""{"texto":"mirá","archivos":["arc_1","arc_2"]}""", servidor.takeRequest().body?.utf8())
        assertEquals("""{"id":"cmd_a","texto":"hola"}""", servidor.takeRequest().body?.utf8())
    }

    @Test fun `una bajada cortada no deja nada`() = runBlocking {
        val destino = File(carpeta, "arc_1/a.bin")
        servidor.enqueue(MockResponse.Builder().body(Buffer().write(ByteArray(200_000) { 5 })).build())
        red().bajarArchivo("arc_1", destino)
        assertEquals(200_000L, destino.length())

        val otro = File(carpeta, "arc_2/a.bin")
        servidor.enqueue(
            MockResponse.Builder().body(Buffer().write(ByteArray(200_000))).onResponseBody(mockwebserver3.SocketEffect.CloseSocket()).build(),
        )
        assertTrue(runCatching { red().bajarArchivo("arc_2", otro) }.isFailure)
        assertEquals(emptyList<String>(), otro.parentFile.list().orEmpty().toList())
        contestar(404)
        assertEquals(404, (runCatching { red().bajarArchivo("arc_3", File(carpeta, "x/a")) }.exceptionOrNull() as ErrorApi).codigo)
    }

    @Test fun `cancelar una bajada en cualquier momento no rompe nada`() = runBlocking {
        val fallas = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val r = red()
        repeat(60) { contestar(200, "x".repeat(20_000)) }
        repeat(60) { n ->
            val t = launch(Dispatchers.Default + CoroutineExceptionHandler { _, e -> fallas += e }) { runCatching { r.vista("arc_$n") } }
            delay(n % 6L)
            t.cancelAndJoin()
        }
        assertEquals(emptyList<Throwable>(), fallas.toList())
    }

    @Test fun `el chat muestra lo mandado y lo entregado`() {
        val sobre = """{\"estado\":\"ok\",\"resultado\":{\"archivo\":{\"id\":\"arc_2\",\"nombre\":\"r.xlsx\",\"tamano\":10,\"vista\":false}}}"""
        val chat = sumarSesion(null, json("""{"sesion":{"id":"ses_1"},"entries":[
            {"seq":1,"entry_id":"u","rol":"usuario","datos":{"origen":"santiago","texto":"","archivos":[$guardado]}},
            {"seq":2,"entry_id":"a","rol":"asistente","datos":{"texto":"","llamadas":[{"id":"l","nombre":"archivo_entregar","argumentos":{}}]}},
            {"seq":3,"entry_id":"a:l","rol":"herramienta","datos":{"llamada_id":"l","nombre":"archivo_entregar","texto":"$sobre"}}],
            "pendientes":[{"id":"c","texto":"y este","archivos":[$guardado]}]}"""))
        val items = itemsChat(chat)
        val mios = items.filterIsInstance<ItemChat.Mio>()
        assertEquals(listOf("arc_1", "arc_1"), mios.flatMap { it.archivos }.map { it.id })
        assertTrue(mios[0].archivos[0].vista)
        assertEquals("r.xlsx", items.filterIsInstance<ItemChat.Entrega>().single().archivos.single().nombre)
    }

    @Test fun `solo se ofrece si Olimpo guarda archivos`() {
        assertNull(estadoDesdeSnapshot(json("""{"api":3}""")).archivos)
        val e = estadoDesdeSnapshot(json("""{"api":3,"archivos":{"maximo":200,"ocupado":5,"libre":9,"poco_lugar":true}}""")).archivos
        assertEquals(EstadoArchivos(200, 5, true), e)
    }

    @Test fun `un nombre ajeno no se escapa de la carpeta`() {
        assertEquals(".._.._x.exe", nombreDeArchivo("../../x.exe"))
        assertEquals("a_b", nombreDeArchivo("a:b. "))
        assertEquals("archivo", nombreDeArchivo(" . "))
        assertTrue(seAbre("Informe.PDF"))
        listOf("x.exe", "x.pdf.lnk", "x.html", "x.docm", "sin").forEach { assertFalse(it, seAbre(it)) }
        File(carpeta, "a.tar.gz").createNewFile()
        assertEquals("a.tar (2).gz", nombreLibre(carpeta, "a.tar.gz").name)
        assertEquals("b", nombreLibre(carpeta, "b").name)
    }

    @Test fun `se pegan archivos e imagenes pero no texto`() {
        class Con(val que: Map<DataFlavor, Any>) : Transferable {
            override fun getTransferDataFlavors() = que.keys.toTypedArray()
            override fun isDataFlavorSupported(f: DataFlavor) = f in que
            override fun getTransferData(f: DataFlavor) = que.getValue(f)
        }
        val f = File(carpeta, "a.txt").apply { writeText("hola") }
        assertEquals(listOf("a.txt"), archivosDe(Con(mapOf(DataFlavor.javaFileListFlavor to listOf(f, carpeta)))).map { it.nombre })
        val imagen = BufferedImage(20, 10, BufferedImage.TYPE_INT_ARGB)
        val pegada = archivosDe(Con(mapOf(DataFlavor.imageFlavor to imagen))).single()
        assertEquals(20, javax.imageio.ImageIO.read(pegada.abrir()).width)
        assertEquals(0, archivosDe(Con(mapOf(DataFlavor.imageFlavor to imagen, DataFlavor.stringFlavor to "x"))).size)
        assertEquals(0, archivosDe(StringSelection("hola")).size)
    }
}
