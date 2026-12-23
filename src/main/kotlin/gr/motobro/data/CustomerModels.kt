package gr.motobro.data

import java.time.LocalDate

data class Customer(
    val id: Long,
    val name: String,
    val phone: String,
    val notes: String,
    val useWholesale: Boolean,
)

data class CustomerWithBalance(
    val customer: Customer,
    val owedCents: Long, // positive = customer owes us; negative = customer has credit with us
)

enum class ChargeStatus { UNPAID, PARTIAL, PAID }

/** An invoice of the customer. */
data class CustomerCharge(
    val id: Long,
    val customerId: Long,
    val date: LocalDate,
    val amountCents: Long,
    val notes: String,
    val lines: List<InvoiceLine>,
)

data class CustomerChargeWithStatus(
    val charge: CustomerCharge,
    val paidCents: Long,
) {
    val leftCents: Long get() = charge.amountCents - paidCents
    val status: ChargeStatus
        get() = when {
            paidCents >= charge.amountCents -> ChargeStatus.PAID
            paidCents <= 0 -> ChargeStatus.UNPAID
            else -> ChargeStatus.PARTIAL
        }
}

data class CustomerPayment(
    val id: Long,
    val customerId: Long,
    val chargeId: Long?,
    val date: LocalDate,
    val amountCents: Long,
    val notes: String,
    val byCard: Boolean,
)

data class CustomerLedger(
    val customer: Customer,
    val charges: List<CustomerChargeWithStatus>,
    val payments: List<CustomerPayment>,
    val paidDates: Map<Long, List<LocalDate>>, // payment id -> dates of the invoices it paid
) {
    val owedCents: Long
        get() = charges.sumOf { it.charge.amountCents } - payments.sumOf { it.amountCents }
}

data class CustomerInput(
    val name: String,
    val phone: String,
    val notes: String,
    val useWholesale: Boolean = false,
)

data class CustomerChargeInput(
    val date: LocalDate,
    val notes: String,
    val lines: List<InvoiceLine>,
    val removedLineIds: List<Long> = emptyList(),
    val paid: PaidInput? = null, // null = leave the payments as they are
)

/** chargeId == null means a general payment against the customer's overall balance. */
data class CustomerPaymentInput(
    val chargeId: Long?,
    val date: LocalDate,
    val amountCents: Long,
    val notes: String,
    val byCard: Boolean = false,
)
