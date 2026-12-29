package ar.casa.olimpo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
private fun etiquetaTipoUi(tipo: String?): String = when (tipo) {
    "permiso" -> stringResource(R.string.tipo_permiso)
    "acciones" -> stringResource(R.string.tipo_acciones)
    "entorno" -> stringResource(R.string.tipo_entorno)
    else -> stringResource(R.string.tipo_desconocido, tipo ?: "?")
}

@Composable
private fun etiquetaCampoUi(k: String): String = when (k) {
    "operacion" -> stringResource(R.string.campo_operacion)
    "alcance" -> stringResource(R.string.campo_alcance)
    "resumen" -> stringResource(R.string.campo_resumen)
    "desde" -> stringResource(R.string.campo_desde)
    "hasta" -> stringResource(R.string.campo_hasta)
    "usos_maximos" -> stringResource(R.string.campo_usos_maximos)
    "deja_de_verse" -> stringResource(R.string.campo_deja_de_verse)
    "prompt" -> stringResource(R.string.campo_prompt)
    "tipo_agente" -> stringResource(R.string.campo_tipo_agente)
    "accesos" -> stringResource(R.string.campo_accesos)
    "referencias" -> stringResource(R.string.campo_referencias)
    else -> k
}

@Composable
private fun colorEstado(estado: String): Color = when (estado) {
    "pendiente", "esperando_permiso", "registrada", "programado" -> col.acc
    "hecha", "aprobada", "vigente" -> col.ok
    "resultado_incierto" -> col.danger
    "fallida", "rechazada", "vencida", "revocada", "agotado" -> col.mut
    else -> col.mut
}

private val HORA = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

@Composable
fun RaizOlimpo(tarjetaInicial: String?, alConsumirTarjeta: () -> Unit) {
    val configurado = Nucleo.configurado
    var detalle by remember { mutableStateOf<String?>(null) }
    var ajustes by remember { mutableStateOf(false) }
    var pestana by remember { mutableIntStateOf(0) }

    LaunchedEffect(tarjetaInicial) {
        if (!tarjetaInicial.isNullOrBlank()) {
            detalle = tarjetaInicial
            alConsumirTarjeta()
        }
    }
    BackHandler(enabled = configurado && (detalle != null || ajustes)) {
        if (ajustes) ajustes = false else detalle = null
    }

    Box(Modifier.fillMaxSize().background(col.bg).systemBarsPadding().imePadding()) {
        if (!configurado) {
            PantallaEntrada()
        } else if (ajustes) {
            PantallaAjustes(alVolver = { ajustes = false })
        } else {
            val abierta = detalle
            if (abierta != null) {
                PantallaDetalle(id = abierta, alVolver = { detalle = null })
            } else {
                Column(Modifier.fillMaxSize()) {
                    BarraSuperior(alAjustes = { ajustes = true })
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (pestana) {
                            0 -> PantallaTarjetas(alAbrir = { detalle = it })
                            1 -> PantallaPermisos()
                            2 -> PantallaAcciones()
                            else -> PantallaChatProximamente()
                        }
                    }
                    BarraInferior(pestana = pestana, alElegir = { pestana = it })
                }
            }
        }
    }
}

@Composable
private fun BarraSuperior(alAjustes: () -> Unit) {
    val conexion = Nucleo.conexion
    val (color, texto) = when (conexion) {
        EstadoConexion.EN_VIVO -> col.ok to stringResource(R.string.en_vivo)
        EstadoConexion.CONECTANDO -> col.acc to stringResource(R.string.conectando)
        EstadoConexion.RECONECTANDO -> col.acc to stringResource(R.string.reconectando)
        EstadoConexion.ERROR_TOKEN -> col.danger to stringResource(R.string.token_rechazado)
        EstadoConexion.SIN_CONFIG -> col.mut to stringResource(R.string.sin_conexion)
    }
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Olimpo", tam = 23.0, peso = 700)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
            Spacer(Modifier.width(5.dp))
            Txt(texto, tam = 12.5, peso = 600, color = color, lineas = 1)
            Spacer(Modifier.weight(1f))
            BotonIcono(Ic.refrescar, stringResource(R.string.reintentar), toque = { Nucleo.refrescar() })
            BotonIcono(Ic.ajustes, stringResource(R.string.ajustes), toque = alAjustes)
        }
        val problema = Nucleo.problema
        if (problema != null && conexion != EstadoConexion.EN_VIVO) {
            Txt(problema, tam = 12.5, color = col.danger, lineas = 2, m = Modifier.padding(start = 2.dp))
        } else {
            Nucleo.ultimaActualizacion?.let { ms ->
                Txt(stringResource(R.string.actualizado, HORA.format(Instant.ofEpochMilli(ms))), tam = 12.0, color = col.mut)
            }
        }
    }
}

