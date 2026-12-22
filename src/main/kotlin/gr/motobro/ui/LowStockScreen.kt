package gr.motobro.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import gr.motobro.data.PartOffer
import gr.motobro.data.PartWithFitments
import gr.motobro.data.sortedByName

private val name = TableColumn("Ανταλλακτικό", weight = 1f)
private val sku = TableColumn("Κωδικός", 118.dp)
private val supplierCode = TableColumn("Κωδ. προμηθευτή", 110.dp)
private val stock = TableColumn("Απόθεμα", 64.dp, center = true)
private val limit = TableColumn("Όριο", 44.dp, end = true)
private val order = TableColumn("Παραγγελία", 80.dp, end = true)
private val price = TableColumn("Αγορά με ΦΠΑ", 96.dp, end = true)
private val shelf = TableColumn("Ράφι", 60.dp, center = true)
private val columns = listOf(name, sku, supplierCode, stock, limit, order, price, shelf)

@Composable
fun LowStockScreen(vm: PartsViewModel, onEditPart: (PartWithFitments) -> Unit) {
    // A supplier's name or phone may have changed on their own page.
    LaunchedEffect(Unit) { vm.refresh() }

    val items = vm.lowStockParts
    // Bought from more than one supplier, so the owner says who to call.
    val (toPick, ready) = items.partition { vm.offerFor(it.part.id) == null && vm.offersByPart[it.part.id].orEmpty().size > 1 }
    // One list for each phone call. The parts without a supplier go last.
    val bySupplier = ready.groupBy { vm.offerFor(it.part.id)?.supplier }
    val suppliers = bySupplier.keys.filterNotNull().sortedByName { it.name } +
        bySupplier.keys.filter { it == null }

    Column(Modifier.fillMaxSize()) {
        PageBar(
            "Χαμηλό στοκ",
            when {
                items.isEmpty() -> "Όλα τα ανταλλακτικά είναι πάνω από το όριό τους"
                items.size == 1 -> "1 ανταλλακτικό χρειάζεται παραγγελία"
                else -> "${items.size} ανταλλακτικά χρειάζονται παραγγελία"
            },
        )
        if (items.isEmpty()) {
            EmptyText("Δεν χρειάζεται καμία παραγγελία αυτή τη στιγμή.")
            return@Column
        }

        PageContent {
            Panel(Modifier.fillMaxWidth()) {
                TableHeader(columns)
                LazyColumn {
                    if (toPick.isNotEmpty()) {
                        item(key = "pick") { GroupRow("Διαλέξτε προμηθευτή") }
                        items(toPick, key = { it.part.id }) { pw ->
                            PickRow(pw, vm.offersByPart.getValue(pw.part.id), onPick = { vm.pickSupplier(pw.part.id, it) })
                        }
                    }
                    suppliers.forEach { supplier ->
                        item(key = "supplier-${supplier?.id}") { GroupRow(supplier?.name ?: "Χωρίς προμηθευτή", supplier?.phone.orEmpty()) }
                        items(bySupplier.getValue(supplier), key = { it.part.id }) { pw ->
                            val severalSuppliers = vm.offersByPart[pw.part.id].orEmpty().size > 1
                            LowStockRow(
                                pw,
                                vm.offerFor(pw.part.id),
                                onClick = { onEditPart(pw) },
                                onChange = if (severalSuppliers) ({ vm.unpickSupplier(pw.part.id) }) else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One button for each supplier, with the price to compare. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickRow(pw: PartWithFitments, offers: List<PartOffer>, onPick: (Long) -> Unit) {
    TableRow {
        Text("${pw.part.sku}  ·  ${pw.part.name}  ·  παραγγελία ${pw.part.orderQuantity}", Modifier.weight(1f))
        FlowRow(
            Modifier.weight(1.2f),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            offers.forEach { offer ->
                PlainButton("${offer.supplier.name}  ·  ${priceText(offer)}", { onPick(offer.supplier.id) }, small = true)
            }
        }
    }
}

private fun priceText(offer: PartOffer): String = if (offer.priceCents == 0L) "—" else formatCents(offer.priceCents)

@Composable
private fun LowStockRow(pw: PartWithFitments, offer: PartOffer?, onClick: () -> Unit, onChange: (() -> Unit)?) {
    val p = pw.part
    TableRow(height = 40.dp, onClick = onClick) {
        Cell(name) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(p.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold)
                onChange?.let {
                    Text(
                        "Άλλος προμηθευτής",
                        Modifier.clickable(onClick = it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = TextDecoration.Underline,
                    )
                }
            }
        }
        TextCell(sku, p.sku, quiet = true)
        TextCell(supplierCode, offer?.code.orEmpty(), bold = true)
        Cell(stock) { StockBadge(p.quantity, low = true) }
        TextCell(limit, "${p.lowStockThreshold}")
        TextCell(order, "${p.orderQuantity}", bold = true)
        TextCell(price, offer?.let(::priceText) ?: "—")
        Cell(shelf) { ShelfLabel(p.shelfLocation) }
    }
}
