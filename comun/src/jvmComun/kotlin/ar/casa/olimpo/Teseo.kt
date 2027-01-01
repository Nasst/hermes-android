package ar.casa.olimpo

import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Duration
import java.time.Instant

// Lógica pura de Teseo, el agente que navega: cada tarea es una charla suya.

/** Lo que puede hacer un Teseo. [accesos]: a dónde llega y con qué cuentas, en palabras. */
data class PlantillaTeseo(val id: String, val nombre: String, val para: String, val accesos: String)

/** Con la plantilla y los accesos que tuvo al correr. [charlaAtenea]: la que lo pidió; nula si lo lanzó la persona. */
data class TareaTeseo(
    val sesion: String, val plantillaId: String, val plantilla: String, val accesos: String, val estado: String,
    val charlaAtenea: String? = null, val empezada: String? = null, val terminada: String? = null,
) {
    val abierta: Boolean get() = estado == "en_cola" || estado == "trabajando"
}

data class EstadoTeseo(val prendido: Boolean = false, val plantillas: List<PlantillaTeseo> = emptyList(), val tareas: Map<String, TareaTeseo> = emptyMap())

private fun tareaTeseo(j: JsonObject): TareaTeseo? = TareaTeseo(
    j.txt("sesion_id") ?: return null, j.txt("plantilla").orEmpty(), j.txt("plantilla_nombre").orEmpty(), j.txt("accesos").orEmpty(),
    j.txt("estado").orEmpty(), j.txt("para_sesion"), j.txt("empezado_en"), j.txt("terminado_en"),
)

fun estadoTeseo(j: JsonObject?) = EstadoTeseo(
    j?.txt("prendido") == "true",
    j?.lista("plantillas").orEmpty().mapNotNull { PlantillaTeseo(it.txt("id") ?: return@mapNotNull null, it.txt("nombre").orEmpty(), it.txt("para").orEmpty(), it.txt("accesos").orEmpty()) },
    j?.lista("tareas").orEmpty().mapNotNull(::tareaTeseo).associateBy { it.sesion },
)

/** La tarea entera, que viene con su charla. */
data class DetalleTeseo(val tarea: TareaTeseo, val pedido: String, val informe: String?, val archivos: List<Archivo>)

fun detalleTeseo(j: JsonObject?): DetalleTeseo? = j?.let(::tareaTeseo)
    ?.let { DetalleTeseo(it, j.txt("tarea").orEmpty(), j.txt("informe"), j.lista("archivos").mapNotNull(::archivoDe)) }

/** Las que lanzó la persona y terminaron después de [visto], salvo las que cortó. Las de Atenea las cuenta ella. La primera vez no se avisa. */
fun terminadasSinVer(e: EstadoTeseo, visto: String?): List<TareaTeseo> =
    if (visto == null) emptyList() else e.tareas.values.filter { it.charlaAtenea == null && it.estado != "cortado" && it.terminada != null && it.terminada > visto }

fun ultimaTerminada(e: EstadoTeseo): String = e.tareas.values.mapNotNull { it.terminada }.maxOrNull().orEmpty()

enum class QueHizo { BUSCAR, ABRIR, LEER, CAPTURA, MIRAR, TOCAR, ESCRIBIR, ESPERAR, OTRA }

/** [detalle]: el sitio, lo que buscó o escribió, o el nombre de la captura. */
data class PasoTeseo(val que: QueHizo, val detalle: String?, val estado: EstadoPaso)

private fun sitio(direccion: String?): String? = direccion?.trim()?.let { (if ("://" in it) it else "https://$it").toHttpUrlOrNull()?.host?.removePrefix("www.") }

/** En los buscadores, lo que se buscó vale más que la dirección. */
private fun busqueda(direccion: String): String? {
    val url = (if ("://" in direccion) direccion else "https://$direccion").toHttpUrlOrNull() ?: return null
    return if (Regex("(^|\\.)(duckduckgo|google|bing)\\.").containsMatchIn(url.host)) url.queryParameter("q")?.takeIf { it.isNotBlank() } else null
}

