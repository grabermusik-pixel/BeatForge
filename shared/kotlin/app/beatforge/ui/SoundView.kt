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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.beatforge.song.*
import app.beatforge.sound.*
import app.beatforge.studio.OwnSound
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio

private var soundCat by mutableIntStateOf(-1)
private var expert by mutableStateOf(false)
internal fun openExpert(on: Boolean) { expert = on }

/** Klang der gewählten Spur: links aussuchen, rechts formen. */
@Composable
fun SoundView(vm: Studio) {
    vm.rev; val t = vm.track ?: return
    when (t.kind) {
        Kind.DRUMS -> PadView(vm, t)
        Kind.AUDIO -> VoiceView(vm, t)
        Kind.SYNTH -> Column(Modifier.fillMaxSize()) {
            if (vm.wide) Row(Modifier.fillMaxWidth().weight(1f)) {
                Browser(vm, t, Modifier.width(286.dp).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Editor(vm, t) }
            } else Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                var open by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Choice("Klang", t.patch.name, Modifier.weight(1f), C.track(t.color)) { open = !open }; Btn(null, icon = Ic.PLAY, height = 48.dp, desc = "Anspielen") { vm.demo() } }
                if (open) Browser(vm, t, Modifier.fillMaxWidth().height(330.dp))
                Editor(vm, t)
            }
            if (vm.keyboard) Keyboard(vm, 88.dp)
        }
    }
}

private fun roleCat(r: Role) = when (r) { Role.BASS -> 0; Role.CHORDS -> 6; Role.ARP -> 2; else -> 1 }

