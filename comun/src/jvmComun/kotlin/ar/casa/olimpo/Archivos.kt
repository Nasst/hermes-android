package ar.casa.olimpo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Algo elegido en este equipo. [tamano] es nulo si el sistema no lo dice. */
class ArchivoLocal(val nombre: String, val tamano: Long?, val abrir: () -> InputStream)

/** Un archivo guardado en Olimpo. Con [vista] hay una miniatura. */
data class Archivo(val id: String, val nombre: String, val tipo: String, val tamano: Long, val vista: Boolean, val origen: String = "", val charla: String? = null, val creado: String? = null)

fun archivoDe(j: JsonObject): Archivo? = Archivo(
    j.txt("id") ?: return null, j.txt("nombre") ?: return null, j.txt("tipo").orEmpty(), j.txt("tamano")?.toLongOrNull() ?: 0L,
    j.txt("vista") == "true", j.txt("origen").orEmpty(), j.txt("charla"), j.txt("creado_en"),
)

/** Nulo en [EstadoDatos]: ese Olimpo todavía no guarda archivos. */
data class EstadoArchivos(val maximo: Long, val ocupado: Long, val pocoLugar: Boolean)

fun estadoArchivos(j: JsonObject?): EstadoArchivos? = j?.let {
    EstadoArchivos(it.txt("maximo")?.toLongOrNull() ?: Long.MAX_VALUE, it.txt("ocupado")?.toLongOrNull() ?: 0L, it.txt("poco_lugar") == "true")
}

fun textoTamano(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / 1073741824.0)
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / 1048576.0)
    else -> "${maxOf(1, (bytes + 512) / 1024)} KB"
}

/** Lo que se puede abrir directamente. Otra cosa podría ser un programa: se guarda y lo decide la persona. */
fun seAbre(nombre: String): Boolean = nombre.substringAfterLast('.', "").lowercase() in setOf(
    "pdf", "txt", "md", "csv", "json", "log", "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "tif", "tiff",
    "docx", "xlsx", "pptx", "odt", "ods", "odp", "rtf", "doc", "xls", "ppt",
    "mp3", "m4a", "ogg", "opus", "wav", "flac", "mp4", "mov", "mkv", "webm", "avi", "zip",
)

/** El nombre lo puede haber elegido otro: que no salga de la carpeta ni sea raro para el sistema. */
fun nombreDeArchivo(nombre: String): String =
    nombre.replace(Regex("[\\x00-\\x1f<>:\"/\\\\|?*]"), "_").trim().trimEnd('.').ifEmpty { "archivo" }.takeLast(150)

/** «informe.pdf», «informe (2).pdf»… hasta uno que no exista. */
fun nombreLibre(carpeta: File, nombre: String): File {
    val base = nombre.substringBeforeLast('.', nombre)
    val extension = nombre.removePrefix(base)
    return generateSequence(1) { it + 1 }.map { File(carpeta, if (it == 1) nombre else "$base ($it)$extension") }.first { !it.exists() }
}

enum class FaseAdjunto { SUBIENDO, LISTO, FALLO }

/** Un archivo que va a ir en el próximo mensaje. Se empieza a subir apenas se elige. */
class Adjunto(val local: ArchivoLocal, private val red: () -> RedOlimpo?, private val maximo: Long, private val alcance: CoroutineScope, yaEsta: Archivo? = null) {
    var fase by mutableStateOf(if (yaEsta == null) FaseAdjunto.SUBIENDO else FaseAdjunto.LISTO)
        private set
    /** De 0 a 1; negativo si no se sabe cuánto falta. */
    var avance by mutableFloatStateOf(0f)
        private set
    var archivo by mutableStateOf(yaEsta)
        private set
    var error by mutableStateOf<Throwable?>(null)
        private set
    /** Pasa el máximo o el servidor no lo quiere: insistir no sirve. */
    val puedeReintentar: Boolean get() = fase == FaseAdjunto.FALLO && error !is MuyGrande && (error as? ErrorApi)?.codigo != 413
    private var trabajo = if (yaEsta == null) subir() else Job().apply { complete() }

    fun reintentar() {
        if (puedeReintentar) trabajo = subir()
    }

    /** Falso si no se pudo subir. */
    suspend fun esperar(): Boolean {
        trabajo.join()
        return fase == FaseAdjunto.LISTO
    }

    /** Lo saca, y si ya había llegado a Olimpo lo borra de ahí. */
    fun sacar() {
        trabajo.cancel()
        val id = archivo?.id ?: return
        // Si falla no importa: lo que nunca se mandó se borra solo al otro día.
        alcance.launch { runCatching { red()?.borrarArchivo(id) } }
    }

    private fun subir(): Job {
        fase = FaseAdjunto.SUBIENDO
        error = null
        avance = if (local.tamano == null) -1f else 0f
        return alcance.launch(Dispatchers.IO) {
            try {
                if ((local.tamano ?: 0) > maximo) throw MuyGrande(maximo)
                archivo = insistir()
                fase = FaseAdjunto.LISTO
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e
                fase = FaseAdjunto.FALLO
            }
        }
    }

    private suspend fun insistir(): Archivo {
        var intento = 1
        while (true) {
            try {
                val r = red() ?: throw RedCaida("sin conexión")
                val j = r.subirArchivo(local) { if (local.tamano != null && local.tamano > 0) avance = (it.toFloat() / local.tamano).coerceAtMost(1f) }
                return archivoDe(j) ?: throw ErrorApi(502, "HTTP 502")
            } catch (e: RedCaida) {
                if (intento++ >= 3) throw e
                delay(1_500)
            }
        }
    }
}

class NoSeLee(causa: Throwable) : IOException("no se pudo leer", causa)

class MuyGrande(val maximo: Long) : IOException("muy grande")
