package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import gr.motobro.data.DuplicateSkuException
import gr.motobro.data.InvoiceLine
import gr.motobro.data.PaidChoice
import gr.motobro.data.Part
import gr.motobro.data.PartInput
import gr.motobro.data.PartWithFitments
import gr.motobro.data.VAT_RATE
import gr.motobro.data.sameCode
import gr.motobro.data.sameName
import gr.motobro.data.vatOf
import java.sql.SQLException
import java.time.LocalDate
import kotlinx.coroutines.launch

/** The invoice page, the same for suppliers (buying = true) and customers. */
@Composable
fun InvoiceEditor(
    ownerName: String,
    draft: InvoiceDraft,
    parts: List<PartWithFitments>,
    buying: Boolean,
    priceOf: (Part) -> Long,
    codeOf: (Part) -> String = { "" }, // the supplier's code, only when buying
    priceHasVat: (Part) -> Boolean = { true }, // only when selling
    expense: Boolean = false, // electricity, water, rent: names and amounts, no parts
    pastExpenses: List<InvoiceLine> = emptyList(), // from the older invoices, newest first
    error: String?,
    onCreatePart: suspend (PartInput) -> Part,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    var newPart by remember { mutableStateOf<PartsViewModel.DialogState?>(null) }
    var creatingPart by remember { mutableStateOf(false) }
    var newPartName by remember { mutableStateOf("") }
    var confirmClose by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var freeLines by remember { mutableStateOf(listOf<String>()) }
    var doubts by remember { mutableStateOf(listOf<String>()) }

    val results = remember(search, parts) {
        if (search.isBlank()) emptyList()
        else parts.filter { matchesPart(it, search) }
            // The exact code goes first, as Enter adds the first result.
            .sortedByDescending { sameCode(it.part.sku, search) }
            .take(6)
    }

    fun add(part: Part) {
        draft.add(part, priceOf(part), codeOf(part), priceHasVat(part))
        search = ""
    }

    fun addExpense(name: String) {
        // The same bill has the same VAT every time.
        val before = pastExpenses.firstOrNull { sameName(it.name, name) }
        draft.addExpense(name, before?.vatRate ?: VAT_RATE)
        search = ""
    }

    fun checkDates() {
        doubts = if (draft.problem() == null) draft.doubts() + draft.costWarnings(parts.map { it.part }) else emptyList()
        if (doubts.isEmpty()) onSave()
    }

    fun save() {
        freeLines = if (draft.problem() == null) draft.freeLines() else emptyList()
        if (freeLines.isEmpty()) checkDates()
    }

    fun openNewPart() {
        newPartName = search.trim()
        newPart = PartsViewModel.DialogState(editing = null)
    }

    // What was typed goes first, so Enter never adds something else.
    val expenseNames = if (!expense || search.isBlank()) emptyList() else {
        val query = normalizeForSearch(search)
        val typed = pastExpenses.firstOrNull { sameName(it.name, search) }?.name ?: search.trim().take(200)
        (listOf(typed) + pastExpenses.map { it.name }.filter { matchesQuery(normalizeForSearch(it), query) }).distinctBy(::normalizeForSearch).take(6)
    }

    val mark = rememberResultMark(search)
    // The last row is the new part.
    val rowCount = if (search.isBlank()) 0 else if (expense) expenseNames.size else results.size + 1

    LaunchedEffect(draft) { searchFocus.requestFocus() }

    fun goBack() {
        if (draft.hasChanges) confirmClose = true else onClose()
    }
    // The first Esc only clears the search.
    EscapeBack { if (search.isNotEmpty()) search = "" else goBack() }

    Column(Modifier.fillMaxSize()) {
        PageBar(ownerName, if (draft.id == null) "Νέο τιμολόγιο" else "Τιμολόγιο") {
            PlainButton("Πίσω", ::goBack)
            if (draft.id != null) PlainButton("Διαγραφή", { confirmDelete = true }, danger = true)
            MainButton("Αποθήκευση", ::save, large = true, shortcut = FKey.F9)
        }
        PageContent {
            error?.let { ErrorText(it) }
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field(draft.date, { draft.date = it }, Modifier.width(130.dp), label = "Ημερομηνία")
                    if (buying) {
                        Field(draft.number, { draft.number = it }, Modifier.width(140.dp), label = "Αριθμός")
                        Field(draft.dueDate, { draft.dueDate = it }, Modifier.width(130.dp), label = "Λήξη")
                    }
                    Field(draft.notes, { draft.notes = it }, Modifier.weight(1f), label = "Σημειώσεις")
                }
            }

            Field(
                search, { search = it },
                Modifier.fillMaxWidth().searchKey(searchFocus).arrowResults(mark, rowCount) { index ->
                    val picked = results.getOrNull(index)
                    if (expense) addExpense(expenseNames[index]) else if (picked != null) add(picked.part) else openNewPart()
                },
                placeholder = if (expense) "Προσθήκη εξόδου: π.χ. ρεύμα, δημοτικά τέλη, ενοίκιο" else "Προσθήκη είδους: κωδικός, όνομα ή μοντέλο", large = true,
                trailing = { KeyHint("F2") },
            )
            if (expense && search.isNotBlank()) {
                Panel(Modifier.fillMaxWidth()) {
                    expenseNames.forEachIndexed { index, name -> ResultRow("+ $name", "", marked = index == mark.index) { addExpense(name) } }
                }
            } else if (search.isNotBlank()) {
                Panel(Modifier.fillMaxWidth()) {
                    results.forEachIndexed { index, pw ->
                        val shown = if (buying) pw.part.fullCostCents else priceOf(pw.part)
                        val price = formatCents(shown) + (if (priceHasVat(pw.part)) " με ΦΠΑ" else " χωρίς ΦΠΑ")
                        ResultRow(pw.part.name, "απόθεμα: ${pw.part.quantity}  ·  $price", marked = index == mark.index) { add(pw.part) }
                    }
                    ResultRow("+ Νέο ανταλλακτικό «${search.trim()}»", "", marked = mark.index == results.size, onClick = ::openNewPart)
                }
            }

            val columns = lineColumns(buying, expense, plusVat = draft.vatRate > 0)
            Panel(Modifier.fillMaxWidth().weight(1f)) {
                TableHeader(columns)
                if (draft.lines.isEmpty()) EmptyText(if (expense) "Δεν έχει προστεθεί κανένα έξοδο ακόμη." else "Δεν έχει προστεθεί κανένα είδος ακόμη.")
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    draft.lines.forEachIndexed { index, line ->
                        key(line) {
                            InvoiceLineRow(
                                index, line, columns,
                                // When selling, the line has its VAT inside already.
                                invoiceVatRate = if (buying) draft.vatRate else 0,
                                onDone = { searchFocus.requestFocus() },
                                onRemove = { draft.remove(line) },
                            )
                        }
                    }
                }
            }

            Panel(Modifier.fillMaxWidth()) {
                PaidRow(draft, buying)
                HorizontalDivider()
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    CheckRow("Προσθήκη ΦΠΑ", draft.vatRate > 0, { on ->
                        draft.setVat(on) { partId -> parts.firstOrNull { it.part.id == partId }?.part?.vatRate ?: VAT_RATE }
                    }, shortcut = FKey.F6)
                    Spacer(Modifier.weight(1f))
                    if (draft.vatRate > 0) {
                        Text("Καθαρή αξία ${formatCents(draft.netCents)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("ΦΠΑ ${formatCents(draft.vatCents)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Σύνολο ${formatCents(draft.totalCents)}", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }

    newPart?.let { state ->
        PartDialog(
            state = state,
            existingCategories = categoriesOf(parts),
            onSave = { input ->
                if (!creatingPart && newPart != null) scope.launch {
                    creatingPart = true
                    try {
                        val part = onCreatePart(input)
                        newPart = null
                        add(part)
                    } catch (e: DuplicateSkuException) {
                        newPart = state.copy(error = "Ο κωδικός «${e.sku}» υπάρχει ήδη: ${e.existing}.")
                    } catch (e: SQLException) {
                        newPart = state.copy(error = "Το ανταλλακτικό δεν αποθηκεύτηκε. Δοκιμάστε ξανά.")
                    } finally {
                        creatingPart = false
                    }
                }
            },
            onDelete = {},
            onClose = { newPart = null },
            initialName = newPartName,
            // When buying, the invoice itself brings the stock, so asking here would count it twice.
            askQuantity = !buying,
            initialQuantity = if (buying) "0" else "1",
        )
    }

    if (confirmClose) {
        MessagePopup(
            "Έξοδος χωρίς αποθήκευση;",
            "Οι αλλαγές στο τιμολόγιο δεν έχουν αποθηκευτεί και θα χαθούν.",
            onClose = { confirmClose = false },
        ) {
            PlainButton("Έξοδος χωρίς αποθήκευση", onClose, danger = true)
            MainButton("Αποθήκευση", { confirmClose = false; save() })
        }
    }

    if (freeLines.isNotEmpty()) {
        FreeLinesDialog(freeLines, onConfirm = { freeLines = emptyList(); checkDates() }, onDismiss = { freeLines = emptyList() })
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); onSave() }, onDismiss = { doubts = emptyList() })
    }

    if (confirmDelete) {
        DeleteInvoiceDialog(buying, expense, onConfirm = { confirmDelete = false; onDelete() }, onDismiss = { confirmDelete = false })
    }
}

