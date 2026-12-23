package gr.motobro.data

import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.time.LocalDate
import java.time.LocalTime

class CustomerRepository {

    suspend fun listActiveWithBalance(): List<CustomerWithBalance> = Db.tx {
        val customers = Customers.selectAll()
            .where { Customers.isDeleted eq false }
            .map { it.toCustomer() }
            .sortedByName { it.name }

        if (customers.isEmpty()) return@tx emptyList()
        val ids = customers.map { it.id }

        val chargedByCustomer = CustomerCharges.selectAll()
            .where { CustomerCharges.customerId inList ids }
            .groupBy { it[CustomerCharges.customerId].value }
            .mapValues { (_, rows) -> rows.sumOf { it[CustomerCharges.amountCents] } }

        val paidByCustomer = CustomerPayments.selectAll()
            .where { CustomerPayments.customerId inList ids }
            .groupBy { it[CustomerPayments.customerId].value }
            .mapValues { (_, rows) -> rows.sumOf { it[CustomerPayments.amountCents] } }

        customers.map { c ->
            val owed = (chargedByCustomer[c.id] ?: 0L) - (paidByCustomer[c.id] ?: 0L)
            CustomerWithBalance(c, owed)
        }
    }

    suspend fun getLedger(customerId: Long): CustomerLedger = Db.tx {
        val customer = Customers.selectAll().where { Customers.id eq customerId }.first().toCustomer()

        val charges = CustomerCharges.selectAll()
            .where { CustomerCharges.customerId eq customerId }
            .orderBy(CustomerCharges.date to SortOrder.DESC, CustomerCharges.id to SortOrder.DESC)
            .map { it.toCharge() }

        val payments = CustomerPayments.selectAll()
            .where { CustomerPayments.customerId eq customerId }
            .orderBy(CustomerPayments.date, SortOrder.DESC)
            .map { it.toPayment() }

        // Allocation computed at read time so each payment stays a single row of the real amount.
        val allocation = allocatePayments(
            charges.map { Bill(it.id, it.date, it.amountCents) },
            payments.map { Paid(it.id, it.chargeId, it.date, it.amountCents) },
        )

        val chargesWithStatus = charges.map { c ->
            CustomerChargeWithStatus(c, allocation.paidByBill.getValue(c.id))
        }

        CustomerLedger(customer, chargesWithStatus, payments, allocation.billDates)
    }

    suspend fun createCustomer(input: CustomerInput): Long = Db.tx {
        Customers.insertAndGetId {
            it[name] = input.name
            it[phone] = input.phone
            it[notes] = input.notes
            it[useWholesale] = input.useWholesale
        }.value
    }

    suspend fun updateCustomer(id: Long, input: CustomerInput): Unit = Db.tx {
        Customers.update({ Customers.id eq id }) {
            it[name] = input.name
            it[phone] = input.phone
            it[notes] = input.notes
            it[useWholesale] = input.useWholesale
        }
    }

    suspend fun softDeleteCustomer(id: Long): Unit = Db.tx {
        Customers.update({ Customers.id eq id }) { it[isDeleted] = true }
    }

    /** Creates (chargeId == null) or updates an invoice, and takes what we sold out of the stock. */
    suspend fun saveCharge(customerId: Long, chargeId: Long?, input: CustomerChargeInput): Unit = Db.tx {
        // Null also when the invoice is gone, because its sales were cancelled in the meantime.
        val oldDate = chargeId?.let { id ->
            CustomerCharges.selectAll().where { CustomerCharges.id eq id }.firstOrNull()?.get(CustomerCharges.date)
        }
        val existingId = chargeId.takeIf { oldDate != null }

        val id = existingId ?: createCharge(customerId, input.date)
        val removedSaleItems = saleItemsOf(input.removedLineIds)
        CustomerChargeLines.saveLines(CustomerChargeLines.chargeId, id, input.lines, input.removedLineIds, stockSign = -1)
        if (chargeLines(id).isEmpty()) throw InvoiceGoneException()
        addSaleForNewLines(customerId, id, input.date)
        updateSales(id, removedSaleItems)
        if (oldDate != null && oldDate != input.date) moveSales(id, input.date)

        CustomerCharges.update({ CustomerCharges.id eq id }) {
            it[date] = input.date
            it[notes] = input.notes
        }
        updateChargeTotal(id)
        input.paid?.let { savePaid(customerId, id, isNew = existingId == null, it, input.date) }
    }

