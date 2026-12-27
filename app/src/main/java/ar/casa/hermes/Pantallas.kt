package ar.casa.hermes

import android.Manifest
import android.content.pm.PackageManager

import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.TextStyle as Estilo
import java.util.Locale

val ES = Locale.forLanguageTag("es-AR")

@Composable
fun Raiz() {
    val barra = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { snapshotFlow { Nucleo.aviso }.collectLatest { if (it != null) { barra.showSnackbar(it, duration = SnackbarDuration.Short); Nucleo.aviso = null } } }
    Box(Modifier.fillMaxSize().background(col.bg)) {
        if (Nucleo.conexion == Conexion.SIN_CUENTA) Entrada()
        else when (Nucleo.pantalla) {
            Pantalla.CHAT -> ConPanel()
            Pantalla.BOTONES -> MisBotones()
            Pantalla.EDITOR -> Editor()
            Pantalla.AJUSTES -> Ajustes()
        }
        SnackbarHost(barra, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 110.dp))
    }
}

@Composable
fun Campo(v: String, cambia: (String) -> Unit, etiqueta: String, m: Modifier = Modifier, renglones: Int = 1, clave: Boolean = false, tipo: KeyboardType = KeyboardType.Text, ejemplo: String = "") {
    val c = col
    Column(m, Arrangement.spacedBy(8.dp)) {
        Txt(etiqueta, tam = 15.0, peso = 600)
        BasicTextField(v, cambia, Modifier.fillMaxWidth().semantics { contentDescription = etiqueta }, singleLine = renglones == 1, minLines = renglones,
            textStyle = LocalTextStyle.current.copy(fontSize = 16.5.sp), cursorBrush = SolidColor(c.acc),
            visualTransformation = if (clave) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = tipo, autoCorrectEnabled = tipo == KeyboardType.Text, capitalization = if (tipo == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None),
            decorationBox = { campo -> Box(Modifier.borde(c.mut, RoundedCornerShape(16.dp)).padding(15.dp, 14.dp)) { if (v.isEmpty()) Txt(ejemplo, color = c.mut); campo() } })
    }
}

@Composable
private fun Entrada() {
    var dir by remember { mutableStateOf(Nucleo.servidor) }
    var usu by remember { mutableStateOf(Nucleo.usuario) }
    var cla by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(Nucleo.problema) }
    var yendo by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(20.dp)) {
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black), Alignment.Center) { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.hermes), null, Modifier.requiredSize(92.dp)) }
        Txt(tx(R.string.conectate), tam = 27.0, peso = 600, alto = 1.2)
        Campo(dir, { dir = it }, tx(R.string.direccion), tipo = KeyboardType.Uri, ejemplo = tx(R.string.direccion_ej))
        Campo(usu, { usu = it }, tx(R.string.usuario), tipo = KeyboardType.Ascii)
        Campo(cla, { cla = it }, tx(R.string.contrasena), clave = true, tipo = KeyboardType.Password)
        error?.let { Txt(it, color = col.warn) }
        BotonGrande(if (yendo) tx(R.string.entrando) else tx(R.string.entrar), Modifier.fillMaxWidth(), activo = !yendo && dir.isNotBlank() && usu.isNotBlank() && cla.isNotEmpty()) {
            yendo = true; error = null
            Nucleo.entrar(dir, usu, cla) { error = it; yendo = false; if (it == null) cla = "" }
        }
        Txt(tx(R.string.clave_no_queda), tam = 14.5, color = col.mut)
    }
}

// ---- Panel de chats

@Composable
private fun ConPanel() {
    val panel = rememberDrawerState(DrawerValue.Closed)
    val alcance = rememberCoroutineScope()
    val foco = LocalFocusManager.current
    BackHandler(panel.isOpen) { alcance.launch { panel.close() } }
    LaunchedEffect(Nucleo.actual, Nucleo.pedirTeclado) { panel.close() }
    ModalNavigationDrawer(drawerContent = {
        ModalDrawerSheet(Modifier.width(334.dp), drawerShape = RoundedCornerShape(0.dp, 26.dp, 26.dp, 0.dp), drawerContainerColor = col.bg, drawerTonalElevation = 0.dp) { Panel(panel.isOpen) { alcance.launch { panel.close() } } }
    }, drawerState = panel, scrimColor = Color(0x990C060A)) { Chat { foco.clearFocus(); alcance.launch { panel.open() } } }
}

