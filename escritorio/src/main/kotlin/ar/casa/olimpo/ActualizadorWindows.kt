package ar.casa.olimpo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.ZipInputStream
import kotlin.io.path.*

/** Lo que dice el archivo firmado de cada versión. */
data class Publicada(val version: String, val archivo: String, val sha256: String)

/** Lee [json] sólo si [firma] (Ed25519) corresponde a la clave pública; si no, falla. */
fun leerPublicada(json: ByteArray, firma: String, clavePublica: String): Publicada {
    val clave = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(clavePublica)))
    val vale = runCatching {
        Signature.getInstance("Ed25519").run {
            initVerify(clave)
            update(json)
            verify(Base64.getDecoder().decode(firma.trim()))
        }
    }.getOrDefault(false)
    if (!vale) throw IOException("la firma de la versión no es válida")
    val o = Json.parseToJsonElement(json.decodeToString()).jsonObject
    fun campo(n: String) = o[n]?.jsonPrimitive?.contentOrNull ?: throw IOException("a la versión le falta «$n»")
    return Publicada(campo("version"), campo("archivo"), campo("sha256"))
}

/** Las publicaciones más nuevas que [actual], la mayor primero, con la dirección de cada archivo. */
fun elegirPublicacion(lista: JsonArray, actual: String): Pair<String, Map<String, String>>? = lista.filterIsInstance<JsonObject>()
    .filter { it.txt("draft") != "true" && it.txt("prerelease") != "true" }
    .mapNotNull { p ->
        val version = p.txt("tag_name")?.takeIf { it.startsWith("olimpo-v") }?.removePrefix("olimpo-v") ?: return@mapNotNull null
        if (!esMasNueva(version, actual)) return@mapNotNull null
        val archivos = p.lista("assets").mapNotNull { a -> a.txt("name")?.let { n -> a.txt("browser_download_url")?.let { n to it } } }.toMap()
        // Mientras se está publicando falta alguno: se espera a la próxima vuelta.
        if (MANIFIESTO in archivos && "$MANIFIESTO.firma" in archivos) version to archivos else null
    }
    .sortedWith { a, b -> if (esMasNueva(a.first, b.first)) -1 else 1 }
    .firstOrNull()

const val MANIFIESTO = "olimpo-windows.json"

/** Extrae sin dejar que ningún archivo caiga fuera de [destino]. */
fun extraer(zip: InputStream, destino: Path) {
    val base = destino.toAbsolutePath().normalize()
    ZipInputStream(zip).use { z ->
        while (true) {
            val e = z.nextEntry ?: break
            val a = base.resolve(e.name.replace('\\', '/')).normalize()
            if (!a.startsWith(base)) throw IOException("el archivo de la versión no es válido")
            if (e.isDirectory) a.createDirectories() else {
                a.parent.createDirectories()
                a.outputStream().use(z::copyTo)
            }
        }
    }
}

