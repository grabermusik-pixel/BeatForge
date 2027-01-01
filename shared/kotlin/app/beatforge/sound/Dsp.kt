package app.beatforge.sound

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

internal const val TWO_PI = 2.0 * PI

internal fun decayMul(seconds: Double, sr: Double): Double = exp(-1.0 / (seconds * sr))

/** Zustandsvariables Filter (stabil bis zur halben Abtastrate). */
internal class Svf(private val sr: Double) {
    private var a1 = 0.0
    private var a2 = 0.0
    private var a3 = 0.0
    private var k = 1.0
    private var ic1 = 0.0
    private var ic2 = 0.0
    private var v1 = 0.0
    private var v2 = 0.0
    private var g = 0.0
    private var gStep = 0.0
    private var ramp = 0

    fun set(fc: Double, q: Double) {
        g = tan(PI * min(fc, sr * 0.45) / sr)
        k = 1.0 / q
        ramp = 0
        coeffs()
    }

    /** Wie set, aber die Grenzfrequenz gleitet über n Abtastwerte zum neuen Wert. */
    fun glide(fc: Double, q: Double, n: Int) {
        val target = tan(PI * min(fc, sr * 0.45) / sr)
        k = 1.0 / q
        gStep = (target - g) / n
        ramp = n
    }

    private fun coeffs() {
        a1 = 1.0 / (1.0 + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    private fun tick(x: Double) {
        if (ramp > 0) { g += gStep; ramp--; coeffs() }
        val v3 = x - ic2
        v1 = a1 * ic1 + a2 * v3
        v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2.0 * v1 - ic1
        ic2 = 2.0 * v2 - ic2
    }

    fun lp(x: Double): Double { tick(x); return v2 }
    fun bp(x: Double): Double { tick(x); return v1 }
    fun hp(x: Double): Double { tick(x); return x - k * v1 - v2 }
}

internal class Noise(private var seed: Int = 22222) {
    fun next(): Double {
        seed = seed * 1664525 + 1013904223
        return (seed ushr 9) / 4194304.0 - 1.0
    }
}

/** Schnelle Sättigung (Näherung von tanh) für Filter und Verzerrung. */
internal fun sat(x: Double): Double {
    val c = if (x > 3.0) 3.0 else if (x < -3.0) -3.0 else x
    return c * (27.0 + c * c) / (27.0 + 9.0 * c * c)
}

/** 4-Pol-Kaskadenfilter mit Resonanz und Sättigung (2-fach überabgetastet). */
internal class Ladder(private val sr: Double) {
    private var g = 0.1
    private var k = 0.0
    private var comp = 1.0
    private var s1 = 0.0
    private var s2 = 0.0
    private var s3 = 0.0
    private var s4 = 0.0

    private var gStep = 0.0
    private var ramp = 0

    fun set(fc: Double, res: Double) {
        g = 1.0 - exp(-PI * min(fc, sr * 0.42) / sr)
        k = res * 3.8
        comp = 1.0 + k * 0.6
        ramp = 0
    }

    fun glide(fc: Double, res: Double, n: Int) {
        val target = 1.0 - exp(-PI * min(fc, sr * 0.42) / sr)
        k = res * 3.8
        comp = 1.0 + k * 0.6
        gStep = (target - g) / n
        ramp = n
    }

    fun lp(x: Double, drive: Double): Double {
        if (ramp > 0) { g += gStep; ramp-- }
        val xin = x * drive
        for (n in 0 until 2) {
            val u = sat(xin - k * s4)
            s1 += g * (u - s1)
            s2 += g * (s1 - s2)
            s3 += g * (s2 - s3)
            s4 += g * (s3 - s4)
        }
        return s4 * comp / drive
    }
}
