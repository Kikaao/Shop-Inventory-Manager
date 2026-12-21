package gr.motobruda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import gr.motobruda.data.Backup
import gr.motobruda.data.Db
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** Shown instead of the app when the database can't open, for example after a power cut. */
@Composable
fun StartErrorScreen(error: Exception, onRetry: () -> Unit) {
    var restoreError by remember { mutableStateOf<String?>(null) }

    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(24.dp)) {
                Text("Τα δεδομένα δεν άνοιξαν", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Δοκιμάστε πρώτα ξανά. Αν το αρχείο έχει χαλάσει, επιλέξτε το πιο πρόσφατο αντίγραφο ασφαλείας. " +
                        "Το χαλασμένο αρχείο δεν σβήνεται, μένει στον ίδιο φάκελο με άλλο όνομα.",
                )
                Spacer(Modifier.height(12.dp))
                Text("Αρχείο: ${Db.dbFile.absolutePath}", style = MaterialTheme.typography.bodySmall)
                Text("Λεπτομέρειες: ${error.message}", style = MaterialTheme.typography.bodySmall)
                restoreError?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onRetry) { Text("Δοκιμή ξανά") }
                    OutlinedButton(onClick = {
                        pickBackup()?.let { file ->
                            try {
                                Backup.restore(file)
                                onRetry()
                            } catch (e: Exception) {
                                restoreError = "Η επαναφορά δεν έγινε. Ελέγξτε ότι διαλέξατε αντίγραφο του MotoBruda. (${e.message})"
                            }
                        }
                    }) { Text("Επαναφορά από αντίγραφο…") }
                }
            }
        }
    }
}

private fun pickBackup(): File? {
    val chooser = JFileChooser().apply {
        dialogTitle = "Επιλέξτε αντίγραφο ασφαλείας"
        fileFilter = FileNameExtensionFilter("Αντίγραφα MotoBruda (*.db)", "db")
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}
