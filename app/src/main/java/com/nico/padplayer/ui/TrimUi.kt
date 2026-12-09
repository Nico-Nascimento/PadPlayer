package com.nico.padplayer.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.nico.padplayer.data.Library
import com.nico.padplayer.data.Track
import com.nico.padplayer.player.PlayerEngine
import com.nico.padplayer.trim.Cut
import com.nico.padplayer.trim.Trimmer
import com.nico.padplayer.trim.clampCut
import com.nico.padplayer.trim.cutName
import com.nico.padplayer.trim.formatCutTime
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Quanto do fim do trecho o botão "Ouvir" do fim toca. */
private const val END_PREVIEW_MS = 5_000L

private val FADE_CHOICES = listOf(0L, 1_000L, 3_000L, 5_000L)

/** Tela "Cortar música": escolhe a música e, depois, o trecho. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrimScreen(onClose: () -> Unit, onOpenSettings: () -> Unit) {
    val tracks by Library.tracks.collectAsState()
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editing = tracks.firstOrNull { it.id == editingId }

    BackHandler(enabled = editing != null) { editingId = null }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { if (editing != null) editingId = null else onClose() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                    }
                },
                title = { Text("Cortar música", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
            )
        },
        bottomBar = { PlayerPanel(onOpenSettings = onOpenSettings) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TrimBar()
            if (editing != null) {
                TrimEditor(editing)
            } else {
                TrimPicker(onPick = { editingId = it.id })
            }
        }
    }
}

@Composable
private fun TrimPicker(onPick: (Track) -> Unit) {
    val tracks by Library.tracks.collectAsState()
    val loading by Library.loading.collectAsState()
    val loaded by Library.loaded.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(tracks, query) { filterTracks(tracks, query) }

    Column(Modifier.fillMaxSize()) {
        SearchField(query) { query = it }
        when {
            !loaded && loading -> CenterBox { CircularProgressIndicator() }
            tracks.isEmpty() -> EmptyMessage("Nenhuma música encontrada no celular.")
            filtered.isEmpty() -> EmptyMessage("Nada encontrado para \"$query\".")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Text(
                        "Toque na música que quer cortar",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                items(filtered, key = { it.id }) { t ->
                    TrackRow(track = t, playing = false, onClick = { onPick(t) }) {
                        Icon(
                            Icons.Default.ContentCut,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun TrimEditor(track: Track) {
    val context = LocalContext.current
    val engine by PlayerEngine.state.collectAsState()
    val trim by Trimmer.state.collectAsState()
    val busy = trim is Trimmer.State.Working
    // A prévia sairia no mesmo som da música do culto
    val live = engine.isPlaying

    // Player só da prévia, independente dos dois do PlayerEngine e sem foco de áudio
    val player = remember(track.id) {
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractors))
            .build()
    }
    var durationMs by remember(track.id) { mutableLongStateOf(0L) }
    var failed by remember(track.id) { mutableStateOf(false) }
    var previewing by remember(track.id) { mutableStateOf(false) }
    var positionMs by remember(track.id) { mutableLongStateOf(0L) }
    /** A prévia começou antes do fim do trecho: para sozinha ao chegar nele. */
    var stopAtEnd by remember(track.id) { mutableStateOf(false) }

    var startMs by rememberSaveable(track.id) { mutableLongStateOf(0L) }
    // -1: até o fim, enquanto a duração não é conhecida
    var endMs by rememberSaveable(track.id) { mutableLongStateOf(-1L) }
    var fadeInMs by rememberSaveable(track.id) { mutableLongStateOf(0L) }
    var fadeOutMs by rememberSaveable(track.id) { mutableLongStateOf(0L) }
    var name by rememberSaveable(track.id) { mutableStateOf(cutName(track.name)) }

    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && durationMs == 0L) {
                    val d = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: track.durationMs
                    if (d > 0) {
                        durationMs = d
                        val (s, e) = clampCut(startMs, if (endMs < 0) d else endMs, d, movedStart = false)
                        startMs = s
                        endMs = e
                    } else {
                        failed = true
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                previewing = isPlaying
                positionMs = player.currentPosition
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        })
        player.setMediaItem(MediaItem.fromUri(track.uri))
        player.prepare()
        onDispose { player.release() }
    }

    // Música do culto começou: a prévia para na hora
    LaunchedEffect(live) { if (live) player.pause() }

    // App em segundo plano: a prévia não continua tocando sozinha
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(previewing) {
        while (previewing) {
            positionMs = player.currentPosition
            if (positionMs >= endMs && stopAtEnd) {
                player.pause()
                break
            }
            delay(50)
        }
    }

    fun listenFrom(ms: Long) {
        if (live || durationMs == 0L) return
        val from = ms.coerceIn(0, durationMs)
        stopAtEnd = from < endMs
        player.seekTo(from)
        positionMs = from
        player.play()
    }

    fun setCut(start: Long, end: Long, movedStart: Boolean) {
        val (s, e) = clampCut(start, end, durationMs, movedStart)
        startMs = s
        endMs = e
    }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) Toast.makeText(context, "Sem permissão para salvar no celular", Toast.LENGTH_LONG).show()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text(
                track.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.folder.isNotBlank()) Text(
                track.folder,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (failed) {
            Text("Não foi possível abrir este arquivo.", color = MaterialTheme.colorScheme.error)
        } else if (durationMs == 0L) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        } else {
            // ---- Trecho
            val range = startMs.toFloat()..endMs.toFloat()
            RangeSlider(
                value = range,
                onValueChange = { r ->
                    val movedStart = abs(r.start - range.start) >= abs(r.endInclusive - range.endInclusive)
                    setCut(r.start.toLong(), r.endInclusive.toLong(), movedStart)
                },
                valueRange = 0f..durationMs.toFloat(),
                enabled = !busy,
            )
            Text(
                "Trecho: ${formatCutTime(endMs - startMs)} de ${formatCutTime(durationMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
    
            PointEditor(
                label = "Início",
                valueMs = startMs,
                previewMs = positionMs,
                enabled = !busy,
                canListen = !live,
                onChange = { setCut(it, endMs, movedStart = true) },
                onListen = { listenFrom(startMs) },
            )
            PointEditor(
                label = "Fim",
                valueMs = endMs,
                previewMs = positionMs,
                enabled = !busy,
                canListen = !live,
                onChange = { setCut(startMs, it, movedStart = false) },
                onListen = { listenFrom(maxOf(startMs, endMs - END_PREVIEW_MS)) },
            )
    
            // ---- Prévia
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (previewing) player.pause() else listenFrom(positionMs) },
                        enabled = !live,
                    ) {
                        Icon(
                            if (previewing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            if (previewing) "Pausar prévia" else "Tocar prévia",
                        )
                    }
                    Text("Prévia  ${formatCutTime(positionMs)}", style = MaterialTheme.typography.labelLarge)
                }
                Slider(
                    value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = {
                        positionMs = it.toLong()
                        stopAtEnd = positionMs < endMs
                        player.seekTo(positionMs)
                    },
                    valueRange = 0f..durationMs.toFloat(),
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (live) Text(
                    "Pause a música que está tocando para ouvir a prévia.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                )
            }
    
            // ---- Fades
            FadeChoice("Fade no início", fadeInMs, enabled = !busy) { fadeInMs = it }
            FadeChoice("Fade no fim", fadeOutMs, enabled = !busy) { fadeOutMs = it }
    
            // ---- Salvar
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nome da música cortada") },
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    if (!canWriteMusic(context)) {
                        permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        return@Button
                    }
                    player.pause()
                    Trimmer.start(context, track, Cut(startMs, endMs, fadeInMs, fadeOutMs), name.trim())
                },
                enabled = !busy && name.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.ContentCut, null)
                Spacer(Modifier.width(8.dp))
                Text("Cortar e salvar")
            }
            Text(
                "O arquivo original não é alterado: o trecho é salvo como uma música nova, na pasta " +
                    "Music/PlayerAll, e aparece em Músicas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Ajuste fino de um ponto do corte: passos de 0,1 s e 1 s, ouvir e marcar pela prévia. */
@Composable
private fun PointEditor(
    label: String,
    valueMs: Long,
    previewMs: Long,
    enabled: Boolean,
    canListen: Boolean,
    onChange: (Long) -> Unit,
    onListen: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(formatCutTime(valueMs), style = MaterialTheme.typography.titleLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(-1_000L to "−1 s", -100L to "−0,1", 100L to "+0,1", 1_000L to "+1 s").forEach { (step, text) ->
                OutlinedButton(
                    onClick = { onChange(valueMs + step) },
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(text, maxLines = 1) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onListen, enabled = canListen) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(4.dp))
                Text("Ouvir")
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onChange(previewMs) }, enabled = enabled) {
                Text("Usar ${formatCutTime(previewMs)} da prévia")
            }
        }
    }
}

