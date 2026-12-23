package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val everywhere = listOf(
    "F2" to "Αναζήτηση",
    "F3" to "Νέα πώληση, από κάθε σελίδα",
    "F9" to "Αποθήκευση, καταχώρηση ή το κύριο κουμπί ενός παραθύρου",
    "Esc" to "Πίσω ή κλείσιμο, πρώτα καθαρίζει την αναζήτηση",
    "Ctrl + ↑ ↓" to "Αλλαγή σελίδας",
    "Tab" to "Επόμενο κουμπί ή πεδίο, με Shift το προηγούμενο",
)

private val lists = listOf(
    "↑ ↓  Enter" to "Επιλογή και άνοιγμα γραμμής",
    "F4" to "Νέο τιμολόγιο, στα Ανταλλακτικά νέο ανταλλακτικό",
    "F5" to "Πληρωμή προμηθευτή ή πελάτη",
    "F6" to "Επεξεργασία στοιχείων",
    "F7" to "Νέος προμηθευτής ή πελάτης",
    "F8" to "Επόμενο διάστημα, με Shift το προηγούμενο",
    "Delete" to "Διαγραφή από το ιστορικό ή ακύρωση πώλησης, αφού ρωτήσει",
    "Space" to "Επιλογή στο Χαμηλό στοκ",
    "← →" to "Αλλαγή πίνακα στην Ανάλυση",
)

private val invoices = listOf(
    "Enter" to "Προσθήκη είδους, μετά ποσότητα, τιμή και πάλι αναζήτηση",
    "F5" to "Τρόπος πληρωμής ή πληρωμένο, απλήρωτο, μέρος",
    "Shift + F5" to "Μετρητά ή κάρτα σε τιμολόγιο πελάτη",
    "F6" to "Με ή χωρίς ΦΠΑ",
    "F7" to "Αλλαγή του συνόλου στη νέα πώληση, για έκπτωση",
    "Ctrl + Delete" to "Αφαίρεση της γραμμής που γράφετε",
)

@Composable
fun KeysDialog(onClose: () -> Unit) {
    Popup("Πλήκτρα", onClose, width = 580.dp, closeOnClickOutside = true, actions = { MainButton("Κλείσιμο", onClose) }) {
        KeyGroup("Παντού", everywhere)
        KeyGroup("Στις λίστες", lists)
        KeyGroup("Σε τιμολόγιο και νέα πώληση", invoices)
    }
}

@Composable
private fun KeyGroup(title: String, keys: List<Pair<String, String>>) {
    Text(title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall)
    keys.forEach { (key, what) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(key, Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Text(what, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
