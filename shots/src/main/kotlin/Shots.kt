@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import app.beatforge.engine.Engine
import app.beatforge.song.*
import app.beatforge.studio.*
import app.beatforge.ui.*
import java.io.File
import java.io.OutputStream
import javax.imageio.ImageIO

/** Plattform für die Prüfung: kein Ton, Dateien in einem Wegwerf-Ordner. */
class TestPlatform(val dir: File, private val isDesktop: Boolean) : Platform {
    val store = HashMap<String, String>()
    var files = 0
    override fun getString(key: String) = store[key]
    override fun putString(key: String, value: String?) { if (value == null) store.remove(key) else store[key] = value }
    override fun keys(): Set<String> = store.keys.toSet()
    override val filesDir get() = dir
    override fun createPlayer(engine: Engine) = object : AudioOut { override fun start() {}; override fun stop() {} }
    override fun createRecorder(sampleRate: Int) = object : MicIn { override val level = 0.3f; override val seconds = 2f; override fun start() = true; override fun stop(skip: Int): ShortArray? = ShortArray(sampleRate * 4) { (Math.sin(it * 0.05) * 9000 * Math.abs(Math.sin(it * 0.0002))).toInt().toShort() } }
    override fun withMicPermission(result: (Boolean) -> Unit) = result(true)
    override fun exportWav(name: String, write: (OutputStream) -> Unit): String? { val f = File(dir, name); f.outputStream().use(write); files++; return f.path }
    override val exportHint = "Musik/BeatForge"; override val shareLabel = "Teilen"; override fun share(location: String) {}
    override val desktop get() = isDesktop
}

lateinit var out: File
val log = StringBuilder()
var failed = 0
fun say(s: String) { println(s); log.append(s).append('\n') }

class Ui(val t: DesktopComposeUiTest, val vm: Studio, val tag: String, val den: Float) {
    private val buf = FloatArray(1024)
    fun frames(n: Int = 3) { repeat(n) { vm.onFrame(); t.mainClock.advanceTimeBy(16); t.waitForIdle() } }
    fun pause(ms: Long) { t.mainClock.advanceTimeBy(ms); frames(2) }
    /** Ton rechnen, damit die Zeit weiterläuft. */
    fun audio(sec: Double) { var n = (sec * 44100).toInt(); var k = 0; while (n > 0) { vm.engine.render(buf, 512); n -= 512; if (++k % 3 == 0) frames(1) }; frames(2) }
    fun shot(name: String) { frames(2); ImageIO.write(t.captureToImage().toAwtImage(), "png", File(out, "$tag-$name.png")) }
    fun node(d: String) = t.onAllNodes(hasContentDescription(d)).onFirst()
    fun click(d: String) { node(d).performClick(); pause(340) }
    fun check(what: String, ok: Boolean) { if (!ok) { failed++; say("  FEHLER [$tag] $what") } else say("  ok [$tag] $what") }
    fun step(what: String, f: () -> Unit) { try { f() } catch (e: Throwable) { failed++; say("  FEHLER [$tag] $what: ${e.javaClass.simpleName} ${e.message?.lineSequence()?.take(4)?.joinToString(" ")}"); try { shot("fehler-" + what.take(20).replace(Regex("[^A-Za-z]"), "")) } catch (_: Throwable) {} } }
}

