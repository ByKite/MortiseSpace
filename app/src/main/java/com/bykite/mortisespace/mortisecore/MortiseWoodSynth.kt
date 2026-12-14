package com.bykite.mortisespace.mortisecore

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

enum class MortiseSoundCue {
    PICK_WOOD,
    SLIDE_GRAIN,
    BLOCKED_THUD,
    BRASS_CHIME,
    SNAP_LOCK,
}

/**
 * Pure-Kotlin 48 kHz mono 16-bit PCM procedural woodcraft & brushed-brass acoustic synthesizer.
 * Zero Android dependencies so every cue can be verified deterministically in JVM unit tests.
 */
object MortiseWoodSynth {

    const val SAMPLE_RATE_HZ = 48_000
    private const val MAX_PEAK_AMPLITUDE = 28_000

    fun synthesize(cue: MortiseSoundCue, variant: Int = 0): ShortArray {
        val vMod = ((variant % 4) + 4) % 4
        val pitchShift = 1.0 + (vMod - 1.5) * 0.016
        val prng = XorShift64((cue.ordinal.toLong() + 1L) * 7919L + vMod.toLong() * 104_729L + 1337L)

        return when (cue) {
            MortiseSoundCue.PICK_WOOD -> synthesizePickWood(pitchShift, prng)
            MortiseSoundCue.SLIDE_GRAIN -> synthesizeSlideGrain(pitchShift, prng)
            MortiseSoundCue.BLOCKED_THUD -> synthesizeBlockedThud(pitchShift, prng)
            MortiseSoundCue.BRASS_CHIME -> synthesizeBrassChime(pitchShift, prng)
            MortiseSoundCue.SNAP_LOCK -> synthesizeSnapLock(pitchShift, prng)
        }
    }

