package com.nico.padplayer.download

import com.nico.padplayer.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRulesTest {

    private val v = "aqz-KE-bpKQ"
    private val pl = "PLabc_123-XYZ"

    private fun track(id: Long, name: String = "m$id") = Track(id, "uri$id", name, "Music/PlayerAll", 0)

    // ------------------------------------------------------------------ links

    @Test
    fun `reconhece os formatos de link de video`() {
        listOf(
            "https://www.youtube.com/watch?v=$v",
            "https://m.youtube.com/watch?app=desktop&v=$v&t=10s",
            "https://music.youtube.com/watch?v=$v",
            "https://youtu.be/$v?si=abcdef",
            "youtu.be/$v",
            "https://youtube.com/shorts/$v?feature=share",
            "https://www.youtube.com/live/$v",
            "Ouça isto: https://youtu.be/$v muito bom",
        ).forEach { assertEquals(it, YoutubeLink(v, null), YoutubeLink.parse(it)) }
    }

    @Test
    fun `reconhece playlist sozinha e video dentro de playlist`() {
        assertEquals(YoutubeLink(null, pl), YoutubeLink.parse("https://youtube.com/playlist?list=$pl&si=x"))
        assertEquals(YoutubeLink(v, pl), YoutubeLink.parse("https://www.youtube.com/watch?v=$v&list=$pl&index=2"))
        assertEquals(YoutubeLink(v, pl), YoutubeLink.parse("https://youtu.be/$v?list=$pl"))
    }

    @Test
    fun `mix e listas privadas valem so pelo video`() {
        assertEquals(YoutubeLink(v, null), YoutubeLink.parse("https://www.youtube.com/watch?v=$v&list=RD$v"))
        assertEquals(YoutubeLink(v, null), YoutubeLink.parse("https://www.youtube.com/watch?v=$v&list=WL"))
        assertNull(YoutubeLink.parse("https://www.youtube.com/playlist?list=LL"))
    }

    @Test
    fun `recusa o que nao e link de video ou playlist`() {
        listOf(
            "",
            "qualquer texto",
            "https://example.com/watch?v=$v",
            "https://falsoyoutube.com/watch?v=$v",
            "https://www.youtube.com/@canal",
            "https://www.youtube.com/watch?v=curto",
        ).forEach { assertNull(it, YoutubeLink.parse(it)) }
    }

    // ------------------------------------------------------------------ nomes

    @Test
    fun `nome de arquivo sem caracteres proibidos`() {
        assertEquals("Santo AC DC ao vivo", safeFileName("  Santo: AC/DC \"ao vivo\"?\n"))
        assertEquals("Canção é 🎵", safeFileName("Canção é 🎵"))
        assertEquals("Áudio do YouTube", safeFileName("..."))
    }

    @Test
    fun `nome longo e cortado sem partir um emoji`() {
        val name = safeFileName("🎵".repeat(100))
        assertEquals("🎵".repeat(50), name)
    }

    // ------------------------------------------------------------------ ordem

    @Test
    fun `musica que faltou entra no lugar certo`() {
        val (a, b, c) = listOf(track(1), track(2), track(3))
        assertEquals(listOf(a, b, c), placeInOrder(listOf(a, c), b, listOf(a)))
        assertEquals(listOf(a, b, c), placeInOrder(listOf(b, c), a, emptyList()))
        assertEquals(listOf(a, b, c), placeInOrder(listOf(a, b), c, listOf(a, b)))
    }

    @Test
    fun `respeita as mudancas feitas pelo usuario na lista`() {
        val (a, b, c) = listOf(track(1), track(2), track(3))
        val own = track(9)
        // "b" foi removida e "own" acrescentada: "c" entra depois de "a"
        assertEquals(listOf(own, a, c), placeInOrder(listOf(own, a), c, listOf(a, b)))
        // Já está na lista, em outra posição: não duplica nem muda de lugar
        assertEquals(listOf(c, a), placeInOrder(listOf(c, a), c, listOf(a, b)))
    }

    @Test
    fun `arquivo baixado de novo substitui o que sumiu`() {
        val old = track(1, "Santo")
        val new = track(50, "Santo")
        assertEquals(listOf(new, track(2)), placeInOrder(listOf(old, track(2)), new, emptyList()))
    }

    // ------------------------------------------------------------------ mensagens

    @Test
    fun `explica os erros do yt-dlp`() {
        val dns = "ERROR: [youtube] $v: Unable to download API page: Failed to resolve 'www.youtube.com'"
        assertTrue(isNetworkError(dns))
        assertEquals("Sem conexão com a internet", friendlyError(dns))

        val private = "WARNING: [youtube] timed out\nERROR: [youtube] $v: Private video. Sign in if you've been granted access"
        assertFalse(isNetworkError(private))
        assertEquals("Vídeo ou playlist privada", friendlyError(private))

        assertEquals("Este vídeo não está disponível", friendlyError("ERROR: [youtube] $v: Este vídeo não está disponível\n"))
        assertEquals("Não foi possível baixar", friendlyError("Traceback"))
    }

    @Test
    fun `resumo do download`() {
        assertEquals("1 baixada", downloadSummary(1, 0, 0))
        assertEquals("3 baixadas · 2 já estavam no celular · 1 falhou", downloadSummary(3, 2, 1))
    }
}
