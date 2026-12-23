package gr.motobro.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.flow.first

/** What the page does with ↑, ↓, Enter and Esc. Returns false when it has nothing to do with the key. */
private class PageKeys {
    var onKey: ((Key) -> Boolean)? = null
    var enterTaken = false
}

private val LocalPageKeys = staticCompositionLocalOf<PageKeys> { error("Not inside KeyboardArea") }

/**
 * Everything except the popups, they have their own keys. It keeps the focus when nothing else has it,
 * or the arrows would stop working after a click on a row. onPage gets 1 for the next page, -1 for the previous.
 */
@Composable
fun KeyboardArea(onPage: (Int) -> Unit, content: @Composable () -> Unit) {
    val keys = remember { PageKeys() }
    val focus = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(hasFocus, windowFocused) { if (!hasFocus && windowFocused) focus.requestFocus() }

    fun handle(event: KeyEvent): Boolean {
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (event.type == KeyEventType.KeyUp && enter && keys.enterTaken) {
            // A button that has the focus would be pressed when the key goes up.
            keys.enterTaken = false
            return true
        }
        if (event.type != KeyEventType.KeyDown) return false
        if (event.isCtrlPressed) {
            when (event.key) {
                Key.DirectionDown -> onPage(1)
                Key.DirectionUp -> onPage(-1)
                else -> return false
            }
            return true
        }
        val taken = keys.onKey?.invoke(if (enter) Key.Enter else event.key) ?: false
        keys.enterTaken = enter && taken
        return taken
    }

    CompositionLocalProvider(LocalPageKeys provides keys) {
        Box(
            Modifier.fillMaxSize()
                .focusRequester(focus)
                .onFocusChanged { hasFocus = it.hasFocus }
                .onPreviewKeyEvent(::handle)
                .focusable(),
        ) { content() }
    }
}

@Composable
private fun PageKeyHandler(active: Boolean, onKey: (Key) -> Boolean) {
    val keys = LocalPageKeys.current
    val latest by rememberUpdatedState(onKey)
    DisposableEffect(keys, active) {
        val handler: (Key) -> Boolean = { latest(it) }
        if (active) keys.onKey = handler
        onDispose { if (keys.onKey === handler) keys.onKey = null }
    }
}

/** The row the arrows are on. */
class RowMark {
    var id by mutableStateOf<Any?>(null)
}

/**
 * ↑ and ↓ move the mark on the rows, Enter opens the marked one. Returns the marked row.
 * allRows = also the rows that are skipped, like titles, to know how far to scroll.
 */
@Composable
fun <T : Any> arrowRows(
    mark: RowMark,
    rows: List<T>,
    list: LazyListState,
    allRows: List<Any> = rows,
    active: Boolean = true,
    startAtFirst: Boolean = false,
    onBack: (() -> Unit)? = null,
    onOpen: (T) -> Unit,
): T? {
    val marked = rows.firstOrNull { it == mark.id } ?: if (startAtFirst) rows.firstOrNull() else null

    PageKeyHandler(active) { key ->
        val index = rows.indexOf(marked)
        when (key) {
            Key.DirectionDown -> {
                if (rows.isNotEmpty()) mark.id = rows[(index + 1).coerceAtMost(rows.lastIndex)]
                true
            }
            Key.DirectionUp -> {
                if (index > 0) mark.id = rows[index - 1]
                true
            }
            Key.Enter -> {
                marked?.let(onOpen)
                marked != null
            }
            // The user goes to the buttons, so Enter is for them.
            Key.Tab -> {
                mark.id = null
                false
            }
            Key.Escape -> {
                onBack?.invoke()
                onBack != null
            }
            else -> false
        }
    }

    LaunchedEffect(marked, active) {
        if (!active || marked == null) return@LaunchedEffect
        // Empty untill the list is drawn for the first time.
        snapshotFlow { list.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
        val info = list.layoutInfo
        val height = info.viewportEndOffset - info.viewportStartOffset
        val row = info.visibleItemsInfo.firstOrNull { it.key == marked }
        val position = allRows.indexOf(marked)
        when {
            row != null && row.offset >= info.viewportStartOffset && row.offset + row.size <= info.viewportEndOffset -> {}
            position <= list.firstVisibleItemIndex -> list.scrollToItem(position)
            // To the bottom, so the list moves by one row and doesn't jump.
            else -> list.scrollToItem(position, (row ?: info.visibleItemsInfo.last()).size - height)
        }
    }
    return marked.takeIf { active }
}

/** For a page without rows to open: the arrows scroll it. */
@Composable
fun ArrowScroll(list: LazyListState) {
    PageKeyHandler(active = true) { key ->
        when (key) {
            Key.DirectionDown -> list.dispatchRawDelta(SCROLL_STEP)
            Key.DirectionUp -> list.dispatchRawDelta(-SCROLL_STEP)
            else -> return@PageKeyHandler false
        }
        true
    }
}

/** For a page that opens over an other one, like an invoice. */
@Composable
fun EscapeBack(onBack: () -> Unit) {
    PageKeyHandler(active = true) { key ->
        if (key == Key.Escape) onBack()
        key == Key.Escape
    }
}

private const val SCROLL_STEP = 80f

/** For a search field with its results under it. The first one is already marked. */
class ResultMark(start: Int) {
    var index by mutableStateOf(start)
}

/** A new search starts from the first result again. Without a search nothing is marked, untill ↓ is pressed. */
@Composable
fun rememberResultMark(search: String): ResultMark = remember(search) { ResultMark(if (search.isBlank()) -1 else 0) }

fun Modifier.arrowResults(mark: ResultMark, count: Int, onPick: (Int) -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || count == 0) return@onPreviewKeyEvent false
    when (event.key) {
        Key.DirectionDown -> mark.index = (mark.index + 1).coerceAtMost(count - 1)
        Key.DirectionUp -> mark.index = (mark.index - 1).coerceAtLeast(0)
        Key.Enter, Key.NumPadEnter ->
            if (mark.index >= 0) onPick(mark.index.coerceAtMost(count - 1)) else return@onPreviewKeyEvent false
        else -> return@onPreviewKeyEvent false
    }
    true
}