@Composable
private fun BarraInferior(pestana: Int, alElegir: (Int) -> Unit) {
    val items = listOf(
        Triple(Ic.escudo, R.string.tarjetas, 0),
        Triple(Ic.candado, R.string.permisos, 1),
        Triple(Ic.rayo, R.string.acciones, 2),
        Triple(Ic.reloj, R.string.chat, 3),
    )
    Row(
        Modifier.fillMaxWidth().background(col.bg).border(1.dp, col.line, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        items.forEach { (icono, etiqueta, indice) ->
            val activo = pestana == indice
            val color = if (activo) col.acc else col.mut
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { alElegir(indice) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icono(icono, 21.dp, color)
                Txt(stringResource(etiqueta), tam = 11.5, peso = if (activo) 700 else 500, color = color, lineas = 1)
            }
        }
    }
}

@Composable
private fun Campo(
    valor: String,
    alCambiar: (String) -> Unit,
    etiqueta: String,
    m: Modifier = Modifier,
    clave: Boolean = false,
    tipo: KeyboardType = KeyboardType.Text,
    ejemplo: String = "",
    lineas: Int = 1,
) {
    Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(etiqueta, tam = 14.0, peso = 600, color = col.mut)
        BasicTextField(
            value = valor,
            onValueChange = alCambiar,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = etiqueta },
            singleLine = lineas == 1,
            minLines = lineas,
            textStyle = TextStyle(color = col.ink, fontSize = 16.sp, fontFamily = Figtree),
            cursorBrush = SolidColor(col.acc),
            visualTransformation = if (clave) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = tipo),
            decorationBox = { interior ->
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(col.soft)
                        .border(1.dp, col.line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (valor.isEmpty() && ejemplo.isNotEmpty()) Txt(ejemplo, color = col.mut, tam = 15.5)
                    interior()
                }
            },
        )
    }
}

@Composable
private fun FilaSwitch(titulo: String, valor: Boolean, alCambiar: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Txt(titulo, Modifier.weight(1f), tam = 15.0)
        Switch(
            checked = valor,
            onCheckedChange = alCambiar,
            colors = SwitchDefaults.colors(
                checkedThumbColor = col.onacc, checkedTrackColor = col.acc,
                uncheckedThumbColor = col.mut, uncheckedTrackColor = col.soft,
            ),
        )
    }
}

@Composable
private fun PantallaEntrada() {
    var direccion by remember { mutableStateOf(Nucleo.servidor) }
    var token by remember { mutableStateOf("") }
    var avisos by remember { mutableStateOf(Nucleo.segundoPlano) }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(18.dp))
        Box(Modifier.size(68.dp).clip(RoundedCornerShape(20.dp)).background(col.sheet).border(1.dp, col.line, RoundedCornerShape(20.dp)), Alignment.Center) {
            Image(painterResource(R.drawable.olimpo), null, Modifier.requiredSize(92.dp))
        }
        Txt(stringResource(R.string.conectar_titulo), tam = 27.0, peso = 700)
        Campo(direccion, { direccion = it }, stringResource(R.string.direccion), tipo = KeyboardType.Uri, ejemplo = stringResource(R.string.direccion_ej))
        Campo(token, { token = it }, stringResource(R.string.token), clave = true, tipo = KeyboardType.Password)
        Txt(stringResource(R.string.token_no_queda), tam = 13.0, color = col.mut)
        FilaSwitch(stringResource(R.string.avisos_segundo_plano), avisos, { avisos = it })
        error?.let { Txt(it, tam = 14.5, color = col.danger) }
        BotonGrande(
            if (cargando) stringResource(R.string.conectando) else stringResource(R.string.conectar),
            Modifier.fillMaxWidth(),
            activo = !cargando && direccion.isNotBlank() && token.isNotBlank(),
        ) {
            cargando = true
            error = null
            Nucleo.configurar(direccion, token, avisos) { e ->
                cargando = false
                error = e
                if (e == null) token = ""
            }
        }
    }
}

