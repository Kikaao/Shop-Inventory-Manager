package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobro.data.InsufficientStockException
import gr.motobro.data.Part
import gr.motobro.data.PartDeletedException
import gr.motobro.data.PartInput
import gr.motobro.data.PartRepository
import gr.motobro.data.PartWithFitments
import gr.motobro.data.SupplierInput
import gr.motobro.data.SupplierInvoice
import gr.motobro.data.SupplierInvoiceInput
import gr.motobro.data.SupplierLedger
import gr.motobro.data.SupplierPaymentInput
import gr.motobro.data.SupplierRepository
import gr.motobro.data.SupplierWithBalance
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
    /** partId -> the code of the selected supplier, to fill in new invoice lines. */
    var supplierCodes by mutableStateOf(mapOf<Long, String>())
        private set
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

    fun openNewInvoice() = scope.launch {
        val id = selectedSupplierId ?: return@launch
        val fresh = repo.getLedger(id)
        ledger = fresh
        startInvoice(LocalDate.now(), fresh)
    }

    // Most suppliers write their prices the same way every time, so the VAT starts like the last invoice.
    private fun startInvoice(date: LocalDate, fresh: SupplierLedger) =
        show(InvoiceDraft(id = null, startDate = date, startVatRate = fresh.invoices.firstOrNull()?.invoice?.vatRate ?: 0))

    /** Opens the newest invoice of that day, or starts one if there is nothing yet. */
    fun openDay(date: LocalDate) = scope.launch {
        val id = selectedSupplierId ?: return@launch
        otherDayDialogOpen = false
        val fresh = repo.getLedger(id)
        ledger = fresh
        val sameDay = fresh.invoices.map { it.invoice }.filter { it.invoiceDate == date }.maxByOrNull { it.id }
        if (sameDay != null) {
            open(sameDay)
        } else {
            startInvoice(date, fresh)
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
        val id = selectedSupplierId
        scope.launch {
            supplierCodes = repo.offersByPart().mapValues { (_, offers) ->
                offers.firstOrNull { it.supplier.id == id }?.code ?: ""
            }
            parts = partRepo.listActive()
        }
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
