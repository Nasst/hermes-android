package ar.casa.hermes

import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter

private fun hora(ms: Long) = DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable
fun Chat(abrirPanel: () -> Unit) {
    val n = Nucleo; val c = col
    val charla = n.actual?.let { n.charlas[it] }
    val items = if (n.actual == null) n.enCreacion else charla?.items.orEmpty()
    val vacio = n.actual == null && items.isEmpty()
    val titulo = charla?.titulo?.ifBlank { null } ?: n.actual?.let { a -> n.lista.find { it.sid == a }?.titulo }.orEmpty()
    val lista = rememberLazyListState()
    val alcance = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Row(Modifier.statusBarsPadding().padding(8.dp, 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            val espera = n.charlas.values.any { it.sid != n.actual && it.tarjetas.isNotEmpty() }
            Box {
                BotonIcono(Ic.menu, if (espera) tx(R.string.chats_espera) else tx(R.string.chats), toque = abrirPanel)
                if (espera) Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 8.dp).size(10.dp).clip(RoundedCornerShape(5.dp)).background(c.warn))
            }
            Txt(titulo, Modifier.weight(1f).semantics { heading() }, tam = 17.0, peso = 600, lineas = 1)
            BotonIcono(Ic.mas, tx(R.string.nuevo), fondo = c.soft) { n.nuevo() }
        }
        AnimatedVisibility(n.conexion == Conexion.SIN_RED) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(c.soft).clickable { n.reintentarConexion() }.padding(16.dp, 12.dp), Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { Txt(tx(R.string.sin_conexion), tam = 15.5, peso = 600); Txt(tx(R.string.sigo_probando), tam = 14.0, color = c.mut) }
                Txt(tx(R.string.reintentar), Modifier.align(Alignment.CenterVertically), tam = 15.0, peso = 600, color = c.acc)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (vacio) Column(Modifier.align(Alignment.Center).padding(horizontal = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // Con el teclado abierto no entra: queda solo la pregunta.
                if (!WindowInsets.isImeVisible) Icon(painterResource(R.drawable.hermes), null, Modifier.layout { m, k -> val p = m.measure(k); layout(p.width, 160.dp.roundToPx()) { p.place(0, -50.dp.roundToPx()) } }.requiredSize(260.dp), c.acc)
                Txt(tx(R.string.que_necesitas), tam = 29.0, peso = 600)
            }
            else if (items.isEmpty() && charla?.cargada != true) Txt(if (n.conexion == Conexion.SIN_RED) "" else tx(R.string.trayendo), Modifier.align(Alignment.Center), color = c.mut)
            else key(n.actual) { Mensajes(items, charla, lista) }
            val lejos by remember { derivedStateOf { lista.canScrollForward && lista.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.index < lista.layoutInfo.totalItemsCount - 1 || it.offset + it.size > lista.layoutInfo.viewportEndOffset + 400 } == true } }
            if (lejos && !vacio) BotonIcono(Ic.abajo, tx(R.string.al_final), Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).borde(c.line, RoundedCornerShape(50)), c.sheet, tam = 44.dp) { alcance.launch { lista.scrollToItem(items.size) } }
        }
        if (vacio && n.boton == null) Fichas(Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp), true)
        Redactar(charla)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Fichas(m: Modifier, centrado: Boolean, alTocar: () -> Unit = {}) = FlowRow(m.fillMaxWidth(), Arrangement.spacedBy(9.dp, if (centrado) Alignment.CenterHorizontally else Alignment.Start), Arrangement.spacedBy(9.dp)) {
    Nucleo.botones.forEach { b -> Ficha(b.nombre) { alTocar(); Nucleo.tocarBoton(b) } }
    BotonIcono(Ic.mas, tx(R.string.agregar_boton), Modifier.borde(col.line, RoundedCornerShape(23.dp)), color = col.mut, tam = 46.dp) { alTocar(); Nucleo.editando = null; Nucleo.pantalla = Pantalla.EDITOR }
}

