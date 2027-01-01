package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** Cuándo se pone a trabajar sola Atenea. Tocar uno muestra su nota, qué hizo, y deja pausarlo o borrarlo. */
@Composable
fun PantallaDespertadores(alVolver: () -> Unit, alVerCharla: (String) -> Unit) {
    val alcance = rememberCoroutineScope()
    var todos by remember { mutableStateOf<List<Despertador>?>(null) }
    var elegido by remember { mutableStateOf<String?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun traer() {
        todos = Nucleo.despertadores()
    }
    fun hacer(accion: suspend () -> Unit) {
        if (trabajando) return
        trabajando = true
        error = null
        alcance.launch {
            try {
                accion()
                traer()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = Nucleo.mensajeError(e)
            } finally {
                trabajando = false
            }
        }
    }
    // Si suena uno o Atenea cambia algo, llega como evento y mueve esta marca.
    LaunchedEffect(Nucleo.ultimaActualizacion) {
        try {
            traer()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Nucleo.mensajeError(e)
        }
    }
    val (terminados, vivos) = todos.orEmpty().partition { it.estado == "termino" }
    Column(Modifier.fillMaxSize()) {
        Encabezado(stringResource(Res.string.despertadores), alVolver)
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Txt(stringResource(Res.string.despertadores_ayuda), tam = 14.0, color = col.mut) }
            error?.let { item { Txt(it, tam = 14.5, color = col.danger) } }
            if (todos?.isEmpty() == true) item { Txt(stringResource(Res.string.despertadores_vacio), tam = 15.5) }
            val fila: @Composable (Despertador) -> Unit = { d ->
                FilaDespertador(
                    d, elegido == d.id, !trabajando, { elegido = if (elegido == d.id) null else d.id }, alVerCharla,
                    alPausar = { hacer { Nucleo.pausarDespertador(d.id, it) } }, alBorrar = { hacer { Nucleo.borrarDespertador(d.id) } },
                )
            }
            items(vivos, key = { it.id }) { fila(it) }
            if (terminados.isNotEmpty()) {
                item { Txt(stringResource(Res.string.despertadores_terminados), Modifier.padding(top = 10.dp), tam = 14.0, peso = 600, color = col.mut) }
                items(terminados, key = { it.id }) { fila(it) }
            }
        }
    }
}

@Composable
private fun FilaDespertador(
    d: Despertador, abierto: Boolean, activo: Boolean, alTocar: () -> Unit, alVerCharla: (String) -> Unit, alPausar: (Boolean) -> Unit, alBorrar: () -> Unit,
) = Box(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = alTocar)) {
    Caja(borde = if (abierto) col.acc else col.line) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Txt(d.nombre, Modifier.weight(1f), tam = 16.0, peso = 600, color = if (d.estado == "activo") col.ink else col.mut)
            if (d.estado == "pausado") Chip(stringResource(Res.string.despertador_pausado), color = col.mut)
        }
        Txt(cuandoSuena(d), tam = 14.0, color = col.mut)
        if (d.proxima != null && !d.unaVez) Txt(stringResource(Res.string.despertador_proxima, textoFecha(d.proxima)), tam = 14.0, color = col.mut)
        d.problema?.let { Txt(it.replaceFirstChar(Char::uppercase), tam = 14.0, color = col.danger) }
        val ultimas = if (abierto) d.ultimas else d.ultimas.take(1)
        if (abierto) {
            Txt(stringResource(Res.string.despertador_nota), Modifier.padding(top = 6.dp), tam = 13.0, peso = 600, color = col.mut)
            Txt(d.nota, tam = 15.0)
            if (ultimas.isNotEmpty()) Txt(stringResource(Res.string.despertador_ultimas), Modifier.padding(top = 6.dp), tam = 13.0, peso = 600, color = col.mut)
        }
        ultimas.forEach { v ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Txt("${textoFecha(v.cuando)} · ${comoFue(v.estado)}", tam = 12.5, color = if (v.estado == "fallo") col.danger else col.mut)
                v.resultado?.let { Txt(Markdown.plano(it), tam = 14.0, lineas = if (abierto) 6 else 2) }
            }
        }
        if (abierto) {
            if (d.estado != "termino") FilaSwitch(stringResource(Res.string.despertador_activo), d.estado == "activo", activo) { alPausar(!it) }
            if (d.charla != null) BotonGrande(stringResource(Res.string.despertador_ver_charla), Modifier.fillMaxWidth(), principal = false) { alVerCharla(d.charla) }
            BotonGrande(stringResource(Res.string.memoria_borrar), Modifier.fillMaxWidth(), principal = false, activo = activo, toque = alBorrar)
        }
    }
}

@Composable
private fun comoFue(estado: String): String = when (estado) {
    "listo" -> stringResource(Res.string.despertar_listo)
    "sin_novedad" -> stringResource(Res.string.despertar_sin_novedad)
    "cortado" -> stringResource(Res.string.despertar_cortado)
    "fallo" -> stringResource(Res.string.despertar_fallo)
    else -> stringResource(Res.string.despertar_trabajando)
}

@Composable
private fun cuandoSuena(d: Despertador): String {
    if (d.porMail) return stringResource(if (d.unaVez) Res.string.despertador_un_mail else Res.string.despertador_cada_mail, filtroEnPalabras(d.filtro)).trim()
    val cuando = d.cuando.orEmpty()
    if (d.repite == null) return textoFecha(d.proxima ?: conZona(cuando))
    val hora = cuando.substringAfter("T").take(5)
    return when (val r = repeticionDe(d.repite)) {
        is Repeticion.Horas -> if (r.cada == 1) stringResource(Res.string.repite_cada_hora) else stringResource(Res.string.repite_horas, r.cada)
        Repeticion.Diaria -> stringResource(Res.string.repite_diaria, hora)
        is Repeticion.Semanal -> {
            val nombres = stringArrayResource(Res.array.dias)
            if (r.dias.isEmpty()) stringResource(Res.string.repite_semanal, hora) else stringResource(Res.string.repite_dias, enLista(r.dias.map { nombres[it - 1] }, stringResource(Res.string.lista_y)), hora)
        }
        Repeticion.Mensual -> stringResource(Res.string.repite_mensual, hora)
        Repeticion.Otra -> stringResource(Res.string.repite_otra)
    }
}

@Composable
private fun filtroEnPalabras(filtro: List<Condicion>): String {
    val o = stringResource(Res.string.filtro_o)
    val partes = filtro.map { c ->
        val valores = c.valores.joinToString(" $o ") { if (c.campo == "remitente") it else "«$it»" }
        when (c.campo) {
            "remitente" -> stringResource(Res.string.filtro_de, valores)
            "asunto" -> stringResource(if (c.exacto) Res.string.filtro_asunto_es else Res.string.filtro_asunto, valores)
            "texto" -> stringResource(Res.string.filtro_texto, valores)
            "adjuntos" -> stringResource(if (c.valores.any { it.startsWith("s", ignoreCase = true) }) Res.string.filtro_con_adjuntos else Res.string.filtro_sin_adjuntos)
            else -> "${c.campo}: $valores"
        }
    }
    return partes.joinToString(", ")
}
