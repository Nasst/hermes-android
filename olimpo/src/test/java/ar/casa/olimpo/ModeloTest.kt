package ar.casa.olimpo

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ModeloTest {
    private fun json(texto: String): JsonObject = Json.parseToJsonElement(texto).jsonObject

    private fun tarjetaPermiso(estado: String = "pendiente", extra: String = ""): JsonObject = json(
        """{"id":"tar_1","tipo":"permiso","estado":"$estado","titulo":"Pedido de permiso: responder_mail",
           "creada_en":"2026-12-29T14:00:00-03:00","entorno_id":"ent_1","sesion_id":"ses_1",
           "motivo_asistente":{"texto":"para contestar a Pepito","origen":"asistente","confiable":false},
           "datos":{"operacion":"responder_mail","alcance":{"remitente":"pepito@ejemplo.com","adjuntos":false},
           "desde":"2026-12-29T14:00:00-03:00","hasta":"2026-12-29T18:00:00-03:00","usos_maximos":2,
           "resumen":"responder_mail acotado","deja_de_verse":"Santiago deja de ver cada respuesta" $extra}}"""
    )

    private fun tarjetaAccion(estado: String = "pendiente"): JsonObject = json(
        """{"id":"tar_2","tipo":"acciones","estado":"$estado","titulo":"Aprobar acción: responder_mail",
           "creada_en":"2026-12-29T14:00:00-03:00","entorno_id":"ent_1","sesion_id":"ses_1",
           "datos":{"accion_id":"acc_1","operacion":"responder_mail","resumen":"Responder a pepito@ejemplo.com",
           "objetivo":{"mail_id":"mail-1","remitente":"pepito@ejemplo.com"},"vence_en":"2026-12-30T14:00:00-03:00","estado":"esperando_permiso"}}"""
    )

    @Test fun lectorSseArmaEventoConIdEventoYData() {
        val lector = LectorSse()
        assertNull(lector.linea(": ping"))
        assertNull(lector.linea("id: 7"))
        assertNull(lector.linea("event: tarjeta.creada"))
        assertNull(lector.linea("data: {\"seq\":7,\"tipo\":\"tarjeta.creada\",\"payload\":{\"id\":\"tar_1\"}}"))
        val ev = lector.linea("")
        assertNotNull(ev)
        assertEquals(7L, ev!!.id)
        assertEquals("tarjeta.creada", ev.evento)
        assertEquals("tar_1", ev.data?.obj("payload")?.txt("id"))
    }

    @Test fun lectorSseMultilineaYDataInvalida() {
        val lector = LectorSse()
        lector.linea("event: raro")
        lector.linea("data: {")
        lector.linea("data: \"x\": 1}")
        val ev = lector.linea("")!!
        assertEquals("raro", ev.evento)
        assertEquals("1", ev.data?.txt("x"))
        lector.linea("event: roto")
        lector.linea("data: no-es-json")
        val roto = lector.linea("")!!
        assertNull(roto.data)
        assertEquals("no-es-json", roto.dataTexto)
    }

    @Test fun evaluarTarjetaConocidaYCompleta() {
        val permiso = evaluarTarjeta(tarjetaPermiso())
        assertTrue(permiso.conocida)
        assertTrue(permiso.completa)
        assertTrue(puedeAprobar(tarjetaPermiso()))
        assertTrue(puedeRechazar(tarjetaPermiso()))
        assertFalse(puedeAprobar(tarjetaPermiso("aprobada")))

        val accion = evaluarTarjeta(tarjetaAccion())
        assertTrue(accion.conocida)
        assertTrue(accion.completa)
        assertTrue(puedeAprobar(tarjetaAccion()))

        val entorno = json(
            """{"id":"tar_3","tipo":"entorno","estado":"pendiente","titulo":"Entorno: Programador",
               "creada_en":"2026-12-29T14:00:00-03:00","datos":{"tipo_agente":"programador","prompt":"Arreglá el bug"}}"""
        )
        assertTrue(evaluarTarjeta(entorno).completa)
        assertTrue(puedeAprobar(entorno))
    }

    @Test fun tarjetaDesconocidaOIncompletaNoSeAprueba() {
        val desconocida = json(
            """{"id":"tar_x","tipo":"inventada","estado":"pendiente","titulo":"Algo nuevo",
               "creada_en":"2026-12-29T14:00:00-03:00","datos":{"foo":"bar"}}"""
        )
        val ev = evaluarTarjeta(desconocida)
        assertFalse(ev.conocida)
        assertFalse(ev.completa)
        assertEquals("tipo_desconocido", ev.motivo)
        assertFalse(puedeAprobar(desconocida))
        assertTrue(puedeRechazar(desconocida))

        val permisoIncompleto = json(
            """{"id":"tar_1","tipo":"permiso","estado":"pendiente","titulo":"x",
               "creada_en":"2026-12-29T14:00:00-03:00","datos":{"operacion":"leer_url"}}"""
        )
        assertTrue(evaluarTarjeta(permisoIncompleto).conocida)
        assertFalse(evaluarTarjeta(permisoIncompleto).completa)
        assertFalse(puedeAprobar(permisoIncompleto))

        val sinDatos = json("""{"id":"tar_1","tipo":"acciones","estado":"pendiente","titulo":"x","creada_en":"t","datos":"no-es-objeto"}""")
        assertFalse(evaluarTarjeta(sinDatos).completa)
        assertFalse(puedeAprobar(sinDatos))
    }

    @Test fun resumenYCamposDinamicos() {
        val card = tarjetaPermiso()
        assertEquals("responder_mail acotado", resumenTarjeta(card))
        assertEquals("para contestar a Pepito", motivoTexto(card))
        val campos = camposDatos(card.obj("datos"))
        assertTrue(campos.any { it.first == "operacion" && it.second == "responder_mail" })
        assertTrue(campos.any { it.first == "alcance" && it.second.contains("pepito@ejemplo.com") })
        // campos nuevos que la app no conoce se muestran igual
        val conExtra = tarjetaPermiso(extra = """, "campo_futuro": {"a": [1, 2]}""")
        assertTrue(camposDatos(conExtra.obj("datos")).any { it.first == "campo_futuro" && it.second.contains("a") })
    }

    @Test fun snapshotYConsultasDerivadas() {
        val snap = json(
            """{"ultimo_seq": 12,
                "tarjetas":[{"id":"t2","tipo":"acciones","estado":"pendiente","titulo":"B","creada_en":"2026-12-29T15:00:00Z"},
                            {"id":"t1","tipo":"acciones","estado":"pendiente","titulo":"A","creada_en":"2026-12-29T14:00:00Z"},
                            {"id":"t3","tipo":"permiso","estado":"aprobada","titulo":"C","creada_en":"2026-12-29T13:00:00Z"}],
                "permisos":[{"id":"p1","operacion":"responder_mail","estado_efectivo":"vigente"},
                            {"id":"p2","operacion":"leer_url","estado_efectivo":"programado"},
                            {"id":"p3","operacion":"x","estado_efectivo":"revocada"},
                            {"id":"p4","operacion":"y","estado_efectivo":"agotado"}],
                "acciones":[{"id":"a1","operacion":"responder_mail","estado":"hecha","creado_en":"2026-12-29T14:00:00Z"},
                            {"id":"a2","operacion":"responder_mail","estado":"resultado_incierto","creado_en":"2026-12-29T16:00:00Z"}]}"""
        )
        val estado = estadoDesdeSnapshot(snap)
        assertEquals(12L, estado.ultimoSeq)
        assertEquals(listOf("t1", "t2"), estado.pendientes.map { it.txt("id") })
        assertEquals(setOf("p1", "p2"), estado.permisosVigentes.map { it.txt("id") }.toSet())
        assertEquals(listOf("a2", "a1"), estado.listaAcciones.map { it.txt("id") })
        // snapshot sin campos opcionales no explota
        assertEquals(EstadoDatos(), estadoDesdeSnapshot(JsonObject(emptyMap())))
    }

    @Test fun aplicarEventosYReconexion() {
        var estado = EstadoDatos(ultimoSeq = 10)
        val card = tarjetaPermiso()

        // evento viejo (seq <= ultimo) se ignora
        estado = aplicarEvento(estado, EventoSse(9, "tarjeta.creada", card, ""))
        assertTrue(estado.tarjetas.isEmpty())

        estado = aplicarEvento(estado, EventoSse(11, "tarjeta.creada", card, ""))
        assertEquals(11L, estado.ultimoSeq)
        assertEquals("tar_1", estado.pendientes.single().txt("id"))
        assertFalse(estado.necesitaRefresco)

        val decidida = tarjetaPermiso("aprobada")
        estado = aplicarEvento(estado, EventoSse(12, "tarjeta.decidida", decidida, ""))
        assertTrue(estado.pendientes.isEmpty())
        assertEquals("aprobada", estado.tarjetas["tar_1"]?.txt("estado"))

        val permiso = json("""{"id":"per_1","operacion":"responder_mail","estado_efectivo":"vigente"}""")
        estado = aplicarEvento(estado, EventoSse(13, "permiso.creado", permiso, ""))
        assertEquals(setOf("per_1"), estado.permisos.keys)
        val revocado = json("""{"id":"per_1","operacion":"responder_mail","estado_efectivo":"revocada"}""")
        estado = aplicarEvento(estado, EventoSse(14, "permiso.revocado", revocado, ""))
        assertTrue(estado.permisosVigentes.isEmpty())
    }

    @Test fun eventosNuevosODeAccionNoFallanYRefrescan() {
        val estado = EstadoDatos(ultimoSeq = 1)
        val porAccion = aplicarEvento(estado, EventoSse(2, "accion.hecha", json("""{"accion_id":"acc_1","estado":"hecha"}"""), ""))
        assertEquals(2L, porAccion.ultimoSeq)
        assertTrue(porAccion.necesitaRefresco)

        val desconocido = aplicarEvento(estado, EventoSse(3, "evento.del.futuro", json("""{"x":1}"""), ""))
        assertTrue(desconocido.necesitaRefresco)
        assertTrue("evento.del.futuro" in desconocido.eventosDesconocidos)

        val resync = aplicarEvento(estado, EventoSse(99, "resync", json("""{"seq":99}"""), ""))
        assertTrue(resync.necesitaRefresco)
        assertEquals(99L, resync.ultimoSeq)

        val sinPayload = aplicarEvento(estado, EventoSse(4, "tarjeta.creada", null, ""))
        assertTrue(sinPayload.necesitaRefresco)
    }

    @Test fun notificacionSoloParaPendientesNuevas() {
        val card = tarjetaPermiso()
        assertTrue(debeNotificar(card, emptySet()))
        assertFalse(debeNotificar(card, setOf("tar_1")))
        assertFalse(debeNotificar(tarjetaPermiso("aprobada"), emptySet()))
        assertFalse(debeNotificar(JsonObject(emptyMap()), emptySet()))
    }

    @Test fun permisoActivo() {
        assertTrue(permisoActivo(json("""{"estado_efectivo":"vigente"}""")))
        assertTrue(permisoActivo(json("""{"estado_efectivo":"programado"}""")))
        assertFalse(permisoActivo(json("""{"estado_efectivo":"revocada"}""")))
        assertFalse(permisoActivo(json("""{"estado_efectivo":"agotado"}""")))
    }
}
