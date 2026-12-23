package com.financio.app.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.financio.core.model.Category

/** The icons a category can wear, by stable key (the key is what is stored, never the vector). Order = order in the picker. */
object CategoryIcons {
    val all: List<Pair<String, ImageVector>> = listOf(
        "cart" to Icons.Filled.ShoppingCart,
        "bag" to Icons.Filled.ShoppingBag,
        "restaurant" to Icons.Filled.Restaurant,
        "coffee" to Icons.Filled.LocalCafe,
        "home" to Icons.Filled.Home,
        "bolt" to Icons.Filled.Bolt,
        "water" to Icons.Filled.WaterDrop,
        "wifi" to Icons.Filled.Wifi,
        "phone" to Icons.Filled.PhoneAndroid,
        "laptop" to Icons.Filled.Laptop,
        "tv" to Icons.Filled.Tv,
        "car" to Icons.Filled.DirectionsCar,
        "bus" to Icons.Filled.DirectionsBus,
        "flight" to Icons.Filled.Flight,
        "place" to Icons.Filled.Place,
        "heart" to Icons.Filled.Favorite,
        "hospital" to Icons.Filled.LocalHospital,
        "pharmacy" to Icons.Filled.LocalPharmacy,
        "fitness" to Icons.Filled.FitnessCenter,
        "shirt" to Icons.Filled.Checkroom,
        "pets" to Icons.Filled.Pets,
        "child" to Icons.Filled.ChildCare,
        "school" to Icons.Filled.School,
        "work" to Icons.Filled.Work,
        "build" to Icons.Filled.Build,
        "bank" to Icons.Filled.AccountBalance,
        "savings" to Icons.Filled.Savings,
        "gift" to Icons.Filled.CardGiftcard,
        "movie" to Icons.Filled.Movie,
        "music" to Icons.Filled.MusicNote,
        "sports" to Icons.Filled.SportsSoccer,
        "games" to Icons.Filled.SportsEsports,
        "star" to Icons.Filled.Star,
    )

    private val byKey = all.toMap()

    fun forKey(key: String?): ImageVector? = key?.let { byKey[it] }
}

/** What the user chose for a category's look, looked up by (lower-case) name because most screens only carry the name. */
object CategoryStyles {
    data class Style(val color: Color?, val icon: String?)

    private var styles by mutableStateOf<Map<String, Style>>(emptyMap())

    fun update(categories: List<Category>) {
        styles = categories.associate { category ->
            category.name.lowercase() to Style(
                color = if (category.colorCustom) runCatching { Color(android.graphics.Color.parseColor(category.colorHex)) }.getOrNull() else null,
                icon = category.icon,
            )
        }
    }

    fun forName(name: String?): Style? = name?.lowercase()?.let { styles[it] }
}
