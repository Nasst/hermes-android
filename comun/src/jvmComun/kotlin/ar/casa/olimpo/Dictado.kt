package ar.casa.olimpo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.sqrt

/** PCM de 16 bits, mono, a 16 kHz: lo que espera Olimpo. */
const val DICTADO_HZ = 16_000
private const val BYTES_SEG = DICTADO_HZ * 2
private const val MAX_BYTES = 11 * 60 * BYTES_SEG
private const val INTENTOS = 3

interface Microfono : AutoCloseable {
    /** Espera a tener audio y devuelve cuántos bytes dejó; negativo si se cortó. */
    fun leer(destino: ByteArray): Int
}

enum class FaseDictado { ESCUCHANDO, TERMINANDO, LISTO, FALLO }

fun sumarDictado(borrador: String, dicho: String): String =
    if (borrador.isBlank()) dicho else if (dicho.isBlank()) borrador else borrador.trimEnd() + " " + dicho

/**
 * Un dictado, desde que se toca el micrófono hasta que el texto queda listo. El audio va a Olimpo mientras
 * se habla y además queda en memoria: si se corta la conexión, al terminar se manda entero.
 */
class Dictado(private val red: RedOlimpo, private val alcance: CoroutineScope, private val abrir: () -> Microfono) {
    /** Lo entendido hasta ahora; en LISTO, el texto final. */
    var texto by mutableStateOf("")
        private set
    var fase by mutableStateOf(FaseDictado.ESCUCHANDO)
        private set
    var segundos by mutableIntStateOf(0)
        private set
    /** Volumen, de 0 a 1. */
    var nivel by mutableFloatStateOf(0f)
        private set
    var error by mutableStateOf<Throwable?>(null)
        private set

    private val pcm = ByteArrayOutputStream()
    @Volatile private var parar = false
    @Volatile private var conexion: ConexionDictado? = null
    private var trabajo = lanzar { grabar() }

    val puedeReintentar: Boolean get() = fase == FaseDictado.FALLO && pcm.size() > 0

    fun terminar() {
        parar = true
        if (fase == FaseDictado.ESCUCHANDO) fase = FaseDictado.TERMINANDO
    }

    fun descartar() {
        parar = true
        trabajo.cancel()
        conexion?.cancelar()
    }

    fun reintentar() {
        if (!puedeReintentar) return
        error = null
        fase = FaseDictado.TERMINANDO
        trabajo = lanzar { mandarGrabado() }
    }

    private fun lanzar(hacer: suspend CoroutineScope.() -> String): Job = alcance.launch(Dispatchers.IO) {
        try {
            texto = hacer()
            fase = FaseDictado.LISTO
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e
            fase = FaseDictado.FALLO
        } finally {
            nivel = 0f
        }
    }

    private suspend fun CoroutineScope.grabar(): String {
        val c = abrir().use { mic ->
            val c = red.dictar(grabado = false) { texto = it }.also { conexion = it }
            val bloque = ByteArray(BYTES_SEG / 10)
            var cola = 0
            while (isActive && pcm.size() < MAX_BYTES && cola < 2) {
                val n = mic.leer(bloque)
                if (n < 0) break
                pcm.write(bloque, 0, n)
                c.mandar(bloque, n)
                nivel = volumen(bloque, n)
                segundos = pcm.size() / BYTES_SEG
                if (c.sinRemedio()) c.final.await()
                if (parar) cola++ // un poco más, para no comerse el final de la última palabra
            }
            c
        }
        ensureActive()
        if (fase == FaseDictado.ESCUCHANDO) fase = FaseDictado.TERMINANDO
        nivel = 0f
        c.terminar()
        return try {
            withTimeoutOrNull(75_000) { c.final.await() } ?: throw RedCaida("Olimpo no contestó")
        } catch (e: IOException) {
            if (c.sinRemedio()) throw e
            mandarGrabado()
        } finally {
            c.cancelar()
        }
    }

    private suspend fun mandarGrabado(): String {
        val audio = pcm.toByteArray()
        var intento = 1
        while (true) {
            val c = red.dictar(grabado = true) {}.also { conexion = it }
            try {
                for (desde in audio.indices step 65_536) {
                    val trozo = audio.copyOfRange(desde, minOf(desde + 65_536, audio.size))
                    while (c.enCola() > 4_000_000 && !c.final.isCompleted) delay(50)
                    c.mandar(trozo, trozo.size)
                }
                c.terminar()
                return withTimeoutOrNull(120_000) { c.final.await() } ?: throw RedCaida("Olimpo no contestó")
            } catch (e: RedCaida) {
                if (intento++ >= INTENTOS) throw e
                delay(1_000)
            } finally {
                c.cancelar()
            }
        }
    }

    private fun volumen(b: ByteArray, n: Int): Float {
        if (n < 2) return 0f
        var suma = 0.0
        for (i in 0 until n - 1 step 2) {
            val v = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xff)) / 32768.0
            suma += v * v
        }
        return sqrt(sqrt(suma / (n / 2)) * 3).coerceIn(0.0, 1.0).toFloat()
    }
}
