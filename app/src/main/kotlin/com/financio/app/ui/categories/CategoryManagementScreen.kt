package com.financio.app.ui.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.CategoryIcons
import com.financio.app.ui.common.CategorySquare
import com.financio.app.ui.common.label
import com.financio.app.ui.common.parseEuroToCents
import com.financio.app.ui.common.pickerOrder
import com.financio.app.ui.common.toShortDisplayString
import com.financio.app.ui.theme.LocalBudgetStatusColors
import com.financio.core.usecase.RuleTester
import com.financio.core.model.Category
import com.financio.core.model.CategoryRule
import com.financio.core.model.MatchType

/** A small, fixed swatch grid rather than a full color wheel - picking a category color should stay a two-tap action. */
private val COLOR_SWATCHES = listOf(
    "#16A34A", "#0B8F5A", "#65A30D", "#D97706", "#EA580C", "#DC2626",
    "#DB2777", "#C026D3", "#7C3AED", "#4F46E5", "#2563EB", "#0891B2",
    "#0D9488", "#92400E", "#475569", "#64748B", "#5B7A52", "#8A4A3D",
)

@Composable
fun CategoryManagementScreen(onBackClick: () -> Unit, viewModel: CategoryManagementViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var newCategoryName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var showAddCategoryDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showAddRuleDialog by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // An id rather than a snapshot of the CategoryRule, so the edit dialog's up/down move
    // buttons re-derive their row (and its now-current priority) from live state on every
    // moveRule() call instead of acting on a stale copy taken when the dialog opened.
    var editingRuleId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Long?>(null) }
    var renamingCategory by remember { mutableStateOf<Category?>(null) }
    var pickingColorFor by remember { mutableStateOf<Category?>(null) }
    var pickingIconFor by remember { mutableStateOf<Category?>(null) }
    var pickingParentFor by remember { mutableStateOf<Category?>(null) }
    var categoryActionsFor by remember { mutableStateOf<Category?>(null) }

    LaunchedEffect(state.undoableAction) {
        val action = state.undoableAction ?: return@LaunchedEffect
        val message = when (action) {
            is UndoableAction.RulesApplied ->
                if (action.changes.size == 1) "1 transactie bijgewerkt." else "${action.changes.size} transacties bijgewerkt."
            is UndoableAction.CategoryDeleted -> "'${action.name}' verwijderd."
            is UndoableAction.RuleDeleted -> "'${action.rule.pattern}' verwijderd."
        }
        val result = snackbarHostState.showSnackbar(message = message, actionLabel = "Ongedaan maken", duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) viewModel.undo(action) else viewModel.dismissUndoBanner()
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            CategoryManagementHeader(onBackClick)

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 16.dp),
            ) {
                TabPill(
                    label = "Categorieën",
                    selected = state.tab == CategoryManagementTab.CATEGORIES,
                    onClick = { viewModel.selectTab(CategoryManagementTab.CATEGORIES) },
                )
                TabPill(
                    label = "Regels · ${state.rules.size}",
                    selected = state.tab == CategoryManagementTab.RULES,
                    onClick = { viewModel.selectTab(CategoryManagementTab.RULES) },
                )
            }

            Box(modifier = Modifier.weight(1f)) {
                when (state.tab) {
                    CategoryManagementTab.RULES -> RulesTab(
                        state = state,
                        onAddRuleClick = { showAddRuleDialog = true },
                        onRuleClick = { editingRuleId = it.id },
                        onDeleteRule = { viewModel.deleteRule(it.id) },
                        onApplyRetroactivelyClick = viewModel::requestRuleApplicationPreview,
                    )
                    CategoryManagementTab.CATEGORIES -> CategoriesTab(
                        state = state,
                        onRowClick = { categoryActionsFor = it },
                    )
                }
            }

            if (state.tab == CategoryManagementTab.CATEGORIES) {
                Button(
                    onClick = { showAddCategoryDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 8.dp, bottom = 20.dp)
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("Categorie toevoegen", fontWeight = FontWeight.SemiBold) }
            }
        }
        SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
    }

    if (showAddCategoryDialog) {
        AddCategoryDialog(
            onDismiss = { showAddCategoryDialog = false },
            onSave = { name -> viewModel.addCategory(name); newCategoryName = ""; showAddCategoryDialog = false },
        )
    }

    if (showAddRuleDialog) {
        RuleDialog(
            title = "Nieuwe regel",
            confirmLabel = "Regel opslaan en toepassen",
            editing = null,
            categories = state.categories,
            testRule = viewModel::testRule,
            onDismiss = { showAddRuleDialog = false },
            onSave = { categoryId, matchType, pattern, min, max ->
                viewModel.addRuleAndApply(categoryId, matchType, pattern, min, max)
                showAddRuleDialog = false
            },
        )
    }

    editingRuleId?.let { ruleId ->
        val index = state.ruleRows.indexOfFirst { it.rule.id == ruleId }
        if (index >= 0) {
            RuleDialog(
                title = "Regel bewerken",
                confirmLabel = "Opslaan",
                editing = state.ruleRows[index].rule,
                categories = state.categories,
                testRule = viewModel::testRule,
                canMoveUp = index > 0,
                canMoveDown = index < state.ruleRows.size - 1,
                onMoveUp = { viewModel.moveRule(ruleId, -1) },
                onMoveDown = { viewModel.moveRule(ruleId, 1) },
                onDismiss = { editingRuleId = null },
                onSave = { categoryId, matchType, pattern, min, max ->
                    viewModel.updateRule(ruleId, categoryId, matchType, pattern, min, max)
                    editingRuleId = null
                },
            )
        }
    }

    renamingCategory?.let { category ->
        RenameCategoryDialog(
            currentName = category.name,
            onDismiss = { renamingCategory = null },
            onSave = { newName -> viewModel.renameCategory(category.id, newName); renamingCategory = null },
        )
    }

    pickingColorFor?.let { category ->
        ColorPickerDialog(
            onDismiss = { pickingColorFor = null },
            onPick = { hex -> viewModel.setCategoryColor(category.id, hex); pickingColorFor = null },
            onReset = { viewModel.setCategoryColor(category.id, null); pickingColorFor = null },
        )
    }

    pickingIconFor?.let { category ->
        IconPickerDialog(
            current = category.icon,
            onDismiss = { pickingIconFor = null },
            onPick = { key -> viewModel.setCategoryIcon(category.id, key); pickingIconFor = null },
        )
    }

    pickingParentFor?.let { category ->
        ParentPickerDialog(
            category = category,
            candidates = com.financio.core.usecase.CategoryTree.parentCandidates(category.id, state.categories),
            onDismiss = { pickingParentFor = null },
            onPick = { parentId -> viewModel.setCategoryParent(category.id, parentId); pickingParentFor = null },
        )
    }

    categoryActionsFor?.let { category ->
        CategoryActionsSheet(
            category = category,
            isNotificationMuted = category.id in state.mutedBudgetCategoryIds,
            onDismiss = { categoryActionsFor = null },
            hasParentOptions = com.financio.core.usecase.CategoryTree.canSetParent(category.id, null, state.categories) &&
                (category.parentId != null || com.financio.core.usecase.CategoryTree.parentCandidates(category.id, state.categories).isNotEmpty()),
            parentName = category.parentId?.let { id -> state.categories.firstOrNull { it.id == id }?.name },
            onChangeColor = { categoryActionsFor = null; pickingColorFor = category },
            onChangeIcon = { categoryActionsFor = null; pickingIconFor = category },
            onChangeParent = { categoryActionsFor = null; pickingParentFor = category },
            onRename = { categoryActionsFor = null; renamingCategory = category },
            onToggleHidden = { viewModel.setCategoryHidden(category.id, !category.hidden); categoryActionsFor = null },
            onToggleNotificationMuted = { muted -> viewModel.toggleBudgetNotificationMuted(category.id, muted) },
            onDelete = { categoryActionsFor = null; viewModel.requestCategoryDelete(category) },
        )
    }

    state.ruleApplicationPreview?.let { count ->
        AlertDialog(
            onDismissRequest = viewModel::cancelRuleApplicationPreview,
            title = { Text("Regels toepassen op bestaande transacties?") },
            text = {
                Text(
                    if (count == 0) {
                        "Geen enkele bestaande transactie zou hierdoor van categorie wisselen — alles staat al zoals je regels het zouden zetten."
                    } else {
                        "$count ${if (count == 1) "transactie wisselt" else "transacties wisselen"} van categorie " +
                            "op basis van je huidige regels. Gesplitste transacties worden overgeslagen."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmRuleApplication, enabled = count > 0) { Text("Toepassen") }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelRuleApplicationPreview) { Text("Annuleren") } },
        )
    }

    state.categoryDeletePreview?.let { preview ->
        DeleteCategoryDialog(
            preview = preview,
            otherCategories = state.categories.filter { it.id != preview.category.id },
            onDismiss = viewModel::cancelCategoryDelete,
            onConfirm = { reassignTo -> viewModel.confirmCategoryDelete(reassignTo) },
        )
    }
}

