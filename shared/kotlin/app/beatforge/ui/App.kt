package app.beatforge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.beatforge.song.*
import app.beatforge.studio.Area
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Baustein, der gerade mit dem Finger oder der Maus gezogen wird. */
class DragState {
    var track by mutableStateOf<Track?>(null)
    var clip by mutableStateOf<Clip?>(null)
    var pos by mutableStateOf(Offset.Zero)
    /** Von der Zeitachse gesetzt: Takt unter einer Bildschirmposition, oder -1. */
    var barAt: (Offset) -> Int = { -1 }
    val active get() = clip != null
}

/** @param drive false: die Prüfung ruft onFrame selbst auf */
@Composable
fun App(vm: Studio, drive: Boolean = true) {
    if (drive) LaunchedEffect(vm) { while (isActive) withFrameNanos { vm.onFrame() } }
    val drag = remember { DragState() }
    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 680.dp
        SideEffect { vm.wide = wide }
        if (wide) WideLayout(vm, drag, maxHeight) else NarrowLayout(vm, drag)
        // gezogener Baustein folgt dem Zeiger
        val dc = drag.clip; val dt = drag.track
        if (dc != null && dt != null) Box(Modifier.offset { IntOffset((drag.pos.x - 40.dp.toPx()).toInt(), (drag.pos.y - 30.dp.toPx()).toInt()) }.size(96.dp, 44.dp).clip(Corner).background(C.track(dt.color).copy(alpha = 0.92f)).padding(8.dp)) { T("${dt.name} ${dc.name}", color = C.ink, weight = 700, size = 13) }
        Message(vm)
        SheetHost(vm)
    }
}

// ------------------------------------------------------------ Breit: Zeitachse oben, Arbeitsbereich unten

@Composable
private fun WideLayout(vm: Studio, drag: DragState, total: Dp) {
    var split by remember { mutableStateOf(0.47f) }
    val den = LocalDensity.current
    Column(Modifier.fillMaxSize()) {
        TopBar(vm)
        if (!vm.dockBig) Box(Modifier.fillMaxWidth().weight(split)) { Timeline(vm, drag, 148.dp, 42.dp) }
        // Reiterleiste ist zugleich der Griff zum Verschieben der Aufteilung
        Row(
            Modifier.fillMaxWidth().height(44.dp).background(C.bg).pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); split = (split + d.y / with(den) { total.toPx() }).coerceIn(0.2f, 0.75f) } }.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            for (a in listOf(Area.CLIPS, Area.NOTES, Area.SOUND, Area.FX, Area.MIX)) Tab(vm, a, vm.dock == a) { vm.dock = a }
            Spacer(Modifier.weight(1f))
            Context(vm)
            Btn(null, icon = if (vm.dockBig) Ic.SHRINK else Ic.EXPAND, quiet = true, desc = "Arbeitsbereich vergrößern") { vm.dockBig = !vm.dockBig }
        }
        Box(Modifier.fillMaxWidth().weight(if (vm.dockBig) 1f else 1f - split).background(C.bg)) { AreaView(vm, vm.dock, drag) }
    }
}

@Composable
private fun Tab(vm: Studio, a: Area, on: Boolean, onTap: () -> Unit) {
    val c = vm.track?.let { C.track(it.color) } ?: C.text
    val col = if (a == Area.MIX || a == Area.CLIPS) C.text else c
    Box(Modifier.fillMaxHeight().tap { onTap() }.drawBehind { if (on) drawRect(col, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx())) }.padding(horizontal = 13.dp), contentAlignment = Alignment.Center) {
        T(a.label, size = 15, color = if (on) C.text else C.dim, weight = if (on) 600 else 500)
    }
}

/** Zeigt, worauf sich der Arbeitsbereich bezieht: Spur und Baustein. */
@Composable
private fun Context(vm: Studio) {
    val t = vm.track ?: return
    Row(Modifier.height(36.dp).clip(Corner).tap { pickTrack(vm) }.semantics { contentDescription = "Spur wählen" }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Dot(C.track(t.color)); T(t.name, size = 15, weight = 600)
        val c = vm.clip; if (c != null) T("Baustein ${c.name}", size = 14, color = C.dim)
        Icon(Ic.DOWN, C.faint, 11.dp)
    }
}

