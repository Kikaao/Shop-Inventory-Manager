package gr.motobro.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import gr.motobro.data.PartWithFitments
import gr.motobro.data.Supplier
import gr.motobro.data.sortedByName

@Composable
fun LowStockScreen(vm: PartsViewModel, onEditPart: (PartWithFitments) -> Unit) {
    // A supplier's name or phone may have changed on their own page.
    LaunchedEffect(Unit) { vm.refresh() }

    val items = vm.lowStockParts
    // One list for each phone call. The parts without a supplier go last.
    val bySupplier = items.groupBy { vm.supplierByPart[it.part.id] }
    val suppliers = bySupplier.keys.filterNotNull().sortedByName { it.name } +
        bySupplier.keys.filter { it == null }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Χαμηλό απόθεμα", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                items.isEmpty() -> "Όλα τα ανταλλακτικά είναι πάνω από το όριό τους."
                items.size == 1 -> "1 ανταλλακτικό χρειάζεται παραγγελία."
                else -> "${items.size} ανταλλακτικά χρειάζονται παραγγελία."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Δεν χρειάζεται καμία παραγγελία αυτή τη στιγμή.",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            HeaderCell("Κωδικός", 2f)
            HeaderCell("Όνομα", 4f)
            HeaderCell("Απόθεμα", 1.2f)
            HeaderCell("Όριο", 1.2f)
            HeaderCell("Παραγγελία", 1.4f)
            HeaderCell("Θέση", 1.5f)
        }
        HorizontalDivider()

        LazyColumn {
            suppliers.forEach { supplier ->
                item(key = "supplier-${supplier?.id}") { SupplierTitle(supplier) }
                items(bySupplier.getValue(supplier), key = { it.part.id }) { pw ->
                    LowStockRow(pw, onClick = { onEditPart(pw) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun SupplierTitle(supplier: Supplier?) {
    Text(
        when {
            supplier == null -> "Χωρίς προμηθευτή"
            supplier.phone.isBlank() -> supplier.name
            else -> "${supplier.name}  ·  ${supplier.phone}"
        },
        Modifier.padding(start = 12.dp, top = 20.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun LowStockRow(pw: PartWithFitments, onClick: () -> Unit) {
    val p = pw.part
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(p.sku, Modifier.weight(2f), style = MaterialTheme.typography.bodyMedium)
        Text(p.name, Modifier.weight(4f), style = MaterialTheme.typography.bodyMedium)
        Text(
            "${p.quantity}",
            Modifier.weight(1.2f),
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold,
        )
        Text("${p.lowStockThreshold}", Modifier.weight(1.2f))
        Text("${p.orderQuantity}", Modifier.weight(1.4f), fontWeight = FontWeight.Bold)
        Text(p.shelfLocation, Modifier.weight(1.5f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