fun scene(tag: String, w: Int, h: Int, den: Float, desktop: Boolean, prefs: Map<String, String> = emptyMap(), block: Ui.() -> Unit) {
    say("== $tag ${w}x$h dp")
    val dir = File(System.getProperty("java.io.tmpdir"), "bf-$tag-${System.nanoTime()}").also { it.mkdirs() }
    val barlow = FontFamily(Font("barlow_400.ttf", FontWeight(400)), Font("barlow_500.ttf", FontWeight(500)), Font("barlow_600.ttf", FontWeight(600)), Font("barlow_700.ttf", FontWeight(700)))
    try {
        runDesktopComposeUiTest((w * den).toInt(), (h * den).toInt()) {
            val vm = Studio(TestPlatform(dir, desktop).also { it.store.putAll(prefs) })
            setContent { CompositionLocalProvider(LocalDensity provides Density(den)) { BeatForgeTheme(barlow) { App(vm, drive = false) } } }
            val ui = Ui(this, vm, tag, den); ui.frames(6); ui.block()
        }
    } catch (e: Throwable) { failed++; say("  ABBRUCH [$tag] ${e.javaClass.simpleName}: ${e.message?.take(600)}"); e.printStackTrace() }
}

fun Ui.tour() {
    shot("01-neuer-song")
    step("Song bauen") { vm.createSong(Style.MELODIC_HOUSE, Muse.AUTO, 0, false); frames(4); check("Song hat Spuren und Takte", vm.song.tracks.size == 7 && vm.song.bars > 100) }
    shot("02-song")
    step("Abspielen") { click("Song abspielen"); audio(1.0); check("Zeit läuft", vm.playing && vm.tick > 120); shot("03-spielt"); click("Stopp"); audio(0.1); check("steht", !vm.playing) }
    step("Marker") { node("Taktleiste").performTouchInput { down(Offset(width * 0.5f, height * 0.5f)); up() }; pause(100); check("Marker gesetzt (${vm.cursor})", vm.cursor > 5) }
    step("Loop") { node("Taktleiste").performTouchInput { down(Offset(width * 0.2f, height * 0.5f)); moveTo(Offset(width * 0.3f, height * 0.5f)); moveTo(Offset(width * 0.45f, height * 0.5f)); up() }; frames(); check("Loop ${vm.song.loopFrom}–${vm.song.loopTo}", vm.song.loopOn && vm.song.loopTo > vm.song.loopFrom) }
    shot("04-loop"); step("Loop aus") { click("Loop") }
    step("Abschnitt-Menü") { node("Abschnitte").performTouchInput { down(Offset(width * 0.3f, height * 0.5f)); up() }; pause(340); check("Menü offen", vm.sheet is Sheet.PartMenu); shot("05-abschnitt"); click("Schließen") }
    step("Spur wählen") { click("Spur Bass"); check("Bass gewählt", vm.track?.role == Role.BASS) }
    step("Vorhören") { click("Baustein vorhören"); audio(0.8); check("Baustein allein", vm.previewClip >= 0 && vm.playing && !vm.songRunning); shot("06-vorhoeren"); click("Baustein vorhören"); audio(0.1); check("aus", !vm.playing) }
    step("Baustein ziehen") {
        val n0 = vm.track!!.places.sumOf { it.bars }; val cl = vm.track!!.clips[1]
        vm.edit { vm.track!!.places.clear() }; frames()
        val chip = node("Baustein Bass ${cl.name}"); val a = chip.fetchSemanticsNode().boundsInRoot.center; val z = node("Zeitachse").fetchSemanticsNode().boundsInRoot
        t.onRoot().performTouchInput { down(a) }; pause(400); t.onRoot().performTouchInput { moveTo(a + Offset(0f, -30f)) }; frames(2)
        t.onRoot().performTouchInput { moveTo(Offset(z.left + z.width * 0.4f, z.top + z.height * 0.4f)) }; frames(3); shot("07-ziehen"); t.onRoot().performTouchInput { up() }; frames(3)
        check("abgelegt (vorher $n0 Takte)", vm.track!!.places.size == 1 && vm.track!!.places[0].clip == cl.id); click("Rückgängig"); click("Rückgängig"); check("Rückgängig stellt wieder her", vm.canRedo && vm.track!!.places.sumOf { it.bars } == n0)
    }
    // Noten
    step("Noten Synth") { vm.selectTrack(vm.song.tracks.first { it.role == Role.LEAD }.id); vm.open(Area.NOTES); frames(4); shot("08-noten")
        val c = vm.clip!!; val n0 = c.notes.size
        node("Noten").performTouchInput { down(Offset(width * 0.93f, height * 0.14f)); up() }; pause(100); val n1 = vm.clip!!.notes.size; check("Tipp setzt Note ($n0 → $n1)", n1 == n0 + 1)
        node("Noten").performTouchInput { down(Offset(width * 0.93f, height * 0.14f)); up() }; pause(100); check("Tipp löscht Note", vm.clip!!.notes.size == n0)
        node("Noten").performTouchInput { down(Offset(width * 0.3f, height * 0.18f)); for (i in 1..8) moveBy(Offset(width * 0.03f, 0f)); up() }; frames(); val l = vm.clip!!.notes.last(); check("Wischen zieht lange Note (${l.len} Ticks)", l.len > 48) }
    step("Tastatur") { vm.keyboard = true; frames(3); node("Tastatur").performTouchInput { down(Offset(width * 0.3f, height * 0.7f)) }; frames(); check("Taste gedrückt", vm.pressed.size == 1); audio(0.2); shot("09-tasten"); node("Tastatur").performTouchInput { up() }; frames(); check("Taste los", vm.pressed.isEmpty()); vm.keyboard = false }
    step("Verlauf") { notesState().lane = Lane.FILTER; frames(); node("Noten").performTouchInput { down(Offset(width * 0.3f, height * 0.98f)); for (i in 1..10) moveBy(Offset(width * 0.05f, -2f)); up() }; frames(); check("Filter-Verlauf gezeichnet", vm.clip!!.lane(Lane.FILTER, -1) != null); shot("10-verlauf"); notesState().lane = -1 }
    step("Noten Drums") { vm.selectTrack(vm.song.tracks[0].id); frames(4); shot("11-drums"); val c = vm.clip!!; val n0 = c.notes.size; node("Noten").performTouchInput { down(Offset(width * 0.3f, height * 0.55f)); for (i in 1..12) moveBy(Offset(width * 0.05f, 0f)); up() }; frames(); check("Wischen ändert Schläge ($n0 → ${vm.clip!!.notes.size})", vm.clip!!.notes.size != n0) }
    step("Klang") { vm.open(Area.SOUND); frames(3); shot("12-klang-drums"); vm.selectTrack(vm.song.tracks.first { it.role == Role.LEAD }.id); openExpert(false); frames(3); shot("13-klang"); openExpert(true); frames(3); shot("14-baukasten"); openExpert(false) }
    step("Wertfeld") { frames(2); val v0 = vm.track!!.patch.v[9]; node("Helligkeit").performTouchInput { down(center); for (i in 1..8) moveBy(Offset(-width * 0.05f, 0f)); up() }; frames(); check("Wischen dreht Helligkeit ($v0 → ${vm.track!!.patch.v[9]})", vm.track!!.patch.v[9] < v0) }
    step("Effekte") { vm.open(Area.FX); frames(3); node("Equalizer").performTouchInput { down(Offset(width * 0.2f, height * 0.4f)); moveBy(Offset(0f, 12f)); moveBy(Offset(0f, 30f)); up() }; frames(); check("EQ gezogen", vm.track!!.strip.eq.any { it != 0f }); node("Phaser").performClick(); pause(340); check("Plugin an", vm.track!!.strip.plug[3] > 0f); shot("15-effekte"); vm.selectTrack(vm.song.tracks[0].id); frames(3); shot("16-effekte-drums") }
    step("Mischpult") { vm.open(Area.MIX); vm.playSong(40); audio(0.6); shot("17-mischpult"); vm.stop(); audio(0.1) }
    step("Gesang") { vm.selectTrack(vm.song.tracks.last().id); vm.open(Area.SOUND); frames(3); vm.toggleVoice(); audio(0.5); shot("18-gesang"); vm.toggleVoice(); frames(3); check("Take liegt auf der Spur", vm.track!!.places.size == 1) }
    vm.open(Area.SONG); if (vm.wide) vm.dock = Area.CLIPS
    step("Menüs") { for ((n, s) in listOf("20-einstellungen" to Sheet.Settings, "21-export" to Sheet.ExportSheet, "22-songs" to Sheet.Songs, "23-spur-neu" to Sheet.AddTrack, "24-spur" to Sheet.TrackMenu(vm.song.tracks[1].id))) { vm.sheet = s; frames(3); shot(n) }; vm.sheet = null; frames() }
    step("Platzierung") { val tr = vm.song.tracks[1]; vm.selectPlace(tr.id, tr.places[0]); frames(2); vm.sheet = Sheet.PlaceMenu(tr.id, tr.places[0]); frames(3); shot("25-platzierung"); vm.sheet = null; frames(2); shot("26-song-ende") }
    step("Songverlauf") { toggleSongLane(vm.song.tracks[2].id); frames(3); shot("27-songverlauf"); toggleSongLane(vm.song.tracks[2].id) }
}