fun pickTrack(vm: Studio) { val l = vm.song.tracks; vm.sheet = Sheet.Pick("Spur wählen", l.map { it.name }, l.indexOfFirst { it.id == vm.trackId }, 2) { vm.selectTrack(l[it].id) } }

// ------------------------------------------------------------ Schmal: ein Bereich je Seite, Transport und Navigation unten

@Composable
private fun NarrowLayout(vm: Studio, drag: DragState) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Btn(null, icon = Ic.MENU, quiet = true, desc = "Songs") { vm.sheet = Sheet.Songs }
        Column(Modifier.weight(1f).tap { vm.sheet = Sheet.Songs }) {
            vm.rev
            T(vm.song.name, size = 16, weight = 600)
        }
        Btn(null, icon = Ic.UNDO, quiet = true, enabled = vm.canUndo, desc = "Rückgängig") { vm.undo() }
        Btn(null, icon = Ic.REDO, quiet = true, enabled = vm.canRedo, desc = "Wiederholen") { vm.redo() }
        Spacer(Modifier.width(4.dp))
        Btn(null, icon = Ic.EXPORT, desc = "Exportieren") { vm.sheet = Sheet.ExportSheet }
    }
    val area = if (vm.area == Area.CLIPS) Area.SONG else vm.area
    if (area != Area.SONG && area != Area.MIX) Row(Modifier.fillMaxWidth().height(40.dp).background(C.panel).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) { Context(vm) }
    Box(Modifier.fillMaxWidth().weight(1f)) { AreaView(vm, area, drag) }
    // Transport
    Row(Modifier.fillMaxWidth().background(C.panel).padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        PlayButtons(vm); Position(vm, Modifier.weight(1f)); TempoKey(vm, true)
    }
    Row(Modifier.fillMaxWidth().height(50.dp).background(C.bg)) {
        for (a in listOf(Area.SONG, Area.NOTES, Area.SOUND, Area.FX, Area.MIX)) {
            val on = a == area; val col = vm.track?.takeIf { a != Area.SONG && a != Area.MIX }?.let { C.track(it.color) } ?: C.text
            Column(Modifier.weight(1f).fillMaxHeight().tap { vm.area = a }.semantics { contentDescription = a.label }.drawBehind { if (on) drawRect(col, Offset.Zero, Size(size.width, 3.dp.toPx())) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(when (a) { Area.SONG -> Ic.SPLIT; Area.NOTES -> Ic.EDIT; Area.SOUND -> Ic.WAVE; Area.FX -> Ic.CURVE; else -> Ic.MENU }, if (on) C.text else C.faint, 15.dp)
                Spacer(Modifier.height(3.dp)); T(if (a == Area.MIX) "Mix" else a.label, size = 12, color = if (on) C.text else C.dim, weight = if (on) 600 else 500)
            }
        }
    }
}

@Composable
private fun AreaView(vm: Studio, a: Area, drag: DragState) {
    when (a) {
        Area.SONG -> Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f)) { Timeline(vm, drag, 76.dp, 42.dp) }; ShelfStrip(vm, drag) }
        Area.CLIPS -> Shelf(vm, drag)
        Area.NOTES -> NotesView(vm)
        Area.SOUND -> SoundView(vm)
        Area.FX -> FxView(vm)
        Area.MIX -> MixView(vm)
    }
}

// ------------------------------------------------------------ Kopfleiste und Transport

