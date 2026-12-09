package com.nico.padplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MetronomeTest {

    @Test
    fun `click comeca em silencio e some no fim`() {
        val w = Metronome.clickWave(48_000)
        assertEquals(48_000 * Metronome.CLICK_MS / 1000, w.size)
        assertEquals(0f, w[0], 0f)
        assertTrue(w.all { abs(it) <= 1f })
        assertTrue(w.maxOf { abs(it) } > 0.5f)
        // No fim já quase não soa: não há corte audível
        assertTrue(abs(w.last()) < 0.02f)
    }

    @Test
    fun `batidas a partir da primeira`() {
        val rate = 1000 // 1 amostra = 1 ms
        // 120 BPM = 500 ms; batida informada em 1250 ms → primeira em 250 ms
        assertEquals(250.0, Metronome.firstBeatMs(120.0, 1250.0), 1e-9)
        assertEquals(-1L, Metronome.framesSinceBeat(249, rate, 120.0, 1250.0))
        assertEquals(0L, Metronome.framesSinceBeat(250, rate, 120.0, 1250.0))
        assertEquals(10L, Metronome.framesSinceBeat(760, rate, 120.0, 1250.0))
        assertEquals(499L, Metronome.framesSinceBeat(749, rate, 120.0, 1250.0))
        // Em 3 minutos, sem erro acumulado
        assertEquals(0L, Metronome.framesSinceBeat(250L + 360 * 500, rate, 120.0, 1250.0))
        // Batida negativa (ajuste para trás) volta para dentro do intervalo
        assertEquals(480.0, Metronome.firstBeatMs(120.0, -20.0), 1e-9)
    }

    @Test
    fun `contagem termina na primeira batida da musica`() {
        // 4 batidas a 120 BPM (500 ms), primeira batida da música em 100 ms:
        // clicks em 0, 500, 1000, 1500; a música começa em 1900 para a batida cair em 2000
        assertEquals(1900.0, Metronome.countInStartMs(120.0, 100.0, 4, 1f), 1e-9)
        // A 50%, tudo leva o dobro do tempo
        assertEquals(3800.0, Metronome.countInStartMs(120.0, 100.0, 4, 0.5f), 1e-9)
        assertEquals(1000.0, Metronome.countInPeriodMs(120.0, 0.5f), 1e-9)
        // A música sempre começa depois do último click
        assertTrue(Metronome.countInStartMs(120.0, 499.0, 4, 1f) > 3 * 500)
    }

    @Test
    fun `soma sem estourar`() {
        assertEquals(Short.MAX_VALUE, Metronome.mix(32_000, 1f))
        assertEquals(Short.MIN_VALUE, Metronome.mix(-32_000, -1f))
        assertEquals(100.toShort(), Metronome.mix(100, 0f))
    }
}
