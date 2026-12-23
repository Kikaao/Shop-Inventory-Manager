package gr.motobro.data

import java.time.LocalDate

enum class PaidChoice { UNPAID, PARTIAL, PAID }

/** What was picked on the invoice page. cents is only for PARTIAL: what was given now, or on an old invoice the whole paid part of it. */
data class PaidInput(val choice: PaidChoice, val cents: Long = 0, val byCard: Boolean = false)

/** The invoice is covered by payments that weren't made for it, so they can't be taken back from here. */
class PaidByOthersException : Exception("The invoice is paid by a general payment")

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

/** A new invoice was paid on its own day, an old one that is marked now is paid today. */
internal fun paidDay(isNew: Boolean, invoiceDate: LocalDate): LocalDate =
    LocalDate.now().let { if (isNew) minOf(invoiceDate, it) else it }

/** addCents = a new payment for the invoice, changed = payment id -> its new amount, 0 to delete it. */
internal class Settlement(val addCents: Long = 0, val changed: Map<Long, Long> = emptyMap())

/** Finds which payments make the invoice as paid as the owner said. bills must already have its new total. */
internal fun settle(billId: Long, isNew: Boolean, input: PaidInput, bills: List<Bill>, payments: List<Paid>): Settlement {
    val total = bills.first { it.id == billId }.amountCents
    val paidNow = allocatePayments(bills, payments).paidByBill.getValue(billId)
    val wanted = when (input.choice) {
        PaidChoice.PAID -> total
        PaidChoice.PARTIAL -> if (isNew) paidNow + input.cents else input.cents
        PaidChoice.UNPAID -> if (isNew) paidNow else 0
    }
    if (wanted >= paidNow) return Settlement(addCents = wanted - paidNow)

    // Less than before, so the payments made for this invoice get smaller, the newest one first.
    val own = payments.filter { it.billId == billId }.sortedWith(compareBy({ it.date }, { it.id }))
    val fromOthers = paidNow - minOf(total, own.sumOf { it.amountCents })
    var keep = wanted - fromOthers
    if (keep < 0) throw PaidByOthersException()
    val amounts = own.associate { payment ->
        val kept = minOf(keep, payment.amountCents)
        keep -= kept
        payment.id to kept
    }
    val after = payments.map { Paid(it.id, it.billId, it.date, amounts[it.id] ?: it.amountCents) }
    // Prepaid money can fill the gap again, and then the invoice wouldn't show what was picked.
    if (allocatePayments(bills, after).paidByBill.getValue(billId) != wanted) throw PaidByOthersException()
    return Settlement(changed = amounts.filter { (id, cents) -> own.first { it.id == id }.amountCents != cents })
}
