package gr.motobro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import gr.motobro.data.Expenses
import gr.motobro.data.Profit
import gr.motobro.data.SoldPart
import gr.motobro.data.SupplierMoney
import gr.motobro.data.TopCustomer
import gr.motobro.data.Totals
import gr.motobro.data.expensesByDay
import gr.motobro.data.expensesBySupplier
import gr.motobro.data.mostSold
import gr.motobro.data.profitOf
import gr.motobro.data.salesVat
import gr.motobro.data.topCustomers
import gr.motobro.data.totalsByDay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs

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
    val soldVat = remember(sales) { salesVat(sales.flatMap { it.items }) }
    val parts = remember(sales, vm.costs) { mostSold(sales.flatMap { it.items }, vm.costs, SHOWN_PARTS) }
    val customers = remember(sales, payments, vm.customerNames) {
        topCustomers(sales.map { it.sale }, payments, vm.customerNames, SHOWN_TOP_CUSTOMERS)
    }
    val supplierMoney = remember(vm.supplierMoney, vm.period) { vm.supplierMoney.filter { it.date in vm.period } }
    val shopExpenses = supplierMoney.sumOf { it.expenseCents }
    val vatToPay = soldVat - supplierMoney.sumOf { it.vatCents }
    var explainProfit by remember { mutableStateOf(false) }
    var explainVat by remember { mutableStateOf(false) }
    val total = days.fold(Totals()) { sum, (_, day) -> sum + day }

    if (explainProfit) ProfitDialog(total.sales, profit, shopExpenses, onClose = { explainProfit = false })
    if (explainVat) VatDialog(soldVat, supplierMoney, onClose = { explainVat = false })

    Column(Modifier.fillMaxSize()) {
        PageBar("Ανάλυση")
        if (vm.loading) {
            Loading()
            return@Column
        }

        val list = rememberLazyListState()
        ArrowScroll(list)
        Shortcut(Key.DirectionRight) { AnalysisTab.entries.getOrNull(vm.tab.ordinal + 1)?.let { vm.tab = it } }
        Shortcut(Key.DirectionLeft) { AnalysisTab.entries.getOrNull(vm.tab.ordinal - 1)?.let { vm.tab = it } }
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { PeriodPicker(vm.period, onSelect = { vm.period = it }) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TotalCard("Μπήκαν", total.moneyIn, "Μετρητά, κάρτα και\nπληρωμές πελατών")
                    TotalCard("Έξοδα", supplierMoney.sumOf { it.paidCents }, "Όσα πληρώθηκαν\nσε προμηθευτές")
                    TotalCard("Επί πιστώσει", total.creditSales, "Όσα πουλήθηκαν με\nπίστωση σε πελάτες")
                    TotalCard(
                        if (vatToPay < 0) "ΦΠΑ υπέρ σας" else "ΦΠΑ για πληρωμή",
                        abs(vatToPay),
                        if (vatToPay < 0) "Σας το χρωστάει το κράτος" else "Το χρωστάτε στο κράτος",
                        onExplain = { explainVat = true },
                    )
                    TotalCard("Κέρδος", profit.profitCents - shopExpenses, "Μετά τα έξοδα μαγαζιού", onExplain = { explainProfit = true })
                }
            }
            if (profit.unknown.isNotEmpty()) {
                item {
                    Text(
                        "Κάποια ανταλλακτικά (${profit.unknown.size}) δεν μετράνε στο κέρδος, γιατί δεν έχουν τιμή αγοράς. Δείτε τα στα «${AnalysisTab.PARTS.label}».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (days.isEmpty()) {
                item {
                    Text(
                        "Δεν υπάρχουν πωλήσεις ή πληρωμές πελατών σε αυτό το διάστημα.",
                        Modifier.padding(vertical = 24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // For one day the cards already say it all.
            if (days.size > 1) item { DaysChart(days) }

            if (days.isNotEmpty() || supplierMoney.isNotEmpty()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        AnalysisTab.entries.forEach { PlainButton(it.label, { vm.tab = it }, selected = it == vm.tab) }
                        KeyHint("← →")
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        when (vm.tab) {
                            AnalysisTab.DAYS -> {
                                if (days.size > 1) DaysTable(days, profitByDay, Modifier.weight(1.7f))
                                MoneyInTable(total, sales.size, Modifier.weight(1f))
                            }
                            AnalysisTab.EXPENSES ->
                                if (supplierMoney.isNotEmpty()) {
                                    ExpensesTable("Έξοδα ανά προμηθευτή", "Προμηθευτής", suppliersWithTotal(supplierMoney), Modifier.weight(1.25f))
                                    ExpensesTable("Έξοδα ανά ημέρα", "Ημ/νία", expensesByDay(supplierMoney).map { (it, sum) -> formatDate(it) to sum }, Modifier.weight(1f))
                                } else NothingText("Δεν υπάρχουν έξοδα σε αυτό το διάστημα.")
                            AnalysisTab.PARTS -> {
                                if (parts.isNotEmpty()) PartsTable(parts, profit.unknown, Modifier.weight(1.25f)) else NothingText("Δεν υπάρχουν πωλήσεις σε αυτό το διάστημα.")
                                if (days.size > 1) BestOfDayTable(days.map { it.first }, bestOfDay, Modifier.weight(1f))
                            }
                            AnalysisTab.CUSTOMERS ->
                                if (customers.isNotEmpty()) CustomersTable(customers, Modifier.weight(1f)) else NothingText("Κανένας πελάτης δεν πλήρωσε σε αυτό το διάστημα.")
                        }
                    }
                }
            }
        }
    }
}

/** The steps from the sales to the profit, as it can't be found from the other numbers of the page. */
@Composable
private fun ProfitDialog(salesCents: Long, profit: Profit, shopExpenses: Long, onClose: () -> Unit) {
    Popup(
        "Πώς βγαίνει το κέρδος",
        onClose,
        closeOnClickOutside = true,
        actions = { MainButton("Εντάξει", onClose) },
    ) {
        val notCounted = salesCents - profit.soldCents
        ProfitStep("Πωλήσεις, και με πίστωση", formatCents(salesCents))
        if (notCounted != 0L) ProfitStep("Ανταλλακτικά χωρίς τιμή αγοράς", "− " + formatCents(notCounted))
        ProfitStep("ΦΠΑ", "− " + formatCents(profit.soldCents - profit.soldNetCents))
        ProfitStep("Τι κόστισαν, χωρίς ΦΠΑ", "− " + formatCents(profit.soldNetCents - profit.profitCents))
        ProfitStep("Έξοδα μαγαζιού, χωρίς ΦΠΑ", "− " + formatCents(shopExpenses))
        HorizontalDivider()
        ProfitStep("Κέρδος", formatCents(profit.profitCents - shopExpenses), bold = true)
        Text(
            "Το κόστος μετράει όταν πουληθεί το ανταλλακτικό, όχι όταν πληρωθεί ο προμηθευτής. " +
                "Τα έξοδα μαγαζιού (ΔΕΗ, νερό, ενοίκιο) μετράνε την ημέρα του τιμολογίου τους, όσα έχουν γραφτεί στους Προμηθευτές.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The VAT of what was sold minus the VAT of what was bought in the same days. */
@Composable
private fun VatDialog(soldVat: Long, supplierMoney: List<SupplierMoney>, onClose: () -> Unit) {
    val (expenses, parts) = supplierMoney.partition { it.supplier.isExpense }
    val toPay = soldVat - supplierMoney.sumOf { it.vatCents }
    Popup(
        "Πώς βγαίνει το ΦΠΑ",
        onClose,
        closeOnClickOutside = true,
        actions = { MainButton("Εντάξει", onClose) },
    ) {
        ProfitStep("ΦΠΑ από πωλήσεις", formatCents(soldVat))
        ProfitStep("ΦΠΑ από αγορές ανταλλακτικών", "− " + formatCents(parts.sumOf { it.vatCents }))
        ProfitStep("ΦΠΑ από έξοδα μαγαζιού", "− " + formatCents(expenses.sumOf { it.vatCents }))
        HorizontalDivider()
        ProfitStep(if (toPay < 0) "Σας χρωστάει το κράτος" else "Για πληρωμή στο κράτος", formatCents(abs(toPay)), bold = true)
        Text(
            "Κάθε τιμολόγιο μετράει στην ημερομηνία του, ακόμη κι αν δεν έχει πληρωθεί. Όσα γράφτηκαν χωρίς «Προσθήκη ΦΠΑ» μετράνε με 0. " +
                "Το ποσό είναι ενδεικτικό, το τελικό το βγάζει ο λογιστής.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProfitStep(label: String, amount: String, bold: Boolean = false) {
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), fontWeight = weight)
        Text(amount, fontWeight = weight)
    }
}

/** onExplain adds a link that shows how the number is calculated. */
@Composable
private fun RowScope.TotalCard(label: String, cents: Long, details: String, onExplain: (() -> Unit)? = null) {
    Panel(Modifier.weight(1f)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatCents(cents), style = MaterialTheme.typography.titleLarge, maxLines = 1)
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            onExplain?.let {
                Text("Πώς βγαίνει;", Modifier.focusRing().clickable(onClick = it), style = MaterialTheme.typography.bodySmall, textDecoration = TextDecoration.Underline)
            }
        }
    }
}

@Composable
private fun RowScope.NothingText(text: String) =
    Text(text, Modifier.weight(1f).padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Where the money came from. */
@Composable
private fun MoneyInTable(total: Totals, saleCount: Int, modifier: Modifier) {
    Panel(modifier) {
        PanelTitle("Από πού ήρθαν τα χρήματα")
        TableHeader(moneyColumns, gap = 6.dp)
        MoneyInRow("Μετρητά", total.cashSales, total.cashPayments, total.cashIn)
        MoneyInRow("Κάρτα", total.cardSales, total.cardPayments, total.cardIn)
        MoneyInRow("Σύνολο", total.cashSales + total.cardSales, total.cashPayments + total.cardPayments, total.moneyIn)
        Text(
            "Πουλήθηκαν συνολικά ${formatCents(total.sales)} (πλήθος: $saleCount). Από αυτά ${formatCents(total.creditSales)} " +
                "είναι επί πιστώσει και μπαίνουν στα χρήματα όταν πληρωθούν.",
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MoneyInRow(label: String, sales: Long, payments: Long, sum: Long) = TableRow(height = small, gap = 6.dp) {
    TextCell(moneyColumns[0], label, small = true)
    TextCell(moneyColumns[1], formatCents(sales), small = true)
    TextCell(moneyColumns[2], formatCents(payments), small = true)
    TextCell(moneyColumns[3], formatCents(sum), small = true, bold = true)
}

private val moneyColumns = listOf(
    TableColumn("", 58.dp),
    TableColumn("Πωλήσεις", weight = 1f, end = true),
    TableColumn("Πληρωμές", weight = 1f, end = true),
    TableColumn("Σύνολο", weight = 1f, end = true),
)

/** Cash and card of each day, one on top of the other. */
@Composable
private fun DaysChart(days: List<Pair<LocalDate, Totals>>) {
    val shown = days.take(SHOWN_BARS).reversed()
    val max = shown.maxOf { it.second.moneyIn }.coerceAtLeast(1)
    val sameMonth = shown.map { YearMonth.from(it.first) }.distinct().size == 1
    val cashBar = MaterialTheme.colorScheme.primary
    val cardBar = LocalExtraColors.current.strong
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "Χρήματα που μπήκαν ανά ημέρα" + (if (days.size > SHOWN_BARS) " (οι $SHOWN_BARS τελευταίες)" else ""),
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
    TableColumn("Μπήκαν", weight = 1f, end = true),
    TableColumn("Πίστωση", weight = 1f, end = true),
    TableColumn("Πωλήσεις", weight = 1f, end = true),
    // Without the shop expenses, a rent would make one day look very bad.
    TableColumn("Μικτό κέρδος", weight = 1.2f, end = true),
)

private fun suppliersWithTotal(money: List<SupplierMoney>): List<Pair<String, Expenses>> =
    expensesBySupplier(money).map { (supplier, sum) -> supplier.name to sum } +
        ("Σύνολο" to Expenses(money.sumOf { it.boughtCents }, money.sumOf { it.paidCents }))

/** Paid is the money that really left, bought is what the invoices of the same days ask for. */
@Composable
private fun ExpensesTable(title: String, first: String, rows: List<Pair<String, Expenses>>, modifier: Modifier) {
    val columns = listOf(
        TableColumn(first, weight = 1f),
        TableColumn("Αγορές", 90.dp, end = true),
        TableColumn("Πλήρωσα", 90.dp, end = true),
    )
    Panel(modifier.heightIn(max = tableHeight)) {
        PanelTitle(title)
        TableHeader(columns)
        LazyColumn {
            items(rows) { (label, sum) ->
                TableRow(height = small) {
                    TextCell(columns[0], label, small = true)
                    TextCell(columns[1], formatCents(sum.boughtCents), small = true)
                    TextCell(columns[2], formatCents(sum.paidCents), small = true, bold = true)
                }
            }
        }
    }
}

@Composable
private fun PartsTable(parts: List<SoldPart>, unknown: Set<String>, modifier: Modifier) {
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
        if (unknown.isNotEmpty()) {
            Text(
                "Δεν μετράνε στο κέρδος, γιατί δεν έχουν τιμή αγοράς: ${unknown.sorted().joinToString(", ")}.",
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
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
