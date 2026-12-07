package com.nico.padplayer.data

import android.content.Context
import android.widget.Toast
import com.nico.padplayer.download.placeInOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** Listas de reprodução do usuário, gravadas por [PlaylistFile] a cada alteração. */
object PlaylistStore {
    private lateinit var app: Context
    private lateinit var file: PlaylistFile

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    fun init(context: Context) {
        app = context.applicationContext
        file = PlaylistFile(app.filesDir)
        val loaded = file.load()
        _playlists.value = loaded.playlists
        when (loaded.status) {
            PlaylistFile.Status.OK -> {}
            PlaylistFile.Status.RECOVERED ->
                warn("Listas recuperadas de uma cópia. Confira se a última alteração está lá.")
            PlaylistFile.Status.LOST ->
                warn("Não foi possível ler suas listas. O arquivo original foi guardado.")
        }
    }

    fun create(name: String): String {
        val id = UUID.randomUUID().toString()
        update { it + Playlist(id, name, emptyList()) }
        return id
    }

    fun rename(id: String, name: String) =
        edit(id) { it.copy(name = name) }

    fun delete(id: String) =
        update { list -> list.filterNot { it.id == id } }

    fun addTracks(id: String, tracks: List<Track>) =
        edit(id) { it.copy(tracks = it.tracks + tracks) }

    /** Música baixada de uma playlist: entra depois das que vêm antes dela ([before]). */
    fun placeTrack(id: String, track: Track, before: List<Track>) =
        edit(id) { it.copy(tracks = placeInOrder(it.tracks, track, before)) }

    fun removeAt(id: String, index: Int) =
        edit(id) { pl -> pl.copy(tracks = pl.tracks.filterIndexed { i, _ -> i != index }) }

    fun move(id: String, from: Int, to: Int) = edit(id) { pl ->
        if (from !in pl.tracks.indices || to !in pl.tracks.indices) return@edit pl
        val list = pl.tracks.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        pl.copy(tracks = list)
    }

    private fun edit(id: String, change: (Playlist) -> Playlist) =
        update { list -> list.map { if (it.id == id) change(it) else it } }

    private fun update(change: (List<Playlist>) -> List<Playlist>) {
        val newList = change(_playlists.value)
        if (newList == _playlists.value) return
        _playlists.value = newList
        if (!file.save(newList)) warn("Não foi possível salvar as listas")
    }

    private fun warn(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()
}
