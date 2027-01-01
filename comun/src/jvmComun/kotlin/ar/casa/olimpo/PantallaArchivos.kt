package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource

/** Una forma de elegir archivos: la cámara, las fotos, los documentos. */
class OrigenArchivos(val nombre: StringResource, val elegir: () -> Unit)

/** El clip. Si hay más de una forma de elegir, pregunta cuál. */
@Composable
fun BotonAdjuntar(activo: Boolean) {
    val origenes = origenesDeArchivos(Nucleo::adjuntar)
    var abierto by remember { mutableStateOf(false) }
    Box {
        BotonIcono(
            Ic.clip, stringResource(Res.string.archivo_adjuntar), Modifier.clip(RoundedCornerShape(50)).background(col.soft),
            color = if (activo) col.ink else col.mut, tam = 48.dp,
        ) { if (activo) origenes.singleOrNull()?.elegir?.invoke() ?: run { abierto = true } }
        DropdownMenu(abierto, { abierto = false }, containerColor = col.sheet) {
            origenes.forEach { o -> DropdownMenuItem({ Txt(stringResource(o.nombre)) }, { abierto = false; o.elegir() }) }
        }
    }
}

/** Lo que va a ir en el próximo mensaje, cada uno con su carga. */
@Composable
fun FilaAdjuntos(adjuntos: List<Adjunto>, bloqueado: Boolean) = LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    items(adjuntos, key = { System.identityHashCode(it) }) { a ->
        val fallo = a.fase == FaseAdjunto.FALLO
        Row(
            Modifier.widthIn(max = 270.dp).clip(RoundedCornerShape(16.dp)).background(col.soft)
                .border(1.dp, if (fallo) col.danger else col.line, RoundedCornerShape(16.dp))
                .clickable(enabled = a.puedeReintentar) { a.reintentar() }.padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val archivo = a.archivo
            Box(Modifier.size(36.dp), Alignment.Center) {
                when (a.fase) {
                    FaseAdjunto.SUBIENDO -> Girando(a.avance, stringResource(Res.string.archivo_subiendo))
                    FaseAdjunto.FALLO -> Icono(if (a.puedeReintentar) Ic.refrescar else Ic.alerta, 22.dp, col.danger)
                    FaseAdjunto.LISTO -> if (archivo != null) Miniatura(archivo, 36.dp)
                }
            }
            Column(Modifier.weight(1f, fill = false).padding(start = 10.dp, top = 8.dp, bottom = 8.dp)) {
                Txt(a.local.nombre, tam = 14.0, peso = 600, lineas = 1)
                val tamano = a.local.tamano ?: archivo?.tamano
                val detalle = when {
                    a.puedeReintentar && a.error !is NoSeLee -> stringResource(Res.string.archivo_reintentar)
                    fallo -> Nucleo.mensajeError(a.error)
                    else -> tamano?.let(::textoTamano).orEmpty()
                }
                if (detalle.isNotEmpty()) Txt(detalle, tam = 12.5, color = if (fallo) col.danger else col.mut, lineas = 2)
            }
            if (bloqueado) Spacer(Modifier.width(14.dp))
            else BotonIcono(Ic.x, stringResource(Res.string.archivo_sacar, a.local.nombre), color = col.mut, tam = 40.dp, dibujo = 17.dp) { Nucleo.sacarAdjunto(a) }
        }
    }
}

/** Con [avance] entre 0 y 1 muestra cuánto va; si no se sabe, o ya subió y falta que Olimpo conteste, sólo gira. */
@Composable
fun Girando(avance: Float, etiqueta: String, color: Color = col.acc, tam: Dp = 24.dp) {
    val m = Modifier.size(tam).semantics { contentDescription = etiqueta }
    if (avance > 0f && avance < 1f) CircularProgressIndicator({ avance }, m, color, 2.5.dp, trackColor = col.line)
    else CircularProgressIndicator(m, color, 2.5.dp)
}

@Composable
private fun vistaDe(a: Archivo): ImageBitmap? = produceState<ImageBitmap?>(null, a.id) {
    val datos = if (a.vista) Nucleo.vista(a.id) else null
    if (datos != null) value = withContext(Dispatchers.Default) { runCatching { datos.decodeToImageBitmap() }.getOrNull() }
}.value

@Composable
private fun Miniatura(a: Archivo, tam: Dp) {
    val imagen = vistaDe(a)
    val forma = Modifier.size(tam).clip(RoundedCornerShape(8.dp))
    if (imagen != null) Image(imagen, null, forma, contentScale = ContentScale.Crop)
    else Box(forma.background(col.line), Alignment.Center) { Icono(Ic.nota, tam * 0.55f, col.mut) }
}

/** Lo que se está haciendo con un archivo, y cómo terminó. */
class TareaArchivo(private val alcance: CoroutineScope) {
    var trabajando by mutableStateOf(false)
        private set
    var mensaje by mutableStateOf<String?>(null)
        private set
    var fallo by mutableStateOf(false)
        private set

