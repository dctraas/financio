package com.financio.app.data.local

import android.content.Context
import com.financio.core.model.SavedTransactionFilter
import com.financio.core.model.SavedTransactionFilterSerializer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light/dark follows the device by default (SYSTEM); LIGHT/DARK pin it regardless of the device setting. */
enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** [fontScale] multiplies every sp-based text size app-wide - see [com.financio.app.ui.theme.FinancioTheme]. */
enum class TextSize(val fontScale: Float) {
    SMALL(0.9f),
    STANDARD(1.0f),
    LARGE(1.15f),
}

/** Which bottom-nav tab [com.financio.app.ui.nav.FinancioNavHost] opens on - "Instellingen"'s startpagina picker. */
enum class StartTab { VANDAAG, TRANSACTIES, INZICHT, DOELEN, MEER }

/** Row height/padding for the Transacties list - COMPACT trades whitespace for more rows on screen at once. */
enum class TransactionDensity { COMFORTABLE, COMPACT }

/** Which weekday Vandaag's "deze week"-venster (and any other calendar-week window) starts counting from. */
enum class WeekStartDay(val isoDayOfWeek: java.time.DayOfWeek) {
    MONDAY(java.time.DayOfWeek.MONDAY),
    SUNDAY(java.time.DayOfWeek.SUNDAY),
}

/**
 * Device-local app settings — not synced, not part of the encrypted transaction database.
 * SharedPreferences is fine here: there's a handful of booleans, all read once at startup.
 */
