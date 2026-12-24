package com.financio.app.ui.transactions

import com.financio.app.ui.common.toShortDisplayString
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.label
import com.financio.app.ui.common.pickerOrder
import com.financio.app.ui.common.CategorizationConflictDialog
import com.financio.app.ui.common.CategorySquare
import com.financio.app.ui.common.categoryColorFor
import com.financio.app.ui.common.toSignedMagnitudeString
import com.financio.app.ui.theme.LocalFinancioColors
import com.financio.core.model.Category
import com.financio.core.model.CategoryRule
import com.financio.core.model.MatchType
import com.financio.core.model.Transaction
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * What a tap on a transaction row now opens (R3) — a full-screen detail instead of jumping
 * straight to the category picker. That picker still exists, just moved behind a long-press on
 * the row (see [TransactionsScreen]).
 */
@Composable
fun TransactionDetailScreen(
    onBackClick: () -> Unit,
    onManageRulesClick: () -> Unit,
    onOpenTransaction: (Long) -> Unit,
    viewModel: TransactionDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val transaction = state.transaction
    // "Ook toepassen op de rest?" — the same follow-up Transacties' long-press flow shows, now
    // triggered from this screen's own quick category dropdown too (see CategoryDetailRow).
    var bulkApplyPrompt by remember { mutableStateOf<DetailBulkApplyPrompt?>(null) }
    var splitting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var labelEditorOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var deleteConfirmOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    Scaffold { padding ->
        if (!state.loaded || transaction == null) return@Scaffold
        val isSplit = state.splits.isNotEmpty()

        Column(Modifier.fillMaxSize().padding(padding)) {
            DetailHeader(onBackClick = onBackClick, onDeleteClick = { deleteConfirmOpen = true })
            LazyColumn(modifier = Modifier.weight(1f).fillMaxSize().padding(horizontal = 20.dp)) {
                item { AmountHero(transaction, state.categoryName, isSplit, state.accountName) }
                item {
                    DetailListGroup(
                        rows = buildList {
                            // A split transaction's category lives in its parts, not one single
                            // value - edited via the "Splitsen" row below, not this one.
                            if (!isSplit && !transaction.isTransfer) {
                                add { CategoryDetailRow(state.categoryName, state.categories.filter { !it.hidden }, onSelect = viewModel::setCategory) }
                            }
                            add { SplitDetailRow(isSplit, state.splits.size, onClick = { splitting = true }) }
                            if (state.canAssignPerson && state.householdMembers.isNotEmpty()) {
                                add {
                                    PaidByRow(
                                        members = state.householdMembers,
                                        selected = transaction.person,
                                        rule = state.personRule,
                                        counterpartyName = transaction.counterpartyName,
                                        onSelect = viewModel::setPerson,
                                        onAlways = viewModel::alwaysPersonForCounterparty,
                                        onClearRule = viewModel::clearPersonRule,
                                    )
                                }
                            }
                            add { LabelDetailRow(transaction.note, onClick = { labelEditorOpen = true }) }
                        },
                    )
                }
                item {
                    TransferCard(
                        isTransfer = transaction.isTransfer,
                        partner = state.transferPartner,
                        onOpenPartner = { partnerId -> onOpenTransaction(partnerId) },
                        counterpartyName = transaction.counterpartyName,
                        onToggle = { viewModel.setTransfer(!transaction.isTransfer) },
                        onToggleAll = { viewModel.setTransferForCounterparty(!transaction.isTransfer) },
                    )
                }
                item { ActiveRuleCard(state.matchingRule, state.matchingRuleTransactionCount, onManageRulesClick) }
                item { FromBankCard(transaction.description) }
                state.nextTransactionId?.let { nextId ->
                    item { NextTransactionButton(onClick = { onOpenTransaction(nextId) }) }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    // Only fires once setCategory() actually persisted - never after a keyword-scoped conflict
    // resolution, where bulk-applying to every same-counterparty transaction would defeat the
    // whole point of scoping the new rule down in the first place (see AppliedCategorization).
    LaunchedEffect(state.appliedCategorization) {
        val applied = state.appliedCategorization ?: return@LaunchedEffect
        val preview = applied.preview
        if (preview != null && preview.changes.isNotEmpty()) {
            bulkApplyPrompt = DetailBulkApplyPrompt(
                counterpartyName = applied.transaction.counterpartyName,
                categoryId = applied.categoryId,
                categoryName = state.categories.firstOrNull { it.id == applied.categoryId }?.name.orEmpty(),
                changeIds = preview.changes.map { it.transaction.id },
                fromUncategorized = preview.fromUncategorized,
                fromOtherCategory = preview.fromOtherCategory,
                alreadyCorrect = preview.alreadyCorrect,
                shadowed = preview.shadowed,
            )
        } else if (preview == null && state.otherTransactionsWithSameCounterparty > 0) {
            bulkApplyPrompt = DetailBulkApplyPrompt(
                counterpartyName = applied.transaction.counterpartyName,
                categoryId = applied.categoryId,
                categoryName = "",
                changeIds = emptyList(),
                fromUncategorized = 0,
                fromOtherCategory = 0,
                alreadyCorrect = 0,
                shadowed = 0,
                fallbackCount = state.otherTransactionsWithSameCounterparty,
            )
        }
        viewModel.consumeAppliedCategorization()
    }

    state.categorizationConflict?.let { conflict ->
        CategorizationConflictDialog(
            counterpartyName = conflict.transaction.counterpartyName,
            existingCategoryName = conflict.existingCategoryName,
            previewCount = viewModel::previewConflictKeywordCount,
            onApplyToAll = viewModel::resolveConflictForAll,
            onApplyToKeyword = viewModel::resolveConflictWithKeyword,
            onDismiss = viewModel::cancelConflict,
        )
    }

    bulkApplyPrompt?.let { prompt ->
        DetailBulkApplyDialog(
            prompt = prompt,
            onConfirm = {
                if (prompt.changeIds.isNotEmpty()) viewModel.applyRuleChanges(prompt.changeIds, prompt.categoryId)
                else viewModel.applyCategoryToCounterparty(prompt.categoryId)
                bulkApplyPrompt = null
            },
            onDismiss = { bulkApplyPrompt = null },
        )
    }

    if (splitting && transaction != null) {
        SplitDialog(
            transaction = transaction,
            categories = state.categories,
            currentSplits = state.rawSplits,
            onDismiss = { splitting = false },
            onSave = { splits ->
                viewModel.saveSplits(splits, fallbackCategoryId = transaction.categoryId)
                splitting = false
            },
            onClear = {
                viewModel.saveSplits(emptyList(), fallbackCategoryId = null)
                splitting = false
            },
        )
    }

    if (labelEditorOpen && transaction != null) {
        LabelEditorDialog(
            initialValue = transaction.note ?: "",
            onDismiss = { labelEditorOpen = false },
            onSave = { note ->
                viewModel.setNote(note)
                labelEditorOpen = false
            },
        )
    }

    if (deleteConfirmOpen && transaction != null) {
        DeleteConfirmDialog(
            counterpartyName = transaction.counterpartyName,
            onConfirm = {
                viewModel.deleteTransaction()
                deleteConfirmOpen = false
                onBackClick()
            },
            onDismiss = { deleteConfirmOpen = false },
        )
    }
}

// "Detail"-prefixed to avoid colliding with TransactionsScreen.kt's own (differently-shaped)
// private BulkApplyPrompt/BulkApplyDialog: a top-level `private` class is only source-scoped to
// its file, not a separate JVM namespace, so two same-named top-level classes in the same package
// are a hard "Redeclaration" compile error, not two coexisting privates.
private data class DetailBulkApplyPrompt(
    val counterpartyName: String,
    val categoryId: Long,
    val categoryName: String,
    /** The transactions the rule would move - exactly what "Toepassen" changes. */
    val changeIds: List<Long>,
    val fromUncategorized: Int,
    val fromOtherCategory: Int,
    val alreadyCorrect: Int,
    val shadowed: Int,
    /** Only for the old same-counterparty count, when no rule preview was available. */
    val fallbackCount: Int = 0,
)

@Composable
private fun DetailBulkApplyDialog(prompt: DetailBulkApplyPrompt, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ook toepassen op de rest?") },
        text = {
            if (prompt.changeIds.isEmpty()) {
                Text("${prompt.fallbackCount} andere transacties van '${prompt.counterpartyName}' krijgen dan dezelfde categorie.")
            } else {
                Column {
                    Text("Ik heb een regel gemaakt: '${prompt.counterpartyName}' → ${prompt.categoryName}. Zo werkt die op je historie:")
                    Text(
                        buildString {
                            append("• ${prompt.changeIds.size} transacties veranderen")
                            val parts = buildList {
                                if (prompt.fromUncategorized > 0) add("${prompt.fromUncategorized} zonder categorie")
                                if (prompt.fromOtherCategory > 0) add("${prompt.fromOtherCategory} uit een andere categorie")
                            }
                            if (parts.isNotEmpty()) append(" (${parts.joinToString(", ")})")
                            if (prompt.alreadyCorrect > 0) append("\n• ${prompt.alreadyCorrect} staan al goed")
                            if (prompt.shadowed > 0) append("\n• ${prompt.shadowed} blijven staan door een andere regel met voorrang")
                        },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(if (prompt.changeIds.isEmpty()) "Toepassen" else "Pas ${prompt.changeIds.size} toe") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Nee, alleen deze") } },
    )
}

/** "← / Verwijderen" — the redesign's plain header convention (see ImportTopBar/CategorizeGameHeader), with the destructive action taking the header's other slot instead of a menu. */
@Composable
private fun DetailHeader(onBackClick: () -> Unit, onDeleteClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(14.dp)),
        ) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
        Text(
            "Verwijderen",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onDeleteClick),
        )
    }
}

private fun LocalDate.fullDisplayString(): String {
    val weekday = dayOfWeek.getDisplayName(TextStyle.FULL, Locale("nl")).replaceFirstChar { it.uppercase() }
    val monthName = month.getDisplayName(TextStyle.FULL, Locale("nl"))
    return "$weekday $dayOfMonth $monthName $year"
}

@Composable
private fun AmountHero(transaction: Transaction, categoryName: String?, isSplit: Boolean, accountName: String?) {
    val isIncome = transaction.amount.cents > 0
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 20.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategorySquare(categoryName, isSplit = isSplit, size = 42.dp)
            Text(
                transaction.counterpartyName,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            transaction.amount.toSignedMagnitudeString(),
            fontSize = 44.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (isIncome) LocalFinancioColors.current.highlight else MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            "${transaction.date.fullDisplayString()} · ${accountName ?: "onbekende rekening"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun DetailListGroup(rows: List<@Composable () -> Unit>) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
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
private fun DetailListRow(label: String, onClick: () -> Unit, trailing: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
    }
}

/** A plain "›" glyph rather than a chevron icon - same reasoning as SplitDialog's "✕": no build here to verify a chevron actually ships in the trimmed icon set. */
@Composable
private fun RowScope.Chevron() {
    Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CategoryDetailRow(categoryName: String?, categories: List<Category>, onSelect: (Long) -> Unit) {
    var menuOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Box {
        DetailListRow(label = "Categorie", onClick = { menuOpen = true }) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(categoryColorFor(categoryName)))
            Text(categoryName ?: "Nog niet gecategoriseerd", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Chevron()
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            categories.pickerOrder().forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.label(categories)) },
                    onClick = { onSelect(category.id); menuOpen = false },
                )
            }
        }
    }
}

