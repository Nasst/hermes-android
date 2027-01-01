package ar.casa.olimpo

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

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

    private fun tarjetaAccion(
        estado: String = "pendiente",
        operacion: String = "responder_mail",
        resumen: String = "Responder a pepito@ejemplo.com",
    ): JsonObject = json(
        """{"id":"tar_2","tipo":"acciones","estado":"$estado","titulo":"Aprobar acción: $operacion",
           "creada_en":"2026-12-29T14:00:00-03:00","entorno_id":"ent_1","sesion_id":"ses_1",
           "expira_en":"2026-12-30T14:30:00-03:00",
           "motivo_asistente":{"texto":"Responder consulta general","origen":"asistente","confiable":false},
           "datos":{"accion_id":"acc_1","operacion":"$operacion","resumen":"$resumen",
           "objetivo":{"mail_id":"mail-1","remitente":"pepito@ejemplo.com","adjuntos":false},
           "vence_en":"2026-12-30T14:30:00-03:00","estado":"esperando_permiso"}}"""
    )

    private fun accionMail(respuesta: String): JsonObject = json(
        """{"id":"acc_1","entorno_id":"ent_1","sesion_id":"ses_1","operacion":"responder_mail",
            "estado":"esperando_permiso","resumen":"Responder a pepito@ejemplo.com",
            "argumentos":{"mail_id":"mail-1","respuesta":${JsonPrimitive(respuesta)}},
            "objetivo":{"mail_id":"mail-1","remitente":"pepito@ejemplo.com","adjuntos":false},
            "huella":"abc123def","vence_en":"2026-12-30T14:30:00-03:00"}"""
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
        assertEquals("tar_1", ev.data?.txt("id"))
        // Tal como llega de Olimpo, alcanza para agregarla sin recargar todo.
        val estado = aplicarEvento(EstadoDatos(ultimoSeq = 6), ev)
        assertEquals(setOf("tar_1"), estado.tarjetas.keys)
        assertFalse(estado.necesitaRefresco)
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

    @Test fun tarjetaDesconocidaOIncompletaIgualSePuedeAprobar() {
        val desconocida = json(
            """{"id":"tar_x","tipo":"inventada","estado":"pendiente","titulo":"Algo nuevo",
               "creada_en":"2026-12-29T14:00:00-03:00","datos":{"foo":"bar","campo_raro":"valor tal cual"}}"""
        )
        val ev = evaluarTarjeta(desconocida)
        assertFalse(ev.conocida)
        assertFalse(ev.completa)
        assertEquals("tipo_desconocido", ev.motivo)
        assertTrue("Aprobar debe estar habilitado en una desconocida pendiente", puedeAprobar(desconocida))
        assertTrue(puedeRechazar(desconocida))

        val permisoIncompleto = json(
            """{"id":"tar_1","tipo":"permiso","estado":"pendiente","titulo":"x",
               "creada_en":"2026-12-29T14:00:00-03:00","datos":{"operacion":"leer_url"}}"""
        )
        assertFalse(evaluarTarjeta(permisoIncompleto).completa)
        assertTrue(puedeAprobar(permisoIncompleto))

        val sinDatos = json("""{"id":"tar_1","tipo":"acciones","estado":"pendiente","titulo":"x","creada_en":"t","datos":"no-es-objeto"}""")
        assertFalse(evaluarTarjeta(sinDatos).completa)
        assertTrue(puedeAprobar(sinDatos))
    }

    @Test fun resumenYCamposDinamicos() {
        val card = tarjetaPermiso()
        assertEquals("responder_mail acotado", resumenTarjeta(card))
        assertEquals("para contestar a Pepito", motivoTexto(card))
        val campos = camposDatos(card.obj("datos"))
        assertTrue(campos.any { it.first == "operacion" && it.second == "responder_mail" })
        assertTrue(campos.any { it.first == "alcance" && it.second.contains("pepito@ejemplo.com") })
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
        assertEquals(EstadoDatos(servidorViejo = true), estadoDesdeSnapshot(JsonObject(emptyMap())))
    }

    @Test fun aplicarEventosYReconexion() {
        var estado = EstadoDatos(ultimoSeq = 10)
        val card = tarjetaPermiso()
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

    @Test fun versiones() {
        assertTrue(esMasNueva("0.10.0", "0.9.9"))
        assertFalse(esMasNueva("0.1.0", "0.1.0"))
        assertFalse(esMasNueva("rara", "0.1.0"))
        assertTrue(estadoDesdeSnapshot(json("""{"ultimo_seq":1}""")).servidorViejo)
        assertFalse(estadoDesdeSnapshot(json("""{"ultimo_seq":1,"api":7}""")).servidorViejo)
    }

    @Test fun whatsapp() {
        val e = estadoDesdeSnapshot(json("""{"ultimo_seq":1,"whatsapp":{"disponible":true,"prendido":false}}"""))
        assertEquals(EstadoWhatsapp(disponible = true, prendido = false), e.whatsapp)
        assertFalse(estadoDesdeSnapshot(json("""{"ultimo_seq":1}""")).whatsapp.disponible) // un Olimpo de antes
        val v = vinculoWhatsapp(json("""{"disponible":true,"prendido":false,"estado":"vinculando","codigo":"ABCD-1234","error":null,"chats":0,"mensajes":0}"""))
        assertEquals(VinculoWhatsapp("vinculando", "ABCD-1234", null, 0, 0), v)
        assertFalse(v.vinculado)
        assertTrue(vinculoWhatsapp(json("""{"estado":"sin_conexion"}""")).vinculado)
    }

    @Test fun mailDelEstadoYDireccionDeLaAgenda() {
        val e = estadoDesdeSnapshot(json("""{"ultimo_seq":1,"mail":{"prendido":false,"completo":true},"agenda":{"disponible":true,"usuario":"ana","puerto":5232}}"""))
        assertEquals(EstadoMail(prendido = false, completo = true), e.mail)
        assertEquals("ana" to 5232, e.agenda.usuario to e.agenda.puerto)
        assertEquals("http://127.0.0.1:5232", direccionAgenda("http://127.0.0.1:8788/", 5232))
        assertEquals("http://127.0.0.1:5232", direccionAgenda("http://localhost:8788", 5232))
        // En un servidor, el mismo equipo y la misma seguridad. Un nombre que sólo empieza igual es otro equipo.
        assertEquals("https://olimpo.ejemplo.ts.net:5233", direccionAgenda("https://olimpo.ejemplo.ts.net:8788/", 5233))
        assertEquals("https://olimpo.ejemplo.ts.net:5233", direccionAgenda("https://olimpo.ejemplo.ts.net", 5233))
        assertEquals("http://localhost.ejemplo.com:5232", direccionAgenda("http://localhost.ejemplo.com/", 5232))
        assertEquals(null, direccionAgenda("", 5232))
        assertEquals(null, direccionAgenda("http://127.0.0.1:8788/", null))
    }

    @Test fun agendaDelEstado() {
        val e = estadoDesdeSnapshot(json("""{"ultimo_seq":1,"agenda":{"disponible":true,"calendario":false,"tareas":true,"clave":false}}"""))
        assertEquals(EstadoAgenda(disponible = true, tareas = true), e.agenda)
        // Un Olimpo sin agenda no la muestra prendida.
        assertEquals(EstadoAgenda(), estadoDesdeSnapshot(json("""{"ultimo_seq":1}""")).agenda)
        val nuevo = aplicarEvento(e, EventoSse(2, "agenda.cambio", json("{}"), ""))
        assertTrue(nuevo.necesitaRefresco && nuevo.eventosDesconocidos.isEmpty())
    }

    @Test fun secretosDelEstadoYAvisoDeOtroEquipo() {
        val e = estadoDesdeSnapshot(json("""{"ultimo_seq":9,"app_id":"app_pc","secretos":{"puede":true,"faltan":["modelo_api_key"],
            "ultimo_cambio":{"seq":7,"tipo":"secreto.borrado","nombre":"modelo_api_key","app_id":"app_cel","por":"celular"}}}"""))
        assertTrue(e.secretos.puede)
        assertEquals(listOf("modelo_api_key"), e.secretos.faltan)
        assertEquals(CambioSecreto(7, "modelo_api_key", true, "app_cel", "celular"), cambioAjenoSinVer(e, 3))
        assertNull(cambioAjenoSinVer(e, null)) // recién conectado
        assertNull(cambioAjenoSinVer(e, 7)) // ya avisado
        assertNull(cambioAjenoSinVer(e.copy(appId = "app_cel"), 3)) // lo hizo este equipo
        // Un Olimpo anterior no manda nada de esto.
        assertEquals(EstadoSecretos(), estadoDesdeSnapshot(json("""{"ultimo_seq":1}""")).secretos)

        val ev = aplicarEvento(e, EventoSse(10, "secreto.guardado", json("""{"nombre":"x","app_id":null,"por":null}"""), ""))
        assertTrue(ev.necesitaRefresco)
        assertTrue(ev.eventosDesconocidos.isEmpty())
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

    // ---- Detalle: texto corto, largo, contenido que no carga y tarjeta desconocida

    @Test fun detalleMailCortoSeMuestraEnteroYAprobarHabilitado() {
        val respuesta = "Hola Pepito, gracias por escribir. Te respondo en un rato."
        val d = construirDetalle(tarjetaAccion(), accionMail(respuesta))
        assertTrue(d.conocida && d.completa)
        assertTrue(d.avisos.isEmpty())
        assertTrue("Aprobar habilitado con texto corto", d.puedeAprobar)
        assertEquals("responder_mail", d.operacion)
        assertEquals("pepito@ejemplo.com", d.destinatario)
        assertEquals(false, d.adjuntos)
        assertNotNull(d.texto)
        assertFalse(d.texto!!.esLargo)
        assertEquals(respuesta, d.texto!!.completo)
        assertEquals(respuesta, d.texto!!.vistaPrevia)
        assertNull(d.texto!!.etiquetaBoton)
        assertEquals("Responder consulta general", d.motivo)
        assertEquals("2026-12-30T14:30:00-03:00", d.venceEn)
        // IDs, hash y objetivo van a técnicos, no a los campos de decisión
        assertTrue(d.tecnicos.any { it.clave == "huella" && it.valor == "abc123def" })
        assertTrue(d.tecnicos.any { it.clave == "accion_id" && it.valor == "acc_1" })
        assertTrue(d.tecnicos.any { it.clave == "mail_id" && it.valor == "mail-1" })
        assertTrue(d.campos.none { it.clave == "huella" || it.clave == "accion_id" || it.clave == "mail_id" })
        assertTrue(d.jsonTarjeta!!.contains("tar_2"))
        assertTrue(d.jsonAccion!!.contains(respuesta))
    }

    @Test fun detalleDeUnMailNuevoMuestraATodosLosQueLoReciben() {
        val accion = json(
            """{"operacion":"enviar_mail","argumentos":{"para":["ana@x.com","beto@x.com"],"cc":["caro@x.com"],"asunto":"Hola","texto":"Va el informe"},
                "objetivo":{"para":["ana@x.com","beto@x.com"],"cc":["caro@x.com"],"asunto":"Hola","adjuntos":false,"atencion":"Ojo con esto"}}""",
        )
        val d = construirDetalle(tarjetaAccion(operacion = "enviar_mail"), accion)
        assertEquals("ana@x.com\nbeto@x.com", d.destinatario)
        assertEquals("Va el informe", d.texto!!.completo)
        assertEquals(
            listOf(CampoLegible("cc", "caro@x.com"), CampoLegible("asunto", "Hola"), CampoLegible("atencion", "Ojo con esto")),
            d.campos,
        )
    }

    @Test fun elQueSaleDespuesDiceCuandoAntesQueTodo() {
        val accion = json(
            """{"operacion":"enviar_mail","argumentos":{"para":["ana@x.com"],"asunto":"Hola","texto":"Va","para_despues":{"cuando":"2027-01-02T09:00"}},
                "objetivo":{"para":["ana@x.com"],"cc":[],"asunto":"Hola","adjuntos":false},"para_despues":{"cuando_sale":"El sábado 2/1/2027 a las 09:00"}}""",
        )
        val d = construirDetalle(tarjetaAccion(operacion = "enviar_mail"), accion)
        assertEquals(listOf(CampoLegible("cuando_sale", "El sábado 2/1/2027 a las 09:00"), CampoLegible("asunto", "Hola")), d.campos)
    }

    @Test fun detalleMailLargoMuestraPrimerasLineasYBotonMailCompleto() {
        val largo = (1..8).joinToString("\n") { i ->
            ("Párrafo $i: " + "esto es una respuesta larga para probar que se muestra solo un adelanto. ".repeat(3)).trimEnd()
        }
        val d = construirDetalle(tarjetaAccion(), accionMail(largo))
        assertTrue(d.puedeAprobar)
        assertTrue(d.avisos.isEmpty())
        assertNotNull(d.texto)
        val t = d.texto!!
        assertTrue(t.esLargo)
        assertEquals(largo, t.completo)
        assertEquals(EtiquetaContenido.MAIL_COMPLETO, t.etiquetaBoton)
        assertTrue("La vista previa debe avisar que hay más texto", t.vistaPrevia.contains("…"))
        assertFalse("La vista previa no debe ser el texto completo", t.vistaPrevia == largo)
        assertTrue(t.vistaPrevia.startsWith("Párrafo 1:"))
        val lineasPreview = t.vistaPrevia.lines()
        assertTrue(lineasPreview.size <= 4)
    }

    @Test fun detalleContenidoQueNoCargaAvisaPeroDejaAprobar() {
        val d = construirDetalle(tarjetaAccion(), accion = null, errorContenido = true)
        assertTrue("Aprobar habilitado aunque no cargue el contenido", d.puedeAprobar)
        assertTrue(AvisoDetalle.CONTENIDO_NO_CARGO in d.avisos)
        assertNull(d.texto)
        assertTrue(d.campos.any { it.clave == "resumen" })
        assertEquals("pepito@ejemplo.com", d.destinatario)
    }

    @Test fun detalleTarjetaDesconocidaAvisaMuestraCamposTalCualYDejaAprobar() {
        val card = json(
            """{"id":"tar_rara","tipo":"tarjeta_futura","estado":"pendiente","titulo":"Algo nuevo",
                "creada_en":"2026-12-29T14:00:00-03:00","entorno_id":"ent_1","sesion_id":"ses_1",
                "motivo_asistente":{"texto":"motivo de prueba","origen":"asistente","confiable":false},
                "datos":{"foo":"bar","campo_desconocido":"valor tal cual","numero":7}}"""
        )
        val d = construirDetalle(card, null)
        assertFalse(d.conocida)
        assertTrue(d.puedeAprobar)
        assertTrue(AvisoDetalle.TARJETA_DESCONOCIDA in d.avisos)
        assertTrue(d.campos.any { it.clave == "foo" && it.valor == "bar" })
        assertTrue(d.campos.any { it.clave == "campo_desconocido" && it.valor == "valor tal cual" })
        assertTrue(d.campos.any { it.clave == "numero" && it.valor == "7" })
        assertEquals("motivo de prueba", d.motivo)
        assertTrue(d.jsonTarjeta!!.contains("tarjeta_futura"))
    }

    @Test fun detalleOperacionDesconocidaUsaEtiquetaGenerica() {
        val largo = "Contenido desconocido que es bastante largo. ".repeat(8)
        val card = tarjetaAccion(operacion = "operacion_rara", resumen = "Resumen corto")
        val acc = json(
            """{"id":"acc_9","operacion":"operacion_rara","estado":"esperando_permiso",
                "argumentos":{"texto_extenso":${JsonPrimitive(largo)},"otro_campo":"dato visible"}}"""
        )
        val d = construirDetalle(card, acc)
        assertTrue(d.puedeAprobar)
        assertNotNull(d.texto)
        assertTrue(d.texto!!.esLargo)
        assertEquals(EtiquetaContenido.CONTENIDO_COMPLETO, d.texto!!.etiquetaBoton)
        assertEquals("texto_extenso", d.claveContenido)
        assertTrue(d.campos.any { it.clave == "otro_campo" && it.valor == "dato visible" })
    }

    @Test fun detallePagoMuestraConceptoYMonto() {
        val card = tarjetaAccion(operacion = "pagar_demo", resumen = "Pagar 1500 por Prueba de compra")
        val acc = json(
            """{"id":"acc_2","operacion":"pagar_demo","estado":"esperando_permiso",
                "argumentos":{"concepto":"Prueba de compra","monto":1500},"objetivo":{"concepto":"Prueba de compra","monto":1500}}"""
        )
        val d = construirDetalle(card, acc)
        assertTrue(d.puedeAprobar)
        assertTrue(d.avisos.isEmpty())
        assertEquals("pagar_demo", d.operacion)
        assertNull(d.texto)
        assertTrue(d.campos.any { it.clave == "concepto" && it.valor == "Prueba de compra" })
        assertTrue(d.campos.any { it.clave == "monto" && it.valor == "1500" })
    }

    @Test fun detallePermisoMuestraAlcanceUsosYDejaDeVerse() {
        val d = construirDetalle(tarjetaPermiso(), null)
        assertTrue(d.puedeAprobar)
        assertEquals("pendiente", d.estado)
        assertTrue(d.avisos.isEmpty())
        assertEquals("responder_mail", d.operacion)
        assertTrue(d.campos.any { it.clave == "remitente" && it.valor == "pepito@ejemplo.com" })
        assertTrue(d.campos.any { it.clave == "adjuntos" && it.valor == "false" })
        assertTrue(d.campos.any { it.clave == "usos_maximos" && it.valor == "2" })
        assertTrue(d.campos.any { it.clave == "deja_de_verse" && it.valor.contains("Santiago deja de ver") })
        assertEquals("para contestar a Pepito", d.motivo)
        assertTrue(d.tecnicos.any { it.clave == "id" && it.valor == "tar_1" })
    }

    @Test fun detalleTarjetaIncompletaAvisaYDejaAprobar() {
        val card = json(
            """{"id":"tar_inc","tipo":"permiso","estado":"pendiente","titulo":"Incompleta",
                "creada_en":"2026-12-29T14:00:00-03:00","datos":{"operacion":"leer_url"}}"""
        )
        val d = construirDetalle(card, null)
        assertTrue(d.puedeAprobar)
        assertTrue(AvisoDetalle.TARJETA_INCOMPLETA in d.avisos)
        assertEquals("leer_url", d.operacion)
    }

    @Test fun fechaAmigableMananaHoyAyerYOtra() {
        val zona = ZoneOffset.ofHours(-3)
        val ahora = Instant.parse("2026-12-29T21:00:00Z") // 29/12 18:00 en -03
        val manana = fechaAmigable("2026-12-30T14:54:13-03:00", ahora, zona, Locale.forLanguageTag("es-AR"))!!
        assertEquals(DiaRelativo.MANANA, manana.dia)
        assertEquals("14:54", manana.hora)
        assertEquals(DiaRelativo.HOY, fechaAmigable("2026-12-29T23:30:00-03:00", ahora, zona, Locale.forLanguageTag("es-AR"))!!.dia)
        assertEquals("23:30", fechaAmigable("2026-12-29T23:30:00-03:00", ahora, zona, Locale.forLanguageTag("es-AR"))!!.hora)
        assertEquals(DiaRelativo.AYER, fechaAmigable("2026-12-28T08:05:00-03:00", ahora, zona, Locale.forLanguageTag("es-AR"))!!.dia)
        val otra = fechaAmigable("2027-01-05T09:00:00-03:00", ahora, zona, Locale.forLanguageTag("es-AR"))!!
        assertEquals(DiaRelativo.OTRO, otra.dia)
        assertEquals("09:00", otra.hora)
        assertEquals("5 ene 2027", otra.fechaCorta)
        assertNull(fechaAmigable("no-es-fecha"))
        assertNull(fechaAmigable(null))
    }

    // ---- Permisos: lectura sin fechas, origen de fábrica y sin vencimiento

    @Test fun permisoLecturaSinFechasUsaVigenciaPorDefectoYNoEsIncompleto() {
        val card = json(
            """{"id":"tar_lec","tipo":"permiso","estado":"pendiente","titulo":"Pedido de permiso: leer_url",
               "creada_en":"2026-12-29T14:00:00-03:00","expira_en":"2026-12-29T16:00:00-03:00",
               "motivo_asistente":{"texto":"Leer una página","origen":"asistente","confiable":false},
               "datos":{"operacion":"leer_url","alcance":{"dominios":["ejemplo.com"]},
               "desde":null,"hasta":null,"usos_maximos":1,"vigencia_por_defecto_seg":1800,
               "resumen":"leer_url con alcance dominios = ejemplo.com, de la aprobación a 30 minutos después de aprobarse, hasta 1 uso.",
               "deja_de_verse":"Mientras el permiso esté vigente, Santiago deja de ver cada pedido individual de leer_url."}}"""
        )
        val ev = evaluarTarjeta(card)
        assertTrue(ev.conocida)
        assertTrue("Con desde/hasta nulos y vigencia por defecto no es incompleta", ev.completa)
        val d = construirDetalle(card, null)
        assertTrue(d.avisos.isEmpty())
        assertTrue(d.puedeAprobar)
        assertEquals(1800L, segundosVigenciaPorDefecto(card.obj("datos")))
        assertTrue(d.campos.any { it.clave == "vigencia_por_defecto_seg" && it.valor == "1800" })
        assertTrue("No se muestra un Desde vacío", d.campos.none { it.clave == "desde" })
        assertTrue("No se muestra un Hasta vacío", d.campos.none { it.clave == "hasta" })
        assertEquals("2026-12-29T16:00:00-03:00", d.venceEn)
        assertTrue(d.jsonTarjeta!!.contains("\"desde\": null"))

        val sinVigencia = json(
            """{"id":"tar_lec2","tipo":"permiso","estado":"pendiente","titulo":"x","creada_en":"2026-12-29T14:00:00-03:00",
               "datos":{"operacion":"leer_url","alcance":{"dominios":["ejemplo.com"]},"desde":null,"hasta":null}}"""
        )
        assertFalse(evaluarTarjeta(sinVigencia).completa)
        assertTrue(puedeAprobar(sinVigencia))
    }

    @Test fun duracionLegibleConvierteSegundos() {
        assertEquals(DuracionLegible(30, UnidadDuracion.MINUTOS), duracionLegible(1800))
        assertEquals(DuracionLegible(2, UnidadDuracion.HORAS), duracionLegible(7200))
        assertEquals(DuracionLegible(1, UnidadDuracion.DIAS), duracionLegible(86400))
        assertEquals(DuracionLegible(90, UnidadDuracion.SEGUNDOS), duracionLegible(90))
        assertNull(duracionLegible(null))
        assertNull(duracionLegible(0))
        assertNull(duracionLegible(-5))
        assertEquals(1800L, segundosVigenciaPorDefecto(json("""{"vigencia_por_defecto_seg":1800}""")))
        assertNull(segundosVigenciaPorDefecto(json("""{"vigencia_por_defecto_seg":null}""")))
        assertNull(segundosVigenciaPorDefecto(null))
    }

    @Test fun fechaAnio2999EsSinVencimiento() {
        assertTrue(esSinVencimiento("2999-01-01T00:00:00Z"))
        assertTrue("En hora local -03 el 2999 UTC cae el 31/12/2998", esSinVencimiento("2998-12-31T21:00:00-03:00"))
        assertFalse(esSinVencimiento("2026-12-29T14:00:00-03:00"))
        assertFalse(esSinVencimiento("no-es-fecha"))
        assertFalse(esSinVencimiento(null))
    }

    @Test fun permisoOrigenTipoAgenteSeMuestraComoDeFabrica() {
        assertTrue(esOrigenDeFabrica("tipo_agente"))
        assertFalse(esOrigenDeFabrica("pedido"))
        assertFalse(esOrigenDeFabrica(null))
        val card = json(
            """{"id":"tar_perm","tipo":"permiso","estado":"pendiente","titulo":"Permiso","creada_en":"2026-12-29T14:00:00-03:00",
               "datos":{"operacion":"responder_mail","alcance":{"remitente":"pepito@ejemplo.com"},
               "desde":"2026-12-29T14:00:00-03:00","hasta":"2999-01-01T00:00:00Z","origen":"tipo_agente","usos_maximos":null}}"""
        )
        val d = construirDetalle(card, null)
        assertTrue(d.avisos.isEmpty())
        assertTrue(d.puedeAprobar)
        assertTrue(d.campos.any { it.clave == "origen" && it.valor == "tipo_agente" })
        assertEquals("2999-01-01T00:00:00Z", d.campos.first { it.clave == "hasta" }.valor)
        assertEquals("2999-01-01T00:00:00Z", d.venceEn)

        val conOrigenSolicitud = json(
            """{"id":"tar_perm2","tipo":"permiso","estado":"pendiente","titulo":"Permiso","creada_en":"2026-12-29T14:00:00-03:00",
               "datos":{"operacion":"responder_mail","alcance":{"remitente":"pepito@ejemplo.com"},
               "desde":"2026-12-29T14:00:00-03:00","hasta":"2026-12-29T18:00:00-03:00","origen_solicitud":"tipo_agente"}}"""
        )
        val d2 = construirDetalle(conOrigenSolicitud, null)
        assertTrue(d2.campos.any { it.clave == "origen" && it.valor == "tipo_agente" })
    }
}
