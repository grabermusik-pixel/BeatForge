package app.beatforge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.MainViewModel
import app.beatforge.engine.Scales
import app.beatforge.engine.Section
import app.beatforge.engine.Style
import app.beatforge.engine.WavExport
import kotlinx.coroutines.delay

private val TABS = listOf("Start", "Bausteine", "Song", "Gesang", "Mixer", "Export")

@Composable
fun App(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dialog by rememberSaveable { mutableIntStateOf(0) }   // 2 Projekte, 3 Hilfe

    LaunchedEffect(Unit) {
        while (true) { vm.tick(); delay(40) }
    }
    // Meldungen erscheinen kurz als Zeile unter der Kopfleiste
    val msg = vm.message
    LaunchedEffect(msg) {
        if (msg != null) {
            delay(3500)
            if (vm.message == msg) vm.message = null
        }
    }

    Scaffold(containerColor = Bg) { inner ->
        BoxWithConstraints(Modifier.padding(inner).fillMaxSize()) {
            // Aufgeklapptes Fold (breites Display): Klavier automatisch einblenden
            val wide = maxWidth >= 600.dp
            LaunchedEffect(wide) { vm.showKeys = wide; vm.wide = wide }
            Column(Modifier.fillMaxSize()) {
                TransportBar(vm, wide)
                if (msg != null) {
                    Text(
                        msg, color = Color.Black, fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().background(Accent).clickable { vm.message = null }.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                ExportBanner(vm)
                if (vm.workshop) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { WorkshopScreen(vm) }
                    KeyboardPanel(vm, if (wide) 170.dp else 120.dp)
                } else {
                // Reiter in der Reihenfolge des Arbeitsablaufs, von links nach rechts
                if (wide) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TABS.forEachIndexed { i, name ->
                            Pill("${i + 1}  $name", Modifier.weight(1f), selected = tab == i) { tab = i }
                        }
                    }
                } else {
                    PillRow(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        TABS.forEachIndexed { i, name ->
                            Pill("${i + 1}  $name", selected = tab == i) { tab = i }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        0 -> StartTab(vm, onDialog = { dialog = it }) { tab = 1 }
                        1 -> PatternTab(vm) { tab = 2 }
                        2 -> SongTab(vm) { tab = 3 }
                        3 -> VocalTab(vm) { tab = 4 }
                        4 -> MixerTab(vm) { tab = 5 }
                        else -> ExportTab(vm)
                    }
                }
                if (vm.showKeys) KeyboardPanel(vm, if (wide) 170.dp else 120.dp)
                }
            }
        }
    }

    when (dialog) {
        2 -> ProjectsDialog(vm) { dialog = 0 }
        3 -> HelpDialog { dialog = 0 }
    }
}

