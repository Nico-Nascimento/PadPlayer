package com.nico.padplayer.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Soma o click às batidas da música, dentro do próprio player: assim ele cai na amostra certa, segue o
 * avanço e a velocidade, e entra e sai junto com o fade do deck. Também separa os lados (click num, música
 * em mono no outro). Roda na thread de áudio do ExoPlayer, antes da mudança de velocidade e de tom.
 *
 * Desligado, só copia o som. Sai sempre em estéreo; formatos que não sejam 16 bits mono ou estéreo
 * passam direto, sem click.
 *
 * [fixed] é para exportar a faixa: click sempre ligado, sem seguir os ajustes ao vivo de [Click].
 */
@OptIn(UnstableApi::class)
class ClickProcessor(private val fixed: Mix? = null) : BaseAudioProcessor() {

    /** Volume e saída do click. */
    data class Mix(val gain: Float, val output: Metronome.Output)

    /** Batidas da música que está neste deck. */
    data class Grid(val bpm: Double, val beatMs: Double)

    /** Definida pela thread principal; null = música sem BPM, sem click. */
    @Volatile
    var grid: Grid? = null

    /** Ponto da música (µs) da próxima amostra que chega, avisado pela [ClickSink] a cada pedaço novo. */
    @Volatile
    private var pendingMarkUs = C.TIME_UNSET

    /** Amostra da música (contada a partir do início) da próxima que chega. */
    private var frame = 0L
    private var synced = false
    private var wave = FloatArray(0)
    private var waveRate = 0

    fun markInput(mediaTimeUs: Long) {
        pendingMarkUs = mediaTimeUs
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount !in 1..2) {
            return AudioFormat.NOT_SET
        }
        return AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        val frames = inputBuffer.remaining() / (2 * channels)
        val input = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        inputBuffer.position(inputBuffer.limit())
        val out = replaceOutputBuffer(frames * 4)

        val mark = pendingMarkUs
        if (mark != C.TIME_UNSET) {
            pendingMarkUs = C.TIME_UNSET
            val markFrame = mark * rate / 1_000_000
            // Diferença pequena é só o fim do pedaço anterior que o corte de silêncio do ExoPlayer segurou:
            // a contagem continua. Grande é avanço ou recomeço da música.
            if (!synced || abs(markFrame - frame) > rate / RESYNC_DIVISOR) {
                frame = markFrame
                synced = true
            }
        }

        val g = grid
        val output = fixed?.output ?: Click.output.value
        val on = synced && g != null && (fixed != null || Click.enabled.value)
        val gain = fixed?.gain ?: Click.gain.value
        if (on && waveRate != rate) {
            wave = Metronome.clickWave(rate)
            waveRate = rate
        }

        for (i in 0 until frames) {
            val l = input.short.toInt()
            val r = if (channels == 2) input.short.toInt() else l
            if (!on) {
                out.putShort(l.toShort())
                out.putShort(r.toShort())
            } else {
                val since = Metronome.framesSinceBeat(frame + i, rate, g!!.bpm, g.beatMs)
                val c = if (since in wave.indices) wave[since.toInt()] * gain else 0f
                when (output) {
                    Metronome.Output.BOTH -> {
                        out.putShort(Metronome.mix(l, c))
                        out.putShort(Metronome.mix(r, c))
                    }
                    Metronome.Output.LEFT -> {
                        out.putShort(Metronome.mix(0, c))
                        out.putShort(((l + r) / 2).toShort())
                    }
                    Metronome.Output.RIGHT -> {
                        out.putShort(((l + r) / 2).toShort())
                        out.putShort(Metronome.mix(0, c))
                    }
                }
            }
        }
        frame += frames
        out.flip()
    }

    override fun onFlush() {
        // Avanço na música: a próxima marca diz onde ela está
        synced = false
    }

    override fun onReset() {
        synced = false
        pendingMarkUs = C.TIME_UNSET
    }

    private companion object {
        /** Diferença acima de 1/10 s entre a contagem e a marca: a música pulou. */
        const val RESYNC_DIVISOR = 10
    }
}

/**
 * Passa ao [ClickProcessor] o ponto da música de cada pedaço de áudio. O ExoPlayer soma a cada música
 * um deslocamento ao tempo dos pedaços; [setOutputStreamOffsetUs] diz qual é. No flush (música nova ou
 * avanço), avisa o [EqProcessor].
 */
@OptIn(UnstableApi::class)
private class ClickSink(
    sink: AudioSink,
    private val click: ClickProcessor,
    private val eq: EqProcessor,
) : ForwardingAudioSink(sink) {
    private var offsetUs = 0L
    private var lastBuffer: ByteBuffer? = null
    private var lastTimeUs = C.TIME_UNSET

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        offsetUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // O mesmo pedaço volta enquanto não couber todo: só o primeiro envio marca
        if (buffer !== lastBuffer || presentationTimeUs != lastTimeUs) {
            lastBuffer = buffer
            lastTimeUs = presentationTimeUs
            click.markInput(presentationTimeUs - offsetUs)
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun flush() {
        // Música nova ou avanço: o equalizador recomeça direto na curva atual (sem os ganhos de antes)
        eq.discontinuity()
        lastBuffer = null
        lastTimeUs = C.TIME_UNSET
        super.flush()
    }

    override fun reset() {
        eq.discontinuity()
        lastBuffer = null
        lastTimeUs = C.TIME_UNSET
        super.reset()
    }
}

/**
 * Renderers padrão, com o [EqProcessor] e depois o [ClickProcessor] no caminho do áudio: o click fica
 * fora do equalizador.
 */
@OptIn(UnstableApi::class)
class ClickRenderersFactory(
    context: Context,
    private val eq: EqProcessor,
    private val click: ClickProcessor,
) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink = ClickSink(
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(eq, click))
            .build(),
        click,
        eq,
    )
}
