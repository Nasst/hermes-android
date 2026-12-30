package ar.casa.olimpo

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*

sealed interface Bloque {
    data class Parrafo(val t: String) : Bloque
    data class Titulo(val t: String, val nivel: Int) : Bloque
    data class Punto(val t: String, val marca: String, val sangria: Int) : Bloque
    data class Codigo(val t: String) : Bloque
    data class Cita(val t: String) : Bloque
    data class Tabla(val filas: List<List<String>>) : Bloque
    data object Raya : Bloque
}

/** El Markdown que usan los modelos, ni más ni menos. */
object Markdown {
    private val PUNTO = Regex("""^(\s*)([-*+]|\d{1,3}[.)])\s+(.*)$""")
    private val TITULO = Regex("""^(#{1,6})\s+(.*?)\s*#*$""")
    private val RAYA = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
    private val SEPARADOR = Regex("""^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$""")

    private fun celdas(l: String) = l.trim().removePrefix("|").removeSuffix("|").split(Regex("""(?<!\\)\|""")).map { it.trim().replace("\\|", "|") }

    fun bloques(texto: String): List<Bloque> {
        val out = mutableListOf<Bloque>(); val par = mutableListOf<String>()
        fun cerrar() { if (par.isNotEmpty()) { out += Bloque.Parrafo(par.joinToString("\n")); par.clear() } }
        val ls = texto.lines(); var i = 0
        while (i < ls.size) {
            val l = ls[i]
            val t = l.trimStart()
            when {
                t.startsWith("```") -> {
                    cerrar(); val c = mutableListOf<String>(); i++
                    while (i < ls.size && !ls[i].trimStart().startsWith("```")) c += ls[i++]
                    out += Bloque.Codigo(c.joinToString("\n"))
                }
                l.isBlank() -> cerrar()
                RAYA.matches(l) -> { cerrar(); out += Bloque.Raya }
                TITULO.matches(l) -> { cerrar(); TITULO.find(l)!!.let { out += Bloque.Titulo(it.groupValues[2], it.groupValues[1].length) } }
                PUNTO.matches(l) -> { cerrar(); PUNTO.find(l)!!.let { out += Bloque.Punto(it.groupValues[3], if (it.groupValues[2][0].isDigit()) it.groupValues[2] else "•", it.groupValues[1].replace("\t", "  ").length / 2) } }
                t.startsWith(">") -> {
                    cerrar(); val c = mutableListOf<String>()
                    while (i < ls.size && ls[i].trimStart().startsWith(">")) c += ls[i++].trimStart().removePrefix(">").removePrefix(" ")
                    out += Bloque.Cita(c.joinToString("\n")); i--
                }
                '|' in l && i + 1 < ls.size && '-' in ls[i + 1] && '|' in ls[i + 1] && SEPARADOR.matches(ls[i + 1]) -> {
                    cerrar(); val f = mutableListOf(celdas(l)); i += 2
                    while (i < ls.size && '|' in ls[i]) f += celdas(ls[i++])
                    out += Bloque.Tabla(f); i--
                }
                // Continuación de un punto de la lista.
                par.isEmpty() && l.startsWith("  ") && out.lastOrNull() is Bloque.Punto && ls[i - 1].isNotBlank() -> (out.removeLast() as Bloque.Punto).let { out += it.copy(t = it.t + "\n" + t) }
                else -> par += l
            }
            i++
        }
        cerrar(); return out
    }

    private val EN_LINEA = Regex("""`([^`\n]+)`|\*\*(.+?)\*\*|__(.+?)__|~~(.+?)~~|(?<![\w*])\*(?!\s)([^*\n]+?)(?<!\s)\*(?![\w*])|(?<!\w)_(?!\s)([^_\n]+?)(?<!\s)_(?!\w)|\[([^]\n]+)]\((https?://[^)\s]+)\)|(https?://[^\s<>)\]]*[^\s<>)\].,;:!?])""")

