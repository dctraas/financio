package com.financio.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.financio.app.ui.theme.CategoryColors

/** Basiskleur, lichte vlak-kleur en leesbare tekst-/icoonkleur van een categorie (herontwerp fase 1). */
data class CategoryTone(val base: Color, val tint: Color, val onTint: Color)

/**
 * Elke categorie krijgt een eigen tint: een doorzichtige laag van de basiskleur (werkt op licht én
 * donker oppervlak) plus een donkerder/lichter variant voor tekst en icoon, zodat het contrast
 * in beide thema's leesbaar blijft.
 */
@Composable
fun categoryTone(categoryName: String?): CategoryTone {
    val base = categoryColorFor(categoryName)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return CategoryTone(
        base = base,
        tint = base.copy(alpha = if (dark) 0.28f else 0.16f),
        onTint = if (dark) lerp(base, Color.White, 0.45f) else lerp(base, Color.Black, 0.4f),
    )
}

private fun categoryGlyph(categoryName: String?): ImageVector? =
    CategoryIcons.forKey(CategoryStyles.forName(categoryName)?.icon) ?: defaultGlyph(categoryName)

private fun defaultGlyph(categoryName: String?): ImageVector? = when (categoryName?.lowercase()) {
    "boodschappen" -> Icons.Filled.ShoppingCart
    "wonen & vaste lasten" -> Icons.Filled.Home
    "gezondheid & verzekering" -> Icons.Filled.Favorite
    "cadeaus & giften" -> Icons.Filled.Star
    "vakantie & reizen" -> Icons.Filled.Place
    else -> null
}

/**
 * Een getinte afgeronde tegel in de kleur van de categorie, met een icoon waar de basisset er een
 * heeft en anders een gevulde stip. Split en "zonder categorie" houden hun eigen uiterlijk: split
 * als zachte omlijnde tegel, zonder categorie als amberkleurige stippellijn met een vraagteken, zodat
 * "hier moet je nog iets doen" meteen opvalt.
 */
@Composable
fun CategorySquare(categoryName: String?, isSplit: Boolean = false, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val corner = RoundedCornerShape(size * 0.32f)
    when {
        isSplit -> {
            Box(
                modifier
                    .size(size)
                    .clip(corner)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, corner),
            )
        }
        categoryName == null -> {
            val dashColor = MaterialTheme.colorScheme.secondary
            val cornerPx = size * 0.32f
            Box(modifier.size(size).clip(corner).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(size)) {
                    drawRoundRect(
                        color = dashColor,
                        style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))),
                        cornerRadius = CornerRadius(cornerPx.toPx(), cornerPx.toPx()),
                    )
                }
                Text("?", color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.Bold)
            }
        }
        else -> {
            val tone = categoryTone(categoryName)
            val glyph = categoryGlyph(categoryName)
            Box(modifier.size(size).clip(corner).background(tone.tint), contentAlignment = Alignment.Center) {
                if (glyph != null) {
                    Icon(glyph, contentDescription = null, tint = tone.onTint, modifier = Modifier.size(size * 0.55f))
                } else {
                    Box(Modifier.size(size * 0.3f).clip(CircleShape).background(tone.base))
                }
            }
        }
    }
}

/** Category name -> its identity color. Case-insensitive so it survives a user's own casing. */
fun categoryColorFor(categoryName: String?): Color =
    CategoryStyles.forName(categoryName)?.color ?: defaultCategoryColor(categoryName)

private fun defaultCategoryColor(categoryName: String?): Color = when (categoryName?.lowercase()) {
    "boodschappen" -> CategoryColors.groceries
    "abonnementen" -> CategoryColors.subscriptions
    "uit eten" -> CategoryColors.dining
    "vervoer" -> CategoryColors.transport
    "kleding & verzorging" -> CategoryColors.clothing
    "wonen & vaste lasten" -> CategoryColors.housing
    "gezondheid & verzekering" -> CategoryColors.health
    "vrije tijd & hobby's" -> CategoryColors.leisure
    "vakantie & reizen" -> CategoryColors.travel
    "cadeaus & giften" -> CategoryColors.gifts
    "sparen & beleggen" -> CategoryColors.savings
    "inkomsten" -> CategoryColors.income
    "kind" -> CategoryColors.child
    "hond" -> CategoryColors.dog
    "supplementen" -> CategoryColors.supplements
    "belastingen" -> CategoryColors.taxes
    "huis & tuin" -> CategoryColors.homeGarden
    "elektronica" -> CategoryColors.electronics
    "onderwijs & cursussen" -> CategoryColors.education
    // "Overig" and anything user-created falls through to the neutral swatch on purpose.
    else -> CategoryColors.fallback
}
