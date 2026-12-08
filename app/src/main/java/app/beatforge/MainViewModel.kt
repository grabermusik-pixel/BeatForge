package app.beatforge

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.beatforge.engine.Engine
import app.beatforge.engine.Generator
import app.beatforge.engine.Pat
import app.beatforge.engine.Patch
import app.beatforge.engine.PhraseHelper
import app.beatforge.engine.Project
import app.beatforge.engine.Scales
import app.beatforge.engine.Section
import app.beatforge.engine.Style
import app.beatforge.engine.Tracks
import app.beatforge.engine.WavExport
import java.io.BufferedOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("beatforge", Context.MODE_PRIVATE)

    /** Das eine Projekt-Objekt, das UI und Engine teilen. */
    val project: Project = Project.parse(prefs.getString(KEY_CURRENT, null))
        ?: Project().also { Generator.generate(it, Style.HOUSE, Random.Default) }
    val engine = Engine(44100).also { it.project = project }
    private val player = AudioPlayer(engine)
    private val recorder = VocalRecorder(engine.sr)

    /** Zähler: jede Änderung am Projekt erhöht ihn, damit die Oberfläche neu zeichnet. */
    var version by mutableIntStateOf(0); private set

    // Transport / Anzeige
    var playing by mutableStateOf(false); private set
    var songMode by mutableStateOf(false); private set
    var step by mutableIntStateOf(-1); private set
    var bar by mutableIntStateOf(0); private set
    var section by mutableIntStateOf(-1); private set
    var secBar by mutableIntStateOf(0); private set
    var countIn by mutableStateOf(false); private set
    var autoEvolve by mutableStateOf(false); private set

    // Keyboard
    var showKeys by mutableStateOf(false)
    /** Breites Display (aufgeklapptes Fold): Seiten werden zweispaltig aufgebaut. */
    var wide by mutableStateOf(false)
    var keyTarget by mutableIntStateOf(Tracks.LEAD); private set
    var keyStart by mutableIntStateOf(60); private set
    var keyChord by mutableStateOf(false); private set
    var keyArp by mutableStateOf(false); private set
    var keyRec by mutableStateOf(false); private set

    // Gesang
    var vocalRecording by mutableStateOf(false); private set
    var vocalSeconds by mutableFloatStateOf(0f); private set
    var micLevel by mutableFloatStateOf(0f); private set

    // Song-Editor
    var selectedSection by mutableIntStateOf(0)

    // Undo
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    // Export / Meldungen / Projekte
    var exportProgress by mutableStateOf<Float?>(null); private set
    var lastExport by mutableStateOf<Uri?>(null); private set
    var message by mutableStateOf<String?>(null)
    var slots by mutableStateOf(listOf<String>()); private set

    private var lastRev = 0

    init {
        refreshSlots()
        viewModelScope.launch {
            val clip = withContext(Dispatchers.IO) { readVocal(vocalFile(CURRENT)) }
            if (clip != null) { engine.vocal = clip; vocalSeconds = clip.len.toFloat() / engine.sr }
        }
    }

    val pat: Pat get() = project.pats[project.editPat]

    // ------------------------------------------------------------ Änderungen

    fun changed() { version++ }

    /** Zustand für "Rückgängig" merken (vor einer Änderung aufrufen). */
    fun snapshot() {
        undoStack.addLast(project.serialize())
        if (undoStack.size > 50) undoStack.removeFirst()
        redoStack.clear()
        canUndo = true; canRedo = false
    }

    fun edit(block: () -> Unit) { snapshot(); block(); changed() }

    fun undo() {
        val s = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(project.serialize())
        Project.parse(s)?.let { project.copyFrom(it) }
        instIndex = instIndex.coerceIn(0, maxOf(0, project.userInst.size - 1))
        canUndo = undoStack.isNotEmpty(); canRedo = true
        fixSelection(); changed()
    }

    fun redo() {
        val s = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(project.serialize())
        Project.parse(s)?.let { project.copyFrom(it) }
        canUndo = true; canRedo = redoStack.isNotEmpty()
        fixSelection(); changed()
    }

    private fun fixSelection() {
        selectedSection = selectedSection.coerceIn(0, maxOf(0, project.sections.size - 1))
    }

    // ------------------------------------------------------------- Transport

    fun onForeground() { player.start() }

    fun onBackground() {
        if (vocalRecording) finishVocal()
        stopPlayback()
        releaseAllKeys()
        player.stop()
        save()
    }

    fun togglePlay() {
        if (playing) {
            if (vocalRecording) finishVocal() else stopPlayback()
        } else {
            engine.songMode = songMode
            engine.startSection = 0
            engine.requestStart(0)
            playing = true
        }
    }

    /** Song ab einem Abschnitt abspielen (schaltet bei Bedarf in den Song-Modus). */
    fun playFrom(index: Int) {
        if (vocalRecording) return
        selectedSection = index
        songMode = true
        engine.songMode = true
        engine.startSection = index
        engine.requestStart(0)
        playing = true
    }

    /** Loop-Bereich auf der Song-Zeitleiste (Abschnitte von..bis), -1 = kein Loop. */
    var loopFrom by mutableIntStateOf(-1); private set
    var loopTo by mutableIntStateOf(-1); private set

    /** Tipp auf die Loop-Leiste: Bereich beginnen, erweitern oder (Tipp in den Bereich) wieder löschen. */
    fun tapLoop(i: Int) {
        when {
            loopFrom < 0 -> { loopFrom = i; loopTo = i }
            i < loopFrom -> loopFrom = i
            i > loopTo -> loopTo = i
            else -> { loopFrom = -1; loopTo = -1 }
        }
        engine.loopFrom = loopFrom; engine.loopTo = loopTo
    }

    fun clearLoop() { loopFrom = -1; loopTo = -1; engine.loopFrom = -1; engine.loopTo = -1 }

    // -------------------------------------------------------------- Bausteine vorhören

    /** Welche Spuren gerade einen Baustein vorhören (Bitmaske) und welchen. */
    var previewMask by mutableIntStateOf(0); private set
    var previewPat by mutableIntStateOf(0); private set
    /** true = nur der Baustein allein, false = zusammen mit dem laufenden Stück. */
    var previewSolo by mutableStateOf(true); private set
    private var previewStartedPlayback = false

    fun pickPreviewSolo(solo: Boolean) { previewSolo = solo; engine.audSolo = solo }

    /**
     * Baustein antippen: Er wird zum Bearbeiten ausgewählt und spielt im Takt zum laufenden
     * Arrangement dazu. Nochmal antippen beendet das Vorhören.
     */
    fun previewBlock(mask: Int, pattern: Int) {
        if (previewMask == mask && previewPat == pattern) { stopPreview(); return }
        if (previewMask == 0) engine.audBase = project.editPat     // im Loop spielen die anderen Spuren weiter wie bisher
        previewMask = mask; previewPat = pattern
        engine.audSolo = previewSolo
        engine.audPat = pattern; engine.audMask = mask
        project.editPat = pattern
        changed()
        if (!playing) { togglePlay(); previewStartedPlayback = true }
    }

    fun stopPreview() {
        val stopToo = previewStartedPlayback && previewMask != 0
        previewMask = 0
        previewStartedPlayback = false
        engine.audMask = 0; engine.audBase = -1
        // hat das Vorhören die Wiedergabe gestartet, endet sie auch wieder damit
        if (stopToo && playing && !vocalRecording) { engine.requestStop(); playing = false; step = -1; section = -1; countIn = false }
    }

    private fun stopPlayback() {
        stopPreview()
        engine.requestStop()
        playing = false
        step = -1; section = -1; countIn = false
    }

    fun setMode(song: Boolean) {
        if (songMode == song || vocalRecording) return
        songMode = song
        engine.songMode = song
        // läuft die Wiedergabe, geht sie ohne Pause im neuen Modus weiter
        if (playing) { engine.startSection = if (song) selectedSection else 0; engine.requestStart(0) }
    }

    fun toggleAutoEvolve() { autoEvolve = !autoEvolve; engine.autoEvolve = autoEvolve }

    /** Wird ca. 25-mal pro Sekunde von der Oberfläche aufgerufen. */
    fun tick() {
        val run = engine.running
        if (playing && !run && engine.finished) {
            if (vocalRecording) finishVocal() else { playing = false }
        }
        step = if (run) engine.uiStep else -1
        bar = engine.uiBar
        section = if (run) engine.uiSection else -1
        secBar = engine.uiSecBar
        countIn = run && engine.uiCountIn
        val r = engine.revision
        if (r != lastRev) { lastRev = r; version++ }
        if (vocalRecording) { micLevel = recorder.level; vocalSeconds = recorder.seconds }
    }

    // ------------------------------------------------------- Instrumenten-Werkstatt

    /** Zweite Hauptansicht: Instrumente bauen statt arrangieren. */
    var workshop by mutableStateOf(false)
    var instIndex by mutableIntStateOf(0)

    val currentInst: Patch? get() = project.userInst.getOrNull(instIndex)

    /**
     * Bibliothek: eigene Instrumente dauerhaft und unabhängig vom Projekt.
     * Jede Änderung in der Werkstatt wird beim Verlassen der App und beim Speichern automatisch übernommen.
     */
    var library by mutableStateOf(Patch.decode(prefs.getString(KEY_LIBRARY, null))); private set

    private fun storeLibrary(list: List<Patch>) {
        library = list
        prefs.edit().putString(KEY_LIBRARY, Patch.encode(list)).apply()
    }

    /** Alle Instrumente des Projekts in die Bibliothek schreiben (gleicher Name = überschreiben). */
    fun syncLibrary() {
        if (project.userInst.isEmpty()) return
        val out = library.map { it.copy() }.toMutableList()
        for (u in project.userInst) {
            val name = Patch.clean(u.name)
            val i = out.indexOfFirst { Patch.clean(it.name) == name }
            val c = u.copy().also { it.name = name }
            if (i >= 0) out[i] = c else out.add(c)
        }
        storeLibrary(out)
    }

    fun saveInstToLibrary() { syncLibrary(); message = "In der Bibliothek gespeichert." }

    /** Instrument aus der Bibliothek ins aktuelle Projekt holen. */
    fun loadFromLibrary(i: Int) {
        val u = library.getOrNull(i) ?: return
        val existing = project.userInst.indexOfFirst { Patch.clean(it.name) == Patch.clean(u.name) }
        if (existing >= 0) { instIndex = existing; changed(); return }
        addInst(u.copy(), keyTarget.coerceIn(Tracks.BASS, Tracks.PAD))
    }

    fun deleteFromLibrary(i: Int) { storeLibrary(library.filterIndexed { k, _ -> k != i }) }

    private fun addInst(patch: Patch, track: Int) {
        edit {
            project.userInst = project.userInst + patch
            instIndex = project.userInst.size - 1
            project.useInstrument(track, instIndex)
        }
        pickKeyTarget(track)
    }

    fun newInstFromTemplate(i: Int) {
        val t = Patch.TEMPLATES[i]
        addInst(Patch.fromTemplate(t), t.track)
    }

    fun newSynth(i: Int) {
        val (patch, track) = Patch.fromSynthTemplate(i)
        addInst(patch, track)
    }

    fun newInstFromBuiltin(track: Int, index: Int) = addInst(Patch.fromBuiltin(track, index), track)

    fun duplicateInst() {
        val c = currentInst ?: return
        addInst(c.copy().also { it.name = Patch.clean(it.name + " 2") }, keyTarget.coerceIn(Tracks.BASS, Tracks.PAD))
    }

    fun deleteInst() = edit {
        project.removeInstrument(instIndex)
        instIndex = instIndex.coerceIn(0, maxOf(0, project.userInst.size - 1))
    }

    fun renameInst(name: String) {
        val c = currentInst ?: return
        c.name = Patch.clean(name)
        changed()
    }

    /** Instrument auf eine Spur legen (Bass, Lead oder Pad) und das Klavier darauf richten. */
    fun assignInst(track: Int) {
        edit { project.useInstrument(track, instIndex) }
        pickKeyTarget(track)
    }

    /** Ein Regler wurde bewegt: Klang neu aufbauen und Effekte an die Spuren weitergeben, die ihn benutzen. */
    fun setInstParam(index: Int, value: Float) {
        val c = currentInst ?: return
        c.v[index] = value
        instChanged()
    }

    /** Mehrere Regler auf einmal setzen (für die einfachen Sammel-Regler der Werkstatt). */
    fun setInstParams(vararg kv: Pair<Int, Float>) {
        val c = currentInst ?: return
        for ((k, x) in kv) c.v[k] = x
        instChanged()
    }

    fun instChanged() {
        val c = currentInst ?: return
        c.rebuild()
        for (t in Tracks.BASS..Tracks.PAD) if (project.usesInstrument(t, instIndex)) project.applyInstrumentFx(t, c)
    }

    fun testTone() {
        val t = keyTarget.coerceIn(Tracks.BASS, Tracks.PAD)
        val base = when (t) { Tracks.BASS -> Scales.bassBase(project.root); Tracks.PAD -> Scales.padBase(project.root); else -> Scales.leadBase(project.root) }
        engine.audition(t, base)
        if (t != Tracks.BASS) { engine.audition(t, base + Scales.semis(project.scale, 2)); engine.audition(t, base + Scales.semis(project.scale, 4)) }
    }

    // ------------------------------------------------------------- Generator

    fun generate(style: Style) {
        edit {
            Generator.generate(project, style, Random.Default)
            selectedSection = 0
        }
        if (playing && songMode) { engine.startSection = 0; engine.requestStart(0) }
        message = "Neuer ${style.label}-Track. ↶ holt den alten zurück."
    }

    /** Von null beginnen: leere Patterns, kein Song-Aufbau. */
    fun startBlank() {
        if (playing && songMode) setMode(false)
        edit {
            Generator.blank(project)
            selectedSection = 0
        }
        message = "Leeres Projekt. ↶ holt den alten Stand zurück."
    }

    fun clearSong() = edit { project.sections = emptyList(); selectedSection = 0 }

    fun regen(track: Int) = edit { Generator.regenTrack(project, pat, track, Random.Default) }

    fun copyPatternTo(target: Int) = edit { project.pats[target].copyFrom(pat) }

    fun selectPattern(i: Int) { stopPreview(); project.editPat = i; changed() }

    // ------------------------------------------------------------------ Song

    fun applyTemplate(t: PhraseHelper.Template) = edit {
        project.sections = t.build()
        selectedSection = 0
    }

    fun addSection() = edit {
        val list = project.sections.toMutableList()
        val at = if (list.isEmpty()) 0 else (selectedSection + 1).coerceIn(0, list.size)
        list.add(at, Section(Section.DROP, 8, project.editPat, Tracks.ALL))
        project.sections = list
        selectedSection = at
    }

    fun duplicateSection() = edit {
        val list = project.sections.toMutableList()
        if (selectedSection in list.indices) {
            list.add(selectedSection + 1, list[selectedSection].copy())
            project.sections = list
            selectedSection++
        }
    }

    fun deleteSection() = edit {
        val list = project.sections.toMutableList()
        if (selectedSection in list.indices) {
            list.removeAt(selectedSection)
            project.sections = list
            fixSelection()
        }
    }

    fun moveSection(dir: Int) = edit {
        val list = project.sections.toMutableList()
        val j = selectedSection + dir
        if (selectedSection in list.indices && j in list.indices) {
            val s = list.removeAt(selectedSection)
            list.add(j, s)
            project.sections = list
            selectedSection = j
        }
    }

    // -------------------------------------------------------------- Keyboard

    fun audition(track: Int, midi: Int) = engine.audition(track, midi)
    fun fireShot(kind: Int) = engine.fireShot(kind)
    fun keyDown(midi: Int) = engine.noteOn(midi)
    fun keyUp(midi: Int) = engine.noteOff(midi)
    private fun releaseAllKeys() { for (m in 0..127) engine.noteOff(m) }

    fun pickKeyTarget(t: Int) {
        keyTarget = t; engine.keyTarget = t
        keyPreset = -1
        keyStart = when (t) { Tracks.BASS -> 36; Tracks.PAD -> 48; else -> 60 }
    }

    /** Zuletzt gewähltes Stimmungs-Preset je Spur (nur Anzeige), -1 = keins. */
    var keyPreset by mutableIntStateOf(-1); private set
    fun applyKeyPreset(i: Int) {
        edit { app.beatforge.engine.KeyPresets.apply(project, keyTarget, i) }
        keyPreset = i
    }

    fun shiftOctave(d: Int) { keyStart = (keyStart + 12 * d).coerceIn(24, 84) }
    fun toggleChord() { keyChord = !keyChord; engine.keyChord = keyChord }
    fun toggleArp() { keyArp = !keyArp; engine.keyArp = keyArp }

    var arpMode by mutableIntStateOf(0); private set
    var arpRate by mutableIntStateOf(2); private set
    var arpTwoOctaves by mutableStateOf(true); private set
    fun pickArpMode(i: Int) { arpMode = i; engine.arpMode = i }
    fun pickArpRate(i: Int) { arpRate = i; engine.arpRate = i }
    fun toggleArpOctaves() { arpTwoOctaves = !arpTwoOctaves; engine.arpOctaves = if (arpTwoOctaves) 2 else 1 }

    fun toggleKeyRec() {
        if (!keyRec) snapshot()
        keyRec = !keyRec; engine.recArmed = keyRec
        // Aufnahme scharf geschaltet: Wiedergabe gleich mitstarten
        if (keyRec && !playing) togglePlay()
    }

    // ---------------------------------------------------------------- Gesang

    /** Startet die Gesangsaufnahme mit einem Takt Einzähler. Mikrofon-Erlaubnis muss vorliegen. */
    fun startVocal() {
        if (vocalRecording) return
        if (playing) stopPlayback()
        if (!recorder.start()) { message = "Mikrofon konnte nicht geöffnet werden."; return }
        engine.vocal = null
        engine.songMode = songMode
        engine.startSection = 0
        clearLoop(); stopPreview()
        engine.requestStart(1)
        playing = true
        vocalRecording = true
    }

    fun finishVocal() {
        if (!vocalRecording) return
        vocalRecording = false
        stopPlayback()
        val countInSamples = (engine.sr * 240.0 / project.bpm).toInt()
        val data = recorder.stop(countInSamples)
        micLevel = 0f
        if (data == null) {
            vocalSeconds = 0f
            message = "Aufnahme zu kurz – nichts gespeichert."
            viewModelScope.launch(Dispatchers.IO) { vocalFile(CURRENT).delete() }
            return
        }
        val clip = Engine.VocalClip(data, data.size)
        engine.vocal = clip
        vocalSeconds = data.size.toFloat() / engine.sr
        viewModelScope.launch(Dispatchers.IO) { writeVocal(vocalFile(CURRENT), clip) }
    }

    fun deleteVocal() {
        engine.vocal = null
        vocalSeconds = 0f
        viewModelScope.launch(Dispatchers.IO) { vocalFile(CURRENT).delete() }
    }

    val hasVocal: Boolean get() = engine.vocal != null

    private fun vocalFile(name: String): File {
        val safe = name.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(getApplication<Application>().filesDir, "vocal_$safe.pcm")
    }

    private fun writeVocal(f: File, clip: Engine.VocalClip) {
        try {
            val bb = ByteBuffer.allocate(clip.len * 2).order(ByteOrder.LITTLE_ENDIAN)
            bb.asShortBuffer().put(clip.data, 0, clip.len)
            f.writeBytes(bb.array())
        } catch (e: Exception) { }
    }

    private fun readVocal(f: File): Engine.VocalClip? {
        return try {
            if (!f.exists() || f.length() < 2) return null
            val bytes = f.readBytes()
            val shorts = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            Engine.VocalClip(shorts, shorts.size)
        } catch (e: Exception) {
            null
        }
    }

    // -------------------------------------------------------------- Projekte

    fun save() {
        prefs.edit().putString(KEY_CURRENT, project.serialize()).apply()
        syncLibrary()
    }

    private fun refreshSlots() {
        slots = prefs.all.keys.filter { it.startsWith(SLOT) }.map { it.substring(SLOT.length) }.sorted()
    }

    fun saveAs(nameRaw: String) {
        val name = nameRaw.trim()
        if (name.isEmpty()) { message = "Bitte einen Namen eingeben."; return }
        prefs.edit().putString(SLOT + name, project.serialize()).apply()
        save()
        refreshSlots()
        val clip = engine.vocal
        viewModelScope.launch(Dispatchers.IO) {
            val f = vocalFile("slot_$name")
            if (clip != null) writeVocal(f, clip) else f.delete()
        }
        message = "Projekt „$name“ gespeichert."
    }

    fun load(name: String) {
        val p = Project.parse(prefs.getString(SLOT + name, null))
        if (p == null) { message = "Projekt konnte nicht geladen werden."; return }
        if (playing) stopPlayback()
        snapshot()
        project.copyFrom(p)
        selectedSection = 0
        changed()
        viewModelScope.launch {
            val clip = withContext(Dispatchers.IO) {
                val c = readVocal(vocalFile("slot_$name"))
                if (c != null) writeVocal(vocalFile(CURRENT), c) else vocalFile(CURRENT).delete()
                c
            }
            engine.vocal = clip
            vocalSeconds = if (clip != null) clip.len.toFloat() / engine.sr else 0f
        }
        message = "Projekt „$name“ geladen."
    }

    fun deleteSlot(name: String) {
        prefs.edit().remove(SLOT + name).apply()
        refreshSlots()
        viewModelScope.launch(Dispatchers.IO) { vocalFile("slot_$name").delete() }
    }

    // ---------------------------------------------------------------- Export

    /** Letzte Messung (vor dem Export) und Werte der zuletzt exportierten Datei. */
    var measured by mutableStateOf<WavExport.Loudness?>(null); private set
    var exported by mutableStateOf<WavExport.Loudness?>(null); private set
    var measuring by mutableStateOf(false); private set

    /** Lautheit und Spitze des Songs oder Loops messen, ohne zu exportieren. */
    fun checkLoudness(mode: Int, loops: Int, hq: Boolean, limiter: Boolean) {
        if (exportProgress != null) return
        if (mode == WavExport.SONG && project.sections.isEmpty()) { message = "Der Song hat noch keine Abschnitte."; return }
        val snap = Project.parse(project.serialize()) ?: return
        val clip = engine.vocal
        exportProgress = 0f; measuring = true
        viewModelScope.launch {
            val m = withContext(Dispatchers.Default) {
                try { WavExport.analyze(snap, clip, mode, loops, hq, limiter) { exportProgress = it } } catch (e: Exception) { null }
            }
            exportProgress = null; measuring = false
            measured = m
            if (m == null) message = "Messung fehlgeschlagen."
        }
    }

    fun export(mode: Int, loops: Int, bits: Int, norm: Int, hq: Boolean = true, limiter: Boolean = false) {
        if (exportProgress != null) return
        if (mode == WavExport.SONG && project.sections.isEmpty()) { message = "Der Song hat noch keine Abschnitte."; return }
        save()
        val snap = Project.parse(project.serialize()) ?: return
        val clip = engine.vocal
        exportProgress = 0f
        lastExport = null
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                try { writeWav(snap, clip, mode, loops, bits, norm, hq, limiter) } catch (e: Exception) { null }
            }
            exportProgress = null
            if (uri != null) { lastExport = uri; message = "Gespeichert in Musik/BeatForge." }
            else message = "Export fehlgeschlagen."
        }
    }

    fun clearExport() { lastExport = null }

    private fun writeWav(p: Project, clip: Engine.VocalClip?, mode: Int, loops: Int, bits: Int, norm: Int, hq: Boolean, limiter: Boolean): Uri? {
        val resolver = getApplication<Application>().contentResolver
        val key = Scales.NOTE_NAMES[p.root].replace("#", "is") + (if (p.scale == Scales.MAJOR) "" else "m")
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val kind = if (mode == WavExport.SONG) "Song" else "Loop"
        val name = "BeatForge_${p.style.label.replace(" ", "")}_${kind}_${p.bpm}bpm_${key}_$stamp.wav"
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/BeatForge")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: return null
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IllegalStateException("kein Stream")
            stream.use { os ->
                val out = BufferedOutputStream(os, 1 shl 16)
                exported = WavExport.export(p, clip, mode, loops, bits, norm, out, hq, limiter) { exportProgress = it }
                out.flush()
            }
            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (e: Exception) {
            try { resolver.delete(uri, null, null) } catch (e2: Exception) { }
            return null
        }
    }

    override fun onCleared() {
        player.stop()
        super.onCleared()
    }

    companion object {
        private const val KEY_CURRENT = "current_v2"
        private const val KEY_LIBRARY = "instrument_library"
        private const val SLOT = "slot:"
        private const val CURRENT = "current"
    }
}
