package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobro.data.CustomerChargeWithStatus
import gr.motobro.data.CustomerChargeInput
import gr.motobro.data.CustomerInput
import gr.motobro.data.CustomerLedger
import gr.motobro.data.CustomerPaymentInput
import gr.motobro.data.CustomerRepository
import gr.motobro.data.CustomerWithBalance
import gr.motobro.data.InsufficientStockException
import gr.motobro.data.InvoiceGoneException
import gr.motobro.data.Part
import gr.motobro.data.PaidByOthersException
import gr.motobro.data.PartDeletedException
import gr.motobro.data.PartInput
import gr.motobro.data.PartRepository
import gr.motobro.data.PartWithFitments
import gr.motobro.data.VAT_RATE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

class CustomersViewModel(
    private val repo: CustomerRepository,
    private val partRepo: PartRepository,
    private val scope: CoroutineScope,
) {
    var allCustomers by mutableStateOf(listOf<CustomerWithBalance>())
        private set
    var query by mutableStateOf("")
    // Here and not on the page, so it stays after an invoice is opened and closed.
    var historyFilter by mutableStateOf(HistoryFilter.ALL)
    var period by mutableStateOf<Period>(Period.Preset.ALL)
    val keys = AccountKeys()
    var loading by mutableStateOf(true)
        private set

    var selectedCustomerId by mutableStateOf<Long?>(null)
        private set
    var ledger by mutableStateOf<CustomerLedger?>(null)
        private set

    var customerDialog by mutableStateOf<CustomerDialogState?>(null)
        private set
    var paymentDialogOpen by mutableStateOf(false)
        private set

    /** The open invoice, null when the list is showing. */
    var draft by mutableStateOf<InvoiceDraft?>(null)
        private set
    var draftError by mutableStateOf<String?>(null)
        private set
    var parts by mutableStateOf(listOf<PartWithFitments>())
        private set
    private var saving = false

    /** Set by the host, because an invoice also changes the stock. */
    var onDataChanged: (() -> Unit)? = null

    data class CustomerDialogState(val editing: CustomerWithBalance?)

    val filteredCustomers: List<CustomerWithBalance>
        get() {
            val q = normalizeForSearch(query.trim())
            if (q.isEmpty()) return allCustomers
            return allCustomers.filter { matchesQuery(it.customer.name, q) || matchesQuery(it.customer.phone, q) }
        }

    fun refresh() = scope.launch {
        allCustomers = repo.listActiveWithBalance()
        loading = false
        selectedCustomerId?.let { loadLedger(it) }
    }

    private suspend fun loadLedger(id: Long) {
        val found = repo.getLedger(id)
        // The arrows can already be on another name.
        if (selectedCustomerId == id) ledger = found
    }

    fun selectCustomer(id: Long) {
        selectedCustomerId = id
        draftError = null
        scope.launch { loadLedger(id) }
    }

    fun closeCustomer() {
        selectedCustomerId = null
        ledger = null
    }

    fun openNewCustomer() { customerDialog = CustomerDialogState(editing = null) }
    fun openEditCustomer(c: CustomerWithBalance) { customerDialog = CustomerDialogState(editing = c) }
    fun closeCustomerDialog() { customerDialog = null }

    fun saveCustomer(input: CustomerInput) {
        val editing = (customerDialog ?: return).editing
        saveOnce {
            if (editing == null) repo.createCustomer(input) else repo.updateCustomer(editing.customer.id, input)
            customerDialog = null
            refresh()
        }
    }

    fun deleteCustomer(id: Long) = scope.launch {
        repo.softDeleteCustomer(id)
        customerDialog = null
        if (selectedCustomerId == id) {
            selectedCustomerId = null
            ledger = null
        }
        refresh()
    }

    /** Starts with VAT for retail, or a price that has it inside would be charged without it. Wholesale starts without. */
    fun openNewInvoice() {
        // Not from the ledger, right after an arrow it can still be the one of the name before.
        val wholesale = allCustomers.firstOrNull { it.customer.id == selectedCustomerId }?.customer?.useWholesale ?: return
        show(InvoiceDraft(id = null, startDate = LocalDate.now(), startVatRate = if (wholesale) 0 else VAT_RATE, selling = true))
    }

    fun open(item: CustomerChargeWithStatus) {
        val charge = item.charge
        // The history can still be the one of the name before.
        if (charge.customerId != selectedCustomerId) return
        show(
            InvoiceDraft(
                id = charge.id,
                startDate = charge.date,
                startNotes = charge.notes,
                startLines = charge.lines,
                startVatRate = if (charge.lines.any { (it.vatRate ?: 0) > 0 }) VAT_RATE else 0,
                selling = true,
                startPaidCents = item.paidCents,
            ),
        )
    }

    private fun show(newDraft: InvoiceDraft) {
        draftError = null
        draft = newDraft
    }

    /** Called when the invoice page shows, as the parts may have changed on their own page. */
    fun loadParts() {
        scope.launch { parts = partRepo.listActive() }
    }

    fun closeDraft() {
        draft = null
        draftError = null
    }

    suspend fun createPart(input: PartInput): Part {
        val id = partRepo.create(input)
        parts = partRepo.listActive()
        onDataChanged?.invoke()
        return parts.first { it.part.id == id }.part
    }

    fun saveDraft() {
        val current = draft ?: return
        val id = selectedCustomerId ?: return
        draftError = current.problem()
        if (draftError != null) return
        change {
            repo.saveCharge(
                id,
                current.id,
                CustomerChargeInput(
                    date = parseDate(current.date)!!,
                    notes = current.notes.trim(),
                    lines = current.lines.map { it.toLine() },
                    removedLineIds = current.removedLineIds,
                    paid = current.paidInput(),
                ),
            )
        }
    }

    fun deleteCharge(id: Long) = change { repo.deleteCharge(id) }

    /** Runs a save or delete once, even if the button is double clicked. */
    private fun change(action: suspend () -> Unit) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                action()
                closeDraft()
                refresh()
                onDataChanged?.invoke()
            } catch (e: InsufficientStockException) {
                draftError = "Δεν υπάρχει αρκετό απόθεμα για «${e.partName}»: διαθέσιμα ${e.available}, χρειάζονται ${e.requested} ακόμη."
            } catch (e: InvoiceGoneException) {
                draftError = "Οι πωλήσεις αυτού του τιμολογίου ακυρώθηκαν και δεν έχει πια είδη. Πατήστε πίσω για έξοδο ή προσθέστε νέο είδος."
            } catch (e: PaidByOthersException) {
                draftError = "Το τιμολόγιο καλύπτεται και από πληρωμή που δεν έγινε μόνο για αυτό. Διαγράψτε πρώτα εκείνη την πληρωμή από το Ιστορικό."
            } catch (e: PartDeletedException) {
                draftError = "Το «${e.partName}» έχει διαγραφεί από τα ανταλλακτικά. Αφαιρέστε το από το τιμολόγιο."
            } finally {
                saving = false
            }
        }
    }

    fun openNewPayment() { paymentDialogOpen = true }
    fun closePaymentDialog() { paymentDialogOpen = false }

    fun savePayment(input: CustomerPaymentInput) {
        val id = selectedCustomerId ?: return
        if (!paymentDialogOpen) return
        saveOnce {
            repo.addPayment(id, input)
            paymentDialogOpen = false
            refresh()
        }
    }

    /** A second click does nothing untill the first save is done. */
    private fun saveOnce(action: suspend () -> Unit) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                action()
            } finally {
                saving = false
            }
        }
    }

    fun deletePayment(id: Long) = scope.launch {
        repo.deletePayment(id)
        refresh()
    }
}
