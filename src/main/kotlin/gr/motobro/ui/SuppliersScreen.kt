package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
            onCreatePart = vm::createPart,
            onSave = vm::saveDraft,
            onDelete = { draft.id?.let(vm::deleteInvoice) },
            onClose = vm::closeDraft,
        )
        return
    }

    AccountPage(
        title = "Προμηθευτές",
        search = vm.query,
        onSearch = { vm.query = it },
        searchHint = "Αναζήτηση προμηθευτή",
        onNew = vm::openNewSupplier,
        list = {
            when {
                vm.loading -> Loading()
                vm.filteredSuppliers.isEmpty() -> Text(
                    if (vm.allSuppliers.isEmpty()) "Δεν υπάρχουν προμηθευτές ακόμη." else "Δεν βρέθηκε τίποτα για «${vm.query}».",
                    Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyColumn {
                    items(vm.filteredSuppliers, key = { it.supplier.id }) {
                        AccountRow(
                            it.supplier.name,
                            it.supplier.phone,
                            it.owedCents,
                            selected = it.supplier.id == vm.selectedSupplierId,
                            onClick = { vm.selectSupplier(it.supplier.id) },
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
    if (vm.otherDayDialogOpen) {
        OtherDayDialog(onOpen = { vm.openDay(it) }, onClose = { vm.otherDayDialogOpen = false })
    }
    if (vm.paymentDialogOpen) {
        val outstandingInvoices = vm.ledger?.invoices?.filter { it.status != InvoiceStatus.PAID }.orEmpty()
        PaymentDialog(vm.ledger?.supplier?.name.orEmpty(), outstandingInvoices, vm.ledger?.owedCents ?: 0, onSave = vm::savePayment, onClose = vm::closePaymentDialog)
    }
}

private sealed class LedgerEntry(val date: LocalDate) {
    class InvoiceEntry(val item: SupplierInvoiceWithStatus) : LedgerEntry(item.invoice.invoiceDate)
    class PaymentEntry(val item: SupplierPayment) : LedgerEntry(item.date)
}

@Composable
private fun SupplierLedgerView(ledger: gr.motobro.data.SupplierLedger, vm: SuppliersViewModel) {
    var entryToDelete by remember { mutableStateOf<LedgerEntry?>(null) }

    val entries = (ledger.invoices.map { LedgerEntry.InvoiceEntry(it) } + ledger.payments.map { LedgerEntry.PaymentEntry(it) })
        .sortedByDescending { it.date }

    AccountView(
        name = ledger.supplier.name,
        details = ledger.supplier.phone,
        owedCents = ledger.owedCents,
        prepaidLabel = "Προπληρωμένο υπόλοιπο",
        error = vm.draftError,
        onNewInvoice = { vm.openNewInvoice() },
        onOtherDay = { vm.otherDayDialogOpen = true },
        onPayment = vm::openNewPayment,
        onEdit = { vm.openEditSupplier(SupplierWithBalance(ledger.supplier, ledger.owedCents)) },
        isEmpty = entries.isEmpty(),
    ) {
        items(entries, key = { entry ->
            when (entry) {
                is LedgerEntry.InvoiceEntry -> "inv-${entry.item.invoice.id}"
                is LedgerEntry.PaymentEntry -> "pay-${entry.item.id}"
            }
        }) { entry ->
            when (entry) {
                is LedgerEntry.InvoiceEntry -> InvoiceRow(entry.item, onOpen = { vm.open(entry.item.invoice) }, onDelete = { entryToDelete = entry })
                is LedgerEntry.PaymentEntry -> HistoryPaymentRow(
                    entry.date,
                    "Πληρωμή",
                    joinDetails(paidForText(ledger.paidDates[entry.item.id].orEmpty()), entry.item.notes),
                    entry.item.amountCents,
                    onDelete = { entryToDelete = entry },
                )
            }
        }
    }

    entryToDelete?.let { entry ->
        if (entry is LedgerEntry.InvoiceEntry) {
            DeleteInvoiceDialog(
                buying = true,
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
private fun InvoiceRow(item: SupplierInvoiceWithStatus, onOpen: () -> Unit, onDelete: () -> Unit) {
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
            inv.lines.joinToString(", ") { "${it.quantity} × ${it.name}" },
        ),
        status,
        color,
        inv.amountCents,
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
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(SupplierInput(name.trim(), phone.trim(), notes.trim()))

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
            Field(amount, { amount = it }, Modifier.weight(1f), label = "Ποσό €")
        }
        Field(notes, { notes = it }, label = "Σημειώσεις (προαιρετικό)", minLines = 2)
        error?.let { ErrorText(it) }
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }
}
