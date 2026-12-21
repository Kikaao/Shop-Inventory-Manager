package gr.motobruda.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobruda.data.InsufficientStockException
import gr.motobruda.data.InvoiceDateTakenException
import gr.motobruda.data.Part
import gr.motobruda.data.PartDeletedException
import gr.motobruda.data.PartInput
import gr.motobruda.data.PartRepository
import gr.motobruda.data.PartWithFitments
import gr.motobruda.data.SupplierInput
import gr.motobruda.data.SupplierInvoice
import gr.motobruda.data.SupplierInvoiceInput
import gr.motobruda.data.SupplierLedger
import gr.motobruda.data.SupplierPaymentInput
import gr.motobruda.data.SupplierRepository
import gr.motobruda.data.SupplierWithBalance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

class SuppliersViewModel(
    private val repo: SupplierRepository,
    private val partRepo: PartRepository,
    private val scope: CoroutineScope,
) {
    var allSuppliers by mutableStateOf(listOf<SupplierWithBalance>())
        private set
    var query by mutableStateOf("")
    var loading by mutableStateOf(true)
        private set

    var selectedSupplierId by mutableStateOf<Long?>(null)
        private set
    var ledger by mutableStateOf<SupplierLedger?>(null)
        private set

    var supplierDialog by mutableStateOf<SupplierDialogState?>(null)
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

    data class SupplierDialogState(val editing: SupplierWithBalance?)

    val filteredSuppliers: List<SupplierWithBalance>
        get() {
            val q = normalizeForSearch(query.trim())
            if (q.isEmpty()) return allSuppliers
            return allSuppliers.filter { matchesQuery(it.supplier.name, q) || matchesQuery(it.supplier.phone, q) }
        }

    fun refresh() = scope.launch {
        allSuppliers = repo.listActiveWithBalance()
        loading = false
        selectedSupplierId?.let { ledger = repo.getLedger(it) }
    }

    fun selectSupplier(id: Long) {
        selectedSupplierId = id
        draftError = null
        scope.launch { ledger = repo.getLedger(id) }
    }

    fun openNewSupplier() { supplierDialog = SupplierDialogState(editing = null) }
    fun openEditSupplier(s: SupplierWithBalance) { supplierDialog = SupplierDialogState(editing = s) }
    fun closeSupplierDialog() { supplierDialog = null }

    fun saveSupplier(input: SupplierInput) {
        val editing = (supplierDialog ?: return).editing
        saveOnce {
            if (editing == null) repo.createSupplier(input) else repo.updateSupplier(editing.supplier.id, input)
            supplierDialog = null
            refresh()
        }
    }

    fun deleteSupplier(id: Long) = scope.launch {
        repo.softDeleteSupplier(id)
        supplierDialog = null
        if (selectedSupplierId == id) {
            selectedSupplierId = null
            ledger = null
        }
        refresh()
    }

    /** One invoice per day: opens the one of that day, or starts it. */
    fun openDay(date: LocalDate) = scope.launch {
        val id = selectedSupplierId ?: return@launch
        otherDayDialogOpen = false
        val fresh = repo.getLedger(id)
        ledger = fresh
        val sameDay = fresh.invoices.map { it.invoice }.filter { it.invoiceDate == date }.maxByOrNull { it.id }
        if (sameDay != null) {
            open(sameDay)
        } else {
            show(InvoiceDraft(id = null, startDate = date, startVatRate = fresh.invoices.firstOrNull()?.invoice?.vatRate ?: 0))
        }
    }

    fun open(invoice: SupplierInvoice) {
        show(
            InvoiceDraft(
                id = invoice.id,
                startDate = invoice.invoiceDate,
                startNumber = invoice.invoiceNumber,
                startDueDate = invoice.dueDate,
                startNotes = invoice.notes,
                startVatRate = invoice.vatRate,
                startLines = invoice.lines,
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
        val id = selectedSupplierId ?: return
        draftError = current.problem()
        if (draftError != null) return
        change {
            repo.saveInvoice(
                id,
                current.id,
                SupplierInvoiceInput(
                    invoiceNumber = current.number.trim(),
                    invoiceDate = parseDate(current.date)!!,
                    dueDate = parseDate(current.dueDate),
                    vatRate = current.vatRate,
                    notes = current.notes.trim(),
                    lines = current.lines.map { it.toLine() },
                    removedLineIds = current.removedLineIds,
                ),
            )
        }
    }

    fun deleteInvoice(id: Long) = change { repo.deleteInvoice(id) }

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
                draftError = "Δεν γίνεται να αφαιρεθούν ${e.requested} τεμ. από «${e.partName}», γιατί στο απόθεμα υπάρχουν μόνο ${e.available}."
            } catch (e: InvoiceDateTakenException) {
                draftError = "Υπάρχει ήδη τιμολόγιο για αυτή την ημέρα. Ανοίξτε εκείνο για να προσθέσετε είδη."
            } catch (e: PartDeletedException) {
                draftError = "Το «${e.partName}» έχει διαγραφεί από τα ανταλλακτικά. Αφαιρέστε το από το τιμολόγιο."
            } finally {
                saving = false
            }
        }
    }

    fun openNewPayment() { paymentDialogOpen = true }
    fun closePaymentDialog() { paymentDialogOpen = false }

    fun savePayment(input: SupplierPaymentInput) {
        val id = selectedSupplierId ?: return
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
