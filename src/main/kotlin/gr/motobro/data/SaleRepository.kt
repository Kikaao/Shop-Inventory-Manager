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

class SaleRepository {

    suspend fun listSales(): List<SaleWithItems> = Db.tx {
        val sales = Sales.selectAll()
            .orderBy(Sales.dateTime, SortOrder.DESC)
            .map { it.toSale(customerName = null) }

        if (sales.isEmpty()) return@tx emptyList()

        val customerIds = sales.mapNotNull { it.customerId }.distinct()
        val namesById = if (customerIds.isEmpty()) emptyMap() else
            Customers.selectAll().where { Customers.id inList customerIds }
                .associate { it[Customers.id].value to it[Customers.name] }

        val saleIds = sales.map { it.id }
        val itemsBySale = SaleItems.selectAll()
            .where { SaleItems.saleId inList saleIds }
            .groupBy(
                keySelector = { it[SaleItems.saleId].value },
                valueTransform = { it.toSaleItem() },
            )

        sales.map { s ->
            SaleWithItems(
                sale = s.copy(customerName = s.customerId?.let { namesById[it] }),
                items = itemsBySale[s.id].orEmpty(),
            )
        }
    }

    /** The buying prices, for the profit. Deleted parts count too, as they were sold. */
    suspend fun listCosts(): Costs = Db.tx {
        // Oldest first, so the newest invoice stays in the map.
        // 0 when the invoice price has VAT inside already.
        val vatByPrice = (SupplierInvoiceLines innerJoin SupplierInvoices).selectAll()
            .orderBy(SupplierInvoices.invoiceDate to SortOrder.ASC, SupplierInvoiceLines.id to SortOrder.ASC)
            .mapNotNull { row ->
                val invoiceRate = row[SupplierInvoices.vatRate]
                val rate = if (invoiceRate == 0) 0 else row[SupplierInvoiceLines.vatRate] ?: invoiceRate
                row[SupplierInvoiceLines.partId]?.let { (it.value to row[SupplierInvoiceLines.unitPriceCents]) to rate }
            }
            .toMap()
        val parts = Parts.selectAll().toList()
        Costs(
            vatByPrice,
            parts.associate { it[Parts.id].value to it[Parts.costPriceCents] },
            parts.associate { it[Parts.id].value to it[Parts.vatRate] },
        )
    }

    /**
     * Records a sale in one transaction: writes the sale + its line items (with price/cost
     * snapshots), decrements stock, and — if it's a credit sale — adds the items to
     * the customer's invoice of that day. Throws InsufficientStockException if any
     * line asks for more than is on hand, and nothing is written.
     */
    suspend fun createSale(input: SaleInput): Long = Db.tx {
        val neededByPart = input.lines.groupBy { it.partId }.mapValues { (_, ls) -> ls.sumOf { it.quantity } }
        val nameByPart = input.lines.associate { it.partId to it.partName }

        val parts = Parts.selectAll().where { Parts.id inList neededByPart.keys.toList() }.toList()
        val stockByPart = parts.associate { it[Parts.id].value to it[Parts.quantity] }
        val wholesale = input.paymentType == PaymentType.CREDIT && input.customerId != null && isWholesale(input.customerId)
        val vatByPart = parts.associate { it[Parts.id].value to if (wholesale) 0 else it[Parts.vatRate] }

        for ((partId, need) in neededByPart) {
            val have = stockByPart[partId] ?: 0
            if (need > have) throw InsufficientStockException(nameByPart[partId] ?: "", have, need)
        }

        val saleId = Sales.insertAndGetId {
            it[dateTime] = input.dateTime
            it[customerId] = input.customerId
            it[paymentType] = input.paymentType.name
            it[totalCents] = input.totalCents
            it[notes] = input.notes
        }.value

        input.lines.forEach { line ->
            SaleItems.insert {
                it[SaleItems.saleId] = saleId
                it[partId] = line.partId
                it[partName] = line.partName
                it[quantity] = line.quantity
                it[unitPriceCents] = line.unitPriceCents
                it[unitCostCents] = line.unitCostCents
                it[vatRate] = vatByPart.getValue(line.partId)
            }
        }

        neededByPart.forEach { (partId, need) ->
            val have = stockByPart.getValue(partId)
            Parts.update({ Parts.id eq partId }) { it[quantity] = have - need }
        }

        if (input.paymentType == PaymentType.CREDIT && input.customerId != null) {
            val date = input.dateTime.toLocalDate()
            val chargeId = findCharge(input.customerId, date) ?: createCharge(input.customerId, date)
            SaleItems.selectAll().where { SaleItems.saleId eq saleId }.toList().forEach { addSaleItem(chargeId, it) }
            updateChargeTotal(chargeId)
        }

        saleId
    }

