package gr.motobro.data

/** Stops a barcode that was scanned in the quantity by mistake. */
const val MAX_QUANTITY = 999_999

data class Part(
    val id: Long,
    val sku: String,
    val name: String,
    val category: String,
    val description: String,
    val quantity: Int,
    val costPriceCents: Long,
    val retailPriceCents: Long,
    val wholesalePriceCents: Long,
    val shelfLocation: String,
    val lowStockThreshold: Int?,
    val vatRate: Int = VAT_RATE,
    val costVatRate: Int = 0, // VAT that is missing from costPriceCents, 0 when it's inside already
    val supplierId: Long? = null, // chosen by hand, null = follows the invoices
) {
    /** What we really paid. The saved price is the one written on the supplier's invoice. */
    val fullCostCents: Long get() = costPriceCents + vatOf(costPriceCents, costVatRate)

    /** What some pieces cost us without VAT, like in the profit. Null when nobody has written a buying price. */
    fun netCost(pieces: Int): Long? {
        if (costPriceCents == 0L) return null
        val cost = costPriceCents * pieces
        return withoutVat(cost + vatOf(cost, costVatRate), if (costVatRate > 0) costVatRate else vatRate)
    }

    /** The buying price the way an invoice needs it, plusVat = the invoice adds the VAT at the end. */
    fun costForInvoice(plusVat: Boolean): Long = when {
        !plusVat -> fullCostCents
        costVatRate > 0 -> costPriceCents
        else -> withoutVat(costPriceCents, vatRate)
    }

    val isLowStock: Boolean get() = lowStockThreshold != null && quantity <= lowStockThreshold
    // Twice the limit. A limit of 0 means "tell me when it runs out", so at least one is ordered.
    val orderQuantity: Int get() = maxOf((lowStockThreshold ?: 0) * 2, 1)
}

data class BikeModel(
    val id: Long,
    val brand: String,
    val model: String,
) {
    val display: String get() = "$brand $model"
}

data class PartWithFitments(
    val part: Part,
    val fitments: List<BikeModel>,
)

/** Input for creating/updating a part. Fitments as (brand, model) pairs. */
data class PartInput(
    val sku: String,
    val name: String,
    val category: String,
    val description: String,
    val quantity: Int,
    val costPriceCents: Long,
    val retailPriceCents: Long,
    val wholesalePriceCents: Long,
    val shelfLocation: String,
    val lowStockThreshold: Int?,
    val fitments: List<Pair<String, String>>,
    val vatRate: Int = VAT_RATE,
    val supplierId: Long? = null,
)

/** existing = the part that already has the code, maybe writen in another way. */
class DuplicateSkuException(val sku: String, val existing: String) : Exception("SKU already exists: $sku")
