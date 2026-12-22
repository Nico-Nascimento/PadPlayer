package com.nico.padplayer.player

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * Regras do equalizador, sem dependência do Android, para poderem ser testadas no PC: faixas, presets
 * prontos, nomes, coeficientes dos filtros, resposta da curva, redução de volume e o texto gravado.
 */
object EqRules {
    /** Centro de cada faixa, em Hz. */
    val FREQS = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val BANDS = FREQS.size

    const val MIN_DB = -12
    const val MAX_DB = 12

    /** Largura de cada filtro: cerca de uma oitava. */
    const val Q = 1.41

    /** Faixa acima desta fração da taxa de amostragem é ignorada (o filtro ficaria torto perto do limite). */
    const val MAX_FREQ_FRACTION = 0.45

    /** Folga somada ao pico na redução de volume: cobre o meio da passagem entre duas curvas. */
    const val HEADROOM_DB = 0.5

    /** Taxas em que o pico é calculado: o volume fica igual nos dois decks com arquivos diferentes. */
    val PEAK_RATES = intArrayOf(44_100, 48_000)

    const val NAME_MAX = 30

    /** Faixa que começa escolhida para − e +: 1 kHz. */
    const val DEFAULT_BAND = 5

    val FLAT_GAINS: List<Int> = List(BANDS) { 0 }

    data class Preset(val id: String, val name: String, val gains: List<Int>)

    const val NORMAL_ID = "normal"

    val BUILT_IN: List<Preset> = listOf(
        Preset(NORMAL_ID, "Normal", FLAT_GAINS),
        Preset("bass", "Mais grave", listOf(5, 5, 4, 2, 0, 0, 0, 0, 0, 0)),
        Preset("treble", "Mais agudo", listOf(0, 0, 0, 0, 0, 1, 2, 4, 5, 5)),
        Preset("v", "Grave e agudo", listOf(5, 4, 2, 0, -2, -2, 0, 2, 4, 5)),
        Preset("rock", "Rock", listOf(4, 3, 2, 0, -1, -1, 1, 2, 3, 3)),
        Preset("pop", "Pop", listOf(-1, 0, 1, 2, 3, 3, 2, 1, 0, -1)),
        Preset("acoustic", "Acústico", listOf(3, 3, 2, 1, 1, 0, 1, 2, 2, 1)),
        Preset("electronic", "Eletrônico", listOf(4, 4, 2, 0, -2, 0, 1, 2, 3, 4)),
    )

    fun builtIn(id: String): Preset? = BUILT_IN.firstOrNull { it.id == id }

    /** "62 Hz", "1 kHz", "16 kHz". */
    fun freqLabel(band: Int): String {
        val f = FREQS[band]
        return if (f >= 1000) "${f / 1000} kHz" else "$f Hz"
    }

    /** "+4 dB", "0 dB", "−3 dB". */
    fun dbLabel(db: Int): String = when {
        db > 0 -> "+$db dB"
        db < 0 -> "−${-db} dB"
        else -> "0 dB"
    }

    // ------------------------------------------------------------------ nomes

    enum class NameCheck { OK, INVALID, RESERVED, EXISTS }

    /** Nome como fica gravado: sem espaços nas pontas. */
    fun cleanName(name: String): String = name.trim()

    /**
     * Confere um nome para um preset seu. [selfId] é o preset que está sendo renomeado: o próprio nome
     * não conta como repetido (dá para mudar só as maiúsculas).
     */
    fun checkName(name: String, custom: List<Preset>, selfId: String? = null): NameCheck {
        val n = cleanName(name)
        if (n.isEmpty() || n.codePointCount(0, n.length) > NAME_MAX) return NameCheck.INVALID
        if (BUILT_IN.any { it.name.equals(n, ignoreCase = true) }) return NameCheck.RESERVED
        if (custom.any { it.id != selfId && it.name.equals(n, ignoreCase = true) }) return NameCheck.EXISTS
        return NameCheck.OK
    }

    // ------------------------------------------------------------------ filtros

