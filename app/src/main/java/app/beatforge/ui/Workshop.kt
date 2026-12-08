package app.beatforge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.MainViewModel
import app.beatforge.engine.Patch
import app.beatforge.engine.SoundNames
import app.beatforge.engine.Tracks

private fun fmt(p: Patch.Param, x: Float): String = when {
    p.unit == "Hz" -> "${x.toInt()} Hz"
    p.unit == "s" -> if (x < 1f) "${(x * 1000).toInt()} ms" else String.format(java.util.Locale.GERMANY, "%.1f s", x)
    p.unit == "HT" -> "${Math.round(x)} HT"
    p.unit == "Cent" -> "${Math.round(x)} ct"
    p.unit == "LFO" -> if (x < 1f) String.format(java.util.Locale.GERMANY, "%.2f Hz", x) else String.format(java.util.Locale.GERMANY, "%.1f Hz", x)
    p.unit == "±" -> "${(x * 100).toInt()} %"
    p.unit == "Schr." -> String.format(java.util.Locale.GERMANY, "%.1f", x)
    p.index == Patch.UNISON -> "${Math.round(x)}"
    p.max <= 1.01f && p.min >= 0f -> "${(x * 100).toInt()} %"
    else -> String.format(java.util.Locale.GERMANY, "%.2f", x)
}

/** Regler für einen Instrument-Parameter; lange Bereiche (Zeit, Frequenz) laufen logarithmisch. */
@Composable
private fun PatchSlider(vm: MainViewModel, patch: Patch, p: Patch.Param) {
    val x = patch.v[p.index].coerceIn(p.min, p.max)
    if (p.log) {
        val span = Math.log((p.max / p.min).toDouble())
        val pos = (Math.log((x / p.min).toDouble()) / span).toFloat()
        ParamSlider(vm, p.label, pos, 0f..1f, fmt(p, x)) { vm.setInstParam(p.index, (p.min * Math.exp(it * span)).toFloat()) }
    } else {
        val whole = p.index == Patch.UNISON || p.unit == "HT"
        ParamSlider(vm, p.label, x, p.min..p.max, fmt(p, x), steps = if (p.index == Patch.UNISON) 5 else 0) {
            vm.setInstParam(p.index, if (whole) Math.round(it).toFloat() else if (p.unit == "±" && Math.abs(it) < 0.04f) 0f else it)
        }
    }
}

/** Grundklänge mit verständlichen Namen (Klangerzeugung, Beschriftung). */
private val CHARACTERS = listOf(
    0 to "Voll", 1 to "Hohl", 2 to "Rein", 7 to "Wandelbar",
    3 to "Glockig", 4 to "Gezupft", 5 to "Klavier", 6 to "Rauschen"
)

private val MOVES = listOf("Ruhig", "Wobble", "Vibrato", "Gate", "Wandern")
private val MOVE_HINTS = listOf(
    "Der Klang bleibt gleichmäßig.",
    "Der Filter öffnet und schließt rhythmisch – typisch für Wobble-Bässe.",
    "Die Tonhöhe schwankt leicht, wie bei Gesang oder Streichern.",
    "Der Ton wird rhythmisch zerhackt.",
    "Der Klang verändert sich langsam von selbst – gut für Flächen."
)

private fun words(x: Float, low: String, mid: String, high: String): String = if (x < 0.34f) low else if (x < 0.67f) mid else high

/** Welche Bewegung ist eingestellt? (abgeleitet aus LFO 1) */
private fun movementOf(p: Patch): Int {
    if (p.v[Patch.L1_AMT] == 0f) return 0
    val shape = p.v[Patch.L1_SHAPE].toInt()
    return when (p.v[Patch.L1_TARGET].toInt()) {
        1 -> if (p.v[Patch.L1_RATE] < 1f) 4 else 1
        2 -> 2
        3 -> 3
        4 -> 4
        else -> if (shape == 3) 3 else 0
    }
}

