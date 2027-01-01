package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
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
    "permiso" -> stringResource(Res.string.tipo_permiso)
    "acciones" -> stringResource(Res.string.tipo_acciones)
    "entorno" -> stringResource(Res.string.tipo_entorno)
    else -> stringResource(Res.string.tipo_desconocido, tipo ?: "?")
}

@Composable
private fun etiquetaEstado(estado: String?): String = when (estado) {
    "pendiente" -> stringResource(Res.string.estado_pendiente)
    "aprobada" -> stringResource(Res.string.estado_aprobada)
    "rechazada" -> stringResource(Res.string.estado_rechazada)
    "vencida" -> stringResource(Res.string.estado_vencida)
    "cancelada" -> stringResource(Res.string.estado_cancelada)
    "usada" -> stringResource(Res.string.estado_usada)
    "registrada" -> stringResource(Res.string.estado_registrada)
    "esperando_permiso" -> stringResource(Res.string.estado_esperando_permiso)
    "en_ejecucion" -> stringResource(Res.string.estado_en_ejecucion)
    "hecha" -> stringResource(Res.string.estado_hecha)
    "fallida" -> stringResource(Res.string.estado_fallida)
    "resultado_incierto" -> stringResource(Res.string.estado_resultado_incierto)
    "vigente" -> stringResource(Res.string.estado_vigente)
    "programado" -> stringResource(Res.string.estado_programado)
    "revocada" -> stringResource(Res.string.estado_revocada)
    "agotado" -> stringResource(Res.string.estado_agotado)
    "vencido" -> stringResource(Res.string.estado_vencido)
    "activa" -> stringResource(Res.string.estado_activa)
    null -> stringResource(Res.string.desconocido)
    else -> estado // un estado desconocido se muestra tal como viene
}

