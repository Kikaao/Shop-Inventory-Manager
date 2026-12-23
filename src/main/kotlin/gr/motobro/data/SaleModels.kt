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
) {
    val lineTotalCents: Long get() = unitPriceCents * quantity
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
)

data class SaleInput(
    val dateTime: LocalDateTime,
    val customerId: Long?,
    val paymentType: PaymentType,
    val notes: String,
    val lines: List<SaleLineInput>,
) {
    val totalCents: Long get() = lines.sumOf { it.unitPriceCents * it.quantity }
}

class InsufficientStockException(
    val partName: String,
    val available: Int,
    val requested: Int,
) : Exception("Not enough stock for $partName: have $available, need $requested")
