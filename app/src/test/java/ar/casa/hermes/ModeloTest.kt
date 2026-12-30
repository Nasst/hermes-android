package ar.casa.hermes

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

private fun j(s: String) = Json.parseToJsonElement(s) as JsonObject

class ModeloTest {
    private var seq = 0
    private fun ev(tipo: String, payload: String = "{}", s: Int = ++seq) = j("""{"type":"$tipo","session_id":"a","payload":$payload,"replay_epoch":"e","seq":$s,"execution_generation":3}""")
    private fun Charla.y(tipo: String, payload: String = "{}") = aplicar(ev(tipo, payload), 1000L * seq)
    private fun viva() = Charla("a", epoca = "e").y("message.start", """{"user_submission_id":"u1","user_text":"hola"}""")

    @Test fun `una respuesta en vivo se arma por partes y no repite pedazos`() {
        var c = viva().y("message.delta", """{"text":"Hola ","segment":0,"offset":0}""").y("message.delta", """{"text":"vos","segment":0,"offset":5}""")
        c = c.y("message.delta", """{"text":"vos!","segment":0,"offset":5}""")
        assertEquals("Hola vos!", (c.items.last() as Suyo).texto)
        c = c.y("message.complete", """{"text":"Hola vos!","status":"complete"}""")
        assertEquals(listOf(Mio("u1", "hola"), "Hola vos!"), listOf(c.items[0], (c.items[2] as Suyo).texto))
        assertFalse(c.corriendo); assertFalse((c.items[2] as Suyo).enCurso)
    }

    @Test fun `un aviso viejo no se aplica dos veces`() {
        val c = viva().y("message.delta", """{"text":"x","offset":0}""")
        assertSame(c, c.aplicar(ev("message.delta", """{"text":"y"}""", c.seq.toInt()), 0))
    }

    @Test fun `lo dicho antes de una herramienta va al trabajo`() {
        val c = viva().y("message.delta", """{"text":"Miro.","offset":0}""").y("message.interim", """{"text":"Miro.","segment":0}""")
            .y("tool.start", """{"tool_id":"t","name":"terminal","context":"ls"}""").y("tool.complete", """{"tool_id":"t","name":"terminal","duration_s":2.5,"is_error":true}""")
        assertTrue(c.items.none { it is Suyo })
        val p = (c.items[1] as Trabajo).pasos
        assertEquals(listOf("Miro.", nombrePaso("terminal")), p.map { it.nombre }); assertEquals(2.5, p[1].segundos!!, 0.0); assertTrue(p[1].fallo)
    }

    @Test fun `la tarjeta trae todo el texto y se cierra una sola vez`() {
        var c = viva().y("approval.request", """{"kind":"approval","prompt_id":"p","command":"<x> (plugin approval rule)","description":"Uno\nDos","deadline_at":9.5,"choices":["once","deny","always"]}""")
        val t = c.tarjetas.single()
        assertEquals("Uno\nDos", t.texto); assertNull(t.comando); assertEquals(3, t.generacion); assertEquals(9500, t.vence)
        c = c.y("approval.settled", """{"prompt_id":"p"}""").resuelta("p", "once", 5)
        assertEquals("once", (c.items.last() as Tarjeta).respuesta); assertTrue(c.tarjetas.isEmpty())
        assertEquals("once", (c.y("approval.settled", """{"prompt_id":"p"}""").items.last() as Tarjeta).respuesta)
    }

    @Test fun `un comando peligroso se muestra`() =
        assertEquals("rm -rf x", viva().y("approval.request", """{"kind":"approval","prompt_id":"p","command":"rm -rf x","description":"borra"}""").tarjetas.single().comando)

    private val filas = """[{"role":"user","content":"mirá\n@image:/opt/data/cache/a.png","display_metadata":{"submission_id":"u1"},"timestamp":1},
        {"role":"assistant","content":"Voy.","message_uid":"m","timestamp":2,"tool_calls":[{"id":"t","function":{"name":"terminal","arguments":"{\"command\":\"ls\"}"}}]},
        {"role":"tool","content":"{\"error\":null}","tool_call_id":"t","timestamp":4},{"role":"assistant","content":"Listo","timestamp":5}]"""

    @Test fun `el historial queda igual que en vivo`() {
        val c = Charla("a").conFoto(j("""{"messages":$filas,"running":false,"replay_epoch":"e","last_sequence":9}"""))
        assertEquals(listOf("u1", "t-u1", "r-u1-0"), c.items.map { it.id })
        assertEquals(Mio("u1", "mirá", listOf("/opt/data/cache/a.png")), c.items[0])
        val p = (c.items[1] as Trabajo).pasos[1]; assertEquals("ls", p.detalle); assertEquals(2.0, p.segundos!!, 0.0); assertFalse(p.fallo)
    }

    @Test fun `reconectar no pierde lo no enviado ni duplica lo enviado`() {
        val c = Charla("a", items = listOf(Mio("u1", "mirá", envio = Envio.FALLO), Mio("u2", "otro", envio = Envio.FALLO))).conFoto(j("""{"messages":$filas}"""))
        assertEquals(1, c.items.count { it.id == "u1" }); assertEquals(Envio.LISTO, (c.items[0] as Mio).envio); assertEquals("u2", c.items.last().id)
    }

