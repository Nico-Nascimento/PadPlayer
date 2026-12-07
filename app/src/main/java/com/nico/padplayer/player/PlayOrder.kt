package com.nico.padplayer.player

import kotlin.random.Random

/**
 * Índices da fila na ordem em que devem ser tentados a partir de [from] (o próprio [from] por último).
 * Com [shuffleSeed], a ordem é aleatória, mas fixa para a mesma semente: passa por todas as músicas
 * antes de repetir, e "anterior" volta para a que tocou antes.
 */
fun stepCandidates(size: Int, from: Int, direction: Int, shuffleSeed: Long?): List<Int> {
    val indices = (0 until size).toList()
    val order = if (shuffleSeed != null) indices.shuffled(Random(shuffleSeed)) else indices
    val start = order.indexOf(from)
    return (1..size).map { order[(start + direction * it).mod(size)] }
}
