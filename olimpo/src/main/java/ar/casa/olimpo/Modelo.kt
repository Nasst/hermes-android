package ar.casa.olimpo

import kotlinx.serialization.json.*

// Lógica pura de Olimpo: sin Android, cubierta por tests JVM.

fun JsonObject.txt(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
fun JsonObject.lista(k: String): List<JsonObject> = (this[k] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

fun prettyJson(e: JsonElement): String = Json { prettyPrint = true; ignoreUnknownKeys = true }
    .encodeToString(JsonElement.serializer(), e)

/** Convierte cualquier valor JSON en texto legible, sin asumir su forma. */
fun valorLegible(e: JsonElement?): String = when (e) {
    null, JsonNull -> "—"
    is JsonPrimitive -> if (e.isString) e.content else e.content
    is JsonArray -> e.joinToString("\n") { "• ${valorLegible(it)}" }
    is JsonObject -> e.entries.joinToString("\n") { (k, v) -> "$k: ${valorLegible(v)}" }
}

enum class TipoTarjeta { PERMISO, ACCIONES, ENTORNO, DESCONOCIDO }

data class EvaluacionTarjeta(val conocida: Boolean, val completa: Boolean, val motivo: String?)

fun tipoTarjeta(card: JsonObject): TipoTarjeta = when (card.txt("tipo")) {
    "permiso" -> TipoTarjeta.PERMISO
    "acciones" -> TipoTarjeta.ACCIONES
    "entorno" -> TipoTarjeta.ENTORNO
    else -> TipoTarjeta.DESCONOCIDO
}

/** ¿Podemos mostrar la tarjeta completa con esta versión? Si no, no se puede aprobar. */
fun evaluarTarjeta(card: JsonObject): EvaluacionTarjeta {
    val tipo = tipoTarjeta(card)
    val datos = card["datos"] as? JsonObject
    val base = card.txt("id") != null && card.txt("tipo") != null && card.txt("estado") != null &&
        card.txt("titulo") != null && card.txt("creada_en") != null && datos != null
    if (!base) return EvaluacionTarjeta(tipo != TipoTarjeta.DESCONOCIDO, false, "faltan_campos")
    if (tipo == TipoTarjeta.DESCONOCIDO) return EvaluacionTarjeta(false, false, "tipo_desconocido")
    val completa = when (tipo) {
        TipoTarjeta.PERMISO -> datos.txt("operacion") != null && datos["alcance"] is JsonObject &&
            datos.txt("desde") != null && datos.txt("hasta") != null
        TipoTarjeta.ACCIONES -> datos.txt("accion_id") != null && datos.txt("operacion") != null &&
            datos.txt("resumen") != null
        TipoTarjeta.ENTORNO -> datos.txt("tipo_agente") != null && datos.txt("prompt") != null
        else -> false
    }
    return EvaluacionTarjeta(true, completa, if (completa) null else "faltan_campos")
}

fun puedeAprobar(card: JsonObject): Boolean = card.txt("estado") == "pendiente" && evaluarTarjeta(card).completa
fun puedeRechazar(card: JsonObject): Boolean = card.txt("estado") == "pendiente"

fun motivoTexto(card: JsonObject): String? = card.obj("motivo_asistente")?.txt("texto")?.takeIf { it.isNotBlank() }

fun resumenTarjeta(card: JsonObject): String {
    val d = card.obj("datos")
    val texto = d?.txt("resumen")?.takeIf { it.isNotBlank() }
        ?: d?.txt("prompt")?.lineSequence()?.firstOrNull { it.isNotBlank() }
        ?: card.txt("titulo")
        ?: card.txt("id")
        ?: ""
    return texto.trim()
}

/** Campos de datos tal como vienen de la API, sin filtrar por herramienta. */
fun camposDatos(datos: JsonObject?): List<Pair<String, String>> =
    datos?.entries?.map { (k, v) -> k to valorLegible(v) }.orEmpty()

// ---- SSE

data class EventoSse(val id: Long?, val evento: String, val data: JsonObject?, val dataTexto: String)

/** Parser incremental de text/event-stream. */
class LectorSse {
    private var id: Long? = null
    private var evento: String? = null
    private val datos = StringBuilder()

    fun linea(cruda: String): EventoSse? {
        val l = cruda.trimEnd('\r')
        if (l.isEmpty()) {
            if (evento == null && datos.isEmpty()) {
                id = null
                return null
            }
            val texto = datos.toString()
            val ev = EventoSse(
                id = id,
                evento = evento ?: "message",
                data = runCatching { Json.parseToJsonElement(texto) as? JsonObject }.getOrNull(),
                dataTexto = texto,
            )
            id = null
            evento = null
            datos.clear()
            return ev
        }
        if (l.startsWith(":")) return null
        val corte = l.indexOf(':')
        val campo = if (corte < 0) l else l.substring(0, corte)
        var valor = if (corte < 0) "" else l.substring(corte + 1)
        if (valor.startsWith(" ")) valor = valor.substring(1)
        when (campo) {
            "id" -> id = valor.toLongOrNull()
            "event" -> evento = valor
            "data" -> {
                if (datos.isNotEmpty()) datos.append('\n')
                datos.append(valor)
            }
        }
        return null
    }
}

// ---- Estado y eventos

data class EstadoDatos(
    val tarjetas: Map<String, JsonObject> = emptyMap(),
    val permisos: Map<String, JsonObject> = emptyMap(),
    val acciones: Map<String, JsonObject> = emptyMap(),
    val ultimoSeq: Long = 0,
    val necesitaRefresco: Boolean = false,
    val eventosDesconocidos: Set<String> = emptySet(),
) {
    val pendientes: List<JsonObject>
        get() = tarjetas.values.filter { it.txt("estado") == "pendiente" }
            .sortedWith(compareBy<JsonObject> { it.txt("creada_en").orEmpty() }.thenBy { it.txt("id").orEmpty() })

    val permisosVigentes: List<JsonObject>
        get() = permisos.values.filter { it.txt("estado_efectivo") in setOf("vigente", "programado") }
            .sortedWith(compareBy<JsonObject> { it.txt("operacion").orEmpty() }.thenBy { it.txt("creado_en").orEmpty() })

    val listaAcciones: List<JsonObject>
        get() = acciones.values.sortedWith(
            compareByDescending<JsonObject> { it.txt("creado_en") ?: it.txt("creada_en") ?: "" }
                .thenByDescending { it.txt("id") ?: it.txt("accion_id") ?: "" }
        )
}

fun estadoDesdeSnapshot(json: JsonObject): EstadoDatos {
    val tarjetas = json.lista("tarjetas").mapNotNull { c -> c.txt("id")?.let { it to c } }.toMap()
    val permisos = json.lista("permisos").mapNotNull { p -> p.txt("id")?.let { it to p } }.toMap()
    val acciones = json.lista("acciones").mapNotNull { a -> a.txt("id")?.let { it to a } }.toMap()
    val seq = json["ultimo_seq"]?.jsonPrimitive?.longOrNull ?: 0L
    return EstadoDatos(tarjetas, permisos, acciones, seq)
}

fun aplicarEvento(estado: EstadoDatos, ev: EventoSse): EstadoDatos {
    val seq = ev.id ?: ev.data?.get("seq")?.jsonPrimitive?.longOrNull
    if (ev.evento == "resync") {
        return estado.copy(ultimoSeq = maxOf(estado.ultimoSeq, seq ?: estado.ultimoSeq), necesitaRefresco = true)
    }
    if (seq != null && seq <= estado.ultimoSeq) return estado
    val base = if (seq != null) estado.copy(ultimoSeq = seq) else estado
    val payload = ev.data
    return when (ev.evento) {
        "tarjeta.creada", "tarjeta.decidida", "tarjeta.vencida", "tarjeta.consumida", "tarjeta.actualizada" -> {
            val id = payload?.txt("id")
            if (payload == null || id == null) base.copy(necesitaRefresco = true)
            else base.copy(tarjetas = base.tarjetas + (id to payload))
        }
        "permiso.creado", "permiso.revocado", "permiso.actualizado" -> {
            val id = payload?.txt("id")
            if (payload == null || id == null) base.copy(necesitaRefresco = true)
            else base.copy(permisos = base.permisos + (id to payload))
        }
        else -> {
            // accion.*, mensaje.encolado, sesion.* o eventos nuevos: refrescamos el snapshot sin fallar.
            val conocidosSinMerge = ev.evento.startsWith("accion.") || ev.evento.startsWith("sesion.") || ev.evento == "mensaje.encolado"
            val desconocidos = if (conocidosSinMerge) base.eventosDesconocidos
            else (base.eventosDesconocidos + ev.evento).let { if (it.size > 60) it.toList().takeLast(60).toSet() else it }
            base.copy(necesitaRefresco = true, eventosDesconocidos = desconocidos)
        }
    }
}

fun debeNotificar(card: JsonObject, notificadas: Set<String>): Boolean {
    val id = card.txt("id") ?: return false
    return card.txt("estado") == "pendiente" && id !in notificadas
}

fun permisoActivo(p: JsonObject): Boolean = p.txt("estado_efectivo") in setOf("vigente", "programado")