@Composable
private fun etiquetaCampoUi(k: String): String = when (k) {
    "operacion" -> stringResource(Res.string.campo_operacion)
    "alcance" -> stringResource(Res.string.campo_alcance)
    "resumen" -> stringResource(Res.string.campo_resumen)
    "desde" -> stringResource(Res.string.campo_desde)
    "hasta" -> stringResource(Res.string.campo_hasta)
    "usos_maximos" -> stringResource(Res.string.campo_usos_maximos)
    "usos_usados" -> stringResource(Res.string.campo_usos_usados)
    "usos_restantes" -> stringResource(Res.string.campo_usos_restantes)
    "origen" -> stringResource(Res.string.campo_origen)
    "estado_efectivo" -> stringResource(Res.string.campo_estado_efectivo)
    "deja_de_verse" -> stringResource(Res.string.campo_deja_de_verse)
    "prompt" -> stringResource(Res.string.campo_prompt)
    "tipo_agente" -> stringResource(Res.string.campo_tipo_agente)
    "accesos" -> stringResource(Res.string.campo_accesos)
    "referencias" -> stringResource(Res.string.campo_referencias)
    "contenido" -> stringResource(Res.string.campo_contenido)
    "destinatario" -> stringResource(Res.string.campo_destinatario)
    "remitente" -> stringResource(Res.string.campo_remitente)
    "adjuntos" -> stringResource(Res.string.campo_adjuntos)
    "adjuntar" -> stringResource(Res.string.campo_adjuntar)
    "mail_id" -> stringResource(Res.string.campo_mail_id)
    "cc" -> stringResource(Res.string.campo_cc)
    "asunto" -> stringResource(Res.string.campo_asunto)
    "atencion" -> stringResource(Res.string.campo_atencion)
    "respuesta" -> stringResource(Res.string.campo_respuesta)
    "concepto" -> stringResource(Res.string.campo_concepto)
    "monto" -> stringResource(Res.string.campo_monto)
    "monto_max" -> stringResource(Res.string.campo_monto_max)
    "dominios" -> stringResource(Res.string.campo_dominios)
    "id" -> stringResource(Res.string.campo_id)
    "tipo" -> stringResource(Res.string.campo_tipo)
    "estado" -> stringResource(Res.string.campo_estado)
    "entorno_id" -> stringResource(Res.string.campo_entorno_id)
    "sesion_id" -> stringResource(Res.string.campo_sesion_id)
    "accion_id" -> stringResource(Res.string.campo_accion_id)
    "tarjeta_id" -> stringResource(Res.string.campo_tarjeta_id)
    "huella" -> stringResource(Res.string.campo_huella)
    "creada_en" -> stringResource(Res.string.campo_creada_en)
    "decide_en" -> stringResource(Res.string.campo_decide_en)
    "expira_en" -> stringResource(Res.string.campo_expira_en)
    "cuando_sale" -> stringResource(Res.string.campo_cuando_sale)
    "despertador" -> stringResource(Res.string.campo_despertador)
    "condicion" -> stringResource(Res.string.campo_condicion)
    "vence_en" -> stringResource(Res.string.campo_vence_en)
    "actualizado_en" -> stringResource(Res.string.campo_actualizado_en)
    "iniciada_en" -> stringResource(Res.string.campo_iniciada_en)
    "terminada_en" -> stringResource(Res.string.campo_terminada_en)
    "motivo_fallo" -> stringResource(Res.string.campo_motivo_fallo)
    "comentario" -> stringResource(Res.string.campo_comentario)
    "comentario_rechazo" -> stringResource(Res.string.campo_comentario_rechazo)
    "objetivo" -> stringResource(Res.string.campo_objetivo)
    "argumentos" -> stringResource(Res.string.campo_argumentos)
    "resultado" -> stringResource(Res.string.campo_resultado)
    "nivel_merge_sugerido" -> stringResource(Res.string.campo_nivel_merge_sugerido)
    "nivel_deploy_sugerido" -> stringResource(Res.string.campo_nivel_deploy_sugerido)
    "vigencia_por_defecto_seg" -> stringResource(Res.string.campo_duracion)
    else -> k // campo desconocido: se muestra tal como viene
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
fun RaizOlimpo(tarjetaInicial: String?, alConsumirTarjeta: () -> Unit, abrirChat: Boolean, alAbrirChat: () -> Unit) {
    val configurado = Nucleo.configurado
    var detalle by remember { mutableStateOf<String?>(null) }
    var ajustes by remember { mutableStateOf(false) }
    var secretos by remember { mutableStateOf(false) }
    var memoria by remember { mutableStateOf(false) }
    var conexiones by remember { mutableStateOf(false) }
    var archivos by remember { mutableStateOf(false) }
    var despertadores by remember { mutableStateOf(false) }
    var charlas by remember { mutableStateOf(false) }
    var pestana by remember { mutableIntStateOf(0) }
    var borrador by rememberSaveable { mutableStateOf("") }
    val conTeclado = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    LaunchedEffect(tarjetaInicial) {
        if (!tarjetaInicial.isNullOrBlank()) {
            detalle = tarjetaInicial
            alConsumirTarjeta()
        }
    }
    LaunchedEffect(abrirChat) {
        if (abrirChat) {
            detalle = null
            ajustes = false
            secretos = false
            memoria = false
            conexiones = false
            archivos = false
            despertadores = false
            charlas = false
            pestana = 0
            Nucleo.abrirCharlaAvisada()
            alAbrirChat()
        }
    }
    AlVolver(configurado && (detalle != null || ajustes || secretos || memoria || conexiones || archivos || despertadores || charlas)) {
        if (secretos) secretos = false else if (memoria) memoria = false else if (conexiones) conexiones = false else if (archivos) archivos = false else if (despertadores) despertadores = false else if (ajustes) ajustes = false
        else if (detalle != null) detalle = null else charlas = false
    }

    Box(Modifier.fillMaxSize().background(col.bg).systemBarsPadding().imePadding()) {
        if (!configurado) {
            Angosta { PantallaEntrada() }
        } else if (secretos) {
            Angosta { PantallaSecretos(alVolver = { secretos = false }) }
        } else if (memoria) {
            Angosta { PantallaMemoria(alVolver = { memoria = false }) }
        } else if (conexiones) {
            Angosta { PantallaConexiones(alVolver = { conexiones = false }) }
        } else if (archivos) {
            Angosta { PantallaArchivos(alVolver = { archivos = false }) }
        } else if (despertadores) {
            Angosta {
                PantallaDespertadores(alVolver = { despertadores = false }) { charla ->
                    despertadores = false
                    ajustes = false
                    charlas = false
                    pestana = 0
                    Nucleo.elegirCharla(charla)
                }
            }
        } else if (ajustes) {
            Angosta {
                PantallaAjustes(
                    alVolver = { ajustes = false }, alAbrirSecretos = { secretos = true },
                    alAbrirMemoria = { memoria = true }, alAbrirConexiones = { conexiones = true }, alAbrirArchivos = { archivos = true },
                    alAbrirDespertadores = { despertadores = true },
                )
            }
        } else {
            val chat = @Composable { conBarra: Boolean ->
                if (charlas && conBarra) ListaCharlas(alVolver = { charlas = false })
                else PantallaChat(
                    borrador, { borrador = it }, alAbrirTarjeta = { detalle = it }, alCargar = { if (esDeConexion(it)) conexiones = true else secretos = true },
                    alVerArchivos = { archivos = true }, alVerCharlas = if (conBarra) ({ charlas = true }) else null,
                )
            }
            BoxWithConstraints {
                val conLista = maxWidth >= 1160.dp && !Nucleo.sinAsistente
                if (maxWidth >= 840.dp) Row(Modifier.fillMaxSize()) {
                    if (conLista) {
                        Box(Modifier.width(310.dp)) { ListaCharlas(alVolver = null) }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(col.line))
                    }
                    Column(Modifier.weight(1.3f)) {
                        BarraSuperior(alAjustes = { ajustes = true })
                        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) { Box(Modifier.widthIn(max = 860.dp)) { chat(!conLista) } }
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(col.line))
                    Box(Modifier.weight(1f)) {
                        PanelTareas(detalle, pestana.coerceAtLeast(1), conChat = false, conBarra = true, { detalle = it }, { pestana = it }) {}
                    }
                } else Column(Modifier.fillMaxSize()) {
                    if (detalle == null) BarraSuperior(alAjustes = { ajustes = true })
                    PanelTareas(detalle, pestana, conChat = true, conBarra = !conTeclado, { detalle = it }, { pestana = it }) { chat(true) }
                }
            }
        }
    }
}