@Composable
private fun SplitDetailRow(isSplit: Boolean, splitCount: Int, onClick: () -> Unit) {
    DetailListRow(label = "Splitsen", onClick = onClick) {
        Text(
            if (isSplit) "Gesplitst in $splitCount" else "Niet gesplitst",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Chevron()
    }
}

/** "Betaald door" for a debit on a gezamenlijke rekening, with the "altijd" shortcut that also names the rest of this counterparty. */
@Composable
private fun PaidByRow(
    members: List<String>,
    selected: String?,
    rule: String?,
    counterpartyName: String,
    onSelect: (String) -> Unit,
    onAlways: (String) -> Unit,
    onClearRule: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text("Betaald door", style = MaterialTheme.typography.bodyLarge)
        Row(
            Modifier.padding(top = 8.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            members.forEach { name ->
                androidx.compose.material3.FilterChip(selected = selected == name, onClick = { onSelect(name) }, label = { Text(name) })
            }
        }
        if (rule != null) {
            Text(
                "Altijd $rule voor '$counterpartyName' · wissen",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClearRule).padding(top = 8.dp),
            )
        } else if (selected != null) {
            Text(
                "Altijd $selected voor '$counterpartyName'",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { onAlways(selected) }.padding(top = 8.dp),
            )
        }
    }
}

