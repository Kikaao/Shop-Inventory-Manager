package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.motobro.data.MAX_QUANTITY
import gr.motobro.data.PartInput
import gr.motobro.data.PartWithFitments
import gr.motobro.data.Supplier
import gr.motobro.data.nameKey
import gr.motobro.data.startVatRate

private val name = TableColumn("Ανταλλακτικό", weight = 1f)
private val sku = TableColumn("Κωδικός", 130.dp)
private val supplier = TableColumn("Προμηθευτής", 130.dp)
private val stock = TableColumn("Απόθεμα", 80.dp, center = true)
private val retail = TableColumn("Λιανική", 100.dp, end = true)
private val wholesale = TableColumn("Χονδρική", 88.dp, end = true)
private val shelf = TableColumn("Ράφι", 64.dp, center = true)
private val columns = listOf(name, sku, supplier, stock, retail, wholesale, shelf)

private const val SHOWN_CATEGORIES = 7

@Composable
fun PartsScreen(vm: PartsViewModel) {
    // A supplier's name may have changed on their own page.
    LaunchedEffect(Unit) { vm.refresh() }

    Column(Modifier.fillMaxSize()) {
        val found = vm.filteredParts.size
        val low = vm.lowStockParts.size
        PageBar(
            "Ανταλλακτικά",
            (if (found == 1) "1 είδος" else "$found είδη") +
                (if (low == 1) " · 1 χρειάζεται παραγγελία" else " · $low χρειάζονται παραγγελία"),
        ) { MainButton("+ Νέο ανταλλακτικό", vm::openNew, large = true, shortcut = FKey.F4) }
        PageContent {
            Shortcut(Key.Escape, enabled = vm.query.isNotEmpty()) { vm.query = "" }
            Field(
                vm.query, { vm.query = it },
                Modifier.fillMaxWidth().searchKey(),
                placeholder = "Γράψτε κωδικό, όνομα ή μοντέλο μηχανής", large = true,
                trailing = { KeyHint("F2") },
            )
            if (vm.categories.isNotEmpty()) CategoryChips(vm)

            when {
                vm.loading -> Loading()
                vm.filteredParts.isEmpty() -> EmptyText(
                    when {
                        vm.allParts.isEmpty() -> "Δεν υπάρχουν ανταλλακτικά ακόμη. Πατήστε «Νέο ανταλλακτικό»."
                        vm.query.isBlank() -> "Δεν βρέθηκε τίποτα."
                        else -> "Δεν βρέθηκε τίποτα για «${vm.query}»."
                    },
                )
                else -> Panel(Modifier.fillMaxWidth()) {
                    val list = rememberLazyListState()
                    val marked = arrowRows(remember { RowMark() }, vm.filteredParts.map { it.part.id }, list) { id ->
                        vm.openEdit(vm.filteredParts.first { it.part.id == id })
                    }
                    TableHeader(columns)
                    LazyColumn(state = list) {
                        items(vm.filteredParts, key = { it.part.id }) { pw ->
                            PartRow(pw, vm.supplierOf(pw.part)?.name.orEmpty(), marked = pw.part.id == marked, onClick = { vm.openEdit(pw) })
                        }
                    }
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
            suppliers = vm.suppliers,
            invoiceSupplier = state.editing?.let { vm.invoiceSupplierOf(it.part) },
        )
    }
}

/** The categories with the most parts as buttons, the rest behind the last one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChips(vm: PartsViewModel) {
    val shown = remember(vm.allParts) {
        val counts = vm.allParts.groupingBy { nameKey(it.part.category) }.eachCount()
        val biggest = vm.categories.sortedByDescending { counts[nameKey(it)] ?: 0 }.take(SHOWN_CATEGORIES)
        // Kept in the usual order, so a button doesnt move when a part is added.
        vm.categories.filter { it in biggest }
    }
    val rest = vm.categories - shown.toSet()
    var open by remember { mutableStateOf(false) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PlainButton("Όλες", { vm.categoryFilter = null }, selected = vm.categoryFilter == null)
        shown.forEach { category ->
            PlainButton(category, { vm.categoryFilter = category }, selected = vm.categoryFilter == category)
        }
        if (rest.isNotEmpty()) {
            Box {
                val picked = vm.categoryFilter?.takeIf { it in rest }
                PlainButton(picked ?: "Άλλες ${rest.size}", { open = true }, selected = picked != null)
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    rest.forEach { category ->
                        DropdownMenuItem(text = { Text(category) }, onClick = { open = false; vm.categoryFilter = category })
                    }
                }
            }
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
private fun PartRow(pw: PartWithFitments, supplierName: String, marked: Boolean, onClick: () -> Unit) {
    val p = pw.part
    TableRow(height = 52.dp, marked = marked, onClick = onClick) {
        Cell(name) {
            Column {
                Text(p.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pw.fitments.isNotEmpty()) {
                    Text(
                        pw.fitments.joinToString(", ") { it.display },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        TextCell(sku, p.sku, quiet = true)
        TextCell(supplier, supplierName, quiet = true)
        Cell(stock) { StockBadge(p.quantity, p.isLowStock) }
        Cell(retail) { Text(formatCents(p.retailPriceCents), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
        TextCell(wholesale, formatCents(p.wholesalePriceCents), quiet = true)
        Cell(shelf) { ShelfLabel(p.shelfLocation) }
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
    suppliers: List<Supplier> = emptyList(), // empty when the invoice will say the supplier
    invoiceSupplier: Supplier? = null,
) {
    val editing = state.editing
    var sku by rememberSaveable { mutableStateOf(editing?.part?.sku ?: "") }
    var name by rememberSaveable { mutableStateOf(editing?.part?.name ?: initialName) }
    var category by rememberSaveable { mutableStateOf(editing?.part?.category ?: "") }
    var description by rememberSaveable { mutableStateOf(editing?.part?.description ?: "") }
    var quantity by rememberSaveable { mutableStateOf(editing?.part?.quantity?.toString() ?: initialQuantity) }
    var costPrice by rememberSaveable { mutableStateOf(editing?.part?.fullCostCents?.let(::centsToEditText) ?: "") }
    var retailPrice by rememberSaveable { mutableStateOf(editing?.part?.retailPriceCents?.let(::centsToEditText) ?: "") }
    var wholesalePrice by rememberSaveable { mutableStateOf(editing?.part?.wholesalePriceCents?.let(::centsToEditText) ?: "") }
    // Null untill someone types a rate, so it can folow the name and category.
    var typedVatRate by rememberSaveable { mutableStateOf(editing?.part?.vatRate?.toString()) }
    var shelf by rememberSaveable { mutableStateOf(editing?.part?.shelfLocation ?: "") }
    var threshold by rememberSaveable { mutableStateOf(editing?.part?.lowStockThreshold?.toString() ?: "") }
    var supplierId by rememberSaveable { mutableStateOf(editing?.part?.supplierId) }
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

    fun vatText() = typedVatRate ?: startVatRate(name, category).toString()

    fun submit() {
        addFitment() // don't lose a typed-but-not-added fitment
        val qty = quantity.trim().ifEmpty { "0" }.toIntOrNull()
        val cost = parseEuroToCents(costPrice)
        val retail = parseEuroToCents(retailPrice)
        val wholesale = parseEuroToCents(wholesalePrice)
        val thr = threshold.trim().let { if (it.isEmpty()) null else it.toIntOrNull() ?: -1 }
        val vat = vatText().trim().removeSuffix("%").toIntOrNull()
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
                    // The saved price stays as the supplier wrote it, unless someone typed another one.
                    costPriceCents = if (cost == editing?.part?.fullCostCents) editing!!.part.costPriceCents else cost!!,
                    retailPriceCents = retail!!,
                    wholesalePriceCents = wholesale!!,
                    shelfLocation = shelf.trim(),
                    lowStockThreshold = thr,
                    fitments = fitments.toList(),
                    vatRate = vat!!,
                    supplierId = supplierId,
                )
            )
        }
    }

    Popup(
        if (editing == null) "Νέο ανταλλακτικό" else "Επεξεργασία ανταλλακτικού",
        onClose,
        width = 640.dp,
        actions = {
            if (editing != null) {
                PlainButton("Διαγραφή", { confirmDelete = true }, danger = true)
                Spacer(Modifier.weight(1f))
            }
            PlainButton("Άκυρο", onClose)
            MainButton("Αποθήκευση", ::submit)
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(
                sku, { sku = it },
                Modifier.weight(1f).focusRequester(skuFocus).moveFocusOnEnter { shelfFocus.requestFocus() },
                label = "Κωδικός (SKU)",
            )
            Field(
                shelf, { shelf = it },
                Modifier.weight(1f).focusRequester(shelfFocus).moveFocusOnEnter { nameFocus.requestFocus() },
                label = "Θέση στο ράφι",
            )
        }
        Field(
            name, { name = it },
            Modifier.fillMaxWidth().focusRequester(nameFocus).moveFocusOnEnter { descriptionFocus.requestFocus() },
            label = "Όνομα",
        )

        // Category: type a new one or pick from ones already used.
        var categoryMenuOpen by remember { mutableStateOf(false) }
        val categorySuggestions = existingCategories.filter {
            it != category && matchesQuery(it, normalizeForSearch(category))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ExposedDropdownMenuBox(
                expanded = categoryMenuOpen && categorySuggestions.isNotEmpty(),
                onExpandedChange = { categoryMenuOpen = it },
                modifier = Modifier.weight(1f),
            ) {
                Field(
                    category, { category = it; categoryMenuOpen = true },
                    Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
                    label = "Κατηγορία (προαιρετικό)",
                    trailing = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryMenuOpen) },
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
            if (suppliers.isNotEmpty()) {
                val fromInvoices = invoiceSupplier?.let { "${it.name} (από τιμολόγιο)" } ?: "Χωρίς προμηθευτή"
                SelectField(
                    suppliers.firstOrNull { it.id == supplierId }?.name ?: fromInvoices,
                    listOf(fromInvoices to { supplierId = null }) + suppliers.map { it.name to { supplierId = it.id } },
                    Modifier.weight(1f),
                    label = "Προμηθευτής",
                )
            }
        }
        Field(
            description, { description = it },
            Modifier.fillMaxWidth().focusRequester(descriptionFocus).moveFocusOnEnter {
                if (askQuantity) quantityFocus.requestFocus() else costPriceFocus.requestFocus()
            },
            label = "Περιγραφή (προαιρετικό)", minLines = 2,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (askQuantity) {
                Field(
                    quantity, { quantity = it },
                    Modifier.weight(1f).focusRequester(quantityFocus).moveFocusOnEnter { costPriceFocus.requestFocus() },
                    label = "Ποσότητα",
                )
            }
            Field(
                costPrice, { costPrice = it },
                Modifier.weight(1f).focusRequester(costPriceFocus).moveFocusOnEnter { thresholdFocus.requestFocus() },
                label = "Τιμή αγοράς με ΦΠΑ €",
            )
            Field(
                threshold, { threshold = it },
                Modifier.weight(1f).focusRequester(thresholdFocus).moveFocusOnEnter { retailPriceFocus.requestFocus() },
                label = "Ειδοποίηση όταν μείνουν", placeholder = "χωρίς ειδοποίηση",
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(
                retailPrice, { retailPrice = it },
                Modifier.weight(1f).focusRequester(retailPriceFocus).moveFocusOnEnter { wholesalePriceFocus.requestFocus() },
                label = "Λιανική τιμή €",
            )
            Field(
                wholesalePrice, { wholesalePrice = it },
                Modifier.weight(1f).focusRequester(wholesalePriceFocus).moveFocusOnEnter { vatFocus.requestFocus() },
                label = "Χονδρική τιμή €",
            )
            Field(
                vatText(), { typedVatRate = it },
                Modifier.width(90.dp).focusRequester(vatFocus).moveFocusOnEnter { newBrandFocus.requestFocus() },
                label = "ΦΠΑ %",
            )
        }

        Text("Ταιριάζει σε μοντέλα", style = MaterialTheme.typography.titleSmall)
        if (fitments.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fitments.forEach { pair ->
                    InputChip(
                        selected = false,
                        onClick = { fitments.remove(pair) },
                        label = { Text("${pair.first} ${pair.second}".trim()) },
                        trailingIcon = {
                            Icon(Icons.Filled.Close, contentDescription = "Αφαίρεση", modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            Field(
                newBrand, { newBrand = it },
                Modifier.weight(1f).focusRequester(newBrandFocus).moveFocusOnEnter { newModelFocus.requestFocus() },
                label = "Μάρκα", placeholder = "π.χ. Honda",
            )
            Field(
                newModel, { newModel = it },
                Modifier.weight(1f).focusRequester(newModelFocus).moveFocusOnEnter {
                    addFitment()
                    newBrandFocus.requestFocus()
                },
                label = "Μοντέλο", placeholder = "π.χ. Astrea",
            )
            PlainButton("Προσθήκη", ::addFitment)
        }

        (validationError ?: state.error)?.let { ErrorText(it) }
    }

    if (confirmDelete && editing != null) {
        MessagePopup(
            "Διαγραφή ανταλλακτικού;",
            "«${editing.part.name}» θα αφαιρεθεί από τη λίστα. Το ιστορικό πωλήσεών του διατηρείται.",
            onClose = { confirmDelete = false },
        ) {
            PlainButton("Άκυρο", { confirmDelete = false })
            MainButton("Διαγραφή", { onDelete(editing.part.id) })
        }
    }
}
