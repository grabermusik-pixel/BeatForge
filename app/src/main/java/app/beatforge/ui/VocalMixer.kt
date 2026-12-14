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
import app.beatforge.engine.Project
import app.beatforge.engine.SoundNames
import app.beatforge.engine.Tracks

private class VoicePreset(val name: String, val pitch: Int, val harmony: Int, val robot: Float, val phone: Boolean)

private val VOICE_PRESETS = listOf(
    VoicePreset("Natürlich", 0, 0, 0f, false),
    VoicePreset("Tief", -5, 0, 0f, false),
    VoicePreset("Hoch", 5, 0, 0f, false),
    VoicePreset("Chor", 0, 4, 0f, false),
    VoicePreset("Oktave", 0, -12, 0f, false),
    VoicePreset("Roboter", 0, 0, 0.9f, false),
    VoicePreset("Telefon", 0, 0, 0f, true),
    VoicePreset("Monster", -12, 0, 0.3f, false)
)

@Composable
fun VocalTab(vm: MainViewModel, onNext: () -> Unit) {
    val v = vm.version
    val p = vm.project

    Panes(vm.wide, 1f, left = {
        Card {
            Title("Aufnahme")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(64.dp).clip(Corner).background(if (vm.vocalRecording) Danger else Panel2)
                        .clickable { vm.toggleVocalRecording() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (vm.vocalRecording) "■" else "●", color = if (vm.vocalRecording) Color.Black else Danger, fontSize = 24.sp)
                }
                Column(Modifier.weight(1f)) {
                    val text = when {
                        vm.vocalRecording && vm.countIn -> "Einzähler …"
                        vm.vocalRecording -> "Aufnahme läuft"
                        vm.vocalSeconds > 0f -> "Aufnahme vorhanden: ${"%.1f".format(vm.vocalSeconds)} s"
                        else -> "Noch keine Aufnahme"
                    }
                    Text(text, color = TextCol, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    if (vm.vocalRecording) {
                        LinearProgressIndicator(progress = { vm.micLevel.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    } else {
                        Label(if (vm.songMode) "Nimmt zum ganzen Song auf." else "Nimmt zum 4-Takt-Loop auf. Für durchgehenden Gesang oben auf „Song“ stellen.")
                    }
                }
                if (!vm.vocalRecording && vm.vocalSeconds > 0f) Pill("Löschen") { vm.deleteVocal() }
            }
            Label("Bitte Kopfhörer benutzen, sonst nimmt das Mikrofon den Beat mit auf. Eine neue Aufnahme ersetzt die alte. Nach der Aufnahme sollte das Tempo nicht mehr geändert werden.")
        }

    }, right = {
        Card {
            Title("Stimm-Modulator")
            PillRow {
                for (vp in VOICE_PRESETS) {
                    val active = p.vocPitch == vp.pitch && p.vocHarmony == vp.harmony && p.vocRobot == vp.robot && p.vocPhone == vp.phone
                    Pill(vp.name, selected = active) {
                        vm.edit { p.vocPitch = vp.pitch; p.vocHarmony = vp.harmony; p.vocRobot = vp.robot; p.vocPhone = vp.phone }
                    }
                }
            }
            ParamSlider(vm, "Tonhöhe", p.vocPitch.toFloat(), -12f..12f, "${if (p.vocPitch > 0) "+" else ""}${p.vocPitch} HT", steps = 23) { p.vocPitch = Math.round(it) }
            ParamSlider(vm, "2. Stimme", p.vocHarmony.toFloat(), -12f..12f, if (p.vocHarmony == 0) "aus" else "${if (p.vocHarmony > 0) "+" else ""}${p.vocHarmony} HT", steps = 23) { p.vocHarmony = Math.round(it) }
            ParamSlider(vm, "Roboter", p.vocRobot, 0f..1f, "${(p.vocRobot * 100).toInt()} %") { p.vocRobot = it }
            PillRow {
                Pill("Telefon-Klang", selected = p.vocPhone) { vm.edit { p.vocPhone = !p.vocPhone } }
            }
            ParamSlider(vm, "Latenz", p.vocLatencyMs.toFloat(), 0f..400f, "${p.vocLatencyMs} ms") { p.vocLatencyMs = it.toInt() }
            Label("Der Modulator wirkt beim Abspielen und beim Export, die Aufnahme selbst bleibt unverändert. Sitzt der Gesang zu spät, Latenz erhöhen. Hall, Delay und EQ der Stimme findest du im Mixer.")
        }
        NextStep("Weiter: Abmischen", onNext)
        if (v < 0) Spacer(Modifier.height(0.dp))
    })
}

@Composable
fun MixerTab(vm: MainViewModel, onNext: () -> Unit) {
    val v = vm.version
    val p = vm.project
    var open by rememberSaveable { mutableIntStateOf(-1) }

    Panes(vm.wide, 1f, left = {
        for (t in 0 until Tracks.DRUMS) MixerStrip(vm, t, v, open == t) { open = if (open == t) -1 else t }
        Card {
            Title("Master")
            ParamSlider(vm, "Lautstärke", p.masterVol, 0f..1f, "${(p.masterVol * 100).toInt()} %") { p.masterVol = it }
            ParamSlider(vm, "DJ-Filter", p.masterFilter, -1f..1f, if (p.masterFilter < -0.02f) "Tiefpass" else if (p.masterFilter > 0.02f) "Hochpass" else "aus") {
                p.masterFilter = if (Math.abs(it) < 0.06f) 0f else it
            }
            PillRow {
                Pill("Sidechain (Pumpen zur Kick)", selected = p.sidechainOn) { vm.edit { p.sidechainOn = !p.sidechainOn } }
            }
            ParamSlider(vm, "Kompressor", p.masterComp, 0f..1f, "${(p.masterComp * 100).toInt()} %") { p.masterComp = it }
            Label("Sidechain schaltet das Pumpen für alle Spuren ein oder aus; wie stark jede Spur reagiert, stellst du bei der Spur selbst ein. Der Kompressor verdichtet den Mix und macht ihn lauter. Ein Limiter am Ende verhindert Übersteuern. Das DJ-Filter wird mit exportiert – vor dem Export auf „aus“ stellen.")
        }
    }, right = {
        for (t in Tracks.DRUMS until Tracks.COUNT) MixerStrip(vm, t, v, open == t) { open = if (open == t) -1 else t }
        NextStep("Weiter: Exportieren", onNext)
        if (v < 0) Spacer(Modifier.height(0.dp))
    })
}

/** Ein Kanalzug im Mixer: Name, Stumm, Solo, Lautstärke – aufklappbar für Klang und Effekte. */
@Composable
private fun MixerStrip(vm: MainViewModel, t: Int, v: Int, open: Boolean, onToggle: () -> Unit) {
    val p = vm.project
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.width(66.dp).clip(Corner).clickable(onClick = onToggle)) {
                Text(Tracks.NAMES[t], color = TrackColors[t], fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(if (open) "weniger ▴" else "mehr ▾", color = TextDim, fontSize = 10.sp)
            }
            Pill("M", selected = p.mute[t], color = Danger) { vm.edit { p.mute[t] = !p.mute[t] } }
            Pill("S", selected = p.solo[t]) { vm.edit { p.solo[t] = !p.solo[t] } }
            var dragging by remember { mutableStateOf(false) }
            Slider(
                value = p.vol[t],
                onValueChange = {
                    if (!dragging) { dragging = true; vm.snapshot() }
                    p.vol[t] = it; vm.changed()
                },
                onValueChangeFinished = { dragging = false },
                modifier = Modifier.weight(1f)
            )
        }
        if (open) TrackControls(vm, t, v)
    }
}

