package com.financio.app.ui.vandaag

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Upload
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.Color
import com.financio.core.model.Money
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.CategorySquare
import com.financio.app.ui.common.toShortDisplayString
import com.financio.app.ui.common.toSignedMagnitudeString
import com.financio.app.ui.theme.LocalBudgetStatusColors
import com.financio.app.ui.theme.LocalFinancioColors
import com.financio.core.model.SavedTransactionFilter
import com.financio.core.model.Transaction
import com.financio.core.usecase.BalanceForecastCalculator
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun VandaagScreen(
    onSeeAllClick: () -> Unit,
    onCategorizeClick: () -> Unit,
    onImportClick: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    onTransfersClick: () -> Unit,
    onForecastClick: () -> Unit,
    onOpenSavedFilter: (Long) -> Unit,
    onCategoryClick: (Long) -> Unit,
    viewModel: VandaagViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    if (!state.loaded) return
    var addingTransaction by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var attentionExpanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val restoreOffer by viewModel.restoreOffer.collectAsState()
    val restoreResult by viewModel.restoreResult.collectAsState()
    var confirmRestore by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (confirmRestore) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Back-up terugzetten?") },
            text = { Text("De gegevens uit de back-up van ${restoreOffer ?: ""} worden toegevoegd aan deze lege installatie.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmRestore = false; viewModel.restoreSnapshot() }) { Text("Terugzetten") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmRestore = false }) { Text("Annuleren") } },
        )
    }
    restoreResult?.let { result ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = viewModel::dismissRestoreResult,
            title = { Text(if (result is com.financio.app.backup.ImportResult.Failed) "Terugzetten mislukt" else "Back-up teruggezet") },
            text = {
                Text(
                    when (result) {
                        is com.financio.app.backup.ImportResult.Failed -> result.message
                        is com.financio.app.backup.ImportResult.Success -> "${result.transactionsAdded} transacties en ${result.accountsAdded} rekeningen teruggezet."
                    },
                )
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = viewModel::dismissRestoreResult) { Text("OK") } },
        )
    }
    if (addingTransaction) com.financio.app.ui.common.AddTransactionSheet(onDismiss = { addingTransaction = false })

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        item { Header(state.mostRecentTransactionDate, state.dataIsStale, onImportClick, onAddClick = { addingTransaction = true }) }
        item { com.financio.app.ui.common.AccountGroupChips() }
        item {
            if (state.mostRecentTransactionDate == null) {
                FirstRunCard(onImportClick = onImportClick, onAddClick = { addingTransaction = true }, restoreDate = restoreOffer, onRestoreClick = { confirmRestore = true })
            } else if (state.safeToSpend != null) {
                SafeToSpendHero(state.safeToSpend!!, showCentsEnabled = state.showCentsEnabled, balance = state.balance, commitments = state.subscriptionMonthlyTotal, forecast = state.forecast)
            } else {
                MissingBalanceNotice(onImportClick)
            }
        }
        val attention = buildList<@Composable () -> Unit> {
            if (state.dataIsStale && state.mostRecentTransactionDate != null) add { StaleCard(state.mostRecentTransactionDate!!, onImportClick) }
            state.transferSuggestions?.let { suggestions ->
                add {
                    TransferSuggestionCard(
                        suggestions,
                        onConfirm = viewModel::confirmSureTransfers,
                        onReview = onTransfersClick,
                        onDismiss = viewModel::dismissTransferSuggestions,
                    )
                }
            }
            state.chargeAlerts.forEach { item ->
                add { ChargeAlertCard(item, state.showCentsEnabled, onOpen = { onOpenDetail(item.alert.transaction.id) }, onDismiss = { viewModel.dismissUnusual(item.alert.transaction.id) }) }
            }
            state.unusualTransactions.forEach { item ->
                add { UnusualCard(item, state.showCentsEnabled, onOpen = { onOpenDetail(item.transaction.id) }, onDismiss = { viewModel.dismissUnusual(item.transaction.id) }) }
            }
            if (state.uncategorizedCount > 0) add { TaskCard(state.uncategorizedCount, state.uncategorizedGroupCount, onCategorizeClick) }
        }
        // At most three "let op" cards at once, most urgent first - the rest sits behind one tap.
        val shownAttention = if (attentionExpanded) attention else attention.take(3)
        items(shownAttention.size) { index -> shownAttention[index]() }
        if (attention.size > shownAttention.size) {
            item {
                com.financio.app.ui.common.ActionText("Nog ${attention.size - shownAttention.size} meldingen tonen", { attentionExpanded = true }, MaterialTheme.colorScheme.primary)
            }
        }
        if (state.pinnedFilters.isNotEmpty()) {
            item { PinnedFiltersRow(state.pinnedFilters, onOpenSavedFilter) }
        }
        item { WeekCard(state.weekDailySpend, state.weekTotalCents, state.previousWeekTotalCents, state.showCentsEnabled) }
        if (state.attentionBudgets.isNotEmpty()) {
            item { SectionTitle("Let op", "Alle budgetten", onSeeAllClick) }
            items(state.attentionBudgets) { budget -> AttentionBudgetCard(budget) }
        }
        if (state.upcomingSubscriptions.isNotEmpty()) {
            item { SectionTitle("Binnenkort af te schrijven", null, {}) }
            item { UpcomingCard(state.upcomingSubscriptions, state.showCentsEnabled) }
        }
        state.emergencyBuffer?.let { buffer ->
            item { BufferCard(buffer, state.showCentsEnabled, onTargetChange = viewModel::setBufferTargetMonths) }
        }
        if (state.bufferAvailable != null) {
            item { ForecastEntry(onClick = onForecastClick) }
        }
        if (state.categorySpikes.isNotEmpty()) {
            item { SectionTitle("Opvallend hoog", null, {}) }
            items(state.categorySpikes) { spike -> SpikeCard(spike, state.showCentsEnabled) { onCategoryClick(spike.categoryId) } }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Header(mostRecentDate: LocalDate?, isStale: Boolean, onImportClick: () -> Unit, onAddClick: () -> Unit) {
    val today = LocalDate.now()
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Vandaag", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Text(
                today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("nl")).replaceFirstChar { it.uppercase() } +
                    " " + today.dayOfMonth + " " + today.month.getDisplayName(TextStyle.FULL, Locale("nl")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ImportButton(onClick = onImportClick)
            AddButton(onClick = onAddClick)
        }
    }
}

