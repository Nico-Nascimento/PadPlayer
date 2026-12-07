package com.nico.padplayer.player

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nico.padplayer.data.Settings
import com.nico.padplayer.data.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Motor de reprodução dos pads.
 *
 * Usa DOIS players: enquanto um faz fade-out o outro faz fade-in,
 * então a troca de pad acontece sem buraco no som (crossfade).
 */
object PadEngine {

    enum class RepeatMode(val label: String) {
        ONE("Repetir pad"),
        LIST("Seguir lista"),
        OFF("Tocar 1 vez"),
    }

    data class State(
        val queue: List<Track> = emptyList(),
        val queueId: String = "",
        val queueName: String = "",
        val index: Int = -1,
        /** Intenção do usuário: tocando (ou entrando em fade-in). */
        val isPlaying: Boolean = false,
        val isFading: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val repeatMode: RepeatMode = RepeatMode.ONE,
        val fadeSeconds: Float = 4f,
        val volume: Float = 1f,
    ) {
        val current: Track? get() = queue.getOrNull(index)
    }

    private class Deck(val player: ExoPlayer) {
        var fadeJob: Job? = null
    }

    private lateinit var app: Context
    private val scope = MainScope()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private lateinit var decks: Array<Deck>
    private var active = 0
    private var autoAdvanceArmed = true
    private var initialized = false

