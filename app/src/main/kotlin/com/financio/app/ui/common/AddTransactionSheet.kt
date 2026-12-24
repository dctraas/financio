package com.financio.app.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import java.time.LocalDate

/** "Toevoegen": a bottom sheet to type in one transaction - the one thing the app could not do without a bank file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionSheet(onDismiss: () -> Unit, viewModel: AddTransactionViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    var isExpense by rememberSaveable { mutableStateOf(true) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var counterparty by rememberSaveable { mutableStateOf("") }
    var dateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    // -1 = the "Contant" account (created on save when it does not exist yet); null = not chosen
    var accountChoice by rememberSaveable { mutableStateOf<Long?>(null) }

    val cents = parseEuroToCents(amountText)
    val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: LocalDate.now()
    val cashAccount = state.accounts.firstOrNull { it.ibanMasked == AddTransactionViewModel.CASH_IBAN }
    val realAccounts = state.accounts.filter { it.ibanMasked != AddTransactionViewModel.CASH_IBAN }
    val chosen = accountChoice ?: realAccounts.firstOrNull()?.id ?: -1L
    val isBank = chosen != -1L && chosen != cashAccount?.id
    val valid = cents != null && cents > 0 && counterparty.isNotBlank()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("Transactie toevoegen", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = isExpense, onClick = { isExpense = true }, label = { Text("Uitgave") })
                FilterChip(selected = !isExpense, onClick = { isExpense = false }, label = { Text("Inkomen") })
            }
            OutlinedTextField(
                value = amountText, onValueChange = { amountText = it }, singleLine = true, prefix = { Text("€ ") }, label = { Text("Bedrag") },
                isError = amountText.isNotBlank() && (cents == null || cents <= 0),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            OutlinedTextField(
                value = counterparty, onValueChange = { counterparty = it }, singleLine = true, label = { Text("Waar of van wie") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            DateField("Datum", date, { dateText = it.toString() }, Modifier.padding(top = 8.dp))

            Text("Rekening", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                realAccounts.forEach { account ->
                    FilterChip(selected = chosen == account.id, onClick = { accountChoice = account.id }, label = { Text(account.name) })
                }
                FilterChip(
                    selected = chosen == -1L || chosen == cashAccount?.id,
                    onClick = { accountChoice = cashAccount?.id ?: -1L },
                    label = { Text("Contant") },
                )
            }
            if (isBank) {
                Text(
                    "Staat deze betaling al bij je bank? Dan komt hij bij de volgende import nog een keer binnen. Kies Contant voor geld dat niet via je bank gaat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Text("Categorie (anders kiest Financio er een via je regels)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.categories.forEach { category ->
                    FilterChip(
                        selected = categoryId == category.id,
                        onClick = { categoryId = if (categoryId == category.id) null else category.id },
                        label = { Text(category.name) },
                    )
                }
            }

            Button(
                enabled = valid,
                onClick = {
                    val signed = if (isExpense) -cents!! else cents!!
                    val accountId = if (chosen == -1L) null else chosen
                    viewModel.save(accountId, date, signed, counterparty, categoryId, onDone = onDismiss)
                },
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            ) { Text("Opslaan") }
            Spacer(Modifier.height(24.dp))
        }
    }
}
