package com.nico.padplayer.trim

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.nico.padplayer.player.ClickProcessor
import com.nico.padplayer.player.EqProcessor
import com.nico.padplayer.player.Tempo
import com.nico.padplayer.player.Transpose
import java.nio.ByteBuffer

/**
 * Equalizador, tom, velocidade e click aplicados à faixa exportada, com os mesmos processadores e na mesma ordem do
 * player (equalizador, click e depois o Sonic): o arquivo soa como no app. Serve para uma exportação só.
 *
 * [eq] são os ganhos do equalizador no momento em que o nome foi confirmado; null não equaliza.
 * [eqProtect] é o *Evitar distorção* do mesmo momento.
 *
 * O click conta as amostras desde o começo do arquivo, como a análise que achou as batidas.
 */
@OptIn(UnstableApi::class)
class SongEffects(
    semitones: Int,
    speed: Int,
    click: Click? = null,
    eq: List<Int>? = null,
    eqProtect: Boolean = false,
) {
    data class Click(val grid: ClickProcessor.Grid, val mix: ClickProcessor.Mix)

    private val equalizer = eq?.let { EqProcessor(fixed = it, protect = eqProtect) }
    private val clicker = click?.let { c -> ClickProcessor(c.mix).apply { grid = c.grid } }
    private val sonic = SonicAudioProcessor().apply {
        setSpeed(Tempo.factor(speed))
        setPitch(Transpose.pitchFactor(semitones))
    }
    private var chain: List<AudioProcessor> = emptyList()

    /** Prepara para PCM de 16 bits e devolve quantos canais saem; a taxa não muda. */
    fun configure(sampleRate: Int, channels: Int): Int {
        var format = AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT)
        chain = listOfNotNull(equalizer, clicker, sonic).filter { p ->
            val out = p.configure(format)
            p.isActive.also { if (it) format = out }
        }
        chain.forEach { it.flush() }
        clicker?.markInput(0)
        return format.channelCount
    }

    /** Consome [pcm]; o resultado vale até a próxima chamada. null se ainda não há o que gravar. */
    fun process(pcm: ByteBuffer): ByteBuffer? {
        var buffer = pcm
        for (p in chain) {
            p.queueInput(buffer)
            buffer = p.output
            if (!buffer.hasRemaining()) return null
        }
        return buffer
    }

    /** Fim da música: o resto do som que os processadores seguravam. Chame uma vez só. */
    fun finish(): ByteBuffer? {
        var tail: ByteBuffer? = null
        for (p in chain) {
            tail?.let { p.queueInput(it) }
            p.queueEndOfStream()
            tail = p.output.takeIf { it.hasRemaining() }
        }
        return tail
    }
}