@Composable
private fun Mensajes(items: List<Item>, charla: Charla?, lista: LazyListState) {
    val tocando by lista.interactionSource.collectIsDraggedAsState()
    var seguir by remember { mutableStateOf(true) }
    // Sigue el final mientras la persona no se vaya para arriba.
    LaunchedEffect(tocando, lista.isScrollInProgress) { if (tocando) seguir = false else if (!lista.isScrollInProgress && !lista.canScrollForward) seguir = true }
    LaunchedEffect(items.lastOrNull { it is Mio }?.id) { seguir = true }
    LaunchedEffect(items, seguir) { if (seguir) lista.scrollToItem(items.size) }
    // Al abrir un chat las fotos llegan después que el texto y lo empujan: los primeros segundos se queda pegado al final.
    val ultimo by rememberUpdatedState(items.size)
    LaunchedEffect(charla?.sid) {
        withTimeoutOrNull(4000) { snapshotFlow { lista.canScrollForward }.collect { if (it && seguir && !tocando) lista.scrollToItem(ultimo) } }
    }
    val alto = lista.layoutInfo.viewportSize.height
    LaunchedEffect(alto) { if (seguir) lista.scrollToItem(items.size) }
    LazyColumn(Modifier.fillMaxSize(), lista, PaddingValues(20.dp, 10.dp)) {
        items(items, key = { it.id }, contentType = { it::class }) { i ->
            when (i) {
                is Mio -> VerMio(i)
                is Trabajo -> VerTrabajo(i, charla)
                is Suyo -> SelectionContainer(Modifier.padding(bottom = 18.dp, top = 4.dp).semantics { if (i.enCurso) liveRegion = LiveRegionMode.Polite }) { MarkdownVista(i.texto, i.enCurso) }
                is Tarjeta -> VerTarjeta(charla?.sid.orEmpty(), i)
                is Avance -> VerAvance(i)
                is Nota -> Txt(i.texto, Modifier.padding(bottom = 16.dp), tam = 15.0, color = col.mut)
            }
        }
        item(key = "fin") { Spacer(Modifier.height(1.dp)) }
    }
}

@Composable
private fun VerMio(m: Mio) {
    val c = col; val portapapeles = LocalClipboard.current; val alcance = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp), Alignment.End) {
        m.adjuntos.forEach { a -> VerAdjunto(a) }
        if (m.texto.isNotBlank()) Box(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)).background(c.user)
            .combinedClickable(onLongClickLabel = tx(R.string.copiar), onLongClick = { alcance.launch { portapapeles.setClipEntry(ClipEntry(ClipData.newPlainText("mensaje", m.texto))) } }) {}.padding(16.dp, 11.dp)) { Txt(m.texto) }
        if (m.envio == Envio.SALIENDO) Txt(tx(if (m.adjuntos.any { it.startsWith("voice-message-") }) R.string.pasando_texto else R.string.enviando), tam = 13.5, color = c.mut)
        if (m.envio == Envio.FALLO) Txt(tx(R.string.no_salio), Modifier.clip(RoundedCornerShape(10.dp)).clickable { Nucleo.reintentar(m) }.padding(6.dp, 10.dp), tam = 14.5, peso = 600, color = c.warn)
    }
}

