package com.creuzerm.ezsignprintdriver.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.creuzerm.ezsignprintdriver.data.BadgeCalibration
import com.creuzerm.ezsignprintdriver.data.CalibrationStore
import com.creuzerm.ezsignprintdriver.data.SignHistoryEntry
import com.creuzerm.ezsignprintdriver.protocol.BannerPosition
import com.creuzerm.ezsignprintdriver.protocol.CompressionMode
import com.creuzerm.ezsignprintdriver.protocol.CornerQrPosition
import com.creuzerm.ezsignprintdriver.protocol.DitherMode
import com.creuzerm.ezsignprintdriver.protocol.PaletteMode
import com.creuzerm.ezsignprintdriver.protocol.PigmentColor
import com.creuzerm.ezsignprintdriver.protocol.ScaleMode
import com.creuzerm.ezsignprintdriver.render.CardFontStyle
import com.creuzerm.ezsignprintdriver.render.CardLayoutStyle
import com.creuzerm.ezsignprintdriver.render.QrKind
import com.creuzerm.ezsignprintdriver.render.QuickPreset
import com.creuzerm.ezsignprintdriver.render.SourceMode
import com.creuzerm.ezsignprintdriver.render.TextAlignOption
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceAndCropTab(
    state: StudioUiState,
    viewModel: StudioViewModel,
    onPickImage: () -> Unit,
    onPickPdf: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Input Source", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AssistChip(
                onClick = onPickImage,
                label = { Text("Pick Image") },
                leadingIcon = { Icon(Icons.Default.Image, null, Modifier.size(18.dp)) }
            )
            AssistChip(
                onClick = onPickPdf,
                label = { Text("Open PDF") },
                leadingIcon = { Icon(Icons.Default.PictureAsPdf, null, Modifier.size(18.dp)) }
            )
            FilterChip(
                selected = state.sourceMode == SourceMode.TEXT_CARD,
                onClick = { viewModel.setSourceMode(SourceMode.TEXT_CARD) },
                label = { Text("Text Card") },
                leadingIcon = { Icon(Icons.Default.TextFields, null, Modifier.size(18.dp)) }
            )
            FilterChip(
                selected = state.sourceMode == SourceMode.QR_CARD,
                onClick = { viewModel.setSourceMode(SourceMode.QR_CARD) },
                label = { Text("QR Code") },
                leadingIcon = { Icon(Icons.Default.QrCode2, null, Modifier.size(18.dp)) }
            )
        }

        Text("Quick Presets", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            QuickPreset.entries.forEach { preset ->
                AssistChip(
                    onClick = { viewModel.applyQuickPreset(preset) },
                    label = { Text(preset.displayName) }
                )
            }
        }

        // PDF page picker when viewing/printing a multi-page PDF
        if (state.sourceMode == SourceMode.PDF && state.pdfPageCount > 1) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "PDF Page ${state.pdfPageIndex + 1} of ${state.pdfPageCount}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row {
                        IconButton(
                            onClick = { viewModel.selectPdfPage(state.pdfPageIndex - 1) },
                            enabled = state.pdfPageIndex > 0
                        ) {
                            Icon(Icons.Default.ChevronLeft, "Previous Page")
                        }
                        IconButton(
                            onClick = { viewModel.selectPdfPage(state.pdfPageIndex + 1) },
                            enabled = state.pdfPageIndex < state.pdfPageCount - 1
                        ) {
                            Icon(Icons.Default.ChevronRight, "Next Page")
                        }
                    }
                }
            }
        }

        if (state.sourceMode == SourceMode.IMAGE || state.sourceMode == SourceMode.PDF) {
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sizing, Crop & Orientation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = { viewModel.resetTransform() }) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScaleMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.transform.scaleMode == mode,
                        onClick = { viewModel.updateTransform { it.copy(scaleMode = mode, zoom = 1f, panX = 0f, panY = 0f) } },
                        label = { Text(mode.displayName) }
                    )
                }
            }

            Text("Zoom: ${"%.2f".format(state.transform.zoom)}×", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = state.transform.zoom,
                onValueChange = { z -> viewModel.updateTransform { it.copy(zoom = z) } },
                valueRange = 0.25f..4.0f
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { viewModel.updateTransform { it.copy(rotationDeg = (it.rotationDeg + 90) % 360) } }
                ) {
                    Icon(Icons.Default.Rotate90DegreesCw, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("${state.transform.rotationDeg}°")
                }
                FilterChip(
                    selected = state.transform.flipH,
                    onClick = { viewModel.updateTransform { it.copy(flipH = !it.flipH) } },
                    label = { Text("Flip H") },
                    leadingIcon = { Icon(Icons.Default.Flip, null, Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = state.transform.flipV,
                    onClick = { viewModel.updateTransform { it.copy(flipV = !it.flipV) } },
                    label = { Text("Flip V") }
                )
            }

            PigmentPickerRow(
                label = "Margin Fill Color",
                selected = state.transform.marginColor,
                twoColorOnly = state.targetModel.colorMode.bpp == 1,
                onSelect = { c -> viewModel.updateTransform { it.copy(marginColor = c) } }
            )
        } else if (state.sourceMode == SourceMode.TEXT_CARD) {
            HorizontalDivider()
            TextCardEditor(state, viewModel)
        } else if (state.sourceMode == SourceMode.QR_CARD) {
            HorizontalDivider()
            QrCardEditor(state, viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorAndDitherTab(
    state: StudioUiState,
    viewModel: StudioViewModel
) {
    val adj = state.colorAdjustments
    val twoColorOnly = state.targetModel.colorMode.bpp == 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Dithering Engine", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            TextButton(onClick = { viewModel.resetColorAdjustments() }) {
                Text("Reset Color")
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DitherMode.entries.forEach { d ->
                FilterChip(
                    selected = adj.ditherMode == d,
                    onClick = { viewModel.updateColorAdjustments { it.copy(ditherMode = d) } },
                    label = { Text(d.displayName) }
                )
            }
        }

        if (!twoColorOnly) {
            Text("Palette Lock / Duotone", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PaletteMode.entries.forEach { p ->
                    FilterChip(
                        selected = adj.paletteMode == p,
                        onClick = { viewModel.updateColorAdjustments { it.copy(paletteMode = p) } },
                        label = { Text(p.displayName) }
                    )
                }
            }
            if (adj.paletteMode == PaletteMode.DUOTONE) {
                PigmentPickerRow(
                    label = "Duotone Ink",
                    selected = adj.duotoneForeground,
                    twoColorOnly = false,
                    onSelect = { c -> viewModel.updateColorAdjustments { it.copy(duotoneForeground = c) } }
                )
                PigmentPickerRow(
                    label = "Duotone Paper",
                    selected = adj.duotoneBackground,
                    twoColorOnly = false,
                    onSelect = { c -> viewModel.updateColorAdjustments { it.copy(duotoneBackground = c) } }
                )
            }
        }

        HorizontalDivider()
        Text("Tone & Pigment Boost", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

        SliderRow("Brightness", adj.brightness.toFloat(), -100f..100f, "${adj.brightness}") { v ->
            viewModel.updateColorAdjustments { it.copy(brightness = v.roundToInt()) }
        }
        SliderRow("Contrast", adj.contrast, 0.4f..2.5f, "${"%.2f".format(adj.contrast)}×") { v ->
            viewModel.updateColorAdjustments { it.copy(contrast = v) }
        }
        if (!twoColorOnly) {
            SliderRow("Saturation", adj.saturation, 0.0f..2.0f, "${"%.2f".format(adj.saturation)}×") { v ->
                viewModel.updateColorAdjustments { it.copy(saturation = v) }
            }
            SliderRow("Red Boost", adj.redBoost, 0.5f..2.0f, "${"%.2f".format(adj.redBoost)}×") { v ->
                viewModel.updateColorAdjustments { it.copy(redBoost = v) }
            }
            SliderRow("Yellow Boost", adj.yellowBoost, 0.5f..2.0f, "${"%.2f".format(adj.yellowBoost)}×") { v ->
                viewModel.updateColorAdjustments { it.copy(yellowBoost = v) }
            }
        }

        HorizontalDivider()
        Text("Smart Paper Cleanup", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

        SwitchRow("Invert Colors", adj.invert) { checked ->
            viewModel.updateColorAdjustments { it.copy(invert = checked) }
        }
        SwitchRow("Auto-Invert Dark Mode Screenshots", adj.autoInvertDark) { checked ->
            viewModel.updateColorAdjustments { it.copy(autoInvertDark = checked) }
        }
        SliderRow(
            label = "Whiten Light Gray Paper",
            value = adj.whitenPaperThreshold.toFloat(),
            range = 0f..245f,
            valueLabel = if (adj.whitenPaperThreshold == 0) "Off" else ">= ${adj.whitenPaperThreshold}"
        ) { v ->
            val intV = v.roundToInt()
            viewModel.updateColorAdjustments { it.copy(whitenPaperThreshold = if (intV < 140) 0 else intV) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverlayTab(
    state: StudioUiState,
    viewModel: StudioViewModel
) {
    val ov = state.overlayConfig
    val twoColorOnly = state.targetModel.colorMode.bpp == 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Crisp Post-Dither Overlays", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "Applied after photo dithering so text banners, borders, and QR stamps stay sharp.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text("Title Banner", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BannerPosition.entries.forEach { pos ->
                FilterChip(
                    selected = ov.bannerPosition == pos,
                    onClick = { viewModel.updateOverlayConfig { it.copy(bannerPosition = pos) } },
                    label = { Text(pos.displayName) }
                )
            }
        }

        if (ov.bannerPosition != BannerPosition.NONE) {
            OutlinedTextField(
                value = ov.bannerText,
                onValueChange = { t -> viewModel.updateOverlayConfig { it.copy(bannerText = t) } },
                label = { Text("Banner Caption") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            PigmentPickerRow("Banner Bg", ov.bannerBackground, twoColorOnly) { c ->
                viewModel.updateOverlayConfig { it.copy(bannerBackground = c) }
            }
            PigmentPickerRow("Banner Text", ov.bannerForeground, twoColorOnly) { c ->
                viewModel.updateOverlayConfig { it.copy(bannerForeground = c) }
            }
        }

        HorizontalDivider()
        Text("Corner QR Stamp", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CornerQrPosition.entries.forEach { pos ->
                FilterChip(
                    selected = ov.cornerQrPosition == pos,
                    onClick = { viewModel.updateOverlayConfig { it.copy(cornerQrPosition = pos) } },
                    label = { Text(pos.displayName) }
                )
            }
        }
        if (ov.cornerQrPosition != CornerQrPosition.NONE) {
            OutlinedTextField(
                value = ov.cornerQrPayload,
                onValueChange = { t -> viewModel.updateOverlayConfig { it.copy(cornerQrPayload = t) } },
                label = { Text("Corner QR URL / Text") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        HorizontalDivider()
        SliderRow(
            label = "Frame Border Width",
            value = ov.borderWidthPx.toFloat(),
            range = 0f..12f,
            valueLabel = if (ov.borderWidthPx == 0) "Off" else "${ov.borderWidthPx} px"
        ) { v ->
            viewModel.updateOverlayConfig { it.copy(borderWidthPx = v.roundToInt()) }
        }
        if (ov.borderWidthPx > 0) {
            PigmentPickerRow("Border Color", ov.borderColor, twoColorOnly) { c ->
                viewModel.updateOverlayConfig { it.copy(borderColor = c) }
            }
        }
    }
}

@Composable
fun HistoryAndBadgesTab(
    state: StudioUiState,
    viewModel: StudioViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("NFC & Calibration Tools", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.openCalibrationTestPattern() }) {
                Icon(Icons.Default.Tune, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Test Pattern")
            }
            OutlinedButton(onClick = { viewModel.startTagInspect() }) {
                Icon(Icons.Default.Nfc, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Inspect Tag")
            }
        }

        Text("Default LZO Compression", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompressionMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.defaultCompressionMode == mode,
                    onClick = { viewModel.setDefaultCompressionMode(mode) },
                    label = { Text(mode.displayName) }
                )
            }
        }

        HorizontalDivider()
        Text("Calibrated Physical Badges (${state.calibrations.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (state.calibrations.isEmpty()) {
            Text(
                "Tap any EZ-Sign display via Write or Inspect Tag to auto-register its UID and per-badge mirror/compression settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            state.calibrations.forEach { cal ->
                // Keyed by UID, so each card keeps its own text field state if the list changes.
                key(cal.uidHex) {
                    BadgeCalibrationCard(
                        cal = cal,
                        onSave = { viewModel.saveCalibration(it) },
                        onDelete = { viewModel.deleteCalibration(cal.uidHex) }
                    )
                }
            }
        }

        HorizontalDivider()
        Text("Recent & Pinned Signs (${state.history.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (state.history.isEmpty()) {
            Text(
                "Completed NFC transfers appear here for 1-tap re-flashing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            state.history.forEach { entry ->
                HistoryEntryCard(
                    entry = entry,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun BadgeCalibrationCard(
    cal: BadgeCalibration,
    onSave: (BadgeCalibration) -> Unit,
    onDelete: () -> Unit
) {
    var editingLabel by remember(cal.uidHex, cal.label) { mutableStateOf(cal.label) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("UID: ${cal.uidHex} (${cal.lastWidth}×${cal.lastHeight}, ${cal.lastBpp}bpp)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Delete, "Delete Calibration", Modifier.size(18.dp))
                }
            }
            OutlinedTextField(
                value = editingLabel,
                onValueChange = {
                    editingLabel = it
                    onSave(cal.copy(label = it))
                },
                label = { Text("Badge Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = cal.flipHOverride == true,
                    onClick = { onSave(cal.copy(flipHOverride = !(cal.flipHOverride ?: false))) },
                    label = { Text("Flip H") }
                )
                FilterChip(
                    selected = cal.flipVOverride == true,
                    onClick = { onSave(cal.copy(flipVOverride = !(cal.flipVOverride ?: false))) },
                    label = { Text("Flip V") }
                )
                FilterChip(
                    selected = ((cal.extraRotate90 % 360) + 360) % 360 == 180,
                    onClick = { onSave(cal.copy(extraRotate90 = CalibrationStore.toggledRotation(cal.extraRotate90))) },
                    label = { Text("Rotate 180°") }
                )
                FilterChip(
                    selected = cal.compressionMode == CompressionMode.LZO1X_1_FAST,
                    onClick = {
                        val next = if (cal.compressionMode == CompressionMode.LZO1X_1_FAST) {
                            CompressionMode.LITERAL_ONLY
                        } else {
                            CompressionMode.LZO1X_1_FAST
                        }
                        onSave(cal.copy(compressionMode = next))
                    },
                    label = { Text(cal.compressionMode.displayName) }
                )
            }
        }
    }
}

@Composable
private fun HistoryEntryCard(
    entry: SignHistoryEntry,
    viewModel: StudioViewModel
) {
    val thumb = remember(entry.id) { viewModel.loadHistoryThumbnail(entry.id) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = entry.title,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, Color.Gray, RoundedCornerShape(6.dp))
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.title, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(entry.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { viewModel.toggleHistoryPin(entry.id) }) {
                Icon(
                    Icons.Default.PushPin,
                    contentDescription = "Pin",
                    tint = if (entry.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { viewModel.deleteHistoryEntry(entry.id) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete")
            }
            Button(onClick = { viewModel.startReFlash(entry) }) {
                Text("Flash")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextCardEditor(state: StudioUiState, viewModel: StudioViewModel) {
    val cfg = state.textConfig
    val twoColorOnly = state.targetModel.colorMode.bpp == 1
    val isPrice = cfg.layoutStyle == CardLayoutStyle.PRICE_TAG
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Card Layout", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CardLayoutStyle.entries.forEach { style ->
                FilterChip(
                    selected = cfg.layoutStyle == style,
                    onClick = { viewModel.updateTextConfig { it.copy(layoutStyle = style) } },
                    label = { Text(style.displayName) }
                )
            }
        }
        OutlinedTextField(
            value = cfg.headerText,
            onValueChange = { v -> viewModel.updateTextConfig { it.copy(headerText = v) } },
            label = { Text(if (isPrice) "Top Tag / Category (Optional)" else "Header / Status (Optional)") },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = cfg.bodyText,
            onValueChange = { v -> viewModel.updateTextConfig { it.copy(bodyText = v) } },
            label = { Text(if (isPrice) "Item Name / Details" else "Main Sign / Name") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = cfg.footerText,
            onValueChange = { v -> viewModel.updateTextConfig { it.copy(footerText = v) } },
            label = { Text(if (isPrice) "Price (e.g. \$10.00)" else "Subtitle / Footer (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CardFontStyle.entries.forEach { f ->
                FilterChip(
                    selected = cfg.fontStyle == f,
                    onClick = { viewModel.updateTextConfig { it.copy(fontStyle = f) } },
                    label = { Text(f.displayName) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextAlignOption.entries.forEach { a ->
                FilterChip(
                    selected = cfg.alignment == a,
                    onClick = { viewModel.updateTextConfig { it.copy(alignment = a) } },
                    label = { Text(a.displayName) }
                )
            }
        }
        SwitchRow("Auto-Fit Font Size", cfg.autoSize) { checked ->
            viewModel.updateTextConfig { it.copy(autoSize = checked) }
        }
        if (!cfg.autoSize) {
            SliderRow("Font Size", cfg.manualFontSizeSp, 10f..72f, "${cfg.manualFontSizeSp.roundToInt()} px") { v ->
                viewModel.updateTextConfig { it.copy(manualFontSizeSp = v) }
            }
        }
        SwitchRow("Show Border", cfg.showBorder) { checked ->
            viewModel.updateTextConfig { it.copy(showBorder = checked) }
        }
        PigmentPickerRow("Background", cfg.backgroundColor, twoColorOnly) { c ->
            viewModel.updateTextConfig { it.copy(backgroundColor = c) }
        }
        PigmentPickerRow("Text Color", cfg.textColor, twoColorOnly) { c ->
            viewModel.updateTextConfig { it.copy(textColor = c) }
        }
        PigmentPickerRow("Border / Header", cfg.accentColor, twoColorOnly) { c ->
            viewModel.updateTextConfig { it.copy(accentColor = c) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QrCardEditor(state: StudioUiState, viewModel: StudioViewModel) {
    val cfg = state.qrConfig
    val twoColorOnly = state.targetModel.colorMode.bpp == 1
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QrKind.entries.forEach { k ->
                FilterChip(
                    selected = cfg.kind == k,
                    onClick = { viewModel.updateQrConfig { it.copy(kind = k) } },
                    label = { Text(k.displayName) }
                )
            }
        }
        when (cfg.kind) {
            QrKind.URL, QrKind.TEXT -> {
                OutlinedTextField(
                    value = cfg.urlOrText,
                    onValueChange = { v -> viewModel.updateQrConfig { it.copy(urlOrText = v) } },
                    label = { Text(if (cfg.kind == QrKind.URL) "URL" else "QR Text Payload") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            QrKind.WIFI -> {
                OutlinedTextField(
                    value = cfg.wifiSsid,
                    onValueChange = { v -> viewModel.updateQrConfig { it.copy(wifiSsid = v) } },
                    label = { Text("Wi-Fi SSID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cfg.wifiPassword,
                    onValueChange = { v -> viewModel.updateQrConfig { it.copy(wifiPassword = v) } },
                    label = { Text("Password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WPA", "WEP", "OPEN").forEach { sec ->
                        FilterChip(
                            selected = cfg.wifiSecurity == sec,
                            onClick = { viewModel.updateQrConfig { it.copy(wifiSecurity = sec) } },
                            label = { Text(sec) }
                        )
                    }
                }
            }
            QrKind.VCARD -> {
                OutlinedTextField(
                    value = cfg.vcardName,
                    onValueChange = { v -> viewModel.updateQrConfig { it.copy(vcardName = v) } },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cfg.vcardPhone,
                    onValueChange = { v -> viewModel.updateQrConfig { it.copy(vcardPhone = v) } },
                    label = { Text("Phone") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cfg.vcardEmail,
                    onValueChange = { v -> viewModel.updateQrConfig { it.copy(vcardEmail = v) } },
                    label = { Text("Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        OutlinedTextField(
            value = cfg.title,
            onValueChange = { v -> viewModel.updateQrConfig { it.copy(title = v) } },
            label = { Text("Card Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = cfg.subtitle,
            onValueChange = { v -> viewModel.updateQrConfig { it.copy(subtitle = v) } },
            label = { Text("Subtitle (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        SwitchRow("Show Border", cfg.showBorder) { checked ->
            viewModel.updateQrConfig { it.copy(showBorder = checked) }
        }
        PigmentPickerRow("Background", cfg.backgroundColor, twoColorOnly) { c ->
            viewModel.updateQrConfig { it.copy(backgroundColor = c) }
        }
        PigmentPickerRow("QR Color", cfg.qrColor, twoColorOnly) { c ->
            viewModel.updateQrConfig { it.copy(qrColor = c) }
        }
        PigmentPickerRow("Title / Border", cfg.accentColor, twoColorOnly) { c ->
            viewModel.updateQrConfig { it.copy(accentColor = c) }
        }
    }
}

@Composable
private fun PigmentPickerRow(
    label: String,
    selected: PigmentColor,
    twoColorOnly: Boolean,
    onSelect: (PigmentColor) -> Unit
) {
    val options = if (twoColorOnly) {
        listOf(PigmentColor.BLACK, PigmentColor.WHITE)
    } else {
        PigmentColor.entries
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(100.dp))
        options.forEach { pigment ->
            val isSelected = selected == pigment
            // A 48dp touch target with a spoken name and selected state for TalkBack (G-11).
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelect(pigment) }
                    )
                    .semantics { contentDescription = "$label ${pigment.label}" }
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(pigment.argb))
                        .border(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray,
                            shape = CircleShape
                        )
                )
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(valueLabel, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
