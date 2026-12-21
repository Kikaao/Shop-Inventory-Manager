package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobro.data.Costs
import gr.motobro.data.CustomerPayment
import gr.motobro.data.CustomerRepository
import gr.motobro.data.SaleRepository
import gr.motobro.data.SaleWithItems
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class AnalysisViewModel(
    private val saleRepo: SaleRepository,
    private val customerRepo: CustomerRepository,
    private val scope: CoroutineScope,
) {
    var sales by mutableStateOf(listOf<SaleWithItems>())
        private set
    var payments by mutableStateOf(listOf<CustomerPayment>())
        private set
    var costs by mutableStateOf(Costs(emptyMap(), emptyMap()))
        private set
    var customerNames by mutableStateOf(mapOf<Long, String>())
        private set
    var period by mutableStateOf<Period>(Period.Preset.TODAY)
    var loading by mutableStateOf(true)
        private set

    /** Called every time the page opens, so the other pages don't have to tell it what changed. */
    fun refresh() = scope.launch {
        costs = saleRepo.listCosts()
        sales = saleRepo.listSales()
        customerNames = customerRepo.listNames()
        payments = customerRepo.listPayments()
        loading = false
    }
}
