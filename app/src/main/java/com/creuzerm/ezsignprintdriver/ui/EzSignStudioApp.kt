package com.creuzerm.ezsignprintdriver.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.creuzerm.ezsignprintdriver.render.SourceMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EzSignStudioApp(
    viewModel: StudioViewModel,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusToast) {
        state.statusToast?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusToast()
        }
    }

    MaterialTheme {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("EZ-Sign Print Driver", fontWeight = FontWeight.Bold)
                            Text(
                                "${state.targetModel.displayName} • ${state.sourceLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.startTagInspect() }) {
                            Icon(Icons.Default.Nfc, contentDescription = "Inspect Tag")
                        }
                    }
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isWide = maxWidth >= 600.dp

                Column(modifier = Modifier.fillMaxSize()) {
                    // Active Android System Print Job banner
                    state.activePrintJob?.let { job ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Print, null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Active Print Job: ${job.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.cancelActivePrintJob() }) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }

                    // Smart QR suggestion banner when URL / Wi-Fi / vCard text is shared
                    if (state.showQrSuggestionBanner) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.QrCode2, null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (state.sourceMode == SourceMode.QR_CARD) {
                                        "Link detected — formatted as QR Card."
                                    } else {
                                        "Link detected — switch to QR Card?"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        val nextMode = if (state.sourceMode == SourceMode.QR_CARD) {
                                            SourceMode.TEXT_CARD
                                        } else {
                                            SourceMode.QR_CARD
                                        }
                                        viewModel.setSourceMode(nextMode)
                                    }
                                ) {
                                    Text(if (state.sourceMode == SourceMode.QR_CARD) "Use Text" else "Use QR")
                                }
                                IconButton(onClick = { viewModel.dismissQrSuggestionBanner() }) {
                                    Icon(Icons.Default.Close, "Dismiss")
                                }
                            }
                        }
                    }

                    // Passive Tap-to-Read NFC banner (non-blocking; only writes when user presses Write)
                    when (val passive = state.passiveReadBanner) {
                        is PassiveReadBanner.Hidden -> Unit
                        is PassiveReadBanner.Reading -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "Reading EZ-Sign via NFC… (Read-only — press Write via NFC when ready to send)",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                        is PassiveReadBanner.Detected -> {
                            val detectedName = passive.info.matchedModel?.displayName
                                ?: "${passive.info.reportedWidth}×${passive.info.reportedHeight} (${passive.info.bpp}bpp)"
                            val uidPart = if (passive.info.uidHex.isNotBlank()) " • UID ${passive.info.uidHex}" else ""
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Nfc, null, tint = Color(0xFFD97706))
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Detected $detectedName$uidPart",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "${if (passive.switchedModel) "Display size auto-selected. " else ""}Read-only mode — press Write to push to display.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = { viewModel.startNfcWrite() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFD97706),
                                            contentColor = Color.White
                                        )
                                    ) {
                                        Text("Write")
                                    }
                                    IconButton(onClick = { viewModel.dismissPassiveReadBanner() }) {
                                        Icon(Icons.Default.Close, "Dismiss")
                                    }
                                }
                            }
                        }
                        is PassiveReadBanner.Error -> {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "NFC read failed: ${passive.message}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { viewModel.dismissPassiveReadBanner() }) {
                                        Icon(Icons.Default.Close, "Dismiss")
                                    }
                                }
                            }
                        }
                    }

                    if (isWide) {
                        // Foldable / Tablet Dual-Pane Layout
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                        ) {
                            PreviewPane(
                                state = state,
                                compactMode = false,
                                onSelectSize = viewModel::setSizeFamily,
                                onSelectColorMode = viewModel::setColorMode,
                                onToggleOrientation = viewModel::toggleCanvasOrientation,
                                onGestureTransform = { zoomDelta, panDx, panDy ->
                                    viewModel.updateTransform {
                                        it.copy(
                                            zoom = (it.zoom * zoomDelta).coerceIn(0.25f, 4.0f),
                                            panX = (it.panX + panDx).coerceIn(-1.5f, 1.5f),
                                            panY = (it.panY + panDy).coerceIn(-1.5f, 1.5f)
                                        )
                                    }
                                },
                                onRotateImage90 = {
                                    viewModel.updateTransform { it.copy(rotationDeg = (it.rotationDeg + 90) % 360) }
                                },
                                onWriteNfc = viewModel::startNfcWrite,
                                modifier = Modifier
                                    .weight(0.52f)
                                    .fillMaxHeight()
                            )
                            Column(
                                modifier = Modifier
                                    .weight(0.48f)
                                    .fillMaxHeight()
                            ) {
                                StudioTabsContent(
                                    selectedTab = selectedTab,
                                    onSelectTab = { selectedTab = it },
                                    state = state,
                                    viewModel = viewModel,
                                    onPickImage = onPickImage,
                                    onPickPdf = onPickPdf,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    } else {
                        // Generic Phone / Folded Cover Screen Single-Pane Layout
                        PreviewPane(
                            state = state,
                            compactMode = true,
                            onSelectSize = viewModel::setSizeFamily,
                            onSelectColorMode = viewModel::setColorMode,
                            onToggleOrientation = viewModel::toggleCanvasOrientation,
                            onGestureTransform = { zoomDelta, panDx, panDy ->
                                viewModel.updateTransform {
                                    it.copy(
                                        zoom = (it.zoom * zoomDelta).coerceIn(0.25f, 4.0f),
                                        panX = (it.panX + panDx).coerceIn(-1.5f, 1.5f),
                                        panY = (it.panY + panDy).coerceIn(-1.5f, 1.5f)
                                    )
                                }
                            },
                            onRotateImage90 = {
                                viewModel.updateTransform { it.copy(rotationDeg = (it.rotationDeg + 90) % 360) }
                            },
                            onWriteNfc = viewModel::startNfcWrite
                        )

                        StudioTabsContent(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            state = state,
                            viewModel = viewModel,
                            onPickImage = onPickImage,
                            onPickPdf = onPickPdf,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )

                        Surface(tonalElevation = 6.dp, shadowElevation = 8.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Button(
                                    onClick = viewModel::startNfcWrite,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFD97706),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Nfc, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Write to EZ-Sign via NFC", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        NfcModalDialog(
            modal = state.nfcModal,
            isNfcAvailable = state.isNfcAvailable,
            isNfcEnabled = state.isNfcEnabled,
            onOpenNfcSettings = onOpenNfcSettings,
            onAutoRefit = { mismatch -> viewModel.applyMismatchAutoRefit(mismatch.detected) },
            onConfirmUnknownDisplay = viewModel::confirmUnknownDisplay,
            onDismiss = viewModel::dismissNfcModal
        )
    }
}

@Composable
private fun StudioTabsContent(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    state: StudioUiState,
    viewModel: StudioViewModel,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf("Source", "Color", "Overlay", "History")
    Column(modifier = modifier) {
        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { onSelectTab(index) },
                    text = { Text(title, maxLines = 1) }
                )
            }
        }
        when (selectedTab) {
            0 -> SourceAndCropTab(state, viewModel, onPickImage, onPickPdf)
            1 -> ColorAndDitherTab(state, viewModel)
            2 -> OverlayTab(state, viewModel)
            3 -> HistoryAndBadgesTab(state, viewModel)
        }
    }
}
