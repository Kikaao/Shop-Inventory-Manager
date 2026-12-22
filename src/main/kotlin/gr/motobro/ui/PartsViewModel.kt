package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobro.data.DuplicateSkuException
import gr.motobro.data.PartInput
import gr.motobro.data.PartRepository
import gr.motobro.data.PartWithFitments
import gr.motobro.data.PartOffer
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
    /** partId -> supplierId, picked by hand for parts that have more than one supplier. */
    private val picked = mutableStateMapOf<Long, Long>()

    /** Null when there is no supplier, or there are more and nobody picked yet. */
    fun offerFor(partId: Long): PartOffer? {
        val offers = offersByPart[partId].orEmpty()
        return offers.singleOrNull() ?: offers.firstOrNull { it.supplier.id == picked[partId] }
    }

    fun pickSupplier(partId: Long, supplierId: Long) { picked[partId] = supplierId }
    fun unpickSupplier(partId: Long) { picked.remove(partId) }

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
