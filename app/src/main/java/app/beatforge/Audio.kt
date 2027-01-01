package app.beatforge

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import app.beatforge.engine.Engine
import app.beatforge.studio.AudioOut
import app.beatforge.studio.MicIn

/** Spielt die Engine über einen eigenen Audio-Thread ab. */
class AudioPlayer(private val engine: Engine) : AudioOut {
    @Volatile private var running = false
    private var thread: Thread? = null

    override fun start() {
        if (running) return
        running = true
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val sr = engine.sr
            val frames = 256
            val minBytes = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sr)
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(minBytes, frames * 2 * 4 * 4))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (e: Exception) {
                running = false
                return@Thread
            }
            val buf = FloatArray(frames * 2)
            try {
                track.play()
                while (running) {
                    engine.render(buf, frames)
                    track.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
                }
                track.stop()
            } catch (e: Exception) {
                // Audiogerät weg (z. B. Kopfhörer getrennt): Thread endet, start() baut neu auf
            } finally {
                track.release()
                running = false
            }
        }, "beatforge-audio")
        thread?.start()
    }

    override fun stop() {
        running = false
        try { thread?.join(800) } catch (e: InterruptedException) { }
        thread = null
    }
}

/** Nimmt Gesang über das Mikrofon auf (mono, 16 Bit). */
class VocalRecorder(private val sr: Int) : MicIn {
    @Volatile private var recording = false
    @Volatile override var level = 0f
        private set
    private var thread: Thread? = null
    private val chunks = ArrayList<ShortArray>()
    @Volatile private var total = 0

    override val seconds: Float get() = total.toFloat() / sr

    @SuppressLint("MissingPermission")
    override fun start(): Boolean {
        if (recording) return true
        val min = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 4)
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        chunks.clear(); total = 0; level = 0f
        try { rec.startRecording() } catch (e: Exception) { rec.release(); return false }
        recording = true
        thread = Thread({
            val buf = ShortArray(2048)
            val max = sr * MAX_SECONDS
            try {
                while (recording && total < max) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n > 0) {
                        chunks.add(buf.copyOf(n))
                        total += n
                        var pk = 0
                        for (i in 0 until n) { val a = Math.abs(buf[i].toInt()); if (a > pk) pk = a }
                        level = pk / 32768f
                    } else if (n < 0) break
                }
            } finally {
                try { rec.stop() } catch (e: Exception) { }
                rec.release()
            }
        }, "beatforge-rec")
        thread?.start()
        return true
    }

    /** Beendet die Aufnahme; die ersten skip Samples (Einzähler) werden abgeschnitten. */
    override fun stop(skip: Int): ShortArray? {
        if (!recording && thread == null) return null
        recording = false
        try { thread?.join(1500) } catch (e: InterruptedException) { }
        thread = null
        level = 0f
        val len = total - skip
        if (len <= sr / 10) return null
        val out = ShortArray(len)
        var pos = 0      // Position im Gesamtstrom
        var w = 0
        for (c in chunks) {
            for (i in c.indices) {
                if (pos >= skip && w < len) out[w++] = c[i]
                pos++
            }
        }
        chunks.clear()
        return out
    }

    companion object {
        const val MAX_SECONDS = 600
    }
}
