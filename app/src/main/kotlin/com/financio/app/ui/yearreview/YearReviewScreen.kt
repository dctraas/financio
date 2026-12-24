package com.financio.app.ui.yearreview

import androidx.compose.ui.unit.sp
import com.financio.app.ui.theme.LocalFinancioColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.financio.core.model.Money
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.theme.LocalBudgetStatusColors

/** A once-a-year summary of the whole transaction history - what you spent, on what, and where, at a glance. */
@Composable
fun YearReviewScreen(onBackClick: () -> Unit, viewModel: YearReviewViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var pendingCsv by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val csvLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri: android.net.Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(pendingCsv.toByteArray()) }
    }
    fun exportCsv(content: String, name: String) {
        pendingCsv = content
        csvLauncher.launch(name)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Jaaroverzicht") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (!state.loaded) return@Scaffold

        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
            YearNavigator(
                year = state.year,
                canGoToNextYear = state.canGoToNextYear,
                onPrevious = viewModel::goToPreviousYear,
                onNext = viewModel::goToNextYear,
            )

            if (!state.hasData) {
                Column(Modifier.padding(top = 32.dp)) {
                    Text("Niets te zien voor ${state.year}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Zodra er transacties uit dit jaar zijn geïmporteerd, verschijnt hier het overzicht.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                return@Scaffold
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(22.dp),
            ) {
                Text(
                    "UITGEGEVEN IN ${state.year}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                )
                Text(
                    state.totalSpent.toDisplayString(),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (state.uncategorizedSpent.cents > 0) {
                    Text(
                        "Waarvan ${state.uncategorizedSpent.toDisplayString()} nog zonder categorie (telt in Inzicht niet mee)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                state.previousYearComparisonLabel?.let { label ->
                    Text(
                        (if (state.previousYearComparisonIsGood) "▼ " else "▲ ") + label,
                        color = LocalFinancioColors.current.highlight,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                MiniStat("Inkomsten", state.totalIncome.toDisplayString())
                MiniStat("Netto", state.netSaved.toDisplayString())
                MiniStat("Transacties", state.transactionCount.toString())
            }

            Column(Modifier.padding(top = 24.dp)) {
                state.topCategory?.let { stat ->
                    StatCard("Meest uitgegeven aan", stat.name, stat.amount.toDisplayString())
                }
                state.topCounterparty?.let { stat ->
                    StatCard("Vaakst besteed bij", stat.name, "${stat.amount.toDisplayString()} · ${stat.occurrences}×")
                }
                state.busiestMonth?.let { stat ->
                    StatCard("Duurste maand", stat.label, stat.amount.toDisplayString())
                }
            }

            state.table?.takeIf { it.rows.isNotEmpty() }?.let { table ->
                Text("Per categorie", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                table.rows.forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(row.name, fontWeight = FontWeight.SemiBold)
                            if (row.previousTotal > 0) {
                                Text("vorig jaar ${Money(row.previousTotal).toDisplayString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(Money(row.total).toDisplayString(), fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = { exportCsv(com.financio.core.usecase.YearTable.toCsv(table), "financio-jaaroverzicht-${state.year}.csv") }) {
                    Text("Exporteren als CSV (per maand)")
                }
            }
        }
    }
}

@Composable
private fun YearNavigator(year: Int, canGoToNextYear: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "‹",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onPrevious).padding(horizontal = 4.dp, vertical = 2.dp),
        )
        Text(year.toString(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "›",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (canGoToNextYear) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier
                .let { if (canGoToNextYear) it.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onNext) else it }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun StatCard(label: String, title: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(LocalFinancioColors.current.amberSoft)
            .padding(18.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
            Text(value, fontWeight = FontWeight.Bold)
        }
    }
}
