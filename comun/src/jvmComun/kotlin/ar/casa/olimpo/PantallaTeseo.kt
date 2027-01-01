package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Quién atiende una charla. Además del color va siempre el nombre. */
@Composable
fun InsigniaAgente(teseo: Boolean, tam: Dp = 36.dp) {
    val color = if (teseo) col.teseo else col.acc
    Box(Modifier.size(tam).clip(RoundedCornerShape(tam / 3)).background(color.copy(alpha = .13f)), Alignment.Center) {
        Icono(if (teseo) Ic.hilo else Ic.atenea, tam * .62f, color)
    }
}

@Composable
fun nombreAgente(teseo: Boolean) = stringResource(if (teseo) Res.string.teseo else Res.string.atenea)

/** En qué anda, para la lista. Nulo si terminó bien: ahí va la fecha. */
@Composable
fun estadoTarea(t: TareaTeseo): String? = when (t.estado) {
    "en_cola" -> stringResource(Res.string.teseo_en_espera)
    "trabajando" -> stringResource(Res.string.teseo_trabajando)
    "aborto", "fallo" -> stringResource(Res.string.teseo_no_pudo)
    "cortado" -> stringResource(Res.string.teseo_cortada)
    else -> null
}

/** Debajo del nombre de la charla: cuál Teseo es y a qué tuvo acceso. */
@Composable
fun AccesosTeseo(t: TareaTeseo, conNombre: Boolean) = Row(
    Modifier.fillMaxWidth().padding(start = if (conNombre) 18.dp else 48.dp, end = 16.dp, top = if (conNombre) 10.dp else 0.dp, bottom = 6.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    if (conNombre) Txt(nombreAgente(true), tam = 12.5, peso = 600, color = col.teseo, lineas = 1)
    Txt(t.plantilla, tam = 12.5, color = col.mut, lineas = 1)
    if (t.accesos.isNotEmpty()) {
        Icono(Ic.candado, 12.dp, col.mut)
        Txt(t.accesos, Modifier.weight(1f, fill = false), tam = 12.5, color = col.mut, lineas = 1)
    }
}

/** En una charla sin empezar: con quién es. */
@Composable
fun ElegirAgente() = Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(col.soft)
        .border(1.dp, col.line, RoundedCornerShape(18.dp)).padding(4.dp),
    Arrangement.spacedBy(4.dp),
) {
    listOf(false, true).forEach { teseo ->
        val elegido = Nucleo.paraTeseo == teseo
        val color = if (teseo) col.teseo else col.acc
        val forma = RoundedCornerShape(14.dp)
        Row(
            Modifier.weight(1f).height(46.dp).clip(forma).background(if (elegido) color.copy(alpha = .13f) else Color.Transparent)
                .border(1.dp, if (elegido) color else Color.Transparent, forma).selectable(elegido, role = Role.Tab) { Nucleo.paraTeseo = teseo },
            Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            InsigniaAgente(teseo, 28.dp)
            Txt(nombreAgente(teseo), peso = 600, color = if (elegido) col.ink else col.mut, lineas = 1)
        }
    }
}

/** Qué es Teseo y cuáles hay. */
@Composable
fun PresentacionTeseo(m: Modifier = Modifier) = Column(m.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        InsigniaAgente(true, 64.dp)
        Txt(stringResource(Res.string.teseo_que_es), Modifier.padding(top = 4.dp), tam = 19.0, peso = 700)
        androidx.compose.material3.Text(stringResource(Res.string.teseo_que_sabe), color = col.mut, textAlign = TextAlign.Center)
    }
    Txt(stringResource(Res.string.teseo_que_pedir), Modifier.padding(start = 4.dp), tam = 13.5, peso = 600, color = col.mut)
    Nucleo.datos.teseo.plantillas.forEach { p ->
        val elegida = p.id == Nucleo.plantilla?.id
        val forma = RoundedCornerShape(14.dp)
        Row(
            Modifier.fillMaxWidth().clip(forma).background(col.soft).border(1.dp, if (elegida) col.teseo else col.line, forma)
                .selectable(elegida, role = Role.RadioButton) { Nucleo.elegirPlantilla(p.id) }.padding(horizontal = 14.dp, vertical = 11.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Txt(p.nombre, peso = 600)
                Txt(p.para, tam = 13.5, color = col.mut)
                if (p.accesos.isNotEmpty()) Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Icono(Ic.candado, 13.dp, col.mut)
                    Txt(p.accesos, tam = 12.5, color = col.mut)
                }
            }
            if (elegida) Icono(Ic.check, 20.dp, col.teseo, 2.2f)
        }
    }
}

