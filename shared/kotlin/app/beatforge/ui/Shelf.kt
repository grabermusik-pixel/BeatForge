package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.beatforge.song.*
import app.beatforge.studio.Area
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio

/** Alle Bausteine, gruppiert nach Spur. Tippen hört vor, Ziehen legt auf die Zeitachse. */
@Composable
fun Shelf(vm: Studio, drag: DragState) {
    vm.rev
    Column(Modifier.fillMaxSize()) {
        ClipActions(vm)
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Tiles(600.dp, vm.song.tracks.map { t -> cell { m -> Row(m, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.width(104.dp).height(52.dp).tap { vm.selectTrack(t.id) }, verticalAlignment = Alignment.CenterVertically) { Dot(C.track(t.color)); Spacer(Modifier.width(8.dp)); T(t.name, size = 14, weight = 600, color = if (t.id == vm.trackId) C.text else C.dim) }
                ClipRow(vm, drag, t, Modifier.weight(1f))
            } } })
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Schmale Fassung unter der Zeitachse: nur die Bausteine der gewählten Spur. */
@Composable
fun ShelfStrip(vm: Studio, drag: DragState) {
    vm.rev; val t = vm.track ?: return
    Column(Modifier.fillMaxWidth().background(C.panel)) {
        ClipActions(vm)
        ClipRow(vm, drag, t, Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 7.dp))
    }
}

@Composable
private fun ClipRow(vm: Studio, drag: DragState, t: Track, modifier: Modifier) = Strip(modifier) {
    for (c in t.clips) ClipChip(vm, drag, t, c)
    if (t.kind == Kind.AUDIO) Btn("Aufnehmen", icon = Ic.MIC, height = 52.dp, color = C.glow) { vm.selectTrack(t.id); vm.open(Area.SOUND) }
    else {
        Btn(null, icon = Ic.DICE, height = 52.dp, quiet = true, desc = "Neuen Baustein für ${t.name} würfeln") { vm.newClip(t, true) }
        Btn(null, icon = Ic.PLUS, height = 52.dp, quiet = true, desc = "Leeren Baustein für ${t.name} anlegen") { vm.newClip(t, false) }
    }
}

/** Was man mit dem ausgewählten Baustein tun kann. */
@Composable
private fun ClipActions(vm: Studio) {
    val t = vm.track; val c = vm.clip
    Strip(Modifier.height(50.dp).padding(horizontal = 6.dp)) {
        if (t == null || c == null) { T("Wähle einen Baustein", color = C.dim); return@Strip }
        val col = C.track(t.color); val run = vm.previewTrack == t.id && vm.previewClip == c.id
        Btn(if (run) "Stopp" else c.name, icon = if (run) Ic.STOP else Ic.PLAY, on = true, color = col, desc = "Baustein vorhören") { vm.preview(t.id, c.id) }
        Seg(listOf("Solo", "Im Song"), if (vm.withSong) 1 else 0, Modifier.width(132.dp), height = 40.dp) { vm.changeWithSong(it == 1) }
        Btn("Einfügen", icon = Ic.PLUS, desc = "Am Marker einfügen") { val at = vm.place?.takeIf { it.clip == c.id }?.end ?: vm.cursor; vm.drop(t, c, at); vm.cursor = at + c.bars }
        if (t.kind != Kind.AUDIO) Btn("Noten", icon = Ic.EDIT, desc = "Noten bearbeiten") { vm.open(Area.NOTES) }
        Btn("Variation", icon = Ic.SHUFFLE) { vm.duplicateClip(t, c, true) }
        Btn(null, icon = Ic.MORE, desc = "Mehr zum Baustein") { vm.sheet = Sheet.ClipMenu(t.id, c.id) }
    }
}

@Composable
private fun ClipChip(vm: Studio, drag: DragState, t: Track, c: Clip) {
    val col = C.track(t.color); val sel = vm.trackId == t.id && vm.clipId == c.id
    var origin by remember { mutableStateOf(Offset.Zero) }
    val cc by rememberUpdatedState(c); val tt by rememberUpdatedState(t)
    Box(Modifier.width((84 + 7 * (c.bars.coerceAtMost(8) - 1)).dp).height(52.dp).clip(Corner).background(C.deep(col, if (sel) 0.52f else 0.74f)).semantics { contentDescription = "Baustein ${t.name} ${c.name}" }
        .onGloballyPositioned { origin = it.positionInRoot() }
        .pointerInput(Unit) {
            awaitEachGesture {
                val d = awaitFirstDown(requireUnconsumed = false); val mouse = d.type == PointerType.Mouse
                val deadline = System.nanoTime() / 1_000_000 + 260
                var dragging = false
                while (true) {
                    val e = if (!dragging && !mouse) withTimeoutOrNull(Math.max(1L, deadline - System.nanoTime() / 1_000_000)) { awaitPointerEvent() } else awaitPointerEvent()
                    // Finger: kurz halten, dann ziehen (sonst rollt die Liste). Maus: sofort ziehen.
                    if (e == null) { dragging = true; vm.selectClip(tt.id, cc.id); drag.track = tt; drag.clip = cc; drag.pos = origin + d.position; continue }
                    val p = e.changes.firstOrNull { it.id == d.id } ?: break
                    if (!p.pressed) { if (!dragging && !p.isConsumed) vm.preview(tt.id, cc.id); break }
                    if (!dragging) {
                        if (p.isConsumed) break
                        if ((p.position - d.position).getDistance() > viewConfiguration.touchSlop) { if (mouse) { dragging = true; vm.selectClip(tt.id, cc.id); drag.track = tt; drag.clip = cc } else break }
                    }
                    if (dragging) { drag.pos = origin + p.position; p.consume() }
                }
                if (dragging) { val b = drag.barAt(drag.pos); drag.clip = null; drag.track = null; if (b >= 0) vm.drop(tt, cc, b) }
            }
        }) {
        Canvas(Modifier.fillMaxSize()) {
            vm.rev
            val a = c.audio
            if (a != null) vm.wave(a)?.let { miniWave(it, col, 6f, size.height * 0.4f, size.width - 12, size.height * 0.5f, c.bars * 240.0 / vm.song.bpm) }
            else miniNotes(c, col, 6.dp.toPx(), size.height * 0.46f, size.width - 12.dp.toPx(), size.height * 0.42f)
            if (vm.previewTrack == t.id && vm.previewClip == c.id) { val x = (vm.clipTick() / c.ticks).toFloat().coerceIn(0f, 1f); drawRect(C.glow, Offset(x * size.width, 0f), Size(2.dp.toPx(), size.height)) }
            if (sel) drawRect(C.text, Offset(1f, 1f), Size(size.width - 2, size.height - 2), style = Stroke(1.5.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth().padding(start = 7.dp, end = 6.dp, top = 4.dp)) { T(c.name, Modifier.weight(1f), size = 13, weight = 600); T("${c.bars}", size = 12, color = C.dim) }
    }
}
