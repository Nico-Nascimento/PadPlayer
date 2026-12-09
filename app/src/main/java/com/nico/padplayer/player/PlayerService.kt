package com.nico.padplayer.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.nico.padplayer.R
import com.nico.padplayer.download.Covers
import com.nico.padplayer.ui.MainActivity
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Serviço em primeiro plano: mantém a música tocando com a tela apagada
 * e mostra o player na notificação.
 *
 * Quem desenha o player é o Android, a partir da MediaSession: no Android 13+ os botões vêm do
 * PlaybackState; nos anteriores, das ações da notificação. Por isso os dois têm os mesmos botões.
 */
class PlayerService : Service() {

    /** O que a notificação mostra, fora a posição: ela só é refeita quando algo daqui muda. */
    private data class Shown(
        val title: String,
        val queueName: String,
        val durationMs: Long,
        val isPlaying: Boolean,
        val repeatMode: PlayerEngine.RepeatMode,
        val shuffle: Boolean,
        val cover: Bitmap?,
        val speed: Float,
    )

    private class Button(val action: String, val label: String, val icon: Int)

    private val scope = MainScope()
    private lateinit var session: MediaSession
    private var cover: Bitmap? = null

    private var shown: Shown? = null

    /** Última posição enviada ao Android e quando: a partir dela ele avança a barra sozinho. */
    private var sentPositionMs = 0L
    private var sentAt = 0L