    fun hacer(accion: suspend () -> String?) {
        if (trabajando) return
        trabajando = true
        mensaje = null
        fallo = false
        alcance.launch {
            try {
                mensaje = accion()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                mensaje = Nucleo.mensajeError(e)
                fallo = true
            } finally {
                trabajando = false
            }
        }
    }

    fun guardar(a: Archivo) = hacer { tx(Res.string.archivo_guardado, Nucleo.guardarArchivo(a)) }

    /** Lo que no se puede abrir con tranquilidad se guarda. */
    fun abrir(a: Archivo) = if (seAbre(a.nombre)) hacer { Nucleo.abrirArchivo(a); null } else guardar(a)
}

/** Un archivo en el chat o en la lista. Tocarlo lo abre. */
@Composable
fun FilaArchivo(a: Archivo, m: Modifier = Modifier, grande: Boolean = false, detalle: String? = null, conBotones: Boolean = true, abajo: @Composable (ColumnScope.() -> Unit)? = null) {
    val alcance = rememberCoroutineScope()
    val tarea = remember(a.id) { TareaArchivo(alcance) }
    Column(
        m.clip(RoundedCornerShape(18.dp)).background(col.sheet).border(1.dp, col.line, RoundedCornerShape(18.dp)).clickable { tarea.abrir(a) },
    ) {
        val imagen = if (grande) vistaDe(a) else null
        if (imagen != null) Image(imagen, a.nombre, Modifier.fillMaxWidth().heightIn(max = 260.dp), contentScale = ContentScale.Crop)
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tarea.trabajando) Box(Modifier.size(36.dp), Alignment.Center) { Girando(-1f, stringResource(Res.string.archivo_bajando)) }
            else if (imagen == null) Miniatura(a, 36.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 5.dp)) {
                Txt(a.nombre, tam = 14.5, peso = 600, lineas = 1)
                Txt(listOfNotNull(textoTamano(a.tamano), detalle).joinToString(" · "), tam = 12.5, color = col.mut, lineas = 2)
            }
            if (conBotones) {
                BotonIcono(Ic.bajar, stringResource(Res.string.archivo_guardar), color = col.mut, tam = 42.dp, dibujo = 20.dp) { tarea.guardar(a) }
                if (Nucleo.puedeCompartir) BotonIcono(Ic.compartir, stringResource(Res.string.archivo_compartir), color = col.mut, tam = 42.dp, dibujo = 20.dp) {
                    tarea.hacer { Nucleo.compartirArchivo(a); null }
                }
            }
        }
        tarea.mensaje?.let { Txt(it, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp), tam = 13.0, color = if (tarea.fallo) col.danger else col.ok) }
        abajo?.invoke(this)
    }
}

/** Todos los guardados, de todas las charlas. */
@Composable
fun PantallaArchivos(alVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    val tarea = remember { TareaArchivo(alcance) }
    var archivos by remember { mutableStateOf<List<Archivo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var borrar by remember { mutableStateOf<Archivo?>(null) }
    val estado = Nucleo.datos.archivos
    LaunchedEffect(Nucleo.ultimaActualizacion) {
        try {
            archivos = Nucleo.listarArchivos()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Nucleo.mensajeError(e)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(Ic.volver, stringResource(Res.string.cancelar), toque = alVolver)
            Txt(stringResource(Res.string.archivos), tam = 20.0, peso = 700, lineas = 1)
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Txt(stringResource(Res.string.archivos_ayuda, textoTamano(estado?.ocupado ?: 0)), tam = 14.0, color = col.mut) }
            if (estado?.pocoLugar == true) item { Txt(stringResource(Res.string.archivos_poco_lugar), tam = 14.5, color = col.acc) }
            (error ?: tarea.mensaje)?.let { item { Txt(it, tam = 14.5, color = col.danger) } }
            if (archivos?.isEmpty() == true) item { Txt(stringResource(Res.string.archivos_vacio), tam = 15.5) }
            items(archivos.orEmpty(), key = { it.id }) { a ->
                val origen = when (a.origen) {
                    "asistente" -> stringResource(Res.string.archivo_del_asistente)
                    "mail" -> stringResource(Res.string.archivo_de_mail)
                    "whatsapp" -> stringResource(Res.string.whatsapp)
                    "teseo" -> stringResource(Res.string.teseo)
                    else -> null
                }
                FilaArchivo(a, detalle = listOfNotNull(origen, a.charla, textoFecha(a.creado)).joinToString(" · ")) {
                    Txt(
                        stringResource(Res.string.archivo_borrar),
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = !tarea.trabajando) { borrar = a }.padding(horizontal = 14.dp, vertical = 9.dp),
                        tam = 14.0, peso = 600, color = col.danger,
                    )
                }
            }
        }
    }
    borrar?.let { a ->
        DialogoBorrar(
            { borrar = null }, stringResource(Res.string.archivo_borrar_titulo, a.nombre), stringResource(Res.string.archivo_borrar_aviso), stringResource(Res.string.archivo_borrar),
        ) {
            borrar = null
            tarea.hacer { Nucleo.borrarArchivo(a.id); archivos = archivos?.minus(a); null }
        }
    }
}
