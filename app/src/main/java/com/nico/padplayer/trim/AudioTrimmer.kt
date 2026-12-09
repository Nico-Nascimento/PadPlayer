package com.nico.padplayer.trim

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Corta um trecho do áudio e grava em um M4A (AAC). Decodifica e codifica de novo, com o
 * MediaCodec do próprio Android: assim o corte é preciso em MP3 e M4A e dá para aplicar fades.
 */
object AudioTrimmer {
    /** As etapas não esperam: quando nenhuma avança, o laço dorme um pouco. */
    private const val TIMEOUT_US = 0L

    /** [onProgress] recebe de 0 a 1, na thread do corte. */
    suspend fun trim(
        context: Context,
        source: Uri,
        cut: Cut,
        target: File,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        // Sem pontos de suspensão abaixo: tudo roda nesta mesma thread
        val tid = Process.myTid()
        val oldPriority = Process.getThreadPriority(tid)
        // A música do culto pode estar tocando: o corte cede o processador
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, source, null)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("Sem áudio no arquivo")
            extractor.selectTrack(index)
            val inFormat = extractor.getTrackFormat(index)

            val dec = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
            decoder = dec
            dec.configure(inFormat, null, null, 0)
            dec.start()

            val startUs = cut.startMs * 1000
            val endUs = cut.endMs * 1000
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val out = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = out
            var muxTrack = -1

            // Formato do PCM que sai do decodificador; o codificador é criado com ele
            var sampleRate = 0
            var channels = 0
            var totalFrames = 0L
            var fadeInFrames = 0L
            var fadeOutFrames = 0L

            /** PCM já cortado e com fade, esperando espaço no codificador. */
            var pending: ByteBuffer? = null
            var framesQueued = 0L

            var inputDone = false
            var decodeDone = false
            var encoderInputDone = false
            var encodeDone = false
            val info = MediaCodec.BufferInfo()

            fun startEncoder(format: MediaFormat) {
                if (format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    format.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT
                ) throw IOException("Formato de áudio não suportado")
                sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                totalFrames = framesIn(cut.lengthMs, sampleRate)
                fadeInFrames = framesIn(maxOf(cut.fadeInMs, MIN_FADE_MS), sampleRate)
                fadeOutFrames = framesIn(maxOf(cut.fadeOutMs, MIN_FADE_MS), sampleRate)

                val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels)
                f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                f.setInteger(MediaFormat.KEY_BIT_RATE, if (channels == 1) 128_000 else 256_000)
                f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                encoder = enc
                enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                enc.start()
            }

            /** Copia o trecho que cai dentro do corte, já com o fade. */
            fun takePcm(buffer: ByteBuffer, ptsUs: Long): ByteBuffer? {
                val samples = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                val frames = samples.remaining() / channels
                val first = (ptsUs - startUs) * sampleRate / 1_000_000
                val from = (-first).coerceIn(0, frames.toLong()).toInt()
                val to = (totalFrames - first).coerceIn(0, frames.toLong()).toInt()
                if (first + frames >= totalFrames) decodeDone = true
                if (to <= from) return null

                val result = ByteBuffer.allocate((to - from) * channels * 2).order(ByteOrder.nativeOrder())
                val dst = result.asShortBuffer()
                for (k in from until to) {
                    val gain = fadeGain(first + k, totalFrames, fadeInFrames, fadeOutFrames)
                    for (c in 0 until channels) {
                        val s = samples.get(k * channels + c)
                        dst.put(if (gain >= 1f) s else (s * gain).toInt().toShort())
                    }
                }
                onProgress(((first + to).toFloat() / totalFrames).coerceIn(0f, 1f))
                return result
            }

            while (!encodeDone) {
                ensureActive()
                var progress = false

                // 1. Arquivo -> decodificador (para de ler ao passar do fim do trecho)
                if (!inputDone && !decodeDone) {
                    val i = dec.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        progress = true
                        val size = extractor.readSampleData(dec.getInputBuffer(i)!!, 0)
                        val time = extractor.sampleTime
                        if (size < 0 || time > endUs) {
                            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(i, 0, size, time, 0)
                            extractor.advance()
                        }
                    }
                }

                // 2. Decodificador -> PCM cortado
                if (pending == null && !decodeDone) {
                    val o = dec.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && encoder == null) {
                        progress = true
                        startEncoder(dec.outputFormat)
                    } else if (o >= 0) {
                        progress = true
                        if (encoder == null) startEncoder(dec.outputFormat)
                        if (info.size > 0) {
                            val buf = dec.getOutputBuffer(o)!!
                            buf.position(info.offset).limit(info.offset + info.size)
                            pending = takePcm(buf.slice(), info.presentationTimeUs)
                        }
                        dec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) decodeDone = true
                    }
                }

                val enc = encoder
                if (enc == null) {
                    if (decodeDone) throw IOException("Nada para gravar neste trecho")
                    if (!progress) Thread.sleep(2)
                    continue
                }

                // 3. PCM -> codificador
                if (!encoderInputDone && (pending != null || decodeDone)) {
                    val i = enc.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        progress = true
                        val pcm = pending
                        if (pcm != null) {
                            val dst = enc.getInputBuffer(i)!!
                            val frameBytes = channels * 2
                            val bytes = minOf(pcm.remaining(), dst.remaining() / frameBytes * frameBytes)
                            val chunk = pcm.duplicate()
                            chunk.limit(chunk.position() + bytes)
                            dst.put(chunk)
                            pcm.position(pcm.position() + bytes)
                            val ptsUs = framesQueued * 1_000_000 / sampleRate
                            enc.queueInputBuffer(i, 0, bytes, ptsUs, 0)
                            framesQueued += bytes / frameBytes
                            if (!pcm.hasRemaining()) pending = null
                        } else {
                            val ptsUs = framesQueued * 1_000_000 / sampleRate
                            enc.queueInputBuffer(i, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            encoderInputDone = true
                        }
                    }
                }

                // 4. Codificador -> arquivo
                val o = enc.dequeueOutputBuffer(info, TIMEOUT_US)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    progress = true
                    muxTrack = out.addTrack(enc.outputFormat)
                    out.start()
                } else if (o >= 0) {
                    progress = true
                    val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (info.size > 0 && !config) {
                        if (muxTrack < 0) throw IOException("Codificador sem formato")
                        val buf = enc.getOutputBuffer(o)!!
                        buf.position(info.offset).limit(info.offset + info.size)
                        out.writeSampleData(muxTrack, buf, info)
                    }
                    enc.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) encodeDone = true
                }
                if (!progress) Thread.sleep(2)
            }

            if (muxTrack < 0 || framesQueued == 0L) throw IOException("Nada para gravar neste trecho")
            out.stop()
            onProgress(1f)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { muxer?.release() }
            extractor.release()
            Process.setThreadPriority(tid, oldPriority)
        }
    }
}
