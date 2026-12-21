package gr.motobruda.data

/**
 * What we need to find the buying price of a sold item.
 * vatByPrice = VAT rate of the newest supplier invoice with this part and price.
 */
class Costs(private val vatByPrice: Map<Pair<Long, Long>, Int>, private val priceNow: Map<Long, Long>) {

    /** With VAT, like the selling price. Null when nobody has writen a buying price. */
    fun costOf(item: SaleItem): Long? {
        // Often the part is sold first and the supplier's invoice is written later, so the price of today is used.
        val unit = item.unitCostCents.takeIf { it > 0 } ?: priceNow[item.partId]?.takeIf { it > 0 } ?: return null
        val net = unit * item.quantity
        return net + vatOf(net, vatByPrice[item.partId to unit] ?: 0)
    }
}

/** costCents is with VAT, profitCents without it. unknown = parts that couldn't be counted. */
data class Profit(val costCents: Long = 0, val profitCents: Long = 0, val unknown: Set<String> = emptySet()) {
    operator fun plus(o: Profit) = Profit(costCents + o.costCents, profitCents + o.profitCents, unknown + o.unknown)
}

/**
 * Both prices have VAT inside, and it isn't ours to keep, so it comes out of the diference.
 * TODO: check with the accountant, together with VAT_RATE.
 */
fun profitOf(items: List<SaleItem>, costs: Costs): Profit = items.fold(Profit()) { sum, item ->
    val cost = costs.costOf(item)
    sum + if (cost == null) Profit(unknown = setOf(item.partName)) else Profit(cost, withoutVat(item.lineTotalCents - cost))
}

/** Rounds to the nearest cent, also for a loss. */
private fun withoutVat(cents: Long): Long = Math.floorDiv(cents * 200 + 100 + VAT_RATE, 2L * (100 + VAT_RATE))
