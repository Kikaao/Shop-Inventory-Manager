package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobro.data.Part
import gr.motobro.data.PaymentType
import java.time.LocalDate

/** Editable line of the new sale. qty/price are observable so edits recompose the total. */
class SaleLineState(part: Part, wholesale: Boolean) {
    val partId = part.id
    val name = part.name
    val sku = part.sku
    val unitCostCents = part.costPriceCents
    val costVatRate = part.costVatRate.takeIf { it > 0 }
    private val retailPriceCents = part.retailPriceCents
    private val wholesalePriceCents = part.wholesalePriceCents

    var qty by mutableStateOf("1")
    private var suggestedPrice = priceText(wholesale)
    var price by mutableStateOf(suggestedPrice)

    val lineTotalCents: Long
        get() = (parseEuroToCents(price) ?: 0L) * (qty.toIntOrNull() ?: 0)

    /** Follows the customer's prices, but keeps a price that was typed by hand. */
    fun suggestPrice(wholesale: Boolean) {
        val before = suggestedPrice
        suggestedPrice = priceText(wholesale)
        if (price == before) price = suggestedPrice
    }

    private fun priceText(wholesale: Boolean) =
        centsToEditText(if (wholesale && wholesalePriceCents > 0) wholesalePriceCents else retailPriceCents)
}

/** The open sale. Nothing goes to the database untill it's registered. */
class SaleDraft {
    val lines = mutableStateListOf<SaleLineState>()
    var date by mutableStateOf(formatDate(LocalDate.now()))
    var paymentType by mutableStateOf(PaymentType.CASH)
    // Only the id, because the customer can be changed or deleted while the sale is open.
    var customerId by mutableStateOf<Long?>(null)
    var notes by mutableStateOf("")

    val totalCents: Long get() = lines.sumOf { it.lineTotalCents }
    val pieces: Int get() = lines.sumOf { it.qty.toIntOrNull() ?: 0 }
}
