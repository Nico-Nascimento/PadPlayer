package com.nico.padplayer.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nico.padplayer.data.Settings
import com.nico.padplayer.data.formatDuration
import com.nico.padplayer.player.PadEngine

@Composable
fun PlayerPanel(onOpenSettings: () -> Unit) {
    val st by PadEngine.state.collectAsState()
    val colors = MaterialTheme.colorScheme

    Surface(color = colors.surfaceContainerHigh) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Nome + estado
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        st.current?.name ?: "Nenhum pad selecionado",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val status = when {
                        st.current == null -> "Toque em uma música para começar"
                        st.isFading && st.isPlaying -> "Entrando (fade)…"
                        st.isFading -> "Saindo (fade)…"
                        st.isPlaying -> "Tocando"
                        else -> "Pausado"
                    }
                    val time = if (st.current != null)
                        " · ${formatDuration(st.positionMs)} / ${formatDuration(st.durationMs)}" else ""
                    Text(
                        status + time,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (st.isFading) colors.primary else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                AssistChip(
                    onClick = onOpenSettings,
                    label = { Text("Fade ${fmtSec(st.fadeSeconds)}") },
                    colors = AssistChipDefaults.assistChipColors(labelColor = colors.primary),
                )
            }

            LinearProgressIndicator(
                progress = {
                    if (st.durationMs > 0) (st.positionMs.toFloat() / st.durationMs).coerceIn(0f, 1f) else 0f
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(3.dp),
                color = colors.primary,
                trackColor = colors.outline,
            )

            // Controles grandes
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StopButton()
                IconButton(onClick = { PadEngine.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipPrevious, "Anterior (com fade)", Modifier.size(34.dp))
                }
                FilledIconButton(
                    onClick = { PadEngine.togglePlayPause() },
                    modifier = Modifier.size(76.dp),
                ) {
                    Icon(
                        if (st.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (st.isPlaying) "Pausar com fade" else "Tocar com fade",
                        Modifier.size(44.dp),
                    )
                }
                IconButton(onClick = { PadEngine.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipNext, "Próximo (com fade)", Modifier.size(34.dp))
                }
                RepeatButton(st.repeatMode)
            }

            // Volume
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.AutoMirrored.Filled.VolumeUp, null,
                    tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Slider(
                    value = st.volume,
                    onValueChange = { PadEngine.setVolume(it) },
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
                onClick = { PadEngine.stopWithFade() },
                onLongClick = { PadEngine.stopNow() },
                onClickLabel = "Parar com fade",
                onLongClickLabel = "Parar imediatamente",
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Stop, "Parar", Modifier.size(28.dp))
    }
}

@Composable
private fun RepeatButton(mode: PadEngine.RepeatMode) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (mode == PadEngine.RepeatMode.OFF) colors.surfaceContainerHigh else colors.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(onClick = { PadEngine.cycleRepeatMode() }) {
            Icon(
                when (mode) {
                    PadEngine.RepeatMode.ONE -> Icons.Default.RepeatOne
                    PadEngine.RepeatMode.LIST -> Icons.Default.Repeat
                    PadEngine.RepeatMode.OFF -> Icons.AutoMirrored.Filled.ArrowForward
                },
                contentDescription = mode.label,
                tint = if (mode == PadEngine.RepeatMode.OFF) colors.onSurfaceVariant else colors.primary,
            )
        }
    }
}

fun fmtSec(v: Float): String =
    if (v % 1f == 0f) "${v.toInt()}s" else "%.1fs".format(v).replace('.', ',')

@Composable
fun SettingsDialog(onDismiss: () -> Unit) {
    val st by PadEngine.state.collectAsState()
    val keepOn by Settings.keepScreenOn.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configurações") },
        text = {
            Column {
                Text("Duração do fade: ${fmtSec(st.fadeSeconds)}", fontWeight = FontWeight.Medium)
                Text(
                    "Vale para pausar, voltar a tocar, trocar de pad e parar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = st.fadeSeconds,
                    onValueChange = { PadEngine.setFadeSeconds(Math.round(it * 2f) / 2f) },
                    valueRange = 0.5f..15f,
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(2f, 4f, 6f, 8f, 12f).forEach { v ->
                        AssistChip(onClick = { PadEngine.setFadeSeconds(v) }, label = { Text(fmtSec(v)) })
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp))

                Text("Ao terminar o pad", fontWeight = FontWeight.Medium)
                TextButton(onClick = { PadEngine.cycleRepeatMode() }) {
                    Text(
                        when (st.repeatMode) {
                            PadEngine.RepeatMode.ONE -> "Repetir o mesmo pad (loop)"
                            PadEngine.RepeatMode.LIST -> "Seguir para o próximo da lista (crossfade)"
                            PadEngine.RepeatMode.OFF -> "Tocar uma vez e parar"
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
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
