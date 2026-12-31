package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private enum class Conexion { MAIL, WHATSAPP, AGENDA }

/** Un pedido por vez, con su error a la vista. */
private class Tarea(private val alcance: CoroutineScope) {
    var trabajando by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun hacer(accion: suspend () -> Unit) {
        if (trabajando) return
        trabajando = true
        error = null
        alcance.launch {
            try {
                accion()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = Nucleo.mensajeError(e)
            } finally {
                trabajando = false
            }
        }
    }
}

@Composable
private fun recordarTarea(): Tarea {
    val alcance = rememberCoroutineScope()
    return remember { Tarea(alcance) }
}

/** Lo que el asistente puede usar además de las charlas: cada cosa con sus datos y su interruptor. */
@Composable
fun PantallaConexiones(alVolver: () -> Unit) {
    var abierta by remember { mutableStateOf<Conexion?>(null) }
    AlVolver(abierta != null) { abierta = null }
    when (abierta) {
        Conexion.MAIL -> ConexionMail { abierta = null }
        Conexion.WHATSAPP -> ConexionWhatsapp { abierta = null }
        Conexion.AGENDA -> ConexionAgenda { abierta = null }
        null -> Pantalla(stringResource(Res.string.conexiones), alVolver) {
            val tarea = recordarTarea()
            Txt(stringResource(Res.string.conexiones_ayuda), tam = 14.0, color = col.mut)
            tarea.error?.let { Txt(it, tam = 14.5, color = col.danger) }
            Tarjeta(stringResource(Res.string.secreto_mail), estadoMail(), { abierta = Conexion.MAIL }) { SwitchMail(tarea) }
            val whatsapp = Nucleo.datos.whatsapp
            if (whatsapp.disponible) {
                // Si está al día o se cerró la sesión se ve adentro: preguntarlo puede tardar.
                val como = stringResource(if (whatsapp.prendido) Res.string.conexion_prendida else Res.string.conexion_apagada)
                Tarjeta(stringResource(Res.string.whatsapp), como, { abierta = Conexion.WHATSAPP }) { SwitchWhatsapp(tarea) }
            }
            if (Nucleo.datos.agenda.disponible) {
                Tarjeta(stringResource(Res.string.agenda), estadoAgenda(), { abierta = Conexion.AGENDA }) { SwitchesAgenda(tarea) }
            }
        }
    }
}

/** Qué falta de una conexión, o cómo está. */
@Composable
private fun estadoMail(): String {
    val faltan = MAIL.filter { it in Nucleo.datos.secretos.opcionales }
    return when {
        faltan.size == MAIL.size -> stringResource(Res.string.conexion_sin_conectar)
        faltan.isNotEmpty() -> stringResource(Res.string.secreto_mail_incompleto, nombreSecreto(faltan.first()))
        Nucleo.datos.mail.prendido -> stringResource(Res.string.conexion_conectado)
        else -> stringResource(Res.string.conexion_apagada)
    }
}

@Composable
private fun estadoAgenda(): String {
    val a = Nucleo.datos.agenda
    return stringResource(
        when {
            !a.clave -> Res.string.conexion_sin_conectar
            a.calendario || a.tareas -> Res.string.conexion_prendida
            else -> Res.string.conexion_apagada
        }
    )
}

@Composable
private fun SwitchMail(tarea: Tarea) {
    val mail = Nucleo.datos.mail
    FilaSwitch(stringResource(Res.string.conexion_usar_mail), mail.prendido, mail.completo && !tarea.trabajando) { tarea.hacer { Nucleo.prenderMail(it) } }
}

@Composable
private fun SwitchWhatsapp(tarea: Tarea) {
    FilaSwitch(stringResource(Res.string.conexion_usar_whatsapp), Nucleo.datos.whatsapp.prendido, !tarea.trabajando) { tarea.hacer { Nucleo.prenderWhatsapp(it) } }
}

@Composable
private fun SwitchesAgenda(tarea: Tarea) {
    val a = Nucleo.datos.agenda
    val activo = a.clave && !tarea.trabajando
    FilaSwitch(stringResource(Res.string.agenda_calendario), a.calendario, activo) { tarea.hacer { Nucleo.prenderAgenda("calendario", it) } }
    FilaSwitch(stringResource(Res.string.agenda_tareas), a.tareas, activo) { tarea.hacer { Nucleo.prenderAgenda("tareas", it) } }
}

@Composable
private fun Pantalla(titulo: String, alVolver: () -> Unit, contenido: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Encabezado(titulo, alVolver)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp), content = contenido,
    )
}

@Composable
private fun Tarjeta(titulo: String, detalle: String, alAbrir: () -> Unit, interruptores: @Composable () -> Unit) = Box(Modifier.clickable(onClick = alAbrir)) {
    Caja {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Txt(titulo, tam = 16.0, peso = 600)
                Txt(detalle, tam = 13.0, color = col.mut)
            }
            Icono(Ic.chevron, 18.dp, col.mut)
        }
        interruptores()
    }
}