    private fun savePaid(customer: Long, charge: Long, isNew: Boolean, paid: PaidInput, day: LocalDate) {
        val bills = CustomerCharges.selectAll().where { CustomerCharges.customerId eq customer }
            .map { Bill(it[CustomerCharges.id].value, it[CustomerCharges.date], it[CustomerCharges.amountCents]) }
        val payments = CustomerPayments.selectAll().where { CustomerPayments.customerId eq customer }
            .map { it.toPayment() }.map { Paid(it.id, it.chargeId, it.date, it.amountCents) }
        val settlement = settle(charge, isNew, paid, bills, payments)

        settlement.changed.forEach { (paymentId, cents) ->
            if (cents == 0L) CustomerPayments.deleteWhere { CustomerPayments.id eq paymentId }
            else CustomerPayments.update({ CustomerPayments.id eq paymentId }) { it[amountCents] = cents }
        }
        if (settlement.addCents > 0) CustomerPayments.insert {
            it[customerId] = customer
            it[chargeId] = charge
            it[date] = paidDay(isNew, day)
            it[amountCents] = settlement.addCents
            it[byCard] = paid.byCard
        }
    }

    /** Puts the items back in the stock. Payments stay, as general payments. */
    suspend fun deleteCharge(id: Long): Unit = Db.tx {
        val lineIds = chargeLines(id).mapNotNull { it.id }
        val removedSaleItems = saleItemsOf(lineIds)
        CustomerChargeLines.saveLines(CustomerChargeLines.chargeId, id, emptyList(), lineIds, stockSign = -1)
        updateSales(id, removedSaleItems)
        removeCharge(id)
    }

    /** What was writen on the invoice is one purchase, so it's listed in Πωλήσεις as one sale. */
    private fun addSaleForNewLines(customer: Long, chargeId: Long, day: LocalDate) {
        val lines = chargeLines(chargeId).filter { it.partId != null && !it.inSales }
        if (lines.isEmpty()) return
        val parts = Parts.selectAll().where { Parts.id inList lines.map { it.partId!! } }.toList()
        val costs = parts.associate { it[Parts.id].value to it[Parts.costPriceCents] }
        val missingVat = missingVatByPrice()

        val sale = Sales.insertAndGetId {
            it[dateTime] = day.atTime(LocalTime.now())
            it[customerId] = customer
            it[paymentType] = PaymentType.CREDIT.name
            it[totalCents] = lines.sumOf { line -> line.totalCents }
        }
        lines.forEach { line ->
            val item = SaleItems.insertAndGetId {
                it[saleId] = sale
                it[partId] = line.partId!!
                it[partName] = line.name
                it[quantity] = line.quantity
                it[unitPriceCents] = line.unitPriceCents
                it[unitCostCents] = costs.getValue(line.partId)
                it[costVatRate] = missingVat[line.partId to costs.getValue(line.partId)]
                it[vatRate] = line.vatRate
                it[discountCents] = line.discountCents
            }
            CustomerChargeLines.update({ CustomerChargeLines.id eq line.id!! }) { it[saleItemId] = item }
        }
    }

    /** When the date of the invoice is fixed, its sales go to the new day too. */
    private fun moveSales(chargeId: Long, day: LocalDate) {
        (CustomerChargeLines innerJoin SaleItems innerJoin Sales).selectAll()
            .where { CustomerChargeLines.chargeId eq chargeId }
            .associate { it[Sales.id] to it[Sales.dateTime] }
            .forEach { (sale, time) -> Sales.update({ Sales.id eq sale }) { it[dateTime] = day.atTime(time.toLocalTime()) } }
    }

    private fun saleItemsOf(lineIds: List<Long>): List<Long> = CustomerChargeLines.selectAll()
        .where { CustomerChargeLines.id inList lineIds }
        .mapNotNull { it[CustomerChargeLines.saleItemId]?.value }

    /** Changes on the invoice are copied to its sales, so both pages always agree. */
    private fun updateSales(chargeId: Long, removedItems: List<Long>) {
        val linked = CustomerChargeLines.selectAll()
            .where { (CustomerChargeLines.chargeId eq chargeId) and CustomerChargeLines.saleItemId.isNotNull() }
            .toList()
        val itemIds = removedItems + linked.map { it[CustomerChargeLines.saleItemId]!!.value }
        val saleIds = SaleItems.selectAll().where { SaleItems.id inList itemIds }.map { it[SaleItems.saleId].value }.distinct()

        linked.forEach { line ->
            SaleItems.update({ SaleItems.id eq line[CustomerChargeLines.saleItemId]!! }) {
                it[quantity] = line[CustomerChargeLines.quantity]
                it[unitPriceCents] = line[CustomerChargeLines.unitPriceCents]
                it[discountCents] = line[CustomerChargeLines.discountCents]
                line[CustomerChargeLines.vatRate]?.let { rate -> it[vatRate] = rate }
            }
        }
        SaleItems.deleteWhere { SaleItems.id inList removedItems }

        saleIds.forEach { saleId ->
            val items = SaleItems.selectAll().where { SaleItems.saleId eq saleId }.toList()
            if (items.isEmpty()) {
                // Old invoices still point to their sale.
                CustomerCharges.update({ CustomerCharges.saleId eq saleId }) { it[CustomerCharges.saleId] = null }
                Sales.deleteWhere { Sales.id eq saleId }
            } else {
                Sales.update({ Sales.id eq saleId }) { sale ->
                    sale[totalCents] = items.sumOf { it[SaleItems.unitPriceCents] * it[SaleItems.quantity] - it[SaleItems.discountCents] }
                }
            }
        }
    }

