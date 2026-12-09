package com.nico.padplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionsTest {

    private val song = listOf(
        Marker("Intro", 0),
        Marker("Verso", 15_000),
        Marker("Refrão", 45_000),
    )

    @Test
    fun `cada secao vai ate o proximo marcador e a ultima ate o fim`() {
        val s = Sections.sections(song.reversed(), 120_000)
        assertEquals(listOf("Intro", "Verso", "Refrão"), s.map { it.name })
        assertEquals(listOf(0L to 15_000L, 15_000L to 45_000L, 45_000L to 120_000L), s.map { it.startMs to it.endMs })
    }

    @Test
    fun `marcador alem do fim da musica e ignorado`() {
        val s = Sections.sections(song + Marker("Final", 200_000), 120_000)
        assertEquals(3, s.size)
        assertEquals(120_000L, s.last().endMs)
    }

    @Test
    fun `secao atual pela posicao`() {
        val s = Sections.sections(listOf(Marker("Verso", 10_000), Marker("Refrão", 30_000)), 60_000)
        assertNull(Sections.at(s, 5_000))
        assertEquals("Verso", Sections.at(s, 10_000)?.name)
        assertEquals("Verso", Sections.at(s, 29_999)?.name)
        assertEquals("Refrão", Sections.at(s, 59_000)?.name)
    }

    @Test
    fun `trecho curto demais nao pode repetir`() {
        assertFalse(Sections.canLoop(Section(0, "A", 0, Sections.MIN_LOOP_MS - 1)))
        assertTrue(Sections.canLoop(Section(0, "A", 0, Sections.MIN_LOOP_MS)))
    }

    @Test
    fun `nome repetido ganha numero`() {
        var m = Sections.add(song, "Verso", 70_000)
        m = Sections.add(m, "Verso", 90_000)
        assertEquals(listOf("Intro", "Verso", "Refrão", "Verso 2", "Verso 3"), m.map { it.name })
    }

    @Test
    fun `marcar perto de outro substitui em vez de duplicar`() {
        val m = Sections.add(song, "Pré-refrão", 15_200)
        assertEquals(listOf("Intro", "Pré-refrão", "Refrão"), m.map { it.name })
        assertEquals(15_200L, m[1].ms)
    }

    @Test
    fun `nome vazio ou com espacos e limpo`() {
        assertEquals("Seção", Sections.cleanName("   "))
        assertEquals("Ponte final", Sections.cleanName("  Ponte \n final "))
        assertEquals(Sections.MAX_NAME, Sections.cleanName("x".repeat(100)).length)
    }

    @Test
    fun `editar mantem a ordem e recusa ficar colado em outro`() {
        val moved = Sections.replace(song, song[1], Marker("Verso", 50_000))
        assertEquals(listOf("Intro", "Refrão", "Verso"), moved.map { it.name })
        assertEquals(song, Sections.replace(song, song[1], Marker("Verso", 45_100)))
    }

    @Test
    fun `remover`() = assertEquals(listOf("Intro", "Refrão"), Sections.remove(song, song[1]).map { it.name })

    @Test
    fun `grava e le de volta`() = assertEquals(song, Sections.fromJson(Sections.toJson(song.reversed())))

    @Test
    fun `texto ilegivel ou itens sem posicao nao derrubam`() {
        assertEquals(emptyList<Marker>(), Sections.fromJson("quebrado"))
        assertEquals(
            listOf(Marker("Seção", 3)),
            Sections.fromJson("""[{"name":"A"},{"ms":3},7]"""),
        )
    }
}
