package gr.motobro.data

import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.time.LocalDate

class SupplierRepository {

    suspend fun listActiveWithBalance(): List<SupplierWithBalance> = Db.tx {
        val suppliers = Suppliers.selectAll()
            .where { Suppliers.isDeleted eq false }
            .map { it.toSupplier() }
            .sortedByName { it.name }

        if (suppliers.isEmpty()) return@tx emptyList()
        val ids = suppliers.map { it.id }

        val invoicedBySupplier = SupplierInvoices.selectAll()
            .where { SupplierInvoices.supplierId inList ids }
            .groupBy { it[SupplierInvoices.supplierId].value }
            .mapValues { (_, rows) -> rows.sumOf { it[SupplierInvoices.amountCents] } }

        val paidBySupplier = SupplierPayments.selectAll()
            .where { SupplierPayments.supplierId inList ids }
            .groupBy { it[SupplierPayments.supplierId].value }
            .mapValues { (_, rows) -> rows.sumOf { it[SupplierPayments.amountCents] } }

        suppliers.map { s ->
            val owed = (invoicedBySupplier[s.id] ?: 0L) - (paidBySupplier[s.id] ?: 0L)
            SupplierWithBalance(s, owed)
        }
    }

    /**
     * partId -> every supplier we bought it from, the latest one first, and the one chosen on the part
     * even if nothing was bought from them yet. Deleted suppliers are left out.
     */
    suspend fun offersByPart(): Map<Long, List<PartOffer>> = Db.tx {
        val newestFirst = (SupplierInvoiceLines innerJoin SupplierInvoices innerJoin Suppliers).selectAll()
            .where { Suppliers.isDeleted eq false }
            .orderBy(
                SupplierInvoices.invoiceDate to SortOrder.DESC,
                SupplierInvoices.id to SortOrder.DESC,
                SupplierInvoiceLines.id to SortOrder.DESC,
            )
            .toList()

        val bought = newestFirst.filter { it[SupplierInvoiceLines.partId] != null }
            .groupBy { it[SupplierInvoiceLines.partId]!!.value }
            .mapValues { (_, rows) ->
                rows.groupBy { it[Suppliers.id].value }.values.map { own ->
                    val last = own.first()
                    val price = last[SupplierInvoiceLines.unitPriceCents]
                    PartOffer(
                        supplier = last.toSupplier(),
                        // The code isn't written every time, so the latest one that was.
                        code = own.firstOrNull { it[SupplierInvoiceLines.supplierCode].isNotBlank() }
                            ?.get(SupplierInvoiceLines.supplierCode) ?: "",
                        priceCents = price + vatOf(price, missingVat(last)),
                    )
                }
            }
        val chosen = (Parts innerJoin Suppliers).selectAll()
            .where { Suppliers.isDeleted eq false }
            .associate { it[Parts.id].value to it.toSupplier() }
            .filter { (partId, supplier) -> bought[partId].orEmpty().none { it.supplier.id == supplier.id } }
            .mapValues { (_, supplier) -> PartOffer(supplier, code = "", priceCents = 0, onInvoice = false) }
        (bought.keys + chosen.keys).associateWith { bought[it].orEmpty() + listOfNotNull(chosen[it]) }
    }

    suspend fun getLedger(supplierId: Long): SupplierLedger = Db.tx {
        val supplier = Suppliers.selectAll().where { Suppliers.id eq supplierId }.first().toSupplier()

        val invoices = SupplierInvoices.selectAll()
            .where { SupplierInvoices.supplierId eq supplierId }
            .orderBy(SupplierInvoices.invoiceDate to SortOrder.DESC, SupplierInvoices.id to SortOrder.DESC)
            .map { it.toInvoice(linesOf(it[SupplierInvoices.id].value)) }

        val payments = SupplierPayments.selectAll()
            .where { SupplierPayments.supplierId eq supplierId }
            .orderBy(SupplierPayments.date, SortOrder.DESC)
            .map { it.toPayment() }

        // Allocation is computed here (read time), not stored, so each payment stays a single
        // row of the real amount the user entered. See allocatePayments for the rules.
        val allocation = allocatePayments(
            invoices.map { Bill(it.id, it.invoiceDate, it.amountCents) },
            payments.map { Paid(it.id, it.invoiceId, it.date, it.amountCents) },
        )

        val invoicesWithStatus = invoices.map { inv ->
            SupplierInvoiceWithStatus(inv, allocation.paidByBill.getValue(inv.id))
        }

        SupplierLedger(supplier, invoicesWithStatus, payments, allocation.billDates)
    }

