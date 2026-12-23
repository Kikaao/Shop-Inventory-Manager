package gr.motobro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import gr.motobro.data.PaymentType
import gr.motobro.data.SaleItem
import gr.motobro.data.SaleWithItems

private val date = TableColumn("Ημ/νία", 130.dp)
private val customer = TableColumn("Πελάτης", weight = 1f)
private val payment = TableColumn("Τρόπος", 100.dp)
private val pieces = TableColumn("Είδη", 50.dp, end = true)
private val total = TableColumn("Σύνολο", 100.dp, end = true)
private val saleColumns = listOf(date, customer, payment, pieces, total)

@Composable
fun SalesScreen(vm: SalesViewModel) {
    vm.draft?.let { draft ->
        LaunchedEffect(Unit) { vm.loadParts() }
        NewSalePage(
            draft = draft,
            parts = vm.availableParts,
            customers = vm.customers,
            error = vm.saveError,
            onSave = vm::saveSale,
            onClose = vm::closeSale,
        )
        return
    }

    var cancellingId by remember { mutableStateOf<Long?>(null) }
    val shown = remember(vm.sales, vm.query, vm.period) {
        val q = normalizeForSearch(vm.query.trim())
        vm.sales.filter { it.sale.dateTime.toLocalDate() in vm.period && matchesSale(it, q) }
    }

    Column(Modifier.fillMaxSize()) {
        PageBar("Πωλήσεις") { MainButton("+ Νέα πώληση", vm::openNewSale, large = true, shortcut = FKey.F3) }

        when {
            vm.loading -> Loading()
            vm.sales.isEmpty() -> EmptyText("Δεν υπάρχουν πωλήσεις ακόμη. Πατήστε «Νέα πώληση».")
            else -> PageContent {
                Shortcut(Key.Escape, enabled = vm.query.isNotEmpty()) { vm.query = "" }
                Field(
                    vm.query, { vm.query = it },
                    Modifier.fillMaxWidth().searchKey(),
                    placeholder = "Γράψτε πελάτη, είδος ή σημείωση", large = true,
                    trailing = { KeyHint("F2") },
                )
                PeriodPicker(vm.period, onSelect = { vm.period = it })
                Text(
                    if (shown.isEmpty()) "Δεν βρέθηκαν πωλήσεις."
                    else "Πωλήσεις: ${shown.size}    Σύνολο: ${formatCents(shown.sumOf { it.sale.totalCents })}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (shown.isEmpty()) return@PageContent
                Panel(Modifier.fillMaxWidth()) {
                    val list = rememberLazyListState()
                    val marked = arrowRows(
                        remember { RowMark() }, shown.map { it.sale.id }, list,
                        onDelete = { cancellingId = it },
                        onOpen = vm::toggleExpand,
                    )
                    TableHeader(saleColumns)
                    LazyColumn(state = list) {
                        items(shown, key = { it.sale.id }) { sw ->
                            SaleRow(
                                sw,
                                expanded = vm.expandedSaleId == sw.sale.id,
                                marked = sw.sale.id == marked,
                                onClick = { vm.toggleExpand(sw.sale.id) },
                                onReturn = { item, pieces -> vm.returnItem(sw, item, pieces) },
                                onDelete = { cancellingId = sw.sale.id },
                            )
                        }
                    }
                }
            }
        }
    }

    cancellingId?.let { id ->
        MessagePopup(
            "Ακύρωση πώλησης;",
            "Τα είδη θα επιστρέψουν στο απόθεμα. Αν ήταν επί πιστώσει, θα αφαιρεθούν και από το τιμολόγιο του πελάτη.",
            onClose = { cancellingId = null },
        ) {
            PlainButton("Πίσω", { cancellingId = null })
            MainButton("Ακύρωση πώλησης", { vm.deleteSale(id); cancellingId = null })
        }
    }

    vm.returnError?.let {
        MessagePopup("Η επιστροφή δεν έγινε", it, onClose = { vm.returnError = null }) {
            MainButton("Εντάξει", { vm.returnError = null })
        }
    }
}

private fun matchesSale(sw: SaleWithItems, normalizedQuery: String): Boolean =
    matchesQuery("${sw.sale.customerName ?: ""} ${sw.sale.notes} ${sw.items.joinToString(" ") { it.partName }}", normalizedQuery)

@Composable
private fun SaleRow(
    sw: SaleWithItems,
    expanded: Boolean,
    marked: Boolean,
    onClick: () -> Unit,
    onReturn: (SaleItem, Int) -> Unit,
    onDelete: () -> Unit,
) {
    val s = sw.sale
    var returning by remember { mutableStateOf<SaleItem?>(null) }
    Column {
        TableRow(height = 42.dp, selected = expanded, marked = marked, onClick = onClick) {
            TextCell(date, formatDateTime(s.dateTime))
            TextCell(customer, s.customerName ?: "—")
            TextCell(
                payment,
                when (s.paymentType) {
                    PaymentType.CASH -> "Μετρητά"
                    PaymentType.CARD -> "Κάρτα"
                    PaymentType.CREDIT -> "Πίστωση"
                },
            )
            TextCell(pieces, "${sw.items.sumOf { it.quantity }}")
            TextCell(total, formatCents(s.totalCents), bold = true)
        }
        if (expanded) {
            Column(
                // The items start under the customer's column.
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 154.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                sw.items.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("${item.quantity} × ${item.partName}", Modifier.weight(1f))
                        if (item.quantity > 1) {
                            Text(
                                "${formatCents(item.unitPriceCents)} το ένα",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.discountCents > 0) {
                            Text(
                                "έκπτωση ${formatCents(item.discountCents)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(formatCents(item.lineTotalCents))
                        PlainButton("Επιστροφή", { returning = item }, small = true)
                    }
                }
                if (s.notes.isNotBlank()) {
                    Text("Σημείωση: ${s.notes}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                PlainButton("Ακύρωση πώλησης (επιστροφή στο απόθεμα)", onDelete, danger = true, small = true)
            }
            HorizontalDivider()
        }
    }

    returning?.let { item ->
        ReturnDialog(
            item,
            isLastItem = sw.items.size == 1,
            onConfirm = { pieces -> returning = null; onReturn(item, pieces) },
            onDismiss = { returning = null },
        )
    }
}

@Composable
private fun ReturnDialog(item: SaleItem, isLastItem: Boolean, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("1") }
    val pieces = text.trim().toIntOrNull()?.takeIf { it in 1..item.quantity }
    Popup(
        "Επιστροφή είδους",
        onDismiss,
        closeOnClickOutside = true,
        actions = {
            PlainButton("Άκυρο", onDismiss)
            MainButton("Επιστροφή", { pieces?.let(onConfirm) }, enabled = pieces != null)
        },
    ) {
        Text("${item.partName} — πουλήθηκαν ${item.quantity}.")
        Field(text, { text = it }, Modifier.width(160.dp), label = "Πόσα επιστρέφονται;")
        when {
            pieces == null -> ErrorText("Γράψτε αριθμό από 1 έως ${item.quantity}.")
            isLastItem && pieces == item.quantity ->
                Text("Αξία ${formatCents(item.lineTotalCents)}. Δεν μένει άλλο είδος, οπότε η πώληση θα ακυρωθεί.")
            else ->
                Text("Αξία ${formatCents(item.lineTotalCents - item.afterReturn(pieces).lineTotalCents)}. Θα αφαιρεθεί από την πώληση και το είδος θα γυρίσει στο απόθεμα.")
        }
    }
}