@Composable
private fun Browser(vm: Studio, t: Track, modifier: Modifier) {
    val col = C.track(t.color)
    var cat by remember(t.id) { mutableIntStateOf(Library.find(t.patch.name)?.cat ?: roleCat(t.role)) }
    Row(modifier.background(C.panel)) {
        Column(Modifier.width(128.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
            for (i in -1 until Library.CATS.size) { val on = i == cat
                Box(Modifier.fillMaxWidth().height(38.dp).background(if (on) C.raised else C.panel).tap { cat = i }.padding(start = 10.dp), contentAlignment = Alignment.CenterStart) { T(if (i < 0) "Eigene" else Library.CATS[i], size = 13, color = if (on) C.text else C.dim, weight = if (on) 600 else 500) } }
        }
        Column(Modifier.weight(1f).fillMaxHeight().background(C.raised).verticalScroll(rememberScrollState())) {
            if (cat < 0) {
                if (vm.ownSounds.isEmpty()) Hint("Noch keine eigenen Klänge. Forme einen Klang und tippe auf „Speichern“.", Modifier.padding(10.dp))
                for (s in vm.ownSounds) Row(Modifier.fillMaxWidth().height(40.dp).tap { vm.chooseOwn(s) }.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) { T(s.name, Modifier.weight(1f), size = 14, color = if (s.name == t.patch.name) col else C.text); Btn(null, icon = Ic.TRASH, quiet = true, height = 36.dp, desc = "${s.name} löschen") { vm.sheet = Sheet.Confirm("Klang löschen?", "„${s.name}“ verschwindet aus der Liste. Songs, die ihn benutzen, behalten ihn.", "Löschen") { vm.removeOwn(s) } } }
            } else for (s in Library.inCat(cat)) { val on = s.name == t.patch.name
                Box(Modifier.fillMaxWidth().height(38.dp).background(if (on) col else Color.Transparent).tap { vm.chooseSound(s) }.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) { T(s.name, size = 14, color = if (on) C.ink else C.text, weight = if (on) 600 else 500) } }
        }
    }
}

@Composable
private fun Editor(vm: Studio, t: Track) {
    vm.rev
    val p = t.patch; val v = p.v; val col = C.track(t.color)
    fun set(i: Int, x: Float) = vm.setParam(i, x)
    val def = remember(p.name, t.id) { Library.find(p.name)?.patch()?.v ?: Patch.defaults() }
    fun tile(label: String, i: Int, min: Float, max: Float, log: Boolean = false, center: Boolean = false, fmt: (Float) -> String): @Composable (Modifier) -> Unit = { m -> Value(label, v[i], min, max, fmt(v[i]), col, m, default = def[i].coerceIn(min, max), log = log, center = center, onStart = { vm.begin() }) { set(i, it) } }
    val sec: (Float) -> String = { if (it < 1f) "${Math.round(it * 1000)} ms" else num(it) + " s" }
    val hz: (Float) -> String = { if (it < 1000) "${Math.round(it)} Hz" else num(it / 1000) + " kHz" }
    val ht: (Float) -> String = { val n = Math.round(it); (if (n > 0) "+" else if (n < 0) "−" else "") + Math.abs(n) + " HT" }
    fun pick(label: String, i: Int, opts: Array<String>): @Composable (Modifier) -> Unit = { m -> Choice(label, opts[v[i].toInt().coerceIn(0, opts.size - 1)], m) { vm.sheet = Sheet.Pick(label, opts.toList(), v[i].toInt(), 2) { vm.begin(); set(i, it.toFloat()); vm.demo() } } }

    Panel(p.name, side = {
        Btn("Anspielen", icon = Ic.PLAY, height = 34.dp, quiet = true) { vm.demo() }
        Btn("Speichern", icon = Ic.CHECK, height = 34.dp) { vm.sheet = Sheet.Name("Klang speichern", p.name) { vm.storeSound(it) } }
        if (vm.wide) Btn("Tasten", icon = Ic.KEYS, on = vm.keyboard, height = 34.dp) { vm.keyboard = !vm.keyboard }
    }) {
        Tiles(104.dp, listOf<Cell>(
            tile("Helligkeit", Patch.CUTOFF, 60f, 12000f, log = true, fmt = hz),
            { m -> Value("Biss", bite(v), 0f, 1f, pct(bite(v)), col, m, default = bite(def), onStart = { vm.begin() }) { x -> v[Patch.DRIVE] = 1f + x * x * 3f; set(Patch.RES, x * 0.85f) } },
            tile("Anschlag", Patch.ATTACK, 0.001f, 2f, log = true, fmt = sec),
            tile("Ausklang", Patch.RELEASE, 0.02f, 4f, log = true, fmt = sec),
            { m -> Value("Breite", v[Patch.WIDTH], 0f, 1f, pct(v[Patch.WIDTH]), col, m, default = def[Patch.WIDTH], onStart = { vm.begin() }) { x -> if (x > 0.05f && v[Patch.UNISON] < 2f) { v[Patch.UNISON] = 3f; if (v[Patch.DETUNE] < 0.002f) v[Patch.DETUNE] = 0.007f }; set(Patch.WIDTH, x) } },
            { m -> Value("Bewegung", Math.abs(v[Patch.L1_AMT]), 0f, 1f, pct(Math.abs(v[Patch.L1_AMT])), col, m, default = def[Patch.L1_AMT], onStart = { vm.begin() }) { x -> if (v[Patch.L1_TARGET] < 1f) { v[Patch.L1_TARGET] = 1f; v[Patch.L1_RATE] = 1.5f }; set(Patch.L1_AMT, x) } },
            tile("Tiefe", Patch.SUB, 0f, 1f, fmt = ::pct),
            { m -> Value("Schmutz", (v[Patch.POST] - 1f) / 5f, 0f, 1f, pct((v[Patch.POST] - 1f) / 5f), col, m, default = (def[Patch.POST] - 1f) / 5f, onStart = { vm.begin() }) { x -> set(Patch.POST, 1f + x * 5f) } }
        ))
    }
    if (!expert) { Btn("Baukasten öffnen: Oszillatoren, Filter, Hüllkurve, Bewegung", Modifier.fillMaxWidth(), icon = Ic.DOWN) { expert = true }; return }

    val wave = v[Patch.WAVE].toInt()
    Panel("Oszillatoren", side = { Btn("Baukasten schließen", icon = Ic.UP, height = 34.dp, quiet = true) { expert = false } }) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.width(112.dp).height(48.dp).clip(Corner).background(C.bg)) { val q = Path(); val n = 90; for (i in 0..n) { val x = i / n.toFloat(); val y = shape(wave, (x * 2f) % 1f, v[Patch.MORPH]); val px = x * size.width; val py = size.height / 2 - y * size.height * 0.36f; if (i == 0) q.moveTo(px, py) else q.lineTo(px, py) }; drawPath(q, col, style = Stroke(2.dp.toPx())) }
            pick("Osz. 1", Patch.WAVE, Patch.WAVES)(Modifier.weight(1f))
        }
        Tiles(104.dp, buildList<Cell> {
            if (wave == 7) add(tile("Wellenform", Patch.MORPH, 0f, 1f, fmt = ::pct))
            if (wave == 3) { add(tile("FM-Verhältnis", Patch.FM_RATIO, 0.5f, 8f) { num(it, 2) }); add(tile("FM-Stärke", Patch.FM_INDEX, 0f, 8f) { num(it) }); add(tile("FM-Abklingen", Patch.FM_DECAY, 0.02f, 3f, log = true, fmt = sec)) }
            if (wave == 4) { add(tile("Saite klingt", Patch.KS_DECAY, 0.98f, 0.9995f) { pct((it - 0.98f) / 0.0195f) }); add(tile("Zupfhärte", Patch.KS_BRIGHT, 0.05f, 1f, fmt = ::pct)) }
            if (wave != 4 && wave != 5) { add(tile("Stimmen", Patch.UNISON, 1f, 7f) { "${Math.round(it)}" }); add(tile("Verstimmung", Patch.DETUNE, 0f, 0.03f) { num(it * 1731f, 0) + " ct" }) }
            add(cell { m -> Seg(listOf("Mehrstimmig", "Einstimmig"), if (p.mono) 1 else 0, m, col, 48.dp) { vm.begin(); set(Patch.MONO, it.toFloat()) } })
            if (p.mono) add(tile("Gleiten", Patch.GLIDE, 0f, 0.5f, fmt = sec))
        })
        if (wave != 4 && wave != 5) Tiles(104.dp, listOf<Cell>(
            pick("Osz. 2", Patch.O2_WAVE, Patch.OSC_WAVES), tile("Pegel 2", Patch.O2_LEVEL, 0f, 1f, fmt = ::pct), tile("Tonhöhe 2", Patch.O2_SEMI, -24f, 24f, center = true, fmt = ht), tile("Fein 2", Patch.O2_FINE, -50f, 50f, center = true) { "${Math.round(it)} ct" },
            pick("Osz. 3", Patch.O3_WAVE, Patch.OSC_WAVES), tile("Pegel 3", Patch.O3_LEVEL, 0f, 1f, fmt = ::pct), tile("Tonhöhe 3", Patch.O3_SEMI, -24f, 24f, center = true, fmt = ht), tile("Fein 3", Patch.O3_FINE, -50f, 50f, center = true) { "${Math.round(it)} ct" },
            tile("Rauschen", Patch.NOISE, 0f, 1f, fmt = ::pct)
        ))
    }
    Panel("Filter") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterCurve(v, col, Modifier.width(150.dp).height(92.dp)) { c, r -> v[Patch.RES] = r; set(Patch.CUTOFF, c) }.also { }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Seg(Patch.FILTER_TYPES.toList(), v[Patch.F_TYPE].toInt(), Modifier.fillMaxWidth(), col, 43.dp) { vm.begin(); set(Patch.F_TYPE, it.toFloat()) }
                Seg(listOf("Klar, 2-polig", "Warm, 4-polig"), if (v[Patch.LADDER] >= 0.5f) 1 else 0, Modifier.fillMaxWidth(), col, 43.dp) { vm.begin(); set(Patch.LADDER, it.toFloat()) }
            }
        }
        Tiles(104.dp, listOf<Cell>(tile("Resonanz", Patch.RES, 0f, 0.95f, fmt = ::pct), tile("Hüllkurve", Patch.FILT_ENV, 0f, 8000f, fmt = hz), tile("Hüllk.-Dauer", Patch.FILT_DECAY, 0.02f, 2f, log = true, fmt = sec), tile("Sättigung", Patch.DRIVE, 1f, 4f) { pct((it - 1) / 3) }))
    }
    Panel("Lautstärke-Hüllkurve") {
        Envelope(v, col, Modifier.fillMaxWidth().height(70.dp))
        Tiles(104.dp, listOf<Cell>(tile("Anstieg", Patch.ATTACK, 0.001f, 2f, log = true, fmt = sec), tile("Abfall", Patch.DECAY, 0.02f, 3f, log = true, fmt = sec), tile("Haltepegel", Patch.SUSTAIN, 0f, 1f, fmt = ::pct), tile("Ausklang", Patch.RELEASE, 0.02f, 4f, log = true, fmt = sec), tile("Tonsprung", Patch.PITCH_AMT, -24f, 36f, fmt = ht), tile("Sprungdauer", Patch.PITCH_DECAY, 0.005f, 1f, log = true, fmt = sec), tile("Pegel", Patch.LEVEL, 0.02f, 1.2f, log = true) { num((20 * Math.log10(it.toDouble())).toFloat()) + " dB" }))
    }
    Panel("Bewegung") {
        Hint("Zwei LFOs schwingen dauernd, die Hüllkurve läuft einmal je Ton. Wähle, was sie bewegen.")
        Tiles(104.dp, listOf<Cell>(
            pick("LFO 1 bewegt", Patch.L1_TARGET, Patch.MOD_TARGETS), pick("Form 1", Patch.L1_SHAPE, Patch.LFO_SHAPES), tile("Tempo 1", Patch.L1_RATE, 0.05f, 20f, log = true) { num(it, 2) + " Hz" }, tile("Stärke 1", Patch.L1_AMT, -1f, 1f, center = true, fmt = ::pct),
            pick("LFO 2 bewegt", Patch.L2_TARGET, Patch.MOD_TARGETS), pick("Form 2", Patch.L2_SHAPE, Patch.LFO_SHAPES), tile("Tempo 2", Patch.L2_RATE, 0.05f, 20f, log = true) { num(it, 2) + " Hz" }, tile("Stärke 2", Patch.L2_AMT, -1f, 1f, center = true, fmt = ::pct),
            pick("Hüllk. bewegt", Patch.M_TARGET, Patch.MOD_TARGETS), tile("Anstieg", Patch.M_ATTACK, 0.001f, 2f, log = true, fmt = sec), tile("Abfall", Patch.M_DECAY, 0.02f, 3f, log = true, fmt = sec), tile("Stärke", Patch.M_AMT, -1f, 1f, center = true, fmt = ::pct)
        ))
    }
}