    /**
     * Coeficientes de um filtro de pico (Audio EQ Cookbook), já divididos por a0:
     * grava em [out] a partir de [at] os valores b0, b1, b2, a1, a2.
     */
    fun peakingCoefficients(freq: Double, gainDb: Double, sampleRate: Int, out: DoubleArray, at: Int) {
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * freq / sampleRate
        val cw = cos(w0)
        val alpha = sin(w0) / (2 * Q)
        val a0 = 1 + alpha / a
        out[at] = (1 + alpha * a) / a0
        out[at + 1] = -2 * cw / a0
        out[at + 2] = (1 - alpha * a) / a0
        out[at + 3] = -2 * cw / a0
        out[at + 4] = (1 - alpha / a) / a0
    }

    /** Se a faixa entra na conta nesta taxa de amostragem. */
    fun bandActive(band: Int, sampleRate: Int): Boolean = FREQS[band] <= MAX_FREQ_FRACTION * sampleRate

    /** Resposta (dB) da curva somada em [freq], na taxa [sampleRate]. */
    fun responseDb(gains: List<Double>, freq: Double, sampleRate: Int): Double {
        val c = DoubleArray(5)
        val w = 2 * PI * freq / sampleRate
        // z⁻¹ = e^(−jw)
        val c1 = cos(w)
        val s1 = -sin(w)
        val c2 = cos(2 * w)
        val s2 = -sin(2 * w)
        var total = 0.0
        for (b in 0 until BANDS) {
            if (gains[b] == 0.0 || !bandActive(b, sampleRate)) continue
            peakingCoefficients(FREQS[b].toDouble(), gains[b], sampleRate, c, 0)
            val nr = c[0] + c[1] * c1 + c[2] * c2
            val ni = c[1] * s1 + c[2] * s2
            val dr = 1 + c[3] * c1 + c[4] * c2
            val di = c[3] * s1 + c[4] * s2
            total += 20 * log10(hypot(nr, ni) / hypot(dr, di))
        }
        return total
    }

    /**
     * O maior valor da resposta somada, de 20 Hz à metade da taxa, a cada 1/12 de oitava e no centro de cada
     * faixa, a 44,1 e 48 kHz.
     */
    fun peakDb(gains: List<Double>): Double {
        if (gains.all { it == 0.0 }) return 0.0
        var peak = Double.NEGATIVE_INFINITY
        for (rate in PEAK_RATES) {
            val nyquist = rate / 2.0
            var k = 0
            while (true) {
                val f = 20.0 * 2.0.pow(k / 12.0)
                if (f >= nyquist) break
                peak = maxOf(peak, responseDb(gains, f, rate))
                k++
            }
            for (b in 0 until BANDS) {
                if (bandActive(b, rate)) peak = maxOf(peak, responseDb(gains, FREQS[b].toDouble(), rate))
            }
        }
        return peak
    }

    /** Quanto o volume geral desce (dB, 0 ou negativo) para um tom puro no máximo não passar do limite. */
    fun reductionDb(gains: List<Int>): Double {
        val peak = peakDb(gains.map { it.toDouble() })
        return if (peak > PEAK_EPSILON_DB) -(peak + HEADROOM_DB) else 0.0
    }

    /** Pico abaixo disto é só arredondamento de conta. */
    private const val PEAK_EPSILON_DB = 1e-6

    /** "−3,4 dB": uma casa decimal, com vírgula. */
    fun reductionLabel(db: Double): String =
        "−" + "%.1f".format(-db).replace('.', ',') + " dB"

    // ------------------------------------------------------------------ curva para os decks

    /**
     * Alvo imutável dos filtros: os ganhos e a redução de volume, calculados na thread principal.
     * Os decks comparam pela referência: cada mudança cria uma curva nova.
     */
    class Curve(gains: List<Int>, val reductionDb: Double) {
        val gains: DoubleArray = DoubleArray(BANDS) { gains[it].toDouble() }
        val isFlat: Boolean = reductionDb == 0.0 && this.gains.all { it == 0.0 }
    }

    val FLAT = Curve(FLAT_GAINS, 0.0)

    /**
     * Curva dos ganhos; tudo 0 devolve sempre [FLAT]. [protect] = *Evitar distorção*: desce o volume geral
     * pelo [reductionDb]; desligado, o volume fica como está e um reforço forte pode distorcer.
     */
    fun curve(gains: List<Int>, protect: Boolean): Curve =
        if (gains.all { it == 0 }) FLAT else Curve(gains, if (protect) reductionDb(gains) else 0.0)

