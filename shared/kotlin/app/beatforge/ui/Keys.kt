package app.beatforge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.engine.KeySettings
import app.beatforge.song.*
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio

private class Key(val midi: Int, val x: Float, val w: Float, val black: Boolean)

/** Spielbare Tastatur: nur Töne der Tonart (gleich große Felder) oder Klaviatur mit schwarzen Tasten. Für Drums: Pads. */
@Composable
fun Keyboard(vm: Studio, height: Dp) {
    val t = vm.track ?: return
    val drums = t.kind == Kind.DRUMS; val col = C.track(t.color)
    Column(Modifier.fillMaxWidth().background(C.panel)) {
        Strip(Modifier.padding(horizontal = 6.dp, vertical = 5.dp)) {
            Btn(if (vm.keyRecord) "Stopp" else "Einspielen", icon = if (vm.keyRecord) Ic.STOP else Ic.REC, on = vm.keyRecord, color = C.glow) { vm.toggleKeyRecord() }
            if (!drums) {
                Choice("Akkorde", KeySettings.CHORDS[vm.keyChord], height = 40.dp) { vm.sheet = Sheet.Pick("Was eine Taste spielt", KeySettings.CHORDS.toList(), vm.keyChord, 2) { vm.chooseChord(it) } }
                Choice("Arpeggio", KeySettings.ARPS[vm.keyArp], height = 40.dp) { vm.sheet = Sheet.Pick("Arpeggio", KeySettings.ARPS.toList(), vm.keyArp, 2) { vm.chooseArp(it) } }
                if (vm.keyArp > 0) {
                    Choice("Tempo", KeySettings.RATES[vm.keyRate], height = 40.dp) { vm.sheet = Sheet.Pick("Arpeggio-Tempo", KeySettings.RATES.toList(), vm.keyRate, 3) { vm.chooseRate(it) } }
                    Seg(listOf("1", "2", "3"), vm.keyOct - 1, Modifier.width(108.dp), height = 40.dp) { vm.chooseOct(it + 1) }
                }
                Btn(null, icon = Ic.LEFT, desc = "Oktave tiefer") { vm.keyBase = (vm.keyBase - 1).coerceAtLeast(1) }
                T("Oktave ${vm.keyBase}", size = 13, color = C.dim)
                Btn(null, icon = Ic.RIGHT, desc = "Oktave höher") { vm.keyBase = (vm.keyBase + 1).coerceAtMost(7) }
                Seg(listOf("Tonart", "Alle"), if (vm.keyScale) 0 else 1, Modifier.width(124.dp), height = 40.dp) { vm.keyScale = it == 0 }
            }
            Choice("Raster", Studio.QUANT_NAMES[vm.quantize], height = 40.dp) { vm.sheet = Sheet.Pick("Raster beim Einspielen", Studio.QUANT_NAMES.toList(), vm.quantize, 2) { vm.quantize = it } }
        }
        val font = LocalFont.current; val tm = rememberTextMeasurer(64)
        val st = remember(font) { TextStyle(fontSize = 13.sp, fontFamily = font, fontWeight = FontWeight(600)) }
        BoxWithConstraints(Modifier.fillMaxWidth().height(height).clipToBounds().padding(horizontal = 4.dp).padding(bottom = 4.dp)) {
            vm.rev
            val song = vm.song; val w = maxWidth.value
            val keys: List<Key> = if (drums) List(8) { Key(it, it / 8f, 1 / 8f, false) } else if (vm.keyScale) {
                val n = (w / 52).toInt().coerceIn(8, 22); val base = vm.keyBase * 12 + 12 + song.root - (if (song.root > 6) 12 else 0)
                List(n) { Key(Theory.midi(base, song.scale, it), it / n.toFloat(), 1f / n, false) }
            } else {
                val n = (w / 46).toInt().coerceIn(8, 24); val out = ArrayList<Key>(); var m = vm.keyBase * 12 + 12
                for (i in 0 until n) { out.add(Key(m, i / n.toFloat(), 1f / n, false)); if (Theory.isBlack(m + 1)) { if (i < n - 1) out.add(Key(m + 1, (i + 0.68f) / n, 0.64f / n, true)); m += 2 } else m += 1 }
                out.sortedBy { it.black }
            }
            val ks by rememberUpdatedState(keys)
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Tastatur" }.pointerInput(vm.trackId) {
                val held = HashMap<Long, Int>()
                fun at(p: Offset): Int { val x = p.x / size.width; for (k in ks.reversed()) if (x >= k.x && x < k.x + k.w && (!k.black || p.y < size.height * 0.6f)) return k.midi; return -1 }
                try { awaitPointerEventScope { while (true) { val e = awaitPointerEvent()
                    for (c in e.changes) { val id = c.id.value
                        if (c.changedToDown()) { val k = at(c.position); if (k >= 0) { held[id] = k; vm.keyDown(k, (0.55f + 0.45f * c.position.y / size.height).coerceIn(0.4f, 1f)) } }
                        else if (!c.pressed) held.remove(id)?.let { k -> if (k !in held.values) vm.keyUp(k) }
                        else if (e.type == PointerEventType.Move && id in held && !drums) { val k = at(c.position); val o = held[id]!!; if (k >= 0 && k != o) { held[id] = k; if (o !in held.values) vm.keyUp(o); vm.keyDown(k) } }
                        c.consume() } } } } finally { for (k in held.values.toSet()) vm.keyUp(k) }
            }) {
                val sounding = vm.clip?.let { c -> val x = vm.clipTick(); if (x < 0) emptySet() else c.notes.filter { x >= it.start && x < it.start + it.len }.map { it.pitch }.toSet() } ?: emptySet()
                for (k in ks) {
                    val x = k.x * size.width + 1.5f; val ww = k.w * size.width - 3f; val hh = if (k.black) size.height * 0.6f else size.height
                    val on = k.midi in vm.pressed || k.midi in sounding
                    val root = !drums && Math.floorMod(k.midi - song.root, 12) == 0; val inS = drums || Theory.inScale(song.root, song.scale, k.midi)
                    drawRect(if (on) col else if (k.black) C.ink else if (root) C.deep(col, 0.45f) else if (inS) C.high else C.raised, Offset(x, 0f), Size(ww, hh))
                    if (k.black) drawRect(C.line, Offset(x, hh - 2), Size(ww, 2f))
                    val txt = if (drums) t.pads[k.midi].name else if (vm.keyScale && vm.keyChord in 1..2) Theory.chordName(song.root, song.scale, Theory.degree(song.root, song.scale, k.midi)) else Theory.name(k.midi)
                    if (!k.black) label(tm, st.copy(color = if (on) C.ink else if (root) C.text else C.dim), txt, x + 6.dp.toPx(), size.height - 24.dp.toPx(), ww - 8.dp.toPx())
                }
            }
        }
    }
}