/** Paid, not paid or a part of it, so the payment doesn't need a second step. */
@Composable
private fun PaidRow(draft: InvoiceDraft, buying: Boolean) {
    val paidFocus = remember { FocusRequester() }
    // Not before F5 is pressed, or opening a partly paid invoice would move the cursor there.
    var goToAmount by remember { mutableStateOf(false) }
    val asksHow = !buying && draft.pickedPaid != null && draft.pickedPaid != PaidChoice.UNPAID
    Shortcut(Key.F5) {
        draft.pickedPaid = when (draft.paidChoice) {
            PaidChoice.UNPAID -> PaidChoice.PAID
            PaidChoice.PAID -> PaidChoice.PARTIAL
            PaidChoice.PARTIAL -> PaidChoice.UNPAID
        }
        goToAmount = draft.pickedPaid == PaidChoice.PARTIAL
    }
    Shortcut(Key.F5, shift = true, enabled = asksHow) { draft.byCard = !draft.byCard }
    LaunchedEffect(goToAmount) {
        if (goToAmount) paidFocus.requestFocus()
        goToAmount = false
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PlainButton("Απλήρωτο", { draft.pickedPaid = PaidChoice.UNPAID }, selected = draft.paidChoice == PaidChoice.UNPAID)
        PlainButton("Πληρωμένο", { draft.pickedPaid = PaidChoice.PAID }, selected = draft.paidChoice == PaidChoice.PAID)
        PlainButton("Μέρος", { draft.pickedPaid = PaidChoice.PARTIAL }, selected = draft.paidChoice == PaidChoice.PARTIAL)
        if (draft.paidChoice == PaidChoice.PARTIAL) {
            Field(draft.paidText, draft::typePaid, Modifier.width(110.dp).focusRequester(paidFocus), placeholder = "Ποσό €", name = "Ποσό που πληρώθηκε", alignEnd = true)
        }
        KeyHint("F5")
        // Only for money that comes in now, the older payments already know how they were made.
        if (asksHow) {
            Spacer(Modifier.width(10.dp))
            PlainButton("Μετρητά", { draft.byCard = false }, selected = !draft.byCard)
            PlainButton("Κάρτα", { draft.byCard = true }, selected = draft.byCard)
            KeyHint("Shift+F5")
        }
        Spacer(Modifier.weight(1f))
        if (draft.paidChoice == PaidChoice.PARTIAL) Text("Μένουν ${formatCents(draft.leftCents)}", color = MaterialTheme.colorScheme.tertiary)
    }
}

