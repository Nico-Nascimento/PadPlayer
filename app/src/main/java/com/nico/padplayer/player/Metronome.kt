package com.nico.padplayer.player

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Regras do click e da contagem: o som do click e onde caem as batidas. Sem Android, testadas no PC. */
object Metronome {
    /** Duração de um click. */
    const val CLICK_MS = 30

    /** Tom do click; o primeiro da contagem é mais agudo. */
    const val CLICK_HZ = 1_500.0
    const val ACCENT_HZ = 2_250.0

    /** Subida do click: sem ela o começo estala. */
    private const val ATTACK_MS = 1.0

    /** Quanto o click demora para sumir. */
    private const val DECAY_MS = 7.0

    val COUNT_IN_CHOICES = listOf(2, 3, 4, 6, 8)
    const val DEFAULT_COUNT_IN = 4

    /** Volume do click em relação à música (0 a 1). */
    const val DEFAULT_GAIN = 0.5f

    /** Onde sai o click. Separado, a música sai em mono do outro lado. */
    enum class Output(val label: String) {
        BOTH("Junto com a música"),
        LEFT("Click na esquerda"),
        RIGHT("Click na direita"),
    }

    /** Som de um click a [rate] Hz, de −1 a 1. */
    fun clickWave(rate: Int, accent: Boolean = false): FloatArray {
        val n = rate * CLICK_MS / 1000
        val hz = if (accent) ACCENT_HZ else CLICK_HZ
        return FloatArray(n) { i ->
            val ms = 1000.0 * i / rate
            val env = min(1.0, ms / ATTACK_MS) * exp(-ms / DECAY_MS)
            (sin(2 * PI * hz * i / rate) * env).toFloat()
        }
    }

    fun periodMs(bpm: Double): Double = 60_000.0 / bpm

    /** A primeira batida da música: [beatMs] trazido para dentro do primeiro intervalo. */
    fun firstBeatMs(bpm: Double, beatMs: Double): Double {
        val p = periodMs(bpm)
        return ((beatMs % p) + p) % p
    }

    /**
     * Quantas amostras depois da última batida está a amostra [frame] da música (a [rate] Hz),
     * ou −1 antes da primeira batida.
     */
    fun framesSinceBeat(frame: Long, rate: Int, bpm: Double, beatMs: Double): Long {
        val period = rate * 60.0 / bpm
        val first = firstBeatMs(bpm, beatMs) * rate / 1000
        val since = frame - first
        if (since < 0) return -1
        return (since % period).toLong()
    }

    /**
     * Na contagem, quando a música deve começar, em ms de tempo real desde o primeiro click:
     * a batida depois do último click cai na primeira batida da música. [speed] é a velocidade (1 = normal).
     */
    fun countInStartMs(bpm: Double, beatMs: Double, beats: Int, speed: Float): Double =
        (beats * periodMs(bpm) - firstBeatMs(bpm, beatMs)) / speed

    /** Intervalo entre os clicks da contagem, em tempo real. */
    fun countInPeriodMs(bpm: Double, speed: Float): Double = periodMs(bpm) / speed

    /** Soma o click a uma amostra de 16 bits sem estourar. */
    fun mix(sample: Int, click: Float): Short =
        (sample + click * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
}
