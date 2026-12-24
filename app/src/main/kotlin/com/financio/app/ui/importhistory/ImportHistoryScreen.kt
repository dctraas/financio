package com.financio.app.ui.importhistory

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.financio.app.ui.common.toShortDisplayString
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.forLanguageTag("nl"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportHistoryScreen(onBackClick: () -> Unit, viewModel: ImportHistoryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    var undoing by remember { mutableStateOf<ImportHistoryRow?>(null) }
    if (!state.loaded) return

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Importgeschiedenis") },
                navigationIcon = { IconButton(onClick = onBackClick) { Icon(Icons.Filled.ArrowBack, contentDescription = "Terug") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (state.rows.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
                Text("Nog geen imports", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Elke import die je vanaf nu bevestigt, verschijnt hier en kun je als geheel ongedaan maken.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                items(state.rows, key = { it.batch.id }) { row -> BatchCard(row) { undoing = row } }
            }
        }
    }

    undoing?.let { row ->
        AlertDialog(
            onDismissRequest = { undoing = null },
            title = { Text("Import ongedaan maken?") },
            text = {
                Text(
                    "Alle ${row.batch.transactionCount} transacties van deze import worden verwijderd, met hun categorieën en splitsingen. " +
                        "Regels die de app tijdens die import leerde blijven bestaan. Je kunt het bestand daarna opnieuw importeren.",
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.undo(row.batch.id); undoing = null }) { Text("Ongedaan maken") } },
            dismissButton = { TextButton(onClick = { undoing = null }) { Text("Annuleren") } },
        )
    }
}

@Composable
private fun BatchCard(row: ImportHistoryRow, onUndo: () -> Unit) {
    val batch = row.batch
    val whenText = runCatching {
        val at = LocalDateTime.parse(batch.importedAt)
        "${at.toLocalDate().toShortDisplayString()} ${at.year} · ${at.format(timeFormatter)}"
    }.getOrDefault(batch.importedAt)
    val period = if (batch.periodStart.isBlank()) null else {
        val start = LocalDate.parse(batch.periodStart)
        val end = LocalDate.parse(batch.periodEnd)
        if (start == end) start.toShortDisplayString() else "${start.toShortDisplayString()} – ${end.toShortDisplayString()}"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, com.financio.app.ui.theme.LocalFinancioColors.current.line, RoundedCornerShape(24.dp))
            .padding(18.dp),
    ) {
        Text(whenText, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.ExtraBold)
        Text(
            "${batch.transactionCount} transacties · ${row.accountName}" + (period?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onUndo) { Text("Ongedaan maken", color = MaterialTheme.colorScheme.error) }
        }
    }
}
