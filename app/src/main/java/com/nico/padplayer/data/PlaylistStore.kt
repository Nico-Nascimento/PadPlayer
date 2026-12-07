package com.nico.padplayer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Guarda as listas de reprodução num arquivo JSON dentro do app. */
object PlaylistStore {
    private lateinit var file: File

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    fun init(context: Context) {
        file = File(context.filesDir, "playlists.json")
        _playlists.value = load()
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
        _playlists.value = newList
        save(newList)
    }

    private fun save(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { pl ->
            val tracks = JSONArray()
            pl.tracks.forEach { t ->
                tracks.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("uri", t.uri)
                        .put("name", t.name)
                        .put("folder", t.folder)
                        .put("duration", t.durationMs)
                )
            }
            arr.put(JSONObject().put("id", pl.id).put("name", pl.name).put("tracks", tracks))
        }
        try {
            val tmp = File(file.parentFile, "playlists.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }

    private fun load(): List<Playlist> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val ta = o.getJSONArray("tracks")
                Playlist(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    tracks = (0 until ta.length()).map { j ->
                        val t = ta.getJSONObject(j)
                        Track(
                            id = t.getLong("id"),
                            uri = t.getString("uri"),
                            name = t.getString("name"),
                            folder = t.optString("folder", ""),
                            durationMs = t.optLong("duration", 0),
                        )
                    }
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
