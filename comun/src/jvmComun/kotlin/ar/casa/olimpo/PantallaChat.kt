package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PantallaChat(borrador: String, alEscribir: (String) -> Unit, alAbrirTarjeta: (String) -> Unit, alCargar: (String) -> Unit, alVerArchivos: () -> Unit, alVerCharlas: (() -> Unit)?) {
    val chat = Nucleo.chat
    val alcance = rememberCoroutineScope()
    var cortando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val items = remember(chat) { chat?.let(::itemsChat).orEmpty().asReversed() }
    val marcas = chat?.let { marcasVisibles(it, Nucleo.marcasPendientes) }
    val ultimoRecorrido = items.firstOrNull { it is ItemChat.Recorrido }
    val lista = remember(chat?.sesionId) { LazyListState() }
    LaunchedEffect(items.firstOrNull()?.clave) { if (lista.firstVisibleItemIndex <= 2) lista.scrollToItem(0) }
    LaunchedEffect(chat?.respondiendo) { if (chat?.respondiendo != true) cortando = false }

    // La lista sabe antes que el chat cómo sigue una tarea.
    val tarea = chat?.teseo?.tarea?.let { Nucleo.datos.teseo.tareas[it.sesion]?.takeIf { nueva -> !nueva.abierta } ?: it }
    val sinEmpezar = chat != null && tarea == null && items.isEmpty()
    val paraTeseo = sinEmpezar && Nucleo.paraTeseo && Nucleo.datos.teseo.prendido
    val conTeseo = tarea != null || paraTeseo
    val acento = if (conTeseo) col.teseo else col.acc
    val recibe = Nucleo.datos.archivos != null && !conTeseo
    Column(Modifier.fillMaxSize().then(if (recibe && !Nucleo.subiendo) Modifier.soltarArchivos(Nucleo::adjuntar) else Modifier)) {
        if (alVerCharlas != null && !Nucleo.sinAsistente) BarraCharla(alVerCharlas)
        tarea?.let { AccesosTeseo(it, conNombre = alVerCharlas == null) }
        if (sinEmpezar && Nucleo.datos.teseo.prendido) ElegirAgente()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (paraTeseo) PresentacionTeseo(Modifier.align(Alignment.BottomCenter))
            else if (items.isEmpty()) {
                Txt(
                    stringResource(if (Nucleo.sinAsistente) Res.string.chat_sin_asistente else if (chat == null) Res.string.chat_cargando else Res.string.chat_vacio),
                    Modifier.align(Alignment.Center).padding(24.dp), color = col.mut, tam = 15.5,
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(), state = lista, reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { items(items, key = { it.clave }) { FilaChat(it, marcas, chat, it === ultimoRecorrido) } }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val esperando = Nucleo.datos.pendientes.filter { it.txt("entorno_id") == chat?.entornoId }
            esperando.firstOrNull()?.txt("id")?.let { id ->
                Pendiente(Ic.escudo, pluralStringResource(Res.plurals.chat_tarjetas, esperando.size, esperando.size)) { alAbrirTarjeta(id) }
            }
            Nucleo.datos.secretos.faltan.firstOrNull()?.let {
                Pendiente(Ic.candado, stringResource(Res.string.chat_falta_secreto, nombreSecreto(it))) { alCargar(it) }
            }
            if (Nucleo.datos.archivos?.pocoLugar == true) Pendiente(Ic.alerta, stringResource(Res.string.archivos_poco_lugar), alVerArchivos)
            if (chat?.respondiendo == true) {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(acento))
                    Txt(if (cortando) stringResource(Res.string.chat_cortando) else if (tarea != null) haceCuanto(tarea) else stringResource(Res.string.chat_pensando), Modifier.weight(1f).padding(start = 10.dp), tam = 14.5, color = col.mut)
                    if (!cortando) Txt(
                        stringResource(Res.string.chat_cortar),
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                            cortando = true
                            error = null
                            alcance.launch {
                                runCatching { Nucleo.abortar() }.onFailure { cortando = false; error = Nucleo.mensajeError(it) }
                            }
                        }.padding(horizontal = 14.dp, vertical = 10.dp),
                        tam = 15.0, peso = 600, color = acento,
                    )
                }
            }
            if (chat?.estadoCabeza == "error" && tarea?.abierta != false) {
                Txt(stringResource(if (tarea != null) Res.string.teseo_error else Res.string.chat_error, chat.detalleCabeza ?: "—"), Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.danger, lineas = 4)
            }
            (error ?: Nucleo.errorEnvio)?.let { Txt(it, Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.danger) }
            val escrito by rememberUpdatedState(borrador)
            // Antes que nada de lo que sigue: aunque la tarea termine, el micrófono abierto siempre se ve y se puede cortar.
            val dictado = Nucleo.dictado
            LaunchedEffect(dictado, dictado?.fase) {
                if (dictado?.fase == FaseDictado.LISTO) {
                    alEscribir(sumarDictado(escrito, dictado.texto))
                    Nucleo.soltarDictado()
                }
            }
            if (dictado != null) {
                if (Nucleo.adjuntos.isNotEmpty()) FilaAdjuntos(Nucleo.adjuntos, bloqueado = Nucleo.subiendo)
                Dictando(dictado, borrador)
                return@Column
            }
            val devuelto = Nucleo.textoDevuelto?.takeIf { it.first == chat?.sesionId }?.second
            if (tarea != null && !tarea.abierta) {
                var ocupado by remember { mutableStateOf(false) }
                // No le llegó, y ya no hay campo a donde devolverlo.
                if (devuelto != null) SelectionContainer { Txt(stringResource(Res.string.teseo_no_llego, devuelto), Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.mut) }
                TeseoTermino(tarea, chat?.teseo?.archivos.orEmpty().isNotEmpty(), { accion ->
                    if (!ocupado) alcance.launch {
                        ocupado = true
                        error = null
                        runCatching { accion() }.onFailure { error = Nucleo.mensajeError(it) }
                        ocupado = false
                    }
                }, ocupado)
                return@Column
            }
            if (tarea?.estado == "en_cola") return@Column // todavía no escucha
            val adjuntos = Nucleo.adjuntos
            val subiendo = Nucleo.subiendo
            val puede = chat != null && Nucleo.envio == null && (if (conTeseo) borrador.isNotBlank() && adjuntos.isEmpty() else borrador.isNotBlank() || adjuntos.isNotEmpty())
            val etiqueta = stringResource(if (paraTeseo) Res.string.teseo_escribir else if (conTeseo) Res.string.teseo_agregar else Res.string.chat_escribir)
            fun enviar() {
                if (!puede) return
                cortando = false
                error = null
                if (Nucleo.paraTeseo && !conTeseo) { // se empezó desde otro equipo: no mandarle a Atenea lo que era para Teseo
                    Nucleo.paraTeseo = false
                    error = tx(Res.string.teseo_charla_ocupada)
                    return
                }
                val tarea = borrador.trim()
                if (paraTeseo) Nucleo.lanzarTeseo(tarea) { if (escrito.trim() == tarea) alEscribir("") } else Nucleo.mandar(borrador.trim()) { alEscribir("") }
            }
            // Si no pudo salir, vuelve al campo, delante de lo que se haya escrito mientras tanto.
            LaunchedEffect(devuelto) {
                if (devuelto == null) return@LaunchedEffect
                alEscribir(listOf(devuelto, escrito).filter(String::isNotBlank).joinToString("\n"))
                Nucleo.textoDevuelto = null
            }
            var sinMicrofono by remember { mutableStateOf(false) }
            val hablar = conMicrofono { if (it) { sinMicrofono = false; Nucleo.dictar() } else sinMicrofono = true }
            if (sinMicrofono) Txt(stringResource(Res.string.dictado_sin_permiso), Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.danger)
            LaunchedEffect(Nucleo.textoCompartido) {
                Nucleo.textoCompartido?.let { alEscribir(listOf(escrito, it).filter(String::isNotBlank).joinToString("\n")) }
                Nucleo.textoCompartido = null
            }
            if (adjuntos.isNotEmpty()) {
                FilaAdjuntos(adjuntos, bloqueado = subiendo)
                if (conTeseo) Txt(stringResource(Res.string.teseo_sin_archivos), Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.mut)
            }
            val foco = remember { FocusRequester() }
            if (ENTER_ENVIA) LaunchedEffect(Unit) { foco.requestFocus() }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recibe) BotonAdjuntar(!subiendo)
                BasicTextField(
                    value = borrador,
                    onValueChange = {
                        if (it.isBlank()) Nucleo.olvidarIntento()
                        alEscribir(it)
                    },
                    readOnly = subiendo || (paraTeseo && Nucleo.envio != null),
                    modifier = Modifier.weight(1f).focusRequester(foco).onPreviewKeyEvent {
                        if (recibe && !subiendo && it.type == KeyEventType.KeyDown && it.key == Key.V && it.isCtrlPressed) {
                            val pegados = archivosPegados()
                            if (pegados.isNotEmpty()) {
                                Nucleo.adjuntar(pegados)
                                return@onPreviewKeyEvent true
                            }
                        }
                        val manda = ENTER_ENVIA && it.key == Key.Enter && !it.isShiftPressed
                        if (manda && it.type == KeyEventType.KeyDown) enviar()
                        manda
                    }.semantics { contentDescription = etiqueta },
                    maxLines = 6,
                    textStyle = TextStyle(color = col.ink, fontSize = 16.5.sp, lineHeight = 23.sp, fontFamily = Figtree),
                    cursorBrush = SolidColor(acento),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    decorationBox = { interior ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(col.soft)
                                .border(1.dp, col.line, RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
                            Alignment.CenterStart,
                        ) {
                            if (borrador.isEmpty()) Txt(etiqueta, color = col.mut, tam = 16.5)
                            interior()
                        }
                    },
                )
                if (Nucleo.datos.dictado && !subiendo) BotonIcono(
                    Ic.mic, stringResource(Res.string.dictado_empezar),
                    Modifier.clip(RoundedCornerShape(50)).background(col.soft), tam = 48.dp, toque = hablar,
                )
                if (subiendo) Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(50)).background(col.soft).clickable { Nucleo.cancelarEnvio() },
                    Alignment.Center,
                ) {
                    Girando(-1f, stringResource(Res.string.archivo_esperando), tam = 34.dp)
                    Icono(Ic.parar, 18.dp, col.ink, desc = stringResource(Res.string.archivo_no_mandar))
                } else if (!Nucleo.datos.dictado || borrador.isNotBlank() || adjuntos.isNotEmpty()) BotonIcono(
                    Ic.enviar, stringResource(Res.string.chat_enviar),
                    Modifier.clip(RoundedCornerShape(50)).background(if (puede) acento else col.soft),
                    color = if (!puede) col.mut else if (conTeseo) col.onteseo else col.onacc, tam = 48.dp,
                ) {
                    enviar()
                }
            }
        }
    }
}

