package app.beatforge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.beatforge.engine.Export
import app.beatforge.song.*
import app.beatforge.studio.Area
import app.beatforge.studio.Sheet
import app.beatforge.studio.Studio

/** Alles, was über der Oberfläche aufgeht: schmal von unten, breit in der Mitte. */
@Composable
fun BoxScope.SheetHost(vm: Studio) {
    val s = vm.sheet ?: return
    fun close() { if (vm.progress == null) vm.sheet = null }
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) { androidx.compose.foundation.gestures.detectTapGestures { close() } })
    BoxWithConstraints(Modifier.matchParentSize()) {
        val w = if (vm.wide) Modifier.align(Alignment.Center).width(if (s is Sheet.NewSong || s is Sheet.ExportSheet) 620.dp else 480.dp) else Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        Column(w.heightIn(max = maxHeight * 0.92f).clip(Corner).background(C.panel).pointerInput(Unit) { androidx.compose.foundation.gestures.detectTapGestures { } }) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { T(title(vm, s), Modifier.weight(1f), size = 18, weight = 600); Btn(null, icon = Ic.CLOSE, quiet = true, desc = "Schließen") { close() } }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { key(s) { Body(vm, s) } }
        }
    }
}

private fun title(vm: Studio, s: Sheet): String = when (s) {
    is Sheet.Songs -> "Deine Songs"; is Sheet.NewSong -> "Neuer Song"; is Sheet.Settings -> "Tempo, Tonart und Akkorde"; is Sheet.ExportSheet -> "Exportieren"; is Sheet.AddTrack -> "Spur hinzufügen"
    is Sheet.TrackMenu -> vm.song.track(s.track)?.name ?: ""; is Sheet.PartMenu -> vm.song.parts.getOrNull(s.index)?.let { "${Part.NAMES[it.type]}, Takt ${it.bar + 1} bis ${it.end}" } ?: ""
    is Sheet.PlaceMenu -> "${vm.song.track(s.track)?.name} ${vm.song.track(s.track)?.clip(s.place.clip)?.name ?: ""}, ab Takt ${s.place.bar + 1}"; is Sheet.ClipMenu -> "Baustein ${vm.song.track(s.track)?.clip(s.clip)?.name ?: ""}"
    is Sheet.Pick -> s.title; is Sheet.Name -> s.title; is Sheet.Confirm -> s.title; is Sheet.Help -> "So baust du einen Song"
}

/** Zeile in einem Menü. */
@Composable
private fun Item(ic: Ic, label: String, sub: String? = null, color: Color = C.text, onTap: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(Corner).background(C.raised).tap { onTap() }.semantics { contentDescription = label }.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Icon(ic, color, 16.dp); Column(Modifier.weight(1f)) { T(label, size = 15, color = color, weight = 600); if (sub != null) T(sub, size = 13, color = C.dim, lines = 3, weight = 400) }
}

@Composable
private fun Items(content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(5.dp), content = content)

