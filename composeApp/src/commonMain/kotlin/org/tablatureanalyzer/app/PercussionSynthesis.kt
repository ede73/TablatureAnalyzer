package org.tablatureanalyzer.app

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Returns one normalized sample for the General MIDI percussion note at [sampleFrame]. */
internal fun percussionSampleAt(
    midiPitch: Int,
    kitProgram: Int,
    sampleFrame: Int,
    sampleRate: Int = 22_050,
): Double {
    if (midiPitch !in 0..127 || sampleFrame < 0 || sampleRate <= 0) return 0.0
    val time = sampleFrame.toDouble() / sampleRate
    val kit = kitProgram.coerceIn(0, 7)
    val noise = percussionNoise(sampleFrame, midiPitch, kit)
    val highNoise = (noise - percussionNoise(sampleFrame - 1, midiPitch, kit) * 0.82).coerceIn(-1.0, 1.0)
    val brushKit = kit == 6

    return when (midiPitch) {
        35, 36 -> {
            val startHz = if (kit == 4) 155.0 else 118.0
            val endHz = if (kit == 4) 43.0 else 52.0
            val sweep = 28.0
            val phase = 2.0 * PI * (endHz * time + (startHz - endHz) * (1.0 - exp(-sweep * time)) / sweep)
            (sin(phase) * exp(-time * if (kit == 4) 6.5 else 8.5) + noise * exp(-time * 58.0) * 0.16) * 0.78
        }
        37, 38, 40 -> {
            val head = sin(2.0 * PI * (185.0 * time + 18.0 * (1.0 - exp(-24.0 * time))))
            if (brushKit) {
                (highNoise * exp(-time * 5.0) * 0.30 + head * exp(-time * 14.0) * 0.12)
            } else {
                (highNoise * exp(-time * 14.0) * 0.42 + head * exp(-time * 19.0) * 0.24)
            }
        }
        39 -> highNoise * exp(-time * if (brushKit) 9.0 else 15.0) * 0.42
        41, 43, 45, 47, 48, 50 -> {
            val startHz = 220.0 * 2.0.pow((midiPitch - 47) / 12.0)
            val endHz = startHz * 0.68
            val sweep = 16.0
            val phase = 2.0 * PI * (endHz * time + (startHz - endHz) * (1.0 - exp(-sweep * time)) / sweep)
            (sin(phase) * exp(-time * 9.0) + noise * exp(-time * 42.0) * 0.08) * 0.62
        }
        42, 44, 46 -> {
            val decay = when (midiPitch) { 46 -> 7.0; 44 -> 30.0; else -> 42.0 }
            val metallic = sin(2.0 * PI * 2_530.0 * time) * 0.18 +
                sin(2.0 * PI * 3_721.0 * time) * 0.14 + sin(2.0 * PI * 5_113.0 * time) * 0.10
            (highNoise * 0.42 + metallic * if (brushKit) 0.45 else 1.0) * exp(-time * decay) * 0.68
        }
        49, 51, 52, 53, 55, 57, 59 -> {
            val decay = if (midiPitch == 49 || midiPitch == 57) 3.8 else 5.6
            val metallic = sin(2.0 * PI * 2_130.0 * time) * 0.16 +
                sin(2.0 * PI * 2_987.0 * time) * 0.14 +
                sin(2.0 * PI * 4_129.0 * time) * 0.12 +
                sin(2.0 * PI * 5_381.0 * time) * 0.10
            (highNoise * 0.50 + metallic * if (brushKit) 0.42 else 1.0) * exp(-time * decay) * 0.55
        }
        else -> highNoise * exp(-time * 12.0) * 0.32
    }.coerceIn(-1.0, 1.0)
}

private fun percussionNoise(sampleFrame: Int, midiPitch: Int, kitProgram: Int): Double {
    var value = sampleFrame * 0x45d9f3b xor (midiPitch shl 16) xor (kitProgram shl 27)
    value = (value xor (value ushr 16)) * 0x45d9f3b
    value = (value xor (value ushr 16)) * 0x45d9f3b
    value = value xor (value ushr 16)
    return value.toDouble() / Int.MAX_VALUE.toDouble()
}
