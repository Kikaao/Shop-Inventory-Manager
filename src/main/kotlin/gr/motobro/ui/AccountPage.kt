package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs

/** Where the arrows are on this page. It lives in the view model, so it's the same after an invoice is closed. */
class AccountKeys {
    val name = RowMark()
    val entry = RowMark()
    var inHistory by mutableStateOf(false)
}

/** The page of suppliers and of customers: the names on the left, the selected one on the right. */
@Composable
fun AccountPage(
    title: String,
    search: String,
    onSearch: (String) -> Unit,
    searchHint: String,
    onNew: () -> Unit,
    keys: AccountKeys,
    list: @Composable ColumnScope.() -> Unit,
    account: @Composable () -> Unit,
) {
    // From the history Esc goes back to the names first.
    Shortcut(Key.Escape, enabled = !keys.inHistory && search.isNotEmpty()) { onSearch("") }

    Column(Modifier.fillMaxSize()) {
        PageBar(title)
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp)) {
            // On a small screen the names get less, so the history stays readable.
            val listWidth = (maxWidth * 0.34f).coerceAtMost(310.dp)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.width(listWidth).fillMaxHeight()) {
                    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Field(
                            search, onSearch,
                            Modifier.weight(1f).searchKey { keys.inHistory = false },
                            placeholder = searchHint,
                            trailing = { KeyHint("F2") },
                        )
                        PlainButton("Νέος", onNew, shortcut = FKey.F7)
                    }
                    HorizontalDivider()
                    TableHeader(accountColumns)
                    list()
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { account() }
            }
        }
    }
}

private val accountColumns = listOf(TableColumn("Όνομα", weight = 1f), TableColumn("Υπόλοιπο", 84.dp, end = true))

@Composable
fun AccountRow(name: String, phone: String, owedCents: Long, selected: Boolean, marked: Boolean, onClick: () -> Unit) {
    TableRow(height = 44.dp, selected = selected, marked = marked, onClick = onClick) {
        Cell(accountColumns[0]) {
            Column {
                Text(name, fontWeight = FontWeight.SemiBold)
                if (phone.isNotBlank()) Text(phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextCell(
            accountColumns[1],
            formatCents(owedCents),
            bold = true,
            color = if (owedCents > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** What the history shows. empty = the text when there is nothing of it. */
enum class HistoryFilter(val label: String, val empty: String) {
    ALL("Όλα", "Δεν υπάρχει ιστορικό ακόμη."),
    INVOICES("Τιμολόγια", "Δεν υπάρχουν τιμολόγια ακόμη."),
    PAYMENTS("Πληρωμές", "Δεν υπάρχουν πληρωμές ακόμη."),
}

/** Name, debt, the buttons and under them the history. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountView(
    name: String,
    details: String,
    owedCents: Long,
    prepaidLabel: String,
    error: String?,
    onNewInvoice: () -> Unit,
    onPayment: () -> Unit,
    onEdit: () -> Unit,
    filter: HistoryFilter,
    onFilter: (HistoryFilter) -> Unit,
    isEmpty: Boolean,
    emptyText: String = filter.empty,
    summary: (@Composable () -> Unit)? = null, // between the buttons and the history
    historyState: LazyListState,
    history: LazyListScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.headlineSmall)
                    if (details.isNotBlank()) {
                        Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (owedCents < 0) prepaidLabel else "Οφειλή",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        formatCents(abs(owedCents)),
                        style = MaterialTheme.typography.titleLarge,
                        color = if (owedCents > 0) MaterialTheme.colorScheme.error else LocalExtraColors.current.ok,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MainButton("Νέο τιμολόγιο", onNewInvoice, shortcut = FKey.F4)
                PlainButton("Πληρωμή", onPayment, shortcut = FKey.F5)
            }
            PlainButton("Επεξεργασία στοιχείων", onEdit, shortcut = FKey.F6)
        }
        error?.let { ErrorText(it) }
        summary?.invoke()
        Panel(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Row(
                Modifier.padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Ιστορικό", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                HistoryFilter.entries.forEach { PlainButton(it.label, { onFilter(it) }, selected = it == filter, small = true) }
            }
            HorizontalDivider()
            if (isEmpty) {
                Text(emptyText, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                TableHeader(historyColumns)
                LazyColumn(state = historyState, content = history)
            }
        }
    }
}

/** What was bought and what was paid in the period. The debt above is always the whole one. */
@Composable
fun PeriodTotals(period: Period, onPeriod: (Period) -> Unit, boughtCents: Long, paidCents: Long) {
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PeriodPicker(period, onPeriod, short = true)
            Row(Modifier.fillMaxWidth()) {
                PeriodTotal("Αγορές", boughtCents)
                PeriodTotal("Πληρωμές", paidCents)
                PeriodTotal("Διαφορά", boughtCents - paidCents)
            }
        }
    }
}

@Composable
private fun RowScope.PeriodTotal(label: String, cents: Long) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatCents(cents), style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

private val historyColumns = listOf(
    TableColumn("Ημ/νία", 80.dp),
    TableColumn("Κίνηση", weight = 1f),
    TableColumn("Κατάσταση", 124.dp),
    TableColumn("Ποσό", 96.dp, end = true),
    TableColumn("", 28.dp),
)

@Composable
fun HistoryInvoiceRow(
    date: LocalDate,
    title: String,
    details: String,
    status: String,
    statusColor: Color,
    amountCents: Long,
    marked: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) = HistoryRow(date, title, details, marked, onOpen, onDelete) {
    Cell(historyColumns[2]) { Text(status, style = MaterialTheme.typography.titleSmall, color = statusColor) }
    TextCell(historyColumns[3], formatCents(amountCents), bold = true)
}

@Composable
fun HistoryPaymentRow(date: LocalDate, title: String, details: String, amountCents: Long, marked: Boolean, onDelete: () -> Unit) =
    HistoryRow(date, title, details, marked, onOpen = null, onDelete) {
        Cell(historyColumns[2]) {}
        TextCell(historyColumns[3], "− " + formatCents(amountCents), bold = true, color = LocalExtraColors.current.ok)
    }

@Composable
private fun HistoryRow(
    date: LocalDate,
    title: String,
    details: String,
    marked: Boolean,
    onOpen: (() -> Unit)?,
    onDelete: () -> Unit,
    amounts: @Composable RowScope.() -> Unit,
) {
    TableRow(height = 50.dp, marked = marked, onClick = onOpen) {
        TextCell(historyColumns[0], formatDate(date), small = true)
        Cell(historyColumns[1]) {
            Column {
                Text(title, fontWeight = FontWeight.SemiBold)
                if (details.isNotBlank()) {
                    Text(
                        details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        amounts()
        Cell(historyColumns[4]) { RemoveButton("Διαγραφή", onDelete) }
    }
}
