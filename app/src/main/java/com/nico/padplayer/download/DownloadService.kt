package com.nico.padplayer.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.nico.padplayer.ui.MainActivity
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Mantém o app vivo durante o download e mostra o progresso. Separado do PlayerService:
 * um termina sem afetar o outro. A lógica fica no [Downloader].
 */
class DownloadService : Service() {

    private val scope = MainScope()
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PlayerAll:download")
            .apply { setReferenceCounted(false) }
    }
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progresso dos áudios baixados"
                setShowBadge(false)
            }
        )
        goForeground()
        manager.cancel(RESULT_ID)
        scope.launch {
            Downloader.state.collect { s ->
                if (s.running) {
                    // Renovado a cada progresso; o limite poupa a bateria se algo travar
                    wakeLock.acquire(10 * 60 * 1000L)
                    manager.notify(PROGRESS_ID, progressNotification(s))
                    // O Android descarta notificações atualizadas rápido demais
                    delay(500)
                } else {
                    finish(s)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        goForeground()
        if (intent?.action == ACTION_CANCEL) Downloader.cancel()
        val s = Downloader.state.value
        if (!s.running) finish(s)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        wakeLock.release()
        super.onDestroy()
    }

    private fun finish(s: Downloader.State) {
        // Com o ID, não para se outro download acabou de ser pedido
        if (!stopSelfResult(lastStartId)) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (s.finished) manager.notify(RESULT_ID, resultNotification(s))
    }

    private fun goForeground() {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(
                this, PROGRESS_ID, progressNotification(Downloader.state.value), type
            )
        } catch (e: Exception) {
            Log.w("DownloadService", "Não entrou em primeiro plano", e)
        }
    }

    private fun progressNotification(s: Downloader.State): Notification =
        baseNotification()
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (s.total > 0) "Baixando ${s.position} de ${s.total}" else "Baixando do YouTube")
            .setContentText(s.title)
            .setProgress(100, s.percent ?: 0, s.percent == null)
            .setOngoing(true)
            .addAction(
                0, "Cancelar",
                PendingIntent.getService(
                    this, 10,
                    Intent(this, DownloadService::class.java).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()

    private fun resultNotification(s: Downloader.State): Notification =
        baseNotification()
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(if (s.failures.isEmpty()) "Download concluído" else "Download incompleto")
            .setContentText(s.summary)
            .setAutoCancel(true)
            .build()

    private fun baseNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 11,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
        .setSilent(true)
        .setOnlyAlertOnce(true)

    private companion object {
        const val CHANNEL_ID = "downloads"
        const val PROGRESS_ID = 43
        const val RESULT_ID = 44
        const val ACTION_CANCEL = "com.nico.padplayer.CANCEL_DOWNLOAD"
    }
}
