package gr.motobruda.data

import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * One-off demo data so the shop owner can see the app populated before entering real stock.
 * Guarded by a settings flag so it can't double-insert. Everything here is realistic Greek
 * motorcycle-shop data, and it exercises every feature: parts with fitments, low-stock alerts,
 * supplier and customer ledgers with partial payments, and cash + credit sales.
 */
object SampleData {

    private const val LOADED_FLAG = "sample_data_loaded"

    // A double click would load everything twice.
    private val lock = Mutex()

    suspend fun isLoaded(): Boolean = Db.tx {
        AppSettings.selectAll().where { AppSettings.key eq LOADED_FLAG }.any()
    }

    /** Returns false if sample data was already loaded before (no-op in that case). */
    suspend fun loadIfEmpty(): Boolean = lock.withLock {
        if (isLoaded()) return false
        seed()
        markLoaded()
        return true
    }

    private suspend fun markLoaded() = Db.tx {
        AppSettings.insert {
            it[key] = LOADED_FLAG
            it[value] = "1"
        }
    }

    private suspend fun seed() {
        val partRepo = PartRepository()
        val supplierRepo = SupplierRepository()
        val customerRepo = CustomerRepository()
        val saleRepo = SaleRepository()
        val today = LocalDate.now()

        // ---- Parts (prices in euros; helper below converts to cents) ----
        val filterId = partRepo.create(
            PartInput("FIL-OIL-HON", "Φίλτρο λαδιού", "Φίλτρα", "Ανταλλακτικό φίλτρο λαδιού", 24, e(2, 50), e(9, 90), e(6, 90), "A1", 6,
                listOf("Honda" to "Innova", "Honda" to "Astrea", "Honda" to "Supra")),
        )
        val plugId = partRepo.create(
            PartInput("NGK-CPR6", "Μπουζί NGK CPR6", "Μπουζί", "Μπουζί για μικρά δίκυκλα", 40, e(1, 80), e(6, 50), e(4, 50), "A2", 10,
                listOf("Honda" to "Innova", "Yamaha" to "Crypton", "Suzuki" to "Address")),
        )
        val batteryId = partRepo.create(
            PartInput("BAT-YTX7A", "Μπαταρία YTX7A-BS", "Μπαταρίες", "Μπαταρία κλειστού τύπου 12V 6Ah", 3, e(18, 0), e(42, 0), e(29, 90), "B1", 4,
                listOf("Yamaha" to "Crypton", "Piaggio" to "Liberty", "SYM" to "Symphony")),
        )
        val tireId = partRepo.create(
            PartInput("TIR-9080-17", "Ελαστικό 90/80-17", "Ελαστικά", "Εμπρόσθιο ελαστικό δρόμου", 6, e(16, 0), e(39, 0), e(28, 0), "C3", 3,
                listOf("Honda" to "Astrea", "Yamaha" to "Crypton")),
        )
        val brakeId = partRepo.create(
            PartInput("BRK-PAD-SYM", "Τακάκια φρένων", "Φρένα", "Εμπρόσθια τακάκια", 12, e(4, 0), e(13, 90), e(9, 90), "C1", 5,
                listOf("SYM" to "Symphony", "SYM" to "Fiddle", "Piaggio" to "Liberty")),
        )
        val chainId = partRepo.create(
            PartInput("CHN-428-120", "Αλυσίδα κίνησης 428", "Μετάδοση", "Αλυσίδα 428 - 120 κρίκοι", 8, e(7, 50), e(21, 0), e(15, 0), "D2", 4,
                listOf("Honda" to "Innova", "Honda" to "Supra", "Yamaha" to "Crypton")),
        )
        partRepo.create(
            PartInput("OIL-10W40-1", "Λάδι κινητήρα 10W-40 1L", "Λάδια", "Ημισυνθετικό λάδι", 30, e(5, 0), e(13, 50), e(9, 90), "E1", 8,
                listOf("Honda" to "Innova", "Yamaha" to "Crypton", "SYM" to "Symphony", "Piaggio" to "Liberty")),
        )

        // ---- Suppliers with invoices and payments ----
        val motoImport = supplierRepo.createSupplier(SupplierInput("Moto Import ΑΕ", "2310123456", "Κύριος προμηθευτής ανταλλακτικών"))
        supplierRepo.saveInvoice(motoImport, null, SupplierInvoiceInput("A-1024", today.minusDays(40), today.minusDays(10), 0, "", oneLine("Ανταλλακτικά", e(620, 0))))
        supplierRepo.saveInvoice(motoImport, null, SupplierInvoiceInput("A-1090", today.minusDays(15), today.plusDays(15), 0, "", oneLine("Ανταλλακτικά", e(340, 0))))
        // Pays off the first invoice fully, leaves the second open.
        supplierRepo.addPayment(motoImport, SupplierPaymentInput(null, today.minusDays(8), e(620, 0), "Εξόφληση A-1024"))

        val elastika = supplierRepo.createSupplier(SupplierInput("Ελαστικά Βορρά", "2310777888", "Ελαστικά και ζάντες"))
        supplierRepo.saveInvoice(elastika, null, SupplierInvoiceInput("E-560", today.minusDays(20), today.plusDays(10), 0, "", oneLine("Ανταλλακτικά", e(450, 0))))
        supplierRepo.addPayment(elastika, SupplierPaymentInput(null, today.minusDays(5), e(200, 0), "Έναντι"))

        supplierRepo.createSupplier(SupplierInput("Μπαταρίες Ελλάς", "2109990000", "Μπαταρίες δικύκλων"))

        // ---- Customers with ledger history ----
        val giannis = customerRepo.createCustomer(CustomerInput("Γιάννης Παπαδόπουλος", "6944111222", "Τακτικός πελάτης"))
        customerRepo.saveCharge(giannis, null, CustomerChargeInput(today.minusDays(30), "", oneLine("Service + ανταλλακτικά", e(120, 0))))
        customerRepo.addPayment(giannis, CustomerPaymentInput(null, today.minusDays(25), e(70, 0), "Έναντι"))

        val nikos = customerRepo.createCustomer(CustomerInput("Νίκος Μοτο Σέρβις", "6977333444", "Συνεργαζόμενο συνεργείο - χονδρική", useWholesale = true))
        customerRepo.saveCharge(nikos, null, CustomerChargeInput(today.minusDays(12), "", oneLine("Παραγγελία ανταλλακτικών", e(300, 0))))

        customerRepo.createCustomer(CustomerInput("Μαρία Κ.", "6900555666", ""))

        // ---- Sales (decrement stock, and the credit one charges Nikos' ledger) ----
        saleRepo.createSale(
            SaleInput(
                dateTime = LocalDateTime.now().minusDays(3).withHour(11).withMinute(20),
                customerId = null,
                paymentType = PaymentType.CASH,
                notes = "",
                lines = listOf(
                    SaleLineInput(filterId, "Φίλτρο λαδιού", 1, e(9, 90), e(2, 50)),
                    SaleLineInput(plugId, "Μπουζί NGK CPR6", 1, e(6, 50), e(1, 80)),
                ),
            ),
        )
        saleRepo.createSale(
            SaleInput(
                dateTime = LocalDateTime.now().minusDays(1).withHour(17).withMinute(5),
                customerId = nikos,
                paymentType = PaymentType.CREDIT,
                notes = "Χονδρική",
                lines = listOf(
                    SaleLineInput(brakeId, "Τακάκια φρένων", 4, e(9, 90), e(4, 0)),
                    SaleLineInput(chainId, "Αλυσίδα κίνησης 428", 2, e(15, 0), e(7, 50)),
                ),
            ),
        )
        saleRepo.createSale(
            SaleInput(
                dateTime = LocalDateTime.now().withHour(9).withMinute(45),
                customerId = null,
                paymentType = PaymentType.CASH,
                notes = "",
                lines = listOf(
                    SaleLineInput(tireId, "Ελαστικό 90/80-17", 1, e(39, 0), e(16, 0)),
                    SaleLineInput(batteryId, "Μπαταρία YTX7A-BS", 1, e(42, 0), e(18, 0)),
                ),
            ),
        )
    }

    private fun oneLine(name: String, cents: Long) = listOf(InvoiceLine(null, null, name, 1, cents))

    /** euros + cents -> total cents, e.g. e(6, 90) = 690. */
    private fun e(euros: Int, cents: Int): Long = euros * 100L + cents
}