private fun bite(v: FloatArray) = (v[Patch.RES] / 0.85f).coerceIn(0f, 1f)

private fun shape(w: Int, t: Float, morph: Float): Float {
    val sn = Math.sin(t * 2 * Math.PI).toFloat(); val saw = 2 * t - 1; val sq = if (t < 0.5f) 1f else -1f
    return when (w) { 0 -> saw; 1 -> sq; 2 -> sn; 3 -> Math.sin(t * 2 * Math.PI + 2.2 * Math.sin(t * 4 * Math.PI)).toFloat(); 4 -> (sn * (1 - t) + 0.5f * Math.sin(t * 8 * Math.PI).toFloat() * (1 - t)); 5 -> 0.7f * sn + 0.3f * Math.sin(t * 6 * Math.PI).toFloat(); 6 -> (Math.sin(t * 913.0) * Math.sin(t * 377.0)).toFloat(); else -> if (morph < 0.5f) sn * (1 - morph * 2) + saw * morph * 2 else saw * (2 - morph * 2) + sq * (morph * 2 - 1) }
}

/** Filterkurve zum Anfassen: waagerecht Frequenz, senkrecht Resonanz. */
@Composable
private fun FilterCurve(v: FloatArray, col: Color, modifier: Modifier, onChange: (Float, Float) -> Unit) {
    val ch by rememberUpdatedState(onChange)
    Canvas(modifier.clip(Corner).background(C.bg).semantics { contentDescription = "Filterkurve" }.pointerInput(v) {
        awaitEachGesture { val d = awaitFirstDown(); fun put(p: Offset) { val x = (p.x / size.width).coerceIn(0f, 1f); ch((60.0 * Math.pow(200.0, x.toDouble())).toFloat(), ((1f - p.y / size.height) * 1.1f).coerceIn(0f, 0.95f)) }; put(d.position); d.consume()
            while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; if (!c.pressed) break; put(c.position); c.consume() } }
    }) {
        val fc = (Math.log(v[Patch.CUTOFF] / 60.0) / Math.log(200.0)).toFloat().coerceIn(0f, 1f); val q = v[Patch.RES]; val ty = v[Patch.F_TYPE].toInt(); val steep = if (v[Patch.LADDER] >= 0.5f) 11f else 6.5f
        val p = Path(); val n = 80
        for (i in 0..n) { val x = i / n.toFloat(); val d = x - fc
            var g = when (ty) { 0 -> if (d > 0) -d * steep else 0f; 2 -> if (d < 0) d * steep else 0f; else -> -Math.abs(d) * steep }
            g += q * 1.1f * Math.exp(-d * d * 260.0).toFloat(); val y = size.height * (0.42f - g * 0.34f); if (i == 0) p.moveTo(0f, y) else p.lineTo(x * size.width, y) }
        drawPath(p, col, style = Stroke(2.dp.toPx())); drawRect(C.text, Offset(fc * size.width - 4.dp.toPx(), size.height * (0.42f - q * 0.374f) - 4.dp.toPx()), Size(8.dp.toPx(), 8.dp.toPx()))
    }
}

