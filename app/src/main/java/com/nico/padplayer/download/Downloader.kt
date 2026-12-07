package com.nico.padplayer.download

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.nico.padplayer.data.Library
import com.nico.padplayer.data.PlaylistStore
import com.nico.padplayer.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Fila de downloads do YouTube, um de cada vez. Independente do PlayerEngine:
 * nenhuma falha aqui pode chegar à música que está tocando.
 * Chame só na thread principal.
 */
object Downloader {
    private const val TAG = "Downloader"
    private const val NO_NETWORK = "Sem conexão com a internet"

    sealed interface Request {
        data class Video(val id: String) : Request
        data class Playlist(val id: String) : Request
    }

    data class Failure(val request: Request, val name: String, val reason: String)

    data class State(
        val running: Boolean = false,
        /** Música ou etapa atual. */
        val title: String = "",
        /** Posição na playlist; 0 fora de uma playlist. */
        val position: Int = 0,
        val total: Int = 0,
        val percent: Int? = null,
        val saved: Int = 0,
        val existing: Int = 0,
        val failures: List<Failure> = emptyList(),
    ) {
        /** Há um resultado para mostrar. */
        val finished get() = !running && (saved > 0 || existing > 0 || failures.isNotEmpty())
        val summary get() = downloadSummary(saved, existing, failures.size)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = MainScope()
    private val queue = ArrayDeque<Request>()
    private var job: Job? = null

    fun start(context: Context, request: Request) {
        val app = context.applicationContext
        if (request in queue) return
        queue += request
        // Ao tentar de novo, as falhas antigas deste pedido deixam de valer
        _state.update { s -> s.copy(failures = s.failures.filterNot { it.request == request }) }
        if (_state.value.running) return

        _state.update { State(running = true, title = "Preparando…", failures = it.failures) }
        // Um download cancelado pode ainda estar encerrando
        val previous = job
        job = scope.launch {
            previous?.join()
            work(app)
        }
        try {
            ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        } catch (e: Exception) {
            // Sem o serviço, ainda baixa enquanto o app estiver aberto
            Log.w(TAG, "Serviço de download não iniciou", e)
        }
    }

    fun retry(context: Context) =
        _state.value.failures.map { it.request }.distinct().forEach { start(context, it) }

    /** Interrompe tudo; o que já foi baixado continua no celular. */
    fun cancel() {
        queue.clear()
        job?.cancel()
        _state.value = State()
    }

    /** Fecha o resumo do último download. */
    fun dismiss() {
        if (!_state.value.running) _state.value = State()
    }

    // ---------------------------------------------------------------- interno

    private suspend fun work(app: Context) {
        val store = DownloadStore(app)
        var prepared = false
        while (true) {
            val request = queue.firstOrNull() ?: break
            try {
                if (!prepared) YtDlp.prepare(app)
                prepared = true
                when (request) {
                    is Request.Video -> {
                        showStep("Baixando áudio…")
                        fetch(app, store, request.id)
                    }
                    is Request.Playlist -> downloadPlaylist(app, store, request)
                }
            } catch (e: Throwable) {
                // Throwable: um erro grave aqui fecharia o app com a música tocando
                addFailure(request, if (request is Request.Video) "Vídeo ${request.id}" else "Playlist", e)
            }
            queue.remove(request)
        }
        _state.update { it.copy(running = false) }
    }

    private suspend fun downloadPlaylist(app: Context, store: DownloadStore, request: Request.Playlist) {
        showStep("Lendo a playlist…")
        val remote = YtDlp.playlist(app, request.id)
        if (remote.entries.isEmpty()) throw DownloadException("Playlist vazia ou privada")

        // Baixar de novo a mesma playlist completa a lista que já existe.
        // Excluída durante o download, a lista não é recriada.
        var listId = store.listFor(request.id)
            ?.takeIf { id -> PlaylistStore.playlists.value.any { it.id == id } }
        val done = mutableListOf<Track>()

        for ((i, entry) in remote.entries.withIndex()) {
            showStep(entry.title, i + 1, remote.entries.size)
            val track = try {
                fetch(app, store, entry.videoId)
            } catch (e: Throwable) {
                addFailure(request, "${i + 1}. ${entry.title}", e)
                if (e !is DownloadException || !e.network) continue
                // Sem internet, as próximas também falhariam, uma a uma
                for (j in i + 1..remote.entries.lastIndex) {
                    val next = remote.entries[j]
                    val found = store.find(next.videoId)
                    if (found == null) {
                        addFailure(request, "${j + 1}. ${next.title}", DownloadException(NO_NETWORK))
                    }
                }
                return
            }
            val id = listId ?: PlaylistStore.create(remote.title).also {
                listId = it
                store.setListFor(request.id, it)
            }
            PlaylistStore.placeTrack(id, track, done)
            done += track
        }
    }

    private suspend fun fetch(app: Context, store: DownloadStore, videoId: String): Track {
        store.find(videoId)?.let { track ->
            _state.update { it.copy(existing = it.existing + 1) }
            return track
        }
        val dir = File(app.cacheDir, "download")
        try {
            withContext(Dispatchers.IO) {
                dir.deleteRecursively()
                dir.mkdirs()
            }
            val me = coroutineContext.job
            val media = YtDlp.download(app, videoId, dir) { percent ->
                // Chamado fora da thread principal
                _state.update { if (it.running && me.isActive) it.copy(percent = percent) else it }
            }
            val audio = toM4a(media, File(dir, "final.m4a"))
            val track = store.save(videoId, audio, media.title, media.durationMs)
            _state.update { it.copy(saved = it.saved + 1) }
            Library.refresh(app)
            // À parte: a capa não pode atrasar nem interromper os downloads
            scope.launch { Covers.prefetch(app, videoId) }
            return track
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { dir.deleteRecursively() }
        }
    }

    private suspend fun toM4a(media: YtDlp.Media, target: File): File = try {
        AudioRemuxer.remux(media.file, target, media.durationMs)
        target
    } catch (e: Exception) {
        coroutineContext.ensureActive()
        Log.w(TAG, "Falha ao reempacotar", e)
        // O M4A original também toca; o MP4 tem vídeo junto e não serve
        if (media.file.extension != "m4a") throw DownloadException("Não foi possível extrair o áudio")
        media.file
    }

    private fun showStep(title: String, position: Int = 0, total: Int = 0) =
        _state.update { it.copy(title = title, position = position, total = total, percent = null) }

    private suspend fun addFailure(request: Request, name: String, e: Throwable) {
        // Cancelado pelo usuário não é falha (e interromper no meio pode gerar qualquer exceção)
        coroutineContext.ensureActive()
        Log.w(TAG, "Falhou: $name", e)
        val noSpace = generateSequence(e) { it.cause }.any { it.message.orEmpty().contains("ENOSPC") }
        val reason = when {
            e is DownloadException -> e.reason
            noSpace -> "Sem espaço no celular"
            else -> "Não foi possível baixar"
        }
        _state.update { it.copy(failures = it.failures + Failure(request, name, reason)) }
    }
}
