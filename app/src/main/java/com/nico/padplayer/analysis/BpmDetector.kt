package com.nico.padplayer.analysis

import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.roundToInt

/** Acha o BPM pela autocorrelação da curva de ataques: o intervalo que mais se repete é a batida. */
object BpmDetector {
    const val MIN_BPM = 50.0
    const val MAX_BPM = 220.0

    /** Andamento mais provável quando a curva aponta para o dobro e a metade quase igual. */
    private const val PRIOR_BPM = 120.0

    /** Menos que isso de música não dá para medir. */
    const val MIN_SECONDS = 8.0

    /** Repetição mais fraca que isso (pad, fala, silêncio): sem pulso claro. */
    const val MIN_PULSE = 0.05

    /**
     * Ataques que variam menos que isso (desvio padrão da curva) não são batida: um pad tem
     * só as ondulações das notas, perto de 2; uma bateria baixa passa de 100.
     */
    const val MIN_ONSET_SD = 10.0

    /** BPM, ou null se a música for curta demais ou não tiver um pulso claro. */
    fun detect(onset: FloatArray, frameRate: Double): Double? {
        val n = onset.size
        if (n < MIN_SECONDS * frameRate) return null
        val mean = onset.average()
        val x = DoubleArray(n) { onset[it] - mean }
        val zero = ac(x, 0)
        if (zero < MIN_ONSET_SD * MIN_ONSET_SD) return null

        val minLag = (60 * frameRate / MAX_BPM).toInt().coerceAtLeast(1)
        val maxLag = (60 * frameRate / MIN_BPM).roundToInt().coerceAtMost(n / 2)
        if (maxLag <= minLag + 1) return null

        var best = -1
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            val a = ac(x, lag)
            // Só picos: um intervalo vizinho de um pico maior não é batida
            if (a <= ac(x, lag - 1) || a < ac(x, lag + 1)) continue
            val octaves = log2(60 * frameRate / lag / PRIOR_BPM)
            val score = a * exp(-0.5 * octaves * octaves)
            if (score > bestScore) {
                bestScore = score
                best = lag
            }
        }
        if (best < 0 || ac(x, best) / zero < MIN_PULSE) return null

        // Mede o mesmo pico em 2, 4 e 8 batidas: o erro de arredondamento cai na mesma proporção
        var lag = peak(x, best.toDouble(), 1) ?: best.toDouble()
        for (k in intArrayOf(2, 4, 8)) {
            if ((lag * k).roundToInt() + k + 1 >= n / 2) break
            val p = peak(x, lag * k, k) ?: break
            lag = p / k
        }
        return 60 * frameRate / lag
    }

    /** Posição exata (interpolada) do maior pico perto de [around], até [radius] para cada lado. */
    private fun peak(x: DoubleArray, around: Double, radius: Int): Double? {
        val center = around.roundToInt()
        var m = -1
        for (lag in (center - radius).coerceAtLeast(1)..center + radius) {
            if (lag + 1 >= x.size) break
            if (m < 0 || ac(x, lag) > ac(x, m)) m = lag
        }
        if (m < 1) return null
        val a = ac(x, m - 1)
        val b = ac(x, m)
        val c = ac(x, m + 1)
        if (b <= 0) return null
        val d = a - 2 * b + c
        val shift = if (d < 0) (0.5 * (a - c) / d).coerceIn(-0.5, 0.5) else 0.0
        return m + shift
    }

    /** Autocorrelação média em [lag]. */
    private fun ac(x: DoubleArray, lag: Int): Double {
        val n = x.size - lag
        if (n <= 0) return 0.0
        var sum = 0.0
        for (i in 0 until n) sum += x[i] * x[i + lag]
        return sum / n
    }

    /** O BPM dobrado ou pela metade, quando a detecção pegou o dobro ou a metade da batida. */
    fun times(bpm: Double, factor: Double): Double = (bpm * factor).coerceIn(MIN_ALLOWED, MAX_ALLOWED)

    /** Limites do BPM corrigido com ×2 e ÷2 ou digitado. */
    const val MIN_ALLOWED = 25.0
    const val MAX_ALLOWED = 440.0
}
