package com.nico.padplayer.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.nico.padplayer.download.Downloader
import com.nico.padplayer.player.PlayerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Atualiza o app pelas Releases do GitHub. Procura sozinho, mas só instala quando o usuário toca:
 * instalar fecha o app, e isso nunca pode acontecer com uma música tocando.
 * Chame só na thread principal.
 */
object Updater {
    private const val TAG = "Updater"
    private const val LATEST = "https://api.github.com/repos/Nico-Nascimento/PadPlayer/releases/latest"
    private const val CHECK_INTERVAL_MS = 10 * 60_000L
    private const val TIMEOUT_MS = 15_000

    data class State(
        /** Versão mais nova que a instalada. */
        val available: Release? = null,
        val checking: Boolean = false,
        /** Baixando ou instalando. */
        val working: Boolean = false,
        val percent: Int = 0,
        val message: String? = null,
        val dismissed: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = MainScope()
    private var lastCheck: Long? = null

    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""

    /** Procura uma versão nova. Sem [manual], não repete a toda hora e não incomoda se falhar. */
    fun check(context: Context, manual: Boolean = false) {
        val app = context.applicationContext
        if (_state.value.checking || _state.value.working) return
        val now = SystemClock.elapsedRealtime()
        if (!manual && lastCheck?.let { now - it < CHECK_INTERVAL_MS } == true) return
        val installed = buildNumber(installedVersion(app))
        // APK compilado no PC: não troca sozinho pelo publicado
        if (installed == 0 && !manual) return

        _state.update { it.copy(checking = true, message = null) }
        scope.launch {
            try {
                val latest = withContext(Dispatchers.IO) {
                    val release = parseRelease(open(LATEST) { it.inputStream.bufferedReader().readText() })
                    // Já atualizado: o APK baixado não serve mais
                    if (release != null && release.number <= installed) folder(app).deleteRecursively()
                    release
                }
                lastCheck = now
                val newer = latest?.takeIf { it.number > installed }
                _state.update {
                    it.copy(
                        available = newer,
                        dismissed = if (manual || newer != it.available) false else it.dismissed,
                        message = if (manual && newer == null) "O app já está atualizado" else null,
                    )
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Falha ao procurar atualização", e)
                if (manual) _state.update { it.copy(message = "Não foi possível verificar. Confira a internet") }
            }
            _state.update { it.copy(checking = false) }
        }
    }

    fun dismiss() = _state.update { it.copy(dismissed = true) }

    /** Baixa e instala a versão nova. */
    fun install(context: Context) {
        val app = context.applicationContext
        val release = _state.value.available ?: return
        if (_state.value.working) return
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.update { it.copy(message = "Permita a instalação e toque em Atualizar de novo") }
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                )
            }
            return
        }
        _state.update { it.copy(working = true, percent = 0, message = null) }
        scope.launch {
            try {
                val sessionId = withContext(Dispatchers.IO) { writeSession(app, download(app, release)) }
                val installer = app.packageManager.packageInstaller
                // Pode ter começado a tocar durante o download
                if (isBusy()) {
                    installer.abandonSession(sessionId)
                    finish("Pronta. Pare a música e os downloads para instalar")
                } else {
                    installer.openSession(sessionId).use { it.commit(resultIntent(app).intentSender) }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Falha ao atualizar", e)
                finish("Não foi possível atualizar. Tente de novo")
            }
        }
    }

    /** Terminou sem instalar, ou o Android assumiu com a tela de confirmação. */
    internal fun finish(message: String?) = _state.update { it.copy(working = false, message = message) }

    // ---------------------------------------------------------------- interno

    private fun isBusy(): Boolean {
        val s = PlayerEngine.state.value
        return s.isPlaying || s.isFading || Downloader.state.value.running
    }

    private fun folder(app: Context) = File(app.cacheDir, "update")

    private fun download(app: Context, release: Release): File {
        val apk = File(folder(app), "build-${release.number}.apk")
        // Já baixado em uma tentativa anterior
        if (apk.length() == release.size) return apk
        folder(app).deleteRecursively()
        folder(app).mkdirs()
        open(release.url) { connection ->
            connection.inputStream.use { input ->
                apk.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        total += n
                        val percent = (total * 100 / release.size).toInt().coerceAtMost(100)
                        _state.update { it.copy(percent = percent) }
                    }
                }
            }
        }
        if (apk.length() != release.size) throw IOException("Download incompleto")
        return apk
    }

    /** Entrega o APK ao Android, que confere a assinatura antes de instalar. */
    private fun writeSession(app: Context, apk: File): Int {
        val installer = app.packageManager.packageInstaller
        // Sobras de tentativas anteriores
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        params.setSize(apk.length())
        // Quando o Android permite, instala sem a tela de confirmação
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("PlayerAll.apk", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
        }
        return id
    }

    private fun resultIntent(app: Context): PendingIntent {
        // Mutável: o Android acrescenta o resultado ao intent
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            app, 0, Intent(app, UpdateReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable
        )
    }

    private fun <T> open(url: String, read: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("User-Agent", "PlayerAll")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            return read(connection)
        } finally {
            connection.disconnect()
        }
    }
}

/** Resposta do instalador do Android. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                Updater.finish(null)
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.finish(null)
            else -> {
                Log.w("Updater", "Instalação: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                Updater.finish("O Android não conseguiu instalar a atualização")
            }
        }
    }
}
