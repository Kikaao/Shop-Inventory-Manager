package gr.motobro.data

import org.jetbrains.exposed.dao.id.LongIdTable
import org.jetbrains.exposed.sql.ReferenceOption
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.javatime.date
import org.jetbrains.exposed.sql.javatime.datetime

// ---------- Feature 1: Parts / stock ----------

object Parts : LongIdTable("parts") {
    val sku = varchar("sku", 64)
    val name = varchar("name", 200)
    val category = varchar("category", 100).default("")
    val description = text("description").default("")
    val quantity = integer("quantity").default(0)
    // All money stored as euro-cents (Long) to avoid floating point errors.
    val costPriceCents = long("cost_price_cents").default(0)
    val retailPriceCents = long("sell_price_cents").default(0) // Λιανική τιμή
    val wholesalePriceCents = long("wholesale_price_cents").default(0) // Χονδρική τιμή
    val shelfLocation = varchar("shelf_location", 64).default("")
    val vatRate = integer("vat_rate").default(VAT_RATE)
    // Chosen by the owner, null = the one from the newest invoice.
    val supplierId = reference("supplier_id", Suppliers).nullable()
    // Feature 2: per-part threshold; null = no low-stock alert for this part.
    val lowStockThreshold = integer("low_stock_threshold").nullable()
    val isDeleted = bool("is_deleted").default(false)
    val createdAt = datetime("created_at")
    val updatedAt = datetime("updated_at")

    init {
        index(false, sku)
        index(false, name)
    }
}

object BikeModels : LongIdTable("bike_models") {
    val brand = varchar("brand", 80)
    val model = varchar("model", 120)

    init {
        uniqueIndex(brand, model)
    }
}

// Many-to-many: a part fits multiple bike models.
object PartFitments : Table("part_fitments") {
    val partId = reference("part_id", Parts, onDelete = ReferenceOption.CASCADE)
    val bikeModelId = reference("bike_model_id", BikeModels, onDelete = ReferenceOption.CASCADE)
    override val primaryKey = PrimaryKey(partId, bikeModelId)
}

// ---------- Feature 3: Supplier ledger (accounts payable) ----------

object Suppliers : LongIdTable("suppliers") {
    val name = varchar("name", 200)
    val phone = varchar("phone", 40).default("")
    val notes = text("notes").default("")
    // Electricity, water, rent: its invoices have no parts and come out of the profit.
    val isExpense = bool("is_expense").default(false)
    val isDeleted = bool("is_deleted").default(false)
}

object SupplierInvoices : LongIdTable("supplier_invoices") {
    val supplierId = reference("supplier_id", Suppliers)
    val invoiceNumber = varchar("invoice_number", 64).default("")
    val invoiceDate = date("invoice_date")
    val dueDate = date("due_date").nullable()
    val amountCents = long("amount_cents") // total of the lines, with VAT
    val vatRate = integer("vat_rate").default(0) // 0 = prices already final
    val notes = text("notes").default("")
    // Supports migration path: opening balance from the old XP program is just an invoice row.
}

// Same columns for what we buy and what we sell.
abstract class InvoiceLineTable(tableName: String) : LongIdTable(tableName) {
    val partId = reference("part_id", Parts).nullable()
    val name = varchar("name", 200)
    val quantity = integer("quantity")
    val unitPriceCents = long("unit_price_cents")
    // Supplier: the VAT that goes on top of the price, null on old lines that follow the rate of their invoice.
    // Customer: the VAT that is inside the price, 0 = sold without it, null on old lines that follow their sale.
    val vatRate = integer("vat_rate").nullable()
}

object SupplierInvoiceLines : InvoiceLineTable("supplier_invoice_lines") {
    val invoiceId = reference("invoice_id", SupplierInvoices, onDelete = ReferenceOption.CASCADE)
    // The code the supplier uses for this part, to say on the phone.
    val supplierCode = varchar("supplier_code", 64).default("")
}

// Payments may target a specific invoice (partial payments) or be general (invoiceId = null).
object SupplierPayments : LongIdTable("supplier_payments") {
    val supplierId = reference("supplier_id", Suppliers)
    val invoiceId = reference("invoice_id", SupplierInvoices).nullable()
    val date = date("date")
    val amountCents = long("amount_cents")
    val notes = text("notes").default("")
}

// ---------- Feature 4: Customer ledger (accounts receivable) ----------

object Customers : LongIdTable("customers") {
    val name = varchar("name", 200)
    val phone = varchar("phone", 40).default("")
    val notes = text("notes").default("")
    val useWholesale = bool("use_wholesale").default(false)
    val isDeleted = bool("is_deleted").default(false)
}

// An invoice of the customer. saleId is only used by old data, now each line knows its sale.
object CustomerCharges : LongIdTable("customer_charges") {
    val customerId = reference("customer_id", Customers)
    val saleId = reference("sale_id", Sales).nullable()
    val date = date("date")
    val amountCents = long("amount_cents")
    val notes = text("notes").default("")
}

object CustomerChargeLines : InvoiceLineTable("customer_charge_lines") {
    val chargeId = reference("charge_id", CustomerCharges, onDelete = ReferenceOption.CASCADE)
    val saleItemId = reference("sale_item_id", SaleItems).nullable()
    val discountCents = long("discount_cents").default(0) // same as on its sale
}

object CustomerPayments : LongIdTable("customer_payments") {
    val customerId = reference("customer_id", Customers)
    val chargeId = reference("charge_id", CustomerCharges).nullable()
    val date = date("date")
    val amountCents = long("amount_cents")
    val byCard = bool("by_card").default(false)
    val notes = text("notes").default("")
}

// ---------- Feature 5: Sales / invoice history ----------

object Sales : LongIdTable("sales") {
    val dateTime = datetime("date_time")
    val customerId = reference("customer_id", Customers).nullable()
    val paymentType = varchar("payment_type", 16) // "CASH" | "CARD" | "CREDIT"
    val totalCents = long("total_cents")
    val notes = text("notes").default("")
}

object SaleItems : LongIdTable("sale_items") {
    val saleId = reference("sale_id", Sales, onDelete = ReferenceOption.CASCADE)
    val partId = reference("part_id", Parts)
    // Snapshots at time of sale, so history stays correct if the part is renamed/repriced.
    val partName = varchar("part_name", 200)
    val quantity = integer("quantity")
    val unitPriceCents = long("unit_price_cents")
    val unitCostCents = long("unit_cost_cents")
    val costVatRate = integer("cost_vat_rate").nullable() // VAT missing from the buying price, null = unknown
    val vatRate = integer("vat_rate").nullable() // 0 = wholesale, null = sold before rates were saved
    // Off the whole line. The VAT stays the one of the full price, the shop pays the discount from its profit.
    val discountCents = long("discount_cents").default(0)
}

// ---------- Misc ----------

object AppSettings : Table("app_settings") {
    val key = varchar("key", 64)
    val value = text("value")
    override val primaryKey = PrimaryKey(key)
}

val allTables = arrayOf(
    Parts, BikeModels, PartFitments,
    Suppliers, SupplierInvoices, SupplierPayments,
    Customers, Sales, CustomerCharges, CustomerPayments,
    SaleItems, SupplierInvoiceLines, CustomerChargeLines, AppSettings,
)
