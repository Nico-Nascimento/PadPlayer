package com.nico.padplayer.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nico.padplayer.data.Library
import com.nico.padplayer.data.Settings
import com.nico.padplayer.player.PlayerEngine
import com.nico.padplayer.update.Updater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Link a baixar; null com o diálogo fechado. Vem preenchido pelo "Compartilhar" do YouTube. */
    private var downloadLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PlayerEngine.init(this)

        // "Manter tela ligada" (opcional, nas configurações)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Settings.keepScreenOn.collect { on ->
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        // Ao girar a tela ou reabrir pelos recentes, o Android repete o mesmo intent
        val repeated = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState != null) downloadLink = savedInstanceState.getString("download_link")
        else if (!repeated) receiveShared(intent)

        setContent {
            AppTheme { PlayerApp(downloadLink, onDownloadLinkChange = { downloadLink = it }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveShared(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("download_link", downloadLink)
    }

    private fun receiveShared(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { downloadLink = it.trim() }
    }

    override fun onResume() {
        super.onResume()
        // Ao voltar pro app, procura de novo (pode ter baixado músicas novas)
        if (hasAudioPermission(this)) Library.refresh(this)
        Updater.check(this)
    }
}

fun hasAudioPermission(context: Context): Boolean {
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
}

private fun requiredPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerApp(downloadLink: String?, onDownloadLinkChange: (String?) -> Unit) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(hasAudioPermission(context)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var trimming by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermission = hasAudioPermission(context)
        if (hasPermission) Library.refresh(context)
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(requiredPermissions())
    }

    if (trimming) {
        BackHandler { trimming = false }
        TrimScreen(onClose = { trimming = false }, onOpenSettings = { showSettings = true })
    } else Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PlayerAll", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = { onDownloadLinkChange("") }) {
                        Icon(Icons.Default.Download, contentDescription = "Baixar do YouTube")
                    }
                    IconButton(onClick = { trimming = true }) {
                        Icon(Icons.Default.ContentCut, contentDescription = "Cortar música")
                    }
                    IconButton(onClick = { if (hasPermission) Library.refresh(context) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Procurar músicas de novo")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Configurações")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = { PlayerPanel(onOpenSettings = { showSettings = true }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(
                selectedTabIndex = tab,
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                // O Tab padrão deixa pouco espaço para o texto: "Equalizador" quebraria em 360 dp
                listOf("Músicas", "Listas", "Avançado", "Equalizador").forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, modifier = Modifier.height(48.dp)) {
                        Text(
                            title,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
            UpdateBar()
            DownloadBar()
            TrimBar()
            if (!hasPermission) {
                PermissionMessage { launcher.launch(requiredPermissions()) }
            } else {
                when (tab) {
                    0 -> SongsScreen()
                    1 -> PlaylistsScreen()
                    2 -> AdvancedScreen()
                    else -> EqualizerScreen()
                }
            }
        }
    }

    if (downloadLink != null) {
        DownloadDialog(initial = downloadLink, onDismiss = { onDownloadLinkChange(null) })
    }
    if (showSettings) SettingsDialog(onDismiss = { showSettings = false })
}

@Composable
private fun PermissionMessage(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Para encontrar as músicas (MP3) do seu celular, o app precisa da permissão de acesso a músicas e áudio.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRequest) { Text("Permitir acesso") }
    }
}