@Composable
private fun CategoryManagementHeader(onBackClick: () -> Unit) {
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
        Text("Categorieën", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
            .then(if (selected) Modifier else Modifier.border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, shape))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun RulesTab(
    state: CategoryManagementUiState,
    onAddRuleClick: () -> Unit,
    onRuleClick: (CategoryRule) -> Unit,
    onDeleteRule: (CategoryRule) -> Unit,
    onApplyRetroactivelyClick: () -> Unit,
) {
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // Priority still decides which rule wins (see RuleMatcher) and drives the up/down move
    // buttons in the edit dialog, but browsing/searching the list is easier A-Z than in whatever
    // order rules happened to be created/reordered in.
    val sortedRows = remember(state.ruleRows) { state.ruleRows.sortedBy { it.rule.pattern.lowercase() } }
    val visibleRows = if (query.isBlank()) {
        sortedRows
    } else {
        sortedRows.filter { row ->
            row.rule.pattern.contains(query, ignoreCase = true) || row.categoryName?.contains(query, ignoreCase = true) == true
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        if (state.ruleRows.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Zoek op patroon of categorie") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                )
            }
        }
        if (state.ruleRows.isEmpty()) {
            item {
                Text(
                    "Nog geen handmatige regels — die kun je hieronder toevoegen, of ze ontstaan " +
                        "automatisch zodra je een transactie tijdens het importeren categoriseert.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        } else if (visibleRows.isEmpty()) {
            item {
                Text(
                    "Geen regels gevonden voor \"$query\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        } else {
            items(visibleRows, key = { it.rule.id }) { row ->
                SwipeToDeleteRuleCard(
                    row = row,
                    onClick = { onRuleClick(row.rule) },
                    onDelete = { onDeleteRule(row.rule) },
                )
            }
        }
        item {
            TextButton(onClick = onAddRuleClick, enabled = state.categories.isNotEmpty(), modifier = Modifier.padding(vertical = 8.dp)) {
                Text("+ Nieuwe regel")
            }
        }
        item {
            // A rule normally only affects future imports; this is the explicit "and also fix
            // what's already there" action - a new/aangepaste regel toepassen op transacties die al
            // bestonden voordat de regel er was.
            TextButton(
                onClick = onApplyRetroactivelyClick,
                enabled = state.rules.isNotEmpty(),
                modifier = Modifier.padding(bottom = 24.dp),
            ) { Text("Regels met terugwerkende kracht toepassen →") }
        }
    }
}

/** "met swipe-to-delete" - swiping right-to-left past the threshold deletes immediately; [CategoryManagementViewModel.deleteRule] keeps the rule around for the undo snackbar. */
@Composable
private fun SwipeToDeleteRuleCard(row: RuleRow, onClick: () -> Unit, onDelete: () -> Unit) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else {
                false
            }
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Verwijder regel voor ${row.rule.pattern}",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        RuleCard(row = row, onClick = onClick)
    }
}

@Composable
private fun RuleCard(row: RuleRow, onClick: () -> Unit) {
    val warningColor = LocalBudgetStatusColors.current.warning
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (row.conflict != null) warningColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(16.dp),
    ) {
        Text(row.rule.pattern, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "${matchTypeLabel(row.rule.matchType)}${amountWindowLabel(row.rule)} → ${row.categoryName ?: "onbekende categorie"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            "${row.actualMatchCount} ${if (row.actualMatchCount == 1) "transactie" else "transacties"}",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        row.conflict?.let { conflict ->
            Text(
                "botst met regel '${conflict.otherRulePattern}' — ${conflict.overlapCount} " +
                    "${if (conflict.overlapCount == 1) "transactie overlapt" else "transacties overlappen"}",
                style = MaterialTheme.typography.bodySmall,
                color = warningColor,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun CategoriesTab(state: CategoryManagementUiState, onRowClick: (Category) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        if (state.categoryRows.isEmpty()) {
            item {
                Text(
                    "Nog geen categorieën — voeg er één toe met de knop hieronder.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        } else {
            itemsIndexed(state.categoryRows, key = { _, row -> row.category.id }) { index, row ->
                CategoryCard(row = row, onClick = { onRowClick(row.category) })
                if (index < state.categoryRows.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun CategoryCard(row: CategoryRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(start = if (row.depth > 0) 28.dp else 0.dp)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CategorySquare(row.category.name, size = if (row.depth > 0) 30.dp else 36.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (row.category.hidden) "${row.category.name} (verborgen)" else row.category.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "${row.ruleCount} ${if (row.ruleCount == 1) "regel" else "regels"} · ${row.transactionCount} transacties",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CategoryActionsSheet(
    category: Category,
    isNotificationMuted: Boolean,
    hasParentOptions: Boolean,
    parentName: String?,
    onDismiss: () -> Unit,
    onChangeColor: () -> Unit,
    onChangeIcon: () -> Unit,
    onChangeParent: () -> Unit,
    onRename: () -> Unit,
    onToggleHidden: () -> Unit,
    onToggleNotificationMuted: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(
                if (category.hidden) "${category.name} (verborgen)" else category.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            CategoryActionRow("Kleur wijzigen", onChangeColor)
            CategoryActionRow("Icoon kiezen", onChangeIcon)
            if (hasParentOptions) {
                CategoryActionRow(if (parentName != null) "Onderdeel van: $parentName" else "Onderdeel maken van een andere categorie", onChangeParent)
            }
            CategoryActionRow("Naam wijzigen", onRename)
            CategoryActionRow(if (category.hidden) "Weer tonen in keuzelijsten" else "Verbergen in keuzelijsten", onToggleHidden)
            CategoryActionRow(
                if (isNotificationMuted) "Budgetmeldingen weer aanzetten" else "Budgetmeldingen uitzetten voor deze categorie",
                { onToggleNotificationMuted(!isNotificationMuted) },
            )
            CategoryActionRow("Verwijderen", onDelete, isLast = true, destructive = true)
        }
    }
}

@Composable
private fun CategoryActionRow(label: String, onClick: () -> Unit, isLast: Boolean = false, destructive: Boolean = false) {
    Column(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        )
        if (!isLast) HorizontalDivider()
    }
}

private fun parseCategoryColor(colorHex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(colorHex)) }.getOrDefault(Color.Gray)

@Composable
private fun AddCategoryDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nieuwe categorie") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Naam") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name) }) { Text("Toevoegen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
private fun RenameCategoryDialog(currentName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Naam wijzigen") },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name) }) { Text("Opslaan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
private fun ColorPickerDialog(onDismiss: () -> Unit, onPick: (String) -> Unit, onReset: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kies een kleur") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                COLOR_SWATCHES.chunked(6).forEach { rowColors ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowColors.forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(parseCategoryColor(hex))
                                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { onPick(hex) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Sluiten") } },
        dismissButton = { TextButton(onClick = onReset) { Text("Standaardkleur") } },
    )
}

@Composable
private fun IconPickerDialog(current: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kies een icoon") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CategoryIcons.all.chunked(5).forEach { rowIcons ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowIcons.forEach { (key, vector) ->
                            val selected = key == current
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { onPick(key) },
                                contentAlignment = Alignment.Center,
                            ) { Icon(vector, contentDescription = key, tint = MaterialTheme.colorScheme.onSurface) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Sluiten") } },
        dismissButton = { TextButton(onClick = { onPick(null) }) { Text("Standaard") } },
    )
}

@Composable
private fun ParentPickerDialog(category: Category, candidates: List<Category>, onDismiss: () -> Unit, onPick: (Long?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("'${category.name}' hoort bij") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Een subcategorie staat in lijsten onder zijn hoofdcategorie, bijvoorbeeld Boodschappen › Drogisterij. " +
                        "Het totaal van een hoofdcategorie telt de subcategorieën mee.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                ParentOption("Geen, losse hoofdcategorie", selected = category.parentId == null) { onPick(null) }
                candidates.forEach { candidate ->
                    ParentOption(candidate.name, selected = category.parentId == candidate.id) { onPick(candidate.id) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

@Composable
private fun ParentOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(vertical = 12.dp),
    )
}

@Composable
private fun DeleteCategoryDialog(
    preview: CategoryDeletePreview,
    otherCategories: List<Category>,
    onDismiss: () -> Unit,
    onConfirm: (reassignTo: Long?) -> Unit,
) {
    var reassignTo by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Long?>(null) }
    var menuOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("'${preview.category.name}' verwijderen?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    buildString {
                        val parts = mutableListOf<String>()
                        parts += "${preview.transactionCount} ${if (preview.transactionCount == 1) "transactie" else "transacties"}"
                        if (preview.budgetCount > 0) parts += "${preview.budgetCount} ${if (preview.budgetCount == 1) "budgetlimiet" else "budgetlimieten"}"
                        if (preview.ruleCount > 0) parts += "${preview.ruleCount} ${if (preview.ruleCount == 1) "regel" else "regels"}"
                        append(parts.joinToString(", "))
                        append(" hangen hieraan.")
                    },
                )
                if (preview.transactionCount > 0) {
                    Text(
                        "Verplaats de transacties naar:",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Column {
                        Text(
                            otherCategories.firstOrNull { it.id == reassignTo }?.name ?: "Niet categoriseren ▾",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { menuOpen = true }.padding(vertical = 8.dp),
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Niet categoriseren") }, onClick = { reassignTo = null; menuOpen = false })
                            otherCategories.forEach { category ->
                                DropdownMenuItem(text = { Text(category.name) }, onClick = { reassignTo = category.id; menuOpen = false })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reassignTo) }) { Text("Verwijderen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

private fun centsToInput(cents: Long): String {
    val whole = cents / 100
    val rest = cents % 100
    return if (rest == 0L) whole.toString() else "$whole,${rest.toString().padStart(2, '0')}"
}

/** One dialog for a new and an existing rule: category, type, pattern, optional amount window - and a live test against the whole history. */
@Composable
private fun RuleDialog(
    title: String,
    confirmLabel: String,
    editing: CategoryRule?,
    categories: List<Category>,
    testRule: (MatchType, String, Long?, Long?, Long?, Long?) -> RuleTester.Result?,
    onDismiss: () -> Unit,
    onSave: (categoryId: Long, matchType: MatchType, pattern: String, minAmountCents: Long?, maxAmountCents: Long?) -> Unit,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
) {
    var selectedCategoryId by remember { mutableStateOf(editing?.categoryId ?: categories.firstOrNull { !it.hidden }?.id) }
    var matchType by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(editing?.matchType ?: MatchType.KEYWORD) }
    var pattern by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(editing?.pattern ?: "") }
    var minText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(editing?.minAmountCents?.let(::centsToInput) ?: "") }
    var maxText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(editing?.maxAmountCents?.let(::centsToInput) ?: "") }
    var categoryMenuOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    val minCents = parseEuroToCents(minText)
    val maxCents = parseEuroToCents(maxText)
    val amountInvalid = (minText.isNotBlank() && minCents == null) ||
        (maxText.isNotBlank() && maxCents == null) ||
        (minCents != null && maxCents != null && minCents > maxCents)

    // Called straight from the composable body on every keystroke, deliberately not routed
    // through a suspend/Flow round-trip - see CategoryManagementViewModel.testRule.
    val result = if (amountInvalid) null else testRule(matchType, pattern, selectedCategoryId, minCents, maxCents, editing?.id)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Categorie", style = MaterialTheme.typography.labelMedium)
                Column {
                    Text(
                        categories.firstOrNull { it.id == selectedCategoryId }?.label(categories) ?: "Kies categorie ▾",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { categoryMenuOpen = true }.padding(vertical = 8.dp),
                    )
                    DropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                        categories.pickerOrder().forEach { category ->
                            DropdownMenuItem(
                                text = { Text(category.label(categories)) },
                                onClick = { selectedCategoryId = category.id; categoryMenuOpen = false },
                            )
                        }
                    }
                }

                Text("Type", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)) {
                    FilterChip(selected = matchType == MatchType.KEYWORD, onClick = { matchType = MatchType.KEYWORD }, label = { Text("Trefwoord") })
                    FilterChip(selected = matchType == MatchType.COUNTERPARTY_EXACT, onClick = { matchType = MatchType.COUNTERPARTY_EXACT }, label = { Text("Tegenrekening") })
                }

                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    placeholder = { Text(if (matchType == MatchType.KEYWORD) "bijv. Albert Heijn" else "bijv. NL12INGB0001234567") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Alleen bij dit bedrag (optioneel)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    OutlinedTextField(
                        value = minText,
                        onValueChange = { minText = it },
                        label = { Text("Van €") },
                        singleLine = true,
                        isError = amountInvalid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = maxText,
                        onValueChange = { maxText = it },
                        label = { Text("Tot €") },
                        singleLine = true,
                        isError = amountInvalid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    if (amountInvalid) "Controleer de bedragen: 'van' moet kleiner zijn dan 'tot'."
                    else "Telt het bedrag zonder plus of min, bijvoorbeeld Albert Heijn tussen € 40 en € 60.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (amountInvalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )

                if (result != null) RuleTestPanel(result, categories, categories.firstOrNull { it.id == selectedCategoryId }?.name.orEmpty())

                if (onMoveUp != null && onMoveDown != null) {
                    Text("Volgorde", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 12.dp))
                    Text(
                        "Bepaalt welke regel wint als meerdere regels dezelfde transactie raken.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(modifier = Modifier.padding(top = 4.dp)) {
                        IconButton(onClick = onMoveUp, enabled = canMoveUp) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Regel omhoog") }
                        IconButton(onClick = onMoveDown, enabled = canMoveDown) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Regel omlaag") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selectedCategoryId?.let { onSave(it, matchType, pattern, minCents, maxCents) } },
                enabled = selectedCategoryId != null && pattern.isNotBlank() && !amountInvalid,
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuleren") } },
    )
}

/** "Test op je historie": what this rule would do to what is already in the app, before it is saved. */
@Composable
private fun RuleTestPanel(result: RuleTester.Result, categories: List<Category>, targetName: String) {
    val nameOf = { id: Long? -> id?.let { categories.firstOrNull { c -> c.id == id }?.name } ?: "zonder categorie" }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
    ) {
        Text("Test op je historie", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        if (result.matched.isEmpty()) {
            Text("Past nu op geen enkele transactie.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            return@Column
        }
        Text(
            "Past op ${result.matched.size} ${if (result.matched.size == 1) "transactie" else "transacties"}, samen ${result.totalAmount.toDisplayString()}.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (result.changes.isNotEmpty()) {
            val from = buildList {
                if (result.fromUncategorized > 0) add("${result.fromUncategorized}× zonder categorie")
                if (result.fromOtherCategory > 0) add("${result.fromOtherCategory}× uit een andere categorie")
            }.joinToString(", ")
            Text("→ ${result.changes.size} wijzigen ($from)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        } else {
            Text("→ er verandert niets aan bestaande transacties.", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        }
        if (result.alreadyCorrect > 0) {
            Text("${result.alreadyCorrect}× staat al goed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (result.shadowed > 0) {
            Text(
                "${result.shadowed}× wordt al door een regel met hogere prioriteit geraakt",
                style = MaterialTheme.typography.bodySmall,
                color = LocalBudgetStatusColors.current.warning,
            )
        }
        if (result.skippedSplit > 0) {
            Text("${result.skippedSplit}× gesplitst, wordt overgeslagen", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        result.changes.take(5).forEach { change ->
            val t = change.transaction
            Column(Modifier.padding(top = 8.dp)) {
                Text("${t.counterpartyName} · ${t.amount.toDisplayString()} · ${t.date.toShortDisplayString()}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text("${nameOf(change.fromCategoryId)} → $targetName", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (result.changes.size > 5) {
            Text("en ${result.changes.size - 5} andere…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

private fun amountWindowLabel(rule: CategoryRule): String {
    fun euros(cents: Long) = com.financio.core.model.Money(cents).toDisplayString(showCents = cents % 100 != 0L)
    return when {
        rule.minAmountCents != null && rule.maxAmountCents != null -> " · ${euros(rule.minAmountCents!!)} – ${euros(rule.maxAmountCents!!)}"
        rule.minAmountCents != null -> " · vanaf ${euros(rule.minAmountCents!!)}"
        rule.maxAmountCents != null -> " · tot ${euros(rule.maxAmountCents!!)}"
        else -> ""
    }
}

private fun matchTypeLabel(matchType: MatchType) = when (matchType) {
    MatchType.COUNTERPARTY_EXACT -> "Tegenrekening"
    MatchType.KEYWORD -> "Trefwoord"
}
