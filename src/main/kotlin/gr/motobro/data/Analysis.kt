package gr.motobro.data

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

data class SoldPart(val name: String, val quantity: Int, val totalCents: Long, val profit: Profit)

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
fun mostSold(items: List<SaleItem>, costs: Costs, limit: Int): List<SoldPart> = items.groupBy { it.partId }
    .map { (_, sold) -> SoldPart(sold.first().partName, sold.sumOf { it.quantity }, sold.sumOf { it.lineTotalCents }, profitOf(sold, costs)) }
    .sortedWith(compareByDescending<SoldPart> { it.quantity }.thenByDescending { it.totalCents })
    .take(limit)

data class TopCustomer(val name: String, val paidCents: Long, val creditCents: Long)

/** By the money they really gave us. Sales paid at once don't keep a name, so only payments can count. */
fun topCustomers(sales: List<Sale>, payments: List<CustomerPayment>, names: Map<Long, String>, limit: Int): List<TopCustomer> {
    val onCredit = sales.filter { it.customerId != null }.groupBy { it.customerId }.mapValues { (_, own) -> own.sumOf { it.totalCents } }
    return payments.groupBy { it.customerId }
        .map { (id, own) -> TopCustomer(names[id] ?: "—", own.sumOf { it.amountCents }, onCredit[id] ?: 0) }
        .sortedWith(compareByDescending<TopCustomer> { it.paidCents }.thenByDescending { it.creditCents })
        .take(limit)
}

data class Expenses(val boughtCents: Long, val paidCents: Long)

private fun List<SupplierMoney>.expenses() = Expenses(sumOf { it.boughtCents }, sumOf { it.paidCents })

/** Who got the most money first. */
fun expensesBySupplier(money: List<SupplierMoney>): List<Pair<Supplier, Expenses>> = money.groupBy { it.supplier }
    .map { (supplier, own) -> supplier to own.expenses() }
    .sortedWith(compareByDescending<Pair<Supplier, Expenses>> { it.second.paidCents }.thenByDescending { it.second.boughtCents })

/** Newest day first. */
fun expensesByDay(money: List<SupplierMoney>): List<Pair<LocalDate, Expenses>> = money.groupBy { it.date }
    .map { (day, own) -> day to own.expenses() }
    .sortedByDescending { it.first }
