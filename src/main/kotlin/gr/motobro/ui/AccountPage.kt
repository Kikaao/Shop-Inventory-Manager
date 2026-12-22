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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs

/** The page of suppliers and of customers: the names on the left, the selected one on the right. */
@Composable
fun AccountPage(
    title: String,
    search: String,
    onSearch: (String) -> Unit,
    searchHint: String,
    onNew: () -> Unit,
    list: @Composable ColumnScope.() -> Unit,
    account: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        PageBar(title)
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp)) {
            // On a small screen the names get less, so the history stays readable.
            val listWidth = (maxWidth * 0.34f).coerceAtMost(310.dp)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.width(listWidth).fillMaxHeight()) {
                    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Field(search, onSearch, Modifier.weight(1f), placeholder = searchHint)
                        PlainButton("Νέος", onNew)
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
fun AccountRow(name: String, phone: String, owedCents: Long, selected: Boolean, onClick: () -> Unit) {
    TableRow(height = 44.dp, selected = selected, onClick = onClick) {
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
    onOtherDay: () -> Unit,
    onPayment: () -> Unit,
    onEdit: () -> Unit,
    isEmpty: Boolean,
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
                MainButton("Νέο τιμολόγιο", onNewInvoice)
                PlainButton("Άλλη ημέρα…", onOtherDay)
                PlainButton("Πληρωμή", onPayment)
            }
            PlainButton("Επεξεργασία στοιχείων", onEdit)
        }
        error?.let { ErrorText(it) }
        Panel(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            PanelTitle("Ιστορικό")
            if (isEmpty) {
                Text("Δεν υπάρχει ιστορικό ακόμη.", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                TableHeader(historyColumns)
                LazyColumn(content = history)
            }
        }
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
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) = HistoryRow(date, title, details, onOpen, onDelete) {
    Cell(historyColumns[2]) { Text(status, style = MaterialTheme.typography.titleSmall, color = statusColor) }
    TextCell(historyColumns[3], formatCents(amountCents), bold = true)
}

@Composable
fun HistoryPaymentRow(date: LocalDate, title: String, details: String, amountCents: Long, onDelete: () -> Unit) =
    HistoryRow(date, title, details, onOpen = null, onDelete) {
        Cell(historyColumns[2]) {}
        TextCell(historyColumns[3], "− " + formatCents(amountCents), bold = true, color = LocalExtraColors.current.ok)
    }

@Composable
private fun HistoryRow(
    date: LocalDate,
    title: String,
    details: String,
    onOpen: (() -> Unit)?,
    onDelete: () -> Unit,
    amounts: @Composable RowScope.() -> Unit,
) {
    TableRow(height = 50.dp, onClick = onOpen) {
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
