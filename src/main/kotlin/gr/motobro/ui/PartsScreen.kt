package gr.motobro.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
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
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import gr.motobro.data.MAX_QUANTITY
import gr.motobro.data.PartInput
import gr.motobro.data.PartWithFitments
import gr.motobro.data.VAT_RATE

@Composable
fun PartsScreen(vm: PartsViewModel) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        // Toolbar: search + new part
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = vm.query,
                onValueChange = { vm.query = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Αναζήτηση: κωδικός, όνομα ή μοντέλο (π.χ. Honda Astrea)") },
                singleLine = true,
            )
            Spacer(Modifier.width(12.dp))
            Button(onClick = vm::openNew) { Text("+ Νέο ανταλλακτικό") }
        }

        // Category filter chips (only shown once at least one category exists)
        if (vm.categories.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CategoryFilterRow(
                categories = vm.categories,
                selected = vm.categoryFilter,
                onSelect = { vm.categoryFilter = it },
            )
        }

        Spacer(Modifier.height(12.dp))

        // Header row
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            HeaderCell("Κωδικός", 1.8f)
            HeaderCell("Όνομα", 2.5f)
            HeaderCell("Κατηγορία", 1.5f)
            HeaderCell("Μοντέλα", 2f)
            HeaderCell("Τεμ.", 0.8f)
            HeaderCell("Λιανική", 1.1f)
            HeaderCell("Χονδρική", 1.1f)
            HeaderCell("Θέση", 1.1f)
        }
        HorizontalDivider()

        when {
            vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            vm.filteredParts.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (vm.allParts.isEmpty()) "Δεν υπάρχουν ανταλλακτικά ακόμη. Πατήστε «Νέο ανταλλακτικό»."
                    else "Δεν βρέθηκε τίποτα για «${vm.query}».",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> LazyColumn {
                items(vm.filteredParts, key = { it.part.id }) { pw ->
                    PartRow(pw, onClick = { vm.openEdit(pw) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }

    vm.dialog?.let { state ->
        PartDialog(
            state = state,
            existingCategories = vm.categories,
            onSave = vm::save,
            onDelete = vm::delete,
            onClose = vm::closeDialog,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryFilterRow(categories: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    // With many categories the rest are reached by scroling, so the parts always have room.
    FlowRow(
        Modifier.heightIn(max = 112.dp).verticalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("Όλες") },
        )
        categories.forEach { category ->
            FilterChip(
                selected = selected == category,
                onClick = { onSelect(if (selected == category) null else category) },
                label = { Text(category) },
            )
        }
    }
}

/** Pressing Enter moves focus onward instead of inserting a newline / doing nothing. */
internal fun Modifier.moveFocusOnEnter(onEnter: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)) {
        onEnter()
        true
    } else {
        false
    }
}

@Composable
internal fun androidx.compose.foundation.layout.RowScope.HeaderCell(text: String, weight: Float) {
    Text(
        text,
        Modifier.weight(weight),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun PartRow(pw: PartWithFitments, onClick: () -> Unit) {
    val p = pw.part
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(p.sku, Modifier.weight(1.8f), style = MaterialTheme.typography.bodyMedium)
        Text(p.name, Modifier.weight(2.5f), style = MaterialTheme.typography.bodyMedium)
        Text(
            p.category,
            Modifier.weight(1.5f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            pw.fitments.joinToString(", ") { it.display },
            Modifier.weight(2f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "${p.quantity}",
            Modifier.weight(0.8f),
            color = if (p.isLowStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (p.isLowStock) FontWeight.Bold else FontWeight.Normal,
        )
        Text(formatCents(p.retailPriceCents), Modifier.weight(1.1f))
        Text(formatCents(p.wholesalePriceCents), Modifier.weight(1.1f))
        Text(p.shelfLocation, Modifier.weight(1.1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PartDialog(
    state: PartsViewModel.DialogState,
    existingCategories: List<String>,
    onSave: (PartInput) -> Unit,
    onDelete: (Long) -> Unit,
    onClose: () -> Unit,
    initialName: String = "",
    askQuantity: Boolean = true,
    initialQuantity: String = "0",
) {
    val editing = state.editing
    var sku by rememberSaveable { mutableStateOf(editing?.part?.sku ?: "") }
    var name by rememberSaveable { mutableStateOf(editing?.part?.name ?: initialName) }
    var category by rememberSaveable { mutableStateOf(editing?.part?.category ?: "") }
    var description by rememberSaveable { mutableStateOf(editing?.part?.description ?: "") }
    var quantity by rememberSaveable { mutableStateOf(editing?.part?.quantity?.toString() ?: initialQuantity) }
    var costPrice by rememberSaveable { mutableStateOf(editing?.part?.costPriceCents?.let(::centsToEditText) ?: "") }
    var retailPrice by rememberSaveable { mutableStateOf(editing?.part?.retailPriceCents?.let(::centsToEditText) ?: "") }
    var wholesalePrice by rememberSaveable { mutableStateOf(editing?.part?.wholesalePriceCents?.let(::centsToEditText) ?: "") }
    var vatRate by rememberSaveable { mutableStateOf((editing?.part?.vatRate ?: VAT_RATE).toString()) }
    var shelf by rememberSaveable { mutableStateOf(editing?.part?.shelfLocation ?: "") }
    var threshold by rememberSaveable { mutableStateOf(editing?.part?.lowStockThreshold?.toString() ?: "") }
    val fitments = remember {
        (editing?.fitments?.map { it.brand to it.model } ?: emptyList()).toMutableStateList()
    }
    var newBrand by remember { mutableStateOf("") }
    var newModel by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val skuFocus = remember { FocusRequester() }
    val shelfFocus = remember { FocusRequester() }
    val nameFocus = remember { FocusRequester() }
    val descriptionFocus = remember { FocusRequester() }
    val quantityFocus = remember { FocusRequester() }
    val costPriceFocus = remember { FocusRequester() }
    val retailPriceFocus = remember { FocusRequester() }
    val wholesalePriceFocus = remember { FocusRequester() }
    val vatFocus = remember { FocusRequester() }
    val thresholdFocus = remember { FocusRequester() }
    val newBrandFocus = remember { FocusRequester() }
    val newModelFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { skuFocus.requestFocus() }

    fun addFitment() {
        if (newBrand.isNotBlank() || newModel.isNotBlank()) {
            val pair = newBrand.trim() to newModel.trim()
            // Case-insensitive: "Honda"/"honda" is the same model tag, don't add it twice.
            val alreadyAdded = fitments.any {
                it.first.equals(pair.first, ignoreCase = true) && it.second.equals(pair.second, ignoreCase = true)
            }
            if (!alreadyAdded) fitments.add(pair)
            newBrand = ""
            newModel = ""
        }
    }

    // A click outside by mistake would lose everything that was typed.
    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 2.dp,
            modifier = Modifier.widthIn(min = 560.dp, max = 680.dp),
        ) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                Text(
                    if (editing == null) "Νέο ανταλλακτικό" else "Επεξεργασία ανταλλακτικού",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        sku, { sku = it },
                        Modifier.weight(1f).focusRequester(skuFocus).moveFocusOnEnter { shelfFocus.requestFocus() },
                        label = { Text("Κωδικός (SKU)") }, singleLine = true,
                    )
                    OutlinedTextField(
                        shelf, { shelf = it },
                        Modifier.weight(1f).focusRequester(shelfFocus).moveFocusOnEnter { nameFocus.requestFocus() },
                        label = { Text("Θέση στο ράφι") }, singleLine = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    name, { name = it },
                    Modifier.fillMaxWidth().focusRequester(nameFocus).moveFocusOnEnter { descriptionFocus.requestFocus() },
                    label = { Text("Όνομα") }, singleLine = true,
                )
                Spacer(Modifier.height(10.dp))

                // Category: type a new one or pick from ones already used.
                var categoryMenuOpen by remember { mutableStateOf(false) }
                val categorySuggestions = existingCategories.filter {
                    it != category && matchesQuery(it, normalizeForSearch(category))
                }
                ExposedDropdownMenuBox(
                    expanded = categoryMenuOpen && categorySuggestions.isNotEmpty(),
                    onExpandedChange = { categoryMenuOpen = it },
                ) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it; categoryMenuOpen = true },
                        label = { Text("Κατηγορία (προαιρετικό)") },
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryMenuOpen) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
                    )
                    ExposedDropdownMenu(
                        expanded = categoryMenuOpen && categorySuggestions.isNotEmpty(),
                        onDismissRequest = { categoryMenuOpen = false },
                    ) {
                        categorySuggestions.forEach { suggestion ->
                            DropdownMenuItem(
                                text = { Text(suggestion) },
                                onClick = { category = suggestion; categoryMenuOpen = false },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    description, { description = it },
                    Modifier.fillMaxWidth().focusRequester(descriptionFocus).moveFocusOnEnter {
                        if (askQuantity) quantityFocus.requestFocus() else costPriceFocus.requestFocus()
                    },
                    label = { Text("Περιγραφή (προαιρετικό)") }, minLines = 2,
                )
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (askQuantity) {
                        OutlinedTextField(
                            quantity, { quantity = it },
                            Modifier.weight(1f).focusRequester(quantityFocus).moveFocusOnEnter { costPriceFocus.requestFocus() },
                            label = { Text("Ποσότητα") }, singleLine = true,
                        )
                    }
                    OutlinedTextField(
                        costPrice, { costPrice = it },
                        Modifier.weight(1f).focusRequester(costPriceFocus).moveFocusOnEnter { retailPriceFocus.requestFocus() },
                        label = { Text("Τιμή αγοράς €") }, singleLine = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        retailPrice, { retailPrice = it },
                        Modifier.weight(1f).focusRequester(retailPriceFocus).moveFocusOnEnter { wholesalePriceFocus.requestFocus() },
                        label = { Text("Λιανική τιμή €") }, singleLine = true,
                    )
                    OutlinedTextField(
                        wholesalePrice, { wholesalePrice = it },
                        Modifier.weight(1f).focusRequester(wholesalePriceFocus).moveFocusOnEnter { vatFocus.requestFocus() },
                        label = { Text("Χονδρική τιμή €") }, singleLine = true,
                    )
                    OutlinedTextField(
                        vatRate, { vatRate = it },
                        Modifier.width(110.dp).focusRequester(vatFocus).moveFocusOnEnter { thresholdFocus.requestFocus() },
                        label = { Text("ΦΠΑ %") }, singleLine = true,
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    threshold, { threshold = it },
                    Modifier.fillMaxWidth().focusRequester(thresholdFocus).moveFocusOnEnter { newBrandFocus.requestFocus() },
                    label = { Text("Ειδοποίηση όταν το απόθεμα πέσει στα... (κενό = χωρίς ειδοποίηση)") },
                    singleLine = true,
                )

                Spacer(Modifier.height(16.dp))
                Text("Ταιριάζει σε μοντέλα:", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    fitments.forEach { pair ->
                        InputChip(
                            selected = false,
                            onClick = { fitments.remove(pair) },
                            label = { Text("${pair.first} ${pair.second}".trim()) },
                            trailingIcon = {
                                Icon(Icons.Filled.Close, contentDescription = "Αφαίρεση", modifier = Modifier.size(18.dp))
                            },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        newBrand, { newBrand = it },
                        Modifier.weight(1f).focusRequester(newBrandFocus).moveFocusOnEnter { newModelFocus.requestFocus() },
                        label = { Text("Μάρκα (π.χ. Honda)") }, singleLine = true,
                    )
                    OutlinedTextField(
                        newModel, { newModel = it },
                        Modifier.weight(1f).focusRequester(newModelFocus).moveFocusOnEnter {
                            addFitment()
                            newBrandFocus.requestFocus()
                        },
                        label = { Text("Μοντέλο (π.χ. Astrea)") }, singleLine = true,
                    )
                    OutlinedButton(onClick = ::addFitment) { Text("Προσθήκη") }
                }

                val error = validationError ?: state.error
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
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
                        addFitment() // don't lose a typed-but-not-added fitment
                        val qty = quantity.trim().ifEmpty { "0" }.toIntOrNull()
                        val cost = parseEuroToCents(costPrice)
                        val retail = parseEuroToCents(retailPrice)
                        val wholesale = parseEuroToCents(wholesalePrice)
                        val thr = threshold.trim().let { if (it.isEmpty()) null else it.toIntOrNull() ?: -1 }
                        val vat = vatRate.trim().removeSuffix("%").toIntOrNull()
                        validationError = when {
                            sku.isBlank() -> "Συμπληρώστε τον κωδικό (SKU)."
                            name.isBlank() -> "Συμπληρώστε το όνομα."
                            qty == null || qty !in 0..MAX_QUANTITY -> "Η ποσότητα πρέπει να είναι αριθμός έως $MAX_QUANTITY (π.χ. 5)."
                            cost == null -> "Η τιμή αγοράς δεν είναι έγκυρη (π.χ. 12,50)."
                            retail == null -> "Η λιανική τιμή δεν είναι έγκυρη (π.χ. 19,90)."
                            wholesale == null -> "Η χονδρική τιμή δεν είναι έγκυρη (π.χ. 14,90)."
                            vat == null || vat !in 0..99 -> "Ο ΦΠΑ πρέπει να είναι αριθμός από 0 έως 99 (π.χ. 24)."
                            thr != null && thr < 0 -> "Το όριο ειδοποίησης πρέπει να είναι αριθμός."
                            else -> tooLongError("Κωδικός", sku, 64)
                                ?: tooLongError("Θέση στο ράφι", shelf, 64)
                                ?: tooLongError("Όνομα", name, 200)
                                ?: tooLongError("Κατηγορία", category, 100)
                                ?: fitments.firstNotNullOfOrNull { (brand, model) ->
                                    tooLongError("Μάρκα", brand, 80) ?: tooLongError("Μοντέλο", model, 120)
                                }
                        }
                        if (validationError == null) {
                            onSave(
                                PartInput(
                                    sku = sku.trim(),
                                    name = name.trim(),
                                    category = category.trim(),
                                    description = description.trim(),
                                    quantity = qty!!,
                                    costPriceCents = cost!!,
                                    retailPriceCents = retail!!,
                                    wholesalePriceCents = wholesale!!,
                                    shelfLocation = shelf.trim(),
                                    lowStockThreshold = thr,
                                    fitments = fitments.toList(),
                                    vatRate = vat!!,
                                )
                            )
                        }
                    }) { Text("Αποθήκευση") }
                }
            }
        }
    }

    if (confirmDelete && editing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Διαγραφή ανταλλακτικού;") },
            text = { Text("«${editing.part.name}» θα αφαιρεθεί από τη λίστα. Το ιστορικό πωλήσεών του διατηρείται.") },
            confirmButton = {
                Button(onClick = { onDelete(editing.part.id) }) { Text("Διαγραφή") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Άκυρο") }
            },
        )
    }
}
