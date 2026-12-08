package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.MainViewModel
import app.beatforge.engine.Engine
import app.beatforge.engine.KeyPresets
import app.beatforge.engine.Scales
import app.beatforge.engine.Tracks

private const val WHITE_KEYS = 15
private val WHITE_SEMIS = intArrayOf(0, 2, 4, 5, 7, 9, 11)
private val HAS_BLACK = booleanArrayOf(true, true, false, true, true, true, false)

/** Welche Taste (MIDI-Nummer) liegt an dieser Position? */
private fun keyAt(x: Float, y: Float, w: Float, h: Float, start: Int): Int {
    val kw = w / WHITE_KEYS
    if (y < h * 0.6f) {
        val boundary = Math.round(x / kw)
        val i = boundary - 1
        if (i in 0 until WHITE_KEYS - 1 && HAS_BLACK[i % 7] && Math.abs(x - boundary * kw) < kw * 0.3f) {
            return start + WHITE_SEMIS[i % 7] + 12 * (i / 7) + 1
        }
    }
    val wi = (x / kw).toInt().coerceIn(0, WHITE_KEYS - 1)
    return start + WHITE_SEMIS[wi % 7] + 12 * (wi / 7)
}

/** Klavier zum Einspielen: mehrere Finger gleichzeitig, Akkord-Automatik, Arpeggiator, Aufnahme. */
@Composable
fun KeyboardPanel(vm: MainViewModel, height: Dp) {
    val v = vm.version
    val p = vm.project
    val start = vm.keyStart
    val pressed = remember { mutableStateMapOf<Long, Int>() }

    DisposableEffect(start) {
        onDispose {
            for (m in pressed.values) vm.keyUp(m)
            pressed.clear()
        }
    }

    Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 8.dp, vertical = 6.dp)) {
        PillRow(Modifier.padding(bottom = 6.dp)) {
            Pill("Bass", selected = vm.keyTarget == Tracks.BASS, color = TrackColors[Tracks.BASS]) { vm.pickKeyTarget(Tracks.BASS) }
            Pill("Lead", selected = vm.keyTarget == Tracks.LEAD, color = TrackColors[Tracks.LEAD]) { vm.pickKeyTarget(Tracks.LEAD) }
            Pill("Pad", selected = vm.keyTarget == Tracks.PAD, color = TrackColors[Tracks.PAD]) { vm.pickKeyTarget(Tracks.PAD) }
            Dropdown("Preset: " + (KeyPresets.NAMES.getOrNull(vm.keyPreset) ?: "wählen"), KeyPresets.NAMES) { vm.applyKeyPreset(it) }
            Pill("Okt −") { vm.shiftOctave(-1) }
            Pill("ab ${Scales.midiName(start)}", enabled = false) { }
            Pill("Okt +") { vm.shiftOctave(1) }
            Pill("Akkord", selected = vm.keyChord) { vm.toggleChord() }
            Pill("Arp", selected = vm.keyArp) { vm.toggleArp() }
            Pill("● Rec", selected = vm.keyRec, color = Danger) { vm.toggleKeyRec() }
        }
        if (vm.keyArp) {
            PillRow(Modifier.padding(bottom = 6.dp)) {
                Dropdown("Spielweise: ${Engine.ARP_MODES[vm.arpMode]}", Engine.ARP_MODES.toList()) { vm.pickArpMode(it) }
                Dropdown("Tempo: ${Engine.ARP_RATES[vm.arpRate]}", Engine.ARP_RATES.toList()) { vm.pickArpRate(it) }
                Pill("2 Oktaven", selected = vm.arpTwoOctaves) { vm.toggleArpOctaves() }
            }
        }
        val names = pressed.values.sorted().distinct().joinToString("  ") { Scales.midiName(it) }
        androidx.compose.material3.Text(
            if (names.isEmpty()) "Ton: –" else "Ton: $names" + (if (vm.keyChord) "  (als Akkord)" else ""),
            color = TrackColors[vm.keyTarget.coerceIn(0, TrackColors.size - 1)],
            fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Canvas(
            Modifier.fillMaxWidth().height(height)
                .pointerInput(start) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            for (ch in ev.changes) {
                                val id = ch.id.value
                                if (ch.pressed) {
                                    val midi = keyAt(ch.position.x, ch.position.y, size.width.toFloat(), size.height.toFloat(), start)
                                    val old = pressed[id]
                                    if (old != midi) {
                                        if (old != null) vm.keyUp(old)
                                        pressed[id] = midi
                                        vm.keyDown(midi)
                                    }
                                } else {
                                    val old = pressed.remove(id)
                                    if (old != null) vm.keyUp(old)
                                }
                                ch.consume()
                            }
                        }
                    }
                }
        ) {
            if (v < 0) return@Canvas
            val kw = size.width / WHITE_KEYS
            val h = size.height
            val down = pressed.values
            val accent = TrackColors[vm.keyTarget.coerceIn(0, TrackColors.size - 1)]
            for (i in 0 until WHITE_KEYS) {
                val midi = start + WHITE_SEMIS[i % 7] + 12 * (i / 7)
                val inScale = Scales.inScale(p.root, p.scale, midi)
                val col = when {
                    down.contains(midi) -> accent
                    inScale -> Color(0xFFF2F2F2)
                    else -> Color(0xFF8D9099)
                }
                drawRoundRect(col, Offset(i * kw + 1.5f, 0f), Size(kw - 3f, h), CornerRadius(8f, 8f))
                if (Math.floorMod(midi - p.root, 12) == 0) {
                    drawCircle(Accent, kw * 0.12f, Offset(i * kw + kw / 2f, h - kw * 0.3f))
                }
            }
            for (i in 0 until WHITE_KEYS - 1) {
                if (!HAS_BLACK[i % 7]) continue
                val midi = start + WHITE_SEMIS[i % 7] + 12 * (i / 7) + 1
                val inScale = Scales.inScale(p.root, p.scale, midi)
                val col = when {
                    down.contains(midi) -> accent
                    inScale -> Color(0xFF15161A)
                    else -> Color(0xFF4A4D57)
                }
                val x = (i + 1) * kw - kw * 0.3f
                drawRoundRect(col, Offset(x, 0f), Size(kw * 0.6f, h * 0.6f), CornerRadius(6f, 6f))
                if (Math.floorMod(midi - p.root, 12) == 0) {
                    drawCircle(Accent, kw * 0.09f, Offset(x + kw * 0.3f, h * 0.6f - kw * 0.25f))
                }
            }
        }
    }
}
