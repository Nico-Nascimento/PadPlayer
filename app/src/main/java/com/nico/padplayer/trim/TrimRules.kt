package com.nico.padplayer.trim

import com.nico.padplayer.player.Tempo
import com.nico.padplayer.player.Transpose

// Regras sem dependência do Android, para poderem ser testadas no PC.

/** Menor trecho que pode ser salvo. */
const val MIN_CUT_MS = 1_000L

/** Fade mínimo nas pontas, mesmo com "Sem fade": evita o estalo de cortar no meio da onda. */
const val MIN_FADE_MS = 15L

/** Trecho escolhido e os fades, em milissegundos. */
data class Cut(
    val startMs: Long,
    val endMs: Long,
    val fadeInMs: Long = 0,
    val fadeOutMs: Long = 0,
) {
    val lengthMs get() = endMs - startMs
}

/** Mantém o trecho dentro da música e com pelo menos [MIN_CUT_MS]; mexe no lado que não foi arrastado. */
fun clampCut(startMs: Long, endMs: Long, durationMs: Long, movedStart: Boolean): Pair<Long, Long> {
    val min = MIN_CUT_MS.coerceAtMost(durationMs)
    if (movedStart) {
        val end = endMs.coerceIn(min, durationMs)
        return startMs.coerceIn(0, end - min) to end
    }
    val start = startMs.coerceIn(0, durationMs - min)
    return start to endMs.coerceIn(start + min, durationMs)
}

/**
 * Volume do quadro [frame] (0 = início do trecho) em um trecho de [total] quadros.
 * A curva quadrática soa mais natural que a linear: o volume some devagar no fim.
 */
fun fadeGain(frame: Long, total: Long, fadeInFrames: Long, fadeOutFrames: Long): Float {
    var gain = 1f
    if (fadeInFrames > 0 && frame < fadeInFrames) {
        val x = frame.toFloat() / fadeInFrames
        gain = x * x
    }
    val left = total - 1 - frame
    if (fadeOutFrames > 0 && left < fadeOutFrames) {
        val x = (left.coerceAtLeast(0)).toFloat() / fadeOutFrames
        gain = minOf(gain, x * x)
    }
    return gain
}

/** Quadros de áudio em [ms] milissegundos. */
fun framesIn(ms: Long, sampleRate: Int): Long = ms * sampleRate / 1000

/** "1:05,3": com décimos, para acertar o ponto do corte. */
fun formatCutTime(ms: Long): String {
    val tenths = (ms.coerceAtLeast(0) + 50) / 100
    val m = tenths / 600
    val s = (tenths / 10) % 60
    return "%d:%02d,%d".format(m, s, tenths % 10)
}

/** Nome sugerido para a música cortada. */
fun cutName(original: String): String = "$original (cortada)"

/** Nome sugerido para a faixa exportada: "Música (Tom +2, Vel. 90%, EQ)". */
fun exportName(original: String, semitones: Int, speed: Int, click: Boolean, eq: Boolean = false): String {
    val changes = exportChanges(semitones, speed, click, eq)
    return if (changes.isEmpty()) original else "$original (${changes.joinToString(", ")})"
}

/** O que muda na faixa exportada; vazio = igual à original. */
fun exportChanges(semitones: Int, speed: Int, click: Boolean, eq: Boolean = false): List<String> = listOfNotNull(
    Transpose.shortLabel(semitones).takeIf { semitones != 0 },
    Tempo.shortLabel(speed).takeIf { speed != Tempo.NORMAL },
    "Click".takeIf { click },
    "EQ".takeIf { eq },
)
