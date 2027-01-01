package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.song.*
import app.beatforge.studio.Area
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio

/** Sichtfenster der Zeitachse; bleibt erhalten, wenn man den Bereich wechselt. */
class TimelineView {
    var barW by mutableFloatStateOf(0f)
    var sx by mutableFloatStateOf(0f)
    var sy by mutableFloatStateOf(0f)
    /** Spur, deren Verlauf offen ist, und der gezeigte Wert. */
    var auto by mutableIntStateOf(-1)
    var param by mutableIntStateOf(Lane.FILTER)
}
private val view = TimelineView()

private val RULER = 30.dp
private val PARTS = 30.dp
private val AUTO_H = 84.dp

/** Mini-Ansicht des Inhalts eines Bausteins. */
fun DrawScope.miniNotes(c: Clip, color: Color, x0: Float, y0: Float, w: Float, h: Float, repeatBars: Float = c.bars.toFloat(), offset: Int = 0) {
    if (c.notes.isEmpty() || w <= 2f) return
    val drums = c.notes.all { it.pitch < 12 }
    var lo = 127; var hi = 0
    for (n in c.notes) { if (n.pitch < lo) lo = n.pitch; if (n.pitch > hi) hi = n.pitch }
    if (drums) { lo = 0; hi = 7 } else if (hi - lo < 9) { val m = (hi + lo) / 2; lo = m - 5; hi = m + 5 }
    val rows = (hi - lo + 1); val rh = h / rows; val perTick = w / (repeatBars * BAR)
    var base = -offset * BAR
    while (base < repeatBars * BAR) {
        for (n in c.notes) {
            val s = base + n.start; if (s < 0 || s >= repeatBars * BAR) continue
            val y = if (drums) y0 + n.pitch * rh else y0 + (hi - n.pitch) * rh
            val x = x0 + s * perTick
            drawRect(color, Offset(x, y), Size(Math.max(if (drums) 1.5f else 2f, Math.min((if (drums && n.len <= STEP) 12 else n.len) * perTick - 0.5f, x0 + w - x)), Math.max(1.5f, rh * 0.8f)))
        }
        base += c.ticks
    }
}

fun DrawScope.miniWave(d: ShortArray, color: Color, x0: Float, y0: Float, w: Float, h: Float, seconds: Double) {
    val n = (w / 2f).toInt().coerceAtLeast(1); val total = (seconds * 44100).toInt().coerceAtLeast(1)
    for (i in 0 until n) { val a = (i.toLong() * total / n).toInt(); val b = ((i + 1).toLong() * total / n).toInt(); if (a >= d.size) break
        var m = 0; var k = a; while (k < b && k < d.size) { val v = Math.abs(d[k].toInt()); if (v > m) m = v; k += 97 }
        val v = (m / 32768f * 1.6f).coerceIn(0.02f, 1f) * h; drawRect(color, Offset(x0 + i * 2f, y0 + (h - v) / 2), Size(1.4f, v)) }
}

fun DrawScope.label(tm: TextMeasurer, style: TextStyle, text: String, x: Float, y: Float, maxW: Float) {
    if (maxW <= 6f) return
    val r = tm.measure(text, style, maxLines = 1, softWrap = false, constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxW.toInt()), density = this, layoutDirection = layoutDirection)
    drawText(r, style.color, Offset(x, y))
}