class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Sets of financial values are stored entry by entry encrypted ([PrefsCipher]); legacy plaintext entries are read as is and upgraded on the first write. */
    private fun readSecretSet(key: String): Set<String> {
        val stored = prefs.getStringSet(key, emptySet()).orEmpty()
        val plain = stored.mapNotNull(PrefsCipher::decryptOrLegacy).toSet()
        if (stored.any { !PrefsCipher.isEncrypted(it) }) writeSecretSet(key, plain)
        return plain
    }

    private fun writeSecretSet(key: String, values: Set<String>) {
        prefs.edit().putStringSet(key, values.map(PrefsCipher::encryptOrPlain).toSet()).apply()
    }

    private fun readHomeValue(): Long? {
        prefs.getString(KEY_HOME_VALUE_ENC, null)?.let { stored ->
            return PrefsCipher.decryptOrLegacy(stored)?.toLongOrNull()?.takeIf { it >= 0 }
        }
        val legacy = prefs.getLong(KEY_HOME_VALUE, -1L)
        if (legacy >= 0) {
            prefs.edit().remove(KEY_HOME_VALUE).putString(KEY_HOME_VALUE_ENC, PrefsCipher.encryptOrPlain(legacy.toString())).apply()
        }
        return legacy.takeIf { it >= 0 }
    }

    /** Set once the categories added after the first release (Kind, Hond, Supplementen, ...) have been offered to this install - so one the user deletes later doesn't come back. */
    var addedDefaultCategoriesSeeded: Boolean
        get() = prefs.getBoolean(KEY_ADDED_DEFAULT_CATEGORIES, false)
        set(value) { prefs.edit().putBoolean(KEY_ADDED_DEFAULT_CATEGORIES, value).apply() }

    /** Whether notifications show merchant names and amounts on the lock screen. Off by default: a locked phone shows a neutral text instead. */
    private val _notificationDetailsOnLockScreen = MutableStateFlow(prefs.getBoolean(KEY_NOTIFICATION_DETAILS, false))
    val notificationDetailsOnLockScreen: StateFlow<Boolean> = _notificationDetailsOnLockScreen.asStateFlow()

    fun setNotificationDetailsOnLockScreen(show: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATION_DETAILS, show).apply()
        _notificationDetailsOnLockScreen.value = show
    }

    private val _biometricLockEnabled = MutableStateFlow(prefs.getBoolean(KEY_BIOMETRIC_LOCK, DEFAULT_BIOMETRIC_LOCK))
    val biometricLockEnabled: StateFlow<Boolean> = _biometricLockEnabled.asStateFlow()

    fun setBiometricLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_LOCK, enabled).apply()
        _biometricLockEnabled.value = enabled
    }

    /**
     * Split from one combined "Meldingen" flag into its own "Budget bijna op" toggle (Instellingen,
     * schermontwerp #17) - each still needs the POST_NOTIFICATIONS runtime permission from Android
     * 13 onward, so `SettingsScreen` drives this flag and that permission request together, the
     * same way the old combined toggle did. Falls back to the legacy combined key the first time
     * it's read, so upgrading doesn't silently turn this off for someone who'd already opted in.
     */
    private val _budgetThresholdNotificationsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_BUDGET_THRESHOLD_NOTIFICATIONS, prefs.getBoolean(KEY_NOTIFICATIONS, DEFAULT_BUDGET_THRESHOLD_NOTIFICATIONS)),
    )
    val budgetThresholdNotificationsEnabled: StateFlow<Boolean> = _budgetThresholdNotificationsEnabled.asStateFlow()

    fun setBudgetThresholdNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUDGET_THRESHOLD_NOTIFICATIONS, enabled).apply()
        _budgetThresholdNotificationsEnabled.value = enabled
    }

    /** The other half of the old combined "Meldingen" flag - see [budgetThresholdNotificationsEnabled]. */
    private val _weeklyDigestEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_WEEKLY_DIGEST, prefs.getBoolean(KEY_NOTIFICATIONS, DEFAULT_WEEKLY_DIGEST)),
    )
    val weeklyDigestEnabled: StateFlow<Boolean> = _weeklyDigestEnabled.asStateFlow()

    fun setWeeklyDigestEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEEKLY_DIGEST, enabled).apply()
        _weeklyDigestEnabled.value = enabled
    }

    private val _savingsGoalAchievedNotificationsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_SAVINGS_GOAL_ACHIEVED_NOTIFICATIONS, DEFAULT_SAVINGS_GOAL_ACHIEVED_NOTIFICATIONS),
    )
    val savingsGoalAchievedNotificationsEnabled: StateFlow<Boolean> = _savingsGoalAchievedNotificationsEnabled.asStateFlow()

    fun setSavingsGoalAchievedNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SAVINGS_GOAL_ACHIEVED_NOTIFICATIONS, enabled).apply()
        _savingsGoalAchievedNotificationsEnabled.value = enabled
    }

    private val _unusualTransactionNotificationsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_UNUSUAL_TRANSACTION_NOTIFICATIONS, DEFAULT_UNUSUAL_TRANSACTION_NOTIFICATIONS),
    )
    val unusualTransactionNotificationsEnabled: StateFlow<Boolean> = _unusualTransactionNotificationsEnabled.asStateFlow()

    fun setUnusualTransactionNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UNUSUAL_TRANSACTION_NOTIFICATIONS, enabled).apply()
        _unusualTransactionNotificationsEnabled.value = enabled
    }

    /** "Plan je week" - zondagavond, uit per default net als het weekoverzicht. */
    private val _sundayPlanningNotificationsEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_SUNDAY_PLANNING_NOTIFICATIONS, DEFAULT_SUNDAY_PLANNING_NOTIFICATIONS),
    )
    val sundayPlanningNotificationsEnabled: StateFlow<Boolean> = _sundayPlanningNotificationsEnabled.asStateFlow()

    fun setSundayPlanningNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SUNDAY_PLANNING_NOTIFICATIONS, enabled).apply()
        _sundayPlanningNotificationsEnabled.value = enabled
    }

    /**
     * Counterparty names the user marked "dit is een overboeking" (own accounts) - a later import
     * marks new transactions from them as transfers right away. Stored lowercase.
     */
    val transferCounterparties: Set<String>
        get() = prefs.getStringSet(KEY_TRANSFER_COUNTERPARTIES, emptySet()).orEmpty()

    fun setCounterpartyIsTransfer(counterpartyName: String, isTransfer: Boolean) {
        val key = counterpartyName.trim().lowercase()
        val updated = if (isTransfer) transferCounterparties + key else transferCounterparties - key
        prefs.edit().putStringSet(KEY_TRANSFER_COUNTERPARTIES, updated).apply()
    }

    /** Target for the noodbuffer-meter on Vandaag, in months of vaste lasten (default 3). */
    private val _bufferTargetMonths = MutableStateFlow(prefs.getInt(KEY_BUFFER_TARGET_MONTHS, 3))
    val bufferTargetMonths: StateFlow<Int> = _bufferTargetMonths.asStateFlow()

    fun setBufferTargetMonths(months: Int) {
        prefs.edit().putInt(KEY_BUFFER_TARGET_MONTHS, months).apply()
        _bufferTargetMonths.value = months
    }

    /** Which account group the spending screens show: null = all, otherwise [com.financio.core.model.AccountGroup]'s ordinal. */
    private val _accountGroupFilter = MutableStateFlow<com.financio.core.model.AccountGroup?>(
        com.financio.core.model.AccountGroup.entries.getOrNull(prefs.getInt(KEY_ACCOUNT_GROUP_FILTER, -1)),
    )
    val accountGroupFilter: StateFlow<com.financio.core.model.AccountGroup?> = _accountGroupFilter.asStateFlow()

    fun setAccountGroupFilter(group: com.financio.core.model.AccountGroup?) {
        prefs.edit().putInt(KEY_ACCOUNT_GROUP_FILTER, group?.ordinal ?: -1).apply()
        _accountGroupFilter.value = group
    }

    /** The people on the shared accounts ("Huishouden"), in the order the user added them. */
    private val _householdMembers = MutableStateFlow(
        prefs.getString(KEY_HOUSEHOLD_MEMBERS, "").orEmpty().split(MEMBER_SEPARATOR).filter { it.isNotBlank() },
    )
    val householdMembers: StateFlow<List<String>> = _householdMembers.asStateFlow()

    fun addHouseholdMember(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || _householdMembers.value.any { it.equals(trimmed, ignoreCase = true) }) return
        saveHouseholdMembers(_householdMembers.value + trimmed)
    }

    fun removeHouseholdMember(name: String) = saveHouseholdMembers(_householdMembers.value - name)

    private fun saveHouseholdMembers(members: List<String>) {
        prefs.edit().putString(KEY_HOUSEHOLD_MEMBERS, members.joinToString(MEMBER_SEPARATOR.toString())).apply()
        _householdMembers.value = members
    }

    /** Planned items (energy settlement, waterschap, a bonus...) - see [com.financio.core.usecase.PlannedItem]. */
    private val _plannedItems = MutableStateFlow(
        com.financio.core.usecase.PlannedItem.decodeAll(readSecretSet(KEY_PLANNED_ITEMS)),
    )
    val plannedItems: StateFlow<List<com.financio.core.usecase.PlannedItem>> = _plannedItems.asStateFlow()

    fun addPlannedItem(item: com.financio.core.usecase.PlannedItem) = savePlannedItems(_plannedItems.value + item)

    fun removePlannedItem(id: String) = savePlannedItems(_plannedItems.value.filter { it.id != id })

    private fun savePlannedItems(items: List<com.financio.core.usecase.PlannedItem>) {
        val sorted = items.sortedBy { it.firstDate }
        writeSecretSet(KEY_PLANNED_ITEMS, sorted.map { com.financio.core.usecase.PlannedItem.encode(it) }.toSet())
        _plannedItems.value = sorted
    }

    /** Whether the cashflow forecast subtracts what savings goals with a streefdatum ask per month. */
    private val _forecastIncludesSavings = MutableStateFlow(prefs.getBoolean(KEY_FORECAST_SAVINGS, true))
    val forecastIncludesSavings: StateFlow<Boolean> = _forecastIncludesSavings.asStateFlow()

    fun setForecastIncludesSavings(include: Boolean) {
        prefs.edit().putBoolean(KEY_FORECAST_SAVINGS, include).apply()
        _forecastIncludesSavings.value = include
    }

    /** "Altijd Dennis voor Albert Heijn": lower-case counterparty name -> household member, applied on shared accounts. */
    private val _householdPersonRules = MutableStateFlow(
        readSecretSet(KEY_HOUSEHOLD_RULES).mapNotNull { entry ->
            val split = entry.indexOf(MEMBER_SEPARATOR)
            if (split <= 0) null else entry.substring(0, split) to entry.substring(split + 1)
        }.toMap(),
    )
    val householdPersonRules: StateFlow<Map<String, String>> = _householdPersonRules.asStateFlow()

    /** [person] null removes the rule. */
    fun setHouseholdPersonRule(counterpartyName: String, person: String?) {
        val key = counterpartyName.trim().lowercase()
        if (key.isEmpty()) return
        val updated = if (person == null) _householdPersonRules.value - key else _householdPersonRules.value + (key to person)
        writeSecretSet(KEY_HOUSEHOLD_RULES, updated.map { (name, who) -> "$name$MEMBER_SEPARATOR$who" }.toSet())
        _householdPersonRules.value = updated
    }

    /** Everything below that is not in the database, for the back-up file. */
    fun toSettingsExport() = com.financio.core.backup.SettingsExport(
        plannedItems = _plannedItems.value.map { com.financio.core.backup.PlannedItemExport(it.id, it.label, it.amount.cents, it.firstDate.toString(), it.everyMonths) },
        householdMembers = _householdMembers.value,
        householdPersonRules = _householdPersonRules.value,
        homeValueCents = _homeValueCents.value,
        forecastIncludesSavings = _forecastIncludesSavings.value,
        fixedCostOverrides = _fixedCostOverrides.value,
        dismissedSubscriptionNames = _dismissedSubscriptionNames.value.toList(),
        dismissedIncomeNames = _dismissedIncomeNames.value.toList(),
    )

    /** Additive, like the rest of the restore: whatever is already set here wins, the file only fills gaps. */
    fun mergeSettings(settings: com.financio.core.backup.SettingsExport) {
        settings.householdMembers.forEach { addHouseholdMember(it) }
        val knownIds = _plannedItems.value.map { it.id }.toSet()
        settings.plannedItems.filter { it.id !in knownIds }.forEach { export ->
            val date = runCatching { java.time.LocalDate.parse(export.firstDate) }.getOrNull() ?: return@forEach
            addPlannedItem(com.financio.core.usecase.PlannedItem(export.id, export.label, com.financio.core.model.Money(export.amountCents), date, export.everyMonths))
        }
        settings.householdPersonRules.forEach { (name, person) -> if (name !in _householdPersonRules.value) setHouseholdPersonRule(name, person) }
        settings.fixedCostOverrides.forEach { (name, cents) -> if (name !in _fixedCostOverrides.value) setFixedCostOverride(name, cents) }
        settings.dismissedSubscriptionNames.filter { it !in _dismissedSubscriptionNames.value }.forEach { dismissSubscription(it) }
        settings.dismissedIncomeNames.filter { it !in _dismissedIncomeNames.value }.forEach { dismissIncome(it) }
        if (_homeValueCents.value == null && settings.homeValueCents != null) setHomeValueCents(settings.homeValueCents)
    }

    /** What the house is worth, typed by hand (cents), or null. */
    private val _homeValueCents = MutableStateFlow(readHomeValue())
    val homeValueCents: StateFlow<Long?> = _homeValueCents.asStateFlow()

    fun setHomeValueCents(cents: Long?) {
        prefs.edit().remove(KEY_HOME_VALUE).putString(KEY_HOME_VALUE_ENC, PrefsCipher.encryptOrPlain((cents ?: -1L).toString())).apply()
        _homeValueCents.value = cents
    }

    /** Recurring incomes the user said are not income (a repayment from a friend, say), by counterparty name. */
    private val _dismissedIncomeNames = MutableStateFlow(prefs.getStringSet(KEY_DISMISSED_INCOME, emptySet()).orEmpty())
    val dismissedIncomeNames: StateFlow<Set<String>> = _dismissedIncomeNames.asStateFlow()

    fun dismissIncome(counterpartyName: String) {
        val updated = _dismissedIncomeNames.value + counterpartyName
        prefs.edit().putStringSet(KEY_DISMISSED_INCOME, updated).apply()
        _dismissedIncomeNames.value = updated
    }

    /** After how many days without a new import Financio reminds you (notification + Vandaag card); 0 = no reminder, Vandaag's card still uses 7 days. */
    private val _importReminderDays = MutableStateFlow(prefs.getInt(KEY_IMPORT_REMINDER_DAYS, 0))
    val importReminderDays: StateFlow<Int> = _importReminderDays.asStateFlow()

    fun setImportReminderDays(days: Int) {
        prefs.edit().putInt(KEY_IMPORT_REMINDER_DAYS, days).apply()
        _importReminderDays.value = days
    }

    /** ISO date of the last import reminder notification, so it never repeats more than every few days. */
    var lastImportReminderDate: String?
        get() = prefs.getString(KEY_LAST_IMPORT_REMINDER, null)
        set(value) { prefs.edit().putString(KEY_LAST_IMPORT_REMINDER, value).apply() }

    /** Transactions the user dismissed from Vandaag's "Ongebruikelijke transactie" card with "Klopt". */
    private val _dismissedUnusualIds = MutableStateFlow(
        prefs.getStringSet(KEY_DISMISSED_UNUSUAL, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
    )
    val dismissedUnusualIds: StateFlow<Set<Long>> = _dismissedUnusualIds.asStateFlow()

    fun dismissUnusual(transactionId: Long) {
        val updated = _dismissedUnusualIds.value + transactionId
        prefs.edit().putStringSet(KEY_DISMISSED_UNUSUAL, updated.map { it.toString() }.toSet()).apply()
        _dismissedUnusualIds.value = updated
    }

    /** Categories that never trigger [com.financio.app.notifications.BudgetThresholdNotifier], stored as string-encoded ids same as [confirmedSubscriptionNames]'s string-set approach. */
    private val _mutedBudgetCategoryIds = MutableStateFlow(
        prefs.getStringSet(KEY_MUTED_BUDGET_CATEGORY_IDS, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
    )
    val mutedBudgetCategoryIds: StateFlow<Set<Long>> = _mutedBudgetCategoryIds.asStateFlow()

    fun setBudgetCategoryMuted(categoryId: Long, muted: Boolean) {
        val updated = if (muted) _mutedBudgetCategoryIds.value + categoryId else _mutedBudgetCategoryIds.value - categoryId
        prefs.edit().putStringSet(KEY_MUTED_BUDGET_CATEGORY_IDS, updated.map { it.toString() }.toSet()).apply()
        _mutedBudgetCategoryIds.value = updated
    }

    /**
     * "Bedragen verbergen tot je de app ontgrendelt" (Instellingen, schermontwerp #17) - stored and
     * toggleable now, like [monthStartDay] before the screens that actually compute month
     * boundaries were updated to use it. Actually masking every amount across Vandaag, Transacties,
     * Budget etc. is a real cross-cutting change of its own, worth its own pass rather than folded
     * blind into this one.
     */
    private val _hideAmountsEnabled = MutableStateFlow(prefs.getBoolean(KEY_HIDE_AMOUNTS, DEFAULT_HIDE_AMOUNTS))
    val hideAmountsEnabled: StateFlow<Boolean> = _hideAmountsEnabled.asStateFlow()

    fun setHideAmountsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_AMOUNTS, enabled).apply()
        _hideAmountsEnabled.value = enabled
    }

    private val _themeMode = MutableStateFlow(
        prefs.getString(KEY_THEME_MODE, null)?.let { stored ->
            runCatching { ThemeMode.valueOf(stored) }.getOrNull()
        } ?: DEFAULT_THEME_MODE,
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    private val _textSize = MutableStateFlow(
        prefs.getString(KEY_TEXT_SIZE, null)?.let { stored ->
            runCatching { TextSize.valueOf(stored) }.getOrNull()
        } ?: DEFAULT_TEXT_SIZE,
    )
    val textSize: StateFlow<TextSize> = _textSize.asStateFlow()

    fun setTextSize(size: TextSize) {
        prefs.edit().putString(KEY_TEXT_SIZE, size.name).apply()
        _textSize.value = size
    }

    /**
     * Stored, and shown in Meer, but NOT YET wired into how a "month" is computed anywhere else
     * (Budget/Inzicht/Vaste lasten still use calendar months via `YearMonth`/SQL `date LIKE
     * 'yyyy-MM-%'`). Doing that properly means replacing those string-match queries with real
     * date-range comparisons everywhere a month boundary is used — a change worth doing carefully,
     * with its own review, rather than folded blind into this redesign pass. The preference exists
     * now so the setting itself doesn't have to be re-added later.
     */
    private val _monthStartDay = MutableStateFlow(prefs.getInt(KEY_MONTH_START_DAY, DEFAULT_MONTH_START_DAY))
    val monthStartDay: StateFlow<Int> = _monthStartDay.asStateFlow()

    fun setMonthStartDay(day: Int) {
        val clamped = day.coerceIn(1, 28) // 28 so it's a valid day in every month, including February
        prefs.edit().putInt(KEY_MONTH_START_DAY, clamped).apply()
        _monthStartDay.value = clamped
    }

    private val _startTab = MutableStateFlow(
        prefs.getString(KEY_START_TAB, null)?.let { stored -> runCatching { StartTab.valueOf(stored) }.getOrNull() } ?: DEFAULT_START_TAB,
    )
    val startTab: StateFlow<StartTab> = _startTab.asStateFlow()

    fun setStartTab(tab: StartTab) {
        prefs.edit().putString(KEY_START_TAB, tab.name).apply()
        _startTab.value = tab
    }

    private val _transactionDensity = MutableStateFlow(
        prefs.getString(KEY_TRANSACTION_DENSITY, null)?.let { stored -> runCatching { TransactionDensity.valueOf(stored) }.getOrNull() }
            ?: DEFAULT_TRANSACTION_DENSITY,
    )
    val transactionDensity: StateFlow<TransactionDensity> = _transactionDensity.asStateFlow()

    fun setTransactionDensity(density: TransactionDensity) {
        prefs.edit().putString(KEY_TRANSACTION_DENSITY, density.name).apply()
        _transactionDensity.value = density
    }

    private val _weekStartDay = MutableStateFlow(
        prefs.getString(KEY_WEEK_START_DAY, null)?.let { stored -> runCatching { WeekStartDay.valueOf(stored) }.getOrNull() } ?: DEFAULT_WEEK_START_DAY,
    )
    val weekStartDay: StateFlow<WeekStartDay> = _weekStartDay.asStateFlow()

    fun setWeekStartDay(day: WeekStartDay) {
        prefs.edit().putString(KEY_WEEK_START_DAY, day.name).apply()
        _weekStartDay.value = day
    }

    /** "Toon centen" - off rounds every prominent amount down to whole euros via [com.financio.core.model.Money.toDisplayString]'s own showCents param. */
    private val _showCentsEnabled = MutableStateFlow(prefs.getBoolean(KEY_SHOW_CENTS, DEFAULT_SHOW_CENTS))
    val showCentsEnabled: StateFlow<Boolean> = _showCentsEnabled.asStateFlow()

    fun setShowCentsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_CENTS, enabled).apply()
        _showCentsEnabled.value = enabled
    }

    /**
     * The Vaste lasten screen's "twijfelgeval" yes/no answers, keyed by counterparty name — kept
     * here as two plain string sets rather than a new Room table/migration, since this is a
     * lightweight per-device preference (not transaction data) closer in spirit to
     * [themeMode] than to anything in the encrypted database.
     */
    private val _confirmedSubscriptionNames = MutableStateFlow(prefs.getStringSet(KEY_CONFIRMED_SUBSCRIPTIONS, emptySet()).orEmpty())
    val confirmedSubscriptionNames: StateFlow<Set<String>> = _confirmedSubscriptionNames.asStateFlow()

    private val _dismissedSubscriptionNames = MutableStateFlow(prefs.getStringSet(KEY_DISMISSED_SUBSCRIPTIONS, emptySet()).orEmpty())
    val dismissedSubscriptionNames: StateFlow<Set<String>> = _dismissedSubscriptionNames.asStateFlow()

    /** Corrected per-billing amounts for vaste lasten, as "cents:name" entries (see FixedCosts.encodeOverride). */
    private val _fixedCostOverrides = MutableStateFlow(
        com.financio.core.usecase.FixedCosts.decodeOverrides(prefs.getStringSet(KEY_FIXED_COST_OVERRIDES, emptySet()).orEmpty()),
    )
    val fixedCostOverrides: StateFlow<Map<String, Long>> = _fixedCostOverrides.asStateFlow()

    /** [cents] null goes back to the automatically detected amount. */
    fun setFixedCostOverride(counterpartyName: String, cents: Long?) {
        val updated = if (cents == null) _fixedCostOverrides.value - counterpartyName else _fixedCostOverrides.value + (counterpartyName to cents)
        prefs.edit().putStringSet(KEY_FIXED_COST_OVERRIDES, updated.map { (name, value) -> com.financio.core.usecase.FixedCosts.encodeOverride(name, value) }.toSet()).apply()
        _fixedCostOverrides.value = updated
    }

    /** Transfer suggestions the user waved away on Vandaag (both transaction ids of a pair, or one for an own-IBAN hit). */
    private val _dismissedTransferSuggestionIds = MutableStateFlow(
        prefs.getStringSet(KEY_DISMISSED_TRANSFER_SUGGESTIONS, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
    )
    val dismissedTransferSuggestionIds: StateFlow<Set<Long>> = _dismissedTransferSuggestionIds.asStateFlow()

    fun dismissTransferSuggestions(transactionIds: Collection<Long>) {
        val updated = _dismissedTransferSuggestionIds.value + transactionIds
        prefs.edit().putStringSet(KEY_DISMISSED_TRANSFER_SUGGESTIONS, updated.map { it.toString() }.toSet()).apply()
        _dismissedTransferSuggestionIds.value = updated
    }

    /** "Ja, dit is een vast lastje" — moves [counterpartyName] out of "twijfelgeval" for good. */
    fun confirmSubscription(counterpartyName: String) {
        val updated = _confirmedSubscriptionNames.value + counterpartyName
        prefs.edit().putStringSet(KEY_CONFIRMED_SUBSCRIPTIONS, updated).apply()
        _confirmedSubscriptionNames.value = updated
        if (counterpartyName in _dismissedSubscriptionNames.value) {
            val updatedDismissed = _dismissedSubscriptionNames.value - counterpartyName
            prefs.edit().putStringSet(KEY_DISMISSED_SUBSCRIPTIONS, updatedDismissed).apply()
            _dismissedSubscriptionNames.value = updatedDismissed
        }
    }

    /** "Nee, dit is geen abonnement" — stops asking about [counterpartyName] again. */
    fun dismissSubscription(counterpartyName: String) {
        val updated = _dismissedSubscriptionNames.value + counterpartyName
        prefs.edit().putStringSet(KEY_DISMISSED_SUBSCRIPTIONS, updated).apply()
        _dismissedSubscriptionNames.value = updated
    }

    /**
     * Inzicht's "waar komt dit vandaan?" merchant-grouping confirmations (see MerchantGrouper in
     * :core) - a raw counterparty name -> the canonical chain name the user agreed it belongs
     * under, e.g. "Albert Heijn 2200 Gorinchem NLD" -> "Albert Heijn". A SharedPreferences string
     * set can't store a map directly, so each entry is packed as "raw<sep>canonical" using
     * [MERCHANT_ALIAS_SEPARATOR] - an unprintable control character no real counterparty name is
     * remotely likely to contain, unlike a plain comma or pipe a shop name might genuinely use.
     */
    private val _confirmedMerchantAliases = MutableStateFlow(loadMerchantAliases())
    val confirmedMerchantAliases: StateFlow<Map<String, String>> = _confirmedMerchantAliases.asStateFlow()

    /** Canonical names the user said "nee" to grouping under - keyed by canonical name, not by the raw names involved, so the suggestion doesn't reappear even if a new branch of the same chain shows up later. */
    private val _dismissedMerchantGroups = MutableStateFlow(prefs.getStringSet(KEY_DISMISSED_MERCHANT_GROUPS, emptySet()).orEmpty())
    val dismissedMerchantGroups: StateFlow<Set<String>> = _dismissedMerchantGroups.asStateFlow()

    private fun loadMerchantAliases(): Map<String, String> =
        prefs.getStringSet(KEY_CONFIRMED_MERCHANT_ALIASES, emptySet()).orEmpty()
            .mapNotNull { entry ->
                val parts = entry.split(MERCHANT_ALIAS_SEPARATOR, limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()

    private fun persistMerchantAliases(aliases: Map<String, String>) {
        val encoded = aliases.map { (raw, canonical) -> "$raw$MERCHANT_ALIAS_SEPARATOR$canonical" }.toSet()
        prefs.edit().putStringSet(KEY_CONFIRMED_MERCHANT_ALIASES, encoded).apply()
    }

    /** "Ja, dit is dezelfde tegenpartij" — every name in [rawNames] resolves to [canonicalName] from now on, everywhere a counterparty is grouped. */
    fun confirmMerchantGroup(canonicalName: String, rawNames: List<String>) {
        val updated = _confirmedMerchantAliases.value + rawNames.associateWith { canonicalName }
        persistMerchantAliases(updated)
        _confirmedMerchantAliases.value = updated
        if (canonicalName in _dismissedMerchantGroups.value) {
            val updatedDismissed = _dismissedMerchantGroups.value - canonicalName
            prefs.edit().putStringSet(KEY_DISMISSED_MERCHANT_GROUPS, updatedDismissed).apply()
            _dismissedMerchantGroups.value = updatedDismissed
        }
    }

    /** "Nee, dit zijn verschillende tegenpartijen" — stops suggesting [canonicalName] as a merge again. */
    fun dismissMerchantGroup(canonicalName: String) {
        val updated = _dismissedMerchantGroups.value + canonicalName
        prefs.edit().putStringSet(KEY_DISMISSED_MERCHANT_GROUPS, updated).apply()
        _dismissedMerchantGroups.value = updated
    }

    /** Un-aliases just [rawName], leaving any other names still mapped to the same canonical untouched — the Tegenpartijen screen's per-member "verwijderen" action, distinct from [dismissMerchantGroup]'s whole-suggestion "nee". */
    fun removeMerchantAlias(rawName: String) {
        val updated = _confirmedMerchantAliases.value - rawName
        persistMerchantAliases(updated)
        _confirmedMerchantAliases.value = updated
    }

    /**
     * Spaardoelen' proactieve "vervolgdoel instellen?" prompt fires once per achieved goal - the
     * id of every goal it has already been shown (and handled, either way) for, so revisiting
     * Doelen doesn't re-ask about the same achieved goal on every screen open. Same string-encoded
     * id-set approach as [mutedBudgetCategoryIds].
     */
    private val _goalFollowupHandledIds = MutableStateFlow(
        prefs.getStringSet(KEY_GOAL_FOLLOWUP_HANDLED_IDS, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
    )
    val goalFollowupHandledIds: StateFlow<Set<Long>> = _goalFollowupHandledIds.asStateFlow()

    fun markGoalFollowupHandled(goalId: Long) {
        val updated = _goalFollowupHandledIds.value + goalId
        prefs.edit().putStringSet(KEY_GOAL_FOLLOWUP_HANDLED_IDS, updated.map { it.toString() }.toSet()).apply()
        _goalFollowupHandledIds.value = updated
    }

    /**
     * Transacties' "opgeslagen filters" — named snapshots of the search/category/amount/date
     * filter controls (see [SavedTransactionFilter]), stored as one JSON blob via
     * [SavedTransactionFilterSerializer] rather than a Room table: this is a device-local
     * convenience list, not data anyone needs to query or back up transaction-by-transaction.
     */
    private val _savedTransactionFilters = MutableStateFlow(
        SavedTransactionFilterSerializer.decode(prefs.getString(KEY_SAVED_TRANSACTION_FILTERS, null).orEmpty()),
    )
    val savedTransactionFilters: StateFlow<List<SavedTransactionFilter>> = _savedTransactionFilters.asStateFlow()

    private fun persistSavedTransactionFilters(filters: List<SavedTransactionFilter>) {
        prefs.edit().putString(KEY_SAVED_TRANSACTION_FILTERS, SavedTransactionFilterSerializer.encode(filters)).apply()
        _savedTransactionFilters.value = filters
    }

    /** Adds a new filter, or replaces an existing one with the same id (editing "opslaan" over an already-saved filter). */
    fun saveTransactionFilter(filter: SavedTransactionFilter) {
        persistSavedTransactionFilters(_savedTransactionFilters.value.filterNot { it.id == filter.id } + filter)
    }

    fun deleteTransactionFilter(id: Long) {
        persistSavedTransactionFilters(_savedTransactionFilters.value.filterNot { it.id == id })
    }

    /** Vandaag's quick-access chip row - toggled from the same filter list Transacties manages. */
    fun setTransactionFilterPinned(id: Long, pinned: Boolean) {
        persistSavedTransactionFilters(_savedTransactionFilters.value.map { if (it.id == id) it.copy(pinnedOnVandaag = pinned) else it })
    }

    companion object {
        /** For code without an [AppPreferences] instance (workers, [com.financio.app.notifications.NotificationHelper]). */
        fun readNotificationDetailsOnLockScreen(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_NOTIFICATION_DETAILS, false)

        private const val PREFS_NAME = "financio_settings"
        private const val KEY_ADDED_DEFAULT_CATEGORIES = "added_default_categories_seeded"
        private const val KEY_TRANSFER_COUNTERPARTIES = "transfer_counterparties"
        private const val KEY_IMPORT_REMINDER_DAYS = "import_reminder_days"
        private const val KEY_BUFFER_TARGET_MONTHS = "buffer_target_months"
        private const val KEY_ACCOUNT_GROUP_FILTER = "account_group_filter"
        private const val KEY_HOUSEHOLD_MEMBERS = "household_members"
        private const val KEY_DISMISSED_INCOME = "dismissed_income_names"
        private const val KEY_PLANNED_ITEMS = "planned_items"
        private const val KEY_FORECAST_SAVINGS = "forecast_includes_savings"
        private const val KEY_HOUSEHOLD_RULES = "household_person_rules"
        private const val KEY_HOME_VALUE = "home_value_cents"
        private const val KEY_HOME_VALUE_ENC = "home_value_enc"
        private const val MEMBER_SEPARATOR = '\u001F'
        private const val KEY_LAST_IMPORT_REMINDER = "last_import_reminder_date"
        private const val KEY_DISMISSED_UNUSUAL = "dismissed_unusual_transaction_ids"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock_enabled"
        private const val KEY_NOTIFICATION_DETAILS = "notification_details_lock_screen"
        /** Legacy combined flag, kept only as a one-time upgrade fallback - see [budgetThresholdNotificationsEnabled]/[weeklyDigestEnabled]. */
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_BUDGET_THRESHOLD_NOTIFICATIONS = "budget_threshold_notifications_enabled"
        private const val KEY_WEEKLY_DIGEST = "weekly_digest_enabled"
        private const val KEY_HIDE_AMOUNTS = "hide_amounts_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_TEXT_SIZE = "text_size"
        private const val KEY_MONTH_START_DAY = "month_start_day"
        private const val KEY_START_TAB = "start_tab"
        private const val KEY_TRANSACTION_DENSITY = "transaction_density"
        private const val KEY_WEEK_START_DAY = "week_start_day"
        private const val KEY_SHOW_CENTS = "show_cents_enabled"
        private const val KEY_SAVINGS_GOAL_ACHIEVED_NOTIFICATIONS = "savings_goal_achieved_notifications_enabled"
        private const val KEY_UNUSUAL_TRANSACTION_NOTIFICATIONS = "unusual_transaction_notifications_enabled"
        private const val KEY_SUNDAY_PLANNING_NOTIFICATIONS = "sunday_planning_notifications_enabled"
        private const val KEY_MUTED_BUDGET_CATEGORY_IDS = "muted_budget_category_ids"
        private const val KEY_GOAL_FOLLOWUP_HANDLED_IDS = "goal_followup_handled_ids"
        private const val KEY_CONFIRMED_SUBSCRIPTIONS = "confirmed_subscription_names"
        private const val KEY_DISMISSED_SUBSCRIPTIONS = "dismissed_subscription_names"
        private const val KEY_FIXED_COST_OVERRIDES = "fixed_cost_overrides"
        private const val KEY_DISMISSED_TRANSFER_SUGGESTIONS = "dismissed_transfer_suggestion_ids"
        private const val KEY_CONFIRMED_MERCHANT_ALIASES = "confirmed_merchant_aliases"
        private const val KEY_DISMISSED_MERCHANT_GROUPS = "dismissed_merchant_groups"
        private const val KEY_SAVED_TRANSACTION_FILTERS = "saved_transaction_filters"
        private const val MERCHANT_ALIAS_SEPARATOR = "\u0001"
        // On by default for a finance app — matches the architecture doc's security section.
        private const val DEFAULT_BIOMETRIC_LOCK = true
        // Matches the schermontwerp: "Budget bijna op" on, "Weekoverzicht" off by default.
        private const val DEFAULT_BUDGET_THRESHOLD_NOTIFICATIONS = true
        private const val DEFAULT_WEEKLY_DIGEST = false
        private const val DEFAULT_HIDE_AMOUNTS = false
        private val DEFAULT_THEME_MODE = ThemeMode.SYSTEM
        private val DEFAULT_TEXT_SIZE = TextSize.STANDARD
        private const val DEFAULT_MONTH_START_DAY = 1
        private val DEFAULT_START_TAB = StartTab.VANDAAG
        private val DEFAULT_TRANSACTION_DENSITY = TransactionDensity.COMFORTABLE
        private val DEFAULT_WEEK_START_DAY = WeekStartDay.MONDAY
        // Matches every existing screen's own hardcoded behavior today - opting in to rounder
        // numbers is something someone turns on, not a change sprung on existing installs.
        private const val DEFAULT_SHOW_CENTS = true
        private const val DEFAULT_SAVINGS_GOAL_ACHIEVED_NOTIFICATIONS = true
        private const val DEFAULT_UNUSUAL_TRANSACTION_NOTIFICATIONS = true
        private const val DEFAULT_SUNDAY_PLANNING_NOTIFICATIONS = false
    }
}