/** Baja la versión nueva al lado de la instalada y, al aplicarla, un script las intercambia con la app cerrada. */
class ActualizadorWindows(
    private val instalada: Path,
    private val datos: Path,
    private val actual: String,
    private val publicaciones: String,
    private val clavePublica: String,
    private val salir: () -> Unit,
) : Actualizador {
    override var novedad by mutableStateOf<Novedad>(Novedad.Nada)
        private set
    private val nueva = instalada.resolveSibling("${instalada.name}.nueva")
    private val lista = nueva / ".version"
    private val http by lazy { OkHttpClient() }

    private fun <T> traer(url: String, leer: (InputStream) -> T): T =
        http.newCall(Request.Builder().url(url).header("User-Agent", "Olimpo").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            leer(r.body?.byteStream() ?: throw IOException("sin cuerpo"))
        }

    override suspend fun buscar() {
        if (novedad is Novedad.Buscando || novedad is Novedad.Bajando) return
        val antes = novedad
        if (antes !is Novedad.Lista) novedad = Novedad.Buscando
        novedad = try {
            withContext(Dispatchers.IO) { bajarSiHay { withContext(Dispatchers.Main) { novedad = Novedad.Bajando(it) } } } ?: Novedad.AlDia
        } catch (e: CancellationException) {
            novedad = antes // si no, quedaría «buscando» para siempre
            throw e
        } catch (e: Exception) {
            antes as? Novedad.Lista ?: Novedad.Fallo(e.message ?: "—")
        }
    }

    private suspend fun bajarSiHay(alBajar: suspend (String) -> Unit): Novedad.Lista? {
        val publicadas = Json.parseToJsonElement(traer(publicaciones) { it.readBytes().decodeToString() }) as? JsonArray ?: throw IOException("respuesta rara")
        val (version, archivos) = elegirPublicacion(publicadas, actual) ?: return null
        if ((datos / "version-fallida").leerSiExiste() == version) throw IOException("la versión $version no abrió en este equipo")
        if (lista.leerSiExiste() == version) return Novedad.Lista(version)
        val json = traer(archivos.getValue(MANIFIESTO)) { it.readBytes() }
        val p = leerPublicada(json, traer(archivos.getValue("$MANIFIESTO.firma")) { it.readBytes().decodeToString() }, clavePublica)
        if (p.version != version) throw IOException("la versión firmada no coincide")
        alBajar(version)
        val zip = instalada.resolveSibling("${instalada.name}.zip")
        try {
            traer(archivos[p.archivo] ?: throw IOException("falta ${p.archivo}")) { de -> zip.outputStream().use(de::copyTo) }
            if (sha256(zip) != p.sha256.lowercase()) throw IOException("la descarga llegó dañada")
            nueva.toFile().deleteRecursively()
            zip.inputStream().use { extraer(it.buffered(), nueva) }
            if (!(nueva / "Olimpo.exe").exists()) throw IOException("a la versión le falta Olimpo.exe")
            lista.writeText(version)
        } finally {
            zip.deleteIfExists()
        }
        return Novedad.Lista(version)
    }

    override fun aplicar() {
        val version = (novedad as? Novedad.Lista)?.version ?: return
        val script = datos / "actualizar.ps1"
        script.writeBytes(javaClass.getResourceAsStream("/actualizar.ps1")!!.use { it.readBytes() })
        ProcessBuilder(
            Path(System.getenv("SystemRoot") ?: "C:\\Windows").resolve("System32\\WindowsPowerShell\\v1.0\\powershell.exe").toString(),
            "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-File", script.toString(),
            "-Id", ProcessHandle.current().pid().toString(), "-Instalada", instalada.toString(), "-Nueva", nueva.toString(),
            "-Datos", datos.toString(), "-Version", version,
        ).directory(datos.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        salir()
    }

    companion object {
        /** Avisa al script que esta versión abrió bien. */
        fun confirmarArranque(datos: Path) {
            (datos / "actualizando").deleteIfExists()
        }

        /** Nulo si no corre instalada (por ejemplo, desde Gradle). */
        fun crear(datos: Path, salir: () -> Unit): ActualizadorWindows? {
            val exe = System.getProperty("jpackage.app-path")?.let(::Path) ?: return null
            fun dato(n: String) = System.getProperty("olimpo.$n")?.ifBlank { null }
            return ActualizadorWindows(exe.parent, datos, dato("version") ?: return null, dato("publicaciones") ?: return null, dato("firma") ?: return null, salir)
        }
    }
}

private fun Path.leerSiExiste(): String? = if (exists()) readText().trim() else null

private fun sha256(archivo: Path): String {
    val h = MessageDigest.getInstance("SHA-256")
    archivo.inputStream().use { de ->
        val b = ByteArray(1 shl 16)
        while (true) { val n = de.read(b); if (n < 0) break; h.update(b, 0, n) }
    }
    return h.digest().toHexString()
}