@Composable
fun Timeline(vm: Studio, drag: DragState, head: Dp, row: Dp) {
    val den = LocalDensity.current
    val font = LocalFont.current
    val tm = rememberTextMeasurer(256)
    val small = remember(font) { TextStyle(color = C.dim, fontSize = 12.sp, fontFamily = font, fontWeight = FontWeight(500), fontFeatureSettings = "tnum") }
    val name = remember(font) { TextStyle(color = C.text, fontSize = 12.sp, fontFamily = font, fontWeight = FontWeight(600)) }
    vm.rev
    val song = vm.song
    val v = view
    var width by remember { mutableFloatStateOf(1f) }; var height by remember { mutableFloatStateOf(1f) }
    var ghost by remember { mutableIntStateOf(-1) }
    val rowPx = with(den) { row.toPx() }; val autoPx = with(den) { AUTO_H.toPx() }
    // beim ersten Mal den ganzen Song einpassen, aber nicht kleiner als lesbar
    if (v.barW <= 0f && width > 1f) v.barW = Math.max(with(den) { 7.dp.toPx() }, width / Math.max(16, song.bars + 4))

    fun top(i: Int): Float { var y = 0f; for (k in 0 until i) { y += rowPx; if (song.tracks[k].id == v.auto) y += autoPx }; return y }
    fun rowAt(y: Float): Int { for (i in song.tracks.indices) { val t = top(i); if (y >= t && y < t + rowPx) return i }; return -1 }
    val contentH = top(song.tracks.size) + with(den) { 48.dp.toPx() }
    fun clampScroll() { val maxX = (Math.max(song.bars + 16, 24) * v.barW - width * 0.5f).coerceAtLeast(0f); v.sx = v.sx.coerceIn(0f, maxX); v.sy = v.sy.coerceIn(0f, (contentH - height).coerceAtLeast(0f)) }
    LaunchedEffect(width, height, song) { clampScroll() }
    // der Abspielzeiger bleibt im Bild
    LaunchedEffect(vm) { snapshotFlow { if (vm.songRunning) vm.tick else -1.0 }.collect { t -> if (t >= 0) { val x = (t / BAR * v.barW).toFloat(); if (x > v.sx + width * 0.96f || x < v.sx) v.sx = (x - width * 0.08f).coerceAtLeast(0f) } } }

    Row(Modifier.fillMaxSize().background(C.bg)) {
        // ---- Spurköpfe
        Column(Modifier.width(head).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().height(RULER + PARTS).background(C.panel), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight().tap { v.barW = (v.barW / 1.5f).coerceAtLeast(with(den) { 3.dp.toPx() }); clampScroll() }.semantics { contentDescription = "Herauszoomen" }, contentAlignment = Alignment.Center) { Icon(Ic.MINUS, C.dim, 13.dp) }
                Box(Modifier.weight(1f).fillMaxHeight().tap { val c = (v.sx + width / 2) / v.barW; v.barW = (v.barW * 1.5f).coerceAtMost(with(den) { 200.dp.toPx() }); v.sx = c * v.barW - width / 2; clampScroll() }.semantics { contentDescription = "Hineinzoomen" }, contentAlignment = Alignment.Center) { Icon(Ic.PLUS, C.dim, 13.dp) }
            }
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).offset { IntOffset(0, -v.sy.toInt()) }) {
                    for (t in song.tracks) TrackHead(vm, t, row, head < 100.dp, v)
                    Row(Modifier.height(48.dp).fillMaxWidth().tap { vm.sheet = Sheet.AddTrack }.semantics { contentDescription = "Spur hinzufügen" }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Ic.PLUS, C.dim, 13.dp); Spacer(Modifier.width(8.dp)); T("Spur", color = C.dim) }
                }
            }
        }
        // ---- Zeitachse
        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().onSizeChanged { width = it.width.toFloat() }) {
            var origin by remember { mutableStateOf(Offset.Zero) }
            val headPx = with(den) { (RULER + PARTS).toPx() }
            SideEffect { drag.barAt = { p -> if (p.x < origin.x || p.y < origin.y || p.x > origin.x + width || p.y > origin.y + height + headPx) -1 else { val c = drag.clip; val raw = ((p.x - origin.x + v.sx) / v.barW).toInt(); val g = if (c != null && c.bars >= 4) 4 else c?.bars ?: 1; (raw / g) * g } } }
            LaunchedEffect(drag) { snapshotFlow { if (drag.active) drag.pos else null }.collect { ghost = if (it == null) -1 else drag.barAt(it) } }
            Column(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
                Ruler(vm, v, tm, small, name) { clampScroll() }
                Box(Modifier.fillMaxWidth().weight(1f).onSizeChanged { height = it.height.toFloat() }) {
                    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Zeitachse" }.arrangeGestures(vm, v, { rowAt(it) }, { top(it) }, rowPx, { clampScroll() })) {
                        vm.rev
                        if (v.barW <= 0f) return@Canvas
                        val bw = v.barW; val first = (v.sx / bw).toInt(); val last = ((v.sx + size.width) / bw).toInt() + 1
                        val grid = if (bw > 22.dp.toPx()) 1 else if (bw > 7.dp.toPx()) 4 else 16
                        for ((i, t) in song.tracks.withIndex()) {
                            val y = top(i) - v.sy
                            if (y > size.height || y + rowPx + autoPx < 0) continue
                            drawRect(if (t.id == vm.trackId) C.panel else C.bg, Offset(0f, y), Size(size.width, rowPx - 1))
                            drawRect(C.line.copy(alpha = 0.6f), Offset(0f, y + rowPx - 1), Size(size.width, 1f))
                        }
                        for (b in first..last) if (b % grid == 0) { val x = b * bw - v.sx; drawRect(if (b % (grid * 4) == 0) C.line else C.line.copy(alpha = 0.45f), Offset(x, 0f), Size(1f, size.height)) }
                        for (p in song.parts) { val x = p.bar * bw - v.sx; drawRect(C.high, Offset(x, 0f), Size(1.5f, size.height)) }
                        if (song.loopOn) { val a = song.loopFrom * bw - v.sx; val b = song.loopTo * bw - v.sx; if (a > 0) drawRect(C.bg.copy(alpha = 0.55f), Offset.Zero, Size(a, size.height)); if (b < size.width) drawRect(C.bg.copy(alpha = 0.55f), Offset(b, 0f), Size(size.width - b, size.height)) }
                        for ((i, t) in song.tracks.withIndex()) {
                            val y = top(i) - v.sy
                            if (y > size.height || y + rowPx < 0) continue
                            val col = C.track(t.color); val quiet = t.strip.mute || song.tracks.any { it.strip.solo } && !t.strip.solo
                            for (p in t.places) {
                                val x = p.bar * bw - v.sx; val w = p.bars * bw
                                if (x > size.width || x + w < 0) continue
                                val c = t.clip(p.clip) ?: continue
                                place(vm, t, c, p, x, y, w, rowPx, if (quiet) C.faint else col, p === vm.place, tm, name)
                            }
                            if (ghost >= 0 && drag.track === t) { val c = drag.clip!!; drawRect(col.copy(alpha = 0.5f), Offset(ghost * bw - v.sx, y + 2), Size(c.bars * bw, rowPx - 5)); drawRect(C.text, Offset(ghost * bw - v.sx, y + 2), Size(c.bars * bw, rowPx - 5), style = Stroke(2f)) }
                            if (t.id == v.auto) lane(t, v, song, y + rowPx, autoPx, col)
                        }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val mx = vm.cursor * v.barW - v.sx
                        drawRect(C.text.copy(alpha = 0.5f), Offset(mx - 0.5f, 0f), Size(1.5f, size.height))
                        if (vm.songRunning) { val x = (vm.tick / BAR * v.barW).toFloat() - v.sx; drawRect(C.glow, Offset(x - 1f, 0f), Size(2.dp.toPx(), size.height)) }
                    }
                    if (song.bars == 0) Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Hint(if (vm.wide) "Die Zeitachse ist leer. Ziehe einen Baustein hierher oder wähle ihn aus und tippe auf „Am Marker einfügen“." else "Die Zeitachse ist leer. Halte einen Baustein gedrückt und ziehe ihn hierher.") }
                }
            }
        }
    }
}

