package gr.motobro.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.exists
import org.jetbrains.exposed.sql.transactions.TransactionManager
import org.jetbrains.exposed.sql.transactions.transaction
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import java.io.File
import java.sql.Connection

object Db {

    /** %APPDATA%\MotoBro\motobro.db */
    val dataDir: File = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MotoBro")
    val dbFile: File = File(dataDir, "motobro.db")

    fun init() {
        dataDir.mkdirs()
        val config = SQLiteConfig().apply {
            enforceForeignKeys(true)
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            // Wait for a lock instead of failing immediately if two operations overlap.
            busyTimeout = 5000
        }
        val dataSource = SQLiteDataSource(config).apply {
            url = "jdbc:sqlite:${dbFile.absolutePath}"
        }
        Database.connect(dataSource)
        // SQLite only supports SERIALIZABLE.
        TransactionManager.manager.defaultIsolationLevel = Connection.TRANSACTION_SERIALIZABLE
        // Keep a copy of the old data before the invoice lines are added.
        val needsUpgrade = transaction { SupplierInvoices.exists() && !SupplierInvoiceLines.exists() }
        if (needsUpgrade) runBlocking { Backup.backupTo(File(dataDir, "before-upgrade")) }
        transaction {
            // createMissingTablesAndColumns also ALTERs existing tables when a new column is added,
            // so the database file created by earlier versions of the app keeps working.
            SchemaUtils.createMissingTablesAndColumns(*allTables)
            addLinesToOldInvoices()
            addCostVatToOldSales()
        }
    }

    /** Run a database transaction off the UI thread. */
    suspend fun <T> tx(block: () -> T): T = withContext(Dispatchers.IO) {
        transaction { block() }
    }
}
