package ar.casa.olimpo

import android.app.KeyguardManager
import android.annotation.SuppressLint
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.CancellationSignal
import ar.casa.olimpo.recursos.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class PlataformaAndroid(private val app: Context) : Plataforma {
    private val prefs by lazy { app.getSharedPreferences("olimpo", Context.MODE_PRIVATE) }
    override val version: String by lazy { app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "—" }
    private val caja by lazy { CajaSegura(app) }

    // Las primeras versiones guardaban cada valor con su tipo.
    override fun leer(clave: String): String? = when (val v = prefs.all[clave]) {
        is Set<*> -> v.joinToString("\n")
        else -> v?.toString()
    }

    override fun guardar(vararg valores: Pair<String, String?>) = prefs.edit().apply {
        valores.forEach { (k, v) -> if (v == null) remove(k) else putString(k, v) }
    }.apply()

    override fun leerToken() = caja.leer()
    override fun guardarToken(token: String) = caja.guardar(token)
    override fun borrarToken() = caja.borrar()
    override fun ajustarSegundoPlano() = ServicioConexion.ajustar(app)
    override fun avisarTarjeta(card: JsonObject) = AvisosOlimpo.notificarTarjeta(app, card)
    override fun avisarRespuesta(texto: String) = AvisosOlimpo.notificarRespuesta(app, texto)
    override fun avisarSecreto(texto: String) = AvisosOlimpo.notificarSecreto(app, texto)

    /** Si el teléfono no tiene bloqueo de pantalla, falla: sin eso cualquiera podría cambiarlos. */
    override suspend fun confirmarIdentidad(): Boolean {
        check(app.getSystemService(KeyguardManager::class.java).isDeviceSecure) { tx(Res.string.secreto_sin_bloqueo) }
        return pedirConfirmacion()
    }

    private suspend fun pedirConfirmacion(): Boolean = suspendCancellableCoroutine { c ->
        val corte = CancellationSignal()
        c.invokeOnCancellation { corte.cancel() }
        BiometricPrompt.Builder(app)
            .setTitle(tx(Res.string.secreto_confirmar))
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(corte, app.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(resultado: BiometricPrompt.AuthenticationResult) {
                    if (c.isActive) c.resume(true)
                }

                override fun onAuthenticationError(codigo: Int, mensaje: CharSequence) {
                    if (!c.isActive) return
                    val cancelada = codigo == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || codigo == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    if (cancelada) c.resume(false)
                    else c.resumeWithException(IllegalStateException(tx(Res.string.secreto_sin_confirmar, mensaje)))
                }
            })
    }

    @SuppressLint("MissingPermission") // lo pide la pantalla antes de llegar acá; sin él, falla al empezar
    override fun abrirMicrofono(): Microfono {
        val minimo = AudioRecord.getMinBufferSize(DICTADO_HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, DICTADO_HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minimo, DICTADO_HZ * 2),
        )
        try {
            r.startRecording()
            check(r.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        } catch (e: IllegalStateException) {
            r.release()
            throw e
        }
        return object : Microfono {
            override fun leer(destino: ByteArray) = r.read(destino, 0, destino.size)
            override fun close() = r.release()
        }
    }

    override fun cancelarTarjeta(id: String) = AvisosOlimpo.cancelarTarjeta(app, id)
    override fun borrarAvisos() = AvisosOlimpo.borrarTodo(app)
}