@Composable
private fun Envelope(v: FloatArray, col: Color, modifier: Modifier) = Canvas(modifier.clip(Corner).background(C.bg)) {
    fun len(s: Float) = (Math.log((1 + s * 30).toDouble()) / Math.log(121.0)).toFloat().coerceIn(0.01f, 1f)
    val a = len(v[Patch.ATTACK]); val d = len(v[Patch.DECAY]); val r = len(v[Patch.RELEASE]); val s = v[Patch.SUSTAIN]; val w = size.width / 3.4f; val h = size.height - 8
    fun y(x: Float) = 4 + h * (1 - x)
    val p = Path(); p.moveTo(0f, y(0f)); p.lineTo(a * w, y(1f)); p.quadraticBezierTo(a * w + d * w * 0.3f, y(s + (1 - s) * 0.15f), a * w + d * w, y(s)); val e = a * w + d * w + w * 0.4f; p.lineTo(e, y(s)); p.quadraticBezierTo(e + r * w * 0.3f, y(s * 0.15f), e + r * w, y(0f))
    drawPath(p, col, style = Stroke(2.dp.toPx())); p.lineTo(0f, y(0f)); p.close(); drawPath(p, col.copy(alpha = 0.14f))
}

// ------------------------------------------------------------ Drum-Pads