@Composable
private fun VerAdjunto(ruta: String) {
    val nombre = Uri.decode(ruta.substringAfterLast('/'))
    val voz = nombre.startsWith("voice-message-")
    val img = if (voz) null else rememberImagen(ruta, 800)
    if (img != null) Image(img, tx(R.string.foto_tuya), Modifier.widthIn(max = 220.dp).heightIn(max = 260.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Fit)
    else Row(Modifier.clip(RoundedCornerShape(18.dp)).background(col.user).padding(14.dp, 11.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icono(if (voz) Ic.mic else Ic.archivo, 20.dp); Txt(if (voz) tx(R.string.mensaje_voz) else nombre, Modifier.widthIn(max = 230.dp), lineas = 1)
    }
}

@Composable
private fun VerTrabajo(t: Trabajo, ch: Charla?) {
    val c = col
    val vivo = t.fin == null && ch?.corriendo == true
    if (!vivo && t.pasos.isEmpty()) return
    var abierto by rememberSaveable { mutableStateOf(false) }
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (vivo) LaunchedEffect(Unit) { while (true) { ahora = System.currentTimeMillis(); delay(1000) } }
    val tiempo = duracion((t.fin ?: ahora) - t.inicio)
    val esperando = ch?.tarjetas?.isNotEmpty() == true
    val ultimo = t.pasos.lastOrNull { it.detalle.isNotEmpty() || it.segundos != null || !it.listo }
    val n = t.pasos.count { !it.id.startsWith("n-") }
    val resumen = when {
        vivo && esperando -> tx(R.string.te_espera)
        vivo -> (if (ultimo?.listo == false) ultimo.nombre else if (ch.items.any { it is Suyo && it.enCurso }) tx(R.string.escribiendo) else tx(R.string.pensando)) + " · $tiempo"
        n == 1 -> "${ultimo?.nombre ?: tx(R.string.un_paso)} · $tiempo"
        else -> tx(R.string.n_pasos, n) + " · $tiempo"
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(t.pasos.isNotEmpty(), if (abierto) tx(R.string.cerrar) else tx(R.string.ver_trabajo)) { abierto = !abierto }.heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(Modifier.width(18.dp), Alignment.Center) { if (vivo) Punto() else Icono(Ic.check, 18.dp, c.mut) }
            Txt(resumen, Modifier.weight(1f), tam = 15.0, color = c.mut, lineas = 1)
            if (t.pasos.isNotEmpty()) Icono(if (abierto) Ic.arriba else Ic.abajo, 20.dp, c.mut)
        }
        AnimatedVisibility(abierto) {
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(c.soft).padding(14.dp, 16.dp)) {
                t.pasos.forEachIndexed { i, p -> Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.width(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(22.dp), Alignment.Center) { if (!p.listo) Punto() else Icono(if (p.fallo) Ic.x else Ic.check, 17.dp, if (p.fallo) c.warn else c.mut) }
                        if (i < t.pasos.lastIndex) Box(Modifier.width(1.dp).weight(1f).background(c.line))
                    }
                    Column(Modifier.weight(1f).padding(bottom = if (i < t.pasos.lastIndex) 14.dp else 2.dp), Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Txt(p.nombre, Modifier.weight(1f), tam = 15.5, peso = 500)
                            p.segundos?.let { Txt(if (it < 1) tx(R.string.menos_1s) else duracion((it * 1000).toLong()), tam = 14.0, color = c.mut) }
                        }
                        if (p.detalle.isNotBlank()) Txt(p.detalle, tam = 14.0, color = c.mut, lineas = 6)
                    }
                } }
            }
        }
    }
}

@Composable
private fun VerAvance(a: Avance) = Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(18.dp)).background(col.soft).padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.width(18.dp), Alignment.Center) { if (a.vivo) Punto() else Icono(if (a.texto.startsWith("✗")) Ic.x else Ic.check, 18.dp, if (a.texto.startsWith("✗")) col.warn else col.mut) }
    Txt(a.texto.trimStart('✓', '✗', ' '), Modifier.weight(1f), tam = 15.0, color = col.mut)
}

@Composable private fun Punto() = Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(col.acc))

