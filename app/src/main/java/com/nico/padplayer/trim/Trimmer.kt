package com.nico.padplayer.trim

import android.content.Context
import android.net.Uri
import android.util.Log
import com.nico.padplayer.data.Library
import com.nico.padplayer.data.Track
import com.nico.padplayer.download.DownloadStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Corta uma música e salva o trecho como uma música nova; o arquivo original não muda.
 * Roda no mesmo processo da música: nenhuma falha daqui pode escapar. Chame só na thread principal.
 */
object Trimmer {
    private const val TAG = "Trimmer"

    sealed interface State {
        data object Idle : State
        data class Working(val name: String, val progress: Float) : State
        data class Done(val track: Track) : State
        data class Failed(val name: String, val reason: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = MainScope()
    private var job: Job? = null

    /** Muda a cada corte: um corte cancelado não mexe mais no estado. */
    @Volatile
    private var generation = 0

    fun start(context: Context, source: Track, cut: Cut, name: String) {
        if (_state.value is State.Working) return
        val app = context.applicationContext
        val working = State.Working(name, 0f)
        _state.value = working
        val gen = ++generation
        fun current() = generation == gen
        job = scope.launch {
            var temp: File? = null
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "trim").apply { mkdirs() }
                    // Sobras de um corte interrompido com o app fechado
                    val old = System.currentTimeMillis() - 3_600_000
                    dir.listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
                    // Um corte cancelado pode ainda estar encerrando: cada um tem o seu arquivo
                    File.createTempFile("corte", ".m4a", dir)
                }
                temp = file
                AudioTrimmer.trim(app, Uri.parse(source.uri), cut, file) { p ->
                    // Vem da thread do corte; o StateFlow aceita
                    if (current()) _state.value = working.copy(progress = p)
                }
                val track = DownloadStore(app).saveAudio(file, name)
                if (current()) _state.value = State.Done(track)
                Library.refresh(app)
            } catch (e: CancellationException) {
                // cancel() já mudou o estado; outro corte pode ter começado
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao cortar ${source.uri}", e)
                if (current()) _state.value = State.Failed(name, reason(e))
            } finally {
                temp?.delete()
            }
        }
    }

    fun cancel() {
        generation++
        job?.cancel()
        job = null
        _state.value = State.Idle
    }

    /** Fecha o aviso de concluído ou de falha. */
    fun dismiss() {
        if (_state.value !is State.Working) _state.value = State.Idle
    }

    private fun reason(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("ENOSPC") || msg.contains("No space", ignoreCase = true) -> "Sem espaço no celular"
            e is SecurityException -> "Sem permissão para gravar em Music"
            e is java.io.IOException && msg.isNotBlank() && !msg.contains("/") -> msg
            else -> "Não foi possível cortar este arquivo"
        }
    }
}
