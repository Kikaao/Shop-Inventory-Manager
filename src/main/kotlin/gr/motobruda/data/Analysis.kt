package gr.motobruda.data

import java.time.LocalDate

/** The money of one day, or of many days together. */
data class Totals(
    val cashSales: Long = 0,
    val cardSales: Long = 0,
    val creditSales: Long = 0,
    val cashPayments: Long = 0,
    val cardPayments: Long = 0,
) {
    val sales: Long get() = cashSales + cardSales + creditSales
    // A credit sale brings money only when the customer pays, so it's not counted twice.
    val cashIn: Long get() = cashSales + cashPayments
    val cardIn: Long get() = cardSales + cardPayments
    val moneyIn: Long get() = cashIn + cardIn

    operator fun plus(o: Totals) = Totals(
        cashSales + o.cashSales,
        cardSales + o.cardSales,
        creditSales + o.creditSales,
        cashPayments + o.cashPayments,
        cardPayments + o.cardPayments,
    )
}

data class SoldPart(val name: String, val quantity: Int, val totalCents: Long)

/** Newest day first, only days where something happened. */
fun totalsByDay(sales: List<Sale>, payments: List<CustomerPayment>): List<Pair<LocalDate, Totals>> {
    val fromSales = sales.map { sale ->
        sale.dateTime.toLocalDate() to when (sale.paymentType) {
            PaymentType.CASH -> Totals(cashSales = sale.totalCents)
            PaymentType.CARD -> Totals(cardSales = sale.totalCents)
            PaymentType.CREDIT -> Totals(creditSales = sale.totalCents)
        }
    }
    val fromPayments = payments.map {
        it.date to if (it.byCard) Totals(cardPayments = it.amountCents) else Totals(cashPayments = it.amountCents)
    }
    return (fromSales + fromPayments)
        .groupBy({ it.first }, { it.second })
        .map { (day, totals) -> day to totals.reduce(Totals::plus) }
        .sortedByDescending { it.first }
}

/** By pieces, the most sold first. */
fun mostSold(items: List<SaleItem>, limit: Int): List<SoldPart> = items.groupBy { it.partId }
    .map { (_, sold) -> SoldPart(sold.first().partName, sold.sumOf { it.quantity }, sold.sumOf { it.lineTotalCents }) }
    .sortedWith(compareByDescending<SoldPart> { it.quantity }.thenByDescending { it.totalCents })
    .take(limit)
