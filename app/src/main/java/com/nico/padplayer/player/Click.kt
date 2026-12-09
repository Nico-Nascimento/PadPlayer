package com.nico.padplayer.player

import com.nico.padplayer.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ajustes do click e da contagem. A thread de áudio lê os valores direto dos StateFlows.
 *
 * Ligar o click e a contagem não fica salvo: um click esquecido ligado sairia na mesa de som do próximo
 * culto. O volume, a saída e o número de batidas da contagem ficam.
 */
object Click {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _countIn = MutableStateFlow(false)
    val countIn: StateFlow<Boolean> = _countIn.asStateFlow()

    private val _countInBeats = MutableStateFlow(Metronome.DEFAULT_COUNT_IN)
    val countInBeats: StateFlow<Int> = _countInBeats.asStateFlow()

    private val _gain = MutableStateFlow(Metronome.DEFAULT_GAIN)
    val gain: StateFlow<Float> = _gain.asStateFlow()

    private val _output = MutableStateFlow(Metronome.Output.BOTH)
    val output: StateFlow<Metronome.Output> = _output.asStateFlow()

    /** Depois de [Settings.init]. */
    fun init() {
        _countInBeats.value = Settings.countInBeats.takeIf { it in Metronome.COUNT_IN_CHOICES }
            ?: Metronome.DEFAULT_COUNT_IN
        _gain.value = Settings.clickGain.coerceIn(0f, 1f)
        _output.value = runCatching { Metronome.Output.valueOf(Settings.clickOutput) }
            .getOrDefault(Metronome.Output.BOTH)
    }

    fun setEnabled(on: Boolean) {
        _enabled.value = on
    }

    fun setCountIn(on: Boolean) {
        _countIn.value = on
    }

    fun setCountInBeats(beats: Int) {
        if (beats !in Metronome.COUNT_IN_CHOICES) return
        Settings.countInBeats = beats
        _countInBeats.value = beats
    }

    fun setGain(g: Float) {
        val v = g.coerceIn(0f, 1f)
        Settings.clickGain = v
        _gain.value = v
    }

    fun setOutput(o: Metronome.Output) {
        Settings.clickOutput = o.name
        applyOutput(o)
    }

    /** Muda a saída sem gravar (testes). */
    internal fun applyOutput(o: Metronome.Output) {
        _output.value = o
    }
}
