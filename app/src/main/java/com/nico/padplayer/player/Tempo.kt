package com.nico.padplayer.player

import kotlin.math.roundToInt

/** Regras da velocidade, em porcentagem (100 = normal). O tom não muda com ela. */
object Tempo {
    const val MIN = 50
    const val MAX = 150
    const val STEP = 5
    const val NORMAL = 100

    /** Arredonda para um passo de [STEP] dentro dos limites. */
    fun clamp(percent: Int): Int =
        ((percent / STEP.toFloat()).roundToInt() * STEP).coerceIn(MIN, MAX)

    /** Atalhos na tela. */
    val PRESETS = listOf(75, 90, NORMAL, 110)

    /** Fora desta faixa o som começa a ficar artificial. */
    val GOOD_RANGE = 75..125

    fun isArtificial(percent: Int): Boolean = percent !in GOOD_RANGE

    fun factor(percent: Int): Float = clamp(percent) / 100f

    fun label(percent: Int): String = when {
        percent == NORMAL -> "Velocidade normal"
        percent < NORMAL -> "$percent% (mais lenta)"
        else -> "$percent% (mais rápida)"
    }

    /** Versão curta, para o painel do player: "Vel. 90%". */
    fun shortLabel(percent: Int): String = "Vel. $percent%"

    /**
     * Tempo real que leva para tocar [mediaMs] da música: a 50%, 1 s da música leva 2 s.
     * As contas de "falta pouco para o fim" usam isso, porque o fade conta em tempo real.
     */
    fun realMs(mediaMs: Long, speed: Float): Long = (mediaMs / speed).toLong()

    /** Trecho da música tocado em [realMs] de tempo real. */
    fun mediaMs(realMs: Long, speed: Float): Long = (realMs * speed).toLong()
}