/** Reuses the transaction's own free-text note field ([Transaction.note]) - the redesign's "Label" row and the app's existing "Notitie" concept are the same one editable field, just relabeled and moved into this list group instead of a big box at the bottom of the screen. */
@Composable
private fun LabelDetailRow(note: String?, onClick: () -> Unit) {
    DetailListRow(label = "Label", onClick = onClick) {
        if (note.isNullOrBlank()) {
            Text("Toevoegen", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        } else {
            Text(note, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Chevron()
        }
    }
}

@Composable
private fun LabelEditorDialog(initialValue: String, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Label") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Eigen label bij deze transactie") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text.ifBlank { null }) }) { Text("Opslaan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
private fun DeleteConfirmDialog(counterpartyName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transactie verwijderen?") },
        text = { Text("De transactie bij $counterpartyName wordt definitief verwijderd. Dit kan niet ongedaan worden gemaakt.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Verwijderen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

/**
 * Shown even when there's no rule (a category picked once by hand, never repeated) — the absence
 * is itself informative, and the edit link is the same "Categorieën & regels" screen either way
 * since there's no dedicated single-rule editor yet.
 */
@Composable
private fun ActiveRuleCard(rule: CategoryRule?, transactionCount: Int, onManageRulesClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(18.dp),
    ) {
        Text(
            "ACTIEVE REGEL",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            if (rule != null) ruleDescription(rule) else "Geen regel — deze categorie is handmatig gekozen.",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (rule != null) {
            Text(
                if (transactionCount == 1) "Geldt voor 1 transactie" else "Geldt voor $transactionCount transacties",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            "Regel aanpassen",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.padding(top = 12.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onManageRulesClick),
        )
    }
}

private fun ruleDescription(rule: CategoryRule): String = when (rule.matchType) {
    MatchType.COUNTERPARTY_EXACT -> "Tegenrekening ${rule.pattern}"
    MatchType.KEYWORD -> "Bevat \"${rule.pattern}\""
}

@Composable
private fun FromBankCard(description: String) {
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Text(
            "VAN DE BANK",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            color = LocalFinancioColors.current.inkFaint,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Text(
            description,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(14.dp))
                .padding(16.dp),
        )
    }
}

/** Secondary, thumb-zone button — walks the ledger via [TransactionDetailUiState.nextTransactionId], so serial cleanup doesn't mean backing out to the list after every single transaction. */
/** "Dit is een overboeking" - for money moving between the user's own accounts, which is neither spending nor income. */
@Composable
private fun TransferCard(isTransfer: Boolean, partner: TransferPartner?, onOpenPartner: (Long) -> Unit, counterpartyName: String, onToggle: () -> Unit, onToggleAll: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(shape)
            .background(if (isTransfer) LocalFinancioColors.current.amberSoft else MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, shape)
            .padding(18.dp),
    ) {
        Text(
            if (isTransfer) "Overboeking" else "Eigen rekeningen?",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.ExtraBold,
            color = if (isTransfer) LocalFinancioColors.current.onAmberSoft else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            if (isTransfer) "Telt niet mee als uitgave of inkomen, in geen enkel overzicht."
            else "Geld dat tussen je eigen rekeningen schuift hoort niet bij je uitgaven.",
            style = MaterialTheme.typography.bodySmall,
            color = if (isTransfer) LocalFinancioColors.current.onAmberSoft else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
        )
        if (isTransfer) {
            if (partner != null) {
                Text(
                    "Gekoppeld aan ${partner.amount.toDisplayString()} op ${partner.accountName} (${partner.date.toShortDisplayString()}) ›",
                    color = LocalFinancioColors.current.onAmberSoft,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { onOpenPartner(partner.transactionId) }.padding(bottom = 8.dp),
                )
            } else {
                Text(
                    "Nog geen tegenboeking gevonden op een andere rekening.",
                    color = LocalFinancioColors.current.onAmberSoft,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
        }
        Text(
            if (isTransfer) "Toch een gewone transactie" else "Dit is een overboeking",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onToggle).padding(vertical = 6.dp),
        )
        Text(
            if (isTransfer) "Ook alles van $counterpartyName terugzetten" else "Alles van $counterpartyName is een overboeking",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onToggleAll).padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun NextTransactionButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(16.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("Volgende transactie", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
    }
}
