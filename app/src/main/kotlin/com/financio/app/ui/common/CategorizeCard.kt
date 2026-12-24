package com.financio.app.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financio.app.ui.theme.LocalFinancioColors
import com.financio.core.categorize.CategorySuggestion
import com.financio.core.model.Category
import com.financio.core.model.Transaction
import com.financio.core.usecase.UncategorizedGroup

/**
 * The "one tegenpartij-groep at a time" swipe/suggest/confirm card shared by the import-time
 * categorize flow ([com.financio.app.ui.importing.CategorizeScreen]) and the standalone
 * categorize-queue game over the already-imported backlog
 * ([com.financio.app.ui.categorizequeue.CategorizeQueueScreen]) — both present the exact same
 * question ("waar hoort dit bij?") over the exact same [UncategorizedGroup] shape, so this is the
 * one place that mechanic is built and tested against pixel drift between the two.
 */
@Composable
internal fun CategorizeGameHeader(index: Int, total: Int, onExit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onExit) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") }
        Text(
            "groep $index van $total",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Text(
            "Pauze",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onExit).padding(12.dp),
        )
    }
}

/**
 * [streak] is how many suggested-category confirmations in a row the player just got right - a
 * skip or a manual-alternative pick resets it to 0 (see the two screens' own onAssign/onSkip
 * wiring). Shown as a small badge that pops in once it's actually worth bragging about (2+),
 * rather than at 1 where it would just read as noise on every single first pick.
 */
