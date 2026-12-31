package ar.casa.olimpo

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ModeloChatTest {
    private fun json(texto: String): JsonObject = Json.parseToJsonElement(texto).jsonObject

    private fun entry(seq: Int, id: String, rol: String, datos: String) =
        """{"seq":$seq,"entry_id":"$id","rol":"$rol","datos":$datos,"creada_en":"2026-12-30T10:00:00-03:00"}"""

    private fun vista(vararg entries: String, pendientes: String = "", cabeza: String = "idle") = json(
        """{"id":"ses_1","entorno_id":"ent_1","entries":[${entries.joinToString(",")}],"pendientes":[$pendientes],
           "cabeza":{"estado":"$cabeza","detalle":"sin clave"}}""",
    )

    private val hola = entry(1, "cmd_1", "usuario", """{"texto":"hola","origen":"santiago"}""")
    private val pideLeer = entry(2, "m1", "asistente", """{"texto":"","razonamiento":{},"llamadas":[{"id":"c0","nombre":"leer_url","argumentos":{"url":"https://a.test"}}]}""")
    private val leida = entry(3, "m1:c0", "herramienta", """{"llamada_id":"c0","nombre":"leer_url","texto":"{\"estado\":\"ok\",\"resultado\":{\"estado\":\"leida\"}}"}""")
    private val listo = entry(4, "m2", "asistente", """{"texto":"**listo**","razonamiento":{},"llamadas":[]}""")

    @Test
    fun `una vuelta completa se ve como mensaje, paso y respuesta`() {
        val chat = sumarSesion(null, vista(hola, pideLeer, leida, listo))
        assertEquals(
            listOf(
                ItemChat.Mio("cmd_1", "hola", false),
                ItemChat.Punto("m1", null, listOf(PasoChat("leer_url", "https://a.test", EstadoPaso.LISTO))),
                ItemChat.Suyo("m2", "**listo**"),
            ),
            itemsChat(chat),
        )
        assertFalse(chat.respondiendo)
    }

    @Test
    fun `mientras falta algo esta respondiendo`() {
        assertTrue(sumarSesion(null, vista(hola)).respondiendo)
        val enCurso = sumarSesion(null, vista(hola, pideLeer))
        assertTrue(enCurso.respondiendo)
        assertEquals(EstadoPaso.EN_CURSO, (itemsChat(enCurso)[1] as ItemChat.Punto).pasos.single().estado)
        assertFalse(sumarSesion(null, vista()).respondiendo)
        assertFalse(sumarSesion(null, vista(hola, cabeza = "error")).respondiendo)
        assertFalse(sumarSesion(null, vista(hola, entry(2, "cmd_2", "aborto", """{"texto":"x"}"""))).respondiendo)
    }

    @Test
    fun `cada comentario junta las herramientas que siguen`() {
        fun pide(seq: Int, id: String, texto: String, tool: String) =
            entry(seq, id, "asistente", """{"texto":"$texto","razonamiento":{},"llamadas":[{"id":"c","nombre":"$tool","argumentos":{}}]}""")
        fun dio(seq: Int, id: String, estado: String) =
            entry(seq, "$id:c", "herramienta", """{"llamada_id":"c","nombre":"x","texto":"{\"estado\":\"$estado\"}"}""")
        val puntos = itemsChat(sumarSesion(null, vista(
            hola,
            pide(2, "a", "Busco los recibos.", "mails_buscar"), dio(3, "a", "ok"),
            pide(4, "b", "", "mail_leer"), dio(5, "b", "error"),
            pide(6, "c", "Encontré uno.", "tareas_guardar"), dio(7, "c", "esperando_permiso"),
            pide(8, "d", "Sigo.", "x"), dio(9, "d", "error"),
            listo,
        ))).filterIsInstance<ItemChat.Punto>()
        assertEquals(listOf("Busco los recibos.", "Encontré uno.", "Sigo."), puntos.map { it.texto })
        assertEquals(listOf(listOf("mails_buscar", "mail_leer"), listOf("tareas_guardar"), listOf("x")), puntos.map { p -> p.pasos.map { it.nombre } })
        assertEquals(listOf(EstadoPaso.LISTO, EstadoPaso.ESPERA, EstadoPaso.FALLO), puntos.map { it.estado })
    }

    @Test
    fun `un mensaje pendiente no se duplica cuando pasa a la conversacion`() {
        val pendiente = """{"id":"cmd_1","texto":"hola","creado_en":"x"}"""
        val antes = sumarSesion(null, vista(pendientes = pendiente))
        assertEquals(listOf(ItemChat.Mio("cmd_1", "hola", true)), itemsChat(antes))
        assertTrue(antes.respondiendo)
        assertEquals(listOf(ItemChat.Mio("cmd_1", "hola", false)), itemsChat(sumarSesion(antes, vista(hola, pendientes = pendiente))))
    }

    @Test
    fun `sumar dos veces lo mismo no duplica`() {
        val chat = sumarSesion(null, vista(hola, pideLeer))
        val despues = sumarSesion(chat, vista(pideLeer, leida, listo))
        assertEquals(listOf(1L, 2L, 3L, 4L), despues.entries.map { it.seq() })
        assertEquals(4L, despues.ultimoSeq)
    }

    @Test
    fun `se avisa solo una respuesta nueva y final`() {
        val chat = sumarSesion(null, vista(hola, pideLeer, leida, listo))
        assertNull(respuestaSinVer(chat, null)) // primera conexión: es historia vieja
        assertEquals("m2", respuestaSinVer(chat, 3)?.txt("entry_id"))
        assertNull(respuestaSinVer(chat, 4))
        assertNull(respuestaSinVer(sumarSesion(null, vista(hola, pideLeer)), 0))
    }

    @Test
    fun `roles y resultados desconocidos no rompen`() {
        val chat = sumarSesion(null, vista(hola, entry(2, "z", "nuevo", "{}"), entry(3, "m1:c0", "herramienta", """{"nombre":"x","texto":"no es json"}""")))
        assertEquals(1, itemsChat(chat).size)
    }

    @Test
    fun `el asistente es la sesion mas antigua de ese tipo`() {
        val snap = json("""{"sesiones":[{"id":"c","tipo":"asistente"},{"id":"b","tipo":"asistente"},{"id":"a","tipo":"programador"}],"ultimo_seq":1}""")
        assertEquals("b", sesionAsistente(snap)?.txt("id"))
        assertNull(sesionAsistente(json("{}")))
    }

    @Test
    fun `se listan las charlas del asistente y se abre la elegida o la mas reciente`() {
        val snap = json("""{"sesiones":[
            {"id":"suelta","tipo":"asistente","entorno_id":"otro","actualizada_en":"2026-12-31"},
            {"id":"b","tipo":"asistente","entorno_id":"e","titulo":null,"estado":"activa","actualizada_en":"2026-12-29"},
            {"id":"c","tipo":"asistente","entorno_id":"e","titulo":"Viaje","estado":"archivada","actualizada_en":"2026-12-30"},
            {"id":"a","tipo":"asistente","entorno_id":"e","titulo":"Primera","estado":"activa","actualizada_en":"2026-12-28"}]}""")
        val charlas = charlasDe(snap)
        assertEquals(listOf("c", "b", "a"), charlas.map { it.id })
        assertNull(charlas[1].titulo)
        assertEquals("a", charlaAMostrar(charlas, "a"))
        assertEquals("b", charlaAMostrar(charlas, "ya no existe"))
        assertEquals("c", charlaAMostrar(charlas.filter { it.archivada }, null))
        assertNull(charlaAMostrar(charlasDe(json("{}")), "a"))
    }

    @Test
    fun `una marca se ve al tocarla y sigue si todavia no llego a Olimpo`() {
        val sinMarcas = sumarSesion(null, vista(hola, listo))
        assertNull(marcasVisibles(sinMarcas, emptyList())) // un Olimpo anterior: no se ofrece
        val vista = JsonObject(vista(hola, listo) + ("marcas" to Json.parseToJsonElement("""[{"entry_id":"m2","motivo":"esta_mal","comentario":null,"estado":"pendiente"}]""")))
        val chat = sumarSesion(null, vista)
        assertEquals(mapOf("m2" to Marca("esta_mal")), marcasVisibles(chat, emptyList()))
        val otra = MarcaPendiente("ses_2", "m2", Marca("no_sirvio"))
        var cola = sumarPendiente(listOf(otra), MarcaPendiente("ses_1", "m2", Marca("esta_mal", "era \"mañana\"\nno hoy")))
        assertEquals("era \"mañana\"\nno hoy", marcasVisibles(chat, cola)?.get("m2")?.comentario)
        assertEquals(cola, marcasDeTexto(marcasATexto(cola)))
        cola = sumarPendiente(cola, MarcaPendiente("ses_1", "m2", null))
        assertEquals(2, cola.size)
        assertEquals(emptyMap<String, Marca>(), marcasVisibles(chat, cola))
        assertEquals(cola, marcasDeTexto(marcasATexto(cola)))
        assertNull(marcasATexto(emptyList()))
        assertTrue(marcasDeTexto("roto").isEmpty() && marcasDeTexto(null).isEmpty())
    }

    @Test
    fun `los eventos del chat no piden refrescar todo`() {
        val ev = EventoSse(5, "sesion.entry", json("""{"sesion_id":"ses_1","seq":5}"""), "")
        assertFalse(aplicarEvento(EstadoDatos(ultimoSeq = 1), ev).necesitaRefresco)
        assertEquals(5L, aplicarEvento(EstadoDatos(ultimoSeq = 1), ev).ultimoSeq)
    }
}
