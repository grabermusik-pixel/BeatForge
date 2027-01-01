package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.song.*
import app.beatforge.studio.Area
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio

private val GRID = intArrayOf(12, 16, 24, 48, 96)
private val GRID_NAMES = arrayOf("1/32", "1/16 T", "1/16", "1/8", "1/4")

/** Ansicht des Noten-Editors; bleibt beim Wechseln der Bereiche erhalten. */
class NotesState {
    var grid by mutableIntStateOf(2)
    /** Pinsel: wischen malt mit jedem Rasterschritt eine Note. Stift: wischen zieht eine lange Note. */
    var brush by mutableStateOf(false)
    var scaleOnly by mutableStateOf(true)
    /** Unterer Streifen: -1 Anschlagstärke, sonst ein Verlauf. */
    var lane by mutableIntStateOf(-1)
    var showLane by mutableStateOf(true)
    var zoom by mutableFloatStateOf(1f)
    var sx by mutableFloatStateOf(0f)
    var row by mutableFloatStateOf(-1f)
    var lastLen = 48
    var clipKey = ""
    var hover by mutableStateOf<String?>(null)
}
private val ns = NotesState()
internal fun notesState() = ns

@Composable
fun NotesView(vm: Studio) {
    vm.rev
    val t = vm.track; val c = vm.clip
    if (t == null) return
    if (t.kind == Kind.AUDIO) { SoundView(vm); return }
    Column(Modifier.fillMaxSize()) {
        if (c == null) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Hint("Diese Spur hat noch keinen Baustein."); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Btn("Würfeln", icon = Ic.DICE, on = true) { vm.newClip(t, true) }; Btn("Leer beginnen", icon = Ic.PLUS) { vm.newClip(t, false) } } }; return@Column }
        Tools(vm, t, c)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val tall = maxHeight > 250.dp; val big = maxHeight > 420.dp
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(1f)) { NoteGrid(vm, t, c, if (ns.showLane && tall) (if (big) 84f else 60f) else 0f) }
                if (ns.showLane && tall) LaneBar(vm, t)
            }
        }
        if (vm.keyboard) Keyboard(vm, if (vm.wide) 92.dp else 104.dp)
    }
}

@Composable
private fun Tools(vm: Studio, t: Track, c: Clip) = Strip(Modifier.background(C.bg).padding(horizontal = 6.dp, vertical = 5.dp)) {
    val col = C.track(t.color); val run = vm.previewTrack == t.id && vm.previewClip == c.id
    Btn(if (run) "Stopp" else "Baustein", icon = if (run) Ic.STOP else Ic.PLAY, on = true, color = col, desc = "Baustein abspielen") { vm.preview(t.id, c.id) }
    Choice("Baustein", c.name, height = 40.dp) { vm.sheet = Sheet.Pick("Baustein von ${t.name}", t.clips.map { it.name }, t.clips.indexOf(c), 2) { vm.selectClip(t.id, t.clips[it].id) } }
    Choice("Länge", "${c.bars} ${if (c.bars == 1) "Takt" else "Takte"}", height = 40.dp) { val l = listOf(1, 2, 4, 8, 16); vm.sheet = Sheet.Pick("Länge des Bausteins", l.map { "$it ${if (it == 1) "Takt" else "Takte"}" }, l.indexOf(c.bars), 2) { vm.resizeClip(l[it]) } }
    Choice("Raster", GRID_NAMES[ns.grid], height = 40.dp) { vm.sheet = Sheet.Pick("Raster", GRID_NAMES.toList(), ns.grid, 2) { ns.grid = it } }
    if (t.kind == Kind.SYNTH) Seg(listOf("Stift", "Pinsel"), if (ns.brush) 1 else 0, Modifier.width(128.dp), height = 40.dp) { ns.brush = it == 1 }
    Btn(null, icon = Ic.DICE, desc = "Neu würfeln") { vm.rerollClip() }
    Btn(null, icon = Ic.SHUFFLE, desc = "Leicht verändern") { vm.mutateClip() }
    Btn("Tasten", icon = Ic.KEYS, on = vm.keyboard, desc = "Tastatur zeigen") { vm.keyboard = !vm.keyboard }
    if (t.role == Role.CHORDS || t.role == Role.BASS || t.role == Role.ARP || t.role == Role.LEAD) Choice("Akkordfolge", vm.song.prog.joinToString(" ") { Theory.chordName(vm.song.root, vm.song.scale, it) }, height = 40.dp) { pickProg(vm) }
    if (t.kind == Kind.SYNTH) Seg(listOf("Tonart", "Alle Töne"), if (ns.scaleOnly) 0 else 1, Modifier.width(150.dp), height = 40.dp) { ns.scaleOnly = it == 0; ns.row = -1f }
    Btn(null, icon = Ic.PLUS, desc = "Vergrößern") { ns.zoom = (ns.zoom * 1.5f).coerceAtMost(12f) }
    Btn(null, icon = Ic.MINUS, desc = "Verkleinern") { ns.zoom = (ns.zoom / 1.5f).coerceAtLeast(1f) }
    Btn(null, icon = Ic.MORE, desc = "Mehr zum Baustein") { vm.sheet = Sheet.ClipMenu(t.id, c.id) }
}