/** En una ventana ancha, un formulario no se estira. */
@Composable
private fun Angosta(contenido: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) { Box(Modifier.widthIn(max = 560.dp)) { contenido() } }

/** La tarjeta abierta o, si no hay, la pestaña elegida con su barra. */
@Composable
private fun PanelTareas(
    detalle: String?, pestana: Int, conChat: Boolean, conBarra: Boolean,
    alAbrir: (String?) -> Unit, alElegir: (Int) -> Unit, chat: @Composable () -> Unit,
) {
    if (detalle != null) {
        key(detalle) { PantallaDetalle(id = detalle, alVolver = { alAbrir(null) }) }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (pestana) {
                0 -> chat()
                1 -> PantallaTarjetas(alAbrir)
                2 -> PantallaPermisos()
                else -> PantallaAcciones()
            }
        }
        if (conBarra) BarraInferior(pestana, conChat, alElegir)
    }
}

@Composable
private fun BarraSuperior(alAjustes: () -> Unit) {
    val conexion = Nucleo.conexion
    val (color, texto) = when (conexion) {
        EstadoConexion.EN_VIVO -> col.ok to stringResource(Res.string.en_vivo)
        EstadoConexion.CONECTANDO -> col.acc to stringResource(Res.string.conectando)
        EstadoConexion.RECONECTANDO -> col.acc to stringResource(Res.string.reconectando)
        EstadoConexion.ERROR_TOKEN -> col.danger to stringResource(Res.string.token_rechazado)
        EstadoConexion.SIN_CONFIG -> col.mut to stringResource(Res.string.sin_conexion)
    }
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Olimpo", tam = 23.0, peso = 700)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
            Spacer(Modifier.width(5.dp))
            Txt(texto, tam = 12.5, peso = 600, color = color, lineas = 1)
            Spacer(Modifier.weight(1f))
            BotonIcono(Ic.refrescar, stringResource(Res.string.reintentar), toque = { Nucleo.refrescar() })
            BotonIcono(Ic.ajustes, stringResource(Res.string.ajustes), toque = alAjustes)
        }
        val problema = Nucleo.problema
        if (problema != null && conexion != EstadoConexion.EN_VIVO) {
            Txt(problema, tam = 12.5, color = col.danger, lineas = 2, m = Modifier.padding(start = 2.dp))
        } else {
            Nucleo.ultimaActualizacion?.let { ms ->
                Txt(stringResource(Res.string.actualizado, HORA.format(Instant.ofEpochMilli(ms))), tam = 12.0, color = col.mut)
            }
        }
        if (Nucleo.datos.servidorViejo) Txt(stringResource(Res.string.servidor_viejo), tam = 12.5, color = col.acc)
        (Nucleo.actualizador?.novedad as? Novedad.Lista)?.let {
            Box(Modifier.padding(top = 8.dp, end = 10.dp)) {
                Pendiente(Ic.refrescar, stringResource(Res.string.version_nueva, it.version)) { Nucleo.actualizador?.aplicar() }
            }
        }
    }
}

