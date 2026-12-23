package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobro.data.DuplicateSkuException
import gr.motobro.data.Part
import gr.motobro.data.PartInput
import gr.motobro.data.PartRepository
import gr.motobro.data.PartWithFitments
import gr.motobro.data.PartOffer
import gr.motobro.data.Supplier
import gr.motobro.data.SupplierRepository
import gr.motobro.data.nameKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class PartsViewModel(
    private val repo: PartRepository,
    private val supplierRepo: SupplierRepository,
    private val scope: CoroutineScope,
) {
    var allParts by mutableStateOf(listOf<PartWithFitments>())
        private set
    var query by mutableStateOf("")
    var categoryFilter by mutableStateOf<String?>(null) // null = all categories
    var loading by mutableStateOf(true)
        private set
    private var saving = false

    /** For the order list, who each part was bought from. */
    var offersByPart by mutableStateOf(mapOf<Long, List<PartOffer>>())
        private set
    var suppliers by mutableStateOf(listOf<Supplier>())
        private set
    /** partId -> supplierId, picked for this order only. Null = ask again, even if the part has its own supplier. */
    private val picked = mutableStateMapOf<Long, Long?>()

    /** The one chosen on the part, or else the one of the newest invoice. */
    fun supplierOf(part: Part): Supplier? {
        val offers = offersByPart[part.id].orEmpty()
        return (offers.firstOrNull { it.supplier.id == part.supplierId } ?: offers.firstOrNull())?.supplier
    }

    /** The one of the newest invoice, null if the part was never on an invoice. */
    fun invoiceSupplierOf(part: Part): Supplier? = offersByPart[part.id].orEmpty().firstOrNull { it.onInvoice }?.supplier

    /** Null when there is no supplier, or there are more and nobody picked yet. */
    fun offerFor(part: Part): PartOffer? {
        val offers = offersByPart[part.id].orEmpty()
        val wanted = if (part.id in picked) picked[part.id] else part.supplierId
        return offers.singleOrNull() ?: offers.firstOrNull { it.supplier.id == wanted }
    }

    fun pickSupplier(partId: Long, supplierId: Long) { picked[partId] = supplierId }
    fun unpickSupplier(partId: Long) { picked[partId] = null }

    // Ticked on the low stock page. An invoice has one supplier, so only parts of one can be ticked.
    private var tickedIds by mutableStateOf(setOf<Long>())
    var tickedSupplier by mutableStateOf<Long?>(null)
        private set

    /** Only what is still on the list, as the stock or the supplier may have changed since. */
    val tickedParts: List<Part>
        get() = lowStockParts.map { it.part }.filter { it.id in tickedIds && offerFor(it)?.supplier?.id == tickedSupplier }

    fun tick(supplierId: Long, partIds: List<Long>, on: Boolean) {
        val before = if (tickedSupplier == supplierId) tickedIds else emptySet()
        tickedSupplier = supplierId
        tickedIds = if (on) before + partIds else before - partIds.toSet()
    }

    fun clearTicks() { tickedIds = emptySet() }

    /** Distinct non-blank categories currently in use, for the filter and the dialog suggestions. */
    val categories: List<String>
        get() = categoriesOf(allParts)

    // Dialog state: null = closed; editing == null inside DialogState = new part.
    var dialog by mutableStateOf<DialogState?>(null)
        private set

    data class DialogState(val editing: PartWithFitments?, val error: String? = null)

    val filteredParts: List<PartWithFitments>
        get() {
            val category = categoryFilter?.let { nameKey(it) }
            return allParts.filter { pw ->
                val matchesCategory = category == null || nameKey(pw.part.category) == category
                matchesCategory && matchesPart(pw, query)
            }
        }

    // Most depleted relative to its own threshold first (quantity - threshold is most negative).
    val lowStockParts: List<PartWithFitments>
        get() = allParts
            .filter { it.part.isLowStock }
            .sortedBy { it.part.quantity - (it.part.lowStockThreshold ?: 0) }

    fun refresh() = scope.launch {
        allParts = repo.listActive()
        offersByPart = supplierRepo.offersByPart()
        suppliers = supplierRepo.listActiveWithBalance().map { it.supplier }.filter { !it.isExpense }
        // The filter's button is gone with its last part, so nobody could turn it off.
        if (categoryFilter !in categories) categoryFilter = null
        loading = false
    }

    fun openNew() { dialog = DialogState(editing = null) }
    fun openEdit(part: PartWithFitments) { dialog = DialogState(editing = part) }
    fun closeDialog() { dialog = null }

    /** Saves once, even if the button is double clicked. */
    fun save(input: PartInput) {
        val current = dialog ?: return
        if (saving) return
        saving = true
        scope.launch {
            try {
                val editing = current.editing
                if (editing == null) repo.create(input) else repo.update(editing.part.id, input)
                // A supplier that was just chosen on the part wins over an older pick.
                if (editing != null && editing.part.supplierId != input.supplierId) picked.remove(editing.part.id)
                dialog = null
                refresh()
            } catch (e: DuplicateSkuException) {
                dialog = current.copy(error = "Ο κωδικός «${e.sku}» υπάρχει ήδη: ${e.existing}.")
            } finally {
                saving = false
            }
        }
    }

    fun delete(id: Long) = scope.launch {
        repo.softDelete(id)
        dialog = null
        refresh()
    }
}
