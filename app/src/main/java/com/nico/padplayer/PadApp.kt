package com.nico.padplayer

import android.app.Application
import com.nico.padplayer.data.PlaylistStore
import com.nico.padplayer.data.Settings
import com.nico.padplayer.player.PadEngine

class PadApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        PlaylistStore.init(this)
        PadEngine.init(this)
    }
}
