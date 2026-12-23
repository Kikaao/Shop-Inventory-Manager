package gr.motobro.data

import java.time.LocalDate

data class Supplier(
    val id: Long,
    val name: String,
    val phone: String,
    val notes: String,
    val isExpense: Boolean = false, // electricity, water, rent and not parts
)

/** What one supplier asked for a part the last time, and their code for it. */
data class PartOffer(
    val supplier: Supplier,
    val code: String,
    val priceCents: Long, // with VAT, what we really pay
    val onInvoice: Boolean = true, // false = only chosen on the part, nothing was bought yet
)

data class SupplierWithBalance(
    val supplier: Supplier,
    val owedCents: Long,
)

enum class InvoiceStatus { UNPAID, PARTIAL, PAID }

data class SupplierInvoice(
    val id: Long,
    val supplierId: Long,
    val invoiceNumber: String,
    val invoiceDate: LocalDate,
    val dueDate: LocalDate?,
    val amountCents: Long,
    val vatRate: Int,
    val notes: String,
    val lines: List<InvoiceLine>,
)

data class SupplierInvoiceWithStatus(
    val invoice: SupplierInvoice,
    val paidCents: Long,
) {
    val leftCents: Long get() = invoice.amountCents - paidCents
    val status: InvoiceStatus
        get() = when {
            paidCents >= invoice.amountCents -> InvoiceStatus.PAID
            paidCents <= 0 -> InvoiceStatus.UNPAID
            else -> InvoiceStatus.PARTIAL
        }
}

data class SupplierPayment(
    val id: Long,
    val supplierId: Long,
    val invoiceId: Long?,
    val date: LocalDate,
    val amountCents: Long,
    val notes: String,
)

data class SupplierLedger(
    val supplier: Supplier,
    val invoices: List<SupplierInvoiceWithStatus>,
    val payments: List<SupplierPayment>,
    val paidDates: Map<Long, List<LocalDate>>, // payment id -> dates of the invoices it paid
) {
    val owedCents: Long
        get() = invoices.sumOf { it.invoice.amountCents } - payments.sumOf { it.amountCents }
}

/** One invoice or one payment to any supplier, only for the totals. */
data class SupplierMoney(
    val supplier: Supplier,
    val date: LocalDate,
    val boughtCents: Long,
    val paidCents: Long,
    val vatCents: Long = 0, // inside boughtCents, 0 when the invoice was writen without it
    val expenseCents: Long = 0, // shop expenses without VAT, parts count only when they are sold
)

data class SupplierInput(
    val name: String,
    val phone: String,
    val notes: String,
    val isExpense: Boolean = false,
)

data class SupplierInvoiceInput(
    val invoiceNumber: String,
    val invoiceDate: LocalDate,
    val dueDate: LocalDate?,
    val vatRate: Int,
    val notes: String,
    val lines: List<InvoiceLine>,
    val removedLineIds: List<Long> = emptyList(),
    val paid: PaidInput? = null, // null = leave the payments as they are
)

/** invoiceId == null means a general payment against the supplier's overall balance. */
data class SupplierPaymentInput(
    val invoiceId: Long?,
    val date: LocalDate,
    val amountCents: Long,
    val notes: String,
)