@Composable
private fun ColumnScope.Body(vm: Studio, s: Sheet) {
    vm.rev
    val song = vm.song
    fun done(f: () -> Unit): () -> Unit = { vm.sheet = null; f() }
    when (s) {
        is Sheet.Pick -> Tiles(if (s.columns == 1) 400.dp else if (s.columns == 2) 150.dp else 96.dp, s.options.mapIndexed { i, o -> { m: Modifier -> Btn(o, m, on = i == s.selected, height = 44.dp) { vm.sheet = null; s.onPick(i) } } })
        is Sheet.Confirm -> { Hint(s.text); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn(s.action, on = true, color = C.glow) { vm.sheet = null; s.onYes() }; Btn("Abbrechen") { vm.sheet = null } } }
        is Sheet.Name -> {
            var v by remember { mutableStateOf(TextFieldValue(s.value, TextRange(0, s.value.length))) }; val f = remember { FocusRequester() }
            LaunchedEffect(Unit) { try { f.requestFocus() } catch (e: Exception) { } }
            fun ok() { vm.sheet = null; if (v.text.isNotBlank()) s.onDone(v.text.trim()) }
            BasicTextField(v, { v = it }, Modifier.fillMaxWidth().clip(Corner).background(C.raised).padding(13.dp).focusRequester(f), textStyle = TextStyle(color = C.text, fontSize = 17.sp, fontFamily = LocalFont.current, fontWeight = FontWeight(500)), singleLine = true, cursorBrush = SolidColor(C.glow), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { ok() }))
            Btn("Übernehmen", Modifier.fillMaxWidth(), on = true) { ok() }
        }
        is Sheet.Songs -> {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Btn("Neuer Song", Modifier.weight(1f), icon = Ic.PLUS, on = true, height = 46.dp) { vm.sheet = Sheet.NewSong }; Btn("Umbenennen", icon = Ic.EDIT, height = 46.dp) { vm.sheet = Sheet.Name("Song umbenennen", song.name) { n -> vm.begin(); song.name = Store.clean(n); vm.touched(); vm.save() } } }
            Items {
                for (i in vm.songs()) { val cur = i.id == vm.currentSong
                    Row(Modifier.fillMaxWidth().height(54.dp).clip(Corner).background(if (cur) C.high else C.raised).tap { if (cur) vm.sheet = null else vm.openSong(i.id) }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { T(if (cur) song.name else i.name, size = 15, weight = 600); T((if (cur) "geöffnet · " else "") + i.detail, size = 13, color = C.dim) }
                        if (cur) Btn(null, icon = Ic.COPY, quiet = true, desc = "Kopie anlegen") { vm.copySong() }
                        Btn(null, icon = Ic.TRASH, quiet = true, desc = "${i.name} löschen") { vm.sheet = Sheet.Confirm("Song löschen?", "„${i.name}“ wird endgültig gelöscht. Exportierte WAV-Dateien bleiben.", "Löschen") { vm.deleteSong(i.id); vm.sheet = Sheet.Songs } }
                    } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Hint("Jede Änderung wird automatisch gespeichert.", Modifier.weight(1f)); Btn("Anleitung", quiet = true) { vm.sheet = Sheet.Help } }
        }
        is Sheet.NewSong -> {
            var st by remember { mutableIntStateOf(song.style.ordinal) }; var mood by remember { mutableIntStateOf(Composer.AUTO) }; var tp by remember { mutableIntStateOf(0) }
            val style = Style.values()[st]; val tpl = Arranger.templates(style); tp = tp.coerceIn(0, tpl.size - 1)
            T("Stil", size = 14, color = C.dim)
            Tiles(if (vm.wide) 180.dp else 108.dp, Style.values().map { x -> { m: Modifier -> Btn(x.label, m, on = x.ordinal == st, height = 42.dp) { st = x.ordinal; tp = 0 } } })
            Hint("${style.label}: ${style.info}, ${style.bpm.first} bis ${style.bpm.last} BPM")
            T("Stimmung", size = 14, color = C.dim); Seg(listOf("Dunkel", "Passend zum Stil", "Hell"), mood, Modifier.fillMaxWidth()) { mood = it }
            T("Aufbau", size = 14, color = C.dim)
            Tiles(130.dp, tpl.mapIndexed { i, x -> { m: Modifier -> Btn(x.name, m, on = i == tp, height = 42.dp) { tp = i } } })
            Hint("${tpl[tp].info.replaceFirstChar { it.uppercase() }} – ${tpl[tp].bars} Takte, rund ${Math.round(tpl[tp].bars * 240f / style.bpm.first / 60f * 2) / 2f} Minuten".replace(".5", ",5").replace(".0", ""))
            Btn("Song bauen und abspielen", Modifier.fillMaxWidth(), icon = Ic.PLAY, on = true, height = 50.dp) { vm.createSong(style, mood, tp) }
            Btn("Leer beginnen, ohne Vorlage", Modifier.fillMaxWidth(), icon = Ic.PLUS, height = 46.dp) { vm.blankSong(style) }
        }
        is Sheet.Settings -> {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(null, icon = Ic.MINUS, height = 48.dp, desc = "Langsamer") { vm.begin(); song.bpm = (song.bpm - 1).coerceAtLeast(50); vm.touched() }
                Value("Tempo", song.bpm.toFloat(), 60f, 180f, "${song.bpm} BPM", C.text, Modifier.weight(1f), default = (song.style.bpm.first + song.style.bpm.last) / 2f, onStart = { vm.begin() }) { song.bpm = Math.round(it); vm.touched() }
                Btn(null, icon = Ic.PLUS, height = 48.dp, desc = "Schneller") { vm.begin(); song.bpm = (song.bpm + 1).coerceAtMost(200); vm.touched() }
            }
            Value("Swing", song.swing, 0f, 0.5f, if (song.swing < 0.005f) "gerade" else pct(song.swing * 2), C.text, Modifier.fillMaxWidth(), default = 0f, onStart = { vm.begin() }) { song.swing = it; vm.changed() }
            T("Grundton – alle Noten ziehen mit um", size = 14, color = C.dim); Tiles(44.dp, (0 until 12).map { i -> { m: Modifier -> Btn(Theory.NOTES[i], m, on = i == song.root) { vm.setKey(i, song.scale) } } })
            T("Tonleiter", size = 14, color = C.dim); Tiles(96.dp, Theory.SCALES.indices.map { i -> { m: Modifier -> Btn(Theory.SCALES[i], m, on = i == song.scale) { vm.setKey(song.root, i) } } })
            T("Akkordfolge", size = 14, color = C.dim); Choice("Ein Akkord je Takt", song.prog.joinToString("   ") { Theory.chordName(song.root, song.scale, it) }, Modifier.fillMaxWidth()) { pickProg(vm) }
            Btn(if (song.metronome) "Metronom an" else "Metronom aus", on = song.metronome) { song.metronome = !song.metronome; vm.touched() }
        }
        is Sheet.AddTrack -> Items { for (r in Role.values()) Item(if (r == Role.VOCAL) Ic.MIC else if (r.kind == Kind.DRUMS) Ic.DICE else Ic.KEYS, r.label, when (r) { Role.DRUMS -> "Kit mit acht Pads"; Role.BASS -> "einstimmig, folgt den Akkorden"; Role.CHORDS -> "Flächen, Stabs und Begleitung"; Role.LEAD -> "Hauptmelodie"; Role.ARP -> "gebrochene Akkorde"; Role.FX -> "Riser, Einschläge, Wirbel"; else -> "Aufnahme mit dem Mikrofon" }, C.track(r.ordinal)) { vm.addTrack(r) } }
        is Sheet.TrackMenu -> { val t = song.track(s.track) ?: return
            Items {
                Item(Ic.CURVE, if (songLaneOpen(t.id)) "Verlauf ausblenden" else "Verlauf über den Song zeichnen", "Lautstärke, Filter, Hall oder Echo mit dem Finger malen", onTap = done { toggleSongLane(t.id) })
                Item(Ic.EDIT, "Umbenennen", onTap = { vm.sheet = Sheet.Name("Spur umbenennen", t.name) { n -> vm.edit(t.id) { t.name = Store.clean(n).take(16) } } })
                Item(Ic.STOP, if (t.strip.mute) "Stummschaltung aufheben" else "Stummschalten", onTap = done { vm.begin(); t.strip.mute = !t.strip.mute; vm.touched() })
                Item(Ic.PLAY, if (t.strip.solo) "Solo beenden" else "Nur diese Spur hören", onTap = done { vm.begin(); t.strip.solo = !t.strip.solo; vm.touched() })
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { Box(Modifier.weight(1f)) { Item(Ic.UP, "Nach oben") { vm.moveTrack(t.id, -1) } }; Box(Modifier.weight(1f)) { Item(Ic.DOWN, "Nach unten") { vm.moveTrack(t.id, 1) } } }
                Item(Ic.CLOSE, "Zeitachse dieser Spur leeren", "Die Bausteine bleiben erhalten", onTap = done { vm.edit(t.id) { t.places.clear() } })
                Item(Ic.TRASH, "Spur löschen", color = C.glow, onTap = done { vm.deleteTrack(t.id) })
            }
            T("Farbe", size = 14, color = C.dim); Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (i in C.tracks.indices) Box(Modifier.weight(1f).height(32.dp).clip(Corner).background(C.track(i)).tap { vm.begin(); t.color = i; vm.touched() }, contentAlignment = Alignment.Center) { if (t.color == i) Icon(Ic.CHECK, C.ink, 14.dp) } }
        }
        is Sheet.PartMenu -> { val p = song.parts.getOrNull(s.index) ?: return
            T("Art", size = 14, color = C.dim); Tiles(96.dp, Part.NAMES.indices.map { i -> { m: Modifier -> Btn(Part.NAMES[i], m, on = i == p.type) { vm.edit { p.type = i } } } })
            T("Länge in Takten", size = 14, color = C.dim); val l = listOf(4, 8, 16, 24, 32); Seg(l.map { "$it" }, l.indexOf(p.bars), Modifier.fillMaxWidth()) { vm.edit { Arranger.resizePart(song, s.index, l[it]) } }
            Items {
                Item(Ic.PLAY, "Ab hier abspielen", onTap = done { vm.cursor = p.bar; vm.playSong(p.bar) })
                Item(Ic.LOOP, "Als Loop wiederholen", onTap = done { vm.setLoop(p.bar, p.end); vm.playSong(p.bar) })
                Item(Ic.COPY, "Verdoppeln", "Alle Spuren dieses Abschnitts noch einmal dahinter", onTap = done { vm.edit { Arranger.duplicatePart(song, s.index) } })
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { Box(Modifier.weight(1f)) { Item(Ic.LEFT, "Nach vorn") { if (s.index > 0) { vm.edit { Arranger.movePart(song, s.index, -1) }; vm.sheet = Sheet.PartMenu(s.index - 1) } } }; Box(Modifier.weight(1f)) { Item(Ic.RIGHT, "Nach hinten") { if (s.index < song.parts.size - 1) { vm.edit { Arranger.movePart(song, s.index, 1) }; vm.sheet = Sheet.PartMenu(s.index + 1) } } } }
                Item(Ic.DICE, "Passend füllen", "Legt für alle Spuren typische Bausteine an diese Stelle", onTap = done { vm.edit { Arranger.fillPart(song, p, s.index, song.parts.take(s.index).count { Part.isPeak(it.type) }) } })
                Item(Ic.SHUFFLE, "Alle Übergänge glätten", "Riser, Fills, Filterfahrten und Blenden für den ganzen Song", onTap = done { vm.smoothSong() })
                Item(Ic.TRASH, "Abschnitt löschen", "Der Rest rückt auf", C.glow, done { vm.edit { Arranger.deletePart(song, s.index) } })
            }
        }
        is Sheet.PlaceMenu -> { val t = song.track(s.track) ?: return; val p = s.place
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Value("Einblenden", p.fadeIn.toFloat(), 0f, p.bars.toFloat().coerceAtLeast(1f), if (p.fadeIn == 0) "aus" else "${p.fadeIn} Takte", C.track(t.color), Modifier.weight(1f), default = 0f, onStart = { vm.begin() }) { p.fadeIn = Math.round(it).coerceAtMost(p.bars - p.fadeOut).coerceAtLeast(0); vm.changed(t.id) }
                Value("Ausblenden", p.fadeOut.toFloat(), 0f, p.bars.toFloat().coerceAtLeast(1f), if (p.fadeOut == 0) "aus" else "${p.fadeOut} Takte", C.track(t.color), Modifier.weight(1f), default = 0f, onStart = { vm.begin() }) { p.fadeOut = Math.round(it).coerceAtMost(p.bars - p.fadeIn).coerceAtLeast(0); vm.changed(t.id) }
            }
            Items {
                Item(Ic.EDIT, "Noten bearbeiten", "Gilt überall, wo dieser Baustein liegt", onTap = done { vm.open(Area.NOTES) })
                Item(Ic.SHUFFLE, "Nur hier verändern", "Macht aus dieser Stelle eine eigene Variation", onTap = done { vm.variantPlace() })
                Item(Ic.COPY, "Dahinter wiederholen", onTap = done { vm.duplicatePlace() })
                Item(Ic.SPLIT, "Teilen", "Am Marker, sonst in der Mitte", onTap = done { vm.splitPlace() })
                if (t.clips.size > 1) Item(Ic.LOOP, "Anderen Baustein einsetzen", onTap = { vm.sheet = Sheet.Pick("Baustein einsetzen", t.clips.map { it.name }, t.clips.indexOfFirst { it.id == p.clip }, 2) { i -> vm.edit(t.id) { p.clip = t.clips[i].id; p.offset = 0 }; vm.selectPlace(t.id, p) } })
                Item(Ic.TRASH, "Von der Zeitachse nehmen", color = C.glow, onTap = done { vm.deletePlace() })
            }
        }
        is Sheet.ClipMenu -> { val t = song.track(s.track) ?: return; val c = t.clip(s.clip) ?: return
            Items {
                Item(Ic.EDIT, "Umbenennen", onTap = { vm.sheet = Sheet.Name("Baustein umbenennen", c.name) { n -> vm.edit(t.id) { c.name = Store.clean(n).take(18) } } })
                Item(Ic.COPY, "Kopieren", onTap = done { vm.duplicateClip(t, c, false) })
                if (t.kind != Kind.AUDIO) {
                    Item(Ic.SHUFFLE, "Leicht verändern", onTap = done { vm.mutateClip() }); Item(Ic.DICE, "Neu würfeln", "Passend zu Stil, Tonart und Akkordfolge", onTap = done { vm.rerollClip() })
                    Item(Ic.CHECK, "Am Raster ausrichten", "Raster ${Studio.QUANT_NAMES[vm.quantize].let { if (it == "frei") "1/16" else it }}", onTap = done { vm.quantizeClip() })
                    if (t.kind == Kind.SYNTH) Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { Box(Modifier.weight(1f)) { Item(Ic.UP, "Oktave höher") { vm.shiftClip(12) } }; Box(Modifier.weight(1f)) { Item(Ic.DOWN, "Oktave tiefer") { vm.shiftClip(-12) } } }
                    Item(Ic.CLOSE, "Noten löschen", onTap = done { vm.edit(t.id) { c.notes.clear(); c.lanes.clear() } })
                }
                Item(Ic.TRASH, "Baustein löschen", "Auch alle Stellen auf der Zeitachse", C.glow, done { vm.deleteClip(t, c) })
            }
        }
        is Sheet.ExportSheet -> ExportBody(vm)
        is Sheet.Help -> for ((h, x) in HELP) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { T(h, size = 15, weight = 600); Hint(x) }
    }
}