@Composable
private fun PantallaAjustes(alVolver: () -> Unit) {
    var direccion by remember { mutableStateOf(Nucleo.servidor) }
    var token by remember { mutableStateOf("") }
    var avisos by remember { mutableStateOf(Nucleo.segundoPlano) }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmarSalir by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(Ic.volver, stringResource(R.string.cancelar), toque = alVolver)
            Txt(stringResource(R.string.ajustes), tam = 20.0, peso = 700)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Campo(direccion, { direccion = it }, stringResource(R.string.direccion), tipo = KeyboardType.Uri)
            Campo(
                token, { token = it },
                if (Nucleo.tieneToken) stringResource(R.string.token_guardado) else stringResource(R.string.token),
                clave = true, tipo = KeyboardType.Password,
            )
            Txt(stringResource(R.string.token_no_queda), tam = 13.0, color = col.mut)
            FilaSwitch(stringResource(R.string.avisos_segundo_plano), avisos, {
                avisos = it
                Nucleo.ponerSegundoPlano(it)
            })
            error?.let { Txt(it, tam = 14.5, color = col.danger) }
            BotonGrande(
                if (cargando) stringResource(R.string.enviando) else stringResource(R.string.guardar),
                Modifier.fillMaxWidth(),
                activo = !cargando && direccion.isNotBlank(),
            ) {
                cargando = true
                error = null
                Nucleo.configurar(direccion, token, avisos) { e ->
                    cargando = false
                    error = e
                    if (e == null) {
                        token = ""
                        alVolver()
                    }
                }
            }
            BotonGrande(stringResource(R.string.cerrar_sesion), Modifier.fillMaxWidth(), principal = false, activo = !cargando) {
                confirmarSalir = true
            }
        }
    }
    if (confirmarSalir) {
        AlertDialog(
            onDismissRequest = { confirmarSalir = false },
            title = { Txt(stringResource(R.string.cerrar_sesion), tam = 19.0, peso = 700) },
            text = { Txt(stringResource(R.string.token_no_queda), tam = 14.5, color = col.mut) },
            confirmButton = {
                TextButton(onClick = { confirmarSalir = false; Nucleo.cerrarSesion() }) { Txt(stringResource(R.string.cerrar_sesion), color = col.danger, peso = 600) }
            },
            dismissButton = { TextButton(onClick = { confirmarSalir = false }) { Txt(stringResource(R.string.cancelar)) } },
            containerColor = col.sheet,
        )
    }
}

@Composable
private fun PantallaTarjetas(alAbrir: (String) -> Unit) {
    val pendientes = Nucleo.datos.pendientes
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(stringResource(R.string.tarjetas_titulo), tam = 18.0, peso = 700)
            Spacer(Modifier.width(8.dp))
            Chip(pendientes.size.toString(), color = col.acc)
        }
        if (pendientes.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Txt(stringResource(R.string.sin_tarjetas), color = col.mut, tam = 15.5)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                items(pendientes, key = { it.txt("id") ?: it.toString() }) { card ->
                    val id = card.txt("id") ?: return@items
                    Box(Modifier.clickable { alAbrir(id) }) { TarjetaFila(card) }
                }
            }
        }
    }
}

@Composable
private fun TarjetaFila(card: JsonObject) {
    val tipo = card.txt("tipo")
    val estado = card.txt("estado").orEmpty()
    Caja {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(etiquetaTipoUi(tipo), color = col.acc)
            Chip(estado, color = colorEstado(estado))
            Spacer(Modifier.weight(1f))
            Icono(Ic.chevron, 18.dp, col.mut)
        }
        Txt(card.txt("titulo").orEmpty(), tam = 16.5, peso = 600)
        val resumen = resumenTarjeta(card)
        if (resumen.isNotBlank()) Txt(resumen, tam = 14.5, color = col.mut, lineas = 4)
        motivoTexto(card)?.let {
            Txt(stringResource(R.string.motivo_corto, it.replace('\n', ' ').take(160)), tam = 12.5, color = col.mut, lineas = 2)
        }
    }
}

@Composable
private fun DatosDinamicos(campos: List<Pair<String, String>>, omitir: Set<String> = emptySet()) {
    val visibles = campos.filter { it.first !in omitir }
    if (visibles.isEmpty()) {
        Txt(stringResource(R.string.desconocido), color = col.mut)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        visibles.forEach { (k, v) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Txt(etiquetaCampoUi(k), tam = 12.5, peso = 700, color = col.mut)
                Txt(v, tam = 15.0)
            }
        }
    }
}

