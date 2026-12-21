package gr.motobruda.data

import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update

class SettingsRepository {

    suspend fun get(key: String): String? = Db.tx {
        AppSettings.selectAll()
            .where { AppSettings.key eq key }
            .firstOrNull()
            ?.get(AppSettings.value)
    }

    suspend fun set(key: String, value: String): Unit = Db.tx {
        val updated = AppSettings.update({ AppSettings.key eq key }) {
            it[AppSettings.value] = value
        }
        if (updated == 0) {
            AppSettings.insert {
                it[AppSettings.key] = key
                it[AppSettings.value] = value
            }
        }
    }

    companion object {
        const val DARK_MODE = "dark_mode"
        const val BACKUP_FOLDER = "backup_folder"
        const val LAST_BACKUP = "last_backup"
        const val AUTO_BACKUP = "auto_backup"
    }
}
