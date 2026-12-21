package gr.motobruda.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobruda.data.CustomerRepository
import gr.motobruda.data.CustomerWithBalance
import gr.motobruda.data.InsufficientStockException
import gr.motobruda.data.PartRepository
import gr.motobruda.data.PartWithFitments
import gr.motobruda.data.SaleInput
import gr.motobruda.data.SaleItem
import gr.motobruda.data.SaleRepository
import gr.motobruda.data.SaleWithItems
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class SalesViewModel(
    private val saleRepo: SaleRepository,
    private val partRepo: PartRepository,
    private val customerRepo: CustomerRepository,
    private val scope: CoroutineScope,
) {
    var sales by mutableStateOf(listOf<SaleWithItems>())
        private set
    var availableParts by mutableStateOf(listOf<PartWithFitments>())
        private set
    var customers by mutableStateOf(listOf<CustomerWithBalance>())
        private set
    var loading by mutableStateOf(true)
        private set

    var dialogOpen by mutableStateOf(false)
        private set
    var saleHasItems by mutableStateOf(false)
    val hasUnsavedSale: Boolean get() = dialogOpen && saleHasItems
    var expandedSaleId by mutableStateOf<Long?>(null)

    var query by mutableStateOf("")
    var period by mutableStateOf<Period>(Period.Preset.ALL)

    // Shown at the top of the new-sale dialog when a save fails (e.g. not enough stock).
    var saveError by mutableStateOf<String?>(null)
        private set
    private var saving = false

    /** Callback set by the host so other screens (parts, ledgers) refresh after a sale changes stock/ledgers. */
    var onDataChanged: (() -> Unit)? = null

    /** Set by the host: whose invoice is open on the customers page, if any. */
    var openInvoiceCustomer: () -> Long? = { null }
    var returnError by mutableStateOf<String?>(null)

    fun refresh() = scope.launch {
        sales = saleRepo.listSales()
        availableParts = partRepo.listActive()
        customers = customerRepo.listActiveWithBalance()
        loading = false
    }

    fun openNewSale() {
        saveError = null
        saleHasItems = false
        dialogOpen = true
        // Parts and customers may have changed on their own pages.
        scope.launch {
            availableParts = partRepo.listActive()
            customers = customerRepo.listActiveWithBalance()
        }
    }

    fun closeSaleDialog() {
        dialogOpen = false
        saveError = null
    }

    fun toggleExpand(id: Long) {
        expandedSaleId = if (expandedSaleId == id) null else id
    }

    /** Saves once, even if the button is double clicked. */
    fun saveSale(input: SaleInput) {
        if (saving || !dialogOpen) return
        saving = true
        scope.launch {
            try {
                saleRepo.createSale(input)
                dialogOpen = false
                saveError = null
                refresh()
                onDataChanged?.invoke()
            } catch (e: InsufficientStockException) {
                saveError = "Δεν υπάρχει αρκετό απόθεμα για «${e.partName}»: διαθέσιμα ${e.available}, ζητούνται ${e.requested}."
            } finally {
                saving = false
            }
        }
    }

    fun returnItem(sale: SaleWithItems, item: SaleItem, pieces: Int) {
        // Saving that invoice later would write the old quantity back.
        if (sale.sale.customerId != null && sale.sale.customerId == openInvoiceCustomer()) {
            returnError = "Το τιμολόγιο του πελάτη είναι ανοιχτό στη σελίδα «Πελάτες». Αποθηκεύστε το ή κλείστε το πρώτα."
            return
        }
        if (saving) return
        saving = true
        scope.launch {
            try {
                saleRepo.returnItem(item.id, pieces)
                refresh()
                onDataChanged?.invoke()
            } finally {
                saving = false
            }
        }
    }

    fun deleteSale(id: Long) = scope.launch {
        saleRepo.deleteSale(id)
        expandedSaleId = null
        refresh()
        onDataChanged?.invoke()
    }
}
