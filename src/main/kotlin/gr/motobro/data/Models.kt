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
) {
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
)

/** existing = the part that already has the code, maybe writen in another way. */
class DuplicateSkuException(val sku: String, val existing: String) : Exception("SKU already exists: $sku")
