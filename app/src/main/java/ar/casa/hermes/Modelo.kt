package ar.casa.hermes

import kotlinx.serialization.json.*

// Todo lo de este archivo es puro: arma un chat a partir de lo que manda Hermes. Está probado en ModeloTest.

enum class Envio { LISTO, SALIENDO, FALLO }

sealed interface Item { val id: String }

/** Un mensaje de la persona. `adjuntos`: rutas en el servidor o direcciones locales del teléfono. */
data class Mio(override val id: String, val texto: String, val adjuntos: List<String> = emptyList(), val envio: Envio = Envio.LISTO) : Item

data class Paso(val id: String, val nombre: String, val detalle: String, val desde: Long, val segundos: Double? = null,
                val listo: Boolean = false, val fallo: Boolean = false)

/** Lo que Hermes hizo para contestar un mensaje: va en una sola línea que se puede abrir. */
data class Trabajo(override val id: String, val pasos: List<Paso> = emptyList(), val inicio: Long, val fin: Long? = null) : Item

/** Una respuesta. `base`: cuántas letras de este tramo se perdieron por haber entrado tarde. */
data class Suyo(override val id: String, val texto: String, val enCurso: Boolean = false, val base: Int = 0) : Item

data class Tarjeta(override val id: String, val esPregunta: Boolean, val texto: String, val comando: String?, val opciones: List<String>,
                   val vence: Long, val generacion: Int, val respuesta: String? = null, val cuando: Long? = null, val tras: String? = null) : Item {
    val abierta get() = respuesta == null
}

data class Nota(override val id: String, val texto: String) : Item

/** Un mensaje que un complemento de Hermes va editando, como el avance de un encargo. No está en el historial. Si empieza con ✓ o ✗, terminó. */
data class Avance(override val id: String, val texto: String, val tras: String? = null) : Item {
    val vivo get() = !texto.startsWith("✓") && !texto.startsWith("✗")
}

data class Charla(
    val sid: String,
    val titulo: String = "",
    val items: List<Item> = emptyList(),
    val corriendo: Boolean = false,
    val generacion: Int = 0,
    val epoca: String = "",
    val seq: Long = 0,
    val turno: String = "",
    val cargada: Boolean = false,
) {
    val tarjetas get() = items.filterIsInstance<Tarjeta>().filter { it.abierta }
}

