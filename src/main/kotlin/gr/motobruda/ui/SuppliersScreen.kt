package gr.motobruda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import gr.motobruda.data.InvoiceStatus
import gr.motobruda.data.Supplier
import gr.motobruda.data.SupplierInput
import gr.motobruda.data.SupplierInvoiceWithStatus
import gr.motobruda.data.SupplierPayment
import gr.motobruda.data.SupplierPaymentInput
import gr.motobruda.data.SupplierWithBalance
import gr.motobruda.data.sameName
import java.time.LocalDate

@Composable
fun SuppliersScreen(vm: SuppliersViewModel) {
    val draft = vm.draft
    val owner = vm.ledger?.supplier
    if (draft != null && owner != null) {
        LaunchedEffect(Unit) { vm.loadParts() }
        InvoiceEditor(
            ownerName = owner.name,
            draft = draft,
            parts = vm.parts,
            buying = true,
            priceOf = { it.costPriceCents },
            error = vm.draftError,
            onCreatePart = vm::createPart,
            onSave = vm::saveDraft,
            onDelete = { draft.id?.let(vm::deleteInvoice) },
            onClose = vm::closeDraft,
        )
        return
    }

    Row(Modifier.fillMaxSize()) {
        // Left: supplier list
        Column(Modifier.width(340.dp).fillMaxHeight().padding(16.dp)) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = { vm.query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Αναζήτηση προμηθευτή") },
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = vm::openNewSupplier, modifier = Modifier.fillMaxWidth()) { Text("+ Νέος προμηθευτής") }
            Spacer(Modifier.height(12.dp))

            when {
                vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                vm.filteredSuppliers.isEmpty() -> Text(
                    if (vm.allSuppliers.isEmpty()) "Δεν υπάρχουν προμηθευτές ακόμη." else "Δεν βρέθηκε τίποτα για «${vm.query}».",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyColumn {
                    items(vm.filteredSuppliers, key = { it.supplier.id }) { s ->
                        SupplierListRow(
                            s,
                            selected = s.supplier.id == vm.selectedSupplierId,
                            onClick = { vm.selectSupplier(s.supplier.id) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }

        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))

        // Right: selected supplier's ledger
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val ledger = vm.ledger
            when {
                vm.selectedSupplierId == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Επιλέξτε προμηθευτή από τη λίστα.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ledger == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> SupplierLedgerView(ledger, vm)
            }
        }
    }

    vm.supplierDialog?.let { state ->
        SupplierDialog(
            state = state,
            others = vm.allSuppliers.map { it.supplier },
            onSave = vm::saveSupplier,
            onDelete = vm::deleteSupplier,
            onClose = vm::closeSupplierDialog,
        )
    }
    if (vm.otherDayDialogOpen) {
        OtherDayDialog(onOpen = { vm.openDay(it) }, onClose = { vm.otherDayDialogOpen = false })
    }
    if (vm.paymentDialogOpen) {
        val outstandingInvoices = vm.ledger?.invoices?.filter { it.status != InvoiceStatus.PAID }.orEmpty()
        PaymentDialog(outstandingInvoices, vm.ledger?.owedCents ?: 0, onSave = vm::savePayment, onClose = vm::closePaymentDialog)
    }
}

@Composable
private fun SupplierListRow(s: SupplierWithBalance, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.supplier.name, style = MaterialTheme.typography.bodyLarge)
            if (s.supplier.phone.isNotBlank()) {
                Text(s.supplier.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            formatCents(s.owedCents),
            fontWeight = FontWeight.Bold,
            color = if (s.owedCents > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private sealed class LedgerEntry(val date: LocalDate) {
    class InvoiceEntry(val item: SupplierInvoiceWithStatus) : LedgerEntry(item.invoice.invoiceDate)
    class PaymentEntry(val item: SupplierPayment) : LedgerEntry(item.date)
}

@Composable
private fun SupplierLedgerView(ledger: gr.motobruda.data.SupplierLedger, vm: SuppliersViewModel) {
    var entryToDelete by remember { mutableStateOf<LedgerEntry?>(null) }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ledger.supplier.name, style = MaterialTheme.typography.headlineSmall)
                if (ledger.supplier.phone.isNotBlank()) {
                    Text(ledger.supplier.phone, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = {
                vm.openEditSupplier(SupplierWithBalance(ledger.supplier, ledger.owedCents))
            }) { Text("Επεξεργασία στοιχείων") }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            if (ledger.owedCents < 0) "Προπληρωμένο υπόλοιπο: ${formatCents(-ledger.owedCents)}"
            else "Σύνολο οφειλής: ${formatCents(ledger.owedCents)}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = if (ledger.owedCents > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.openDay(LocalDate.now()) }) { Text("Σημερινό τιμολόγιο") }
            OutlinedButton(onClick = { vm.otherDayDialogOpen = true }) { Text("Άλλη ημέρα…") }
            OutlinedButton(onClick = vm::openNewPayment) { Text("+ Πληρωμή") }
        }

        vm.draftError?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(20.dp))
        Text("Ιστορικό", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        HorizontalDivider()

        val entries = (ledger.invoices.map { LedgerEntry.InvoiceEntry(it) } + ledger.payments.map { LedgerEntry.PaymentEntry(it) })
            .sortedByDescending { it.date }

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Δεν υπάρχει ιστορικό ακόμη.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn {
                items(entries, key = { entry ->
                    when (entry) {
                        is LedgerEntry.InvoiceEntry -> "inv-${entry.item.invoice.id}"
                        is LedgerEntry.PaymentEntry -> "pay-${entry.item.id}"
                    }
                }) { entry ->
                    when (entry) {
                        is LedgerEntry.InvoiceEntry -> InvoiceRow(entry.item, onOpen = { vm.open(entry.item.invoice) }, onDeleteRequest = { entryToDelete = entry })
                        is LedgerEntry.PaymentEntry -> PaymentRow(entry.item, ledger.paidDates[entry.item.id].orEmpty(), onDeleteRequest = { entryToDelete = entry })
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    entryToDelete?.let { entry ->
        if (entry is LedgerEntry.InvoiceEntry) {
            DeleteInvoiceDialog(
                buying = true,
                onConfirm = { vm.deleteInvoice(entry.item.invoice.id); entryToDelete = null },
                onDismiss = { entryToDelete = null },
            )
            return
        }
        AlertDialog(
            onDismissRequest = { entryToDelete = null },
            title = { Text("Διαγραφή εγγραφής;") },
            text = { Text("Η πληρωμή θα διαγραφεί.") },
            confirmButton = {
                Button(onClick = {
                    if (entry is LedgerEntry.PaymentEntry) vm.deletePayment(entry.item.id)
                    entryToDelete = null
                }) { Text("Διαγραφή") }
            },
            dismissButton = {
                TextButton(onClick = { entryToDelete = null }) { Text("Άκυρο") }
            },
        )
    }
}

@Composable
private fun InvoiceRow(item: SupplierInvoiceWithStatus, onOpen: () -> Unit, onDeleteRequest: () -> Unit) {
    val inv = item.invoice
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "Τιμολόγιο" + (if (inv.invoiceNumber.isNotBlank()) " #${inv.invoiceNumber}" else ""),
                fontWeight = FontWeight.Bold,
            )
            Text(
                formatDate(inv.invoiceDate) + (inv.dueDate?.let { "  ·  Λήξη: ${formatDate(it)}" } ?: "") +
                    (if (inv.notes.isNotBlank()) "  ·  ${inv.notes}" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                inv.lines.joinToString(", ") { "${it.quantity} × ${it.name}" },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StatusChip(item.status)
        Spacer(Modifier.width(12.dp))
        // In the parenthesis is what's left to pay.
        Text(
            formatCents(inv.amountCents) + (if (item.status == InvoiceStatus.PARTIAL) " (${formatCents(item.leftCents)})" else ""),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        IconButton(onClick = onDeleteRequest) { Icon(Icons.Filled.Close, contentDescription = "Διαγραφή") }
    }
}

@Composable
private fun PaymentRow(item: SupplierPayment, paidDates: List<LocalDate>, onDeleteRequest: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Πληρωμή", fontWeight = FontWeight.Bold)
            Text(
                formatDate(item.date) + paidForText(paidDates) + (if (item.notes.isNotBlank()) "  ·  ${item.notes}" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            "− " + formatCents(item.amountCents),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        IconButton(onClick = onDeleteRequest) { Icon(Icons.Filled.Close, contentDescription = "Διαγραφή") }
    }
}

@Composable
private fun StatusChip(status: InvoiceStatus) {
    val (label, color) = when (status) {
        InvoiceStatus.PAID -> "Πληρωμένο" to MaterialTheme.colorScheme.primary
        InvoiceStatus.PARTIAL -> "Μερική πληρωμή" to MaterialTheme.colorScheme.tertiary
        InvoiceStatus.UNPAID -> "Απλήρωτο" to MaterialTheme.colorScheme.error
    }
    AssistChip(
        onClick = {},
        label = { Text(label) },
        colors = AssistChipDefaults.assistChipColors(labelColor = color),
    )
}

@Composable
private fun SupplierDialog(
    state: SuppliersViewModel.SupplierDialogState,
    others: List<Supplier>,
    onSave: (SupplierInput) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val editing = state.editing
    var name by rememberSaveable { mutableStateOf(editing?.supplier?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(editing?.supplier?.phone ?: "") }
    var notes by rememberSaveable { mutableStateOf(editing?.supplier?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(SupplierInput(name.trim(), phone.trim(), notes.trim()))

    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.widthIn(min = 440.dp, max = 560.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text(if (editing == null) "Νέος προμηθευτής" else "Επεξεργασία προμηθευτή", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Όνομα") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Τηλέφωνο (προαιρετικό)") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Σημειώσεις (προαιρετικό)") }, minLines = 2)

                error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth()) {
                    if (editing != null) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("Διαγραφή", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Άκυρο") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        error = if (name.isBlank()) "Συμπληρώστε το όνομα."
                        else tooLongError("Όνομα", name, 200) ?: tooLongError("Τηλέφωνο", phone, 40)
                        if (error == null) {
                            val same = others.firstOrNull { it.id != editing?.supplier?.id && sameName(it.name, name) }
                            doubts = if (same == null || name.trim() == editing?.supplier?.name) emptyList()
                            else listOf("Υπάρχει ήδη προμηθευτής «${same.name}»" + (if (same.phone.isNotBlank()) " με τηλέφωνο ${same.phone}." else "."))
                            if (doubts.isEmpty()) submit()
                        }
                    }) { Text("Αποθήκευση") }
                }
            }
        }
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }

    if (confirmDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Διαγραφή προμηθευτή;") },
            text = { Text("«${editing.supplier.name}» θα αφαιρεθεί από τη λίστα. Το ιστορικό του διατηρείται." +
                (if (editing.owedCents > 0) "\n\nΠροσοχή: του χρωστάτε ακόμη ${formatCents(editing.owedCents)}, και το ποσό δεν θα φαίνεται πια." else "")) },
            confirmButton = { Button(onClick = { onDelete(editing.supplier.id) }) { Text("Διαγραφή") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Άκυρο") } },
        )
    }
}

@Composable
private fun PaymentDialog(
    outstandingInvoices: List<SupplierInvoiceWithStatus>,
    owedCents: Long,
    onSave: (SupplierPaymentInput) -> Unit,
    onClose: () -> Unit,
) {
    var date by remember { mutableStateOf(formatDate(LocalDate.now())) }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedInvoice by remember { mutableStateOf<SupplierInvoiceWithStatus?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(SupplierPaymentInput(selectedInvoice?.invoice?.id, parseDate(date)!!, parseEuroToCents(amount)!!, notes.trim()))

    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.widthIn(min = 440.dp, max = 560.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text("Νέα πληρωμή", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))

                Text("Εφαρμογή σε:", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Box {
                    OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            selectedInvoice?.let {
                                "Τιμολόγιο${if (it.invoice.invoiceNumber.isNotBlank()) " #${it.invoice.invoiceNumber}" else ""} ${formatDate(it.invoice.invoiceDate)} — ${formatCents(it.invoice.amountCents - it.paidCents)} υπόλοιπο"
                            } ?: "Γενική πληρωμή (χωρίς συγκεκριμένο τιμολόγιο)",
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Γενική πληρωμή (χωρίς συγκεκριμένο τιμολόγιο)") }, onClick = {
                            selectedInvoice = null
                            menuOpen = false
                        })
                        outstandingInvoices.forEach { inv ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Τιμολόγιο${if (inv.invoice.invoiceNumber.isNotBlank()) " #${inv.invoice.invoiceNumber}" else ""} ${formatDate(inv.invoice.invoiceDate)} — ${formatCents(inv.invoice.amountCents - inv.paidCents)} υπόλοιπο",
                                    )
                                },
                                onClick = {
                                    selectedInvoice = inv
                                    menuOpen = false
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(date, { date = it }, Modifier.weight(1f), label = { Text("Ημερομηνία (ηη/μμ/χχχχ)") }, singleLine = true)
                    OutlinedTextField(amount, { amount = it }, Modifier.weight(1f), label = { Text("Ποσό €") }, singleLine = true)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Σημειώσεις (προαιρετικό)") }, minLines = 2)

                error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Άκυρο") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val parsedDate = parseDate(date)
                        val cents = parseEuroToCents(amount)
                        error = when {
                            parsedDate == null -> "Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026)."
                            cents == null || cents <= 0 -> "Το ποσό δεν είναι έγκυρο (π.χ. 50,00)."
                            else -> null
                        }
                        if (error == null) {
                            doubts = listOfNotNull(dateWarning(parsedDate!!), overpayWarning(cents!!, owedCents))
                            if (doubts.isEmpty()) submit()
                        }
                    }) { Text("Αποθήκευση") }
                }
            }
        }
    }

    if (doubts.isNotEmpty()) {
        AreYouSureDialog(doubts, onConfirm = { doubts = emptyList(); submit() }, onDismiss = { doubts = emptyList() })
    }
}
