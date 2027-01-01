package app.beatforge.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.beatforge.engine.*
import app.beatforge.song.*
import app.beatforge.sound.*
import kotlinx.coroutines.*
import java.io.BufferedOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** Die Arbeitsbereiche. Alle zeigen dieselbe ausgewählte Spur und denselben ausgewählten Baustein. */
enum class Area(val label: String) { SONG("Song"), CLIPS("Bausteine"), NOTES("Noten"), SOUND("Klang"), FX("Effekte"), MIX("Mischpult") }

/** Was gerade über der Oberfläche liegt. */
sealed class Sheet {
    object Songs : Sheet()
    object NewSong : Sheet()
    object Settings : Sheet()
    object ExportSheet : Sheet()
    object AddTrack : Sheet()
    class TrackMenu(val track: Int) : Sheet()
    class PartMenu(val index: Int) : Sheet()
    class PlaceMenu(val track: Int, val place: Place) : Sheet()
    class ClipMenu(val track: Int, val clip: Int) : Sheet()
    class Pick(val title: String, val options: List<String>, val selected: Int, val columns: Int = 1, val onPick: (Int) -> Unit) : Sheet()
    class Name(val title: String, val value: String, val onDone: (String) -> Unit) : Sheet()
    class Confirm(val title: String, val text: String, val action: String, val onYes: () -> Unit) : Sheet()
    object Help : Sheet()
}

/** Selbst gespeicherter Klang: Instrument plus Effekte. */
class OwnSound(val name: String, val role: Role, val patch: Patch, val strip: Strip)

class SongInfo(val id: String, val name: String, val detail: String, val time: Long)