private fun DrawScope.place(vm: Studio, t: Track, c: Clip, p: Place, x: Float, y: Float, w: Float, rowPx: Float, col: Color, sel: Boolean, tm: TextMeasurer, name: TextStyle) {
    val h = rowPx - 5; val top = y + 2
    drawRect(C.deep(col, 0.66f), Offset(x + 0.5f, top), Size(w - 1.5f, h))
    drawRect(col, Offset(x + 0.5f, top), Size(w - 1.5f, 3.dp.toPx()))
    clipRect(Math.max(0f, x), top, Math.min(size.width, x + w - 1), top + h) {
        val a = c.audio
        if (a != null) vm.wave(a)?.let { miniWave(it, col, x + 2, top + 6.dp.toPx(), w - 4, h - 8.dp.toPx(), p.bars * 240.0 / vm.song.bpm) }
        else miniNotes(c, col.copy(alpha = 0.85f), x + 1, top + h * 0.42f, w - 2, h * 0.5f, p.bars.toFloat(), p.offset)
        // Nahtstellen der Wiederholung
        if (c.bars < p.bars) { var b = c.bars - p.offset; while (b < p.bars) { if (b > 0) drawRect(C.ink.copy(alpha = 0.6f), Offset(x + b * w / p.bars, top + 3.dp.toPx()), Size(1f, h * 0.22f)); b += c.bars } }
        if (w > 16.dp.toPx()) label(tm, name, c.name, x + 5.dp.toPx(), top + 3.5.dp.toPx(), w - 7.dp.toPx())
        for ((n, inn) in listOf(p.fadeIn to true, p.fadeOut to false)) if (n > 0) {
            val fw = n * w / p.bars; val q = Path()
            if (inn) { q.moveTo(x, top); q.lineTo(x + fw, top); q.lineTo(x, top + h) } else { q.moveTo(x + w, top); q.lineTo(x + w - fw, top); q.lineTo(x + w, top + h) }
            q.close(); drawPath(q, C.bg.copy(alpha = 0.62f))
        }
    }
    if (sel) {
        drawRect(C.text, Offset(x + 1f, top + 0.5f), Size(w - 2.5f, h - 1), style = Stroke(2.dp.toPx()))
        // Griff zum Verlängern
        val g = 9.dp.toPx(); drawRect(C.text, Offset(x + w - g, top), Size(g - 1, h)); drawRect(C.ink, Offset(x + w - g * 0.62f, top + h * 0.32f), Size(1.5f, h * 0.36f)); drawRect(C.ink, Offset(x + w - g * 0.36f, top + h * 0.32f), Size(1.5f, h * 0.36f))
    }
}

