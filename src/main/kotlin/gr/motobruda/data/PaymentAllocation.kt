package gr.motobruda.data

import java.time.LocalDate

internal class Bill(val id: Long, val date: LocalDate, val amountCents: Long)
internal class Paid(val id: Long, val billId: Long?, val date: LocalDate, val amountCents: Long)

/** paidByBill = cents covered per invoice, billDates = the invoice dates each payment went to. */
internal class Allocation(val paidByBill: Map<Long, Long>, val billDates: Map<Long, List<LocalDate>>)

/**
 * Works out which invoices the payments cover, without spliting a payment in the history.
 * A payment for a specific invoice goes there first. What is left, and every general payment,
 * goes to the oldest invoices that are still open.
 */
internal fun allocatePayments(bills: List<Bill>, payments: List<Paid>): Allocation {
    val oldestFirst = bills.sortedWith(compareBy({ it.date }, { it.id }))
    val paid = bills.associate { it.id to 0L }.toMutableMap()
    val left = payments.associate { it.id to it.amountCents }.toMutableMap()
    val dates = payments.associate { it.id to mutableListOf<LocalDate>() }

    fun apply(payment: Paid, bill: Bill) {
        val applied = minOf(left.getValue(payment.id), bill.amountCents - paid.getValue(bill.id))
        if (applied <= 0) return
        paid[bill.id] = paid.getValue(bill.id) + applied
        left[payment.id] = left.getValue(payment.id) - applied
        dates.getValue(payment.id).add(bill.date)
    }

    payments.forEach { payment ->
        bills.firstOrNull { it.id == payment.billId }?.let { apply(payment, it) }
    }
    payments.sortedWith(compareBy({ it.date }, { it.id })).forEach { payment ->
        oldestFirst.forEach { apply(payment, it) }
    }
    return Allocation(paid, dates.mapValues { it.value.distinct().sorted() })
}