@Composable
private fun PadView(vm: Studio, t: Track) {
    vm.rev; val col = C.track(t.color); val p = t.pads[vm.padIndex]; var cat by remember(t.id, vm.padIndex) { mutableIntStateOf(DrumSounds.get(p.sound).cat) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PadPicker(vm, t)
        Panel(p.name, side = { Btn(null, icon = Ic.DICE, height = 34.dp, quiet = true, desc = "Anderes Kit würfeln") { vm.edit(t.id) { for (q in t.pads) { val l = DrumSounds.inCat(DrumSounds.get(q.sound).cat); q.sound = DrumSounds.index(l.random().name) } } } }) {
            Tiles(104.dp, listOf<Cell>(
                { m -> Value("Tonhöhe", p.tune, -12f, 12f, (if (p.tune > 0.05f) "+" else if (p.tune < -0.05f) "−" else "") + num(Math.abs(p.tune)) + " HT", col, m, default = 0f, center = true, onStart = { vm.begin() }) { p.tune = it; vm.touched() } },
                { m -> Value("Länge", p.decay, -1f, 1f, if (p.decay < -0.02f) "kürzer ${Math.round(-p.decay * 100)}" else if (p.decay > 0.02f) "länger ${Math.round(p.decay * 100)}" else "normal", col, m, default = 0f, center = true, onStart = { vm.begin() }) { p.decay = it; vm.touched() } },
                { m -> Value("Lautstärke", p.strip.vol, 0f, 1f, dbText(p.strip.vol), col, m, default = 0.7f, onStart = { vm.begin() }) { p.strip.vol = it; vm.touched() } },
                { m -> Value("Panorama", p.strip.pan, -1f, 1f, panText(p.strip.pan), col, m, default = 0f, center = true, onStart = { vm.begin() }) { p.strip.pan = it; vm.touched() } }
            ))
            Strip { DrumSounds.CATS.forEachIndexed { i, n -> Btn(n, on = i == cat, height = 36.dp) { cat = i } } }
            Tiles(128.dp, DrumSounds.inCat(cat).map { s -> cell { m -> Btn(s.name, m, on = s.name == p.name, color = col, height = 40.dp) { vm.edit(t.id) { p.sound = DrumSounds.index(s.name) }; vm.hear(vm.padIndex) } } })
        }
    }
}