@Composable
private fun TransportBar(vm: MainViewModel, wide: Boolean) {
    val v = vm.version
    val p = vm.project
    val status = when {
        vm.vocalRecording && vm.countIn -> "Einzähler … gleich geht die Aufnahme los"
        vm.vocalRecording -> "● Aufnahme läuft"
        !vm.playing -> if (vm.songMode) "Song · ${p.totalBars()} Takte · ${formatTime(p.songSeconds())} min" else "Loop · Baustein ${app.beatforge.engine.Project.PAT_NAMES[p.editPat]}"
        vm.songMode && vm.section >= 0 -> {
            val s = p.sections.getOrNull(vm.section)
            if (s != null) "${vm.section + 1}. ${Section.TYPES[s.type]} · Takt ${vm.secBar + 1}/${s.bars}" else "Song"
        }
        else -> "Loop · Takt ${vm.bar + 1}/4"
    }
    val statusColor = if (vm.vocalRecording) Danger else TextDim

    // Links: Wiedergabe. Mitte: Stand. Rechts: Ansicht. Gleiche Höhe, zusammengehörige Schalter als Block.
    @Composable
    fun PlayButton() {
        Box(
            Modifier.size(ControlHeight).clip(Corner).background(if (vm.playing) Danger else Accent).clickable { vm.togglePlay() },
            contentAlignment = Alignment.Center
        ) {
            Text(if (vm.playing) "■" else "▶", color = Color.Black, fontSize = 16.sp)
        }
    }

    Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (wide) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayButton()
                Segment(listOf("Loop", "Song"), if (vm.songMode) 1 else 0) { vm.setMode(it == 1) }
                Pill("Klick", selected = p.metronome) { p.metronome = !p.metronome; vm.changed() }
                Pill("↶", enabled = vm.canUndo) { vm.undo() }
                Pill("↷", enabled = vm.canRedo) { vm.redo() }
                Text(status, color = statusColor, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                Pill("Klavier", selected = vm.showKeys) { vm.showKeys = !vm.showKeys }
                Segment(listOf("Arrangement", "Instrumente"), if (vm.workshop) 1 else 0) { vm.workshop = it == 1 }
            }
        } else {
            PillRow {
                PlayButton()
                Segment(listOf("Loop", "Song"), if (vm.songMode) 1 else 0) { vm.setMode(it == 1) }
                Pill("Klick", selected = p.metronome) { p.metronome = !p.metronome; vm.changed() }
                Pill("↶", enabled = vm.canUndo) { vm.undo() }
                Pill("↷", enabled = vm.canRedo) { vm.redo() }
                Pill("Klavier", selected = vm.showKeys) { vm.showKeys = !vm.showKeys }
                Segment(listOf("Arrangement", "Instrumente"), if (vm.workshop) 1 else 0) { vm.workshop = it == 1 }
            }
            Text(status, color = statusColor, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        }
        if (v < 0) Spacer(Modifier.height(0.dp))
    }
}

/** Schritt 1: Stil wählen, Tempo und Tonart festlegen, Projekte verwalten. */
@Composable
private fun StartTab(vm: MainViewModel, onDialog: (Int) -> Unit, onNext: () -> Unit) {
    val v = vm.version
    val p = vm.project
    Panes(vm.wide, 1f, left = {
        Card {
            Title("Neuen Track würfeln")
            for (row in Style.values().toList().chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (s in row) Pill(s.label, Modifier.weight(1f), selected = p.style == s) { vm.generate(s) }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Label("Ein Tipp erzeugt Patterns, Klänge, Mixer und Song-Aufbau im gewählten Stil. ↶ oben holt den vorherigen Stand zurück.")
        }
        Card {
            Title("Von null beginnen")
            PillRow {
                Pill("Leeres Projekt") { vm.startBlank() }
            }
            Label("Leert alle vier Patterns und den Song-Aufbau – ohne Vorlage und ohne gewürfelte Ideen. Tempo, Tonart und die Klänge des gewählten Stils bleiben als Ausgangspunkt. Jede Spur kannst du später trotzdem einzeln würfeln lassen.")
        }
    }, right = {
        Card {
            Title("Tempo und Tonart")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("−") { vm.edit { p.bpm = (p.bpm - 1).coerceAtLeast(60) } }
                Text("${p.bpm} BPM", color = TextCol, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Pill("+") { vm.edit { p.bpm = (p.bpm + 1).coerceAtMost(160) } }
            }
            ParamSlider(vm, "Tempo", p.bpm.toFloat(), 60f..160f, "${p.bpm}") { p.bpm = Math.round(it) }
            PillRow {
                Label("Tonart")
                Dropdown(Scales.NOTE_NAMES[p.root], Scales.NOTE_NAMES.toList()) { vm.edit { p.root = it } }
                Dropdown(Scales.NAMES[p.scale], Scales.NAMES.toList()) { vm.edit { p.scale = it } }
            }
            ParamSlider(vm, "Swing", p.swing, 0f..0.35f, "${(p.swing * 100).toInt()} %") { p.swing = it }
        }
        Card {
            Title("Projekt")
            PillRow {
                Pill("Projekte speichern / laden") { onDialog(2) }
                Pill("Hilfe und Arbeitsablauf") { onDialog(3) }
            }
        }
        NextStep("Weiter: Bausteine bauen", onNext)
        if (v < 0) Spacer(Modifier.height(0.dp))
    })
}

@Composable
private fun ExportBanner(vm: MainViewModel) {
    val progress = vm.exportProgress
    val uri = vm.lastExport
    if (progress != null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Label((if (vm.measuring) "Messung läuft … " else "Export läuft … ") + "${(progress * 100).toInt()} %")
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
    } else if (uri != null) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Export fertig (${vm.exportHint})", color = TextCol, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Pill(vm.shareLabel) { vm.shareExport() }
            Pill("✕") { vm.clearExport() }
        }
    }
}

