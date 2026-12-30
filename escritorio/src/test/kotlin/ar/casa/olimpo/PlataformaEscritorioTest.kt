package ar.casa.olimpo

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.awt.Rectangle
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

    @Test fun laVentanaEntraEnLaPantalla() {
        assertEquals(DpSize(1180.dp, 800.dp), tamanoInicial(Rectangle(0, 0, 1920, 1040)))
        val chica = tamanoInicial(Rectangle(0, 0, 1280, 672)) // 1920×1080 al 150 %
        assertTrue(chica.width < 1280.dp && chica.height < 672.dp)
    }
}
