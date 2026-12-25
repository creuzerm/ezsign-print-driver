package com.creuzerm.ezsignprintdriver.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Why a write can't start, or null when NFC is ready (G-8: a phone without NFC said "turned off"). */
internal fun nfcBlockedMessage(isNfcAvailable: Boolean, isNfcEnabled: Boolean): String? = when {
    !isNfcAvailable -> "This phone has no NFC, so it can't write to the display. Use a phone that has NFC."
    !isNfcEnabled -> "NFC is turned off on this phone. Enable NFC in Settings, then hold the back of your phone steady against the display."
    else -> null
}

@Composable
fun NfcModalDialog(
    modal: NfcModalState,
    isNfcAvailable: Boolean = true,
    isNfcEnabled: Boolean,
    onOpenNfcSettings: () -> Unit,
    onAutoRefit: (NfcModalState.MismatchPrompt) -> Unit,
    onConfirmUnknownDisplay: (NfcModalState.UnknownDisplayPrompt) -> Unit = {},
    onDismiss: () -> Unit
) {
    if (modal is NfcModalState.Hidden) return
    val blockedMessage = if (modal is NfcModalState.WaitingForTag) nfcBlockedMessage(isNfcAvailable, isNfcEnabled) else null

    AlertDialog(
        onDismissRequest = {
            if (modal !is NfcModalState.Writing) onDismiss()
        },
        icon = {
            when (modal) {
                is NfcModalState.Success -> Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF16A34A), modifier = Modifier.size(36.dp))
                is NfcModalState.Error -> Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
                is NfcModalState.MismatchPrompt, is NfcModalState.UnknownDisplayPrompt -> Icon(Icons.Default.WarningAmber, null, tint = Color(0xFFD97706), modifier = Modifier.size(36.dp))
                else -> Icon(Icons.Default.Nfc, null, tint = Color(0xFFD97706), modifier = Modifier.size(36.dp))
            }
        },
        title = {
            Text(
                when (modal) {
                    is NfcModalState.WaitingForTag -> "Tap & Hold EZ-Sign"
                    is NfcModalState.Writing -> "Writing to E-Paper"
                    is NfcModalState.MismatchPrompt -> "Display Mismatch Detected"
                    is NfcModalState.UnknownDisplayPrompt -> "Display Not Recognized"
                    is NfcModalState.Success -> "E-Paper Updated!"
                    is NfcModalState.Error -> if (modal.source == NfcErrorSource.INSPECT) "Tag Read Failed" else "NFC Transfer Failed"
                    is NfcModalState.InspectWaiting -> "Tap Tag to Inspect"
                    is NfcModalState.InspectResult -> "Tag Diagnostic Info"
                    is NfcModalState.Hidden -> ""
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (blockedMessage != null) {
                    Text(blockedMessage)
                } else {
                    when (modal) {
                        is NfcModalState.WaitingForTag -> {
                            Text(modal.title, fontWeight = FontWeight.SemiBold)
                            Text("Hold the back of your phone steady against the Santek EZ-Sign NFC coil. Keep still for ~3s (2-color) or ~28s (4-color) until complete.")
                        }
                        is NfcModalState.Writing -> {
                            Text(modal.stage)
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { (modal.percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("${modal.percent}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            modal.deviceInfo?.let { info ->
                                if (info.uidHex.isNotBlank()) {
                                    Text("Tag UID: ${info.uidHex} • ${info.deviceName}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        is NfcModalState.MismatchPrompt -> {
                            val detectedLabel = modal.detected.matchedModel?.displayName
                                ?: "${modal.detected.reportedWidth}×${modal.detected.reportedHeight} (${modal.detected.bpp}bpp)"
                            Text("Canvas is sized for ${modal.current.displayName}, but the tapped hardware reported $detectedLabel (UID ${modal.detected.uidHex}).")
                            Text(
                                if (modal.isReFlash) {
                                    "Auto-Refit will resize this saved sign to fit the tapped display. Fine detail and QR codes may lose quality, so check the result."
                                } else {
                                    "Auto-Refit will re-render your design to fit the tapped display so you can tap again cleanly."
                                }
                            )
                        }
                        is NfcModalState.UnknownDisplayPrompt -> {
                            val reported = modal.detected?.let { "It reported ${it.reportedWidth}×${it.reportedHeight} (${it.bpp}bpp), which matches no known size." }
                                ?: "Its size could not be read."
                            Text("This display wasn't recognized. $reported")
                            Text("You can write it as ${modal.current.displayName} anyway. If that's the wrong size, the picture may look broken; you can write again with the right size.")
                        }
                        is NfcModalState.Success -> {
                            Text("Completed in ${modal.elapsedSeconds} seconds.")
                            modal.deviceInfo?.let { info ->
                                if (info.uidHex.isNotBlank()) {
                                    Text("UID: ${info.uidHex} • ${info.deviceName}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        is NfcModalState.Error -> {
                            Text(modal.message)
                            Text("Tip: Remove thick/metal phone cases and keep the display steady against the NFC antenna.", style = MaterialTheme.typography.bodySmall)
                        }
                        is NfcModalState.InspectWaiting -> {
                            Text("Hold your phone against any Santek EZ-Sign display to read its UID, dimensions, color depth, and raw GET INFO TLV bytes.")
                        }
                        is NfcModalState.InspectResult -> {
                            val i = modal.info
                            Text("Model Match: ${i.matchedModel?.displayName ?: "Unknown"}", fontWeight = FontWeight.SemiBold)
                            Text("Device Name (C0): ${i.deviceName.ifBlank { "-" }}")
                            Text("UID (C1): ${i.uidHex.ifBlank { "-" }}")
                            Text("Reported (A0): ${i.reportedWidth}×${i.reportedHeight}, ${i.bpp} bpp (numColors=0x${"%02X".format(i.numColorsByte)})")
                            Text("Orientation (A1): ${i.imageOrientation}")
                            Text("Raw TLV: ${i.rawHex}", style = MaterialTheme.typography.bodySmall)
                        }
                        is NfcModalState.Hidden -> Unit
                    }
                }
            }
        },
        confirmButton = {
            when {
                blockedMessage != null && isNfcAvailable -> {
                    Button(onClick = onOpenNfcSettings) { Text("NFC Settings") }
                }
                modal is NfcModalState.MismatchPrompt -> {
                    Button(onClick = { onAutoRefit(modal) }) { Text("Auto-Refit & Retry") }
                }
                modal is NfcModalState.UnknownDisplayPrompt -> {
                    Button(onClick = { onConfirmUnknownDisplay(modal) }) { Text("Write Anyway") }
                }
                modal is NfcModalState.Writing -> Unit
                else -> {
                    Button(onClick = onDismiss) { Text("Done") }
                }
            }
        },
        dismissButton = {
            when (modal) {
                is NfcModalState.Writing -> {
                    TextButton(onClick = onDismiss) { Text("Cancel Transfer") }
                }
                is NfcModalState.MismatchPrompt, is NfcModalState.UnknownDisplayPrompt -> {
                    OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                }
                else -> Unit
            }
        }
    )
}