fun JsonObject.txt(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
fun JsonObject.num(k: String): Double? = (this[k] as? JsonPrimitive)?.doubleOrNull
fun JsonObject.si(k: String): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull == true
fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
fun JsonObject.lista(k: String): List<JsonObject> = (this[k] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
fun JsonObject.textos(k: String): List<String> = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

/** Los textos de la app, en el idioma del teléfono. Los pone `Nucleo`; así esto se prueba sin Android. */
var textos: (Int, Array<out Any?>) -> String = { id, a -> "$id${a.joinToString("")}" }
fun tx(id: Int, vararg a: Any?) = textos(id, a)

/** Lo pone la app oficial junto a sus mensajes de voz. */
const val AVISO_VOZ = "[voice message could not be transcribed automatically; the audio is attached above]"

/** Va atrás de lo escrito al rechazar. Hermes le dice al modelo que no reintente nunca: sin esto pregunta de nuevo en vez de corregir. */
const val AVISO_CAMBIO = "[I declined that request. If this message asks for a change, apply it and request approval again with the corrected version; otherwise do not do it.]"

private val REFERENCIA = Regex("""^\s*@(?:image|file):(`[^`]+`|"[^"]+"|\S+)\s*$""", RegexOption.MULTILINE)
private val MEDIA = Regex("""^\s*MEDIA:(\S+)\s*$""", RegexOption.MULTILINE)

/** Lo que Hermes le pone alrededor a un mensaje sumado mientras trabajaba. */
private val SUMADO = Regex("""^\[/?OUT-OF-BAND USER MESSAGE[^\n]*]\s*$""", RegexOption.MULTILINE)

/** Separa el texto de los adjuntos que Hermes escribe adentro del mensaje. */
fun separar(entero: String): Pair<String, List<String>> {
    val crudo = entero.substringBefore("\n--- Attached Context ---")  // el contenido de los archivos, que Hermes pega para el modelo
    val adj = (REFERENCIA.findAll(crudo) + MEDIA.findAll(crudo)).map { it.groupValues[1].trim('`', '"') }.toList()
    return crudo.replace(REFERENCIA, "").replace(MEDIA, "").replace(AVISO_VOZ, "").replace(AVISO_CAMBIO, "").replace(SUMADO, "").trim() to adj
}

private fun contenido(e: JsonElement?): String = when (e) {
    is JsonPrimitive -> e.contentOrNull.orEmpty()
    is JsonArray -> e.filterIsInstance<JsonObject>().mapNotNull { it.txt("text") }.joinToString("\n")
    else -> ""
}

private val NOMBRES = mapOf(
    "terminal" to R.string.p_terminal, "process_manage" to R.string.p_proceso, "read_file" to R.string.p_leer, "write_file" to R.string.p_escribir,
    "patch" to R.string.p_editar, "search_files" to R.string.p_buscar, "clarify" to R.string.p_preguntar, "execute_code" to R.string.p_codigo,
    "session_search" to R.string.p_chats, "skill_view" to R.string.p_guia, "skills_list" to R.string.p_guias, "skill_manage" to R.string.p_guia_cambiar,
    "todo_list" to R.string.p_pasos, "vision_analyze" to R.string.p_imagen, "text_to_speech" to R.string.p_audio, "cronjob_manage" to R.string.p_programar,
    "delegate_task" to R.string.p_delegar, "anotar" to R.string.p_anotar, "leer_notas" to R.string.p_notas, "base" to R.string.p_base, "base_cambiar" to R.string.p_base_cambiar,
    "fachada_agentes_encargar" to R.string.p_encargar, "fachada_agentes_recibir" to R.string.p_recibir, "fachada_remitentes_proponer" to R.string.p_remitente,
    "fachada_criterio_proponer" to R.string.p_criterio, "tareas_ver" to R.string.p_tareas, "tareas_guardar" to R.string.p_tarea_guardar, "tareas_borrar" to R.string.p_tarea_borrar, "tareas_deshacer" to R.string.p_tarea_deshacer,
)

fun nombrePaso(n: String) = NOMBRES[n]?.let { tx(it) } ?: n.replace('_', ' ').replaceFirstChar { it.uppercase() }

private fun detalle(args: JsonObject?, contexto: String? = null): String {
    if (!contexto.isNullOrBlank()) return contexto
    if (args == null) return ""
    args.lista("questions").firstOrNull()?.txt("question")?.let { return it }
    return args.entries.joinToString("\n") { (k, v) ->
        val t = (v as? JsonPrimitive)?.contentOrNull ?: v.toString()
        if (args.size == 1) t else "$k: $t"
    }.take(600)
}

private fun esError(contenido: String): Boolean = runCatching {
    (Json.parseToJsonElement(contenido) as? JsonObject)?.get("error").let { it != null && it !is JsonNull && contenido(it) != "" }
}.getOrDefault(false)

private fun ms(seg: Double?) = ((seg ?: 0.0) * 1000).toLong()

/** Reglas de plugins: el comando no dice nada útil, todo está en la descripción. */
private val REGLA = Regex("""^<.+> \(plugin approval rule\)$""")

fun tarjeta(p: JsonObject, generacion: Int, tras: String?): Tarjeta? {
    val id = p.txt("prompt_id") ?: return null
    val pregunta = p.txt("kind") == "clarify"
    return Tarjeta(id, pregunta, (if (pregunta) p.txt("question") else p.txt("description")).orEmpty(),
        p.txt("command")?.takeUnless { it.isBlank() || REGLA.matches(it) }, if (pregunta) p.textos("choices") else emptyList(),
        ms(p.num("deadline_at")), p.num("execution_generation")?.toInt() ?: generacion, tras = tras)
}

private fun List<Item>.cambiar(id: String, f: (Item) -> Item) = map { if (it.id == id) f(it) else it }

/** Arma los ítems a partir del historial guardado. */
fun historial(filas: List<JsonObject>, corriendo: Boolean): Pair<List<Item>, String> {
    val out = mutableListOf<Item>()
    var turno = "0"; var n = 0
    fun trabajo(t: Long): Int {
        val i = out.indexOfFirst { it.id == "t-$turno" }
        if (i >= 0) return i
        out += Trabajo("t-$turno", inicio = t); return out.lastIndex
    }
    for (f in filas) {
        val ts = ms(f.num("timestamp"))
        val texto = contenido(f["content"]).ifBlank { f.txt("text").orEmpty() }
        when (f.txt("role")) {
            "user" -> {
                val meta = f.obj("display_metadata")
                turno = meta?.txt("submission_id") ?: f.txt("message_uid") ?: "f${out.size}"; n = 0
                val clase = f.txt("display_kind")
                if (clase == "hidden") continue
                if (clase != null && clase != "steer") { out += Nota(turno, meta?.txt("display_text") ?: separar(texto).first.lineSequence().first().take(140)); continue }
                val (t, adj) = separar(texto)
                out += Mio(turno, t, adj)
            }
            "assistant" -> {
                val llamadas = f.lista("tool_calls")
                if (llamadas.isEmpty()) { if (texto.isNotBlank()) out += Suyo("r-$turno-${n++}", texto.trim()); continue }
                val i = trabajo(ts); val tr = out[i] as Trabajo
                val nuevos = buildList {
                    if (texto.isNotBlank()) add(Paso("n-${f.txt("message_uid")}", texto.trim(), "", ts, listo = true))
                    llamadas.forEach { c ->
                        val fn = c.obj("function")
                        val args = runCatching { Json.parseToJsonElement(fn?.txt("arguments") ?: "{}") as? JsonObject }.getOrNull()
                        add(Paso(c.txt("id").orEmpty(), nombrePaso(fn?.txt("name").orEmpty()), detalle(args), ts))
                    }
                }
                out[i] = tr.copy(pasos = tr.pasos + nuevos, fin = ts)
            }
            "tool" -> {
                val i = trabajo(ts); val tr = out[i] as Trabajo
                out[i] = tr.copy(fin = ts, pasos = tr.pasos.map {
                    if (it.id == f.txt("tool_call_id")) it.copy(listo = true, segundos = (ts - it.desde) / 1000.0, fallo = esError(texto)) else it
                })
            }
        }
    }
    if (corriendo) {
        val i = trabajo(ms(filas.lastOrNull()?.num("timestamp")))
        out[i] = (out[i] as Trabajo).copy(fin = null)
    } else out.replaceAll { x -> if (x is Trabajo) x.copy(pasos = x.pasos.map { it.copy(listo = true) }) else x }
    return out to turno
}

/** Junta lo que mandó `session.create` o `session.resume` con lo que el teléfono ya tenía. */
fun Charla.conFoto(s: JsonObject): Charla {
    val gen = s.num("execution_generation")?.toInt() ?: generacion
    val corre = s.si("running") || s.lista("pending").isNotEmpty()
    var c = copy(corriendo = corre, generacion = gen, epoca = s.txt("replay_epoch") ?: epoca, seq = s.num("last_sequence")?.toLong() ?: 0,
        titulo = s.obj("info")?.txt("title")?.ifBlank { null } ?: titulo)
    if (!s.si("messages_omitted")) {
        val (hist, turno) = historial(s.lista("messages"), corre)
        val ids = hist.map { it.id }.toSet()
        val nuevos = hist.toMutableList()
        // Lo que el historial no trae: mensajes sin enviar, tarjetas ya contestadas y el texto a medio escribir.
        items.forEach { v ->
            when {
                v.id in ids -> {}
                v is Mio && v.envio != Envio.LISTO -> nuevos += v
                v is Tarjeta && !v.abierta -> lugar(nuevos, v, v.tras)?.let { nuevos.add(it, v) }
                v is Avance -> nuevos.add(lugar(nuevos, v, v.tras) ?: nuevos.size, v)
                v is Suyo && v.enCurso && corre -> nuevos += v
            }
        }
        c = c.copy(items = nuevos, turno = turno, cargada = true)
    }
    val vivas = s.lista("prompts").mapNotNull { tarjeta(it, gen, "t-${c.turno}") }
    val ids = vivas.map { it.id }.toSet()
    return c.copy(items = c.items.filterNot { it is Tarjeta && it.abierta && it.id !in ids }.let { l -> l + vivas.filter { v -> l.none { it.id == v.id } } })
}

/** Dónde va al releer algo que el historial no trae, como una tarjeta contestada: con el trabajo del mensaje que tenía antes. Un turno puede tener varios mensajes si se sumó alguno. */
private fun Charla.lugar(nuevos: List<Item>, v: Item, tras: String?): Int? {
    val mio = items.takeWhile { it.id != v.id }.lastOrNull { it is Mio } as Mio?
    val desde = nuevos.indexOfFirst { it.id == mio?.id }.takeIf { it >= 0 } ?: nuevos.indexOfLast { it is Mio && it.texto == mio?.texto }
    if (desde < 0) return nuevos.indexOfFirst { it.id == tras }.takeIf { it >= 0 }?.plus(1)
    val hasta = (desde + 1 until nuevos.size).firstOrNull { nuevos[it] is Mio } ?: nuevos.size
    var i = (desde + 1 until hasta).firstOrNull { nuevos[it] is Trabajo }?.plus(1) ?: (desde + 1)
    while (i < hasta && (nuevos[i] is Tarjeta || nuevos[i] is Avance)) i++
    return i
}

/** Aplica un aviso en vivo del servidor. */
fun Charla.aplicar(ev: JsonObject, ahora: Long): Charla {
    val s = ev.num("seq")?.toLong(); val ep = ev.txt("replay_epoch")
    if (s != null && ep == epoca && s <= seq) return this
    val c = if (s != null && ep != null) copy(seq = s, epoca = ep) else this
    val p = ev.obj("payload") ?: JsonObject(emptyMap())
    val gen = ev.num("execution_generation")?.toInt() ?: c.generacion
    val idT = "t-${c.turno}"
    fun conTrabajo(f: (Trabajo) -> Trabajo): Charla {
        val base = if (c.items.any { it.id == idT }) c.items else c.items + Trabajo(idT, inicio = ahora)
        return c.copy(items = base.cambiar(idT) { f(it as Trabajo) })
    }
    return when (ev.txt("type")) {
        "session.info" -> c.copy(
            titulo = p.txt("title")?.ifBlank { null } ?: c.titulo, generacion = p.num("execution_generation")?.toInt() ?: gen,
            corriendo = if ("running" in p) p.si("running") || p.lista("pending").isNotEmpty() else c.corriendo)
        "session.title" -> c.copy(titulo = p.txt("title")?.ifBlank { null } ?: c.titulo)
        "message.start" -> {
            val t = p.txt("user_submission_id") ?: p.txt("turn_id") ?: "s$s"
            val texto = p.txt("user_text")
            val items = when {
                c.items.any { it.id == t } -> c.items.cambiar(t) { if (it is Mio) it.copy(envio = Envio.LISTO) else it }
                texto != null -> { val (x, adj) = separar(texto); c.items + Mio(t, x, adj + p.textos("user_attachment_refs").map { it.substringAfter(':') }) }
                p.txt("display_text") != null -> c.items + Nota(t, p.txt("display_text")!!)
                else -> c.items
            }
            c.copy(corriendo = true, generacion = gen, turno = t, items = if (items.any { it.id == "t-$t" }) items else items + Trabajo("t-$t", inicio = ahora))
        }
        "message.delta" -> {
            val t = p.txt("text") ?: return c
            val off = p.num("offset")?.toInt()
            val i = c.items.indexOfLast { it is Suyo && it.enCurso }
            if (i < 0) {
                if (t.isBlank()) return c
                val n = c.items.count { it is Suyo && it.id.startsWith("r-${c.turno}-") }
                c.copy(items = c.items + Suyo("r-${c.turno}-$n", t, true, off ?: 0))
            } else {
                val v = c.items[i] as Suyo
                val hay = v.base + v.texto.length
                val suma = if (off == null) t else if (off > hay) " … $t" else t.drop(hay - off)
                val base = if (off != null && off > hay) off - v.texto.length - 3 else v.base
                c.copy(items = c.items.toMutableList().also { it[i] = v.copy(texto = v.texto + suma, base = base) })
            }
        }
        // Lo que dijo antes de usar una herramienta: es parte del trabajo, no la respuesta.
        "message.interim" -> {
            val t = p.txt("text").orEmpty().trim()
            val sin = c.copy(items = c.items.filterNot { it is Suyo && it.enCurso })
            if (t.isEmpty()) sin else sin.copy(items = conTrabajo { it.copy(pasos = it.pasos + Paso("n-${c.turno}-${p.txt("segment")}", t, "", ahora, listo = true)) }
                .items.filterNot { it is Suyo && it.enCurso })
        }
        "tool.start" -> conTrabajo { t ->
            val id = p.txt("tool_id").orEmpty()
            if (t.pasos.any { it.id == id }) t
            else t.copy(pasos = t.pasos + Paso(id, p.lista("labels").firstOrNull()?.txt("text") ?: nombrePaso(p.txt("name").orEmpty()), detalle(p.obj("args"), p.txt("context")), ahora))
        }
        "tool.complete" -> conTrabajo { t ->
            t.copy(pasos = t.pasos.map { if (it.id == p.txt("tool_id")) it.copy(listo = true, segundos = p.num("duration_s"), fallo = p.si("is_error")) else it })
        }
        "approval.request", "clarify.request" -> {
            val n = tarjeta(p, gen, idT)
            if (n == null || c.items.any { it.id == n.id }) c else c.copy(items = c.items + n)
        }
        "approval.settled", "clarify.settled" -> c.resuelta(p.txt("prompt_id").orEmpty(), "", ahora)
        "message.complete" -> {
            val texto = (p.txt("text") ?: "").trim()
            var l = c.items
            val i = l.indexOfLast { it is Suyo && it.enCurso }
            val estado = p.txt("status")
            if (i >= 0) l = l.toMutableList().also { val v = it[i] as Suyo; it[i] = v.copy(texto = texto.ifEmpty { v.texto }, enCurso = false, base = 0) }
            else if (texto.isNotEmpty()) l = l + Suyo("r-${c.turno}-${l.count { it is Suyo && it.id.startsWith("r-${c.turno}-") }}", texto)
            l = l.cambiar(idT) { x -> (x as Trabajo).copy(fin = ahora, pasos = x.pasos.map { it.copy(listo = true) }) }
                .map { if (it is Tarjeta && it.abierta) it.copy(respuesta = "cancelada", cuando = ahora) else it }
            if (estado == "interrupted") l = l + Nota("x-${c.turno}", tx(R.string.frenaste))
            if (estado == "error") l = l + Nota("x-${c.turno}", tx(R.string.no_termino, p.txt("error") ?: p.txt("failure_reason") ?: tx(R.string.error_desconocido)))
            c.copy(items = l, corriendo = false)
        }
        // Hermes manda por acá también avisos propios; solo se muestran los mensajes de complementos.
        "notification.show" -> {
            val id = p.txt("key").orEmpty(); val texto = p.txt("text").orEmpty().trim()
            if (!id.startsWith("plugin-message:") || texto.isEmpty()) c
            else if (c.items.any { it.id == id }) c.copy(items = c.items.cambiar(id) { if (it is Avance) it.copy(texto = texto) else it })
            else c.copy(items = c.items + Avance(id, texto, idT))
        }
        "error" -> c.copy(items = c.items + Nota("e-$s", p.txt("message") ?: tx(R.string.hubo_error)))
        else -> c
    }
}

fun Charla.resuelta(id: String, respuesta: String, cuando: Long) =
    copy(items = items.cambiar(id) { if (it is Tarjeta && it.respuesta.isNullOrEmpty()) it.copy(respuesta = respuesta, cuando = it.cuando ?: cuando) else it })

data class Resumen(val sid: String, val titulo: String, val ultima: Long)

fun resumenes(r: JsonObject): List<Resumen> = r.lista("sessions").ifEmpty { r.lista("results") }
    .filter { !it.si("archived") && (it.num("message_count") ?: 1.0) > 0 }
    .map { Resumen(it.txt("id").orEmpty(), it.txt("title")?.ifBlank { null } ?: it.txt("preview")?.ifBlank { null } ?: tx(R.string.sin_titulo),
        ms(it.num("last_active") ?: it.num("started_at"))) }
    .distinctBy { it.sid }

data class Boton(val nombre: String, val pedido: String, val directo: Boolean)

fun deFabrica() = listOf(
    Boton(tx(R.string.b_anota), tx(R.string.b_anota_p), false),
    Boton(tx(R.string.b_hoy), tx(R.string.b_hoy_p), true),
    Boton(tx(R.string.b_resumi), tx(R.string.b_resumi_p), false),
    Boton(tx(R.string.b_mails), tx(R.string.b_mails_p), false),
)

fun leerBotones(json: String): List<Boton>? = runCatching {
    (Json.parseToJsonElement(json) as JsonArray).filterIsInstance<JsonObject>().mapNotNull { b ->
        val n = b.txt("nombre")?.trim(); val p = b.txt("pedido")?.trim()
        if (n.isNullOrEmpty() || p.isNullOrEmpty()) null else Boton(n, p, b.si("directo"))
    }
}.getOrNull()

fun escribirBotones(l: List<Boton>) = JsonArray(l.map { b -> buildJsonObject { put("nombre", b.nombre); put("pedido", b.pedido); put("directo", b.directo) } }).toString()

fun duracion(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return if (s < 60) "$s s" else if (s < 3600) "${s / 60} min ${s % 60} s" else "${s / 3600} h ${s / 60 % 60} min" }
