package com.villain.mirc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.villain.mirc.core.irc.dcc.DccDirection
import com.villain.mirc.core.irc.dcc.DccTransferItem
import com.villain.mirc.core.irc.dcc.DccTransferStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DccTransfersSheet(
    transfers: List<DccTransferItem>,
    onAcceptDownload: (Long) -> Unit,
    onRejectTransfer: (Long) -> Unit,
    onSendPassiveFile: (targetNick: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var targetNick by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("DCC File Transfers (MediaStore)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Saves to Downloads/ViLLaiN-mIRC/. Dangerous extensions (.exe, .apk, .ps1, .bat, etc.) are automatically blocked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = targetNick,
                    onValueChange = { targetNick = it },
                    label = { Text("Recipient nick") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { if (targetNick.isNotBlank()) onSendPassiveFile(targetNick.trim()) },
                    enabled = targetNick.isNotBlank(),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Send")
                }
            }

            HorizontalDivider()

            if (transfers.isEmpty()) {
                Text("No active or recent DCC transfers.", style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(transfers, key = { it.id }) { item ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "${if (item.direction == DccDirection.RECEIVE) "GET" else "SEND"}: ${item.fileName}",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "Peer: ${item.peerNick} • ${item.bytesTransferred}/${item.fileSize} bytes • ${item.status.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                if (item.status == DccTransferStatus.TRANSFERRING) {
                                    LinearProgressIndicator(
                                        progress = { item.progress },
                                        modifier = Modifier.fillMaxWidth().height(6.dp),
                                    )
                                }
                                item.errorMessage?.let { err ->
                                    Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                                if ((item.direction == DccDirection.RECEIVE) && (item.status == DccTransferStatus.OFFERED)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { onAcceptDownload(item.id) }) { Text("Accept") }
                                        OutlinedButton(onClick = { onRejectTransfer(item.id) }) { Text("Reject") }
                                    }
                                } else if (item.status == DccTransferStatus.TRANSFERRING ||
                                    ((item.direction == DccDirection.SEND) && (item.status == DccTransferStatus.OFFERED))
                                ) {
                                    OutlinedButton(onClick = { onRejectTransfer(item.id) }) { Text("Cancel") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
