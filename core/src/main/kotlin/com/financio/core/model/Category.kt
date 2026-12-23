package com.financio.core.model

data class Account(
    val id: Long = 0,
    val name: String,
    val ibanMasked: String,
    /** Hidden from the accounts list's day-to-day view without deleting its (real) transaction history — e.g. a closed account. */
    val hidden: Boolean = false,
    /** Left out of every cross-account total (Meer's tile, Vermogen) without hiding the account itself — e.g. a shared account where only part of the balance is really yours. */
    val excludedFromTotal: Boolean = false,
    /**
     * A user-typed balance for an account whose imports carry no [Transaction.balanceAfter] at
     * all (an MT940 export with no closing-balance record, say) - the account's balance is
     * "onbekend" rather than a silently-wrong €0 until this is filled in. Ignored once a real
     * balanceAfter exists; see AccountBalance.resolve.
     */
    val manualBalance: Money? = null,
    /**
     * The raw account identifier a file import reported for this account (an IBAN, or an
     * internal ING code for an account with none visible, like "L866-14401") — internal-only,
     * never shown to the user. Distinct from [ibanMasked], which is a user-typed, deliberately
     * masked display string and can't reliably be matched against an import file. Null until a
     * successful import learns it, either by user confirmation (a newly detected account) or by
     * backfilling a pre-existing account's first import after upgrading.
     */
    val importIdentifier: String? = null,
    /** "Privé", "Gezamenlijk" or "Zakelijk" - Rekeningen lists accounts under these headings, each with its own subtotal. Added in schema v10. */
    val group: AccountGroup = AccountGroup.PRIVE,
)

enum class AccountGroup(val label: String) {
    PRIVE("Privé"),
    GEZAMENLIJK("Gezamenlijk"),
    ZAKELIJK("Zakelijk"),
}

data class Category(
    val id: Long = 0,
    val name: String,
    val colorHex: String,
    val parentId: Long? = null,
    /** Hidden from every category picker (categorizing, filters to pick from) without deleting it - transactions already in it keep it. */
    val hidden: Boolean = false,
    /** Key of one of the icons the category picker offers (see the app's CategoryIcons), or null for the default glyph. Added in schema v10. */
    val icon: String? = null,
    /** True once the user picked [colorHex] themselves - until then the category keeps its built-in identity color. Added in schema v10. */
    val colorCustom: Boolean = false,
)

enum class MatchType { COUNTERPARTY_EXACT, KEYWORD }

/** A categorization rule. Lower [priority] number wins when several rules match. */
data class CategoryRule(
    val id: Long = 0,
    val categoryId: Long,
    val matchType: MatchType,
    val pattern: String,
    val priority: Int,
    /** Optional amount window on the transaction's absolute amount (cents): the rule only fires when the amount is at least this. Added in schema v10. */
    val minAmountCents: Long? = null,
    /** ...and at most this. Both null = any amount, like every rule before v10. */
    val maxAmountCents: Long? = null,
) {
    val hasAmountWindow: Boolean get() = minAmountCents != null || maxAmountCents != null
}
