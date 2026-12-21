package gr.motobruda.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.sqlite.SQLiteConfig
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.sql.DriverManager
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.swing.filechooser.FileSystemView

object Backup {

    const val KEEP_AUTO = 30

    private val stampFormat = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    private val autoName = Regex("motobruda-auto-(\\d{8})-\\d{6}\\.db")

    /** Used until the owner picks a folder. Windows says where Documents is, as it can be in OneDrive. */
    val defaultDir: File by lazy { File(FileSystemView.getFileSystemView().defaultDirectory, "MotoBruda") }

    /**
     * Writes a consistent single-file backup of the database into [destDir] and returns the
     * created file. Uses SQLite's `VACUUM INTO`, which produces a clean standalone copy even
     * though the live database runs in WAL mode — safer than copying the .db/.db-wal/.db-shm
     * files by hand. Runs on a fresh connection because VACUUM cannot run inside a transaction.
     */
    suspend fun backupTo(destDir: File, kind: String = "backup"): File = withContext(Dispatchers.IO) {
        if (!destDir.exists()) destDir.mkdirs()
        val dest = File(destDir, "motobruda-$kind-${LocalDateTime.now().format(stampFormat)}.db")
        // SQLite string literals only escape a single quote by doubling it.
        val escapedPath = dest.absolutePath.replace("'", "''")
        DriverManager.getConnection("jdbc:sqlite:${Db.dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { st ->
                st.execute("VACUUM INTO '$escapedPath'")
            }
        }
        dest
    }

    /** The automatic ones have their own name, so the old ones can go without touching those made by hand. */
    suspend fun autoBackupTo(destDir: File) {
        backupTo(destDir, "auto")
        withContext(Dispatchers.IO) {
            val copies = destDir.listFiles { file -> autoName.matches(file.name) }.orEmpty().sortedByDescending { it.name }
            // One for each day, or opening the app many times would push out the older days.
            val kept = copies.distinctBy { autoName.matchEntire(it.name)!!.groupValues[1] }.take(KEEP_AUTO)
            (copies - kept.toSet()).forEach { it.delete() }
        }
    }

    /** Puts a backup in the place of the database. The damaged files stay next to it with another name. */
    fun restore(backup: File) {
        val readOnly = SQLiteConfig().apply { setReadOnly(true) }.toProperties()
        DriverManager.getConnection("jdbc:sqlite:${backup.absolutePath}", readOnly).use { conn ->
            conn.createStatement().use { st ->
                val healthy = st.executeQuery("PRAGMA integrity_check").use { it.next() && it.getString(1) == "ok" }
                val ours = st.executeQuery("SELECT count(*) FROM sqlite_master WHERE name = 'parts'").use { it.next() && it.getInt(1) == 1 }
                if (!healthy || !ours) throw IOException("Not a MotoBruda backup: ${backup.name}")
            }
        }
        // Copied first, so if the USB fails halfway nothing has changed yet.
        val copy = File(Db.dataDir, "restoring.db")
        backup.copyTo(copy, overwrite = true)
        val stamp = LocalDateTime.now().format(stampFormat)
        listOf("", "-wal", "-shm").map { File(Db.dbFile.path + it) }.filter { it.exists() }
            .forEach { Files.move(it.toPath(), File(Db.dataDir, "damaged-$stamp-${it.name}").toPath()) }
        Files.move(copy.toPath(), Db.dbFile.toPath())
    }
}