@Composable
private fun BloqueJson(texto: String) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(col.soft)
            .border(1.dp, col.line, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState()).padding(12.dp)
    ) {
        Txt(texto, tam = 12.5, color = col.mut, lineas = Int.MAX_VALUE, m = Modifier.widthIn(min = 320.dp))
    }
}

@Composable
private fun PantallaDetalle(id: String, alVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    var tarjeta by remember { mutableStateOf<JsonObject?>(null) }
    var cargando by remember { mutableStateOf(true) }
    var errorCarga by remember { mutableStateOf<String?>(null) }
    var recarga by remember { mutableIntStateOf(0) }
    var trabajando by remember { mutableStateOf(false) }
    var errorDecision by remember { mutableStateOf<String?>(null) }
    var dialogoRechazo by remember { mutableStateOf(false) }
    var comentario by remember { mutableStateOf("") }
    var errorRechazo by remember { mutableStateOf<String?>(null) }
    var mostrarJson by remember { mutableStateOf(false) }

    LaunchedEffect(id, recarga) {
        cargando = true
        errorCarga = null
        try {
            tarjeta = Nucleo.traerTarjeta(id)
        } catch (e: Throwable) {
            errorCarga = Nucleo.mensajeError(e)
        } finally {
            cargando = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(Ic.volver, stringResource(R.string.cancelar), toque = alVolver)
            Txt(stringResource(R.string.detalle_titulo), tam = 20.0, peso = 700)
        }
        when {
            cargando -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = col.acc)
                Spacer(Modifier.height(12.dp))
                Txt(stringResource(R.string.tarjeta_cargando), color = col.mut)
            }
            errorCarga != null -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Txt(stringResource(R.string.tarjeta_error_carga, errorCarga ?: ""), color = col.danger)
                BotonGrande(stringResource(R.string.reintentar), Modifier.fillMaxWidth(), principal = false) { recarga++ }
            }
            else -> {
                val card = tarjeta
                if (card == null) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) { Txt(stringResource(R.string.tarjeta_error_carga, "?"), color = col.danger) }
                    return@Column
                }
                val evaluacion = evaluarTarjeta(card)
                val estado = card.txt("estado").orEmpty()
                val pendiente = estado == "pendiente"
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(etiquetaTipoUi(card.txt("tipo")), color = col.acc)
                        Chip(estado, color = colorEstado(estado))
                        if (!evaluacion.conocida) Chip("?", color = col.warn)
                    }
                    Txt(card.txt("titulo").orEmpty(), tam = 21.0, peso = 700)
                    if (!evaluacion.conocida) {
                        AvisoCaja(stringResource(R.string.tarjeta_desconocida), col.warn)
                    }
                    if (!evaluacion.completa) {
                        AvisoCaja(stringResource(R.string.tarjeta_incompleta), col.warn)
                    }
                    if (!pendiente) {
                        AvisoCaja(stringResource(R.string.ya_decidida, estado), col.mut)
                        (card["comentario"] as? JsonPrimitive)?.contentOrNull?.let {
                            Txt(stringResource(R.string.comentario_rechazo) + ": " + it, color = col.mut, tam = 14.0)
                        }
                    }

                    Caja {
                        Txt(stringResource(R.string.datos_tecnicos), tam = 13.0, peso = 700, color = col.acc)
                        DatosDinamicos(camposDatos(card.obj("datos")))
                    }

                    val meta = buildList {
                        card.txt("entorno_id")?.let { add("entorno_id" to it) }
                        card.txt("sesion_id")?.let { add("sesion_id" to it) }
                        card.txt("creada_en")?.let { add("creada_en" to it) }
                        card.txt("decide_en")?.let { add("decide_en" to it) }
                        card.txt("expira_en")?.let { add("expira_en" to it) }
                        card.txt("comentario")?.let { add("comentario" to it) }
                    }
                    if (meta.isNotEmpty()) {
                        Caja {
                            DatosDinamicos(meta, omitir = setOf("estado"))
                        }
                    }

                    motivoTexto(card)?.let { motivo ->
                        Caja(fondo = col.soft, borde = col.acc.copy(alpha = 0.45f)) {
                            Txt(stringResource(R.string.motivo_asistente), tam = 12.5, peso = 700, color = col.acc)
                            Txt(motivo, tam = 15.0, color = col.ink)
                        }
                    }

                    if (pendiente) {
                        errorDecision?.let { Txt(it, color = col.danger, tam = 14.5) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BotonGrande(
                                stringResource(R.string.rechazar),
                                Modifier.weight(1f),
                                principal = false,
                                activo = !trabajando && puedeRechazar(card),
                            ) {
                                comentario = ""
                                errorRechazo = null
                                dialogoRechazo = true
                            }
                            BotonGrande(
                                if (trabajando) stringResource(R.string.enviando) else stringResource(R.string.aprobar),
                                Modifier.weight(1f),
                                principal = true,
                                activo = !trabajando && puedeAprobar(card),
                            ) {
                                alcance.launch {
                                    trabajando = true
                                    errorDecision = null
                                    try {
                                        Nucleo.decidir(id, "aprobar", null)
                                        alVolver()
                                    } catch (e: Throwable) {
                                        errorDecision = Nucleo.mensajeError(e)
                                        recarga++
                                    } finally {
                                        trabajando = false
                                    }
                                }
                            }
                        }
                    }

                    TextButton(onClick = { mostrarJson = !mostrarJson }) {
                        Txt(if (mostrarJson) stringResource(R.string.ocultar_json) else stringResource(R.string.ver_json), color = col.acc, peso = 600)
                    }
                    if (mostrarJson) BloqueJson(prettyJson(card))
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    if (dialogoRechazo) {
        AlertDialog(
            onDismissRequest = { if (!trabajando) dialogoRechazo = false },
            title = { Txt(stringResource(R.string.confirmar_rechazo), tam = 19.0, peso = 700) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Campo(comentario, { comentario = it }, stringResource(R.string.comentario_rechazo), lineas = 3)
                    errorRechazo?.let { Txt(it, color = col.danger, tam = 14.0) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !trabajando,
                    onClick = {
                        alcance.launch {
                            trabajando = true
                            errorRechazo = null
                            try {
                                Nucleo.decidir(id, "rechazar", comentario.ifBlank { null })
                                dialogoRechazo = false
                                alVolver()
                            } catch (e: Throwable) {
                                errorRechazo = Nucleo.mensajeError(e)
                            } finally {
                                trabajando = false
                            }
                        }
                    },
                ) { Txt(stringResource(R.string.rechazar), color = col.danger, peso = 700) }
            },
            dismissButton = { TextButton(enabled = !trabajando, onClick = { dialogoRechazo = false }) { Txt(stringResource(R.string.cancelar)) } },
            containerColor = col.sheet,
        )
    }
}

