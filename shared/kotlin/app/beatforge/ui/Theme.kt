package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Gestaltung: Die Oberfläche selbst ist neutral (Graphit und warmes Weiß). Farbe bedeutet immer „Spur“:
 * Bausteine, Noten, Regler und Pegel einer Spur tragen überall dieselbe Farbe. Glutrot gehört nur
 * dem Abspielzeiger und der Aufnahme.
 */
object C {
    val bg = Color(0xFF111317)
    val panel = Color(0xFF191C22)
    val raised = Color(0xFF23272F)
    val high = Color(0xFF303641)
    val line = Color(0xFF2B303A)
    val text = Color(0xFFF1EEE8)
    val dim = Color(0xFF9DA4B1)
    val faint = Color(0xFF69717F)
    val glow = Color(0xFFFF5B36)
    val ink = Color(0xFF14161A)
    val tracks = listOf(
        Color(0xFFF2AE3D), Color(0xFF3DBDB2), Color(0xFF9A86F5), Color(0xFFF26B85), Color(0xFF82C95C),
        Color(0xFF62A5F2), Color(0xFFDE88E6), Color(0xFFCFBE55), Color(0xFF5FD0A4), Color(0xFFDD8E62)
    )
    fun track(i: Int) = tracks[Math.floorMod(i, tracks.size)]
    /** Spurfarbe als Fläche: gedämpft, damit Schrift darauf lesbar bleibt. */
    fun deep(c: Color, f: Float = 0.72f) = lerp(c, panel, f)
}

val LocalFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
fun BeatForgeTheme(font: FontFamily, content: @Composable () -> Unit) = CompositionLocalProvider(LocalFont provides font, content = content)

/** Text der Oberfläche. Ziffern haben feste Breite, damit Werte beim Drehen nicht springen. */
@Composable
fun T(
    text: String, modifier: Modifier = Modifier, size: Int = 14, color: Color = C.text, weight: Int = 500,
    lines: Int = 1, align: TextAlign = TextAlign.Start, height: Float = 0f
) = BasicText(text, modifier, TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight(weight), fontFamily = LocalFont.current, textAlign = align, fontFeatureSettings = "tnum", lineHeight = (if (height > 0) height.sp else (size * 1.28f).sp)), maxLines = lines, overflow = TextOverflow.Ellipsis)

enum class Ic { PLAY, STOP, REC, LOOP, START, UNDO, REDO, MENU, PLUS, MINUS, CLOSE, MORE, DICE, KEYS, SPLIT, COPY, TRASH, EDIT, UP, DOWN, LEFT, RIGHT, EXPORT, WAVE, SHUFFLE, EXPAND, SHRINK, CHECK, MIC, CURVE }

/** Selbst gezeichnete Symbole im Stil der Oberfläche: eckig, 2 dp stark. */
@Composable
fun Icon(ic: Ic, color: Color = C.text, size: Dp = 18.dp) = Canvas(Modifier.size(size)) { icon(ic, color) }

