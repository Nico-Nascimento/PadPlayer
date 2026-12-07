package com.nico.padplayer.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nico.padplayer.data.Library
import com.nico.padplayer.data.Playlist
import com.nico.padplayer.data.PlaylistStore
import com.nico.padplayer.data.Track
import com.nico.padplayer.data.formatDuration
import com.nico.padplayer.player.PlayerEngine

private const val ALL_SONGS_ID = "__all__"

// =================================================================== Músicas

@Composable
fun SongsScreen() {
    val tracks by Library.tracks.collectAsState()
    val loading by Library.loading.collectAsState()
    val loaded by Library.loaded.collectAsState()
    val st by PlayerEngine.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var addTarget by remember { mutableStateOf<Track?>(null) }

    val filtered = remember(tracks, query) { filterTracks(tracks, query) }

    Column(Modifier.fillMaxSize()) {
        SearchField(query) { query = it }
        when {
            !loaded && loading -> CenterBox { CircularProgressIndicator() }
            tracks.isEmpty() -> EmptyMessage(
                "Nenhuma música encontrada no celular.\n\nCopie seus arquivos .mp3 e toque em ↻ no topo para procurar de novo, ou toque em ⬇ para baixar do YouTube."
            )
            filtered.isEmpty() -> EmptyMessage("Nada encontrado para \"$query\".")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Text(
                        "${filtered.size} música(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                itemsIndexed(filtered, key = { _, t -> t.id }) { i, t ->
                    TrackRow(
                        track = t,
                        playing = st.current?.id == t.id,
                        onClick = { PlayerEngine.playQueue(filtered, i, ALL_SONGS_ID, "Todas as músicas") },
                    ) {
                        IconButton(onClick = { addTarget = t }) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Adicionar à lista")
                        }
                    }
                }
            }
        }
    }

    addTarget?.let { t -> AddToPlaylistDialog(listOf(t)) { addTarget = null } }
}

private fun filterTracks(tracks: List<Track>, query: String): List<Track> =
    if (query.isBlank()) tracks
    else tracks.filter {
        it.name.contains(query.trim(), ignoreCase = true) ||
            it.folder.contains(query.trim(), ignoreCase = true)
    }

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        placeholder = { Text("Buscar por nome ou pasta") },
        singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) {
                Icon(Icons.Default.Close, "Limpar")
            }
        },
    )
}

@Composable
fun TrackRow(
    track: Track,
    playing: Boolean,
    missing: Boolean = false,
    onClick: () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (playing) colors.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (playing) Icons.Default.GraphicEq else Icons.Default.MusicNote,
            null,
            tint = if (playing) colors.primary else colors.onSurfaceVariant,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    missing -> colors.onSurfaceVariant.copy(alpha = 0.5f)
                    playing -> colors.onPrimaryContainer
                    else -> colors.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = if (missing) "Arquivo não encontrado no celular"
            else listOf(track.folder, formatDuration(track.durationMs)).filter { it.isNotBlank() }
                .joinToString(" · ")
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall,
                color = if (missing) colors.error else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

// =================================================================== Listas

@Composable
fun PlaylistsScreen() {
    val lists by PlaylistStore.playlists.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }

    val open = lists.firstOrNull { it.id == openId }
    if (open != null) {
        BackHandler { openId = null }
        PlaylistDetail(open, onBack = { openId = null })
        return
    }

    Column(Modifier.fillMaxSize()) {
        Button(
            onClick = { creating = true },
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
            Icon(Icons.Default.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("Nova lista")
        }
        if (lists.isEmpty()) {
            EmptyMessage("Nenhuma lista ainda.\n\nCrie uma lista para o culto (ex.: \"Domingo noite\") e adicione as músicas na ordem em que vão tocar.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(lists, key = { it.id }) { pl ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { openId = pl.id }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pl.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${pl.tracks.size} música(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = {
                            if (pl.tracks.isNotEmpty()) PlayerEngine.playQueue(pl.tracks, 0, pl.id, pl.name)
                        }) {
                            Icon(Icons.Default.PlayArrow, "Tocar lista")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                }
            }
        }
    }

    if (creating) {
        NameDialog(title = "Nova lista", initial = "", onDismiss = { creating = false }) { name ->
            openId = PlaylistStore.create(name)
            creating = false
        }
    }
}

