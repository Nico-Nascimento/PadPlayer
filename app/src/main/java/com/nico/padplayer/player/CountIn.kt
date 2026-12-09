package com.nico.padplayer.player

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/**
 * Toca a contagem antes da música, num AudioTrack próprio, e avisa quando a música deve entrar.
 * O momento é medido pelo que o AudioTrack já tocou, não pelo relógio: os dois sons passam pelo mesmo
 * caminho até o fone. Se o som travar ou falhar, a música entra mesmo assim. Só na thread principal.
 */
object CountIn {
    private const val TAG = "CountIn"

    /** Pedaço escrito de cada vez, em amostras. */
    private const val CHUNK = 512

    /** Silêncio depois do ponto de entrada da música, para o último click não ser cortado. */
    private const val TAIL_MS = 300

    /** A música entra no máximo isto depois do previsto, mesmo se o AudioTrack não andar. */
    private const val MAX_LATE_MS = 1_500L

    private val _beat = MutableStateFlow<Int?>(null)

    /** Click da contagem que está soando (1, 2, 3…), ou null fora da contagem. */
    val beat: StateFlow<Int?> = _beat.asStateFlow()

    private var job: Job? = null
    private var writer: Writer? = null

    /**
     * Começa a contagem de [beats] clicks para uma música de [bpm] com uma batida em [beatMs], tocada a
     * [speed]. [onStart] é chamado quando a música deve entrar, a não ser que [cancel] venha antes.
     */
    fun start(
        scope: CoroutineScope,
        bpm: Double,
        beatMs: Double,
        beats: Int,
        speed: Float,
        volume: Float,
        onStart: () -> Unit,
    ) {
        cancel()
        val startMs = Metronome.countInStartMs(bpm, beatMs, beats, speed)
        val periodMs = Metronome.countInPeriodMs(bpm, speed)
        val w = try {
            Writer(beats, periodMs, startMs, Click.gain.value, Click.output.value, volume).also { it.begin() }
        } catch (e: Exception) {
            // Sem a contagem, a música entra já: silêncio no lugar dela seria pior
            Log.w(TAG, "Contagem não tocou", e)
            onStart()
            return
        }
        writer = w
        _beat.value = 1
        job = scope.launch {
            val t0 = SystemClock.uptimeMillis()
            while (true) {
                val head = w.headFrames()
                _beat.value = (head / w.periodFrames + 1).toInt().coerceIn(1, beats)
                if (head >= w.startFrame) break
                if (SystemClock.uptimeMillis() - t0 > startMs + MAX_LATE_MS) {
                    Log.w(TAG, "Contagem travou em $head de ${w.startFrame}")
                    break
                }
                val leftMs = (w.startFrame - head) * 1000 / w.rate
                delay(if (leftMs > 40) minOf(leftMs - 25, 50) else 1)
            }
            _beat.value = null
            job = null
            writer = null
            // O fim do último click ainda pode estar a caminho do fone
            scope.launch {
                delay(TAIL_MS.toLong())
                w.stop()
            }
            onStart()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        writer?.stop()
        writer = null
        _beat.value = null
    }

    /** O AudioTrack e a thread que escreve nele. */
    private class Writer(
        val beats: Int,
        periodMs: Double,
        startMs: Double,
        gain: Float,
        val output: Metronome.Output,
        volume: Float,
    ) {
        val rate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it in 8_000..192_000 }
            ?: 48_000
        val periodFrames = (periodMs * rate / 1000).roundToLong().coerceAtLeast(1)
        val startFrame = (startMs * rate / 1000).roundToLong()
        private val total = startFrame + TAIL_MS * rate / 1000
        private val click = Metronome.clickWave(rate).map { it * gain }.toFloatArray()
        private val accent = Metronome.clickWave(rate, accent = true).map { it * gain }.toFloatArray()

        @Volatile
        private var stopped = false
        private val track: AudioTrack
        private var thread: Thread? = null

        init {
            val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                // ~0,1 s: o bastante para não faltar som, sem atrasar a parada
                .setBufferSizeInBytes(maxOf(minBuf, rate * 4 / 10))
                .build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                throw IllegalStateException("AudioTrack não iniciou")
            }
            track.setVolume(volume)
        }

        private var written = 0L
        private val chunk = ShortArray(CHUNK * 2)

        /** Enche o buffer, dá play e segue escrevendo em outra thread. */
        fun begin() {
            try {
                fill()
                track.play()
            } catch (e: Exception) {
                track.release()
                throw e
            }
            thread = Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                try {
                    while (!stopped && written < total) {
                        if (!fill()) Thread.sleep(5)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Falha ao escrever a contagem", e)
                }
            }, "CountIn").also { it.start() }
        }

        fun headFrames(): Long = if (stopped) 0 else track.playbackHeadPosition.toLong() and 0xffffffffL

        /** Escreve o que couber sem esperar; false se o buffer estava cheio. */
        @Synchronized
        private fun fill(): Boolean {
            var any = false
            while (!stopped && written < total) {
                val n = minOf(CHUNK.toLong(), total - written).toInt()
                render(written, n)
                val done = track.write(chunk, 0, n * 2, AudioTrack.WRITE_NON_BLOCKING)
                if (done < 0) throw IllegalStateException("write: $done")
                if (done == 0) break
                // Escreveu só uma parte: o resto é refeito no próximo pedaço
                written += done / 2
                any = true
                if (done < n * 2) break
            }
            return any
        }

        /** Monta [n] amostras a partir de [from]: os clicks nas batidas da contagem, silêncio no resto. */
        private fun render(from: Long, n: Int) {
            for (i in 0 until n) {
                val f = from + i
                val beat = f / periodFrames
                val since = (f - beat * periodFrames).toInt()
                val wave = if (beat == 0L) accent else click
                val c = if (beat < beats && since < wave.size) wave[since] else 0f
                val s = Metronome.mix(0, c)
                chunk[2 * i] = if (output == Metronome.Output.RIGHT) 0 else s
                chunk[2 * i + 1] = if (output == Metronome.Output.LEFT) 0 else s
            }
        }

        fun stop() {
            if (stopped) return
            stopped = true
            // Espera a thread sair do write antes de soltar o AudioTrack
            runCatching { thread?.join(200) }
            synchronized(this) {
                runCatching { track.pause() }
                runCatching { track.flush() }
                runCatching { track.release() }
            }
        }
    }
}