@Composable
private fun AvisoCaja(texto: String, color: Color) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(Ic.alerta, 20.dp, color, 2f)
        Txt(texto, Modifier.weight(1f), tam = 14.0, color = color, peso = 500)
    }
}

@Composable
private fun PantallaPermisos() {
    val alcance = rememberCoroutineScope()
    val permisos = Nucleo.datos.permisosVigentes
    var paraRevocar by remember { mutableStateOf<JsonObject?>(null) }
    var motivo by remember { mutableStateOf("") }
    var errorRev by remember { mutableStateOf<String?>(null) }
    var trabajando by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(stringResource(R.string.permisos_titulo), tam = 18.0, peso = 700)
            Spacer(Modifier.width(8.dp))
            Chip(permisos.size.toString(), color = col.acc)
        }
        if (permisos.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Txt(stringResource(R.string.sin_permisos), color = col.mut, tam = 15.5) }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                items(permisos, key = { it.txt("id") ?: it.toString() }) { p ->
                    val id = p.txt("id") ?: return@items
                    PermisoFila(p) {
                        motivo = ""
                        errorRev = null
                        paraRevocar = p
                    }
                }
            }
        }
    }

    val permiso = paraRevocar
    if (permiso != null) {
        val id = permiso.txt("id") ?: ""
        AlertDialog(
            onDismissRequest = { if (!trabajando) paraRevocar = null },
            title = { Txt(stringResource(R.string.confirmar_revocar), tam = 19.0, peso = 700) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Txt(permiso.txt("operacion").orEmpty(), tam = 15.0, peso = 600)
                    Campo(motivo, { motivo = it }, stringResource(R.string.motivo_revocacion), lineas = 2)
                    errorRev?.let { Txt(it, color = col.danger, tam = 14.0) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !trabajando,
                    onClick = {
                        alcance.launch {
                            trabajando = true
                            errorRev = null
                            try {
                                Nucleo.revocarPermiso(id, motivo.ifBlank { null })
                                paraRevocar = null
                            } catch (e: Throwable) {
                                errorRev = Nucleo.mensajeError(e)
                            } finally {
                                trabajando = false
                            }
                        }
                    },
                ) { Txt(stringResource(R.string.revocar), color = col.danger, peso = 700) }
            },
            dismissButton = { TextButton(enabled = !trabajando, onClick = { paraRevocar = null }) { Txt(stringResource(R.string.cancelar)) } },
            containerColor = col.sheet,
        )
    }
}

