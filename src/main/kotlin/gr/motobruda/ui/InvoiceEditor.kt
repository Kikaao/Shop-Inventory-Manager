package gr.motobruda.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import gr.motobruda.data.DuplicateSkuException
import gr.motobruda.data.Part
import gr.motobruda.data.PartInput
import gr.motobruda.data.PartWithFitments
import gr.motobruda.data.VAT_RATE
import gr.motobruda.data.sameCode
import kotlinx.coroutines.launch
import java.sql.SQLException
import java.time.LocalDate

/** The invoice page, the same for suppliers (buying = true) and customers. */
@Composable
fun InvoiceEditor(
    ownerName: String,
    draft: InvoiceDraft,
    parts: List<PartWithFitments>,
    buying: Boolean,
    priceOf: (Part) -> Long,
    error: String?,
    onCreatePart: suspend (PartInput) -> Part,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    var newPart by remember { mutableStateOf<PartsViewModel.DialogState?>(null) }
    var creatingPart by remember { mutableStateOf(false) }
    var newPartName by remember { mutableStateOf("") }
    var confirmClose by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var freeLines by remember { mutableStateOf(listOf<String>()) }
    var doubts by remember { mutableStateOf(listOf<String>()) }

    val results = remember(search, parts) {
        if (search.isBlank()) emptyList()
        else parts.filter { matchesPart(it, search) }
            // The exact code goes first, as Enter adds the first result.
            .sortedByDescending { sameCode(it.part.sku, search) }
            .take(6)
    }

    fun add(part: Part) {
        draft.add(part, priceOf(part))
        search = ""
    }

    fun checkDates() {
        doubts = if (draft.problem() == null) draft.doubts() else emptyList()
        if (doubts.isEmpty()) onSave()
    }

    fun save() {
        freeLines = if (draft.problem() == null) draft.freeLines() else emptyList()
        if (freeLines.isEmpty()) checkDates()
    }

    fun openNewPart() {
        newPartName = search.trim()
        newPart = PartsViewModel.DialogState(editing = null)
    }

    LaunchedEffect(draft) { searchFocus.requestFocus() }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (draft.hasChanges) confirmClose = true else onClose() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Πίσω")
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(ownerName, style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (draft.id == null) "Νέο τιμολόγιο" else "Τιμολόγιο",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (draft.id != null) {
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Διαγραφή", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.width(8.dp))
            }
            Button(onClick = ::save) { Text("Αποθήκευση") }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(12.dp))

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(draft.date, { draft.date = it }, Modifier.width(170.dp), label = { Text("Ημερομηνία") }, singleLine = true)
                if (buying) {
                    OutlinedTextField(draft.number, { draft.number = it }, Modifier.width(170.dp), label = { Text("Αριθμός") }, singleLine = true)
                    OutlinedTextField(draft.dueDate, { draft.dueDate = it }, Modifier.width(170.dp), label = { Text("Λήξη") }, singleLine = true)
                }
                OutlinedTextField(draft.notes, { draft.notes = it }, Modifier.weight(1f), label = { Text("Σημειώσεις") }, singleLine = true)
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                search, { search = it },
                Modifier.fillMaxWidth().focusRequester(searchFocus).moveFocusOnEnter {
                    val first = results.firstOrNull()
                    if (first != null) add(first.part) else if (search.isNotBlank()) openNewPart()
                },
                label = { Text("Προσθήκη είδους — κωδικός, όνομα ή μοντέλο") }, singleLine = true,
            )
            if (search.isNotBlank()) {
                Surface(tonalElevation = 4.dp, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Column {
                        results.forEach { pw ->
                            Row(Modifier.fillMaxWidth().clickable { add(pw.part) }.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(pw.part.name, Modifier.weight(1f))
                                Text(
                                    "απόθεμα: ${pw.part.quantity}  ·  ${formatCents(priceOf(pw.part))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            "+ Νέο ανταλλακτικό «${search.trim()}»",
                            Modifier.fillMaxWidth().clickable { openNewPart() }.padding(horizontal = 12.dp, vertical = 10.dp),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            if (draft.lines.isEmpty()) {
                Text("Δεν έχει προστεθεί κανένα είδος ακόμη.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            draft.lines.forEach { line ->
                key(line) {
                    InvoiceLineRow(line, onDone = { searchFocus.requestFocus() }, onRemove = { draft.remove(line) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (buying) {
                Switch(checked = draft.vatRate > 0, onCheckedChange = draft::setVat)
                Spacer(Modifier.width(8.dp))
                Text("Προσθήκη ΦΠΑ $VAT_RATE%")
            }
            Spacer(Modifier.weight(1f))
            if (draft.vatRate > 0) {
                Text(
                    "Καθαρή αξία ${formatCents(draft.netCents)}  +  ΦΠΑ ${formatCents(draft.vatCents)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(20.dp))
            }
            Text(
                "Σύνολο: ${formatCents(draft.netCents + draft.vatCents)}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }

    newPart?.let { state ->
        PartDialog(
            state = state,
            existingCategories = categoriesOf(parts),
            onSave = { input ->
                if (!creatingPart && newPart != null) scope.launch {
                    creatingPart = true
                    try {
                        val part = onCreatePart(input)
                        newPart = null
                        add(part)
                    } catch (e: DuplicateSkuException) {
                        newPart = state.copy(error = "Ο κωδικός «${e.sku}» υπάρχει ήδη: ${e.existing}.")
                    } catch (e: SQLException) {
                        newPart = state.copy(error = "Το ανταλλακτικό δεν αποθηκεύτηκε. Δοκιμάστε ξανά.")
                    } finally {
                        creatingPart = false
                    }
                }
            },
            onDelete = {},
            onClose = { newPart = null },
            initialName = newPartName,
            // When buying, the invoice itself brings the stock, so asking here would count it twice.
            askQuantity = !buying,
            initialQuantity = if (buying) "0" else "1",
        )
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Έξοδος χωρίς αποθήκευση;") },
            text = { Text("Οι αλλαγές στο τιμολόγιο δεν έχουν αποθηκευτεί και θα χαθούν.") },
            confirmButton = { Button(onClick = { confirmClose = false; save() }) { Text("Αποθήκευση") } },
            dismissButton = {
                TextButton(onClick = onClose) { Text("Έξοδος χωρίς αποθήκευση", color = MaterialTheme.colorScheme.error) }
            },
        )
    }

    if (freeLines.isNotEmpty()) {
        FreeLinesDialog(freeLines, onConfirm = { freeLines = emptyList(); checkDates() }, onDismiss = { freeLines = emptyList() })
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); onSave() }, onDismiss = { doubts = emptyList() })
    }

    if (confirmDelete) {
        DeleteInvoiceDialog(buying, onConfirm = { confirmDelete = false; onDelete() }, onDismiss = { confirmDelete = false })
    }
}

@Composable
private fun InvoiceLineRow(line: InvoiceLineState, onDone: () -> Unit, onRemove: () -> Unit) {
    LaunchedEffect(line) {
        if (line.justAdded) {
            line.justAdded = false
            line.qtyFocus.requestFocus()
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(line.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            line.qty, { line.qty = it },
            Modifier.width(90.dp).focusRequester(line.qtyFocus).moveFocusOnEnter { line.priceFocus.requestFocus() },
            label = { Text("Ποσ.") }, singleLine = true,
        )
        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
            line.price, { line.price = it },
            Modifier.width(130.dp).focusRequester(line.priceFocus).moveFocusOnEnter(onDone),
            label = { Text("Τιμή €") }, singleLine = true,
        )
        Spacer(Modifier.width(16.dp))
        Text(formatCents(line.totalCents), Modifier.width(110.dp), fontWeight = FontWeight.Bold)
        IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, contentDescription = "Αφαίρεση") }
    }
}

/** Asks only, because something can realy be given for free. */
@Composable
internal fun FreeLinesDialog(names: List<String>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Αποθήκευση με τιμή 0,00 €;") },
        text = { Text("Δεν έχει τιμή: ${names.joinToString(", ")}.") },
        confirmButton = { Button(onClick = onDismiss) { Text("Επιστροφή") } },
        dismissButton = { TextButton(onClick = onConfirm) { Text("Αποθήκευση με 0,00 €") } },
    )
}

@Composable
internal fun DeleteInvoiceDialog(buying: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Διαγραφή τιμολογίου;") },
        text = {
            Text(
                (if (buying) "Τα είδη του θα αφαιρεθούν από το απόθεμα." else "Τα είδη του θα επιστρέψουν στο απόθεμα.") +
                    " Τυχόν πληρωμές του θα παραμείνουν ως γενικές πληρωμές.",
            )
        },
        confirmButton = { Button(onClick = onConfirm) { Text("Διαγραφή") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Άκυρο") } },
    )
}

/** Asks for a day, to open its invoice or show its sales. */
@Composable
internal fun OtherDayDialog(onOpen: (LocalDate) -> Unit, onClose: () -> Unit, title: String = "Τιμολόγιο άλλης ημέρας") {
    var date by remember { mutableStateOf(formatDate(LocalDate.now().minusDays(1))) }
    var error by remember { mutableStateOf(false) }

    fun open() {
        val parsed = parseDate(date)
        if (parsed == null) error = true else onOpen(parsed)
    }

    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.widthIn(min = 360.dp, max = 440.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    date, { date = it },
                    Modifier.fillMaxWidth().moveFocusOnEnter(::open),
                    label = { Text("Ημερομηνία (ηη/μμ/χχχχ)") }, singleLine = true,
                )
                if (error) {
                    Spacer(Modifier.height(10.dp))
                    Text("Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026).", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose) { Text("Άκυρο") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = ::open) { Text("Άνοιγμα") }
                }
            }
        }
    }
}
