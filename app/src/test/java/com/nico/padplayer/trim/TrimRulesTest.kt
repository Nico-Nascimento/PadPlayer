package com.nico.padplayer.trim

import org.junit.Assert.assertEquals
import org.junit.Test

class TrimRulesTest {

    @Test
    fun clampKeepsMinimumLengthMovingTheDraggedSide() {
        // Início arrastado para depois do fim: o início para 1 s antes do fim
        assertEquals(9_000L to 10_000L, clampCut(12_000, 10_000, 60_000, movedStart = true))
        // Fim arrastado para antes do início: o fim para 1 s depois do início
        assertEquals(10_000L to 11_000L, clampCut(10_000, 5_000, 60_000, movedStart = false))
    }

    @Test
    fun clampStaysInsideTheSong() {
        assertEquals(0L to 60_000L, clampCut(-500, 70_000, 60_000, movedStart = true))
        assertEquals(0L to 60_000L, clampCut(-500, 70_000, 60_000, movedStart = false))
        assertEquals(59_000L to 60_000L, clampCut(65_000, 70_000, 60_000, movedStart = true))
    }

    @Test
    fun clampHandlesSongShorterThanMinimum() {
        assertEquals(0L to 500L, clampCut(0, 500, 500, movedStart = true))
        assertEquals(0L to 500L, clampCut(100, 300, 500, movedStart = false))
    }

    @Test
    fun gainWithoutFadeIsFull() {
        assertEquals(1f, fadeGain(0, 100, 0, 0), 0f)
        assertEquals(1f, fadeGain(99, 100, 0, 0), 0f)
    }

    @Test
    fun fadeInStartsSilentAndReachesFull() {
        assertEquals(0f, fadeGain(0, 1000, 100, 0), 0f)
        assertEquals(0.25f, fadeGain(50, 1000, 100, 0), 1e-6f)
        assertEquals(1f, fadeGain(100, 1000, 100, 0), 0f)
    }

    @Test
    fun fadeOutEndsSilent() {
        assertEquals(0f, fadeGain(999, 1000, 0, 100), 0f)
        assertEquals(1f, fadeGain(899, 1000, 0, 100), 0f)
        assertEquals(0.25f, fadeGain(949, 1000, 0, 100), 1e-6f)
    }

    @Test
    fun overlappingFadesUseTheQuieter() {
        // Trecho curto com os dois fades se cruzando: nunca passa de nenhum deles
        val g = fadeGain(5, 10, 10, 10)
        assertEquals(minOf(0.25f, 0.16f), g, 1e-6f)
    }

    @Test
    fun framesFromMilliseconds() {
        assertEquals(44_100L, framesIn(1_000, 44_100))
        assertEquals(720L, framesIn(15, 48_000))
    }

    @Test
    fun formatsTenths() {
        assertEquals("0:00,0", formatCutTime(0))
        assertEquals("1:05,3", formatCutTime(65_320))
        assertEquals("0:01,0", formatCutTime(960))
        assertEquals("10:00,0", formatCutTime(599_960))
    }

    @Test
    fun suggestsName() {
        assertEquals("Oceanos (cortada)", cutName("Oceanos"))
    }
}