@Composable
internal fun CategorizeProgressBar(doneCount: Int, total: Int, streak: Int, modifier: Modifier = Modifier) {
    Column(modifier) {
        AnimatedVisibility(visible = streak >= 2, enter = fadeIn() + scaleIn(initialScale = 0.7f)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    "$streak op rij",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        val progress by animateFloatAsState(
            targetValue = if (total <= 0) 0f else doneCount.toFloat() / total,
            animationSpec = tween(300),
            label = "categorize-progress",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.outline),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * [onSplitByKeyword] null hides "Splitsen op trefwoord" entirely - the categorize-queue game
 * leaves this out for now (a rare need for an already-persisted backlog, still reachable via that
 * transaction's own detail screen), while the import flow keeps it.
 */
@Composable
internal fun CategorizeCard(
    group: UncategorizedGroup,
    categories: List<Category>,
    suggestions: List<CategorySuggestion>,
    onAssign: (categoryId: Long, learnRule: Boolean) -> Unit,
    onSkip: () -> Unit,
    onSplitByKeyword: ((keyword: String, categoryId: Long) -> Unit)? = null,
    /** One single transaction of the group gets its own category (the rest stays on the card). Null hides that option. */
    onAssignTransaction: ((transaction: Transaction, categoryId: Long) -> Unit)? = null,
    /** Creates a category (name, colorHex) and hands back its id once it exists. Null hides "Nieuwe categorie". */
    onCreateCategory: ((name: String, colorHex: String, onCreated: (Long) -> Unit) -> Unit)? = null,
    /** The other groups still waiting, so one can be merged into this card ("Jumbo 1234" + "Jumbo 5678"). */
    otherGroups: List<UncategorizedGroup> = emptyList(),
    /** Assigns one category to this group and the [merged] ones at once. Null hides "Samenvoegen". */
    onAssignMerged: ((merged: List<UncategorizedGroup>, categoryId: Long, learnRule: Boolean) -> Unit)? = null,
) {
    // Hidden categories stay on the transactions that have them, but are never offered here.
    val categories = remember(categories) { categories.filter { !it.hidden } }
    var infoTransaction by remember(group.counterpartyName) { mutableStateOf<Transaction?>(null) }
    // What a freshly created category should be applied to: the whole group, or one transaction.
    var newCategoryFor by remember(group.counterpartyName) { mutableStateOf<Transaction?>(null) }
    var newCategoryOpen by remember(group.counterpartyName) { mutableStateOf(false) }
    var expanded by remember(group.counterpartyName) { mutableStateOf(false) }
    var showAllCategories by remember(group.counterpartyName) { mutableStateOf(false) }
    var splitting by remember(group.counterpartyName, group.count) { mutableStateOf(false) }
    var keyword by remember(group.counterpartyName, group.count) { mutableStateOf("") }
    var rememberRule by remember(group.counterpartyName) { mutableStateOf(true) }
    var mergedNames by remember(group.counterpartyName) { mutableStateOf(emptySet<String>()) }
    var mergePickerOpen by remember(group.counterpartyName) { mutableStateOf(false) }
    val mergedGroups = otherGroups.filter { it.counterpartyName in mergedNames }
    fun assignNow(categoryId: Long, learnRule: Boolean) {
        if (mergedGroups.isNotEmpty() && onAssignMerged != null) onAssignMerged(mergedGroups, categoryId, learnRule) else onAssign(categoryId, learnRule)
    }
    val allTransactions = group.transactions + mergedGroups.flatMap { it.transactions }
    val allCount = allTransactions.size
    val allTotal = com.financio.core.model.Money(allTransactions.sumOf { it.amount.cents })

    // Suggested categories first (best signal first - see CategorySuggester), then every other
    // category in its own list order - so there's always a suggestion plus up to 4 alternatives
    // even for a fresh install with no categorized history yet.
    val orderedCategoryIds = remember(categories, suggestions) {
        val ranked = suggestions.map { it.categoryId }.filter { id -> categories.any { it.id == id } }
        ranked + categories.map { it.id }.filterNot { it in ranked }
    }
    val suggestedCategory = categories.firstOrNull { it.id == orderedCategoryIds.firstOrNull() }
    val alternativeCategories = orderedCategoryIds.drop(1).take(4).mapNotNull { id -> categories.firstOrNull { it.id == id } }
    val topSuggestion = suggestions.firstOrNull { s -> categories.any { it.id == s.categoryId } }

    // "Swipe naar links = overslaan" - a plain local var, not remembered Compose state: it's only
    // ever read/written from within this same pointerInput gesture-detection coroutine, same
    // pattern as ChartsScreen's own BarChart swipe modifier.
    val swipeModifier = Modifier.pointerInput(group.counterpartyName, suggestedCategory?.id, mergedNames) {
        var draggedPx = 0f
        detectHorizontalDragGestures(
            onDragStart = { draggedPx = 0f },
            onHorizontalDrag = { change, dragAmount -> change.consume(); draggedPx += dragAmount },
            onDragEnd = {
                // Swipe left = overslaan, swipe right = neem het voorstel over (same as the big button).
                if (draggedPx <= -100.dp.toPx()) onSkip()
                else if (draggedPx >= 100.dp.toPx()) suggestedCategory?.let { assignNow(it.id, rememberRule) }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(swipeModifier)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
                    .padding(22.dp),
            ) {
                Text(
                    "WAAR HOORT DIT BIJ?",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = LocalFinancioColors.current.inkFaint,
                )
                Text(
                    (listOf(group.counterpartyName) + mergedGroups.map { it.counterpartyName }).joinToString(" + "),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    "$allCount transacties · ${allTotal.toDisplayString()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                )

                val shown = if (expanded) allTransactions else allTransactions.take(3)
                shown.forEachIndexed { index, transaction ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { infoTransaction = transaction }.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${transaction.date.toShortDisplayString()} · ${transaction.description}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Text(transaction.amount.toDisplayString(), style = MaterialTheme.typography.bodySmall)
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = "Details",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp).size(16.dp),
                        )
                    }
                }
                if (!expanded && allCount > 3) {
                    Text(
                        "Alle $allCount bekijken",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { expanded = true }.padding(top = 8.dp),
                    )
                }
            }

            if (!splitting) {
                Text(
                    "OF KIES EEN ANDERE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = LocalFinancioColors.current.inkFaint,
                    modifier = Modifier.padding(top = 20.dp, bottom = 12.dp),
                )
                val displayedAlternatives = if (showAllCategories) categories.filterNot { it.id == suggestedCategory?.id } else alternativeCategories
                displayedAlternatives.chunked(2).forEach { rowCategories ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowCategories.forEach { category ->
                            CategoryGridButton(category, modifier = Modifier.weight(1f), onClick = { assignNow(category.id, true) })
                        }
                        if (rowCategories.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                Row(Modifier.padding(top = 8.dp, bottom = 12.dp)) {
                    if (!showAllCategories && categories.size > alternativeCategories.size + 1) {
                        Text(
                            "Alle categorieën",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { showAllCategories = true }.padding(end = 20.dp),
                        )
                    }
                    // Only worth offering once there's more than one transaction to actually split -
                    // splitting a single-transaction group would just be a roundabout way to
                    // categorize it, not a real "meerdere soorten transacties" situation.
                    if (onAssignMerged != null && otherGroups.isNotEmpty()) {
                        Text(
                            if (mergedNames.isEmpty()) "Samenvoegen" else "Samenvoegen (${mergedNames.size})",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { mergePickerOpen = true }.padding(end = 20.dp),
                        )
                    }
                    if (onCreateCategory != null) {
                        Text(
                            "+ Nieuwe categorie",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { newCategoryFor = null; newCategoryOpen = true }.padding(end = 20.dp),
                        )
                    }
                    if (onSplitByKeyword != null && group.count > 1) {
                        Text(
                            "Splitsen op trefwoord",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button) { splitting = true },
                        )
                    }
                }
            } else if (onSplitByKeyword != null) {
                CategorizeKeywordSplit(
                    group = group,
                    categories = categories,
                    keyword = keyword,
                    onKeywordChange = { keyword = it },
                    onPick = { categoryId -> onSplitByKeyword(keyword, categoryId) },
                    onBack = { splitting = false },
                )
            }
        }

        if (!splitting) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 20.dp)) {
                if (suggestedCategory != null) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Onthoud ${group.counterpartyName} → ${suggestedCategory.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        FinancioSwitch(checked = rememberRule, onCheckedChange = { rememberRule = it })
                    }
                    Button(
                        onClick = { assignNow(suggestedCategory.id, rememberRule) },
                        modifier = Modifier.fillMaxWidth().height(60.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(categoryColorFor(suggestedCategory.name)))
                            Text(
                                suggestedCategory.name,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                            if (topSuggestion != null && topSuggestion.isKnownMerchant) {
                                Text(
                                    "bekende winkel",
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            } else if (topSuggestion != null && topSuggestion.matchingTransactionCount > 0) {
                                Text(
                                    if (topSuggestion.isSimilarityBased) "${topSuggestion.matchingTransactionCount}× vergelijkbaar" else "${topSuggestion.matchingTransactionCount}× eerder",
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
                Text(
                    "Overslaan",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onSkip).padding(top = 14.dp),
                )
                Text(
                    "← veeg om over te slaan · veeg → voor het voorstel",
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalFinancioColors.current.inkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }

    if (mergePickerOpen) {
        MergePickerDialog(
            current = group,
            candidates = otherGroups,
            selected = mergedNames,
            onToggle = { name -> mergedNames = if (name in mergedNames) mergedNames - name else mergedNames + name },
            onDismiss = { mergePickerOpen = false },
        )
    }

    infoTransaction?.let { transaction ->
        TransactionInfoSheet(
            transaction = transaction,
            categories = categories,
            onDismiss = { infoTransaction = null },
            onAssign = onAssignTransaction?.let { assign ->
                { categoryId -> infoTransaction = null; assign(transaction, categoryId) }
            },
            onNewCategory = if (onAssignTransaction != null && onCreateCategory != null) {
                { newCategoryFor = transaction; newCategoryOpen = true }
            } else null,
        )
    }

    if (newCategoryOpen && onCreateCategory != null) {
        NewCategoryDialog(
            onDismiss = { newCategoryOpen = false },
            onCreate = { name, colorHex ->
                val target = newCategoryFor
                newCategoryOpen = false
                infoTransaction = null
                onCreateCategory(name, colorHex) { id ->
                    if (target != null && onAssignTransaction != null) onAssignTransaction(target, id) else assignNow(id, rememberRule)
                }
            },
        )
    }
}

@Composable
private fun CategoryGridButton(category: Category, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(12.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(categoryColorFor(category.name)))
        Text(category.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 10.dp))
    }
}

/** "Splitsen op trefwoord" - the same shape as the pre-redesign inline split UI. */
@Composable
private fun CategorizeKeywordSplit(
    group: UncategorizedGroup,
    categories: List<Category>,
    keyword: String,
    onKeywordChange: (String) -> Unit,
    onPick: (categoryId: Long) -> Unit,
    onBack: () -> Unit,
) {
    val matchCount = if (keyword.isBlank()) 0 else group.transactions.count { "${it.counterpartyName} ${it.description}".contains(keyword, ignoreCase = true) }

    Column(Modifier.padding(top = 20.dp)) {
        OutlinedTextField(
            value = keyword,
            onValueChange = onKeywordChange,
            label = { Text("Woord in de omschrijving") },
            placeholder = { Text("bijv. motorrijtuigenbelasting") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        if (keyword.isNotBlank()) {
            Text(
                "Raakt nu $matchCount van de ${group.count} transacties.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Text(
            "Kies een categorie voor deze transacties:",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
        )
        categories.chunked(2).forEach { rowCategories ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowCategories.forEach { category ->
                    CategoryGridButton(
                        category,
                        modifier = Modifier.weight(1f),
                        onClick = { if (keyword.isNotBlank()) onPick(category.id) },
                    )
                }
                if (rowCategories.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text(
            "Terug",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onBack).padding(top = 8.dp),
        )
    }
}

/** Pick the other groups that belong to the same counterparty ("Jumbo 1234", "Jumbo 5678") - groups sharing the first word come first. */
@Composable
private fun MergePickerDialog(
    current: UncategorizedGroup,
    candidates: List<UncategorizedGroup>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstWord = current.counterpartyName.substringBefore(' ').lowercase()
    val sorted = candidates.sortedWith(
        compareByDescending<UncategorizedGroup> { it.counterpartyName.lowercase().startsWith(firstWord) }.thenBy { it.counterpartyName.lowercase() },
    )
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Samenvoegen met") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                sorted.forEach { other ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button) { onToggle(other.counterpartyName) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Checkbox(checked = other.counterpartyName in selected, onCheckedChange = { onToggle(other.counterpartyName) })
                        Text(other.counterpartyName, modifier = Modifier.weight(1f))
                        Text("${other.count}×", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Klaar") } },
    )
}
