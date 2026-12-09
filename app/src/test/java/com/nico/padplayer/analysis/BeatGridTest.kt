package com.nico.padplayer.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class BeatGridTest {
    private val rate = 11025.0

    /** Bateria: ruído que some em 40 ms, a cada batida a partir de [startS], e um baixo contínuo. */
    private fun song(bpm: Double, startS: Double, seconds: Double, noise: Random = Random(3)): Features {
        val fx = FeatureExtractor(rate)
        val period = 60.0 / bpm
        val n = (seconds * rate).toInt()
        for (i in 0 until n) {
            val t = i / rate
            val drum = if (t < startS) 0.0 else (noise.nextDouble() * 2 - 1) * exp(-((t - startS) % period) / 0.04)
            fx.feed((0.5 * drum + 0.1 * sin(2 * PI * 110 * t)).toFloat())
        }
        return fx.result()
    }

    /** Distância entre dois pontos da grade, contando a volta (o fim de uma batida é o começo da outra). */
    private fun phaseError(a: Double, b: Double, periodMs: Double): Double {
        val d = abs(a - b) % periodMs
        return minOf(d, periodMs - d)
    }

    @Test
    fun `acha a primeira batida`() {
        for ((bpm, start) in listOf(120.0 to 0.3, 90.0 to 1.17, 140.0 to 0.05, 75.0 to 2.5)) {
            val f = song(bpm, start, 40.0)
            val detected = BpmDetector.detect(f.onset, f.frameRate)!!
            val g = BeatGrid.fit(f.onset, f.frameRate, detected)
            assertNotNull(g)
            val period = 60_000 / bpm
            assertEquals("BPM $bpm", bpm, g!!.bpm, 0.05)
            assertEquals("BPM $bpm", 0.0, phaseError(g.offsetMs, start * 1000, period), 12.0)
        }
    }

    @Test
    fun `corrige um BPM um pouco errado`() {
        // 0,3% a mais: em 3 minutos, o click escorregaria quase meia batida
        val f = song(128.0, 0.4, 40.0)
        val g = BeatGrid.fit(f.onset, f.frameRate, 128.0 * 1.003)!!
        assertEquals(128.0, g.bpm, 0.05)
        assertEquals(0.0, phaseError(g.offsetMs, 400.0, 60_000 / 128.0), 12.0)
    }

    @Test
    fun `musica curta demais nao tem grade`() {
        val f = song(120.0, 0.0, 1.0)
        assertNull(BeatGrid.fit(f.onset, f.frameRate, 120.0))
    }
}
