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

/** ¿La tarjeta trae todos los datos que sabemos interpretar? (Si no, se avisa pero no se bloquea la decisión.) */
fun evaluarTarjeta(card: JsonObject): EvaluacionTarjeta {
    val tipo = tipoTarjeta(card)
    val datos = card["datos"] as? JsonObject
    val base = card.txt("id") != null && card.txt("tipo") != null && card.txt("estado") != null &&
        card.txt("titulo") != null && card.txt("creada_en") != null && datos != null
    if (!base) return EvaluacionTarjeta(tipo != TipoTarjeta.DESCONOCIDO, false, "faltan_campos")
    if (tipo == TipoTarjeta.DESCONOCIDO) return EvaluacionTarjeta(false, false, "tipo_desconocido")
    val completa = when (tipo) {
        TipoTarjeta.PERMISO -> {
            val fechasCompletas = datos.txt("desde") != null && datos.txt("hasta") != null
            // En permisos de lectura desde/hasta pueden venir nulos: vale la vigencia por defecto desde que se aprueba.
            val vigenciaPorDefecto = segundosVigenciaPorDefecto(datos) != null
            datos.txt("operacion") != null && datos["alcance"] is JsonObject && (fechasCompletas || vigenciaPorDefecto)
        }
        TipoTarjeta.ACCIONES -> datos.txt("accion_id") != null && datos.txt("operacion") != null &&
            datos.txt("resumen") != null
        TipoTarjeta.ENTORNO -> datos.txt("tipo_agente") != null && datos.txt("prompt") != null
        else -> false
    }
    return EvaluacionTarjeta(true, completa, if (completa) null else "faltan_campos")
}

// Criterio nuevo: es una app personal y el riesgo lo decide Santiago.
// La app informa con avisos, pero no bloquea: una tarjeta pendiente siempre se puede aprobar.
fun puedeAprobar(card: JsonObject): Boolean = card.txt("estado") == "pendiente"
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

/** `data` es el contenido del evento, ya sin el sobre `{seq, tipo, ts, payload}` de Olimpo. */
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
                data = runCatching { Json.parseToJsonElement(texto) as? JsonObject }.getOrNull()?.let { it.obj("payload") ?: it },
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
    val charlas: List<Charla> = emptyList(),
    /** Id del token con el que este equipo se conecta. */
    val appId: String? = null,
    val secretos: EstadoSecretos = EstadoSecretos(),
    val agenda: EstadoAgenda = EstadoAgenda(),
    val mail: EstadoMail = EstadoMail(),
    val whatsapp: EstadoWhatsapp = EstadoWhatsapp(),
    val teseo: EstadoTeseo = EstadoTeseo(),
    /** El servidor sabe pasar voz a texto y tiene con qué. */
    val dictado: Boolean = false,
    val archivos: EstadoArchivos? = null,
    /** Nulo: ese Olimpo todavía no los tiene. */
    val despertadores: EstadoDespertadores? = null,
    /** Olimpo es anterior a lo que necesita esta app. */
    val servidorViejo: Boolean = false,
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

/** Subirlo cuando la app use algo que un Olimpo anterior no tiene (`VERSION_API` en el servidor). */
const val API_MINIMA = 3L

/** Si el asistente puede usar el calendario y las tareas. Con [clave], las apps de la persona pueden entrar. */
data class EstadoAgenda(val disponible: Boolean = false, val calendario: Boolean = false, val tareas: Boolean = false, val clave: Boolean = false, val usuario: String = "", val puerto: Int? = null)

/** [completo]: están la dirección y la clave. Sin eso no se puede prender. */
data class EstadoMail(val prendido: Boolean = false, val completo: Boolean = false)

/** Lo que ve Atenea de WhatsApp. [disponible]: esta instalación lo tiene. */
data class EstadoWhatsapp(val disponible: Boolean = false, val prendido: Boolean = false)

fun estadoWhatsapp(json: JsonObject?) = EstadoWhatsapp(json?.txt("disponible") == "true", json?.txt("prendido") == "true")

/** Cómo está la conexión en este momento. [codigo]: el que hay que escribir en el celular para vincularlo. */
data class VinculoWhatsapp(val estado: String, val codigo: String?, val error: String?, val chats: Int, val mensajes: Int) {
    val vinculado: Boolean get() = estado in setOf("conectado", "sincronizando", "sin_conexion")
}

