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

    var volume: Float
        get() = prefs.getFloat("volume", 1f)
        set(v) = prefs.edit().putFloat("volume", v).apply()

    var repeatMode: String
        get() = prefs.getString("repeat_mode", "ONE") ?: "ONE"
        set(v) = prefs.edit().putString("repeat_mode", v).apply()

    fun setKeepScreenOn(on: Boolean) {
        prefs.edit().putBoolean("keep_screen_on", on).apply()
        _keepScreenOn.value = on
    }
}
