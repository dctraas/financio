package com.financio.app.ui.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * The app's one switch: the knob is the same size in both states (a light ball on the left when
 * off, on the right when on), and the off-track is a visible grey instead of the theme's near-black
 * outline colour that made an "uit" switch read as one solid dark pill.
 */
@Composable
fun FinancioSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val offTrack = if (dark) Color(0xFF4A524E) else Color(0xFFC9CEC9)
    val offKnob = if (dark) Color(0xFFD7DBD8) else Color.White
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        // Any content makes Material draw the knob at full size also in the off position.
        thumbContent = { Spacer(Modifier.size(1.dp)) },
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = offKnob,
            uncheckedTrackColor = offTrack,
            uncheckedBorderColor = offTrack,
        ),
    )
}
