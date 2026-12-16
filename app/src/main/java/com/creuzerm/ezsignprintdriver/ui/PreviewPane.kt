package com.creuzerm.ezsignprintdriver.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.creuzerm.ezsignprintdriver.protocol.EzSignColorMode
import com.creuzerm.ezsignprintdriver.protocol.EzSignSizeFamily
import com.creuzerm.ezsignprintdriver.render.SourceMode
import kotlin.math.max
import kotlin.math.min

@Composable
fun PreviewPane(
    state: StudioUiState,
    compactMode: Boolean,
    onSelectSize: (EzSignSizeFamily) -> Unit,
    onSelectColorMode: (EzSignColorMode) -> Unit,
    onToggleOrientation: () -> Unit,
    onGestureTransform: (zoomDelta: Float, panDeltaX: Float, panDeltaY: Float) -> Unit,
    onRotateImage90: () -> Unit,
    onWriteNfc: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showOriginal by remember { mutableStateOf(false) }

    val activeBmp = if (showOriginal) {
        state.composed?.originalPreviewBitmap
    } else {
        state.composed?.ditheredPreviewBitmap
    }

    val canvasW = if (state.canvasIsPortrait) {
        min(state.targetModel.logicalWidth, state.targetModel.logicalHeight)
    } else {
        max(state.targetModel.logicalWidth, state.targetModel.logicalHeight)
    }
    val canvasH = if (state.canvasIsPortrait) {
        max(state.targetModel.logicalWidth, state.targetModel.logicalHeight)
    } else {
        min(state.targetModel.logicalWidth, state.targetModel.logicalHeight)
    }
    val aspect = canvasW.toFloat() / canvasH.toFloat().coerceAtLeast(1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hardware Size & Color Mode Selector Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EzSignSizeFamily.entries.forEach { family ->
                FilterChip(
                    selected = state.targetModel.sizeFamily == family,
                    onClick = { onSelectSize(family) },
                    label = { Text(family.inchLabel, maxLines = 1) }
                )
            }
            Spacer(Modifier.weight(1f))
            FilterChip(
                selected = state.targetModel.colorMode == EzSignColorMode.FOUR_COLOR,
                onClick = {
                    val next = if (state.targetModel.colorMode == EzSignColorMode.FOUR_COLOR) {
                        EzSignColorMode.TWO_COLOR
                    } else {
                        EzSignColorMode.FOUR_COLOR
                    }
                    onSelectColorMode(next)
                },
                label = { Text(state.targetModel.colorMode.shortLabel, fontWeight = FontWeight.Bold) }
            )
            IconButton(onClick = onToggleOrientation, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.ScreenRotation,
                    contentDescription = "Toggle Portrait / Landscape"
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // E-Paper Bezel Frame + Interactive Preview
        Surface(
            tonalElevation = 3.dp,
            shadowElevation = 4.dp,
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF23252A),
            modifier = Modifier
                .then(
                    if (compactMode) Modifier.height(210.dp) else Modifier.weight(1f, fill = false)
                )
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .padding(12.dp)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(aspect)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White)
                        .border(1.dp, Color(0xFF9CA3AF), RoundedCornerShape(4.dp))
                        .pointerInput(state.sourceMode) {
                            if (state.sourceMode == SourceMode.IMAGE || state.sourceMode == SourceMode.PDF) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    onGestureTransform(zoom, pan.x / w, pan.y / h)
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    showOriginal = true
                                    tryAwaitRelease()
                                    showOriginal = false
                                }
                            )
                        }
                ) {
                    if (activeBmp != null) {
                        Image(
                            bitmap = activeBmp.asImageBitmap(),
                            contentDescription = "Live E-Paper Preview",
                            contentScale = ContentScale.FillBounds,
                            filterQuality = FilterQuality.None, // Crisp 1:1 pixel edges
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Overlay badge showing dimensions & mode
                    Surface(
                        color = Color.Black.copy(alpha = 0.68f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = if (showOriginal) "ORIGINAL" else "${canvasW}×${canvasH} • ${state.targetModel.colorMode.shortLabel}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (state.sourceMode == SourceMode.IMAGE || state.sourceMode == SourceMode.PDF) {
                        IconButton(
                            onClick = onRotateImage90,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                                .size(30.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Rotate90DegreesCw,
                                contentDescription = "Rotate 90°",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Compare,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (state.sourceMode == SourceMode.IMAGE || state.sourceMode == SourceMode.PDF) {
                        "Pinch/drag • Hold to compare"
                    } else {
                        "Hold preview to compare"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            if (!compactMode) {
                Button(
                    onClick = onWriteNfc,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD97706),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Default.Nfc, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Write via NFC", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
