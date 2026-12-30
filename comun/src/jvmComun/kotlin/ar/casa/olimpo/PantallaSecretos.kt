package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.jetbrains.compose.resources.stringResource

/** Nombre entendible de los secretos que usa Olimpo; los demás se muestran tal cual. */
@Composable
fun nombreSecreto(nombre: String): String = when (nombre) {
    "modelo_api_key" -> stringResource(Res.string.secreto_modelo)
    MAIL_DIRECCION -> stringResource(Res.string.secreto_mail_direccion)
    MAIL_CLAVE -> stringResource(Res.string.secreto_mail_clave)
    AGENDA_CLAVE -> stringResource(Res.string.secreto_agenda_clave)
    else -> nombre
}

/** No es secreta: se ve mientras se escribe. */
private const val MAIL_DIRECCION = "mail_direccion"
private const val MAIL_CLAVE = "mail_clave"
private const val AGENDA_CLAVE = "agenda_clave"

/** Van en una sola tarjeta: una sin la otra no sirve. */
private val MAIL = listOf(MAIL_DIRECCION, MAIL_CLAVE)

/** Cargar, reemplazar y borrar. Un valor guardado no se puede volver a ver: Olimpo no lo devuelve. */
@Composable
fun PantallaSecretos(alVolver: () -> Unit) {
    val secretos = Nucleo.datos.secretos
    var lista by remember { mutableStateOf<List<JsonObject>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var vuelta by remember { mutableIntStateOf(0) }
    var editando by remember { mutableStateOf<String?>(null) } // "" es uno nuevo

    LaunchedEffect(secretos.puede, secretos.cambio, vuelta) {
        if (!secretos.puede) return@LaunchedEffect
        try {
            lista = Nucleo.listarSecretos()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = Nucleo.mensajeError(e)
        }
    }
    AlVolver(editando != null) { editando = null }

    val nombre = editando
    val cargados = lista.orEmpty().mapNotNull { it.txt("nombre") }
    if (nombre in MAIL) {
        FormularioMail(cargados, { editando = null }) { editando = null; vuelta++ }
        return
    }
    if (nombre != null) {
        FormularioSecreto(nombre, lista?.firstOrNull { it.txt("nombre") == nombre }, { editando = null }) { editando = null; vuelta++ }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Encabezado(stringResource(Res.string.secretos), alVolver)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!secretos.puede) {
                Txt(stringResource(Res.string.secretos_sin_permiso), tam = 15.5)
                Txt(stringResource(Res.string.secretos_como_habilitar), tam = 14.5, color = col.mut)
                return@Column
            }
            Txt(stringResource(Res.string.secretos_ayuda), tam = 14.0, color = col.mut)
            error?.let { Txt(it, tam = 14.5, color = col.danger) }
            secretos.faltan.forEach { FilaSecreto(it, null, falta = true) { editando = it } }
            val hayMail = MAIL.filter { it in cargados }
            if (hayMail.isNotEmpty() || MAIL.any { it in secretos.opcionales }) {
                val detalle = when (hayMail.size) {
                    0 -> stringResource(Res.string.secreto_mail_para)
                    1 -> stringResource(Res.string.secreto_mail_incompleto, nombreSecreto((MAIL - hayMail.toSet()).first()))
                    else -> stringResource(Res.string.secreto_actualizado, textoFecha(lista.orEmpty().filter { it.txt("nombre") in MAIL }.maxOfOrNull { it.txt("actualizado_en").orEmpty() }))
                }
                FilaSecreto(MAIL_DIRECCION, detalle, falta = hayMail.size == 1, titulo = stringResource(Res.string.secreto_mail)) { editando = MAIL_DIRECCION }
            }
            (secretos.opcionales - secretos.faltan.toSet() - MAIL.toSet()).forEach {
                FilaSecreto(it, if (it == AGENDA_CLAVE) stringResource(Res.string.secreto_agenda_clave_para) else null, falta = false) { editando = it }
            }
            lista?.filter { it.txt("nombre") !in MAIL }?.forEach { s ->
                val n = s.txt("nombre") ?: return@forEach
                val cuando = stringResource(Res.string.secreto_actualizado, textoFecha(s.txt("actualizado_en")))
                FilaSecreto(n, listOfNotNull(s.txt("descripcion")?.ifBlank { null }, cuando).joinToString(" · "), falta = false) { editando = n }
            }
            BotonGrande(stringResource(Res.string.secreto_agregar), Modifier.fillMaxWidth(), principal = false) { editando = "" }
        }
    }
}

@Composable
private fun Encabezado(titulo: String, alVolver: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(Ic.volver, stringResource(Res.string.cancelar), toque = alVolver)
        Txt(titulo, tam = 20.0, peso = 700, lineas = 1)
    }

@Composable
private fun FilaSecreto(nombre: String, detalle: String?, falta: Boolean, titulo: String = nombreSecreto(nombre), toque: () -> Unit) = Box(Modifier.clickable(onClick = toque)) {
    Caja(borde = if (falta) col.acc else col.line) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(titulo, tam = 16.0, peso = 600)
                detalle?.let { Txt(it, tam = 13.0, color = col.mut) }
            }
            if (falta) Chip(stringResource(Res.string.secreto_falta), color = col.acc)
            Icono(Ic.chevron, 18.dp, col.mut)
        }
    }
}

