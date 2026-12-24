package com.financio.app.ui.meer

import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.toShortDisplayString
import com.financio.app.ui.theme.CategoryColors
import com.financio.app.ui.theme.LocalFinancioColors
import com.financio.core.model.Money
import java.time.LocalDate

/**
 * The "uit de kelder" hub — everything that used to be four taps deep in Instellingen, now one
 * screen away with its own live summary per row so most of the time a tap isn't even needed.
 */
@Composable
fun MeerScreen(
    onSubscriptionsClick: () -> Unit,
    onBudgetsClick: () -> Unit,
    onAccountsClick: () -> Unit,
    onManageCategoriesClick: () -> Unit,
    onMerchantManagementClick: () -> Unit,
    onNetWorthClick: () -> Unit,
    onYearReviewClick: () -> Unit,
    onDebtsClick: () -> Unit,
    onImportHistoryClick: () -> Unit,
    onImportClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onCleanupWizardClick: () -> Unit,
    onForecastClick: () -> Unit,
    onHouseholdClick: () -> Unit,
    viewModel: MeerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        item {
            Text(
                "Meer",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 20.dp, bottom = 16.dp),
            )
        }
        item { ImportCard(state.mostRecentTransactionDate, onImportClick) }

        item { SectionLabel("INRICHTING") }
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BeheerTile(
                    title = "Categorieën & regels",
                    summary = "${state.categoryCount} · ${state.ruleCount} regels",
                    icon = Icons.Filled.LocalOffer,
                    base = CategoryColors.groceries,
                    onClick = onManageCategoriesClick,
                    modifier = Modifier.weight(1f),
                )
                BeheerTile(
                    title = "Winkels & tegenpartijen",
                    summary = "${state.merchantNameCount} namen",
                    icon = Icons.Filled.Storefront,
                    base = CategoryColors.transport,
                    onClick = onMerchantManagementClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BeheerTile(
                    title = "Vaste lasten",
                    summary = subscriptionsSummary(state),
                    icon = Icons.Filled.Repeat,
                    base = CategoryColors.subscriptions,
                    onClick = onSubscriptionsClick,
                    modifier = Modifier.weight(1f),
                )
                BeheerTile(
                    title = "Rekeningen",
                    summary = accountsSummary(state),
                    icon = Icons.Filled.AccountBalanceWallet,
                    base = Color(0xFFEA580C),
                    onClick = onAccountsClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item { SectionLabel("TERUGBLIK", topPadding = 0.dp) }
        item {
            ListGroup(
                rows = listOf(
                    { TerugblikRow(Icons.Filled.PieChart, CategoryColors.leisure, "Budgetten", null, onBudgetsClick, chip = if (state.overBudgetCount > 0) "${state.overBudgetCount} over" else null) },
                    { TerugblikRow(Icons.Filled.Timeline, CategoryColors.income, "Prognose", "90 dagen", onForecastClick) },
                    { TerugblikRow(Icons.Filled.TrendingUp, CategoryColors.travel, "Vermogen", state.accountsTotalBalance.roundedEuroString(), onNetWorthClick) },
                    { TerugblikRow(Icons.Filled.CalendarMonth, CategoryColors.savings, "Jaaroverzicht", LocalDate.now().year.toString(), onYearReviewClick) },
                    { TerugblikRow(Icons.Filled.Groups, CategoryColors.gifts, "Huishouden", null, onHouseholdClick) },
                    { TerugblikRow(Icons.Filled.CreditCard, CategoryColors.health, "Schulden & leningen", debtsSummary(state), onDebtsClick) },
                    { TerugblikRow(Icons.Filled.History, CategoryColors.transport, "Importgeschiedenis", null, onImportHistoryClick) },
                ),
            )
        }

        item { CleanupCard(onCleanupWizardClick) }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onSettingsClick)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBox(Icons.Filled.Tune, LocalFinancioColors.current.surfaceAlt, LocalFinancioColors.current.ink)
                Column(Modifier.weight(1f)) {
                    Text("Instellingen", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold)
                    Text("Weergave, vergrendeling, meldingen, back-up", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Chevron()
            }
        }
    }
}

private fun freshnessCaption(mostRecentDate: LocalDate?): String =
    if (mostRecentDate == null) "Nog geen bestand geïmporteerd" else "CSV of MT940 van ING. Laatste import: ${mostRecentDate.toShortDisplayString()}"

