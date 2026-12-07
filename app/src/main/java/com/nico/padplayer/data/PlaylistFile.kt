package com.nico.padplayer.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Lê e grava `playlists.json`, mantendo a versão anterior em `playlists.json.bak`.
 * Um arquivo que não pôde ser lido nunca é sobrescrito: é guardado com outro nome.
 */
class PlaylistFile(dir: File) {

    enum class Status { OK, RECOVERED, LOST }

    class Loaded(val playlists: List<Playlist>, val status: Status)

    private val file = File(dir, "playlists.json")
    private val backup = File(dir, "playlists.json.bak")
    private val tmp = File(dir, "playlists.json.tmp")

    /** Arquivos que falharam na leitura; só saem do lugar na próxima gravação. */
    private val damaged = mutableSetOf<File>()

    fun load(): Loaded {
        damaged.clear()
        read(file)?.let { return Loaded(it, Status.OK) }
        read(backup)?.let { return Loaded(it, Status.RECOVERED) }
        return Loaded(emptyList(), if (damaged.isEmpty()) Status.OK else Status.LOST)
    }

    /** Devolve false se não conseguiu gravar; o que já estava salvo é preservado. */
    fun save(list: List<Playlist>): Boolean = try {
        FileOutputStream(tmp).use {
            it.write(toJson(list).toByteArray())
            // Garante o conteúdo no disco antes de trocar os arquivos
            it.fd.sync()
        }
        damaged.toList().forEach {
            move(it, File(it.parentFile, "${it.name}.danificado-${System.currentTimeMillis()}"))
            damaged -= it
        }
        // Se o app morrer entre as duas trocas, load() usa a cópia
        if (file.exists()) move(file, backup)
        move(tmp, file)
        true
    } catch (_: Exception) {
        false
    }

    private fun read(f: File): List<Playlist>? {
        if (!f.exists()) return null
        return try {
            fromJson(f.readText())
        } catch (_: Exception) {
            damaged += f
            null
        }
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun toJson(list: List<Playlist>): String {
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
        return arr.toString()
    }

    private fun fromJson(text: String): List<Playlist> {
        val arr = JSONArray(text)
        return (0 until arr.length()).map { i ->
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
}