/** La casilla y su clave, juntas. Lo que ya está cargado se puede dejar vacío para no cambiarlo. */
@Composable
private fun FormularioMail(cargados: List<String>, alCancelar: () -> Unit, alTerminar: () -> Unit) {
    val alcance = rememberCoroutineScope()
    var direccion by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var trabajando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmarBorrar by remember { mutableStateOf(false) }
    val hay = MAIL.filter { it in cargados }

    fun hacer(accion: suspend () -> Boolean) {
        trabajando = true
        error = null
        alcance.launch {
            try {
                if (accion()) alTerminar()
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
        Encabezado(stringResource(Res.string.secreto_mail), alCancelar)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Campo(direccion, { direccion = it }, nombreSecreto(MAIL_DIRECCION), tipo = KeyboardType.Email)
            Campo(clave, { clave = it }, nombreSecreto(MAIL_CLAVE), clave = true, tipo = KeyboardType.Password)
            Txt(stringResource(Res.string.secreto_mail_clave_ayuda), tam = 14.0, color = col.mut)
            if (hay.isNotEmpty()) Txt(stringResource(Res.string.secreto_mail_vacio), tam = 14.0, color = col.mut)
            Txt(stringResource(Res.string.secreto_no_se_ve), tam = 13.0, color = col.mut)
            error?.let { Txt(it, tam = 14.5, color = col.danger) }
            val nuevos = mapOf(MAIL_DIRECCION to direccion.trim(), MAIL_CLAVE to clave.trim()).filterValues { it.isNotEmpty() }
            BotonGrande(
                stringResource(if (trabajando) Res.string.enviando else Res.string.guardar), Modifier.fillMaxWidth(),
                activo = !trabajando && nuevos.isNotEmpty() && MAIL.all { it in nuevos || it in hay },
            ) { hacer { Nucleo.guardarSecretos(nuevos) } }
            if (hay.isNotEmpty()) {
                BotonGrande(stringResource(Res.string.secreto_borrar), Modifier.fillMaxWidth(), principal = false, activo = !trabajando) { confirmarBorrar = true }
            }
        }
    }
    if (confirmarBorrar) DialogoBorrar({ confirmarBorrar = false }) { confirmarBorrar = false; hacer { Nucleo.borrarSecretos(hay) } }
}

@Composable
private fun DialogoBorrar(alCancelar: () -> Unit, alBorrar: () -> Unit) = AlertDialog(
    onDismissRequest = alCancelar,
    title = { Txt(stringResource(Res.string.secreto_borrar_titulo), tam = 19.0, peso = 700) },
    text = { Txt(stringResource(Res.string.secreto_borrar_aviso), tam = 14.5, color = col.mut) },
    confirmButton = { TextButton(onClick = alBorrar) { Txt(stringResource(Res.string.secreto_borrar), color = col.danger, peso = 600) } },
    dismissButton = { TextButton(onClick = alCancelar) { Txt(stringResource(Res.string.cancelar)) } },
    containerColor = col.sheet,
)

@Composable
private fun FormularioSecreto(inicial: String, existente: JsonObject?, alCancelar: () -> Unit, alTerminar: () -> Unit) {
    val alcance = rememberCoroutineScope()
    var nombre by remember { mutableStateOf(inicial) }
    var valor by remember { mutableStateOf("") }
    var descripcion by remember { mutableStateOf(existente?.txt("descripcion").orEmpty()) }
    var trabajando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmarBorrar by remember { mutableStateOf(false) }

    fun hacer(accion: suspend () -> Boolean) {
        trabajando = true
        error = null
        alcance.launch {
            try {
                if (accion()) alTerminar()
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
        Encabezado(if (inicial.isEmpty()) stringResource(Res.string.secreto_agregar) else nombreSecreto(inicial), alCancelar)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (inicial.isEmpty()) Campo(nombre, { nombre = it }, stringResource(Res.string.secreto_nombre), ejemplo = "github_token")
            // De más de una línea: así no se rompe una clave que las tenga.
            Campo(
                valor, { valor = it },
                stringResource(if (existente != null) Res.string.secreto_valor_nuevo else Res.string.secreto_valor),
                clave = true, tipo = KeyboardType.Password, lineas = 2,
            )
            if (nombre == AGENDA_CLAVE) Txt(stringResource(Res.string.secreto_agenda_clave_ayuda), tam = 14.0, color = col.mut)
            Campo(descripcion, { descripcion = it }, stringResource(Res.string.secreto_descripcion))
            Txt(stringResource(Res.string.secreto_no_se_ve), tam = 13.0, color = col.mut)
            error?.let { Txt(it, tam = 14.5, color = col.danger) }
            val limpio = nombre.trim()
            val valido = Regex("[a-zA-Z0-9_.-]{1,64}").matches(limpio)
            if (limpio.isNotEmpty() && !valido) Txt(stringResource(Res.string.secreto_nombre_malo), tam = 13.5, color = col.danger)
            BotonGrande(
                stringResource(if (trabajando) Res.string.enviando else Res.string.guardar), Modifier.fillMaxWidth(),
                activo = !trabajando && valido && valor.isNotBlank(),
            ) { hacer { Nucleo.guardarSecreto(limpio, valor.trim(), descripcion.trim()) } }
            if (existente != null) {
                BotonGrande(stringResource(Res.string.secreto_borrar), Modifier.fillMaxWidth(), principal = false, activo = !trabajando) { confirmarBorrar = true }
            }
        }
    }
    if (confirmarBorrar) DialogoBorrar({ confirmarBorrar = false }) { confirmarBorrar = false; hacer { Nucleo.borrarSecreto(inicial) } }
}