fun DrawScope.icon(ic: Ic, c: Color) {
    val w = size.width; val h = size.height; val s = w * 0.11f; val st = Stroke(s, cap = StrokeCap.Square)
    fun l(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, Offset(x1 * w, y1 * h), Offset(x2 * w, y2 * h), s, StrokeCap.Square)
    fun poly(vararg p: Float) { val q = Path(); q.moveTo(p[0] * w, p[1] * h); var i = 2; while (i < p.size) { q.lineTo(p[i] * w, p[i + 1] * h); i += 2 }; q.close(); drawPath(q, c) }
    fun box(x: Float, y: Float, ww: Float, hh: Float, fill: Boolean = false) { if (fill) drawRect(c, Offset(x * w, y * h), Size(ww * w, hh * h)) else drawRect(c, Offset(x * w, y * h), Size(ww * w, hh * h), style = st) }
    when (ic) {
        Ic.PLAY -> poly(0.2f, 0.1f, 0.9f, 0.5f, 0.2f, 0.9f)
        Ic.STOP -> box(0.18f, 0.18f, 0.64f, 0.64f, true)
        Ic.REC -> drawCircle(c, w * 0.34f)
        Ic.LOOP -> { l(0.12f, 0.3f, 0.7f, 0.3f); l(0.12f, 0.3f, 0.12f, 0.56f); poly(0.66f, 0.1f, 0.94f, 0.3f, 0.66f, 0.5f); l(0.3f, 0.74f, 0.88f, 0.74f); l(0.88f, 0.74f, 0.88f, 0.5f); poly(0.34f, 0.54f, 0.06f, 0.74f, 0.34f, 0.94f) }
        Ic.START -> { box(0.14f, 0.14f, 0.12f, 0.72f, true); poly(0.88f, 0.12f, 0.88f, 0.88f, 0.34f, 0.5f) }
        Ic.UNDO -> { poly(0.4f, 0.08f, 0.4f, 0.56f, 0.06f, 0.32f); l(0.36f, 0.32f, 0.86f, 0.32f); l(0.86f, 0.32f, 0.86f, 0.82f); l(0.86f, 0.82f, 0.3f, 0.82f) }
        Ic.REDO -> { poly(0.6f, 0.08f, 0.6f, 0.56f, 0.94f, 0.32f); l(0.64f, 0.32f, 0.14f, 0.32f); l(0.14f, 0.32f, 0.14f, 0.82f); l(0.14f, 0.82f, 0.7f, 0.82f) }
        Ic.MENU -> { l(0.12f, 0.24f, 0.88f, 0.24f); l(0.12f, 0.5f, 0.88f, 0.5f); l(0.12f, 0.76f, 0.88f, 0.76f) }
        Ic.PLUS -> { l(0.5f, 0.14f, 0.5f, 0.86f); l(0.14f, 0.5f, 0.86f, 0.5f) }
        Ic.MINUS -> l(0.14f, 0.5f, 0.86f, 0.5f)
        Ic.CLOSE -> { l(0.2f, 0.2f, 0.8f, 0.8f); l(0.8f, 0.2f, 0.2f, 0.8f) }
        Ic.MORE -> { for (x in floatArrayOf(0.1f, 0.42f, 0.74f)) box(x, 0.42f, 0.17f, 0.17f, true) }
        Ic.DICE -> { box(0.12f, 0.12f, 0.76f, 0.76f); for ((x, y) in listOf(0.3f to 0.3f, 0.57f to 0.3f, 0.3f to 0.57f, 0.57f to 0.57f)) box(x, y, 0.14f, 0.14f, true) }
        Ic.KEYS -> { box(0.08f, 0.16f, 0.84f, 0.68f); l(0.36f, 0.5f, 0.36f, 0.84f); l(0.64f, 0.5f, 0.64f, 0.84f); box(0.28f, 0.16f, 0.16f, 0.36f, true); box(0.56f, 0.16f, 0.16f, 0.36f, true) }
        Ic.SPLIT -> { box(0.06f, 0.26f, 0.32f, 0.48f); box(0.62f, 0.26f, 0.32f, 0.48f); l(0.5f, 0.06f, 0.5f, 0.94f) }
        Ic.COPY -> { box(0.1f, 0.28f, 0.56f, 0.62f); l(0.34f, 0.1f, 0.9f, 0.1f); l(0.9f, 0.1f, 0.9f, 0.7f) }
        Ic.TRASH -> { l(0.1f, 0.24f, 0.9f, 0.24f); l(0.38f, 0.08f, 0.62f, 0.08f); l(0.22f, 0.24f, 0.28f, 0.9f); l(0.28f, 0.9f, 0.72f, 0.9f); l(0.72f, 0.9f, 0.78f, 0.24f) }
        Ic.EDIT -> { poly(0.1f, 0.9f, 0.16f, 0.64f, 0.66f, 0.14f, 0.86f, 0.34f, 0.36f, 0.84f) }
        Ic.UP -> { l(0.18f, 0.66f, 0.5f, 0.34f); l(0.5f, 0.34f, 0.82f, 0.66f) }
        Ic.DOWN -> { l(0.18f, 0.36f, 0.5f, 0.68f); l(0.5f, 0.68f, 0.82f, 0.36f) }
        Ic.LEFT -> { l(0.64f, 0.18f, 0.32f, 0.5f); l(0.32f, 0.5f, 0.64f, 0.82f) }
        Ic.RIGHT -> { l(0.36f, 0.18f, 0.68f, 0.5f); l(0.68f, 0.5f, 0.36f, 0.82f) }
        Ic.EXPORT -> { l(0.5f, 0.1f, 0.5f, 0.6f); poly(0.26f, 0.34f, 0.5f, 0.06f, 0.74f, 0.34f); l(0.12f, 0.6f, 0.12f, 0.88f); l(0.12f, 0.88f, 0.88f, 0.88f); l(0.88f, 0.88f, 0.88f, 0.6f) }
        Ic.WAVE -> { for ((i, v) in floatArrayOf(0.2f, 0.5f, 0.84f, 0.4f, 0.64f, 0.24f).withIndex()) l(0.1f + i * 0.16f, 0.5f - v / 2, 0.1f + i * 0.16f, 0.5f + v / 2) }
        Ic.SHUFFLE -> { l(0.08f, 0.26f, 0.3f, 0.26f); l(0.3f, 0.26f, 0.62f, 0.74f); l(0.62f, 0.74f, 0.74f, 0.74f); l(0.08f, 0.74f, 0.3f, 0.74f); l(0.3f, 0.74f, 0.62f, 0.26f); l(0.62f, 0.26f, 0.74f, 0.26f); poly(0.72f, 0.1f, 0.96f, 0.26f, 0.72f, 0.42f); poly(0.72f, 0.58f, 0.96f, 0.74f, 0.72f, 0.9f) }
        Ic.EXPAND -> { l(0.14f, 0.4f, 0.14f, 0.14f); l(0.14f, 0.14f, 0.4f, 0.14f); l(0.6f, 0.86f, 0.86f, 0.86f); l(0.86f, 0.86f, 0.86f, 0.6f); l(0.14f, 0.14f, 0.4f, 0.4f); l(0.86f, 0.86f, 0.6f, 0.6f) }
        Ic.SHRINK -> { l(0.42f, 0.14f, 0.42f, 0.42f); l(0.42f, 0.42f, 0.14f, 0.42f); l(0.58f, 0.86f, 0.58f, 0.58f); l(0.58f, 0.58f, 0.86f, 0.58f) }
        Ic.CHECK -> { l(0.14f, 0.52f, 0.4f, 0.78f); l(0.4f, 0.78f, 0.88f, 0.24f) }
        Ic.MIC -> { box(0.36f, 0.08f, 0.28f, 0.48f, true); l(0.18f, 0.46f, 0.18f, 0.7f); l(0.18f, 0.7f, 0.82f, 0.7f); l(0.82f, 0.7f, 0.82f, 0.46f); l(0.5f, 0.7f, 0.5f, 0.92f) }
        Ic.CURVE -> { l(0.08f, 0.8f, 0.34f, 0.3f); l(0.34f, 0.3f, 0.62f, 0.62f); l(0.62f, 0.62f, 0.92f, 0.14f) }
    }
}