private fun pasoTeseo(llamada: JsonObject, resultado: String?): PasoTeseo {
    val args = llamada.obj("argumentos") ?: JsonObject(emptyMap())
    val interno = sobre(resultado)?.obj("resultado")
    val donde = sitio(interno?.txt("direccion"))
    val estado = estadoPaso(resultado)
    fun paso(que: QueHizo, detalle: String?) = PasoTeseo(que, detalle, estado)
    return when (llamada.txt("nombre")) {
        "navegador_abrir" -> args.txt("direccion").orEmpty().let { d -> busqueda(d)?.let { paso(QueHizo.BUSCAR, it) } ?: paso(QueHizo.ABRIR, sitio(d) ?: d) }
        "navegador_leer", "navegador_bajar" -> paso(QueHizo.LEER, donde)
        "navegador_captura" -> args.txt("nombre")?.let { paso(QueHizo.CAPTURA, it) } ?: paso(QueHizo.MIRAR, donde)
        "navegador_escribir" -> paso(QueHizo.ESCRIBIR, args.txt("texto"))
        "navegador_clic", "navegador_elegir", "navegador_tecla" -> paso(QueHizo.TOCAR, donde)
        "navegador_esperar" -> paso(QueHizo.ESPERAR, donde)
        else -> paso(QueHizo.OTRA, donde)
    }
}

/** Una captura que miró, por la referencia con la que se pide. */
private fun refCaptura(entry: JsonObject): String? = entry.obj("datos")?.txt("imagen")?.takeIf { it.startsWith("olimpo:") }?.removePrefix("olimpo:")

/**
 * Lo que se ve de una tarea: lo que se le escribió, lo que hizo desde ahí y, al terminar, lo que entregó.
 * Lo que dice entre medio y los recordatorios de Olimpo no van: el resultado es el informe.
 */
fun itemsTeseo(chat: ChatDatos, d: DetalleTeseo): List<ItemChat> {
    val resultados = chat.entries.filter { it.txt("rol") == "herramienta" }.associate { it.txt("entry_id") to it.obj("datos")?.txt("texto") }
    val items = mutableListOf<ItemChat>()
    for (entry in chat.entries) {
        val id = entry.txt("entry_id") ?: continue
        val datos = entry.obj("datos") ?: continue
        when (entry.txt("rol")) {
            "usuario" -> if (datos.txt("origen") == "santiago") items += ItemChat.Mio(id, datos.txt("texto").orEmpty(), false)
            "asistente" -> {
                val pasos = datos.lista("llamadas").filter { it.txt("nombre") !in setOf("terminar", "abortar") }
                    .map { pasoTeseo(it, resultados["$id:${it.txt("id")}"]) }
                if (pasos.isEmpty()) continue
                val previo = items.lastOrNull() as? ItemChat.Recorrido
                if (previo != null) items[items.lastIndex] = previo.copy(pasos = previo.pasos + pasos) else items += ItemChat.Recorrido(id, pasos)
            }
        }
    }
    val vistos = chat.entries.mapNotNull { it.txt("entry_id") }.toSet()
    chat.pendientes.filter { it.txt("id") !in vistos }.forEach { items += ItemChat.Mio(it.txt("id").orEmpty(), it.txt("texto").orEmpty(), true) }
    // En la cola todavía no se le mandó.
    if (items.none { it is ItemChat.Mio }) items.add(0, ItemChat.Mio("pedido", d.pedido, false))
    if (d.tarea.abierta) chat.entries.lastOrNull { refCaptura(it) != null }?.let { e ->
        items += ItemChat.Captura("captura", refCaptura(e)!!, sitio(sobre(e.obj("datos")?.txt("texto"))?.obj("resultado")?.txt("direccion")))
    } else items += ItemChat.Resultado("resultado", d)
    return items.distinctBy { it.clave }
}

/** Lecturas seguidas del mismo sitio son un solo renglón. */
fun sinRepetir(pasos: List<PasoTeseo>): List<PasoTeseo> = pasos.fold(mutableListOf()) { lista, p ->
    if (lista.lastOrNull()?.let { it.que == p.que && it.detalle == p.detalle } == true) lista[lista.lastIndex] = p else lista += p
    lista
}

/** El comienzo del informe, hasta el segundo apartado. Nulo si es corto y va entero. */
fun principioInforme(informe: String): String? {
    val lineas = informe.lines()
    var conTexto = false
    var enCodigo = false
    lineas.forEachIndexed { i, l ->
        if (l.trimStart().startsWith("```")) enCodigo = !enCodigo
        if (!enCodigo && Regex("^#{1,3}\\s.*").matches(l)) {
            if (conTexto) return lineas.take(i).joinToString("\n").trim()
        } else if (l.isNotBlank()) conTexto = true
    }
    return null
}

/** Minutos desde que empezó hasta que terminó o hasta [ahora]. */
fun minutosTeseo(t: TareaTeseo, ahora: Instant = Instant.now()): Long? =
    parsearFecha(t.empezada)?.let { Duration.between(it, parsearFecha(t.terminada) ?: ahora).toMinutes().coerceAtLeast(0) }
