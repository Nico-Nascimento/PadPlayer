package com.nico.padplayer.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nico.padplayer.download.Downloader
import com.nico.padplayer.download.YoutubeLink
import com.nico.padplayer.download.YtDlp

/** Pede o link. [initial] vem preenchido quando o usuário usou "Compartilhar" no YouTube. */
@Composable
fun DownloadDialog(initial: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val supported = remember { YtDlp.isSupported(context) }
    var waiting by remember { mutableStateOf<Downloader.Request?>(null) }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val request = waiting
        waiting = null
        if (!granted) {
            Toast.makeText(context, "Sem permissão para salvar no celular", Toast.LENGTH_LONG).show()
        } else if (request != null) {
            Downloader.start(context, request)
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Baixar do YouTube") },
        text = {
            if (supported) {
                LinkForm(initial) { request ->
                    if (canWriteMusic(context)) {
                        Downloader.start(context, request)
                        onDismiss()
                    } else {
                        waiting = request
                        permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                }
            } else {
                Text("O download não funciona neste celular: ele precisa ser de 64 bits.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

@Composable
private fun LinkForm(initial: String, onDownload: (Downloader.Request) -> Unit) {
    val clipboard = LocalClipboardManager.current
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    val link = remember(text) { YoutubeLink.parse(text) }
    val invalid = text.isNotBlank() && link == null

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Link do vídeo ou da playlist") },
            singleLine = true,
            isError = invalid,
            supportingText = if (invalid) {
                { Text("Não é um link de vídeo ou playlist do YouTube que dê para baixar") }
            } else null,
            trailingIcon = {
                IconButton(onClick = { clipboard.getText()?.let { text = it.text } }) {
                    Icon(Icons.Default.ContentPaste, "Colar")
                }
            },
        )
        link?.videoId?.let { id ->
            Button(
                onClick = { onDownload(Downloader.Request.Video(id)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (link.playlistId != null) "Baixar só este vídeo" else "Baixar áudio") }
        }
        link?.playlistId?.let { id ->
            Button(
                onClick = { onDownload(Downloader.Request.Playlist(id)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Baixar a playlist inteira") }
        }
        Text(
            "Use só com conteúdo próprio, livre ou autorizado. Os áudios ficam na pasta Music/PlayerAll.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Faixa com o progresso e, no fim, o resumo. Não ocupa espaço sem downloads. */
@Composable
fun DownloadBar() {
    val s by Downloader.state.collectAsState()
    var showFailures by remember { mutableStateOf(false) }
    if (!s.running && !s.finished) return

    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh)) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    when {
                        !s.running -> if (s.failures.isEmpty()) "Download concluído" else "Download incompleto"
                        s.total > 0 -> "Baixando ${s.position} de ${s.total}"
                        else -> "Baixando do YouTube"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    if (s.running) s.title else s.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!s.running && s.failures.isNotEmpty()) colors.error else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (s.failures.isNotEmpty()) {
                TextButton(onClick = { showFailures = true }) { Text("Ver falhas") }
            }
            if (s.running) {
                TextButton(onClick = { Downloader.cancel() }) { Text("Cancelar") }
            } else {
                IconButton(onClick = { Downloader.dismiss() }) { Icon(Icons.Default.Close, "Fechar aviso") }
            }
        }
        if (s.running) {
            val percent = s.percent
            if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
    }

    if (showFailures) FailuresDialog(s) { showFailures = false }
}

@Composable
private fun FailuresDialog(s: Downloader.State, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Não foram baixadas") },
        text = {
            LazyColumn(
                Modifier.heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(s.failures) { f ->
                    Column {
                        Text(f.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            f.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !s.running,
                onClick = {
                    onDismiss()
                    Downloader.retry(context)
                },
            ) { Text("Tentar de novo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}

/** Só o Android 8 e o 9 precisam de permissão para gravar em Music. */
internal fun canWriteMusic(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 29 || ContextCompat.checkSelfPermission(
        context, Manifest.permission.WRITE_EXTERNAL_STORAGE
    ) == PackageManager.PERMISSION_GRANTED
