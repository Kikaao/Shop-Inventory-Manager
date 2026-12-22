package gr.motobro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import gr.motobro.data.Profit
import gr.motobro.data.SoldPart
import gr.motobro.data.TopCustomer
import gr.motobro.data.Totals
import gr.motobro.data.mostSold
import gr.motobro.data.profitOf
import gr.motobro.data.topCustomers
import gr.motobro.data.totalsByDay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private const val SHOWN_PARTS = 10
private const val SHOWN_TOP_CUSTOMERS = 10
// More bars than this get too thin to read.
private const val SHOWN_BARS = 31

@Composable
fun AnalysisScreen(vm: AnalysisViewModel) {
    LaunchedEffect(Unit) { vm.refresh() }

    val sales = remember(vm.sales, vm.period) { vm.sales.filter { it.sale.dateTime.toLocalDate() in vm.period } }
    val payments = remember(vm.payments, vm.period) { vm.payments.filter { it.date in vm.period } }
    val days = remember(sales, payments) { totalsByDay(sales.map { it.sale }, payments) }
    val itemsByDay = remember(sales) {
        sales.groupBy { it.sale.dateTime.toLocalDate() }.mapValues { (_, own) -> own.flatMap { it.items } }
    }
    val bestOfDay = remember(itemsByDay, vm.costs) { itemsByDay.mapValues { (_, items) -> mostSold(items, vm.costs, 1).firstOrNull() } }
    val profitByDay = remember(itemsByDay, vm.costs) { itemsByDay.mapValues { (_, items) -> profitOf(items, vm.costs) } }
    val profit = profitByDay.values.fold(Profit()) { sum, day -> sum + day }
    val parts = remember(sales, vm.costs) { mostSold(sales.flatMap { it.items }, vm.costs, SHOWN_PARTS) }
    val customers = remember(sales, payments, vm.customerNames) {
        topCustomers(sales.map { it.sale }, payments, vm.customerNames, SHOWN_TOP_CUSTOMERS)
    }
    val total = days.fold(Totals()) { sum, (_, day) -> sum + day }

    Column(Modifier.fillMaxSize()) {
        PageBar("Ανάλυση") {
            Box(Modifier.weight(4f), contentAlignment = Alignment.CenterEnd) { PeriodPicker(vm.period, onSelect = { vm.period = it }) }
        }
        if (vm.loading) {
            Loading()
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TotalCard("Εισπράξεις", total.moneyIn, "Μετρητά και κάρτα μαζί")
                    TotalCard("Μετρητά", total.cashIn, "Πωλήσεις ${formatCents(total.cashSales)}\nΠληρωμές ${formatCents(total.cashPayments)}")
                    TotalCard("Κάρτα", total.cardIn, "Πωλήσεις ${formatCents(total.cardSales)}\nΠληρωμές ${formatCents(total.cardPayments)}")
                    TotalCard("Πωλήσεις", total.sales, "Πλήθος: ${sales.size}")
                    TotalCard("Επί πιστώσει", total.creditSales, "Μετράει όταν πληρωθεί")
                    TotalCard("Κέρδος", profit.profitCents, "Χωρίς ΦΠΑ, από όλες\nτις πωλήσεις")
                }
            }
            item {
                Text(
                    "Οι πληρωμές προς προμηθευτές δεν αφαιρούνται από τα μετρητά. " +
                        "Το κέρδος είναι πριν από ενοίκιο, ρεύμα και άλλα έξοδα.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (profit.unknown.isNotEmpty()) {
                    Text(
                        "Δεν μετράνε στο κέρδος, γιατί δεν έχουν τιμή αγοράς: ${profit.unknown.sorted().joinToString(", ")}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (days.isEmpty()) {
                item {
                    Text(
                        "Δεν υπάρχουν κινήσεις σε αυτό το διάστημα.",
                        Modifier.padding(vertical = 24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // For one day the cards already say it all.
            if (days.size > 1) item { DaysChart(days) }

            if (days.size > 1 || parts.isNotEmpty()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (days.size > 1) DaysTable(days, profitByDay, Modifier.weight(1.25f))
                        if (parts.isNotEmpty()) PartsTable(parts, Modifier.weight(1f))
                    }
                }
            }

            if (customers.isNotEmpty() || days.size > 1) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (customers.isNotEmpty()) CustomersTable(customers, Modifier.weight(1.25f))
                        if (days.size > 1) BestOfDayTable(days.map { it.first }, bestOfDay, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.TotalCard(label: String, cents: Long, details: String) {
    Panel(Modifier.weight(1f)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatCents(cents), style = MaterialTheme.typography.titleLarge, maxLines = 1)
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2)
        }
    }
}

/** Cash and card of each day, one on top of the other. */
@Composable
private fun DaysChart(days: List<Pair<LocalDate, Totals>>) {
    val shown = days.take(SHOWN_BARS).reversed()
    val max = shown.maxOf { it.second.moneyIn }.coerceAtLeast(1)
    val sameMonth = shown.map { YearMonth.from(it.first) }.distinct().size == 1
    val cashBar = MaterialTheme.colorScheme.primary
    val cardBar = MaterialTheme.colorScheme.onSurface
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Εισπράξεις ανά ημέρα" + (if (days.size > SHOWN_BARS) " (οι $SHOWN_BARS τελευταίες)" else ""),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                Legend("Μετρητά", cashBar)
                Legend("Κάρτα", cardBar)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(if (shown.size > 20) 4.dp else 10.dp)) {
                shown.forEach { (day, totals) ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.height(92.dp).fillMaxWidth(), verticalArrangement = Arrangement.Bottom) {
                            Box(Modifier.fillMaxWidth().height(92.dp * (totals.cardIn.toFloat() / max)).background(cardBar))
                            Box(Modifier.fillMaxWidth().height(92.dp * (totals.cashIn.toFloat() / max)).background(cashBar))
                        }
                        Text(
                            day.format(if (sameMonth) dayOnly else dayAndMonth),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

private val dayOnly = DateTimeFormatter.ofPattern("dd")
private val dayAndMonth = DateTimeFormatter.ofPattern("d/M")

@Composable
private fun Legend(text: String, color: Color) {
    Box(Modifier.size(10.dp).background(color))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// Big enough for a month of days, the rest scrolls inside so the other tables aren't pushed too far down.
private val tableHeight = 380.dp
private val small = 28.dp

@Composable
private fun DaysTable(days: List<Pair<LocalDate, Totals>>, profitByDay: Map<LocalDate, Profit>, modifier: Modifier) {
    Panel(modifier.heightIn(max = tableHeight)) {
        PanelTitle("Ανά ημέρα")
        TableHeader(dayColumns, gap = 6.dp)
        LazyColumn {
            items(days) { (day, totals) ->
                TableRow(height = small, gap = 6.dp) {
                    TextCell(dayColumns[0], formatDate(day), small = true)
                    TextCell(dayColumns[1], formatCents(totals.cashIn), small = true)
                    TextCell(dayColumns[2], formatCents(totals.cardIn), small = true)
                    TextCell(dayColumns[3], formatCents(totals.moneyIn), small = true, bold = true)
                    TextCell(dayColumns[4], formatCents(totals.creditSales), small = true)
                    TextCell(dayColumns[5], formatCents(totals.sales), small = true)
                    ProfitCell(dayColumns[6], profitByDay[day] ?: Profit())
                }
            }
        }
    }
}

private val dayColumns = listOf(
    TableColumn("Ημ/νία", 70.dp),
    TableColumn("Μετρητά", weight = 1f, end = true),
    TableColumn("Κάρτα", weight = 1f, end = true),
    TableColumn("Εισπράξεις", weight = 1f, end = true),
    TableColumn("Πίστωση", weight = 1f, end = true),
    TableColumn("Πωλήσεις", weight = 1f, end = true),
    TableColumn("Κέρδος", weight = 1f, end = true),
)

@Composable
private fun PartsTable(parts: List<SoldPart>, modifier: Modifier) {
    Panel(modifier) {
        PanelTitle("Πρώτα σε πωλήσεις")
        TableHeader(partColumns, gap = 8.dp)
        parts.forEach { part ->
            TableRow(height = small, gap = 8.dp) {
                TextCell(partColumns[0], part.name, small = true)
                TextCell(partColumns[1], "${part.quantity}", small = true)
                TextCell(partColumns[2], formatCents(part.totalCents), small = true)
                TextCell(partColumns[3], if (part.profit.unknown.isEmpty()) formatCents(part.profit.costCents) else "—", small = true)
                ProfitCell(partColumns[4], part.profit)
            }
        }
        Text(
            "Η αγορά είναι με ΦΠΑ, το κέρδος χωρίς.",
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val partColumns = listOf(
    TableColumn("Όνομα", weight = 1f),
    TableColumn("Τεμ.", 30.dp, end = true),
    TableColumn("Αξία", 66.dp, end = true),
    TableColumn("Αγορά", 66.dp, end = true),
    TableColumn("Κέρδος", 66.dp, end = true),
)

@Composable
private fun CustomersTable(customers: List<TopCustomer>, modifier: Modifier) {
    Panel(modifier) {
        PanelTitle("Πελάτες που έδωσαν τα περισσότερα χρήματα")
        TableHeader(customerColumns)
        customers.forEach { customer ->
            TableRow(height = small) {
                TextCell(customerColumns[0], customer.name, small = true)
                TextCell(customerColumns[1], formatCents(customer.paidCents), small = true, bold = true)
                TextCell(customerColumns[2], formatCents(customer.creditCents), small = true)
            }
        }
        Text(
            "Μετράνε οι πληρωμές τους. Οι πωλήσεις με μετρητά ή κάρτα δεν κρατάνε όνομα πελάτη.",
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val customerColumns = listOf(
    TableColumn("Πελάτης", weight = 1f),
    TableColumn("Πλήρωσε", 100.dp, end = true),
    TableColumn("Αγόρασε επί πιστώσει", 150.dp, end = true),
)

@Composable
private fun BestOfDayTable(days: List<LocalDate>, bestOfDay: Map<LocalDate, SoldPart?>, modifier: Modifier) {
    Panel(modifier.heightIn(max = tableHeight)) {
        PanelTitle("Πρώτο σε πωλήσεις κάθε ημέρα")
        TableHeader(bestColumns)
        LazyColumn {
            items(days) { day ->
                val best = bestOfDay[day]
                TableRow(height = small) {
                    TextCell(bestColumns[0], formatDate(day), small = true)
                    TextCell(bestColumns[1], best?.name ?: "—", small = true)
                    TextCell(bestColumns[2], best?.quantity?.toString().orEmpty(), small = true)
                }
            }
        }
    }
}

private val bestColumns = listOf(TableColumn("Ημ/νία", 80.dp), TableColumn("Όνομα", weight = 1f), TableColumn("Τεμ.", 40.dp, end = true))

/** Red when we sold for less than we paid. */
@Composable
private fun RowScope.ProfitCell(column: TableColumn, profit: Profit) = TextCell(
    column,
    if (profit.costCents == 0L && profit.unknown.isNotEmpty()) "—" else formatCents(profit.profitCents),
    small = true,
    color = if (profit.profitCents < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
)
