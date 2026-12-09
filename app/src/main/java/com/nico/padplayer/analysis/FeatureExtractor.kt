package com.nico.padplayer.analysis

import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.roundToInt

/** O que a análise precisa da música: a curva de ataques (para o BPM) e as notas somadas (para o tom). */
class Features(
    /** Força dos ataques, um valor a cada [FeatureExtractor.HOP] amostras. */
    val onset: FloatArray,
    /** Valores de [onset] por segundo. */
    val frameRate: Double,
    /** Peso de cada nota (0 = Dó … 11 = Si), somado na música toda. */
    val chroma: DoubleArray,
)

/**
 * Recebe o áudio em mono, amostra por amostra, e calcula as [Features] sem guardar a música inteira.
 * [sampleRate] deve ficar perto de 11 kHz: as notas e os ataques que interessam cabem aí.
 */
class FeatureExtractor(private val sampleRate: Double) {
    companion object {
        const val ONSET_N = 1024
        const val HOP = 128
        const val CHROMA_N = 4096
        const val CHROMA_HOP = 2048

        /**
         * O valor k de [onset] marca um ataque que soa por volta de k + isto (em valores): cada valor olha as
         * [ONSET_N] amostras a partir de k·[HOP], e o ataque pesa mais perto do meio da janela.
         * Medido com áudio sintético (BeatGridTest).
         */
        const val ONSET_DELAY_FRAMES = 6.5

        /** Faixa das notas consideradas no tom: abaixo disso a FFT não separa as notas. */
        const val CHROMA_MIN_HZ = 80.0
        const val CHROMA_MAX_HZ = 2_000.0

        /** Trechos mais baixos que isso (quase silêncio) não contam no tom. */
        private const val SILENCE = 1e-3
    }

    private val ring = FloatArray(CHROMA_N)
    private var count = 0L

    private val onsetFft = Fft(ONSET_N)
    private val chromaFft = Fft(CHROMA_N)
    private val frame = FloatArray(CHROMA_N)
    private val mags = FloatArray(CHROMA_N / 2 + 1)
    private val prevLog = FloatArray(ONSET_N / 2 + 1)
    private var hasPrev = false

    private var onset = FloatArray(4096)
    private var onsetSize = 0
    private val chroma = DoubleArray(12)
    private val frameChroma = DoubleArray(12)

    /** Nota (0..11) de cada bin da FFT do tom, ou -1 fora da faixa. */
    private val binClass = IntArray(CHROMA_N / 2 + 1) { bin ->
        val hz = bin * sampleRate / CHROMA_N
        if (hz < CHROMA_MIN_HZ || hz > CHROMA_MAX_HZ) -1
        else Math.floorMod((12 * log2(hz / 440.0)).roundToInt() + 9, 12)
    }

    fun feed(sample: Float) {
        ring[(count % CHROMA_N).toInt()] = sample
        count++
        if (count >= ONSET_N && count % HOP == 0L) onsetFrame()
        if (count >= CHROMA_N && count % CHROMA_HOP == 0L) chromaFrame()
    }

    fun result() = Features(onset.copyOf(onsetSize), sampleRate / HOP, chroma.copyOf())

    /** Copia as últimas [n] amostras, já com a janela. */
    private fun window(fft: Fft) {
        val n = fft.n
        val start = count - n
        for (i in 0 until n) frame[i] = ring[((start + i) % CHROMA_N).toInt()] * fft.hann[i]
    }

    /** Fluxo espectral: quanto o espectro cresceu desde o trecho anterior. */
    private fun onsetFrame() {
        window(onsetFft)
        onsetFft.magnitudes(frame, mags)
        var flux = 0f
        for (i in 0..ONSET_N / 2) {
            val l = ln(1f + 100f * mags[i])
            if (hasPrev && l > prevLog[i]) flux += l - prevLog[i]
            prevLog[i] = l
        }
        hasPrev = true
        if (onsetSize == onset.size) onset = onset.copyOf(onset.size * 2)
        onset[onsetSize++] = flux
    }

    /** Soma os picos do espectro na nota de cada um; cada trecho pesa igual, alto ou baixo. */
    private fun chromaFrame() {
        window(chromaFft)
        chromaFft.magnitudes(frame, mags)
        frameChroma.fill(0.0)
        var total = 0.0
        for (i in 1 until CHROMA_N / 2) {
            val c = binClass[i]
            val m = mags[i]
            if (c < 0 || m <= mags[i - 1] || m < mags[i + 1]) continue
            frameChroma[c] += m.toDouble()
            total += m
        }
        if (total < SILENCE * CHROMA_N) return
        for (c in 0 until 12) chroma[c] += frameChroma[c] / total
    }
}
