package gr.motobro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import gr.motobro.data.CustomerRepository
import gr.motobro.data.Db
import gr.motobro.data.ErrorLog
import gr.motobro.data.Part
import gr.motobro.data.PartRepository
import gr.motobro.data.SaleRepository
import gr.motobro.data.SampleData
import gr.motobro.data.SettingsRepository
import gr.motobro.data.SupplierRepository
import gr.motobro.ui.AnalysisScreen
import gr.motobro.ui.AnalysisViewModel
import gr.motobro.ui.KeyboardArea
import gr.motobro.ui.AppTheme
import gr.motobro.ui.BackupScreen
import gr.motobro.ui.BackupViewModel
import gr.motobro.ui.CustomersScreen
import gr.motobro.ui.CustomersViewModel
import gr.motobro.ui.KeysDialog
import gr.motobro.ui.LocalExtraColors
import gr.motobro.ui.LowStockScreen
import gr.motobro.ui.MainButton
import gr.motobro.ui.MessagePopup
import gr.motobro.ui.PartsScreen
import gr.motobro.ui.PartsViewModel
import gr.motobro.ui.PlainButton
import gr.motobro.ui.SalesScreen
import gr.motobro.ui.SalesViewModel
import gr.motobro.ui.SettingsDialog
import gr.motobro.ui.Shortcut
import gr.motobro.ui.StartErrorScreen
import gr.motobro.ui.SuppliersScreen
import gr.motobro.ui.SuppliersViewModel
import gr.motobro.ui.focusRing
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

enum class Section(val label: String, val icon: ImageVector) {
    PARTS("Ανταλλακτικά", Icons.Outlined.Build),
    LOW_STOCK("Χαμηλό στοκ", Icons.Outlined.WarningAmber),
    SUPPLIERS("Προμηθευτές", Icons.Outlined.LocalShipping),
    CUSTOMERS("Πελάτες", Icons.Outlined.Person),
    SALES("Πωλήσεις", Icons.AutoMirrored.Outlined.ReceiptLong),
    ANALYSIS("Ανάλυση", Icons.Outlined.BarChart),
    BACKUP("Αντίγραφο", Icons.Outlined.SaveAlt),
}

fun main() {
    // What nobody else catches, also when it closes the window.
    Thread.setDefaultUncaughtExceptionHandler { _, e -> ErrorLog.write(e) }
    val firstError = openDb()
    application {
        var startError by remember { mutableStateOf(firstError) }
        startError?.let { error ->
            Window(onCloseRequest = ::exitApplication, title = "MotoBro", state = rememberWindowState(width = 720.dp, height = 420.dp)) {
                StartErrorScreen(error, onRetry = { startError = openDb() })
            }
            return@application
        }
        var closing by remember { mutableStateOf(false) }
        Window(
            onCloseRequest = { closing = true },
            title = "MotoBro — Ανταλλακτικά Μοτοσυκλετών",
            state = rememberWindowState(width = 1280.dp, height = 800.dp),
        ) {
            App(closing, onStay = { closing = false }, onExit = ::exitApplication)
        }
    }
}

/** Returns what went wrong, or null if the database is open. */
private fun openDb(): Exception? = try {
    Db.init()
    null
} catch (e: Exception) {
    ErrorLog.write(e)
    e
}

