package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
private fun nombreCharla(c: Charla?): String = c?.titulo ?: stringResource(Res.string.charla_nueva)

/** Corre algo que habla con Olimpo y guarda el error para mostrarlo. */
@Composable
private fun conError(): Pair<String?, (suspend () -> Unit) -> Unit> {
    val alcance = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    return error to { accion ->
        error = null
        alcance.launch {
            try {
                accion()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = Nucleo.mensajeError(e)
            }
        }
    }
}

/** Arriba del chat: en qué charla estás, ver las demás y empezar otra. */
@Composable
fun BarraCharla(alVerCharlas: () -> Unit) {
    val (error, hacer) = conError()
    val actual = Nucleo.datos.charlas.firstOrNull { it.id == Nucleo.charla }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = alVerCharlas).padding(horizontal = 6.dp, vertical = 11.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Icono(Ic.lista, 20.dp, col.mut)
                Txt(nombreCharla(actual), Modifier.weight(1f, fill = false), tam = 15.5, peso = 600, lineas = 1)
                if (actual?.teseo != null) Txt(
                    nombreAgente(true), Modifier.clip(RoundedCornerShape(8.dp)).background(col.teseo.copy(alpha = .13f)).padding(horizontal = 9.dp, vertical = 2.dp),
                    tam = 13.0, peso = 600, color = col.teseo, lineas = 1,
                )
                if (Nucleo.sinLeer.isNotEmpty()) Punto()
            }
            BotonIcono(Ic.mas, stringResource(Res.string.charla_empezar)) { hacer { Nucleo.nuevaCharla() } }
        }
        error?.let { Txt(it, Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.danger) }
    }
}

@Composable
private fun Punto() = Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(col.acc))

/** [alVolver] es nulo cuando la lista está fija al costado. */
@Composable
fun ListaCharlas(alVolver: (() -> Unit)?) {
    var archivadas by remember { mutableStateOf(false) }
    var editando by remember { mutableStateOf<Charla?>(null) }
    var filtro by rememberSaveable { mutableStateOf<String?>(null) }
    val (error, hacer) = conError()
    val todas = Nucleo.datos.charlas
    val hayTeseo = Nucleo.datos.teseo.prendido || todas.any { it.teseo != null }
    val elegido = filtro.takeIf { hayTeseo }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (alVolver == null) 18.dp else 6.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            alVolver?.let { BotonIcono(Ic.volver, stringResource(Res.string.cancelar), toque = it) }
            Txt(stringResource(Res.string.charlas), Modifier.weight(1f), tam = 20.0, peso = 700, lineas = 1)
            BotonIcono(Ic.mas, stringResource(Res.string.charla_empezar)) { hacer { Nucleo.nuevaCharla(); alVolver?.invoke() } }
        }
        error?.let { Txt(it, Modifier.padding(horizontal = 18.dp), tam = 14.0, color = col.danger) }
        if (hayTeseo) Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp)) {
            FiltroAgente(stringResource(Res.string.charlas_todas), null, elegido == null) { filtro = null }
            FiltroAgente(nombreAgente(false), col.acc, elegido == "atenea") { filtro = "atenea" }
            FiltroAgente(nombreAgente(true), col.teseo, elegido == "teseo") { filtro = "teseo" }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
            items(todas.filter { it.archivada == archivadas && (elegido == null || (it.teseo != null) == (elegido == "teseo")) }, key = { it.id }) { c ->
                FilaCharla(c, hayTeseo, { Nucleo.elegirCharla(c.id); alVolver?.invoke() }) { editando = c }
            }
            if (archivadas || todas.any { it.archivada }) item {
                TextButton(onClick = { archivadas = !archivadas }) {
                    Txt(stringResource(if (archivadas) Res.string.charlas_ver_activas else Res.string.charlas_ver_archivadas), tam = 14.5, color = col.mut)
                }
            }
        }
    }
    editando?.let { c -> DialogoCharla(c, { editando = null }) { titulo, archivar -> editando = null; hacer { Nucleo.cambiarCharla(c.id, titulo, archivar) } } }
}

@Composable
private fun FiltroAgente(texto: String, color: Color?, elegido: Boolean, toque: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(12.dp)).background(if (elegido) col.soft else col.bg).border(1.dp, if (elegido) col.ink else col.line, RoundedCornerShape(12.dp))
        .selectable(elegido, role = Role.Tab, onClick = toque).padding(horizontal = 12.dp, vertical = 9.dp),
    Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
) {
    if (color != null) Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
    Txt(texto, tam = 14.0, peso = 600, lineas = 1)
}

/** [conAgente]: dice de quién es. Con un solo agente no hace falta. */
@Composable
private fun FilaCharla(c: Charla, conAgente: Boolean, toque: () -> Unit, alEditar: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (c.id == Nucleo.charla) col.soft else col.bg)
        .clickable(onClick = toque).padding(start = 12.dp),
    Arrangement.spacedBy(if (conAgente) 12.dp else 8.dp), Alignment.CenterVertically,
) {
    if (conAgente) InsigniaAgente(c.teseo != null)
    Column(Modifier.weight(1f).padding(vertical = 9.dp), Arrangement.spacedBy(2.dp)) {
        Txt(nombreCharla(c), tam = 15.5, peso = if (c.id == Nucleo.charla) 600 else 400, lineas = 1)
        val cuando = c.teseo?.let { estadoTarea(it) } ?: textoFecha(c.actualizada)
        if (!conAgente) Txt(cuando, tam = 12.5, color = col.mut, lineas = 1)
        else Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Txt(nombreAgente(c.teseo != null), tam = 12.5, peso = 600, color = if (c.teseo != null) col.teseo else col.acc, lineas = 1)
            if (c.teseo != null) Txt(c.teseo.plantilla, Modifier.weight(1f, fill = false), tam = 12.5, color = col.mut, lineas = 1)
            Txt("· $cuando", tam = 12.5, color = col.mut, lineas = 1)
        }
    }
    if (c.id in Nucleo.sinLeer) Punto()
    BotonIcono(Ic.puntos, stringResource(Res.string.charla_cambiar), color = col.mut, toque = alEditar)
}

@Composable
private fun DialogoCharla(c: Charla, alCerrar: () -> Unit, alCambiar: (String?, Boolean?) -> Unit) {
    var titulo by remember { mutableStateOf(c.titulo.orEmpty()) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Txt(stringResource(Res.string.charla_cambiar), tam = 19.0, peso = 700) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Campo(titulo, { titulo = it.take(200) }, stringResource(Res.string.charla_nombre))
                BotonGrande(
                    stringResource(if (c.archivada) Res.string.charla_desarchivar else Res.string.charla_archivar),
                    Modifier.fillMaxWidth(), principal = false,
                ) { alCambiar(null, !c.archivada) }
            }
        },
        confirmButton = {
            TextButton(onClick = { alCambiar(titulo.trim(), null) }, enabled = titulo.isNotBlank()) {
                Txt(stringResource(Res.string.guardar), color = col.acc, peso = 600)
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Txt(stringResource(Res.string.cancelar)) } },
        containerColor = col.sheet,
    )
}
