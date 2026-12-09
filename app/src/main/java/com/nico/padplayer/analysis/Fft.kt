package com.nico.padplayer.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** FFT radix-2 de tamanho fixo ([n] potência de 2), só para a magnitude de um sinal real. */
class Fft(val n: Int) {
    init {
        require(n >= 2 && n and (n - 1) == 0) { "Tamanho precisa ser potência de 2" }
    }

    private val cosT = DoubleArray(n / 2) { cos(-2 * PI * it / n) }
    private val sinT = DoubleArray(n / 2) { sin(-2 * PI * it / n) }
    private val bitRev = IntArray(n).also { rev ->
        val bits = Integer.numberOfTrailingZeros(n)
        for (i in 0 until n) rev[i] = Integer.reverse(i) ushr (32 - bits)
    }
    private val re = DoubleArray(n)
    private val im = DoubleArray(n)

    /** Janela de Hann, para multiplicar o trecho antes da FFT. */
    val hann = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / n)).toFloat() }

    /** Magnitude dos bins 0..n/2 de [input] (n amostras) em [out] (n/2 + 1 valores). */
    fun magnitudes(input: FloatArray, out: FloatArray) {
        for (i in 0 until n) {
            re[bitRev[i]] = input[i].toDouble()
            im[bitRev[i]] = 0.0
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var start = 0
            while (start < n) {
                var k = 0
                for (j in start until start + half) {
                    val c = cosT[k]
                    val s = sinT[k]
                    val l = j + half
                    val tr = re[l] * c - im[l] * s
                    val ti = re[l] * s + im[l] * c
                    re[l] = re[j] - tr
                    im[l] = im[j] - ti
                    re[j] += tr
                    im[j] += ti
                    k += step
                }
                start += size
            }
            size *= 2
        }
        for (i in 0..n / 2) out[i] = sqrt(re[i] * re[i] + im[i] * im[i]).toFloat()
    }
}
