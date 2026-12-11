package com.nico.padplayer.trim

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.nico.padplayer.player.ClickProcessor
import com.nico.padplayer.player.EqProcessor
import com.nico.padplayer.player.EqRules
import com.nico.padplayer.player.Metronome
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class SongEffectsTest {
    private val rate = 44_100

    /** Passa a música em pedaços do tamanho que o MP3 decodifica, como o AudioTrimmer faz. */
    private fun render(effects: SongEffects, pcm: ShortArray, channels: Int): ShortArray {
        val out = ArrayList<Short>()
        fun take(b: ByteBuffer?) {
            val s = b?.asShortBuffer() ?: return
            while (s.hasRemaining()) out += s.get()
        }
        val chunk = 1152 * channels
        for (from in pcm.indices step chunk) {
            val n = minOf(chunk, pcm.size - from)
            val buf = ByteBuffer.allocate(n * 2).order(ByteOrder.nativeOrder())
            for (i in from until from + n) buf.putShort(pcm[i])
            buf.flip()
            take(effects.process(buf))
        }
        take(effects.finish())
        return out.toShortArray()
    }

    private fun sine(hz: Double, seconds: Double) = ShortArray((rate * seconds).toInt()) {
        (10_000 * sin(2 * PI * hz * it / rate)).toInt().toShort()
    }

    /** Frequência pelas subidas pelo zero, longe das pontas. */
    private fun frequency(pcm: ShortArray): Double {
        val a = pcm.size / 4
        val b = pcm.size * 3 / 4
        val crossings = (a until b).count { pcm[it] < 0 && pcm[it + 1] >= 0 }
        return crossings * rate.toDouble() / (b - a)
    }

    @Test
    fun `velocidade muda a duracao e mantem o tom`() {
        for (speed in listOf(50, 90, 150)) {
            val fx = SongEffects(0, speed)
            assertEquals(1, fx.configure(rate, 1))
            val out = render(fx, sine(440.0, 4.0), 1)
            val expected = rate * 4.0 * 100 / speed
            assertEquals("duração a $speed%", expected, out.size.toDouble(), expected * 0.01)
            assertEquals("tom a $speed%", 440.0, frequency(out), 440 * 0.01)
        }
    }

    @Test
    fun `tom muda a frequencia e mantem a duracao`() {
        for ((semitones, hz) in listOf(2 to 493.88, -5 to 329.63)) {
            val fx = SongEffects(semitones, 100)
            fx.configure(rate, 1)
            val out = render(fx, sine(440.0, 4.0), 1)
            assertEquals("duração em $semitones", rate * 4.0, out.size.toDouble(), rate * 0.04)
            assertEquals("tom em $semitones", hz, frequency(out), hz * 0.01)
        }
    }

    @Test
    fun `estereo continua estereo, cada canal do seu lado`() {
        val fx = SongEffects(3, 90)
        assertEquals(2, fx.configure(rate, 2))
        val mono = sine(440.0, 2.0)
        val out = render(fx, ShortArray(mono.size * 2) { if (it % 2 == 0) mono[it / 2] else 0 }, 2)
        assertEquals(0, out.size % 2)
        assertTrue(out.indices.filter { it % 2 == 1 }.all { out[it] == 0.toShort() })
        assertTrue(out.indices.filter { it % 2 == 0 }.maxOf { abs(out[it].toInt()) } > 5000)
    }

    @Test
    fun `sem mudanca, a musica passa igual`() {
        val fx = SongEffects(0, 100)
        assertEquals(1, fx.configure(rate, 1))
        val pcm = sine(440.0, 0.5)
        assertArrayEquals(pcm, render(fx, pcm, 1))
    }

    @Test
    fun `click entra nas batidas e segue a velocidade`() {
        // 120 BPM com a primeira batida em 100 ms; a 50%, as batidas caem em 200, 1200, 2200 ms…
        fun effects(speed: Int) = SongEffects(
            0, speed,
            SongEffects.Click(ClickProcessor.Grid(120.0, 100.0), ClickProcessor.Mix(1f, Metronome.Output.BOTH)),
        )
        fun loudAt(out: ShortArray, fromMs: Int, toMs: Int) =
            (rate * fromMs / 1000 until rate * toMs / 1000).maxOf { abs(out[2 * it].toInt()) }

        val normal = effects(100)
        // Mono vira estéreo para o click poder sair de um lado só
        assertEquals(2, normal.configure(rate, 1))
        val a = render(normal, ShortArray(rate * 3), 1)
        assertEquals(rate * 3 * 2, a.size)
        for (beat in listOf(100, 600, 1100, 2600)) {
            assertEquals(0, loudAt(a, beat - 50, beat))
            assertTrue(loudAt(a, beat, beat + 10) > 5000)
        }

        val slow = effects(50)
        slow.configure(rate, 1)
        val b = render(slow, ShortArray(rate * 3), 1)
        for (beat in listOf(200, 1200, 2200, 5200)) {
            assertTrue("silêncio antes de $beat", loudAt(b, maxOf(0, beat - 400), beat - 60) < 500)
            assertTrue("click em $beat", loudAt(b, beat - 40, beat + 60) > 2000)
        }
    }

    @Test
    fun `nome e resumo da faixa exportada`() {
        assertEquals("Música (Tom +2, Vel. 90%)", exportName("Música", 2, 90, click = false))
        assertEquals("Música (Tom -1, Click)", exportName("Música", -1, 100, click = true))
        assertEquals("Música", exportName("Música", 0, 100, click = false))
        assertTrue(exportChanges(0, 100, click = false).isEmpty())
        assertEquals("Música (Tom +2, Click, EQ)", exportName("Música", 2, 100, click = true, eq = true))
        // Só o equalizador já basta para exportar
        assertEquals(listOf("EQ"), exportChanges(0, 100, click = false, eq = true))
    }

    private val bass = EqRules.builtIn("bass")!!.gains

    @Test
    fun `equalizador na exportacao soa como o processador sozinho`() {
        val pcm = sine(80.0, 1.0)
        val fx = SongEffects(0, 100, eq = bass)
        assertEquals(1, fx.configure(rate, 1))
        val expected = EqProcessor(fixed = bass).let { p ->
            p.configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))
            p.flush()
            val buf = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.nativeOrder())
            pcm.forEach { buf.putShort(it) }
            buf.flip()
            p.queueInput(buf)
            val o = p.output.asShortBuffer()
            ShortArray(o.remaining()) { o.get() }
        }
        assertArrayEquals(expected, render(fx, pcm, 1))
    }

    @Test
    fun `com equalizador, o click sai igual`() {
        val click = SongEffects.Click(ClickProcessor.Grid(120.0, 100.0), ClickProcessor.Mix(0.3f, Metronome.Output.BOTH))
        val pcm = sine(100.0, 2.0).map { (it / 4).toShort() }.toShortArray()
        val withBoth = SongEffects(0, 100, click, bass).also { it.configure(rate, 1) }.let { render(it, pcm, 1) }
        val onlyEq = SongEffects(0, 100, eq = bass).also { it.configure(rate, 1) }.let { render(it, pcm, 1) }
        val onlyClick = SongEffects(0, 100, click).also { it.configure(rate, 1) }
            .let { render(it, ShortArray(pcm.size), 1) }
        for (i in withBoth.indices) {
            val d = withBoth[i] - onlyEq[i / 2]
            assertTrue("amostra $i", abs(d - onlyClick[i]) <= 1)
        }
    }
}
