package ar.casa.hermes

import android.content.Context
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.File
import java.util.UUID
import kotlin.math.sqrt

/** Graba voz en M4A. Por el nombre del archivo, el chat lo muestra como mensaje de voz. */
class Grabadora(c: Context) {
    private val archivo = File(c.cacheDir, "voice-message-${UUID.randomUUID()}.m4a")
    private val inicio = SystemClock.elapsedRealtime()
    private var viva = true
    private val r = MediaRecorder(c).apply {
        setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        setAudioSamplingRate(16_000); setAudioChannels(1); setAudioEncodingBitRate(48_000); setOutputFile(archivo); prepare(); start()
    }
    fun nivel() = if (viva) sqrt(r.maxAmplitude / 32767f).coerceIn(0f, 1f) else 0f
    fun segundos() = ((SystemClock.elapsedRealtime() - inicio) / 1000).toInt()
    /** Nulo si duró tan poco que no se grabó nada. */
    fun terminar(): File? { if (!viva) return null; viva = false; val ok = runCatching { r.stop() }.isSuccess; r.release(); return archivo.takeIf { ok && segundos() >= 1 } }
    fun cancelar() { terminar(); archivo.delete() }
}
