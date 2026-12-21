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
import androidx.compose.material3.FilterChip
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
import gr.motobruda.data.ChargeStatus
import gr.motobruda.data.Customer
import gr.motobruda.data.CustomerChargeWithStatus
import gr.motobruda.data.CustomerInput
import gr.motobruda.data.CustomerPayment
import gr.motobruda.data.CustomerPaymentInput
import gr.motobruda.data.CustomerWithBalance
import gr.motobruda.data.sameName
import java.time.LocalDate

@Composable
fun CustomersScreen(vm: CustomersViewModel) {
    val draft = vm.draft
    val owner = vm.ledger?.customer
    if (draft != null && owner != null) {
        LaunchedEffect(Unit) { vm.loadParts() }
        InvoiceEditor(
            ownerName = owner.name,
            draft = draft,
            parts = vm.parts,
            buying = false,
            priceOf = { if (owner.useWholesale && it.wholesalePriceCents > 0) it.wholesalePriceCents else it.retailPriceCents },
            error = vm.draftError,
            onCreatePart = vm::createPart,
            onSave = vm::saveDraft,
            onDelete = { draft.id?.let(vm::deleteCharge) },
            onClose = vm::closeDraft,
        )
        return
    }

    Row(Modifier.fillMaxSize()) {
        // Left: customer list
        Column(Modifier.width(340.dp).fillMaxHeight().padding(16.dp)) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = { vm.query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Αναζήτηση πελάτη") },
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = vm::openNewCustomer, modifier = Modifier.fillMaxWidth()) { Text("+ Νέος πελάτης") }
            Spacer(Modifier.height(12.dp))

            when {
                vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                vm.filteredCustomers.isEmpty() -> Text(
                    if (vm.allCustomers.isEmpty()) "Δεν υπάρχουν πελάτες ακόμη." else "Δεν βρέθηκε τίποτα για «${vm.query}».",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyColumn {
                    items(vm.filteredCustomers, key = { it.customer.id }) { c ->
                        CustomerListRow(
                            c,
                            selected = c.customer.id == vm.selectedCustomerId,
                            onClick = { vm.selectCustomer(c.customer.id) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }

        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))

        // Right: selected customer's ledger
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val ledger = vm.ledger
            when {
                vm.selectedCustomerId == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Επιλέξτε πελάτη από τη λίστα.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ledger == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                else -> CustomerLedgerView(ledger, vm)
            }
        }
    }

    vm.customerDialog?.let { state ->
        CustomerDialog(
            state = state,
            others = vm.allCustomers.map { it.customer },
            onSave = vm::saveCustomer,
            onDelete = vm::deleteCustomer,
            onClose = vm::closeCustomerDialog,
        )
    }
    if (vm.otherDayDialogOpen) {
        OtherDayDialog(onOpen = { vm.openDay(it) }, onClose = { vm.otherDayDialogOpen = false })
    }
    if (vm.paymentDialogOpen) {
        val outstandingCharges = vm.ledger?.charges?.filter { it.status != ChargeStatus.PAID }.orEmpty()
        CustomerPaymentDialog(outstandingCharges, vm.ledger?.owedCents ?: 0, onSave = vm::savePayment, onClose = vm::closePaymentDialog)
    }
}

@Composable
private fun CustomerListRow(c: CustomerWithBalance, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(c.customer.name, style = MaterialTheme.typography.bodyLarge)
            if (c.customer.phone.isNotBlank()) {
                Text(c.customer.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            formatCents(c.owedCents),
            fontWeight = FontWeight.Bold,
            color = if (c.owedCents > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private sealed class CustLedgerEntry(val date: LocalDate) {
    class ChargeEntry(val item: CustomerChargeWithStatus) : CustLedgerEntry(item.charge.date)
    class PaymentEntry(val item: CustomerPayment) : CustLedgerEntry(item.date)
}

@Composable
private fun CustomerLedgerView(ledger: gr.motobruda.data.CustomerLedger, vm: CustomersViewModel) {
    var entryToDelete by remember { mutableStateOf<CustLedgerEntry?>(null) }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ledger.customer.name, style = MaterialTheme.typography.headlineSmall)
                if (ledger.customer.phone.isNotBlank()) {
                    Text(ledger.customer.phone, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = {
                vm.openEditCustomer(CustomerWithBalance(ledger.customer, ledger.owedCents))
            }) { Text("Επεξεργασία στοιχείων") }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            if (ledger.owedCents < 0) "Πιστωτικό υπόλοιπο: ${formatCents(-ledger.owedCents)}"
            else "Οφειλή πελάτη: ${formatCents(ledger.owedCents)}",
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

        val entries = (ledger.charges.map { CustLedgerEntry.ChargeEntry(it) } + ledger.payments.map { CustLedgerEntry.PaymentEntry(it) })
            .sortedByDescending { it.date }

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Δεν υπάρχει ιστορικό ακόμη.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn {
                items(entries, key = { entry ->
                    when (entry) {
                        is CustLedgerEntry.ChargeEntry -> "chg-${entry.item.charge.id}"
                        is CustLedgerEntry.PaymentEntry -> "pay-${entry.item.id}"
                    }
                }) { entry ->
                    when (entry) {
                        is CustLedgerEntry.ChargeEntry -> ChargeRow(entry.item, onOpen = { vm.open(entry.item.charge) }, onDeleteRequest = { entryToDelete = entry })
                        is CustLedgerEntry.PaymentEntry -> CustPaymentRow(entry.item, ledger.paidDates[entry.item.id].orEmpty(), onDeleteRequest = { entryToDelete = entry })
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    entryToDelete?.let { entry ->
        if (entry is CustLedgerEntry.ChargeEntry) {
            DeleteInvoiceDialog(
                buying = false,
                onConfirm = { vm.deleteCharge(entry.item.charge.id); entryToDelete = null },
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
                    if (entry is CustLedgerEntry.PaymentEntry) vm.deletePayment(entry.item.id)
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
private fun ChargeRow(item: CustomerChargeWithStatus, onOpen: () -> Unit, onDeleteRequest: () -> Unit) {
    val chg = item.charge
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "Τιμολόγιο",
                fontWeight = FontWeight.Bold,
            )
            Text(
                formatDate(chg.date) + (if (chg.notes.isNotBlank()) "  ·  ${chg.notes}" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                chg.lines.joinToString(", ") { "${it.quantity} × ${it.name}" },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CustStatusChip(item.status)
        Spacer(Modifier.width(12.dp))
        // In the parenthesis is what's left to pay.
        Text(
            formatCents(chg.amountCents) + (if (item.status == ChargeStatus.PARTIAL) " (${formatCents(item.leftCents)})" else ""),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        IconButton(onClick = onDeleteRequest) { Icon(Icons.Filled.Close, contentDescription = "Διαγραφή") }
    }
}

@Composable
private fun CustPaymentRow(item: CustomerPayment, paidDates: List<LocalDate>, onDeleteRequest: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (item.byCard) "Πληρωμή με κάρτα" else "Πληρωμή με μετρητά", fontWeight = FontWeight.Bold)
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
private fun CustStatusChip(status: ChargeStatus) {
    val (label, color) = when (status) {
        ChargeStatus.PAID -> "Εξοφλημένο" to MaterialTheme.colorScheme.primary
        ChargeStatus.PARTIAL -> "Μερική πληρωμή" to MaterialTheme.colorScheme.tertiary
        ChargeStatus.UNPAID -> "Ανεξόφλητο" to MaterialTheme.colorScheme.error
    }
    AssistChip(
        onClick = {},
        label = { Text(label) },
        colors = AssistChipDefaults.assistChipColors(labelColor = color),
    )
}

@Composable
private fun CustomerDialog(
    state: CustomersViewModel.CustomerDialogState,
    others: List<Customer>,
    onSave: (CustomerInput) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val editing = state.editing
    var name by rememberSaveable { mutableStateOf(editing?.customer?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(editing?.customer?.phone ?: "") }
    var notes by rememberSaveable { mutableStateOf(editing?.customer?.notes ?: "") }
    var useWholesale by rememberSaveable { mutableStateOf(editing?.customer?.useWholesale ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(CustomerInput(name.trim(), phone.trim(), notes.trim(), useWholesale))

    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp, modifier = Modifier.widthIn(min = 440.dp, max = 560.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text(if (editing == null) "Νέος πελάτης" else "Επεξεργασία πελάτη", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Όνομα") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Τηλέφωνο (προαιρετικό)") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Σημειώσεις (προαιρετικό)") }, minLines = 2)
                Spacer(Modifier.height(10.dp))
                Text("Τιμές στα τιμολόγιά του:", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !useWholesale, onClick = { useWholesale = false }, label = { Text("Λιανική") })
                    FilterChip(selected = useWholesale, onClick = { useWholesale = true }, label = { Text("Χονδρική") })
                }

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
                            val same = others.firstOrNull { it.id != editing?.customer?.id && sameName(it.name, name) }
                            doubts = if (same == null || name.trim() == editing?.customer?.name) emptyList()
                            else listOf("Υπάρχει ήδη πελάτης «${same.name}»" + (if (same.phone.isNotBlank()) " με τηλέφωνο ${same.phone}." else "."))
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
            title = { Text("Διαγραφή πελάτη;") },
            text = { Text("«${editing.customer.name}» θα αφαιρεθεί από τη λίστα. Το ιστορικό του διατηρείται." +
                (if (editing.owedCents > 0) "\n\nΠροσοχή: χρωστάει ακόμη ${formatCents(editing.owedCents)}, και το ποσό δεν θα φαίνεται πια." else "")) },
            confirmButton = { Button(onClick = { onDelete(editing.customer.id) }) { Text("Διαγραφή") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Άκυρο") } },
        )
    }
}

@Composable
private fun CustomerPaymentDialog(
    outstandingCharges: List<CustomerChargeWithStatus>,
    owedCents: Long,
    onSave: (CustomerPaymentInput) -> Unit,
    onClose: () -> Unit,
) {
    var date by remember { mutableStateOf(formatDate(LocalDate.now())) }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var byCard by remember { mutableStateOf(false) }
    var selectedCharge by remember { mutableStateOf<CustomerChargeWithStatus?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    var doubts by remember { mutableStateOf(listOf<String>()) }

    fun submit() = onSave(CustomerPaymentInput(selectedCharge?.charge?.id, parseDate(date)!!, parseEuroToCents(amount)!!, notes.trim(), byCard))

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
                            selectedCharge?.let {
                                "Τιμολόγιο ${formatDate(it.charge.date)} — ${formatCents(it.charge.amountCents - it.paidCents)} υπόλοιπο"
                            } ?: "Γενική πληρωμή (μειώνει το παλαιότερο υπόλοιπο)",
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Γενική πληρωμή (μειώνει το παλαιότερο υπόλοιπο)") }, onClick = {
                            selectedCharge = null
                            menuOpen = false
                        })
                        outstandingCharges.forEach { chg ->
                            DropdownMenuItem(
                                text = {
                                    Text("Τιμολόγιο ${formatDate(chg.charge.date)} — ${formatCents(chg.charge.amountCents - chg.paidCents)} υπόλοιπο")
                                },
                                onClick = {
                                    selectedCharge = chg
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !byCard, onClick = { byCard = false }, label = { Text("Μετρητά") })
                    FilterChip(selected = byCard, onClick = { byCard = true }, label = { Text("Κάρτα") })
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
