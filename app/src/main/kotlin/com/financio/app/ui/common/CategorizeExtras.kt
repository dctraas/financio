package com.financio.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financio.app.ui.theme.LocalFinancioColors
import com.financio.core.model.Category
import com.financio.core.model.Transaction
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A snackbar that disappears on its own after [millis] (2 seconds by default) - much shorter than
 * Material's own 4 s "Short", because while categorizing a snackbar is only a brief confirmation
 * on the way to the next card. A new call dismisses the one still showing first.
 */
suspend fun SnackbarHostState.showBrief(message: String, actionLabel: String, millis: Long = 2_000): SnackbarResult = coroutineScope {
    currentSnackbarData?.dismiss()
    val timer = launch {
        delay(millis)
        currentSnackbarData?.dismiss()
    }
    try {
        showSnackbar(message = message, actionLabel = actionLabel, duration = SnackbarDuration.Indefinite)
    } finally {
        timer.cancel()
    }
}

private val NewCategoryPalette = listOf(
    "#16A34A", "#2563EB", "#EA580C", "#7C3AED", "#DB2777", "#0891B2", "#D97706", "#DC2626", "#0D9488", "#4F46E5",
)

/** "Nieuwe categorie" while categorizing: a name and a colour, nothing else. */
@Composable
fun NewCategoryDialog(onDismiss: () -> Unit, onCreate: (name: String, colorHex: String) -> Unit) {
    var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var colorHex by remember { mutableStateOf(NewCategoryPalette.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nieuwe categorie") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Naam") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NewCategoryPalette.take(5).forEach { hex -> ColorDot(hex, selected = hex == colorHex) { colorHex = hex } }
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NewCategoryPalette.drop(5).forEach { hex -> ColorDot(hex, selected = hex == colorHex) { colorHex = hex } }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onCreate(name.trim(), colorHex) }, enabled = name.isNotBlank()) { Text("Toevoegen en kiezen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
private fun ColorDot(hex: String, selected: Boolean, onClick: () -> Unit) {
    val color = Color(android.graphics.Color.parseColor(hex))
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(color)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
    )
}

/**
 * Everything the app knows about one transaction, plus "alleen deze transactie" category buttons -
 * so a counterparty like the Belastingdienst can send some payments to Kind and others to Overig.
 * [onAssign] is null where picking a category for a single transaction isn't offered.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionInfoSheet(
    transaction: Transaction,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onAssign: ((categoryId: Long) -> Unit)?,
    onNewCategory: (() -> Unit)?,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(transaction.counterpartyName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                transaction.amount.toDisplayString(),
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            InfoRow("Datum", transaction.date.toLongDisplayString())
            InfoRow("Tegenrekening", transaction.counterpartyIban?.takeIf { it.isNotBlank() })
            InfoRow("Omschrijving", transaction.description.takeIf { it.isNotBlank() })
            InfoRow("Tag", transaction.tag?.takeIf { it.isNotBlank() })
            InfoRow("Saldo erna", transaction.balanceAfter?.toDisplayString())
            InfoRow("Bron", transaction.sourceFormat.name)
            InfoRow("Notitie", transaction.note?.takeIf { it.isNotBlank() })

            if (onAssign != null) {
                Text(
                    "ALLEEN DEZE TRANSACTIE INDELEN",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = LocalFinancioColors.current.inkFaint,
                    modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
                )
                categories.chunked(2).forEach { rowCategories ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowCategories.forEach { category ->
                            SheetCategoryButton(category, Modifier.weight(1f)) { onAssign(category.id) }
                        }
                        if (rowCategories.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (onNewCategory != null) {
                    Text(
                        "+ Nieuwe categorie",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onNewCategory).padding(vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String?) {
    if (value == null) return
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.35f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.65f))
    }
}

@Composable
private fun SheetCategoryButton(category: Category, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(12.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(categoryColorFor(category.name)))
        Text(category.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
    }
}
