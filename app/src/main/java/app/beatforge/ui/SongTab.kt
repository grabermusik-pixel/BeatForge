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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.MainViewModel
import app.beatforge.engine.OneShots
import app.beatforge.engine.PhraseHelper
import app.beatforge.engine.Project
import app.beatforge.engine.Section
import app.beatforge.engine.Tracks

private const val NO_DRAG = -99

private val PatColors = listOf(
    Color(0xFFFFB300), Color(0xFF4DD0E1), Color(0xFFF06292), Color(0xFF9CCC65),
    Color(0xFFBA68C8), Color(0xFFFF8A65), Color(0xFF64B5F6), Color(0xFFE0E0E0)
)

private val SectionColors = listOf(
    Color(0xFF546E7A), Color(0xFFFFA726), Color(0xFFEF5350), Color(0xFF42A5F5),
    Color(0xFF78909C), Color(0xFF66BB6A), Color(0xFFAB47BC)
)

@Composable
fun SongTab(vm: MainViewModel, onNext: () -> Unit) {
    val v = vm.version
    val p = vm.project
    val secs = p.sections
    val sel = vm.selectedSection.coerceIn(0, maxOf(0, secs.size - 1))
    var brush by rememberSaveable { mutableIntStateOf(0) }
    // Ziehen und Ablegen: welcher Baustein gerade gezogen wird, wie weit, und über welcher Zelle er schwebt
    var dragK by remember { mutableIntStateOf(NO_DRAG) }
    var dragDelta by remember { mutableStateOf(Offset(0f, 0f)) }
    var dragStart by remember { mutableStateOf(Offset(0f, 0f)) }
    var hover by remember { mutableIntStateOf(-1) }
    val chipPos = remember { HashMap<Int, Offset>() }
    val cellBounds = remember { HashMap<Int, Rect>() }      // Schlüssel: Abschnitt * 16 + Spur

    Panes(vm.wide, 1.6f, left = {
        Card {
            Title("Vorlage")
            PillRow {
                for (t in PhraseHelper.templates(p.style)) {
                    Pill("${t.name} · ${t.bars} T") { vm.applyTemplate(t) }
                }
                Pill("Leer (ohne Vorlage)", enabled = secs.isNotEmpty()) { vm.clearSong() }
            }
            Label("Eine Vorlage ersetzt den ganzen Aufbau. Mit „Leer“ baust du ihn selbst über „+ Abschnitt“ Stück für Stück auf.")
        }

        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title("Aufbau")
                Spacer(Modifier.weight(1f))
                Label("${p.totalBars()} Takte · ${formatTime(p.songSeconds())} min")
            }
            // Baustein wählen, dann in die Zellen tippen – Bausteine aneinanderkleben wie Clips
            Label("Baustein ins Raster ziehen – oder antippen und dann Zellen tippen")
            // Palette: jeder Baustein lässt sich mit dem Finger auf eine Zelle im Raster ziehen
            Row(Modifier.fillMaxWidth().zIndex(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (k in -1 until Project.PATTERNS) {
                    val dragging = dragK == k
                    Box(
                        Modifier.weight(1f).height(ControlHeight)
                            .offset { if (dragging) IntOffset(dragDelta.x.toInt(), dragDelta.y.toInt()) else IntOffset(0, 0) }
                            .onGloballyPositioned { chipPos[k] = it.positionInWindow() }
                            .clip(Corner)
                            .background(if (k < 0) Panel2 else PatColors[k])
                            .border(2.dp, if (brush == k || dragging) Color.White else Color.Transparent, Corner)
                            .pointerInput(k) {
                                detectDragGestures(
                                    onDragStart = { off ->
                                        dragK = k
                                        dragDelta = Offset(0f, 0f)
                                        dragStart = (chipPos[k] ?: Offset(0f, 0f)) + off
                                        hover = -1
                                    },
                                    onDragEnd = {
                                        val h = hover
                                        val list = vm.project.sections
                                        if (h >= 0 && h / 16 < list.size) {
                                            val sec = list[h / 16]
                                            vm.selectedSection = h / 16
                                            vm.edit { sec.tp[h % 16] = k }
                                        }
                                        dragK = NO_DRAG; hover = -1; dragDelta = Offset(0f, 0f)
                                    },
                                    onDragCancel = { dragK = NO_DRAG; hover = -1; dragDelta = Offset(0f, 0f) },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragDelta += amount
                                        val pos = dragStart + dragDelta
                                        var found = -1
                                        for ((key, r) in cellBounds) if (r.contains(pos)) { found = key; break }
                                        hover = found
                                    }
                                )
                            }
                            .clickable { brush = k },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (k < 0) "Leer" else Project.PAT_NAMES[k],
                            color = if (k < 0) TextCol else Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                        )
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Spaltenbreite: so breit wie möglich, proportional zur Taktzahl; erst wenn es nicht passt, wird gescrollt
            val totalBars = maxOf(1, secs.sumOf { it.bars })
            val free = maxWidth - 46.dp - 3.dp * secs.size
            val unit = if (free / totalBars > 5.dp) free / totalBars else 5.dp
            Row {
                Column(Modifier.width(46.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.height(18.dp).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                        Text("Loop", color = Accent, fontSize = 11.sp)
                    }
                    Box(Modifier.height(56.dp))
                    for (t in 0 until Tracks.COUNT) {
                        // Tipp auf den Spurnamen: ganze Zeile auf einmal füllen oder leeren
                        var rowMenu by remember { mutableStateOf(false) }
                        Box(Modifier.height(28.dp).fillMaxWidth().clickable { rowMenu = true }, contentAlignment = Alignment.CenterStart) {
                            Text(Tracks.SHORT[t] + " ▾", color = TrackColors[t], fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            DropdownMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                                DropdownMenuItem(text = { Text("In allen Abschnitten leeren") }, onClick = { rowMenu = false; vm.fillRow(t, -1) })
                                for (k in 0 until Project.PATTERNS) {
                                    DropdownMenuItem(text = { Text("Überall Baustein ${Project.PAT_NAMES[k]}") }, onClick = { rowMenu = false; vm.fillRow(t, k) })
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    secs.forEachIndexed { i, s ->
                        val playingHere = vm.songMode && vm.section == i
                        val inLoop = vm.loopFrom >= 0 && i >= vm.loopFrom && i <= vm.loopTo
                        Column(Modifier.width(if (unit * s.bars > 44.dp) unit * s.bars else 44.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            // Loop-Leiste über der Zeitleiste
                            Box(
                                Modifier.fillMaxWidth().height(18.dp).clip(Corner)
                                    .background(if (inLoop) Accent else Panel2)
                                    .clickable { vm.tapLoop(i) }
                            )
                            Box(
                                Modifier.fillMaxWidth().height(56.dp).clip(Corner)
                                    .background(SectionColors[s.type.coerceIn(0, SectionColors.size - 1)].copy(alpha = if (i == sel) 1f else 0.55f))
                                    .border(2.dp, if (i == sel) Color.White else Color.Transparent, Corner)
                                    .clickable {
                                        // läuft der Song, springt die Wiedergabe direkt zum angetippten Abschnitt
                                        if (vm.playing && vm.songMode && !vm.vocalRecording) vm.playFrom(i) else vm.selectedSection = i
                                    }
                            ) {
                                if (playingHere) {
                                    val frac = ((vm.secBar * 16 + maxOf(0, vm.step)) / (s.bars * 16f)).coerceIn(0f, 1f)
                                    Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Color.White.copy(alpha = 0.25f)))
                                }
                                Column(Modifier.padding(4.dp)) {
                                    Text(Section.TYPES[s.type], color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text("${s.bars} T" + (if (s.fill) " ⤴" else "") + (if (s.shot > 0) " ✦" else ""), color = Color.White, fontSize = 10.sp, maxLines = 1)
                                }
                            }
                            for (t in 0 until Tracks.COUNT) {
                                val c = s.tp[t]
                                Box(
                                    Modifier.fillMaxWidth().height(28.dp)
                                        .onGloballyPositioned { cellBounds[i * 16 + t] = it.boundsInWindow() }
                                        .clip(Corner)
                                        .background(if (c >= 0) PatColors[c.coerceIn(0, PatColors.size - 1)] else CellOff)
                                        .border(2.dp, if (hover == i * 16 + t) Color.White else Color.Transparent, Corner)
                                        .clickable {
                                            vm.selectedSection = i
                                            vm.edit { s.tp[t] = if (s.tp[t] == brush && brush >= 0) -1 else brush }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (c >= 0) Text(
                                        if (t == Tracks.VOCAL) "an" else Project.PAT_NAMES[c.coerceIn(0, Project.PATTERNS - 1)],
                                        color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
            Label("Jede Zeile ist eine Spur, jede Spalte ein Abschnitt. So spielt z. B. der Bass schon Baustein B, während die Drums bei A bleiben. Bausteine lassen sich aus der Leiste direkt auf eine Zelle ziehen; die Zielzelle wird beim Ziehen weiß umrandet. „Leer“ auf eine Zelle gezogen entfernt den Baustein. Loop-Leiste oben: Abschnitte antippen, um einen Bereich zu markieren, der wiederholt wird; Tipp in den Bereich löscht ihn.")
            Label("Den ganzen Song flüssiger machen")
            PillRow {
                Pill("Song glätten", selected = true) { vm.smoothSong() }
                Pill("Phrasen-Fills alle 8 Takte", selected = p.phraseFills) { vm.edit { p.phraseFills = !p.phraseFills } }
            }
            Label("„Song glätten“ setzt Übergänge vor Höhepunkten, Filterfahrten in Aufbau und Outro, einen Crash auf jeden Einsatz und schaltet Überblenden ein. Phrasen-Fills spielen am Ende jeder 8-Takt-Phrase einen kleinen Hi-Hat-Wirbel, damit lange Abschnitte nicht stehen bleiben.")
            Label("Übergänge: Spuren blenden zwischen den Abschnitten ineinander")
            PillRow {
                Pill("Hart", selected = p.blendBars == 0) { vm.edit { p.blendBars = 0 } }
                Pill("1 Takt", selected = p.blendBars == 1) { vm.edit { p.blendBars = 1 } }
                Pill("2 Takte", selected = p.blendBars == 2) { vm.edit { p.blendBars = 2 } }
                Pill("4 Takte", selected = p.blendBars == 4) { vm.edit { p.blendBars = 4 } }
                Pill("8 Takte", selected = p.blendBars == 8) { vm.edit { p.blendBars = 8 } }
            }
            PillRow {
                Pill("▶ Ab hier", enabled = secs.isNotEmpty() && !vm.vocalRecording) { vm.playFrom(sel) }
                Pill("Diesen Abschnitt loopen", selected = vm.loopFrom == sel && vm.loopTo == sel) {
                    if (vm.loopFrom == sel && vm.loopTo == sel) vm.clearLoop() else { vm.clearLoop(); vm.tapLoop(sel) }
                }
                Pill("Loop aus", enabled = vm.loopFrom >= 0) { vm.clearLoop() }
            }
            PillRow {
                Pill("+ Abschnitt") { vm.addSection() }
                Pill("◀", enabled = sel > 0) { vm.moveSection(-1) }
                Pill("▶", enabled = sel < secs.size - 1) { vm.moveSection(1) }
                Pill("Duplizieren", enabled = secs.isNotEmpty()) { vm.duplicateSection() }
                Pill("Teilen", enabled = secs.isNotEmpty()) { vm.splitSection() }
                Pill("Variation", enabled = secs.isNotEmpty()) { vm.varySection() }
                Pill("Löschen", enabled = secs.isNotEmpty()) { vm.deleteSection() }
            }
        }

    }, right = {
        val s = secs.getOrNull(sel)
        if (s != null) {
            Card {
                Title("Abschnitt ${sel + 1}: ${Section.TYPES[s.type]}")
                Label("Art")
                PillRow {
                    Section.TYPES.forEachIndexed { i, name ->
                        Pill(name, selected = s.type == i, color = SectionColors[i]) { vm.edit { s.type = i } }
                    }
                }
                Label("Länge in Takten")
                PillRow {
                    for (len in Section.LENGTHS) Pill("$len", selected = s.bars == len) { vm.edit { s.bars = len } }
                }
                Label("Ganze Spalte füllen")
                PillRow {
                    for (i in 0 until Project.PATTERNS) {
                        Pill("Alle auf ${Project.PAT_NAMES[i]}", color = PatColors[i]) { vm.edit { s.setAll(i, if (s.mask == 0) Tracks.ALL else s.mask) } }
                    }
                }
                PillRow {
                    Pill("Spuren-Vorschlag") { vm.edit { s.setAll(s.pat, PhraseHelper.defaultMask(s.type, p.style)) } }
                    Pill("Übergang am Ende", selected = s.fill) { vm.edit { s.fill = !s.fill } }
                }
                if (s.fill) {
                    Label("Übergangs-Effekt im letzten Takt (danach folgt ein Einschlag)")
                    PillRow {
                        Section.FX.forEachIndexed { i, name ->
                            Pill(name, selected = s.fx == i) { vm.edit { s.fx = i } }
                        }
                    }
                }
                Label("One-Shot am Anfang des Abschnitts")
                PillRow {
                    Dropdown(OneShots.NAMES[s.shot.coerceIn(0, OneShots.NAMES.size - 1)], OneShots.NAMES.toList()) { k ->
                        vm.edit { s.shot = k }
                        if (k > 0) vm.fireShot(k)
                    }
                }
                Label("Filterfahrt über den Abschnitt")
                PillRow {
                    Section.SWEEPS.forEachIndexed { i, name ->
                        Pill(name, selected = s.sweep == i) { vm.edit { s.sweep = i } }
                    }
                }
            }
        }

        Card {
            Title("Phrasen-Hilfe")
            for (h in PhraseHelper.hints(p)) {
                Row {
                    Text("•  ", color = Accent, fontSize = 13.sp)
                    Text(h, color = TextCol, fontSize = 13.sp)
                }
            }
            Label("Faustregel: Musik läuft in Phrasen von 8 Takten. Alle 8 oder 16 Takte kommt etwas dazu oder fällt weg, vor dem Höhepunkt setzt die Kick kurz aus.")
        }
        NextStep("Weiter: Gesang aufnehmen", onNext)
        if (v < 0) Spacer(Modifier.height(0.dp))
    })
}
