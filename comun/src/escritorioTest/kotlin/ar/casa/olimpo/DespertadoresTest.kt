package ar.casa.olimpo

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class DespertadoresTest {
    private fun json(t: String) = Json.parseToJsonElement(t).jsonObject

    @Test
    fun `lee los de hora y los de mail`() {
        val hora = despertadorDe(json("""{"id":"d1","nombre":"Mails","nota":"Mirá","estado":"activo","hora":{"cuando":"2027-01-02T08:00:00","repite":"FREQ=DAILY"},
            "charla_id":null,"proxima":"2027-01-02T08:00:00-03:00","ultimas":[{"cuando":"2027-01-01T08:00:00-03:00","estado":"sin_novedad","resultado":"Nada"}]}"""))!!
        assertFalse(hora.porMail || hora.unaVez)
        assertNull(hora.charla)
        assertEquals("sin_novedad", hora.ultimas.single().estado)
        val mail = despertadorDe(json("""{"id":"d2","nombre":"Ana","nota":"x","estado":"pausado","frenado":"se pausó solo","problema":"otro",
            "mail":{"filtro":[{"campo":"remitente","es":["ana@otra.com"]},{"campo":"texto","contiene":["a","b"]}],"una_vez":true}}"""))!!
        assertTrue(mail.porMail && mail.unaVez)
        assertEquals(listOf(Condicion("remitente", true, listOf("ana@otra.com")), Condicion("texto", false, listOf("a", "b"))), mail.filtro)
        assertEquals("se pausó solo", mail.problema)
        assertNull(despertadorDe(json("{}")))
    }

    @Test
    fun `dice cada cuanto solo si entiende la regla entera`() {
        assertEquals(Repeticion.Diaria, repeticionDe("FREQ=DAILY;UNTIL=20270201T235959"))
        assertEquals(Repeticion.Horas(2), repeticionDe("FREQ=HOURLY;INTERVAL=2"))
        assertEquals(Repeticion.Semanal(listOf(1, 4)), repeticionDe("FREQ=WEEKLY;BYDAY=TH,MO"))
        assertEquals(Repeticion.Semanal(emptyList()), repeticionDe("FREQ=WEEKLY"))
        assertEquals(Repeticion.Mensual, repeticionDe("FREQ=MONTHLY"))
        for (r in listOf("FREQ=MONTHLY;BYDAY=1MO", "FREQ=DAILY;INTERVAL=2", "FREQ=HOURLY;BYHOUR=9,10", "FREQ=WEEKLY;BYDAY=1MO", "x")) assertEquals(r, Repeticion.Otra, repeticionDe(r))
    }

    @Test
    fun `dias y fechas para leer`() {
        assertEquals("Lunes", enLista(listOf("lunes"), "y"))
        assertEquals("Lunes, martes y jueves", enLista(listOf("lunes", "martes", "jueves"), "y"))
        assertEquals("2026-12-30T07:30-03:00", conZona("2026-12-30T07:30:00", java.time.ZoneId.of("America/Argentina/Buenos_Aires")))
        assertEquals("x", conZona("x"))
    }

    @Test
    fun `lo de un despertador no se avisa como respuesta y el chat dice cual fue`() {
        val vista = """{"id":"s","entries":[
            {"seq":1,"entry_id":"msg_1","rol":"usuario","datos":{"origen":"gateway","texto":"[Aviso del gateway] {\"despertador\": \"Mails\", \"nota\": \"x\"}"}},
            {"seq":2,"entry_id":"a1","rol":"asistente","datos":{"texto":"Nada","llamadas":[]}}],"pendientes":[]SUYAS}"""
        val chat = sumarSesion(null, json(vista.replace("SUYAS", ""","de_despertadores":["a1"]""")))
        assertNull(respuestaSinVer(chat, 0))
        assertEquals(ItemChat.Aviso("msg_1", "Mails"), itemsChat(chat).first())
        // Olimpo manda sólo las nuevas: las de antes se recuerdan.
        assertNull(respuestaSinVer(sumarSesion(chat, json("""{"id":"s","entries":[],"pendientes":[],"de_despertadores":[]}""")), 0))
        assertEquals("a1", respuestaSinVer(sumarSesion(null, json(vista.replace("SUYAS", ""))), 0)?.txt("entry_id"))
        assertNull(despertadorDelAviso("[Aviso del gateway] {\"accion\": 1}"))
    }

    @Test
    fun `un Olimpo anterior no muestra la pantalla`() {
        assertNull(estadoDesdeSnapshot(json("{}")).despertadores)
        assertEquals(EstadoDespertadores(2, emptyList()), estadoDesdeSnapshot(json("""{"despertadores":{"activos":2}}""")).despertadores)
    }

    @Test
    fun `avisa cada despertar una vez aunque la app haya estado cerrada`() {
        val e = estadoDespertadores(json("""{"activos":1,"avisos":[{"seq":9,"sesion_id":"s2","estado":"fallo","texto":"x","nombre":"B"},{"seq":7,"sesion_id":"s1","estado":"listo","texto":"Hay corte.","nombre":"A"}]}"""))!!
        assertEquals(emptyList<AvisoDespertador>(), e.sinVer(null))
        assertEquals(listOf(AvisoDespertador(7, "s1", "A", "Hay corte.", false), AvisoDespertador(9, "s2", "B", "x", true)), e.sinVer(0))
        assertEquals(listOf(9L), e.sinVer(7).map { it.seq })
        assertEquals(9L, e.ultimo)
    }
}