private val number = TableColumn("#", 24.dp)
private val name = TableColumn("Όνομα", weight = 1f)
private val supplierCode = TableColumn("Κωδ. προμηθευτή", 130.dp)
private val quantity = TableColumn("Ποσ.", 64.dp, end = true)
private val price = TableColumn("Τιμή €", 90.dp, end = true)
private val vat = TableColumn("ΦΠΑ %", 64.dp, end = true)
private val total = TableColumn("Σύνολο", 90.dp, end = true)
private val remove = TableColumn("", 28.dp)

private fun lineColumns(buying: Boolean, expense: Boolean, plusVat: Boolean) = listOfNotNull(
    number, name, supplierCode.takeIf { buying && !expense }, quantity.takeIf { !expense }, price, vat.takeIf { plusVat }, total, remove,
)

@Composable
private fun InvoiceLineRow(
    index: Int,
    line: InvoiceLineState,
    columns: List<TableColumn>,
    invoiceVatRate: Int,
    onDone: () -> Unit,
    onRemove: () -> Unit,
) {
    LaunchedEffect(line) {
        if (line.justAdded) {
            line.justAdded = false
            if (quantity in columns) line.qtyFocus.requestFocus() else line.priceFocus.requestFocus()
        }
    }
    TableRow(height = 38.dp, onRemove = { onRemove(); onDone() }) {
        TextCell(number, "${index + 1}", quiet = true)
        TextCell(name, if (line.discountCents > 0) "${line.name}  (έκπτωση ${formatCents(line.discountCents)})" else line.name)
        if (supplierCode in columns) {
            Cell(supplierCode) {
                Field(line.code, { line.code = it }, Modifier.moveFocusOnEnter(onDone), name = "Κωδικός προμηθευτή", small = true)
            }
        }
        if (quantity in columns) {
            Cell(quantity) {
                Field(
                    line.qty, { line.qty = it },
                    Modifier.focusRequester(line.qtyFocus).moveFocusOnEnter { line.priceFocus.requestFocus() },
                    name = "Ποσότητα", small = true, alignEnd = true,
                )
            }
        }
        Cell(price) {
            Field(
                line.price, { line.price = it },
                // The VAT of a part is right already, only a bill needs it checked every time.
                Modifier.focusRequester(line.priceFocus).moveFocusOnEnter {
                    if (vat in columns && !line.hasPart) {
                        line.selectVat(true)
                        line.vatFocus.requestFocus()
                    } else onDone()
                },
                name = "Τιμή", small = true, alignEnd = true,
            )
        }
        if (vat in columns) {
            Cell(vat) {
                Field(
                    line.vatText, line::typeVat,
                    Modifier.focusRequester(line.vatFocus).moveFocusOnEnter { line.selectVat(false); onDone() },
                    name = "ΦΠΑ %", small = true, alignEnd = true,
                )
            }
        }
        // The price stays as the supplier wrote it, only the total gets the VAT.
        val lineVat = if (invoiceVatRate == 0) 0L else vatOf(line.totalCents, line.vatRate ?: invoiceVatRate)
        TextCell(total, formatCents(line.totalCents + lineVat), bold = true)
        Cell(remove) { RemoveButton("Αφαίρεση", onRemove) }
    }
}

