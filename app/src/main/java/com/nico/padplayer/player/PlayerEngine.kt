package com.nico.padplayer.player

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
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
import kotlin.random.Random

/**
 * Motor de reprodução das músicas.
 *
 * Usa DOIS players: enquanto um faz fade-out o outro faz fade-in,
 * então a troca de música acontece sem buraco no som (crossfade).
 */
object PlayerEngine {

    /** Crossfade ao avançar/voltar dentro da música: curto, para responder logo ao toque. */
    private const val SEEK_FADE_MS = 1000L

    /** Saída rápida de um deck que ainda soava quando precisamos dele. */
    private const val QUICK_FADE_MS = 300L

    enum class RepeatMode(val label: String) {
        ONE("Repetir música"),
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
        val shuffle: Boolean = false,
        val fadeSeconds: Float = 4f,
        val volume: Float = 1f,
    ) {
        val current: Track? get() = queue.getOrNull(index)
    }

    private class Deck(val player: ExoPlayer) {
        var fadeJob: Job? = null
    }

    /** Troca pedida, com a nova música ainda carregando no deck inativo. */
    private class PendingSwitch(
        val queue: List<Track>,
        val queueId: String,
        val queueName: String,
        val index: Int,
        /** Avanço do modo "seguir lista", sem toque do usuário. */
        val auto: Boolean,
        /** Só ao avançar/voltar dentro da própria música: de onde ela recomeça. */
        val seekMs: Long? = null,
    )

    private lateinit var app: Context
    private val scope = MainScope()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private lateinit var decks: Array<Deck>
    private var active = 0
    private var pendingSwitch: PendingSwitch? = null

    /** Músicas que falharam desde a última troca: próximo/anterior pulam estas. */
    private val failedUris = mutableSetOf<String>()
    private var autoAdvanceArmed = true

    /** Define a ordem aleatória; muda cada vez que ela é ligada. */
    private var shuffleSeed = 0L
    private var initialized = false

    /** Marcado pelo próprio PlayerService. */
    @Volatile
    var serviceRunning = false

