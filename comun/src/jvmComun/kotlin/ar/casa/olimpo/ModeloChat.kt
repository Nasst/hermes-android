package ar.casa.olimpo

import kotlinx.serialization.json.*

// Lógica pura del chat: sin Android, cubierta por tests JVM. El formato de cada entrada lo define
// la cabeza de Olimpo (usuario, asistente, herramienta, resumen, aborto); lo desconocido se ignora.

data class ChatDatos(
    val sesionId: String,
    val entornoId: String?,
    val entries: List<JsonObject> = emptyList(),
    val pendientes: List<JsonObject> = emptyList(),
    val estadoCabeza: String = "idle",
    val detalleCabeza: String? = null,
    /** Por entrada. Nulo: ese Olimpo todavía no guarda marcas. */
    val marcas: Map<String, Marca>? = null,
    /** Si la charla es una tarea de Teseo. */
    val teseo: DetalleTeseo? = null,
    /** Respuestas a un despertador: se avisan aparte, con [EstadoDespertadores]. */
    val deDespertadores: Set<String> = emptySet(),
) {
    val ultimoSeq: Long get() = entries.lastOrNull()?.seq() ?: 0L

    /** ¿Hay algo que el asistente todavía tiene que contestar? */
    val respondiendo: Boolean
        get() = if (teseo != null) teseo.tarea.abierta else estadoCabeza != "error" && (pendientes.isNotEmpty() || (entries.isNotEmpty() && !cierraTurno(entries.last())))
}

fun JsonObject.seq(): Long = (this["seq"] as? JsonPrimitive)?.longOrNull ?: 0L

private fun cierraTurno(entry: JsonObject): Boolean = when (entry.txt("rol")) {
    "aborto" -> true
    "asistente" -> entry.obj("datos")?.lista("llamadas").isNullOrEmpty()
    else -> false
}

fun esRespuestaFinal(entry: JsonObject): Boolean = entry.txt("rol") == "asistente" && cierraTurno(entry)

/** El asistente permanente: la sesión de asistente más antigua. El servidor las manda de nueva a vieja. */
fun sesionAsistente(snapshot: JsonObject): JsonObject? = snapshot.lista("sesiones").lastOrNull { it.txt("tipo") == "asistente" }

/** [teseo]: su tarea, si no es una charla con Atenea. */
data class Charla(val id: String, val titulo: String?, val actualizada: String, val archivada: Boolean, val teseo: TareaTeseo? = null)

/** Las charlas del asistente permanente y las tareas de Teseo, de la más reciente a la más vieja. Las de otros agentes no van. */
fun charlasDe(snapshot: JsonObject, tareas: Map<String, TareaTeseo> = emptyMap()): List<Charla> {
    val entorno = sesionAsistente(snapshot)?.txt("entorno_id") ?: return emptyList()
    return snapshot.lista("sesiones").filter { (it.txt("entorno_id") == entorno && it.txt("tipo") == "asistente") || it.txt("id") in tareas }.mapNotNull {
        val id = it.txt("id") ?: return@mapNotNull null
        Charla(id, it.txt("titulo"), it.txt("actualizada_en").orEmpty(), it.txt("estado") == "archivada", tareas[id])
    }.sortedByDescending { it.actualizada }
}

/** La que se muestra: la elegida si sigue estando; si no, la más reciente sin archivar, mejor con Atenea. */
fun charlaAMostrar(charlas: List<Charla>, elegida: String?): String? =
    (charlas.firstOrNull { it.id == elegida } ?: charlas.firstOrNull { !it.archivada && it.teseo == null } ?: charlas.firstOrNull { !it.archivada } ?: charlas.firstOrNull())?.id

