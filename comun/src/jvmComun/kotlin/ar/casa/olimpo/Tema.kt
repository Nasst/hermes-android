package ar.casa.olimpo

import ar.casa.olimpo.recursos.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import org.jetbrains.compose.resources.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class Paleta(
    val bg: Color,
    val ink: Color,
    val mut: Color,
    val line: Color,
    val soft: Color,
    val sheet: Color,
    val acc: Color,
    val onacc: Color,
    val warn: Color,
    val danger: Color,
    val ok: Color,
    /** El color de Teseo. El de Atenea es [acc]. */
    val teseo: Color,
    val onteseo: Color,
)

private fun h(v: Long) = Color(0xFF000000 or v)

val OscuroOlimpo = Paleta(
    bg = h(0x0E1116),
    ink = h(0xE6E8EB),
    mut = h(0x9AA4B2),
    line = h(0x2A3038),
    soft = h(0x151A21),
    sheet = h(0x171C24),
    acc = h(0xFBBF24),
    onacc = h(0x1A1300),
    warn = h(0xFBBF24),
    danger = h(0xF87171),
    ok = h(0x4ADE80),
    teseo = h(0x6BB8FF),
    onteseo = h(0x04192C),
)

val LocalPaleta = staticCompositionLocalOf { OscuroOlimpo }
val col: Paleta @Composable get() = LocalPaleta.current

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
private fun fig(p: Int) = Font(Res.font.figtree, FontWeight(p), variationSettings = FontVariation.Settings(FontVariation.weight(p)))

private val LocalFigtree = staticCompositionLocalOf<FontFamily> { FontFamily.Default }
val Figtree: FontFamily @Composable get() = LocalFigtree.current

@Composable
fun TemaOlimpo(contenido: @Composable () -> Unit) {
    val p = OscuroOlimpo
    val esquema = darkColorScheme().copy(
        primary = p.acc,
        onPrimary = p.onacc,
        background = p.bg,
        surface = p.sheet,
        onSurface = p.ink,
        onBackground = p.ink,
        surfaceContainerLow = p.sheet,
        surfaceContainerHigh = p.sheet,
        onSurfaceVariant = p.mut,
        outline = p.line,
        surfaceVariant = p.soft,
        error = p.danger,
    )
    MaterialTheme(esquema) {
        val figtree = FontFamily(fig(400), fig(500), fig(600), fig(700))
        CompositionLocalProvider(LocalPaleta provides p, LocalContentColor provides p.ink, LocalFigtree provides figtree) {
            androidx.compose.material3.ProvideTextStyle(
                TextStyle(fontFamily = Figtree, fontSize = 16.sp, lineHeight = 23.sp, color = p.ink),
                contenido,
            )
        }
    }
}

@Composable
fun Txt(
    t: String,
    m: Modifier = Modifier,
    tam: Double = 16.0,
    peso: Int = 400,
    color: Color = col.ink,
    lineas: Int = Int.MAX_VALUE,
    alto: Double = 1.35,
) = Text(t, m, color = color, fontSize = tam.sp, fontWeight = FontWeight(peso), lineHeight = (tam * alto).sp,
    maxLines = lineas, overflow = TextOverflow.Ellipsis, fontFamily = Figtree)

private val memoriaIconos = HashMap<String, ImageVector>()
fun iconoTrazo(d: String, grosor: Float = 1.8f): ImageVector = memoriaIconos.getOrPut("$d$grosor") {
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(addPathNodes(d), stroke = SolidColor(Color.White), strokeLineWidth = grosor,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round)
        .build()
}