    fun enLinea(t: String, link: SpanStyle, codigo: SpanStyle): AnnotatedString = buildAnnotatedString {
        fun poner(s: String) {
            var p = 0
            for (m in EN_LINEA.findAll(s)) {
                append(s.substring(p, m.range.first)); p = m.range.last + 1
                val g = m.groupValues
                when {
                    g[1].isNotEmpty() -> withStyle(codigo) { append(g[1]) }
                    g[2].isNotEmpty() || g[3].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight(600))) { poner(g[2] + g[3]) }
                    g[4].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { poner(g[4]) }
                    g[5].isNotEmpty() || g[6].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { poner(g[5] + g[6]) }
                    g[8].isNotEmpty() -> withLink(LinkAnnotation.Url(g[8], TextLinkStyles(link))) { append(g[7]) }
                    else -> withLink(LinkAnnotation.Url(g[9], TextLinkStyles(link))) { append(g[9]) }
                }
            }
            append(s.substring(p))
        }
        poner(t)
    }

    /** Para los avisos: sin marcas. */
    fun plano(t: String) = bloques(t).joinToString("\n") { b ->
        when (b) {
            is Bloque.Parrafo -> b.t; is Bloque.Titulo -> b.t; is Bloque.Punto -> "${b.marca} ${b.t}"; is Bloque.Codigo -> b.t; is Bloque.Cita -> b.t
            is Bloque.Tabla -> b.filas.joinToString("\n") { it.joinToString(" · ") }; Bloque.Raya -> ""
        }
    }.let { enLinea(it, SpanStyle(), SpanStyle()).text }
}

@Composable
private fun Rico(t: String, m: Modifier = Modifier, tam: Double = 16.5, peso: Int = 400) {
    val c = col
    val s = remember(t, c) { Markdown.enLinea(t, SpanStyle(color = c.acc, textDecoration = TextDecoration.Underline), SpanStyle(fontFamily = FontFamily.Monospace, background = c.soft, fontSize = (tam * .9).sp)) }
    Text(s, m, fontSize = tam.sp, lineHeight = (tam * 1.5).sp, fontWeight = FontWeight(peso))
}

@Composable
fun MarkdownVista(texto: String) {
    val bs = remember(texto) { Markdown.bloques(texto) }
    val c = col
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        bs.forEach { b ->
            when (b) {
                is Bloque.Parrafo -> Rico(b.t)
                is Bloque.Titulo -> Rico(b.t, Modifier.padding(top = 4.dp), if (b.nivel == 1) 21.0 else if (b.nivel == 2) 19.0 else 17.0, 600)
                is Bloque.Punto -> Row(Modifier.padding(start = (b.sangria * 16).dp)) {
                    Txt(b.marca, Modifier.widthIn(min = 22.dp).padding(end = 6.dp), color = c.mut, alto = 1.5); Rico(b.t, Modifier.weight(1f))
                }
                is Bloque.Codigo -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.soft).horizontalScroll(rememberScrollState()).padding(14.dp)) {
                    Text(b.t, fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp)
                }
                is Bloque.Cita -> Row(Modifier.height(IntrinsicSize.Min)) { Box(Modifier.width(3.dp).fillMaxHeight().background(c.line)); Rico(b.t, Modifier.padding(start = 12.dp), 16.0) }
                is Bloque.Tabla -> Tabla(b)
                Bloque.Raya -> Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            }
        }
    }
}

@Composable
private fun Tabla(b: Bloque.Tabla) {
    val c = col
    val n = b.filas.maxOf { it.size }
    Row(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, c.line, RoundedCornerShape(12.dp)).padding(vertical = 4.dp)) {
        repeat(n) { k -> Column(Modifier.width(IntrinsicSize.Max)) { b.filas.forEachIndexed { i, f ->
            Rico(f.getOrElse(k) { "" }.replace("<br>", " "), Modifier.padding(horizontal = 12.dp, vertical = 7.dp).widthIn(min = 40.dp), 15.0, if (i == 0) 600 else 400)
        } } }
    }
}