/** Suma lo que trajo `GET /v1/sesiones/{id}`; repetir entradas ya vistas no las duplica. */
fun sumarSesion(antes: ChatDatos?, vista: JsonObject): ChatDatos {
    val previas = antes?.entries.orEmpty()
    val ultimo = previas.lastOrNull()?.seq() ?: 0L
    val entries = previas + vista.lista("entries").filter { it.seq() > ultimo }
    val cabeza = vista.obj("cabeza")
    return ChatDatos(
        sesionId = vista.txt("id").orEmpty(),
        entornoId = vista.txt("entorno_id"),
        entries = entries,
        pendientes = vista.lista("pendientes"),
        estadoCabeza = cabeza?.txt("estado") ?: "idle",
        detalleCabeza = cabeza?.txt("detalle"),
        marcas = (vista["marcas"] as? JsonArray)?.filterIsInstance<JsonObject>()
            ?.mapNotNull { m -> m.txt("entry_id")?.let { it to Marca(m.txt("motivo"), m.txt("comentario")) } }?.toMap(),
        teseo = detalleTeseo(vista.obj("teseo")),
        deDespertadores = (antes?.deDespertadores ?: emptySet()) + deDespertadores(vista),
    )
}

fun deDespertadores(vista: JsonObject): Set<String> =
    (vista["de_despertadores"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()

/** «Esto no estuvo bien»: queda anotado para revisarlo después. El asistente no se entera. */
data class Marca(val motivo: String? = null, val comentario: String? = null)

/** Una marca que Olimpo todavía no recibió. Sin `marca`, hay que sacarla. */
data class MarcaPendiente(val sesion: String, val entry: String, val marca: Marca?)

/** De cada respuesta vale sólo lo último que se tocó. */
fun sumarPendiente(cola: List<MarcaPendiente>, nueva: MarcaPendiente): List<MarcaPendiente> =
    cola.filterNot { it.sesion == nueva.sesion && it.entry == nueva.entry } + nueva

/** Lo que se muestra: lo que sabe Olimpo más lo que falta mandarle. */
fun marcasVisibles(chat: ChatDatos, cola: List<MarcaPendiente>): Map<String, Marca>? =
    chat.marcas?.let { cola.filter { p -> p.sesion == chat.sesionId }.fold(it, ::aplicarMarca) }

fun aplicarMarca(marcas: Map<String, Marca>, p: MarcaPendiente): Map<String, Marca> =
    if (p.marca == null) marcas - p.entry else marcas + (p.entry to p.marca)

fun marcasATexto(cola: List<MarcaPendiente>): String? = cola.takeIf { it.isNotEmpty() }?.let {
    buildJsonArray {
        it.forEach { p ->
            addJsonObject {
                put("sesion", p.sesion)
                put("entry", p.entry)
                put("sacar", p.marca == null)
                put("motivo", p.marca?.motivo)
                put("comentario", p.marca?.comentario)
            }
        }
    }.toString()
}

fun marcasDeTexto(texto: String?): List<MarcaPendiente> =
    (runCatching { Json.parseToJsonElement(texto.orEmpty()) }.getOrNull() as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull {
        val sacar = (it["sacar"] as? JsonPrimitive)?.booleanOrNull == true
        MarcaPendiente(it.txt("sesion") ?: return@mapNotNull null, it.txt("entry") ?: return@mapNotNull null, if (sacar) null else Marca(it.txt("motivo"), it.txt("comentario")))
    }

enum class EstadoPaso { EN_CURSO, LISTO, ESPERA, FALLO }
data class PasoChat(val nombre: String, val detalle: String?, val estado: EstadoPaso)

sealed interface ItemChat {
    val clave: String

    data class Mio(override val clave: String, val texto: String, val enCamino: Boolean, val archivos: List<Archivo> = emptyList()) : ItemChat
    data class Suyo(override val clave: String, val texto: String) : ItemChat
    /** Archivos que hizo el asistente. */
    data class Entrega(override val clave: String, val archivos: List<Archivo>) : ItemChat
    /** Un punto del trabajo: lo que contó el asistente, si contó algo, y las herramientas que usó desde ahí. */
    data class Punto(override val clave: String, val texto: String?, val pasos: List<PasoChat>) : ItemChat {
        val estado: EstadoPaso
            get() = when {
                pasos.any { it.estado == EstadoPaso.ESPERA } -> EstadoPaso.ESPERA
                pasos.any { it.estado == EstadoPaso.EN_CURSO } -> EstadoPaso.EN_CURSO
                pasos.all { it.estado == EstadoPaso.FALLO } -> EstadoPaso.FALLO
                else -> EstadoPaso.LISTO
            }
    }
    /** [despertador]: el nombre, si lo que llegó fue eso. */
    data class Aviso(override val clave: String, val despertador: String? = null) : ItemChat
    data class Corte(override val clave: String) : ItemChat
    data class Resumen(override val clave: String) : ItemChat
    /** Lo que hizo Teseo desde lo último que se le escribió. */
    data class Recorrido(override val clave: String, val pasos: List<PasoTeseo>) : ItemChat
    /** Lo último que miró Teseo. */
    data class Captura(override val clave: String, val ref: String, val sitio: String?) : ItemChat
    /** Lo que entregó Teseo. */
    data class Resultado(override val clave: String, val detalle: DetalleTeseo) : ItemChat
}

private fun archivosDe(datos: JsonObject) = datos.lista("archivos").mapNotNull(::archivoDe)

internal fun sobre(resultado: String?): JsonObject? =
    resultado?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }

internal fun estadoPaso(resultado: String?): EstadoPaso {
    if (resultado == null) return EstadoPaso.EN_CURSO
    val sobre = sobre(resultado)
    val interno = sobre?.obj("resultado")?.txt("estado")
    return when {
        sobre?.txt("estado") == "error" -> EstadoPaso.FALLO
        sobre?.txt("estado") in setOf("esperando_permiso", "necesita_permiso") || interno == "necesita_permiso" -> EstadoPaso.ESPERA
        else -> EstadoPaso.LISTO
    }
}

/** Lo que se ve en pantalla, en orden. Las herramientas van con lo último que contó el asistente. */
fun itemsChat(chat: ChatDatos): List<ItemChat> {
    chat.teseo?.let { return itemsTeseo(chat, it) }
    val resultados = chat.entries.filter { it.txt("rol") == "herramienta" }
        .associate { it.txt("entry_id") to it.obj("datos")?.txt("texto") }
    val items = mutableListOf<ItemChat>()
    for (entry in chat.entries) {
        val id = entry.txt("entry_id") ?: continue
        val datos = entry.obj("datos") ?: continue
        when (entry.txt("rol")) {
            "usuario" -> items += if (datos.txt("origen") == "santiago") ItemChat.Mio(id, datos.txt("texto").orEmpty(), false, archivosDe(datos)) else ItemChat.Aviso(id, despertadorDelAviso(datos.txt("texto")))
            "asistente" -> {
                val texto = datos.txt("texto").orEmpty().trim()
                val pasos = datos.lista("llamadas").map { ll ->
                    val detalle = ll.obj("argumentos")?.values?.firstNotNullOfOrNull { v -> (v as? JsonPrimitive)?.takeIf { it.isString }?.content }
                    PasoChat(ll.txt("nombre").orEmpty(), detalle, estadoPaso(resultados["$id:${ll.txt("id")}"]))
                }
                val previo = items.lastOrNull() as? ItemChat.Punto
                when {
                    pasos.isEmpty() -> if (texto.isNotEmpty()) items += ItemChat.Suyo(id, texto)
                    texto.isEmpty() && previo != null -> items[items.lastIndex] = previo.copy(pasos = previo.pasos + pasos)
                    else -> items += ItemChat.Punto(id, texto.ifEmpty { null }, pasos)
                }
                val entregados = datos.lista("llamadas").filter { it.txt("nombre") == "archivo_entregar" }
                    .mapNotNull { ll -> sobre(resultados["$id:${ll.txt("id")}"])?.obj("resultado")?.obj("archivo")?.let(::archivoDe) }
                if (entregados.isNotEmpty()) items += ItemChat.Entrega("$id:archivos", entregados)
            }
            "aborto" -> items += ItemChat.Corte(id)
            "resumen" -> items += ItemChat.Resumen(id)
        }
    }
    val vistos = chat.entries.mapNotNull { it.txt("entry_id") }.toSet()
    chat.pendientes.filter { it.txt("id") !in vistos }.forEach { items += ItemChat.Mio(it.txt("id").orEmpty(), it.txt("texto").orEmpty(), true, archivosDe(it)) }
    // Una clave repetida cierra la app.
    return items.distinctBy { it.clave }
}

/** Respuesta que hay que avisar: la última, si llegó después de lo que Santiago ya vio. */
fun respuestaSinVer(chat: ChatDatos, visto: Long?): JsonObject? =
    chat.entries.lastOrNull { esRespuestaFinal(it) && it.txt("entry_id") !in chat.deDespertadores }?.takeIf { visto != null && it.seq() > visto }
