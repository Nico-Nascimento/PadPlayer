package com.nico.padplayer.data

/** Uma música encontrada no celular. */
data class Track(
    val id: Long,
    val uri: String,
    val name: String,
    val folder: String,
    val durationMs: Long,
)

/** Lista de reprodução criada pelo usuário. */
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<Track>,
)

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
