package app.beatforge.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.MainViewModel
import app.beatforge.engine.PhraseHelper
import app.beatforge.engine.Project
import app.beatforge.engine.Section
import app.beatforge.engine.Tracks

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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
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
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                secs.forEachIndexed { i, s ->
                    val playingHere = vm.songMode && vm.section == i
                    Box(
                        Modifier.width(maxOf(64, s.bars * 6).dp).height(70.dp)
                            .clip(Corner)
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
                        Column(Modifier.padding(6.dp)) {
                            Text(Section.TYPES[s.type], color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${s.bars} Takte", color = Color.White, fontSize = 11.sp, maxLines = 1)
                            Text("Pattern ${Project.PAT_NAMES[s.pat]}" + (if (s.fill) " ⤴" else ""), color = Color.White, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
            }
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
                Pill("Abschnitt wiederholen", selected = vm.loopSection) { vm.toggleLoopSection() }
            }
            PillRow {
                Pill("+ Abschnitt") { vm.addSection() }
                Pill("◀", enabled = sel > 0) { vm.moveSection(-1) }
                Pill("▶", enabled = sel < secs.size - 1) { vm.moveSection(1) }
                Pill("Duplizieren", enabled = secs.isNotEmpty()) { vm.duplicateSection() }
                Pill("Löschen", enabled = secs.isNotEmpty()) { vm.deleteSection() }
            }
        }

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
                Label("Pattern")
                PillRow {
                    for (i in 0 until Project.PATTERNS) Pill(Project.PAT_NAMES[i], selected = s.pat == i) { vm.edit { s.pat = i } }
                }
                Label("Aktive Spuren")
                PillRow {
                    for (t in 0 until Tracks.COUNT) {
                        Pill(Tracks.SHORT[t], selected = s.mask shr t and 1 == 1, color = TrackColors[t]) {
                            vm.edit { s.mask = s.mask xor (1 shl t) }
                        }
                    }
                }
                PillRow {
                    Pill("Spuren-Vorschlag") { vm.edit { s.mask = PhraseHelper.defaultMask(s.type, p.style) } }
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
    }
}
