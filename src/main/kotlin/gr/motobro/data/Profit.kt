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
    /** The VAT of the buying price, the one on the invoice can be diferent from the one of the part. */
    fun rateOf(item: SaleItem): Int = missingVat(item).takeIf { it > 0 } ?: partRates[item.partId] ?: VAT_RATE

    /** With VAT, like the selling price. Null when nobody has writen a buying price. */
    fun costOf(item: SaleItem): Long? {
        // Often the part is sold first and the supplier's invoice is written later, so the price of today is used.
        val net = (unitCost(item) ?: return null) * item.quantity
        return net + vatOf(net, missingVat(item))
    }

    private fun unitCost(item: SaleItem): Long? =
        item.unitCostCents.takeIf { it > 0 } ?: priceNow[item.partId]?.takeIf { it > 0 }

    // When the price on the invoice is corected later it's not found anymore, so the sale remembers its VAT.
    private fun missingVat(item: SaleItem): Int = unitCost(item)?.let { vatByPrice[item.partId to it] } ?: item.costVatRate ?: 0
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
        Profit(cost, net - withoutVat(cost, costs.rateOf(item)), soldCents = item.lineTotalCents, soldNetCents = net)
    }
}

/** The VAT the customers paid, also for the parts that have no buying price. */
fun salesVat(items: List<SaleItem>): Long = items.sumOf { it.lineTotalCents - withoutVat(it.lineTotalCents, it.vatRate) }

/** Rounds to the nearest cent. */
internal fun withoutVat(cents: Long, rate: Int): Long = Math.floorDiv(cents * 200 + 100 + rate, 2L * (100 + rate))
