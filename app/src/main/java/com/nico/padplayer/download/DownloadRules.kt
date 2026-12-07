package com.nico.padplayer.download

import com.nico.padplayer.data.Track

// Regras sem dependência do Android, para poderem ser testadas no PC.

/** Nome de arquivo aceito pelo Android, a partir do título do vídeo. */
fun safeFileName(title: String): String {
    var name = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim(' ', '.')
    // O limite é 255 bytes com a extensão; a folga é para o "(1)" de nomes repetidos
    while (name.toByteArray().size > 200) {
        name = name.substring(0, name.offsetByCodePoints(name.length, -1))
    }
    return name.trim(' ', '.').ifEmpty { "Áudio do YouTube" }
}

/**
 * Coloca [track] na lista logo depois da última música de [before] (as que vêm antes dela na
 * playlist do YouTube) que ainda estiver lá. Se a música já está na lista, mantém o lugar.
 */
fun placeInOrder(list: List<Track>, track: Track, before: List<Track>): List<Track> {
    fun indexOf(t: Track) =
        list.indexOfFirst { it.id == t.id || (it.name == t.name && it.folder == t.folder) }

    val existing = indexOf(track)
    if (existing >= 0) return list.toMutableList().apply { set(existing, track) }
    val anchor = before.asReversed().map(::indexOf).firstOrNull { it >= 0 } ?: -1
    return list.toMutableList().apply { add(anchor + 1, track) }
}

private fun errorLine(stderr: String): String =
    stderr.lines().lastOrNull { it.startsWith("ERROR:") }.orEmpty()

/** Motivo da falha para mostrar ao usuário, a partir da saída de erro do yt-dlp. */
fun friendlyError(stderr: String): String {
    val error = errorLine(stderr)
    fun has(vararg terms: String) = terms.any { error.contains(it, ignoreCase = true) }
    return when {
        isNetworkError(stderr) -> "Sem conexão com a internet"
        has("No space left") -> "Sem espaço no celular"
        has("not a bot", "é um bot", "é um robô", "HTTP Error 429") ->
            "O YouTube recusou o pedido. Tente mais tarde ou em outra rede"
        has("private", "privado", "privada", "particular") -> "Vídeo ou playlist privada"
        has("confirm your age", "confirmar sua idade") -> "Vídeo com restrição de idade"
        // As outras mensagens do YouTube já vêm em português
        else -> error.removePrefix("ERROR:").trim()
            .replace(Regex("""^\[[^\]]+\]\s*(?:[\w-]+:\s*)?"""), "")
            .substringBefore("; please report")
            .take(160)
            .ifBlank { "Não foi possível baixar" }
    }
}

fun isNetworkError(stderr: String): Boolean {
    val error = errorLine(stderr)
    return listOf(
        "Failed to resolve", "No address associated", "Temporary failure in name resolution",
        "Network is unreachable", "No route to host", "timed out",
        "Connection refused", "Connection reset", "Connection aborted",
    ).any { error.contains(it, ignoreCase = true) }
}

/** Resumo do fim: "3 baixadas · 2 já estavam no celular · 1 falhou". */
fun downloadSummary(saved: Int, existing: Int, failed: Int): String = listOfNotNull(
    when (saved) { 0 -> null; 1 -> "1 baixada"; else -> "$saved baixadas" },
    when (existing) { 0 -> null; 1 -> "1 já estava no celular"; else -> "$existing já estavam no celular" },
    when (failed) { 0 -> null; 1 -> "1 falhou"; else -> "$failed falharam" },
).joinToString(" · ")
