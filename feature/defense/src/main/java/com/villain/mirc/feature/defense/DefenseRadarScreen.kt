package com.villain.mirc.feature.defense

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.villain.mirc.core.scripting.defense.ActiveTimedBan
import com.villain.mirc.core.scripting.defense.ThreatRadarEntry
import com.villain.mirc.core.scripting.defense.UdsConfig

@Composable
fun DefenseRadarScreen(
    config: UdsConfig,
    radarEntries: List<ThreatRadarEntry>,
    activeBans: List<ActiveTimedBan>,
    onUpdateConfig: ((UdsConfig) -> UdsConfig) -> Unit,
    onClearEntry: (String) -> Unit,
    onClearAll: () -> Unit,
    onUnbanNow: (ActiveTimedBan) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = config.masterEnabled,
                                role = Role.Switch,
                                onValueChange = { enabled -> onUpdateConfig { it.copy(masterEnabled = enabled) } },
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Ultimate Defense Suite (UDS)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Pure-Kotlin real-time heuristic sentinel (Zero AI)", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = config.masterEnabled,
                            onCheckedChange = null,
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = config.floodEnabled,
                            onClick = { onUpdateConfig { it.copy(floodEnabled = !it.floodEnabled) } },
                            label = { Text("Flood") },
                        )
                        FilterChip(
                            selected = config.inviteEnabled,
                            onClick = { onUpdateConfig { it.copy(inviteEnabled = !it.inviteEnabled) } },
                            label = { Text("Invites/Ads") },
                        )
                        FilterChip(
                            selected = config.profanityEnabled,
                            onClick = { onUpdateConfig { it.copy(profanityEnabled = !it.profanityEnabled) } },
                            label = { Text("Profanity") },
                        )
                        FilterChip(
                            selected = config.badNickEnabled,
                            onClick = { onUpdateConfig { it.copy(badNickEnabled = !it.badNickEnabled) } },
                            label = { Text("Bad Nick") },
                        )
                        FilterChip(
                            selected = config.pmBanEnabled,
                            onClick = { onUpdateConfig { it.copy(pmBanEnabled = !it.pmBanEnabled) } },
                            label = { Text("PM Ban") },
                        )
                        FilterChip(
                            selected = config.autoOpEnabled,
                            onClick = { onUpdateConfig { it.copy(autoOpEnabled = !it.autoOpEnabled) } },
                            label = { Text("Auto-Op") },
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("@UDS_Radar (${radarEntries.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (radarEntries.isNotEmpty()) {
                    TextButton(onClick = onClearAll) { Text("Clear All") }
                }
            }
        }

        if (radarEntries.isEmpty()) {
            item {
                Text(
                    "No active threats detected. Radar monitors flood, repeat, CTCP, invite links, and leetspeak evasion.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(radarEntries, key = { it.key }) { entry ->
                val barColor = when {
                    entry.score >= config.threatActionThreshold -> Color(0xFFF44336)
                    entry.score >= 40 -> Color(0xFFFFB300)
                    else -> Color(0xFF4CAF50)
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${entry.nick} (${entry.channel})", fontWeight = FontWeight.Bold)
                            Text("Score: ${entry.score}/100", color = barColor, fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { entry.score / 100f },
                            color = barColor,
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                        )
                        Text(entry.lastReason, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { onClearEntry(entry.key) }) { Text("Dismiss") }
                        }
                    }
                }
            }
        }

        if (activeBans.isNotEmpty()) {
            item {
                HorizontalDivider()
                Spacer(Modifier.height(4.dp))
                Text("Active Timed Bans (${activeBans.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(activeBans, key = { "${it.serverId}:${it.channel.lowercase()}:${it.mask.lowercase()}" }) { ban ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ban.nick} • ${ban.mask}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            Text("${ban.channel}: ${ban.reason}", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = { onUnbanNow(ban) }) {
                            Text("Unban")
                        }
                    }
                }
            }
        }
    }
}