private fun grupo(ms: Long, hoy: LocalDate): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return when {
        d >= hoy -> tx(R.string.hoy); d == hoy.minusDays(1) -> tx(R.string.ayer); d > hoy.minusDays(7) -> tx(R.string.esta_semana); d.month == hoy.month && d.year == hoy.year -> tx(R.string.este_mes)
        else -> d.month.getDisplayName(Estilo.FULL, ES).replaceFirstChar { it.uppercase() } + if (d.year != hoy.year) " ${d.year}" else ""
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Panel(abierto: Boolean, cerrar: () -> Unit) {
    val c = col
    var q by remember { mutableStateOf("") }
    var hallados by remember { mutableStateOf<List<Resumen>?>(null) }
    var menu by remember { mutableStateOf<String?>(null) }
    // El panel le da el foco a lo primero que encuentra: hasta que se toca, el buscador no lo acepta, así no salta el teclado.
    var buscando by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    LaunchedEffect(buscando) { if (buscando) foco.requestFocus() }
    LaunchedEffect(abierto) { if (!abierto) { buscando = false; q = "" } }
    LaunchedEffect(q) { if (q.isBlank()) hallados = null else { delay(250); hallados = Nucleo.buscar(q.trim()) } }
    Column(Modifier.fillMaxHeight().padding(10.dp, 6.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            BasicTextField(q, { q = it }, Modifier.weight(1f).focusRequester(foco).focusProperties { canFocus = buscando }.semantics { contentDescription = tx(R.string.buscar) }, singleLine = true, textStyle = LocalTextStyle.current.copy(fontSize = 16.sp), cursorBrush = SolidColor(c.acc), decorationBox = { f ->
                Row(Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(c.soft).then(if (buscando) Modifier else Modifier.clickable { buscando = true }).padding(horizontal = 14.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    Icono(Ic.lupa, 20.dp, c.mut); Box(Modifier.weight(1f)) { if (q.isEmpty()) Txt(tx(R.string.buscar), tam = 16.0, color = c.mut, lineas = 1); f() }
                }
            })
            BotonIcono(Ic.mas, tx(R.string.nuevo), fondo = c.acc, color = c.onacc) { cerrar(); Nucleo.nuevo() }
        }
        val hoy = LocalDate.now()
        val lista = hallados ?: Nucleo.lista
        LazyColumn(Modifier.weight(1f).padding(top = 6.dp)) {
            if (lista.isEmpty()) item { Txt(if (q.isBlank()) tx(R.string.sin_chats) else tx(R.string.nada), Modifier.padding(14.dp), color = c.mut) }
            lista.groupBy { grupo(it.ultima, hoy) }.forEach { (g, rs) ->
                item(key = "g$g") { Txt(g, Modifier.padding(start = 14.dp, top = 12.dp, bottom = 2.dp), tam = 14.0, peso = 500, color = c.mut) }
                items(rs, key = { it.sid }) { r ->
                    val ch = Nucleo.charlas[r.sid]
                    val espera = ch?.tarjetas?.lastOrNull(); val aca = r.sid == Nucleo.actual
                    Box {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (aca) c.user else Color.Transparent)
                            .combinedClickable(onLongClickLabel = tx(R.string.archivar), onLongClick = { menu = r.sid }) { cerrar(); Nucleo.abrir(r.sid) }.heightIn(min = 48.dp).padding(14.dp, 8.dp), Arrangement.Center) {
                            Txt(r.titulo, peso = if (aca || espera != null || ch?.corriendo == true) 600 else 400, lineas = 1)
                            if (espera != null) Txt(if (espera.esPregunta) tx(R.string.te_pregunto) else tx(R.string.espera_aprobacion), tam = 14.0, peso = 500, color = c.warn)
                            else if (ch?.corriendo == true) Txt(tx(R.string.trabajando), tam = 14.0, peso = 500, color = c.acc)
                        }
                        DropdownMenu(menu == r.sid, { menu = null }) { DropdownMenuItem({ Txt(tx(R.string.archivar)) }, { menu = null; Nucleo.archivar(r.sid) }) }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        listOf(Triple(Ic.grilla, tx(R.string.mis_botones), Pantalla.BOTONES), Triple(Ic.ajustes, tx(R.string.ajustes), Pantalla.AJUSTES)).forEach { (i, t, p) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { cerrar(); Nucleo.pantalla = p }.height(50.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icono(i, 21.dp, c.mut); Txt(t) }
        }
    }
}

// ---- Botones propios

@Composable
private fun Cabecera(t: String, volver: () -> Unit) {
    BackHandler(onBack = volver)
    Row(Modifier.statusBarsPadding().padding(8.dp, 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { BotonIcono(Ic.volver, tx(R.string.volver), toque = volver); Txt(t, tam = 21.0, peso = 600) }
}

@Composable
private fun MisBotones() {
    val c = col
    var arrastra by remember { mutableStateOf<Int?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }
    var orden by remember(Nucleo.botones) { mutableStateOf(Nucleo.botones) }
    val altos = remember { mutableStateMapOf<Int, Int>() }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Cabecera(tx(R.string.mis_botones)) { Nucleo.pantalla = Pantalla.CHAT }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 12.dp)) {
            orden.forEachIndexed { i, b ->
                Row(Modifier.zIndex(if (arrastra == i) 1f else 0f).graphicsLayer { translationY = if (arrastra == i) dy else 0f }.background(c.bg).onSizeChanged { altos[i] = it.height }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { Nucleo.editando = i; Nucleo.pantalla = Pantalla.EDITOR }.padding(vertical = 14.dp), Arrangement.spacedBy(3.dp)) {
                        Txt(b.nombre, tam = 17.0, peso = 600); Txt(b.pedido, tam = 14.5, color = c.mut, lineas = 3)
                        Txt(if (b.directo) tx(R.string.sale_al_tocar) else tx(R.string.espera_completes), tam = 14.0, peso = 500, color = c.acc)
                    }
                    Box(Modifier.size(48.dp).semantics {
                        contentDescription = tx(R.string.mover, b.nombre)
                        customActions = listOf(CustomAccessibilityAction(tx(R.string.subir)) { if (i > 0) Nucleo.guardarBotones(orden.mover(i, i - 1)); i > 0 }, CustomAccessibilityAction(tx(R.string.bajar)) { if (i < orden.lastIndex) Nucleo.guardarBotones(orden.mover(i, i + 1)); i < orden.lastIndex })
                    }.pointerInput(Nucleo.botones) {
                        // La posición manda: mientras se arrastra, cada fila conserva este gesto aunque cambie el botón que muestra.
                        detectDragGestures(onDragStart = { arrastra = i; dy = 0f }, onDragEnd = { arrastra = null; dy = 0f; if (orden != Nucleo.botones) Nucleo.guardarBotones(orden) }, onDragCancel = { arrastra = null; dy = 0f; orden = Nucleo.botones }) { ch, d ->
                            ch.consume(); dy += d.y
                            val a = arrastra ?: return@detectDragGestures
                            val baja = altos[a + 1]; val sube = altos[a - 1]
                            if (dy > 0 && a < orden.lastIndex && baja != null && dy > baja / 2) { orden = orden.mover(a, a + 1); dy -= baja; arrastra = a + 1 }
                            else if (dy < 0 && a > 0 && sube != null && -dy > sube / 2) { orden = orden.mover(a, a - 1); dy += sube; arrastra = a - 1 }
                        }
                    }, Alignment.Center) { Icono(Ic.mover, color = c.mut) }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            }
        }
        Column(Modifier.padding(20.dp, 12.dp), Arrangement.spacedBy(14.dp)) {
            BotonGrande(tx(R.string.nuevo_boton), Modifier.fillMaxWidth(), icono = Ic.mas) { Nucleo.editando = null; Nucleo.pantalla = Pantalla.EDITOR }
        }
    }
}

private fun <T> List<T>.mover(a: Int, b: Int) = toMutableList().also { it.add(b, it.removeAt(a)) }.toList()

@Composable
private fun Editor() {
    val c = col
    val i = Nucleo.editando
    val b = i?.let { Nucleo.botones.getOrNull(it) }
    var nombre by remember { mutableStateOf(b?.nombre.orEmpty()) }
    var pedido by remember { mutableStateOf(b?.pedido.orEmpty()) }
    var directo by remember { mutableStateOf(b?.directo ?: false) }
    val volver = { Nucleo.pantalla = Pantalla.BOTONES }
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
        Cabecera(if (b == null) tx(R.string.nuevo_boton) else tx(R.string.editar_boton), volver)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp, 14.dp), Arrangement.spacedBy(22.dp)) {
            Campo(nombre, { nombre = it.take(30) }, tx(R.string.nombre), ejemplo = tx(R.string.nombre_ej))
            Campo(pedido, { pedido = it }, tx(R.string.pedido), renglones = 5, ejemplo = tx(R.string.pedido_ej))
            Row(Modifier.clip(RoundedCornerShape(12.dp)).toggleable2(directo) { directo = it }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(tx(R.string.enviar_al_tocar), peso = 600)
                    Txt(if (directo) tx(R.string.directo_si) else tx(R.string.directo_no), tam = 14.5, color = c.mut)
                }
                Switch(directo, null)
            }
            if (nombre.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Txt(tx(R.string.asi_queda), tam = 15.0, color = c.mut); Ficha(nombre.trim()) {} }
            if (b != null) Txt(tx(R.string.borrar_boton), Modifier.clip(RoundedCornerShape(12.dp)).clickable { Nucleo.guardarBotones(Nucleo.botones.filterIndexed { k, _ -> k != i }); volver() }.padding(vertical = 12.dp), color = c.warn, peso = 500)
        }
        BotonGrande(tx(R.string.guardar), Modifier.fillMaxWidth().padding(20.dp, 12.dp), activo = nombre.isNotBlank() && pedido.isNotBlank()) {
            val n = Boton(nombre.trim(), pedido.trim(), directo)
            Nucleo.guardarBotones(if (b == null) Nucleo.botones + n else Nucleo.botones.mapIndexed { k, v -> if (k == i) n else v }); volver()
        }
    }
}

