package com.nico.padplayer.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.nico.padplayer.R
import com.nico.padplayer.ui.MainActivity
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Serviço em primeiro plano: mantém a música tocando com a tela apagada
 * e mostra os controles na notificação.
 */
class PlayerService : Service() {

    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        PlayerEngine.init(this)
        PlayerEngine.serviceRunning = true
        createChannel()
        goForeground()
        scope.launch {
            PlayerEngine.state
                .map { Triple(it.current?.name, it.isPlaying, it.queueName) }
                .distinctUntilChanged()
                .collect {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildNotification())
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        when (intent?.action) {
            ACTION_TOGGLE -> PlayerEngine.togglePlayPause()
            ACTION_NEXT -> PlayerEngine.next()
            ACTION_STOP -> PlayerEngine.stopWithFade()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        PlayerEngine.serviceRunning = false
        scope.cancel()
        super.onDestroy()
    }

    private fun goForeground() {
        val type = if (Build.VERSION.SDK_INT >= 29) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Reprodução", NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Controles da música tocando"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val s = PlayerEngine.state.value
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_player)
            .setContentTitle(s.current?.name ?: "PlayerAll")
            .setContentText(
                (if (s.isPlaying) "Tocando" else "Pausado") +
                    if (s.queueName.isNotBlank()) " · ${s.queueName}" else ""
            )
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, if (s.isPlaying) "Pausar (fade)" else "Tocar", action(ACTION_TOGGLE, 1))
            .addAction(0, "Próximo", action(ACTION_NEXT, 2))
            .addAction(0, "Parar", action(ACTION_STOP, 3))
            .build()
    }

    private fun action(name: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code,
            Intent(this, PlayerService::class.java).setAction(name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    companion object {
        private const val CHANNEL_ID = "pad_playback"
        private const val NOTIFICATION_ID = 42
        const val ACTION_TOGGLE = "com.nico.padplayer.TOGGLE"
        const val ACTION_NEXT = "com.nico.padplayer.NEXT"
        const val ACTION_STOP = "com.nico.padplayer.STOP"
    }
}
