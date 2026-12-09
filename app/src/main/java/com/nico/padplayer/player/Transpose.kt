package com.nico.padplayer.player

import kotlin.math.abs
import kotlin.math.pow

/** Regras da mudança de tom, em semitons (0 = tom original). */
object Transpose {
    const val MIN = -6
    const val MAX = 6

    /** Até aqui o som continua natural; acima disso fica artificial. */
    const val GOOD_LIMIT = 3

    fun clamp(semitones: Int): Int = semitones.coerceIn(MIN, MAX)

    /** Fator de frequência para o ExoPlayer: cada semitom multiplica por 2^(1/12). */
    fun pitchFactor(semitones: Int): Float = 2.0.pow(clamp(semitones) / 12.0).toFloat()

    fun label(semitones: Int): String = when {
        semitones == 0 -> "Tom original"
        abs(semitones) == 1 -> "%+d semitom".format(semitones)
        else -> "%+d semitons".format(semitones)
    }

    /** Versão curta, para o painel do player: "Tom +2". */
    fun shortLabel(semitones: Int): String = "Tom %+d".format(semitones)

    fun isArtificial(semitones: Int): Boolean = abs(semitones) > GOOD_LIMIT
}