    override fun onCreate() {
        super.onCreate()
        PlayerEngine.init(this)
        PlayerEngine.serviceRunning = true
        createChannel()
        session = MediaSession(this, "PlayerAll").apply {
            setCallback(SessionCallback())
            setSessionActivity(openApp())
            isActive = true
        }
        syncSession()
        goForeground()
        scope.launch {
            PlayerEngine.state.collect { refresh() }
        }
        scope.launch {
            PlayerEngine.state.map { it.current }.distinctUntilChangedBy { it?.uri }.collectLatest { track ->
                cover = null
                cover = track?.let { Covers.load(applicationContext, it) }
                refresh()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        intent?.action?.let { handle(it) }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        PlayerEngine.serviceRunning = false
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    private fun handle(action: String) {
        when (action) {
            ACTION_SHUFFLE -> PlayerEngine.toggleShuffle()
            ACTION_PREVIOUS -> PlayerEngine.previous()
            ACTION_TOGGLE -> PlayerEngine.togglePlayPause()
            ACTION_NEXT -> PlayerEngine.next()
            ACTION_REPEAT -> PlayerEngine.cycleRepeatMode()
            ACTION_STOP -> PlayerEngine.stopWithFade()
        }
    }

    /** Comandos da notificação (Android 13+), da tela de bloqueio e dos botões do fone. */
    private inner class SessionCallback : MediaSession.Callback() {
        override fun onPlay() = PlayerEngine.play()
        override fun onPause() = PlayerEngine.pause()
        override fun onSkipToNext() = PlayerEngine.next()
        override fun onSkipToPrevious() = PlayerEngine.previous()
        override fun onStop() = PlayerEngine.stopWithFade()
        override fun onCustomAction(action: String, extras: Bundle?) = handle(action)

        override fun onSeekTo(pos: Long) {
            PlayerEngine.seekTo(pos)
            // O motor pode recusar ou ajustar o ponto: a bolinha precisa voltar para o lugar certo
            sendPlaybackState(PlayerEngine.state.value)
        }
    }

    // ---------------------------------------------------------------- sessão

    private fun refresh() {
        if (!syncSession()) return
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    /** Passa o estado do motor para a sessão. Devolve true se a notificação precisa ser refeita. */
    private fun syncSession(): Boolean {
        val s = PlayerEngine.state.value
        val now = Shown(
            title = s.current?.name ?: "PlayerAll",
            queueName = s.queueName,
            durationMs = s.durationMs.takeIf { it > 0 } ?: s.current?.durationMs ?: 0,
            isPlaying = s.isPlaying,
            repeatMode = s.repeatMode,
            shuffle = s.shuffle,
            cover = cover,
            speed = s.speed,
        )
        if (now == shown) {
            // Só corrige a barra após um salto (avanço na música, volta ao início no loop)
            val elapsed = if (s.isPlaying) ((SystemClock.elapsedRealtime() - sentAt) * s.speed).toLong() else 0
            if (abs(s.positionMs - (sentPositionMs + elapsed)) > 1000) sendPlaybackState(s)
            return false
        }
        shown = now
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, now.queueName)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, now.durationMs)
                .apply { now.cover?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                .build()
        )
        sendPlaybackState(s)
        return true
    }

    private fun sendPlaybackState(s: PlayerEngine.State) {
        sentPositionMs = s.positionMs
        sentAt = SystemClock.elapsedRealtime()
        val builder = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP
            )
            .setState(
                if (s.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                sentPositionMs,
                // A barra da notificação anda sozinha nesta velocidade
                if (s.isPlaying) s.speed else 0f,
                sentAt,
            )
        listOf(shuffleButton(s), repeatButton(s)).forEach {
            builder.addCustomAction(it.action, it.label, it.icon)
        }
        session.setPlaybackState(builder.build())
    }

    private fun shuffleButton(s: PlayerEngine.State) =
        if (s.shuffle) Button(ACTION_SHUFFLE, "Ordem aleatória ligada", R.drawable.ic_media_shuffle_on)
        else Button(ACTION_SHUFFLE, "Ordem aleatória desligada", R.drawable.ic_media_shuffle_off)

    private fun repeatButton(s: PlayerEngine.State) = Button(
        ACTION_REPEAT,
        s.repeatMode.label,
        when (s.repeatMode) {
            PlayerEngine.RepeatMode.ONE -> R.drawable.ic_media_repeat_one
            PlayerEngine.RepeatMode.LIST -> R.drawable.ic_media_repeat_list
            PlayerEngine.RepeatMode.OFF -> R.drawable.ic_media_play_once
        },
    )

    // ---------------------------------------------------------------- notificação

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
        val buttons = listOf(
            shuffleButton(s),
            Button(ACTION_PREVIOUS, "Anterior", R.drawable.ic_media_previous),
            if (s.isPlaying) Button(ACTION_TOGGLE, "Pausar", R.drawable.ic_media_pause)
            else Button(ACTION_TOGGLE, "Tocar", R.drawable.ic_media_play),
            Button(ACTION_NEXT, "Próximo", R.drawable.ic_media_next),
            repeatButton(s),
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_player)
            .setContentTitle(s.current?.name ?: "PlayerAll")
            .setContentText(s.queueName)
            .setLargeIcon(cover)
            .setContentIntent(openApp())
            .setDeleteIntent(serviceIntent(ACTION_STOP))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    // Recolhida: anterior, tocar/pausar e próximo
                    .setShowActionsInCompactView(1, 2, 3)
            )
        buttons.forEach {
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, it.icon), it.label, serviceIntent(it.action)
                ).build()
            )
        }
        return builder.build()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun serviceIntent(action: String): PendingIntent = PendingIntent.getService(
        this, 0,
        Intent(this, PlayerService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    companion object {
        private const val CHANNEL_ID = "pad_playback"
        private const val NOTIFICATION_ID = 42
        private const val ACTION_SHUFFLE = "com.nico.padplayer.SHUFFLE"
        private const val ACTION_PREVIOUS = "com.nico.padplayer.PREVIOUS"
        private const val ACTION_TOGGLE = "com.nico.padplayer.TOGGLE"
        private const val ACTION_NEXT = "com.nico.padplayer.NEXT"
        private const val ACTION_REPEAT = "com.nico.padplayer.REPEAT"
        private const val ACTION_STOP = "com.nico.padplayer.STOP"
    }
}
