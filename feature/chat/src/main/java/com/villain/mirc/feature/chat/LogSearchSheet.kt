package com.villain.mirc.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.villain.mirc.core.formatting.MircFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogSearchSheet(
    results: List<ChatLineItem>,
    exportStatus: String?,
    onSearch: (query: String, channelFilter: String?) -> Unit,
    onExportTodayLogs: () -> Unit,
    onDismiss: () -> Unit,
    initialChannelFilter: String? = null,
    onExportChannelLogs: (channel: String) -> Unit = { onExportTodayLogs() },
) {
    var query by remember { mutableStateOf("") }
    var activeChannelFilter by remember(initialChannelFilter) { mutableStateOf(initialChannelFilter) }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    val defaultFg = MaterialTheme.colorScheme.onSurface
    val defaultBg = MaterialTheme.colorScheme.surface

    LaunchedEffect(activeChannelFilter) {
        if (query.trim().length >= 2) {
            onSearch(query, activeChannelFilter)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (!activeChannelFilter.isNullOrBlank()) {
                    "Search History: $activeChannelFilter"
                } else {
                    "Chat Log Search & Daily Export"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            if (!activeChannelFilter.isNullOrBlank()) {
                InputChip(
                    selected = true,
                    onClick = {
                        activeChannelFilter = null
                        onSearch(query, null)
                    },
                    label = { Text("Channel: $activeChannelFilter") },
                    trailingIcon = {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Clear channel filter",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        onSearch(it, activeChannelFilter)
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = {
                        Text(
                            if (!activeChannelFilter.isNullOrBlank()) {
                                "Search messages in $activeChannelFilter..."
                            } else {
                                "Full-text search logs..."
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            Button(
                onClick = {
                    val selectedChannel = activeChannelFilter?.trim()?.takeIf { it.isNotEmpty() }
                    if (selectedChannel != null) {
                        onExportChannelLogs(selectedChannel)
                    } else {
                        onExportTodayLogs()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (!activeChannelFilter.isNullOrBlank()) {
                        "Export $activeChannelFilter Log (SAF)"
                    } else {
                        "Export Today's .log Files (SAF)"
                    }
                )
            }

            if (!exportStatus.isNullOrBlank()) {
                Text(exportStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }

            HorizontalDivider()

            if (results.isEmpty()) {
                Text(
                    text = if (query.trim().length < 2) {
                        "Type at least 2 characters to search logged messages."
                    } else {
                        "No logged messages matched \"${query.trim()}\"."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(results, key = { it.id }) { item ->
                        val formattedContent = remember(item.id, item.content, defaultFg, defaultBg) {
                            MircFormatter.format(item.content, defaultFg, defaultBg)
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "${fmt.format(Date(item.timestampMillis))} • ${item.bufferName} • <${item.senderNick}>",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = formattedContent,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