@Composable
private fun FadeChoice(label: String, valueMs: Long, enabled: Boolean, onChange: (Long) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FADE_CHOICES.forEach { ms ->
                FilterChip(
                    selected = valueMs == ms,
                    onClick = { onChange(ms) },
                    enabled = enabled,
                    label = { Text(if (ms == 0L) "Sem" else "${ms / 1000} s") },
                )
            }
        }
    }
}

/** Faixa com o andamento e o resultado do corte. Não ocupa espaço sem corte. */
@Composable
fun TrimBar() {
    val s by Trimmer.state.collectAsState()
    var adding by remember { mutableStateOf<Track?>(null) }
    if (s is Trimmer.State.Idle) return

    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh)) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (title, sub) = when (val st = s) {
                is Trimmer.State.Working -> "Cortando…" to st.name
                is Trimmer.State.Done -> "Música cortada salva" to st.track.name
                is Trimmer.State.Failed -> "Não foi possível cortar" to st.reason
                Trimmer.State.Idle -> "" to ""
            }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (s is Trimmer.State.Failed) colors.error else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when (val st = s) {
                is Trimmer.State.Working -> TextButton(onClick = { Trimmer.cancel() }) { Text("Cancelar") }
                is Trimmer.State.Done -> TextButton(onClick = { adding = st.track }) { Text("Adicionar à lista") }
                else -> {}
            }
            if (s !is Trimmer.State.Working) {
                IconButton(onClick = { Trimmer.dismiss() }) { Icon(Icons.Default.Close, "Fechar aviso") }
            }
        }
        (s as? Trimmer.State.Working)?.let { st ->
            LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
        }
    }

    adding?.let { t -> AddToPlaylistDialog(listOf(t)) { adding = null } }
}