/** Ocupa el lugar del campo mientras se dicta: muestra lo entendido, y se termina o se descarta. */
@Composable
private fun Dictando(d: Dictado, borrador: String) {
    // Volver no tira lo dicho.
    AlVolver(d.fase == FaseDictado.ESCUCHANDO) { d.terminar() }
    PantallaPrendida()
    val desplazado = rememberScrollState()
    LaunchedEffect(d.texto, desplazado.maxValue) { desplazado.scrollTo(desplazado.maxValue) }
    if (d.fase == FaseDictado.FALLO) {
        val motivo = if (d.puedeReintentar) Nucleo.mensajeError(d.error) else stringResource(Res.string.dictado_sin_microfono)
        Txt(motivo, Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.danger, lineas = 4)
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BotonIcono(Ic.x, stringResource(Res.string.dictado_descartar), color = col.mut, tam = 48.dp) { Nucleo.soltarDictado() }
        Column(
            Modifier.weight(1f).heightIn(min = 48.dp, max = 190.dp).clip(RoundedCornerShape(24.dp)).background(col.soft)
                .border(1.dp, if (d.fase == FaseDictado.ESCUCHANDO) col.acc else col.line, RoundedCornerShape(24.dp))
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            val dicho = sumarDictado(borrador, d.texto)
            if (dicho.isNotBlank()) Txt(dicho, Modifier.weight(1f, fill = false).padding(bottom = 6.dp).verticalScroll(desplazado), tam = 16.5)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(12.dp), Alignment.Center) {
                    Box(Modifier.size((6 + 6 * d.nivel).dp).clip(RoundedCornerShape(50)).background(if (d.fase == FaseDictado.ESCUCHANDO) col.acc else col.mut))
                }
                val estado = when (d.fase) {
                    FaseDictado.ESCUCHANDO -> Res.string.dictado_escuchando
                    FaseDictado.FALLO -> Res.string.dictado_fallo
                    else -> Res.string.dictado_terminando
                }
                Txt(stringResource(estado) + " · %d:%02d".format(d.segundos / 60, d.segundos % 60), tam = 14.0, color = col.mut, lineas = 1)
            }
        }
        when {
            d.fase == FaseDictado.ESCUCHANDO -> BotonIcono(
                Ic.check, stringResource(Res.string.dictado_listo), Modifier.clip(RoundedCornerShape(50)).background(col.acc), color = col.onacc, tam = 48.dp,
            ) { d.terminar() }
            d.puedeReintentar -> BotonIcono(
                Ic.refrescar, stringResource(Res.string.dictado_reintentar), Modifier.clip(RoundedCornerShape(50)).background(col.acc), color = col.onacc, tam = 48.dp,
            ) { d.reintentar() }
        }
    }
}

