package ar.casa.olimpo

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class TeseoTest {
    private fun json(texto: String): JsonObject = Json.parseToJsonElement(texto).jsonObject

    private fun tarea(estado: String, extra: String = "") =
        """{"sesion_id":"ses_t","plantilla":"comparar","plantilla_nombre":"Comparar productos","accesos":"Todo internet","estado":"$estado","para_sesion":null,"empezado_en":"2026-12-31T20:00:00Z"$extra}"""

    private var seq = 0
    private fun entry(id: String, rol: String, datos: String) = """{"seq":${++seq},"entry_id":"$id","rol":"$rol","datos":$datos}"""
    private fun pide(id: String, tool: String, args: String) = entry(id, "asistente", """{"texto":"voy","llamadas":[{"id":"c","nombre":"$tool","argumentos":$args}]}""")
    private fun dio(id: String, resultado: String, extra: String = "", estado: String = "ok") =
        entry("$id:c", "herramienta", """{"texto":${JsonPrimitive("""{"estado":"$estado","resultado":$resultado}""")}$extra}""")

    private fun chat(teseo: String, vararg entries: String) =
        sumarSesion(null, json("""{"id":"ses_t","entorno_id":"e","entries":[${entries.joinToString(",")}],"pendientes":[],"cabeza":{"estado":"corriendo"},"teseo":$teseo}"""))

    private val recorrido = arrayOf(
        entry("u", "usuario", """{"texto":"un termo","origen":"santiago"}"""),
        pide("a", "navegador_abrir", """{"direccion":"https://duckduckgo.com/html/?q=termo+de+acero"}"""), dio("a", """{"direccion":"https://html.duckduckgo.com/html/?q=x"}"""),
        pide("b", "navegador_abrir", """{"direccion":"www.tienda.com.ar/termo"}"""), dio("b", "{}", estado = "error"),
        pide("c", "navegador_leer", """{"desde":8000}"""), dio("c", """{"direccion":"https://www.tienda.com.ar/termo"}"""),
        pide("d", "navegador_leer", """{"desde":28000}"""), dio("d", """{"direccion":"https://www.tienda.com.ar/termo"}"""),
        entry("r", "usuario", """{"texto":"[Aviso del gateway] seguí","origen":"gateway"}"""),
        pide("e", "navegador_captura", """{"nombre":"termo"}"""), dio("e", """{"direccion":"https://tienda.com.ar/termo"}""", ""","imagen":"olimpo:vis_1""""),
    )

    @Test
    fun `mientras trabaja se ve lo que hace y lo ultimo que miro`() {
        val c = chat(tarea("trabajando", ""","tarea":"un termo""""), *recorrido, pide("f", "navegador_clic", """{"ref":"e1"}"""))
        assertTrue(c.respondiendo)
        val (mio, hizo, captura) = itemsChat(c)
        assertEquals(ItemChat.Mio("u", "un termo", false), mio)
        assertEquals(
            listOf(
                PasoTeseo(QueHizo.BUSCAR, "termo de acero", EstadoPaso.LISTO), PasoTeseo(QueHizo.ABRIR, "tienda.com.ar", EstadoPaso.FALLO),
                PasoTeseo(QueHizo.LEER, "tienda.com.ar", EstadoPaso.LISTO), PasoTeseo(QueHizo.CAPTURA, "termo", EstadoPaso.LISTO),
                PasoTeseo(QueHizo.TOCAR, null, EstadoPaso.EN_CURSO),
            ),
            sinRepetir((hizo as ItemChat.Recorrido).pasos),
        )
        assertEquals(ItemChat.Captura("captura", "vis_1", "tienda.com.ar"), captura)
    }

    @Test
    fun `en la cola se ve el pedido aunque todavia no se le haya mandado`() {
        val items = itemsChat(chat(tarea("en_cola", ""","tarea":"un termo"""")))
        assertEquals(ItemChat.Mio("pedido", "un termo", false), items.first())
    }

    @Test
    fun `al terminar quedan el recorrido y lo entregado, sin su despedida`() {
        val fin = ""","tarea":"un termo","terminado_en":"2026-12-31T20:05:30Z","informe":"# Conviene","archivos":[{"id":"arc_1","nombre":"informe.md","tipo":"text/markdown","tamano":10,"vista":false}]"""
        val c = chat(tarea("termino", fin), *recorrido, pide("z", "terminar", """{"informe":"# Conviene"}"""), dio("z", "{}"), entry("y", "asistente", """{"texto":"Listo.","llamadas":[]}"""))
        assertFalse(c.respondiendo)
        val items = itemsChat(c)
        assertEquals(listOf("u", "a", "resultado"), items.map { it.clave })
        val d = (items.last() as ItemChat.Resultado).detalle
        assertEquals("informe.md", d.archivos.single().nombre)
        assertEquals(5L, minutosTeseo(d.tarea))
        assertEquals(12L, minutosTeseo(d.tarea.copy(terminada = null), Instant.parse("2026-12-31T20:12:10Z")))
    }

    @Test
    fun `la lista junta las charlas de los dos y un Olimpo anterior sigue igual`() {
        val sesiones = """"ultimo_seq":1,"sesiones":[{"id":"ses_t","tipo":"teseo","entorno_id":"e2","titulo":"Termo","actualizada_en":"2"},{"id":"ses_a","tipo":"asistente","entorno_id":"e1","actualizada_en":"1"}]"""
        val nuevo = estadoDesdeSnapshot(json("""{$sesiones,"teseo":{"prendido":true,"plantillas":[{"id":"comparar","nombre":"Comparar productos","para":"x","accesos":"y"}],"tareas":[${tarea("trabajando")}]}}"""))
        assertEquals(listOf("Comparar productos", null), nuevo.charlas.map { it.teseo?.plantilla })
        assertTrue(nuevo.teseo.prendido)
        assertEquals("ses_a", charlaAMostrar(nuevo.charlas, null)) // por defecto, la de Atenea aunque sea más vieja
        val viejo = estadoDesdeSnapshot(json("{$sesiones}"))
        assertEquals(listOf("ses_a"), viejo.charlas.map { it.id })
        assertFalse(viejo.teseo.prendido)
    }

    @Test
    fun `se avisan una vez las que lanzo la persona`() {
        fun t(id: String, fin: String?, atenea: String? = null) = id to TareaTeseo(id, "p", "P", "", if (fin == null) "trabajando" else "termino", atenea, null, fin)
        val e = EstadoTeseo(true, emptyList(), mapOf(t("a", "2026-12-31T20:00:00Z"), t("b", "2026-12-31T21:00:00Z"), t("c", "2026-12-31T22:00:00Z", "ses_a"), t("d", null)))
        assertEquals(emptyList<TareaTeseo>(), terminadasSinVer(e, null))
        assertEquals(listOf("b"), terminadasSinVer(e, "2026-12-31T20:00:00Z").map { it.sesion })
        assertEquals(emptyList<TareaTeseo>(), terminadasSinVer(e.copy(tareas = e.tareas.mapValues { it.value.copy(estado = "cortado") }), "2026-12-31T20:00:00Z"))
        assertEquals("2026-12-31T22:00:00Z", ultimaTerminada(e))
    }

    @Test
    fun `del informe se ve primero la conclusion`() {
        assertEquals("# Termo\n\n## Recomendación\n\nEl Bala.", principioInforme("# Termo\n\n## Recomendación\n\nEl Bala.\n\n## Tabla\n\nmucho"))
        assertNull(principioInforme("Conviene el Bala.\n\n```\n# no es un título\n```"))
    }
}
