package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import gr.motobro.data.Part
import gr.motobro.data.PaymentType
import gr.motobro.data.vatOf
import gr.motobro.data.withoutVat
import java.time.LocalDate

/**
 * Editable line of the new sale. qty/price are observable so edits recompose the total.
 * Like on an invoice, the page shows the price without VAT and what gets saved is what the customer pays.
 */
class SaleLineState(private val draft: SaleDraft, part: Part, wholesale: Boolean) {
    val partId = part.id
    val name = part.name
    val sku = part.sku
    val unitCostCents = part.costPriceCents
    val costVatRate = part.costVatRate.takeIf { it > 0 }
    private val retailPriceCents = part.retailPriceCents
    private val wholesalePriceCents = part.wholesalePriceCents
    private val partRate = part.vatRate

    var qty by mutableStateOf("1")
    private var suggested = suggestion(wholesale)
    var price by mutableStateOf(suggested.text)
    var vat by mutableStateOf(partRate.toString())
    var justAdded = true
    val qtyFocus = FocusRequester()
    val priceFocus = FocusRequester()

    /** 0 when the sale is without VAT, null when what is typed isn't a rate. */
    val vatRate: Int? get() = if (draft.plusVat) parseVatRate(vat) else 0
    val unitPriceCents: Long?
        get() {
            val typed = parseEuroToCents(price) ?: return null
            val rate = vatRate ?: 0
            // Taking the VAT out and adding it back can lose a cent, so an untouched price stays exact.
            return if (price == suggested.text && rate == suggested.rate) suggested.cents else typed + vatOf(typed, rate)
        }
    val lineTotalCents: Long
        get() = (unitPriceCents ?: 0L) * (qty.toIntOrNull() ?: 0)

    /** Follows the customer's prices, but keeps a price that was typed by hand. */
    fun suggestPrice(wholesale: Boolean) {
        val before = suggested
        suggested = suggestion(wholesale)
        if (price == before.text) price = suggested.text
    }

    /** The retail price has the VAT inside, the wholesale price doesn't. */
    private fun suggestion(wholesale: Boolean) =
        if (wholesale && wholesalePriceCents > 0) Suggested(wholesalePriceCents, 0) else Suggested(retailPriceCents, partRate)

    private class Suggested(val cents: Long, val rate: Int) {
        val text = centsToEditText(withoutVat(cents, rate))
    }
}

/** The open sale. Nothing goes to the database untill it's registered. */
class SaleDraft {
    val lines = mutableStateListOf<SaleLineState>()
    var date by mutableStateOf(formatDate(LocalDate.now()))
    var paymentType by mutableStateOf(PaymentType.CASH)
    // Only the id, because the customer can be changed or deleted while the sale is open.
    var customerId by mutableStateOf<Long?>(null)
    var notes by mutableStateOf("")
    var plusVat by mutableStateOf(true)
        private set
    private var vatPicked = false

    val totalCents: Long get() = lines.sumOf { it.lineTotalCents }
    val netCents: Long get() = lines.sumOf { withoutVat(it.lineTotalCents, it.vatRate ?: 0) }
    val pieces: Int get() = lines.sumOf { it.qty.toIntOrNull() ?: 0 }

    fun pickVat(on: Boolean) {
        plusVat = on
        vatPicked = true
    }

    /** Wholesale is usually without VAT, unless the switch was pressed by hand. */
    fun followCustomer(wholesale: Boolean) {
        if (!vatPicked) plusVat = !wholesale
        lines.forEach { it.suggestPrice(wholesale) }
    }
}
