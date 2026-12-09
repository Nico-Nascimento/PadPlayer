package com.nico.padplayer.download

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import com.nico.padplayer.data.Library
import com.nico.padplayer.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Grava os áudios em Music/PlayerAll e lembra o que já foi baixado.
 * Guarda o nome do arquivo, e não o ID do MediaStore, que muda se o celular refizer o índice.
 */
class DownloadStore(private val app: Context) {
    private val prefs = app.getSharedPreferences("yt_downloads", Context.MODE_PRIVATE)

    /** A música deste vídeo, se já foi baixada e o arquivo ainda está no celular. */
    suspend fun find(videoId: String): Track? =
        prefs.getString("video:$videoId", null)?.let { Library.findDownloaded(app, it) }

    /** ID do vídeo de onde esta música foi baixada; null se ela não veio do YouTube. */
    fun videoIdOf(track: Track): String? {
        // Até o Android 9, a pasta vem só com o último nome
        if (track.folder.substringAfterLast('/') != Library.DOWNLOAD_FOLDER.substringAfterLast('/')) return null
        val fileName = "${track.name}.m4a"
        return prefs.all.entries
            .firstOrNull { it.key.startsWith("video:") && it.value == fileName }
            ?.key?.removePrefix("video:")
    }

    /** ID da lista do app criada para uma playlist do YouTube. */
    fun listFor(playlistId: String): String? = prefs.getString("list:$playlistId", null)

    fun setListFor(playlistId: String, listId: String) =
        prefs.edit().putString("list:$playlistId", listId).apply()

    suspend fun save(videoId: String, file: File, title: String, durationMs: Long): Track =
        withContext(Dispatchers.IO) {
            val track = saveAudio(file, title)
            val fileName = "${track.name}.m4a"

            val edit = prefs.edit()
            // O nome pode ter sido de outro vídeo, cujo arquivo foi apagado
            prefs.all.filter { it.key.startsWith("video:") && it.value == fileName }
                .forEach { edit.remove(it.key) }
            edit.putString("video:$videoId", fileName).apply()
            if (track.durationMs > 0) track else track.copy(durationMs = durationMs)
        }

    /**
     * Copia um M4A para Music/PlayerAll com o nome [title] e devolve a música já indexada.
     * Se o nome já existe, o Android acrescenta um número: nada é sobrescrito.
     */
    suspend fun saveAudio(file: File, title: String): Track = withContext(Dispatchers.IO) {
        val name = safeFileName(title) + ".m4a"
        val uri = if (Build.VERSION.SDK_INT >= 29) insert(file, name) else copyAndScan(file, name)
        // O Android pode ter mudado o nome, se já havia um igual
        val fileName = app.contentResolver.query(uri, arrayOf("_display_name"), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: throw IOException("Arquivo não indexado")
        Library.findDownloaded(app, fileName) ?: throw IOException("Arquivo não indexado")
    }

    @RequiresApi(29)
    private fun insert(file: File, name: String): Uri {
        val resolver = app.contentResolver
        // O tipo que o próprio Android associa a .m4a: com outro, ele acrescentaria uma extensão
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension("m4a")
            ?.takeIf { it.startsWith("audio/") } ?: "audio/mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Library.DOWNLOAD_FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IOException("Não foi possível criar o arquivo")
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException("Não foi possível gravar o arquivo")
            out.use { o -> file.inputStream().use { it.copyTo(o) } }
            resolver.update(
                uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null
            )
            return uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    /** Android 8 e 9: grava direto na pasta e pede para o sistema indexar. */
    @Suppress("DEPRECATION")
    private suspend fun copyAndScan(file: File, name: String): Uri {
        val dir = File(Environment.getExternalStorageDirectory(), Library.DOWNLOAD_FOLDER)
        dir.mkdirs()
        val base = name.substringBeforeLast('.')
        val target = generateSequence(0) { it + 1 }
            .map { File(dir, if (it == 0) name else "$base ($it).m4a") }
            .first { !it.exists() }
        try {
            file.copyTo(target)
            val uri = suspendCancellableCoroutine<Uri?> { cont ->
                MediaScannerConnection.scanFile(app, arrayOf(target.path), null) { _, uri ->
                    if (cont.isActive) cont.resume(uri)
                }
            }
            return uri ?: throw IOException("Arquivo não indexado")
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }
}