private fun DrawScope.lane(t: Track, v: TimelineView, song: Song, y: Float, h: Float, col: Color) {
    drawRect(C.panel, Offset(0f, y), Size(size.width, h - 1))
    val p = v.param; val mid = if (Lane.MIN[p] < 0) y + h / 2 else if (p == Lane.VOL) y + 4 else y + h - 4
    drawRect(C.high, Offset(0f, mid), Size(size.width, 1f))
    val l = t.auto.firstOrNull { it.param == p } ?: return
    val path = Path(); var started = false; val n = l.v.size
    fun yy(x: Float) = y + 4 + (1f - (x - Lane.MIN[p]) / (1f - Lane.MIN[p])) * (h - 8)
    val a = ((v.sx / v.barW) * 4).toInt().coerceIn(0, n - 1); val b = (((v.sx + size.width) / v.barW) * 4).toInt().coerceIn(0, n - 1)
    for (i in a..b) { val x = i * v.barW / 4 - v.sx; if (!started) { path.moveTo(x, yy(l.v[i])); started = true } else path.lineTo(x, yy(l.v[i])) }
    drawPath(path, col, style = Stroke(2.dp.toPx()))
}

@Composable
private fun TrackHead(vm: Studio, t: Track, row: Dp, narrow: Boolean, v: TimelineView) {
    val on = t.id == vm.trackId; val col = C.track(t.color)
    Row(Modifier.fillMaxWidth().height(row).background(if (on) C.raised else C.panel).drawBehind {
        vm.frame
        drawRect(col, Offset.Zero, Size(4.dp.toPx(), size.height))
        val m = meterPos(vm.meters[t.id] ?: 0f); if (m > 0f) drawRect(col.copy(alpha = 0.9f), Offset(6.dp.toPx(), size.height - 3.dp.toPx()), Size((size.width - 6.dp.toPx()) * m, 2.dp.toPx()))
        drawRect(C.bg, Offset(0f, size.height - 1), Size(size.width, 1f))
    }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight().tap(onLong = { vm.selectTrack(t.id); vm.sheet = Sheet.TrackMenu(t.id) }) { if (on) vm.sheet = Sheet.TrackMenu(t.id) else vm.selectTrack(t.id) }.semantics { contentDescription = "Spur ${t.name}" }.padding(start = 11.dp), contentAlignment = Alignment.CenterStart) { T(t.name, size = if (narrow) 13 else 14, weight = 600, color = if (t.strip.mute) C.faint else C.text) }
        if (!narrow) {
            Mini("M", t.strip.mute, C.text, "Stumm ${t.name}") { vm.begin(); t.strip.mute = !t.strip.mute; vm.touched() }
            Mini("S", t.strip.solo, col, "Solo ${t.name}") { vm.begin(); t.strip.solo = !t.strip.solo; vm.touched() }
            Spacer(Modifier.width(3.dp))
        } else if (t.strip.mute || t.strip.solo) Mini(if (t.strip.solo) "S" else "M", true, if (t.strip.solo) col else C.text, "Stumm oder Solo aufheben") { vm.begin(); t.strip.mute = false; t.strip.solo = false; vm.touched() }
    }
    if (t.id == v.auto) Column(Modifier.fillMaxWidth().height(AUTO_H).background(C.panel).padding(start = 8.dp, end = 4.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(36.dp).clip(Corner).background(C.raised).tap { vm.sheet = Sheet.Pick("Verlauf von ${t.name}", Lane.NAMES.toList(), v.param, 2) { v.param = it } }.padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) { T(if (narrow) Lane.NAMES[v.param].take(7) else Lane.NAMES[v.param], Modifier.weight(1f), size = 13); Icon(Ic.DOWN, C.faint, 10.dp) }
        Row { Btn(if (narrow) null else "Löschen", icon = Ic.TRASH, height = 34.dp, quiet = true, desc = "Verlauf löschen") { vm.edit(t.id) { t.auto.removeAll { it.param == v.param } } }; Btn(null, icon = Ic.CLOSE, height = 34.dp, quiet = true, desc = "Verlauf schließen") { v.auto = -1 } }
    }
}

