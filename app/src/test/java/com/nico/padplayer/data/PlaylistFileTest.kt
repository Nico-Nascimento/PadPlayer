package com.nico.padplayer.data

import com.nico.padplayer.data.PlaylistFile.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlaylistFileTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val main get() = File(folder.root, "playlists.json")
    private val backup get() = File(folder.root, "playlists.json.bak")
    private val kept get() = folder.root.listFiles()!!.filter { ".danificado-" in it.name }

    private val sunday = listOf(
        Playlist("1", "Domingo", listOf(Track(7, "content://7", "Pad em Dó", "Music", 1000)))
    )
    private val both = sunday + Playlist("2", "Quarta", emptyList())

    private fun open() = PlaylistFile(folder.root)

    private fun assertLoads(expected: List<Playlist>, status: Status) {
        val loaded = open().load()
        assertEquals(expected, loaded.playlists)
        assertEquals(status, loaded.status)
    }

    @Test
    fun `primeira abertura comeca vazia e sem aviso`() = assertLoads(emptyList(), Status.OK)

    @Test
    fun `grava e le de volta`() {
        assertTrue(open().save(both))
        assertLoads(both, Status.OK)
    }

    @Test
    fun `le o formato antigo sem pasta nem duracao`() {
        main.writeText("""[{"id":"1","name":"A","tracks":[{"id":7,"uri":"u","name":"n"}]}]""")
        assertLoads(listOf(Playlist("1", "A", listOf(Track(7, "u", "n", "", 0)))), Status.OK)
    }

    @Test
    fun `arquivo danificado recupera a versao anterior`() {
        open().apply { save(sunday); save(both) }
        main.writeText("[{\"id\":")
        assertLoads(sunday, Status.RECOVERED)
    }

    @Test
    fun `gravar depois de recuperar guarda o danificado e nao estraga a copia`() {
        open().apply { save(sunday); save(both) }
        main.writeText("quebrado")

        open().apply { load(); assertTrue(save(both)) }

        assertEquals(listOf("quebrado"), kept.map { it.readText() })
        assertLoads(both, Status.OK)
        main.delete()
        assertLoads(sunday, Status.RECOVERED)
    }

    @Test
    fun `sem copia, o original danificado sobrevive as proximas gravacoes`() {
        main.writeText("quebrado")
        assertLoads(emptyList(), Status.LOST)
        // Só abrir não mexe no arquivo
        assertEquals("quebrado", main.readText())

        open().apply { load(); save(sunday); save(both); save(sunday) }

        assertEquals(listOf("quebrado"), kept.map { it.readText() })
        assertLoads(sunday, Status.OK)
    }

    @Test
    fun `os dois danificados sao guardados`() {
        main.writeText("a")
        backup.writeText("b")
        open().apply { assertEquals(Status.LOST, load().status); save(sunday); save(both) }
        assertEquals(setOf("a", "b"), kept.map { it.readText() }.toSet())
    }

    @Test
    fun `interrompido no meio da troca usa a copia`() {
        open().save(sunday)
        main.renameTo(backup)
        assertLoads(sunday, Status.RECOVERED)
    }

    @Test
    fun `falha ao gravar preserva o que ja estava salvo`() {
        val f = open()
        f.save(sunday)
        // Um diretório no lugar do temporário impede a escrita
        File(folder.root, "playlists.json.tmp").mkdir()
        assertFalse(f.save(both))
        assertLoads(sunday, Status.OK)
    }
}
