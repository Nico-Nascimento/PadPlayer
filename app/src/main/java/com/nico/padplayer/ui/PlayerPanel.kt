package com.nico.padplayer.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Equalizer as EqualizerIcon
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOn
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nico.padplayer.data.Settings
import com.nico.padplayer.data.SongSettings
import com.nico.padplayer.data.formatDuration
import com.nico.padplayer.player.Click
import com.nico.padplayer.player.CountIn
import com.nico.padplayer.player.Equalizer
import com.nico.padplayer.player.PlayerEngine
import com.nico.padplayer.player.Tempo
import com.nico.padplayer.player.Transpose

/** Painel recolhido; vale para todas as telas enquanto o app estiver aberto. */
private var panelCollapsed by mutableStateOf(false)

@Composable
fun PlayerPanel(onOpenSettings: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            Modifier
                .fillMaxWidth()
                .animateContentSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            if (panelCollapsed) CollapsedPanel() else ExpandedPanel(onOpenSettings)
        }
    }
}

/**
 * Tocar alterna entre recolhido e aberto; arrastar para baixo recolhe e para cima abre.
 * Os botões dentro da área continuam recebendo o toque normalmente.
 */
private fun Modifier.panelToggle(): Modifier = composed {
    val threshold = with(LocalDensity.current) { 24.dp.toPx() }
    var total by remember { mutableFloatStateOf(0f) }
    this
        .pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = {
                    if (total > threshold) panelCollapsed = true
                    else if (total < -threshold) panelCollapsed = false
                },
            ) { change, amount ->
                change.consume()
                total += amount
            }
        }
        .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClickLabel = if (panelCollapsed) "Abrir o player" else "Recolher o player",
        ) { panelCollapsed = !panelCollapsed }
}

/** Alça no topo do painel, indicando que dá para arrastar. */
@Composable
private fun PanelHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(width = 36.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp))
        )
    }
}

