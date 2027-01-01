package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.song.*
import app.beatforge.sound.Eq8
import app.beatforge.sound.Plugins
import app.beatforge.studio.Area
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio

/** Effekte der gewählten Spur – bei Drums wahlweise des ganzen Kits oder eines Pads. */
@Composable
fun FxView(vm: Studio) {
    vm.rev; val t = vm.track ?: return; val col = C.track(t.color)
    val drums = t.kind == Kind.DRUMS
    val s = if (drums && !vm.wholeKit) t.pads[vm.padIndex].strip else t.strip
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (drums) { Seg(listOf("Ganzes Kit", "Einzelnes Pad"), if (vm.wholeKit) 0 else 1, Modifier.fillMaxWidth(), col) { vm.wholeKit = it == 0 }; if (!vm.wholeKit) PadPicker(vm, t) }
        val title = if (drums && !vm.wholeKit) t.pads[vm.padIndex].name else t.name
        @Composable fun eq(m: Modifier) = Panel("Equalizer – $title", m, side = { Btn("Gerade", height = 32.dp, quiet = true, desc = "Equalizer zurücksetzen") { vm.begin(); s.eq.fill(0f); vm.touched() } }) { EqGraph(vm, s, col, Modifier.fillMaxWidth().height(if (vm.wide) 168.dp else 150.dp)) }
        @Composable fun space(m: Modifier) = Panel("Raum und Farbe", m, side = { Btn("Verlauf", icon = Ic.CURVE, height = 32.dp, quiet = true, desc = "Verlauf im Baustein zeichnen") { notesState().lane = Lane.FILTER; notesState().showLane = true; vm.open(Area.NOTES) } }) {
            Tiles(104.dp, listOf(
                { k -> Value("Hall", s.rev, 0f, 1f, pct(s.rev), col, k, onStart = { vm.begin() }) { s.rev = it; vm.touched() } },
                { k -> Value("Echo", s.del, 0f, 1f, pct(s.del), col, k, onStart = { vm.begin() }) { s.del = it; vm.touched() } },
                { k -> Value("Filter", s.filter, -1f, 1f, if (s.filter < -0.01f) "dunkler ${Math.round(-s.filter * 100)}" else if (s.filter > 0.01f) "dünner ${Math.round(s.filter * 100)}" else "offen", col, k, default = 0f, center = true, onStart = { vm.begin() }) { s.filter = if (Math.abs(it) < 0.03f) 0f else it; vm.touched() } },
                { k -> Value("Verzerrung", s.drive, 0f, 1f, pct(s.drive), col, k, onStart = { vm.begin() }) { s.drive = it; vm.touched() } }
            ) + (if (drums && !vm.wholeKit) emptyList() else listOf<@Composable (Modifier) -> Unit>(
                { k -> Value("Sidechain", s.duck, 0f, 1f, if (vm.song.sidechain) pct(s.duck) else "aus", col, k, default = 0.5f, off = !vm.song.sidechain, onTap = { vm.begin(); vm.song.sidechain = !vm.song.sidechain; vm.touched() }, onStart = { vm.begin(); vm.song.sidechain = true }) { s.duck = it; vm.touched() } }
            )) + listOf<@Composable (Modifier) -> Unit>({ k -> Value("Panorama", s.pan, -1f, 1f, panText(s.pan), col, k, default = 0f, center = true, onStart = { vm.begin() }) { s.pan = if (Math.abs(it) < 0.04f) 0f else it; vm.touched() } }))
            if (!(drums && !vm.wholeKit)) Hint("Sidechain: Die Kick drückt diese Spur kurz weg. Antippen schaltet es für den ganzen Song ein oder aus.")
        }
        if (vm.wide) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { eq(Modifier.weight(1.1f)); space(Modifier.weight(1f)) } else { eq(Modifier); space(Modifier) }
        Panel("Plugins") {
            Tiles(if (vm.wide) 124.dp else 104.dp, Plugins.NAMES.indices.map { i -> { m: Modifier ->
                val on = s.plug[i] > 0f
                Value(Plugins.NAMES[i], s.plug[i], 0f, 1f, if (on) pct(s.plug[i]) else "aus", col, m, default = 0.5f, off = !on, onTap = { vm.begin(); s.plug[i] = if (on) 0f else 0.5f; vm.touched() }, onStart = { vm.begin() }) { s.plug[i] = it; vm.touched() }
            } })
            Hint("Antippen schaltet ein und aus, wischen stellt die Stärke ein. " + (Plugins.NAMES.indices.filter { s.plug[it] > 0f }.joinToString(". ") { Plugins.NAMES[it] + " " + Plugins.HINTS[it] }.let { if (it.isEmpty()) "" else "$it." }))
        }
    }
}

