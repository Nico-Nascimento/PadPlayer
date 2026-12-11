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
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.nico.padplayer.data.Sections
import com.nico.padplayer.data.Settings
import com.nico.padplayer.data.SongSettings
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

    /** Entrada da música depois da contagem: só o bastante para não estalar. */
    private const val COUNT_IN_FADE_MS = 15L

    /** Com o fade desligado nas configurações: parece imediato, mas não estala. */
    private const val NO_FADE_MS = 50L

    /**
     * Na repetição de trecho, a volta ao início começa este tempo antes do fim: cabe o carregamento
     * e o crossfade, que termina perto do fim do trecho.
     */
    private const val LOOP_LEAD_MS = SEEK_FADE_MS + 300

    /** Trecho da música atual que se repete até ser solto. */
    data class Loop(val startMs: Long, val endMs: Long)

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
        /** Fade ao pausar e ao voltar a tocar. */
        val fadeOnPause: Boolean = true,
        /** Fade ao começar ou trocar de música, também no "seguir lista". */
        val fadeOnSkip: Boolean = true,
        val volume: Float = 1f,
        val loop: Loop? = null,
        /** Velocidade do deck ativo (1 = normal): as posições são da música, não do relógio. */
        val speed: Float = 1f,
    ) {
        val current: Track? get() = queue.getOrNull(index)
    }

    private class Deck(val player: ExoPlayer, val click: ClickProcessor) {
        var fadeJob: Job? = null
    }

    /** Troca pedida, com a nova música carregando no deck inativo ou esperando ele se calar. */
    private class PendingSwitch(
        val queue: List<Track>,
        val queueId: String,
        val queueName: String,
        val index: Int,
        /** Avanço do modo "seguir lista", sem toque do usuário. */
        val auto: Boolean,
        /** Só ao avançar/voltar dentro da própria música: de onde ela recomeça. */
        val seekMs: Long? = null,
    ) {
        /** Decidido em [switchTo]: a música espera a contagem antes de entrar. */
        var countIn = false

        /** Já está no deck inativo. Antes disso, o deck ainda toca a música que sai, em fade rápido. */
        var loaded = false
    }

    private lateinit var app: Context
    private val scope = MainScope()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private lateinit var decks: Array<Deck>
    private var active = 0
    private var pendingSwitch: PendingSwitch? = null

    /** A contagem do [pendingSwitch] está tocando. */
    private var countingIn = false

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
            val click = ClickProcessor()
            // Um equalizador por deck, os dois lendo a mesma curva de Equalizer
            val eq = EqProcessor()
            val p = ExoPlayer.Builder(app, ClickRenderersFactory(app, eq, click))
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
                    // Ainda não carregada: o aviso é da música que está saindo
                    val pending = pendingSwitch?.takeIf { it.loaded } ?: return
                    when (playbackState) {
                        Player.STATE_READY ->
                            if (pending.countIn) startCountIn(pending) else completeSwitch(pending)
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
                        pendingSwitch?.takeIf { it.loaded }?.let { onSwitchFailed(it) }
                    }
                }
            })
            Deck(p, click)
        }

        // BPM corrigido (÷2, ×2), batida ajustada ou nova análise: o click muda na hora
        scope.launch { SongSettings.analyses.collect { decks.forEach(::updateClickGrid) } }

        _state.update {
            it.copy(
                fadeSeconds = Settings.fadeSeconds,
                fadeOnPause = Settings.fadeOnPause,
                fadeOnSkip = Settings.fadeOnSkip,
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
     * Ir para fora do trecho em repetição solta a repetição.
     */
    fun seekTo(positionMs: Long) {
        val loop = _state.value.loop
        if (loop != null && positionMs !in loop.startMs until loop.endMs) releaseLoop()
        seekInternal(positionMs)
    }

    /** Posição atual, mais precisa que a do [state] (atualizada a cada 200 ms). */
    fun currentPositionMs(): Long =
        pendingSwitch?.seekMs ?: decks[active].player.currentPosition.coerceAtLeast(0)

    /**
     * Repete o trecho até [releaseLoop]: perto do fim, volta ao início em crossfade curto.
     * Se a música estiver fora do trecho, vai para o início dele.
     */
    fun repeatSection(startMs: Long, endMs: Long) {
        val s = _state.value
        if (s.current == null || endMs - startMs < Sections.MIN_LOOP_MS) return
        // Outra música já está entrando
        if (pendingSwitch != null && pendingSwitch?.seekMs == null) return
        _state.update { it.copy(loop = Loop(startMs, endMs)) }
        val pos = currentPositionMs()
        if (pos < startMs || pos >= endMs) seekInternal(startMs)
    }

    /** A música segue normalmente depois do trecho. */
    fun releaseLoop() {
        _state.update { it.copy(loop = null) }
    }

    private fun seekInternal(positionMs: Long) {
        val s = _state.value
        val d = decks[active]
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

        _state.update { it.copy(positionMs = target) }
        switchTo(PendingSwitch(s.queue, s.queueId, s.queueName, s.index, auto = false, seekMs = target))
    }

    /** Para com fade-out e libera o serviço. */
    fun stopWithFade() {
        cancelPendingSwitch()
        _state.update { it.copy(isPlaying = false, loop = null) }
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
        _state.update { it.copy(isPlaying = false, loop = null) }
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

    fun setFadeOnPause(on: Boolean) {
        Settings.fadeOnPause = on
        _state.update { it.copy(fadeOnPause = on) }
    }

    fun setFadeOnSkip(on: Boolean) {
        Settings.fadeOnSkip = on
        _state.update { it.copy(fadeOnSkip = on) }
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

    /**
     * Muda o tom da música atual, em semitons, e guarda para as próximas vezes.
     * Vale na hora, sem parar o som; também no outro deck se ele tiver a mesma música
     * (avanço em crossfade), para os dois não soarem desafinados entre si.
     */
    fun setPitch(semitones: Int) {
        val uri = _state.value.current?.uri ?: return
        SongSettings.setPitch(uri, semitones)
        applyParams(uri)
    }

    /** Muda a velocidade da música atual, em %, sem mudar o tom; como o tom, vale na hora e fica salva. */
    fun setSpeed(percent: Int) {
        val uri = _state.value.current?.uri ?: return
        SongSettings.setSpeed(uri, percent)
        applyParams(uri)
    }

    // ---------------------------------------------------------------- interno

    private fun paramsFor(uri: String) = PlaybackParameters(
        Tempo.factor(SongSettings.speed(uri)),
        Transpose.pitchFactor(SongSettings.pitch(uri)),
    )

    private fun applyParams(uri: String) {
        val params = paramsFor(uri)
        decks.forEach { d ->
            if (d.player.currentMediaItem?.localConfiguration?.uri?.toString() == uri) {
                d.player.playbackParameters = params
            }
        }
        _state.update { it.copy(speed = decks[active].player.playbackParameters.speed) }
    }

    /** Deixa uma sobra no final para o crossfade do seek terminar antes da próxima troca. */
    private fun maxSeekMs(s: State): Long {
        val nextFade = if (s.repeatMode == RepeatMode.LIST && s.fadeOnSkip && s.queue.size > 1) {
            fadeMs().coerceAtMost(Tempo.realMs(s.durationMs, s.speed) / 2)
        } else 0L
        val reserve = Tempo.mediaMs(nextFade + SEEK_FADE_MS + 500, s.speed)
        return (s.durationMs - reserve).coerceAtLeast(0)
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
     * Se o deck inativo ainda soa (crossfade em andamento), ele sai rápido antes, sem corte seco.
     */
    private fun switchTo(request: PendingSwitch) {
        val newDeck = decks[1 - active]
        // Decidido antes de parar o deck: a contagem só vale começando do silêncio
        request.countIn = wantsCountIn(request)
        stopCountIn()
        if (newDeck.fadeJob == null) {
            loadPending(request)
            return
        }
        // Toques seguidos: a saída rápida já começou, e só a última música pedida entra
        val leaving = pendingSwitch?.loaded == false
        pendingSwitch = request
        if (!leaving) {
            fade(newDeck, 0f, QUICK_FADE_MS) {
                newDeck.player.stop()
                // null se o usuário desistiu da troca nesse meio tempo
                pendingSwitch?.let { loadPending(it) }
            }
        }
        ensureService()
    }

    private fun loadPending(request: PendingSwitch) {
        val newDeck = decks[1 - active]
        val uri = request.queue[request.index].uri
        pendingSwitch = null
        cancelFade(newDeck)
        updateFading()
        newDeck.player.stop()
        newDeck.player.volume = 0f
        newDeck.player.setMediaItem(MediaItem.fromUri(uri), request.seekMs ?: 0L)
        newDeck.player.repeatMode = repeatModeFor(_state.value.repeatMode)
        newDeck.player.playbackParameters = paramsFor(uri)
        updateClickGrid(newDeck)
        request.loaded = true
        pendingSwitch = request
        newDeck.player.prepare()
        // Já em play (volume 0) para manter o wake lock enquanto carrega. Com contagem, espera parado:
        // a música precisa começar do início quando a contagem acabar.
        if (!request.countIn) newDeck.player.play()
        ensureService()
    }

    /**
     * Contagem só quando o usuário começa uma música do início com nada soando, e se ela tiver as
     * batidas detectadas. Nunca no "seguir lista", no avanço dentro da música nem por cima de outra.
     */
    private fun wantsCountIn(request: PendingSwitch): Boolean =
        Click.countIn.value && !request.auto && request.seekMs == null &&
            decks.none { it.player.playWhenReady && it.player.volume > 0.001f } &&
            SongSettings.analysis(request.queue[request.index].uri)?.hasBeat == true

    /** A nova música está pronta e parada: toca a contagem e a música entra na batida seguinte. */
    private fun startCountIn(request: PendingSwitch) {
        if (countingIn) return
        val uri = request.queue[request.index].uri
        val analysis = SongSettings.analysis(uri)
        val bpm = analysis?.bpm
        val beatMs = analysis?.beatMs
        if (bpm == null || beatMs == null) {
            completeSwitch(request, COUNT_IN_FADE_MS)
            return
        }
        countingIn = true
        CountIn.start(
            scope = scope,
            bpm = bpm,
            beatMs = beatMs,
            beats = Click.countInBeats.value,
            speed = Tempo.factor(SongSettings.speed(uri)),
            volume = _state.value.volume,
        ) {
            countingIn = false
            if (pendingSwitch === request) completeSwitch(request, COUNT_IN_FADE_MS)
        }
    }

    private fun stopCountIn() {
        if (!countingIn) return
        countingIn = false
        CountIn.cancel()
    }

    /** O click do deck segue as batidas da música carregada nele. */
    private fun updateClickGrid(deck: Deck) {
        val uri = deck.player.currentMediaItem?.localConfiguration?.uri?.toString()
        val a = uri?.let { SongSettings.analysis(it) }
        deck.click.grid = if (a?.bpm != null && a.beatMs != null) ClickProcessor.Grid(a.bpm, a.beatMs) else null
    }

    private fun completeSwitch(request: PendingSwitch, fadeOverrideMs: Long? = null) {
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
                // Outra música (ou a mesma do começo): o trecho em repetição era da anterior
                loop = if (request.seekMs != null) it.loop else null,
            )
        }
        val duration = fadeOverrideMs
            ?: if (request.seekMs != null) fadeMs().coerceAtMost(SEEK_FADE_MS) else skipFadeMs()
        // Depois da contagem, o deck esperava parado
        if (!newDeck.player.playWhenReady) newDeck.player.play()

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
        val pending = pendingSwitch ?: return
        stopCountIn()
        pendingSwitch = null
        // Não carregada: o deck ainda toca a música que sai, e o fade dela termina sozinho
        if (pending.loaded) decks[1 - active].player.stop()
    }

    private fun isActiveSilent(): Boolean {
        val st = decks[active].player.playbackState
        return st == Player.STATE_IDLE || st == Player.STATE_ENDED
    }

    private fun pauseWithFade() {
        val d = decks[active]
        _state.update { it.copy(isPlaying = false) }
        // Sem fade ao pausar, a música que ainda saía num crossfade não pode continuar soando
        val other = decks[1 - active]
        if (!_state.value.fadeOnPause && other.fadeJob != null) {
            fade(other, 0f, NO_FADE_MS) { other.player.stop() }
        }
        fade(d, 0f, pauseFadeMs()) { d.player.pause() }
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
        fade(d, s.volume, pauseFadeMs())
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
        _state.update { it.copy(isPlaying = false, loop = null) }
        stopService()
    }

    private fun tick() {
        if (!initialized) return
        val p = decks[active].player
        val dur = p.duration.let { if (it == C.TIME_UNSET || it < 0) 0L else it }
        // Durante um seek, já mostra o destino (senão a bolinha voltaria por um instante)
        val pos = pendingSwitch?.seekMs ?: p.currentPosition.coerceAtLeast(0)
        val speed = p.playbackParameters.speed
        _state.update { it.copy(positionMs = pos, durationMs = dur, speed = speed) }

        val s = _state.value

        // Repetindo um trecho: volta ao início dele antes do fim, e não segue a lista
        s.loop?.let { loop ->
            val lead = Tempo.mediaMs(LOOP_LEAD_MS, speed)
            if (s.isPlaying && pendingSwitch == null && pos >= loop.endMs - lead) {
                seekInternal(loop.startMs)
            }
            return
        }

        // Modo "seguir lista": começa o crossfade para o próximo antes do fim. Sem fade ao avançar, a música
        // toca até o fim e a próxima entra em onActiveEnded
        if (s.repeatMode == RepeatMode.LIST && s.fadeOnSkip && s.isPlaying && autoAdvanceArmed &&
            pendingSwitch == null && dur > 0 && s.queue.size > 1
        ) {
            // O fade conta em tempo real; a 50%, o que falta da música leva o dobro
            val fadeMs = fadeMs().coerceAtMost(Tempo.realMs(dur, speed) / 2)
            if (Tempo.realMs(dur - pos, speed) <= fadeMs) {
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

    private fun pauseFadeMs(): Long = if (_state.value.fadeOnPause) fadeMs() else NO_FADE_MS

    private fun skipFadeMs(): Long = if (_state.value.fadeOnSkip) fadeMs() else NO_FADE_MS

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
