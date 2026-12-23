package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import gr.motobro.data.Backup
import gr.motobro.data.Db
import java.io.File
import javax.swing.JFileChooser

@Composable
fun BackupScreen(vm: BackupViewModel) {
    Column(Modifier.fillMaxSize()) {
        PageBar("Αντίγραφο ασφαλείας")
        PageContent {
            Panel(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                PanelTitle("Δημιουργία αντιγράφου")
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Δημιουργήστε αντίγραφο όλων των δεδομένων (ανταλλακτικά, καρτέλες, πωλήσεις) σε άλλο φάκελο ή σε στικάκι USB. " +
                            "Κρατήστε τακτικά αντίγραφα ώστε να μη χαθεί τίποτα αν χαλάσει ο υπολογιστής.",
                    )
                    InfoRow("Αρχείο δεδομένων", Db.dbFile.absolutePath)
                    vm.defaultFolder?.let { InfoRow("Φάκελος αντιγράφων", it) }
                    vm.lastBackup?.let { InfoRow("Τελευταίο αντίγραφο", it) }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MainButton(
                            "Δημιουργία αντιγράφου…",
                            enabled = !vm.working,
                            onClick = { pickFolder("Επιλέξτε φάκελο για το αντίγραφο")?.let(vm::backupTo) },
                        )
                        if (vm.defaultFolder != null) {
                            PlainButton(
                                "Αντίγραφο στον ίδιο φάκελο",
                                enabled = !vm.working,
                                onClick = { vm.backupTo(File(vm.defaultFolder!!)) },
                            )
                        }
                        if (vm.working) CircularProgressIndicator(Modifier.size(24.dp))
                    }
                    vm.status?.let {
                        Text(it, color = if (vm.isError) MaterialTheme.colorScheme.error else LocalExtraColors.current.ok)
                    }
                }
            }
            Panel(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                PanelTitle("Αυτόματο αντίγραφο")
                Column(Modifier.padding(12.dp)) {
                    CheckRow("Δημιουργία αντιγράφου όταν ανοίγει η εφαρμογή και μετά κάθε μία ώρα", vm.autoBackup, vm::setAutoBackup)
                    Text(
                        "Πηγαίνει στον παραπάνω φάκελο. Κρατιέται το πιο πρόσφατο κάθε ημέρας, για τις ${Backup.KEEP_AUTO} τελευταίες.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row {
        Text(label, Modifier.width(170.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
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