    @Test fun `al releer cada tarjeta queda con su mensaje`() {
        fun t(id: String) = Tarjeta(id, false, id, null, emptyList(), 0, 1, "deny", 1, "t-u1")
        val antes = Charla("a", items = listOf(Mio("u1", "mandalo"), Trabajo("t-u1", inicio = 1), t("primera"), Mio("local", "más corto"), t("segunda")))
        val c = antes.conFoto(j("""{"messages":[
            {"role":"user","content":"mandalo","message_uid":"u1","timestamp":1},{"role":"assistant","content":"No salió","message_uid":"m1","timestamp":2},
            {"role":"user","content":"más corto","message_uid":"u2","timestamp":3},{"role":"assistant","content":"Listo","message_uid":"m2","timestamp":4}]}"""))
        val orden = c.items.map { it.id }
        assertTrue(orden.toString(), orden.indexOf("primera") in 1 until orden.indexOf("u2") && orden.indexOf("segunda") == orden.indexOf("u2") + 1)
    }

    @Test fun `una tarjeta que ya no espera desaparece y una nueva entra`() {
        val c = viva().y("approval.request", """{"kind":"approval","prompt_id":"vieja","description":"x"}""")
            .conFoto(j("""{"messages_omitted":true,"running":true,"prompts":[{"kind":"clarify","prompt_id":"nueva","question":"¿?","choices":["a"]}]}"""))
        assertEquals("nueva", c.tarjetas.single().id); assertTrue(c.tarjetas.single().esPregunta)
    }

    @Test fun `un mensaje de voz se muestra sin el andamiaje`() =
        assertEquals("" to listOf("/opt/data/attachments/voice-message-1.m4a"), separar("MEDIA:/opt/data/attachments/voice-message-1.m4a\n\n$AVISO_VOZ"))

    @Test fun `un mensaje sumado mientras trabajaba se relee como propio y sin envoltorio`() {
        val c = viva().conFoto(j("""{"messages":[{"role":"user","content":"[OUT-OF-BAND USER MESSAGE — a direct message from the user]\nSumá una manzana.\n[/OUT-OF-BAND USER MESSAGE]","display_kind":"steer","display_metadata":{"submission_id":"s1"}}]}"""))
        assertEquals(Mio("s1", "Sumá una manzana."), c.items.first())
    }

    @Test fun `el aviso de rechazo no se ve en el mensaje`() =
        assertEquals("más corto" to emptyList<String>(), separar("más corto\n\n$AVISO_CAMBIO"))

    @Test fun `un archivo adjunto no muestra su contenido pegado`() =
        assertEquals("miralo" to listOf("attachments/n.txt"), separar("miralo\n@file:attachments/n.txt\n\n--- Attached Context ---\n\n📄 @file:attachments/n.txt (4 tokens)\n```\nhola\n```"))

    @Test fun `botones van y vuelven, y un archivo roto no rompe nada`() {
        assertEquals(deFabrica(), leerBotones(escribirBotones(deFabrica()))); assertNull(leerBotones("{no")); assertEquals(0, leerBotones("""[{"nombre":"x"}]""")!!.size)
    }

    @Test fun `markdown`() {
        val b = Markdown.bloques("# T\nuno\ndos\n\n- a\n  - b\n1. c\n\n| x | y |\n|---|---|\n| 1 | 2 |\n\n```kt\nval a\n```\n> q\n---\nMEDIA:/opt/data/a.png")
        assertEquals(listOf(Bloque.Titulo("T", 1), Bloque.Parrafo("uno\ndos"), Bloque.Punto("a", "•", 0), Bloque.Punto("b", "•", 1), Bloque.Punto("c", "1.", 0),
            Bloque.Tabla(listOf(listOf("x", "y"), listOf("1", "2"))), Bloque.Codigo("val a"), Bloque.Cita("q"), Bloque.Raya, Bloque.Medio("/opt/data/a.png")), b)
        assertEquals("negrita y a_b_c 2*3*4 fin", Markdown.plano("**negrita** y a_b_c 2*3*4 _fin_"))
    }

    @Test fun `los dos idiomas tienen los mismos textos y argumentos`() {
        fun textos(d: String) = Regex("<string name=\"(\\w+)\">(.*)</string>").findAll(java.io.File("src/main/res/$d/strings.xml").readText())
            .associate { m -> m.groupValues[1] to Regex("%\\d\\$[sd]").findAll(m.groupValues[2]).map { it.value }.toSet() }
        assertEquals(textos("values"), textos("values-es"))
        assertTrue(textos("values").size > 100)
    }

    @Test fun `el avance de un encargo se edita en su lugar, con el turno cerrado y al releer`() {
        fun aviso(t: String, k: String = "plugin-message:fachada:1") = """{"key":"$k","text":"$t","kind":"sticky"}"""
        var c = viva().y("notification.show", aviso("Ariadna #1 · empezando")).y("notification.show", aviso("disco lleno", "disk"))
            .y("message.complete", """{"text":"Le pregunté.","status":"complete"}""").y("notification.show", aviso("Ariadna #1 · buscando"))
        assertEquals(listOf("Ariadna #1 · buscando"), c.items.filterIsInstance<Avance>().map { it.texto })
        c = c.conFoto(j("""{"messages":[{"role":"user","content":"hola","display_metadata":{"submission_id":"u1"}},{"role":"assistant","content":"Le pregunté."}]}"""))
        assertEquals(listOf("Mio", "Avance", "Suyo"), c.items.map { it::class.simpleName })
        c = c.y("notification.show", aviso("✓ Ariadna #1 · terminó en 40 s"))
        assertEquals(listOf(false), c.items.filterIsInstance<Avance>().map { it.vivo })
        assertFalse(c.corriendo)
    }
}
