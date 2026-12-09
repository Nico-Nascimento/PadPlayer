package com.nico.padplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransposeTest {

    @Test
    fun `tom original nao muda a frequencia`() = assertEquals(1f, Transpose.pitchFactor(0), 0f)

    @Test
    fun `uma oitava dobra ou divide a frequencia`() {
        // 12 semitons ficam fora do limite: o fator é o do limite, não o da oitava
        assertEquals(Transpose.pitchFactor(Transpose.MAX), Transpose.pitchFactor(12), 0f)
        assertEquals(Math.sqrt(2.0).toFloat(), Transpose.pitchFactor(6), 1e-5f)
        assertEquals((1 / Math.sqrt(2.0)).toFloat(), Transpose.pitchFactor(-6), 1e-5f)
    }

    @Test
    fun `um semitom acima e o fator da escala temperada`() =
        assertEquals(1.059463f, Transpose.pitchFactor(1), 1e-5f)

    @Test
    fun `valores fora do limite sao cortados`() {
        assertEquals(Transpose.MAX, Transpose.clamp(50))
        assertEquals(Transpose.MIN, Transpose.clamp(-50))
        assertEquals(-2, Transpose.clamp(-2))
    }

    @Test
    fun `textos`() {
        assertEquals("Tom original", Transpose.label(0))
        assertEquals("+1 semitom", Transpose.label(1))
        assertEquals("-1 semitom", Transpose.label(-1))
        assertEquals("+3 semitons", Transpose.label(3))
        assertEquals("Tom -2", Transpose.shortLabel(-2))
    }

    @Test
    fun `aviso de som artificial so acima do limite bom`() {
        assertFalse(Transpose.isArtificial(3))
        assertFalse(Transpose.isArtificial(-3))
        assertTrue(Transpose.isArtificial(4))
        assertTrue(Transpose.isArtificial(-4))
    }
}
