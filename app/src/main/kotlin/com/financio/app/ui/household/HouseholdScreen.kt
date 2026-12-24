package com.financio.app.ui.household

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.toShortDisplayString
import com.financio.core.model.Money
import com.financio.core.usecase.HouseholdSpending
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HouseholdScreen(onBackClick: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: HouseholdViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    var addingMember by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBackClick) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
                Text("Huishouden", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            if (!state.loaded) return@Scaffold
            fun euro(money: Money) = money.toDisplayString(state.showCents)
            val summary = state.summary

            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = viewModel::previousMonth) { Text("‹") }
                        Text(
                            state.month.month.getDisplayName(TextStyle.FULL, Locale("nl")).replaceFirstChar { it.uppercase() } + " ${state.month.year}",
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(onClick = viewModel::nextMonth, enabled = !state.isCurrentMonth) { Text("›") }
                    }
                }
                item {
                    Text("MENSEN", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        state.members.forEach { name ->
                            AssistChip(
                                onClick = { viewModel.removeMember(name) },
                                label = { Text(name) },
                                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "$name verwijderen", modifier = Modifier.height(16.dp)) },
                            )
                        }
                        AssistChip(onClick = { addingMember = true }, label = { Text("+ Persoon") })
                    }
                    if (state.members.isEmpty()) {
                        Text(
                            "Voeg de mensen toe die een betaling kunnen doen, bijvoorbeeld jezelf en je partner. Daarna wijs je per uitgave toe wie betaalde.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                if (summary != null && summary.hasData) {
                    item { Spacer(Modifier.height(12.dp)) }
                    val rows = summary.people + listOfNotNull(summary.unassigned)
                    items(rows.size) { index ->
                        PersonCard(rows[index], summary.total, state, ::euro)
                    }
                } else if (state.members.isNotEmpty()) {
                    item { Text("Geen uitgaven op gezamenlijke rekeningen in deze maand.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp)) }
                }
                if (state.unassigned.isNotEmpty() && state.members.isNotEmpty()) {
                    item {
                        Text("WIE BETAALDE DIT?", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Alles aan", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            state.members.forEach { name -> AssistChip(onClick = { viewModel.assignAll(name) }, label = { Text(name) }) }
                        }
                    }
                    items(state.unassigned.size.coerceAtMost(60)) { index ->
                        val transaction = state.unassigned[index]
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { onOpenTransaction(transaction.id) }, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(transaction.counterpartyName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(transaction.date.toShortDisplayString(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(euro(Money(kotlin.math.abs(transaction.amount.cents))), fontWeight = FontWeight.Bold)
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.members.forEach { name ->
                                    FilterChip(selected = false, onClick = { viewModel.assign(transaction.id, name) }, label = { Text(name) })
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
    }

    if (addingMember) {
        var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addingMember = false },
            title = { Text("Persoon toevoegen") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Naam") }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { viewModel.addMember(name); addingMember = false }) { Text("Toevoegen") } },
            dismissButton = { TextButton(onClick = { addingMember = false }) { Text("Annuleren") } },
        )
    }
}

@Composable
private fun PersonCard(person: HouseholdSpending.PersonTotal, total: Money, state: HouseholdUiState, euro: (Money) -> String) {
    val share = if (total.cents > 0) (person.spent.cents * 100 / total.cents).toInt() else 0
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(person.person ?: "Nog niet toegewezen", fontWeight = FontWeight.ExtraBold)
            Text(euro(person.spent), fontWeight = FontWeight.ExtraBold)
        }
        Text("$share% van het totaal · ${person.transactionCount} betalingen", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).clip(RoundedCornerShape(999.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (share > 0) Box(Modifier.fillMaxWidth(share / 100f).height(8.dp).clip(RoundedCornerShape(999.dp)).background(MaterialTheme.colorScheme.primary))
        }
        person.byCategory.take(3).forEach { (categoryId, amount) ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(categoryId?.let { state.categoriesById[it]?.name } ?: "Zonder categorie", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(euro(amount), fontSize = 13.sp)
            }
        }
    }
}
