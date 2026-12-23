package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.motobro.data.CustomerWithBalance
import gr.motobro.data.PartWithFitments
import gr.motobro.data.Part
import gr.motobro.data.PaymentType
import gr.motobro.data.SaleInput
import gr.motobro.data.SaleLineInput
import java.time.LocalTime

private val name = TableColumn("Ανταλλακτικό", weight = 1f)
private val stock = TableColumn("Διαθ.", 40.dp, end = true)
private val quantity = TableColumn("Ποσ.", 56.dp, end = true)
private val price = TableColumn("Τιμή €", 80.dp, end = true)
private val vat = TableColumn("ΦΠΑ %", 52.dp, end = true)
private val lineTotal = TableColumn("Σύνολο", 84.dp, end = true)
private val remove = TableColumn("", 28.dp)
private fun lineColumns(plusVat: Boolean) = listOfNotNull(name, stock, quantity, price, vat.takeIf { plusVat }, lineTotal, remove)

@Composable
internal fun NewSalePage(
    draft: SaleDraft,
    parts: List<PartWithFitments>,
    customers: List<CustomerWithBalance>,
    error: String?,
    onSave: (SaleInput) -> Unit,
    onClose: () -> Unit,
) {
    val lines = draft.lines
    var search by remember { mutableStateOf("") }
    var customerSearch by remember { mutableStateOf("") }
    var freeLines by remember { mutableStateOf(listOf<String>()) }
    var doubts by remember { mutableStateOf(listOf<String>()) }
    var localError by remember { mutableStateOf<String?>(null) }
    var confirmClose by remember { mutableStateOf(false) }

    val selectedCustomer = customers.firstOrNull { it.customer.id == draft.customerId }?.customer
    // The stock of now, as the sale can stay open while an invoice brings more.
    val available = remember(parts) { parts.associate { it.part.id to it.part.quantity } }

    // The customer is often picked after the items, so the prices have to change then too.
    val wholesale = draft.paymentType == PaymentType.CREDIT && selectedCustomer?.useWholesale == true
    LaunchedEffect(wholesale) { draft.followCustomer(wholesale) }

    val searchResults: List<PartWithFitments> = run {
        if (search.isBlank()) emptyList()
        else parts.filter {
            it.part.id !in lines.map(SaleLineState::partId) && matchesPart(it, search)
        }.take(6)
    }

    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { searchFocus.requestFocus() }

    fun addPart(part: Part) {
        lines.add(SaleLineState(draft, part, wholesale))
        search = ""
    }

    fun submit() {
        val discounts = draft.discounts()
        onSave(
            SaleInput(
                dateTime = parseDate(draft.date)!!.atTime(LocalTime.now()),
                customerId = if (draft.paymentType == PaymentType.CREDIT) selectedCustomer?.id else null,
                paymentType = draft.paymentType,
                notes = draft.notes.trim(),
                lines = lines.mapIndexed { index, it ->
                    SaleLineInput(
                        partId = it.partId,
                        partName = it.name,
                        quantity = it.qty.toInt(),
                        unitPriceCents = it.unitPriceCents!!,
                        unitCostCents = it.unitCostCents,
                        costVatRate = it.costVatRate,
                        vatRate = it.vatRate,
                        discountCents = discounts[index],
                    )
                },
            )
        )
    }

    fun checkDoubts() {
        doubts = listOfNotNull(
            dateWarning(parseDate(draft.date)!!),
            if (draft.lossCents > 0) "Με αυτή την έκπτωση πουλάτε κάτω από το κόστος. Η ζημιά είναι ${formatCents(draft.lossCents)}." else null,
        )
        if (doubts.isEmpty()) submit()
    }

    fun register() {
        localError = if (parseDate(draft.date) == null) "Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026)."
        else validateSale(draft, available, hasCustomer = selectedCustomer != null)
        if (localError == null) {
            freeLines = lines.filter { parseEuroToCents(it.price) == 0L }.map { it.name }
            if (freeLines.isEmpty()) checkDoubts()
        }
    }

    fun goBack() {
        if (lines.isNotEmpty()) confirmClose = true else onClose()
    }

    // The first Esc only clears the search.
    EscapeBack {
        when {
            search.isNotEmpty() -> search = ""
            customerSearch.isNotEmpty() -> customerSearch = ""
            else -> goBack()
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageBar("Νέα πώληση") {
            // Not at the end, a double click on "Νέα πώληση" would land on it.
            PlainButton("Άκυρο", ::goBack)
            Text("Ημερομηνία", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Field(draft.date, { draft.date = it }, Modifier.width(110.dp), name = "Ημερομηνία")
        }
        Row(
            Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val mark = rememberResultMark(search)
                Field(
                    search, { search = it },
                    Modifier.fillMaxWidth().searchKey(searchFocus).arrowResults(mark, searchResults.size) { addPart(searchResults[it].part) },
                    placeholder = "Γράψτε κωδικό, όνομα ή μοντέλο μηχανής", large = true,
                    trailing = { KeyHint("F2") },
                )
                if (searchResults.isNotEmpty()) {
                    Panel(Modifier.fillMaxWidth()) {
                        searchResults.forEachIndexed { index, pw ->
                            ResultRow(pw.part.name, "απόθεμα: ${pw.part.quantity}  ·  ${formatCents(pw.part.retailPriceCents)} με ΦΠΑ", marked = index == mark.index) { addPart(pw.part) }
                        }
                    }
                }
                Panel(Modifier.fillMaxWidth().weight(1f)) {
                    TableHeader(lineColumns(draft.plusVat), gap = 8.dp)
                    if (lines.isEmpty()) EmptyText("Δεν έχει προστεθεί κανένα είδος ακόμη.")
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        lines.forEach { line ->
                            key(line) {
                                SaleLineRow(
                                    line, available[line.partId] ?: 0, draft.plusVat,
                                    onDone = { searchFocus.requestFocus() },
                                    onRemove = { lines.remove(line) },
                                )
                            }
                        }
                    }
                }
            }
            Panel(Modifier.width(290.dp).fillMaxHeight()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Σύνολο  F7", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (draft.pieces == 1) "1 τεμάχιο" else "${draft.pieces} τεμάχια",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val totalFocus = remember { FocusRequester() }
                    val focusManager = LocalFocusManager.current
                    Shortcut(Key.F7) {
                        // Again from the start, so the old amount is selected.
                        focusManager.clearFocus()
                        totalFocus.requestFocus()
                    }
                    Field(
                        draft.totalText, draft::typeTotal,
                        Modifier.focusRequester(totalFocus),
                        placeholder = centsToEditText(draft.fullCents), name = "Σύνολο", alignEnd = true, large = true, textSize = 28.sp,
                        trailing = { Text("€", Modifier.padding(start = 6.dp), fontSize = 28.sp) },
                    )
                    if (draft.discountCents > 0) SumRow("Έκπτωση από ${formatCents(draft.fullCents)}", -draft.discountCents)
                    // Above the sums, so it stays in its place when they hide.
                    CheckRow("Προσθήκη ΦΠΑ", draft.plusVat, draft::pickVat, shortcut = FKey.F6)
                    if (draft.plusVat) {
                        SumRow("Καθαρή αξία", draft.netCents)
                        SumRow("ΦΠΑ", draft.vatCents)
                    }
                    HorizontalDivider()
                    Shortcut(Key.F5) { draft.paymentType = PaymentType.entries[(draft.paymentType.ordinal + 1) % PaymentType.entries.size] }
                    LabeledBox("Τρόπος πληρωμής  F5") {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            PaymentChoice("Μετρητά", PaymentType.CASH, draft)
                            PaymentChoice("Κάρτα", PaymentType.CARD, draft)
                            PaymentChoice("Επί πιστώσει", PaymentType.CREDIT, draft, weight = 1.4f)
                        }
                    }
                    if (draft.paymentType == PaymentType.CREDIT) {
                        if (selectedCustomer != null) {
                            LabeledBox("Πελάτης") {
                                PlainButton("${selectedCustomer.name}  ·  αλλαγή", { draft.customerId = null }, Modifier.fillMaxWidth())
                            }
                        } else {
                            CustomerPicker(customers, customerSearch, onSearch = { customerSearch = it }, onPick = {
                                draft.customerId = it.customer.id
                                customerSearch = ""
                            })
                        }
                    }
                    Field(draft.notes, { draft.notes = it }, label = "Σημείωση (προαιρετικό)")
                }
                (localError ?: error)?.let { ErrorText(it) }
                MainButton("Καταχώρηση πώλησης", ::register, Modifier.fillMaxWidth(), large = true, shortcut = FKey.F9)
                }
            }
        }
    }

    if (confirmClose) {
        MessagePopup("Έξοδος χωρίς αποθήκευση;", "Η πώληση δεν έχει καταχωρηθεί και θα χαθεί.", onClose = { confirmClose = false }) {
            PlainButton("Έξοδος χωρίς αποθήκευση", onClose, danger = true)
            MainButton("Επιστροφή", { confirmClose = false })
        }
    }

    if (freeLines.isNotEmpty()) {
        FreeLinesDialog(freeLines, onConfirm = { freeLines = emptyList(); checkDoubts() }, onDismiss = { freeLines = emptyList() })
    }
    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }
}

