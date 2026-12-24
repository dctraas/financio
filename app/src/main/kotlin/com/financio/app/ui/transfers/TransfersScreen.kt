package com.financio.app.ui.transfers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.toShortDisplayString
import com.financio.app.ui.theme.LocalFinancioColors
import com.financio.core.usecase.PairConfidence

/**
 * "Overboekingen": money moving between your own accounts. Marked transfers are listed as pairs
 * (af here, bij there); what the app is unsure about waits here for one tap.
 */
@Composable
fun TransfersScreen(onBackClick: () -> Unit, onOpenTransaction: (Long) -> Unit, viewModel: TransfersViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    if (!state.loaded) return

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 12.dp),
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(14.dp)),
            ) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
            Text("Overboekingen", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp))
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
            item {
                Text(
                    "Overboekingen tellen niet mee als uitgave of inkomen. Financio herkent ze aan het rekeningnummer van je eigen rekeningen, " +
                        "of aan een bedrag dat op het ene rekening afgaat en binnen een paar dagen op een andere rekening binnenkomt.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }

            if (state.byIban.isNotEmpty()) {
                item {
                    Header("EIGEN REKENING GENOEMD · ${state.byIban.size}")
                    Text(
                        "De bank noemt hier een van je eigen rekeningen als tegenpartij.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    Button(onClick = viewModel::markAllByIban, modifier = Modifier.fillMaxWidth()) { Text("Alle ${state.byIban.size} als overboeking markeren") }
                }
                items(state.byIban.size) { index ->
                    val row = state.byIban[index]
                    Card(onClick = { onOpenTransaction(row.transaction.id) }) {
                        Line(row.transaction.counterpartyName, row.transaction.amount.toDisplayString())
                        Sub("${row.accountName} · ${row.transaction.date.toShortDisplayString()}")
                        TextButton(onClick = { viewModel.markByIban(row.transaction.id) }) { Text("Markeer als overboeking") }
                    }
                }
            }

            if (state.suggestions.isNotEmpty()) {
                item {
                    Header("KOMT OVEREEN · ${state.suggestions.size}")
                    Text(
                        "Zelfde bedrag, andere rekening, binnen een paar dagen. Alleen getoond als er maar één mogelijke tegenboeking is.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    if (state.suggestions.any { it.pair.confidence == PairConfidence.HIGH }) {
                        Button(onClick = viewModel::confirmSure, modifier = Modifier.fillMaxWidth()) { Text("Zekere koppelen (rekeningnummer genoemd)") }
                    }
                }
                items(state.suggestions.size) { index ->
                    val row = state.suggestions[index]
                    Card {
                        PairLines(row)
                        Text(
                            if (row.pair.confidence == PairConfidence.HIGH) "Zeker: rekeningnummer komt overeen" else "Op bedrag en datum",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        TextButton(onClick = { viewModel.confirm(row.pair) }) { Text("Koppelen als overboeking") }
                    }
                }
            }

            item { Header("GEKOPPELD · ${state.paired.size}") }
            if (state.paired.isEmpty()) {
                item { Text("Nog geen gekoppelde overboekingen.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(state.paired.size) { index ->
                val row = state.paired[index]
                Card(onClick = { onOpenTransaction(row.pair.outgoing.id) }) {
                    PairLines(row)
                    TextButton(onClick = { viewModel.unmark(row.pair) }) { Text("Toch gewone transacties") }
                }
            }

            if (state.unpaired.isNotEmpty()) {
                item {
                    Header("ZONDER TEGENBOEKING · ${state.unpaired.size}")
                    Text(
                        "Wel als overboeking gemarkeerd, maar de andere kant staat (nog) niet in je gegevens. Importeer de andere rekening om ze te koppelen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                items(state.unpaired.size) { index ->
                    val row = state.unpaired[index]
                    Card(onClick = { onOpenTransaction(row.transaction.id) }) {
                        Line(row.transaction.counterpartyName, row.transaction.amount.toDisplayString())
                        Sub("${row.accountName} · ${row.transaction.date.toShortDisplayString()}")
                    }
                }
            }
            item { androidx.compose.foundation.layout.Spacer(Modifier.size(32.dp)) }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        color = LocalFinancioColors.current.inkFaint,
        modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
    )
}

@Composable
private fun Card(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, shape)
            .then(if (onClick != null) Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) { content() }
}

@Composable
private fun Line(left: String, right: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(left, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Text(right, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Sub(text: String) {
    Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
}

@Composable
private fun PairLines(row: PairRow) {
    Line("${row.fromName}  →  ${row.toName}", row.pair.incoming.amount.toDisplayString())
    Sub("af ${row.pair.outgoing.date.toShortDisplayString()} · bij ${row.pair.incoming.date.toShortDisplayString()}")
}
