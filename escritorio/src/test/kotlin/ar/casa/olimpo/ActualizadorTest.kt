package ar.casa.olimpo

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.*

class ActualizadorTest {
    @get:Rule val carpeta = TemporaryFolder()
    private val claves = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val publica = Base64.getEncoder().encodeToString(claves.public.encoded)
    private fun firmar(b: ByteArray) = Base64.getEncoder().encodeToString(Signature.getInstance("Ed25519").run { initSign(claves.private); update(b); sign() })

    @Test fun soloAceptaLoFirmado() {
        val json = """{"version":"0.2.0","archivo":"a.zip","sha256":"ab"}""".toByteArray()
        val firma = firmar(json)
        assertEquals(Publicada("0.2.0", "a.zip", "ab"), leerPublicada(json, "$firma\n", publica))
        val tocado = """{"version":"9.2.0","archivo":"a.zip","sha256":"ab"}""".toByteArray()
        assertThrows(IOException::class.java) { leerPublicada(tocado, firma, publica) }
        assertThrows(IOException::class.java) { leerPublicada(json, "no es base64", publica) }
        val otra = Base64.getEncoder().encodeToString(KeyPairGenerator.getInstance("Ed25519").generateKeyPair().public.encoded)
        assertThrows(IOException::class.java) { leerPublicada(json, firma, otra) }
    }

    @Test fun laClaveConfiguradaSirve() {
        val firma = Path("../gradle.properties").readLines().first { it.startsWith("olimpoFirma=") }.substringAfter('=')
        // Clave válida, firma ajena: falla por la firma y no por la clave.
        assertEquals("la firma de la versión no es válida", assertThrows(IOException::class.java) { leerPublicada(ByteArray(0), firmar(ByteArray(0)), firma) }.message)
    }

    @Test fun eligeLaMasNuevaDeOlimpo() {
        fun p(tag: String, extra: String = "", archivos: List<String> = listOf(MANIFIESTO, "$MANIFIESTO.firma")) =
            """{"tag_name":"$tag"$extra,"assets":[${archivos.joinToString { """{"name":"$it","browser_download_url":"http://x/$tag/$it"}""" }}]}"""
        val lista = Json.parseToJsonElement(
            listOf(p("v9.0.0"), p("olimpo-v0.9.0"), p("olimpo-v0.10.0"), p("olimpo-v0.11.0", archivos = listOf("olimpo-0.11.0.apk")),
                p("olimpo-v0.12.0", ""","draft":true"""), p("olimpo-vrara")).joinToString(",", "[", "]"),
        ).jsonArray
        assertEquals("0.10.0", elegirPublicacion(lista, "0.1.0")!!.first)
        assertNull(elegirPublicacion(lista, "0.10.0"))
    }

    @Test fun elZipNoSeEscapa() {
        fun zip(n: String) = ByteArrayOutputStream().also { ZipOutputStream(it).use { z -> z.putNextEntry(ZipEntry(n)); z.write(1); z.closeEntry() } }.toByteArray()
        val d = carpeta.root.toPath() / "d"
        extraer(zip("app/x.jar").inputStream(), d)
        assertTrue((d / "app/x.jar").exists())
        for (malo in listOf("../afuera", "..\\afuera", "C:/afuera-olimpo")) assertThrows(Exception::class.java) { extraer(zip(malo).inputStream(), d) }
        assertFalse((carpeta.root.toPath() / "afuera").exists())
    }

    @Test fun cancelarLaBusquedaNoLaTraba() = runBlocking {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { x -> Thread.sleep(300); x.sendResponseHeaders(200, 2); x.responseBody.use { it.write("[]".toByteArray()) } }
        http.start()
        withContext(Dispatchers.Main) {
            val datos = carpeta.root.toPath()
            val a = ActualizadorWindows(datos / "Olimpo", datos, "0.1.0", "http://127.0.0.1:${http.address.port}/", "", {})
            val busqueda = launch { a.buscar() }
            delay(50)
            assertEquals(Novedad.Buscando, a.novedad)
            busqueda.cancelAndJoin()
            assertEquals(Novedad.Nada, a.novedad)
            a.buscar()
            assertEquals(Novedad.AlDia, a.novedad)
        }
        http.stop(0)
    }

    @Test fun siNoPuedeEmpezarNoTocaLaInstalada() {
        Assume.assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        val base = carpeta.root.toPath()
        val (instalada, anterior, nueva) = listOf("Olimpo", "Olimpo.anterior", "Olimpo.nueva").map { (base / it).createDirectories() }
        (instalada / "buena.txt").writeText("sigo")
        (nueva / "nueva.txt").writeText("nueva")
        val script = base / "actualizar.ps1"
        script.writeBytes(javaClass.getResourceAsStream("/actualizar.ps1")!!.use { it.readBytes() })
        // Un resto que no se puede borrar, como cuando lo está mirando un antivirus.
        RandomAccessFile((anterior / "trabado.txt").toFile(), "rw").use {
            val p = ProcessBuilder(
                "powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script.toString(),
                "-Id", "99999999", "-Instalada", instalada.toString(), "-Nueva", nueva.toString(), "-Datos", base.toString(), "-Version", "9.9.9",
            ).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        }
        assertEquals("sigo", (instalada / "buena.txt").readText())
        assertTrue((nueva / "nueva.txt").exists() && (base / "actualizacion.log").exists())
        assertFalse((base / "version-fallida").exists() || (base / "actualizando").exists())
    }
}