/** Asks only, because something can realy be given for free. */
@Composable
internal fun FreeLinesDialog(names: List<String>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    MessagePopup("Αποθήκευση με τιμή 0,00 €;", "Δεν έχει τιμή: ${names.joinToString(", ")}.", onDismiss) {
        PlainButton("Αποθήκευση με 0,00 €", onConfirm)
        MainButton("Επιστροφή", onDismiss)
    }
}

@Composable
internal fun DeleteInvoiceDialog(buying: Boolean, expense: Boolean = false, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    MessagePopup(
        "Διαγραφή τιμολογίου;",
        (if (expense) "Δεν θα μετράει πια στα έξοδα." else if (buying) "Τα είδη του θα αφαιρεθούν από το απόθεμα." else "Τα είδη του θα επιστρέψουν στο απόθεμα.") +
            " Τυχόν πληρωμές του θα παραμείνουν ως γενικές πληρωμές.",
        onDismiss,
    ) {
        PlainButton("Άκυρο", onDismiss)
        MainButton("Διαγραφή", onConfirm)
    }
}

/** Asks for a day, to show only that one. */
@Composable
internal fun OtherDayDialog(onOpen: (LocalDate) -> Unit, onClose: () -> Unit, title: String) {
    var date by remember { mutableStateOf(formatDate(LocalDate.now().minusDays(1))) }
    var error by remember { mutableStateOf(false) }

    fun open() {
        val parsed = parseDate(date)
        if (parsed == null) error = true else onOpen(parsed)
    }

    Popup(
        title,
        onClose,
        width = 380.dp,
        closeOnClickOutside = true,
        actions = {
            PlainButton("Άκυρο", onClose)
            MainButton("Άνοιγμα", ::open)
        },
    ) {
        Field(date, { date = it }, Modifier.fillMaxWidth().moveFocusOnEnter(::open), label = "Ημερομηνία (ηη/μμ/χχχχ)")
        if (error) ErrorText("Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026).")
    }
}