// ---- lo que hizo

@Composable
private fun textoPaso(p: PasoTeseo): String {
    val d = p.detalle?.replace('\n', ' ')
    if (p.estado == EstadoPaso.EN_CURSO) return when (p.que) {
        QueHizo.BUSCAR -> stringResource(Res.string.teseo_buscando, d.orEmpty())
        QueHizo.ABRIR -> stringResource(Res.string.teseo_abriendo, d.orEmpty())
        else -> stringResource(Res.string.teseo_en_eso)
    }
    val texto = when (p.que) {
        QueHizo.BUSCAR -> stringResource(Res.string.teseo_busco, d.orEmpty())
        QueHizo.ABRIR -> stringResource(Res.string.teseo_abrio, d.orEmpty())
        QueHizo.LEER -> if (d != null) stringResource(Res.string.teseo_leyo, d) else stringResource(Res.string.teseo_leyo_pagina)
        QueHizo.CAPTURA -> stringResource(Res.string.teseo_captura, d.orEmpty())
        QueHizo.MIRAR -> stringResource(Res.string.teseo_miro)
        QueHizo.TOCAR -> stringResource(Res.string.teseo_toco)
        QueHizo.ESCRIBIR -> stringResource(Res.string.teseo_escribio, d.orEmpty())
        QueHizo.ESPERAR -> stringResource(Res.string.teseo_espero)
        QueHizo.OTRA -> stringResource(Res.string.teseo_siguio)
    }
    return if (p.estado == EstadoPaso.FALLO) stringResource(Res.string.teseo_paso_fallo, texto) else texto
}

private const val PASOS_A_LA_VISTA = 6

/** Mientras trabaja se ven los últimos; al terminar quedan plegados. */
@Composable
fun FilaRecorrido(r: ItemChat.Recorrido, tarea: TareaTeseo, ultimo: Boolean) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    val pasos = remember(r.pasos) { sinRepetir(r.pasos) }
    val enVivo = tarea.abierta && ultimo
    val visibles = if (abierto) pasos else if (enVivo) pasos.takeLast(PASOS_A_LA_VISTA) else emptyList()
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (!enVivo || pasos.size > PASOS_A_LA_VISTA) Row(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { abierto = !abierto }.heightIn(min = 40.dp).padding(end = 8.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            if (!enVivo) Icono(Ic.check, 16.dp, col.mut)
            val cuantos = pluralStringResource(Res.plurals.teseo_pasos, r.pasos.size, r.pasos.size)
            val minutos = if (ultimo && !tarea.abierta) minutosTeseo(tarea) else null
            Txt(
                when {
                    enVivo -> stringResource(if (abierto) Res.string.teseo_menos_pasos else Res.string.teseo_mas_pasos)
                    minutos == null || minutos == 0L -> cuantos
                    else -> stringResource(Res.string.teseo_pasos_en, cuantos, minutos.toInt())
                },
                Modifier.weight(1f, fill = false), tam = 14.0, color = col.mut, lineas = 1,
            )
            Icono(if (abierto) Ic.arriba else Ic.abajo, 16.dp, col.mut)
        }
        visibles.forEachIndexed { i, p ->
            val ahora = enVivo && i == visibles.lastIndex && p.estado == EstadoPaso.EN_CURSO
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                when (p.estado) {
                    EstadoPaso.FALLO -> Icono(Ic.x, 16.dp, col.mut)
                    EstadoPaso.EN_CURSO -> if (ahora) Girando(-1f, stringResource(Res.string.teseo_trabajando), col.teseo, 16.dp) else Icono(Ic.reloj, 16.dp, col.mut)
                    else -> Icono(Ic.check, 16.dp, col.mut)
                }
                Txt(textoPaso(p), tam = 14.5, color = if (ahora) col.ink else col.mut, lineas = if (abierto) 3 else 1)
            }
        }
    }
}