/** Algo que te espera a vos, arriba de donde se escribe. */
@Composable
fun Pendiente(icono: String, texto: String, toque: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(col.sheet).border(1.dp, col.acc, RoundedCornerShape(14.dp))
        .clickable(onClick = toque).padding(horizontal = 14.dp, vertical = 12.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icono(icono, 20.dp, col.acc)
    Txt(texto, Modifier.weight(1f), tam = 15.0, peso = 600)
    Icono(Ic.chevron, 18.dp, col.mut)
}

@Composable
private fun FilaChat(item: ItemChat, marcas: Map<String, Marca>?, chat: ChatDatos?, ultimoRecorrido: Boolean) {
    val respondiendo = chat?.respondiendo == true
    val marca = @Composable { if (marcas != null) Bandera(marcas[item.clave]) { Nucleo.marcar(item.clave, it) } }
    when (item) {
        is ItemChat.Mio -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            item.archivos.forEach { FilaArchivo(it, Modifier.padding(start = 48.dp, bottom = 6.dp).widthIn(max = 320.dp), grande = true, conBotones = false) }
            if (item.texto.isNotEmpty()) SelectionContainer {
                Txt(
                    item.texto,
                    Modifier.padding(start = 48.dp).clip(RoundedCornerShape(20.dp)).background(col.line).padding(horizontal = 16.dp, vertical = 11.dp),
                    tam = 16.5,
                )
            }
            if (item.enCamino) Txt(stringResource(Res.string.chat_en_camino), Modifier.padding(top = 3.dp, end = 6.dp), tam = 12.5, color = col.mut)
        }
        is ItemChat.Suyo -> Column {
            SelectionContainer { MarkdownVista(item.texto) }
            marca()
        }
        is ItemChat.Entrega -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item.archivos.forEach { FilaArchivo(it, Modifier.widthIn(max = 420.dp), grande = true) }
        }
        is ItemChat.Punto -> FilaPunto(item, respondiendo, marca)
        is ItemChat.Aviso -> Nota(item.despertador?.let { stringResource(Res.string.chat_despertador, it) } ?: stringResource(Res.string.chat_aviso))
        is ItemChat.Corte -> Nota(stringResource(Res.string.chat_cortada))
        is ItemChat.Resumen -> Nota(stringResource(Res.string.chat_resumida))
        is ItemChat.Recorrido -> chat?.teseo?.let { FilaRecorrido(item, it.tarea, ultimoRecorrido) }
        is ItemChat.Captura -> chat?.let { FilaCaptura(item, it.sesionId) }
        is ItemChat.Resultado -> FilaResultado(item.detalle)
    }
}

