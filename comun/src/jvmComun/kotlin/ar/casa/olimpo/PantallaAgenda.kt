package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Qué puede usar el asistente. Nace apagado: lo que anote no se ve hasta conectar una app de calendario o de tareas. */
@Composable
fun PantallaAgenda(alVolver: () -> Unit) {
    val alcance = rememberCoroutineScope()
    val agenda = Nucleo.datos.agenda
    var trabajando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun prender(que: String, valor: Boolean) {
        if (trabajando) return
        trabajando = true
        error = null
        alcance.launch {
            try {
                Nucleo.prenderAgenda(que, valor)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = Nucleo.mensajeError(e)
            } finally {
                trabajando = false
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(Ic.volver, stringResource(Res.string.cancelar), toque = alVolver)
            Txt(stringResource(Res.string.agenda), tam = 20.0, peso = 700, lineas = 1)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!agenda.disponible) {
                Txt(stringResource(Res.string.agenda_no_hay), tam = 15.5)
                return@Column
            }
            Txt(stringResource(Res.string.agenda_ayuda), tam = 14.0, color = col.mut)
            FilaSwitch(stringResource(Res.string.agenda_calendario), agenda.calendario) { prender("calendario", it) }
            FilaSwitch(stringResource(Res.string.agenda_tareas), agenda.tareas) { prender("tareas", it) }
            error?.let { Txt(it, tam = 14.5, color = col.danger) }
            Txt(if (agenda.clave) stringResource(Res.string.agenda_con_clave, agenda.usuario) else stringResource(Res.string.agenda_sin_clave), tam = 14.0, color = col.mut)
        }
    }
}
