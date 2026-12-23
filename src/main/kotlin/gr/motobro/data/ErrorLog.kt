package gr.motobro.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Every error goes in a file next to the database, so the shop can send it to us. */
object ErrorLog {
    val file: File = File(Db.dataDir, "errors.txt")
    private const val MAX_BYTES = 1_000_000L
    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    @Synchronized
    fun write(error: Throwable) {
        error.printStackTrace()
        // A full disk or a locked file must not become a second error.
        runCatching {
            file.parentFile.mkdirs()
            // An error that comes again and again shouldn't fil the disk, so only the last two files stay.
            if (file.length() > MAX_BYTES) {
                Files.move(file.toPath(), File(Db.dataDir, "errors-old.txt").toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            file.appendText("${LocalDateTime.now().format(timeFormat)}\n${error.stackTraceToString()}\n")
        }
    }
}