fun toggleSongLane(t: Int) { view.auto = if (view.auto == t) -1 else t }
fun songLaneOpen(t: Int) = view.auto == t
/** Für Tests: Lage eines Takts bzw. einer Spur in der Zeitachse. */
internal fun timelineView() = view

@Composable
fun Mini(label: String, on: Boolean, color: Color, desc: String, onTap: () -> Unit) = Box(Modifier.padding(horizontal = 1.5.dp).size(28.dp, 30.dp).clip(Corner).background(if (on) color else C.high).tap { onTap() }.semantics { contentDescription = desc }, contentAlignment = Alignment.Center) { T(label, size = 13, weight = 700, color = if (on) C.ink else C.dim) }

/** Taktleiste (Marker und Loop) und Abschnitte. */
@Composable
private fun Ruler(vm: Studio, v: TimelineView, tm: TextMeasurer, small: TextStyle, name: TextStyle, clamp: () -> Unit) {
    val song = vm.song
    Canvas(Modifier.fillMaxWidth().height(RULER).background(C.panel).semantics { contentDescription = "Taktleiste" }.pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(); val start = (d.position.x + v.sx) / v.barW; var moved = false; d.consume()
            val snap = { x: Float -> val g = if (v.barW > 30.dp.toPx()) 1 else 4; Math.round(x / g) * g }
            // in der Nähe eines Loop-Rands zieht man diesen, sonst einen neuen Bereich auf
            val near = 14.dp.toPx() / v.barW; val s = vm.song
            val anchor = if (s.loopOn && Math.abs(start - s.loopFrom) < near) s.loopTo else if (s.loopOn && Math.abs(start - s.loopTo) < near) s.loopFrom else snap(start - 0.3f)
            while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break
                if (Math.abs(c.position.x - d.position.x) > viewConfiguration.touchSlop) moved = true
                if (moved) { val to = snap((c.position.x + v.sx) / v.barW); if (to != anchor) vm.setLoop(anchor, to); c.consume() } }
            if (!moved) vm.setMarker(start.toInt())
        }
    }) {
        vm.rev
        if (v.barW <= 0f) return@Canvas           // vor der ersten Größenmessung
        val bw = v.barW; val step = when { bw > 34.dp.toPx() -> 1; bw > 12.dp.toPx() -> 4; bw > 5.dp.toPx() -> 8; else -> 16 }
        val a = song.loopFrom * bw - v.sx; val b = song.loopTo * bw - v.sx
        if (song.loopTo > song.loopFrom) { val c = if (song.loopOn) C.text else C.high; drawRect(c.copy(alpha = if (song.loopOn) 0.22f else 0.3f), Offset(a, 0f), Size(b - a, size.height)); drawRect(c, Offset(a, 0f), Size(b - a, 3.dp.toPx())); for (x in floatArrayOf(a, b - 3.dp.toPx())) drawRect(c, Offset(x, 0f), Size(3.dp.toPx(), size.height)) }
        var k = (v.sx / bw).toInt() / step * step
        while (k * bw - v.sx < size.width) { val x = k * bw - v.sx; drawRect(C.high, Offset(x, size.height * 0.55f), Size(1f, size.height * 0.45f)); label(tm, small, "${k + 1}", x + 4.dp.toPx(), 7.dp.toPx(), 40.dp.toPx()); k += step }
        val mx = vm.cursor * bw - v.sx; val q = Path(); val g = 6.dp.toPx(); q.moveTo(mx - g, size.height - g * 1.5f); q.lineTo(mx + g, size.height - g * 1.5f); q.lineTo(mx, size.height); q.close(); drawPath(q, C.text)
        if (vm.songRunning) { val x = (vm.tick / BAR * bw).toFloat() - v.sx; drawRect(C.glow, Offset(x - 1f, 0f), Size(2.dp.toPx(), size.height)) }
    }
    Box(Modifier.fillMaxWidth().height(PARTS).background(C.bg).clipToBounds().semantics { contentDescription = "Abschnitte" }.pointerInput(song) {
        detectTapGestures { o -> val bar = (o.x + v.sx) / v.barW; val i = vm.song.parts.indexOfFirst { bar >= it.bar && bar < it.end }; if (i >= 0) vm.sheet = Sheet.PartMenu(i) else pickPart(vm) }
    }) {
        Canvas(Modifier.fillMaxSize()) {
            vm.rev
            if (v.barW <= 0f) return@Canvas
            for (p in song.parts) { val x = p.bar * v.barW - v.sx; val w = p.bars * v.barW; if (x > size.width || x + w < 0) continue
                drawRect(if (Part.isPeak(p.type)) C.high else C.raised, Offset(x + 0.5f, 2f), Size(w - 1.5f, size.height - 4)); label(tm, name, if (w > 54.dp.toPx()) "${Part.NAMES[p.type]}  ${p.bars}" else Part.NAMES[p.type], x + 6.dp.toPx(), 7.dp.toPx(), w - 8.dp.toPx()) }
            val end = (song.parts.maxOfOrNull { it.end } ?: 0) * v.barW - v.sx
            label(tm, small, "+ Abschnitt", end + 8.dp.toPx(), 7.dp.toPx(), 90.dp.toPx())
        }
    }
}