    private fun synthesizePickWood(pitch: Double, prng: XorShift64): ShortArray {
        val count = (SAMPLE_RATE_HZ * 45) / 1000 // 45ms
        val buf = DoubleArray(count)
        val f1 = 420.0 * pitch
        val f2 = 890.0 * pitch
        val f3 = 1680.0 * pitch
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE_HZ
            val modal =
                0.56 * exp(-t / 0.014) * sin(2.0 * PI * f1 * t) +
                    0.34 * exp(-t / 0.009) * sin(2.0 * PI * f2 * t) +
                    0.16 * exp(-t / 0.005) * sin(2.0 * PI * f3 * t)
            lp += 0.28 * (prng.nextSignedUnit() - lp)
            val click = lp * exp(-t / 0.0022) * 0.42
            buf[i] = modal + click
        }
        return finalizePcm(buf, targetPeak = 20_500.0)
    }

    private fun synthesizeSlideGrain(pitch: Double, prng: XorShift64): ShortArray {
        val count = (SAMPLE_RATE_HZ * 55) / 1000 // 55ms
        val buf = DoubleArray(count)
        // Simple 2-pole resonant bandpass for tactile wooden grain friction
        val fc = 1320.0 * pitch
        val r = 0.92
        val cosW = cos(2.0 * PI * fc / SAMPLE_RATE_HZ)
        var y1 = 0.0
        var y2 = 0.0
        val bodyFreq = 540.0 * pitch
        val dur = count.toDouble() / SAMPLE_RATE_HZ

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE_HZ
            val env = sin(PI * (t / dur))
            val grainPulse = 0.55 + 0.45 * sin(2.0 * PI * (38.0 * pitch) * t)
            val x = prng.nextSignedUnit() * 0.22
            val bp = x + 2.0 * r * cosW * y1 - (r * r) * y2
            y2 = y1
            y1 = bp
            val body = 0.14 * sin(2.0 * PI * bodyFreq * t) * exp(-t / 0.022)
            buf[i] = (bp * 0.35 * grainPulse + body) * env
        }
        return finalizePcm(buf, targetPeak = 16_500.0)
    }

    private fun synthesizeBlockedThud(pitch: Double, prng: XorShift64): ShortArray {
        val count = (SAMPLE_RATE_HZ * 135) / 1000 // 135ms
        val buf = DoubleArray(count)
        val f1 = 145.0 * pitch
        val f2 = 225.0 * pitch
        val f3 = 330.0 * pitch
        var phase1 = 0.0
        var phase2 = 0.0
        var phase3 = 0.0
        var lp = 0.0
        val dt = 1.0 / SAMPLE_RATE_HZ

        for (i in 0 until count) {
            val t = i * dt
            val bend = 1.0 + 0.12 * exp(-t / 0.006)
            phase1 += 2.0 * PI * f1 * bend * dt
            phase2 += 2.0 * PI * f2 * bend * dt
            phase3 += 2.0 * PI * f3 * dt

            val modal =
                0.65 * exp(-t / 0.038) * sin(phase1) +
                    0.30 * exp(-t / 0.024) * sin(phase2) +
                    0.24 * exp(-t / 0.018) * sin(phase3)
            lp += 0.18 * (prng.nextSignedUnit() - lp)
            val impact = lp * exp(-t / 0.0030) * 0.55
            buf[i] = modal + impact
        }
        return finalizePcm(buf, targetPeak = 24_500.0)
    }

    private fun synthesizeBrassChime(pitch: Double, prng: XorShift64): ShortArray {
        val count = (SAMPLE_RATE_HZ * 220) / 1000 // 220ms
        val buf = DoubleArray(count)
        val f1 = 1180.0 * pitch
        val f2 = 2390.0 * pitch
        val f3 = 3620.0 * pitch
        val f4 = 4910.0 * pitch
        var lp = 0.0

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE_HZ
            val chime =
                0.48 * exp(-t / 0.095) * sin(2.0 * PI * f1 * t) +
                    0.30 * exp(-t / 0.062) * sin(2.0 * PI * f2 * t) +
                    0.16 * exp(-t / 0.038) * sin(2.0 * PI * f3 * t) +
                    0.07 * exp(-t / 0.022) * sin(2.0 * PI * f4 * t)
            lp += 0.45 * (prng.nextSignedUnit() - lp)
            val strike = lp * exp(-t / 0.0018) * 0.25
            buf[i] = chime + strike
        }
        return finalizePcm(buf, targetPeak = 21_500.0)
    }

    private fun synthesizeSnapLock(pitch: Double, prng: XorShift64): ShortArray {
        val count = (SAMPLE_RATE_HZ * 105) / 1000 // 105ms
        val buf = DoubleArray(count)
        var lp = 0.0

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE_HZ
            lp += 0.35 * (prng.nextSignedUnit() - lp)

            // Pulse 1 (t = 0ms): wooden shoulder seating
            val seat = (
                0.48 * exp(-t / 0.012) * sin(2.0 * PI * (360.0 * pitch) * t) +
                    0.26 * exp(-t / 0.008) * sin(2.0 * PI * (780.0 * pitch) * t) +
                    0.28 * exp(-t / 0.0020) * lp
                )

            // Pulse 2 (t = 32ms): crisp mortise lock click & resonant tail
            val t2 = t - 0.032
            val lock = if (t2 >= 0.0) {
                0.46 * exp(-t2 / 0.018) * sin(2.0 * PI * (620.0 * pitch) * t2) +
                    0.34 * exp(-t2 / 0.012) * sin(2.0 * PI * (1480.0 * pitch) * t2) +
                    0.18 * exp(-t2 / 0.007) * sin(2.0 * PI * (2250.0 * pitch) * t2) +
                    0.35 * exp(-t2 / 0.0016) * lp
            } else {
                0.0
            }

            buf[i] = seat + lock
        }
        return finalizePcm(buf, targetPeak = 23_000.0)
    }

    private fun finalizePcm(raw: DoubleArray, targetPeak: Double): ShortArray {
        val n = raw.size
        if (n == 0) return ShortArray(0)
        val fadeIn = minOf(72, n / 8).coerceAtLeast(1)
        val fadeOut = minOf(320, n / 4).coerceAtLeast(1)

        var maxAbs = 0.0
        for (i in 0 until n) {
            val envIn = if (i < fadeIn) {
                0.5 * (1.0 - cos(PI * i.toDouble() / fadeIn.toDouble()))
            } else {
                1.0
            }
            val distEnd = n - 1 - i
            val envOut = if (distEnd < fadeOut) {
                0.5 * (1.0 - cos(PI * distEnd.toDouble() / fadeOut.toDouble()))
            } else {
                1.0
            }
            val shaped = raw[i] * envIn * envOut
            raw[i] = shaped
            val a = abs(shaped)
            if (a > maxAbs) maxAbs = a
        }
        raw[0] = 0.0
        raw[n - 1] = 0.0

        val clampedTarget = targetPeak.coerceIn(1000.0, MAX_PEAK_AMPLITUDE.toDouble())
        val scale = if (maxAbs > 1e-9) clampedTarget / maxAbs else 0.0
        val out = ShortArray(n)
        for (i in 0 until n) {
            val sample = (raw[i] * scale).roundToInt().coerceIn(-MAX_PEAK_AMPLITUDE, MAX_PEAK_AMPLITUDE)
            out[i] = sample.toShort()
        }
        return out
    }

    private class XorShift64(seed: Long) {
        private var state: Long = if (seed == 0L) 0x9E3779B97F4A7C15UL.toLong() else seed

        fun nextSignedUnit(): Double {
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 7)
            x = x xor (x shl 17)
            state = x
            // Extract 24 unsigned bits -> [-1.0, +1.0]
            val bits = (x ushr 40).toInt() and 0xFFFFFF
            return (bits.toDouble() / 8_388_607.5) - 1.0
        }
    }
}
