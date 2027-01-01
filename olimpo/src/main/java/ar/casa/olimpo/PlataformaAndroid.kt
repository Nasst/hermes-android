package ar.casa.olimpo

import android.app.KeyguardManager
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.CancellationSignal
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import ar.casa.olimpo.recursos.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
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
    override fun cancelarRespuesta(charla: String) = AvisosOlimpo.cancelarRespuesta(app, charla)
    override fun avisarRespuesta(charla: String, texto: String, titulo: String) = AvisosOlimpo.notificarRespuesta(app, charla, texto, titulo)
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

    override val carpetaTemporal: File by lazy { File(app.cacheDir, "archivos") }

    private fun uri(archivo: File) = FileProvider.getUriForFile(app, autoridadArchivos(app), archivo)

    override fun abrirArchivo(archivo: File, tipo: String) {
        val ver = Intent(Intent.ACTION_VIEW).setDataAndType(uri(archivo), tipo)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(ver)
        } catch (_: ActivityNotFoundException) {
            error(tx(Res.string.archivo_sin_programa))
        }
    }

    override fun guardarEnDescargas(archivo: File, tipo: String): String {
        val datos = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, archivo.name)
            put(MediaStore.MediaColumns.MIME_TYPE, tipo)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val r = app.contentResolver
        val destino = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, datos) ?: throw IllegalStateException(tx(Res.string.error_red))
        try {
            (r.openOutputStream(destino) ?: throw IOException()).use { salida -> archivo.inputStream().use { it.copyTo(salida) } }
            r.update(destino, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            r.delete(destino, null, null)
            throw e
        }
        return r.query(destino, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: archivo.name
    }

    override val compartir = { archivo: File, tipo: String ->
        val mandar = Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, uri(archivo))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        mandar.clipData = android.content.ClipData.newRawUri(null, uri(archivo)) // para que el menú muestre la miniatura
        app.startActivity(Intent.createChooser(mandar, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun cancelarTarjeta(id: String) = AvisosOlimpo.cancelarTarjeta(app, id)
    override fun borrarAvisos() = AvisosOlimpo.borrarTodo(app)
}