@Composable
private fun BarraInferior(pestana: Int, conChat: Boolean, alElegir: (Int) -> Unit) {
    val items = listOf(
        Triple(Ic.chat, Res.string.chat, 0),
        Triple(Ic.escudo, Res.string.tarjetas, 1),
        Triple(Ic.candado, Res.string.permisos, 2),
        Triple(Ic.rayo, Res.string.acciones, 3),
    ).filter { conChat || it.third != 0 }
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
fun Campo(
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
fun FilaSwitch(titulo: String, valor: Boolean, activo: Boolean = true, alCambiar: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Txt(titulo, Modifier.weight(1f), tam = 15.0)
        Switch(
            checked = valor,
            onCheckedChange = alCambiar,
            enabled = activo,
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
            Image(painterResource(Res.drawable.olimpo), null, Modifier.requiredSize(92.dp))
        }
        Txt(stringResource(Res.string.conectar_titulo), tam = 27.0, peso = 700)
        Campo(direccion, { direccion = it }, stringResource(Res.string.direccion), tipo = KeyboardType.Uri, ejemplo = DIRECCION_EJEMPLO)
        Campo(token, { token = it }, stringResource(Res.string.token), clave = true, tipo = KeyboardType.Password)
        Txt(stringResource(Res.string.token_no_queda), tam = 13.0, color = col.mut)
        FilaSwitch(stringResource(Res.string.avisos_segundo_plano), avisos) { avisos = it }
        error?.let { Txt(it, tam = 14.5, color = col.danger) }
        BotonGrande(
            if (cargando) stringResource(Res.string.conectando) else stringResource(Res.string.conectar),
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
private fun PantallaAjustes(alVolver: () -> Unit, alAbrirSecretos: () -> Unit, alAbrirMemoria: () -> Unit, alAbrirConexiones: () -> Unit, alAbrirArchivos: () -> Unit, alAbrirDespertadores: () -> Unit) {
    var direccion by remember { mutableStateOf(Nucleo.servidor) }
    var token by remember { mutableStateOf("") }
    var avisos by remember { mutableStateOf(Nucleo.segundoPlano) }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmarSalir by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(Ic.volver, stringResource(Res.string.cancelar), toque = alVolver)
            Txt(stringResource(Res.string.ajustes), tam = 20.0, peso = 700)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Campo(direccion, { direccion = it }, stringResource(Res.string.direccion), tipo = KeyboardType.Uri)
            Campo(
                token, { token = it },
                if (Nucleo.tieneToken) stringResource(Res.string.token_guardado) else stringResource(Res.string.token),
                clave = true, tipo = KeyboardType.Password,
            )
            Txt(stringResource(Res.string.token_no_queda), tam = 13.0, color = col.mut)
            FilaSwitch(stringResource(Res.string.avisos_segundo_plano), avisos) {
                avisos = it
                Nucleo.ponerSegundoPlano(it)
            }
            error?.let { Txt(it, tam = 14.5, color = col.danger) }
            BotonGrande(
                if (cargando) stringResource(Res.string.enviando) else stringResource(Res.string.guardar),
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
            BotonGrande(stringResource(Res.string.memoria), Modifier.fillMaxWidth(), principal = false, icono = Ic.nota, toque = alAbrirMemoria)
            if (Nucleo.datos.despertadores != null) BotonGrande(stringResource(Res.string.despertadores), Modifier.fillMaxWidth(), principal = false, icono = Ic.reloj, toque = alAbrirDespertadores)
            if (Nucleo.datos.archivos != null) BotonGrande(stringResource(Res.string.archivos), Modifier.fillMaxWidth(), principal = false, icono = Ic.clip, toque = alAbrirArchivos)
            BotonGrande(stringResource(Res.string.conexiones), Modifier.fillMaxWidth(), principal = false, icono = Ic.rayo, toque = alAbrirConexiones)
            BotonGrande(stringResource(Res.string.secretos), Modifier.fillMaxWidth(), principal = false, icono = Ic.candado, toque = alAbrirSecretos)
            FilaVersion()
            BotonGrande(stringResource(Res.string.cerrar_sesion), Modifier.fillMaxWidth(), principal = false, activo = !cargando) {
                confirmarSalir = true
            }
        }
    }
    if (confirmarSalir) {
        AlertDialog(
            onDismissRequest = { confirmarSalir = false },
            title = { Txt(stringResource(Res.string.cerrar_sesion), tam = 19.0, peso = 700) },
            text = { Txt(stringResource(Res.string.token_no_queda), tam = 14.5, color = col.mut) },
            confirmButton = {
                TextButton(onClick = { confirmarSalir = false; Nucleo.cerrarSesion() }) { Txt(stringResource(Res.string.cerrar_sesion), color = col.danger, peso = 600) }
            },
            dismissButton = { TextButton(onClick = { confirmarSalir = false }) { Txt(stringResource(Res.string.cancelar)) } },
            containerColor = col.sheet,
        )
    }
}

@Composable
private fun FilaVersion() {
    val actualizador = Nucleo.actualizador
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(stringResource(Res.string.version_actual, Nucleo.version), tam = 14.0, color = col.mut)
        if (actualizador == null) return@Column
        val n = actualizador.novedad
        when (n) {
            Novedad.Nada -> null
            Novedad.Buscando -> stringResource(Res.string.version_buscando)
            Novedad.AlDia -> stringResource(Res.string.version_al_dia)
            is Novedad.Bajando -> stringResource(Res.string.version_bajando, n.version)
            is Novedad.Lista -> null
            is Novedad.Fallo -> stringResource(Res.string.version_fallo, n.motivo)
        }?.let { Txt(it, tam = 14.0, color = if (n is Novedad.Fallo) col.danger else col.mut) }
        if (n is Novedad.Lista) Pendiente(Ic.refrescar, stringResource(Res.string.version_nueva, n.version)) { actualizador.aplicar() }
        else BotonGrande(
            stringResource(Res.string.version_buscar), Modifier.fillMaxWidth(), principal = false,
            activo = n !is Novedad.Buscando && n !is Novedad.Bajando,
        ) { Nucleo.alcance.launch { actualizador.buscar() } } // sigue aunque se salga de Ajustes
    }
}

@Composable
private fun PantallaTarjetas(alAbrir: (String) -> Unit) {
    val pendientes = Nucleo.datos.pendientes
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(stringResource(Res.string.tarjetas_titulo), tam = 18.0, peso = 700)
            Spacer(Modifier.width(8.dp))
            Chip(pendientes.size.toString(), color = col.acc)
        }
        if (pendientes.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Txt(stringResource(Res.string.sin_tarjetas), color = col.mut, tam = 15.5)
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
            Chip(etiquetaEstado(estado), color = colorEstado(estado))
            Spacer(Modifier.weight(1f))
            Icono(Ic.chevron, 18.dp, col.mut)
        }
        Txt(card.txt("titulo").orEmpty(), tam = 16.5, peso = 600)
        val resumen = resumenTarjeta(card)
        if (resumen.isNotBlank()) Txt(resumen, tam = 14.5, color = col.mut, lineas = 4)
        motivoTexto(card)?.let {
            Txt(stringResource(Res.string.motivo_corto, it.replace('\n', ' ').take(160)), tam = 12.5, color = col.mut, lineas = 2)
        }
    }
}