    /** Voids a sale: restores stock, takes its items off the customer's invoice,
     *  and deletes the sale (line items cascade). */
    suspend fun deleteSale(id: Long): Unit = Db.tx { cancelSale(id) }

    /** The customer brought back some pieces. The day of the sale is corected, like when it's cancelled. */
    suspend fun returnItem(itemId: Long, pieces: Int): Unit = Db.tx {
        val item = SaleItems.selectAll().where { SaleItems.id eq itemId }.first()
        val saleId = item[SaleItems.saleId].value
        val left = item[SaleItems.quantity] - pieces
        require(pieces > 0 && left >= 0) { "Can't return $pieces of ${item[SaleItems.quantity]}" }

        val isLastItem = SaleItems.selectAll().where { SaleItems.saleId eq saleId }.count() == 1L
        if (left == 0 && isLastItem) {
            cancelSale(saleId)
            return@tx
        }

        changeStock(mapOf(item[SaleItems.partId].value to pieces))
        val chargeId = CustomerChargeLines.selectAll().where { CustomerChargeLines.saleItemId eq itemId }
            .firstOrNull()?.get(CustomerChargeLines.chargeId)?.value
        if (left == 0) {
            CustomerChargeLines.deleteWhere { CustomerChargeLines.saleItemId eq itemId }
            SaleItems.deleteWhere { SaleItems.id eq itemId }
        } else {
            CustomerChargeLines.update({ CustomerChargeLines.saleItemId eq itemId }) { it[quantity] = left }
            SaleItems.update({ SaleItems.id eq itemId }) { it[quantity] = left }
        }
        chargeId?.let { updateChargeTotal(it) }

        val total = SaleItems.selectAll().where { SaleItems.saleId eq saleId }.sumOf { it.toSaleItem().lineTotalCents }
        Sales.update({ Sales.id eq saleId }) { it[totalCents] = total }
    }

    /** Must run inside a transaction. */
    private fun cancelSale(id: Long) {
        val items = SaleItems.selectAll()
            .where { SaleItems.saleId eq id }
            .map { it[SaleItems.partId].value to it[SaleItems.quantity] }

        changeStock(items.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() })

        val lines = (CustomerChargeLines innerJoin SaleItems).selectAll().where { SaleItems.saleId eq id }.toList()
        CustomerChargeLines.deleteWhere { CustomerChargeLines.id inList lines.map { it[CustomerChargeLines.id].value } }
        CustomerCharges.update({ CustomerCharges.saleId eq id }) { it[saleId] = null }
        lines.map { it[CustomerChargeLines.chargeId].value }.distinct().forEach { chargeId ->
            if (chargeLines(chargeId).isEmpty()) removeCharge(chargeId) else updateChargeTotal(chargeId)
        }

        Sales.deleteWhere { Sales.id eq id }
    }

    private fun ResultRow.toSale(customerName: String?) = Sale(
        id = this[Sales.id].value,
        dateTime = this[Sales.dateTime],
        customerId = this[Sales.customerId]?.value,
        customerName = customerName,
        paymentType = PaymentType.valueOf(this[Sales.paymentType]),
        totalCents = this[Sales.totalCents],
        notes = this[Sales.notes],
    )

    private fun ResultRow.toSaleItem() = SaleItem(
        id = this[SaleItems.id].value,
        saleId = this[SaleItems.saleId].value,
        partId = this[SaleItems.partId].value,
        partName = this[SaleItems.partName],
        quantity = this[SaleItems.quantity],
        unitPriceCents = this[SaleItems.unitPriceCents],
        unitCostCents = this[SaleItems.unitCostCents],
        vatRate = this[SaleItems.vatRate] ?: VAT_RATE,
    )
}
