package com.financio.app.ui.theme

import androidx.compose.ui.graphics.Color

// Redesigned palette (Claude Design pass, September 2026): warm paper instead of cool gray, one
// deep forest green as the only brand accent, ochre and clay for status — replacing the earlier
// cooler green/amber/rose set. See Theme.kt for how these map onto every Material3 role.

/**
 * Without this shared interface, `if (darkTheme) FinancioColorsDark else FinancioColorsLight`
 * in Theme.kt infers as `Any` — the two objects have no common supertype otherwise — and every
 * `tokens.xxx` property access fails to resolve.
 */
interface FinancioColorTokens {
    val background: Color
    val surface: Color
    val surfaceAlt: Color
    val ink: Color
    val inkSoft: Color
    val inkFaint: Color
    val line: Color
    val lineFaint: Color
    /** Border of things you operate (invoerveld, selectievakje): at least 3:1 against the background. */
    val lineStrong: Color
    val accent: Color
    val accentSoft: Color
    val onAccent: Color
    val onAccentSoft: Color
    val amber: Color
    val amberSoft: Color
    val onAmber: Color
    val onAmberSoft: Color
    val rose: Color
    val roseSoft: Color
    val onRose: Color
    val onRoseSoft: Color
    /** Limoengroen accent voor het ene "doe dit nu"-moment per scherm (herontwerp fase 1). */
    val highlight: Color
    val onHighlight: Color
}

object FinancioColorsLight : FinancioColorTokens {
    // Both corrected in the September 2026 layout-redesign handoff: background a touch less
    // yellow, inkFaint darkened because the old value fell short of 4.5:1 for small text.
    override val background = Color(0xFFF5F3EC) // warm paper
    override val surface = Color(0xFFFFFFFF)
    override val surfaceAlt = Color(0xFFE8E3D3)
    override val ink = Color(0xFF14201B)
    override val inkSoft = Color(0xFF55605A)
    override val inkFaint = Color(0xFF66706A)
    override val line = Color(0xFFE6E1D3)
    override val lineFaint = Color(0xFFEEEADD)
    override val lineStrong = Color(0xFF80847B)
    override val accent = Color(0xFF0B5D45) // deep bosgroen — the one brand accent
    override val accentSoft = Color(0xFFD7F2E3)
    override val onAccent = Color(0xFFFFFFFF)
    override val onAccentSoft = Color(0xFF0B3D2C)
    override val amber = Color(0xFF8A5F0F) // oker — "let op" status
    override val amberSoft = Color(0xFFFBEBC8)
    override val onAmber = Color(0xFFFFFFFF)
    override val onAmberSoft = Color(0xFF5C3F08)
    override val rose = Color(0xFFB83A28) // klei — the one red, used for both "over" and error
    override val roseSoft = Color(0xFFF6DCD5)
    override val onRose = Color(0xFFFFFFFF)
    override val onRoseSoft = Color(0xFF7A2417)
    override val highlight = Color(0xFFD9F66F) // limoen
    override val onHighlight = Color(0xFF14201B)
}

object FinancioColorsDark : FinancioColorTokens {
    override val background = Color(0xFF17130F) // warm near-black, not cool charcoal
    override val surface = Color(0xFF1F1B15)
    override val surfaceAlt = Color(0xFF2A2419)
    override val ink = Color(0xFFECE7D9)
    override val inkSoft = Color(0xFFA79C87)
    override val inkFaint = Color(0xFF9A9078)
    override val line = Color(0xFF3A3324)
    override val lineFaint = Color(0xFF2E2819)
    override val lineStrong = Color(0xFF8A7F6A)
    override val accent = Color(0xFF4FC492) // brightened for contrast against a dark background
    override val accentSoft = Color(0xFF1E3A2D)
    override val onAccent = Color(0xFF0B2A1E)
    override val onAccentSoft = Color(0xFFBFE9D6)
    override val amber = Color(0xFFE3A63F)
    override val amberSoft = Color(0xFF3B2E14)
    override val onAmber = Color(0xFF2E2001)
    override val onAmberSoft = Color(0xFFF0D9A0)
    override val rose = Color(0xFFE2695A)
    override val roseSoft = Color(0xFF3B2019)
    override val onRose = Color(0xFF300E09)
    override val onRoseSoft = Color(0xFFF2C8C0)
    override val highlight = Color(0xFFD9F66F)
    override val onHighlight = Color(0xFF14201B)
}

/**
 * Category identity colors — herontwerp fase 1: helderder en onderling beter te onderscheiden dan
 * de eerdere gedempte set; elke categorie heeft een eigen tint (zie [com.financio.app.ui.common.categoryTone]).
 * Deliberately not semantic.
 */
object CategoryColors {
    val groceries = Color(0xFF16A34A)
    val subscriptions = Color(0xFF7C3AED)
    val dining = Color(0xFFEA580C)
    val transport = Color(0xFF2563EB)
    val clothing = Color(0xFFDB2777)
    val housing = Color(0xFF0891B2)
    val health = Color(0xFFDC2626)
    val leisure = Color(0xFFD97706)
    val travel = Color(0xFF0D9488)
    val gifts = Color(0xFFC026D3)
    val savings = Color(0xFF4F46E5)
    val income = Color(0xFF0B8F5A)
    val child = Color(0xFFB86B00)
    val dog = Color(0xFF92400E)
    val supplements = Color(0xFF65A30D)
    val taxes = Color(0xFF475569)
    val homeGarden = Color(0xFF0E7490)
    val electronics = Color(0xFF6366F1)
    val education = Color(0xFFBE185D)
    val fallback = Color(0xFF64748B)
}
