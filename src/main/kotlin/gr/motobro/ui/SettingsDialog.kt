package gr.motobro.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import gr.motobro.data.Db
import java.awt.Desktop

@Composable
fun SettingsDialog(
    darkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit,
    onLoadSampleData: (onResult: (String) -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    var openError by remember { mutableStateOf<String?>(null) }
    var sampleStatus by remember { mutableStateOf<String?>(null) }

    Popup("Ρυθμίσεις", onClose, width = 500.dp, closeOnClickOutside = true, actions = { MainButton("Κλείσιμο", onClose) }) {
        CheckRow("Σκούρο θέμα", darkMode, onDarkModeChange)

        Text("Αρχείο βάσης δεδομένων", style = MaterialTheme.typography.titleSmall)
        Text(Db.dbFile.absolutePath, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PlainButton("Άνοιγμα φακέλου", {
            openError = try {
                Desktop.getDesktop().open(Db.dataDir)
                null
            } catch (e: Exception) {
                "Δεν ήταν δυνατό το άνοιγμα του φακέλου."
            }
        })
        openError?.let { ErrorText(it) }

        Text("Δοκιμαστικά δεδομένα", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
        Text(
            "Φορτώνει ενδεικτικά ανταλλακτικά, προμηθευτές, πελάτες και πωλήσεις για δοκιμή. Γίνεται μόνο μία φορά.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PlainButton("Φόρτωση δοκιμαστικών δεδομένων", { onLoadSampleData { sampleStatus = it } })
        sampleStatus?.let { Text(it, color = LocalExtraColors.current.ok) }

        Text(
            "Έκδοση εφαρμογής: 1.0.0",
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