@Composable
private fun TopBar(vm: Studio) = Row(Modifier.fillMaxWidth().height(54.dp).background(C.panel).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    Btn(null, icon = Ic.MENU, quiet = true, desc = "Songs") { vm.sheet = Sheet.Songs }
    Box(Modifier.weight(1f).height(40.dp).clip(Corner).tap { vm.sheet = Sheet.Songs }, contentAlignment = Alignment.CenterStart) { vm.rev; T(vm.song.name, size = 17, weight = 600) }
    Btn(null, icon = Ic.UNDO, quiet = true, enabled = vm.canUndo, desc = "Rückgängig") { vm.undo() }
    Btn(null, icon = Ic.REDO, quiet = true, enabled = vm.canRedo, desc = "Wiederholen") { vm.redo() }
    Spacer(Modifier.width(4.dp))
    PlayButtons(vm); Position(vm, Modifier.width(84.dp)); TempoKey(vm, false)
    Meter(vm, Modifier.width(54.dp).height(30.dp))
    Btn("Export", icon = Ic.EXPORT, on = true, desc = "Exportieren") { vm.sheet = Sheet.ExportSheet }
}

@Composable
fun PlayButtons(vm: Studio) {
    Btn(null, icon = Ic.START, quiet = true, desc = "Zum Anfang") { vm.setMarker(0) }
    Btn(null, Modifier.width(54.dp), icon = if (vm.playing) Ic.STOP else Ic.PLAY, on = true, color = if (vm.recordingVoice || vm.keyRecord) C.glow else C.text, desc = if (vm.playing) "Stopp" else "Song abspielen") { vm.togglePlay() }
    vm.rev
    Btn(null, icon = Ic.LOOP, on = vm.song.loopOn, desc = "Loop") { vm.toggleLoop() }
}

/** Takt und Schlag; zählt beim Einzählen rückwärts mit. */
@Composable
private fun Position(vm: Studio, modifier: Modifier) = Box(modifier.height(40.dp), contentAlignment = Alignment.Center) {
    val t = vm.tick
    if (vm.countIn > 0) T("${vm.countIn}", size = 22, color = C.glow, weight = 700)
    else T("${(t / BAR).toInt() + 1}.${((t % BAR) / BEAT).toInt() + 1}", size = 20, weight = 600)
}

@Composable
private fun TempoKey(vm: Studio, small: Boolean) {
    vm.rev; val s = vm.song
    Box(Modifier.height(40.dp).clip(Corner).background(C.raised).tap { vm.sheet = Sheet.Settings }.semantics { contentDescription = "Tempo und Tonart" }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        if (small) Column(horizontalAlignment = Alignment.CenterHorizontally) { T("${s.bpm} BPM", size = 13, weight = 600); T("${Theory.NOTES[s.root]} ${Theory.SCALES[s.scale]}", size = 12, color = C.dim) }
        else T("${s.bpm} BPM   ${Theory.NOTES[s.root]} ${Theory.SCALES[s.scale]}", size = 15, weight = 600)
    }
}

/** Ausgangspegel; die untere Linie zeigt, wie stark der Limiter eingreift. */
@Composable
fun Meter(vm: Studio, modifier: Modifier) = Box(modifier.drawBehind {
    vm.frame
    val h = size.height * 0.36f
    for ((i, v) in floatArrayOf(vm.meterL, vm.meterR).withIndex()) {
        val y = i * (h + 2.dp.toPx())
        drawRect(C.raised, Offset(0f, y), Size(size.width, h))
        val x = meterPos(v); drawRect(if (v > 0.96f) C.glow else C.text, Offset(0f, y), Size(size.width * x, h))
    }
    val red = (1f - vm.limit).coerceIn(0f, 1f) * 2f
    drawRect(C.glow, Offset(size.width * (1f - red.coerceAtMost(1f)), size.height - 2.dp.toPx()), Size(size.width * red.coerceAtMost(1f), 2.dp.toPx()))
})
fun meterPos(v: Float): Float = if (v < 0.0025f) 0f else ((20 * Math.log10(v.toDouble()) + 52) / 52).toFloat().coerceIn(0f, 1f)

@Composable
private fun BoxScope.Message(vm: Studio) {
    val m = vm.message ?: return
    LaunchedEffect(m) { delay(4200); vm.message = null }
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = if (vm.wide) 18.dp else 116.dp, start = 12.dp, end = 12.dp).widthIn(max = 520.dp).clip(Corner).background(C.text).tap { vm.message = null }.padding(horizontal = 14.dp, vertical = 10.dp)) { T(m, color = C.ink, size = 14, weight = 600, lines = 3) }
}
