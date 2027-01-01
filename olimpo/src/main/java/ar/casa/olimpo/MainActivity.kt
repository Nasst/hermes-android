package ar.casa.olimpo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.graphics.Color as AColor

class MainActivity : ComponentActivity() {
    companion object {
        const val ACCION_ABRIR_TARJETA = "ar.casa.olimpo.ABRIR_TARJETA"
        const val ACCION_ABRIR_CHAT = "ar.casa.olimpo.ABRIR_CHAT"
        const val EXTRA_TARJETA = "tarjeta_id"
        const val EXTRA_CHARLA = "charla_id"
    }

    private var tarjetaEntrante by mutableStateOf<String?>(null)
    private var abrirChat by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Nucleo.iniciar(PlataformaAndroid(applicationContext))
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 41)
        }
        if (savedInstanceState == null) recibir(intent)
        setContent {
            val estilo = androidx.activity.SystemBarStyle.dark(AColor.TRANSPARENT)
            androidx.compose.runtime.LaunchedEffect(Unit) {
                enableEdgeToEdge(estilo, estilo)
                window.isNavigationBarContrastEnforced = false
            }
            TemaOlimpo {
                RaizOlimpo(tarjetaEntrante, { tarjetaEntrante = null }, abrirChat, { abrirChat = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recibir(intent)
    }

    private fun recibir(intent: Intent?) {
        if (intent?.action == ACCION_ABRIR_CHAT) {
            Nucleo.charlaAvisada = intent.getStringExtra(EXTRA_CHARLA)
            abrirChat = true
        }
        if (intent?.action == ACCION_ABRIR_TARJETA) {
            intent.getStringExtra(EXTRA_TARJETA)?.let { tarjetaEntrante = it }
        }
        // Al volver desde las apps recientes, Android entrega otra vez lo último que se compartió.
        val repetido = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!repetido && (intent?.action == Intent.ACTION_SEND || intent?.action == Intent.ACTION_SEND_MULTIPLE)) compartido(intent)
    }

    private fun compartido(intent: Intent) {
        val uris = if (intent.action == Intent.ACTION_SEND) listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        // Otra app no puede hacerle leer a esta sus propios archivos.
        val ajenos = uris.filter { it.scheme == "content" && it.authority?.startsWith(packageName) != true }
        if (ajenos.isNotEmpty()) Nucleo.adjuntar(ajenos.map { archivoLocal(this, it) })
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { Nucleo.textoCompartido = it }
        Nucleo.irAAtenea()
        abrirChat = true
    }

    override fun onStart() {
        super.onStart()
        Nucleo.visible = true
        Nucleo.charla?.let { AvisosOlimpo.cancelarRespuesta(this, it) } // las otras quedan hasta abrirlas
        if (Nucleo.configurado) {
            Nucleo.asegurarConexionActiva()
            if (Nucleo.segundoPlano) ServicioConexion.ajustar(this)
        }
    }

    override fun onStop() {
        super.onStop()
        Nucleo.visible = false
        // Android silencia el micrófono de una app que no se ve: se queda con lo dicho hasta acá.
        Nucleo.dictado?.terminar()
    }
}
