package gr.motobruda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import gr.motobruda.data.Totals
import gr.motobruda.data.mostSold
import gr.motobruda.data.totalsByDay

private const val SHOWN_PARTS = 10

@Composable
fun AnalysisScreen(vm: AnalysisViewModel) {
    LaunchedEffect(Unit) { vm.refresh() }

    val sales = remember(vm.sales, vm.period) { vm.sales.filter { it.sale.dateTime.toLocalDate() in vm.period } }
    val days = remember(sales, vm.payments, vm.period) {
        totalsByDay(sales.map { it.sale }, vm.payments.filter { it.date in vm.period })
    }
    val parts = remember(sales) { mostSold(sales.flatMap { it.items }, SHOWN_PARTS) }
    val total = days.fold(Totals()) { sum, (_, day) -> sum + day }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Ανάλυση", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        PeriodPicker(vm.period, onSelect = { vm.period = it })
        Spacer(Modifier.height(12.dp))

        if (vm.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }

        LazyColumn {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TotalCard("Εισπράξεις", total.moneyIn, "Μετρητά και κάρτα μαζί")
                    TotalCard("Μετρητά", total.cashIn, "Πωλήσεις ${formatCents(total.cashSales)}\nΠληρωμές πελατών ${formatCents(total.cashPayments)}")
                    TotalCard("Κάρτα", total.cardIn, "Πωλήσεις ${formatCents(total.cardSales)}\nΠληρωμές πελατών ${formatCents(total.cardPayments)}")
                    TotalCard("Πωλήσεις", total.sales, "Πλήθος: ${sales.size}\nΕπί πιστώσει ${formatCents(total.creditSales)}")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Οι πληρωμές προς προμηθευτές δεν αφαιρούνται από τα μετρητά.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            if (days.size > 1) {
                item {
                    TableTitle("Ανά ημέρα")
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        HeaderCell("Ημ/νία", 1.2f)
                        HeaderCell("Μετρητά", 1.2f)
                        HeaderCell("Κάρτα", 1.2f)
                        HeaderCell("Εισπράξεις", 1.2f)
                        HeaderCell("Επί πιστώσει", 1.2f)
                        HeaderCell("Πωλήσεις", 1.2f)
                    }
                    HorizontalDivider()
                }
                items(days) { (day, totals) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(formatDate(day), Modifier.weight(1.2f))
                        Text(formatCents(totals.cashIn), Modifier.weight(1.2f))
                        Text(formatCents(totals.cardIn), Modifier.weight(1.2f))
                        Text(formatCents(totals.moneyIn), Modifier.weight(1.2f), fontWeight = FontWeight.Bold)
                        Text(formatCents(totals.creditSales), Modifier.weight(1.2f))
                        Text(formatCents(totals.sales), Modifier.weight(1.2f))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            if (parts.isNotEmpty()) {
                item {
                    TableTitle("Πρώτα σε πωλήσεις")
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        HeaderCell("Όνομα", 4f)
                        HeaderCell("Τεμ.", 1f)
                        HeaderCell("Αξία", 1.5f)
                    }
                    HorizontalDivider()
                }
                items(parts) { part ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(part.name, Modifier.weight(4f))
                        Text("${part.quantity}", Modifier.weight(1f))
                        Text(formatCents(part.totalCents), Modifier.weight(1.5f))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun RowScope.TotalCard(label: String, cents: Long, details: String) {
    Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.medium, tonalElevation = 4.dp) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(formatCents(cents), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2)
        }
    }
}

@Composable
private fun TableTitle(text: String) {
    Text(text, Modifier.padding(top = 24.dp), style = MaterialTheme.typography.titleMedium)
}
