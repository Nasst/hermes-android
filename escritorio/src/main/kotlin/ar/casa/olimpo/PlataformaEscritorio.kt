package ar.casa.olimpo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.TrayState
import ar.casa.olimpo.recursos.*
import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.KnownFolders
import com.sun.jna.platform.win32.Shell32Util
import kotlinx.serialization.json.JsonObject
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Properties
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import kotlin.io.path.*

/** A dónde lleva tocar el último aviso. */
sealed interface Destino {
    data class Tarjeta(val id: String) : Destino
    data object Chat : Destino
    data object App : Destino
}

class PlataformaEscritorio(private val carpeta: Path) : Plataforma {
    override val version: String = System.getProperty("olimpo.version") ?: "—"
    override var actualizador by mutableStateOf<Actualizador?>(null)
    val bandeja = TrayState()
    var ultimoAviso: Destino? = null
    var enBandeja by mutableStateOf(false)
        private set

    private val archivo = carpeta / "ajustes.properties"
    private val archivoToken = carpeta / "token"
    private val valores = Properties().apply { if (archivo.exists()) archivo.reader().use(::load) }

    override fun leer(clave: String): String? = valores.getProperty(clave)

    override fun guardar(vararg valores: Pair<String, String?>) {
        valores.forEach { (k, v) -> if (v == null) this.valores.remove(k) else this.valores.setProperty(k, v) }
        val nuevo = carpeta / "ajustes.nuevo"
        nuevo.writer().use { this.valores.store(it, null) }
        Files.move(nuevo, archivo, ATOMIC_MOVE, REPLACE_EXISTING)
    }

    // Cifrado de Windows (DPAPI): sólo lo abre este usuario en este equipo. En otro sistema falla y no se guarda.
    override fun leerToken(): String? =
        if (archivoToken.exists()) Crypt32Util.cryptUnprotectData(archivoToken.readBytes()).decodeToString() else null

    override fun guardarToken(token: String) = archivoToken.writeBytes(Crypt32Util.cryptProtectData(token.encodeToByteArray()))

    override fun borrarToken() {
        archivoToken.deleteIfExists()
    }

    override fun ajustarSegundoPlano() {
        enBandeja = Nucleo.configurado && Nucleo.segundoPlano
    }

    override fun avisarTarjeta(card: JsonObject) {
        val id = card.txt("id") ?: return
        avisar(Destino.Tarjeta(id), tx(Res.string.notif_titulo), resumenTarjeta(card).ifBlank { card.txt("titulo").orEmpty() })
    }

    override fun avisarRespuesta(charla: String, texto: String, titulo: String) = avisar(Destino.Chat, titulo, Markdown.plano(texto))

    override fun avisarSecreto(texto: String) = avisar(Destino.App, tx(Res.string.notif_secreto), texto)

    // Windows ya pidió la clave al entrar; acá no se vuelve a pedir.
    override suspend fun confirmarIdentidad() = true

    override fun abrirMicrofono(): Microfono {
        val formato = AudioFormat(DICTADO_HZ.toFloat(), 16, 1, true, false)
        val linea = AudioSystem.getTargetDataLine(formato)
        linea.open(formato, DICTADO_HZ * 2)
        linea.start()
        return object : Microfono {
            override fun leer(destino: ByteArray) = linea.read(destino, 0, destino.size)
            override fun close() = linea.close()
        }
    }

    override val carpetaTemporal: File = (carpeta / "archivos").toFile()

    override fun abrirArchivo(archivo: File, tipo: String) {
        deInternet(archivo)
        try {
            Desktop.getDesktop().open(archivo)
        } catch (_: IOException) {
            error(tx(Res.string.archivo_sin_programa))
        }
    }

    override fun guardarEnDescargas(archivo: File, tipo: String): String {
        val descargas = File(Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Downloads))
        val destino = nombreLibre(descargas, archivo.name)
        archivo.copyTo(destino)
        deInternet(destino)
        return destino.name
    }

    /** La marca que pone un navegador: Office abre protegido y Windows avisa antes de ejecutar. */
    private fun deInternet(archivo: File) {
        runCatching { File(archivo.path + ":Zone.Identifier").writeText("[ZoneTransfer]\r\nZoneId=3\r\n") }
    }

    private fun avisar(destino: Destino, titulo: String, texto: String) {
        ultimoAviso = destino
        bandeja.sendNotification(Notification(titulo, texto.replace('\n', ' ').take(200)))
    }

    override fun cancelarTarjeta(id: String) {
        if (ultimoAviso == Destino.Tarjeta(id)) ultimoAviso = null
    }

    override fun borrarAvisos() {
        ultimoAviso = null
    }
}