@Composable
private fun PlaylistDetail(pl: Playlist, onBack: () -> Unit) {
    val st by PlayerEngine.state.collectAsState()
    val library by Library.tracks.collectAsState()
    val loaded by Library.loaded.collectAsState()
    val libraryIds = remember(library) { library.map { it.id }.toHashSet() }

    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text(
                pl.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { renaming = true }) { Icon(Icons.Default.Edit, "Renomear") }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Excluir lista") }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { PlayerEngine.playQueue(pl.tracks, 0, pl.id, pl.name) },
                enabled = pl.tracks.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text("Tocar lista")
            }
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(6.dp))
                Text("Adicionar")
            }
        }

        if (pl.tracks.isEmpty()) {
            EmptyMessage("Lista vazia.\n\nToque em \"Adicionar\" para escolher as músicas.")
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
                itemsIndexed(pl.tracks, key = { i, t -> "$i-${t.id}" }) { i, t ->
                    val isCurrent = st.queueId == pl.id && st.index == i
                    TrackRow(
                        track = t,
                        playing = isCurrent,
                        missing = loaded && library.isNotEmpty() && t.id !in libraryIds,
                        onClick = { PlayerEngine.playQueue(pl.tracks, i, pl.id, pl.name) },
                    ) {
                        Text(
                            "${i + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        IconButton(onClick = { PlaylistStore.move(pl.id, i, i - 1) }, enabled = i > 0) {
                            Icon(Icons.Default.KeyboardArrowUp, "Subir")
                        }
                        IconButton(
                            onClick = { PlaylistStore.move(pl.id, i, i + 1) },
                            enabled = i < pl.tracks.lastIndex,
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, "Descer")
                        }
                        IconButton(onClick = { PlaylistStore.removeAt(pl.id, i) }) {
                            Icon(Icons.Default.Close, "Remover da lista")
                        }
                    }
                }
            }
        }
    }

    if (renaming) {
        NameDialog("Renomear lista", pl.name, onDismiss = { renaming = false }) {
            PlaylistStore.rename(pl.id, it)
            renaming = false
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Excluir \"${pl.name}\"?") },
            text = { Text("Os arquivos continuam no celular; só a lista é apagada.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onBack()
                    PlaylistStore.delete(pl.id)
                }) { Text("Excluir", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
    if (picking) {
        PickTracksDialog(
            onDismiss = { picking = false },
            onConfirm = { chosen ->
                PlaylistStore.addTracks(pl.id, chosen)
                picking = false
            },
        )
    }
}

// =================================================================== Diálogos

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nome") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun AddToPlaylistDialog(tracks: List<Track>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lists by PlaylistStore.playlists.collectAsState()
    var creating by remember { mutableStateOf(lists.isEmpty()) }
    var name by remember { mutableStateOf("") }

    fun done(listName: String) {
        Toast.makeText(context, "Adicionado em \"$listName\"", Toast.LENGTH_SHORT).show()
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adicionar à lista") },
        text = {
            Column {
                if (creating) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nome da nova lista") },
                        singleLine = true,
                    )
                } else {
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        lists.forEach { pl ->
                            Text(
                                pl.name,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        PlaylistStore.addTracks(pl.id, tracks)
                                        done(pl.name)
                                    }
                                    .padding(vertical = 12.dp),
                            )
                        }
                    }
                    TextButton(onClick = { creating = true }) { Text("+ Nova lista") }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val id = PlaylistStore.create(name.trim())
                        PlaylistStore.addTracks(id, tracks)
                        done(name.trim())
                    },
                ) { Text("Criar e adicionar") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun PickTracksDialog(onDismiss: () -> Unit, onConfirm: (List<Track>) -> Unit) {
    val library by Library.tracks.collectAsState()
    var query by remember { mutableStateOf("") }
    // Mantém a ordem em que o usuário foi marcando
    val chosen = remember { mutableStateListOf<Track>() }
    val filtered = remember(library, query) { filterTracks(library, query) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Escolher músicas") },
        text = {
            Column {
                SearchField(query) { query = it }
                if (library.isEmpty()) {
                    Text("Nenhuma música encontrada no celular.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    filtered.forEach { t ->
                        val checked = chosen.any { it.id == t.id }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) chosen.removeAll { it.id == t.id } else chosen.add(t)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (t.folder.isNotBlank()) Text(
                                    t.folder,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(chosen.toList()) }, enabled = chosen.isNotEmpty()) {
                Text("Adicionar (${chosen.size})")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// =================================================================== Auxiliares

@Composable
private fun EmptyMessage(text: String) {
    CenterBox {
        Text(
            text,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(32.dp),
        )
    }
}

@Composable
private fun CenterBox(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}
