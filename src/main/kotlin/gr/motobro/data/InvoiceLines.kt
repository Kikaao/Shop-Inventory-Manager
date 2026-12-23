package gr.motobro.data

import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

// The usual rate. Each part can have its own, helmets for example are 13.
const val VAT_RATE = 24
private const val HELMET_VAT_RATE = 13
private val helmetWords = listOf("κράνος", "κράνη").map(::nameKey)

/** The rate a new part starts with. Only the words for the helmet itself, a visor "κράνους" has the usual rate. */
fun startVatRate(name: String, category: String): Int {
    val text = nameKey("$name $category")
    return if (helmetWords.any { it in text }) HELMET_VAT_RATE else VAT_RATE
}

/** One item on an invoice. id == null means it isn't saved yet, partId == null is an old entry without a part. */
data class InvoiceLine(
    val id: Long?,
    val partId: Long?,
    val name: String,
    val quantity: Int,
    val unitPriceCents: Long,
    val inSales: Boolean = false,
    val vatRate: Int? = null, // goes on top of a supplier price, is inside a customer price
    val supplierCode: String = "", // only on supplier lines
    val discountCents: Long = 0, // only on customer lines, from their sale
) {
    val totalCents: Long get() = unitPriceCents * quantity - discountCents
}

class PartDeletedException(val partName: String) : Exception("The part was deleted: $partName")

class InvoiceGoneException : Exception("The invoice has no items left, its sales were cancelled")

fun vatOf(netCents: Long, rate: Int): Long = (netCents * rate + 50) / 100

/**
 * VAT of a whole invoice, from (rate of the line, total of the line). Lines of the same rate are
 * added first, so cents aren't lost in rounding. invoiceRate 0 = the prices have VAT inside already.
 */
fun invoiceVat(lines: List<Pair<Int?, Long>>, invoiceRate: Int): Long {
    if (invoiceRate == 0) return 0
    return lines.groupBy({ it.first ?: invoiceRate }, { it.second }).entries
        .sumOf { (rate, totals) -> vatOf(totals.sum(), rate) }
}

/** The VAT that has to be added to the price of this supplier line, 0 when the price has it inside. */
internal fun missingVat(row: ResultRow): Int {
    val invoiceRate = row[SupplierInvoices.vatRate]
    return if (invoiceRate == 0) 0 else row[SupplierInvoiceLines.vatRate] ?: invoiceRate
}

/** (part, price) -> the VAT missing from that price, from the newest invoice that has it. Needs a transaction. */
internal fun missingVatByPrice(): Map<Pair<Long, Long>, Int> =
    // Oldest first, so the newest invoice stays in the map.
    (SupplierInvoiceLines innerJoin SupplierInvoices).selectAll()
        .orderBy(
            SupplierInvoices.invoiceDate to SortOrder.ASC,
            SupplierInvoices.id to SortOrder.ASC,
            SupplierInvoiceLines.id to SortOrder.ASC,
        )
        .mapNotNull { row ->
            row[SupplierInvoiceLines.partId]?.let { (it.value to row[SupplierInvoiceLines.unitPriceCents]) to missingVat(row) }
        }
        .toMap()

/**
 * Saves the lines of one invoice and moves the stock by the diference only.
 * stockSign is +1 when we buy and -1 when we sell. Must run inside a transaction.
 */
internal fun InvoiceLineTable.saveLines(
    parent: Column<EntityID<Long>>,
    parentId: Long,
    lines: List<InvoiceLine>,
    removedIds: Collection<Long>,
    stockSign: Int,
) {
    val table = this
    val old = table.selectAll().where { parent eq parentId }.associate { it[table.id].value to it.toInvoiceLine(table) }
    val stockChange = mutableMapOf<Long, Int>()
    fun move(partId: Long?, quantity: Int) {
        if (partId != null) stockChange.merge(partId, quantity * stockSign, Int::plus)
    }

    removedIds.mapNotNull { old[it] }.forEach { line ->
        table.deleteWhere { table.id eq line.id!! }
        move(line.partId, -line.quantity)
    }
    lines.forEach { line ->
        if (line.id == null) {
            val deleted = line.partId != null && Parts.selectAll().where { Parts.id eq line.partId }.first()[Parts.isDeleted]
            if (deleted) throw PartDeletedException(line.name)
            table.insert {
                it[parent] = parentId
                it[partId] = line.partId
                it[name] = line.name
                it[quantity] = line.quantity
                it[unitPriceCents] = line.unitPriceCents
                it[vatRate] = line.vatRate
                if (table == CustomerChargeLines) it[CustomerChargeLines.discountCents] = line.discountCents
                if (table == SupplierInvoiceLines) it[SupplierInvoiceLines.supplierCode] = line.supplierCode
            }
            move(line.partId, line.quantity)
        } else {
            // The line can be gone if its sale was cancelled in the meantime.
            val before = old[line.id] ?: return@forEach
            table.update({ table.id eq line.id }) {
                it[quantity] = line.quantity
                it[unitPriceCents] = line.unitPriceCents
                it[vatRate] = line.vatRate
                if (table == CustomerChargeLines) it[CustomerChargeLines.discountCents] = line.discountCents
                if (table == SupplierInvoiceLines) it[SupplierInvoiceLines.supplierCode] = line.supplierCode
            }
            move(before.partId, line.quantity - before.quantity)
        }
    }
    changeStock(stockChange)
}

