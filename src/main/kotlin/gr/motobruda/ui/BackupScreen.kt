package gr.motobruda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import gr.motobruda.data.Backup
import gr.motobruda.data.Db
import java.io.File
import javax.swing.JFileChooser

@Composable
fun BackupScreen(vm: BackupViewModel) {
    Column(Modifier.fillMaxSize().padding(24.dp).widthIn(max = 720.dp)) {
        Text("Αντίγραφο ασφαλείας", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Δημιουργήστε αντίγραφο όλων των δεδομένων (ανταλλακτικά, καρτέλες, πωλήσεις) σε άλλο φάκελο ή σε στικάκι USB. " +
                "Κρατήστε τακτικά αντίγραφα ώστε να μη χαθεί τίποτα αν χαλάσει ο υπολογιστής.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(20.dp))
        Text("Τρέχον αρχείο δεδομένων:", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(Db.dbFile.absolutePath, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                enabled = !vm.working,
                onClick = { pickFolder("Επιλέξτε φάκελο για το αντίγραφο")?.let(vm::backupTo) },
            ) { Text("Δημιουργία αντιγράφου…") }

            if (vm.defaultFolder != null) {
                OutlinedButton(
                    enabled = !vm.working,
                    onClick = { vm.backupTo(File(vm.defaultFolder!!)) },
                ) { Text("Αντίγραφο στον ίδιο φάκελο") }
            }

            if (vm.working) {
                CircularProgressIndicator(Modifier.height(24.dp).widthIn(min = 24.dp))
            }
        }

        vm.defaultFolder?.let {
            Spacer(Modifier.height(12.dp))
            Text("Φάκελος αντιγράφων: $it", style = MaterialTheme.typography.bodyMedium)
        }
        vm.lastBackup?.let {
            Spacer(Modifier.height(4.dp))
            Text("Τελευταίο αντίγραφο: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        vm.status?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = if (vm.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(28.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Αυτόματο αντίγραφο κατά το άνοιγμα", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Κάθε φορά που ανοίγει η εφαρμογή, δημιουργείται αυτόματα αντίγραφο στον παραπάνω φάκελο. Κρατιέται ένα για κάθε ημέρα, για τις ${Backup.KEEP_AUTO} τελευταίες.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = vm.autoBackup,
                onCheckedChange = vm::setAutoBackup,
            )
        }
    }
}

/** Native folder picker. Blocks briefly while the OS dialog is open, which is fine for desktop. */
private fun pickFolder(title: String): File? {
    val chooser = JFileChooser().apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = title
    }
    return if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}