private const val OPCIONES_MS = 6_000L

/** Un toque deja la marca; lo demás es opcional y se va solo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Bandera(marca: Marca?, alMarcar: (Marca?) -> Unit) {
    var opciones by rememberSaveable { mutableStateOf(false) }
    var seVan by rememberSaveable { mutableStateOf(false) }
    var comentario by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(opciones, seVan, comentario == null, marca) {
        if (opciones && seVan && comentario == null) {
            delay(OPCIONES_MS)
            opciones = false
        }
    }
    val cerrar = { opciones = false; comentario = null }
    BotonIcono(
        Ic.bandera, stringResource(if (marca == null) Res.string.marca_poner else Res.string.marca_puesta),
        Modifier.offset(x = (-12).dp), color = if (marca == null) col.mut.copy(alpha = 0.6f) else col.acc, tam = 40.dp, dibujo = 17.dp,
    ) {
        if (marca == null) {
            alMarcar(Marca())
            seVan = true
            opciones = true
        } else if (opciones) cerrar() else {
            seVan = false
            opciones = true
        }
    }
    if (!opciones || marca == null) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "entendio_mal" to Res.string.marca_entendio_mal,
            "esta_mal" to Res.string.marca_esta_mal,
            "no_sirvio" to Res.string.marca_no_sirvio,
        ).forEach { (motivo, texto) ->
            OpcionMarca(stringResource(texto), marca.motivo == motivo) { alMarcar(marca.copy(motivo = motivo)) }
        }
        OpcionMarca(stringResource(Res.string.marca_comentar), !marca.comentario.isNullOrEmpty()) { comentario = marca.comentario.orEmpty() }
        OpcionMarca(stringResource(Res.string.marca_sacar), false) { cerrar(); alMarcar(null) }
    }
    comentario?.let { texto ->
        Campo(texto, { comentario = it.take(4000) }, stringResource(Res.string.marca_comentario), Modifier.padding(top = 10.dp), lineas = 2)
        BotonGrande(stringResource(Res.string.marca_guardar), Modifier.fillMaxWidth().padding(top = 8.dp)) {
            alMarcar(marca.copy(comentario = texto.trim()))
            cerrar()
        }
    }
}

@Composable
private fun OpcionMarca(texto: String, elegida: Boolean, toque: () -> Unit) = Box(
    Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).background(col.soft)
        .border(1.dp, if (elegida) col.acc else col.line, RoundedCornerShape(12.dp))
        .clickable(onClick = toque).padding(horizontal = 14.dp, vertical = 9.dp),
    Alignment.Center,
) { Txt(texto, tam = 14.5, peso = 600, color = if (elegida) col.acc else col.ink, lineas = 1) }

@Composable
private fun Nota(texto: String) = Box(Modifier.fillMaxWidth(), Alignment.Center) { Txt(texto, tam = 13.0, color = col.mut) }

/** Lo que contó el asistente queda a la vista; las herramientas que usó, plegadas abajo. */
@Composable
private fun FilaPunto(punto: ItemChat.Punto, respondiendo: Boolean, marca: @Composable () -> Unit) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    val ahora = if (respondiendo) punto.pasos.lastOrNull { it.estado == EstadoPaso.EN_CURSO } else null
    Column {
        punto.texto?.let { SelectionContainer { MarkdownVista(it) } }
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { abierto = !abierto }.heightIn(min = 40.dp).padding(end = 8.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            if (ahora != null) Girando(-1f, stringResource(Res.string.chat_pensando), tam = 16.dp) else IconoPaso(punto.estado)
            val resumen = ahora ?: punto.pasos.singleOrNull()
            Txt(
                if (resumen != null) textoPaso(resumen) else pluralStringResource(Res.plurals.chat_herramientas, punto.pasos.size, punto.pasos.size),
                Modifier.weight(1f, fill = false), tam = 14.0, color = col.mut, lineas = 1,
            )
            Icono(if (abierto) Ic.arriba else Ic.abajo, 16.dp, col.mut)
        }
        if (abierto) {
            Column(Modifier.padding(start = 24.dp, top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                punto.pasos.forEach { paso ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconoPaso(paso.estado)
                        Txt(textoPaso(paso), tam = 14.0, color = col.mut, lineas = 4)
                    }
                }
            }
            if (punto.texto != null) marca()
        }
    }
}

