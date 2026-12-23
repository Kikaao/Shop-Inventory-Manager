package gr.motobro.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The big title at the top of every page, with a summary under it. */
@Composable
fun PageBar(title: String, subtitle: String = "", actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

/** What is under the title. */
@Composable
fun PageContent(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Inside a popup F9 presses the main button. */
private val LocalMainKey = compositionLocalOf<FKey?> { null }

/** The key that does the same, next to the text of a button. */
@Composable
fun KeyHint(key: String, modifier: Modifier = Modifier) {
    Text(key, modifier, color = LocalContentColor.current.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, softWrap = false)
}

/** Shows clearly where Tab is. */
@Composable
fun Modifier.focusRing(color: Color = MaterialTheme.colorScheme.primary): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, color, MaterialTheme.shapes.small) else Modifier)
}

/** The one main action of a page or popup. large is for the one next to the page title. */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    large: Boolean = false,
    shortcut: FKey? = LocalMainKey.current,
) {
    if (shortcut != null) Shortcut(shortcut.key, enabled = enabled, action = onClick)
    Button(
        onClick,
        modifier.heightIn(min = if (large) 48.dp else 38.dp).focusRing(MaterialTheme.colorScheme.onSurface),
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = if (large) 20.dp else 16.dp),
    ) {
        Text(text, fontSize = if (large) 16.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        shortcut?.let { KeyHint(it.name, Modifier.padding(start = 8.dp)) }
    }
}

/** Every other button. selected is for when it's one choice out of many. */
@Composable
fun PlainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    selected: Boolean = false,
    small: Boolean = false,
    sidePadding: Dp = 12.dp,
    shortcut: FKey? = null,
) {
    if (shortcut != null) Shortcut(shortcut.key, enabled = enabled, action = onClick)
    val colors = MaterialTheme.colorScheme
    val strong = LocalExtraColors.current.strong
    OutlinedButton(
        onClick,
        modifier.height(if (small) 28.dp else 38.dp).semantics { this.selected = selected }.focusRing(),
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) strong else colors.surface,
            contentColor = if (selected) colors.surface else if (danger) colors.error else colors.onSurface,
        ),
        border = BorderStroke(1.dp, if (selected) strong else colors.outline),
        contentPadding = PaddingValues(horizontal = sidePadding),
    ) {
        Text(
            text,
            style = if (small) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        shortcut?.let { KeyHint(it.name, Modifier.padding(start = 6.dp)) }
    }
}