@Composable
private fun ExportBody(vm: Studio) {
    val p = vm.progress; val song = vm.song
    if (p != null) {
        T(vm.progressText, size = 15); Box(Modifier.fillMaxWidth().height(10.dp).clip(Corner).background(C.raised)) { Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(C.text)) }
        T(pct(p), size = 20, weight = 600); Hint("In voller Qualität gerechnet. Lass die App dabei offen."); Btn("Abbrechen") { vm.cancelExport() }; return
    }
    vm.exported?.let { Panel("Fertig") { vm.result?.let { r -> T("${num(r.lufs.toFloat())} LUFS, Spitze ${num(r.truePeak.toFloat())} dBTP", size = 16, weight = 600) }; Hint("Liegt in ${vm.exportHint}."); Btn(vm.shareLabel, icon = Ic.EXPORT, on = true) { vm.share() } } }
    var bits by remember { mutableIntStateOf(1) }; var loop by remember { mutableStateOf(false) }
    val hasLoop = song.loopTo > song.loopFrom; val b = if (bits == 1) 24 else 16
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Seg(listOf("Ganzer Song", "Loop-Bereich"), if (loop && hasLoop) 1 else 0, Modifier.weight(1.6f)) { if (it == 1 && !hasLoop) vm.message = "Ziehe zuerst in der Taktleiste einen Loop auf." else loop = it == 1 }; Seg(listOf("16 Bit", "24 Bit"), bits, Modifier.weight(1f)) { bits = it } }
    Items { for (t in Export.Target.values()) Item(Ic.EXPORT, t.label, t.info) { vm.export(t, b, loop && hasLoop) }
        Item(Ic.SPLIT, "Einzelspuren", "Jede Spur als eigene WAV mit ihren Effekten") { vm.exportStems(b) } }
    val hints = Arranger.hints(song); if (hints.isNotEmpty()) Panel("Vorher ansehen") { for (h in hints.take(4)) Hint(h) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Lautstärke messen", icon = Ic.WAVE) { vm.measure() }; vm.measured?.let { Hint("Jetzt ${num(it.lufs.toFloat())} LUFS, Spitze ${num(it.truePeak.toFloat())} dBTP") } }
    Hint("Du musst nichts selbst einpegeln: Jeder Export misst den Song und bringt ihn auf das Ziel. Spotify spielt Titel mit etwa −14 LUFS ab.")
}

