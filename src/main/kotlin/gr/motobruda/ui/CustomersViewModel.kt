package gr.motobruda.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobruda.data.CustomerCharge
import gr.motobruda.data.CustomerChargeInput
import gr.motobruda.data.CustomerInput
import gr.motobruda.data.CustomerLedger
import gr.motobruda.data.CustomerPaymentInput
import gr.motobruda.data.CustomerRepository
import gr.motobruda.data.CustomerWithBalance
import gr.motobruda.data.InsufficientStockException
import gr.motobruda.data.InvoiceDateTakenException
import gr.motobruda.data.InvoiceGoneException
import gr.motobruda.data.Part
import gr.motobruda.data.PartDeletedException
import gr.motobruda.data.PartInput
import gr.motobruda.data.PartRepository
import gr.motobruda.data.PartWithFitments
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
    var otherDayDialogOpen by mutableStateOf(false)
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
        selectedCustomerId?.let { ledger = repo.getLedger(it) }
    }

    fun selectCustomer(id: Long) {
        selectedCustomerId = id
        draftError = null
        scope.launch { ledger = repo.getLedger(id) }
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

    /** One invoice per day: opens the one of that day, or starts it. */
    fun openDay(date: LocalDate) = scope.launch {
        val id = selectedCustomerId ?: return@launch
        otherDayDialogOpen = false
        val fresh = repo.getLedger(id)
        ledger = fresh
        val sameDay = fresh.charges.map { it.charge }.filter { it.date == date }.maxByOrNull { it.id }
        if (sameDay != null) {
            open(sameDay)
        } else {
            show(InvoiceDraft(id = null, startDate = date))
        }
    }

    fun open(charge: CustomerCharge) {
        show(
            InvoiceDraft(
                id = charge.id,
                startDate = charge.date,
                startNotes = charge.notes,
                startLines = charge.lines,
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
            } catch (e: InvoiceDateTakenException) {
                draftError = "Υπάρχει ήδη τιμολόγιο για αυτή την ημέρα. Ανοίξτε εκείνο για να προσθέσετε είδη."
            } catch (e: InvoiceGoneException) {
                draftError = "Οι πωλήσεις αυτού του τιμολογίου ακυρώθηκαν και δεν έχει πια είδη. Πατήστε πίσω για έξοδο ή προσθέστε νέο είδος."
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
