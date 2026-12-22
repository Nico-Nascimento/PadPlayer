package com.nico.padplayer.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class EqProcessorTest {

    @After
    fun reset() {
        Equalizer.resetForTest()
        Click.setEnabled(false)
    }

    private fun processor(rate: Int, channels: Int, fixed: List<Int>? = null, protect: Boolean = false): EqProcessor {
        val p = EqProcessor(fixed, protect)
        val out = p.configure(AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        assertEquals(channels, out.channelCount)
        p.flush()
        return p
    }

    /** Passa um pedaço e devolve a saída; confere que tudo foi consumido e que sai o mesmo tamanho. */
    private fun feed(p: androidx.media3.common.audio.AudioProcessor, pcm: ShortArray): ShortArray {
        val buf = ByteBuffer.allocateDirect(pcm.size * 2).order(ByteOrder.nativeOrder())
        pcm.forEach { buf.putShort(it) }
        buf.flip()
        p.queueInput(buf)
        assertEquals(0, buf.remaining())
        val out = p.output
        return ShortArray(out.remaining() / 2) { out.short }
    }

    /** Passa a música toda em pedaços de [chunk] amostras por canal; [before] roda antes de cada pedaço. */
    private fun run(
        p: EqProcessor,
        pcm: ShortArray,
        channels: Int,
        chunk: Int = 1024,
        before: (Int) -> Unit = {},
    ): ShortArray {
        val out = ShortArray(pcm.size)
        var at = 0
        var k = 0
        while (at < pcm.size) {
            val n = minOf(chunk * channels, pcm.size - at)
            before(k++)
            val o = feed(p, pcm.copyOfRange(at, at + n))
            assertEquals(n, o.size)
            o.copyInto(out, at)
            at += n
        }
        return out
    }

    @Test
    fun `pedaco vazio antes do primeiro som nao derruba o player`() {
        // O pipeline do ExoPlayer passa o EMPTY_BUFFER quando não há entrada; o buffer de saída do
        // processador ainda é esse mesmo objeto antes do primeiro pedaço: put nele mesmo lançava exceção
        for (fixed in listOf(null, listOf(5, 5, 4, 2, 0, 0, 0, 0, 0, 0))) {
            val p = processor(44_100, 2, fixed)
            p.queueInput(androidx.media3.common.audio.AudioProcessor.EMPTY_BUFFER)
            assertEquals(0, p.output.remaining())
            assertEquals(4, feed(p, shortArrayOf(1, 2, 3, 4)).size)
        }
    }

    private fun tone(hz: Double, rate: Int, seconds: Double, channels: Int = 1, amp: Double = 3000.0): ShortArray {
        val frames = (rate * seconds).toInt()
        // Entrada suave nos primeiros 20 ms, como numa música
        val fade = rate / 50
        return ShortArray(frames * channels) {
            val i = it / channels
            val env = if (i < fade) i.toDouble() / fade else 1.0
            (amp * env * sin(2 * PI * hz * i / rate)).toInt().toShort()
        }
    }

    private fun rmsDb(pcm: ShortArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += pcm[i].toDouble() * pcm[i]
        return 20 * log10(sqrt(sum / (to - from)))
    }

    private fun maxStep(pcm: ShortArray, from: Int = 1): Int =
        (from until pcm.size).maxOf { abs(pcm[it] - pcm[it - 1]) }

    private val bass = EqRules.builtIn("bass")!!.gains
    private val treble = EqRules.builtIn("treble")!!.gains

    @Test
    fun `reforco de 6 dB numa faixa sai 6 dB acima`() {
        val rate = 48_000
        val gains = MutableList(10) { 0 }.also { it[1] = 6 }
        val low = run(processor(rate, 1, gains), tone(62.0, rate, 1.0), 1)
        val mid = run(processor(rate, 1, gains), tone(1000.0, rate, 1.0), 1)
        val a = rate / 2
        assertEquals(6.0, rmsDb(low, a, rate) - rmsDb(mid, a, rate), 0.5)
    }

    @Test
    fun `plano e desligado devolvem os mesmos bytes`() {
        val rate = 44_100
        for (channels in 1..2) {
            val x = tone(440.0, rate, 0.5, channels)
            assertArrayEquals(x, run(processor(rate, channels), x, channels))
            assertArrayEquals(x, run(processor(rate, channels, EqRules.FLAT_GAINS), x, channels))
            // Ganhos escolhidos, mas desligado
            Equalizer.select("rock")
            assertArrayEquals(x, run(processor(rate, channels), x, channels))
            Equalizer.resetForTest()
        }
    }

    @Test
    fun `depois de desligar, volta a copiar o som`() {
        val rate = 48_000
        Equalizer.setEnabled(true)
        Equalizer.select("rock")
        val p = processor(rate, 2)
        val x = tone(300.0, rate, 2.0, 2)
        val y = run(p, x, 2) { k -> if (k == 10) Equalizer.setEnabled(false) }
        // Desligado no pedaço 10 (~0,2 s); passagem de 0,2 s e cauda de 0,3 s: daqui para a frente é cópia
        val from = 2 * rate
        assertArrayEquals(x.copyOfRange(from, x.size), y.copyOfRange(from, y.size))
    }

    @Test
    fun `com evitar distorcao, nenhum tom no volume maximo passa do limite`() {
        // O plano devolve a entrada como veio (teste da transparência)
        val curves = EqRules.BUILT_IN.map { it.gains }.filter { g -> g.any { it != 0 } } + listOf(List(10) { 12 })
        for (rate in listOf(44_100, 48_000)) {
            for (gains in curves) {
                val p = processor(rate, 1, gains, protect = true)
                var f = 20.0
                while (f <= 20_000) {
                    if (f < rate / 2.0) {
                        p.discontinuity()
                        val y = run(p, tone(f, rate, 0.3, amp = 32767.0), 1)
                        val peak = y.maxOf { abs(it.toInt()) }
                        assertTrue("$gains a $f Hz, $rate: $peak", peak < Short.MAX_VALUE)
                    }
                    f *= 2.0.pow(1.0 / 6)
                }
            }
        }
    }

    @Test
    fun `mudar a curva, ligar, desligar e o flush interno nao estalam`() {
        val rate = 48_000
        val x = tone(200.0, rate, 3.0, 2, amp = 8000.0)
        val p = processor(rate, 2)
        Equalizer.select("rock")
        // Com o volume compensado: sem ele, o reforço aumenta o sinal de verdade e o salto medido não é estalo
        Equalizer.setProtect(true)
        val y = run(p, x, 2) { k ->
            when (k) {
                10 -> Equalizer.setEnabled(true)
                30 -> Equalizer.setGain(0, 12)
                50 -> { List(10) { it }.forEach { Equalizer.setGain(it, 12) } }
                70 -> p.flush() // tom ou velocidade mudando: o mesmo formato
                90 -> Equalizer.setEnabled(false)
                110 -> Equalizer.setEnabled(true)
            }
        }
        // Estéreo: compara o canal esquerdo
        val left = ShortArray(y.size / 2) { y[2 * it] }
        val inLeft = ShortArray(x.size / 2) { x[2 * it] }
        val limit = maxStep(inLeft) * 1.5
        assertTrue("salto ${maxStep(left)} > $limit", maxStep(left) <= limit)
    }

    @Test
    fun `deck que ficou parado sai igual a um novo depois da descontinuidade`() {
        val rate = 44_100
        Equalizer.setEnabled(true)
        Equalizer.select("bass")
        val old = processor(rate, 2)
        run(old, tone(80.0, rate, 0.5, 2), 2)
        // Mexeu no equalizador com o deck parado; depois, música nova neste deck
        Equalizer.select("treble")
        old.discontinuity()
        old.flush()
        val x = tone(5000.0, rate, 0.5, 2)
        val fresh = processor(rate, 2)
        assertArrayEquals(run(fresh, x, 2), run(old, x, 2))
    }

    @Test
    fun `mesmo nivel a 44,1 e 48 kHz`() {
        val gains = EqRules.builtIn("rock")!!.gains
        val a = run(processor(44_100, 1, gains), tone(1000.0, 44_100, 1.0), 1)
        val b = run(processor(48_000, 1, gains), tone(1000.0, 48_000, 1.0), 1)
        assertEquals(rmsDb(a, 22_050, 44_100), rmsDb(b, 24_000, 48_000), 0.2)
    }

    @Test
    fun `com curva fixa ja comeca no alvo, sem passagem`() {
        val rate = 48_000
        val y = run(processor(rate, 1, bass), tone(62.0, rate, 1.0), 1)
        // Depois da entrada suave, o nível dos primeiros 200 ms é o mesmo do fim
        assertEquals(rmsDb(y, rate * 3 / 4, rate), rmsDb(y, rate / 25, rate / 5), 0.3)
    }

    @Test
    fun `click fica de fora do equalizador e nas mesmas amostras`() {
        val rate = 48_000
        Equalizer.setEnabled(true)
        val music = tone(150.0, rate, 2.0, 2, amp = 3000.0)
        val mix = ClickProcessor.Mix(0.3f, Metronome.Output.BOTH)
        val grid = ClickProcessor.Grid(120.0, 100.0)
        fun clicker() = ClickProcessor(mix).also {
            it.configure(AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
            it.flush()
            it.grid = grid
            it.markInput(0)
        }

        val eq1 = processor(rate, 2)
        val eq2 = processor(rate, 2)
        val click1 = clicker()
        val chain = ShortArray(music.size)
        val onlyEq = ShortArray(music.size)
        val chunk = 1024 * 2
        var at = 0
        var k = 0
        while (at < music.size) {
            // Uma passagem no meio da música
            if (k == 20) Equalizer.select("bass")
            if (k == 40) Equalizer.select("v")
            val piece = music.copyOfRange(at, minOf(at + chunk, music.size))
            feed(click1, feed(eq1, piece)).copyInto(chain, at)
            feed(eq2, piece).copyInto(onlyEq, at)
            at += piece.size
            k++
        }
        val clickAlone = feed(clicker(), ShortArray(music.size))
        for (i in music.indices) {
            val d = chain[i] - onlyEq[i]
            assertTrue("amostra $i: ${d} e ${clickAlone[i]}", abs(d - clickAlone[i]) <= 1)
        }
        assertTrue(clickAlone.any { abs(it.toInt()) > 1000 })
    }

    private fun Double.pow(e: Double) = Math.pow(this, e)
}