    /**
     * Stores the payment as a single row of the exact amount entered. The optional chargeId is
     * just an earmark — how it clears charges is worked out at read time by allocatePayments.
     */
    suspend fun addPayment(customerId: Long, input: CustomerPaymentInput): Unit = Db.tx {
        CustomerPayments.insert {
            it[CustomerPayments.customerId] = customerId
            it[chargeId] = input.chargeId
            it[date] = input.date
            it[amountCents] = input.amountCents
            it[notes] = input.notes
            it[byCard] = input.byCard
        }
    }

    /** From every customer, also the deleted ones, because the money was still taken. */
    suspend fun listPayments(): List<CustomerPayment> = Db.tx {
        CustomerPayments.selectAll().map { it.toPayment() }
    }

    /** Also the deleted ones, for old payments. */
    suspend fun listNames(): Map<Long, String> = Db.tx {
        Customers.selectAll().associate { it[Customers.id].value to it[Customers.name] }
    }

    suspend fun deletePayment(id: Long): Unit = Db.tx {
        CustomerPayments.deleteWhere { CustomerPayments.id eq id }
    }

    private fun ResultRow.toCustomer() = Customer(
        id = this[Customers.id].value,
        name = this[Customers.name],
        phone = this[Customers.phone],
        notes = this[Customers.notes],
        useWholesale = this[Customers.useWholesale],
    )

    private fun ResultRow.toCharge() = CustomerCharge(
        id = this[CustomerCharges.id].value,
        customerId = this[CustomerCharges.customerId].value,
        date = this[CustomerCharges.date],
        amountCents = this[CustomerCharges.amountCents],
        notes = this[CustomerCharges.notes],
        lines = chargeLines(this[CustomerCharges.id].value),
    )

    private fun ResultRow.toPayment() = CustomerPayment(
        id = this[CustomerPayments.id].value,
        customerId = this[CustomerPayments.customerId].value,
        chargeId = this[CustomerPayments.chargeId]?.value,
        date = this[CustomerPayments.date],
        amountCents = this[CustomerPayments.amountCents],
        notes = this[CustomerPayments.notes],
        byCard = this[CustomerPayments.byCard],
    )
}

// Shared with SaleRepository, because credit sales go in the same invoice. All need a transaction.

/** Wholesale customers are sold with 0% VAT. */
internal fun isWholesale(customerId: Long): Boolean =
    Customers.selectAll().where { Customers.id eq customerId }.first()[Customers.useWholesale]

/** The newest one, as a day can have more than one invoice. */
internal fun findCharge(customerId: Long, date: LocalDate): Long? = CustomerCharges.selectAll()
    .where { (CustomerCharges.customerId eq customerId) and (CustomerCharges.date eq date) }
    .maxOfOrNull { it[CustomerCharges.id].value }

internal fun createCharge(customerId: Long, date: LocalDate): Long = CustomerCharges.insertAndGetId {
    it[CustomerCharges.customerId] = customerId
    it[CustomerCharges.date] = date
    it[amountCents] = 0
}.value

internal fun chargeLines(chargeId: Long): List<InvoiceLine> {
    val rows = CustomerChargeLines.selectAll().where { CustomerChargeLines.chargeId eq chargeId }.toList()
    // Older lines don't have their VAT, but their sale does.
    val oldItems = rows.filter { it[CustomerChargeLines.vatRate] == null }.mapNotNull { it[CustomerChargeLines.saleItemId]?.value }
    val rates = if (oldItems.isEmpty()) emptyMap() else SaleItems.selectAll().where { SaleItems.id inList oldItems }
        .associate { it[SaleItems.id].value to (it[SaleItems.vatRate] ?: VAT_RATE) }
    return rows.map { row ->
        val line = row.toInvoiceLine(CustomerChargeLines)
        line.copy(vatRate = line.vatRate ?: rates[row[CustomerChargeLines.saleItemId]?.value])
    }
}

internal fun updateChargeTotal(chargeId: Long) {
    CustomerCharges.update({ CustomerCharges.id eq chargeId }) {
        it[amountCents] = chargeLines(chargeId).sumOf { line -> line.totalCents }
    }
}

internal fun removeCharge(id: Long) {
    CustomerPayments.update({ CustomerPayments.chargeId eq id }) { it[chargeId] = null }
    CustomerCharges.deleteWhere { CustomerCharges.id eq id }
}