/** The small x at the end of a row. */
@Composable
fun RemoveButton(description: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(28.dp).focusRing()) {
        Icon(Icons.Filled.Close, description, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A text field with its label above. name is only for screen readers, when there is no label. large is for the search of a page. */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    name: String = label ?: placeholder,
    small: Boolean = false,
    alignEnd: Boolean = false,
    minLines: Int = 1,
    large: Boolean = false,
    textSize: TextUnit = if (large) 17.sp else 15.sp,
    trailing: (@Composable () -> Unit)? = null,
) {
    val focus = remember { MutableInteractionSource() }
    val focusManager = LocalFocusManager.current
    var state by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var lastText by remember(value) { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    val shown = if (state.text == value) state else state.copy(text = value)

    LabeledBox(label, modifier) {
        BasicTextField(
            shown,
            {
                state = it
                val changed = it.text != lastText
                lastText = it.text
                if (changed) onChange(it.text)
            },
            Modifier.fillMaxWidth().semantics { contentDescription = name }
                .onFocusChanged {
                    if (it.isFocused != focused) {
                        focused = it.isFocused
                        // Like everywhere in Windows: what is typed replaces the old text. A click puts the cursor where it was pressed.
                        val all = focused && minLines == 1
                        state = shown.copy(selection = TextRange(if (all) 0 else value.length, value.length))
                    }
                }
                .onPreviewKeyEvent { event ->
                    // In a big field Tab would be writen as text.
                    val tab = minLines > 1 && event.key == Key.Tab && event.type == KeyEventType.KeyDown
                    if (tab) focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                    tab
                },
            textStyle = fieldStyle(alignEnd, textSize),
            singleLine = minLines == 1,
            minLines = minLines,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
            interactionSource = focus,
            decorationBox = { FieldFrame(value.isEmpty(), placeholder, focus, small, alignEnd, minLines, trailing, it, large, textSize) },
        )
    }
}

/** The same, for fields that also control what is selected. */
@Composable
fun Field(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    name: String,
    small: Boolean = false,
    alignEnd: Boolean = false,
) {
    val focus = remember { MutableInteractionSource() }
    LabeledBox(null, modifier) {
        BasicTextField(
            value, onChange,
            Modifier.fillMaxWidth().semantics { contentDescription = name },
            textStyle = fieldStyle(alignEnd),
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
            interactionSource = focus,
            decorationBox = { FieldFrame(value.text.isEmpty(), "", focus, small, alignEnd, 1, null, it) },
        )
    }
}

@Composable
fun LabeledBox(label: String?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier) {
        if (label != null) {
            Text(
                label,
                Modifier.padding(bottom = 3.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        content()
    }
}

@Composable
private fun fieldStyle(alignEnd: Boolean, textSize: TextUnit = 15.sp) = MaterialTheme.typography.bodyLarge.copy(
    fontSize = textSize,
    color = MaterialTheme.colorScheme.onSurface,
    textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
)

@Composable
private fun FieldFrame(
    empty: Boolean,
    placeholder: String,
    focus: InteractionSource,
    small: Boolean,
    alignEnd: Boolean,
    minLines: Int,
    trailing: (@Composable () -> Unit)?,
    textField: @Composable () -> Unit,
    large: Boolean = false,
    textSize: TextUnit = 15.sp,
) {
    val colors = MaterialTheme.colorScheme
    val focused by focus.collectIsFocusedAsState()
    val height = if (minLines > 1) Modifier.padding(0.dp) else Modifier.height(if (large) 50.dp else if (small) 28.dp else 38.dp)
    Row(
        Modifier.fillMaxWidth()
            .then(height)
            .background(colors.surface, MaterialTheme.shapes.small)
            .border(if (focused || large) 2.dp else 1.dp, if (focused) colors.primary else colors.outline, MaterialTheme.shapes.small)
            .padding(horizontal = if (large) 14.dp else if (small) 8.dp else 10.dp, vertical = if (minLines > 1) 7.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), propagateMinConstraints = true) {
            if (empty && placeholder.isNotEmpty()) {
                Text(
                    placeholder,
                    fontSize = textSize,
                    color = colors.onSurfaceVariant,
                    textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            textField()
        }
        trailing?.invoke()
    }
}

/** A field that opens a list to choose from. options = text and what happens when it's picked. */
@Composable
fun SelectField(text: String, options: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier, label: String? = null) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    LabeledBox(label, modifier) {
        Box {
            Row(
                Modifier.fillMaxWidth().height(38.dp)
                    .focusRing()
                    .clip(MaterialTheme.shapes.small)
                    .background(colors.surface)
                    .border(1.dp, colors.outline, MaterialTheme.shapes.small)
                    .clickable(role = Role.DropdownList) { open = true }
                    .padding(start = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (option, onPick) ->
                    DropdownMenuItem(
                        text = { Text(option, fontWeight = if (option == text) FontWeight.SemiBold else FontWeight.Normal) },
                        onClick = { open = false; onPick() },
                    )
                }
            }
        }
    }
}

@Composable
fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, shortcut: FKey? = null) {
    if (shortcut != null) Shortcut(shortcut.key) { onChange(!checked) }
    Row(
        modifier.focusRing().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked, onCheckedChange = null, colors = CheckboxDefaults.colors(uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant))
        Text(text)
        shortcut?.let { KeyHint(it.name) }
    }
}

/** White box with a thin border. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .padding(1.dp),
        content = content,
    )
}

@Composable
fun PanelTitle(text: String) {
    Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
    HorizontalDivider()
}

/** Column of a table: either a fixed width or a share of the free space. Numbers go to the end, badges in the center. */
class TableColumn(
    val title: String,
    val width: Dp = 0.dp,
    val weight: Float = 0f,
    val end: Boolean = false,
    val center: Boolean = false,
)

@Composable
fun RowScope.Cell(column: TableColumn, content: @Composable () -> Unit) {
    Box(
        if (column.weight > 0) Modifier.weight(column.weight) else Modifier.width(column.width),
        contentAlignment = if (column.end) Alignment.CenterEnd else if (column.center) Alignment.Center else Alignment.CenterStart,
    ) { content() }
}

@Composable
fun RowScope.TextCell(
    column: TableColumn,
    text: String,
    bold: Boolean = false,
    quiet: Boolean = false,
    small: Boolean = false,
    maxLines: Int = 2,
    color: Color = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
) = Cell(column) {
    Text(
        text,
        style = if (quiet || small) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        color = color,
        // An amount cut in the middle could be read wrong, so only texts get dots.
        maxLines = if (column.end) 1 else maxLines,
        softWrap = !column.end,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun TableHeader(columns: List<TableColumn>, gap: Dp = 12.dp) {
    Row(
        Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        columns.forEach { column ->
            Cell(column) {
                Text(
                    column.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    HorizontalDivider(thickness = 2.dp)
}

@Composable
fun TableRow(
    height: Dp = 36.dp,
    gap: Dp = 12.dp,
    selected: Boolean = false,
    marked: Boolean = false, // the arrows are on it
    onClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null, // Ctrl+Delete, while the cursor is in one of its fields
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .rowBackground(selected, marked)
            .markedRow(marked)
            .then(
                if (onRemove == null) Modifier
                else Modifier.onPreviewKeyEvent { event ->
                    val pressed = event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.Delete
                    if (pressed) onRemove()
                    pressed
                },
            )
            .then(if (onClick != null) Modifier.focusRing().clickable(onClick = onClick) else Modifier)
            .heightIn(min = height)
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
    HorizontalDivider()
}

@Composable
private fun Modifier.rowBackground(selected: Boolean, marked: Boolean): Modifier {
    val stripe = MaterialTheme.colorScheme.primary
    return background(if (selected || marked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
        .drawBehind { if (marked) drawRect(stripe, size = Size(4.dp.toPx(), size.height)) }
}

/** How many are left, in red when it's time to order. */
@Composable
fun StockBadge(quantity: Int, low: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        "$quantity",
        Modifier.background(if (low) colors.errorContainer else Color.Transparent, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 2.dp),
        color = if (low) colors.error else colors.onSurface,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

/** Looks like the label on the shelf. */
@Composable
fun ShelfLabel(text: String) {
    if (text.isBlank()) return
    Text(
        text,
        Modifier.border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 1.dp),
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The box to tick a row, null for rows that can't be ticked so their text still lines up. */
@Composable
fun TickBox(state: ToggleableState?, name: String, onClick: () -> Unit) {
    // Bigger than the box itself, because a click next to it would open the row.
    val area = Modifier.size(width = 28.dp, height = 32.dp)
    if (state == null) {
        Spacer(area)
        return
    }
    Box(
        area.focusRing().triStateToggleable(state, role = Role.Checkbox, onClick = onClick).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        TriStateCheckbox(state, onClick = null, colors = CheckboxDefaults.colors(uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant))
    }
}

/** The line that seperates groups inside a table. With onTick it has a box for the whole group. */
@Composable
fun GroupRow(title: String, details: String = "", ticked: ToggleableState? = null, onTick: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(LocalExtraColors.current.group)
            .then(if (ticked != null) Modifier.clickable(onClick = onTick) else Modifier)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TickBox(ticked, title, onTick)
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(details, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider()
}

/** One line of the list that opens under a search field. */
@Composable
fun ResultRow(text: String, details: String, marked: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().rowBackground(selected = false, marked).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f))
        Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyText(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error)
}

/** closeOnClickOutside is off for forms, a click by mistake would lose everything that was typed. */
@Composable
fun Popup(
    title: String,
    onClose: () -> Unit,
    width: Dp = 460.dp,
    closeOnClickOutside: Boolean = false,
    firstFocus: FocusRequester? = null, // where the cursor starts, or else on the first field
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = closeOnClickOutside, usePlatformDefaultWidth = false)) {
        val shortcuts = remember { Shortcuts() }
        val contentFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { (firstFocus ?: contentFocus).requestFocus() }
        CompositionLocalProvider(LocalShortcuts provides shortcuts, LocalMainKey provides FKey.F9) {
            Surface(
                // The focus starts here and not on a button, so an Enter by mistake doesn't delete anything.
                Modifier.width(width).keepFocus(shortcuts::handle),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column {
                    Text(title, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                    HorizontalDivider()
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).focusRequester(contentFocus).focusGroup()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content,
                    )
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        content = actions,
                    )
                }
            }
        }
    }
}

/** A short question or message. */
@Composable
fun MessagePopup(title: String, text: String, onClose: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Popup(title, onClose, closeOnClickOutside = true, actions = actions) { Text(text) }
}