@Composable
private fun SumRow(label: String, cents: Long) = Row {
    Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(formatCents(cents), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RowScope.PaymentChoice(text: String, type: PaymentType, draft: SaleDraft, weight: Float = 1f) {
    PlainButton(
        text,
        { draft.paymentType = type },
        Modifier.weight(weight),
        selected = draft.paymentType == type,
        sidePadding = 2.dp,
    )
}

@Composable
private fun SaleLineRow(line: SaleLineState, available: Int, plusVat: Boolean, onDone: () -> Unit, onRemove: () -> Unit) {
    LaunchedEffect(line) {
        if (line.justAdded) {
            line.justAdded = false
            line.qtyFocus.requestFocus()
        }
    }
    TableRow(height = 52.dp, gap = 8.dp, onRemove = { onRemove(); onDone() }) {
        Cell(name) {
            Column {
                Text(line.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(line.sku, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        TextCell(
            stock,
            "$available",
            color = if ((line.qty.toIntOrNull() ?: 0) > available) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Cell(quantity) {
            Field(
                line.qty, { line.qty = it },
                Modifier.focusRequester(line.qtyFocus).moveFocusOnEnter { line.priceFocus.requestFocus() },
                name = "Ποσότητα", small = true, alignEnd = true,
            )
        }
        Cell(price) { Field(line.price, { line.price = it }, Modifier.focusRequester(line.priceFocus).moveFocusOnEnter(onDone), name = "Τιμή", small = true, alignEnd = true) }
        if (plusVat) Cell(vat) { Field(line.vat, { line.vat = it }, Modifier.moveFocusOnEnter(onDone), name = "ΦΠΑ %", small = true, alignEnd = true) }
        TextCell(lineTotal, formatCents(line.lineTotalCents), bold = true)
        Cell(remove) { RemoveButton("Αφαίρεση", onRemove) }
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
    val mark = rememberResultMark(search)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Field(
        search, onSearch,
        Modifier.focusRequester(focus).arrowResults(mark, found.size.coerceAtMost(SHOWN_CUSTOMERS)) { onPick(found[it]) },
        label = "Πελάτης", placeholder = "Όνομα ή τηλέφωνο",
    )
    Panel(Modifier.fillMaxWidth()) {
        found.take(SHOWN_CUSTOMERS).forEachIndexed { index, c -> ResultRow(c.customer.name, c.customer.phone, marked = index == mark.index) { onPick(c) } }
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

private fun validateSale(draft: SaleDraft, available: Map<Long, Int>, hasCustomer: Boolean): String? {
    if (draft.lines.isEmpty()) return "Προσθέστε τουλάχιστον ένα είδος."
    draft.lines.forEach { line ->
        val qty = line.qty.toIntOrNull()
        val stock = available[line.partId] ?: 0
        if (qty == null || qty <= 0) return "Η ποσότητα για «${line.name}» πρέπει να είναι θετικός αριθμός."
        if (qty > stock) return "Δεν υπάρχει αρκετό απόθεμα για «${line.name}» (διαθέσιμα $stock)."
        if (line.price.isBlank() || parseEuroToCents(line.price) == null) return "Η τιμή για «${line.name}» δεν είναι έγκυρη."
        if (line.vatRate == null) return "Το ΦΠΑ για «${line.name}» πρέπει να είναι αριθμός από 0 έως 100."
    }
    val total = draft.agreedCents ?: return "Το σύνολο δεν είναι έγκυρο (π.χ. 50,00)."
    if (total > draft.fullCents) return "Το σύνολο δεν μπορεί να είναι πάνω από ${formatCents(draft.fullCents)}. Αλλάξτε την τιμή σε κάποιο είδος."
    if (total < draft.vatCents) return "Το σύνολο δεν μπορεί να είναι κάτω από το ΦΠΑ, ${formatCents(draft.vatCents)}."
    if (draft.paymentType == PaymentType.CREDIT && !hasCustomer) {
        return "Για πώληση επί πιστώσει επιλέξτε πελάτη."
    }
    return null
}