/** Equalizer-Kurve: die acht Punkte anfassen und ziehen. */
@Composable
private fun EqGraph(vm: Studio, s: Strip, col: Color, modifier: Modifier) {
    val font = LocalFont.current; val tm = rememberTextMeasurer(32); val st = remember(font) { TextStyle(color = C.dim, fontSize = 12.sp, fontFamily = font) }
    val cur by rememberUpdatedState(s); var active by remember { mutableIntStateOf(-1) }
    fun fx(f: Double) = (Math.log(f / 30.0) / Math.log(20000.0 / 30.0)).toFloat()
    Canvas(modifier.clip(Corner).background(C.bg).semantics { contentDescription = "Equalizer" }.pointerInput(Unit) {
        awaitEachGesture {
            val d = awaitFirstDown(); d.consume(); var b = 0; var m = 1e9f
            for (i in 0 until 8) { val x = fx(Eq8.FREQS[i]) * size.width; if (Math.abs(x - d.position.x) < m) { m = Math.abs(x - d.position.x); b = i } }
            active = b; var begun = false
            fun put(y: Float) { var g = 1f - y / (size.height - 18.dp.toPx()) * 2f; if (Math.abs(g) < 0.05f) g = 0f; cur.eq[b] = g.coerceIn(-1f, 1f); vm.touched() }
            while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break; if (!begun) { if ((c.position - d.position).getDistance() < 3.dp.toPx()) continue; begun = true; vm.begin() }; put(c.position.y); c.consume() }
            if (!begun) { vm.begin(); put(d.position.y) }; active = -1
        }
    }) {
        vm.rev
        val h = size.height - 18.dp.toPx(); fun y(db: Double) = (h / 2 - db / Eq8.RANGE_DB * h / 2).toFloat()
        for (db in intArrayOf(-10, -5, 0, 5, 10)) drawRect(if (db == 0) C.high else C.line.copy(alpha = 0.6f), Offset(0f, y(db.toDouble())), Size(size.width, 1f))
        val p = Path(); val n = 120
        for (i in 0..n) { val x = i / n.toFloat(); val f = 30.0 * Math.pow(20000.0 / 30.0, x.toDouble()); val yy = y(Eq8.curveDb(s.eq, f).coerceIn(-15.0, 15.0)); if (i == 0) p.moveTo(0f, yy) else p.lineTo(x * size.width, yy) }
        drawPath(p, col, style = Stroke(2.dp.toPx())); p.lineTo(size.width, h / 2); p.lineTo(0f, h / 2); p.close(); drawPath(p, col.copy(alpha = 0.14f))
        for (i in 0 until 8) { val x = fx(Eq8.FREQS[i]) * size.width; val yy = y(s.eq[i] * Eq8.RANGE_DB); val q = (if (i == active) 8 else 6).dp.toPx(); drawRect(C.bg, Offset(x - q - 2, yy - q - 2), Size(q * 2 + 4, q * 2 + 4)); drawRect(if (i == active) C.text else col, Offset(x - q, yy - q), Size(q * 2, q * 2)); label(tm, st.copy(color = if (i == active) C.text else C.dim), if (i == active) num(s.eq[i] * 15f) + " dB" else Eq8.LABELS[i], x - 10.dp.toPx(), h + 1.dp.toPx(), 60.dp.toPx()) }
    }
}

// ------------------------------------------------------------ Mischpult

