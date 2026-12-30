package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.stringResource

/** Los hechos que el asistente recuerda en todas las charlas. Tocar uno deja borrarlo. */
@Composable
fun PantallaMemoria(alVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    var hechos by remember { mutableStateOf<List<JsonObject>?>(null) }
    var elegido by remember { mutableStateOf<String?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Lo que se guarda o se borra llega como evento y mueve esta marca.
    val marca = Nucleo.ultimaActualizacion
    LaunchedEffect(marca) {
        try {
            hechos = Nucleo.memoria()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Nucleo.mensajeError(e)
        }
    }
    fun borrar(id: String) {
        trabajando = true
        error = null
        alcance.launch {
            try {
                Nucleo.olvidar(id)
                hechos = hechos?.filterNot { it.txt("id") == id }
                elegido = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = Nucleo.mensajeError(e)
            } finally {
                trabajando = false
            }
        }
    }
    val (vigentes, terminados) = hechos.orEmpty().partition { it.txt("hasta") == null }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(Ic.volver, stringResource(Res.string.cancelar), toque = alVolver)
            Txt(stringResource(Res.string.memoria), tam = 20.0, peso = 700, lineas = 1)
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Txt(stringResource(Res.string.memoria_ayuda), tam = 14.0, color = col.mut) }
            error?.let { item { Txt(it, tam = 14.5, color = col.danger) } }
            if (hechos?.isEmpty() == true) item { Txt(stringResource(Res.string.memoria_vacia), tam = 15.5) }
            val fila: @Composable (JsonObject) -> Unit = { h ->
                val id = h.txt("id").orEmpty()
                FilaHecho(h, abierto = elegido == id, activo = !trabajando, alTocar = { elegido = if (elegido == id) null else id }) { borrar(id) }
            }
            items(vigentes, key = { it.txt("id").orEmpty() }) { fila(it) }
            if (terminados.isNotEmpty()) {
                item { Txt(stringResource(Res.string.memoria_terminados), Modifier.padding(top = 10.dp), tam = 14.0, peso = 600, color = col.mut) }
                items(terminados, key = { it.txt("id").orEmpty() }) { fila(it) }
            }
        }
    }
}

@Composable
private fun FilaHecho(hecho: JsonObject, abierto: Boolean, activo: Boolean, alTocar: () -> Unit, alBorrar: () -> Unit) {
    val hasta = hecho.txt("hasta")
    Box(Modifier.clickable(onClick = alTocar)) {
        Caja(borde = if (abierto) col.acc else col.line) {
            Txt(hecho.txt("hecho").orEmpty(), tam = 15.5, color = if (hasta == null) col.ink else col.mut)
            val desde = textoFecha(hecho.txt("desde") ?: hecho.txt("guardado"))
            Txt(if (hasta == null) desde else stringResource(Res.string.memoria_hasta, textoFecha(hasta)), tam = 12.5, color = col.mut)
            if (abierto) BotonGrande(stringResource(Res.string.memoria_borrar), Modifier.fillMaxWidth(), principal = false, activo = activo, toque = alBorrar)
        }
    }
}