@Composable
private fun VerTarjeta(sid: String, t: Tarjeta) {
    val c = col
    var abierto by rememberSaveable(t.abierta) { mutableStateOf(t.abierta) }
    if (!abierto) {
        val (que, ic) = when (t.respuesta) {
            "once" -> tx(R.string.aprobaste) to Ic.check; "deny" -> tx(R.string.rechazaste) to Ic.x; "cancelada" -> tx(R.string.se_cancelo) to Ic.x; "" -> tx(R.string.ya_contestado) to Ic.check
            else -> tx(R.string.contestaste, t.respuesta) to Ic.check
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(18.dp)).background(c.soft).clickable { abierto = true }.padding(16.dp, 13.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icono(ic, 22.dp, if (t.respuesta == "deny" || t.respuesta == "cancelada") c.mut else c.acc, 2.2f)
            Column(Modifier.weight(1f)) {
                Txt(que, tam = 16.0, peso = 600, lineas = 2)
                Txt(t.texto.lineSequence().first(), tam = 14.0, color = c.mut, lineas = 2)
                Txt("${t.cuando?.let { hora(it) + " · " }.orEmpty()}${tx(if (t.esPregunta) R.string.ver_pregunta else R.string.ver_pedido)}", tam = 14.0, color = c.mut)
            }
            Icono(Ic.abajo, 20.dp, c.mut)
        }
        return
    }
    var mandando by remember(t.abierta) { mutableStateOf(false) }
    LaunchedEffect(mandando) { if (mandando) { delay(8000); mandando = false } }
    val elegir = { e: String -> mandando = true; Nucleo.decidir(sid, t, e); Unit }
    val color = if (!t.abierta) c.line else if (t.esPregunta) c.acc else c.warn
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).borde(color, RoundedCornerShape(24.dp), 1.5.dp).clip(RoundedCornerShape(24.dp))
        .then(if (t.abierta) Modifier else Modifier.clickable { abierto = false }).padding(16.dp, 18.dp, 16.dp, 14.dp), Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!t.esPregunta) Icono(Ic.escudo, 20.dp, if (t.abierta) c.warn else c.mut)
            Txt(if (t.esPregunta) tx(R.string.te_pregunta) else if (t.abierta) tx(R.string.necesito_aprobacion) else tx(R.string.pedido_aprobacion), Modifier.weight(1f), tam = 15.0, peso = 600, color = if (t.abierta) color else c.mut)
            if (t.abierta && t.vence > 0) Txt(tx(R.string.vence, hora(t.vence)), tam = 14.0, peso = 500, color = c.mut)
            if (!t.abierta) Icono(Ic.arriba, 20.dp, c.mut)
        }
        val lineas = t.texto.lines()
        SelectionContainer { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Todo el pedido, siempre: nunca se recorta lo que se está por aprobar.
            Txt(lineas.first(), tam = if (lineas.first().length > 160) 17.0 else 20.0, peso = 600, alto = 1.28)
            val resto = lineas.drop(1).joinToString("\n").trim()
            if (resto.isNotEmpty() || t.comando != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.soft).padding(14.dp, 13.dp), Arrangement.spacedBy(9.dp)) {
                Txt(if (t.comando != null) tx(R.string.va_a_correr) else tx(R.string.va_a_hacer), tam = 14.0, color = c.mut)
                t.comando?.let { Text(it, fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp) }
                if (resto.isNotEmpty()) Txt(resto, tam = 15.5, alto = 1.45)
            }
        } }
        if (t.abierta) {
            if (t.esPregunta) t.opciones.forEach { o -> BotonGrande(o.removeSuffix(" (Recommended)"), Modifier.fillMaxWidth(), principal = false, activo = !mandando) { elegir(o) } }
            else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotonGrande(tx(R.string.rechazar), Modifier.weight(1f), false, !mandando) { elegir("deny") }
                BotonGrande(tx(R.string.aprobar), Modifier.weight(1f), true, !mandando) { elegir("once") }
            }
        }
    }
}

