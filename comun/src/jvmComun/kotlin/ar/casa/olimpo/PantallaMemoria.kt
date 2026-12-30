package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.jetbrains.compose.resources.stringResource

/** Lo que el asistente guardó para todas las charlas. Nada se pierde: se puede volver a cualquier versión. */
@Composable
fun PantallaMemoria(alVolver: () -> Unit) {
    var notas by remember { mutableStateOf<List<JsonObject>?>(null) }
    var abierta by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Un cambio del asistente llega como evento y mueve esta marca.
    val marca = Nucleo.ultimaActualizacion
    LaunchedEffect(marca, abierta) {
        try {
            notas = Nucleo.memoria()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Nucleo.mensajeError(e)
        }
    }
    AlVolver(abierta != null) { abierta = null }
    abierta?.let { nombre ->
        PantallaNota(nombre) { abierta = null }
        return
    }
    Pagina(stringResource(Res.string.memoria), alVolver) {
        Txt(stringResource(Res.string.memoria_ayuda), tam = 14.0, color = col.mut)
        error?.let { Txt(it, tam = 14.5, color = col.danger) }
        val (borradas, vigentes) = notas.orEmpty().partition { it.txt("borrada") == "true" }
        if (notas != null && vigentes.isEmpty()) Txt(stringResource(Res.string.memoria_vacia), tam = 15.5)
        vigentes.forEach { FilaNota(it) { n -> abierta = n } }
        if (borradas.isNotEmpty()) {
            Txt(stringResource(Res.string.memoria_borradas), Modifier.padding(top = 10.dp), tam = 14.0, peso = 600, color = col.mut)
            borradas.forEach { FilaNota(it) { n -> abierta = n } }
        }
    }
}

@Composable
private fun Pagina(titulo: String, alVolver: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(Ic.volver, stringResource(Res.string.cancelar), toque = alVolver)
        Txt(titulo, tam = 20.0, peso = 700, lineas = 1)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = contenido,
    )
}

@Composable
private fun FilaNota(nota: JsonObject, alAbrir: (String) -> Unit) {
    val nombre = nota.txt("nombre") ?: return
    Box(Modifier.clickable { alAbrir(nombre) }) {
        Caja {
            Txt(nota.txt("resumen").orEmpty(), tam = 15.5)
            Txt("$nombre · ${textoFecha(nota.txt("actualizada_en"))}", tam = 12.5, color = col.mut)
        }
    }
}

@Composable
private fun PantallaNota(nombre: String, alVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    var versiones by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var vuelta by remember { mutableIntStateOf(0) }
    var trabajando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(nombre, vuelta) {
        try {
            versiones = Nucleo.nota(nombre)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Nucleo.mensajeError(e)
        }
    }
    fun hacer(accion: suspend () -> Unit) {
        trabajando = true
        error = null
        alcance.launch {
            try {
                accion()
                vuelta++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = Nucleo.mensajeError(e)
            } finally {
                trabajando = false
            }
        }
    }
    Pagina(nombre, alVolver) {
        error?.let { Txt(it, tam = 14.5, color = col.danger) }
        versiones.forEachIndexed { i, v ->
            val borrada = v.txt("borrada") == "true"
            val version = (v["version"] as? JsonPrimitive)?.longOrNull ?: return@forEachIndexed
            if (i == 1) Txt(stringResource(Res.string.memoria_anteriores), Modifier.padding(top = 10.dp), tam = 14.0, peso = 600, color = col.mut)
            Caja(borde = if (i == 0) col.acc else col.line) {
                val quien = stringResource(if (v.txt("por") == "santiago") Res.string.memoria_por_vos else Res.string.memoria_por_asistente)
                Txt("$quien · ${textoFecha(v.txt("actualizada_en"))}", tam = 12.5, color = col.mut)
                if (borrada) Txt(stringResource(Res.string.memoria_borrada), tam = 15.0, color = col.mut)
                else SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Txt(v.txt("resumen").orEmpty(), tam = 15.5, peso = 600)
                        Txt(v.txt("contenido").orEmpty(), tam = 15.0)
                    }
                }
                if (i == 0 && !borrada) {
                    BotonGrande(stringResource(Res.string.memoria_borrar), Modifier.fillMaxWidth(), principal = false, activo = !trabajando) { hacer { Nucleo.borrarNota(nombre) } }
                } else if (i > 0 && !borrada) {
                    BotonGrande(stringResource(Res.string.memoria_volver), Modifier.fillMaxWidth(), principal = false, activo = !trabajando) { hacer { Nucleo.restaurarNota(nombre, version) } }
                }
            }
        }
    }
}
