package gr.motobro.data

import java.time.LocalDateTime

enum class PaymentType { CASH, CARD, CREDIT }

data class Sale(
    val id: Long,
    val dateTime: LocalDateTime,
    val customerId: Long?,
    val customerName: String?, // resolved for display; null when paid at once
    val paymentType: PaymentType,
    val totalCents: Long,
    val notes: String,
)

data class SaleItem(
    val id: Long,
    val saleId: Long,
    val partId: Long,
    val partName: String,
    val quantity: Int,
    val unitPriceCents: Long,
    val unitCostCents: Long,
    val vatRate: Int = VAT_RATE, // of the selling price, 0 for wholesale
    val costVatRate: Int? = null, // VAT missing from unitCostCents when it was sold
    val discountCents: Long = 0, // off the whole line
) {
    val lineTotalCents: Long get() = unitPriceCents * quantity - discountCents
    /** The VAT of the full price, a discount doesn't make it smaller. */
    val vatCents: Long get() = (unitPriceCents * quantity).let { it - withoutVat(it, vatRate) }

    /** What stays when some pieces come back. They take their share of the discount with them. */
    fun afterReturn(pieces: Int): SaleItem =
        copy(quantity = quantity - pieces, discountCents = discountFor(quantity - pieces, discountCents, quantity))
}

data class SaleWithItems(
    val sale: Sale,
    val items: List<SaleItem>,
)

data class SaleLineInput(
    val partId: Long,
    val partName: String,
    val quantity: Int,
    val unitPriceCents: Long,
    val unitCostCents: Long,
    val costVatRate: Int? = null,
    val vatRate: Int? = null, // inside the price, null = the rate of the part
    val discountCents: Long = 0,
)

data class SaleInput(
    val dateTime: LocalDateTime,
    val customerId: Long?,
    val paymentType: PaymentType,
    val notes: String,
    val lines: List<SaleLineInput>,
) {
    val totalCents: Long get() = lines.sumOf { it.unitPriceCents * it.quantity - it.discountCents }
}

/** The discount when a line goes from one quantity to an other. */
internal fun discountFor(pieces: Int, discountCents: Long, oldPieces: Int): Long =
    if (oldPieces == 0) 0 else discountCents * pieces / oldPieces

/** Shares a discount to the lines by their price without VAT, to the last cent. */
internal fun shareDiscount(discountCents: Long, nets: List<Long>): List<Long> {
    val all = nets.sum()
    if (all == 0L) return nets.map { 0L }
    var netSoFar = 0L
    var given = 0L
    return nets.map { net ->
        netSoFar += net
        val share = discountCents * netSoFar / all - given
        given += share
        share
    }
}

class InsufficientStockException(
    val partName: String,
    val available: Int,
    val requested: Int,
) : Exception("Not enough stock for $partName: have $available, need $requested")