    /** Also of the deleted suppliers, that money was spent too. */
    suspend fun listMoney(): List<SupplierMoney> = Db.tx {
        val suppliers = Suppliers.selectAll().map { it.toSupplier() }.associateBy { it.id }
        val linesByInvoice = SupplierInvoiceLines.selectAll()
            .groupBy({ it[SupplierInvoiceLines.invoiceId] }, { it.toInvoiceLine(SupplierInvoiceLines) })
        val invoices = SupplierInvoices.selectAll().map { row ->
            val supplier = suppliers.getValue(row[SupplierInvoices.supplierId].value)
            val lines = linesByInvoice[row[SupplierInvoices.id]].orEmpty()
            SupplierMoney(
                supplier,
                row[SupplierInvoices.invoiceDate],
                boughtCents = row[SupplierInvoices.amountCents],
                paidCents = 0,
                vatCents = invoiceVat(lines.map { it.vatRate to it.totalCents }, row[SupplierInvoices.vatRate]),
                expenseCents = if (supplier.isExpense) lines.filter { it.partId == null }.sumOf { it.totalCents } else 0,
            )
        }
        val payments = SupplierPayments.selectAll().map {
            SupplierMoney(suppliers.getValue(it[SupplierPayments.supplierId].value), it[SupplierPayments.date], 0, it[SupplierPayments.amountCents])
        }
        invoices + payments
    }

    suspend fun createSupplier(input: SupplierInput): Long = Db.tx {
        Suppliers.insertAndGetId {
            it[name] = input.name
            it[phone] = input.phone
            it[notes] = input.notes
            it[isExpense] = input.isExpense
        }.value
    }

    suspend fun updateSupplier(id: Long, input: SupplierInput): Unit = Db.tx {
        Suppliers.update({ Suppliers.id eq id }) {
            it[name] = input.name
            it[phone] = input.phone
            it[notes] = input.notes
            it[isExpense] = input.isExpense
        }
    }

    suspend fun softDeleteSupplier(id: Long): Unit = Db.tx {
        Suppliers.update({ Suppliers.id eq id }) { it[isDeleted] = true }
    }

    /** Creates (invoiceId == null) or updates an invoice, and puts what we bought in the stock. */
    suspend fun saveInvoice(supplierId: Long, invoiceId: Long?, input: SupplierInvoiceInput): Unit = Db.tx {
        val oldDate = invoiceId?.let { id ->
            SupplierInvoices.selectAll().where { SupplierInvoices.id eq id }.first()[SupplierInvoices.invoiceDate]
        }
        val oldVatRate = invoiceId?.let { vatRateOf(it) } ?: input.vatRate

        val id = invoiceId ?: SupplierInvoices.insertAndGetId {
            it[SupplierInvoices.supplierId] = supplierId
            it[invoiceDate] = input.invoiceDate
            it[amountCents] = 0
        }.value
        val oldLines = linesOf(id)
        val dateFixed = oldDate != null && oldDate != input.invoiceDate
        // Only parts whose price came from an invoice, a price typed by hand stays.
        val pricedByInvoice = if (!dateFixed) emptyList() else oldLines.mapNotNull { it.partId }.distinct()
            .filter { costPriceOf(it) == newestPrice(it) }
        val oldPrices = oldLines.associate { it.id to it.unitPriceCents }
        SupplierInvoiceLines.saveLines(SupplierInvoiceLines.invoiceId, id, input.lines, input.removedLineIds, stockSign = 1)

        val saved = linesOf(id)
        val net = saved.sumOf { it.totalCents }
        SupplierInvoices.update({ SupplierInvoices.id eq id }) {
            it[invoiceNumber] = input.invoiceNumber
            it[invoiceDate] = input.invoiceDate
            it[dueDate] = input.dueDate
            it[vatRate] = input.vatRate
            it[amountCents] = net + invoiceVat(saved.map { it.vatRate to it.totalCents }, input.vatRate)
            it[notes] = input.notes
        }

        input.lines
            .filter { it.id == null || oldPrices[it.id] != it.unitPriceCents }
            .mapNotNull { it.partId }
            .distinct()
            .forEach { updateCostPrice(it) }
        restoreCostPrices(oldLines.filter { it.id in input.removedLineIds }, oldVatRate)
        pricedByInvoice.forEach { updateCostPrice(it) }
        input.paid?.let { savePaid(supplierId, id, isNew = invoiceId == null, it, input.invoiceDate) }
    }

    private fun savePaid(supplier: Long, invoice: Long, isNew: Boolean, paid: PaidInput, day: LocalDate) {
        val bills = SupplierInvoices.selectAll().where { SupplierInvoices.supplierId eq supplier }
            .map { Bill(it[SupplierInvoices.id].value, it[SupplierInvoices.invoiceDate], it[SupplierInvoices.amountCents]) }
        val payments = SupplierPayments.selectAll().where { SupplierPayments.supplierId eq supplier }
            .map { it.toPayment() }.map { Paid(it.id, it.invoiceId, it.date, it.amountCents) }
        val settlement = settle(invoice, isNew, paid, bills, payments)

        settlement.changed.forEach { (paymentId, cents) ->
            if (cents == 0L) SupplierPayments.deleteWhere { SupplierPayments.id eq paymentId }
            else SupplierPayments.update({ SupplierPayments.id eq paymentId }) { it[amountCents] = cents }
        }
        if (settlement.addCents > 0) SupplierPayments.insert {
            it[supplierId] = supplier
            it[invoiceId] = invoice
            it[date] = paidDay(isNew, day)
            it[amountCents] = settlement.addCents
        }
    }