fun pickProg(vm: Studio) {
    val s = vm.song; val l = Muse.progressions(s)
    vm.sheet = Sheet.Pick("Akkordfolge – alle Spuren ziehen mit", l.map { p -> p.joinToString("   ") { Theory.chordName(s.root, s.scale, it) } }, l.indexOfFirst { it.contentEquals(s.prog) }, 1) { vm.setProg(l[it].copyOf()) }
}

@Composable
private fun LaneBar(vm: Studio, t: Track) = Strip(Modifier.background(C.panel).padding(horizontal = 6.dp, vertical = 4.dp)) {
    val names = listOf("Anschlag") + Lane.NAMES
    val target = if (t.kind == Kind.DRUMS && ns.lane >= 0) "  ·  " + t.pads[vm.padIndex].name else ""
    for ((i, n) in names.withIndex()) {
        val p = i - 1; val used = p >= 0 && vm.clip?.lane(p, if (t.kind == Kind.DRUMS) vm.padIndex else -1) != null
        Btn(n + (if (ns.lane == p) target else ""), on = ns.lane == p, color = if (used || ns.lane == p) C.track(t.color) else C.text, height = 32.dp, quiet = !(ns.lane == p)) { ns.lane = p }
    }
    if (ns.lane >= 0) Btn("Verlauf löschen", icon = Ic.TRASH, height = 32.dp, quiet = true) { val pad = if (t.kind == Kind.DRUMS) vm.padIndex else -1; vm.edit(t.id) { vm.clip?.lanes?.removeAll { it.param == ns.lane && it.pad == pad } } }
}

private enum class G { NONE, NEW, MOVE, SIZE, BRUSH, LANE, SCROLL, PINCH, KEYS, RULER }

