package com.nico.padplayer.data

import android.content.Context
import android.content.SharedPreferences
import com.nico.padplayer.analysis.SongAnalysis
import com.nico.padplayer.player.Tempo
import com.nico.padplayer.player.Transpose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ajustes de cada música (tom, velocidade, marcadores de seção e BPM/tom detectados), guardados pela URI do arquivo:
 * valem em todas as listas e também tocando pela aba Músicas.
 */
object SongSettings {
    private const val PITCH = "pitch|"
    private const val MARKERS = "markers|"
    private const val SPEED = "speed|"
    private const val ANALYSIS = "analysis|"

    private lateinit var prefs: SharedPreferences

    private val _pitches = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** URI → semitons; só as músicas fora do tom original. */
    val pitches: StateFlow<Map<String, Int>> = _pitches.asStateFlow()

    private val _speeds = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** URI → velocidade em %; só as músicas fora da velocidade normal. */
    val speeds: StateFlow<Map<String, Int>> = _speeds.asStateFlow()

    private val _markers = MutableStateFlow<Map<String, List<Marker>>>(emptyMap())

    /** URI → marcadores de seção, em ordem; só as músicas que têm algum. */
    val markers: StateFlow<Map<String, List<Marker>>> = _markers.asStateFlow()

    private val _analyses = MutableStateFlow<Map<String, SongAnalysis>>(emptyMap())

    /** URI → BPM e tom detectados; só as músicas já analisadas. */
    val analyses: StateFlow<Map<String, SongAnalysis>> = _analyses.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("song_settings", Context.MODE_PRIVATE)
        val all = prefs.all
        _pitches.value = all.mapNotNull { (key, value) ->
            if (!key.startsWith(PITCH) || value !is Int || value == 0) null
            else key.removePrefix(PITCH) to Transpose.clamp(value)
        }.toMap()
        _speeds.value = all.mapNotNull { (key, value) ->
            if (!key.startsWith(SPEED) || value !is Int || value == Tempo.NORMAL) null
            else key.removePrefix(SPEED) to Tempo.clamp(value)
        }.toMap()
        _markers.value = all.mapNotNull { (key, value) ->
            if (!key.startsWith(MARKERS) || value !is String) return@mapNotNull null
            val list = Sections.fromJson(value)
            if (list.isEmpty()) null else key.removePrefix(MARKERS) to list
        }.toMap()
        _analyses.value = all.mapNotNull { (key, value) ->
            if (!key.startsWith(ANALYSIS) || value !is String) return@mapNotNull null
            SongAnalysis.decode(value)?.let { key.removePrefix(ANALYSIS) to it }
        }.toMap()
    }

    fun pitch(uri: String): Int = _pitches.value[uri] ?: 0

    fun setPitch(uri: String, semitones: Int) {
        val n = Transpose.clamp(semitones)
        if (n == 0) {
            prefs.edit().remove(PITCH + uri).apply()
            _pitches.value -= uri
        } else {
            prefs.edit().putInt(PITCH + uri, n).apply()
            _pitches.value += (uri to n)
        }
    }

    fun speed(uri: String): Int = _speeds.value[uri] ?: Tempo.NORMAL

    fun setSpeed(uri: String, percent: Int) {
        val p = Tempo.clamp(percent)
        if (p == Tempo.NORMAL) {
            prefs.edit().remove(SPEED + uri).apply()
            _speeds.value -= uri
        } else {
            prefs.edit().putInt(SPEED + uri, p).apply()
            _speeds.value += (uri to p)
        }
    }

    fun markers(uri: String): List<Marker> = _markers.value[uri] ?: emptyList()

    /** Aplica [change] aos marcadores da música e grava. */
    fun editMarkers(uri: String, change: (List<Marker>) -> List<Marker>) {
        val list = change(markers(uri))
        if (list.isEmpty()) {
            prefs.edit().remove(MARKERS + uri).apply()
            _markers.value -= uri
        } else {
            prefs.edit().putString(MARKERS + uri, Sections.toJson(list)).apply()
            _markers.value += (uri to list)
        }
    }

    fun analysis(uri: String): SongAnalysis? = _analyses.value[uri]

    fun setAnalysis(uri: String, analysis: SongAnalysis) {
        prefs.edit().putString(ANALYSIS + uri, analysis.encode()).apply()
        _analyses.value += (uri to analysis)
    }
}