@Composable
fun MixView(vm: Studio) {
    vm.rev; val song = vm.song
    @Composable fun master(m: Modifier) = Column(m.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Panel("Summe") {
            Meter(vm, Modifier.fillMaxWidth().height(20.dp))
            Tiles(104.dp, listOf(
                { k -> Value("Lautstärke", song.masterVol, 0f, 1f, dbText(song.masterVol * 0.941f), C.text, k, default = 0.85f, onStart = { vm.begin() }) { song.masterVol = it; vm.touched() } },
                { k -> Value("Kompressor", song.masterComp, 0f, 1f, pct(song.masterComp), C.text, k, default = 0.35f, onStart = { vm.begin() }) { song.masterComp = it; vm.touched() } },
                { k -> Btn(if (song.sidechain) "Sidechain an" else "Sidechain aus", k, on = song.sidechain, height = 48.dp) { vm.begin(); song.sidechain = !song.sidechain; vm.touched() } },
                { k -> Value("Lebendigkeit", song.human, 0f, 1f, pct(song.human), C.text, k, default = 0.5f, onStart = { vm.begin() }) { song.human = it; vm.touched() } }
            ))
        }
        Panel("Hall und Echo") {
            Tiles(104.dp, listOf(
                { k -> Value("Raumgröße", song.room, 0f, 1f, if (song.room < 0.25f) "Zimmer" else if (song.room < 0.5f) "Saal" else if (song.room < 0.75f) "Halle" else "Kathedrale", C.text, k, default = 0.45f, onStart = { vm.begin() }) { song.room = it; vm.touched() } },
                { k -> Value("Dunkel", song.roomDamp, 0f, 1f, pct(song.roomDamp), C.text, k, default = 0.4f, onStart = { vm.begin() }) { song.roomDamp = it; vm.touched() } },
                { k -> val l = intArrayOf(1, 2, 3, 4, 6, 8); Choice("Echo-Zeit", ECHO[l.indexOf(song.echoSteps).coerceAtLeast(0)], k) { vm.sheet = Sheet.Pick("Echo-Zeit", ECHO.toList(), l.indexOf(song.echoSteps), 2) { vm.begin(); song.echoSteps = l[it]; vm.touched() } } },
                { k -> Value("Wiederholung", song.echoFeedback, 0f, 0.85f, pct(song.echoFeedback), C.text, k, default = 0.45f, onStart = { vm.begin() }) { song.echoFeedback = it; vm.touched() } }
            ))
            Hint("Wie viel jede Spur davon bekommt, stellst du unter „Effekte“ ein.")
        }
    }
    if (vm.wide) Row(Modifier.fillMaxSize().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Strip(Modifier.weight(1f).fillMaxHeight(), 4.dp) { for (t in song.tracks) Channel(vm, t, Modifier.width(74.dp).fillMaxHeight()) }
        master(Modifier.width(286.dp).fillMaxHeight())
    } else Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Strip(Modifier.weight(1f).fillMaxWidth(), 4.dp) { for (t in song.tracks) Channel(vm, t, Modifier.width(74.dp).fillMaxHeight()) }
        master(Modifier.fillMaxWidth().heightIn(max = 260.dp))
    }
}
private val ECHO = arrayOf("1/16", "1/8", "3/16", "1/4", "3/8", "1/2")

@Composable
private fun Channel(vm: Studio, t: Track, modifier: Modifier) {
    val col = C.track(t.color); val s = t.strip; val cur by rememberUpdatedState(s)
    Column(modifier.clip(Corner).background(if (t.id == vm.trackId) C.raised else C.panel).padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.fillMaxWidth().height(26.dp).tap { vm.selectTrack(t.id) }, contentAlignment = Alignment.Center) { T(t.name, size = 13, weight = 600, color = if (s.mute) C.faint else C.text) }
        Value("", s.pan, -1f, 1f, panText(s.pan), col, Modifier.fillMaxWidth(), default = 0f, center = true, height = 28.dp, onStart = { vm.begin() }) { s.pan = if (Math.abs(it) < 0.05f) 0f else it; vm.touched() }
        // Fader: senkrecht ziehen, Doppeltipp = 0 dB; dahinter der Pegel
        Box(Modifier.fillMaxWidth().weight(1f).clip(Corner).background(C.bg).semantics { contentDescription = "Fader ${t.name}" }
            .pointerInput(t.id) { detectTapGestures(onDoubleTap = { vm.begin(); cur.vol = 0.8f; vm.touched() }, onTap = { vm.selectTrack(t.id) }) }
            .pointerInput(t.id) { awaitEachGesture { val d = awaitFirstDown(requireUnconsumed = false); var on = false; var last = d.position.y
                while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break
                    if (!on) { val dy = Math.abs(c.position.y - d.position.y); if (Math.abs(c.position.x - d.position.x) > viewConfiguration.touchSlop && dy < viewConfiguration.touchSlop) break; if (dy > viewConfiguration.touchSlop * 0.7f) { on = true; vm.begin(); last = c.position.y } }
                    if (on) { cur.vol = (cur.vol - (c.position.y - last) / size.height).coerceIn(0f, 1f); last = c.position.y; vm.touched(); c.consume() } } } }
            .drawBehind {
                vm.frame; vm.rev
                val m = meterPos(vm.meters[t.id] ?: 0f); drawRect(col.copy(alpha = 0.34f), Offset(0f, size.height * (1 - m)), Size(size.width, size.height * m))
                val z = size.height * 0.2f; drawRect(C.high, Offset(0f, z), Size(size.width, 1f))
                val y = size.height * (1 - s.vol); drawRect(col, Offset(0f, (y - 3.dp.toPx()).coerceIn(0f, size.height - 6.dp.toPx())), Size(size.width, 6.dp.toPx()))
            })
        T(dbText(s.vol), size = 12, color = C.dim)
        Row { Mini("M", s.mute, C.text, "Stumm ${t.name}") { vm.begin(); s.mute = !s.mute; vm.touched() }; Mini("S", s.solo, col, "Solo ${t.name}") { vm.begin(); s.solo = !s.solo; vm.touched() } }
    }
}