object Ic {
    /** Atenea: el dibujo de Olimpo. */
    const val atenea = "M12 2.6L20.2 7.3V16.7L12 21.4 3.8 16.7V7.3ZM12 6.1V17.9M7.3 9.7H16.7M7.3 14.3H16.7M9.1 17.9L12 21.4 14.9 17.9"
    /** Teseo: el ovillo de hilo. */
    const val hilo = "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM5.2 8c4 0 8.5 3 9.8 8M7.5 5c4.5 .6 8.6 4 9.8 7.5M4.2 12c3 .2 5.5 2 6.8 5.8M13 17.7c1.5 2.3 4 2.8 7 2.3"
    const val enviar = "M12 19V5M6 11l6-6 6 6"
    const val mic = "M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"
    const val chat = "M4 5h16v11H10l-4 4v-4H4z"
    const val volver = "M15 5l-7 7 7 7"
    const val ajustes = "M4 7h8M16 7h4M4 17h4M12 17h8M14 4.5v5M8 14.5v5"
    const val refrescar = "M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7"
    const val alerta = "M12 4L3 20h18zM12 10v5M12 17.5v.2"
    const val reloj = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 7v5l3 2"
    const val candado = "M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3"
    const val mas = "M12 5v14M5 12h14"
    const val lista = "M4 7h16M4 12h16M4 17h10"
    const val puntos = "M12 5.5v.2M12 12v.2M12 18.5v.2"
    const val nota = "M6 3h8l4 4v14H6zM9.5 12h5M9.5 16h5"
    const val chevron = "M9 6l6 6-6 6"
    const val abajo = "M6 9l6 6 6-6"
    const val arriba = "M6 15l6-6 6 6"
    const val check = "M5 12.5l4.5 4.5L19 7.5"
    const val x = "M6 6l12 12M18 6L6 18"
    const val rayo = "M13 2L4 14h7l-1 8 9-12h-7z"
    const val clip = "M19 11l-7.6 7.6a4.6 4.6 0 0 1-6.5-6.5l8-8a3.1 3.1 0 0 1 4.4 4.4l-7.9 7.9a1.5 1.5 0 0 1-2.2-2.2l7-7"
    const val bajar = "M12 4v11M7 10.5l5 5 5-5M5 20h14"
    const val compartir = "M12 15V4M7.5 8L12 3.5 16.5 8M6 12H5v8.5h14V12h-1"
    const val parar = "M8 8h8v8H8z"
    const val bandera = "M6 21V4h12l-3 4.5L18 13H6"
    const val escudo = "M12 3l7.5 3v5.5c0 4.5-3 8-7.5 9.5-4.5-1.5-7.5-5-7.5-9.5V6z"
}

@Composable
fun Icono(d: String, tam: Dp = 24.dp, color: Color = col.ink, grosor: Float = 1.8f, desc: String? = null) =
    Icon(iconoTrazo(d, grosor), desc, Modifier.size(tam), color)

@Composable
fun BotonIcono(d: String, etiqueta: String, m: Modifier = Modifier, color: Color = col.ink, tam: Dp = 44.dp, dibujo: Dp = 22.dp, toque: () -> Unit) =
    Box(
        m.size(tam).clip(RoundedCornerShape(50)).clickable(onClick = toque)
            .semantics { contentDescription = etiqueta; role = Role.Button },
        Alignment.Center,
    ) { Icono(d, dibujo, color) }

@Composable
fun BotonGrande(
    t: String,
    m: Modifier = Modifier,
    principal: Boolean = true,
    activo: Boolean = true,
    icono: String? = null,
    colorFondo: Color? = null,
    toque: () -> Unit,
) {
    val c = col
    val forma = RoundedCornerShape(18.dp)
    val fondo = colorFondo ?: if (principal) c.acc else c.soft
    val texto = if (principal && colorFondo == null) c.onacc else c.ink
    Row(
        m.alpha(if (activo) 1f else 0.45f).height(52.dp).clip(forma)
            .then(if (principal && colorFondo == null) Modifier else Modifier.border(1.dp, c.line, forma))
            .background(fondo)
            .clickable(enabled = activo, role = Role.Button, onClick = toque),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        if (icono != null) { Icono(icono, 20.dp, texto, 2f); Spacer(Modifier.width(8.dp)) }
        Txt(t, tam = 16.5, peso = 600, color = texto, lineas = 1)
    }
}

@Composable
fun Chip(t: String, color: Color = col.mut, fondo: Color = col.soft, m: Modifier = Modifier) =
    Box(
        m.clip(RoundedCornerShape(10.dp)).background(fondo).border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) { Txt(t, tam = 12.5, peso = 600, color = color, lineas = 1) }

@Composable
fun Caja(m: Modifier = Modifier, fondo: Color = col.sheet, borde: Color = col.line, contenido: @Composable ColumnScope.() -> Unit) =
    Column(
        m.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(fondo).border(1.dp, borde, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = contenido,
    )
