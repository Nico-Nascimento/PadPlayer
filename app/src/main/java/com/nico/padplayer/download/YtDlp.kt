package com.nico.padplayer.download

import android.content.Context
import android.os.Process
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Falha com um motivo que pode ser mostrado ao usuário. */
class DownloadException(val reason: String, val network: Boolean = false) : Exception(reason)

/**
 * Conversa com o yt-dlp, que roda em um processo separado (Python embutido no APK).
 * Cancelar a corrotina encerra esse processo.
 */
object YtDlp {
    private const val TAG = "YtDlp"
    private const val RELEASES = "https://github.com/yt-dlp/yt-dlp/releases"
    private const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L

    // Só links diretos: os formatos em pedaços (HLS) precisariam do FFmpeg.
    // Sem M4A, baixa o vídeo MP4 e o AudioRemuxer aproveita só o áudio dele.
    private const val FORMAT = "ba[ext=m4a][protocol^=http]/b[ext=mp4][protocol^=http]"

    class Entry(val videoId: String, val title: String)
    class RemotePlaylist(val title: String, val entries: List<Entry>)
    class Media(val file: File, val title: String, val durationMs: Long)

    /** O Python só vai no APK para celulares de 64 bits. */
    fun isSupported(context: Context): Boolean =
        File(context.applicationInfo.nativeLibraryDir, "libpython.so").exists()

    /** Na primeira vez extrai o Python, o que leva alguns segundos. */
    suspend fun prepare(context: Context) = withContext(Dispatchers.IO) {
        YoutubeDL.init(context)
        try {
            updateIfNeeded(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sem atualização, segue com a versão que já tem
            Log.w(TAG, "Falha ao atualizar o yt-dlp", e)
        }
    }

    suspend fun playlist(context: Context, playlistId: String): RemotePlaylist {
        val out = run(
            context,
            "https://www.youtube.com/playlist?list=$playlistId",
            listOf("--flat-playlist", "--dump-single-json"),
        )
        return withContext(Dispatchers.Default) {
            val json = JSONObject(out)
            val items = json.getJSONArray("entries")
            val entries = (0 until items.length()).mapNotNull { i ->
                val o = items.optJSONObject(i) ?: return@mapNotNull null
                val id = o.text("id") ?: return@mapNotNull null
                Entry(id, o.text("title") ?: id)
            }
            RemotePlaylist(json.text("title") ?: "Playlist do YouTube", entries.distinctBy { it.videoId })
        }
    }

    /** Baixa o áudio de um vídeo em [dir], que deve estar vazia. */
    suspend fun download(context: Context, videoId: String, dir: File, onProgress: (Int) -> Unit): Media {
        val info = File(dir, "info.json")
        run(
            context,
            "https://www.youtube.com/watch?v=$videoId",
            listOf(
                "-f", FORMAT,
                "--match-filters", "!is_live",
                "--fixup", "never",
                "--newline",
                "--print-to-file", "before_dl:%(.{title,duration})j", info.path,
                "-o", File(dir, "audio.%(ext)s").path,
            ),
            onProgress,
        )
        return withContext(Dispatchers.IO) {
            val file = listOf("audio.m4a", "audio.mp4").map { File(dir, it) }.firstOrNull { it.length() > 0 }
                // O filtro ignora transmissões ao vivo sem acusar erro
                ?: throw DownloadException("Transmissão ao vivo: só dá para baixar depois que terminar")
            val json = JSONObject(info.readText())
            Media(file, json.text("title") ?: videoId, (json.optDouble("duration", 0.0) * 1000).toLong())
        }
    }

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private suspend fun run(
        context: Context,
        url: String,
        args: List<String>,
        onProgress: (Int) -> Unit = {},
    ): String {
        val request = YoutubeDLRequest(url)
            .addOption("--cache-dir", File(context.cacheDir, "yt-dlp").path)
            .addCommands(
                listOf(
                    "--ignore-config",
                    "--socket-timeout", "20",
                    "--retries", "5",
                    // Sem isto o YouTube devolve alguns títulos traduzidos para o inglês
                    "--extractor-args", "youtube:lang=pt",
                ) + args
            )
        return try {
            execute(request, onProgress)
        } catch (e: YoutubeDLException) {
            val err = e.message.orEmpty()
            Log.w(TAG, err)
            throw DownloadException(friendlyError(err), isNetworkError(err))
        }
    }

    private suspend fun execute(request: YoutubeDLRequest, onProgress: (Int) -> Unit = {}): String =
        runInterruptible(Dispatchers.IO) {
            // O processo herda a prioridade desta thread: baixa, para não disputar com a música
            val before = Process.getThreadPriority(Process.myTid())
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            try {
                YoutubeDL.execute(request, null) { percent, _, _ ->
                    if (percent >= 0) onProgress(percent.toInt())
                }.out
            } finally {
                Process.setThreadPriority(before)
            }
        }

    // ------------------------------------------------------------ atualização

    /**
     * Uma vez por dia procura uma versão nova do yt-dlp. A anterior só é descartada depois
     * que a nova abre (ela pode, por exemplo, exigir um Python mais novo que o do APK).
     */
    private suspend fun updateIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences("yt_dlp", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked_at", 0) in 0 until CHECK_INTERVAL_MS) return

        val tag = runInterruptible { latestTag() }
        // Confere na própria instalação: preferências restauradas de um backup não valem
        val dir = File(File(context.noBackupFilesDir, YoutubeDL.baseName), YoutubeDL.ytdlpDirName)
        val installed = File(dir, "version")
        val rejected = File(dir, "rejected")
        fun File.holds(text: String) = exists() && readText() == text

        if (!installed.holds(tag) && !rejected.holds(tag)) {
            val current = File(dir, YoutubeDL.ytdlpBin)
            val old = File(dir, "yt-dlp.old")
            val new = File(dir, "yt-dlp.new")
            runInterruptible { fetch("$RELEASES/download/$tag/yt-dlp", new) }

            current.copyTo(old, overwrite = true)
            var accepted = false
            try {
                if (!new.renameTo(current)) throw IOException("Não foi possível trocar o yt-dlp")
                accepted = try {
                    execute(YoutubeDLRequest(emptyList<String>()).addOption("--version")).trim() == tag
                } catch (e: YoutubeDLException) {
                    Log.w(TAG, "yt-dlp $tag não abriu", e)
                    false
                }
            } finally {
                if (accepted) old.delete() else old.renameTo(current)
            }
            (if (accepted) installed else rejected).writeText(tag)
        }
        prefs.edit().putLong("checked_at", now).apply()
    }

    /** Lê a versão no redirecionamento: a API do GitHub tem limite de consultas por rede. */
    private fun latestTag(): String {
        val c = open("$RELEASES/latest")
        try {
            c.instanceFollowRedirects = false
            val tag = c.getHeaderField("Location").orEmpty().substringAfter("/releases/tag/", "")
            if (!Regex("""[\d.]+""").matches(tag)) throw IOException("Versão não encontrada")
            return tag
        } finally {
            c.disconnect()
        }
    }

    private fun fetch(url: String, to: File) {
        val c = open(url)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val expected = c.contentLengthLong
            c.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
            if (expected >= 0 && to.length() != expected) throw IOException("Arquivo incompleto")
        } finally {
            c.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 15_000
    }
}
