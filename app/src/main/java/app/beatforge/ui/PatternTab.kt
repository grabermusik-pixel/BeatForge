package app.beatforge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.MainViewModel
import app.beatforge.engine.OneShots
import app.beatforge.engine.Pat
import app.beatforge.engine.Project
import app.beatforge.engine.Scales
import app.beatforge.engine.SoundNames
import app.beatforge.engine.Tracks

private val VIEWS = listOf("Drums", "Bass", "Lead", "Akkorde", "Automation")

private class BlockGroup(val name: String, val tracks: List<Int>)

private val BLOCK_GROUPS = listOf(
    BlockGroup("Drums", listOf(Tracks.KICK, Tracks.CLAP, Tracks.HAT, Tracks.OPEN_HAT, Tracks.PERC)),
    BlockGroup("Bass", listOf(Tracks.BASS)),
    BlockGroup("Melodie", listOf(Tracks.LEAD)),
    BlockGroup("Akkorde", listOf(Tracks.PAD))
)

/** Welche Bearbeitungs-Ansicht zu einer Spur gehört. */
private fun viewFor(track: Int): Int = when (track) { Tracks.BASS -> 1; Tracks.LEAD -> 2; Tracks.PAD -> 3; else -> 0 }

@Composable
fun PatternTab(vm: MainViewModel, onNext: () -> Unit) {
    val v = vm.version
    val p = vm.project
    val pat = vm.pat
    var view by rememberSaveable { mutableIntStateOf(0) }
    var fxTrack by rememberSaveable { mutableIntStateOf(-1) }
    var autoTrack by rememberSaveable { mutableIntStateOf(Tracks.BASS) }
    var autoParam by rememberSaveable { mutableIntStateOf(1) }
    val openFx: (Int) -> Unit = { fxTrack = it }

    // Abspielposition nur zeigen, wenn gerade dieses Pattern läuft
    val runs = vm.previewMask != 0 || (if (vm.songMode) p.sections.getOrNull(vm.section)?.uses(p.editPat) ?: false else true)
    val playCol = if (vm.step >= 0 && !vm.countIn && runs) vm.step else -1
    val playBar = if (playCol >= 0) (if (vm.songMode) vm.secBar else vm.bar) and 3 else -1

    Panes(vm.wide, 0.8f, left = {
        // Bausteine nach Instrument: antippen = auswählen und im Takt vorhören
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title("Bausteine")
                Spacer(Modifier.weight(1f))
                if (vm.previewMask != 0) Pill("Vorhören aus", selected = true, color = Danger) { vm.stopPreview() }
            }
            PillRow {
                Label("Vorhören")
                Segment(listOf("Nur der Baustein", "Mit dem Stück"), if (vm.previewSolo) 0 else 1) { vm.pickPreviewSolo(it == 0) }
            }
            for (g in BLOCK_GROUPS) {
                Text(g.name, color = TextDim, fontSize = 11.sp)
                for (t in g.tracks) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(Tracks.SHORT[t], Modifier.width(42.dp), color = TrackColors[t], fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        for (k in 0 until Project.PATTERNS) {
                            val filled = p.pats[k].hasContent(t)
                            val previewing = vm.previewPat == k && vm.previewMask == (1 shl t)
                            val editing = p.editPat == k && view == viewFor(t)
                            Box(
                                Modifier.weight(1f).height(30.dp).clip(Corner)
                                    .background(if (previewing) Color.White else if (filled) TrackColors[t] else CellOff)
                                    .border(2.dp, if (editing) Color.White else Color.Transparent, Corner)
                                    .clickable { view = viewFor(t); vm.previewBlock(1 shl t, k) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    (if (previewing) "▶" else "") + Project.PAT_NAMES[k],
                                    color = if (filled || previewing) Color.Black else TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            Label("Farbig = Baustein mit Inhalt, grau = noch leer. Ein Tipp wählt den Baustein zum Bearbeiten aus und spielt ihn vor: bei „Nur der Baustein“ allein, bei „Mit dem Stück“ im Takt zum laufenden Loop oder Song, damit du hörst, ob er passt. Nochmal tippen beendet das Vorhören.")
            PillRow {
                Label("Baustein ${Project.PAT_NAMES[p.editPat]}")
                Pill("Alle Drums von ${Project.PAT_NAMES[p.editPat]} vorhören") { view = 0; vm.previewBlock(31, p.editPat) }
                Dropdown("Ganz kopieren nach", Project.PAT_NAMES.toList()) { if (it != p.editPat) vm.copyPatternTo(it) }
                Pill("Auto", selected = vm.autoEvolve) { vm.toggleAutoEvolve() }
            }
        }
        Card {
            Title("One-Shots")
            for (row in (1 until OneShots.NAMES.size).chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (k in row) Pill(OneShots.NAMES[k], Modifier.weight(1f)) { vm.fireShot(k) }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Label("Einzelne Effekt-Klänge zum Antippen – auch während das Stück läuft. Fest einbauen kannst du sie im Reiter „Song“: dort pro Abschnitt einen One-Shot für den Anfang wählen.")
        }
    }, right = {
        PillRow {
            VIEWS.forEachIndexed { i, name -> Pill(name, selected = view == i) { view = i } }
        }
        when (view) {
            0 -> DrumsView(vm, pat, playCol, v, openFx)
            1 -> RollView(vm, pat, Tracks.BASS, playCol, v, openFx)
            2 -> RollView(vm, pat, Tracks.LEAD, playCol, v, openFx)
            3 -> ChordsView(vm, pat, playBar, v, openFx)
            else -> AutomationView(vm, pat, playCol, playBar, v, autoTrack, autoParam, { autoTrack = it }, { autoParam = it })
        }
        NextStep("Weiter: Song aufbauen", onNext)
    })
    if (fxTrack >= 0) {
        val t = fxTrack
        TrackFxDialog(vm, t, onAutomation = { autoTrack = t; autoParam = it; view = 4; fxTrack = -1 }, onClose = { fxTrack = -1 })
    }
}

@Composable
private fun DrumsView(vm: MainViewModel, pat: Pat, playCol: Int, v: Int, openFx: (Int) -> Unit) {
    val p = vm.project
    var paint by remember { mutableIntStateOf(0) }
    Card {
        PillRow {
            Dropdown("Kit: ${SoundNames.KITS[p.sound[0].coerceIn(0, SoundNames.KITS.size - 1)]}", SoundNames.KITS.toList()) { vm.edit { p.sound[0] = it } }
            Dropdown("Perc: ${SoundNames.PERCS[p.sound[SoundNames.PERC_I].coerceIn(0, SoundNames.PERCS.size - 1)]}", SoundNames.PERCS.toList()) { vm.edit { p.sound[SoundNames.PERC_I] = it } }
            Pill("Alle Drums würfeln") {
                vm.snapshot()
                for (t in 0 until Tracks.DRUMS) app.beatforge.engine.Generator.regenTrack(p, pat, t, kotlin.random.Random.Default)
                vm.changed()
            }
        }
        for (t in 0 until Tracks.DRUMS) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.width(48.dp).clip(Corner).clickable { openFx(t) }.padding(vertical = 2.dp)
                ) {
                    Text(Tracks.SHORT[t], color = TrackColors[t], fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Effekte", color = TextDim, fontSize = 10.sp)
                }
                Box(
                    Modifier.padding(end = 4.dp).size(30.dp).clip(Corner).background(Panel2).clickable { vm.regen(t) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("↻", color = TextCol, fontSize = 15.sp)
                }
                StepGrid(
                    rows = 1, rowHeight = 40.dp, playCol = playCol, color = TrackColors[t], version = v,
                    modifier = Modifier.weight(1f),
                    value = { _, c -> pat.drums[t][c] },
                    onDragStart = { _, c ->
                        vm.snapshot()
                        paint = if (pat.drums[t][c] == 0) 1 else 0
                        pat.drums[t][c] = paint; vm.changed()
                    },
                    onDragOver = { _, c -> pat.drums[t][c] = paint; vm.changed() },
                    onTap = { _, c -> vm.edit { pat.drums[t][c] = (pat.drums[t][c] + 1) % 3 } }
                )
            }
        }
        Label("Feld tippen: an → Akzent → aus. Waagerecht wischen setzt oder löscht mehrere Felder. Tipp auf den Namen (Kick, Clap …) öffnet Klang, Effekte und Automation nur für dieses Instrument. ↻ würfelt die Spur neu.")
    }
}

@Composable
private fun RollView(vm: MainViewModel, pat: Pat, track: Int, playCol: Int, v: Int, openFx: (Int) -> Unit) {
    val p = vm.project
    val arr = if (track == Tracks.BASS) pat.bass else pat.lead
    val names = p.soundNames(track)
    var paint by remember { mutableIntStateOf(-1) }
    var last by remember { mutableIntStateOf(-1) }
    val base = if (track == Tracks.BASS) Scales.bassBase(p.root) else Scales.leadBase(p.root)
    fun midiOf(deg: Int) = base + Scales.semis(p.scale, deg)
    fun hear(deg: Int) { last = deg; vm.audition(track, midiOf(deg)) }
    Card {
        PillRow {
            Dropdown("Klang: ${names[p.soundPos(track)]}", names) { vm.edit { p.setSoundPos(track, it) } }
            Pill("Effekte", color = TrackColors[track], selected = true) { openFx(track) }
            Pill("Würfeln") { vm.regen(track) }
            Pill("Leeren") { vm.edit { arr.fill(-1) } }
            if (track == Tracks.LEAD) Pill("Folgt den Akkorden", selected = p.leadFollow) { vm.edit { p.leadFollow = !p.leadFollow } }
            Text(
                if (last >= 0) "Ton: ${Scales.midiName(midiOf(last))}" else "Ton: –",
                color = TrackColors[track], fontSize = 15.sp, fontWeight = FontWeight.Bold
            )
        }
        Row {
            Column(Modifier.width(40.dp)) {
                for (r in 0 until Pat.DEGREES) {
                    val deg = Pat.DEGREES - 1 - r
                    Box(Modifier.height(24.dp).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        Text(
                            Scales.midiName(midiOf(deg)),
                            color = if (deg == last) TrackColors[track] else if (deg % 7 == 0) Accent else TextDim,
                            fontSize = 11.sp,
                            fontWeight = if (deg == last) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
            StepGrid(
                rows = Pat.DEGREES, rowHeight = 24.dp, playCol = playCol, color = TrackColors[track], version = v,
                modifier = Modifier.weight(1f),
                value = { r, c -> if (arr[c] == Pat.DEGREES - 1 - r) 2 else 0 },
                onDragStart = { r, c ->
                    val deg = Pat.DEGREES - 1 - r
                    vm.snapshot()
                    paint = if (arr[c] == deg) -1 else deg
                    arr[c] = paint; vm.changed()
                    if (paint >= 0) hear(deg)
                },
                onDragOver = { r, c ->
                    val deg = Pat.DEGREES - 1 - r
                    if (paint >= 0 || arr[c] == deg) { arr[c] = paint; vm.changed() }
                },
                onTap = { r, c ->
                    val deg = Pat.DEGREES - 1 - r
                    val set = arr[c] != deg
                    vm.edit { arr[c] = if (set) deg else -1 }
                    if (set) hear(deg) else last = deg
                }
            )
        }
        Label(
            if (track == Tracks.BASS) "Tippen oder waagerecht wischen. Jeder gesetzte Ton erklingt kurz, sein Name steht oben und links. Der Bass wandert mit den Akkorden mit."
            else if (p.leadFollow) "Tippen oder waagerecht wischen. Die Tonnamen gelten für den ersten Akkord – in den anderen Takten wandert die Melodie mit dem Akkord mit. „Folgt den Akkorden“ ausschalten, wenn jeder Takt genau gleich klingen soll."
            else "Tippen oder waagerecht wischen. Jeder gesetzte Ton erklingt kurz, sein Name steht oben und links. Nur Töne der Tonart."
        )
    }
}

@Composable
private fun ChordsView(vm: MainViewModel, pat: Pat, playBar: Int, v: Int, openFx: (Int) -> Unit) {
    val p = vm.project
    val names = p.soundNames(Tracks.PAD)
    Card {
        PillRow {
            Dropdown("Klang: ${names[p.soundPos(Tracks.PAD)]}", names) { vm.edit { p.setSoundPos(Tracks.PAD, it) } }
            Pill("Effekte", color = TrackColors[Tracks.PAD], selected = true) { openFx(Tracks.PAD) }
            Pill("Würfeln") { vm.regen(Tracks.PAD) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until Pat.BARS) {
                val c = pat.chords[i]
                Column(
                    Modifier.weight(1f).height(84.dp).clip(Corner)
                        .background(if (playBar == i) TrackColors[Tracks.PAD] else Panel2)
                        .clickable { vm.edit { pat.chords[i] = if (pat.chords[i] >= 6) -1 else pat.chords[i] + 1 } }
                        .padding(8.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Takt ${i + 1}", color = TextDim, fontSize = 10.sp)
                    Text(if (c < 0) "–" else Scales.chordName(p.root, p.scale, c), color = TextCol, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(if (c < 0) "leer" else Scales.ROMAN[c], color = TextDim, fontSize = 11.sp)
                }
            }
        }
        Label("Tippen wechselt zum nächsten Akkord der Tonart, nach dem siebten folgt „leer“ (kein Akkord in diesem Takt). Das Pad spielt einen Akkord pro Takt, der Bass folgt.")
        if (v < 0) Spacer(Modifier.height(0.dp))
    }
}

@Composable
private fun AutomationView(
    vm: MainViewModel, pat: Pat, playCol: Int, playBar: Int, v: Int,
    track: Int, param: Int, onTrack: (Int) -> Unit, onParam: (Int) -> Unit
) {
    val arr = when (param) { 0 -> pat.autoVol[track]; 1 -> pat.autoFilt[track]; 2 -> pat.autoDel[track]; else -> pat.autoRev[track] }
    val neutral = if (param < 2) 1f else 0f
    val editPat = vm.project.editPat
    Card {
        PillRow {
            for (t in 0 until Tracks.COUNT) {
                val mark = if (pat.hasAuto(t)) " •" else ""
                Pill(Tracks.SHORT[t] + mark, selected = track == t, color = TrackColors[t]) { onTrack(t) }
            }
        }
        PillRow {
            Pill("Lautstärke", selected = param == 0) { onParam(0) }
            Pill("Filter", selected = param == 1) { onParam(1) }
            Pill("Echo", selected = param == 2) { onParam(2) }
            Pill("Hall", selected = param == 3) { onParam(3) }
            Pill("↗") { vm.edit { for (i in arr.indices) arr[i] = i / 15f } }
            Pill("↘") { vm.edit { for (i in arr.indices) arr[i] = 1f - i / 15f } }
            Pill("Zurücksetzen") { vm.edit { arr.fill(neutral) } }
        }
        Canvas(
            Modifier.fillMaxWidth().height(170.dp).clip(Corner).background(CellOff)
                .pointerInput(track, param, editPat) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        vm.snapshot()
                        fun put(pos: Offset) {
                            val i = (pos.x / (size.width / 16f)).toInt().coerceIn(0, 15)
                            var value = (1f - pos.y / size.height).coerceIn(0f, 1f)
                            if (value > 0.95f) value = 1f
                            if (value < 0.05f) value = 0f
                            arr[i] = value
                            vm.changed()
                        }
                        put(down.position)
                        down.consume()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            put(ch.position)
                            ch.consume()
                        }
                    }
                }
        ) {
            if (v < 0) return@Canvas
            val w = size.width / 16f
            val col = TrackColors[track]
            for (i in 0 until 16) {
                val h = arr[i] * size.height
                drawRoundRect(
                    if (arr[i] != neutral) col else col.copy(alpha = 0.35f),
                    Offset(i * w + 2f, size.height - maxOf(h, 4f)), Size(w - 4f, maxOf(h, 4f)), CornerRadius(5f, 5f)
                )
                if (i % 4 == 0 && i > 0) drawRect(Color.White.copy(alpha = 0.12f), Offset(i * w - 1f, 0f), Size(2f, size.height))
            }
            if (playCol >= 0 && playBar >= 0) {
                val x = (playBar * 16 + playCol) / 64f * size.width
                drawRect(Color.White.copy(alpha = 0.8f), Offset(x, 0f), Size(3f, size.height))
            }
        }
        Label("Mit dem Finger zeichnen. Die 16 Balken verteilen sich auf die 4 Takte des Patterns (4 Balken pro Takt). Lautstärke und Filter: ganz oben = unverändert. Echo und Hall: ganz unten = nur der Mixer-Wert, höher = mehr Effekt an dieser Stelle (z. B. ein Echo nur auf dem letzten Schlag).")
    }
}
