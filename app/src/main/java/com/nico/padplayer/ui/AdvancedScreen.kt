package com.nico.padplayer.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nico.padplayer.analysis.Analyzer
import com.nico.padplayer.analysis.BpmDetector
import com.nico.padplayer.analysis.SongAnalysis
import com.nico.padplayer.data.Marker
import com.nico.padplayer.data.Section
import com.nico.padplayer.data.Sections
import com.nico.padplayer.data.SongSettings
import com.nico.padplayer.data.Track
import com.nico.padplayer.player.Click
import com.nico.padplayer.player.ClickProcessor
import com.nico.padplayer.player.CountIn
import com.nico.padplayer.player.Equalizer
import com.nico.padplayer.player.Metronome
import com.nico.padplayer.player.PlayerEngine
import com.nico.padplayer.player.Tempo
import com.nico.padplayer.player.Transpose
import com.nico.padplayer.trim.SongEffects
import com.nico.padplayer.trim.Trimmer
import com.nico.padplayer.trim.exportChanges
import com.nico.padplayer.trim.exportName
import com.nico.padplayer.trim.formatCutTime
import kotlin.math.abs
import kotlin.math.roundToInt

/** Aba "Avançado": ajustes da música atual. */
@Composable
fun AdvancedScreen() {
    val st by PlayerEngine.state.collectAsState()
    val pitches by SongSettings.pitches.collectAsState()
    val allMarkers by SongSettings.markers.collectAsState()
    val speeds by SongSettings.speeds.collectAsState()
    val analyses by SongSettings.analyses.collectAsState()
    val current = st.current

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (current == null) {
            Text(
                "Toque em uma música para marcar as seções, ajustar o tom e a velocidade, detectar o BPM e o tom e usar o click aqui.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
            )
            return@Column
        }

        Column {
            Text(
                "Música atual",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                current.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Antes de a música carregar, a duração vem do MediaStore
        val durationMs = st.durationMs.takeIf { it > 0 } ?: current.durationMs
        SectionsCard(current.uri, allMarkers[current.uri] ?: emptyList(), durationMs, st)
        PitchCard(pitches[current.uri] ?: 0)
        SpeedCard(speeds[current.uri] ?: Tempo.NORMAL)
        AnalysisCard(
            uri = current.uri,
            analysis = analyses[current.uri],
            semitones = pitches[current.uri] ?: 0,
            speed = speeds[current.uri] ?: Tempo.NORMAL,
        )
        ClickCard(current.uri, analyses[current.uri])
        ExportCard(
            track = current,
            semitones = pitches[current.uri] ?: 0,
            speed = speeds[current.uri] ?: Tempo.NORMAL,
            analysis = analyses[current.uri],
        )
    }
}

// ------------------------------------------------------------------ exportar

@Composable
private fun ExportCard(track: Track, semitones: Int, speed: Int, analysis: SongAnalysis?) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val trim by Trimmer.state.collectAsState()
    val working = trim as? Trimmer.State.Working
    val gain by Click.gain.collectAsState()
    val output by Click.output.collectAsState()
    // Começa desligado em cada música: um click gravado sem querer sairia na mesa de som
    var withClick by remember(track.uri) { mutableStateOf(false) }
    // O equalizador também começa desmarcado em cada música
    var withEq by remember(track.uri) { mutableStateOf(false) }
    var naming by remember(track.uri) { mutableStateOf(false) }
    val eqState by Equalizer.state.collectAsState()

    val bpm = analysis?.bpm
    val beatMs = analysis?.beatMs
    val click = if (withClick && bpm != null && beatMs != null) {
        SongEffects.Click(ClickProcessor.Grid(bpm, beatMs), ClickProcessor.Mix(gain, output))
    } else null
    // Desligado ou plano depois de marcar: conta como desmarcado
    val eq = withEq && eqState.audible
    val changes = exportChanges(semitones, speed, click != null, eq)

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) naming = true
        else Toast.makeText(context, "Sem permissão para salvar no celular", Toast.LENGTH_LONG).show()
    }

    Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Exportar faixa", fontWeight = FontWeight.Medium)
            Text(
                "Salva a música inteira, com o tom e a velocidade escolhidos acima, como uma música nova (M4A) " +
                    "em Music/PlayerAll. O arquivo original não muda.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            if (analysis?.hasBeat == true) {
                SwitchRow(
                    "Incluir o click",
                    withClick,
                    "Com o volume e a saída escolhidos em “Click e contagem”.",
                ) { withClick = it }
            }
            if (eqState.audible) {
                SwitchRow(
                    "Incluir o equalizador",
                    withEq,
                    "Com o ajuste da aba Equalizador no momento de exportar.",
                ) { withEq = it }
            }
            Text(
                if (changes.isEmpty() && eqState.audible) "Mude o tom ou a velocidade, ou inclua o equalizador, para exportar."
                else if (changes.isEmpty()) "Mude o tom ou a velocidade para exportar."
                else "Vai sair com: ${changes.joinToString(" · ")}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (changes.isEmpty()) colors.onSurfaceVariant else colors.primary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            FilledTonalButton(
                onClick = {
                    if (canWriteMusic(context)) naming = true
                    else permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                },
                enabled = changes.isNotEmpty() && working == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Exportar faixa alterada") }
            working?.let { NoteText("${it.kind.working} ${(it.progress * 100).roundToInt()}%") }
        }
    }

    if (naming) {
        var name by remember { mutableStateOf(exportName(track.name, semitones, speed, click != null, eq)) }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Exportar faixa") },
            text = {
                Column {
                    Text("Vai sair com: ${changes.joinToString(" · ")}")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nome da música nova") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        naming = false
                        // A curva deste momento, não a de quando o diálogo abriu
                        val eqNow = Equalizer.state.value
                        val eqGains = eqNow.takeIf { withEq && it.audible }?.gains
                        Trimmer.export(
                            context,
                            track,
                            SongEffects(semitones, speed, click, eqGains, eqNow.protect),
                            name.trim(),
                        )
                    },
                    enabled = name.isNotBlank() && working == null,
                ) { Text("Exportar") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancelar") } },
        )
    }
}

