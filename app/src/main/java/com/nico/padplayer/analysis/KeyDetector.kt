package com.nico.padplayer.analysis

import kotlin.math.sqrt

/** Tom de uma música: [tonic] de 0 (Dó) a 11 (Si). */
data class Key(val tonic: Int, val minor: Boolean) {
    init {
        require(tonic in 0..11)
    }

    /** Cifra: "G", "F#m", "Bb". */
    val chord: String get() = (if (minor) MINOR_NAMES else MAJOR_NAMES)[tonic] + if (minor) "m" else ""

    /** Por extenso: "Sol maior", "Fá sustenido menor". */
    val longName: String
        get() {
            val letter = (if (minor) MINOR_NAMES else MAJOR_NAMES)[tonic]
            val note = NOTE_PT.getValue(letter[0]) + when (letter.getOrNull(1)) {
                '#' -> " sustenido"
                'b' -> " bemol"
                else -> ""
            }
            return note + if (minor) " menor" else " maior"
        }

    /** O mesmo tom [semitones] acima (ou abaixo, se negativo). */
    fun transpose(semitones: Int) = Key(Math.floorMod(tonic + semitones, 12), minor)

    /** Número guardado nas preferências: 0..11 maior, 12..23 menor. */
    val code: Int get() = tonic + if (minor) 12 else 0

    companion object {
        // A grafia mais comum em cifras de louvor para cada tom
        private val MAJOR_NAMES = listOf("C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
        private val MINOR_NAMES = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "G#", "A", "Bb", "B")
        private val NOTE_PT = mapOf(
            'C' to "Dó", 'D' to "Ré", 'E' to "Mi", 'F' to "Fá", 'G' to "Sol", 'A' to "Lá", 'B' to "Si",
        )

        fun fromCode(code: Int): Key? = if (code in 0..23) Key(code % 12, code >= 12) else null
    }
}

/** Tom mais provável e, se quase empatado, a segunda opção (em geral o relativo maior/menor). */
data class KeyGuess(val key: Key, val alternative: Key?)

/** Compara as notas da música com o perfil de cada um dos 24 tons (Krumhansl-Kessler). */
object KeyDetector {
    private val MAJOR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
    private val MINOR = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

    /** A segunda opção só aparece se a correlação dela for no máximo isso abaixo da primeira. */
    const val ALT_MARGIN = 0.1

    /** null se não houver notas (silêncio) ou forem todas iguais (ruído). */
    fun detect(chroma: DoubleArray): KeyGuess? {
        require(chroma.size == 12)
        val ranked = scores(chroma)?.sortedByDescending { it.second } ?: return null
        val (best, bestScore) = ranked[0]
        val (second, secondScore) = ranked[1]
        return KeyGuess(best, second.takeIf { bestScore - secondScore <= ALT_MARGIN })
    }

    /** Correlação de cada tom com as notas da música. */
    fun scores(chroma: DoubleArray): List<Pair<Key, Double>>? {
        if (chroma.all { it == chroma[0] }) return null
        return (0 until 24).map { code ->
            val key = Key.fromCode(code)!!
            val profile = if (key.minor) MINOR else MAJOR
            val rotated = DoubleArray(12) { profile[Math.floorMod(it - key.tonic, 12)] }
            key to correlation(chroma, rotated)
        }
    }

    private fun correlation(a: DoubleArray, b: DoubleArray): Double {
        val ma = a.average()
        val mb = b.average()
        var num = 0.0
        var da = 0.0
        var db = 0.0
        for (i in a.indices) {
            num += (a[i] - ma) * (b[i] - mb)
            da += (a[i] - ma) * (a[i] - ma)
            db += (b[i] - mb) * (b[i] - mb)
        }
        return if (da == 0.0 || db == 0.0) 0.0 else num / sqrt(da * db)
    }
}
