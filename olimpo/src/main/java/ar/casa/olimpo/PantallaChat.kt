package ar.casa.olimpo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun PantallaChat(borrador: String, alEscribir: (String) -> Unit, alAbrirTarjeta: (String) -> Unit) {
    val chat = Nucleo.chat
    val alcance = rememberCoroutineScope()
    var enviando by remember { mutableStateOf(false) }
    var cortando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val items = remember(chat) { chat?.let(::itemsChat).orEmpty().asReversed() }
    val lista = rememberLazyListState()
    LaunchedEffect(items.firstOrNull()?.clave) { if (lista.firstVisibleItemIndex <= 2) lista.scrollToItem(0) }
    LaunchedEffect(chat?.respondiendo) { if (chat?.respondiendo != true) cortando = false }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (items.isEmpty()) {
                Txt(
                    stringResource(if (Nucleo.sinAsistente) R.string.chat_sin_asistente else if (chat == null) R.string.chat_cargando else R.string.chat_vacio),
                    Modifier.align(Alignment.Center).padding(24.dp), color = col.mut, tam = 15.5,
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(), state = lista, reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { items(items, key = { it.clave }) { FilaChat(it) } }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val esperando = Nucleo.datos.pendientes.filter { it.txt("entorno_id") == chat?.entornoId }
            esperando.firstOrNull()?.txt("id")?.let { id ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(col.sheet).border(1.dp, col.acc, RoundedCornerShape(14.dp))
                        .clickable { alAbrirTarjeta(id) }.padding(horizontal = 14.dp, vertical = 12.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                ) {
                    Icono(Ic.escudo, 20.dp, col.acc)
                    Txt(pluralStringResource(R.plurals.chat_tarjetas, esperando.size, esperando.size), Modifier.weight(1f), tam = 15.0, peso = 600)
                    Icono(Ic.chevron, 18.dp, col.mut)
                }
            }
            if (chat?.respondiendo == true) {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(col.acc))
                    Txt(stringResource(if (cortando) R.string.chat_cortando else R.string.chat_pensando), Modifier.weight(1f).padding(start = 10.dp), tam = 14.5, color = col.mut)
                    if (!cortando) Txt(
                        stringResource(R.string.chat_cortar),
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                            cortando = true
                            error = null
                            alcance.launch {
                                runCatching { Nucleo.abortar() }.onFailure { cortando = false; error = Nucleo.mensajeError(it) }
                            }
                        }.padding(horizontal = 14.dp, vertical = 10.dp),
                        tam = 15.0, peso = 600, color = col.acc,
                    )
                }
            }
            if (chat?.estadoCabeza == "error") {
                Txt(stringResource(R.string.chat_error, chat.detalleCabeza ?: "—"), Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.danger, lineas = 4)
            }
            error?.let { Txt(it, Modifier.padding(horizontal = 6.dp), tam = 14.0, color = col.danger) }
            val puede = chat != null && !enviando && borrador.isNotBlank()
            val etiqueta = stringResource(R.string.chat_escribir)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(
                    value = borrador,
                    onValueChange = alEscribir,
                    modifier = Modifier.weight(1f).semantics { contentDescription = etiqueta },
                    maxLines = 6,
                    textStyle = TextStyle(color = col.ink, fontSize = 16.5.sp, lineHeight = 23.sp, fontFamily = Figtree),
                    cursorBrush = SolidColor(col.acc),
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
                BotonIcono(
                    Ic.enviar, stringResource(R.string.chat_enviar),
                    Modifier.clip(RoundedCornerShape(50)).background(if (puede) col.acc else col.soft),
                    color = if (puede) col.onacc else col.mut, tam = 48.dp,
                ) {
                    if (puede) {
                        enviando = true
                        error = null
                        alcance.launch {
                            // Si falla, el texto queda en el campo para volver a mandarlo.
                            runCatching { Nucleo.escribir(borrador.trim()) }
                                .onSuccess { alEscribir("") }
                                .onFailure { error = Nucleo.mensajeError(it) }
                            enviando = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilaChat(item: ItemChat) {
    when (item) {
        is ItemChat.Mio -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            SelectionContainer {
                Txt(
                    item.texto,
                    Modifier.padding(start = 48.dp).clip(RoundedCornerShape(20.dp)).background(col.line).padding(horizontal = 16.dp, vertical = 11.dp),
                    tam = 16.5,
                )
            }
            if (item.enCamino) Txt(stringResource(R.string.chat_en_camino), Modifier.padding(top = 3.dp, end = 6.dp), tam = 12.5, color = col.mut)
        }
        is ItemChat.Suyo -> SelectionContainer { MarkdownVista(item.texto) }
        is ItemChat.Pasos -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { item.pasos.forEach { FilaPaso(it) } }
        is ItemChat.Aviso -> Nota(stringResource(R.string.chat_aviso))
        is ItemChat.Corte -> Nota(stringResource(R.string.chat_cortada))
        is ItemChat.Resumen -> Nota(stringResource(R.string.chat_resumida))
    }
}

@Composable
private fun Nota(texto: String) = Box(Modifier.fillMaxWidth(), Alignment.Center) { Txt(texto, tam = 13.0, color = col.mut) }

@Composable
private fun FilaPaso(paso: PasoChat) {
    val (icono, color) = when (paso.estado) {
        EstadoPaso.EN_CURSO -> Ic.reloj to col.acc
        EstadoPaso.LISTO -> Ic.check to col.mut
        EstadoPaso.ESPERA -> Ic.candado to col.acc
        EstadoPaso.FALLO -> Ic.x to col.mut
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icono(icono, 16.dp, color)
        val nombre = when (paso.nombre) {
            "leer_url" -> stringResource(R.string.paso_leer_url)
            "ejecutar" -> stringResource(R.string.paso_ejecutar)
            "permisos_pedir" -> stringResource(R.string.paso_permisos_pedir)
            "permisos_ver" -> stringResource(R.string.paso_permisos_ver)
            else -> paso.nombre // una herramienta nueva se muestra con su nombre
        }
        Txt(listOfNotNull(nombre, paso.detalle?.replace('\n', ' ')).joinToString(" · "), tam = 14.0, color = col.mut, lineas = 1)
    }
}