// ---- El campo para escribir

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Redactar(charla: Charla?) {
    val n = Nucleo; val c = col; val ctx = LocalContext.current
    val foco = remember { FocusRequester() }; val teclado = LocalSoftwareKeyboardController.current
    var hoja by remember { mutableStateOf(false) }
    var grabadora by remember { mutableStateOf<Grabadora?>(null) }
    val alcance = rememberCoroutineScope()
    val gestorFoco = LocalFocusManager.current
    val conFoco = LocalWindowInfo.current.isWindowFocused  // antes de eso Android ignora el pedido de teclado
    LaunchedEffect(n.pedirTeclado, conFoco) { if (conFoco && n.pedirTeclado > 0) { delay(80); runCatching { foco.requestFocus() }; teclado?.show(); n.pedirTeclado = 0 } }
    DisposableEffect(Unit) { onDispose { grabadora?.cancelar() } }

    val grabar = { grabadora = runCatching { Grabadora(ctx) }.onFailure { n.aviso = tx(R.string.sin_microfono) }.getOrNull() }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) grabar() else n.aviso = tx(R.string.permiso_microfono) }
    val permisoAvisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val sumar = { us: List<Uri> -> n.adjuntos = n.adjuntos + us.map { Archivos.describir(ctx, it) }; n.pedirTeclado++ }
    val fotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { if (it.isNotEmpty()) sumar(it) }
    val archivos = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) sumar(it) }
    var destino by rememberSaveable { mutableStateOf<String?>(null) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> destino?.let { if (ok) sumar(listOf(Uri.parse(it))) } }

    val g = grabadora
    if (g != null) { Grabando(g, { g.cancelar(); grabadora = null }, { val f = g.terminar(); grabadora = null; if (f != null) alcance.launch { n.aviso = tx(R.string.pasando_texto); n.aTexto(f) } }) { val f = g.terminar(); grabadora = null; if (f != null) n.enviarVoz(f) }; return }

    val enviar = {
        if (n.puedeEnviar()) {
            n.enviar(); teclado?.hide(); gestorFoco.clearFocus()
            // El permiso se pide la primera vez que tiene sentido: cuando hay una respuesta por la que avisar.
            if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permisoAvisos.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val tarjeta = charla?.tarjetas?.lastOrNull()
    val ayuda = when { tarjeta?.esPregunta == true -> tx(R.string.con_tus_palabras); tarjeta != null -> tx(R.string.que_cambiar); charla?.corriendo == true -> tx(R.string.suma_algo); else -> tx(R.string.escribile) }
    Column(Modifier.padding(12.dp, 8.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(c.sheet).borde(c.line, RoundedCornerShape(26.dp))) {
        n.boton?.let { b ->
            Row(Modifier.padding(start = 12.dp, top = 12.dp).height(40.dp).clip(RoundedCornerShape(20.dp)).background(c.user).padding(start = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(b.nombre, tam = 15.5, peso = 600); BotonIcono(Ic.x, tx(R.string.sacar_boton), tam = 40.dp) { n.boton = null }
            }
        }
        if (n.adjuntos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp, 12.dp, 12.dp, 0.dp), Arrangement.spacedBy(8.dp)) {
            n.adjuntos.forEach { a -> Box {
                val img = if (a.esImagen) rememberImagen(a.uri.toString(), 300) else null
                if (img != null) Image(img, a.nombre, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                else Column(Modifier.height(72.dp).widthIn(max = 190.dp).clip(RoundedCornerShape(14.dp)).background(c.soft).padding(start = 12.dp, end = 40.dp), Arrangement.Center) { Icono(Ic.archivo, 20.dp, c.mut); Txt(a.nombre, tam = 14.0, peso = 500, lineas = 1) }
                BotonIcono(Ic.x, tx(R.string.quitar, a.nombre), Modifier.align(Alignment.TopEnd).padding(2.dp), c.bg.copy(alpha = .75f), tam = 30.dp) { n.adjuntos = n.adjuntos - a }
            } }
        }
        BasicTextField(n.borrador, { n.borrador = it }, Modifier.fillMaxWidth().focusRequester(foco).semantics { contentDescription = tx(R.string.mensaje) }.padding(18.dp, 14.dp, 18.dp, 4.dp), maxLines = 8,
            textStyle = LocalTextStyle.current.copy(fontSize = 17.sp), cursorBrush = SolidColor(c.acc), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { f -> if (n.borrador.text.isEmpty()) Txt(ayuda, tam = 17.0, color = c.mut, lineas = 1); f() })
        Row(Modifier.padding(start = 5.dp, end = 5.dp, bottom = 5.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            BotonIcono(Ic.mas, tx(R.string.adjuntar)) { gestorFoco.clearFocus(); hoja = true }
            Spacer(Modifier.weight(1f))
            BotonIcono(Ic.mic, tx(R.string.hablar)) { if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) grabar() else permiso.launch(Manifest.permission.RECORD_AUDIO) }
            if (charla?.corriendo == true && !n.puedeEnviar()) Box(Modifier.padding(2.dp).size(44.dp).clip(RoundedCornerShape(22.dp)).background(c.ink).clickable { n.frenar() }.semantics { contentDescription = tx(R.string.frenar); role = Role.Button }, Alignment.Center) { Box(Modifier.size(15.dp).clip(RoundedCornerShape(3.dp)).background(c.bg)) }
            else n.puedeEnviar().let { p -> BotonIcono(Ic.sube, tx(R.string.enviar), Modifier.padding(2.dp), if (p) c.acc else c.soft, if (p) c.onacc else c.mut, 44.dp, p, 2.2f, enviar) }
        }
    }

    if (hoja) ModalBottomSheet({ hoja = false }, containerColor = c.bg, shape = RoundedCornerShape(28.dp, 28.dp, 0.dp, 0.dp), scrimColor = Color(0x990C060A)) {
        Column(Modifier.padding(16.dp, 0.dp, 16.dp, 28.dp), Arrangement.spacedBy(18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                @Composable fun fuente(i: String, t: String, f: () -> Unit) = Column(Modifier.weight(1f).height(88.dp).clip(RoundedCornerShape(20.dp)).background(c.soft).clickable(role = Role.Button) { hoja = false; f() }, Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icono(i, 26.dp); Txt(t, tam = 15.0, peso = 500) }
                fuente(Ic.camara, tx(R.string.camara)) {
                    val f = File(ctx.cacheDir, "fotos").apply { mkdirs() }.resolve("foto-${System.currentTimeMillis()}.jpg")
                    val u = FileProvider.getUriForFile(ctx, "ar.casa.hermes.archivos", f); destino = u.toString()
                    runCatching { camara.launch(u) }.onFailure { n.aviso = tx(R.string.sin_camara) }
                }
                fuente(Ic.foto, tx(R.string.fotos)) { fotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                fuente(Ic.archivo, tx(R.string.archivo)) { archivos.launch(arrayOf("*/*")) }
            }
            Txt(tx(R.string.mis_botones), tam = 15.0, peso = 500, color = c.mut)
            Fichas(Modifier, false) { hoja = false }
        }
    }
}

@Composable
private fun Grabando(g: Grabadora, cancelar: () -> Unit, aTexto: () -> Unit, enviar: () -> Unit) {
    val c = col
    val barras = remember { mutableStateListOf<Float>().apply { repeat(30) { add(0f) } } }
    var seg by remember { mutableIntStateOf(0) }
    val vista = LocalView.current
    DisposableEffect(Unit) { vista.keepScreenOn = true; onDispose { vista.keepScreenOn = false } }
    LaunchedEffect(g) { while (true) { barras.removeAt(0); barras.add(g.nivel()); seg = g.segundos(); delay(90) } }
    Column(Modifier.padding(12.dp, 8.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(c.user).padding(16.dp, 22.dp, 16.dp, 16.dp), Arrangement.spacedBy(20.dp)) {
        Row(Modifier.padding(horizontal = 6.dp)) { Txt(tx(R.string.te_escucho), Modifier.weight(1f), tam = 17.0, peso = 600); Txt("%d:%02d".format(seg / 60, seg % 60), tam = 17.0) }
        Row(Modifier.fillMaxWidth().height(52.dp), Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { barras.forEach { Box(Modifier.width(5.dp).height((5 + 45 * it).dp).clip(RoundedCornerShape(3.dp)).background(c.acc)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.height(52.dp).clip(RoundedCornerShape(26.dp)).clickable(onClick = cancelar).padding(horizontal = 18.dp), Alignment.Center) { Txt(tx(R.string.cancelar), tam = 16.0, peso = 500) }
            Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp)).background(c.bg).clickable(onClick = aTexto), Alignment.Center) { Txt(tx(R.string.a_texto), tam = 16.0, peso = 600) }
            BotonIcono(Ic.sube, tx(R.string.enviar), fondo = c.acc, color = c.onacc, tam = 52.dp, grosor = 2.2f, toque = enviar)
        }
    }
}