/** Zeichenfläche für Noten und Drums mit Taktleiste, Tonnamen und Streifen für Anschlag oder Verlauf. */
@Composable
private fun NoteGrid(vm: Studio, t: Track, c: Clip, laneDp: Float) {
    val den = LocalDensity.current; val font = LocalFont.current; val tm = rememberTextMeasurer(256)
    val st = remember(font) { TextStyle(color = C.dim, fontSize = 12.sp, fontFamily = font, fontWeight = FontWeight(600), fontFeatureSettings = "tnum") }
    val drums = t.kind == Kind.DRUMS; val song = vm.song; val col = C.track(t.color)
    var w by remember { mutableFloatStateOf(0f) }; var h by remember { mutableFloatStateOf(0f) }
    val keyW = with(den) { (if (drums) 92.dp else 46.dp).toPx() }; val rulH = with(den) { 22.dp.toPx() }; val laneH = with(den) { laneDp.dp.toPx() }
    // Zeilen von oben nach unten
    val rows: List<Int> = remember(drums, ns.scaleOnly, song.root, song.scale, c.id, vm.rev) {
        if (drums) (0 until Track.PADS).toList() else {
            val used = c.notes.map { it.pitch }.toSet()
            (108 downTo 21).filter { !ns.scaleOnly || Theory.inScale(song.root, song.scale, it) || it in used }
        }
    }
    val bodyH = (h - rulH - laneH).coerceAtLeast(1f)
    val minRow = with(den) { (if (drums) 22.dp else 15.dp).toPx() }
    val rowH = if (drums) Math.max(minRow, bodyH / rows.size) else with(den) { 20.dp.toPx() }.coerceAtLeast(minRow)
    val maxRow = ((rows.size - bodyH / rowH)).coerceAtLeast(0f)
    val key = "${song.hashCode()}/${t.id}/${c.id}/${ns.scaleOnly}"
    if (w > 1f && h > 1f && (ns.clipKey != key || ns.row < 0f)) {
        ns.clipKey = key; ns.sx = 0f
        // auf die vorhandenen Noten einstellen
        if (!drums) { val mid = if (c.notes.isEmpty()) (if (t.role == Role.BASS) 40 else 64) else (c.notes.maxOf { it.pitch } + c.notes.minOf { it.pitch }) / 2; val i = rows.indexOfFirst { it <= mid }.coerceAtLeast(0); ns.row = (i - bodyH / rowH / 2).coerceIn(0f, maxRow) } else ns.row = 0f
        if (!vm.wide && c.bars > 2) ns.zoom = Math.max(ns.zoom, c.bars / 2f) else if (c.bars <= 2) ns.zoom = 1f
    }
    val row0 = ns.row.coerceIn(0f, maxRow)
    val gridW = (w - keyW).coerceAtLeast(1f); val tickW = gridW * ns.zoom / c.ticks
    val maxSx = (c.ticks * tickW - gridW).coerceAtLeast(0f); val sx = ns.sx.coerceIn(0f, maxSx)
    val g = GRID[ns.grid]; val pad = if (drums) vm.padIndex else -1

    val stRows by rememberUpdatedState(rows); val geo by rememberUpdatedState(floatArrayOf(keyW, rulH, laneH, rowH, tickW, row0, sx, maxRow, maxSx, h)); val clip by rememberUpdatedState(c); val trk by rememberUpdatedState(t)
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { w = it.width.toFloat(); h = it.height.toFloat() }) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Noten" }.pointerInput(Unit) {
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Scroll) { val ch = e.changes.first(); val d = ch.scrollDelta; val (kw, _, _, rh, _, r0, x0) = geo.toList7()
                if (e.keyboardModifiers.isCtrlPressed || e.keyboardModifiers.isMetaPressed) ns.zoom = (ns.zoom * (if (d.y > 0) 0.88f else 1.14f)).coerceIn(1f, 12f)
                else { if (Math.abs(d.x) > 0 || e.keyboardModifiers.isShiftPressed) ns.sx = (x0 + (d.x + (if (e.keyboardModifiers.isShiftPressed) d.y else 0f)) * 40.dp.toPx()).coerceIn(0f, geo[8]); if (!e.keyboardModifiers.isShiftPressed) ns.row = (r0 + d.y * 2).coerceIn(0f, geo[7]) }
                ch.consume() } } }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val d = awaitFirstDown(requireUnconsumed = false); d.consume()
                val kw = geo[0]; val rul = geo[1]; val ln = geo[2]
                fun tickAt(x: Float) = ((x - kw + geo[6]) / geo[4])
                fun rowIdx(y: Float) = ((y - rul) / geo[3] + geo[5]).toInt().coerceIn(0, stRows.size - 1)
                val cl = clip; val tr = trk; val isD = tr.kind == Kind.DRUMS
                val grid = GRID[ns.grid]
                fun snap(x: Float) = (Math.floor(x / grid.toDouble()) * grid).toInt().coerceIn(0, cl.ticks - 1)
                var mode: G; var note: Note? = null; var erase = false; var lastSt = -1; var lastRow = -1; var offT = 0; var created = false; var started = false
                fun hit(p: Offset): Note? { val pit = stRows[rowIdx(p.y)]; val x = tickAt(p.x); val slack = 5.dp.toPx() / geo[4]
                    return if (isD) cl.notes.firstOrNull { it.pitch == pit && x >= it.start - 0.5f && x < it.start + grid } else cl.notes.lastOrNull { it.pitch == pit && x >= it.start - slack * 0.3f && x < it.start + Math.max(it.len.toFloat(), slack * 2) } }
                fun name(n: Int) { ns.hover = if (isD) tr.pads[n].name else Theory.name(n) }
                fun begin() { if (!started) { started = true; vm.begin() } }
                fun brushAt(p: Offset) {
                    val s = snap(tickAt(p.x)); val pit = if (isD) lastRow else stRows[rowIdx(p.y)]
                    if (s == lastSt) return; lastSt = s
                    if (erase) { cl.notes.removeAll { it.pitch == pit && it.start >= s && it.start < s + grid } }
                    else { if (!isD) cl.notes.removeAll { it.start >= s && it.start < s + grid }; if (cl.notes.none { it.pitch == pit && it.start == s }) cl.notes.add(Note(s, if (isD) STEP else (grid - 3).coerceAtLeast(6), pit, 0.82f)); name(pit); vm.hear(pit) }
                    vm.changed(tr.id)
                }
                fun laneAt(p: Offset) {
                    val y = 1f - ((p.y - (geo[9] - ln) - 4) / (ln - 8)); val f = y.coerceIn(0f, 1f); val x = tickAt(p.x)
                    if (ns.lane < 0) { val near = cl.notes.filter { (!isD || it.pitch == vm.padIndex) && Math.abs(it.start - x) < Math.max(14f, 10.dp.toPx() / geo[4]) }; val m = near.minOfOrNull { Math.abs(it.start - x) } ?: return; for (n in near) if (Math.abs(Math.abs(n.start - x) - m) < 1f) n.vel = f.coerceAtLeast(0.05f); vm.changed(tr.id) }
                    else { val pdx = if (isD) vm.padIndex else -1; val isNew = cl.lane(ns.lane, pdx) == null; val l = cl.laneOrNew(ns.lane, pdx); val i = (x / STEP).toInt().coerceIn(0, l.v.size - 1); var v = Lane.MIN[ns.lane] + f * (1 - Lane.MIN[ns.lane]); if (Math.abs(v - Lane.NEUTRAL[ns.lane]) < 0.05f) v = Lane.NEUTRAL[ns.lane]
                        val a = if (lastSt < 0) i else lastSt; for (k in Math.min(a, i)..Math.max(a, i)) l.v[k] = v; lastSt = i; if (isNew) vm.changed(tr.id) else vm.touched() }
                }
                val p0 = d.position
                mode = when {
                    p0.y < rul -> G.RULER
                    ln > 0 && p0.y > geo[9] - ln -> if (p0.x < kw) G.NONE else G.LANE
                    p0.x < kw -> G.KEYS
                    else -> G.NEW
                }
                when (mode) {
                    G.KEYS -> { val pit = stRows[rowIdx(p0.y)]; if (isD) vm.padIndex = pit; name(pit); vm.hear(pit) }
                    G.LANE -> { begin(); laneAt(p0) }
                    G.NEW -> {
                        val n = hit(p0)
                        if (isD) { lastRow = stRows[rowIdx(p0.y)]; vm.padIndex = lastRow; erase = n != null; begin(); mode = G.BRUSH; brushAt(p0) }
                        else if (n != null) { note = n; val right = (n.start + n.len) * geo[4] - geo[6] + kw; mode = if (right - p0.x < 13.dp.toPx() && n.len * geo[4] > 26.dp.toPx()) G.SIZE else G.MOVE; offT = tickAt(p0.x).toInt() - n.start; name(n.pitch); vm.hear(n.pitch, n.vel) }
                        else if (ns.brush) { begin(); mode = G.BRUSH; brushAt(p0) }
                    }
                    else -> {}
                }
                var moved = false
                while (true) {
                    val e = awaitPointerEvent()
                    if (e.changes.count { it.pressed } >= 2) {
                        // zweiter Finger: angefangene Note verwerfen, rollen und zoomen
                        if (mode != G.PINCH && started && !moved) { vm.undo(); started = false }
                        mode = G.PINCH; val z = e.calculateZoom(); val pan = e.calculatePan(); val ce = e.calculateCentroid()
                        if (ce != Offset.Unspecified) { val at = tickAt(ce.x); val oz = ns.zoom; ns.zoom = (oz * z).coerceIn(1f, 12f); ns.sx = (at * geo[4] * ns.zoom / oz - (ce.x - kw) - pan.x).coerceAtLeast(0f); ns.row = (geo[5] - pan.y / geo[3]).coerceIn(0f, geo[7]) }
                        e.changes.forEach { it.consume() }; continue
                    }
                    val ch = e.changes.firstOrNull { it.id == d.id } ?: break
                    if (!ch.pressed) break
                    if (!moved && (ch.position - p0).getDistance() > viewConfiguration.touchSlop * 0.7f) moved = true
                    val delta = ch.positionChange()
                    when (mode) {
                        G.RULER -> { ns.sx = (geo[6] - delta.x).coerceIn(0f, geo[8]) }
                        G.KEYS -> if (!isD && moved) { ns.row = (geo[5] - delta.y / geo[3]).coerceIn(0f, geo[7]) }
                        G.LANE -> laneAt(ch.position)
                        G.BRUSH -> brushAt(ch.position)
                        G.NEW -> if (moved) {
                            if (note == null) { begin(); val s = snap(tickAt(p0.x)); note = Note(s, grid - 3, stRows[rowIdx(p0.y)], 0.85f).also { cl.notes.add(it) }; created = true; name(note!!.pitch); vm.hear(note!!.pitch) }
                            val n = note!!; val end = (Math.ceil(tickAt(ch.position.x) / grid.toDouble()) * grid).toInt(); n.len = (end - n.start).coerceIn(grid, cl.ticks - n.start) - 3; ns.lastLen = n.len
                            vm.changed(tr.id)
                        }
                        G.SIZE -> if (moved) { begin(); val n = note!!; val end = (Math.round(tickAt(ch.position.x) / grid) * grid); val l = (end - n.start).coerceIn(Math.min(grid, 12), cl.ticks - n.start) - 3; if (l != n.len) { n.len = l; ns.lastLen = l; vm.changed(tr.id) } }
                        G.MOVE -> if (moved) { begin(); val n = note!!; val s = (Math.round((tickAt(ch.position.x) - offT) / grid) * grid).coerceIn(0, cl.ticks - Math.min(n.len, cl.ticks)); val pit = stRows[rowIdx(ch.position.y)]; if (s != n.start || pit != n.pitch) { if (pit != n.pitch) { vm.hear(pit, n.vel); name(pit) }; n.start = s; n.pitch = pit; vm.changed(tr.id) } }
                        else -> {}
                    }
                    ch.consume()
                }
                // kurzer Tipp: setzen bzw. löschen
                if (!moved) when (mode) {
                    G.NEW -> { begin(); val s = snap(tickAt(p0.x)); val pit = stRows[rowIdx(p0.y)]; cl.notes.add(Note(s, Math.min(Math.max(ns.lastLen, 6), cl.ticks - s), pit, 0.85f)); name(pit); vm.hear(pit); vm.changed(tr.id) }
                    G.MOVE, G.SIZE -> { begin(); cl.notes.remove(note); vm.changed(tr.id) }
                    G.RULER -> {}
                    else -> {}
                }
            }
        }) {
            vm.rev
            val x0 = keyW; val yB = size.height - laneH
            fun X(tk: Float) = x0 + tk * tickW - sx
            drawRect(C.bg, Offset.Zero, size)
            val playT = vm.clipTick().toFloat()
            // Zeilen
            val f = row0.toInt(); val n = (bodyH / rowH).toInt() + 2
            for (i in f until Math.min(rows.size, f + n)) {
                val y = rulH + (i - row0) * rowH; val r = rows[i]
                val rootRow = !drums && Math.floorMod(r - song.root, 12) == 0
                val bg = if (drums) (if (r == vm.padIndex) C.raised else if (i % 2 == 0) C.panel else C.bg) else if (rootRow) C.deep(col, 0.84f) else if (!ns.scaleOnly && !Theory.inScale(song.root, song.scale, r)) C.bg else C.panel
                drawRect(bg, Offset(x0, y), Size(size.width - x0, rowH - 1))
            }
            // Raster
            var k = ((sx / tickW) / g).toInt() * g
            val minGap = 5.dp.toPx(); val gs = if (g * tickW < minGap) Math.max(BEAT, g) else g
            k = k / gs * gs
            while (X(k.toFloat()) < size.width && k <= c.ticks) { val x = X(k.toFloat()); if (x >= x0) drawRect(if (k % BAR == 0) C.faint.copy(alpha = 0.7f) else if (k % BEAT == 0) C.high else C.line.copy(alpha = 0.65f), Offset(x, rulH), Size(if (k % BAR == 0) 1.5f else 1f, yB - rulH)); k += gs }
            // Noten
            val idx = HashMap<Int, Int>(); rows.forEachIndexed { i, r -> idx[r] = i }
            for (nt in c.notes) {
                val i = idx[nt.pitch] ?: continue; val y = rulH + (i - row0) * rowH
                if (y + rowH < rulH || y > yB) continue
                val x = X(nt.start.toFloat()); val ww = if (drums) Math.max(6f, Math.min(g, STEP) * tickW - 2.5f) else Math.max(4f, nt.len * tickW - 1f)
                if (x + ww < x0 || x > size.width) continue
                val live = playT >= nt.start && playT < nt.start + Math.max(nt.len, 12)
                val a = Math.max(x, x0)
                val body = if (live) C.text else androidx.compose.ui.graphics.lerp(C.deep(col, 0.55f), col, 0.25f + 0.75f * nt.vel)
                drawRect(body, Offset(a, y + 1), Size(x + ww - a, rowH - 3))
                if (!drums && ww > 30.dp.toPx() && rowH > 13.dp.toPx()) label(tm, st.copy(color = C.ink), Theory.name(nt.pitch), x + 5.dp.toPx(), y + (rowH - 16.dp.toPx()) / 2, x + ww - a - 6.dp.toPx())
            }
            // Tonnamen bzw. Pads links
            drawRect(C.panel, Offset(0f, rulH), Size(x0 - 1, size.height - rulH))
            for (i in f until Math.min(rows.size, f + n)) {
                val y = rulH + (i - row0) * rowH; val r = rows[i]; if (y > yB) break
                val live = c.notes.any { it.pitch == r && playT >= it.start && playT < it.start + Math.max(it.len, 16) }
                if (live) drawRect(col, Offset(0f, y), Size(x0 - 2, rowH - 1)) else if (drums) { if (r == vm.padIndex) drawRect(C.high, Offset(0f, y), Size(x0 - 2, rowH - 1)) } else if (Theory.isBlack(r)) drawRect(C.ink, Offset(0f, y), Size(x0 * 0.5f, rowH - 1))
                if (drums) label(tm, st.copy(color = if (live) C.ink else if (r == vm.padIndex) C.text else C.dim), t.pads[r].name, 8.dp.toPx(), y + (rowH - 17.dp.toPx()) / 2, x0 - 10.dp.toPx())
                else label(tm, st.copy(color = if (live) C.ink else if (Math.floorMod(r - song.root, 12) == 0) C.text else C.dim), Theory.name(r), x0 - 31.dp.toPx(), y + (rowH - 16.dp.toPx()) / 2, 30.dp.toPx())
            }
            // Taktleiste mit Akkordnamen
            drawRect(C.raised, Offset.Zero, Size(size.width, rulH))
            val perBar = BAR * tickW
            for (b in 0 until c.bars) { val x = X(b * BAR.toFloat()); if (x + perBar < x0 || x > size.width) continue
                val ch = if (!drums) song.prog[b % song.prog.size].let { Theory.chordName(song.root, song.scale, it) } else ""
                if (x >= x0 - 1) label(tm, st, "${b + 1}" + (if (perBar > 70.dp.toPx() && ch.isNotEmpty()) "   $ch" else ""), x + 5.dp.toPx(), 3.dp.toPx(), perBar - 6.dp.toPx()) }
            drawRect(C.raised, Offset.Zero, Size(x0, rulH)); ns.hover?.let { label(tm, st.copy(color = col, fontSize = 13.sp), it, 7.dp.toPx(), 2.5.dp.toPx(), x0 - 8.dp.toPx()) }
            // unterer Streifen
            if (laneH > 0) {
                drawRect(C.panel, Offset(x0, yB), Size(size.width - x0, laneH)); drawRect(C.line, Offset(0f, yB), Size(size.width, 1.5f))
                val top = yB + 4; val hh = laneH - 8
                if (ns.lane < 0) for (nt in c.notes) { if (drums && nt.pitch != vm.padIndex) continue; val x = X(nt.start.toFloat()); if (x < x0 - 3 || x > size.width) continue; val v = nt.vel * hh; drawRect(col, Offset(Math.max(x0, x), top + hh - v), Size(Math.max(4f, 5.dp.toPx()), v)) }
                else {
                    val l = c.lane(ns.lane, pad); val lo = Lane.MIN[ns.lane]; val z = top + hh * (1f - (Lane.NEUTRAL[ns.lane] - lo) / (1f - lo)); drawRect(C.high, Offset(x0, z), Size(size.width - x0, 1f))
                    if (l != null) for (i in l.v.indices) { val x = X(i * STEP.toFloat()); val ww = STEP * tickW; if (x + ww < x0 || x > size.width) continue; val y = top + hh * (1f - (l.v[i] - lo) / (1f - lo)); val a = Math.max(x0, x); drawRect(col.copy(alpha = 0.35f), Offset(a, Math.min(y, z)), Size(x + ww - 1 - a, Math.abs(z - y) + 1)); drawRect(col, Offset(a, y - 1), Size(x + ww - 1 - a, 2.dp.toPx())) }
                }
                label(tm, st, if (ns.lane < 0) "Anschlag" else Lane.NAMES[ns.lane], 6.dp.toPx(), yB + 5.dp.toPx(), x0 - 6.dp.toPx())
            }
            if (playT >= 0) { val x = X(playT); if (x >= x0) drawRect(C.glow, Offset(x, 0f), Size(2.dp.toPx(), size.height)) }
        }
        if (c.notes.isEmpty()) Box(Modifier.fillMaxSize().padding(start = 110.dp, top = 30.dp, end = 20.dp)) { Hint(if (drums) "Tippe Felder an oder wische, um Schläge zu setzen." else "Tippe, um eine Note zu setzen. Wische nach rechts für eine lange Note. Antippen löscht sie wieder.") }
    }
}

private class Seven(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float, val g: Float) { operator fun component1() = a; operator fun component2() = b; operator fun component3() = c; operator fun component4() = d; operator fun component5() = e; operator fun component6() = f; operator fun component7() = g }
private fun FloatArray.toList7() = Seven(this[0], this[1], this[2], this[3], this[4], this[5], this[6])
