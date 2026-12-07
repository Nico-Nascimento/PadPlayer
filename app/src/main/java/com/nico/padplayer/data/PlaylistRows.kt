package com.nico.padplayer.data

/**
 * Uma linha da lista na tela. A mesma música pode se repetir na lista, então a [key] junta o ID dela
 * com o número da repetição: identifica a linha sem depender da posição.
 */
data class PlaylistRow(val key: String, val track: Track)

fun playlistRows(tracks: List<Track>): List<PlaylistRow> {
    val seen = HashMap<Long, Int>()
    return tracks.map { t ->
        val n = seen.getOrDefault(t.id, 0)
        seen[t.id] = n + 1
        PlaylistRow("${t.id}-$n", t)
    }
}

/**
 * Linha da música que está tocando. [index] é a posição na fila, que é uma cópia: se a lista mudou
 * depois que começou a tocar, procura a música em vez de confiar na posição.
 */
fun currentRow(rows: List<PlaylistRow>, index: Int, current: Track?): PlaylistRow? {
    if (current == null) return null
    return rows.getOrNull(index)?.takeIf { it.track.id == current.id }
        ?: rows.firstOrNull { it.track.id == current.id }
}

/** Cópia com o item de [from] na posição [to]; índices inválidos não mudam nada. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from == to || from !in indices || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