@Composable
fun App(closing: Boolean = false, onStay: () -> Unit = {}, onExit: () -> Unit = {}) {
    var failure by remember { mutableStateOf<Throwable?>(null) }
    val windowScope = rememberCoroutineScope()
    // One failed action shows a message, instead of closing the app or blocking the next ones.
    val scope = remember {
        windowScope + SupervisorJob(windowScope.coroutineContext[Job]) + CoroutineExceptionHandler { _, e ->
            ErrorLog.write(e)
            failure = e
        }
    }
    val settingsRepo = remember { SettingsRepository() }
    val partRepo = remember { PartRepository() }
    val customerRepo = remember { CustomerRepository() }
    val partsVm = remember { PartsViewModel(partRepo, SupplierRepository(), scope) }
    val suppliersVm = remember { SuppliersViewModel(SupplierRepository(), partRepo, scope) }
    val customersVm = remember { CustomersViewModel(customerRepo, partRepo, scope) }
    val saleRepo = remember { SaleRepository() }
    val salesVm = remember { SalesViewModel(saleRepo, partRepo, customerRepo, scope) }
    val analysisVm = remember { AnalysisViewModel(saleRepo, customerRepo, SupplierRepository(), scope) }
    val backupVm = remember { BackupViewModel(settingsRepo, scope) }
    // A sale changes stock and (if credit) a customer's balance — refresh those screens too.
    salesVm.onDataChanged = {
        partsVm.refresh()
        customersVm.refresh()
    }
    salesVm.openInvoiceCustomer = { customersVm.selectedCustomerId.takeIf { customersVm.draft != null } }
    suppliersVm.onDataChanged = {
        partsVm.refresh()
        salesVm.refresh()
    }
    customersVm.onDataChanged = {
        partsVm.refresh()
        salesVm.refresh()
    }
    var darkMode by remember { mutableStateOf(false) }
    var section by remember { mutableStateOf(Section.PARTS) }
    var showSettings by remember { mutableStateOf(false) }
    var showKeys by remember { mutableStateOf(false) }
    // Waits for an answer when another supplier invoice is open and not saved.
    var waitingOrder by remember { mutableStateOf<Pair<Long, List<Part>>?>(null) }

    fun openOrder(supplierId: Long, parts: List<Part>) {
        waitingOrder = null
        partsVm.clearTicks()
        suppliersVm.openNewInvoice(supplierId, parts)
        section = Section.SUPPLIERS
    }

    LaunchedEffect(Unit) {
        darkMode = settingsRepo.get(SettingsRepository.DARK_MODE) == "1"
        partsVm.refresh()
        suppliersVm.refresh()
        customersVm.refresh()
        salesVm.refresh()
        backupVm.load()
        backupVm.autoBackupOnStartup()
    }

    AppTheme(darkMode) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            KeyboardArea(onPage = { step -> Section.entries.getOrNull(section.ordinal + step)?.let { section = it } }) {
                Shortcut(Key.F1) { showKeys = true }
                Shortcut(Key.F3) {
                    // An open sale isn't lost, it just comes back.
                    if (salesVm.draft == null) salesVm.openNewSale()
                    section = Section.SALES
                }
                Row(Modifier.fillMaxSize()) {
                    Sidebar(section, partsVm.lowStockParts.size, onSelect = { section = it }, onKeys = { showKeys = true }, onSettings = { showSettings = true })
                    Column(Modifier.weight(1f)) {
                        if (backupVm.autoBackupFailed) {
                            Text(
                                "Το αυτόματο αντίγραφο απέτυχε — δείτε «Αντίγραφο»",
                                Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        when (section) {
                            Section.PARTS -> PartsScreen(partsVm)
                            Section.LOW_STOCK -> LowStockScreen(
                                partsVm,
                                onEditPart = { pw ->
                                    section = Section.PARTS
                                    partsVm.openEdit(pw)
                                },
                                onNewInvoice = { supplierId, parts ->
                                    if (suppliersVm.draft?.hasChanges == true) waitingOrder = supplierId to parts else openOrder(supplierId, parts)
                                },
                            )
                            Section.SUPPLIERS -> SuppliersScreen(suppliersVm)
                            Section.CUSTOMERS -> CustomersScreen(customersVm)
                            Section.SALES -> SalesScreen(salesVm)
                            Section.ANALYSIS -> AnalysisScreen(analysisVm)
                            Section.BACKUP -> BackupScreen(backupVm)
                        }
                    }
                }
            }

            if (showKeys) KeysDialog(onClose = { showKeys = false })
            if (showSettings) {
                SettingsDialog(
                    darkMode = darkMode,
                    onDarkModeChange = { enabled ->
                        darkMode = enabled
                        scope.launch {
                            settingsRepo.set(SettingsRepository.DARK_MODE, if (enabled) "1" else "0")
                        }
                    },
                    onLoadSampleData = { report ->
                        scope.launch {
                            val loaded = SampleData.loadIfEmpty()
                            partsVm.refresh()
                            suppliersVm.refresh()
                            customersVm.refresh()
                            salesVm.refresh()
                            report(
                                if (loaded) "Τα δοκιμαστικά δεδομένα φορτώθηκαν."
                                else "Τα δοκιμαστικά δεδομένα έχουν ήδη φορτωθεί.",
                            )
                        }
                    },
                    onClose = { showSettings = false },
                )
            }

            waitingOrder?.let { (supplierId, parts) ->
                MessagePopup(
                    "Υπάρχει ανοιχτό τιμολόγιο",
                    "Ένα τιμολόγιο (${suppliersVm.ledger?.supplier?.name.orEmpty()}) δεν έχει αποθηκευτεί. Αν ανοίξετε νέο, οι αλλαγές του θα χαθούν.",
                    onClose = { waitingOrder = null },
                ) {
                    PlainButton("Νέο χωρίς αποθήκευση", { openOrder(supplierId, parts) }, danger = true)
                    MainButton("Επιστροφή στο ανοιχτό", { waitingOrder = null; section = Section.SUPPLIERS })
                }
            }

            failure?.let { e ->
                MessagePopup(
                    "Η ενέργεια δεν ολοκληρώθηκε",
                    "Κάτι πήγε στραβά και η τελευταία ενέργεια μπορεί να μην αποθηκεύτηκε. Δοκιμάστε ξανά.\n\nΛεπτομέρειες: ${e.message}",
                    onClose = { failure = null },
                ) { MainButton("Εντάξει", { failure = null }) }
            }

            val unsaved = when {
                salesVm.hasUnsavedSale -> Section.SALES
                suppliersVm.draft?.hasChanges == true -> Section.SUPPLIERS
                customersVm.draft?.hasChanges == true -> Section.CUSTOMERS
                else -> null
            }
            LaunchedEffect(closing) { if (closing && unsaved == null) onExit() }
            if (closing && unsaved != null) {
                MessagePopup(
                    "Έξοδος χωρίς αποθήκευση;",
                    if (unsaved == Section.SALES) "Υπάρχει πώληση που δεν έχει καταχωρηθεί και θα χαθεί."
                    else "Υπάρχει τιμολόγιο που δεν έχει αποθηκευτεί (${unsaved.label}) και οι αλλαγές του θα χαθούν.",
                    onClose = onStay,
                ) {
                    PlainButton("Έξοδος χωρίς αποθήκευση", onExit, danger = true)
                    MainButton("Επιστροφή", { section = unsaved; onStay() })
                }
            }
        }
    }
}