private fun subscriptionsSummary(state: MeerUiState): String =
    if (state.subscriptionCount > 0) {
        "${state.subscriptionCount} · ${state.subscriptionMonthlyTotal.toDisplayString()} p/m"
    } else {
        "Nog niets herkend"
    }

private fun accountsSummary(state: MeerUiState): String =
    if (state.accountCount > 0) "${state.accountCount} · ${state.accountsTotalBalance.toDisplayString()}" else "Nog geen rekeningen"

private fun debtsSummary(state: MeerUiState): String? =
    if (state.openDebtCount > 0) "${state.openDebtCount} openstaand" else null

/** "€8.412" - truncated to whole euros, deliberately distinct from Rekeningen's own exact-to-the-cent total right above it on the same screen. */
private fun Money.roundedEuroString(): String {
    val whole = cents / 100
    val formatted = kotlin.math.abs(whole).toString().reversed().chunked(3).joinToString(".").reversed()
    return if (whole < 0) "-€$formatted" else "€$formatted"
}

@Composable
private fun SectionLabel(text: String, topPadding: Dp = 8.dp) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = LocalFinancioColors.current.inkFaint,
        modifier = Modifier.padding(top = topPadding, bottom = 10.dp),
    )
}

@Composable
private fun Chevron() {
    Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Afgeronde tegel met één teken erin - de kern-icoonset van Compose heeft geen passende iconen voor deze schermen, dus een Unicode-glyph. */
@Composable
private fun IconBox(icon: ImageVector, background: Color, foreground: Color, size: Dp = 44.dp) {
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
private fun ImportCard(mostRecentDate: LocalDate?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 20.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.primary)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(Icons.Filled.Upload, LocalFinancioColors.current.highlight, LocalFinancioColors.current.onHighlight, size = 52.dp)
        Column(Modifier.weight(1f)) {
            Text("Bestand importeren", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onPrimary)
            Text(
                freshnessCaption(mostRecentDate),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimary)
    }
}

/** Gekleurde vierkante tegel (Inrichting) - achtergrond is een lichte tint van [base], de samenvatting staat in een donkere tint. */
@Composable
private fun BeheerTile(title: String, summary: String, icon: ImageVector, base: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // In dark mode the 16% tint sits on a dark surface: title and summary must turn light there,
    // otherwise the fixed dark ink disappears into it.
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val dark = if (isDark) androidx.compose.ui.graphics.lerp(base, Color.White, 0.5f) else androidx.compose.ui.graphics.lerp(base, Color.Black, 0.35f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(base.copy(alpha = if (isDark) 0.26f else 0.16f))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(18.dp),
    ) {
        IconBox(icon, Color.White, base)
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.ExtraBold,
            color = if (isDark) Color(0xFFF2F4F1) else Color(0xFF14201B),
            minLines = 2,
            maxLines = 2,
            modifier = Modifier.padding(top = 26.dp),
        )
        Text(summary, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = dark, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun ListGroup(rows: List<@Composable () -> Unit>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 20.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp)),
    ) {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 18.dp))
            row()
        }
    }
}

@Composable
private fun TerugblikRow(icon: ImageVector, base: Color, title: String, trailing: String?, onClick: () -> Unit, chip: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(icon, base.copy(alpha = 0.16f), androidx.compose.ui.graphics.lerp(base, Color.Black, 0.35f))
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        chip?.let {
            Text(
                it,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = LocalFinancioColors.current.onRoseSoft,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(LocalFinancioColors.current.roseSoft).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        trailing?.let { Text(it, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Zachtgroene "Opschoon-wizard"-kaart: een opruim-actie, bewust anders gekleurd dan de gewone lijstrijen. */
@Composable
private fun CleanupCard(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(LocalFinancioColors.current.accentSoft)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBox(Icons.Filled.AutoAwesome, LocalFinancioColors.current.accent, LocalFinancioColors.current.onAccent)
        Column(Modifier.weight(1f)) {
            Text("Opschoon-wizard", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold, color = LocalFinancioColors.current.onAccentSoft)
            Text("Stappen om je gegevens op orde te brengen", fontSize = 13.sp, color = LocalFinancioColors.current.onAccentSoft)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = LocalFinancioColors.current.onAccentSoft)
    }
}
