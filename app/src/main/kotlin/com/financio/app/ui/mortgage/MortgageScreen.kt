package com.financio.app.ui.mortgage

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.parseEuroToCents
import com.financio.app.ui.theme.LocalFinancioColors
import com.financio.core.model.Money
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val EXTRA_OPTIONS = listOf(0L, 5_000L, 10_000L, 25_000L, 50_000L)

/** "Hypotheek-overzicht": restschuld, what this month's payment is made of, how long it runs, and what paying extra would save. */
@Composable
fun MortgageScreen(onBackClick: () -> Unit, viewModel: MortgageViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    var updatingBalance by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var editingRate by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (!state.loaded) return
    val debt = state.debt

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
            Text(debt?.name ?: "Hypotheek", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp))
        }
        if (debt == null) {
            Text("Deze hypotheek bestaat niet meer.", modifier = Modifier.padding(20.dp))
            return@Column
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp)) {
            item {
                Card {
                    Text("Restschuld", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(debt.currentBalance.toDisplayString(), fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 2.dp))
                    Text(
                        "${debt.percentagePaidOff}% afgelost van ${debt.principal.toDisplayString()}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Progress(debt.percentagePaidOff)
                    Text(
                        "Restschuld bijwerken",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { updatingBalance = true }.padding(top = 12.dp),
                    )
                }
            }
            item {
                Card {
                    Text("Rentevastperiode", fontWeight = FontWeight.Bold)
                    val until = state.rateFixedUntil
                    val after = state.rateAfterBasisPoints
                    Text(
                        when {
                            until == null -> "Wanneer loopt je rentevastperiode af? Vul het in en de prognose rekent met het nieuwe percentage."
                            after == null -> "Rente vast tot ${monthLabel(YearMonth.from(until))}. Vul de verwachte rente daarna in."
                            state.rateChange == null -> "Rente was vast tot ${monthLabel(YearMonth.from(until))}; dat is voorbij."
                            else -> "Rente vast tot ${monthLabel(YearMonth.from(until))}, daarna ${formatPercent(after)}." +
                                (state.paymentAfterRateChange?.let { " Je maandbedrag wordt dan ongeveer ${it.toDisplayString()}." } ?: "")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(
                        if (until == null) "Instellen" else "Aanpassen",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { editingRate = true }.padding(top = 10.dp),
                    )
                }
            }

            if (state.projection == null) {
                item {
                    Card {
                        Text("Vul het maandbedrag in", fontWeight = FontWeight.Bold)
                        Text(
                            "Zonder maandbedrag (rente + aflossing) kan er geen overzicht gemaakt worden. " +
                                "Pas het aan via Schulden & leningen, of vul een streefdatum in: dan stellen we een maandbedrag voor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            } else {
                val projection = state.projection!!
                val first = state.firstMonth
                if (state.monthlyPayment == null && state.suggestedPayment != null) {
                    item {
                        Card {
                            Text("Voorstel: ${state.suggestedPayment!!.toDisplayString()} per maand", fontWeight = FontWeight.Bold)
                            Text(
                                "Zo ben je precies op je streefdatum klaar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            TextButton(onClick = viewModel::adoptSuggestedPayment) { Text("Dit maandbedrag gebruiken") }
                        }
                    }
                }
                if (first != null) {
                    item {
                        Card {
                            Text("Deze maand", fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Tile("Rente", first.interest, Modifier.weight(1f))
                                Tile("Aflossing", first.principal, Modifier.weight(1f))
                                Tile("Totaal", first.payment, Modifier.weight(1f))
                            }
                            val interestShare = if (first.payment.cents > 0) (first.interest.cents * 100 / first.payment.cents).toInt() else 0
                            Text(
                                "$interestShare% van je betaling gaat naar rente.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                            if (!state.hasRate) {
                                Text(
                                    "Geen rente ingevuld: berekend als renteloos.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LocalFinancioColors.current.onAmberSoft,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
                item {
                    Card {
                        Text("Looptijd", fontWeight = FontWeight.Bold)
                        if (!projection.paysOff) {
                            Text(
                                "Met dit maandbedrag wordt de hypotheek niet afgelost: het dekt de rente niet (of duurt langer dan 50 jaar).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        } else {
                            val months = projection.monthsRemaining
                            Text(
                                "Nog ${durationLabel(months)}",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            projection.payoffMonth?.let { Text("Klaar in ${monthLabel(it)}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            Text(
                                "Nog te betalen rente: ${projection.totalInterest.toDisplayString()}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }

                if (projection.paysOff) {
                    item {
                        Card {
                            Text("Extra aflossen", fontWeight = FontWeight.Bold)
                            Text(
                                "Wat levert het op als je elke maand extra aflost?",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EXTRA_OPTIONS.forEach { cents ->
                                    FilterChip(
                                        selected = state.extraMonthly.cents == cents,
                                        onClick = { viewModel.setExtra(Money(cents)) },
                                        label = { Text(if (cents == 0L) "Geen" else "€ ${cents / 100}") },
                                    )
                                }
                            }
                            state.extraEffect?.let { effect ->
                                Text(
                                    "${durationLabel(effect.monthsSaved)} eerder klaar en ${effect.interestSaved.toDisplayString()} minder rente.",
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                        }
                    }
                }

                if (projection.paysOff) {
                    item {
                        Card {
                            Text("Eenmalig extra aflossen", fontWeight = FontWeight.Bold)
                            Text(
                                "Bijvoorbeeld een bonus of erfenis. Het maandbedrag blijft gelijk, de looptijd wordt korter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ONE_OFF_OPTIONS.forEach { cents ->
                                    FilterChip(
                                        selected = state.oneOffAmount.cents == cents,
                                        onClick = { viewModel.setOneOff(Money(cents), state.oneOffInMonths) },
                                        label = { Text(if (cents == 0L) "Geen" else "€ ${cents / 100}") },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                ONE_OFF_TIMING.forEach { (months, label) ->
                                    FilterChip(
                                        selected = state.oneOffInMonths == months,
                                        onClick = { viewModel.setOneOff(state.oneOffAmount, months) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            state.oneOffEffect?.let { effect ->
                                Text(
                                    "${durationLabel(effect.monthsSaved)} eerder klaar en ${effect.interestSaved.toDisplayString()} minder rente.",
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                        }
                    }
                }

                if (state.years.isNotEmpty()) {
                    item {
                        Card {
                            Text("Per jaar", fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                                HeaderCell("Jaar", Modifier.weight(0.7f))
                                HeaderCell("Rente", Modifier.weight(1f))
                                HeaderCell("Aflossing", Modifier.weight(1f))
                                HeaderCell("Restschuld", Modifier.weight(1.2f))
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 6.dp))
                            state.years.forEach { year ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    Cell(year.year.toString(), Modifier.weight(0.7f), bold = true)
                                    Cell(year.interest.toDisplayString(false), Modifier.weight(1f))
                                    Cell(year.principal.toDisplayString(false), Modifier.weight(1f))
                                    Cell(year.endBalance.toDisplayString(false), Modifier.weight(1.2f))
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "Een indicatie op basis van een vast maandbedrag. Je geldverstrekker blijft leidend: corrigeer de restschuld met \"Restschuld bijwerken\" als je jaaroverzicht anders zegt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (editingRate && debt != null) {
        RatePeriodDialog(
            fixedUntil = state.rateFixedUntil,
            rateAfterBasisPoints = state.rateAfterBasisPoints,
            onDismiss = { editingRate = false },
            onSave = { until, after -> viewModel.setRatePeriod(until, after); editingRate = false },
        )
    }

    if (updatingBalance && debt != null) {
        UpdateBalanceDialog(
            current = debt.currentBalance,
            onDismiss = { updatingBalance = false },
            onSave = { viewModel.setBalance(it); updatingBalance = false },
        )
    }
}

private fun durationLabel(months: Int): String {
    val years = months / 12
    val rest = months % 12
    return when {
        years == 0 -> "$rest ${if (rest == 1) "maand" else "maanden"}"
        rest == 0 -> "$years jaar"
        else -> "$years jaar en $rest ${if (rest == 1) "maand" else "maanden"}"
    }
}

private fun monthLabel(month: YearMonth): String =
    "${month.month.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("nl"))} ${month.year}"

@Composable
private fun Card(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, shape)
            .padding(18.dp),
    ) { content() }
}

@Composable
private fun Tile(label: String, amount: Money, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(amount.toDisplayString(), fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun Progress(percentage: Int) {
    Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(10.dp).clip(RoundedCornerShape(999.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        val fraction = percentage.coerceIn(0, 100) / 100f
        if (fraction > 0f) {
            Box(Modifier.fillMaxWidth(fraction).height(10.dp).clip(RoundedCornerShape(999.dp)).background(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier) =
    Text(text, modifier = modifier, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Cell(text: String, modifier: Modifier, bold: Boolean = false) =
    Text(text, modifier = modifier, fontSize = 13.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)

@Composable
private fun UpdateBalanceDialog(current: Money, onDismiss: () -> Unit, onSave: (Money) -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("${current.cents / 100},${(current.cents % 100).toString().padStart(2, '0')}") }
    val cents = parseEuroToCents(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restschuld bijwerken") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Vul de restschuld in zoals je geldverstrekker die noemt. Het overzicht rekent vanaf dit bedrag verder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    prefix = { Text("€") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = cents != null, onClick = { onSave(Money(cents!!)) }) { Text("Opslaan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

private val ONE_OFF_OPTIONS = listOf(0L, 500_000L, 1_000_000L, 2_500_000L, 5_000_000L)
private val ONE_OFF_TIMING = listOf(0 to "Nu", 6 to "6 mnd", 12 to "1 jaar", 24 to "2 jaar")

private fun formatPercent(basisPoints: Int): String = String.format(Locale("nl"), "%.2f%%", basisPoints / 100.0)

/** "Rente vast tot" as mm-jjjj plus the percentage expected afterwards; leaving both empty clears it. */
@Composable
private fun RatePeriodDialog(fixedUntil: java.time.LocalDate?, rateAfterBasisPoints: Int?, onDismiss: () -> Unit, onSave: (java.time.LocalDate?, Int?) -> Unit) {
    var untilText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(fixedUntil?.let { String.format(Locale.ROOT, "%02d-%d", it.monthValue, it.year) }.orEmpty()) }
    var rateText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(rateAfterBasisPoints?.let { String.format(Locale("nl"), "%.2f", it / 100.0) }.orEmpty()) }
    val until = parseMonthYear(untilText)
    val after = rateText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..25.0 }?.let { Math.round(it * 100).toInt() }
    val clearing = untilText.isBlank() && rateText.isBlank()
    val valid = clearing || (until != null && (rateText.isBlank() || after != null))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rentevastperiode") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = untilText,
                    onValueChange = { untilText = it },
                    singleLine = true,
                    label = { Text("Rente vast tot (mm-jjjj)") },
                    isError = untilText.isNotBlank() && until == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    singleLine = true,
                    label = { Text("Verwachte rente daarna (%)") },
                    suffix = { Text("%") },
                    isError = rateText.isNotBlank() && after == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Text("Laat beide leeg om het te wissen.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { if (clearing) onSave(null, null) else onSave(until, after) }) { Text("Opslaan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

/** "03-2031" or "3-2031" -> the last day of that month (the rate stays fixed through it); anything else is null. */
private fun parseMonthYear(text: String): java.time.LocalDate? {
    val parts = text.trim().split('-', '/')
    if (parts.size != 2) return null
    val month = parts[0].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
    val year = parts[1].toIntOrNull()?.takeIf { it in 2000..2100 } ?: return null
    return YearMonth.of(year, month).atEndOfMonth()
}
