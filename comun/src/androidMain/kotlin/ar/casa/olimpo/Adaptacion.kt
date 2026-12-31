package ar.casa.olimpo

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.FileProvider
import ar.casa.olimpo.recursos.*
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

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

fun autoridadArchivos(contexto: Context) = "${contexto.packageName}.archivos"

/** Un archivo que da el sistema u otra app. */
fun archivoLocal(contexto: Context, uri: Uri): ArchivoLocal {
    val app = contexto.applicationContext
    var nombre: String? = null
    var tamano: Long? = null
    runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                nombre = c.getString(0)
                tamano = if (c.isNull(1)) null else c.getLong(1)
            }
        }
    }
    return ArchivoLocal(nombre ?: "archivo", tamano) { app.contentResolver.openInputStream(uri) ?: throw IOException("no se pudo abrir") }
}

@Composable
fun origenesDeArchivos(alElegir: (List<ArchivoLocal>) -> Unit): List<OrigenArchivos> {
    val contexto = LocalContext.current
    fun elegir(uris: List<Uri>) { if (uris.isNotEmpty()) alElegir(uris.map { archivoLocal(contexto, it) }) }
    // Con la cámara abierta Android puede cerrar esta app: al volver hay que saber dónde quedó la foto.
    var foto by rememberSaveable { mutableStateOf<String?>(null) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { salio ->
        val archivo = foto?.let(::File)
        foto = null
        if (salio && archivo != null) alElegir(listOf(ArchivoLocal(archivo.name, archivo.length()) { archivo.inputStream() }))
    }
    val fotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(), ::elegir)
    val documentos = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), ::elegir)
    return listOf(
        OrigenArchivos(Res.string.archivo_camara) {
            val nombre = "Foto ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))}.jpg"
            val archivo = File(File(contexto.cacheDir, "archivos/fotos").apply { mkdirs() }, nombre)
            foto = archivo.path
            runCatching { camara.launch(FileProvider.getUriForFile(contexto, autoridadArchivos(contexto), archivo)) }
        },
        OrigenArchivos(Res.string.archivo_fotos) { fotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
        OrigenArchivos(Res.string.archivo_elegir) { documentos.launch(arrayOf("*/*")) },
    )
}

/** En el teléfono se adjunta con el clip o compartiendo desde otra app. */
fun archivosPegados(): List<ArchivoLocal> = emptyList()

@Composable
fun Modifier.soltarArchivos(alSoltar: (List<ArchivoLocal>) -> Unit): Modifier = this
