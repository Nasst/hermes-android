package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.imageio.ImageIO

/** Enter manda y Shift+Enter baja de línea. */
const val ENTER_ENVIA = true
const val DIRECCION_EJEMPLO = "http://127.0.0.1:8788"

private val volver = mutableListOf<() -> Unit>()

/** Escape hace lo mismo que el botón Atrás del teléfono. Falso si no había a dónde volver. */
fun volverAtras(): Boolean {
    val accion = volver.lastOrNull() ?: return false
    accion()
    return true
}

@Composable
fun AlVolver(activo: Boolean, accion: () -> Unit) {
    val actual by rememberUpdatedState(accion)
    DisposableEffect(activo) {
        val propia = { actual() }
        if (activo) volver += propia
        onDispose { volver -= propia }
    }
}

/** Windows no pregunta por cada app: si el micrófono está bloqueado, falla al abrirlo. */
@Composable
fun conMicrofono(seguir: (Boolean) -> Unit): () -> Unit = { seguir(true) }

@Composable
fun PantallaPrendida() {}

private fun local(f: File) = ArchivoLocal(f.name, f.length()) { f.inputStream() }

@Composable
fun origenesDeArchivos(alElegir: (List<ArchivoLocal>) -> Unit): List<OrigenArchivos> = listOf(
    OrigenArchivos(Res.string.archivo_elegir) {
        val dialogo = FileDialog(null as Frame?, tx(Res.string.archivo_adjuntar), FileDialog.LOAD).apply { isMultipleMode = true; isVisible = true }
        dialogo.files.map(::local).takeIf { it.isNotEmpty() }?.let(alElegir)
    },
)

/** Los archivos o la imagen que trae. Una carpeta no se puede mandar. */
fun archivosDe(t: Transferable?): List<ArchivoLocal> = runCatching {
    when {
        t == null -> emptyList()
        t.isDataFlavorSupported(DataFlavor.javaFileListFlavor) ->
            (t.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>().filter { it.isFile }.map(::local)
        // Al copiar texto con formato, algunos programas agregan también una imagen: ahí gana el texto.
        t.isDataFlavorSupported(DataFlavor.imageFlavor) && !t.isDataFlavorSupported(DataFlavor.stringFlavor) -> {
            val i = t.getTransferData(DataFlavor.imageFlavor) as Image
            val copia = BufferedImage(i.getWidth(null), i.getHeight(null), BufferedImage.TYPE_INT_RGB)
            copia.createGraphics().apply { drawImage(i, 0, 0, null); dispose() }
            val png = ByteArrayOutputStream().also { ImageIO.write(copia, "png", it) }.toByteArray()
            val hora = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))
            listOf(ArchivoLocal("Imagen $hora.png", png.size.toLong()) { ByteArrayInputStream(png) })
        }
        else -> emptyList()
    }
}.getOrDefault(emptyList())

fun archivosPegados(): List<ArchivoLocal> = archivosDe(runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull())

/** Se pueden arrastrar archivos a cualquier parte del chat. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.soltarArchivos(alSoltar: (List<ArchivoLocal>) -> Unit): Modifier {
    val actual by rememberUpdatedState(alSoltar)
    val destino = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val archivos = archivosDe(event.awtTransferable)
                if (archivos.isNotEmpty()) actual(archivos)
                return archivos.isNotEmpty()
            }
        }
    }
    return dragAndDropTarget({ it.awtTransferable.run { isDataFlavorSupported(DataFlavor.javaFileListFlavor) || isDataFlavorSupported(DataFlavor.imageFlavor) } }, destino)
}
