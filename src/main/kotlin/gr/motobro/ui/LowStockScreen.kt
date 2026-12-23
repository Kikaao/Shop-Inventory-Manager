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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import gr.motobro.data.Part
import gr.motobro.data.PartOffer
import gr.motobro.data.PartWithFitments
import gr.motobro.data.sortedByName

private val tick = TableColumn("", 28.dp)
private val name = TableColumn("Ανταλλακτικό", weight = 1f)
private val sku = TableColumn("Κωδικός", 118.dp)
private val supplierCode = TableColumn("Κωδ. προμηθευτή", 110.dp)
private val stock = TableColumn("Απόθεμα", 64.dp, center = true)
private val limit = TableColumn("Όριο", 44.dp, end = true)
private val order = TableColumn("Παραγγελία", 80.dp, end = true)
private val price = TableColumn("Αγορά με ΦΠΑ", 96.dp, end = true)
private val shelf = TableColumn("Ράφι", 60.dp, center = true)
private val columns = listOf(tick, name, sku, supplierCode, stock, limit, order, price, shelf)

@Composable
fun LowStockScreen(vm: PartsViewModel, onEditPart: (PartWithFitments) -> Unit, onNewInvoice: (Long, List<Part>) -> Unit) {
    // A supplier's name or phone may have changed on their own page.
    LaunchedEffect(Unit) { vm.refresh() }

    val items = vm.lowStockParts
    // Bought from more than one supplier, so the owner says who to call.
    val (toPick, ready) = items.partition { vm.offerFor(it.part) == null && vm.offersByPart[it.part.id].orEmpty().size > 1 }
    // One list for each phone call. The parts without a supplier go last.
    val bySupplier = ready.groupBy { vm.offerFor(it.part)?.supplier }
    val suppliers = bySupplier.keys.filterNotNull().sortedByName { it.name } +
        bySupplier.keys.filter { it == null }
    val ticked = vm.tickedParts
    val tickedIds = ticked.map { it.id }.toSet()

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
            Panel(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                val list = rememberLazyListState()
                val readyRows = suppliers.flatMap { supplier -> bySupplier.getValue(supplier).map { it.part.id } }
                val allRows = (if (toPick.isEmpty()) emptyList() else listOf("pick") + toPick.map { it.part.id }) +
                    suppliers.flatMap { supplier -> listOf("supplier-${supplier?.id}") + bySupplier.getValue(supplier).map { it.part.id } }
                val marked = arrowRows(
                    remember { RowMark() }, readyRows, list, allRows,
                    onTick = { id ->
                        val supplier = vm.offerFor(ready.first { it.part.id == id }.part)?.supplier
                        if (supplier != null) vm.tick(supplier.id, listOf(id), on = id !in tickedIds)
                    },
                ) { id ->
                    onEditPart(ready.first { it.part.id == id })
                }
                TableHeader(columns)
                LazyColumn(state = list) {
                    if (toPick.isNotEmpty()) {
                        item(key = "pick") { GroupRow("Διαλέξτε προμηθευτή") }
                        items(toPick, key = { it.part.id }) { pw ->
                            PickRow(pw, vm.offersByPart.getValue(pw.part.id), onPick = { vm.pickSupplier(pw.part.id, it) })
                        }
                    }
                    suppliers.forEach { supplier ->
                        val ownIds = bySupplier.getValue(supplier).map { it.part.id }
                        item(key = "supplier-${supplier?.id}") {
                            if (supplier == null) {
                                GroupRow("Χωρίς προμηθευτή")
                            } else {
                                val count = ownIds.count { it in tickedIds }
                                GroupRow(
                                    supplier.name,
                                    supplier.phone,
                                    ticked = if (count == 0) ToggleableState.Off else if (count == ownIds.size) ToggleableState.On else ToggleableState.Indeterminate,
                                    onTick = { vm.tick(supplier.id, ownIds, on = count < ownIds.size) },
                                )
                            }
                        }
                        items(bySupplier.getValue(supplier), key = { it.part.id }) { pw ->
                            val severalSuppliers = vm.offersByPart[pw.part.id].orEmpty().size > 1
                            LowStockRow(
                                pw,
                                vm.offerFor(pw.part),
                                ticked = pw.part.id in tickedIds,
                                marked = pw.part.id == marked,
                                onTick = supplier?.let { { vm.tick(it.id, listOf(pw.part.id), on = pw.part.id !in tickedIds) } },
                                onClick = { onEditPart(pw) },
                                onChange = if (severalSuppliers) ({ vm.unpickSupplier(pw.part.id) }) else null,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End),
            ) {
                val supplier = suppliers.firstOrNull { it != null && it.id == vm.tickedSupplier }
                if (ticked.isNotEmpty() && supplier != null) {
                    Text(
                        "${supplier.name}  ·  " + (if (ticked.size == 1) "1 είδος" else "${ticked.size} είδη"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MainButton("Νέο τιμολόγιο", { supplier?.let { onNewInvoice(it.id, ticked) } }, enabled = ticked.isNotEmpty(), large = true, shortcut = FKey.F4)
            }
        }
    }
}

/** One button for each supplier, with the price to compare. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickRow(pw: PartWithFitments, offers: List<PartOffer>, onPick: (Long) -> Unit) {
    TableRow {
        TickBox(null, "", onClick = {})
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
private fun LowStockRow(
    pw: PartWithFitments,
    offer: PartOffer?,
    ticked: Boolean,
    marked: Boolean,
    onTick: (() -> Unit)?, // null without a supplier, as an invoice needs one
    onClick: () -> Unit,
    onChange: (() -> Unit)?,
) {
    val p = pw.part
    TableRow(height = 40.dp, marked = marked, onClick = onClick) {
        TickBox(if (onTick == null) null else ToggleableState(ticked), p.name, onClick = { onTick?.invoke() })
        Cell(name) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(p.name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold)
                onChange?.let {
                    Text(
                        "Άλλος προμηθευτής",
                        Modifier.focusRing().clickable(onClick = it),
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