    /** Marcado pelo próprio PadService. */
    @Volatile
    var serviceRunning = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        app = context.applicationContext

        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        decks = Array(2) { i ->
            val p = ExoPlayer.Builder(app).build()
            // Foco de áudio desligado: senão um player pausaria o outro no crossfade.
            p.setAudioAttributes(attrs, false)
            // Se o cabo/fone sair, pausa (evita o pad sair alto no alto-falante do celular).
            p.setHandleAudioBecomingNoisy(true)
            p.setWakeMode(C.WAKE_MODE_LOCAL)
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED && i == active) onActiveEnded()
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!playWhenReady &&
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                    ) {
                        decks.forEach { cancelFade(it); it.player.pause() }
                        _state.update { it.copy(isPlaying = false) }
                        updateFading()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (i == active) {
                        Toast.makeText(app, "Não foi possível tocar este arquivo", Toast.LENGTH_SHORT).show()
                        _state.update { it.copy(isPlaying = false) }
                    }
                }
            })
            Deck(p)
        }

        _state.update {
            it.copy(
                fadeSeconds = Settings.fadeSeconds,
                volume = Settings.volume,
                repeatMode = runCatching { RepeatMode.valueOf(Settings.repeatMode) }
                    .getOrDefault(RepeatMode.ONE),
            )
        }
        applyRepeatMode()

        scope.launch {
            while (isActive) {
                tick()
                delay(200)
            }
        }
    }

    // ---------------------------------------------------------------- comandos

    /** Começa a tocar uma fila (lista ou todas as músicas) a partir de [index]. */
    fun playQueue(queue: List<Track>, index: Int, queueId: String, queueName: String) {
        if (queue.isEmpty()) return
        _state.update { it.copy(queue = queue, queueId = queueId, queueName = queueName) }
        switchTo(index)
    }

    fun togglePlayPause() {
        val s = _state.value
        when {
            s.current == null -> if (s.queue.isNotEmpty()) switchTo(0)
            s.isPlaying -> pauseWithFade()
            else -> resumeWithFade()
        }
    }

    fun next() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        switchTo((s.index + 1).mod(s.queue.size))
    }

    fun previous() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        switchTo((s.index - 1).mod(s.queue.size))
    }

    /** Para com fade-out e libera o serviço. */
    fun stopWithFade() {
        _state.update { it.copy(isPlaying = false) }
        var pending = 0
        decks.forEach { d ->
            if (d.player.playWhenReady && d.player.volume > 0.001f) {
                pending++
                fade(d, 0f) {
                    d.player.stop()
                    pending--
                    if (pending == 0 && !_state.value.isPlaying) stopService()
                }
            } else {
                cancelFade(d)
                d.player.stop()
            }
        }
        if (pending == 0) stopService()
    }

    /** Corte imediato, sem fade (emergência). */
    fun stopNow() {
        decks.forEach { cancelFade(it); it.player.stop(); it.player.volume = 0f }
        _state.update { it.copy(isPlaying = false) }
        updateFading()
        stopService()
    }

    fun setVolume(v: Float) {
        val vol = v.coerceIn(0f, 1f)
        Settings.volume = vol
        _state.update { it.copy(volume = vol) }
        val d = decks[active]
        if (_state.value.isPlaying && d.fadeJob == null) d.player.volume = vol
    }

    fun setFadeSeconds(sec: Float) {
        Settings.fadeSeconds = sec
        _state.update { it.copy(fadeSeconds = sec) }
    }

    fun cycleRepeatMode() {
        val modes = RepeatMode.entries
        val nextMode = modes[(_state.value.repeatMode.ordinal + 1) % modes.size]
        Settings.repeatMode = nextMode.name
        _state.update { it.copy(repeatMode = nextMode) }
        applyRepeatMode()
        autoAdvanceArmed = true
    }

    // ---------------------------------------------------------------- interno

    private fun switchTo(index: Int) {
        val s = _state.value
        val track = s.queue.getOrNull(index) ?: return

        val oldDeck = decks[active]
        val newIndex = 1 - active
        val newDeck = decks[newIndex]

        // Prepara o novo pad em silêncio
        cancelFade(newDeck)
        newDeck.player.stop()
        newDeck.player.volume = 0f
        newDeck.player.setMediaItem(MediaItem.fromUri(track.uri))
        newDeck.player.repeatMode = repeatModeFor(s.repeatMode)
        newDeck.player.prepare()
        newDeck.player.play()

        active = newIndex
        autoAdvanceArmed = true
        _state.update { it.copy(index = index, isPlaying = true, positionMs = 0, durationMs = 0) }

        // Antigo sai em fade (se estava soando), novo entra em fade
        if (oldDeck.player.playWhenReady && oldDeck.player.volume > 0.001f) {
            fade(oldDeck, 0f) { oldDeck.player.stop() }
        } else {
            cancelFade(oldDeck)
            oldDeck.player.stop()
        }
        fade(newDeck, s.volume)
        ensureService()
    }

    private fun pauseWithFade() {
        val d = decks[active]
        _state.update { it.copy(isPlaying = false) }
        fade(d, 0f) { d.player.pause() }
    }

    private fun resumeWithFade() {
        val s = _state.value
        val d = decks[active]
        val st = d.player.playbackState
        if (st == Player.STATE_IDLE || st == Player.STATE_ENDED || d.player.mediaItemCount == 0) {
            switchTo(s.index)
            return
        }
        d.player.play()
        _state.update { it.copy(isPlaying = true) }
        fade(d, s.volume)
        ensureService()
    }

    private fun onActiveEnded() {
        val s = _state.value
        if (s.repeatMode == RepeatMode.LIST && s.queue.size > 1) {
            next()
        } else {
            _state.update { it.copy(isPlaying = false) }
            stopService()
        }
    }

    private fun tick() {
        if (!initialized) return
        val p = decks[active].player
        val dur = p.duration.let { if (it == C.TIME_UNSET || it < 0) 0L else it }
        val pos = p.currentPosition.coerceAtLeast(0)
        _state.update { it.copy(positionMs = pos, durationMs = dur) }

        // Modo "seguir lista": começa o crossfade para o próximo antes do fim
        val s = _state.value
        if (s.repeatMode == RepeatMode.LIST && s.isPlaying && autoAdvanceArmed &&
            dur > 0 && s.queue.size > 1
        ) {
            val fadeMs = fadeMs().coerceAtMost(dur / 2)
            if (dur - pos <= fadeMs) {
                autoAdvanceArmed = false
                next()
            }
        }
    }

    /**
     * Fade com curva de potência constante (seno/cosseno), que soa mais natural
     * ao ouvido do que uma rampa linear.
     */
    private fun fade(deck: Deck, target: Float, onDone: (() -> Unit)? = null) {
        cancelFade(deck)
        val start = deck.player.volume
        val duration = fadeMs()
        deck.fadeJob = scope.launch {
            updateFading()
            if (duration > 0) {
                val t0 = SystemClock.uptimeMillis()
                while (true) {
                    val t = ((SystemClock.uptimeMillis() - t0).toDouble() / duration).coerceIn(0.0, 1.0)
                    val v = if (target >= start) {
                        start + (target - start) * sin(t * PI / 2)
                    } else {
                        target + (start - target) * cos(t * PI / 2)
                    }
                    deck.player.volume = v.toFloat()
                    if (t >= 1.0) break
                    delay(16)
                }
            }
            deck.player.volume = target
            deck.fadeJob = null
            updateFading()
            onDone?.invoke()
        }
    }

    private fun cancelFade(deck: Deck) {
        deck.fadeJob?.cancel()
        deck.fadeJob = null
    }

    private fun updateFading() {
        _state.update { it.copy(isFading = decks.any { d -> d.fadeJob != null }) }
    }

    private fun fadeMs(): Long = (_state.value.fadeSeconds * 1000).toLong()

    private fun repeatModeFor(mode: RepeatMode) =
        if (mode == RepeatMode.ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

    private fun applyRepeatMode() {
        val m = repeatModeFor(_state.value.repeatMode)
        decks.forEach { it.player.repeatMode = m }
    }

    private fun ensureService() {
        if (serviceRunning) return
        try {
            ContextCompat.startForegroundService(app, Intent(app, PadService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun stopService() {
        if (!serviceRunning) return
        app.stopService(Intent(app, PadService::class.java))
    }
}