private fun pickPart(vm: Studio) { vm.sheet = Sheet.Pick("Abschnitt anhängen", Part.NAMES.toList(), -1, 2) { vm.addPart(it) } }

private enum class Mode { NONE, SCROLL, MOVE, SIZE, LANE, PINCH }

/**
 * Gesten der Zeitachse. Maus: Bausteine direkt ziehen. Finger: wischen rollt, ein ausgewählter oder lang
 * gedrückter Baustein lässt sich verschieben. Zwei Finger zoomen.
 */
@Composable
private fun Modifier.arrangeGestures(vm: Studio, v: TimelineView, rowAt: (Float) -> Int, top: (Int) -> Float, rowPx: Float, clamp: () -> Unit): Modifier {
    val rowF by rememberUpdatedState(rowAt); val topF by rememberUpdatedState(top); val clampF by rememberUpdatedState(clamp)
    var lastTap by remember { mutableLongStateOf(0L) }; var lastPlace by remember { mutableStateOf<Place?>(null) }
    return this.pointerInput(Unit) {
        awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Scroll) { val c = e.changes.first(); val d = c.scrollDelta
            if (e.keyboardModifiers.isCtrlPressed || e.keyboardModifiers.isMetaPressed) { val at = (c.position.x + v.sx) / v.barW; v.barW = (v.barW * (if (d.y > 0) 0.88f else 1.14f)).coerceIn(3.dp.toPx(), 200.dp.toPx()); v.sx = at * v.barW - c.position.x }
            else { v.sx += (d.x + (if (e.keyboardModifiers.isShiftPressed) d.y else 0f)) * 40.dp.toPx(); if (!e.keyboardModifiers.isShiftPressed) v.sy += d.y * 40.dp.toPx() }
            clampF(); c.consume() } } }
    }.pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false); val mouse = d.type == PointerType.Mouse
            val px = d.position.x + v.sx; val py = d.position.y + v.sy; val barF = px / v.barW
            val i = rowF(py); val t = if (i >= 0) vm.song.tracks.getOrNull(i) else null
            val hit = t?.places?.firstOrNull { barF >= it.bar && barF < it.end }
            val onEdge = hit != null && hit === vm.place && px > hit.end * v.barW - 20.dp.toPx()
            // offener Verlauf unter der Spur?
            var laneT: Track? = null
            if (t == null) for ((k, q) in vm.song.tracks.withIndex()) if (q.id == v.auto && py >= topF(k) + rowPx && py < topF(k) + rowPx + AUTO_H.toPx()) laneT = q
            var mode = Mode.NONE; var grab = 0; var size0 = 0; var moved = false; var lastBeat = -1
            fun startMove() { vm.selectPlace(t!!.id, hit); vm.begin(); mode = if (onEdge) Mode.SIZE else Mode.MOVE; grab = barF.toInt() - hit!!.bar; size0 = hit.bars }
            fun paint(p: Offset) {
                val tr = laneT ?: return; val l = tr.auto.firstOrNull { it.param == v.param } ?: Lane(v.param, -1, FloatArray(0)).also { tr.auto.add(it) }
                val need = Math.max(vm.song.bars * 4, 4); if (l.v.size < need) { val o = l.v; l.v = FloatArray(need) { if (it < o.size) o[it] else Lane.NEUTRAL[v.param] } }
                val b = ((p.x + v.sx) / v.barW * 4).toInt().coerceIn(0, l.v.size - 1); val y0 = topF(vm.song.tracks.indexOf(tr)) + rowPx - v.sy
                var x = 1f - ((p.y - y0 - 4) / (AUTO_H.toPx() - 8)); x = (Lane.MIN[v.param] + x * (1f - Lane.MIN[v.param])).coerceIn(Lane.MIN[v.param], 1f)
                if (Math.abs(x - Lane.NEUTRAL[v.param]) < 0.05f) x = Lane.NEUTRAL[v.param]
                if (lastBeat < 0) lastBeat = b; val a = Math.min(lastBeat, b); val e = Math.max(lastBeat, b); val from = l.v[lastBeat]
                for (k in a..e) l.v[k] = if (e == a) x else { val f = Math.abs(k - lastBeat) / (e - a).toFloat(); from + (x - from) * f }
                l.v[b] = x; lastBeat = b; vm.touched()
            }
            if (laneT != null) { vm.begin(); mode = Mode.LANE; paint(d.position); d.consume() }
            val deadline = System.nanoTime() / 1_000_000 + 380
            while (true) {
                val e = if (mode == Mode.NONE && hit != null && !mouse) withTimeoutOrNull(Math.max(1L, deadline - System.nanoTime() / 1_000_000)) { awaitPointerEvent() } else awaitPointerEvent()
                if (e == null) { if (mode == Mode.NONE && hit != null) { startMove() }; continue }
                if (e.changes.count { it.pressed } >= 2) {
                    mode = Mode.PINCH; val z = e.calculateZoom(); val c = e.calculateCentroid(); val pan = e.calculatePan()
                    if (c != Offset.Unspecified) { val at = (c.x + v.sx) / v.barW; v.barW = (v.barW * z).coerceIn(3.dp.toPx(), 200.dp.toPx()); v.sx = at * v.barW - c.x - pan.x; v.sy -= pan.y; clampF() }
                    e.changes.forEach { it.consume() }; continue
                }
                val c = e.changes.firstOrNull { it.id == d.id } ?: break
                if (!c.pressed) break
                if (mode == Mode.PINCH) continue
                val delta = c.positionChange()
                if (mode == Mode.NONE && (c.position - d.position).getDistance() > viewConfiguration.touchSlop) { if (hit != null && (mouse || hit === vm.place)) startMove() else mode = Mode.SCROLL }
                when (mode) {
                    Mode.SCROLL -> { v.sx -= delta.x; v.sy -= delta.y; clampF(); c.consume() }
                    Mode.MOVE -> { val b = ((c.position.x + v.sx) / v.barW).toInt() - grab; val g = if (v.barW > 24.dp.toPx()) 1 else if (hit!!.bars >= 4) 4 else 1; val to = (Math.round(b / g.toFloat()) * g).coerceAtLeast(0); if (to != hit!!.bar) { moved = true; vm.movePlace(t!!, hit, to); vm.touched() }; c.consume() }
                    Mode.SIZE -> { val n = Math.round((c.position.x + v.sx) / v.barW) - hit!!.bar; if (n != hit.bars && n >= 1) { moved = true; vm.resizePlace(t!!, hit, n); vm.touched() }; c.consume() }
                    Mode.LANE -> { paint(c.position); c.consume() }
                    else -> {}
                }
            }
            when (mode) {
                Mode.NONE -> if (t != null) {
                    val now = d.uptimeMillis
                    if (hit != null && hit === lastPlace && now - lastTap < 420) { vm.selectPlace(t.id, hit); vm.open(Area.NOTES) }
                    else if (hit != null && hit === vm.place) vm.sheet = Sheet.PlaceMenu(t.id, hit)
                    else { vm.selectPlace(t.id, hit); if (hit == null) vm.setMarker(barF.toInt()) }
                    lastTap = now; lastPlace = hit
                }
                Mode.MOVE, Mode.SIZE -> if (moved) vm.changed(t!!.id)
                else -> {}
            }
        }
    }
}
