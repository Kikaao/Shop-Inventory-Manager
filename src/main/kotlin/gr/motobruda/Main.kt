package gr.motobruda

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import gr.motobruda.data.CustomerRepository
import gr.motobruda.data.Db
import gr.motobruda.data.PartRepository
import gr.motobruda.data.SaleRepository
import gr.motobruda.data.SampleData
import gr.motobruda.data.SettingsRepository
import gr.motobruda.data.SupplierRepository
import gr.motobruda.ui.AnalysisScreen
import gr.motobruda.ui.AnalysisViewModel
import gr.motobruda.ui.BackupScreen
import gr.motobruda.ui.BackupViewModel
import gr.motobruda.ui.CustomersScreen
import gr.motobruda.ui.CustomersViewModel
import gr.motobruda.ui.LowStockScreen
import gr.motobruda.ui.PartsScreen
import gr.motobruda.ui.PartsViewModel
import gr.motobruda.ui.SalesScreen
import gr.motobruda.ui.SalesViewModel
import gr.motobruda.ui.SettingsDialog
import gr.motobruda.ui.StartErrorScreen
import gr.motobruda.ui.SuppliersScreen
import gr.motobruda.ui.SuppliersViewModel
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

enum class Section(val label: String, val icon: ImageVector) {
    PARTS("Ανταλλακτικά", Icons.Filled.Build),
    LOW_STOCK("Χαμηλό στοκ", Icons.Filled.Warning),
    SUPPLIERS("Προμηθευτές", Icons.Filled.LocalShipping),
    CUSTOMERS("Πελάτες", Icons.Filled.Person),
    SALES("Πωλήσεις", Icons.AutoMirrored.Filled.ReceiptLong),
    ANALYSIS("Ανάλυση", Icons.Filled.Analytics),
    BACKUP("Αντίγραφο", Icons.Filled.Backup),
}

fun main() {
    val firstError = openDb()
    application {
        var startError by remember { mutableStateOf(firstError) }
        startError?.let { error ->
            Window(onCloseRequest = ::exitApplication, title = "MotoBruda", state = rememberWindowState(width = 720.dp, height = 420.dp)) {
                StartErrorScreen(error, onRetry = { startError = openDb() })
            }
            return@application
        }
        var closing by remember { mutableStateOf(false) }
        Window(
            onCloseRequest = { closing = true },
            title = "MotoBruda — Ανταλλακτικά Μοτοσυκλετών",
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
    e.printStackTrace()
    e
}

@Composable
fun App(closing: Boolean = false, onStay: () -> Unit = {}, onExit: () -> Unit = {}) {
    var failure by remember { mutableStateOf<Throwable?>(null) }
    val windowScope = rememberCoroutineScope()
    // One failed action shows a message, instead of closing the app or blocking the next ones.
    val scope = remember {
        windowScope + SupervisorJob(windowScope.coroutineContext[Job]) + CoroutineExceptionHandler { _, e ->
            e.printStackTrace()
            failure = e
        }
    }
    val settingsRepo = remember { SettingsRepository() }
    val partRepo = remember { PartRepository() }
    val customerRepo = remember { CustomerRepository() }
    val partsVm = remember { PartsViewModel(partRepo, scope) }
    val suppliersVm = remember { SuppliersViewModel(SupplierRepository(), partRepo, scope) }
    val customersVm = remember { CustomersViewModel(customerRepo, partRepo, scope) }
    val saleRepo = remember { SaleRepository() }
    val salesVm = remember { SalesViewModel(saleRepo, partRepo, customerRepo, scope) }
    val analysisVm = remember { AnalysisViewModel(saleRepo, customerRepo, scope) }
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

    LaunchedEffect(Unit) {
        darkMode = settingsRepo.get(SettingsRepository.DARK_MODE) == "1"
        partsVm.refresh()
        suppliersVm.refresh()
        customersVm.refresh()
        salesVm.refresh()
        backupVm.load()
        backupVm.autoBackupOnStartup()
    }

    MaterialTheme(colorScheme = if (darkMode) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "MotoBruda",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (backupVm.autoBackupFailed) {
                        Text("Το αυτόματο αντίγραφο απέτυχε — δείτε «Αντίγραφο»", color = MaterialTheme.colorScheme.error)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Ρυθμίσεις")
                    }
                }
                HorizontalDivider()

                Row(Modifier.weight(1f)) {
                    val lowStockCount = partsVm.lowStockParts.size
                    NavigationRail {
                        Section.entries.forEach { s ->
                            NavigationRailItem(
                                selected = section == s,
                                onClick = { section = s },
                                icon = {
                                    if (s == Section.LOW_STOCK && lowStockCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$lowStockCount") } }) {
                                            Icon(s.icon, contentDescription = s.label)
                                        }
                                    } else {
                                        Icon(s.icon, contentDescription = s.label)
                                    }
                                },
                                label = { Text(s.label) },
                            )
                        }
                    }
                    when (section) {
                        Section.PARTS -> PartsScreen(partsVm)
                        Section.LOW_STOCK -> LowStockScreen(partsVm) { pw ->
                            section = Section.PARTS
                            partsVm.openEdit(pw)
                        }
                        Section.SUPPLIERS -> SuppliersScreen(suppliersVm)
                        Section.CUSTOMERS -> CustomersScreen(customersVm)
                        Section.SALES -> SalesScreen(salesVm)
                        Section.ANALYSIS -> AnalysisScreen(analysisVm)
                        Section.BACKUP -> BackupScreen(backupVm)
                    }
                }
            }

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

            failure?.let { e ->
                AlertDialog(
                    onDismissRequest = { failure = null },
                    title = { Text("Η ενέργεια δεν ολοκληρώθηκε") },
                    text = { Text("Κάτι πήγε στραβά και η τελευταία ενέργεια μπορεί να μην αποθηκεύτηκε. Δοκιμάστε ξανά.\n\nΛεπτομέρειες: ${e.message}") },
                    confirmButton = { Button(onClick = { failure = null }) { Text("Εντάξει") } },
                )
            }

            val unsaved = when {
                salesVm.hasUnsavedSale -> Section.SALES
                suppliersVm.draft?.hasChanges == true -> Section.SUPPLIERS
                customersVm.draft?.hasChanges == true -> Section.CUSTOMERS
                else -> null
            }
            LaunchedEffect(closing) { if (closing && unsaved == null) onExit() }
            if (closing && unsaved != null) {
                AlertDialog(
                    onDismissRequest = onStay,
                    title = { Text("Έξοδος χωρίς αποθήκευση;") },
                    text = {
                        Text(
                            if (unsaved == Section.SALES) "Υπάρχει πώληση που δεν έχει καταχωρηθεί και θα χαθεί."
                            else "Υπάρχει τιμολόγιο που δεν έχει αποθηκευτεί (${unsaved.label}) και οι αλλαγές του θα χαθούν.",
                        )
                    },
                    confirmButton = { Button(onClick = { section = unsaved; onStay() }) { Text("Επιστροφή") } },
                    dismissButton = {
                        TextButton(onClick = onExit) { Text("Έξοδος χωρίς αποθήκευση", color = MaterialTheme.colorScheme.error) }
                    },
                )
            }
        }
    }
}
