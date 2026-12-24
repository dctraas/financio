package com.financio.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financio.app.ui.theme.LocalFinancioColors

/** A text-only action with a 48dp touch target and a button role - instead of a bare `Text.clickable`, which is about 20dp tall. */
@Composable
fun ActionText(text: String, onClick: () -> Unit, color: Color, fontWeight: FontWeight = FontWeight.Bold, modifier: Modifier = Modifier) {
    Box(
        modifier
            .defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, fontWeight = fontWeight, color = color)
    }
}

enum class AttentionTone { ROSE, AMBER }

/** The one "let op" card Vandaag uses for charge alerts, unusual amounts and transfer suggestions: caption, content, then 48dp actions. */
@Composable
fun AttentionCard(
    title: String,
    tone: AttentionTone,
    actions: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.(textColor: Color) -> Unit,
) {
    val colors = LocalFinancioColors.current
    val background = if (tone == AttentionTone.ROSE) colors.roseSoft else colors.amberSoft
    val textColor = if (tone == AttentionTone.ROSE) colors.onRoseSoft else colors.onAmberSoft
    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(background)
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .padding(start = 16.dp, end = 10.dp, top = 16.dp, bottom = 4.dp),
    ) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = textColor)
        content(textColor)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { (label, action) -> ActionText(label, action, textColor) }
        }
    }
}