/** La casilla y su clave, juntas. Lo que ya está cargado se puede dejar vacío para no cambiarlo. */
@Composable
private fun ConexionMail(alVolver: () -> Unit) = Pantalla(stringResource(Res.string.secreto_mail), alVolver) {
    val tarea = recordarTarea()
    var direccion by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var confirmarBorrar by remember { mutableStateOf(false) }
    val hay = MAIL.filter { it !in Nucleo.datos.secretos.opcionales }

    SwitchMail(tarea)
    if (!Nucleo.datos.secretos.puede) {
        tarea.error?.let { Txt(it, tam = 14.5, color = col.danger) }
        AvisoSinPermiso()
        return@Pantalla
    }
    Campo(direccion, { direccion = it }, nombreSecreto(MAIL_DIRECCION), tipo = KeyboardType.Email)
    Campo(clave, { clave = it }, nombreSecreto(MAIL_CLAVE), clave = true, tipo = KeyboardType.Password)
    Txt(stringResource(Res.string.secreto_mail_clave_ayuda), tam = 14.0, color = col.mut)
    if (hay.isNotEmpty()) Txt(stringResource(Res.string.secreto_mail_vacio), tam = 14.0, color = col.mut)
    Txt(stringResource(Res.string.secreto_no_se_ve), tam = 13.0, color = col.mut)
    tarea.error?.let { Txt(it, tam = 14.5, color = col.danger) }
    val nuevos = mapOf(MAIL_DIRECCION to direccion.trim(), MAIL_CLAVE to clave.trim()).filterValues { it.isNotEmpty() }
    BotonGrande(
        stringResource(if (tarea.trabajando) Res.string.enviando else Res.string.guardar), Modifier.fillMaxWidth(),
        activo = !tarea.trabajando && nuevos.isNotEmpty() && MAIL.all { it in nuevos || it in hay },
    ) { tarea.hacer { if (Nucleo.guardarSecretos(nuevos)) alVolver() } }
    if (hay.isNotEmpty()) {
        BotonGrande(stringResource(Res.string.conexion_borrar), Modifier.fillMaxWidth(), principal = false, activo = !tarea.trabajando) { confirmarBorrar = true }
    }
    if (confirmarBorrar) DialogoBorrar({ confirmarBorrar = false }) {
        confirmarBorrar = false
        tarea.hacer { if (Nucleo.borrarSecretos(hay)) alVolver() }
    }
}

/** Se vincula como un dispositivo más, con un código que se escribe en el celular. Atenea sólo puede leer. */
@Composable
private fun ConexionWhatsapp(alVolver: () -> Unit) = Pantalla(stringResource(Res.string.whatsapp), alVolver) {
    val tarea = recordarTarea()
    var vinculo by remember { mutableStateOf<VinculoWhatsapp?>(null) }
    var sinRespuesta by remember { mutableStateOf<String?>(null) }
    var telefono by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf(false) }

    LaunchedEffect(tarea.trabajando) {
        while (!tarea.trabajando) {
            try {
                vinculo = Nucleo.verWhatsapp()
                sinRespuesta = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                sinRespuesta = Nucleo.mensajeError(e)
            }
            delay(2_000)
        }
    }

    Txt(stringResource(Res.string.whatsapp_ayuda), tam = 14.0, color = col.mut)
    (tarea.error ?: sinRespuesta)?.let { Txt(it, tam = 14.5, color = col.danger) }
    val v = vinculo ?: return@Pantalla
    if (v.vinculado) SwitchWhatsapp(tarea)
    val como = when (v.estado) {
        "conectado" -> stringResource(Res.string.whatsapp_al_dia, v.chats, v.mensajes)
        "sincronizando" -> stringResource(Res.string.whatsapp_sincronizando, v.chats, v.mensajes)
        "sin_conexion" -> stringResource(Res.string.whatsapp_sin_conexion)
        "vinculando" -> if (v.codigo == null) stringResource(Res.string.whatsapp_pidiendo_codigo) else null
        else -> null
    }
    como?.let { Txt(it, tam = 15.0) }
    v.error?.let { Txt(it, tam = 14.5, color = col.danger) }
    if (!Nucleo.datos.secretos.puede) {
        AvisoSinPermiso()
        return@Pantalla
    }
    // «iniciando» que no avanza es una sesión rota: borrarla es la salida.
    if (v.vinculado || v.estado == "iniciando") {
        BotonGrande(stringResource(Res.string.whatsapp_desvincular), Modifier.fillMaxWidth(), principal = false, activo = !tarea.trabajando) { confirmar = true }
    } else {
        v.codigo?.let {
            FilaCopiar(stringResource(Res.string.whatsapp_codigo), it)
            Txt(stringResource(Res.string.whatsapp_codigo_ayuda), tam = 14.5)
        }
        Campo(telefono, { telefono = it }, stringResource(Res.string.whatsapp_telefono), ejemplo = "+54 9 351 555 0001", tipo = KeyboardType.Phone)
        val valido = Regex("[-+() .\\d]{8,30}").matches(telefono.trim())
        BotonGrande(
            stringResource(if (tarea.trabajando) Res.string.enviando else if (v.estado == "vinculando") Res.string.whatsapp_otro_codigo else Res.string.whatsapp_vincular),
            Modifier.fillMaxWidth(), activo = !tarea.trabajando && valido,
        ) { tarea.hacer { Nucleo.vincularWhatsapp(telefono.trim())?.let { vinculo = it } } }
    }
    if (confirmar) DialogoBorrar(
        { confirmar = false }, stringResource(Res.string.whatsapp_desvincular_titulo), stringResource(Res.string.whatsapp_desvincular_aviso),
        stringResource(Res.string.whatsapp_desvincular),
    ) {
        confirmar = false
        tarea.hacer { Nucleo.desvincularWhatsapp()?.let { vinculo = it } }
    }
}

