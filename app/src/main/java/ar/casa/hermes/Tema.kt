package ar.casa.hermes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

class Paleta(val bg: Color, val ink: Color, val mut: Color, val line: Color, val soft: Color, val user: Color, val acc: Color, val onacc: Color, val warn: Color, val sheet: Color)

private fun h(v: Long) = Color(0xFF000000 or v)
val Oscuro = Paleta(h(0x151114), h(0xf5eef2), h(0xb5a6ae), h(0x3a2e35), h(0x231c20), h(0x4a2438), h(0xffa9cf), h(0x3d0a24), h(0xffc46b), h(0x1d171b))
val Claro = Paleta(h(0xffffff), h(0x1c1418), h(0x6b5a63), h(0xeadfe4), h(0xf8f0f4), h(0xfbdce9), h(0xb01763), h(0xffffff), h(0x8a4b00), h(0xffffff))
val LocalPaleta = staticCompositionLocalOf { Oscuro }
val col: Paleta @Composable get() = LocalPaleta.current

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun fig(p: Int) = Font(R.font.figtree, FontWeight(p), variationSettings = FontVariation.Settings(FontVariation.weight(p)))
val Figtree = FontFamily(fig(400), fig(500), fig(600), fig(700))

@Composable
fun Tema(oscuro: Boolean, c: @Composable () -> Unit) {
    val p = if (oscuro) Oscuro else Claro
    val e = (if (oscuro) darkColorScheme() else lightColorScheme()).copy(primary = p.acc, onPrimary = p.onacc, background = p.bg, surface = p.bg, onSurface = p.ink, onBackground = p.ink,
        surfaceContainerLow = p.sheet, surfaceContainerHigh = p.sheet, onSurfaceVariant = p.mut, outline = p.mut, surfaceVariant = p.soft, surfaceContainerHighest = p.soft, inverseSurface = p.ink, inverseOnSurface = p.bg)
    MaterialTheme(e) { CompositionLocalProvider(LocalPaleta provides p, LocalContentColor provides p.ink,
        LocalTextStyle provides TextStyle(fontFamily = Figtree, fontSize = 16.5.sp, lineHeight = 24.sp, color = p.ink), content = c) }
}

private val memoria = HashMap<String, ImageVector>()
fun icono(d: String, grosor: Float = 1.8f): ImageVector = memoria.getOrPut("$d$grosor") {
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(addPathNodes(d), stroke = SolidColor(Color.White), strokeLineWidth = grosor, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
}

object Ic {
    const val menu = "M4 7h16M4 12h11M4 17h16"; const val mas = "M12 5v14M5 12h14"
    const val mic = "M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"
    const val sube = "M12 19V5M6 11l6-6 6 6"; const val abajo = "M6 9l6 6 6-6"; const val arriba = "M6 15l6-6 6 6"; const val x = "M6 6l12 12M18 6L6 18"
    const val lupa = "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM16 16l4.5 4.5"
    const val camara = "M4 8h3l2-3h6l2 3h3v11H4zM12 10a3.2 3.2 0 1 0 0 6.4 3.2 3.2 0 0 0 0-6.4z"
    const val foto = "M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4M15.5 8.5v.1"; const val archivo = "M6 3h8l4 4v14H6zM14 3v4h4"
    const val check = "M5 12.5l4.5 4.5L19 7.5"; const val ajustes = "M4 7h9M17 7h3M4 17h3M11 17h9M15 4.5v5M9 14.5v5"; const val volver = "M15 5l-7 7 7 7"
    const val mover = "M5 9h14M5 15h14"; const val escudo = "M12 3l7.5 3v5.5c0 4.5-3 8-7.5 9.5-4.5-1.5-7.5-5-7.5-9.5V6z"
    const val grilla = "M5 5h5.5v5.5H5zM13.5 5H19v5.5h-5.5zM5 13.5h5.5V19H5zM13.5 13.5H19V19h-5.5z"
}

@Composable
fun Icono(d: String, tam: Dp = 24.dp, color: Color = col.ink, grosor: Float = 1.8f, desc: String? = null) = Icon(icono(d, grosor), desc, Modifier.size(tam), color)

@Composable
fun Txt(t: String, m: Modifier = Modifier, tam: Double = 16.5, peso: Int = 400, color: Color = col.ink, lineas: Int = Int.MAX_VALUE, alto: Double = 1.42) =
    Text(t, m, color, fontSize = tam.sp, fontWeight = FontWeight(peso), lineHeight = (tam * alto).sp, maxLines = lineas, overflow = TextOverflow.Ellipsis)

@Composable
fun BotonIcono(d: String, etiqueta: String, m: Modifier = Modifier, fondo: Color = Color.Transparent, color: Color = col.ink, tam: Dp = 48.dp, activo: Boolean = true, grosor: Float = 1.8f, toque: () -> Unit) =
    Box(m.size(tam).clip(RoundedCornerShape(50)).background(fondo).clickable(activo, onClick = toque).semantics { contentDescription = etiqueta; role = Role.Button }, Alignment.Center) { Icono(d, color = color, grosor = grosor) }

@Composable
fun BotonGrande(t: String, m: Modifier = Modifier, principal: Boolean = true, activo: Boolean = true, icono: String? = null, toque: () -> Unit) {
    val c = col
    val forma = RoundedCornerShape(27.dp)
    Row(m.alfa(activo).height(54.dp).clip(forma).background(if (principal) c.acc else c.bg).then(if (principal) Modifier else Modifier.borde(c.line, forma))
        .clickable(activo, role = Role.Button, onClick = toque), Arrangement.Center, Alignment.CenterVertically) {
        val x = if (principal) c.onacc else c.ink
        if (icono != null) { Icono(icono, 22.dp, x, 2.2f); Spacer(Modifier.width(8.dp)) }
        Txt(t, tam = 17.0, peso = 600, color = x, lineas = 1)
    }
}

fun Modifier.borde(c: Color, f: Shape, g: Dp = 1.dp) = border(g, c, f)
fun Modifier.alfa(activo: Boolean) = if (activo) this else alpha(.5f)

@Composable
fun Ficha(t: String, m: Modifier = Modifier, toque: () -> Unit) =
    Box(m.height(46.dp).clip(RoundedCornerShape(23.dp)).background(col.soft).clickable(role = Role.Button, onClick = toque).padding(horizontal = 17.dp), Alignment.Center) { Txt(t, tam = 16.0, peso = 500, lineas = 1) }