@Composable
fun FilaCaptura(c: ItemChat.Captura, sesion: String) {
    // La anterior queda hasta que llega la nueva.
    val imagen by produceState<ImageBitmap?>(null, c.ref) {
        Nucleo.capturaTeseo(sesion, c.ref)?.let { datos -> withContext(Dispatchers.Default) { runCatching { datos.decodeToImageBitmap() }.getOrNull() }?.let { value = it } }
    }
    val lista = imagen ?: return
    val forma = RoundedCornerShape(14.dp)
    Column(Modifier.widthIn(max = 420.dp).clip(forma).background(col.soft).border(1.dp, col.line, forma)) {
        Txt(
            listOfNotNull(stringResource(Res.string.teseo_ultima_captura), c.sitio).joinToString(" · "),
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp), tam = 13.0, color = col.mut, lineas = 1,
        )
        Image(lista, null, Modifier.fillMaxWidth().heightIn(max = 220.dp), Alignment.TopCenter, ContentScale.FillWidth)
    }
}

// ---- lo que entregó

private const val ARCHIVOS_A_LA_VISTA = 2

@Composable
fun FilaResultado(d: DetalleTeseo) {
    var entero by rememberSaveable { mutableStateOf(false) }
    var todos by rememberSaveable { mutableStateOf(false) }
    val informe = d.informe.orEmpty()
    val principio = remember(informe) { principioInforme(informe) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (informe.isNotEmpty()) SelectionContainer { MarkdownVista(if (entero) informe else principio ?: informe) }
        if (principio != null) Mas(stringResource(if (entero) Res.string.teseo_informe_menos else Res.string.teseo_informe_entero)) { entero = !entero }
        val archivos = if (todos) d.archivos else d.archivos.take(ARCHIVOS_A_LA_VISTA)
        archivos.forEach { FilaArchivo(it, Modifier.widthIn(max = 420.dp)) }
        val faltan = d.archivos.size - archivos.size
        if (faltan > 0) Mas(pluralStringResource(Res.plurals.teseo_mas_archivos, faltan, faltan)) { todos = true }
    }
}

@Composable
private fun Mas(texto: String, toque: () -> Unit) = Txt(
    texto, Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = toque).padding(horizontal = 4.dp, vertical = 10.dp),
    tam = 14.5, peso = 600, color = col.teseo,
)

/** Hace cuánto trabaja, mientras se mira. */
@Composable
fun haceCuanto(t: TareaTeseo): String {
    val minutos by produceState(minutosTeseo(t), t) { while (true) { value = minutosTeseo(t); delay(10_000) } }
    val m = minutos
    return when {
        t.estado == "en_cola" -> stringResource(Res.string.teseo_en_espera_larga)
        m == null || m == 0L -> stringResource(Res.string.teseo_trabajando)
        else -> stringResource(Res.string.teseo_trabajando_hace, m.toInt())
    }
}

/** En lugar del campo para escribir: terminó, y su navegador ya no existe. */
@Composable
fun TeseoTermino(t: TareaTeseo, conEntrega: Boolean, hacer: (suspend () -> Unit) -> Unit, ocupado: Boolean) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
    Txt(
        stringResource(
            when (t.estado) {
                "aborto" -> Res.string.teseo_fin_aborto
                "fallo" -> Res.string.teseo_fin_fallo
                "cortado" -> Res.string.teseo_fin_cortado
                else -> Res.string.teseo_fin
            },
        ),
        tam = 13.5, color = col.mut,
    )
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp)) {
        if (Nucleo.datos.teseo.prendido) BotonGrande(stringResource(Res.string.teseo_otra), Modifier.weight(1f), principal = false, activo = !ocupado, icono = Ic.mas) { hacer { Nucleo.otraDeTeseo(t.plantillaId) } }
        val suya = t.charlaAtenea?.takeIf { id -> Nucleo.datos.charlas.any { it.id == id } }
        // Lo que pidió Atenea ya lo tiene ella.
        if (suya != null) BotonGrande(stringResource(Res.string.teseo_ver_charla), Modifier.weight(1f), principal = false, activo = !ocupado, icono = Ic.atenea) { Nucleo.elegirCharla(suya) }
        else if (conEntrega) BotonGrande(stringResource(Res.string.teseo_pasar), Modifier.weight(1f), principal = false, activo = !ocupado, icono = Ic.atenea) { hacer { Nucleo.pasarAAtenea(t.sesion) } }
    }
}
