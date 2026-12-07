package com.nico.padplayer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayOrderTest {

    @Test
    fun `sem aleatorio segue a ordem da lista e da a volta`() {
        assertEquals(listOf(3, 0, 1, 2), stepCandidates(4, 2, 1, null))
        assertEquals(listOf(3, 2, 1, 0), stepCandidates(4, 0, -1, null))
    }

    @Test
    fun `lista com uma musica so tem ela mesma`() {
        assertEquals(listOf(0), stepCandidates(1, 0, 1, null))
        assertEquals(listOf(0), stepCandidates(1, 0, 1, 7L))
    }

    @Test
    fun `aleatorio toca todas antes de repetir`() {
        for (seed in 0L..50L) {
            var index = 4
            val played = List(10) { stepCandidates(10, index, 1, seed).first().also { index = it } }
            assertEquals((0..9).toSet(), played.toSet())
            assertEquals(4, played.last())
        }
    }

    @Test
    fun `anterior volta para a musica que tocou antes no aleatorio`() {
        for (seed in 0L..50L) {
            val next = stepCandidates(10, 4, 1, seed).first()
            assertEquals(4, stepCandidates(10, next, -1, seed).first())
        }
    }
}