@Composable
private fun AddButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primary)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Add, contentDescription = "Transactie toevoegen", tint = MaterialTheme.colorScheme.onPrimary)
    }
}

/** Amberkleurige waarschuwing zodra de laatste transactie meer dan een week oud is. */
@Composable
private fun StaleCard(mostRecent: LocalDate, onImportClick: () -> Unit) {
    val days = java.time.temporal.ChronoUnit.DAYS.between(mostRecent, LocalDate.now())
    val colors = LocalFinancioColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.amberSoft)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onImportClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(colors.amber), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text("Je data loopt $days dagen achter", fontWeight = FontWeight.ExtraBold, color = colors.onAmberSoft)
            Text("Laatste transactie: ${mostRecent.toShortDisplayString()}", fontSize = 12.sp, color = colors.onAmberSoft)
        }
        Text("Importeren", fontWeight = FontWeight.ExtraBold, color = colors.onAmberSoft)
    }
}

@Composable
private fun SectionTitle(title: String, action: String?, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        if (action != null) {
            com.financio.app.ui.common.ActionText(action, onAction, MaterialTheme.colorScheme.primary, FontWeight.ExtraBold)
        }
    }
}

/** "Deze week": totaal, verschil met vorige week en een staafje per dag. */
@Composable
private fun WeekCard(daily: List<Long>, totalCents: Long, previousCents: Long, showCents: Boolean) {
    val colors = LocalFinancioColors.current
    val maxCents = (daily.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val diff = totalCents - previousCents
    val dayLetters = listOf("ma", "di", "wo", "do", "vr", "za", "zo")
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
            .padding(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("DEZE WEEK", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = colors.inkFaint)
                Text(Money(totalCents).toDisplayString(showCents), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp))
            }
            if (previousCents > 0) {
                val less = diff <= 0
                Text(
                    (if (less) "${Money(-diff).toDisplayString(showCents)} minder" else "${Money(diff).toDisplayString(showCents)} meer") + " dan vorige week",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (less) colors.onAccentSoft else colors.onAmberSoft,
                    modifier = Modifier
                        .widthIn(max = 150.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (less) colors.accentSoft else colors.amberSoft)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp).clearAndSetSemantics {
                contentDescription = "Uitgaven deze week per dag: " + daily.mapIndexed { index, cents -> "${dayLetters.getOrElse(index) { "" }} ${Money(cents).toDisplayString(showCents)}" }.joinToString(", ")
            },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            daily.forEachIndexed { index, cents ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((8 + 72 * cents.toFloat() / maxCents).dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (cents == maxCents && cents > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                    )
                    Text(dayLetters.getOrElse(index) { "" }, fontSize = 12.sp, color = colors.inkSoft, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun AttentionBudgetCard(budget: BudgetAttention) {
    val colors = LocalFinancioColors.current
    val over = budget.spentCents > budget.limitCents
    val barColor = if (over) colors.rose else colors.amber
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategorySquare(budget.categoryName, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(budget.categoryName, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${Money(budget.spentCents).toDisplayString(false)} van ${Money(budget.limitCents).toDisplayString(false)}",
                    fontSize = 13.sp,
                    color = colors.inkSoft,
                )
            }
            Text(
                if (over) "${Money(budget.spentCents - budget.limitCents).toDisplayString(false)} over" else "${budget.percent}% gebruikt",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (over) colors.onRoseSoft else colors.onAmberSoft,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (over) colors.roseSoft else colors.amberSoft)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(8.dp).clip(RoundedCornerShape(50)).background(colors.surfaceAlt)) {
            Box(Modifier.fillMaxWidth(budget.percent.coerceIn(0, 100) / 100f).height(8.dp).clip(RoundedCornerShape(50)).background(barColor))
        }
    }
}

@Composable
private fun UpcomingCard(items: List<com.financio.core.usecase.DetectedSubscription>, showCents: Boolean) {
    val colors = LocalFinancioColors.current
    val today = LocalDate.now()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp)),
    ) {
        items.forEachIndexed { index, sub ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, sub.estimatedNextDate)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategorySquare("Abonnementen", size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(sub.counterpartyName, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        (if (days <= 0L) "Vandaag" else "Over $days dag" + if (days == 1L) "" else "en") + " · " + sub.estimatedNextDate.toShortDisplayString(),
                        fontSize = 13.sp,
                        color = colors.inkSoft,
                    )
                }
                Text(Money(kotlin.math.abs(sub.averageAmount.cents)).toDisplayString(showCents), fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun ImportButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(14.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Upload, contentDescription = "Importeren")
    }
}

/** Transacties' pinned saved filters as quick-access chips - each tap deep-links straight into Transacties with that filter already applied (see FinancioNavHost's `filterId` nav arg). */
@Composable
private fun PinnedFiltersRow(filters: List<SavedTransactionFilter>, onOpenSavedFilter: (Long) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(filters, key = { it.id }) { filter ->
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(999.dp))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { onOpenSavedFilter(filter.id) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(filter.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SafeToSpendHero(
    result: com.financio.core.usecase.SafeToSpendCalculator.Result,
    showCentsEnabled: Boolean,
    balance: Money?,
    commitments: Money,
    forecast: BalanceForecastCalculator.Result?,
) {
    val nextMonthFirst = LocalDate.now().plusMonths(1).withDayOfMonth(1)
    val onHero = MaterialTheme.colorScheme.onPrimary
    val amountText = result.safeToSpendTotal.toDisplayString(showCentsEnabled)
    val commaIndex = amountText.lastIndexOf(',')
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(22.dp),
    ) {
        Text(
            "VRIJ TE BESTEDEN",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp,
            color = LocalFinancioColors.current.highlight,
        )
        Text(
            if (commaIndex > 0) {
                buildAnnotatedString {
                    append(amountText.substring(0, commaIndex))
                    withStyle(SpanStyle(fontSize = 28.sp, color = onHero.copy(alpha = 0.65f))) { append(amountText.substring(commaIndex)) }
                }
            } else {
                buildAnnotatedString { append(amountText) }
            },
            fontSize = 52.sp,
            fontWeight = FontWeight.ExtraBold,
            color = onHero,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            "Tot ${nextMonthFirst.dayOfMonth} ${nextMonthFirst.month.getDisplayName(TextStyle.FULL, Locale("nl"))} · nog ${result.daysRemaining} dagen · ${result.safeToSpendPerDay.toDisplayString(showCentsEnabled)} per dag",
            style = MaterialTheme.typography.bodyMedium,
            color = onHero.copy(alpha = 0.85f),
            modifier = Modifier.padding(top = 6.dp),
        )
        if (result.expectedIncome.cents > 0) {
            Text(
                "Inclusief ${result.expectedIncome.toDisplayString(showCentsEnabled)} verwacht inkomen dat nog moet binnenkomen",
                style = MaterialTheme.typography.bodySmall,
                color = onHero.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (forecast != null && forecast.points.size > 1) {
            val bars = sampledForecastBars(forecast.points, 12)
            val maxBalance = bars.maxOf { it.balance.cents }.coerceAtLeast(1L)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp).height(56.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                bars.forEachIndexed { index, point ->
                    val fraction = (point.balance.cents.coerceAtLeast(0L).toFloat() / maxBalance).coerceIn(0.06f, 1f)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(fraction)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (index == 0) LocalFinancioColors.current.highlight else onHero.copy(alpha = 0.35f)),
                    )
                }
            }
            forecast.tightDate?.let { date ->
                Text(
                    "Wordt krap rond ${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.SHORT, Locale("nl")).replace(".", "")}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = LocalFinancioColors.current.highlight,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeroTile("Saldo nu", balance?.toDisplayString(showCentsEnabled) ?: "–", Modifier.weight(1f))
            HeroTile("Vaste lasten te gaan", commitments.toDisplayString(showCentsEnabled), Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroTile(label: String, value: String, modifier: Modifier = Modifier) {
    val onHero = MaterialTheme.colorScheme.onPrimary
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(onHero.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, fontSize = 12.sp, color = onHero.copy(alpha = 0.8f))
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = onHero, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun MissingBalanceNotice(onImportClick: () -> Unit) {
    Column(Modifier.padding(bottom = 20.dp)) {
        Text(
            "Vrij te besteden kan nog niet berekend worden",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Saldo van je betaalrekening ontbreekt — importeer een export met een saldokolom.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        Text(
            "Importeren →",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onImportClick),
        )
    }
}

/** Only shown while there's actually something to do - the redesign's "één taak per scherm" rule dropped the second "vaste lasten" tile that used to sit next to this. Herontwerp fase 1: het ene "doe dit nu"-moment krijgt de limoenkleur. */
@Composable
private fun TaskCard(uncategorizedCount: Int, groupCount: Int, onClick: () -> Unit) {
    val minutes = ((groupCount * 7 + 59) / 60).coerceAtLeast(1)
    val tokens = LocalFinancioColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(tokens.highlight)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(tokens.onHighlight), contentAlignment = Alignment.Center) {
                Text(uncategorizedCount.toString(), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = tokens.highlight)
            }
            Column(Modifier.weight(1f)) {
                Text("Transacties zonder categorie", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = tokens.onHighlight)
                Text(
                    "Duurt ongeveer $minutes minu${if (minutes == 1) "ut" else "ten"} · $groupCount groep${if (groupCount == 1) "" else "en"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.onHighlight,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(tokens.onHighlight)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
                .padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Speel categoriseren →", fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
    }
}

@Composable
private fun ForecastCard(forecast: BalanceForecastCalculator.Result) {
    val endOfMonthLabel = LocalDate.now().month.getDisplayName(TextStyle.FULL, Locale("nl"))
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(16.dp))
            .padding(18.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Verwacht eind $endOfMonthLabel", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(forecast.points.last().balance.toDisplayString(), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        ForecastChart(
            forecast,
            modifier = Modifier.fillMaxWidth().height(96.dp).padding(top = 16.dp).clearAndSetSemantics {
                contentDescription = "Verwacht saldo tot einde van de maand: nu ${forecast.points.first().balance.toDisplayString()}, einde ${forecast.points.last().balance.toDisplayString()}" +
                    (forecast.tightDate?.let { ", rond ${it.toShortDisplayString()} sta je op nul" } ?: "")
            },
        )
        forecast.tightDate?.let { tightDate ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(top = 14.dp))
            Row(
                modifier = Modifier.padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(
                    Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(LocalBudgetStatusColors.current.warning),
                )
                Text(
                    "Wordt krap rond ${tightDate.toShortDisplayString()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

/**
 * Buckets [BalanceForecastCalculator.Result.points] down to at most [maxBars] bars for the
 * 96dp-tall chart. The real design shows a few realized days before "vandaag" too, but the
 * calculator only ever projects forward from today - there's no historical-balance series to
 * draw bars from, so this shows "vandaag" as the first bar rather than fabricating history.
 */
private fun sampledForecastBars(points: List<BalanceForecastCalculator.ForecastPoint>, maxBars: Int): List<BalanceForecastCalculator.ForecastPoint> {
    if (points.size <= maxBars) return points
    val today = points.first()
    val rest = points.drop(1)
    val bucketCount = maxBars - 1
    val step = rest.size.toDouble() / bucketCount
    val sampled = (1..bucketCount).map { i -> rest[((i * step).toInt() - 1).coerceIn(0, rest.size - 1)] }
    return listOf(today) + sampled
}

@Composable
private fun ForecastChart(forecast: BalanceForecastCalculator.Result, modifier: Modifier = Modifier) {
    val bars = sampledForecastBars(forecast.points, maxBars = 8)
    if (bars.size < 2) return
    val realizedColor = MaterialTheme.colorScheme.primary
    val projectedColor = MaterialTheme.colorScheme.outlineVariant
    val dashedColor = LocalBudgetStatusColors.current.warning
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    val minValue = bars.minOf { it.balance.cents }.coerceAtMost(0L)
    val maxValue = bars.maxOf { it.balance.cents }.coerceAtLeast(minValue + 1)

    Canvas(modifier) {
        val labelHeight = 16.dp.toPx()
        val chartHeight = size.height - labelHeight
        val gap = 3.dp.toPx()
        val barWidth = (size.width - gap * (bars.size - 1)) / bars.size
        val cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())

        bars.forEachIndexed { index, point ->
            val fraction = ((point.balance.cents - minValue).toFloat() / (maxValue - minValue).toFloat()).coerceIn(0.04f, 1f)
            val barHeight = chartHeight * fraction
            val left = index * (barWidth + gap)
            val top = chartHeight - barHeight

            drawRoundRect(
                color = if (point.isProjected) projectedColor else realizedColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = cornerRadius,
            )
            if (point.isProjected) {
                drawLine(
                    dashedColor,
                    Offset(left, top),
                    Offset(left + barWidth, top),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)),
                )
            }
        }

        val labelPaint = android.graphics.Paint().apply {
            color = labelColor.toArgb()
            textSize = 12.sp.toPx()
        }
        labelPaint.textAlign = android.graphics.Paint.Align.LEFT
        drawContext.canvas.nativeCanvas.drawText("vandaag", 0f, size.height, labelPaint)
        labelPaint.textAlign = android.graphics.Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(bars.last().date.toShortDisplayString(), size.width, size.height, labelPaint)
    }
}

@Composable
private fun WeekRow(transaction: Transaction, categoryName: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategorySquare(categoryName, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(transaction.counterpartyName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                "${categoryName ?: "Nog te categoriseren"} · ${transaction.date.toShortDisplayString()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val isIncome = transaction.amount.cents > 0
        Text(
            transaction.amount.toSignedMagnitudeString(),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isIncome) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isIncome) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** "Boodschappen is opvallend hoog" - the amount above normal plus the same why-reason as Inzicht's "Waarom hoger?" card; tapping opens that category in Inzicht. */
@Composable
private fun SpikeCard(spike: com.financio.core.usecase.CategorySpike, showCents: Boolean, onClick: () -> Unit) {
    val colors = LocalFinancioColors.current
    fun euro(cents: Long) = Money(cents).toDisplayString(showCents)
    val driverLine = spike.topDriver?.let { driver ->
        if (driver.isNew) "Vooral een nieuwe uitgave bij ${driver.counterpartyName}: ${euro(driver.centsNow)}."
        else "Vooral ${driver.counterpartyName}: ${euro(driver.deltaCents)} meer dan vorige maand."
    }
    val effectLine = when (com.financio.core.usecase.SpendingSpikeAnalyzer.mainEffect(spike)) {
        "VOLUME" -> "${spike.countNow} aankopen tegen ${spike.countBefore} vorige maand."
        else -> "Gemiddeld ${euro(spike.averageNowCents)} per aankoop, was ${euro(spike.averageBeforeCents)}."
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.amberSoft)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategorySquare(spike.categoryName, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(spike.categoryName, fontWeight = FontWeight.ExtraBold, color = colors.onAmberSoft)
                Text("${euro(spike.spentCents)} deze maand", fontSize = 13.sp, color = colors.onAmberSoft)
            }
            Text(
                "+${euro(spike.extraCents)}",
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.onAmberSoft,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.55f)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Text(
            listOfNotNull(driverLine, effectLine).joinToString(" "),
            fontSize = 13.sp,
            color = colors.onAmberSoft,
            modifier = Modifier.padding(top = 10.dp),
        )
        Text("Bekijk in Inzicht →", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.onAmberSoft, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun TransferSuggestionCard(suggestions: TransferSuggestionSummary, onConfirm: () -> Unit, onReview: () -> Unit, onDismiss: () -> Unit) {
    val total = suggestions.sureCount + suggestions.unsureCount
    com.financio.app.ui.common.AttentionCard(
        title = "OVERBOEKINGEN",
        tone = com.financio.app.ui.common.AttentionTone.AMBER,
        actions = buildList {
            if (suggestions.sureCount > 0) add("Bevestig ${suggestions.sureCount} zekere" to onConfirm)
            add("Bekijk" to onReview)
            add("Niet nu" to onDismiss)
        },
    ) { textColor ->
        Text(
            if (total == 1) "1 mogelijke overboeking tussen je eigen rekeningen" else "$total mogelijke overboekingen tussen je eigen rekeningen",
            fontWeight = FontWeight.ExtraBold,
            color = textColor,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            when {
                suggestions.sureCount > 0 && suggestions.unsureCount > 0 -> "${suggestions.sureCount} zeker (de bank noemt je eigen rekening), ${suggestions.unsureCount} om even na te kijken. Overboekingen tellen niet mee als uitgave."
                suggestions.sureCount > 0 -> "De bank noemt je eigen rekening. Overboekingen tellen niet mee als uitgave."
                else -> "Een bedrag gaat van de ene rekening af en komt op de andere binnen. Kijk even of het klopt."
            },
            fontSize = 13.sp,
            color = textColor,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Opens the 90-day cashflow forecast. */
@Composable
private fun ForecastEntry(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(20.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Prognose", fontWeight = FontWeight.ExtraBold)
            Text("Hoe staat je saldo er over 30, 60 of 90 dagen voor?", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val BUFFER_TARGETS = listOf(1, 2, 3, 4, 6, 12)

/** "Noodbuffer": how many months of vaste lasten the money on your accounts covers, against a target you can change with a tap. */
@Composable
private fun BufferCard(buffer: com.financio.core.usecase.EmergencyBuffer.Status, showCents: Boolean, onTargetChange: (Int) -> Unit) {
    val colors = LocalFinancioColors.current
    val barColor = when (buffer.level) {
        com.financio.core.usecase.EmergencyBuffer.Level.GOOD -> MaterialTheme.colorScheme.primary
        com.financio.core.usecase.EmergencyBuffer.Level.BUILDING -> colors.onAmberSoft
        else -> MaterialTheme.colorScheme.error
    }
    fun euro(money: Money) = money.toDisplayString(showCents)
    val months = buffer.monthsCovered ?: 0.0
    val monthsText = if (months == months.toLong().toDouble()) months.toLong().toString() else months.toString().replace('.', ',')
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
            .padding(18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Noodbuffer", fontWeight = FontWeight.ExtraBold)
            Text(
                "Doel ${buffer.targetMonths} ${if (buffer.targetMonths == 1) "maand" else "maanden"} ▾",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) {
                    val next = BUFFER_TARGETS.firstOrNull { it > buffer.targetMonths } ?: BUFFER_TARGETS.first()
                    onTargetChange(next)
                },
            )
        }
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 8.dp)) {
            Text(monthsText, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text(" maanden vaste lasten gedekt", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
        }
        Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(10.dp).clip(RoundedCornerShape(999.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (buffer.progress > 0f) {
                Box(Modifier.fillMaxWidth(buffer.progress).height(10.dp).clip(RoundedCornerShape(999.dp)).background(barColor))
            }
        }
        Text(
            "${euro(buffer.available)} beschikbaar · ${euro(buffer.monthlyFixedCosts)} vaste lasten per maand",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
        if (buffer.shortfall.cents > 0) {
            Text("Nog ${euro(buffer.shortfall)} tot je doel.", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
        } else {
            Text("Doel gehaald.", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun UnusualCard(item: UnusualItem, showCents: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val transaction = item.transaction
    com.financio.app.ui.common.AttentionCard(
        title = "ONGEBRUIKELIJKE TRANSACTIE",
        tone = com.financio.app.ui.common.AttentionTone.ROSE,
        onClick = onOpen,
        actions = listOf("Bekijk" to onOpen, "Klopt, verberg" to onDismiss),
    ) { textColor ->
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(transaction.counterpartyName, fontWeight = FontWeight.ExtraBold, color = textColor, modifier = Modifier.weight(1f))
            Text(Money(kotlin.math.abs(transaction.amount.cents)).toDisplayString(showCents), fontWeight = FontWeight.ExtraBold, color = textColor)
        }
        Text(
            "${transaction.date.toShortDisplayString()} · ongeveer ${"%.1f".format(java.util.Locale.forLanguageTag("nl"), item.timesAverage)}× je gebruikelijke " +
                "${Money(item.averageCents).toDisplayString(showCents)} bij deze tegenpartij.",
            fontSize = 13.sp,
            color = textColor,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ChargeAlertCard(item: ChargeAlertItem, showCents: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val transaction = item.alert.transaction
    val amount = Money(kotlin.math.abs(transaction.amount.cents)).toDisplayString(showCents)
    val (title, body) = when (val alert = item.alert) {
        is com.financio.core.usecase.ChargeAlerts.Duplicate ->
            "DUBBELE AFSCHRIJVING?" to "${transaction.counterpartyName} schreef $amount af op ${alert.earlier.date.toShortDisplayString()} en nog eens op ${transaction.date.toShortDisplayString()}."
        is com.financio.core.usecase.ChargeAlerts.PriceIncrease ->
            "PRIJSVERHOGING" to "${transaction.counterpartyName} kostte ${alert.previous.toDisplayString(showCents)} per maand en nu $amount (${transaction.date.toShortDisplayString()})."
    }
    com.financio.app.ui.common.AttentionCard(
        title = title,
        tone = com.financio.app.ui.common.AttentionTone.ROSE,
        onClick = onOpen,
        actions = listOf("Bekijk" to onOpen, "Klopt, verberg" to onDismiss),
    ) { textColor ->
        Text(body, fontSize = 14.sp, color = textColor, modifier = Modifier.padding(top = 6.dp))
    }
}

/** First run: no transactions yet, so the one thing to do is the first import. */
@Composable
private fun FirstRunCard(onImportClick: () -> Unit, onAddClick: () -> Unit, restoreDate: java.time.LocalDate?, onRestoreClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(28.dp))
            .padding(22.dp),
    ) {
        Text("Welkom bij Financio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        Text("In drie stappen heb je overzicht:", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        listOf(
            "1  Importeer een CSV- of MT940-bestand uit Mijn ING",
            "2  Geef de rekening een naam en kies privé, gezamenlijk of zakelijk",
            "3  Categoriseer de eerste tegenpartijen, daarna doet Financio de rest",
        ).forEach { step -> Text(step, modifier = Modifier.padding(top = 10.dp)) }
        androidx.compose.material3.Button(onClick = onImportClick, modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) { Text("Importeer je eerste bestand") }
        com.financio.app.ui.common.ActionText("Of voeg zelf een transactie toe", onAddClick, MaterialTheme.colorScheme.primary)
        if (restoreDate != null) {
            com.financio.app.ui.common.ActionText("Back-up van $restoreDate terugzetten", onRestoreClick, MaterialTheme.colorScheme.primary)
        }
    }
}
