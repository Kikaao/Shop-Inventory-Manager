package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import gr.motobro.data.InvoiceStatus
import gr.motobro.data.Supplier
import gr.motobro.data.SupplierInput
import gr.motobro.data.SupplierInvoiceWithStatus
import gr.motobro.data.SupplierLedger
import gr.motobro.data.SupplierPayment
import gr.motobro.data.SupplierPaymentInput
import gr.motobro.data.SupplierWithBalance
import gr.motobro.data.sameName
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun SuppliersScreen(vm: SuppliersViewModel) {
    val draft = vm.draft
    val owner = vm.ledger?.supplier
    if (draft != null && owner != null) {
        LaunchedEffect(Unit) { vm.loadParts() }
        InvoiceEditor(
            ownerName = owner.name,
            draft = draft,
            parts = vm.parts,
            buying = true,
            priceOf = { it.costForInvoice(plusVat = draft.vatRate > 0) },
            codeOf = { vm.supplierCodes[it.id] ?: "" },
            error = vm.draftError,
            // An old invoice with parts opens as usual, even if the supplier was changed to expenses.
            expense = owner.isExpense && draft.lines.none { it.hasPart },
            pastExpenses = vm.ledger?.invoices.orEmpty().flatMap { it.invoice.lines }.filter { it.partId == null },
            onCreatePart = vm::createPart,
            onSave = vm::saveDraft,
            onDelete = { draft.id?.let(vm::deleteInvoice) },
            onClose = vm::closeDraft,
        )
        return
    }

    val names = rememberLazyListState()
    val marked = arrowRows(
        vm.keys.name, vm.filteredSuppliers.map { it.supplier.id }, names,
        active = !vm.keys.inHistory,
        // Opened at once, so F4 and F5 are always for the marked name.
        onMove = vm::selectSupplier,
        onOpen = { vm.selectSupplier(it); vm.keys.inHistory = true },
    )
    AccountPage(
        title = "Προμηθευτές",
        search = vm.query,
        onSearch = { text ->
            vm.query = text
            // The first result opens at once and with no result the old one closes, or F4 would still be for the old name.
            if (text.isNotBlank()) {
                val first = vm.filteredSuppliers.firstOrNull()?.supplier?.id
                vm.keys.name.moveTo(first)
                vm.keys.inHistory = false
                if (first != null) vm.selectSupplier(first) else vm.closeSupplier()
            }
        },
        searchHint = "Αναζήτηση προμηθευτή",
        onNew = vm::openNewSupplier,
        keys = vm.keys,
        list = {
            when {
                vm.loading -> Loading()
                vm.filteredSuppliers.isEmpty() -> Text(
                    if (vm.allSuppliers.isEmpty()) "Δεν υπάρχουν προμηθευτές ακόμη." else "Δεν βρέθηκε τίποτα για «${vm.query}».",
                    Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyColumn(state = names) {
                    items(vm.filteredSuppliers, key = { it.supplier.id }) {
                        AccountRow(
                            it.supplier.name,
                            it.supplier.phone,
                            it.owedCents,
                            selected = it.supplier.id == vm.selectedSupplierId,
                            marked = it.supplier.id == marked,
                            onClick = {
                                vm.selectSupplier(it.supplier.id)
                                vm.keys.name.moveTo(it.supplier.id)
                                vm.keys.inHistory = false
                            },
                        )
                    }
                }
            }
        },
    ) {
        val ledger = vm.ledger
        when {
            vm.selectedSupplierId == null -> EmptyText("Επιλέξτε προμηθευτή από τη λίστα.")
            ledger == null -> Loading()
            else -> SupplierLedgerView(ledger, vm)
        }
    }

    vm.supplierDialog?.let { state ->
        SupplierDialog(
            state = state,
            others = vm.allSuppliers.map { it.supplier },
            onSave = vm::saveSupplier,
            onDelete = vm::deleteSupplier,
            onClose = vm::closeSupplierDialog,
        )
    }
    if (vm.paymentDialogOpen) {
        val outstandingInvoices = vm.ledger?.invoices?.filter { it.status != InvoiceStatus.PAID }.orEmpty()
        PaymentDialog(vm.ledger?.supplier?.name.orEmpty(), outstandingInvoices, vm.ledger?.owedCents ?: 0, onSave = vm::savePayment, onClose = vm::closePaymentDialog)
    }
}

private sealed class LedgerEntry(val date: LocalDate, val key: String) {
    class InvoiceEntry(val item: SupplierInvoiceWithStatus) : LedgerEntry(item.invoice.invoiceDate, "inv-${item.invoice.id}")
    class PaymentEntry(val item: SupplierPayment) : LedgerEntry(item.date, "pay-${item.id}")
}

@Composable
private fun SupplierLedgerView(ledger: gr.motobro.data.SupplierLedger, vm: SuppliersViewModel) {
    var entryToDelete by remember { mutableStateOf<LedgerEntry?>(null) }

    val invoices = ledger.invoices.filter { it.invoice.invoiceDate in vm.period }
    val payments = ledger.payments.filter { it.date in vm.period }
    val entries = (invoices.map { LedgerEntry.InvoiceEntry(it) } + payments.map { LedgerEntry.PaymentEntry(it) })
        .filter {
            when (vm.historyFilter) {
                HistoryFilter.ALL -> true
                HistoryFilter.INVOICES -> it is LedgerEntry.InvoiceEntry
                HistoryFilter.PAYMENTS -> it is LedgerEntry.PaymentEntry
            }
        }
        .sortedByDescending { it.date }

    // The old name stays for a moment when another one is opened.
    val isOpen = ledger.supplier.id == vm.selectedSupplierId
    val list = rememberLazyListState()
    val marked = arrowRows(
        vm.keys.entry, entries.map { it.key }, list,
        active = vm.keys.inHistory && isOpen,
        startAtFirst = true,
        onBack = { vm.keys.inHistory = false },
        onDelete = { key -> entryToDelete = entries.first { it.key == key } },
        onOpen = { key -> (entries.first { it.key == key } as? LedgerEntry.InvoiceEntry)?.let { vm.open(it.item) } },
    )

    AccountView(
        name = ledger.supplier.name,
        details = joinDetails(ledger.supplier.phone, if (ledger.supplier.isExpense) "έξοδα μαγαζιού" else ""),
        owedCents = ledger.owedCents,
        prepaidLabel = "Προπληρωμένο υπόλοιπο",
        error = vm.draftError,
        onNewInvoice = { if (isOpen) vm.openNewInvoice() },
        onPayment = { if (isOpen) vm.openNewPayment() },
        onEdit = { vm.openEditSupplier(SupplierWithBalance(ledger.supplier, ledger.owedCents)) },
        filter = vm.historyFilter,
        onFilter = { vm.historyFilter = it },
        isEmpty = entries.isEmpty(),
        emptyText = if (vm.period == Period.Preset.ALL) vm.historyFilter.empty else "Δεν βρέθηκε τίποτα σε αυτό το διάστημα.",
        summary = {
            PeriodTotals(
                vm.period,
                onPeriod = { vm.period = it },
                boughtCents = invoices.sumOf { it.invoice.amountCents },
                paidCents = payments.sumOf { it.amountCents },
            )
        },
        historyState = list,
    ) {
        items(entries, key = { it.key }) { entry ->
            when (entry) {
                is LedgerEntry.InvoiceEntry -> InvoiceRow(entry.item, marked = entry.key == marked, onOpen = { vm.open(entry.item) }, onDelete = { entryToDelete = entry })
                is LedgerEntry.PaymentEntry -> HistoryPaymentRow(
                    entry.date,
                    "Πληρωμή",
                    joinDetails(paidForText(ledger.paidDates[entry.item.id].orEmpty()), entry.item.notes),
                    entry.item.amountCents,
                    marked = entry.key == marked,
                    onDelete = { entryToDelete = entry },
                )
            }
        }
    }

    entryToDelete?.let { entry ->
        if (entry is LedgerEntry.InvoiceEntry) {
            DeleteInvoiceDialog(
                buying = true,
                expense = ledger.supplier.isExpense && entry.item.invoice.lines.none { it.partId != null },
                onConfirm = { vm.deleteInvoice(entry.item.invoice.id); entryToDelete = null },
                onDismiss = { entryToDelete = null },
            )
            return
        }
        MessagePopup("Διαγραφή εγγραφής;", "Η πληρωμή θα διαγραφεί.", onClose = { entryToDelete = null }) {
            PlainButton("Άκυρο", { entryToDelete = null })
            MainButton("Διαγραφή", {
                if (entry is LedgerEntry.PaymentEntry) vm.deletePayment(entry.item.id)
                entryToDelete = null
            })
        }
    }
}

@Composable
private fun InvoiceRow(item: SupplierInvoiceWithStatus, marked: Boolean, onOpen: () -> Unit, onDelete: () -> Unit) {
    val inv = item.invoice
    val (status, color) = when (item.status) {
        InvoiceStatus.PAID -> "Πληρωμένο" to LocalExtraColors.current.ok
        InvoiceStatus.PARTIAL -> "Μένουν ${formatCents(item.leftCents)}" to MaterialTheme.colorScheme.tertiary
        InvoiceStatus.UNPAID -> "Απλήρωτο" to MaterialTheme.colorScheme.error
    }
    HistoryInvoiceRow(
        inv.invoiceDate,
        "Τιμολόγιο ${inv.invoiceNumber}".trim(),
        joinDetails(
            inv.dueDate?.let { "Λήξη ${formatDate(it)}" }.orEmpty(),
            inv.notes,
            inv.lines.joinToString(", ") { if (it.partId == null && it.quantity == 1) it.name else "${it.quantity} × ${it.name}" },
        ),
        status,
        color,
        inv.amountCents,
        marked,
        onOpen,
        onDelete,
    )
}

@Composable
private fun SupplierDialog(
    state: SuppliersViewModel.SupplierDialogState,
    others: List<Supplier>,
    onSave: (SupplierInput) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val editing = state.editing
    var name by rememberSaveable { mutableStateOf(editing?.supplier?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(editing?.supplier?.phone ?: "") }
    var notes by rememberSaveable { mutableStateOf(editing?.supplier?.notes ?: "") }
    var isExpense by rememberSaveable { mutableStateOf(editing?.supplier?.isExpense ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(SupplierInput(name.trim(), phone.trim(), notes.trim(), isExpense))

    fun check() {
        error = if (name.isBlank()) "Συμπληρώστε το όνομα."
        else tooLongError("Όνομα", name, 200) ?: tooLongError("Τηλέφωνο", phone, 40)
        if (error == null) {
            val same = others.firstOrNull { it.id != editing?.supplier?.id && sameName(it.name, name) }
            doubts = if (same == null || name.trim() == editing?.supplier?.name) emptyList()
            else listOf("Υπάρχει ήδη προμηθευτής «${same.name}»" + (if (same.phone.isNotBlank()) " με τηλέφωνο ${same.phone}." else "."))
            if (doubts.isEmpty()) submit()
        }
    }

    Popup(
        if (editing == null) "Νέος προμηθευτής" else "Επεξεργασία προμηθευτή",
        onClose,
        actions = {
            if (editing != null) {
                PlainButton("Διαγραφή", { confirmDelete = true }, danger = true)
                Spacer(Modifier.weight(1f))
            }
            PlainButton("Άκυρο", onClose)
            MainButton("Αποθήκευση", ::check)
        },
    ) {
        Field(name, { name = it }, label = "Όνομα")
        Field(phone, { phone = it }, label = "Τηλέφωνο (προαιρετικό)")
        Field(notes, { notes = it }, label = "Σημειώσεις (προαιρετικό)", minLines = 2)
        LabeledBox("Τι έχουν τα τιμολόγιά του") {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PlainButton("Ανταλλακτικά", { isExpense = false }, Modifier.weight(1f), selected = !isExpense)
                PlainButton("Έξοδα (ΔΕΗ, νερό)", { isExpense = true }, Modifier.weight(1f), selected = isExpense)
            }
        }
        error?.let { ErrorText(it) }
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }

    if (confirmDelete && editing != null) {
        MessagePopup(
            "Διαγραφή προμηθευτή;",
            "«${editing.supplier.name}» θα αφαιρεθεί από τη λίστα. Το ιστορικό του διατηρείται." +
                (if (editing.owedCents > 0) "\n\nΠροσοχή: του χρωστάτε ακόμη ${formatCents(editing.owedCents)}, και το ποσό δεν θα φαίνεται πια." else ""),
            onClose = { confirmDelete = false },
        ) {
            PlainButton("Άκυρο", { confirmDelete = false })
            MainButton("Διαγραφή", { onDelete(editing.supplier.id) })
        }
    }
}

@Composable
private fun PaymentDialog(
    ownerName: String,
    outstandingInvoices: List<SupplierInvoiceWithStatus>,
    owedCents: Long,
    onSave: (SupplierPaymentInput) -> Unit,
    onClose: () -> Unit,
) {
    var date by remember { mutableStateOf(formatDate(LocalDate.now())) }
    var amount by remember { mutableStateOf("") }
    val amountFocus = remember { FocusRequester() }
    var notes by remember { mutableStateOf("") }
    var selectedInvoice by remember { mutableStateOf<SupplierInvoiceWithStatus?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(SupplierPaymentInput(selectedInvoice?.invoice?.id, parseDate(date)!!, parseEuroToCents(amount)!!, notes.trim()))

    fun check() {
        val parsedDate = parseDate(date)
        val cents = parseEuroToCents(amount)
        error = when {
            parsedDate == null -> "Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026)."
            cents == null || cents <= 0 -> "Το ποσό δεν είναι έγκυρο (π.χ. 50,00)."
            else -> null
        }
        if (error == null) {
            doubts = listOfNotNull(dateWarning(parsedDate!!), overpayWarning(cents!!, owedCents))
            if (doubts.isEmpty()) submit()
        }
    }

    fun text(it: SupplierInvoiceWithStatus?) =
        if (it == null) "Γενική πληρωμή (χωρίς συγκεκριμένο τιμολόγιο)"
        else "Τιμολόγιο${if (it.invoice.invoiceNumber.isNotBlank()) " ${it.invoice.invoiceNumber}" else ""} ${formatDate(it.invoice.invoiceDate)} — ${formatCents(it.leftCents)} υπόλοιπο"

    Popup(
        "Νέα πληρωμή  ·  $ownerName",
        onClose,
        width = 500.dp,
        firstFocus = amountFocus,
        actions = {
            PlainButton("Άκυρο", onClose)
            MainButton("Αποθήκευση", ::check)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (owedCents < 0) "Προπληρωμένο υπόλοιπο" else "Οφειλή", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                formatCents(abs(owedCents)),
                style = MaterialTheme.typography.titleLarge,
                color = if (owedCents > 0) MaterialTheme.colorScheme.error else LocalExtraColors.current.ok,
            )
        }
        SelectField(
            text(selectedInvoice),
            (listOf(null) + outstandingInvoices).map { text(it) to { selectedInvoice = it } },
            label = "Εφαρμογή σε",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(date, { date = it }, Modifier.weight(1f), label = "Ημερομηνία (ηη/μμ/χχχχ)")
            Field(amount, { amount = it }, Modifier.weight(1f).focusRequester(amountFocus), label = "Ποσό €")
        }
        Field(notes, { notes = it }, label = "Σημειώσεις (προαιρετικό)", minLines = 2)
        error?.let { ErrorText(it) }
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }
}