    /** Goes back to the invoice before, but only if the price came from the removed line and not by hand. */
    private fun restoreCostPrices(removed: List<InvoiceLine>, invoiceRate: Int) = removed.forEach { line ->
        val partId = line.partId ?: return@forEach
        if (costPriceOf(partId) != line.unitPriceCents) return@forEach
        if (newestPrice(partId) != null) {
            updateCostPrice(partId)
        } else if (invoiceRate > 0) {
            // No invoice is left to say that the VAT is missing, so it goes inside the price.
            val withVat = line.unitPriceCents + vatOf(line.unitPriceCents, line.vatRate ?: invoiceRate)
            Parts.update({ Parts.id eq partId }) { it[costPriceCents] = withVat }
        }
    }

    private fun vatRateOf(invoiceId: Long): Int =
        SupplierInvoices.selectAll().where { SupplierInvoices.id eq invoiceId }.first()[SupplierInvoices.vatRate]

    private fun costPriceOf(partId: Long): Long = Parts.selectAll().where { Parts.id eq partId }.first()[Parts.costPriceCents]

    /** The part keeps the price of its newest invoice, so fixing an old one doesnt bring back an old price. */
    private fun updateCostPrice(partId: Long) {
        val price = newestPrice(partId) ?: return
        if (price > 0) Parts.update({ Parts.id eq partId }) { it[costPriceCents] = price }
    }

    private fun newestPrice(partId: Long): Long? = (SupplierInvoiceLines innerJoin SupplierInvoices).selectAll()
        .where { SupplierInvoiceLines.partId eq partId }
        .orderBy(
            SupplierInvoices.invoiceDate to SortOrder.DESC,
            SupplierInvoices.id to SortOrder.DESC,
            SupplierInvoiceLines.id to SortOrder.DESC,
        )
        .firstOrNull()?.get(SupplierInvoiceLines.unitPriceCents)

    private fun linesOf(invoiceId: Long): List<InvoiceLine> = SupplierInvoiceLines.selectAll()
        .where { SupplierInvoiceLines.invoiceId eq invoiceId }
        .map { it.toInvoiceLine(SupplierInvoiceLines) }

    /** Takes the items back out of the stock. Payments stay, as general payments. */
    suspend fun deleteInvoice(id: Long): Unit = Db.tx {
        val lines = linesOf(id)
        val oldVatRate = vatRateOf(id)
        SupplierInvoiceLines.saveLines(SupplierInvoiceLines.invoiceId, id, emptyList(), lines.mapNotNull { it.id }, stockSign = 1)
        SupplierPayments.update({ SupplierPayments.invoiceId eq id }) { it[invoiceId] = null }
        SupplierInvoices.deleteWhere { SupplierInvoices.id eq id }
        restoreCostPrices(lines, oldVatRate)
    }

    /**
     * Stores the payment as a single row of the exact amount entered. The optional invoiceId is
     * just an earmark — how it actually clears invoices is worked out at read time by
     * allocatePayments, so the history always shows one payment for one payment.
     */
    suspend fun addPayment(supplierId: Long, input: SupplierPaymentInput): Unit = Db.tx {
        SupplierPayments.insert {
            it[SupplierPayments.supplierId] = supplierId
            it[invoiceId] = input.invoiceId
            it[date] = input.date
            it[amountCents] = input.amountCents
            it[notes] = input.notes
        }
    }

    suspend fun deletePayment(id: Long): Unit = Db.tx {
        SupplierPayments.deleteWhere { SupplierPayments.id eq id }
    }

    private fun ResultRow.toSupplier() = Supplier(
        id = this[Suppliers.id].value,
        name = this[Suppliers.name],
        phone = this[Suppliers.phone],
        notes = this[Suppliers.notes],
        isExpense = this[Suppliers.isExpense],
    )

    private fun ResultRow.toInvoice(lines: List<InvoiceLine>) = SupplierInvoice(
        id = this[SupplierInvoices.id].value,
        supplierId = this[SupplierInvoices.supplierId].value,
        invoiceNumber = this[SupplierInvoices.invoiceNumber],
        invoiceDate = this[SupplierInvoices.invoiceDate],
        dueDate = this[SupplierInvoices.dueDate],
        amountCents = this[SupplierInvoices.amountCents],
        vatRate = this[SupplierInvoices.vatRate],
        notes = this[SupplierInvoices.notes],
        lines = lines,
    )

    private fun ResultRow.toPayment() = SupplierPayment(
        id = this[SupplierPayments.id].value,
        supplierId = this[SupplierPayments.supplierId].value,
        invoiceId = this[SupplierPayments.invoiceId]?.value,
        date = this[SupplierPayments.date],
        amountCents = this[SupplierPayments.amountCents],
        notes = this[SupplierPayments.notes],
    )
}
