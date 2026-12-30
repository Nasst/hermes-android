package ar.casa.olimpo

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.io.path.*

class PlataformaEscritorioTest {
    @get:Rule val carpeta = TemporaryFolder()
    private fun abrir() = PlataformaEscritorio(carpeta.root.toPath())

    @Test fun losAjustesSobrevivenAlReinicio() {
        abrir().guardar("servidor" to "http://127.0.0.1:8788/", "notificadas" to "a\nb", "chat_visto" to "3")
        abrir().guardar("chat_visto" to null)
        val p = abrir()
        assertEquals("http://127.0.0.1:8788/", p.leer("servidor"))
        assertEquals("a\nb", p.leer("notificadas"))
        assertNull(p.leer("chat_visto"))
    }

    @Test fun elTokenSeGuardaCifrado() {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        abrir().guardarToken("token-de-ejemplo")
        val crudo = (carpeta.root.toPath() / "token").readBytes().toString(Charsets.ISO_8859_1)
        assertFalse("token-de-ejemplo" in crudo)
        assertEquals("token-de-ejemplo", abrir().leerToken())
        abrir().borrarToken()
        assertNull(abrir().leerToken())
    }
}
