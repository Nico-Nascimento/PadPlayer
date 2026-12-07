package com.nico.padplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nico.padplayer.download.Downloader
import com.nico.padplayer.player.PlayerEngine
import com.nico.padplayer.update.Updater

/** Aviso de versão nova. Some com música tocando ou download em andamento: instalar fecha o app. */
@Composable
fun UpdateBar() {
    val s by Updater.state.collectAsState()
    val player by PlayerEngine.state.collectAsState()
    val download by Downloader.state.collectAsState()
    val context = LocalContext.current
    val release = s.available ?: return
    val busy = player.isPlaying || player.isFading || download.running
    if (!s.working && (s.dismissed || busy)) return

    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh)) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text("Nova versão ${release.number} disponível", style = MaterialTheme.typography.labelLarge)
                Text(
                    when {
                        !s.working -> s.message ?: "O app fecha para instalar; depois é só abrir de novo"
                        s.percent < 100 -> "Baixando… ${s.percent}%"
                        else -> "Instalando… o app vai fechar"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            if (!s.working) {
                TextButton(onClick = { Updater.install(context) }) { Text("Atualizar") }
                IconButton(onClick = { Updater.dismiss() }) { Icon(Icons.Default.Close, "Agora não") }
            }
        }
        if (s.working) {
            LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Versão instalada e busca manual, nas configurações. */
@Composable
fun VersionRow() {
    val s by Updater.state.collectAsState()
    val context = LocalContext.current
    val version = remember { Updater.installedVersion(context) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Versão $version", fontWeight = FontWeight.Medium)
            val status = when {
                s.checking -> "Procurando…"
                s.available != null -> "Versão ${s.available?.number} disponível: pare a música e veja o aviso no topo"
                else -> s.message
            }
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(
            onClick = { Updater.check(context, manual = true) },
            enabled = !s.checking && !s.working,
        ) { Text("Verificar") }
    }
}