private fun Modifier.toggleable2(v: Boolean, f: (Boolean) -> Unit) = toggleable(v, role = Role.Switch, onValueChange = f)

@Composable
private fun Ajustes() {
    val c = col; val ctx = LocalContext.current
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) Nucleo.ponerSegundoPlano(true) else Nucleo.aviso = tx(R.string.sin_permiso_avisos) }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Cabecera(tx(R.string.ajustes)) { Nucleo.pantalla = Pantalla.CHAT }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 10.dp), Arrangement.spacedBy(24.dp)) {
            @Composable fun llave(t: String, d: String, v: Boolean, f: (Boolean) -> Unit) = Row(Modifier.toggleable2(v, f), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Txt(t, peso = 600); Txt(d, tam = 14.5, color = c.mut) }; Switch(v, null)
            }
            llave(tx(R.string.oscuro), tx(R.string.oscuro_d), Nucleo.oscuro, Nucleo::ponerOscuro)
            llave(tx(R.string.segundo_plano), tx(R.string.segundo_plano_d), Nucleo.segundoPlano) {
                if (it && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permiso.launch(Manifest.permission.POST_NOTIFICATIONS) else Nucleo.ponerSegundoPlano(it)
            }
            Column { Txt(tx(R.string.conectado_a), peso = 600); Txt(tx(R.string.cuenta, Nucleo.servidor, Nucleo.usuario), tam = 14.5, color = c.mut) }
            BotonGrande(tx(R.string.salir), Modifier.fillMaxWidth(), principal = false) { Nucleo.salir() }
        }
    }
}
