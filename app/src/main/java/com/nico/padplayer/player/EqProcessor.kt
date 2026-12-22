package com.nico.padplayer.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Equalizador de 10 faixas, dentro do player, antes do [ClickProcessor] (o click fica de fora).
 * Roda na thread de áudio do ExoPlayer: nenhuma exceção pode sair daqui.
 *
 * Lê a curva de [Equalizer.curve] a cada pedaço de áudio; uma curva nova é alcançada numa passagem de
 * [TRANSITION_MS], sem estalo. Na curva plana, depois que a memória dos filtros se esvazia, só copia o som.
 * Aceita PCM de 16 bits, mono ou estéreo; outro formato passa direto.
 *
 * [fixed] é para exportar a faixa: a curva fica fixa, sem seguir os ajustes ao vivo; [protect] é o
 * *Evitar distorção* dela.
 */
@OptIn(UnstableApi::class)
class EqProcessor(fixed: List<Int>? = null, protect: Boolean = false) : BaseAudioProcessor() {

    private val fixedCurve = fixed?.let { EqRules.curve(it, protect) }

    /** Recomeçar direto no alvo, sem passagem: música nova, avanço, outro formato. */
    @Volatile
    private var restartPending = true

    private var rate = 0
    private var channels = 0
    private var started = false

    /** Curva que está sendo alcançada (comparada pela referência). */
    private var target: EqRules.Curve = EqRules.FLAT

    /** Ganhos (dB) e redução de volume em uso agora, e o ponto de partida da passagem. */
    private val cur = DoubleArray(EqRules.BANDS)
    private var curRed = 0.0
    private val from = DoubleArray(EqRules.BANDS)
    private var fromRed = 0.0
    private var stepFrame = 0L
    private var stepTotal = 0L
    private var moving = false

    /** Amostras que ainda passam pelos filtros depois de chegar na curva plana. */
    private var tailFrames = 0L
    private var bypass = true

    private val active = BooleanArray(EqRules.BANDS)
    /** b0, b1, b2, a1, a2 de cada faixa. */
    private val coef = DoubleArray(EqRules.BANDS * 5)
    /** x1, x2, y1, y2 de cada faixa, de cada canal. */
    private val mem = DoubleArray(2 * EqRules.BANDS * 4)
    private var linear = 1.0
    /** Ganhos dos coeficientes atuais: só refaz a faixa que mudou. */
    private val last = DoubleArray(EqRules.BANDS) { Double.NaN }

    /** Música nova ou avanço (chamado pela sink no flush): a próxima amostra já sai na curva atual. */
    fun discontinuity() {
        restartPending = true
    }

