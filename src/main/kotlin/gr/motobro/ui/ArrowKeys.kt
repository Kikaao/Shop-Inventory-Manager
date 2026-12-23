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
import androidx.compose.runtime.neverEqualPolicy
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
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.flow.first

/** What the page does with ↑, ↓, Enter and Esc. Returns false when it has nothing to do with the key. */
private class PageKeys {
    var onKey: ((Key) -> Boolean)? = null
    var enterTaken = false
    var markedRow: FocusRequester? = null
}

private val LocalPageKeys = staticCompositionLocalOf<PageKeys> { error("Not inside KeyboardArea") }

/** The keys that press a button, which also shows their name. */
enum class FKey(val key: Key) {
    F1(Key.F1), F2(Key.F2), F3(Key.F3), F4(Key.F4), F5(Key.F5), F6(Key.F6), F7(Key.F7), F8(Key.F8), F9(Key.F9),
}

/** The keys of the page. Every popup has its own, so they don't reach the page under it. */
class Shortcuts {
    private class Entry(val key: Key, val shift: Boolean, val ctrl: Boolean, val action: () -> Unit)

    private val entries = mutableListOf<Entry>()

    /** Returns what removes it again. */
    fun add(key: Key, shift: Boolean, ctrl: Boolean, action: () -> Unit): () -> Unit {
        val entry = Entry(key, shift, ctrl, action)
        entries.add(entry)
        return { entries.remove(entry) }
    }

    fun handle(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyUp && event.key == heldKey) heldKey = null
        // Alt+F4 belongs to Windows.
        if (event.type != KeyEventType.KeyDown || event.isAltPressed) return false
        // The newest first, a page can change what a key does everywhere else.
        val entry = entries.lastOrNull { it.key == event.key && it.shift == event.isShiftPressed && it.ctrl == event.isCtrlPressed } ?: return false
        val now = System.currentTimeMillis()
        val repeated = heldKey == event.key && now - heldAt < LONGEST_REPEAT
        heldKey = event.key
        heldAt = now
        if (!repeated) entry.action()
        return true
    }

    private companion object {
        // Shared with the popups, or a key that stays down would also answer the question it opened.
        var heldKey: Key? = null
        var heldAt = 0L
        const val LONGEST_REPEAT = 1100L
    }
}

val LocalShortcuts = staticCompositionLocalOf<Shortcuts?> { null }

@Composable
fun Shortcut(key: Key, shift: Boolean = false, ctrl: Boolean = false, enabled: Boolean = true, action: () -> Unit) {
    val shortcuts = LocalShortcuts.current
    // Not rememberUpdatedState: two ::save look equal to it, so it would keep the one from before the last change.
    val latest = remember { mutableStateOf(action, neverEqualPolicy()) }
    latest.value = action
    DisposableEffect(shortcuts, key, enabled) {
        val remove = if (enabled) shortcuts?.add(key, shift, ctrl) { latest.value() } else null
        onDispose { remove?.invoke() }
    }
}

/** For the search of a page: F2 goes there with the old text selected, so typing replaces it. */
@Composable
fun Modifier.searchKey(focus: FocusRequester = remember { FocusRequester() }, onSearch: () -> Unit = {}): Modifier {
    val focusManager = LocalFocusManager.current
    Shortcut(Key.F2) {
        onSearch()
        focusManager.clearFocus()
        focus.requestFocus()
    }
    return focusRequester(focus)
}

/** Keeps the focus when nothing inside has it, as without it no key arrives. */
@Composable
fun Modifier.keepFocus(onKey: (KeyEvent) -> Boolean): Modifier {
    val focus = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(hasFocus, windowFocused) { if (!hasFocus && windowFocused) focus.requestFocus() }
    return focusRequester(focus)
        .onFocusChanged { hasFocus = it.hasFocus }
        .onPreviewKeyEvent(onKey)
        .focusable()
}

/**
 * Everything except the popups, they have their own keys. It keeps the focus when nothing else has it,
 * or the arrows would stop working after a click on a row. onPage gets 1 for the next page, -1 for the previous.
 */
@Composable
fun KeyboardArea(onPage: (Int) -> Unit, content: @Composable () -> Unit) {
    val keys = remember { PageKeys() }
    val shortcuts = remember { Shortcuts() }

    fun handle(event: KeyEvent): Boolean {
        if (shortcuts.handle(event)) return true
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

    CompositionLocalProvider(LocalPageKeys provides keys, LocalShortcuts provides shortcuts) {
        Box(Modifier.fillMaxSize().keepFocus(::handle)) { content() }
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
        private set
    /** Tab went to the buttons. The row is remembered, so the arrows go on from there. */
    var left by mutableStateOf(false)

    fun moveTo(id: Any?) {
        this.id = id
        left = false
    }
}

/** Tab continues from the marked row to its own buttons. */
@Composable
fun Modifier.markedRow(marked: Boolean): Modifier {
    if (!marked) return this
    val keys = LocalPageKeys.current
    val focus = remember { FocusRequester() }
    DisposableEffect(keys, focus) {
        keys.markedRow = focus
        onDispose { if (keys.markedRow === focus) keys.markedRow = null }
    }
    return focusRequester(focus)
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
    onMove: (T) -> Unit = {},
    onDelete: ((T) -> Unit)? = null,
    onTick: ((T) -> Unit)? = null,
    onOpen: (T) -> Unit,
): T? {
    val pageKeys = LocalPageKeys.current
    val current = rows.firstOrNull { it == mark.id } ?: if (startAtFirst) rows.firstOrNull() else null
    val marked = current.takeIf { !mark.left }

    fun moveTo(row: T) {
        mark.moveTo(row)
        onMove(row)
    }

    LaunchedEffect(active) { if (active) mark.left = false }

    PageKeyHandler(active) { key ->
        val index = rows.indexOf(current)
        when (key) {
            Key.DirectionDown -> {
                if (rows.isNotEmpty()) moveTo(rows[(index + 1).coerceAtMost(rows.lastIndex)])
                true
            }
            Key.DirectionUp -> {
                if (index > 0) moveTo(rows[index - 1])
                true
            }
            Key.Enter -> {
                marked?.let(onOpen)
                marked != null
            }
            // The user goes to the buttons, so Enter is for them.
            Key.Tab -> {
                if (marked != null) pageKeys.markedRow?.requestFocus()
                mark.left = true
                false
            }
            // Only asks. A row without a mark leaves the key to the text that is typed.
            Key.Delete -> {
                if (marked != null) onDelete?.invoke(marked)
                marked != null && onDelete != null
            }
            Key.Spacebar -> {
                if (marked != null) onTick?.invoke(marked)
                marked != null && onTick != null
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
