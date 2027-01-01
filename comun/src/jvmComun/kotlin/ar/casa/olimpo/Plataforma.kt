package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import java.io.File

/** Lo que cada sistema hace a su manera. */
interface Plataforma {
    val version: String
    val actualizador: Actualizador? get() = null

    fun leer(clave: String): String?
    /** Un valor nulo borra la clave. */
    fun guardar(vararg valores: Pair<String, String?>)

    fun leerToken(): String?
    fun guardarToken(token: String)
    fun borrarToken()

    /** Huella, cara o PIN antes de tocar un secreto. Falso si la persona canceló. */
    suspend fun confirmarIdentidad(): Boolean

    /** Falla si no hay micrófono o no se puede usar. */
    fun abrirMicrofono(): Microfono

    /** Donde quedan las copias para abrir o compartir; el sistema las puede borrar. */
    val carpetaTemporal: File
    /** Con el programa que corresponda. Falla si no hay ninguno. */
    fun abrirArchivo(archivo: File, tipo: String)
    /** Copia a Descargas y devuelve con qué nombre quedó. */
    fun guardarEnDescargas(archivo: File, tipo: String): String
    /** Nulo si el sistema no tiene un menú para compartir. */
    val compartir: ((File, String) -> Unit)? get() = null

    /** Cambió si hay que seguir conectado con la app cerrada. */
    fun ajustarSegundoPlano()

    fun avisarTarjeta(card: JsonObject)
    /** Cada charla tiene su aviso: uno nuevo reemplaza al anterior de la misma. */
    fun avisarRespuesta(charla: String, texto: String, titulo: String)
    /** Ya se está viendo esa charla. */
    fun cancelarRespuesta(charla: String) {}
    fun avisarSecreto(texto: String)
    fun cancelarTarjeta(id: String)
    fun borrarAvisos()
}

/**
 * Carga todos los textos por adelantado. Compose Resources 1.13.0 puede bloquear para siempre el hilo
 * principal si dibuja un texto todavía sin cargar desde una corrutina `Unconfined` o `Main.immediate`.
 */
@OptIn(ExperimentalResourceApi::class)
fun cargarTextos() = runBlocking(Dispatchers.Default) {
    Res.allStringResources.values.forEach { launch { getString(it) } }
    Res.allPluralStringResources.values.forEach { launch { getPluralString(it, 1) } }
}

/** Texto traducido, fuera de las pantallas. */
fun tx(texto: StringResource, vararg valores: Any): String = runBlocking { getString(texto, *valores) }
