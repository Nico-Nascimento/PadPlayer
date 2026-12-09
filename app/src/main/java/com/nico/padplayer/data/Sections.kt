package com.nico.padplayer.data

import org.json.JSONArray
import org.json.JSONObject

// Regras dos marcadores de seção, sem dependência do Android, para poderem ser testadas no PC.

/** Início de uma seção da música (Intro, Verso, Refrão…). */
data class Marker(val name: String, val ms: Long)

/** Trecho entre um marcador e o seguinte (ou o fim da música). */
data class Section(val index: Int, val name: String, val startMs: Long, val endMs: Long) {
    val lengthMs get() = endMs - startMs
}

object Sections {
    val PRESETS = listOf("Intro", "Verso", "Pré-refrão", "Refrão", "Ponte", "Instrumental", "Final")

    /** Dois marcadores mais perto que isso viram um só (toque duplo sem querer). */
    const val MIN_GAP_MS = 500L

    /** Trecho mais curto que pode ser repetido: precisa caber o crossfade de volta ao início. */
    const val MIN_LOOP_MS = 4_000L

    const val MAX_NAME = 30

    /** Seções em ordem; os marcadores além do fim da música são ignorados. */
    fun sections(markers: List<Marker>, durationMs: Long): List<Section> {
        val inside = markers.sortedBy { it.ms }
            .filter { durationMs <= 0 || it.ms < durationMs }
        return inside.mapIndexed { i, m ->
            val end = inside.getOrNull(i + 1)?.ms ?: durationMs
            Section(i, m.name, m.ms, end)
        }
    }

    /** Seção em que está [positionMs]; antes do primeiro marcador, nenhuma. */
    fun at(sections: List<Section>, positionMs: Long): Section? =
        sections.lastOrNull { it.startMs <= positionMs }

    fun canLoop(section: Section): Boolean = section.lengthMs >= MIN_LOOP_MS

    /**
     * Acrescenta um marcador em [ms]. Um já existente a menos de [MIN_GAP_MS] é substituído.
     * O nome repetido ganha número: o segundo "Verso" vira "Verso 2".
     */
    fun add(markers: List<Marker>, name: String, ms: Long): List<Marker> {
        val rest = markers.filter { kotlin.math.abs(it.ms - ms) >= MIN_GAP_MS }
        val m = Marker(uniqueName(rest, cleanName(name)), ms.coerceAtLeast(0))
        return (rest + m).sortedBy { it.ms }
    }

    /** Troca o marcador [old] por [new], mantendo a ordem e o espaço mínimo entre eles. */
    fun replace(markers: List<Marker>, old: Marker, new: Marker): List<Marker> {
        val others = markers.filter { it != old }
        val m = new.copy(name = cleanName(new.name), ms = new.ms.coerceAtLeast(0))
        if (others.any { kotlin.math.abs(it.ms - m.ms) < MIN_GAP_MS }) return markers
        return (others + m).sortedBy { it.ms }
    }

    fun remove(markers: List<Marker>, marker: Marker): List<Marker> = markers.filter { it != marker }

    fun cleanName(name: String): String =
        name.replace(Regex("\\s+"), " ").trim().take(MAX_NAME).ifEmpty { "Seção" }

    private fun uniqueName(markers: List<Marker>, name: String): String {
        val used = markers.map { it.name }.toSet()
        if (name !in used) return name
        var n = 2
        while ("$name $n" in used) n++
        return "$name $n"
    }

    fun toJson(markers: List<Marker>): String {
        val arr = JSONArray()
        markers.forEach { arr.put(JSONObject().put("name", it.name).put("ms", it.ms)) }
        return arr.toString()
    }

    /** Texto ilegível vira lista vazia: um marcador perdido não pode travar a música. */
    fun fromJson(text: String): List<Marker> = try {
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val ms = o.optLong("ms", -1)
            if (ms < 0) null else Marker(cleanName(o.optString("name", "")), ms)
        }.sortedBy { it.ms }
    } catch (_: Exception) {
        emptyList()
    }
}