    private fun wanted(): EqRules.Curve = fixedCurve ?: Equalizer.curve

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount !in 1..2) {
            return AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        // Pedaço vazio (o pipeline passa o EMPTY_BUFFER, que pode ser o próprio buffer de saída ainda
        // não usado: copiar um buffer nele mesmo lança exceção e parava o player)
        if (bytes == 0) return
        val out = replaceOutputBuffer(bytes)
        try {
            process(inputBuffer, out)
        } catch (t: Throwable) {
            // Nunca derruba o som: o pedaço sai como entrou, e o próximo recomeça do alvo
            restartPending = true
            try {
                out.clear()
                inputBuffer.position(inputBuffer.limit() - bytes)
                out.put(inputBuffer)
            } catch (_: Throwable) {
                // Nem a cópia deu: o pedaço é descartado, mas o player segue
                out.clear()
                inputBuffer.position(inputBuffer.limit())
            }
        }
        out.flip()
    }

    private fun process(inputBuffer: ByteBuffer, out: ByteBuffer) {
        if (restartPending || !started) startAtTarget()

        val t = wanted()
        if (t !== target) retarget(t)

        if (bypass) {
            out.put(inputBuffer)
            return
        }

        val ch = channels
        val frames = inputBuffer.remaining() / (2 * ch)
        val input = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        inputBuffer.position(inputBuffer.limit())
        out.order(ByteOrder.nativeOrder())

        var done = 0
        while (done < frames) {
            val n = minOf(BLOCK, frames - done)
            advance(n)
            val g = linear
            for (i in 0 until n) {
                for (c in 0 until ch) {
                    var x = input.short.toDouble()
                    val base = c * EqRules.BANDS * 4
                    for (b in 0 until EqRules.BANDS) {
                        if (!active[b]) continue
                        val k = b * 5
                        val m = base + b * 4
                        val y = coef[k] * x + coef[k + 1] * mem[m] + coef[k + 2] * mem[m + 1] -
                            coef[k + 3] * mem[m + 2] - coef[k + 4] * mem[m + 3]
                        mem[m + 1] = mem[m]
                        mem[m] = x
                        mem[m + 3] = mem[m + 2]
                        mem[m + 2] = y
                        x = y
                    }
                    val s = (x * g).roundToLong().coerceIn(Short.MIN_VALUE.toLong(), Short.MAX_VALUE.toLong())
                    out.putShort(s.toShort())
                }
            }
            done += n
            if (endTail(n)) {
                // O resto do pedaço já sai copiado
                val rest = input.slice()
                out.put(rest)
                return
            }
        }
    }

    /** Começa direto no alvo, com a memória zerada e sem passagem. */
    private fun startAtTarget() {
        restartPending = false
        started = true
        rate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        for (b in 0 until EqRules.BANDS) active[b] = EqRules.bandActive(b, rate)
        target = wanted()
        target.gains.copyInto(cur)
        curRed = target.reductionDb
        moving = false
        tailFrames = 0
        mem.fill(0.0)
        bypass = target.isFlat
        updateCoefficients(all = true)
    }

    /** Alvo novo: a passagem recomeça do ponto em que está. */
    private fun retarget(t: EqRules.Curve) {
        target = t
        val same = curRed == t.reductionDb && (0 until EqRules.BANDS).all { cur[it] == t.gains[it] }
        if (same) return
        cur.copyInto(from)
        fromRed = curRed
        stepFrame = 0
        stepTotal = maxOf(1L, rate.toLong() * TRANSITION_MS / 1000)
        moving = true
        tailFrames = 0
        if (bypass) {
            // Saindo da cópia: filtros em 0 dB com a memória zerada dão exatamente a mesma saída
            mem.fill(0.0)
            bypass = false
            updateCoefficients(all = true)
        }
    }

    /** Anda [n] amostras na passagem e refaz os coeficientes que mudaram. */
    private fun advance(n: Int) {
        if (!moving) return
        stepFrame += n
        val f = (stepFrame.toDouble() / stepTotal).coerceAtMost(1.0)
        val t = target
        for (b in 0 until EqRules.BANDS) cur[b] = from[b] + (t.gains[b] - from[b]) * f
        curRed = fromRed + (t.reductionDb - fromRed) * f
        if (f >= 1.0) {
            moving = false
            t.gains.copyInto(cur)
            curRed = t.reductionDb
            if (t.isFlat) tailFrames = rate.toLong() * FLAT_TAIL_MS / 1000
        }
        updateCoefficients(all = false)
    }

    /** Conta a cauda da curva plana; true quando acabou e o som passa a ser copiado. */
    private fun endTail(n: Int): Boolean {
        if (moving || tailFrames <= 0) return false
        tailFrames -= n
        if (tailFrames > 0) return false
        mem.fill(0.0)
        bypass = true
        return true
    }

    private fun updateCoefficients(all: Boolean) {
        for (b in 0 until EqRules.BANDS) {
            if (!all && cur[b] == last[b]) continue
            last[b] = cur[b]
            EqRules.peakingCoefficients(EqRules.FREQS[b].toDouble(), cur[b], rate, coef, b * 5)
        }
        linear = 10.0.pow(curRed / 20)
    }

    override fun onFlush() {
        // Flush interno (tom ou velocidade mudando tocando): mantém a memória e a passagem.
        // Só recomeça se o formato mudou.
        val f = inputAudioFormat
        if (!started || f.sampleRate != rate || f.channelCount != channels) restartPending = true
    }

    override fun onReset() {
        started = false
        restartPending = true
    }

    companion object {
        const val TRANSITION_MS = 200L
        const val FLAT_TAIL_MS = 300L

        /** Coeficientes refeitos a cada tantas amostras durante a passagem. */
        const val BLOCK = 32
    }
}