private fun setMovement(vm: MainViewModel, p: Patch, kind: Int) {
    val wave = p.v[Patch.WAVE].toInt()
    when (kind) {
        0 -> vm.setInstParams(Patch.L1_AMT to 0f, Patch.L1_TARGET to 0f)
        1 -> vm.setInstParams(Patch.L1_TARGET to 1f, Patch.L1_SHAPE to 0f, Patch.L1_RATE to 4f, Patch.L1_AMT to 0.6f)
        2 -> vm.setInstParams(Patch.L1_TARGET to 2f, Patch.L1_SHAPE to 0f, Patch.L1_RATE to 5.5f, Patch.L1_AMT to 0.4f)
        3 -> vm.setInstParams(Patch.L1_TARGET to 3f, Patch.L1_SHAPE to 3f, Patch.L1_RATE to 8f, Patch.L1_AMT to 1f)
        else -> vm.setInstParams(Patch.L1_TARGET to (if (wave == 7) 4f else 1f), Patch.L1_SHAPE to 1f, Patch.L1_RATE to 0.15f, Patch.L1_AMT to 0.5f)
    }
}

/** Zweite Hauptansicht: eigene Instrumente bauen und verändern. */
@Composable
fun WorkshopScreen(vm: MainViewModel) {
    val v = vm.version
    val p = vm.project
    val list = p.userInst
    val sel = vm.instIndex.coerceIn(0, maxOf(0, list.size - 1))
    val patch = list.getOrNull(sel)
    var expert by rememberSaveable { mutableStateOf(false) }

    Panes(vm.wide, 0.7f, left = {
        Card {
            Title("Meine Instrumente")
            if (list.isEmpty()) Label("Noch keins. Wähle unten einen Startpunkt – danach formst du den Klang mit den Reglern und spielst ihn auf dem Klavier.")
            else PillRow {
                list.forEachIndexed { i, u -> Pill(u.name, selected = i == sel) { vm.instIndex = i } }
            }
            Label("Neu aus Startpunkt")
            PillRow {
                Patch.TEMPLATES.forEachIndexed { i, t -> Pill("+ " + t.name) { vm.newInstFromTemplate(i) } }
            }
            Label("Neu: Synth-Baukasten (3 Oszillatoren, LFOs, Modulation)")
            PillRow {
                Patch.SYNTH_TEMPLATES.forEachIndexed { i, name -> Pill("+ $name") { vm.newSynth(i) } }
            }
            Label("Neu aus einem Werksklang")
            PillRow {
                Dropdown("Bass-Klang", SoundNames.BASS) { vm.newInstFromBuiltin(Tracks.BASS, it) }
                Dropdown("Lead-Klang", SoundNames.LEAD) { vm.newInstFromBuiltin(Tracks.LEAD, it) }
                Dropdown("Pad-Klang", SoundNames.PAD) { vm.newInstFromBuiltin(Tracks.PAD, it) }
            }
        }

        Card {
            Title("Bibliothek (dauerhaft gespeichert)")
            val lib = vm.library
            if (lib.isEmpty()) Label("Noch leer. Deine Instrumente werden beim Verlassen der App automatisch hier abgelegt – oder sofort mit „In Bibliothek speichern“.")
            else {
                Label("Antippen holt das Instrument ins aktuelle Projekt")
                PillRow {
                    lib.forEachIndexed { i, u -> Pill(u.name) { vm.loadFromLibrary(i) } }
                }
                PillRow {
                    Dropdown("Aus Bibliothek löschen", lib.map { it.name }) { vm.deleteFromLibrary(it) }
                }
            }
            Label("Die Bibliothek gilt für alle Projekte, auch für neu gewürfelte und geladene.")
        }

    }, right = {
        if (patch != null) {
            val wave = patch.v[Patch.WAVE].toInt().coerceIn(0, Patch.WAVES.size - 1)
            Card {
                Title("Instrument")
                OutlinedTextField(
                    value = patch.name, onValueChange = { vm.renameInst(it) },
                    label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Label("Spielt auf Spur (das Klavier unten folgt)")
                PillRow {
                    for (t in Tracks.BASS..Tracks.PAD) {
                        Pill(Tracks.NAMES[t], selected = p.usesInstrument(t, sel), color = TrackColors[t]) { vm.assignInst(t) }
                    }
                }
                PillRow {
                    Pill("Testton", selected = true) { vm.testTone() }
                    Pill("In Bibliothek speichern") { vm.saveInstToLibrary() }
                    Pill("Duplizieren") { vm.duplicateInst() }
                    Pill("Löschen") { vm.deleteInst() }
                }
                Label("Änderungen gelten ab dem nächsten gespielten Ton. Läuft der Loop, hörst du sie sofort im Zusammenhang.")
            }
            // ---------- Einfache Ansicht: wenige Sammel-Regler, jeder verändert mehrere Einstellungen zugleich ----------
            val synth = wave != 4 && wave != 5
            Card {
                Title("Grundklang")
                for (row in CHARACTERS.indices.chunked(4)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (k in row) {
                            Pill(CHARACTERS[k].second, Modifier.weight(1f), selected = wave == CHARACTERS[k].first) {
                                vm.edit { patch.v[Patch.WAVE] = CHARACTERS[k].first.toFloat(); vm.instChanged() }
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Card {
                Title("Klang formen")
                val bright = (Math.log((patch.v[Patch.CUTOFF].coerceIn(80f, 12000f) / 80f).toDouble()) / Math.log(150.0)).toFloat()
                ParamSlider(vm, "Helligkeit", bright, 0f..1f, words(bright, "dunkel", "mittel", "hell")) {
                    vm.setInstParams(Patch.CUTOFF to (80.0 * Math.pow(150.0, it.toDouble())).toFloat())
                }
                val attack = 1f - Math.cbrt(((patch.v[Patch.ATTACK] - 0.001f) / 0.5f).coerceIn(0f, 1f).toDouble()).toFloat()
                ParamSlider(vm, "Anschlag", attack, 0f..1f, words(attack, "weich", "mittel", "hart")) {
                    val soft = 1f - it
                    vm.setInstParams(Patch.ATTACK to 0.001f + 0.5f * soft * soft * soft, Patch.FILT_ENV to it * it * 4000f)
                }
                val length = (Math.log((patch.v[Patch.DECAY].coerceIn(0.05f, 3f) / 0.05f).toDouble()) / Math.log(60.0)).toFloat()
                ParamSlider(vm, "Länge", length, 0f..1f, words(length, "kurz", "mittel", "lang")) {
                    vm.setInstParams(
                        Patch.DECAY to (0.05 * Math.pow(60.0, it.toDouble())).toFloat(),
                        Patch.RELEASE to (0.03 * Math.pow(100.0, it.toDouble())).toFloat(),
                        Patch.SUSTAIN to (if (it < 0.5f) 0f else (it - 0.5f) * 2f),
                        Patch.FILT_DECAY to (0.05 * Math.pow(30.0, it.toDouble())).toFloat()
                    )
                }
                if (synth) {
                    val full = ((patch.v[Patch.UNISON] - 1f) / 6f).coerceIn(0f, 1f)
                    ParamSlider(vm, "Fülle", full, 0f..1f, words(full, "schlank", "voll", "riesig")) {
                        vm.setInstParams(
                            Patch.UNISON to (1 + Math.round(it * 6f)).toFloat(), Patch.DETUNE to it * 0.014f,
                            Patch.WIDTH to (it * 1.5f).coerceAtMost(1f)
                        )
                    }
                    val dirt = ((patch.v[Patch.POST] - 1f) / 5f).coerceIn(0f, 1f)
                    ParamSlider(vm, "Schmutz", dirt, 0f..1f, words(dirt, "sauber", "rau", "verzerrt")) {
                        vm.setInstParams(Patch.POST to 1f + it * 5f, Patch.DRIVE to 1f + it * 2f)
                    }
                }
            }
            if (synth) {
                Card {
                    Title("Bewegung")
                    val move = movementOf(patch)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MOVES.forEachIndexed { k, name ->
                            Pill(name, Modifier.weight(1f), selected = move == k) { vm.snapshot(); setMovement(vm, patch, k); vm.changed() }
                        }
                    }
                    if (move != 0) {
                        val amt = Math.abs(patch.v[Patch.L1_AMT])
                        ParamSlider(vm, "Stärke", amt, 0f..1f, "${(amt * 100).toInt()} %") { vm.setInstParams(Patch.L1_AMT to it.coerceAtLeast(0.02f)) }
                        PatchSlider(vm, patch, Patch.lfoParams(true)[0])
                    }
                    Label(MOVE_HINTS[move])
                }
            }
            Card {
                Title("Raum und Lautstärke")
                ParamSlider(vm, "Hall", patch.v[Patch.FX_REV], 0f..1f, "${(patch.v[Patch.FX_REV] * 100).toInt()} %") { vm.setInstParam(Patch.FX_REV, it) }
                ParamSlider(vm, "Echo", patch.v[Patch.FX_DEL], 0f..1f, "${(patch.v[Patch.FX_DEL] * 100).toInt()} %") { vm.setInstParam(Patch.FX_DEL, it) }
                PatchSlider(vm, patch, Patch.Param(Patch.LEVEL, "Lautstärke", 0.05f, 1f))
            }
            Pill(if (expert) "Feineinstellungen ausblenden ▴" else "Feineinstellungen: alle Regler anzeigen ▾", Modifier.fillMaxWidth()) { expert = !expert }
            if (expert) {
            Card {
                Title("Klangerzeugung")
                PillRow {
                    Patch.WAVES.forEachIndexed { i, name ->
                        Pill(name, selected = wave == i) { vm.edit { patch.v[Patch.WAVE] = i.toFloat(); vm.instChanged() } }
                    }
                }
                when (wave) {
                    3 -> for (pm in Patch.FM) PatchSlider(vm, patch, pm)
                    4 -> for (pm in Patch.STRING) PatchSlider(vm, patch, pm)
                    5 -> Label("Klavier: Obertöne mit eigenem Ausklingen. Formbar über Hüllkurve, Filter und Effekte.")
                    7 -> { PatchSlider(vm, patch, Patch.MORPH_PARAM); for (pm in Patch.OSC) PatchSlider(vm, patch, pm) }
                    else -> for (pm in Patch.OSC) PatchSlider(vm, patch, pm)
                }
                Label(
                    when (wave) {
                        0 -> "Sägezahn: voll und obertonreich – Basis für Bässe, Leads, Streicher und Flächen. Mehr Stimmen + Verstimmung = breiter (Supersaw)."
                        1 -> "Rechteck: hohl und kräftig – Orgel, Chiptune, Stabs."
                        2 -> "Sinus: rein und weich – Sub-Bass, Flöten, sanfte Leads."
                        3 -> "FM: glockig bis metallisch – E-Piano, Glocken, Mallets. Verhältnis bestimmt die Klangfarbe, Stärke die Helligkeit."
                        4 -> "Saite: gezupfter, natürlicher Klang – Gitarre, Harfe, Bass."
                        6 -> "Rauschen: für Effekte, Wind und perkussive Schläge. Der Filter bestimmt die Tonhöhe."
                        7 -> "Morph: Der Regler „Wellenform“ fährt stufenlos von Sinus über Sägezahn zu Rechteck – ähnlich der Wavetable-Position in großen Synthesizern. Ein LFO mit Ziel „Wellenform“ lässt den Klang wandern."
                        else -> ""
                    }
                )
            }
            if (wave != 4 && wave != 5) {
                for (second in listOf(true, false)) {
                    val wi = if (second) Patch.O2_WAVE else Patch.O3_WAVE
                    Card {
                        Title(if (second) "Oszillator 2" else "Oszillator 3")
                        PillRow {
                            Patch.OSC_WAVES.forEachIndexed { i, name ->
                                Pill(name, selected = patch.v[wi].toInt() == i) { vm.edit { patch.v[wi] = i.toFloat(); vm.instChanged() } }
                            }
                        }
                        for (pm in Patch.oscParams(second)) PatchSlider(vm, patch, pm)
                        if (second) Label("Lautstärke 0 = aus. Eine Oktave tiefer (−12) macht den Klang fetter, +7 ergibt eine Quinte, leichte Feinstimmung erzeugt Schwebung.")
                    }
                }
                Card {
                    Title("Rauschen")
                    PatchSlider(vm, patch, Patch.NOISE_PARAM)
                }
            }
            Card {
                Title("Hüllkurve (Lautstärke-Verlauf)")
                for (pm in Patch.ENV) PatchSlider(vm, patch, pm)
                Label("Kurzes Einschwingen = Anschlag (Keys, Pluck). Langes Einschwingen und Ausklingen = Streicher und Flächen. Haltepegel 0 = der Ton klingt von selbst ab.")
            }
            Card {
                Title("Filter")
                PillRow {
                    Pill("Weich (2-Pol)", selected = patch.v[Patch.LADDER] < 0.5f) { vm.edit { patch.v[Patch.LADDER] = 0f; vm.instChanged() } }
                    Pill("Kräftig (4-Pol)", selected = patch.v[Patch.LADDER] >= 0.5f) { vm.edit { patch.v[Patch.LADDER] = 1f; vm.instChanged() } }
                }
                PillRow {
                    Patch.FILTER_TYPES.forEachIndexed { i, name ->
                        Pill(name, selected = patch.v[Patch.F_TYPE].toInt() == i) { vm.edit { patch.v[Patch.F_TYPE] = i.toFloat(); vm.instChanged() } }
                    }
                }
                for (pm in Patch.FILTER) {
                    if (pm.index == Patch.DRIVE && patch.v[Patch.LADDER] < 0.5f) continue
                    PatchSlider(vm, patch, pm)
                }
                Label("Grenzfrequenz = Helligkeit. Die Hüllkurve öffnet den Filter beim Anschlag kurz – das macht Plucks und Acid-Linien aus.")
            }
            if (wave != 4 && wave != 5) {
                Card {
                    Title("Tonhöhen-Sprung und Verzerrung")
                    for (pm in Patch.PITCH) PatchSlider(vm, patch, pm)
                    Label("Der Ton startet höher (oder tiefer) und fällt auf die gespielte Note: für Laser, Zaps und Kick-Bässe.")
                }
            }
            if (wave != 4 && wave != 5) {
                for (first in listOf(true, false)) {
                    val base = if (first) Patch.L1_RATE else Patch.L2_RATE
                    Card {
                        Title(if (first) "LFO 1 (bewegt einen Regler von selbst)" else "LFO 2")
                        Label("Ziel")
                        PillRow {
                            Patch.MOD_TARGETS.forEachIndexed { i, name ->
                                Pill(name, selected = patch.v[base + 2].toInt() == i) { vm.edit { patch.v[base + 2] = i.toFloat(); vm.instChanged() } }
                            }
                        }
                        Label("Form")
                        PillRow {
                            Patch.LFO_SHAPES.forEachIndexed { i, name ->
                                Pill(name, selected = patch.v[base + 1].toInt() == i) { vm.edit { patch.v[base + 1] = i.toFloat(); vm.instChanged() } }
                            }
                        }
                        for (pm in Patch.lfoParams(first)) PatchSlider(vm, patch, pm)
                        if (first) Label("Filter = Wobble, Tonhöhe = Vibrato, Lautstärke = Tremolo oder Gate, Wellenform = wandernder Klang, Panorama = Bewegung im Stereobild.")
                    }
                }
                Card {
                    Title("Mod-Hüllkurve (einmalige Bewegung pro Ton)")
                    PillRow {
                        Patch.MOD_TARGETS.forEachIndexed { i, name ->
                            Pill(name, selected = patch.v[Patch.M_TARGET].toInt() == i) { vm.edit { patch.v[Patch.M_TARGET] = i.toFloat(); vm.instChanged() } }
                        }
                    }
                    for (pm in Patch.MOD_ENV) PatchSlider(vm, patch, pm)
                }
            }
            Card {
                Title("Effekte (gehören zum Instrument)")
                ParamSlider(vm, "Hall", patch.v[Patch.FX_REV], 0f..1f, "${(patch.v[Patch.FX_REV] * 100).toInt()} %") { vm.setInstParam(Patch.FX_REV, it) }
                ParamSlider(vm, "Echo", patch.v[Patch.FX_DEL], 0f..1f, "${(patch.v[Patch.FX_DEL] * 100).toInt()} %") { vm.setInstParam(Patch.FX_DEL, it) }
                ParamSlider(vm, "Verzerrung", patch.v[Patch.FX_DIST], 0f..1f, "${(patch.v[Patch.FX_DIST] * 100).toInt()} %") { vm.setInstParam(Patch.FX_DIST, if (it < 0.03f) 0f else it) }
                EqEditor(vm, patch.v, Patch.FX_EQ, vm.keyTarget.coerceIn(Tracks.BASS, Tracks.PAD), v) { vm.instChanged() }
                Label("Diese Effekte werden auf jede Spur übernommen, die das Instrument benutzt. Sidechain, Panorama und Automation stellst du weiterhin pro Spur im Arrangement ein.")
            }
            }
        }
        Text(
            "Eigene Instrumente erscheinen im Arrangement in jeder Klang-Auswahl von Bass, Lead und Pad mit ★ davor (Pattern, Mixer, Effekt-Fenster). Sie werden mit dem Projekt und zusätzlich in der Bibliothek gespeichert.",
            color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Normal
        )
        if (v < 0) Spacer(Modifier.height(0.dp))
    })
}
