package app.beatforge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val Corner = RoundedCornerShape(3.dp)

/** Antippen mit klarer, sofortiger Rückmeldung (kein Aufblitzen nach dem Loslassen). */
@Composable
fun Modifier.tap(enabled: Boolean = true, onLong: (() -> Unit)? = null, onTap: () -> Unit): Modifier {
    val t by rememberUpdatedState(onTap); val lo by rememberUpdatedState(onLong)
    var down by remember { mutableStateOf(false) }
    return this.drawBehind { if (down) drawRect(Color.White.copy(alpha = 0.10f)) }.pointerInput(enabled, onLong != null) {
        if (enabled) detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }, onLongPress = if (onLong != null) ({ lo?.invoke() }) else null, onTap = { t() })
    }
}

/** Schaltfläche: Beschriftung und/oder Symbol. on = eingeschaltet bzw. wichtigste Aktion. */
@Composable
fun Btn(
    label: String?, modifier: Modifier = Modifier, icon: Ic? = null, on: Boolean = false, color: Color = C.text, enabled: Boolean = true,
    height: Dp = 40.dp, quiet: Boolean = false, desc: String = label ?: "", onLong: (() -> Unit)? = null, onTap: () -> Unit
) {
    // farbige Schrift nur für Aufnahme und Löschen; sonst bedeutet Farbe „ausgewählt“
    val fg = if (on) C.ink else if (color == C.glow) color else C.text
    Row(
        modifier.height(height).clip(Corner).background(if (on) color else if (quiet) Color.Transparent else C.raised).alpha(if (enabled) 1f else 0.38f)
            .semantics { contentDescription = desc }.tap(enabled, onLong, onTap).padding(horizontal = if (label == null) 11.dp else 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, fg, if (label == null) 18.dp else 15.dp)
        if (icon != null && label != null) Spacer(Modifier.width(7.dp))
        if (label != null) T(label, size = 14, color = fg, weight = if (on) 600 else 500)
    }
}

/** Auswahl aus wenigen Möglichkeiten, nebeneinander in einem Rahmen. */
@Composable
fun Seg(options: List<String>, selected: Int, modifier: Modifier = Modifier, color: Color = C.text, height: Dp = 38.dp, fill: Boolean = true, onPick: (Int) -> Unit) {
    Row(modifier.height(height).clip(Corner).background(C.raised)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box((if (fill) Modifier.weight(1f) else Modifier).fillMaxHeight().padding(2.dp).clip(Corner).background(if (on) color else Color.Transparent).tap { onPick(i) }.padding(horizontal = if (fill) 4.dp else 11.dp), contentAlignment = Alignment.Center) {
                T(o, size = 13, color = if (on) C.ink else C.dim, weight = if (on) 600 else 500)
            }
        }
    }
}

/**
 * Wertfeld – das eine Bedienelement für alle Regler: waagerecht wischen ändert den Wert,
 * Doppeltipp stellt die Vorgabe wieder her. Ausgeschaltete Plugins lassen sich antippen.
 */
