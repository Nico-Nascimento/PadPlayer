package com.nico.padplayer.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Arrastar uma linha de uma LazyColumn. Enquanto o dedo está na tela só muda o que é mostrado
 * ([target]); quem usa grava a nova ordem ao soltar. Todos os itens da lista precisam ter `key`,
 * e a lista não pode ter cabeçalho, porque [target] é o índice na LazyColumn.
 */
class DragReorderState(private val list: LazyListState) {
    /** Linha sendo arrastada, ou null. */
    var key by mutableStateOf<String?>(null)
        private set

    /** Posição em que a linha fica se for solta agora. */
    var target by mutableIntStateOf(-1)
        private set

    /** Topo da linha arrastada, seguindo o dedo, em relação ao topo da área visível. */
    private var top by mutableFloatStateOf(0f)

    /** Só muda a ordem depois que o dedo se move: um toque na alça não pode tirar a música do lugar. */
    private var startTop = 0f
    private var moving = false

    private fun item(): LazyListItemInfo? =
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    /** Distância entre o lugar da linha na lista e onde o dedo está. */
    fun offset(): Float = item()?.let { visibleTop(it.size) - it.offset } ?: 0f

    /** [top] limitado à área visível; senão a linha sairia da tela e o gesto se perderia. */
    private fun visibleTop(size: Int): Float {
        val info = list.layoutInfo
        val min = info.viewportStartOffset - size / 2f
        return top.coerceIn(min, maxOf(min, info.viewportEndOffset - size / 2f))
    }

    fun start(rowKey: String): Boolean {
        if (key != null) return false
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == rowKey } ?: return false
        target = item.index
        top = item.offset.toFloat()
        startTop = top
        moving = false
        key = rowKey
        return true
    }

    fun drag(rowKey: String, delta: Float) {
        if (key == rowKey) top += delta
    }

    fun stop(rowKey: String) {
        if (key != rowKey) return
        keepScroll()
        key = null
        target = -1
    }

    /** A cada quadro: rola a lista se a linha está na borda e atualiza a posição de destino. */
    fun onFrame(maxScroll: Float) {
        val size = item()?.size ?: return
        if (abs(top - startTop) > size / 8f) moving = true
        if (!moving) return
        val info = list.layoutInfo
        val start = info.viewportStartOffset.toFloat()
        val end = info.viewportEndOffset.toFloat()
        val shown = visibleTop(size)
        val beyond = when {
            shown < start -> shown - start
            shown + size > end -> shown + size - end
            else -> 0f
        }
        // Sem scrollBy: keepScroll() cancelaria a rolagem em andamento
        if (beyond != 0f) list.dispatchRawDelta(beyond / (size / 2f) * maxScroll)

        val center = shown + size / 2f
        val visible = list.layoutInfo.visibleItemsInfo
        val over = visible.firstOrNull { center < it.offset + it.size } ?: visible.lastOrNull() ?: return
        if (over.key != key && over.index != target) {
            target = over.index
            keepScroll()
        }
    }

    /** A LazyColumn acompanha a primeira linha visível quando ela muda de lugar; aqui não pode. */
    private fun keepScroll() =
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
}

@Composable
fun rememberDragReorderState(list: LazyListState, maxScroll: Float): DragReorderState {
    val state = remember(list) { DragReorderState(list) }
    LaunchedEffect(state, state.key) {
        while (state.key != null) {
            withFrameNanos { }
            state.onFrame(maxScroll)
        }
    }
    return state
}

/** Alça de mover: arrasta a linha [rowKey]; [onDrop] é chamado ao soltar, antes de encerrar o arraste. */
@Composable
fun DragHandle(state: DragReorderState, rowKey: String, onDrop: () -> Unit) {
    val drop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    // Se a alça sair da tela no meio do gesto, o gesto é cancelado sem passar pelo stop()
    DisposableEffect(state, rowKey) { onDispose { state.stop(rowKey) } }
    Box(
        Modifier
            .size(48.dp)
            .pointerInput(state, rowKey) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Sem isto, segurar a alça também seleciona a linha e um toque nela troca a música
                    down.consume()
                    if (!state.start(rowKey)) return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val released = drag(down.id) {
                        state.drag(rowKey, it.positionChange().y)
                        it.consume()
                    }
                    if (released && state.key == rowKey) drop()
                    state.stop(rowKey)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.DragHandle,
            "Segure e arraste para mover",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