fun vinculoWhatsapp(json: JsonObject) = VinculoWhatsapp(
    json.txt("estado").orEmpty(), json.txt("codigo"), json.txt("error"), json.txt("chats")?.toIntOrNull() ?: 0, json.txt("mensajes")?.toIntOrNull() ?: 0,
)

fun estadoMail(json: JsonObject?) = EstadoMail(json?.txt("prendido") == "true", json?.txt("completo") == "true")

/** Dónde encuentran las apps el calendario: en el mismo equipo que Olimpo, por su propio puerto. */
fun direccionAgenda(servidor: String, puerto: Int?): String? {
    val (esquema, equipo) = Regex("(https?)://([^/:@]+)([:/].*)?").matchEntire(servidor)?.destructured ?: return null
    if (puerto == null) return null
    return if (equipo == "127.0.0.1" || equipo == "localhost") "http://127.0.0.1:$puerto" else "$esquema://$equipo:$puerto"
}

fun estadoAgenda(json: JsonObject?) = EstadoAgenda(
    json?.txt("disponible") == "true", json?.txt("calendario") == "true", json?.txt("tareas") == "true", json?.txt("clave") == "true",
    json?.txt("usuario").orEmpty(), json?.txt("puerto")?.toIntOrNull(),
)

data class CambioSecreto(val seq: Long, val nombre: String, val borrado: Boolean, val appId: String?, val por: String?)

/** Qué puede hacer este equipo con los secretos y cuáles necesita Olimpo y no tiene. Nunca hay valores. */
data class EstadoSecretos(val puede: Boolean = false, val faltan: List<String> = emptyList(), val opcionales: List<String> = emptyList(), val cambio: CambioSecreto? = null)

