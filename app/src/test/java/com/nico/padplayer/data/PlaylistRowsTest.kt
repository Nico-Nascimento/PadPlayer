package com.nico.padplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistRowsTest {
    private fun track(id: Long) = Track(id, "uri$id", "Música $id", "Music", 1000)
    private val a = track(1)
    private val b = track(2)
    private val c = track(3)

    @Test
    fun `musica repetida tem chaves diferentes`() {
        assertEquals(listOf("1-0", "2-0", "1-1"), playlistRows(listOf(a, b, a)).map { it.key })
    }

    @Test
    fun `move para baixo, para cima e para o mesmo lugar`() {
        assertEquals(listOf(b, c, a), listOf(a, b, c).moved(0, 2))
        assertEquals(listOf(c, a, b), listOf(a, b, c).moved(2, 0))
        assertEquals(listOf(a, b, c), listOf(a, b, c).moved(1, 1))
    }

    @Test
    fun `indice invalido nao muda a lista`() {
        assertEquals(listOf(a, b), listOf(a, b).moved(-1, 0))
        assertEquals(listOf(a, b), listOf(a, b).moved(0, 2))
    }

    @Test
    fun `destaque acompanha a musica quando a lista muda`() {
        // Tocando "b" na posição 1; depois ela foi para o fim
        assertEquals("2-0", currentRow(playlistRows(listOf(a, c, b)), 1, b)?.key)
        // Foi removida
        assertNull(currentRow(playlistRows(listOf(a, c)), 1, b))
    }

    @Test
    fun `destaque usa a posicao quando a musica se repete`() {
        assertEquals("1-1", currentRow(playlistRows(listOf(a, b, a)), 2, a)?.key)
    }
}
