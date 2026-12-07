package com.nico.padplayer.download

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.nico.padplayer.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Capa das músicas: a que vem dentro do arquivo ou, nos áudios baixados, a miniatura do vídeo.
 * É só enfeite: qualquer falha resulta em "sem capa", nunca em exceção.
 */
object Covers {
    private const val TAG = "Covers"
    private const val MAX_SIDE = 800
    private const val TIMEOUT_MS = 10_000

    suspend fun load(context: Context, track: Track): Bitmap? = withContext(Dispatchers.IO) {
        try {
            embedded(context, track) ?: downloaded(context, track)
        } catch (e: Throwable) {
            // Throwable: uma imagem enorme pode dar OutOfMemoryError
            Log.w(TAG, "Sem capa", e)
            null
        }
    }

    /** Guarda a miniatura logo após o download, para aparecer também sem internet. */
    suspend fun prefetch(context: Context, videoId: String) {
        withContext(Dispatchers.IO) {
            try {
                thumbnail(context, videoId)
            } catch (e: Throwable) {
                Log.w(TAG, "Miniatura não baixada", e)
            }
        }
    }

    private fun embedded(context: Context, track: Track): Bitmap? {
        val retriever = MediaMetadataRetriever()
        val bytes = try {
            retriever.setDataSource(context, Uri.parse(track.uri))
            retriever.embeddedPicture
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        } ?: return null
        return decode { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
    }

    private fun downloaded(context: Context, track: Track): Bitmap? {
        val videoId = DownloadStore(context).videoIdOf(track) ?: return null
        val file = thumbnail(context, videoId) ?: return null
        return decode { BitmapFactory.decodeFile(file.path, it) }
    }

    /** No cache: se o Android apagar, é baixada de novo quando a música tocar. */
    private fun thumbnail(context: Context, videoId: String): File? {
        val dir = File(context.cacheDir, "covers")
        val file = File(dir, "$videoId.jpg")
        if (file.exists()) return file
        dir.mkdirs()
        // A primeira só existe em vídeos HD; a segunda, em todos
        val found = listOf("hq720", "mqdefault").any { fetch("https://i.ytimg.com/vi/$videoId/$it.jpg", file) }
        return if (found) file else null
    }

    private fun fetch(url: String, target: File): Boolean {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        // Arquivo provisório: uma queda no meio não pode deixar uma capa pela metade
        var temp: File? = null
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return false
            val part = File.createTempFile("cover", null, target.parentFile).also { temp = it }
            connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
            return part.renameTo(target)
        } finally {
            temp?.delete()
            connection.disconnect()
        }
    }

    /** Lê a imagem já reduzida, para não ocupar memória à toa. */
    private fun decode(read: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read(bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        return read(BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
