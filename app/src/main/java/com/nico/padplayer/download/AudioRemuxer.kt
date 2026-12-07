package com.nico.padplayer.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Copia o áudio AAC para um M4A comum, sem recodificar (faz o papel do FFmpeg).
 * O M4A do YouTube vem em fragmentos, que alguns aparelhos leem sem a duração;
 * e, quando só há MP4 com vídeo, aproveita apenas o áudio.
 */
object AudioRemuxer {

    suspend fun remux(source: File, target: File, expectedMs: Long) = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(source.path)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC
            } ?: throw IOException("Sem áudio AAC")
            extractor.selectTrack(index)

            val out = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = out
            val track = out.addTrack(extractor.getTrackFormat(index))
            out.start()

            val buffer = ByteBuffer.allocateDirect(256 * 1024)
            val info = MediaCodec.BufferInfo()
            var lastUs = 0L
            while (true) {
                ensureActive()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                lastUs = extractor.sampleTime
                info.set(0, size, lastUs, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                out.writeSampleData(track, buffer, info)
                extractor.advance()
            }
            out.stop()
            // Uma música cortada no meio só seria notada ao vivo
            if (lastUs == 0L || lastUs / 1000 < expectedMs - 5_000) throw IOException("Áudio incompleto")
        } finally {
            extractor.release()
            runCatching { muxer?.release() }
        }
    }
}
