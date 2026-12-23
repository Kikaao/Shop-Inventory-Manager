package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import gr.motobro.data.Part
import gr.motobro.data.PaymentType
import gr.motobro.data.shareDiscount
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
    val netCents: Long get() = withoutVat(lineTotalCents, vatRate ?: 0)

    /** What the pieces cost us without VAT, like in the profit. Null when nobody has written a buying price. */
    val netCostCents: Long?
        get() {
            if (unitCostCents == 0L) return null
            val cost = unitCostCents * (qty.toIntOrNull() ?: 0)
            return withoutVat(cost + vatOf(cost, costVatRate ?: 0), costVatRate ?: partRate)
        }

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

    /** Before the discount. */
    val fullCents: Long get() = lines.sumOf { it.lineTotalCents }
    private val fullNetCents: Long get() = lines.sumOf { it.netCents }
    /** The discount doesn't change it, it all comes out of the profit. */
    val vatCents: Long get() = fullCents - fullNetCents

    // The total that was agreed. It counts only for the total it was typed on, so an item that is added later isn't given for free.
    private var typedTotal by mutableStateOf<String?>(null)
    private var typedOn by mutableStateOf(0L)
    val totalText: String get() = agreedTotal ?: centsToEditText(fullCents)
    private val agreedTotal: String? get() = typedTotal.takeIf { typedOn == fullCents }

    fun typeTotal(text: String) {
        typedTotal = text
        typedOn = fullCents
    }

    /** Null when what is typed isn't an amount. Empty is without a discount. */
    val agreedCents: Long? get() = agreedTotal?.takeIf { it.isNotBlank() }.let { if (it == null) fullCents else parseEuroToCents(it) }
    val discountCents: Long get() = (fullCents - (agreedCents ?: fullCents)).coerceIn(0, fullNetCents)
    val totalCents: Long get() = fullCents - discountCents
    val netCents: Long get() = fullNetCents - discountCents
    /** The discount of each line. */
    fun discounts(): List<Long> = shareDiscount(discountCents, lines.map { it.netCents })
    val pieces: Int get() = lines.sumOf { it.qty.toIntOrNull() ?: 0 }

    /** How much the shop loses because of the discount, 0 when it doesn't. Items with an unknown cost don't count. */
    val lossCents: Long
        get() {
            if (discountCents == 0L) return 0
            val profit = lines.zip(discounts()).sumOf { (line, discount) -> line.netCostCents?.let { line.netCents - discount - it } ?: 0L }
            return (-profit).coerceAtLeast(0)
        }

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
