package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import gr.motobro.data.Backup
import gr.motobro.data.ErrorLog
import gr.motobro.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

class BackupViewModel(
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    var defaultFolder by mutableStateOf<String?>(null)
        private set
    var lastBackup by mutableStateOf<String?>(null)
        private set
    var autoBackup by mutableStateOf(false)
        private set
    var working by mutableStateOf(false)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    var isError by mutableStateOf(false)
        private set
    var autoBackupFailed by mutableStateOf(false)
        private set

    fun load() = scope.launch {
        defaultFolder = backupFolder()
        lastBackup = settings.get(SettingsRepository.LAST_BACKUP)
        autoBackup = autoBackupOn()
    }

    private suspend fun backupFolder(): String =
        settings.get(SettingsRepository.BACKUP_FOLDER) ?: Backup.defaultDir.absolutePath

    /** On until someone turns it off. */
    private suspend fun autoBackupOn(): Boolean = settings.get(SettingsRepository.AUTO_BACKUP) != "0"

    fun backupTo(dir: File) = scope.launch {
        working = true
        status = null
        try {
            val file = Backup.backupTo(dir)
            val now = formatDateTime(LocalDateTime.now())
            settings.set(SettingsRepository.BACKUP_FOLDER, dir.absolutePath)
            settings.set(SettingsRepository.LAST_BACKUP, now)
            defaultFolder = dir.absolutePath
            lastBackup = now
            isError = false
            autoBackupFailed = false
            status = "Το αντίγραφο δημιουργήθηκε: ${file.name}"
        } catch (e: Exception) {
            ErrorLog.write(e)
            isError = true
            status = "Σφάλμα κατά τη δημιουργία αντιγράφου: ${e.message}"
        } finally {
            working = false
        }
    }

    fun setAutoBackup(enabled: Boolean) = scope.launch {
        autoBackup = enabled
        settings.set(SettingsRepository.AUTO_BACKUP, if (enabled) "1" else "0")
    }

    /** Called once at startup. The app often stays open all day, so one backup at the start isn't enough. */
    fun keepBackingUp(every: Duration = 1.hours) = scope.launch {
        while (true) {
            // On its own, so one that fails doesn't stop the next ones.
            autoBackup()
            delay(every)
        }
    }

    private fun autoBackup() = scope.launch {
        if (autoBackupOn()) {
            val folder = backupFolder()
            try {
                Backup.autoBackupTo(File(folder))
                settings.set(SettingsRepository.LAST_BACKUP, formatDateTime(LocalDateTime.now()))
                // The USB is back, so the old warning isn't true anymore.
                if (autoBackupFailed) {
                    autoBackupFailed = false
                    isError = false
                    status = null
                }
            } catch (e: Exception) {
                ErrorLog.write(e)
                // A missing USB drive shouldn't block the work, but the owner must know there's no new backup.
                autoBackupFailed = true
                isError = true
                status = "Το αυτόματο αντίγραφο απέτυχε. Ελέγξτε ότι ο φάκελος ή το USB είναι διαθέσιμο: $folder"
            }
            load()
        }
    }
}
