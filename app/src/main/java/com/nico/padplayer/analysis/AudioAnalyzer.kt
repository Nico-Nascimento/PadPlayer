package com.nico.padplayer.analysis

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteOrder

/** Decodifica a música com o MediaCodec, em mono e ~11 kHz, e detecta o BPM e o tom. */
object AudioAnalyzer {
    private const val TIMEOUT_US = 0L

    /** Taxa usada na análise: as notas e os ataques que interessam cabem nela. */
    private const val TARGET_RATE = 11_025

    /** Pads longos: o começo basta para o tom, e a análise não demora sem fim. */
    const val MAX_SECONDS = 10 * 60

    /** [onProgress] recebe de 0 a 1, na thread da análise. */
    suspend fun analyze(context: Context, source: Uri, onProgress: (Float) -> Unit): SongAnalysis =
        withContext(Dispatchers.IO) {
            // Sem pontos de suspensão abaixo: tudo roda nesta mesma thread
            val tid = Process.myTid()
            val oldPriority = Process.getThreadPriority(tid)
            // A música do culto pode estar tocando: a análise cede o processador
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)

            val extractor = MediaExtractor()
            var decoder: MediaCodec? = null
            try {
                extractor.setDataSource(context, source, null)
                val index = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: throw IOException("Sem áudio no arquivo")
                extractor.selectTrack(index)
                val inFormat = extractor.getTrackFormat(index)
                val maxUs = MAX_SECONDS * 1_000_000L
                val totalUs = (if (inFormat.containsKey(MediaFormat.KEY_DURATION))
                    inFormat.getLong(MediaFormat.KEY_DURATION) else 0L)
                    .let { if (it <= 0) maxUs else minOf(it, maxUs) }

                val dec = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
                decoder = dec
                dec.configure(inFormat, null, null, 0)
                dec.start()

                var features: FeatureExtractor? = null
                var channels = 1
                var float = false
                /** Amostras somadas para cada uma que vai à análise (redução da taxa). */
                var factor = 1
                var acc = 0f
                var accCount = 0

                fun setup(format: MediaFormat) {
                    val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
                        format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                    float = when (encoding) {
                        AudioFormat.ENCODING_PCM_16BIT -> false
                        AudioFormat.ENCODING_PCM_FLOAT -> true
                        else -> throw IOException("Formato de áudio não suportado")
                    }
                    factor = (rate / TARGET_RATE).coerceAtLeast(1)
                    features = FeatureExtractor(rate.toDouble() / factor)
                }

                var inputDone = false
                var outputDone = false
                val info = MediaCodec.BufferInfo()
                while (!outputDone) {
                    ensureActive()
                    var progress = false

                    if (!inputDone) {
                        val i = dec.dequeueInputBuffer(TIMEOUT_US)
                        if (i >= 0) {
                            progress = true
                            val size = extractor.readSampleData(dec.getInputBuffer(i)!!, 0)
                            val time = extractor.sampleTime
                            if (size < 0 || time > maxUs) {
                                dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                dec.queueInputBuffer(i, 0, size, time, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val o = dec.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        progress = true
                        setup(dec.outputFormat)
                    } else if (o >= 0) {
                        progress = true
                        if (features == null) setup(dec.outputFormat)
                        val fx = features!!
                        if (info.size > 0) {
                            val buf = dec.getOutputBuffer(o)!!
                            buf.position(info.offset).limit(info.offset + info.size)
                            val pcm = buf.slice().order(ByteOrder.nativeOrder())
                            // Mono pela média dos canais; taxa reduzida pela média de [factor] amostras
                            if (float) {
                                val s = pcm.asFloatBuffer()
                                val frames = s.remaining() / channels
                                for (k in 0 until frames) {
                                    var sum = 0f
                                    for (c in 0 until channels) sum += s.get(k * channels + c)
                                    acc += sum / channels
                                    if (++accCount == factor) {
                                        fx.feed(acc / factor); acc = 0f; accCount = 0
                                    }
                                }
                            } else {
                                val s = pcm.asShortBuffer()
                                val frames = s.remaining() / channels
                                for (k in 0 until frames) {
                                    var sum = 0f
                                    for (c in 0 until channels) sum += s.get(k * channels + c)
                                    acc += sum / (channels * 32768f)
                                    if (++accCount == factor) {
                                        fx.feed(acc / factor); acc = 0f; accCount = 0
                                    }
                                }
                            }
                            onProgress((info.presentationTimeUs.toFloat() / totalUs).coerceIn(0f, 1f))
                        }
                        dec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    if (!progress) Thread.sleep(2)
                }

                val result = features?.result() ?: throw IOException("Nada para analisar neste arquivo")
                onProgress(1f)
                val guess = KeyDetector.detect(result.chroma)
                val bpm = BpmDetector.detect(result.onset, result.frameRate)
                // A grade também afina o BPM: com ele um pouco errado, o click escorregaria
                val grid = bpm?.let { BeatGrid.fit(result.onset, result.frameRate, it) }
                SongAnalysis(
                    bpm = grid?.bpm ?: bpm,
                    key = guess?.key,
                    altKey = guess?.alternative,
                    beatMs = grid?.offsetMs,
                )
            } finally {
                runCatching { decoder?.stop() }
                runCatching { decoder?.release() }
                extractor.release()
                Process.setThreadPriority(tid, oldPriority)
            }
        }
}
