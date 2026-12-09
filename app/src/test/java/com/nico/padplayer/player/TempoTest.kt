package com.nico.padplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoTest {

    @Test
    fun `arredonda para o passo e respeita os limites`() {
        assertEquals(90, Tempo.clamp(90))
        assertEquals(90, Tempo.clamp(92))
        assertEquals(95, Tempo.clamp(93))
        assertEquals(Tempo.MIN, Tempo.clamp(10))
        assertEquals(Tempo.MAX, Tempo.clamp(400))
    }

    @Test
    fun `fator de velocidade`() {
        assertEquals(1f, Tempo.factor(100), 0f)
        assertEquals(0.75f, Tempo.factor(75), 1e-6f)
        assertEquals(Tempo.MAX / 100f, Tempo.factor(1000), 1e-6f)
    }

    @Test
    fun `mais lenta leva mais tempo real`() {
        assertEquals(2000L, Tempo.realMs(1000, 0.5f))
        assertEquals(800L, Tempo.realMs(1000, 1.25f))
        assertEquals(500L, Tempo.mediaMs(1000, 0.5f))
        assertEquals(1000L, Tempo.mediaMs(Tempo.realMs(1000, 1f), 1f))
    }

    @Test
    fun `textos`() {
        assertEquals("Velocidade normal", Tempo.label(100))
        assertEquals("90% (mais lenta)", Tempo.label(90))
        assertEquals("110% (mais rápida)", Tempo.label(110))
        assertEquals("Vel. 85%", Tempo.shortLabel(85))
    }

    @Test
    fun `aviso de som artificial so fora da faixa boa`() {
        assertFalse(Tempo.isArtificial(75))
        assertFalse(Tempo.isArtificial(125))
        assertTrue(Tempo.isArtificial(70))
        assertTrue(Tempo.isArtificial(130))
    }

    @Test
    fun `atalhos sao valores validos e incluem o normal`() {
        assertTrue(Tempo.NORMAL in Tempo.PRESETS)
        Tempo.PRESETS.forEach { assertEquals(it, Tempo.clamp(it)) }
    }
}
