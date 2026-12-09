package com.nico.padplayer.analysis

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Resultado da análise de uma música, como foi detectado ou corrigido pelo usuário.
 * [bpm] e [key] são null quando não deu para detectar (sem pulso claro, silêncio).
 * [beatMs] é onde cai uma batida (ms da música), para o click acompanhar; null nas análises antigas,
 * feitas antes do click.
 */
data class SongAnalysis(
    val bpm: Double?,
    val key: Key?,
    val altKey: Key?,
    val beatMs: Double? = null,
) {

    /** BPM ouvido com a velocidade [speedPercent] aplicada. */
    fun bpmAt(speedPercent: Int): Int? = bpm?.let { (it * speedPercent / 100).roundToInt() }

    /** Troca o tom pela segunda opção. */
    fun swapKey(): SongAnalysis = if (altKey == null) this else copy(key = altKey, altKey = key)

    /** Dá para tocar o click e a contagem junto com esta música. */
    val hasBeat: Boolean get() = bpm != null && beatMs != null

    /** Move as batidas do click em [deltaMs] (ajuste fino ou meia batida), dentro do intervalo entre batidas. */
    fun shiftBeat(deltaMs: Double): SongAnalysis {
        val b = bpm ?: return this
        val at = beatMs ?: return this
        val period = 60_000 / b
        return copy(beatMs = (((at + deltaMs) % period) + period) % period)
    }

    /**
     * Texto guardado nas preferências: "1;bpm;tom;segunda opção;batida", com vazio no que faltar.
     * A batida veio depois: as versões antigas do app leem só os quatro primeiros campos.
     */
    fun encode(): String = listOf(
        VERSION,
        bpm?.let { String.format(Locale.ROOT, "%.4f", it) } ?: "",
        key?.code?.toString() ?: "",
        altKey?.code?.toString() ?: "",
        beatMs?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "",
    ).joinToString(";")

    companion object {
        private const val VERSION = "1"

        /** Texto ilegível vira null: a música só aparece como "não analisada". */
        fun decode(text: String): SongAnalysis? {
            val parts = text.split(";")
            if (parts.size < 4 || parts[0] != VERSION) return null
            val bpm = parts[1].takeIf { it.isNotEmpty() }?.let {
                it.toDoubleOrNull()?.takeIf { b -> b in BpmDetector.MIN_ALLOWED..BpmDetector.MAX_ALLOWED }
                    ?: return null
            }
            // Campo vazio = sem tom; número inválido = texto ilegível
            val (key, alt) = parts.subList(2, 4).map { s ->
                if (s.isEmpty()) null else s.toIntOrNull()?.let { Key.fromCode(it) } ?: return null
            }
            // Batida ilegível só tira o click, não a análise
            val beat = parts.getOrNull(4)?.toDoubleOrNull()?.takeIf { bpm != null && it >= 0 && it.isFinite() }
            return SongAnalysis(bpm, key, alt, beat)
        }
    }
}
