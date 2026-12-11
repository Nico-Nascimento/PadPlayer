package com.nico.padplayer.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Preferências simples salvas no aparelho. */
object Settings {
    private lateinit var prefs: SharedPreferences

    private val _keepScreenOn = MutableStateFlow(false)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("pad_settings", Context.MODE_PRIVATE)
        _keepScreenOn.value = prefs.getBoolean("keep_screen_on", false)
    }

    var fadeSeconds: Float
        get() = prefs.getFloat("fade_seconds", 4f)
        set(v) = prefs.edit().putFloat("fade_seconds", v).apply()

    var fadeOnPause: Boolean
        get() = prefs.getBoolean("fade_on_pause", true)
        set(v) = prefs.edit().putBoolean("fade_on_pause", v).apply()

    var fadeOnSkip: Boolean
        get() = prefs.getBoolean("fade_on_skip", true)
        set(v) = prefs.edit().putBoolean("fade_on_skip", v).apply()

    var volume: Float
        get() = prefs.getFloat("volume", 1f)
        set(v) = prefs.edit().putFloat("volume", v).apply()

    var repeatMode: String
        get() = prefs.getString("repeat_mode", "ONE") ?: "ONE"
        set(v) = prefs.edit().putString("repeat_mode", v).apply()

    var countInBeats: Int
        get() = prefs.getInt("count_in_beats", 4)
        set(v) = prefs.edit().putInt("count_in_beats", v).apply()

    var clickGain: Float
        get() = prefs.getFloat("click_gain", 0.5f)
        set(v) = prefs.edit().putFloat("click_gain", v).apply()

    var clickOutput: String
        get() = prefs.getString("click_output", "BOTH") ?: "BOTH"
        set(v) = prefs.edit().putString("click_output", v).apply()

    fun setKeepScreenOn(on: Boolean) {
        prefs.edit().putBoolean("keep_screen_on", on).apply()
        _keepScreenOn.value = on
    }
}
