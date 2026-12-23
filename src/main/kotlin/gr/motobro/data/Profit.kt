package gr.motobro.data

/**
 * What we need to find the buying price of a sold item.
 * vatByPrice = VAT rate of the newest supplier invoice with this part and price.
 */
class Costs(
    private val vatByPrice: Map<Pair<Long, Long>, Int>,
    private val priceNow: Map<Long, Long>,
    private val partRates: Map<Long, Int> = emptyMap(),
) {
    /** The VAT that is inside the buying price of this part. */
    fun rateOf(partId: Long): Int = partRates[partId] ?: VAT_RATE


    /** With VAT, like the selling price. Null when nobody has writen a buying price. */
    fun costOf(item: SaleItem): Long? {
        // Often the part is sold first and the supplier's invoice is written later, so the price of today is used.
        val unit = item.unitCostCents.takeIf { it > 0 } ?: priceNow[item.partId]?.takeIf { it > 0 } ?: return null
        val net = unit * item.quantity
        // When the price on the invoice is corected later it's not found anymore, so the sale remembers its VAT.
        return net + vatOf(net, vatByPrice[item.partId to unit] ?: item.costVatRate ?: 0)
    }
}

/**
 * costCents is with VAT, profitCents without it. unknown = parts that couldn't be counted.
 * soldCents and soldNetCents = what the counted parts were sold for, with and without VAT.
 */
data class Profit(
    val costCents: Long = 0,
    val profitCents: Long = 0,
    val unknown: Set<String> = emptySet(),
    val soldCents: Long = 0,
    val soldNetCents: Long = 0,
) {
    operator fun plus(o: Profit) = Profit(
        costCents + o.costCents,
        profitCents + o.profitCents,
        unknown + o.unknown,
        soldCents + o.soldCents,
        soldNetCents + o.soldNetCents,
    )
}

/**
 * The VAT isn't ours to keep, so it comes out of both prices. They can have different rates,
 * a wholesale sale has none but we still paid it when buying.
 */
fun profitOf(items: List<SaleItem>, costs: Costs): Profit = items.fold(Profit()) { sum, item ->
    val cost = costs.costOf(item)
    sum + if (cost == null) {
        Profit(unknown = setOf(item.partName))
    } else {
        val net = withoutVat(item.lineTotalCents, item.vatRate)
        Profit(cost, net - withoutVat(cost, costs.rateOf(item.partId)), soldCents = item.lineTotalCents, soldNetCents = net)
    }
}

/** Rounds to the nearest cent. */
internal fun withoutVat(cents: Long, rate: Int): Long = Math.floorDiv(cents * 200 + 100 + rate, 2L * (100 + rate))
