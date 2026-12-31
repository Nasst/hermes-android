package ar.casa.olimpo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
        if (intent?.action == ACCION_ABRIR_CHAT) abrirChat = true
        if (intent?.action == ACCION_ABRIR_TARJETA) {
            intent.getStringExtra(EXTRA_TARJETA)?.let { tarjetaEntrante = it }
        }
    }

    override fun onStart() {
        super.onStart()
        Nucleo.visible = true
        AvisosOlimpo.cancelarRespuesta(this)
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
