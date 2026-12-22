package com.nico.padplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nico.padplayer.player.EqRules
import com.nico.padplayer.player.EqRules.NameCheck
import com.nico.padplayer.player.EqState
import com.nico.padplayer.player.Equalizer
import kotlin.math.roundToInt

/** Altura mínima da área dos sliders: abaixo disso a aba rola. */
private val MIN_SLIDERS_HEIGHT = 160.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen() {
    val s by Equalizer.state.collectAsState()
    // Faixa escolhida para − e +: começa em 1 kHz
    var band by rememberSaveable { mutableIntStateOf(EqRules.DEFAULT_BAND) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Altura do que fica acima e abaixo dos sliders, para eles ocuparem o resto da tela
    var topPx by remember { mutableIntStateOf(0) }
    var bottomPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val outer = 16.dp
        val free = with(density) { maxHeight - (topPx + bottomPx).toDp() } - outer * 2
        val slidersHeight = maxOf(MIN_SLIDERS_HEIGHT, free)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(outer),
        ) {
            Column(Modifier.onSizeChanged { topPx = it.height }) {
                SwitchRow(
                    "Equalizador",
                    s.enabled,
                    if (s.enabled) "Vale para todas as músicas e para os dois players."
                    else "Desligado: o som só muda ao ligar.",
                ) { Equalizer.setEnabled(it) }
                Spacer(Modifier.height(8.dp))
                PresetChips(s) { Equalizer.select(it) }
                Spacer(Modifier.height(8.dp))
                NameRow(
                    s,
                    onRename = { naming = Naming.Rename(s.presetId, s.preset?.name ?: "") },
                    onDelete = { confirmDelete = true },
                )
                Spacer(Modifier.height(8.dp))
            }

            BandSliders(
                gains = s.gains,
                selected = band,
                on = s.enabled,
                onSelect = { band = it },
                modifier = Modifier.fillMaxWidth().height(slidersHeight),
            )

            Column(Modifier.onSizeChanged { bottomPx = it.height }) {
                Spacer(Modifier.height(8.dp))
                BandStepper(band, s.gains[band])
                Spacer(Modifier.height(8.dp))
                Box(Modifier.alpha(if (s.enabled) 1f else DIM)) {
                    SwitchRow(
                        "Evitar distorção",
                        s.protect,
                        when {
                            !s.protect -> "Desligado: o volume não muda; reforços fortes podem distorcer."
                            s.reductionDb != 0.0 ->
                                "Volume geral: ${EqRules.reductionLabel(s.reductionDb)} para não distorcer."
                            else -> "O volume geral desce quando uma faixa é reforçada."
                        },
                    ) { Equalizer.setProtect(it) }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (s.canUndo) {
                        TextButton(onClick = { Equalizer.undo() }) { Text("Desfazer") }
                    }
                    if (s.isCustom && s.modified) {
                        FilledTonalButton(onClick = { Equalizer.update() }) { Text("Atualizar") }
                    }
                    OutlinedButton(onClick = { naming = Naming.SaveAs }) { Text("Salvar como") }
                }
            }
        }
    }

    naming?.let { n -> NameDialog(n, s, onDone = { naming = null }) }

    if (confirmDelete) {
        val name = s.preset?.name ?: ""
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Excluir “$name”?") },
            text = { Text("O som não muda: o ajuste fica como “Ajuste sem nome” até você escolher outro preset.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    Equalizer.delete(s.presetId)
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

/** Opacidade de tudo o que só vale quando o equalizador estiver ligado. */
private const val DIM = 0.5f

// ------------------------------------------------------------------ presets

@Composable
private fun PresetChips(s: EqState, onSelect: (String) -> Unit) {
    // Normal, os seus (do mais antigo ao mais novo) e depois os prontos
    val normal = EqRules.BUILT_IN.first()
    val chips = listOf(normal) + s.custom + EqRules.BUILT_IN.drop(1)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        chips.forEach { p ->
            FilterChip(
                selected = p.id == s.presetId,
                onClick = { onSelect(p.id) },
                label = { Text(p.name, maxLines = 1) },
            )
        }
    }
}

@Composable
private fun NameRow(s: EqState, onRename: () -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            s.preset?.name ?: "Ajuste sem nome",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (s.modified) {
            Spacer(Modifier.width(8.dp))
            Surface(color = colors.secondaryContainer, shape = MaterialTheme.shapes.small) {
                Text(
                    "Alterado",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (s.isCustom) {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, "Mais opções do preset")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Renomear") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Excluir") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

// ------------------------------------------------------------------ sliders

/** "31", "1k": cabe embaixo de cada slider num celular estreito. */
private fun shortFreq(band: Int): String {
    val f = EqRules.FREQS[band]
    return if (f >= 1000) "${f / 1000}k" else "$f"
}

private fun shortDb(db: Int): String = when {
    db > 0 -> "+$db"
    db < 0 -> "−${-db}"
    else -> "0"
}

/**
 * Os 10 sliders verticais. O arraste é relativo (conta a partir do valor atual, o slider não pula para o
 * dedo) e vale para a faixa onde o dedo começou; tocar sem arrastar só escolhe a faixa. O arraste nesta
 * área nunca rola a tela.
 */
@Composable
private fun BandSliders(
    gains: List<Int>,
    selected: Int,
    on: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val current by rememberUpdatedState(gains)
    val density = LocalDensity.current
    // Altura da trilha (px), medida no desenho: dá quantos pixels valem 1 dB
    var trackPx by remember { mutableIntStateOf(1) }

    Row(
        modifier
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    onSelect((pos.x / size.width * EqRules.BANDS).toInt().coerceIn(0, EqRules.BANDS - 1))
                }
            }
            .pointerInput(Unit) {
                var b = 0
                var start = 0
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { pos ->
                        b = (pos.x / size.width * EqRules.BANDS).toInt().coerceIn(0, EqRules.BANDS - 1)
                        start = current[b]
                        dragged = 0f
                        onSelect(b)
                    },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        dragged += dy
                        val range = EqRules.MAX_DB - EqRules.MIN_DB
                        val v = EqRules.clampGain(start - (dragged / trackPx * range).roundToInt())
                        if (v != current[b]) Equalizer.setGain(b, v)
                    },
                )
            },
    ) {
        for (i in 0 until EqRules.BANDS) {
            val g = gains[i]
            val isSel = i == selected
            val accent = if (isSel) colors.primary else colors.onSurface
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .alpha(if (on) 1f else DIM)
                    .semantics(mergeDescendants = true) {
                        contentDescription = EqRules.freqLabel(i)
                        stateDescription = EqRules.dbLabel(g)
                        this.selected = isSel
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            g.toFloat(),
                            EqRules.MIN_DB.toFloat()..EqRules.MAX_DB.toFloat(),
                            steps = EqRules.MAX_DB - EqRules.MIN_DB - 1,
                        )
                        setProgress { v ->
                            onSelect(i)
                            Equalizer.setGain(i, v.roundToInt())
                            true
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    shortDb(g),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSel) colors.primary else colors.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Canvas(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .onSizeChanged { if (i == 0) trackPx = it.height.coerceAtLeast(1) },
                ) {
                    val x = size.width / 2
                    val range = (EqRules.MAX_DB - EqRules.MIN_DB).toFloat()
                    fun yOf(db: Int) = size.height * (EqRules.MAX_DB - db) / range
                    val zero = yOf(0)
                    val thin = with(density) { 4.dp.toPx() }
                    // Trilha, linha do 0 e o trecho do 0 até o valor
                    drawLine(colors.surfaceContainerHighest, Offset(x, 0f), Offset(x, size.height), thin, StrokeCap.Round)
                    val tick = with(density) { 10.dp.toPx() }
                    drawLine(colors.outline, Offset(x - tick, zero), Offset(x + tick, zero), with(density) { 1.dp.toPx() })
                    val y = yOf(g)
                    if (g != 0) drawLine(accent, Offset(x, zero), Offset(x, y), thin, StrokeCap.Round)
                    drawCircle(accent, with(density) { (if (isSel) 9.dp else 7.dp).toPx() }, Offset(x, y))
                }
                Text(
                    shortFreq(i),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSel) colors.primary else colors.onSurfaceVariant,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** A faixa escolhida com − e +, de 1 em 1. */
@Composable
private fun BandStepper(band: Int, db: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = { Equalizer.setGain(band, db - 1) },
            enabled = db > EqRules.MIN_DB,
            modifier = Modifier.size(48.dp),
        ) { Icon(Icons.Default.Remove, "Diminuir ${EqRules.freqLabel(band)}") }
        Text(
            "${EqRules.freqLabel(band)}, ${EqRules.dbLabel(db)}",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(
            onClick = { Equalizer.setGain(band, db + 1) },
            enabled = db < EqRules.MAX_DB,
            modifier = Modifier.size(48.dp),
        ) { Icon(Icons.Default.Add, "Aumentar ${EqRules.freqLabel(band)}") }
    }
}

// ------------------------------------------------------------------ nome

private sealed interface Naming {
    data object SaveAs : Naming
    data class Rename(val id: String, val current: String) : Naming
}

@Composable
private fun NameDialog(naming: Naming, s: EqState, onDone: () -> Unit) {
    var name by remember { mutableStateOf((naming as? Naming.Rename)?.current ?: "") }
    // Salvar com o nome de um preset seu: pede para confirmar a substituição
    var confirmReplace by remember { mutableStateOf(false) }
    val selfId = (naming as? Naming.Rename)?.id
    val check = EqRules.checkName(name, s.custom, selfId)
    val clean = EqRules.cleanName(name)
    val error = when {
        clean.isNotEmpty() && check == NameCheck.INVALID -> "Use até ${EqRules.NAME_MAX} letras."
        check == NameCheck.RESERVED -> "Este nome é de um preset pronto."
        check == NameCheck.EXISTS && naming is Naming.Rename -> "Já existe um preset seu com este nome."
        else -> null
    }

    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text("Substituir “$clean”?") },
            text = { Text("O preset seu com este nome passa a ter o ajuste atual.") },
            confirmButton = {
                TextButton(onClick = {
                    Equalizer.saveAs(name, replace = true)
                    onDone()
                }) { Text("Substituir") }
            },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Cancelar") } },
        )
        return
    }

    val canConfirm = check == NameCheck.OK || (check == NameCheck.EXISTS && naming is Naming.SaveAs)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (naming is Naming.Rename) "Renomear preset" else "Salvar como preset") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nome do preset") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (naming) {
                        is Naming.Rename -> if (Equalizer.rename(naming.id, name) == NameCheck.OK) onDone()
                        Naming.SaveAs -> when (Equalizer.saveAs(name, replace = false)) {
                            NameCheck.OK -> onDone()
                            NameCheck.EXISTS -> confirmReplace = true
                            else -> {}
                        }
                    }
                },
                enabled = canConfirm,
            ) { Text(if (naming is Naming.Rename) "Renomear" else "Salvar") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar") } },
    )
}
