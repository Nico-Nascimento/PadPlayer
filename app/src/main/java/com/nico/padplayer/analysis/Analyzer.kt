package com.nico.padplayer.analysis

import android.content.Context
import android.net.Uri
import android.util.Log
import com.nico.padplayer.data.SongSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Detecta o BPM e o tom de uma música (uma por vez) e guarda em [SongSettings].
 * Roda no mesmo processo da música: nenhuma falha daqui pode escapar. Chame só na thread principal.
 */
object Analyzer {
    private const val TAG = "Analyzer"

    sealed interface State {
        data object Idle : State
        data class Working(val uri: String, val progress: Float) : State
        data class Failed(val uri: String, val reason: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = MainScope()
    private var job: Job? = null

    /** Muda a cada análise: uma cancelada não mexe mais no estado. */
    @Volatile
    private var generation = 0

    fun start(context: Context, uri: String) {
        if (_state.value is State.Working) return
        val app = context.applicationContext
        val working = State.Working(uri, 0f)
        _state.value = working
        val gen = ++generation
        fun current() = generation == gen
        job = scope.launch {
            try {
                val result = AudioAnalyzer.analyze(app, Uri.parse(uri)) { p ->
                    // Vem da thread da análise; o StateFlow aceita
                    if (current()) _state.value = working.copy(progress = p)
                }
                if (current()) {
                    SongSettings.setAnalysis(uri, result)
                    _state.value = State.Idle
                }
            } catch (e: CancellationException) {
                // cancel() já mudou o estado
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao analisar $uri", e)
                if (current()) _state.value = State.Failed(uri, reason(e))
            }
        }
    }

    fun cancel() {
        generation++
        job?.cancel()
        job = null
        _state.value = State.Idle
    }

    private fun reason(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            e is SecurityException -> "Sem permissão para ler o arquivo"
            e is java.io.IOException && msg.isNotBlank() && !msg.contains("/") -> msg
            else -> "Não foi possível analisar este arquivo"
        }
    }
}
