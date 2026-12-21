package gr.motobruda.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** For things that are usually a mistake but can also be right, so they are asked and not blocked. */
@Composable
internal fun AreYouSureDialog(reasons: List<String>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Είστε σίγουροι;") },
        text = { Text(reasons.joinToString("\n\n")) },
        confirmButton = { Button(onClick = onDismiss) { Text("Επιστροφή") } },
        dismissButton = { TextButton(onClick = onConfirm) { Text("Ναι, αποθήκευση") } },
    )
}