/** Acht Pads als große Tasten: antippen wählt aus und spielt an. */
@Composable
fun PadPicker(vm: Studio, t: Track) = Tiles(if (vm.wide) 96.dp else 80.dp, (0 until Track.PADS).map { i -> cell { m ->
    val on = i == vm.padIndex && !vm.wholeKit; val q = t.pads[i]; val col = C.track(t.color)
    Box(m.height(46.dp).clip(Corner).background(if (on) col else C.raised).tap { vm.padIndex = i; vm.wholeKit = false; vm.hear(i) }.padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) { T(q.name, size = 13, color = if (on) C.ink else if (q.strip.mute) C.faint else C.text, weight = 600) }
} })

// ------------------------------------------------------------ Gesang

@Composable
private fun VoiceView(vm: Studio, t: Track) {
    vm.rev; val col = C.track(t.color); val x = t.voice
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Panel("Aufnehmen") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (vm.recordingVoice) "Aufnahme beenden" else "Aufnahme ab Takt ${vm.cursor + 1}", icon = if (vm.recordingVoice) Ic.STOP else Ic.REC, on = true, color = C.glow, height = 48.dp) { vm.toggleVoice() }
                if (vm.recordingVoice) { T(num(vm.voiceSeconds) + " s", size = 18, weight = 600); Canvas(Modifier.weight(1f).height(14.dp).background(C.bg)) { vm.frame; drawRect(C.glow, Offset.Zero, Size(size.width * meterPos(vm.micLevel), size.height)) } }
            }
            if (vm.recordingVoice && vm.countIn > 0) T("Gleich geht es los: ${vm.countIn}", size = 20, color = C.glow, weight = 700)
            Hint("Benutze Kopfhörer, damit der Song nicht mit aufs Mikrofon kommt. Nach einem Takt Vorzähler singst du zum Song; die Aufnahme landet als Baustein auf dieser Spur. Den Startpunkt setzt du mit einem Tipp in die Taktleiste.")
        }
        Panel("Stimmen-Modulator") {
            Tiles(116.dp, listOf<Cell>(
                { m -> Value("Tonhöhe", x.pitch, -12f, 12f, (if (x.pitch > 0.05f) "+" else if (x.pitch < -0.05f) "−" else "") + num(Math.abs(x.pitch)) + " HT", col, m, default = 0f, center = true, onStart = { vm.begin() }) { x.pitch = if (Math.abs(it) < 0.25f) 0f else Math.round(it * 2) / 2f; vm.touched() } },
                { m -> Choice("Zweite Stimme", HARM[HARM_V.indexOf(x.harmony).coerceAtLeast(0)], m) { vm.sheet = Sheet.Pick("Zweite Stimme", HARM.toList(), HARM_V.indexOf(x.harmony), 2) { vm.begin(); x.harmony = HARM_V[it]; vm.touched() } } },
                { m -> Value("Verdopplung", x.double, 0f, 1f, pct(x.double), col, m, default = 0f, onStart = { vm.begin() }) { x.double = it; vm.touched() } },
                { m -> Value("Roboter", x.robot, 0f, 1f, pct(x.robot), col, m, default = 0f, onStart = { vm.begin() }) { x.robot = it; vm.touched() } },
                { m -> Value("Telefon", x.phone, 0f, 1f, pct(x.phone), col, m, default = 0f, onStart = { vm.begin() }) { x.phone = it; vm.touched() } },
                { m -> Value("Versatz", vm.song.latencyMs.toFloat(), 0f, 300f, "${vm.song.latencyMs} ms", col, m, default = 100f, onStart = { vm.begin() }) { vm.song.latencyMs = Math.round(it); vm.touched() } }
            ))
            Hint("„Versatz“ gleicht die Verzögerung des Mikrofons aus und wirkt auf die nächste Aufnahme. Klingt dein Gesang zu spät, erhöhe ihn.")
        }
    }
}
private val HARM = arrayOf("Aus", "Terz höher", "Quinte höher", "Oktave höher", "Quarte tiefer", "Oktave tiefer")
private val HARM_V = intArrayOf(0, 4, 7, 12, -5, -12)
