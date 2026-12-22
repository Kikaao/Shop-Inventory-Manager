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
import gr.motobro.data.ChargeStatus
import gr.motobro.data.Customer
import gr.motobro.data.CustomerChargeWithStatus
import gr.motobro.data.CustomerInput
import gr.motobro.data.CustomerLedger
import gr.motobro.data.CustomerPayment
import gr.motobro.data.CustomerPaymentInput
import gr.motobro.data.CustomerWithBalance
import gr.motobro.data.sameName
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun CustomersScreen(vm: CustomersViewModel) {
    val draft = vm.draft
    val owner = vm.ledger?.customer
    if (draft != null && owner != null) {
        LaunchedEffect(Unit) { vm.loadParts() }
        InvoiceEditor(
            ownerName = owner.name,
            draft = draft,
            parts = vm.parts,
            buying = false,
            priceOf = { if (owner.useWholesale && it.wholesalePriceCents > 0) it.wholesalePriceCents else it.retailPriceCents },
            error = vm.draftError,
            onCreatePart = vm::createPart,
            onSave = vm::saveDraft,
            onDelete = { draft.id?.let(vm::deleteCharge) },
            onClose = vm::closeDraft,
        )
        return
    }

    AccountPage(
        title = "Πελάτες",
        search = vm.query,
        onSearch = { vm.query = it },
        searchHint = "Όνομα ή τηλέφωνο",
        onNew = vm::openNewCustomer,
        list = {
            when {
                vm.loading -> Loading()
                vm.filteredCustomers.isEmpty() -> Text(
                    if (vm.allCustomers.isEmpty()) "Δεν υπάρχουν πελάτες ακόμη." else "Δεν βρέθηκε τίποτα για «${vm.query}».",
                    Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyColumn {
                    items(vm.filteredCustomers, key = { it.customer.id }) {
                        AccountRow(
                            it.customer.name,
                            it.customer.phone,
                            it.owedCents,
                            selected = it.customer.id == vm.selectedCustomerId,
                            onClick = { vm.selectCustomer(it.customer.id) },
                        )
                    }
                }
            }
        },
    ) {
        val ledger = vm.ledger
        when {
            vm.selectedCustomerId == null -> EmptyText("Επιλέξτε πελάτη από τη λίστα.")
            ledger == null -> Loading()
            else -> CustomerLedgerView(ledger, vm)
        }
    }

    vm.customerDialog?.let { state ->
        CustomerDialog(
            state = state,
            others = vm.allCustomers.map { it.customer },
            onSave = vm::saveCustomer,
            onDelete = vm::deleteCustomer,
            onClose = vm::closeCustomerDialog,
        )
    }
    if (vm.otherDayDialogOpen) {
        OtherDayDialog(onOpen = { vm.openDay(it) }, onClose = { vm.otherDayDialogOpen = false })
    }
    if (vm.paymentDialogOpen) {
        val outstandingCharges = vm.ledger?.charges?.filter { it.status != ChargeStatus.PAID }.orEmpty()
        CustomerPaymentDialog(vm.ledger?.customer?.name.orEmpty(), outstandingCharges, vm.ledger?.owedCents ?: 0, onSave = vm::savePayment, onClose = vm::closePaymentDialog)
    }
}

private sealed class CustLedgerEntry(val date: LocalDate) {
    class ChargeEntry(val item: CustomerChargeWithStatus) : CustLedgerEntry(item.charge.date)
    class PaymentEntry(val item: CustomerPayment) : CustLedgerEntry(item.date)
}

@Composable
private fun CustomerLedgerView(ledger: gr.motobro.data.CustomerLedger, vm: CustomersViewModel) {
    var entryToDelete by remember { mutableStateOf<CustLedgerEntry?>(null) }

    val entries = (ledger.charges.map { CustLedgerEntry.ChargeEntry(it) } + ledger.payments.map { CustLedgerEntry.PaymentEntry(it) })
        .sortedByDescending { it.date }

    AccountView(
        name = ledger.customer.name,
        details = listOf(ledger.customer.phone, if (ledger.customer.useWholesale) "τιμές χονδρικής" else "")
            .filter { it.isNotBlank() }.joinToString("  ·  "),
        owedCents = ledger.owedCents,
        prepaidLabel = "Πιστωτικό υπόλοιπο",
        error = vm.draftError,
        onNewInvoice = { vm.openNewInvoice() },
        onOtherDay = { vm.otherDayDialogOpen = true },
        onPayment = vm::openNewPayment,
        onEdit = { vm.openEditCustomer(CustomerWithBalance(ledger.customer, ledger.owedCents)) },
        isEmpty = entries.isEmpty(),
    ) {
        items(entries, key = { entry ->
            when (entry) {
                is CustLedgerEntry.ChargeEntry -> "chg-${entry.item.charge.id}"
                is CustLedgerEntry.PaymentEntry -> "pay-${entry.item.id}"
            }
        }) { entry ->
            when (entry) {
                is CustLedgerEntry.ChargeEntry -> ChargeRow(entry.item, onOpen = { vm.open(entry.item.charge) }, onDelete = { entryToDelete = entry })
                is CustLedgerEntry.PaymentEntry -> HistoryPaymentRow(
                    entry.date,
                    if (entry.item.byCard) "Πληρωμή με κάρτα" else "Πληρωμή με μετρητά",
                    joinDetails(paidForText(ledger.paidDates[entry.item.id].orEmpty()), entry.item.notes),
                    entry.item.amountCents,
                    onDelete = { entryToDelete = entry },
                )
            }
        }
    }

    entryToDelete?.let { entry ->
        if (entry is CustLedgerEntry.ChargeEntry) {
            DeleteInvoiceDialog(
                buying = false,
                onConfirm = { vm.deleteCharge(entry.item.charge.id); entryToDelete = null },
                onDismiss = { entryToDelete = null },
            )
            return
        }
        MessagePopup("Διαγραφή εγγραφής;", "Η πληρωμή θα διαγραφεί.", onClose = { entryToDelete = null }) {
            PlainButton("Άκυρο", { entryToDelete = null })
            MainButton("Διαγραφή", {
                if (entry is CustLedgerEntry.PaymentEntry) vm.deletePayment(entry.item.id)
                entryToDelete = null
            })
        }
    }
}

@Composable
private fun ChargeRow(item: CustomerChargeWithStatus, onOpen: () -> Unit, onDelete: () -> Unit) {
    val (status, color) = when (item.status) {
        ChargeStatus.PAID -> "Εξοφλημένο" to LocalExtraColors.current.ok
        ChargeStatus.PARTIAL -> "Μένουν ${formatCents(item.leftCents)}" to MaterialTheme.colorScheme.tertiary
        ChargeStatus.UNPAID -> "Ανεξόφλητο" to MaterialTheme.colorScheme.error
    }
    HistoryInvoiceRow(
        item.charge.date,
        "Τιμολόγιο",
        joinDetails(item.charge.notes, item.charge.lines.joinToString(", ") { "${it.quantity} × ${it.name}" }),
        status,
        color,
        item.charge.amountCents,
        onOpen,
        onDelete,
    )
}

@Composable
private fun CustomerDialog(
    state: CustomersViewModel.CustomerDialogState,
    others: List<Customer>,
    onSave: (CustomerInput) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val editing = state.editing
    var name by rememberSaveable { mutableStateOf(editing?.customer?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(editing?.customer?.phone ?: "") }
    var notes by rememberSaveable { mutableStateOf(editing?.customer?.notes ?: "") }
    var useWholesale by rememberSaveable { mutableStateOf(editing?.customer?.useWholesale ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(CustomerInput(name.trim(), phone.trim(), notes.trim(), useWholesale))

    fun check() {
        error = if (name.isBlank()) "Συμπληρώστε το όνομα."
        else tooLongError("Όνομα", name, 200) ?: tooLongError("Τηλέφωνο", phone, 40)
        if (error == null) {
            val same = others.firstOrNull { it.id != editing?.customer?.id && sameName(it.name, name) }
            doubts = if (same == null || name.trim() == editing?.customer?.name) emptyList()
            else listOf("Υπάρχει ήδη πελάτης «${same.name}»" + (if (same.phone.isNotBlank()) " με τηλέφωνο ${same.phone}." else "."))
            if (doubts.isEmpty()) submit()
        }
    }

    Popup(
        if (editing == null) "Νέος πελάτης" else "Επεξεργασία πελάτη",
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
        LabeledBox("Τιμές στα τιμολόγιά του") {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PlainButton("Λιανική", { useWholesale = false }, Modifier.weight(1f), selected = !useWholesale)
                PlainButton("Χονδρική", { useWholesale = true }, Modifier.weight(1f), selected = useWholesale)
            }
        }
        error?.let { ErrorText(it) }
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }

    if (confirmDelete && editing != null) {
        MessagePopup(
            "Διαγραφή πελάτη;",
            "«${editing.customer.name}» θα αφαιρεθεί από τη λίστα. Το ιστορικό του διατηρείται." +
                (if (editing.owedCents > 0) "\n\nΠροσοχή: χρωστάει ακόμη ${formatCents(editing.owedCents)}, και το ποσό δεν θα φαίνεται πια." else ""),
            onClose = { confirmDelete = false },
        ) {
            PlainButton("Άκυρο", { confirmDelete = false })
            MainButton("Διαγραφή", { onDelete(editing.customer.id) })
        }
    }
}

@Composable
private fun CustomerPaymentDialog(
    ownerName: String,
    outstandingCharges: List<CustomerChargeWithStatus>,
    owedCents: Long,
    onSave: (CustomerPaymentInput) -> Unit,
    onClose: () -> Unit,
) {
    var date by remember { mutableStateOf(formatDate(LocalDate.now())) }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var byCard by remember { mutableStateOf(false) }
    var selectedCharge by remember { mutableStateOf<CustomerChargeWithStatus?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(CustomerPaymentInput(selectedCharge?.charge?.id, parseDate(date)!!, parseEuroToCents(amount)!!, notes.trim(), byCard))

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

    fun text(it: CustomerChargeWithStatus?) =
        if (it == null) "Γενική πληρωμή (μειώνει το παλαιότερο υπόλοιπο)"
        else "Τιμολόγιο ${formatDate(it.charge.date)} — ${formatCents(it.leftCents)} υπόλοιπο"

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
            Text(if (owedCents < 0) "Πιστωτικό υπόλοιπο" else "Οφειλή", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                formatCents(abs(owedCents)),
                style = MaterialTheme.typography.titleLarge,
                color = if (owedCents > 0) MaterialTheme.colorScheme.error else LocalExtraColors.current.ok,
            )
        }
        SelectField(
            text(selectedCharge),
            (listOf(null) + outstandingCharges).map { text(it) to { selectedCharge = it } },
            label = "Εφαρμογή σε",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(date, { date = it }, Modifier.weight(1f), label = "Ημερομηνία (ηη/μμ/χχχχ)")
            Field(amount, { amount = it }, Modifier.weight(1f), label = "Ποσό €")
        }
        LabeledBox("Τρόπος") {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PlainButton("Μετρητά", { byCard = false }, Modifier.weight(1f), selected = !byCard)
                PlainButton("Κάρτα", { byCard = true }, Modifier.weight(1f), selected = byCard)
            }
        }
        Field(notes, { notes = it }, label = "Σημειώσεις (προαιρετικό)", minLines = 2)
        error?.let { ErrorText(it) }
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }
}
