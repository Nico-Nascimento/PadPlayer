package com.nico.padplayer.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class ClickProcessorTest {
    private val rate = 48_000

    @After
    fun reset() {
        Click.setEnabled(false)
    }

    private fun processor(channels: Int): ClickProcessor {
        val p = ClickProcessor()
        val out = p.configure(AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        assertEquals(2, out.channelCount)
        p.flush()
        // 120 BPM, primeira batida em 100 ms
        p.grid = ClickProcessor.Grid(120.0, 100.0)
        return p
    }

    /** Passa [frames] amostras com o valor [value] e devolve a saída (esquerda, direita intercaladas). */
    private fun run(p: ClickProcessor, channels: Int, frames: Int, value: Short = 1000): ShortArray {
        val buf = ByteBuffer.allocateDirect(frames * channels * 2).order(ByteOrder.nativeOrder())
        repeat(frames * channels) { buf.putShort(value) }
        buf.flip()
        p.queueInput(buf)
        assertEquals(0, buf.remaining())
        val out = p.output
        return ShortArray(out.remaining() / 2) { out.short }
    }

    private fun frameOf(ms: Int) = rate * ms / 1000

    @Test
    fun `desligado so copia, mono vira estereo`() {
        val p = processor(1)
        p.markInput(0)
        val out = run(p, 1, frameOf(1000))
        assertEquals(frameOf(1000) * 2, out.size)
        assertTrue(out.all { it == 1000.toShort() })
    }

    @Test
    fun `click nas batidas da musica`() {
        Click.setEnabled(true)
        val p = processor(2)
        p.markInput(0)
        val out = run(p, 2, frameOf(1000), value = 0)
        fun loud(fromMs: Int, toMs: Int) =
            (frameOf(fromMs) until frameOf(toMs)).maxOf { abs(out[2 * it].toInt()) }
        // Batidas em 100 e 600 ms
        assertEquals(0, loud(0, 100))
        assertTrue(loud(100, 100 + Metronome.CLICK_MS) > 5000)
        assertEquals(0, loud(100 + Metronome.CLICK_MS + 1, 600))
        assertTrue(loud(600, 600 + Metronome.CLICK_MS) > 5000)
    }

    @Test
    fun `segue o ponto da musica depois de um avanco`() {
        Click.setEnabled(true)
        val p = processor(2)
        // Avançou para 580 ms: a batida de 600 ms vem 20 ms depois
        p.flush()
        p.markInput(580_000)
        val out = run(p, 2, frameOf(100), value = 0)
        fun loud(fromMs: Int, toMs: Int) =
            (frameOf(fromMs) until frameOf(toMs)).maxOf { abs(out[2 * it].toInt()) }
        assertEquals(0, loud(0, 20))
        assertTrue(loud(20, 20 + Metronome.CLICK_MS) > 5000)
    }

    @Test
    fun `click de um lado e musica em mono do outro`() {
        Click.setEnabled(true)
        Click.applyOutput(Metronome.Output.LEFT)
        try {
            val p = processor(2)
            p.markInput(0)
            val out = run(p, 2, frameOf(90), value = 1000)
            // Antes da primeira batida: esquerda em silêncio, direita com a música
            assertTrue((0 until frameOf(90)).all { out[2 * it] == 0.toShort() && out[2 * it + 1] == 1000.toShort() })
        } finally {
            Click.applyOutput(Metronome.Output.BOTH)
        }
    }
}