fun main(a: Array<String>) {
    out = File(a[0]).also { it.deleteRecursively(); it.mkdirs() }
    // Wächter: hängt etwas, zeigen, wo
    Thread { Thread.sleep(280_000); println("WÄCHTER"); for ((t, st) in Thread.getAllStackTraces()) if (t.name == "main" || t.name.contains("Test") || t.name.contains("AWT")) println(t.name + "\n  " + st.take(45).joinToString("\n  ")); File(out, "ergebnis.txt").writeText(log.toString()); Runtime.getRuntime().halt(1) }.also { it.isDaemon = true }.start()
    scene("handy", 384, 832, 1.75f, false) { tour() }
    scene("fold", 832, 740, 1.3f, false) { tour() }
    scene("mac", 1360, 850, 1.1f, true) { tour() }
    val old = object {}.javaClass.getResource("/alt.txt")!!.readText()
    scene("umzug", 832, 740, 1.3f, false, mapOf("current_v2" to old, "slot:Sommer Mix" to old, "instrument_library" to "Meine Keys|" + app.beatforge.sound.Patch.defaults().joinToString(","))) {
        shot("01-alter-song"); check("altes Projekt geöffnet (${vm.song.name}, ${vm.song.bars} Takte)", vm.song.bars > 30 && vm.songs().size == 2); check("eigener Klang übernommen", vm.ownSounds.any { it.name == "Meine Keys" })
        step("altes Projekt spielt") { vm.playSong(0); audio(1.0); check("Pegel da", vm.meterL > 0.01f); vm.stop(); audio(0.1) }
        step("Zurück-Taste") { vm.sheet = Sheet.Songs; frames(); check("schließt Menü", vm.back() && vm.sheet == null) }
    }
    scene("leer", 384, 832, 1.75f, false) { step("leer beginnen") { vm.blankSong(Style.TECHNO); frames(4); shot("01-noten"); vm.open(Area.SONG); frames(3); shot("02-song"); check("Zeitachse leer", vm.song.bars == 0); vm.sheet = Sheet.Name("Song umbenennen", "Test") { vm.song.name = it }; frames(4); shot("03-name") ; click("Schließen") }
        step("Export") { vm.createSong(Style.HOUSE, 1, 1, false); frames(2); vm.sheet = Sheet.ExportSheet; vm.export(app.beatforge.engine.Export.Target.STREAM, 24, false); Thread.sleep(6000); frames(4); shot("04-export-laeuft"); var n = 0; while (vm.progress != null && n++ < 90) { Thread.sleep(1000); frames(1) }; frames(4); shot("05-export-fertig"); check("Export fertig: ${vm.result?.lufs}", vm.exported != null && vm.result != null) } }
    say(if (failed == 0) "ALLES OK" else "$failed FEHLER")
    File(out, "ergebnis.txt").writeText(log.toString())
    System.exit(0)
}