/** Só o nome, pequeno, e anterior / tocar-pausar / próximo. */
@Composable
private fun CollapsedPanel() {
    val st by PlayerEngine.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.panelToggle().padding(start = 16.dp, end = 8.dp, bottom = 4.dp)) {
        PanelHandle()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                st.current?.name ?: "Nenhuma música selecionada",
                style = MaterialTheme.typography.labelMedium,
                color = if (st.isFading) colors.primary else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (st.loop != null) {
                IconButton(onClick = { PlayerEngine.releaseLoop() }) {
                    Icon(Icons.Default.RepeatOn, "Soltar a repetição do trecho", tint = colors.primary)
                }
            }
            IconButton(onClick = { PlayerEngine.previous() }) {
                Icon(Icons.Default.SkipPrevious, "Anterior", Modifier.size(26.dp))
            }
            FilledIconButton(onClick = { PlayerEngine.togglePlayPause() }, modifier = Modifier.size(44.dp)) {
                Icon(
                    if (st.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (st.isPlaying) "Pausar" else "Tocar",
                    Modifier.size(28.dp),
                )
            }
            IconButton(onClick = { PlayerEngine.next() }) {
                Icon(Icons.Default.SkipNext, "Próximo", Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun ExpandedPanel(onOpenSettings: () -> Unit) {
    val st by PlayerEngine.state.collectAsState()
    val pitches by SongSettings.pitches.collectAsState()
    val speeds by SongSettings.speeds.collectAsState()
    val countBeat by CountIn.beat.collectAsState()
    val clickOn by Click.enabled.collectAsState()
    val eq by Equalizer.state.collectAsState()
    val eqOn = eq.enabled
    val colors = MaterialTheme.colorScheme

    // Saindo em fade (pausando/parando) não dá para avançar sem um salto no som
    val canSeek = st.current != null && st.durationMs > 0 && (st.isPlaying || !st.isFading)
    // Posição (0 a 1) enquanto o dedo arrasta; a música só muda de posição ao soltar
    var dragging by remember(st.current?.uri, canSeek) { mutableStateOf<Float?>(null) }
    val shownMs = dragging?.let { (it * st.durationMs).toLong() } ?: st.positionMs

    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)) {
        // Alça + nome + estado: tocar ou arrastar para baixo recolhe o painel
        Column(Modifier.panelToggle()) {
            PanelHandle()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        st.current?.name ?: "Nenhuma música selecionada",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val status = when {
                        countBeat != null -> "Contagem: $countBeat"
                        st.current == null -> "Toque em uma música para começar"
                        st.isFading && st.isPlaying -> "Entrando (fade)…"
                        st.isFading -> "Saindo (fade)…"
                        st.isPlaying && st.loop != null -> "Repetindo trecho"
                        st.isPlaying -> "Tocando"
                        else -> "Pausado"
                    }
                    val time = if (st.current != null)
                        " · ${formatDuration(shownMs)} / ${formatDuration(st.durationMs)}" else ""
                    val pitch = st.current?.let { pitches[it.uri] }
                        ?.let { " · ${Transpose.shortLabel(it)}" } ?: ""
                    val speed = st.current?.let { speeds[it.uri] }
                        ?.let { " · ${Tempo.shortLabel(it)}" } ?: ""
                    Text(
                        status + time + pitch + speed + (if (clickOn) " · Click" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (st.isFading || countBeat != null) colors.primary else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (st.loop != null) {
                    AssistChip(
                        onClick = { PlayerEngine.releaseLoop() },
                        modifier = Modifier.height(32.dp).padding(end = 6.dp),
                        label = { Text("Soltar trecho") },
                        leadingIcon = { Icon(Icons.Default.RepeatOn, null, Modifier.size(16.dp)) },
                        colors = AssistChipDefaults.assistChipColors(
                            labelColor = colors.primary,
                            leadingIconContentColor = colors.primary,
                        ),
                    )
                }
                if (eqOn) {
                    // Só informativo: um ajuste esquecido ligado valeria no próximo culto
                    Icon(
                        Icons.Default.EqualizerIcon,
                        "Equalizador ligado",
                        tint = colors.primary,
                        modifier = Modifier.padding(end = 6.dp).size(20.dp),
                    )
                }
                AssistChip(
                    onClick = onOpenSettings,
                    modifier = Modifier.height(32.dp),
                    label = {
                        Text(
                            if (st.fadeOnPause || st.fadeOnSkip) "Fade ${fmtSec(st.fadeSeconds)}" else "Sem fade"
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(labelColor = colors.primary),
                )
            }
        }

        // Posição: arrastar a bolinha avança ou volta na música
        SlimSlider(
            value = if (st.durationMs > 0) (shownMs.toFloat() / st.durationMs).coerceIn(0f, 1f) else 0f,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { PlayerEngine.seekTo((it * st.durationMs).toLong()) }
                dragging = null
            },
            enabled = canSeek,
            description = "Posição na música",
            modifier = Modifier.fillMaxWidth(),
        )

        // Controles grandes
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StopButton()
            ModeButton(
                icon = Icons.Default.Shuffle,
                description = if (st.shuffle) "Ordem aleatória ligada" else "Ordem aleatória desligada",
                on = st.shuffle,
                onClick = { PlayerEngine.toggleShuffle() },
            )
            IconButton(onClick = { PlayerEngine.previous() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.SkipPrevious, "Anterior", Modifier.size(30.dp))
            }
            FilledIconButton(
                onClick = { PlayerEngine.togglePlayPause() },
                modifier = Modifier.size(60.dp),
            ) {
                Icon(
                    if (st.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (st.isPlaying) "Pausar" else "Tocar",
                    Modifier.size(36.dp),
                )
            }
            IconButton(onClick = { PlayerEngine.next() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.SkipNext, "Próximo", Modifier.size(30.dp))
            }
            ModeButton(
                icon = when (st.repeatMode) {
                    PlayerEngine.RepeatMode.ONE -> Icons.Default.RepeatOne
                    PlayerEngine.RepeatMode.LIST -> Icons.Default.Repeat
                    PlayerEngine.RepeatMode.OFF -> Icons.AutoMirrored.Filled.ArrowForward
                },
                description = st.repeatMode.label,
                on = st.repeatMode != PlayerEngine.RepeatMode.OFF,
                onClick = { PlayerEngine.cycleRepeatMode() },
            )
        }

        // Volume
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Filled.VolumeUp, null,
                tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            SlimSlider(
                value = st.volume,
                onValueChange = { PlayerEngine.setVolume(it) },
                description = "Volume",
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                st.repeatMode.label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** Barra fina com uma bolinha para arrastar; ocupa menos altura que o Slider padrão. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlimSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val sliderColors = SliderDefaults.colors(inactiveTrackColor = colors.outline)
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        modifier = modifier.height(32.dp).semantics { contentDescription = description },
        thumb = {
            // A caixa mais alta que a bolinha aumenta a área de toque
            Box(Modifier.size(width = 16.dp, height = 32.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(16.dp)
                        .background(if (enabled) colors.primary else colors.onSurfaceVariant, CircleShape)
                )
            }
        },
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                modifier = Modifier.height(4.dp),
                enabled = enabled,
                colors = sliderColors,
                drawStopIndicator = null,
                thumbTrackGapSize = 0.dp,
            )
        },
    )
}

/** Toque = parar com fade. Segurar = parar na hora. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StopButton() {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .combinedClickable(
                onClick = { PlayerEngine.stopWithFade() },
                onLongClick = { PlayerEngine.stopNow() },
                onClickLabel = "Parar com fade",
                onLongClickLabel = "Parar imediatamente",
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Stop, "Parar", Modifier.size(28.dp))
    }
}

/** Botão de modo, com fundo colorido quando ligado. */
@Composable
private fun ModeButton(icon: ImageVector, description: String, on: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) colors.primaryContainer else colors.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(onClick = onClick) {
            Icon(
                icon,
                contentDescription = description,
                tint = if (on) colors.primary else colors.onSurfaceVariant,
            )
        }
    }
}

fun fmtSec(v: Float): String =
    if (v % 1f == 0f) "${v.toInt()}s" else "%.1fs".format(v).replace('.', ',')

@Composable
fun SettingsDialog(onDismiss: () -> Unit) {
    val st by PlayerEngine.state.collectAsState()
    val keepOn by Settings.keepScreenOn.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configurações") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Duração do fade: ${fmtSec(st.fadeSeconds)}", fontWeight = FontWeight.Medium)
                Text(
                    "Vale para o que estiver ligado abaixo e para o botão Parar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = st.fadeSeconds,
                    onValueChange = { PlayerEngine.setFadeSeconds(Math.round(it * 2f) / 2f) },
                    valueRange = 0.5f..15f,
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(2f, 4f, 6f, 8f, 12f).forEach { v ->
                        AssistChip(onClick = { PlayerEngine.setFadeSeconds(v) }, label = { Text(fmtSec(v)) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow(
                    "Fade ao pausar",
                    st.fadeOnPause,
                    "Ao pausar e ao voltar a tocar.",
                ) { PlayerEngine.setFadeOnPause(it) }
                SwitchRow(
                    "Fade ao avançar",
                    st.fadeOnSkip,
                    "Ao começar ou trocar de música: próxima, anterior, toque na lista e “Seguir lista”.",
                ) { PlayerEngine.setFadeOnSkip(it) }

                HorizontalDivider(Modifier.padding(vertical = 12.dp))

                Text("Ao terminar a música", fontWeight = FontWeight.Medium)
                TextButton(onClick = { PlayerEngine.cycleRepeatMode() }) {
                    Text(
                        when (st.repeatMode) {
                            PlayerEngine.RepeatMode.ONE -> "Repetir a mesma música (loop)"
                            PlayerEngine.RepeatMode.LIST -> "Seguir para o próximo da lista"
                            PlayerEngine.RepeatMode.OFF -> "Tocar uma vez e parar"
                        } + "  ›"
                    )
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Manter tela ligada", fontWeight = FontWeight.Medium)
                        Text(
                            "Útil durante o culto",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = keepOn, onCheckedChange = { Settings.setKeepScreenOn(it) })
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp))

                VersionRow()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
