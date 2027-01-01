package app.beatforge.desktop

import app.beatforge.studio.AudioOut
import app.beatforge.studio.MicIn
import app.beatforge.studio.Platform
import app.beatforge.engine.Engine
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Properties
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import javax.sound.sampled.TargetDataLine

/** Mac-/Desktop-Umsetzung der geräteabhängigen Teile. */
class DesktopPlatform : Platform {
    private val home = File(System.getProperty("user.home"))
    private val mac = System.getProperty("os.name").lowercase().contains("mac")

    override val filesDir: File =
        (if (mac) File(home, "Library/Application Support/BeatForge") else File(home, ".beatforge")).also { it.mkdirs() }

    private val settingsFile = File(filesDir, "einstellungen.properties")
    private val props = Properties().also { p ->
        try { if (settingsFile.exists()) settingsFile.inputStream().use { p.load(it) } } catch (e: Exception) { }
    }

    private fun store() {
        try { settingsFile.outputStream().use { props.store(it, "BeatForge") } } catch (e: Exception) { }
    }

    @Synchronized override fun getString(key: String): String? = props.getProperty(key)

    @Synchronized override fun putString(key: String, value: String?) {
        if (value == null) props.remove(key) else props.setProperty(key, value)
        store()
    }

    @Synchronized override fun keys(): Set<String> = props.stringPropertyNames()

    override fun createPlayer(engine: Engine): AudioOut = DesktopPlayer(engine)
    override fun createRecorder(sampleRate: Int): MicIn = DesktopRecorder(sampleRate)

    /** macOS fragt beim ersten Öffnen des Mikrofons von selbst nach der Erlaubnis. */
    override fun withMicPermission(result: (Boolean) -> Unit) = result(true)

    override val desktop get() = true

    private val exportDir = File(home, "Music/BeatForge")

    override fun exportWav(name: String, write: (OutputStream) -> Unit): String? {
        val file = File(exportDir, name)
        return try {
            exportDir.mkdirs()
            FileOutputStream(file).use { write(it) }
            file.absolutePath
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    override val exportHint: String get() = "Musik/BeatForge"
    override val shareLabel: String get() = if (mac) "Im Finder zeigen" else "Ordner öffnen"

    override fun share(location: String) {
        try {
            if (mac) Runtime.getRuntime().exec(arrayOf("open", "-R", location))
            else Desktop.getDesktop().open(File(location).parentFile)
        } catch (e: Exception) { }
    }
}

/** Tonausgabe über die Java-Soundschnittstelle (44,1 kHz, 16 Bit, Stereo). */
private class DesktopPlayer(private val engine: Engine) : AudioOut {
    @Volatile private var running = false
    private var thread: Thread? = null

    override fun start() {
        if (running) return
        running = true
        thread = Thread({
            val format = AudioFormat(engine.sr.toFloat(), 16, 2, true, false)
            val frames = 512
            val line: SourceDataLine = try {
                (AudioSystem.getLine(DataLine.Info(SourceDataLine::class.java, format)) as SourceDataLine).also {
                    it.open(format, frames * 4 * 4)
                    it.start()
                }
            } catch (e: Exception) {
                running = false
                return@Thread
            }
            val buf = FloatArray(frames * 2)
            val bytes = ByteArray(frames * 4)
            try {
                while (running) {
                    engine.render(buf, frames)
                    for (i in buf.indices) {
                        val v = (buf[i].coerceIn(-1f, 1f) * 32767f).toInt()
                        bytes[i * 2] = v.toByte()
                        bytes[i * 2 + 1] = (v shr 8).toByte()
                    }
                    line.write(bytes, 0, bytes.size)
                }
            } catch (e: Exception) {
            } finally {
                try { line.stop(); line.close() } catch (e: Exception) { }
                running = false
            }
        }, "beatforge-audio").also { it.isDaemon = true; it.priority = Thread.MAX_PRIORITY }
        thread?.start()
    }

    override fun stop() {
        running = false
        try { thread?.join(800) } catch (e: InterruptedException) { }
        thread = null
    }
}

/** Mikrofon-Aufnahme über die Java-Soundschnittstelle (mono, 16 Bit). */
private class DesktopRecorder(private val sr: Int) : MicIn {
    @Volatile private var recording = false
    @Volatile override var level = 0f
        private set
    private var thread: Thread? = null
    private val chunks = ArrayList<ShortArray>()
    @Volatile private var total = 0

    override val seconds: Float get() = total.toFloat() / sr

    override fun start(): Boolean {
        if (recording) return true
        val format = AudioFormat(sr.toFloat(), 16, 1, true, false)
        val line: TargetDataLine = try {
            (AudioSystem.getLine(DataLine.Info(TargetDataLine::class.java, format)) as TargetDataLine).also {
                it.open(format)
                it.start()
            }
        } catch (e: Exception) {
            return false
        }
        chunks.clear(); total = 0; level = 0f
        recording = true
        thread = Thread({
            val bytes = ByteArray(4096)
            val max = sr * 600
            try {
                while (recording && total < max) {
                    val n = line.read(bytes, 0, bytes.size)
                    if (n <= 0) break
                    val shorts = ShortArray(n / 2)
                    var pk = 0
                    for (i in shorts.indices) {
                        val v = (bytes[i * 2].toInt() and 0xFF) or (bytes[i * 2 + 1].toInt() shl 8)
                        shorts[i] = v.toShort()
                        val a = Math.abs(v.toShort().toInt())
                        if (a > pk) pk = a
                    }
                    chunks.add(shorts)
                    total += shorts.size
                    level = pk / 32768f
                }
            } finally {
                try { line.stop(); line.close() } catch (e: Exception) { }
            }
        }, "beatforge-rec").also { it.isDaemon = true }
        thread?.start()
        return true
    }

    override fun stop(skip: Int): ShortArray? {
        if (!recording && thread == null) return null
        recording = false
        try { thread?.join(1500) } catch (e: InterruptedException) { }
        thread = null
        level = 0f
        val len = total - skip
        if (len <= sr / 10) return null
        val out = ShortArray(len)
        var pos = 0
        var w = 0
        for (c in chunks) {
            for (x in c) {
                if (pos >= skip && w < len) out[w++] = x
                pos++
            }
        }
        chunks.clear()
        return out
    }
}
