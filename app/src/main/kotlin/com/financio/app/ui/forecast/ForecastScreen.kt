package com.financio.app.ui.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.parseEuroToCents
import com.financio.app.ui.common.toShortDisplayString
import com.financio.core.model.Money
import com.financio.core.usecase.RecurringIncome
import java.util.Locale

private val HORIZONS = listOf(30, 60, 90)

@Composable
fun ForecastScreen(onBackClick: () -> Unit, viewModel: ForecastViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    var editing by remember { mutableStateOf<RecurringIncome?>(null) }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBackClick) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
                Text("Prognose", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            if (!state.loaded) return@Scaffold
            val result = state.result
            if (result == null || state.startBalance == null) {
                Text(
                    "Er is nog geen saldo bekend om vanaf te rekenen. Importeer een bestand met saldo, of vul bij Rekeningen een saldo in.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
                return@Scaffold
            }
            fun euro(money: Money) = money.toDisplayString(state.showCents)

            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        HORIZONS.forEach { days ->
                            FilterChip(selected = state.horizonDays == days, onClick = { viewModel.setHorizon(days) }, label = { Text("$days dagen") })
                        }
                    }
                }
                item {
                    val negative = result.firstNegative
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp)).padding(18.dp)) {
                        Text(
                            if (negative != null) "Rond ${negative.toShortDisplayString()} sta je onder nul" else "Je blijft boven nul",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (negative != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Laagste punt: ${euro(result.lowest.balance)} op ${result.lowest.date.toShortDisplayString()}. Over ${state.horizonDays} dagen: ${euro(result.endBalance)}.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        BalanceChart(result.points.map { it.balance.cents }, Modifier.fillMaxWidth().padding(top = 14.dp).height(140.dp))
                        Text(
                            "Start: ${euro(state.startBalance!!)} (privé en gezamenlijk, zonder zakelijk)",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                item {
                    Text(
                        "Gerekend met je vaste lasten (${euro(state.fixedCostsPerMonth)} per maand), het verwachte inkomen hieronder en gemiddeld ${euro(result.dailyVariableSpend)} per dag aan de rest, gemeten over de laatste 60 dagen. Een eenmalige rekening of een maand zonder salaris zit er niet in.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                    )
                }
                item { SectionLabel("Verwacht inkomen") }
                if (state.incomes.isEmpty()) {
                    item { Text("Geen terugkerend inkomen herkend. Het wordt zichtbaar zodra dezelfde afzender minstens een paar keer een vergelijkbaar bedrag stort.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
                } else {
                    items(state.incomes.size) { index ->
                        val income = state.incomes[index]
                        Row(
                            Modifier.fillMaxWidth().clickable { editing = income }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(income.counterpartyName, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Volgende rond ${income.estimatedNextDate.toShortDisplayString()}" + if (income.counterpartyName in state.overriddenIncomeNames) " · bedrag aangepast" else "",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("+ ${euro(income.averageAmount)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            IconButton(onClick = { viewModel.dismissIncome(income.counterpartyName) }) { Icon(Icons.Filled.Close, contentDescription = "Dit is geen inkomen") }
                        }
                    }
                }
                item { SectionLabel("Komende posten") }
                val events = result.events.take(12)
                if (events.isEmpty()) {
                    item { Text("Geen vaste posten in deze periode.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
                } else {
                    items(events.size) { index ->
                        val event = events[index]
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(event.date.toShortDisplayString(), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
                            Text(event.label, modifier = Modifier.weight(1f))
                            val positive = event.amount.cents > 0
                            Text(
                                (if (positive) "+ " else "− ") + euro(Money(kotlin.math.abs(event.amount.cents))),
                                fontWeight = FontWeight.SemiBold,
                                color = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
    }

    editing?.let { income ->
        EditIncomeDialog(
            income = income,
            isOverridden = income.counterpartyName in state.overriddenIncomeNames,
            onSave = { cents -> viewModel.setIncomeAmount(income.counterpartyName, cents); editing = null },
            onReset = { viewModel.setIncomeAmount(income.counterpartyName, null); editing = null },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

/** A plain line chart of the day-by-day balance with a dashed zero line when the balance crosses it. */
@Composable
private fun BalanceChart(values: List<Long>, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val zero = MaterialTheme.colorScheme.error
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val min = minOf(values.min(), 0L).toFloat()
        val max = maxOf(values.max(), 0L).toFloat()
        val span = (max - min).coerceAtLeast(1f)
        fun y(value: Long) = size.height - ((value - min) / span) * size.height
        fun x(index: Int) = size.width * index / (values.size - 1)
        if (min < 0f) {
            drawLine(zero, Offset(0f, y(0)), Offset(size.width, y(0)), strokeWidth = 2f)
        }
        val path = Path()
        values.forEachIndexed { index, value -> if (index == 0) path.moveTo(x(index), y(value)) else path.lineTo(x(index), y(value)) }
        drawPath(path, line, style = Stroke(width = 5f))
    }
}

@Composable
private fun EditIncomeDialog(income: RecurringIncome, isOverridden: Boolean, onSave: (Long) -> Unit, onReset: () -> Unit, onDismiss: () -> Unit) {
    var text by remember(income.counterpartyName) { mutableStateOf(String.format(Locale("nl"), "%.2f", income.averageAmount.cents / 100.0)) }
    val cents = parseEuroToCents(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(income.counterpartyName) },
        text = {
            Column {
                Text("Bedrag per storting", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, prefix = { Text("€ ") }, isError = cents == null || cents <= 0, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                if (isOverridden) {
                    Text("Terug naar automatisch", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp).clickable(onClick = onReset))
                }
            }
        },
        confirmButton = { TextButton(enabled = cents != null && cents > 0, onClick = { onSave(cents!!) }) { Text("Opslaan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}