private fun JsonObject?.textos(clave: String): List<String> =
    (this?.get(clave) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

private fun estadoSecretos(json: JsonObject?): EstadoSecretos {
    val c = json?.obj("ultimo_cambio")
    val seq = c?.get("seq")?.jsonPrimitive?.longOrNull
    val nombre = c?.txt("nombre")
    return EstadoSecretos(
        puede = json?.txt("puede") == "true",
        faltan = json.textos("faltan"),
        opcionales = json.textos("opcionales"),
        cambio = if (seq != null && nombre != null) CambioSecreto(seq, nombre, c.txt("tipo") == "secreto.borrado", c.txt("app_id"), c.txt("por")) else null,
    )
}

/** El último cambio, si lo hizo otro equipo y acá todavía no se vio. La primera vez no se avisa. */
fun cambioAjenoSinVer(estado: EstadoDatos, visto: Long?): CambioSecreto? =
    estado.secretos.cambio?.takeIf { visto != null && it.seq != visto && it.appId != estado.appId }

fun estadoDesdeSnapshot(json: JsonObject): EstadoDatos {
    val tarjetas = json.lista("tarjetas").mapNotNull { c -> c.txt("id")?.let { it to c } }.toMap()
    val permisos = json.lista("permisos").mapNotNull { p -> p.txt("id")?.let { it to p } }.toMap()
    val acciones = json.lista("acciones").mapNotNull { a -> a.txt("id")?.let { it to a } }.toMap()
    val seq = json["ultimo_seq"]?.jsonPrimitive?.longOrNull ?: 0L
    val teseo = estadoTeseo(json.obj("teseo"))
    return EstadoDatos(tarjetas, permisos, acciones, seq, charlas = charlasDe(json, teseo.tareas), teseo = teseo,
        appId = json.txt("app_id"), secretos = estadoSecretos(json.obj("secretos")), agenda = estadoAgenda(json.obj("agenda")), mail = estadoMail(json.obj("mail")),
        whatsapp = estadoWhatsapp(json.obj("whatsapp")),
        dictado = (json["dictado"] as? JsonPrimitive)?.booleanOrNull == true, archivos = estadoArchivos(json.obj("archivos")),
        despertadores = estadoDespertadores(json.obj("despertadores")),
        servidorViejo = (json["api"]?.jsonPrimitive?.longOrNull ?: 0L) < API_MINIMA)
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
        // El chat se actualiza aparte y no cambia nada de este estado.
        "sesion.entry", "sesion.mensaje", "sesion.estado", "sesion.abortar", "modelo.uso" -> base
        else -> {
            // accion.*, secreto.*, mensaje.encolado o eventos nuevos: refrescamos el snapshot sin fallar.
            val conocidosSinMerge = ev.evento.startsWith("accion.") || ev.evento.startsWith("sesion.") || ev.evento.startsWith("secreto.") || ev.evento.startsWith("memoria.") || ev.evento.startsWith("agenda.") || ev.evento.startsWith("mail.") || ev.evento.startsWith("whatsapp.") || ev.evento.startsWith("teseo.") || ev.evento.startsWith("audio.") || ev.evento.startsWith("dictado.") || ev.evento.startsWith("archivo.") || ev.evento.startsWith("despertador.") || ev.evento == "mensaje.encolado"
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

// ---- Permisos: vigencia por defecto, origen de fábrica y sin vencimiento

/** Vencimiento lejano de Olimpo (año 2999); en hora local -03 puede caer el 31/12/2998. */
const val ANIO_SIN_VENCIMIENTO = 2998

fun esSinVencimiento(iso: String?, zona: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean {
    val instante = parsearFecha(iso) ?: return false
    return instante.atZone(zona).year >= ANIO_SIN_VENCIMIENTO
}

enum class UnidadDuracion { SEGUNDOS, MINUTOS, HORAS, DIAS }
data class DuracionLegible(val cantidad: Long, val unidad: UnidadDuracion)

/** Convierte la vigencia por defecto en una duración legible (1800 -> 30 minutos). */
fun duracionLegible(segundos: Long?): DuracionLegible? {
    if (segundos == null || segundos <= 0) return null
    return when {
        segundos % 86400 == 0L -> DuracionLegible(segundos / 86400, UnidadDuracion.DIAS)
        segundos % 3600 == 0L -> DuracionLegible(segundos / 3600, UnidadDuracion.HORAS)
        segundos % 60 == 0L -> DuracionLegible(segundos / 60, UnidadDuracion.MINUTOS)
        else -> DuracionLegible(segundos, UnidadDuracion.SEGUNDOS)
    }
}

fun segundosVigenciaPorDefecto(datos: JsonObject?): Long? {
    val prim = datos?.get("vigencia_por_defecto_seg") as? JsonPrimitive ?: return null
    val segundos = if (prim.isString) prim.contentOrNull?.toLongOrNull() else prim.longOrNull
    return segundos?.takeIf { it > 0 }
}

fun esOrigenDeFabrica(origen: String?): Boolean = origen == "tipo_agente"

// ---- Detalle de tarjeta: contenido, orden, avisos y texto completo

enum class CategoriaOperacion { CORREO, PAGO, OTRA }

fun categoriaOperacion(operacion: String?): CategoriaOperacion {
    val op = operacion.orEmpty().lowercase()
    return when {
        "mail" in op || "correo" in op || "email" in op -> CategoriaOperacion.CORREO
        "pagar" in op || "pago" in op || "payment" in op || "cobrar" in op -> CategoriaOperacion.PAGO
        else -> CategoriaOperacion.OTRA
    }
}

enum class EtiquetaContenido { MAIL_COMPLETO, CONTENIDO_COMPLETO }

data class TextoContenido(
    val completo: String,
    val vistaPrevia: String,
    val esLargo: Boolean,
    val etiquetaBoton: EtiquetaContenido?,
)

const val TEXTO_LARGO_CHARS = 180
const val TEXTO_LARGO_LINEAS = 3

/** Si el texto es corto se muestra entero; si es largo, las primeras líneas y un botón para leerlo completo. */
fun prepararTexto(completo: String?, esCorreo: Boolean): TextoContenido? {
    val texto = completo?.trim().orEmpty()
    if (texto.isEmpty()) return null
    val lineas = texto.lines()
    val esLargo = texto.length > TEXTO_LARGO_CHARS || lineas.size > TEXTO_LARGO_LINEAS
    val vista = if (!esLargo) {
        texto
    } else if (lineas.size > TEXTO_LARGO_LINEAS) {
        lineas.take(TEXTO_LARGO_LINEAS).joinToString("\n").trimEnd() + "\n…"
    } else {
        texto.take(TEXTO_LARGO_CHARS).trimEnd() + "…"
    }
    val etiqueta = if (!esLargo) null else if (esCorreo) EtiquetaContenido.MAIL_COMPLETO else EtiquetaContenido.CONTENIDO_COMPLETO
    return TextoContenido(texto, vista, esLargo, etiqueta)
}

data class CampoLegible(val clave: String, val valor: String)

enum class AvisoDetalle { TARJETA_DESCONOCIDA, TARJETA_INCOMPLETA, CONTENIDO_NO_CARGO, TARJETA_NO_CARGO }

data class DetalleModelo(
    val conocida: Boolean,
    val completa: Boolean,
    val avisos: List<AvisoDetalle>,
    val puedeAprobar: Boolean,
    val puedeRechazar: Boolean,
    val titulo: String,
    val tipo: TipoTarjeta,
    val estado: String?,
    val operacion: String?,
    val destinatario: String?,
    val texto: TextoContenido?,
    val claveContenido: String?,
    val adjuntos: Boolean?,
    val campos: List<CampoLegible>,
    val motivo: String?,
    val venceEn: String?,
    val tecnicos: List<CampoLegible>,
    val jsonTarjeta: String?,
    val jsonAccion: String?,
)

private fun JsonObject.direcciones(clave: String): String? =
    (this[clave] as? JsonArray)?.takeIf { it.isNotEmpty() }?.joinToString("\n") { valorLegible(it) }

private fun camposExtra(obj: JsonObject?, excluir: Set<String>): List<CampoLegible> =
    obj?.entries?.filter { it.key !in excluir }?.map { (k, v) -> CampoLegible(k, valorLegible(v)) }.orEmpty()

private fun primerTexto(args: JsonObject, claves: List<String>): Pair<String, String>? {
    for (k in claves) {
        val p = args[k] as? JsonPrimitive ?: continue
        if (p.isString && p.content.isNotBlank()) return k to p.content
    }
    return null
}

private fun textoMasLargo(args: JsonObject): Pair<String, String>? =
    args.entries.mapNotNull { (k, v) ->
        val p = v as? JsonPrimitive
        if (p != null && p.isString && p.content.isNotBlank()) k to p.content else null
    }.maxByOrNull { it.second.length }

fun construirDetalle(
    card: JsonObject?,
    accion: JsonObject? = null,
    errorContenido: Boolean = false,
    errorTarjeta: Boolean = false,
): DetalleModelo {
    val avisos = mutableListOf<AvisoDetalle>()
    if (card == null) {
        avisos += AvisoDetalle.TARJETA_NO_CARGO
        if (errorContenido) avisos += AvisoDetalle.CONTENIDO_NO_CARGO
        return DetalleModelo(
            conocida = false, completa = false, avisos = avisos,
            puedeAprobar = true, puedeRechazar = true,
            titulo = "", tipo = TipoTarjeta.DESCONOCIDO, estado = null, operacion = null,
            destinatario = null, texto = null, claveContenido = null, adjuntos = null,
            campos = emptyList(), motivo = null, venceEn = null, tecnicos = emptyList(),
            jsonTarjeta = null, jsonAccion = accion?.let(::prettyJson),
        )
    }
    val evaluacion = evaluarTarjeta(card)
    if (!evaluacion.conocida) avisos += AvisoDetalle.TARJETA_DESCONOCIDA
    else if (!evaluacion.completa) avisos += AvisoDetalle.TARJETA_INCOMPLETA
    if (errorTarjeta) avisos += AvisoDetalle.TARJETA_NO_CARGO
    if (errorContenido) avisos += AvisoDetalle.CONTENIDO_NO_CARGO

    val tipo = tipoTarjeta(card)
    val datos = card.obj("datos")
    val estado = card.txt("estado")
    val campos = mutableListOf<CampoLegible>()
    val tecnicos = mutableListOf<CampoLegible>()
    for ((k, v) in card) {
        if (k !in setOf("datos", "motivo_asistente", "titulo")) tecnicos += CampoLegible(k, valorLegible(v))
    }
    var operacion: String? = null
    var destinatario: String? = null
    var adjuntos: Boolean? = null
    var texto: TextoContenido? = null
    var claveContenido: String? = null
    var venceEn: String? = null

    when (tipo) {
        TipoTarjeta.ACCIONES -> {
            operacion = datos?.txt("operacion") ?: accion?.txt("operacion")
            val cat = categoriaOperacion(operacion)
            val args = accion?.obj("argumentos")
            val objetivo = accion?.obj("objetivo") ?: datos?.obj("objetivo")
            // `enviar_mail` puede ir a varios; las demás operaciones, a quien escribió.
            destinatario = objetivo?.direcciones("para") ?: objetivo?.txt("remitente") ?: args?.txt("destinatario") ?: args?.txt("remitente")
            // Lo que cambia la decisión va a la vista, no entre los datos técnicos.
            val despues = accion?.obj("para_despues") ?: datos?.obj("para_despues")
            for (clave in listOf("cuando_sale", "despertador", "condicion")) {
                despues?.txt(clave)?.let { campos += CampoLegible(clave, it) }
            }
            for (clave in listOf("cc", "asunto", "atencion")) {
                (objetivo?.direcciones(clave) ?: objetivo?.txt(clave))?.let { campos += CampoLegible(clave, it) }
            }
            adjuntos = objetivo?.get("adjuntos")?.jsonPrimitive?.booleanOrNull
                ?: args?.get("adjuntar")?.jsonPrimitive?.booleanOrNull
                ?: args?.get("adjuntos")?.jsonPrimitive?.booleanOrNull
            venceEn = accion?.txt("vence_en") ?: datos?.txt("vence_en") ?: card.txt("expira_en")
            var parContenido: Pair<String, String>? = null
            if (args != null) {
                if (cat == CategoriaOperacion.CORREO) {
                    parContenido = primerTexto(args, listOf("respuesta", "cuerpo", "texto", "mensaje", "contenido"))
                }
                if (parContenido == null) {
                    val largo = textoMasLargo(args)
                    val esLargo = largo != null && (largo.second.length > TEXTO_LARGO_CHARS || largo.second.lines().size > TEXTO_LARGO_LINEAS)
                    if (esLargo) parContenido = largo
                }
                if (parContenido != null) {
                    claveContenido = parContenido.first
                    texto = prepararTexto(parContenido.second, esCorreo = cat == CategoriaOperacion.CORREO)
                }
                val usadas = setOfNotNull(claveContenido, "destinatario", "remitente", "adjuntar", "adjuntos", "mail_id", "para", "cc", "asunto", "responde_a", "para_despues")
                campos += camposExtra(args, usadas)
            }
            if (texto == null) {
                val resumen = datos?.txt("resumen") ?: accion?.txt("resumen")
                if (!resumen.isNullOrBlank() && campos.none { it.clave == "resumen" }) {
                    campos.add(0, CampoLegible("resumen", resumen))
                }
            }
            datos?.txt("accion_id")?.let { tecnicos.add(0, CampoLegible("accion_id", it)) }
            (objetivo?.txt("mail_id") ?: args?.txt("mail_id") ?: datos?.txt("mail_id"))?.let {
                tecnicos.add(CampoLegible("mail_id", it))
            }
            tecnicos.addAll(camposExtra(objetivo, emptySet()))
            accion?.txt("huella")?.let { tecnicos.add(CampoLegible("huella", it)) }
        }
        TipoTarjeta.PERMISO -> {
            operacion = datos?.txt("operacion")
            venceEn = card.txt("expira_en") ?: datos?.txt("hasta")
            datos?.txt("resumen")?.let { campos += CampoLegible("resumen", it) }
            (datos?.txt("origen") ?: datos?.txt("origen_solicitud"))?.let { campos += CampoLegible("origen", it) }
            datos?.obj("alcance")?.entries?.forEach { (k, v) -> campos += CampoLegible(k, valorLegible(v)) }
            if (datos != null && datos.containsKey("usos_maximos")) {
                val usos = datos["usos_maximos"]
                val valor = if (usos == null || usos is JsonNull) "" else valorLegible(usos)
                campos += CampoLegible("usos_maximos", valor)
            }
            datos?.txt("desde")?.let { campos += CampoLegible("desde", it) }
            datos?.txt("hasta")?.let { campos += CampoLegible("hasta", it) }
            segundosVigenciaPorDefecto(datos)?.let { campos += CampoLegible("vigencia_por_defecto_seg", it.toString()) }
            datos?.txt("deja_de_verse")?.let { campos += CampoLegible("deja_de_verse", it) }
            val conocidos = setOf(
                "operacion", "alcance", "usos_maximos", "desde", "hasta", "deja_de_verse",
                "resumen", "limites_aceptados", "origen_solicitud", "origen", "dominio", "motivo_duda",
                "categoria", "vigencia_por_defecto_seg",
            )
            campos += camposExtra(datos, conocidos)
        }
        TipoTarjeta.ENTORNO -> {
            venceEn = card.txt("expira_en")
            datos?.txt("tipo_agente")?.let { campos += CampoLegible("tipo_agente", it) }
            datos?.txt("prompt")?.let {
                texto = prepararTexto(it, esCorreo = false)
                claveContenido = "prompt"
            }
            campos += camposExtra(datos, setOf("tipo_agente", "prompt"))
        }
        TipoTarjeta.DESCONOCIDO -> {
            operacion = datos?.txt("operacion")
            val largo = datos?.let(::textoMasLargo)
            val esLargo = largo != null && (largo.second.length > TEXTO_LARGO_CHARS || largo.second.lines().size > TEXTO_LARGO_LINEAS)
            if (largo != null && esLargo) {
                claveContenido = largo.first
                texto = prepararTexto(largo.second, esCorreo = categoriaOperacion(operacion) == CategoriaOperacion.CORREO)
            }
            campos += camposExtra(datos, setOfNotNull(claveContenido))
            venceEn = card.txt("expira_en") ?: datos?.txt("vence_en")
        }
    }

    return DetalleModelo(
        conocida = evaluacion.conocida,
        completa = evaluacion.completa,
        avisos = avisos,
        puedeAprobar = puedeAprobar(card),
        puedeRechazar = puedeRechazar(card),
        titulo = card.txt("titulo").orEmpty(),
        tipo = tipo,
        estado = estado,
        operacion = operacion,
        destinatario = destinatario,
        texto = texto,
        claveContenido = claveContenido,
        adjuntos = adjuntos,
        campos = campos,
        motivo = motivoTexto(card),
        venceEn = venceEn,
        tecnicos = tecnicos,
        jsonTarjeta = prettyJson(card),
        jsonAccion = accion?.let(::prettyJson),
    )
}

// ---- Fechas amigables

enum class DiaRelativo { HOY, MANANA, AYER, OTRO }
data class FechaAmigable(val dia: DiaRelativo, val hora: String, val fechaCorta: String)

fun parsearFecha(iso: String?): java.time.Instant? {
    if (iso.isNullOrBlank()) return null
    return runCatching { java.time.OffsetDateTime.parse(iso).toInstant() }.getOrNull()
        ?: runCatching { java.time.Instant.parse(iso) }.getOrNull()
        ?: runCatching { java.time.ZonedDateTime.parse(iso).toInstant() }.getOrNull()
}

fun fechaAmigable(
    iso: String?,
    ahora: java.time.Instant = java.time.Instant.now(),
    zona: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    locale: java.util.Locale = java.util.Locale.getDefault(),
): FechaAmigable? {
    val instante = parsearFecha(iso) ?: return null
    val zdt = instante.atZone(zona)
    val hoy = ahora.atZone(zona).toLocalDate()
    val dia = zdt.toLocalDate()
    val dif = java.time.temporal.ChronoUnit.DAYS.between(hoy, dia)
    val rel = when (dif) {
        0L -> DiaRelativo.HOY
        1L -> DiaRelativo.MANANA
        -1L -> DiaRelativo.AYER
        else -> DiaRelativo.OTRO
    }
    val hora = java.time.format.DateTimeFormatter.ofPattern("HH:mm", locale).format(zdt)
    val patron = if (zdt.year == hoy.year) "d MMM" else "d MMM yyyy"
    val fecha = java.time.format.DateTimeFormatter.ofPattern(patron, locale).format(zdt)
    return FechaAmigable(rel, hora, fecha)
}