/** El calendario y las tareas viven en el servidor de Olimpo: acá se elige con qué usuario y contraseña entran las apps. */
@Composable
private fun ConexionAgenda(alVolver: () -> Unit) = Pantalla(stringResource(Res.string.agenda), alVolver) {
    val tarea = recordarTarea()
    val a = Nucleo.datos.agenda
    var usuario by remember(a.usuario) { mutableStateOf(a.usuario) }
    var clave by remember { mutableStateOf("") }
    var guardado by remember { mutableStateOf(false) }
    var confirmarBorrar by remember { mutableStateOf(false) }

    Txt(stringResource(Res.string.agenda_ayuda), tam = 14.0, color = col.mut)
    SwitchesAgenda(tarea)
    Txt(stringResource(Res.string.agenda_tus_apps), Modifier.padding(top = 6.dp), tam = 16.0, peso = 600)
    val direccion = direccionAgenda(Nucleo.servidor, a.puerto)
    if (direccion == null) Txt(stringResource(Res.string.agenda_otro_equipo), tam = 14.0, color = col.mut)
    else FilaCopiar(stringResource(Res.string.agenda_direccion), direccion)
    if (!Nucleo.datos.secretos.puede) {
        FilaCopiar(stringResource(Res.string.agenda_usuario), a.usuario)
        tarea.error?.let { Txt(it, tam = 14.5, color = col.danger) }
        AvisoSinPermiso()
        return@Pantalla
    }
    Campo(usuario, { usuario = it; guardado = false }, stringResource(Res.string.agenda_usuario))
    Campo(
        clave, { clave = it; guardado = false }, stringResource(if (a.clave) Res.string.agenda_clave_nueva else Res.string.agenda_clave),
        clave = true, tipo = KeyboardType.Password,
    )
    Txt(stringResource(Res.string.secreto_agenda_clave_ayuda), tam = 14.0, color = col.mut)
    val limpio = usuario.trim()
    val valido = Regex("[A-Za-z0-9._@-]{1,64}").matches(limpio)
    if (limpio.isNotEmpty() && !valido) Txt(stringResource(Res.string.agenda_usuario_malo), tam = 13.5, color = col.danger)
    tarea.error?.let { Txt(it, tam = 14.5, color = col.danger) }
    if (guardado) Txt(stringResource(Res.string.agenda_guardado), tam = 14.5, color = col.acc)
    val otro = limpio.takeIf { it != a.usuario }
    BotonGrande(
        stringResource(if (tarea.trabajando) Res.string.enviando else Res.string.guardar), Modifier.fillMaxWidth(),
        activo = !tarea.trabajando && valido && (clave.isNotBlank() || (a.clave && otro != null)),
    ) {
        tarea.hacer {
            if (Nucleo.guardarAgenda(otro, clave.trim().ifEmpty { null })) {
                clave = ""
                guardado = true
            }
        }
    }
    if (a.clave) {
        BotonGrande(stringResource(Res.string.conexion_borrar), Modifier.fillMaxWidth(), principal = false, activo = !tarea.trabajando) { confirmarBorrar = true }
    }
    if (confirmarBorrar) DialogoBorrar({ confirmarBorrar = false }) {
        confirmarBorrar = false
        tarea.hacer { if (Nucleo.borrarSecretos(listOf(AGENDA_CLAVE))) alVolver() }
    }
}

@Composable
private fun AvisoSinPermiso() {
    Txt(stringResource(Res.string.secretos_sin_permiso), tam = 15.5)
    Txt(stringResource(Res.string.secretos_como_habilitar), tam = 14.5, color = col.mut)
}

@Suppress("DEPRECATION") // el reemplazo todavía no copia texto desde código compartido
@Composable
private fun FilaCopiar(etiqueta: String, valor: String) {
    val portapapeles = LocalClipboardManager.current
    var copiado by remember(valor) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Txt(etiqueta, tam = 14.0, peso = 600, color = col.mut)
            Txt(valor, tam = 16.0)
        }
        Box(Modifier.clickable { portapapeles.setText(AnnotatedString(valor)); copiado = true }.padding(8.dp)) {
            Txt(stringResource(if (copiado) Res.string.copiado else Res.string.copiar), tam = 14.5, peso = 600, color = col.acc)
        }
    }
}