private fun db(x: Double): String = (if (x > 0) "+" else "") + String.format(java.util.Locale.GERMANY, "%.1f", x)

@Composable
private fun ExportTab(vm: MainViewModel) {
    val p = vm.project
    var what by rememberSaveable { mutableIntStateOf(2) }
    var bits by rememberSaveable { mutableIntStateOf(24) }
    var norm by rememberSaveable { mutableIntStateOf(WavExport.NORM_SPOTIFY) }
    var limiter by rememberSaveable { mutableStateOf(false) }
    var hq by rememberSaveable { mutableStateOf(true) }
    val mode = if (what == 2) WavExport.SONG else WavExport.LOOP
    val loops = if (what == 1) 4 else 1
    val busy = vm.exportProgress != null
    Panes(vm.wide, 1f, left = {
        Card {
            Title("1 · Was exportieren")
            PillRow {
                Pill("Ganzer Song (${formatTime(p.songSeconds())} min)", selected = what == 2) { what = 2 }
                Pill("Loop (4 Takte)", selected = what == 0) { what = 0 }
                Pill("Loop × 4", selected = what == 1) { what = 1 }
            }
        }
        Card {
            Title("2 · Lautstärke")
            PillRow {
                Pill("Spotify (−14 LUFS)", selected = norm == WavExport.NORM_SPOTIFY) { norm = WavExport.NORM_SPOTIFY }
                Pill("Nur Spitzen (−1 dB)", selected = norm == WavExport.NORM_PEAK) { norm = WavExport.NORM_PEAK }
                Pill("Unverändert", selected = norm == WavExport.NORM_NONE) { norm = WavExport.NORM_NONE }
            }
            PillRow {
                Pill("Limiter beim Export", selected = limiter || norm == WavExport.NORM_NONE, enabled = norm != WavExport.NORM_NONE) { limiter = !limiter }
            }
            Label(
                if (norm == WavExport.NORM_NONE) "Unverändert: so laut wie beim Abspielen, der Limiter schützt vor Übersteuern."
                else if (limiter) "Mit Limiter: Spitzen werden abgefangen, der Titel wird dichter und lauter – der Klang verändert sich dabei leicht."
                else "Ohne Limiter (verlustfrei): Der Titel wird erst gemessen und dann als Ganzes gleichmäßig lauter oder leiser gestellt. Keine Spitze wird beschnitten, die Dynamik bleibt vollständig erhalten."
            )
            Pill("Lautstärke jetzt prüfen", enabled = !busy) { vm.checkLoudness(mode, loops, hq, limiter || norm == WavExport.NORM_NONE) }
            val m = vm.measured
            if (m != null) {
                val g = WavExport.gainDb(norm, m)
                Text("Gemessen: ${db(m.lufs)} LUFS · Spitze ${db(m.truePeak)} dBTP", color = TextCol, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (norm != WavExport.NORM_NONE) {
                    Text("Nach dem Export: ${db(m.lufs + g)} LUFS · Spitze ${db(m.truePeak + g)} dBTP (Anpassung ${db(g)} dB)", color = Accent, fontSize = 13.sp)
                }
                val after = m.lufs + g
                val tip = when {
                    norm == WavExport.NORM_NONE && m.truePeak > WavExport.MAX_TRUE_PEAK -> "Die Spitzen liegen über −1 dBTP. Beim Umwandeln durch Spotify kann das verzerren – wähle „Spotify“ oder „Nur Spitzen“."
                    after > WavExport.TARGET_LUFS + 1.0 -> "Lauter als Spotifys Ziel: Spotify dreht den Titel beim Abspielen um etwa ${db(after - WavExport.TARGET_LUFS)} dB leiser. Das schadet nicht, bringt aber auch keinen Vorteil."
                    after < WavExport.TARGET_LUFS - 1.0 && norm == WavExport.NORM_SPOTIFY && !limiter -> "Etwas leiser als −14 LUFS, weil die Spitzen sonst über −1 dBTP gingen. Spotify hebt leise Titel selbst an, soweit es die Spitzen erlauben. Für mehr Lautheit: Kompressor im Mixer erhöhen oder „Limiter beim Export“ einschalten."
                    after < WavExport.TARGET_LUFS - 1.0 -> "Leiser als Spotifys Ziel von −14 LUFS."
                    else -> "Passt zu Spotify: rund −14 LUFS, Spitzen höchstens −1 dBTP."
                }
                Label(tip)
                Label("Die Messung gilt für den Stand beim Prüfen. Nach Änderungen am Mix erneut prüfen.")
            }
        }
    }, right = {
        Card {
            Title("3 · Qualität und Export")
            PillRow {
                Pill("24 Bit", selected = bits == 24) { bits = 24 }
                Pill("16 Bit", selected = bits == 16) { bits = 16 }
                Pill("Beste Klangqualität (dauert doppelt so lang)", selected = hq) { hq = !hq }
            }
            Pill("Exportieren", selected = true, enabled = !busy) { vm.export(mode, loops, bits, norm, hq, limiter) }
            val e = vm.exported
            if (e != null) Label("Zuletzt exportierte Datei: ${db(e.lufs)} LUFS · Spitze ${db(e.truePeak)} dBTP")
            Label("Loops sind nahtlos wiederholbar und nutzen das gerade gewählte Pattern. Der Song bekommt 4 Sekunden Ausklang. Die Datei landet in ${vm.exportHint}; der Fortschritt erscheint oben.")
        }
        Card {
            Title("Hinweis zu Spotify")
            Label("Spotify nimmt Musik nicht direkt aus der App an. Du lädst die WAV-Datei bei einem Musikvertrieb hoch (z. B. DistroKid, TuneCore, recordJet), der sie an Spotify liefert. Spotify stellt alle Titel beim Abspielen auf −14 LUFS und empfiehlt Spitzen unter −1 dBTP.")
        }
    })
}

@Composable
private fun ProjectsDialog(vm: MainViewModel, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Projekte") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(40) },
                    label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Pill("Aktuellen Stand speichern", selected = true) { vm.saveAs(name) }
                if (vm.slots.isEmpty()) Label("Noch keine gespeicherten Projekte. Der aktuelle Stand wird beim Verlassen der App automatisch gesichert.")
                for (s in vm.slots) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s, color = TextCol, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        Pill("Laden") { vm.load(s); onClose() }
                        Pill("Löschen") { vm.deleteSlot(s) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Schließen") } }
    )
}

private val HELP = listOf(
    "1 · Idee würfeln oder leer starten" to "„Leeres Projekt“ beginnt ohne Vorlage bei null. Oder: Im Reiter „Start“ auf einen Stil tippen, Tempo und Tonart anpassen. Die App erzeugt vier Patterns (A–D), Mixer-Einstellungen und einen Song-Aufbau. ▶ spielt das aktuelle Pattern als Loop.",
    "2 · Bausteine bauen" to "Im Reiter „Bausteine“ liegen pro Instrument acht Bausteine (A–H). Antippen wählt einen aus und spielt ihn im Takt zum laufenden Stück dazu. Darunter bearbeitest du Drums (tippen: an → Akzent → aus, wischen: mehrere Felder), Bass, Lead und Akkorde. Ein Tipp auf den Spurnamen (auch Kick, Clap, Hi-Hat einzeln) öffnet Klang, Effekte und Automation für genau dieses Instrument. ↻ erfindet nur diese eine Spur neu. „Auto“ verändert während des Loops alle 4 Takte eine Nebenspur.",
    "3 · Melodien einspielen" to "Klavier einblenden (am aufgeklappten Fold erscheint es von selbst). Ziel wählen, unter „Preset“ eine Stimmung aussuchen (Cloudy, Dreamy, Dark, Lo-Fi …), ● Rec einschalten und zum laufenden Loop spielen. „Akkord“ legt auf jede Taste einen passenden Dreiklang, „Arp“ spielt gehaltene Tasten als Tonfolge – Spielweise (auf, ab, auf + ab, Zufall, wie gespielt) und Tempo (1/4 bis 1/32, Triolen) sind wählbar. Aufnahmen rasten auf die Tonart ein.",
    "4 · Song bauen" to "Im Reiter „Song“ eine Vorlage wählen. Im Raster klebst du die Bausteine A–H je Spur und Abschnitt aneinander (Baustein wählen, Zelle antippen). Die Loop-Leiste darüber wiederholt einen markierten Bereich. „Song glätten“ setzt alle Übergänge automatisch, „Teilen“ und „Variation“ bringen Abwechslung in lange Abschnitte. One-Shots (Einschlag, Crash, Downlifter …) lassen sich an den Anfang jedes Abschnitts setzen. Dazu pro Abschnitt: Länge, Übergang (Riser, Wirbel, Ton-Riser, Stille) und Filterfahrt. Mit „Übergänge“ blenden neue Spuren schon vor dem Wechsel leise ein und alte klingen danach aus, sodass die Abschnitte verschmelzen. Die Phrasen-Hilfe prüft den Aufbau (8/16/32 Takte, Intro/Outro zum Mixen, Break vor dem Drop). „▶ Ab hier“ spielt ab dem gewählten Abschnitt; läuft der Song, springt ein Tipp auf einen Abschnitt direkt dorthin.",
    "5 · Gesang" to "Kopfhörer aufsetzen, im Tab „Gesang“ auf Aufnahme tippen. Nach einem Takt Einzähler singst du zum Song. Der Stimm-Modulator verändert Tonhöhe und Charakter auch nachträglich. Wenn der Gesang nicht im Takt sitzt: Latenz-Ausgleich verschieben.",
    "Instrumente bauen" to "Oben auf „Instrumente“ wechseln. Dort entstehen eigene Klänge aus Startpunkten (Keys, Strings, Synth, Bass …) oder aus jedem Werksklang: Klangerzeugung mit bis zu drei Oszillatoren und Wellenform-Morph, Hüllkurve, Filter, zwei LFOs, Mod-Hüllkurve und alle Effekte samt 8-Band-EQ. Eigene Instrumente erscheinen mit ★ in jeder Klang-Auswahl.",
    "6 · Mischen" to "Im Mixer pro Spur: Lautstärke, Mute/Solo, Panorama, Hall, Echo, Verzerrung, 8-Band-EQ, Klangauswahl und acht zuschaltbare Plugins (Low-Cut, Kompressor, Chorus, Phaser, Bitcrusher, Gate, Stereo-Breite, Tremolo). Unter Pattern → Automation zeichnest du Verläufe für Lautstärke, Filter, Echo und Hall je Spur über 4 Takte. Master: Lautstärke, DJ-Filter, Kompressor.",
    "7 · Exportieren" to "Reiter „Export“. Loops sind nahtlos, der Song wird komplett gerendert. Erst „Lautstärke jetzt prüfen“, dann mit der Einstellung „Spotify (−14 LUFS)“ und 24 Bit exportieren."
)

@Composable
private fun HelpDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Arbeitsablauf") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((head, body) in HELP) {
                    Column {
                        Text(head, color = Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(body, color = TextCol, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Schließen") } }
    )
}
