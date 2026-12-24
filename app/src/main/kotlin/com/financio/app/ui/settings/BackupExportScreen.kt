package com.financio.app.ui.settings

import kotlinx.coroutines.launch
import com.financio.app.ui.common.readTextLimited
import com.financio.core.backup.BackupEncryption
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.backup.ImportResult
import com.financio.core.backup.BackupSerializer
import com.financio.core.backup.TransactionCsvExporter
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Nested inside Meer, reached from a "Back-up & export" row — the redesign brief moves this out
 * of a first-class Settings section (it's not something most people touch often) and adds the
 * transactions CSV export that didn't exist before ([TransactionCsvExporter]).
 */
@Composable
fun BackupExportScreen(onBackClick: () -> Unit, viewModel: BackupExportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val importResult by viewModel.importResult.collectAsState()
    val passwordNeeded by viewModel.passwordNeeded.collectAsState()
    val passwordError by viewModel.passwordError.collectAsState()
    var showExportPassword by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current

    // Set right before launching an export picker, read back in its callback once the user picks
    // a location — CreateDocument's contract only gives us the Uri, not a way to pass content in.
    var pendingExportContent by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val jsonExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(pendingExportContent.toByteArray()) }
    }
    val csvExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(pendingExportContent.toByteArray()) }
    }
    fun exportJson(content: String, suggestedName: String) {
        pendingExportContent = content
        jsonExportLauncher.launch(suggestedName)
    }
    fun exportCsv(content: String, suggestedName: String) {
        pendingExportContent = content
        csvExportLauncher.launch(suggestedName)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val content = context.contentResolver.openInputStream(uri)?.use { it.readTextLimited() }
        if (content != null) viewModel.importBackup(content) else viewModel.importTooLarge()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Back-up & export") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(
                "Financio maakt hiernaast ook zelf periodiek een back-up die automatisch meegaat " +
                    "in Android's eigen back-up naar jouw Google-account, en bij een herinstallatie " +
                    "vanzelf wordt teruggezet — de onderstaande knoppen zijn er voor een handmatige " +
                    "kopie, bijvoorbeeld om zelf te bewaren of over te zetten.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Text(
                "Alles wordt op een stabiel kenmerk gematcht in plaats van een intern id — " +
                    "rekeningen op IBAN, categorieën op naam, transacties op datum + bedrag + " +
                    "tegenpartij. Bestaat iets al lokaal, dan blijft dat ongewijzigd staan; er " +
                    "wordt alleen toegevoegd, dus een bestand nog eens importeren is veilig.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            ExportLink("Volledige back-up exporteren") {
                exportJson(
                    BackupSerializer.exportAll(
                        accounts = state.accounts,
                        categories = state.categories,
                        rules = state.rules,
                        transactions = state.transactions,
                        splitsByTransactionId = state.splitsByTransactionId,
                        budgets = state.budgets,
                        savingsGoals = state.savingsGoals,
                        debts = state.debts,
                        settings = viewModel.settingsExport(),
                    ),
                    "financio-backup.json",
                )
            }
            ExportLink("Volledige back-up met wachtwoord exporteren") { showExportPassword = true }
            ExportLink("Alleen categorieën exporteren") {
                exportJson(BackupSerializer.exportCategories(state.categories), "financio-categorieen.json")
            }
            ExportLink("Alleen regels exporteren") {
                exportJson(BackupSerializer.exportRules(state.rules, state.categories.associateBy { it.id }), "financio-regels.json")
            }
            ExportLink("Transacties exporteren (CSV)") {
                exportCsv(TransactionCsvExporter.export(state.transactions, state.categories.associateBy { it.id }), "financio-transacties.csv")
            }
            ExportLink("Bestand importeren →") {
                importLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            }
        }
    }

    if (showExportPassword) {
        PasswordDialog(
            title = "Back-up met wachtwoord",
            message = "Kies een wachtwoord van minstens 8 tekens. Zonder dit wachtwoord is de back-up niet meer te openen - Financio kan het niet herstellen.",
            confirmWithRepeat = true,
            error = null,
            onConfirm = { password ->
                showExportPassword = false
                scope.launch {
                    val encrypted = viewModel.encryptBackup(
                        BackupSerializer.exportAll(
                            accounts = state.accounts,
                            categories = state.categories,
                            rules = state.rules,
                            transactions = state.transactions,
                            splitsByTransactionId = state.splitsByTransactionId,
                            budgets = state.budgets,
                            savingsGoals = state.savingsGoals,
                            debts = state.debts,
                            settings = viewModel.settingsExport(),
                        ),
                        password,
                    )
                    exportJson(encrypted, "financio-backup-versleuteld.json")
                }
            },
            onDismiss = { showExportPassword = false },
        )
    }
    if (passwordNeeded) {
        PasswordDialog(
            title = "Wachtwoord nodig",
            message = "Dit back-upbestand is versleuteld. Vul het wachtwoord in dat je bij het exporteren koos.",
            confirmWithRepeat = false,
            error = passwordError,
            onConfirm = viewModel::submitPassword,
            onDismiss = viewModel::cancelPassword,
        )
    }
    importResult?.let { result ->
        ImportResultDialog(result = result, onDismiss = viewModel::clearImportResult)
    }
}

@Composable
private fun ExportLink(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(vertical = 10.dp),
    )
}

@Composable
private fun ImportResultDialog(result: ImportResult, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (result is ImportResult.Failed) "Importeren mislukt" else "Importeren voltooid") },
        text = {
            Text(
                when (result) {
                    is ImportResult.Failed -> result.message
                    is ImportResult.Success -> buildString {
                        append("${result.accountsAdded} rekeningen, ${result.categoriesAdded} categorieën, ")
                        append("${result.rulesAdded} regels, ${result.budgetsAdded} budgetten, ")
                        append("${result.goalsAdded} spaardoelen, ${result.debtsAdded} schulden en ")
                        append("${result.transactionsAdded} transacties toegevoegd.")
                        val skipped = result.accountsSkipped + result.categoriesSkipped + result.rulesSkipped +
                            result.budgetsSkipped + result.goalsSkipped + result.debtsSkipped + result.transactionsSkipped
                        if (skipped > 0) append(" $skipped overgeslagen — bestonden al, of verwezen naar iets onbekends.")
                    }
                },
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@Composable
private fun PasswordDialog(
    title: String,
    message: String,
    confirmWithRepeat: Boolean,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val tooShort = confirmWithRepeat && password.isNotEmpty() && !BackupEncryption.isPasswordAcceptable(password)
    val mismatch = confirmWithRepeat && repeat.isNotEmpty() && repeat != password
    val valid = if (confirmWithRepeat) BackupEncryption.isPasswordAcceptable(password) && password == repeat else password.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Wachtwoord") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                    isError = tooShort || error != null,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                if (confirmWithRepeat) {
                    androidx.compose.material3.OutlinedTextField(
                        value = repeat,
                        onValueChange = { repeat = it },
                        label = { Text("Herhaal wachtwoord") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                        isError = mismatch,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                val hint = when {
                    error != null -> error
                    tooShort -> "Minstens 8 tekens."
                    mismatch -> "De wachtwoorden komen niet overeen."
                    else -> null
                }
                if (hint != null) Text(hint, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(password) }, enabled = valid) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}
