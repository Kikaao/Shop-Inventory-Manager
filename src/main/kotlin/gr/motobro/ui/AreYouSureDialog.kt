package gr.motobro.ui

import androidx.compose.runtime.Composable

/** For things that are usually a mistake but can also be right, so they are asked and not blocked. */
@Composable
internal fun AreYouSureDialog(reasons: List<String>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    MessagePopup("Είστε σίγουροι;", reasons.joinToString("\n\n"), onDismiss) {
        PlainButton("Ναι, αποθήκευση", onConfirm)
        MainButton("Επιστροφή", onDismiss)
    }
}
