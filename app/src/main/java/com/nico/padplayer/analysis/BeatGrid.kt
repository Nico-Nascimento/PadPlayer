package com.nico.padplayer.analysis

/**
 * Onde caem as batidas: ajusta o BPM detectado e acha a primeira batida, para o click acompanhar a música
 * do começo ao fim. Procura o andamento e a posição em que a grade de batidas passa pelos ataques mais fortes
 * da música inteira: um BPM um pouco errado faria o click escorregar ao longo da música.
 */
object BeatGrid {
    /** BPM refinado e o ponto da primeira batida, de 0 até o intervalo entre batidas. */
    data class Grid(val bpm: Double, val offsetMs: Double)

    /** Quanto o BPM refinado pode se afastar do detectado (fração). */
    private const val TEMPO_RANGE = 0.004

    /** Passos da busca: grosso, depois fino em volta do melhor. */
    private const val COARSE_TEMPO_STEPS = 20
    private const val FINE_TEMPO_STEPS = 10
    private const val COARSE_PHASE_STEP = 0.5
    private const val FINE_PHASE_STEP = 0.05

    /**
     * [onset] e [frameRate] como em [Features]; [delayFrames] é a diferença entre um valor da curva e o
     * momento em que o ataque soa. null se não der para ajustar.
     */
    fun fit(
        onset: FloatArray,
        frameRate: Double,
        bpm: Double,
        delayFrames: Double = FeatureExtractor.ONSET_DELAY_FRAMES,
    ): Grid? {
        val n = onset.size
        val lag0 = 60 * frameRate / bpm
        if (n < 4 * lag0 || lag0 < 2) return null

        // Suavizada (a grade cai entre dois valores) e sem a média: só os ataques acima do normal contam
        val mean = onset.average()
        val x = DoubleArray(n) { i ->
            val a = onset[(i - 1).coerceAtLeast(0)]
            val b = onset[i]
            val c = onset[(i + 1).coerceAtMost(n - 1)]
            0.25 * a + 0.5 * b + 0.25 * c - mean
        }

        fun score(lag: Double, phase: Double): Double {
            var sum = 0.0
            var count = 0
            var t = phase
            while (t < n - 1) {
                val i = t.toInt()
                val f = t - i
                sum += x[i] * (1 - f) + x[i + 1] * f
                count++
                t += lag
            }
            return if (count == 0) Double.NEGATIVE_INFINITY else sum / count
        }

        var bestLag = lag0
        var bestPhase = 0.0
        var best = Double.NEGATIVE_INFINITY

        // Grosso: andamentos em volta do detectado, todas as posições dentro de uma batida
        val coarseStep = lag0 * TEMPO_RANGE / COARSE_TEMPO_STEPS
        for (k in -COARSE_TEMPO_STEPS..COARSE_TEMPO_STEPS) {
            val lag = lag0 + k * coarseStep
            var phase = 0.0
            while (phase < lag) {
                val s = score(lag, phase)
                if (s > best) {
                    best = s; bestLag = lag; bestPhase = phase
                }
                phase += COARSE_PHASE_STEP
            }
        }

        // Fino: perto do melhor
        val lagC = bestLag
        val phaseC = bestPhase
        val fineStep = coarseStep / FINE_TEMPO_STEPS
        for (k in -FINE_TEMPO_STEPS..FINE_TEMPO_STEPS) {
            val lag = lagC + k * fineStep
            var phase = phaseC - COARSE_PHASE_STEP
            while (phase <= phaseC + COARSE_PHASE_STEP) {
                if (phase >= 0) {
                    val s = score(lag, phase)
                    if (s > best) {
                        best = s; bestLag = lag; bestPhase = phase
                    }
                }
                phase += FINE_PHASE_STEP
            }
        }
        if (best <= 0) return null

        val periodMs = 1000 * bestLag / frameRate
        val offsetMs = mod(1000 * (bestPhase + delayFrames) / frameRate, periodMs)
        return Grid(60 * frameRate / bestLag, offsetMs)
    }

    private fun mod(a: Double, m: Double): Double = ((a % m) + m) % m
}