private val HELP = listOf(
    "Song bauen" to "„Neuer Song“ erfindet nach Stil, Stimmung und Aufbau einen kompletten Song. Alles darin sind normale Noten, die du ändern kannst.",
    "Zeitachse" to "Jede Spur hat Bausteine. Ziehe sie auf die Zeitachse, schiebe sie herum und verlängere sie am rechten Griff. Tippe in die Taktleiste, um den Marker zu setzen; ziehe dort einen Loop auf. Tippe auf einen Abschnitt wie „Drop“, um ihn zu verdoppeln, zu verschieben oder zu verlängern.",
    "Bausteine vorhören" to "Ein Tipp spielt den Baustein im Takt. „Solo“ lässt nur ihn hören, „Im Song“ spielt den Rest mit.",
    "Noten" to "Tippen setzt eine Note, nach rechts wischen macht sie länger, ziehen verschiebt sie, antippen löscht sie. Mit dem Pinsel malst du Läufe. Unter den Noten zeichnest du Anschlag oder einen Verlauf für Filter, Hall und Echo.",
    "Tasten" to "Die Tastatur spielt auf Wunsch ganze Akkorde und Arpeggios. „Einspielen“ nimmt in den gewählten Baustein auf.",
    "Klang und Effekte" to "Wische waagerecht über ein Feld, um den Wert zu ändern. Doppeltipp stellt die Vorgabe wieder her. Der Baukasten öffnet alle Einzelteile des Synthesizers.",
    "Export" to "„Streaming“ und „Laut für DJ-Sets“ messen und pegeln den Song von selbst ein."
)