@Composable
private fun PermisoFila(p: JsonObject, alRevocar: () -> Unit) {
    val max = p["usos_maximos"]
    val maxNull = max == null || max is JsonNull
    val usados = p.txt("usos_usados") ?: "0"
    val usosTexto = if (maxNull) {
        "$usados · ${stringResource(R.string.sin_tope)}"
    } else {
        val restantes = p.txt("usos_restantes")
        "$usados / ${valorLegible(max)}" + if (restantes != null) " · ${stringResource(R.string.restantes, restantes)}" else ""
    }
    Caja {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt(p.txt("operacion").orEmpty(), Modifier.weight(1f), tam = 17.0, peso = 700)
            Chip(p.txt("estado_efectivo") ?: p.txt("estado").orEmpty(), color = colorEstado(p.txt("estado_efectivo") ?: p.txt("estado").orEmpty()))
        }
        p.txt("resumen")?.let { Txt(it, tam = 14.5, color = col.mut) }
        p.obj("alcance")?.let { alcance ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(stringResource(R.string.campo_alcance), tam = 12.5, peso = 700, color = col.mut)
                Txt(alcance.entries.joinToString("\n") { (k, v) -> "$k: ${valorLegible(v)}" }, tam = 14.5)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            p.txt("desde")?.let { Txt("${stringResource(R.string.desde)}: $it", tam = 13.5, color = col.mut) }
            p.txt("hasta")?.let { Txt("${stringResource(R.string.hasta)}: $it", tam = 13.5, color = col.mut) }
            Txt("${stringResource(R.string.usos)}: $usosTexto", tam = 13.5, color = col.mut)
        }
        BotonGrande(stringResource(R.string.revocar), Modifier.fillMaxWidth(), principal = false) { alRevocar() }
    }
}

@Composable
private fun PantallaAcciones() {
    val acciones = Nucleo.datos.listaAcciones
    var abierta by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(stringResource(R.string.acciones_titulo), tam = 18.0, peso = 700)
            Spacer(Modifier.width(8.dp))
            Chip(acciones.size.toString(), color = col.acc)
        }
        if (acciones.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Txt(stringResource(R.string.sin_acciones), color = col.mut, tam = 15.5) }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                items(acciones, key = { it.txt("id") ?: it.toString() }) { a ->
                    val id = a.txt("id") ?: return@items
                    AccionFila(a, expandida = abierta == id) { abierta = if (abierta == id) null else id }
                }
            }
        }
    }
}

@Composable
private fun AccionFila(a: JsonObject, expandida: Boolean, alTocar: () -> Unit) {
    val estado = a.txt("estado").orEmpty()
    val incierta = estado == "resultado_incierto"
    val borde = if (incierta) col.danger.copy(alpha = 0.8f) else col.line
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(col.sheet)
            .border(if (incierta) 2.dp else 1.dp, borde, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt(a.txt("operacion").orEmpty(), Modifier.weight(1f), tam = 16.5, peso = 700)
            Chip(estado, color = colorEstado(estado))
        }
        if (incierta) AvisoCaja(stringResource(R.string.resultado_incierto_detalle), col.danger)
        a.txt("resumen")?.let { Txt(it, tam = 14.5, color = col.mut) }
        a.txt("motivo_fallo")?.let { Txt(it, tam = 13.5, color = if (incierta) col.danger else col.mut) }
        a.txt("comentario_rechazo")?.let { Txt(it, tam = 13.5, color = col.mut) }
        TextButton(onClick = alTocar) {
            Txt(if (expandida) stringResource(R.string.plegar) else stringResource(R.string.expandir), color = col.acc, peso = 600)
        }
        if (expandida) {
            DatosDinamicos(camposDatos(a), omitir = setOf("operacion", "resumen"))
        }
    }
}

@Composable
private fun PantallaChatProximamente() {
    Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icono(Ic.reloj, 34.dp, col.mut)
            Txt(stringResource(R.string.chat_pronto), color = col.mut, tam = 15.5)
        }
    }
}