@Composable
fun Value(
    label: String, value: Float, min: Float, max: Float, text: String, color: Color, modifier: Modifier = Modifier,
    default: Float = min, log: Boolean = false, center: Boolean = false, off: Boolean = false, height: Dp = 52.dp,
    onTap: (() -> Unit)? = null, onStart: () -> Unit, onChange: (Float) -> Unit
) {
    fun norm(v: Float) = (if (log) (Math.log((v / min).toDouble()) / Math.log((max / min).toDouble())).toFloat() else (v - min) / (max - min)).coerceIn(0f, 1f)
    fun real(x: Float) = if (log) (min * Math.pow((max / min).toDouble(), x.toDouble())).toFloat() else min + (max - min) * x
    val cur by rememberUpdatedState(value); val start by rememberUpdatedState(onStart); val change by rememberUpdatedState(onChange); val tapped by rememberUpdatedState(onTap)
    val x = norm(value)
    var held by remember { mutableStateOf(false) }
    Box(
        modifier.height(height).clip(Corner).background(C.raised)
            .drawBehind {
                if (!off) {
                    val a = if (center) 0.5f else 0f
                    val l = minOf(a, x) * size.width; val r = maxOf(a, x) * size.width
                    drawRect(color.copy(alpha = if (held) 0.34f else 0.2f), Offset(l, 0f), Size(r - l, size.height))
                    val bar = 4.dp.toPx(); drawRect(color, Offset(l, size.height - bar), Size(Math.max(r - l, 0f), bar))
                    val w = 4.dp.toPx(); drawRect(if (held) C.text else color, Offset((x * size.width - w / 2).coerceIn(0f, size.width - w), size.height - bar * 2), Size(w, bar * 2))
                }
            }
            .semantics { contentDescription = label }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { start(); change(default) }, onTap = { tapped?.invoke() }) }
            .pointerInput(min, max, log) {
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    var v = norm(cur)
                    val s = awaitHorizontalTouchSlopOrCancellation(d.id) { c, _ -> c.consume() }
                    if (s != null) {
                        held = true; start()
                        while (true) {
                            val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break
                            if (!c.pressed) break
                            val dx = c.positionChange().x
                            if (dx != 0f) { v = (v + dx / size.width.coerceAtLeast(1) * 1.05f).coerceIn(0f, 1f); change(real(v)); c.consume() }
                        }
                        held = false
                    }
                }
            }.padding(start = 9.dp, end = 5.dp, top = if (label.isEmpty()) 2.dp else 4.dp, bottom = if (label.isEmpty()) 9.dp else 8.dp)
    ) {
        if (label.isNotEmpty()) T(label, Modifier.align(Alignment.TopStart), size = 12, color = if (off) C.faint else C.dim, weight = 500)
        T(text, Modifier.align(Alignment.BottomStart), size = if (label.isEmpty()) 12 else 15, color = if (off) C.faint else C.text, weight = 600)
    }
}

typealias Cell = @Composable (Modifier) -> Unit
fun cell(f: Cell): Cell = f

/** Gleich breite Felder, so viele nebeneinander wie hineinpassen. */
@Composable
fun Tiles(min: Dp, items: List<Cell>, modifier: Modifier = Modifier, gap: Dp = 6.dp) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val n = ((maxWidth + gap) / (min + gap)).toInt().coerceIn(1, items.size.coerceAtLeast(1))
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(n)) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (i in row) i(Modifier.weight(1f))
            repeat(n - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** Zusammengehöriger Block mit Überschrift. */
@Composable
fun Panel(title: String, modifier: Modifier = Modifier, side: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(Corner).background(C.panel).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        T(title, Modifier.weight(1f), size = 15, weight = 600); side?.invoke(this)
    }
    content()
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = T(text, modifier, size = 13, color = C.dim, lines = 12, weight = 400)

/** Waagerecht rollende Werkzeugleiste. */
@Composable
fun Strip(modifier: Modifier = Modifier, gap: Dp = 6.dp, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically, content = content)

/** Auswahlfeld, das eine Liste öffnet. Flach (Werkzeugleiste) steht alles in einer Zeile. */
@Composable
fun Choice(label: String, value: String, modifier: Modifier = Modifier, color: Color = C.text, height: Dp = 48.dp, onOpen: () -> Unit) {
    val m = modifier.height(height).clip(Corner).background(C.raised).tap { onOpen() }.semantics { contentDescription = label }
    if (height < 46.dp) Row(m.padding(start = 10.dp, end = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, size = 13, color = C.dim); Spacer(Modifier.width(7.dp)); T(value, size = 14, weight = 600, color = color); Spacer(Modifier.width(7.dp)); Icon(Ic.DOWN, C.faint, 10.dp)
    } else Row(m.padding(start = 9.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(label, size = 12, color = C.dim); T(value, size = 15, weight = 600, color = color) }
        Spacer(Modifier.width(6.dp)); Icon(Ic.DOWN, C.faint, 12.dp)
    }
}

@Composable
fun Dot(color: Color, size: Dp = 10.dp) = Box(Modifier.size(size).clip(RoundedCornerShape(2.dp)).background(color))

fun pct(v: Float) = "${Math.round(v * 100)} %"
fun num(v: Float, d: Int = 1): String = String.format(java.util.Locale.GERMANY, "%.${d}f", v)
fun dbText(v: Float): String = if (v <= 0.001f) "−∞ dB" else { val d = 40 * Math.log10(v / 0.8); (if (d >= 0.05) "+" else if (d <= -0.05) "−" else "") + num(Math.abs(d).toFloat()) + " dB" }
fun panText(v: Float): String = if (Math.abs(v) < 0.01f) "Mitte" else if (v < 0) "L ${Math.round(-v * 100)}" else "R ${Math.round(v * 100)}"