@Composable
private fun IconoPaso(estado: EstadoPaso) = when (estado) {
    EstadoPaso.EN_CURSO -> Icono(Ic.reloj, 16.dp, col.mut)
    EstadoPaso.LISTO -> Icono(Ic.check, 16.dp, col.mut)
    EstadoPaso.ESPERA -> Icono(Ic.candado, 16.dp, col.acc)
    EstadoPaso.FALLO -> Icono(Ic.x, 16.dp, col.mut)
}

@Composable
private fun textoPaso(paso: PasoChat): String {
    val nombre = when (paso.nombre) {
        "leer_url" -> stringResource(Res.string.paso_leer_url)
        "web_buscar" -> stringResource(Res.string.paso_web_buscar)
        "ejecutar" -> stringResource(Res.string.paso_ejecutar)
        "permisos_pedir" -> stringResource(Res.string.paso_permisos_pedir)
        "permisos_ver" -> stringResource(Res.string.paso_permisos_ver)
        "mails_buscar" -> stringResource(Res.string.paso_mails_buscar)
        "mail_leer" -> stringResource(Res.string.paso_mail_leer)
        "preparar_respuesta" -> stringResource(Res.string.paso_preparar_respuesta)
        "preparar_mail" -> stringResource(Res.string.paso_preparar_mail)
        "memoria_guardar" -> stringResource(Res.string.paso_memoria_guardar)
        "despertadores_ver" -> stringResource(Res.string.paso_despertadores_ver)
        "despertador_guardar" -> stringResource(Res.string.paso_despertador_guardar)
        "despertador_probar" -> stringResource(Res.string.paso_despertador_probar)
        "despertador_borrar" -> stringResource(Res.string.paso_despertador_borrar)
        "despertador_sin_novedad" -> stringResource(Res.string.paso_despertador_sin_novedad)
        "memoria_buscar" -> stringResource(Res.string.paso_memoria_buscar)
        "charlas_buscar" -> stringResource(Res.string.paso_charlas_buscar)
        "agenda_ver" -> stringResource(Res.string.paso_agenda_ver)
        "agenda_guardar" -> stringResource(Res.string.paso_agenda_guardar)
        "tareas_ver" -> stringResource(Res.string.paso_tareas_ver)
        "tareas_guardar" -> stringResource(Res.string.paso_tareas_guardar)
        "agenda_borrar" -> stringResource(Res.string.paso_agenda_borrar)
        "agenda_deshacer" -> stringResource(Res.string.paso_agenda_deshacer)
        "taller_ejecutar" -> stringResource(Res.string.paso_taller_ejecutar)
        "imagen_ver" -> stringResource(Res.string.paso_imagen_ver)
        "archivo_entregar" -> stringResource(Res.string.paso_archivo_entregar)
        "archivos_buscar" -> stringResource(Res.string.paso_archivos_buscar)
        "archivo_traer" -> stringResource(Res.string.paso_archivo_traer)
        "mail_adjuntos" -> stringResource(Res.string.paso_mail_adjuntos)
        "whatsapp_chats" -> stringResource(Res.string.paso_whatsapp_chats)
        "whatsapp_leer" -> stringResource(Res.string.paso_whatsapp_leer)
        "whatsapp_buscar" -> stringResource(Res.string.paso_whatsapp_buscar)
        "whatsapp_escuchar", "audio_escuchar" -> stringResource(Res.string.paso_audio_escuchar)
        "whatsapp_adjunto" -> stringResource(Res.string.paso_whatsapp_adjunto)
        else -> paso.nombre // una herramienta nueva se muestra con su nombre
    }
    return listOfNotNull(nombre, paso.detalle?.replace('\n', ' ')).joinToString(" · ")
}