// ------------------------------------------------------------------ click e contagem

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClickCard(uri: String, analysis: SongAnalysis?) {
    val colors = MaterialTheme.colorScheme
    val enabled by Click.enabled.collectAsState()
    val countIn by Click.countIn.collectAsState()
    val beats by Click.countInBeats.collectAsState()
    val gain by Click.gain.collectAsState()
    val output by Click.output.collectAsState()
    val countBeat by CountIn.beat.collectAsState()

    Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Click e contagem", fontWeight = FontWeight.Medium)
            Text(
                "O click toca nas batidas detectadas de cada música (use “Detectar BPM e tom” acima). " +
                    "Valem para todas as músicas e começam desligados sempre que o app abre.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            SwitchRow("Click durante a música", enabled) { Click.setEnabled(it) }
            SwitchRow(
                "Contagem antes de começar",
                countIn,
                "Ao tocar uma música do início, com nada tocando: a música entra na batida depois da contagem.",
            ) { Click.setCountIn(it) }
            if (countIn) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Metronome.COUNT_IN_CHOICES.forEach { n ->
                        AssistChip(
                            onClick = { Click.setCountInBeats(n) },
                            label = {
                                Text("$n batidas", color = if (n == beats) colors.primary else colors.onSurface)
                            },
                        )
                    }
                }
            }
            countBeat?.let {
                Text(
                    "Contagem: $it",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }

            Spacer(Modifier.height(8.dp))
            Text("Volume do click", style = MaterialTheme.typography.bodyMedium)
            Slider(value = gain, onValueChange = { Click.setGain(it) }, valueRange = 0.05f..1f)

            Text("Saída", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Metronome.Output.entries.forEach { o ->
                    AssistChip(
                        onClick = { Click.setOutput(o) },
                        label = { Text(o.label, color = if (o == output) colors.primary else colors.onSurface) },
                    )
                }
            }
            if (output != Metronome.Output.BOTH) {
                Text(
                    "Com o click ligado, ele sai só de um lado e a música, em mono, só do outro: com um cabo " +
                        "P2 estéreo para dois P10, um lado vai para o fone do baterista e o outro para a mesa. " +
                        "Num fone comum, a música fica só de um lado.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))
            Text("Nesta música", fontWeight = FontWeight.Medium)
            when {
                analysis == null -> NoteText("Ainda sem BPM: sem click e sem contagem nesta música.")
                analysis.bpm == null -> NoteText("Sem pulso claro: sem click e sem contagem nesta música.")
                analysis.beatMs == null -> NoteText(
                    "Analisada antes do click: use “Detectar de novo” acima para o click acompanhar as batidas."
                )
                else -> {
                    NoteText(
                        "Se o click soar adiantado ou atrasado, ajuste aqui. Se cair entre as batidas, use " +
                            "“Meia batida”."
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(-20.0 to "−20 ms", -5.0 to "−5 ms", 5.0 to "+5 ms", 20.0 to "+20 ms").forEach { (d, label) ->
                            OutlinedButton(
                                onClick = { SongSettings.setAnalysis(uri, analysis.shiftBeat(d)) },
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) { Text(label) }
                        }
                        OutlinedButton(
                            onClick = {
                                SongSettings.setAnalysis(uri, analysis.shiftBeat(Metronome.periodMs(analysis.bpm) / 2))
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) { Text("Meia batida") }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ------------------------------------------------------------------ BPM e tom

@Composable
private fun AnalysisCard(uri: String, analysis: SongAnalysis?, semitones: Int, speed: Int) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val state by Analyzer.state.collectAsState()
    val working = state as? Analyzer.State.Working

    Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("BPM e tom", fontWeight = FontWeight.Medium)
            Text(
                "Calculados no celular, a partir do arquivo. O BPM costuma acertar (às vezes vem o dobro ou a " +
                    "metade: corrija com ÷2 e ×2, ou use “Editar BPM”); o tom pode errar em músicas que mudam de tom.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            if (working != null && working.uri == uri) {
                LinearProgressIndicator(progress = { working.progress }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Analisando… ${(working.progress * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { Analyzer.cancel() }) { Text("Cancelar") }
                }
                return@Column
            }

            if (analysis != null) {
                Row(Modifier.fillMaxWidth()) {
                    BpmHalf(uri, analysis, speed, Modifier.weight(1f))
                    KeyHalf(uri, analysis, semitones, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
            }

            (state as? Analyzer.State.Failed)?.takeIf { it.uri == uri }?.let {
                Text(
                    it.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            if (working != null) {
                Text(
                    "Analisando outra música…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            val start = { Analyzer.start(context, uri) }
            if (analysis == null) {
                FilledTonalButton(onClick = start, enabled = working == null, modifier = Modifier.fillMaxWidth()) {
                    Text("Detectar BPM e tom")
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = start, enabled = working == null) { Text("Detectar de novo") }
                }
            }
        }
    }
}

@Composable
private fun BpmHalf(uri: String, analysis: SongAnalysis, speed: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val bpm = analysis.bpm
    var editing by remember(uri) { mutableStateOf(false) }
    if (editing) {
        BpmDialog(
            bpm = bpm,
            onDismiss = { editing = false },
            onSave = {
                SongSettings.setAnalysis(uri, analysis.withBpm(it))
                editing = false
            },
        )
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("BPM", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Text(
            bpm?.let { SongAnalysis.formatBpm(it) } ?: "—",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (bpm == null) {
            Text(
                "Sem pulso claro",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { editing = true }) { Text("Digitar BPM") }
            return@Column
        }
        if (speed != Tempo.NORMAL) {
            Text(
                "A $speed%: ${analysis.bpmAt(speed)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary,
                textAlign = TextAlign.Center,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val small = PaddingValues(horizontal = 12.dp)
            OutlinedButton(
                onClick = { SongSettings.setAnalysis(uri, analysis.copy(bpm = BpmDetector.times(bpm, 0.5))) },
                enabled = bpm / 2 >= BpmDetector.MIN_ALLOWED,
                contentPadding = small,
            ) { Text("÷2") }
            OutlinedButton(
                onClick = { SongSettings.setAnalysis(uri, analysis.copy(bpm = BpmDetector.times(bpm, 2.0))) },
                enabled = bpm * 2 <= BpmDetector.MAX_ALLOWED,
                contentPadding = small,
            ) { Text("×2") }
        }
        TextButton(onClick = { editing = true }) { Text("Editar BPM") }
    }
}

/** BPM digitado pelo usuário, na velocidade original da música. */
@Composable
private fun BpmDialog(bpm: Double?, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val initial = remember { bpm?.let { SongAnalysis.formatBpm(it) } ?: "" }
    var text by remember { mutableStateOf(initial) }
    val value = SongAnalysis.parseBpm(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("BPM da música") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(7) },
                    label = { Text("BPM") },
                    singleLine = true,
                    isError = text.isNotBlank() && value == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    supportingText = {
                        Text(
                            "De ${BpmDetector.MIN_ALLOWED.roundToInt()} a ${BpmDetector.MAX_ALLOWED.roundToInt()}, " +
                                "na velocidade normal (100%). Aceita decimais: 72,5."
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                NoteText("O click e a contagem seguem este BPM. “Detectar de novo” volta ao automático.")
            }
        },
        confirmButton = {
            TextButton(
                // Sem mudança, mantém o detectado: ele tem mais casas do que as mostradas
                onClick = { if (text == initial) onDismiss() else value?.let(onSave) },
                enabled = value != null,
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun KeyHalf(uri: String, analysis: SongAnalysis, semitones: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val key = analysis.key
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Tom", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Text(
            key?.chord ?: "—",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            key?.longName ?: "Não detectado",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (key != null && semitones != 0) {
            Text(
                "Tocando ${"%+d".format(semitones)}: ${key.transpose(semitones).chord}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary,
                textAlign = TextAlign.Center,
            )
        }
        analysis.altKey?.let { alt ->
            AssistChip(
                onClick = { SongSettings.setAnalysis(uri, analysis.swapKey()) },
                label = { Text("Ou ${alt.chord}? Usar") },
            )
        }
    }
}

// ------------------------------------------------------------------ velocidade

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedCard(percent: Int) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Velocidade", fontWeight = FontWeight.Medium)
            Text(
                "Muda o andamento sem mudar o tom; útil para ensaiar. Fica salva para esta música, em todas as listas.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = { PlayerEngine.setSpeed(percent - Tempo.STEP) },
                    enabled = percent > Tempo.MIN,
                    modifier = Modifier.size(56.dp),
                ) { Icon(Icons.Default.Remove, "Mais lenta", Modifier.size(28.dp)) }
                Text(
                    "$percent%",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (percent == Tempo.NORMAL) colors.onSurface else colors.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(128.dp),
                )
                FilledTonalIconButton(
                    onClick = { PlayerEngine.setSpeed(percent + Tempo.STEP) },
                    enabled = percent < Tempo.MAX,
                    modifier = Modifier.size(56.dp),
                ) { Icon(Icons.Default.Add, "Mais rápida", Modifier.size(28.dp)) }
            }
            Text(
                Tempo.label(percent),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            if (Tempo.isArtificial(percent)) {
                Text(
                    "Abaixo de ${Tempo.GOOD_RANGE.first}% ou acima de ${Tempo.GOOD_RANGE.last}% " +
                        "o som pode ficar artificial.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                Tempo.PRESETS.forEach { p ->
                    AssistChip(
                        onClick = { PlayerEngine.setSpeed(p) },
                        label = {
                            Text(
                                if (p == Tempo.NORMAL) "Normal" else "$p%",
                                color = if (p == percent) colors.primary else colors.onSurface,
                            )
                        },
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ seções

@Composable
private fun SectionsCard(uri: String, markers: List<Marker>, durationMs: Long, st: PlayerEngine.State) {
    val colors = MaterialTheme.colorScheme
    val sections = Sections.sections(markers, durationMs)
    val playingSection = Sections.at(sections, st.positionMs)
    val loopSection = st.loop?.let { l -> sections.firstOrNull { it.startMs == l.startMs && it.endMs == l.endMs } }

    /** Posição guardada no toque de "Marcar", para o nome não atrasar o ponto. */
    var newAt by remember { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Marker?>(null) }

    // Mudar as seções muda os trechos: a repetição em andamento poderia ficar no lugar errado
    fun edit(change: (List<Marker>) -> List<Marker>) {
        if (st.loop != null) PlayerEngine.releaseLoop()
        SongSettings.editMarkers(uri, change)
    }

    Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Seções", fontWeight = FontWeight.Medium)
            Text(
                "Toque em uma seção para ir até ela. 🔁 repete o trecho até você soltar. " +
                    "Ficam salvas para esta música.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )

            st.loop?.let { loop ->
                Spacer(Modifier.height(12.dp))
                Surface(color = colors.primaryContainer, shape = MaterialTheme.shapes.medium) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Repetindo: ${loopSection?.name ?: "trecho"}",
                                color = colors.onPrimaryContainer,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "${formatCutTime(loop.startMs)} – ${formatCutTime(loop.endMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onPrimaryContainer,
                            )
                        }
                        Button(onClick = { PlayerEngine.releaseLoop() }) { Text("Soltar") }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            if (sections.isEmpty()) {
                Text(
                    "Nenhuma seção marcada. Toque a música e use “Marcar seção aqui” no começo de cada parte.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            sections.forEach { section ->
                SectionRow(
                    section = section,
                    playing = section == playingSection,
                    looping = section == loopSection,
                    onJump = { PlayerEngine.seekTo(section.startMs) },
                    onLoop = {
                        if (section == loopSection) PlayerEngine.releaseLoop()
                        else PlayerEngine.repeatSection(section.startMs, section.endMs)
                    },
                    onEdit = { editing = markers.firstOrNull { it.ms == section.startMs } },
                )
            }

            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { newAt = PlayerEngine.currentPositionMs() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Marcar seção aqui (${formatCutTime(st.positionMs)})")
            }
        }
    }

    newAt?.let { at ->
        NewSectionDialog(
            atMs = at,
            onDismiss = { newAt = null },
            onConfirm = { name ->
                edit { Sections.add(it, name, at) }
                newAt = null
            },
        )
    }
    editing?.let { marker ->
        EditSectionDialog(
            marker = marker,
            others = markers.filter { it != marker },
            durationMs = durationMs,
            onDismiss = { editing = null },
            onSave = { updated ->
                edit { Sections.replace(it, marker, updated) }
                editing = null
            },
            onDelete = {
                edit { Sections.remove(it, marker) }
                editing = null
            },
        )
    }
}

@Composable
private fun SectionRow(
    section: Section,
    playing: Boolean,
    looping: Boolean,
    onJump: () -> Unit,
    onLoop: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (playing) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .clickable(onClickLabel = "Ir para ${section.name}", onClick = onJump)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    section.name,
                    fontWeight = FontWeight.SemiBold,
                    color = if (playing) colors.primary else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formatCutTime(section.startMs)} – ${formatCutTime(section.endMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = onLoop, enabled = looping || Sections.canLoop(section)) {
                Icon(
                    if (looping) Icons.Default.RepeatOn else Icons.Default.Repeat,
                    if (looping) "Soltar a repetição de ${section.name}" else "Repetir ${section.name}",
                    tint = if (looping) colors.primary else colors.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, "Editar ${section.name}", tint = colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameChoices(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Sections.PRESETS.forEach { name ->
            AssistChip(
                onClick = { onSelect(name) },
                label = {
                    Text(
                        name,
                        color = if (name == selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                },
            )
        }
    }
}

/** Escolher o nome: tocar num nome pronto já salva; um nome próprio vai pelo campo. */
@Composable
private fun NewSectionDialog(atMs: Long, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var custom by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova seção em ${formatCutTime(atMs)}") },
        text = {
            Column {
                NameChoices(selected = "", onSelect = onConfirm)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it.take(Sections.MAX_NAME) },
                    label = { Text("Outro nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(custom) }, enabled = custom.isNotBlank()) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSectionDialog(
    marker: Marker,
    others: List<Marker>,
    durationMs: Long,
    onDismiss: () -> Unit,
    onSave: (Marker) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(marker.name) }
    var ms by remember { mutableLongStateOf(marker.ms) }
    val maxMs = if (durationMs > 0) durationMs - 1 else Long.MAX_VALUE
    val tooClose = others.any { abs(it.ms - ms) < Sections.MIN_GAP_MS }
    var confirmDelete by remember { mutableStateOf(false) }

    fun nudge(delta: Long) {
        ms = (ms + delta).coerceIn(0, maxMs)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar seção") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(Sections.MAX_NAME) },
                    label = { Text("Nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                NameChoices(selected = name, onSelect = { name = it })

                Spacer(Modifier.height(12.dp))
                Text("Começa em ${formatCutTime(ms)}", fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-1000L to "−1 s", -100L to "−0,1 s", 100L to "+0,1 s", 1000L to "+1 s").forEach { (d, label) ->
                        OutlinedButton(onClick = { nudge(d) }) { Text(label) }
                    }
                }
                TextButton(onClick = { ms = PlayerEngine.currentPositionMs().coerceIn(0, maxMs) }) {
                    Text("Usar a posição atual da música")
                }
                if (tooClose) {
                    Text(
                        "Muito perto de outra seção.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(Modifier.height(8.dp))
                if (confirmDelete) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Excluir esta seção?", Modifier.weight(1f))
                        TextButton(onClick = { confirmDelete = false }) { Text("Não") }
                        TextButton(onClick = onDelete) {
                            Text("Excluir", color = MaterialTheme.colorScheme.error)
                        }
                    }
                } else {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Excluir seção", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(Marker(name, ms)) },
                enabled = !tooClose && name.isNotBlank(),
            ) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

// ------------------------------------------------------------------ tom

@Composable
private fun PitchCard(semitones: Int) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Tom", fontWeight = FontWeight.Medium)
            Text(
                "Muda o tom sem mudar a velocidade. Fica salvo para esta música, em todas as listas.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = { PlayerEngine.setPitch(semitones - 1) },
                    enabled = semitones > Transpose.MIN,
                    modifier = Modifier.size(56.dp),
                ) { Icon(Icons.Default.Remove, "Abaixar meio tom", Modifier.size(28.dp)) }
                Text(
                    if (semitones == 0) "0" else "%+d".format(semitones),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (semitones == 0) colors.onSurface else colors.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(96.dp),
                )
                FilledTonalIconButton(
                    onClick = { PlayerEngine.setPitch(semitones + 1) },
                    enabled = semitones < Transpose.MAX,
                    modifier = Modifier.size(56.dp),
                ) { Icon(Icons.Default.Add, "Subir meio tom", Modifier.size(28.dp)) }
            }
            Text(
                Transpose.label(semitones),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            if (Transpose.isArtificial(semitones)) {
                Text(
                    "Acima de ${Transpose.GOOD_LIMIT} semitons o som pode ficar artificial.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { PlayerEngine.setPitch(0) }, enabled = semitones != 0) {
                    Text("Voltar ao tom original")
                }
            }
        }
    }
}