@Composable
private fun Sidebar(section: Section, lowStockCount: Int, onSelect: (Section) -> Unit, onKeys: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.width(220.dp).fillMaxHeight().background(LocalExtraColors.current.sidebar).padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Logo()
        Section.entries.forEach { s ->
            SidebarItem(s.label, s.icon, selected = section == s, onClick = { onSelect(s) }) {
                if (s == Section.LOW_STOCK && lowStockCount > 0) {
                    Text(
                        "$lowStockCount",
                        Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = 8.dp, vertical = 1.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        SidebarItem("Πλήκτρα  (F1)", Icons.Outlined.Keyboard, selected = false, onClick = onKeys)
        SidebarItem("Ρυθμίσεις", Icons.Outlined.Settings, selected = false, onClick = onSettings)
    }
}

// The sidebar is dark in both themes.
private val sidebarText = Color(0xFFC3C7CD)

@Composable
private fun Logo() {
    val orange = MaterialTheme.colorScheme.primary
    Row(
        Modifier.padding(start = 10.dp, top = 4.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(Modifier.size(width = 16.dp, height = 26.dp)) {
            val slant = 6.dp.toPx()
            drawPath(
                Path().apply {
                    moveTo(slant, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width - slant, size.height)
                    lineTo(0f, size.height)
                    close()
                },
                orange,
            )
        }
        Text("MOTOBRO", color = Color.White, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SidebarItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit, badge: @Composable () -> Unit = {}) {
    val color = if (selected) Color.White else sidebarText
    Row(
        Modifier.fillMaxWidth().height(48.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) LocalExtraColors.current.sidebarSelected else Color.Transparent)
            .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small)
            .focusRing(Color.White)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = color)
        Text(label, Modifier.weight(1f), color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        badge()
    }
}