@Composable
private fun DatosDinamicos(campos: List<Pair<String, String>>, omitir: Set<String> = emptySet()) {
    val visibles = campos.filter { it.first !in omitir }
    if (visibles.isEmpty()) {
        Txt(stringResource(Res.string.desconocido), color = col.mut)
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
fun textoFecha(iso: String?): String {
    if (esSinVencimiento(iso)) return stringResource(Res.string.sin_vencimiento)
    val f = fechaAmigable(iso) ?: return iso ?: "—"
    val dia = when (f.dia) {
        DiaRelativo.HOY -> stringResource(Res.string.hoy)
        DiaRelativo.MANANA -> stringResource(Res.string.manana)
        DiaRelativo.AYER -> stringResource(Res.string.ayer)
        DiaRelativo.OTRO -> f.fechaCorta
    }
    return "$dia ${f.hora}"
}

@Composable
private fun etiquetaOrigenUi(origen: String): String = when (origen) {
    "tipo_agente" -> stringResource(Res.string.origen_tipo_agente)
    else -> origen // origen desconocido: tal como viene
}

/** "1800" -> "Dura 30 minutos desde que aprobás" (o su equivalente en inglés). */
@Composable
private fun textoVigenciaPorDefecto(valor: String): String {
    val dur = duracionLegible(valor.toLongOrNull()) ?: return valor
    val cant = dur.cantidad.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return when (dur.unidad) {
        UnidadDuracion.DIAS -> pluralStringResource(Res.plurals.dura_desde_aprobacion_dias, cant, cant)
        UnidadDuracion.HORAS -> pluralStringResource(Res.plurals.dura_desde_aprobacion_horas, cant, cant)
        UnidadDuracion.MINUTOS -> pluralStringResource(Res.plurals.dura_desde_aprobacion_minutos, cant, cant)
        UnidadDuracion.SEGUNDOS -> pluralStringResource(Res.plurals.dura_desde_aprobacion_segundos, cant, cant)
    }
}

private val REGEX_ISO = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2})?(?:[+-]\d{2}:\d{2}|Z)?""")

/** Reemplaza fechas ISO dentro de textos explicativos del servidor por fechas amigables. */
@Composable
private fun textoConFechasLegibles(texto: String): String {
    if (!REGEX_ISO.containsMatchIn(texto)) return texto
    val sb = StringBuilder()
    var ultimo = 0
    for (m in REGEX_ISO.findAll(texto)) {
        sb.append(texto, ultimo, m.range.first)
        sb.append(textoFecha(m.value))
        ultimo = m.range.last + 1
    }
    sb.append(texto, ultimo, texto.length)
    return sb.toString()
}

@Composable
private fun valorCampoUi(clave: String, valor: String): String {
    val clavesFecha = setOf("desde", "hasta", "vence_en", "expira_en", "creada_en", "decide_en", "actualizado_en", "iniciada_en", "terminada_en")
    if (clave in clavesFecha && parsearFecha(valor) != null) return textoFecha(valor)
    if (clave == "adjuntos" || clave == "adjuntar") {
        if (valor == "true") return stringResource(Res.string.booleano_si)
        if (valor == "false") return stringResource(Res.string.booleano_no)
    }
    if (clave == "usos_maximos") {
        return if (valor.isBlank() || valor == "—") stringResource(Res.string.sin_tope) else stringResource(Res.string.usos_valor, valor)
    }
    if (clave == "origen") return etiquetaOrigenUi(valor)
    if (clave == "vigencia_por_defecto_seg") return textoVigenciaPorDefecto(valor)
    // Los textos explicativos de permisos traen fechas ISO adentro; se muestran amigables (el JSON técnico las conserva).
    if (clave == "resumen" || clave == "deja_de_verse") return textoConFechasLegibles(valor)
    return valor
}

@Composable
private fun textoAviso(aviso: AvisoDetalle): String = when (aviso) {
    AvisoDetalle.TARJETA_DESCONOCIDA -> stringResource(Res.string.aviso_tarjeta_desconocida)
    AvisoDetalle.TARJETA_INCOMPLETA -> stringResource(Res.string.aviso_tarjeta_incompleta)
    AvisoDetalle.CONTENIDO_NO_CARGO -> stringResource(Res.string.aviso_contenido_no_cargo)
    AvisoDetalle.TARJETA_NO_CARGO -> stringResource(Res.string.aviso_tarjeta_no_cargo)
}

@Composable
private fun FilaDato(etiqueta: String, valor: String, valorPequeno: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Txt(etiqueta, tam = 12.5, peso = 700, color = col.mut)
        Txt(valor, tam = if (valorPequeno) 13.5 else 15.5, color = col.ink)
    }
}

@Composable
private fun PantallaDetalle(id: String, alVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    var tarjeta by remember { mutableStateOf<JsonObject?>(Nucleo.datos.tarjetas[id]) }
    var accion by remember { mutableStateOf<JsonObject?>(null) }
    var errorTarjeta by remember { mutableStateOf(false) }
    var errorContenido by remember { mutableStateOf(false) }
    var cargando by remember { mutableStateOf(tarjeta == null) }
    var recarga by remember { mutableIntStateOf(0) }
    var trabajando by remember { mutableStateOf(false) }
    var errorDecision by remember { mutableStateOf<String?>(null) }
    var dialogoRechazo by remember { mutableStateOf(false) }
    var comentario by remember { mutableStateOf("") }
    var errorRechazo by remember { mutableStateOf<String?>(null) }
    var mostrarTecnicos by remember { mutableStateOf(false) }
    var contenidoCompleto by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(id, recarga) {
        cargando = true
        errorTarjeta = false
        try {
            tarjeta = Nucleo.traerTarjeta(id)
        } catch (e: Throwable) {
            errorTarjeta = true
            if (tarjeta == null) tarjeta = Nucleo.datos.tarjetas[id]
        } finally {
            cargando = false
        }
        val actual = tarjeta
        val accionId = actual?.obj("datos")?.txt("accion_id")
        errorContenido = false
        accion = null
        if (accionId != null) {
            try {
                accion = Nucleo.traerAccion(accionId)
            } catch (e: Throwable) {
                errorContenido = true
            }
        }
    }

    AlVolver(contenidoCompleto != null) { contenidoCompleto = null }

    val detalle = construirDetalle(tarjeta, accion, errorContenido = errorContenido, errorTarjeta = errorTarjeta)
    val pendiente = detalle.estado == "pendiente"
    val habilitado = !trabajando && (detalle.estado == null || pendiente)
    val tipoUi = tarjeta?.txt("tipo")

    fun aprobar() {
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

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(Ic.volver, stringResource(Res.string.cancelar)) {
                if (contenidoCompleto != null) contenidoCompleto = null else alVolver()
            }
            Txt(contenidoCompleto?.first ?: stringResource(Res.string.detalle_titulo), tam = 20.0, peso = 700)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val completo = contenidoCompleto
            when {
                completo != null -> {
                    SelectionContainer {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Txt(completo.second, tam = 17.0, alto = 1.55)
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }
                cargando && tarjeta == null -> {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = col.acc)
                        Spacer(Modifier.height(12.dp))
                        Txt(stringResource(Res.string.tarjeta_cargando), color = col.mut)
                    }
                }
                else -> {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        detalle.avisos.forEach { aviso -> AvisoCaja(textoAviso(aviso), col.warn) }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(etiquetaTipoUi(tipoUi), color = col.acc)
                            Chip(etiquetaEstado(detalle.estado), color = colorEstado(detalle.estado.orEmpty()))
                        }
                        Txt(detalle.titulo.ifBlank { id }, tam = 21.0, peso = 700)
                        if (!pendiente && detalle.estado != null) {
                            AvisoCaja(stringResource(Res.string.ya_decidida, etiquetaEstado(detalle.estado)), col.mut)
                        }

                        Caja {
                            detalle.operacion?.let { FilaDato(stringResource(Res.string.campo_operacion), it) }
                            detalle.destinatario?.let { FilaDato(stringResource(Res.string.campo_destinatario), it) }
                            detalle.texto?.let { contenido ->
                                val categoria = categoriaOperacion(detalle.operacion)
                                val etiquetaContenido = when {
                                    detalle.claveContenido == "prompt" -> stringResource(Res.string.campo_prompt)
                                    categoria == CategoriaOperacion.CORREO -> stringResource(Res.string.campo_contenido)
                                    detalle.claveContenido != null -> detalle.claveContenido!!
                                    else -> stringResource(Res.string.campo_contenido)
                                }
                                FilaDato(etiquetaContenido, contenido.vistaPrevia)
                                if (contenido.esLargo) {
                                    val etiquetaBoton = when (contenido.etiquetaBoton) {
                                        EtiquetaContenido.MAIL_COMPLETO -> stringResource(Res.string.ver_mail_completo)
                                        EtiquetaContenido.CONTENIDO_COMPLETO, null -> stringResource(Res.string.ver_contenido_completo)
                                    }
                                    val tituloCompleto = if (contenido.etiquetaBoton == EtiquetaContenido.MAIL_COMPLETO) {
                                        stringResource(Res.string.titulo_mail_completo)
                                    } else {
                                        stringResource(Res.string.titulo_contenido_completo)
                                    }
                                    BotonGrande(etiquetaBoton, Modifier.fillMaxWidth(), principal = false) {
                                        contenidoCompleto = tituloCompleto to contenido.completo
                                    }
                                }
                            }
                            detalle.adjuntos?.let {
                                FilaDato(stringResource(Res.string.campo_adjuntos), if (it) stringResource(Res.string.adjuntos_con) else stringResource(Res.string.adjuntos_sin))
                            }
                            detalle.campos.forEach { campo ->
                                FilaDato(etiquetaCampoUi(campo.clave), valorCampoUi(campo.clave, campo.valor))
                            }
                        }

                        detalle.motivo?.let { motivo ->
                            Caja(fondo = col.soft, borde = col.acc.copy(alpha = 0.45f)) {
                                Txt(stringResource(Res.string.motivo_asistente), tam = 12.5, peso = 700, color = col.acc)
                                Txt(motivo, tam = 15.0, color = col.ink)
                            }
                        }

                        detalle.venceEn?.let {
                            Caja {
                                FilaDato(stringResource(Res.string.campo_vence_en), textoFecha(it))
                            }
                        }

                        // IDs, hash y JSON: plegados
                        Column {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { mostrarTecnicos = !mostrarTecnicos }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Txt(stringResource(Res.string.detalles_tecnicos), Modifier.weight(1f), tam = 15.0, peso = 600, color = col.mut)
                                Icono(if (mostrarTecnicos) Ic.arriba else Ic.abajo, 20.dp, col.mut)
                            }
                            if (mostrarTecnicos) {
                                Caja {
                                    detalle.tecnicos.forEach { campo ->
                                        FilaDato(etiquetaCampoUi(campo.clave), campo.valor, valorPequeno = true)
                                    }
                                    detalle.jsonTarjeta?.let {
                                        Txt(stringResource(Res.string.tecnico_json_tarjeta), tam = 12.5, peso = 700, color = col.mut)
                                        BloqueJson(it)
                                    }
                                    detalle.jsonAccion?.let {
                                        Txt(stringResource(Res.string.tecnico_json_accion), tam = 12.5, peso = 700, color = col.mut)
                                        BloqueJson(it)
                                    }
                                }
                            }
                        }
                        errorDecision?.let { Txt(it, color = col.danger, tam = 14.5) }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }

        // Aprobar y Rechazar fijos abajo, siempre visibles
        Row(
            Modifier.fillMaxWidth().background(col.bg).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BotonGrande(
                stringResource(Res.string.rechazar),
                Modifier.weight(1f),
                principal = false,
                activo = habilitado && (detalle.estado == null || detalle.puedeRechazar),
            ) {
                comentario = ""
                errorRechazo = null
                dialogoRechazo = true
            }
            BotonGrande(
                if (trabajando) stringResource(Res.string.enviando) else stringResource(Res.string.aprobar),
                Modifier.weight(1f),
                principal = true,
                activo = habilitado && (detalle.estado == null || detalle.puedeAprobar),
            ) {
                aprobar()
            }
        }
    }

    if (dialogoRechazo) {
        AlertDialog(
            onDismissRequest = { if (!trabajando) dialogoRechazo = false },
            title = { Txt(stringResource(Res.string.confirmar_rechazo), tam = 19.0, peso = 700) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Campo(comentario, { comentario = it }, stringResource(Res.string.comentario_rechazo), lineas = 3)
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
                ) { Txt(stringResource(Res.string.rechazar), color = col.danger, peso = 700) }
            },
            dismissButton = { TextButton(enabled = !trabajando, onClick = { dialogoRechazo = false }) { Txt(stringResource(Res.string.cancelar)) } },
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
            Txt(stringResource(Res.string.permisos_titulo), tam = 18.0, peso = 700)
            Spacer(Modifier.width(8.dp))
            Chip(permisos.size.toString(), color = col.acc)
        }
        if (permisos.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Txt(stringResource(Res.string.sin_permisos), color = col.mut, tam = 15.5) }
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
            title = { Txt(stringResource(Res.string.confirmar_revocar), tam = 19.0, peso = 700) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Txt(permiso.txt("operacion").orEmpty(), tam = 15.0, peso = 600)
                    Campo(motivo, { motivo = it }, stringResource(Res.string.motivo_revocacion), lineas = 2)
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
                ) { Txt(stringResource(Res.string.revocar), color = col.danger, peso = 700) }
            },
            dismissButton = { TextButton(enabled = !trabajando, onClick = { paraRevocar = null }) { Txt(stringResource(Res.string.cancelar)) } },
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
        "$usados · ${stringResource(Res.string.sin_tope)}"
    } else {
        val restantes = p.txt("usos_restantes")
        "$usados / ${valorLegible(max)}" + if (restantes != null) " · ${stringResource(Res.string.restantes, restantes)}" else ""
    }
    Caja {
        val estadoPermiso = p.txt("estado_efectivo") ?: p.txt("estado").orEmpty()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt(p.txt("operacion").orEmpty(), Modifier.weight(1f), tam = 17.0, peso = 700)
            Chip(etiquetaEstado(estadoPermiso), color = colorEstado(estadoPermiso))
        }
        p.txt("resumen")?.let { Txt(it, tam = 14.5, color = col.mut) }
        // El de una sola acción ya dice todo en el resumen.
        p.obj("alcance")?.takeIf { "accion_id" !in it }?.let { alcance ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(stringResource(Res.string.campo_alcance), tam = 12.5, peso = 700, color = col.mut)
                Txt(alcance.entries.joinToString("\n") { (k, v) -> "$k: ${valorLegible(v)}" }, tam = 14.5)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            p.txt("origen")?.let { Txt("${stringResource(Res.string.campo_origen)}: ${etiquetaOrigenUi(it)}", tam = 13.5, color = col.mut) }
            p.txt("desde")?.let { Txt("${stringResource(Res.string.desde)}: ${textoFecha(it)}", tam = 13.5, color = col.mut) }
            p.txt("hasta")?.let { Txt("${stringResource(Res.string.hasta)}: ${textoFecha(it)}", tam = 13.5, color = col.mut) }
            Txt("${stringResource(Res.string.usos)}: $usosTexto", tam = 13.5, color = col.mut)
        }
        BotonGrande(stringResource(Res.string.revocar), Modifier.fillMaxWidth(), principal = false) { alRevocar() }
    }
}

@Composable
private fun PantallaAcciones() {
    val acciones = Nucleo.datos.listaAcciones
    var abierta by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(stringResource(Res.string.acciones_titulo), tam = 18.0, peso = 700)
            Spacer(Modifier.width(8.dp))
            Chip(acciones.size.toString(), color = col.acc)
        }
        if (acciones.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { Txt(stringResource(Res.string.sin_acciones), color = col.mut, tam = 15.5) }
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
            Chip(etiquetaEstado(estado), color = colorEstado(estado))
        }
        if (incierta) AvisoCaja(stringResource(Res.string.resultado_incierto_detalle), col.danger)
        a.txt("resumen")?.let { Txt(it, tam = 14.5, color = col.mut) }
        a.txt("motivo_fallo")?.let { Txt(it, tam = 13.5, color = if (incierta) col.danger else col.mut) }
        a.txt("comentario_rechazo")?.let { Txt(it, tam = 13.5, color = col.mut) }
        TextButton(onClick = alTocar) {
            Txt(if (expandida) stringResource(Res.string.plegar) else stringResource(Res.string.expandir), color = col.acc, peso = 600)
        }
        if (expandida) {
            DatosDinamicos(camposDatos(a), omitir = setOf("operacion", "resumen"))
        }
    }
}
