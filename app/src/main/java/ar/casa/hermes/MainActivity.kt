package ar.casa.hermes

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import android.graphics.Color as AColor

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (b == null) recibir(intent)
        if (Nucleo.segundoPlano) Servicio.ajustar(this)
        setContent {
            val osc = Nucleo.oscuro
            androidx.compose.runtime.LaunchedEffect(osc) {
                val e = if (osc) SystemBarStyle.dark(AColor.TRANSPARENT) else SystemBarStyle.light(AColor.TRANSPARENT, AColor.TRANSPARENT)
                enableEdgeToEdge(e, e); window.isNavigationBarContrastEnforced = false
            }
            Tema(osc) { Raiz() }
        }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); recibir(i) }
    override fun onStart() { super.onStart(); Nucleo.alMostrar(true) }
    override fun onStop() { super.onStop(); Nucleo.alMostrar(false) }

    private fun recibir(i: Intent) {
        when (i.action) {
            "abrir" -> i.getStringExtra("sid")?.let(Nucleo::abrir)
            Intent.ACTION_MAIN -> if (i.component?.className?.endsWith("ChatNuevo") == true) Nucleo.nuevo()
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (i.action == Intent.ACTION_SEND) listOfNotNull(i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                val texto = listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it !in i.getStringExtra(Intent.EXTRA_TEXT).orEmpty() }, i.getStringExtra(Intent.EXTRA_TEXT)).joinToString("\n")
                // Otra app no puede hacerle leer a esta sus propios archivos.
                Nucleo.compartido(texto, uris.filter { it.scheme == "content" && it.authority?.startsWith(packageName) != true })
            }
        }
    }
}
