package com.financio.app.ui.importing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financio.app.ui.common.toShortDisplayString
import com.financio.core.model.Category
import com.financio.core.usecase.ImportImpact

/** "Wat verandert er": the last look before an import is written - numbers only, nothing is saved until the button. */
@Composable
fun ImportImpactSheet(
    impact: ImportImpact,
    categories: List<Category>,
    accountName: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val nameOf = { id: Long -> categories.firstOrNull { it.id == id }?.name ?: "Categorie" }
    val period = when {
        impact.periodStart == null || impact.periodEnd == null -> null
        impact.periodStart == impact.periodEnd -> impact.periodStart!!.toShortDisplayString()
        else -> "${impact.periodStart!!.toShortDisplayString()} – ${impact.periodEnd!!.toShortDisplayString()}"
    }

    ModalBottomSheet(onDismissRequest = onCancel, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Text("Dit verandert er", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                listOfNotNull(accountName.takeIf { it.isNotBlank() }, period).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )

            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row2("Nieuwe transacties", "+${impact.newCount}", bold = true)
                if (impact.duplicateCount > 0) Row2("Dubbel, overgeslagen", impact.duplicateCount.toString())
                Divider()
                Row2("Automatisch ingedeeld", impact.autoCategorized.toString())
                if (impact.manuallyCategorized > 0) Row2("Door jou ingedeeld", impact.manuallyCategorized.toString())
                if (impact.newRules > 0) Row2("Nieuwe regels onthouden", impact.newRules.toString())
                if (impact.uncategorized > 0) Row2("Nog zonder categorie", impact.uncategorized.toString(), note = "Komt op Vandaag als nog te categoriseren")
                if (impact.transfers > 0) Row2("Overboekingen eigen rekeningen", impact.transfers.toString(), note = "Tellen niet mee als uitgave of inkomen")
                Divider()
                Row2("Bij", impact.incoming.toDisplayString())
                Row2("Af", impact.outgoing.toDisplayString())
                Row2("Verschil", impact.net.toDisplayString(), bold = true)
                if (impact.topCategories.isNotEmpty()) {
                    Divider()
                    Text("Grootste categorieën", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                    impact.topCategories.forEach { Row2(nameOf(it.categoryId), "${it.count}× · ${it.total.toDisplayString()}") }
                }
            }

            Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(54.dp), shape = RoundedCornerShape(16.dp), enabled = impact.newCount > 0) {
                Text(if (impact.newCount == 1) "1 transactie importeren" else "${impact.newCount} transacties importeren", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Terug") }
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 8.dp))

@Composable
private fun Row2(label: String, value: String, bold: Boolean = false, note: String? = null) {
    Column(Modifier.padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f).padding(end = 12.dp))
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        }
        if (note != null) Text(note, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
