package gr.motobruda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import gr.motobruda.data.Db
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

    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 2.dp,
            modifier = Modifier.widthIn(min = 440.dp, max = 560.dp),
        ) {
            Column(Modifier.padding(24.dp)) {
                Text("Ρυθμίσεις", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text("Σκούρο θέμα", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = darkMode, onCheckedChange = onDarkModeChange)
                }
                Spacer(Modifier.height(16.dp))

                Text("Αρχείο βάσης δεδομένων:", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    Db.dbFile.absolutePath,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    openError = try {
                        Desktop.getDesktop().open(Db.dataDir)
                        null
                    } catch (e: Exception) {
                        "Δεν ήταν δυνατό το άνοιγμα του φακέλου."
                    }
                }) { Text("Άνοιγμα φακέλου") }

                openError?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(20.dp))
                Text("Δοκιμαστικά δεδομένα:", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Φορτώνει ενδεικτικά ανταλλακτικά, προμηθευτές, πελάτες και πωλήσεις για δοκιμή. Γίνεται μόνο μία φορά.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { onLoadSampleData { sampleStatus = it } }) {
                    Text("Φόρτωση δοκιμαστικών δεδομένων")
                }
                sampleStatus?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    "Έκδοση εφαρμογής: 1.0.0",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = onClose) { Text("Κλείσιμο") }
                }
            }
        }
    }
}
