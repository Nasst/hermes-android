package ar.casa.olimpo

import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.serialization.json.*

// Los despertadores de Atenea, sin pantalla: cubierto por tests JVM. Los crea y los cambia ella; acá se miran, se pausan y se borran.

data class Condicion(val campo: String, val exacto: Boolean, val valores: List<String>)
data class VezQueSono(val cuando: String?, val estado: String, val resultado: String?)
data class Despertador(
    val id: String,
    val nombre: String,
    val nota: String,
    val estado: String,
    /** Nulo: suena con un mail. */
    val cuando: String?,
    val repite: String?,
    val filtro: List<Condicion>,
    val unaVez: Boolean,
    val proxima: String?,
    val charla: String?,
    /** Por qué se pausó solo o no puede mirar los mails. */
    val problema: String?,
    val ultimas: List<VezQueSono>,
) {
    val porMail: Boolean get() = cuando == null
}

/** Lo que contó o no pudo hacer al sonar. [seq] crece siempre: se recuerda hasta cuál se mostró. */
data class AvisoDespertador(val seq: Long, val charla: String, val nombre: String, val texto: String, val fallo: Boolean)
data class EstadoDespertadores(val activos: Int, val avisos: List<AvisoDespertador>) {
    /** Del más viejo al más nuevo. Nulo: este equipo nunca miró, y lo de antes ya es historia. */
    fun sinVer(visto: Long?): List<AvisoDespertador> = if (visto == null) emptyList() else avisos.filter { it.seq > visto }.sortedBy { it.seq }
    val ultimo: Long get() = avisos.maxOfOrNull { it.seq } ?: 0L
}

fun estadoDespertadores(j: JsonObject?): EstadoDespertadores? = j?.let {
    EstadoDespertadores(
        (it["activos"] as? JsonPrimitive)?.intOrNull ?: 0,
        it.lista("avisos").mapNotNull { a ->
            AvisoDespertador(a.seq(), a.txt("sesion_id") ?: return@mapNotNull null, a.txt("nombre").orEmpty(), a.txt("texto").orEmpty(), a.txt("estado") == "fallo")
        },
    )
}

private fun textos(a: JsonElement?): List<String>? = (a as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

fun despertadorDe(j: JsonObject): Despertador? {
    val hora = j.obj("hora")
    val mail = j.obj("mail")
    return Despertador(
        j.txt("id") ?: return null, j.txt("nombre").orEmpty(), j.txt("nota").orEmpty(), j.txt("estado").orEmpty(),
        hora?.txt("cuando"), hora?.txt("repite"),
        mail?.lista("filtro").orEmpty().map { Condicion(it.txt("campo").orEmpty(), it["es"] != null, textos(it["es"]) ?: textos(it["contiene"]).orEmpty()) },
        unaVez = if (mail != null) (mail["una_vez"] as? JsonPrimitive)?.booleanOrNull == true else hora?.txt("repite") == null,
        j.txt("proxima"), j.txt("charla_id"), j.txt("frenado") ?: j.txt("problema"),
        j.lista("ultimas").map { VezQueSono(it.txt("cuando"), it.txt("estado").orEmpty(), it.txt("resultado")?.takeIf(String::isNotBlank)) },
    )
}

sealed interface Repeticion {
    data class Horas(val cada: Int) : Repeticion
    data object Diaria : Repeticion
    /** Del 1, lunes, al 7. Vacío: el mismo día de la semana que la primera vez. */
    data class Semanal(val dias: List<Int>) : Repeticion
    data object Mensual : Repeticion
    /** Una regla que no se sabe decir en pocas palabras: se muestra sólo la próxima vez. */
    data object Otra : Repeticion
}

private val DIAS_REGLA = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

/** Una regla RRULE. Lo que no entiende entero es [Repeticion.Otra]: mejor no decirlo que decirlo mal. */
fun repeticionDe(regla: String): Repeticion {
    val partes = regla.split(";").filter { it.isNotBlank() }.associate { it.substringBefore("=") to it.substringAfter("=") }
    val cada = partes["INTERVAL"]?.toIntOrNull() ?: 1
    val otras = partes.keys - setOf("FREQ", "INTERVAL", "UNTIL", "COUNT", "WKST")
    val dias = partes["BYDAY"]?.split(",")?.map { DIAS_REGLA.indexOf(it) + 1 }
    return when {
        partes["FREQ"] == "HOURLY" && otras.isEmpty() -> Repeticion.Horas(cada)
        cada != 1 -> Repeticion.Otra
        partes["FREQ"] == "DAILY" && otras.isEmpty() -> Repeticion.Diaria
        partes["FREQ"] in setOf("WEEKLY", "DAILY") && otras == setOf("BYDAY") && dias != null && 0 !in dias ->
            if (dias.size == 7) Repeticion.Diaria else Repeticion.Semanal(dias.sorted())
        partes["FREQ"] == "WEEKLY" && otras.isEmpty() -> Repeticion.Semanal(emptyList())
        partes["FREQ"] == "MONTHLY" && otras.isEmpty() -> Repeticion.Mensual
        else -> Repeticion.Otra
    }
}

/** La hora que eligió Santiago viene sin zona: es la de su reloj. */
internal fun conZona(cuando: String, zona: ZoneId = ZoneId.systemDefault()): String =
    runCatching { LocalDateTime.parse(cuando).atZone(zona).toOffsetDateTime().toString() }.getOrDefault(cuando)

internal fun enLista(cosas: List<String>, y: String): String =
    (if (cosas.size < 2) cosas.joinToString() else "${cosas.dropLast(1).joinToString()} $y ${cosas.last()}").replaceFirstChar(Char::uppercase)

/** El nombre, si ese aviso del gateway es de un despertador. */
internal fun despertadorDelAviso(texto: String?): String? =
    texto?.removePrefix("[Aviso del gateway] ")?.takeIf { it.startsWith("{") }?.let(::sobre)?.txt("despertador")