    // ------------------------------------------------------------------ texto gravado

    fun clampGain(db: Int): Int = db.coerceIn(MIN_DB, MAX_DB)

    fun formatGains(gains: List<Int>): String = gains.joinToString(",")

    /** Os 10 ganhos, ou null se o texto não for exatamente isso. */
    fun parseGains(text: String?): List<Int>? {
        val parts = text?.split(',') ?: return null
        if (parts.size != BANDS) return null
        val gains = parts.map { it.trim().toIntOrNull() ?: return null }
        return gains.takeIf { g -> g.all { it in MIN_DB..MAX_DB } }
    }

    /** Presets lidos; [damaged] = algum item (ou o texto todo) não pôde ser lido e foi pulado. */
    data class ParsedPresets(val presets: List<Preset>, val damaged: Boolean)

    fun parsePresets(text: String?): ParsedPresets {
        if (text.isNullOrEmpty()) return ParsedPresets(emptyList(), false)
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return ParsedPresets(emptyList(), true)
        val out = ArrayList<Preset>()
        var damaged = false
        for (i in 0 until array.length()) {
            val p = runCatching { readPreset(array.getJSONObject(i)) }.getOrNull()
            val ok = p != null &&
                out.none { it.id == p.id } &&
                checkName(p.name, out) == NameCheck.OK &&
                builtIn(p.id) == null
            if (ok) out.add(p!!) else damaged = true
        }
        return ParsedPresets(out, damaged)
    }

    private fun readPreset(o: JSONObject): Preset? {
        val id = o.getString("id").takeIf { it.isNotEmpty() } ?: return null
        val name = cleanName(o.getString("name"))
        val arr = o.getJSONArray("gains")
        if (arr.length() != BANDS) return null
        val gains = List(BANDS) { arr.getInt(it) }
        if (gains.any { it !in MIN_DB..MAX_DB }) return null
        return Preset(id, name, gains)
    }

    /** Chaves de `eq_settings`. */
    const val KEY_ENABLED = "enabled"
    const val KEY_GAINS = "gains"
    const val KEY_PRESET = "preset"
    const val KEY_PROTECT = "protect"
    const val KEY_PRESETS = "presets"
    const val KEY_DAMAGED = "presets_danificado"

    /**
     * O que foi lido de `eq_settings`. [backup] é o texto original dos presets a guardar em
     * [KEY_DAMAGED]: só quando algo não pôde ser lido e ainda não há cópia (a primeira nunca é sobrescrita).
     */
    data class Loaded(
        val enabled: Boolean,
        /** *Evitar distorção*; começa desligado. */
        val protect: Boolean,
        val gains: List<Int>,
        val presetId: String,
        val custom: List<Preset>,
        val backup: String?,
    )

    /** Cada campo ilegível volta ao seu padrão sem afetar os outros. */
    fun load(all: Map<String, *>): Loaded {
        val enabled = all[KEY_ENABLED] as? Boolean ?: false
        val protect = all[KEY_PROTECT] as? Boolean ?: false
        val gains = parseGains(all[KEY_GAINS] as? String) ?: FLAT_GAINS
        val rawPresets = all[KEY_PRESETS]
        val parsed = when (rawPresets) {
            null -> ParsedPresets(emptyList(), false)
            is String -> parsePresets(rawPresets)
            else -> ParsedPresets(emptyList(), true)
        }
        val custom = parsed.presets
        val presetId = when {
            !all.containsKey(KEY_PRESET) -> NORMAL_ID
            else -> (all[KEY_PRESET] as? String)
                ?.takeIf { id -> builtIn(id) != null || custom.any { it.id == id } }
                ?: ""
        }
        val backup = if (parsed.damaged && !all.containsKey(KEY_DAMAGED)) rawPresets.toString() else null
        return Loaded(enabled, protect, gains, presetId, custom, backup)
    }

    fun presetsJson(presets: List<Preset>): String {
        val array = JSONArray()
        presets.forEach { p ->
            array.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("gains", JSONArray(p.gains))
            )
        }
        return array.toString()
    }
}