/** Alle Klang- und Effekt-Regler einer Spur (Mixer und Effekt-Fenster nutzen dieselben). */
@Composable
fun TrackControls(vm: MainViewModel, t: Int, v: Int) {
    val p = vm.project
    if (t in Tracks.BASS..Tracks.PAD) {
        val names = p.soundNames(t)
        PillRow {
            Dropdown("Klang: " + names[p.soundPos(t)], names) { vm.edit { p.setSoundPos(t, it) } }
        }
    } else if (t < Tracks.DRUMS) {
        val perc = t == Tracks.PERC
        val names = if (perc) SoundNames.PERCS.toList() else SoundNames.KITS.toList()
        val slot = if (perc) SoundNames.PERC_I else SoundNames.KIT
        PillRow {
            Dropdown((if (perc) "Instrument: " else "Drum-Kit: ") + names[p.sound[slot].coerceIn(0, names.size - 1)], names) { vm.edit { p.sound[slot] = it } }
        }
    }
    ParamSlider(vm, "Panorama", p.pan[t], -1f..1f, panText(p.pan[t])) { p.pan[t] = if (Math.abs(it) < 0.05f) 0f else it }
    ParamSlider(vm, "Hall", p.rev[t], 0f..1f, "${(p.rev[t] * 100).toInt()} %") { p.rev[t] = it }
    ParamSlider(vm, "Echo", p.del[t], 0f..1f, "${(p.del[t] * 100).toInt()} %") { p.del[t] = it }
    if (t != Tracks.KICK) {
        ParamSlider(vm, "Sidechain", p.side[t], 0f..1f, if (p.side[t] < 0.03f) "aus" else "${(p.side[t] * 100).toInt()} %") { p.side[t] = if (it < 0.03f) 0f else it }
    }
    ParamSlider(vm, "Verzerrung", p.dist[t], 0f..1f, "${(p.dist[t] * 100).toInt()} %") { p.dist[t] = if (it < 0.03f) 0f else it }
    if (t in Tracks.BASS..Tracks.PAD) {
        val i = t - Tracks.BASS
        ParamSlider(vm, "Filter", p.tone[i], -1f..1f, if (p.tone[i] < -0.05f) "dunkel" else if (p.tone[i] > 0.05f) "hell" else "normal") { p.tone[i] = it }
    }
    // Plugins: antippen schaltet ein, der Regler erscheint nur für eingeschaltete
    Label("Plugins (antippen zum Ein- und Ausschalten)")
    val pv = p.plug[t]
    for (row in Project.PLUGINS.indices.chunked(4)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in row) {
                Pill(Project.PLUGINS[k], Modifier.weight(1f), selected = pv[k] > 0f, color = TrackColors[t]) {
                    vm.edit { pv[k] = if (pv[k] > 0f) 0f else 0.5f }
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    for (k in Project.PLUGINS.indices) {
        if (pv[k] > 0f) {
            ParamSlider(vm, Project.PLUGINS[k], pv[k], 0.05f..1f, "${(pv[k] * 100).toInt()} %") { pv[k] = it }
            Label(Project.PLUGINS[k] + ": " + Project.PLUGIN_HINTS[k])
        }
    }
    EqEditor(vm, p.eq[t], 0, t, v) { }
}

/** Effekt-Fenster einer Spur: öffnet sich beim Tipp auf den Spurnamen im Pattern. */
@Composable
fun TrackFxDialog(vm: MainViewModel, t: Int, onAutomation: (Int) -> Unit, onClose: () -> Unit) {
    val v = vm.version
    val p = vm.project
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${Tracks.NAMES[t]}: Klang und Effekte") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillRow {
                    Pill("Stumm", selected = p.mute[t], color = Danger) { vm.edit { p.mute[t] = !p.mute[t] } }
                    Pill("Solo", selected = p.solo[t]) { vm.edit { p.solo[t] = !p.solo[t] } }
                }
                ParamSlider(vm, "Lautstärke", p.vol[t], 0f..1f, "${(p.vol[t] * 100).toInt()} %") { p.vol[t] = it }
                TrackControls(vm, t, v)
                Label("Verlauf über 4 Takte einzeichnen:")
                PillRow {
                    Pill("Lautstärke") { onAutomation(0) }
                    Pill("Filter") { onAutomation(1) }
                    Pill("Echo") { onAutomation(2) }
                    Pill("Hall") { onAutomation(3) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fertig") } }
    )
}

/** 8-Band-EQ: Balken mit dem Finger ziehen, Mitte = unverändert. */
@Composable
fun EqEditor(vm: MainViewModel, bands: FloatArray, offset: Int, track: Int, v: Int, onChange: () -> Unit) {
    val n = Project.EQ_BANDS
    val changed by rememberUpdatedState(onChange)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("8-Band-EQ", color = TextCol, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Pill("Zurücksetzen") { vm.edit { for (i in 0 until n) bands[offset + i] = 0f; changed() } }
    }
    Canvas(
        Modifier.fillMaxWidth().height(130.dp).clip(Corner).background(CellOff)
            .pointerInput(track, offset, bands) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    vm.snapshot()
                    fun put(pos: Offset) {
                        val i = (pos.x / (size.width / n.toFloat())).toInt().coerceIn(0, n - 1)
                        var value = (1f - 2f * pos.y / size.height).coerceIn(-1f, 1f)
                        if (Math.abs(value) < 0.08f) value = 0f
                        bands[offset + i] = value
                        changed()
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
        val w = size.width / n
        val mid = size.height / 2f
        drawRect(Color.White.copy(alpha = 0.25f), Offset(0f, mid - 1f), Size(size.width, 2f))
        for (i in 0 until n) {
            val h = bands[offset + i] * mid
            val top = if (h >= 0f) mid - h else mid
            drawRoundRect(TrackColors[track], Offset(i * w + 5f, top), Size(w - 10f, Math.abs(h).coerceAtLeast(4f)), CornerRadius(5f, 5f))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        for (i in 0 until n) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Project.EQ_LABELS[i], color = TextDim, fontSize = 10.sp, maxLines = 1)
                Text(dbText(bands[offset + i]).removeSuffix(" dB"), color = if (bands[offset + i] != 0f) TextCol else TextDim, fontSize = 10.sp, maxLines = 1)
            }
        }
    }
    Label("Frequenzen in Hertz, darunter die Anhebung oder Absenkung in dB (±12).")
}

private fun panText(x: Float): String = when {
    x < -0.04f -> "L ${(-x * 100).toInt()}"
    x > 0.04f -> "R ${(x * 100).toInt()}"
    else -> "Mitte"
}

private fun dbText(x: Float): String {
    val db = Math.round(x * 12f)
    return if (db > 0) "+$db dB" else "$db dB"
}