/** partId -> how many pieces to add or take. Must run inside a transaction. */
internal fun changeStock(changes: Map<Long, Int>) {
    val byActivePart = mutableMapOf<Long, Int>()
    changes.forEach { (partId, change) -> byActivePart.merge(activePart(partId), change, Int::plus) }
    byActivePart.filterValues { it != 0 }.forEach { (partId, change) ->
        val part = Parts.selectAll().where { Parts.id eq partId }.first()
        val now = part[Parts.quantity]
        // Only block when we take stock away, never when we ad to it.
        if (change < 0 && now + change < 0) throw InsufficientStockException(part[Parts.name], now, -change)
        Parts.update({ Parts.id eq partId }) { it[quantity] = now + change }
    }
}

/** If the part was deleted and made again with the same code, the stock belongs to the new one. */
private fun activePart(partId: Long): Long {
    val part = Parts.selectAll().where { Parts.id eq partId }.first()
    return if (part[Parts.isDeleted]) findActivePart(part[Parts.sku]) ?: partId else partId
}

internal fun ResultRow.toInvoiceLine(table: InvoiceLineTable) = InvoiceLine(
    id = this[table.id].value,
    partId = this[table.partId]?.value,
    name = this[table.name],
    quantity = this[table.quantity],
    unitPriceCents = this[table.unitPriceCents],
    inSales = table == CustomerChargeLines && this[CustomerChargeLines.saleItemId] != null,
    vatRate = this[table.vatRate],
    supplierCode = if (table == SupplierInvoiceLines) this[SupplierInvoiceLines.supplierCode] else "",
    discountCents = if (table == CustomerChargeLines) this[CustomerChargeLines.discountCents] else 0,
)

/** Older sales don't know the VAT of their buying price, so it's saved while the invoice still has that price. */
internal fun addCostVatToOldSales() {
    val old = SaleItems.selectAll().where { SaleItems.costVatRate.isNull() }.toList()
    if (old.isEmpty()) return
    val missingVat = missingVatByPrice()
    old.forEach { item ->
        val rate = missingVat[item[SaleItems.partId].value to item[SaleItems.unitCostCents]] ?: return@forEach
        SaleItems.update({ SaleItems.id eq item[SaleItems.id] }) { it[costVatRate] = rate }
    }
}

/** Older versions kept only a total per invoice, so give each of those one line with that amount. */
internal fun addLinesToOldInvoices() {
    val withLines = SupplierInvoiceLines.selectAll().map { it[SupplierInvoiceLines.invoiceId].value }.toSet()
    SupplierInvoices.selectAll().filter { it[SupplierInvoices.id].value !in withLines }.forEach { row ->
        SupplierInvoiceLines.insert {
            it[invoiceId] = row[SupplierInvoices.id]
            it[name] = OLD_ENTRY
            it[quantity] = 1
            it[unitPriceCents] = row[SupplierInvoices.amountCents]
        }
    }

    val chargesWithLines = CustomerChargeLines.selectAll().map { it[CustomerChargeLines.chargeId].value }.toSet()
    CustomerCharges.selectAll().filter { it[CustomerCharges.id].value !in chargesWithLines }.forEach { row ->
        val saleId = row[CustomerCharges.saleId]
        if (saleId == null) {
            CustomerChargeLines.insert {
                it[chargeId] = row[CustomerCharges.id]
                it[name] = OLD_ENTRY
                it[quantity] = 1
                it[unitPriceCents] = row[CustomerCharges.amountCents]
            }
        } else {
            SaleItems.selectAll().where { SaleItems.saleId eq saleId }.toList().forEach { addSaleItem(row[CustomerCharges.id].value, it) }
        }
    }
}

/** Copies a sold item to the customer's invoice. The stock was already taken by the sale. */
internal fun addSaleItem(charge: Long, item: ResultRow) {
    CustomerChargeLines.insert {
        it[chargeId] = charge
        it[saleItemId] = item[SaleItems.id]
        it[partId] = item[SaleItems.partId]
        it[name] = item[SaleItems.partName]
        it[quantity] = item[SaleItems.quantity]
        it[unitPriceCents] = item[SaleItems.unitPriceCents]
        it[vatRate] = item[SaleItems.vatRate]
        it[discountCents] = item[SaleItems.discountCents]
    }
}

private const val OLD_ENTRY = "Παλιά εγγραφή"