    @OptIn(UnstableApi::class)
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        app = context.applicationContext

        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Permite avançar também em MP3 sem índice de posições no cabeçalho
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)

        decks = Array(2) { i ->
            val p = ExoPlayer.Builder(app)
                .setMediaSourceFactory(DefaultMediaSourceFactory(app, extractors))
                .build()
            // Foco de áudio desligado: senão um player pausaria o outro no crossfade.
            p.setAudioAttributes(attrs, false)
            // Se o cabo/fone sair, pausa (evita o som sair alto no alto-falante do celular).
            p.setHandleAudioBecomingNoisy(true)
            p.setWakeMode(C.WAKE_MODE_LOCAL)
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (i == active) {
                        if (playbackState == Player.STATE_ENDED) onActiveEnded()
                        return
                    }
                    val pending = pendingSwitch ?: return
                    when (playbackState) {
                        Player.STATE_READY -> completeSwitch(pending)
                        // Terminou sem nunca ficar pronto: arquivo sem áudio
                        Player.STATE_ENDED -> onSwitchFailed(pending)
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!playWhenReady &&
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                    ) {
                        cancelPendingSwitch()
                        decks.forEach { cancelFade(it); it.player.pause() }
                        _state.update { it.copy(isPlaying = false) }
                        updateFading()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (i == active) {
                        Toast.makeText(app, "Não foi possível tocar este arquivo", Toast.LENGTH_SHORT).show()
                        _state.update { it.copy(isPlaying = false) }
                    } else {
                        pendingSwitch?.let { onSwitchFailed(it) }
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
        if (index !in queue.indices) return
        switchTo(PendingSwitch(queue, queueId, queueName, index, auto = false))
    }

    fun togglePlayPause() {
        val s = _state.value
        if (pendingSwitch != null) {
            // Tocou de novo enquanto a música carregava: desiste da troca
            cancelPendingSwitch()
            if (s.isPlaying) pauseWithFade() else if (isActiveSilent()) stopService()
            return
        }
        when {
            s.current == null -> if (s.queue.isNotEmpty()) switchTo(0)
            s.isPlaying -> pauseWithFade()
            else -> resumeWithFade()
        }
    }

    /** "Tocar" vindo de fora do app (notificação, fone): não desfaz uma música que já está entrando. */
    fun play() {
        if (!_state.value.isPlaying && pendingSwitch == null) togglePlayPause()
    }

    /** "Pausar" vindo de fora do app: nunca faz uma música pausada voltar a tocar. */
    fun pause() {
        if (_state.value.isPlaying || pendingSwitch != null) togglePlayPause()
    }

    fun next() = step(1)

    fun previous() = step(-1)

    /**
     * Vai para [positionMs] da música atual. Tocando, a mesma música entra no outro deck
     * já na nova posição, em crossfade: um seek direto cortaria o som.
     */
    fun seekTo(positionMs: Long) {
        val s = _state.value
        val d = decks[active]
        val other = decks[1 - active]
        if (s.current == null || s.durationMs <= 0 || !d.player.isCurrentMediaItemSeekable) return
        // Outra música já está entrando
        if (pendingSwitch != null && pendingSwitch?.seekMs == null) return
        val target = positionMs.coerceIn(0, maxSeekMs(s))

        if (!s.isPlaying) {
            // Ainda saindo em fade: mexer na posição agora daria um salto audível
            if (d.fadeJob != null) return
            // Pausa antes: uma música que terminou voltaria a tocar sozinha com o seek
            d.player.pause()
            d.player.volume = 0f
            d.player.seekTo(target)
            if (d.player.playbackState == Player.STATE_IDLE) d.player.prepare()
            _state.update { it.copy(positionMs = target) }
            return
        }

        val request = PendingSwitch(s.queue, s.queueId, s.queueName, s.index, auto = false, seekMs = target)
        _state.update { it.copy(positionMs = target) }
        if (other.fadeJob != null) {
            // O outro deck ainda soa (crossfade em andamento): sai rápido, sem corte seco
            fade(other, 0f, QUICK_FADE_MS) {
                other.player.stop()
                if (_state.value.isPlaying) switchTo(request)
            }
        } else {
            switchTo(request)
        }
    }

    /** Para com fade-out e libera o serviço. */
    fun stopWithFade() {
        cancelPendingSwitch()
        _state.update { it.copy(isPlaying = false) }
        var pending = 0
        decks.forEach { d ->
            if (d.player.playWhenReady && d.player.volume > 0.001f) {
                pending++
                fade(d, 0f) {
                    d.player.stop()
                    pending--
                    if (pending == 0 && !_state.value.isPlaying && pendingSwitch == null) {
                        stopService()
                    }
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
        cancelPendingSwitch()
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

    /**
     * Liga ou desliga a ordem aleatória de próximo/anterior e do "seguir lista".
     * Não é salva: um toque sem querer não pode embaralhar a lista do próximo culto.
     */
    fun toggleShuffle() {
        shuffleSeed = Random.nextLong()
        _state.update { it.copy(shuffle = !it.shuffle) }
    }

    // ---------------------------------------------------------------- interno

    /** Deixa uma sobra no final para o crossfade do seek terminar antes da próxima troca. */
    private fun maxSeekMs(s: State): Long {
        val nextFade = if (s.repeatMode == RepeatMode.LIST && s.queue.size > 1) {
            fadeMs().coerceAtMost(s.durationMs / 2)
        } else 0L
        return (s.durationMs - nextFade - SEEK_FADE_MS - 500).coerceAtLeast(0)
    }

    /** Anda na fila a partir da música atual ou da que está carregando, pulando as que falharam. */
    private fun step(direction: Int, auto: Boolean = false) {
        val s = _state.value
        val from = pendingSwitch ?: PendingSwitch(s.queue, s.queueId, s.queueName, s.index, auto)
        stepFrom(from, direction, auto)
    }

    private fun stepFrom(from: PendingSwitch, direction: Int, auto: Boolean) {
        val size = from.queue.size
        if (size == 0) return
        val seed = if (_state.value.shuffle) shuffleSeed else null
        val candidates = stepCandidates(size, from.index, direction, seed)
        val index = candidates.firstOrNull { from.queue[it].uri !in failedUris } ?: candidates.first()
        switchTo(PendingSwitch(from.queue, from.queueId, from.queueName, index, auto))
    }

    private fun switchTo(index: Int) {
        val s = _state.value
        if (index !in s.queue.indices) return
        switchTo(PendingSwitch(s.queue, s.queueId, s.queueName, index, auto = false))
    }

    /**
     * Carrega a nova música em silêncio no deck inativo. A atual continua como está:
     * o crossfade só começa em [completeSwitch], quando a nova está pronta.
     */
    private fun switchTo(request: PendingSwitch) {
        val newDeck = decks[1 - active]
        pendingSwitch = null
        cancelFade(newDeck)
        updateFading()
        newDeck.player.stop()
        newDeck.player.volume = 0f
        newDeck.player.setMediaItem(
            MediaItem.fromUri(request.queue[request.index].uri),
            request.seekMs ?: 0L,
        )
        newDeck.player.repeatMode = repeatModeFor(_state.value.repeatMode)
        pendingSwitch = request
        newDeck.player.prepare()
        // Já em play (volume 0) para manter o wake lock enquanto carrega
        newDeck.player.play()
        ensureService()
    }

    private fun completeSwitch(request: PendingSwitch) {
        val oldDeck = decks[active]
        val newDeck = decks[1 - active]

        pendingSwitch = null
        failedUris.clear()
        active = 1 - active
        autoAdvanceArmed = true
        _state.update {
            it.copy(
                queue = request.queue,
                queueId = request.queueId,
                queueName = request.queueName,
                index = request.index,
                isPlaying = true,
                positionMs = request.seekMs ?: 0,
                durationMs = if (request.seekMs != null) it.durationMs else 0,
            )
        }
        val duration = if (request.seekMs != null) fadeMs().coerceAtMost(SEEK_FADE_MS) else fadeMs()

        // A antiga sai em fade (se estava soando), a nova entra em fade
        if (oldDeck.player.playWhenReady && oldDeck.player.volume > 0.001f) {
            fade(oldDeck, 0f, duration) { oldDeck.player.stop() }
        } else {
            cancelFade(oldDeck)
            oldDeck.player.stop()
        }
        fade(newDeck, _state.value.volume, duration)
        ensureService()
    }

    /** A nova música não abriu: a atual segue tocando (ou pausada), só avisa. */
    private fun onSwitchFailed(request: PendingSwitch) {
        val track = request.queue[request.index]
        cancelPendingSwitch()
        failedUris += track.uri
        Toast.makeText(app, "Não foi possível tocar “${track.name}”", Toast.LENGTH_LONG).show()

        if (request.auto) {
            // Seguindo a lista, tenta a próxima que abrir antes que a atual acabe
            if (request.queue.any { it.uri !in failedUris }) {
                stepFrom(request, 1, auto = true)
            } else if (isActiveSilent()) {
                finishPlayback()
            }
        } else {
            autoAdvanceArmed = true
            // A atual pode ter acabado enquanto a nova carregava
            if (isActiveSilent()) onActiveEnded()
        }
    }

    private fun cancelPendingSwitch() {
        if (pendingSwitch == null) return
        pendingSwitch = null
        decks[1 - active].player.stop()
    }

    private fun isActiveSilent(): Boolean {
        val st = decks[active].player.playbackState
        return st == Player.STATE_IDLE || st == Player.STATE_ENDED
    }

    private fun pauseWithFade() {
        val d = decks[active]
        _state.update { it.copy(isPlaying = false) }
        fade(d, 0f) { d.player.pause() }
    }

    private fun resumeWithFade() {
        val s = _state.value
        val d = decks[active]
        if (isActiveSilent() || d.player.mediaItemCount == 0) {
            switchTo(s.index)
            return
        }
        autoAdvanceArmed = true
        d.player.play()
        _state.update { it.copy(isPlaying = true) }
        fade(d, s.volume)
        ensureService()
    }

    private fun onActiveEnded() {
        val s = _state.value
        val followList = s.repeatMode == RepeatMode.LIST && s.isPlaying && s.queue.size > 1
        when {
            // Já há uma música carregando: ela entra em seguida, ou onSwitchFailed decide
            pendingSwitch != null -> if (!followList) _state.update { it.copy(isPlaying = false) }
            followList -> step(1, auto = true)
            else -> finishPlayback()
        }
    }

    private fun finishPlayback() {
        _state.update { it.copy(isPlaying = false) }
        stopService()
    }

    private fun tick() {
        if (!initialized) return
        val p = decks[active].player
        val dur = p.duration.let { if (it == C.TIME_UNSET || it < 0) 0L else it }
        // Durante um seek, já mostra o destino (senão a bolinha voltaria por um instante)
        val pos = pendingSwitch?.seekMs ?: p.currentPosition.coerceAtLeast(0)
        _state.update { it.copy(positionMs = pos, durationMs = dur) }

        // Modo "seguir lista": começa o crossfade para o próximo antes do fim
        val s = _state.value
        if (s.repeatMode == RepeatMode.LIST && s.isPlaying && autoAdvanceArmed &&
            pendingSwitch == null && dur > 0 && s.queue.size > 1
        ) {
            val fadeMs = fadeMs().coerceAtMost(dur / 2)
            if (dur - pos <= fadeMs) {
                autoAdvanceArmed = false
                step(1, auto = true)
            }
        }
    }

    /**
     * Fade com curva de potência constante (seno/cosseno), que soa mais natural
     * ao ouvido do que uma rampa linear.
     */
    private fun fade(
        deck: Deck,
        target: Float,
        duration: Long = fadeMs(),
        onDone: (() -> Unit)? = null,
    ) {
        cancelFade(deck)
        val start = deck.player.volume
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
            ContextCompat.startForegroundService(app, Intent(app, PlayerService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun stopService() {
        if (!serviceRunning) return
        app.stopService(Intent(app, PlayerService::class.java))
    }
}
