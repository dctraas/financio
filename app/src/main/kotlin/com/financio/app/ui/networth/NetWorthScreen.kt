package com.financio.app.ui.networth

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.financio.app.ui.theme.LocalFinancioColors
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.theme.LocalBudgetStatusColors
import com.financio.core.model.Money

/**
 * "Hoeveel ben ik waard, en gaat dat de goede kant op" — every account's own balance plus every
 * savings goal's progress, as one number with a 6-month trend, instead of the four separate
 * numbers Meer's tiles show as of right now only.
 */
@Composable
fun NetWorthScreen(onBackClick: () -> Unit, viewModel: NetWorthViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Vermogen") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (!state.loaded) return@Scaffold

        if (!state.hasAnyData) {
            Column(Modifier.fillMaxSize().padding(padding).padding(32.dp)) {
                Text("Nog geen vermogen om te tonen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Zodra er rekeningen of spaardoelen zijn, verschijnt hier het overzicht.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            return@Scaffold
        }

        var homeDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(22.dp),
            ) {
                Text(
                    "TOTAAL VERMOGEN",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                )
                Text(
                    state.current.toDisplayString(),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                state.deltaLabel?.let { label ->
                    Text(
                        (if (state.deltaIsGood) "▲ " else "▼ ") + label,
                        color = LocalFinancioColors.current.highlight,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            // Financio has no bank connection - this total can only ever be as complete as the
            // rekeningen the user has actually added, so it's easy to mistake it for an accurate
            // total net worth when a savings account or other asset was simply never entered.
            Text(
                "Gebaseerd op de rekeningen en spaardoelen die je hebt toegevoegd. Heb je bijvoorbeeld " +
                    "geen spaarrekening ingevoerd, dan telt dat geld hier niet mee.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )

            NetWorthBarChart(
                state.points,
                modifier = Modifier.fillMaxWidth().height(200.dp).padding(top = 20.dp).clearAndSetSemantics {
                    contentDescription = "Vermogen per maand: " + state.points.joinToString(", ") { "${it.label} ${it.amount.toDisplayString()}" }
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BreakdownStat("Rekeningen", state.accountsTotal)
                BreakdownStat("Spaardoelen", state.savingsTotal)
            }

            val home = state.homeEquity
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { homeDialog = true }
                    .padding(18.dp),
            ) {
                Text("Woning", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (home == null) {
                    Text(
                        "Vul de waarde van je huis in, dan telt de overwaarde (waarde min hypotheek) mee in je vermogen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        BreakdownStat("Waarde", home.homeValue)
                        BreakdownStat("Hypotheek", home.mortgageBalance)
                        BreakdownStat("Overwaarde", home.equity)
                    }
                    home.loanToValuePercent?.let { ltv ->
                        Text("Hypotheek is $ltv% van de woningwaarde · tik om de waarde aan te passen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
            if (homeDialog) {
                HomeValueDialog(
                    initialCents = state.homeEquity?.homeValue?.cents,
                    onDismiss = { homeDialog = false },
                    onSave = { viewModel.setHomeValue(it); homeDialog = false },
                )
            }
        }
    }
}

@Composable
private fun BreakdownStat(label: String, amount: Money) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(amount.toDisplayString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
    }
}

/** A simplified version of Inzicht's own bar chart - no limit line, no tap-to-navigate, since a net worth trend has no budget concept and no reason to shift the window (always the trailing 6 months). */
@Composable
private fun NetWorthBarChart(points: List<NetWorthPoint>, modifier: Modifier = Modifier) {
    if (points.isEmpty()) return
    val statusColors = LocalBudgetStatusColors.current
    val barColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val currentColor = statusColors.ok

    val maxValue = points.maxOf { it.amount.cents }.coerceAtLeast(1L)
    val minValue = points.minOf { it.amount.cents }.coerceAtMost(0L)
    val range = (maxValue - minValue).coerceAtLeast(1L)

    Canvas(modifier) {
        val labelHeight = 20.dp.toPx()
        val valueLabelHeight = 16.dp.toPx()
        val chartHeight = size.height - labelHeight - valueLabelHeight
        val barWidth = size.width / (points.size * 2f)
        val gap = barWidth
        val zeroY = valueLabelHeight + chartHeight * (maxValue.toFloat() / range.toFloat())

        points.forEachIndexed { index, point ->
            val barHeight = chartHeight * (kotlin.math.abs(point.amount.cents).toFloat() / range.toFloat())
            val x = gap / 2f + index * (barWidth + gap)
            val isNegative = point.amount.cents < 0
            val top = if (isNegative) zeroY else zeroY - barHeight
            val color = if (point.isCurrent) currentColor else barColor.copy(alpha = 0.35f)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight.coerceAtLeast(2f)),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
            drawContext.canvas.nativeCanvas.drawText(
                point.amount.toDisplayString(),
                x + barWidth / 2f,
                top - 4.dp.toPx(),
                android.graphics.Paint().apply {
                    this.color = labelColor.toArgb()
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = 9.sp.toPx()
                },
            )
            drawContext.canvas.nativeCanvas.drawText(
                point.label,
                x + barWidth / 2f,
                size.height - 4.dp.toPx(),
                android.graphics.Paint().apply {
                    this.color = labelColor.toArgb()
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = 11.sp.toPx()
                },
            )
        }
    }
}

@Composable
private fun HomeValueDialog(initialCents: Long?, onDismiss: () -> Unit, onSave: (Long?) -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialCents?.let { (it / 100).toString() } ?: "") }
    val cents = com.financio.app.ui.common.parseEuroToCents(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Woningwaarde") },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true, prefix = { Text("€ ") },
                label = { Text("Geschatte waarde") }, isError = text.isNotBlank() && (cents == null || cents <= 0),
            )
        },
        confirmButton = { TextButton(enabled = cents != null && cents > 0, onClick = { onSave(cents) }) { Text("Opslaan") } },
        dismissButton = {
            Row {
                if (initialCents != null) TextButton(onClick = { onSave(null) }) { Text("Verwijderen") }
                TextButton(onClick = onDismiss) { Text("Annuleren") }
            }
        },
    )
}
