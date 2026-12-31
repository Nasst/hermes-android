package ar.casa.olimpo

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/** En el teléfono Enter baja de línea; se manda con el botón. */
const val ENTER_ENVIA = false
const val DIRECCION_EJEMPLO = "https://mi-pc.ejemplo.ts.net"

@Composable
fun AlVolver(activo: Boolean, accion: () -> Unit) = BackHandler(activo, accion)

/** Devuelve qué hacer al tocar el micrófono: pide permiso si falta y avisa si se puede usar. */
@Composable
fun conMicrofono(seguir: (Boolean) -> Unit): () -> Unit {
    val contexto = LocalContext.current
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), seguir)
    return {
        if (contexto.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) seguir(true)
        else pedir.launch(Manifest.permission.RECORD_AUDIO)
    }
}

/** Mientras se muestra, el teléfono no apaga la pantalla. */
@Composable
fun PantallaPrendida() {
    val vista = LocalView.current
    DisposableEffect(vista) {
        vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = false }
    }
}
