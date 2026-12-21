package gr.motobruda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import gr.motobruda.data.CustomerWithBalance
import gr.motobruda.data.PartWithFitments
import gr.motobruda.data.PaymentType
import gr.motobruda.data.SaleInput
import gr.motobruda.data.SaleItem
import gr.motobruda.data.SaleLineInput
import gr.motobruda.data.SaleWithItems
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun SalesScreen(vm: SalesViewModel) {
    val shown = remember(vm.sales, vm.query, vm.period) {
        val q = normalizeForSearch(vm.query.trim())
        vm.sales.filter { it.sale.dateTime.toLocalDate() in vm.period && matchesSale(it, q) }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Πωλήσεις", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Button(onClick = vm::openNewSale) { Text("+ Νέα πώληση") }
        }
        Spacer(Modifier.height(16.dp))

        when {
            vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            vm.sales.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Δεν υπάρχουν πωλήσεις ακόμη. Πατήστε «Νέα πώληση».", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> {
                OutlinedTextField(
                    vm.query, { vm.query = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("Αναζήτηση: πελάτης, είδος ή σημείωση") }, singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                PeriodPicker(vm.period, onSelect = { vm.period = it })
                Spacer(Modifier.height(4.dp))
                Text(
                    if (shown.isEmpty()) "Δεν βρέθηκαν πωλήσεις."
                    else "Πωλήσεις: ${shown.size}  ·  Σύνολο: ${formatCents(shown.sumOf { it.sale.totalCents })}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    HeaderCell("Ημ/νία", 2.5f)
                    HeaderCell("Πελάτης / Τρόπος", 3f)
                    HeaderCell("Είδη", 1f)
                    HeaderCell("Σύνολο", 1.5f)
                    HeaderCell("", 0.6f)
                }
                HorizontalDivider()
                LazyColumn {
                    items(shown, key = { it.sale.id }) { sw ->
                        SaleRow(
                            sw,
                            expanded = vm.expandedSaleId == sw.sale.id,
                            onClick = { vm.toggleExpand(sw.sale.id) },
                            onReturn = { item, pieces -> vm.returnItem(sw, item, pieces) },
                            onDelete = { vm.deleteSale(sw.sale.id) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }

    if (vm.dialogOpen) {
        NewSaleDialog(
            parts = vm.availableParts,
            customers = vm.customers,
            error = vm.saveError,
            onHasItems = { vm.saleHasItems = it },
            onSave = vm::saveSale,
            onClose = vm::closeSaleDialog,
        )
    }
    vm.returnError?.let {
        AlertDialog(
            onDismissRequest = { vm.returnError = null },
            title = { Text("Η επιστροφή δεν έγινε") },
            text = { Text(it) },
            confirmButton = { Button(onClick = { vm.returnError = null }) { Text("Εντάξει") } },
        )
    }
}

private fun matchesSale(sw: SaleWithItems, normalizedQuery: String): Boolean =
    matchesQuery("${sw.sale.customerName ?: ""} ${sw.sale.notes} ${sw.items.joinToString(" ") { it.partName }}", normalizedQuery)

@Composable
private fun SaleRow(
    sw: SaleWithItems,
    expanded: Boolean,
    onClick: () -> Unit,
    onReturn: (SaleItem, Int) -> Unit,
    onDelete: () -> Unit,
) {
    val s = sw.sale
    var confirmDelete by remember { mutableStateOf(false) }
    var returning by remember { mutableStateOf<SaleItem?>(null) }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(formatDateTime(s.dateTime), Modifier.weight(2.5f), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.weight(3f), verticalAlignment = Alignment.CenterVertically) {
                if (s.paymentType == PaymentType.CREDIT) {
                    Text(s.customerName ?: "—", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(6.dp))
                    AssistChip(onClick = {}, label = { Text("Πίστωση") })
                } else {
                    Text(if (s.paymentType == PaymentType.CARD) "Κάρτα" else "Μετρητά", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("${sw.items.sumOf { it.quantity }}", Modifier.weight(1f))
            Text(formatCents(s.totalCents), Modifier.weight(1.5f), fontWeight = FontWeight.Bold)
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.weight(0.6f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(horizontal = 24.dp, vertical = 12.dp)) {
                sw.items.forEach { item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.quantity} × ${item.partName}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("${formatCents(item.unitPriceCents)}  →  ${formatCents(item.lineTotalCents)}", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { returning = item }) { Text("Επιστροφή") }
                    }
                }
                if (s.notes.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Σημείωση: ${s.notes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Ακύρωση πώλησης (επιστροφή στο απόθεμα)", color = MaterialTheme.colorScheme.error)
                }
            }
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

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Ακύρωση πώλησης;") },
            text = { Text("Τα είδη θα επιστρέψουν στο απόθεμα. Αν ήταν επί πιστώσει, θα αφαιρεθούν και από το τιμολόγιο του πελάτη.") },
            confirmButton = { Button(onClick = { onDelete(); confirmDelete = false }) { Text("Ακύρωση πώλησης") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Πίσω") } },
        )
    }
}

@Composable
private fun ReturnDialog(item: SaleItem, isLastItem: Boolean, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("1") }
    val pieces = text.trim().toIntOrNull()?.takeIf { it in 1..item.quantity }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Επιστροφή είδους") },
        text = {
            Column {
                Text("${item.partName} — πουλήθηκαν ${item.quantity}.")
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(text, { text = it }, label = { Text("Πόσα επιστρέφονται;") }, isError = pieces == null, singleLine = true)
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        pieces == null -> "Γράψτε αριθμό από 1 έως ${item.quantity}."
                        isLastItem && pieces == item.quantity -> "Αξία ${formatCents(item.lineTotalCents)}. Δεν μένει άλλο είδος, οπότε η πώληση θα ακυρωθεί."
                        else -> "Αξία ${formatCents(item.unitPriceCents * pieces)}. Θα αφαιρεθεί από την πώληση και το είδος θα γυρίσει στο απόθεμα."
                    },
                )
            }
        },
        confirmButton = { Button(onClick = { pieces?.let(onConfirm) }, enabled = pieces != null) { Text("Επιστροφή") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Άκυρο") } },
    )
}

/** Editable line in the new-sale dialog. qty/price are observable so edits recompose the total. */
private class SaleLineState(
    val partId: Long,
    val name: String,
    val sku: String,
    val available: Int,
    val unitCostCents: Long,
    private val retailPriceCents: Long,
    private val wholesalePriceCents: Long,
    wholesale: Boolean,
) {
    var qty by mutableStateOf("1")
    private var suggestedPrice = priceText(wholesale)
    var price by mutableStateOf(suggestedPrice)

    val lineTotalCents: Long
        get() = (parseEuroToCents(price) ?: 0L) * (qty.toIntOrNull() ?: 0)

    /** Follows the customer's prices, but keeps a price that was typed by hand. */
    fun suggestPrice(wholesale: Boolean) {
        val before = suggestedPrice
        suggestedPrice = priceText(wholesale)
        if (price == before) price = suggestedPrice
    }

    private fun priceText(wholesale: Boolean) =
        centsToEditText(if (wholesale && wholesalePriceCents > 0) wholesalePriceCents else retailPriceCents)
}

@Composable
private fun NewSaleDialog(
    parts: List<PartWithFitments>,
    customers: List<CustomerWithBalance>,
    error: String?,
    onHasItems: (Boolean) -> Unit,
    onSave: (SaleInput) -> Unit,
    onClose: () -> Unit,
) {
    val lines = remember { mutableStateListOf<SaleLineState>() }
    var search by remember { mutableStateOf("") }
    var paymentType by remember { mutableStateOf(PaymentType.CASH) }
    var selectedCustomer by remember { mutableStateOf<CustomerWithBalance?>(null) }
    var customerSearch by remember { mutableStateOf("") }
    var freeLines by remember { mutableStateOf(listOf<String>()) }
    var date by remember { mutableStateOf(formatDate(LocalDate.now())) }
    var doubts by remember { mutableStateOf(listOf<String>()) }
    var notes by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    // The customer is often picked after the items, so the prices have to change then too.
    val wholesale = paymentType == PaymentType.CREDIT && selectedCustomer?.customer?.useWholesale == true
    LaunchedEffect(lines.isEmpty()) { onHasItems(lines.isNotEmpty()) }
    LaunchedEffect(wholesale) { lines.forEach { it.suggestPrice(wholesale) } }

    val total = lines.sumOf { it.lineTotalCents }

    val searchResults: List<PartWithFitments> = run {
        if (search.isBlank()) emptyList()
        else parts.filter {
            it.part.id !in lines.map(SaleLineState::partId) && matchesPart(it, search)
        }.take(6)
    }

    fun submit() {
        onSave(
            SaleInput(
                dateTime = parseDate(date)!!.atTime(LocalTime.now()),
                customerId = if (paymentType == PaymentType.CREDIT) selectedCustomer?.customer?.id else null,
                paymentType = paymentType,
                notes = notes.trim(),
                lines = lines.map {
                    SaleLineInput(
                        partId = it.partId,
                        partName = it.name,
                        quantity = it.qty.toInt(),
                        unitPriceCents = parseEuroToCents(it.price)!!,
                        unitCostCents = it.unitCostCents,
                    )
                },
            )
        )
    }

    fun checkDate() {
        doubts = listOfNotNull(dateWarning(parseDate(date)!!))
        if (doubts.isEmpty()) submit()
    }

    // A click outside by mistake would lose everything that was typed.
    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.widthIn(min = 640.dp, max = 760.dp)) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Νέα πώληση", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    OutlinedTextField(date, { date = it }, Modifier.width(170.dp), label = { Text("Ημερομηνία") }, singleLine = true)
                }
                Spacer(Modifier.height(16.dp))

                // Part search
                OutlinedTextField(
                    search, { search = it }, Modifier.fillMaxWidth(),
                    label = { Text("Προσθήκη είδους — αναζήτηση με κωδικό, όνομα ή μοντέλο") }, singleLine = true,
                )
                if (searchResults.isNotEmpty()) {
                    Surface(tonalElevation = 4.dp, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Column {
                            searchResults.forEach { pw ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        lines.add(
                                            SaleLineState(
                                                partId = pw.part.id,
                                                name = pw.part.name,
                                                sku = pw.part.sku,
                                                available = pw.part.quantity,
                                                unitCostCents = pw.part.costPriceCents,
                                                retailPriceCents = pw.part.retailPriceCents,
                                                wholesalePriceCents = pw.part.wholesalePriceCents,
                                                wholesale = wholesale,
                                            )
                                        )
                                        search = ""
                                    }.padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(pw.part.name, Modifier.weight(1f))
                                    Text("απόθεμα: ${pw.part.quantity}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Line items
                if (lines.isEmpty()) {
                    Text("Δεν έχει προστεθεί κανένα είδος ακόμη.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column {
                        lines.forEachIndexed { index, line ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(line.name, style = MaterialTheme.typography.bodyMedium)
                                    Text("διαθέσιμα: ${line.available}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedTextField(line.qty, { line.qty = it }, Modifier.width(80.dp), label = { Text("Ποσ.") }, singleLine = true)
                                Spacer(Modifier.width(8.dp))
                                OutlinedTextField(line.price, { line.price = it }, Modifier.width(120.dp), label = { Text("Τιμή €") }, singleLine = true)
                                Spacer(Modifier.width(8.dp))
                                Text(formatCents(line.lineTotalCents), Modifier.width(90.dp), fontWeight = FontWeight.Bold)
                                IconButton(onClick = { lines.removeAt(index) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Αφαίρεση")
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("Σύνολο", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(formatCents(total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(16.dp))
                Text("Τρόπος πληρωμής", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = paymentType == PaymentType.CASH, onClick = { paymentType = PaymentType.CASH }, label = { Text("Μετρητά") })
                    FilterChip(selected = paymentType == PaymentType.CARD, onClick = { paymentType = PaymentType.CARD }, label = { Text("Κάρτα") })
                    FilterChip(selected = paymentType == PaymentType.CREDIT, onClick = { paymentType = PaymentType.CREDIT }, label = { Text("Επί πιστώσει") })
                }

                if (paymentType == PaymentType.CREDIT) {
                    Spacer(Modifier.height(10.dp))
                    Text("Πελάτης", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    val customer = selectedCustomer?.customer
                    if (customer != null) {
                        OutlinedButton(onClick = { selectedCustomer = null }, modifier = Modifier.fillMaxWidth()) {
                            Text("${customer.name}  ·  αλλαγή")
                        }
                    } else {
                        CustomerPicker(customers, customerSearch, onSearch = { customerSearch = it }, onPick = {
                            selectedCustomer = it
                            customerSearch = ""
                        })
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Σημειώσεις (προαιρετικό)") }, singleLine = true)

                val shownError = localError ?: error
                if (shownError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(shownError, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Άκυρο") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        localError = if (parseDate(date) == null) "Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026)."
                        else validateSale(lines, paymentType, selectedCustomer)
                        if (localError == null) {
                            freeLines = lines.filter { parseEuroToCents(it.price) == 0L }.map { it.name }
                            if (freeLines.isEmpty()) checkDate()
                        }
                    }) { Text("Καταχώρηση πώλησης") }
                }
            }
        }
    }

    if (freeLines.isNotEmpty()) {
        FreeLinesDialog(freeLines, onConfirm = { freeLines = emptyList(); checkDate() }, onDismiss = { freeLines = emptyList() })
    }
    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }
}

private const val SHOWN_CUSTOMERS = 5

/** Few customers at a time, the rest are found by typing. The phone tells apart those with the same name. */
@Composable
private fun CustomerPicker(
    customers: List<CustomerWithBalance>,
    search: String,
    onSearch: (String) -> Unit,
    onPick: (CustomerWithBalance) -> Unit,
) {
    val q = normalizeForSearch(search.trim())
    val found = customers.filter { matchesQuery("${it.customer.name} ${it.customer.phone}", q) }
    OutlinedTextField(search, onSearch, Modifier.fillMaxWidth(), label = { Text("Αναζήτηση πελάτη — όνομα ή τηλέφωνο") }, singleLine = true)
    Surface(tonalElevation = 4.dp, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Column {
            found.take(SHOWN_CUSTOMERS).forEach { c ->
                Row(Modifier.fillMaxWidth().clickable { onPick(c) }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(c.customer.name, Modifier.weight(1f))
                    Text(c.customer.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val hint = when {
                customers.isEmpty() -> "Δεν υπάρχουν πελάτες — προσθέστε από την καρτέλα Πελάτες"
                found.isEmpty() -> "Δεν βρέθηκε πελάτης."
                found.size > SHOWN_CUSTOMERS -> "και άλλοι ${found.size - SHOWN_CUSTOMERS} — γράψτε όνομα ή τηλέφωνο"
                else -> null
            }
            hint?.let {
                Text(it, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun validateSale(
    lines: List<SaleLineState>,
    paymentType: PaymentType,
    selectedCustomer: CustomerWithBalance?,
): String? {
    if (lines.isEmpty()) return "Προσθέστε τουλάχιστον ένα είδος."
    lines.forEach { line ->
        val qty = line.qty.toIntOrNull()
        if (qty == null || qty <= 0) return "Η ποσότητα για «${line.name}» πρέπει να είναι θετικός αριθμός."
        if (qty > line.available) return "Δεν υπάρχει αρκετό απόθεμα για «${line.name}» (διαθέσιμα ${line.available})."
        if (line.price.isBlank() || parseEuroToCents(line.price) == null) return "Η τιμή για «${line.name}» δεν είναι έγκυρη."
    }
    if (paymentType == PaymentType.CREDIT && selectedCustomer == null) {
        return "Για πώληση επί πιστώσει επιλέξτε πελάτη."
    }
    return null
}