/** Zustand und Logik der App – gemeinsam für Android und Mac. */
class Studio(private val platform: Platform) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val dir = File(platform.filesDir, "songs").also { it.mkdirs() }
    val desktop get() = platform.desktop

    var song: Song by mutableStateOf(Song()); private set
    private var songId = ""
    /** Zähler: jede Änderung erhöht ihn, damit die Oberfläche neu zeichnet. */
    var rev by mutableIntStateOf(0); private set

    val engine = Engine(44100)
    private val player = platform.createPlayer(engine)
    private val recorder = platform.createRecorder(engine.sr)
    private val audioCache = java.util.concurrent.ConcurrentHashMap<String, Audio>()
    private val audio: (String) -> Audio? = { audioCache[it] }

    // ------------------------------------------------------------ Auswahl

    var trackId by mutableIntStateOf(-1); private set
    var clipId by mutableIntStateOf(-1); private set
    var padIndex by mutableIntStateOf(0)
    /** Effekte und Klang gelten für die ganze Drum-Spur statt für ein Pad. */
    var wholeKit by mutableStateOf(false)
    var place by mutableStateOf<Place?>(null); private set
    var area by mutableStateOf(Area.SONG)
    var dock by mutableStateOf(Area.CLIPS)
    var dockBig by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    var message by mutableStateOf<String?>(null)
    /** Breite Darstellung (aufgeklapptes Fold, Mac). */
    var wide by mutableStateOf(false)

    val track: Track? get() { rev; return song.track(trackId) }
    val clip: Clip? get() { rev; return track?.clip(clipId) }

    fun selectTrack(id: Int) {
        if (id != trackId) { trackId = id; place = null; val t = song.track(id); clipId = t?.clips?.firstOrNull()?.id ?: -1; padIndex = 0; syncKeys() }
    }
    fun selectClip(t: Int, c: Int) { selectTrack(t); clipId = c }
    fun selectPlace(t: Int, p: Place?) { selectTrack(t); place = p; if (p != null) clipId = p.clip }
    /** Arbeitsbereich öffnen – breit unten im Dock, schmal als ganze Seite. */
    fun open(a: Area) { if (a == Area.SONG) area = a else { dock = a; area = a } }

    // ------------------------------------------------------------ Ändern, Rückgängig

    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    /** Vor einer Änderung den Stand merken. */
    fun begin() {
        val s = Store.encode(song)
        if (undoStack.lastOrNull() != s) undoStack.addLast(s)
        while (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear(); canUndo = undoStack.isNotEmpty(); canRedo = false
    }

    /** Noten oder Aufbau haben sich geändert: neu berechnen. track = nur diese Spur. */
    fun changed(track: Int = -1) {
        engine.publish(song, track, audio)
        refreshSolo()
        rev++; dirty()
    }

    /** Nur Regler haben sich geändert: die Engine liest sie direkt. */
    fun touched() { rev++; dirty() }

    fun edit(track: Int = -1, block: () -> Unit) { begin(); block(); changed(track) }

    fun undo() = swap(undoStack, redoStack)
    fun redo() = swap(redoStack, undoStack)
    private fun swap(from: ArrayDeque<String>, to: ArrayDeque<String>) {
        val t = from.removeLastOrNull() ?: return
        to.addLast(Store.encode(song))
        Store.decode(t)?.let { adopt(it, keep = true) }
        canUndo = undoStack.isNotEmpty(); canRedo = redoStack.isNotEmpty()
    }

    private fun adopt(s: Song, keep: Boolean) {
        song = s; place = null
        if (!keep || s.track(trackId) == null) { trackId = s.tracks.firstOrNull()?.id ?: -1; clipId = -1 }
        if (s.track(trackId)?.clip(clipId) == null) clipId = s.track(trackId)?.clips?.firstOrNull()?.id ?: -1
        padIndex = padIndex.coerceIn(0, Track.PADS - 1)
        Theory.spell(s.root, s.scale); syncKeys(); loadAudio(); changed()
    }

    // ------------------------------------------------------------ Songs speichern (immer automatisch)

    private var saveJob: Job? = null
    private fun dirty() { saveJob?.cancel(); saveJob = scope.launch { delay(900); save() } }

    fun save() {
        if (songId.isEmpty()) return
        try {
            val f = File(dir, "$songId.bf3"); val tmp = File(dir, "$songId.tmp")
            tmp.writeText(Store.encode(song)); if (!tmp.renameTo(f)) { f.writeText(tmp.readText()); tmp.delete() }
            platform.putString(KEY_LAST, songId)
        } catch (e: Exception) { message = "Speichern fehlgeschlagen: ${e.message}" }
    }

    fun songs(): List<SongInfo> = (dir.listFiles { f -> f.name.endsWith(".bf3") } ?: emptyArray()).sortedByDescending { it.lastModified() }.mapNotNull { f ->
        val head = try { f.useLines { l -> l.take(2).toList() } } catch (e: Exception) { return@mapNotNull null }
        val p = head.getOrNull(1)?.split('|') ?: return@mapNotNull null
        val st = Style.values().firstOrNull { it.name == p.getOrNull(2) }?.label ?: ""
        SongInfo(f.name.removeSuffix(".bf3"), p.getOrElse(1) { "Song" }, "$st · ${p.getOrElse(3) { "" }} BPM · ${Theory.NOTES.getOrElse(p.getOrNull(5)?.toIntOrNull() ?: 0) { "" }} ${Theory.SCALES.getOrElse(p.getOrNull(6)?.toIntOrNull() ?: 0) { "" }}", f.lastModified())
    }
    val currentSong: String get() = songId

    private fun fresh(s: Song, id: String = java.lang.Long.toString(System.currentTimeMillis(), 36)) {
        stop(); undoStack.clear(); redoStack.clear(); canUndo = false; canRedo = false
        songId = id; cursor = 0; adopt(s, keep = false); save()
    }

    fun openSong(id: String) {
        save()
        val s = try { Store.decode(File(dir, "$id.bf3").readText()) } catch (e: Exception) { null }
        if (s == null) { message = "Der Song lässt sich nicht öffnen."; return }
        fresh(s, id); sheet = null
    }

    fun copySong() { save(); val s = song.copy(); s.name = Store.clean(song.name + " Kopie"); fresh(s); sheet = null; message = "Kopie angelegt." }
    fun deleteSong(id: String) {
        File(dir, "$id.bf3").delete()
        if (id == songId) { songId = ""; val n = songs().firstOrNull(); if (n != null) openSong(n.id) else createSong(Style.HOUSE, Muse.AUTO, 0, false) }
        rev++
    }

    fun createSong(style: Style, mood: Int, template: Int, play: Boolean = true) {
        save(); fresh(Muse.create(style, mood, template, Random.Default)); sheet = null; area = Area.SONG; dock = Area.CLIPS
        if (play) playSong(0)
    }
    fun blankSong(style: Style) { save(); fresh(Muse.blank(style)); sheet = null; open(Area.NOTES); message = "Leerer Song: Setze Noten in Baustein A und ziehe ihn auf die Zeitachse." }

    // ------------------------------------------------------------ Transport

    var playing by mutableStateOf(false); private set
    /** Abspielposition in Ticks, wird bei jedem Bild aktualisiert. */
    var tick by mutableDoubleStateOf(0.0); private set
    var countIn by mutableIntStateOf(0); private set
    /** Startpunkt in Takten (Marker auf der Zeitachse). */
    var cursor by mutableIntStateOf(0)
    /** Baustein, der gerade allein oder im Song vorgehört wird. */
    var previewTrack by mutableIntStateOf(-1); private set
    var previewClip by mutableIntStateOf(-1); private set
    /** Beim Vorhören den restlichen Song mitspielen. */
    var withSong by mutableStateOf(false); private set
    private var ownClock = false
    /** Spielt der Song (nicht nur ein Baustein)? */
    val songRunning: Boolean get() = playing && !ownClock

    fun playSong(bar: Int = cursor) {
        player.start(); clearPreview()
        val from = if (song.loopOn && song.loopTo > song.loopFrom && (bar < song.loopFrom || bar >= song.loopTo)) song.loopFrom else if (bar >= song.bars) 0 else bar
        if (song.bars == 0) { message = "Die Zeitachse ist noch leer."; return }
        engine.play(from * BAR.toDouble()); playing = true
    }
    fun stop() { if (recordingVoice) { finishVoice(); return }; engine.stop(); playing = false; clearPreview(); if (keyRecord) { keyRecord = false; engine.keys.record = false } }
    fun togglePlay() { if (playing) stop() else playSong() }

    private fun clearPreview() { previewTrack = -1; previewClip = -1; ownClock = false; engine.solo = null }

    /** Baustein antippen: im Takt vorhören; nochmal antippen beendet. */
    fun preview(t: Int, c: Int) {
        if (previewTrack == t && previewClip == c) { stopPreview(); return }
        selectClip(t, c)
        startPreview(t, c)
    }

    fun startPreview(t: Int, c: Int) {
        if (song.track(t)?.clip(c) == null) return
        player.start()
        val run = songRunning
        previewTrack = t; previewClip = c
        ownClock = !run && !withSong
        refreshSolo()
        if (!run) { engine.play(if (ownClock) 0.0 else (if (song.loopOn) song.loopFrom else song.track(t)!!.places.firstOrNull { it.clip == c }?.bar ?: cursor) * BAR.toDouble()); playing = true }
    }
    fun stopPreview() { if (previewTrack < 0) return; if (ownClock) stop() else clearPreview() }
    fun changeWithSong(on: Boolean) { withSong = on; if (previewTrack >= 0) { val t = previewTrack; val c = previewClip; if (ownClock) { engine.stop(); playing = false }; clearPreview(); startPreview(t, c) } }
    private fun refreshSolo() {
        if (previewTrack < 0) return
        val t = song.track(previewTrack); val c = t?.clip(previewClip)
        if (c == null) { if (ownClock) stop() else clearPreview(); return }
        engine.setSolo(song, t, c, !withSong, ownClock, audio)
    }

    /** Position innerhalb des bearbeiteten Bausteins in Ticks, oder -1. */
    fun clipTick(): Double {
        if (!playing) return -1.0
        val c = clip ?: return -1.0
        if (previewTrack == trackId && previewClip == clipId) return tick - Math.floor(tick / c.ticks) * c.ticks
        if (ownClock) return -1.0
        val p = track?.placeAt((tick / BAR).toInt()) ?: return -1.0
        if (p.clip != clipId) return -1.0
        val x = tick - p.bar * BAR + p.offset * BAR
        return x - Math.floor(x / c.ticks) * c.ticks
    }

    fun setLoop(from: Int, to: Int) { val a = minOf(from, to).coerceAtLeast(0); val b = maxOf(from, to); song.loopFrom = a; song.loopTo = b; song.loopOn = b > a; touched() }
    fun toggleLoop() { if (!song.loopOn && song.loopTo <= song.loopFrom) { val p = song.partAt(cursor); setLoop(p?.bar ?: cursor, p?.end ?: cursor + 4) } else { song.loopOn = !song.loopOn; touched() } }

    /** Pegel für die Anzeige (sanft fallend). */
    val meters = HashMap<Int, Float>()
    var meterL by mutableFloatStateOf(0f); private set
    var meterR by mutableFloatStateOf(0f); private set
    var limit by mutableFloatStateOf(1f); private set
    /** Zählt Bilder, damit Pegel neu gezeichnet werden. */
    var frame by mutableIntStateOf(0); private set

    /** Wird bei jedem Bild aufgerufen. */
    fun onFrame() {
        if (engine.finished) { engine.finished = false; if (recordingVoice) finishVoice() else { playing = false; clearPreview() } }
        val t = engine.tick; if (t != tick) tick = t
        if (engine.countIn != countIn) countIn = engine.countIn
        var got = false
        while (true) { val p = engine.played.poll() ?: break; addPlayed(p); got = true }
        if (got) changed(trackId)
        val l = engine.peakL; val r = engine.peakR; engine.peakL = 0f; engine.peakR = 0f
        val nl = maxOf(l, meterL * 0.88f); val nr = maxOf(r, meterR * 0.88f)
        if (playing || nl > 0.001f || nr > 0.001f || meterL > 0f) {
            meterL = if (nl < 0.001f) 0f else nl; meterR = if (nr < 0.001f) 0f else nr
            limit = minOf(engine.limiting, limit + (1f - limit) * 0.1f); engine.limiting = 1f
            for (tr in song.tracks) meters[tr.id] = maxOf(engine.level(tr.id), (meters[tr.id] ?: 0f) * 0.86f)
            frame++
        }
        if (recordingVoice) { micLevel = recorder.level; if (frame % 10 == 0) voiceSeconds = recorder.seconds }
    }

    // ------------------------------------------------------------ Tastatur

    var keyboard by mutableStateOf(false)
    var keyChord by mutableIntStateOf(0); private set
    var keyArp by mutableIntStateOf(0); private set
    var keyRate by mutableIntStateOf(3); private set
    var keyOct by mutableIntStateOf(1); private set
    /** Nur Töne der Tonart auf der Tastatur. */
    var keyScale by mutableStateOf(true)
    var keyBase by mutableIntStateOf(4)
    var keyRecord by mutableStateOf(false); private set
    var quantize by mutableIntStateOf(1)
    /** Gerade gedrückte Tasten (für die Anzeige). */
    val pressed = androidx.compose.runtime.mutableStateListOf<Int>()

    private fun syncKeys() { engine.keysOff(); pressed.clear(); engine.keys.track = trackId; engine.keys.chord = keyChord; engine.keys.arp = keyArp; engine.keys.rate = keyRate; engine.keys.octaves = keyOct; engine.keys.record = keyRecord }
    fun chooseChord(i: Int) { keyChord = i; syncKeys() }
    fun chooseArp(i: Int) { keyArp = i; syncKeys() }
    fun chooseRate(i: Int) { keyRate = i; syncKeys() }
    fun chooseOct(i: Int) { keyOct = i; syncKeys() }
    fun keyDown(k: Int, vel: Float = 0.85f) { player.start(); if (k !in pressed) pressed.add(k); engine.keyDown(k, vel) }
    fun keyUp(k: Int) { pressed.remove(k); engine.keyUp(k) }

    fun toggleKeyRecord() {
        if (keyRecord) { keyRecord = false; syncKeys(); return }
        val t = track ?: return; val c = clip ?: return
        if (t.kind == Kind.AUDIO) return
        begin(); keyRecord = true; syncKeys()
        if (previewTrack != t.id || previewClip != c.id) { if (songRunning) stop(); startPreview(t.id, c.id) }
        keyRecord = true; syncKeys()
    }

    private fun addPlayed(p: Played) {
        val c = song.track(p.track)?.clip(p.clip) ?: return
        val q = QUANT[quantize]
        var st = if (q > 0) Math.round(p.tick.toFloat() / q) * q else p.tick
        if (st >= c.ticks) st = 0
        val len = (if (q > 0) Math.max(q, Math.round(p.len.toFloat() / q) * q) - 4 else p.len).coerceAtMost(c.ticks - st).coerceAtLeast(6)
        c.notes.removeAll { it.pitch == p.pitch && Math.abs(it.start - st) < 6 }
        c.notes.add(Note(st, len, p.pitch, p.vel))
    }

    /** Ton für die Computertastatur (Reihe A S D F …): Töne der Tonart, bei Drums die Pads. */
    fun rowKey(i: Int): Int { val t = track ?: return -1; if (t.kind == Kind.DRUMS) return if (i < Track.PADS) i else -1; if (t.kind == Kind.AUDIO) return -1; return Theory.midi(keyBase * 12 + 12 + song.root - (if (song.root > 6) 12 else 0), song.scale, i) }

    /** Ton oder Pad kurz anspielen. */
    fun hear(pitch: Int, vel: Float = 0.85f) { player.start(); engine.audition(trackId, pitch, vel) }

    // ------------------------------------------------------------ Bausteine

    fun nextName(t: Track): String { for (c in 'A'..'Z') if (t.clips.none { it.name == c.toString() }) return c.toString(); return "Neu ${t.clips.size + 1}" }

    fun newClip(t: Track, roll: Boolean) {
        val c = Clip(t.nextClipId(), nextName(t), if (t.role == Role.DRUMS) 2 else if (t.role == Role.FX) 1 else 4)
        edit(t.id) { if (roll) Muse.reroll(song, t, c, Random.Default); t.clips.add(c) }
        selectClip(t.id, c.id)
        if (roll) startPreview(t.id, c.id) else open(Area.NOTES)
    }
    fun duplicateClip(t: Track, c: Clip, mutate: Boolean) {
        val n = c.copy(t.nextClipId(), nextName(t))
        edit(t.id) { if (mutate) Muse.mutate(song, t, n, Random.Default); t.clips.add(t.clips.indexOf(c) + 1, n) }
        selectClip(t.id, n.id); message = if (mutate) "Variation ${n.name} angelegt." else "Kopie ${n.name} angelegt."
    }
    fun deleteClip(t: Track, c: Clip) { edit(t.id) { t.clips.remove(c); t.places.removeAll { it.clip == c.id } }; place = null; if (clipId == c.id) clipId = t.clips.firstOrNull()?.id ?: -1 }
    fun rerollClip() { val t = track ?: return; val c = clip ?: return; edit(t.id) { Muse.reroll(song, t, c, Random.Default) }; if (!playing) startPreview(t.id, c.id) }
    fun mutateClip() { val t = track ?: return; val c = clip ?: return; edit(t.id) { Muse.mutate(song, t, c, Random.Default) }; if (!playing) startPreview(t.id, c.id) }
    fun resizeClip(bars: Int) { val c = clip ?: return; edit(trackId) { c.resize(bars) } }
    fun quantizeClip() { val c = clip ?: return; val q = QUANT[quantize].let { if (it == 0) STEP else it }; edit(trackId) { for (n in c.notes) n.start = (Math.round(n.start.toFloat() / q) * q).coerceAtMost(c.ticks - 6) } }
    fun shiftClip(semis: Int) { val c = clip ?: return; edit(trackId) { for (n in c.notes) n.pitch = (n.pitch + semis).coerceIn(12, 115) } }

    // ------------------------------------------------------------ Zeitachse

    /** Baustein ablegen; ersetzt, was dort liegt. */
    fun drop(t: Track, c: Clip, bar: Int) {
        if (bar + c.bars > Song.MAX_BARS) return
        var p: Place? = null
        edit(t.id) { p = t.put(c.id, bar.coerceAtLeast(0), c.bars) }
        selectPlace(t.id, p)
    }
    fun movePlace(t: Track, p: Place, bar: Int) { val b = bar.coerceIn(0, Song.MAX_BARS - p.bars); if (b == p.bar) return; t.places.remove(p); t.clearRange(b, b + p.bars); p.bar = b; t.places.add(p); t.places.sortBy { it.bar } }
    fun resizePlace(t: Track, p: Place, bars: Int) { val n = bars.coerceIn(1, Song.MAX_BARS - p.bar); if (n > p.bars) t.clearRange(p.end, p.bar + n, p); p.bars = n }
    fun duplicatePlace() { val t = track ?: return; val p = place ?: return; var n: Place? = null; edit(t.id) { t.clearRange(p.end, p.end + p.bars, p); n = p.copy().also { it.bar = p.end; t.places.add(it); t.places.sortBy { x -> x.bar } } }; place = n }
    fun splitPlace() {
        val t = track ?: return; val p = place ?: return
        val at = if (cursor > p.bar && cursor < p.end) cursor else p.bar + p.bars / 2
        if (at <= p.bar || at >= p.end) { message = "Zum Teilen ist der Baustein zu kurz."; return }
        edit(t.id) { val len = t.clip(p.clip)?.bars ?: 1; val b = Place(p.clip, at, p.end - at, 0, p.fadeOut, (p.offset + at - p.bar) % len); p.bars = at - p.bar; p.fadeOut = 0; t.places.add(b); t.places.sortBy { it.bar } }
    }
    fun deletePlace() { val t = track ?: return; val p = place ?: return; edit(t.id) { t.places.remove(p) }; place = null }
    /** Platzierung vom Original lösen: eigener Baustein nur für diese Stelle, leicht verändert. */
    fun variantPlace() {
        val t = track ?: return; val p = place ?: return; val c = t.clip(p.clip) ?: return
        val n = c.copy(t.nextClipId(), nextName(t))
        edit(t.id) { Muse.mutate(song, t, n, Random.Default); t.clips.add(n); p.clip = n.id }
        clipId = n.id; message = "Hier spielt jetzt die Variation ${n.name}."
    }

    fun smoothSong() { if (song.parts.isEmpty()) { message = "Lege zuerst Abschnitte an."; return }; edit { Arranger.smooth(song) }; message = "Übergänge, Fills und Blenden gesetzt." }
    fun setMarker(bar: Int) { cursor = bar.coerceIn(0, Song.MAX_BARS); if (songRunning) engine.seek(cursor * BAR.toDouble()) else tick = cursor * BAR.toDouble() }

    fun addPart(type: Int) {
        val at = song.parts.maxOfOrNull { it.end } ?: 0; val n = 8
        edit { val p = Part(type, at, n); song.parts = song.parts + p; if (song.tracks.all { t -> t.places.none { it.end > at } }) Arranger.fillPart(song, p, song.parts.size - 1, song.parts.count { Part.isPeak(it.type) && it !== p }) }
    }

    // ------------------------------------------------------------ Spuren

    fun addTrack(role: Role) {
        if (song.tracks.size >= Song.MAX_TRACKS) { message = "Mehr als ${Song.MAX_TRACKS} Spuren sind nicht möglich."; return }
        val t = Muse.newTrack(song, role, Random.Default); val n = song.tracks.count { it.role == role }
        if (n > 0) { t.name = "${role.label} ${n + 1}"; t.color = (t.color + n * 3) % 10 }
        Muse.seed(song, t, Random.Default)
        edit { song.tracks = song.tracks + t }
        selectTrack(t.id); sheet = null
    }
    fun deleteTrack(id: Int) { edit { song.tracks = song.tracks.filter { it.id != id } }; if (trackId == id) { trackId = -1; selectTrack(song.tracks.firstOrNull()?.id ?: -1) } }
    fun moveTrack(id: Int, dir: Int) { val i = song.tracks.indexOfFirst { it.id == id }; val j = i + dir; if (i < 0 || j !in song.tracks.indices) return; edit { val l = song.tracks.toMutableList(); val t = l.removeAt(i); l.add(j, t); song.tracks = l } }

    // ------------------------------------------------------------ Tonart und Akkordfolge

    fun setKey(root: Int, scale: Int) {
        if (root == song.root && scale == song.scale) return
        edit {
            val r0 = song.root; val s0 = song.scale
            for (t in song.tracks) if (t.kind == Kind.SYNTH) for (c in t.clips) for (n in c.notes) n.pitch = Theory.transpose(n.pitch, r0, s0, root, scale)
            song.root = root; song.scale = scale; Theory.spell(root, scale)
        }
    }
    /** Neue Akkordfolge: Bass, Akkorde, Melodie und Arpeggio rücken Takt für Takt mit. */
    fun setProg(p: IntArray) {
        val old = song.prog
        edit {
            for (t in song.tracks) if (t.kind == Kind.SYNTH) for (c in t.clips) {
                if (t.role == Role.CHORDS) { revoice(c, old, p); continue }
                for (n in c.notes) { val b = n.start / BAR; val d = p[b % p.size] - old[b % old.size]; if (d == 0) continue
                    val base = song.root; val deg = Theory.degree(base, song.scale, n.pitch); val off = n.pitch - Theory.midi(base, song.scale, deg)
                    val mv = if (d > 3) d - 7 else if (d < -3) d + 7 else d
                    n.pitch = (Theory.midi(base, song.scale, deg + mv) + off).coerceIn(12, 115) }
            }
            song.prog = p
        }
    }
    private fun revoice(c: Clip, old: IntArray, p: IntArray) {
        // Rhythmus behalten, Töne je Takt durch den neuen Akkord ersetzen
        val out = ArrayList<Note>(); var prev: List<Int>? = null
        for (b in 0 until c.bars) {
            val v = Muse.voicing(song, p[b % p.size], prev); prev = v
            val hits = c.notes.filter { it.start / BAR == b }.groupBy { it.start }
            if (hits.isEmpty() && c.notes.any { it.start < b * BAR && it.start + it.len > b * BAR }) for (x in v) out.add(Note(b * BAR, BAR - 6, x, 0.8f))
            for ((st, l) in hits) for (x in v) out.add(Note(st, Math.min(l.maxOf { it.len }, (b + 1) * BAR - st - 2), x, l[0].vel))
        }
        c.notes = out
    }

    // ------------------------------------------------------------ Klänge

    var ownSounds by mutableStateOf<List<OwnSound>>(emptyList()); private set
    private fun saveSounds() = platform.putString(KEY_SOUNDS, ownSounds.joinToString("\n") { Store.clean(it.name) + "#" + it.role.name + "#" + it.patch.v.joinToString(",") + "#" + Store.encodeStrip(it.strip) })
    private fun loadSounds() {
        ownSounds = (platform.getString(KEY_SOUNDS) ?: "").split('\n').mapNotNull { l ->
            val f = l.split('#'); if (f.size < 4) return@mapNotNull null
            val v = Patch.defaults(); f[2].split(',').forEachIndexed { i, x -> if (i < v.size) v[i] = x.toFloatOrNull() ?: v[i] }
            OwnSound(f[0], Role.values().firstOrNull { it.name == f[1] } ?: Role.LEAD, Patch(f[0], v), Strip().also { Store.decodeStrip(f[3], it) })
        }
    }
    fun chooseSound(s: Library.Sound) { val t = track ?: return; edit(t.id) { t.patch = s.patch() }; demo() }
    fun chooseOwn(s: OwnSound) { val t = track ?: return; edit(t.id) { t.patch = s.patch.copy(); t.strip.copySound(s.strip) }; demo() }
    fun storeSound(name: String) { val t = track ?: return; val n = Store.clean(name).replace('#', ' ').ifEmpty { "Mein Klang" }; t.patch.name = n; ownSounds = ownSounds.filter { it.name != n } + OwnSound(n, t.role, t.patch.copy(), t.strip.copy()); saveSounds(); touched(); message = "„$n“ gespeichert – in jedem Song unter „Eigene“." }
    fun removeOwn(s: OwnSound) { ownSounds = ownSounds - s; saveSounds() }
    /** Kurzes Beispiel des Klangs, wenn nichts läuft. */
    fun demo() {
        if (playing) return
        val t = track ?: return; player.start()
        scope.launch {
            val r = if (t.role == Role.BASS) 36 + song.root % 12 else 57 + (song.root + 3) % 12
            for (d in if (t.role == Role.BASS) intArrayOf(0, 0, 4) else intArrayOf(0, 2, 4, 7)) { engine.audition(t.id, Theory.midi(r, song.scale, d)); delay(if (t.role == Role.CHORDS) 20 else 150) }
        }
    }
    fun setParam(i: Int, v: Float) { val t = track ?: return; t.patch.v[i] = v; t.patch.rebuild(); touched() }

    // ------------------------------------------------------------ Gesang

    var recordingVoice by mutableStateOf(false); private set
    var micLevel by mutableFloatStateOf(0f); private set
    var voiceSeconds by mutableFloatStateOf(0f); private set
    private var voiceBar = 0; private var voiceTrack = -1

    fun toggleVoice() { if (recordingVoice) finishVoice() else startVoice() }
    private fun startVoice() {
        val t = track ?: return
        platform.withMicPermission { ok ->
            if (!ok) { message = "Ohne Mikrofon-Erlaubnis geht keine Aufnahme."; return@withMicPermission }
            stop(); if (!recorder.start()) { message = "Das Mikrofon ist gerade nicht verfügbar."; return@withMicPermission }
            voiceBar = cursor; voiceTrack = t.id; recordingVoice = true; voiceSeconds = 0f
            player.start(); engine.play(voiceBar * BAR.toDouble(), 1); playing = true
        }
    }
    private fun finishVoice() {
        recordingVoice = false; engine.stop(); playing = false; micLevel = 0f
        val skip = (engine.sr * 240.0 / song.bpm).toInt() + song.latencyMs * engine.sr / 1000
        val data = recorder.stop(skip)
        if (data == null) { message = "Die Aufnahme war zu kurz."; return }
        val t = song.track(voiceTrack) ?: return
        val file = "take_" + java.lang.Long.toString(System.currentTimeMillis(), 36) + ".pcm"
        audioCache[file] = Audio(data)
        scope.launch(Dispatchers.IO) { try { val bb = ByteBuffer.allocate(data.size * 2).order(ByteOrder.LITTLE_ENDIAN); bb.asShortBuffer().put(data); File(platform.filesDir, file).writeBytes(bb.array()) } catch (e: Exception) { withContext(Dispatchers.Main) { message = "Aufnahme konnte nicht gespeichert werden." } } }
        val bars = Math.ceil(data.size / (engine.sr * 240.0 / song.bpm)).toInt().coerceIn(1, 64)
        val c = Clip(t.nextClipId(), "Take ${t.clips.size + 1}", bars).also { it.audio = file }
        edit(t.id) { t.clips.add(c); t.put(c.id, voiceBar, bars) }
        selectClip(t.id, c.id); message = "Aufnahme liegt ab Takt ${voiceBar + 1} auf der Spur."
    }
    private fun readAudio(name: String): Audio? = try { val b = File(platform.filesDir, name).readBytes(); val s = ShortArray(b.size / 2); ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s); Audio(s) } catch (e: Exception) { null }
    private fun loadAudio() {
        val names = song.tracks.flatMap { t -> t.clips.mapNotNull { it.audio } }.filter { !audioCache.containsKey(it) }.distinct()
        if (names.isEmpty()) return
        scope.launch { withContext(Dispatchers.IO) { for (n in names) readAudio(n)?.let { audioCache[n] = it } }; engine.publish(song, -1, audio); rev++ }
    }
    fun wave(name: String): ShortArray? = audioCache[name]?.data

    // ------------------------------------------------------------ Export

    var progress by mutableStateOf<Float?>(null); private set
    var progressText by mutableStateOf(""); private set
    var result by mutableStateOf<Loudness?>(null); private set
    var measured by mutableStateOf<Loudness?>(null); private set
    var exported by mutableStateOf<String?>(null); private set
    private var job: Job? = null

    private fun range(loop: Boolean) = if (loop && song.loopTo > song.loopFrom) Export.Range(song.loopFrom, song.loopTo, false) else Export.whole(song)
    private fun file(suffix: String) = Store.clean(song.name).replace(Regex("[^\\p{L}0-9 _-]"), "").replace(' ', '_') + "_${song.bpm}bpm_${Theory.NOTES[song.root].replace("#", "is")}${if (song.scale == Theory.MAJOR) "" else "m"}$suffix.wav"

    fun measure() {
        if (progress != null || song.bars == 0) return
        val s = song.copy(); progress = 0f; progressText = "Lautstärke wird gemessen"
        job = scope.launch { try { measured = withContext(Dispatchers.Default) { Export.measure(s, Export.whole(s), audio) { p -> if (!isActive) throw CancellationException(); progress = p } } } finally { progress = null } }
    }

    fun export(target: Export.Target, bits: Int, loop: Boolean) {
        if (progress != null) return
        if (song.bars == 0) { message = "Der Song ist noch leer."; return }
        stop(); save(); val s = song.copy(); val r = range(loop); progress = 0f; result = null; exported = null; progressText = "Song wird gerechnet"
        job = scope.launch {
            try {
                var res: Loudness? = null
                val loc = withContext(Dispatchers.IO) { platform.exportWav(file(if (loop) "_Loop" else if (target == Export.Target.LOUD) "_laut" else if (target == Export.Target.RAW) "_roh" else "")) { os -> res = Export.write(s, r, audio, target, bits, BufferedOutputStream(os, 1 shl 16)) { p -> if (!isActive) throw CancellationException(); progress = p } } }
                if (loc != null) { exported = loc; result = res; message = "Gespeichert in ${platform.exportHint}." } else if (isActive) message = "Export fehlgeschlagen."
            } finally { progress = null }
        }
    }

    fun exportStems(bits: Int) {
        if (progress != null || song.bars == 0) return
        stop(); save(); val s = song.copy(); val list = s.tracks.filter { it.places.isNotEmpty() && !it.strip.mute }; progress = 0f; exported = null; result = null
        job = scope.launch {
            try {
                var ok = 0
                for ((i, t) in list.withIndex()) {
                    progressText = "Spur ${i + 1} von ${list.size}: ${t.name}"
                    val loc = withContext(Dispatchers.IO) { platform.exportWav(file("_" + t.name.replace(' ', '-'))) { os -> Export.stem(s, t.id, Export.whole(s), audio, bits, BufferedOutputStream(os, 1 shl 16)) { p -> if (!isActive) throw CancellationException(); progress = (i + p) / list.size } } }
                    if (loc != null) { ok++; exported = loc }
                }
                message = "$ok Einzelspuren in ${platform.exportHint} gespeichert."
            } finally { progress = null }
        }
    }
    fun cancelExport() { job?.cancel() }
    fun share() { exported?.let { platform.share(it) } }
    val exportHint get() = platform.exportHint
    val shareLabel get() = platform.shareLabel

    // ------------------------------------------------------------ Lebenszyklus

    init { loadSounds(); startup() }

    private fun startup() {
        val first = platform.getString(KEY_LAST) == null
        if (first) migrate()
        val id = platform.getString(KEY_LAST)?.takeIf { File(dir, "$it.bf3").exists() } ?: songs().firstOrNull()?.id
        val s = id?.let { try { Store.decode(File(dir, "$it.bf3").readText()) } catch (e: Exception) { null } }
        if (s != null && id != null) { songId = id; adopt(s, keep = false) }
        else { songId = java.lang.Long.toString(System.currentTimeMillis(), 36); adopt(Muse.create(Style.MELODIC_HOUSE, Muse.AUTO, 0, Random.Default), keep = false); save(); sheet = Sheet.NewSong }
    }

    /** Projekte und Instrumente aus BeatForge 1 übernehmen. */
    private fun migrate() {
        var n = 0
        fun one(key: String, name: String, vocal: String) {
            val f = File(platform.filesDir, vocal); val sec = if (f.exists()) f.length() / 2f / 44100f else 0f
            val s = Legacy.convert(platform.getString(key), name, if (sec > 0) vocal else null, sec) ?: return
            val id = "alt$n"; n++
            File(dir, "$id.bf3").writeText(Store.encode(s))
        }
        try {
            one("current_v2", "Letzter Stand (alt)", "vocal_current.pcm")
            for (k in platform.keys().filter { it.startsWith("slot:") }.sorted()) { val nm = k.substring(5); one(k, nm, "vocal_slot_" + nm.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".pcm") }
            val old = Patch.decode(platform.getString("instrument_library"))
            if (old.isNotEmpty() && ownSounds.isEmpty()) {
                ownSounds = old.map { p -> val st = Strip(); st.rev = p.v[Patch.FX_REV]; st.del = p.v[Patch.FX_DEL]; st.drive = p.v[Patch.FX_DIST]; for (i in 0..7) st.eq[i] = p.v[Patch.FX_EQ + i].coerceIn(-1f, 1f); OwnSound(p.name, Role.LEAD, p.copy(), st) }
                saveSounds()
            }
            if (File(dir, "alt0.bf3").exists()) platform.putString(KEY_LAST, "alt0")
            if (n > 0) message = "$n ${if (n == 1) "Projekt" else "Projekte"} aus der alten Version übernommen."
        } catch (e: Exception) { message = "Alte Projekte konnten nicht übernommen werden." }
    }

    /** Zurück-Taste: erst Menü schließen, dann zum Song. false = App verlassen. */
    fun back(): Boolean { if (progress != null) return true; if (sheet != null) { sheet = null; return true }; if (!wide && area != Area.SONG) { area = Area.SONG; return true }; return false }

    fun onForeground() { player.start() }
    fun onBackground() { if (recordingVoice) finishVoice(); if (progress == null) { engine.stop(); playing = false; clearPreview() }; engine.keysOff(); pressed.clear(); save(); player.stop() }
    fun dispose() { player.stop(); scope.cancel() }

    companion object {
        private const val KEY_LAST = "bf3_last"
        private const val KEY_SOUNDS = "bf3_sounds"
        /** Raster beim Einspielen: aus, 1/16, 1/8, 1/4. */
        val QUANT = intArrayOf(0, 24, 48, 96)
        val QUANT_NAMES = arrayOf("frei", "1/16", "1/8", "1/4")
    }
}
