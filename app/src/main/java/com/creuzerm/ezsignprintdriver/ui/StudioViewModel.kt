package com.creuzerm.ezsignprintdriver.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.nfc.Tag
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.creuzerm.ezsignprintdriver.data.BadgeCalibration
import com.creuzerm.ezsignprintdriver.data.CalibrationStore
import com.creuzerm.ezsignprintdriver.data.SignHistoryEntry
import com.creuzerm.ezsignprintdriver.data.SignHistoryStore
import com.creuzerm.ezsignprintdriver.nfc.EzSignNfcWriter
import com.creuzerm.ezsignprintdriver.nfc.ResolvedNfcJob
import com.creuzerm.ezsignprintdriver.printservice.ActivePrintJobInfo
import com.creuzerm.ezsignprintdriver.printservice.PrintJobBridge
import com.creuzerm.ezsignprintdriver.printservice.dismissHandoffNotification
import com.creuzerm.ezsignprintdriver.protocol.ColorAdjustments
import com.creuzerm.ezsignprintdriver.protocol.CompressionMode
import com.creuzerm.ezsignprintdriver.protocol.EzSignColorMode
import com.creuzerm.ezsignprintdriver.protocol.EzSignDeviceInfo
import com.creuzerm.ezsignprintdriver.protocol.EzSignDisplayModel
import com.creuzerm.ezsignprintdriver.protocol.EzSignProtocol
import com.creuzerm.ezsignprintdriver.protocol.EzSignSizeFamily
import com.creuzerm.ezsignprintdriver.protocol.OverlayConfig
import com.creuzerm.ezsignprintdriver.protocol.PigmentColor
import com.creuzerm.ezsignprintdriver.protocol.PixelRefit
import com.creuzerm.ezsignprintdriver.render.CanvasComposer
import com.creuzerm.ezsignprintdriver.render.CardFontStyle
import com.creuzerm.ezsignprintdriver.render.CardLayoutStyle
import com.creuzerm.ezsignprintdriver.render.ComposedCanvasResult
import com.creuzerm.ezsignprintdriver.render.PdfPageExtractor
import com.creuzerm.ezsignprintdriver.render.QrCardConfig
import com.creuzerm.ezsignprintdriver.render.QrKind
import com.creuzerm.ezsignprintdriver.render.QrPayloadHelper
import com.creuzerm.ezsignprintdriver.render.QuickPreset
import com.creuzerm.ezsignprintdriver.render.SourceMode
import com.creuzerm.ezsignprintdriver.render.TextAlignOption
import com.creuzerm.ezsignprintdriver.render.TextCardConfig
import com.creuzerm.ezsignprintdriver.render.TransformState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

sealed class NfcModalState {
    data object Hidden : NfcModalState()
    data class WaitingForTag(val title: String) : NfcModalState()
    data class Writing(val stage: String, val percent: Int, val deviceInfo: EzSignDeviceInfo?) : NfcModalState()
    data class MismatchPrompt(
        val detected: EzSignDeviceInfo,
        val current: EzSignDisplayModel,
        val isReFlash: Boolean = false
    ) : NfcModalState()
    data class UnknownDisplayPrompt(val detected: EzSignDeviceInfo?, val current: EzSignDisplayModel) : NfcModalState()
    data class Success(val elapsedSeconds: Int, val deviceInfo: EzSignDeviceInfo?) : NfcModalState()
    data class Error(val message: String, val source: NfcErrorSource) : NfcModalState()
    data object InspectWaiting : NfcModalState()
    data class InspectResult(val info: EzSignDeviceInfo) : NfcModalState()
}

enum class NfcErrorSource { WRITE, INSPECT }

enum class TagTapAction { PASSIVE_READ, INSPECT, WRITE, IGNORE }

/** Decides what a tag tap does. Only a dialog opened by Write or Flash may ever lead to [TagTapAction.WRITE]. */
fun tagTapActionFor(modal: NfcModalState): TagTapAction = when (modal) {
    is NfcModalState.Hidden -> TagTapAction.PASSIVE_READ
    is NfcModalState.InspectWaiting, is NfcModalState.InspectResult -> TagTapAction.INSPECT
    is NfcModalState.WaitingForTag -> TagTapAction.WRITE
    is NfcModalState.Error -> when (modal.source) {
        NfcErrorSource.WRITE -> TagTapAction.WRITE
        NfcErrorSource.INSPECT -> TagTapAction.INSPECT
    }
    is NfcModalState.Writing, is NfcModalState.MismatchPrompt, is NfcModalState.UnknownDisplayPrompt,
    is NfcModalState.Success -> TagTapAction.IGNORE
}

/**
 * True when the tapped display's size couldn't be confirmed (no metadata, or a size no profile matches) and the user
 * hasn't yet chosen to write with the selected profile anyway. The app then warns instead of writing blind (G-7).
 */
fun needsUnknownDisplayConfirm(deviceInfo: EzSignDeviceInfo?, confirmed: Boolean): Boolean =
    !confirmed && deviceInfo?.matchedModel == null

/**
 * Tracks the one passive (Tap-to-Read) read in flight. A write, an inspection or a cancel stops that read without
 * calling it back, so [abandon] clears it; otherwise Tap-to-Read stayed "busy" until the app restarted (G-14).
 */
class PassiveReadGate(private val cooldownMs: Long = 2000L) {
    private var current = 0
    private var reading = false
    private var lastFinishedMs = Long.MIN_VALUE / 2

    /** A token for a new read, or null while one is running or just finished. */
    @Synchronized
    fun tryStart(nowMs: Long): Int? {
        if (reading || nowMs - lastFinishedMs < cooldownMs) return null
        reading = true
        return ++current
    }

    /** True when [token] is still the current read, so its result should be shown. */
    @Synchronized
    fun finish(token: Int, nowMs: Long): Boolean {
        if (token != current || !reading) return false
        reading = false
        lastFinishedMs = nowMs
        return true
    }

    /** Ends any read in flight; its late result, if any, is then ignored. */
    @Synchronized
    fun abandon() {
        if (reading) current++
        reading = false
    }

    @get:Synchronized
    val isReading: Boolean get() = reading
}

/**
 * True only when a write sends the print job's own document: not a re-flash of a saved sign and not another design
 * the user switched to. Otherwise a print could be marked done when it never reached a display (G-5).
 */
fun writeBelongsToPrintJob(
    job: ActivePrintJobInfo?,
    isReFlash: Boolean,
    sourceMode: SourceMode,
    sourcePdfFile: File?
): Boolean = job != null && !isReFlash && sourceMode == SourceMode.PDF &&
    sourcePdfFile != null && sourcePdfFile.absolutePath == job.pdfFile.absolutePath

sealed class PassiveReadBanner {
    data object Hidden : PassiveReadBanner()
    data object Reading : PassiveReadBanner()
    data class Detected(val info: EzSignDeviceInfo, val switchedModel: Boolean) : PassiveReadBanner()
    data class Error(val message: String) : PassiveReadBanner()
}

data class ReFlashPayload(
    val entry: SignHistoryEntry,
    val indices: ByteArray,
    val model: EzSignDisplayModel
) {
    /** Re-targets the saved pixels to [target], keeping the saved sign rather than the Studio design. */
    fun refitTo(target: EzSignDisplayModel): ReFlashPayload {
        val (w, h) = target.canvasSize(entry.canvasIsPortrait)
        return ReFlashPayload(
            entry = entry.copy(modelId = target.id, logicalWidth = w, logicalHeight = h),
            indices = PixelRefit.fit(
                source = indices,
                sourceW = entry.logicalWidth,
                sourceH = entry.logicalHeight,
                targetW = w,
                targetH = h,
                twoColor = target.colorMode == EzSignColorMode.TWO_COLOR
            ),
            model = target
        )
    }
}

data class StudioUiState(
    val targetModel: EzSignDisplayModel = EzSignDisplayModel.SIZE_4_2_4C,
    val canvasIsPortrait: Boolean = false,
    val sourceMode: SourceMode = SourceMode.TEXT_CARD,
    val sourceLabel: String = "Welcome Card",
    val sourceBitmap: Bitmap? = null,
    val pdfUri: Uri? = null,
    val pdfFile: File? = null,
    val pdfPageIndex: Int = 0,
    val pdfPageCount: Int = 0,
    val transform: TransformState = TransformState(),
    val textConfig: TextCardConfig = TextCardConfig(),
    val qrConfig: QrCardConfig = QrCardConfig(),
    val showQrSuggestionBanner: Boolean = false,
    val suggestedQrText: String = "",
    val colorAdjustments: ColorAdjustments = ColorAdjustments(),
    val overlayConfig: OverlayConfig = OverlayConfig(),
    val composed: ComposedCanvasResult? = null,
    val isRendering: Boolean = false,
    val defaultCompressionMode: CompressionMode = CompressionMode.LITERAL_ONLY,
    val activePrintJob: ActivePrintJobInfo? = null,
    val nfcModal: NfcModalState = NfcModalState.Hidden,
    val passiveReadBanner: PassiveReadBanner = PassiveReadBanner.Hidden,
    val isNfcAvailable: Boolean = true,
    val isNfcEnabled: Boolean = true,
    val history: List<SignHistoryEntry> = emptyList(),
    val calibrations: List<BadgeCalibration> = emptyList(),
    val reFlashPayload: ReFlashPayload? = null,
    val statusToast: String? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    private val calibrationStore = CalibrationStore(ctx)
    private val historyStore = SignHistoryStore(ctx)
    val nfcWriter = EzSignNfcWriter(ctx)

    private val _uiState = MutableStateFlow(
        StudioUiState(
            history = historyStore.loadAll(),
            calibrations = calibrationStore.loadAll(),
            defaultCompressionMode = calibrationStore.loadDefaultCompression()
        )
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var renderJob: Job? = null

    private val passiveRead = PassiveReadGate()

    /** Set when the user chose "Write Anyway" for a display the app couldn't recognize; cleared for each new write. */
    @Volatile
    private var unknownDisplayConfirmed = false

    init {
        viewModelScope.launch {
            PrintJobBridge.activeJobInfo.collect { jobInfo ->
                val prevId = _uiState.value.activePrintJob?.jobId
                _uiState.update { it.copy(activePrintJob = jobInfo) }
                if (jobInfo != null && jobInfo.jobId != prevId) {
                    loadPrintJobPdf(jobInfo)
                }
            }
        }
        scheduleRender(immediate = true)
    }

    fun updateNfcAvailability(available: Boolean, enabled: Boolean) {
        _uiState.update { it.copy(isNfcAvailable = available, isNfcEnabled = enabled) }
    }

    fun setSizeFamily(family: EzSignSizeFamily) {
        val color = _uiState.value.targetModel.colorMode
        val next = EzSignDisplayModel.find(family, color)
        _uiState.update { it.copy(targetModel = next) }
        scheduleRender(immediate = true)
    }

    fun setColorMode(mode: EzSignColorMode) {
        val family = _uiState.value.targetModel.sizeFamily
        val next = EzSignDisplayModel.find(family, mode)
        _uiState.update { it.copy(targetModel = next) }
        scheduleRender(immediate = true)
    }

    fun toggleCanvasOrientation() {
        _uiState.update { it.copy(canvasIsPortrait = !it.canvasIsPortrait) }
        scheduleRender(immediate = true)
    }

    fun setSourceMode(mode: SourceMode) {
        _uiState.update { it.copy(sourceMode = mode) }
        scheduleRender(immediate = true)
    }

    fun applyQuickPreset(preset: QuickPreset) {
        _uiState.update { s ->
            when (preset) {
                QuickPreset.NAME_BADGE -> s.copy(
                    sourceMode = SourceMode.TEXT_CARD,
                    sourceLabel = "Name Badge",
                    textConfig = TextCardConfig(
                        layoutStyle = CardLayoutStyle.NAME_BADGE,
                        headerText = "HELLO\nMY NAME IS",
                        bodyText = "YOUR NAME",
                        footerText = "Title / Team",
                        fontStyle = CardFontStyle.SANS_BOLD,
                        alignment = TextAlignOption.CENTER,
                        autoSize = true,
                        backgroundColor = PigmentColor.WHITE,
                        textColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.RED,
                        showBorder = true
                    )
                )
                QuickPreset.DESK_NAMEPLATE -> s.copy(
                    sourceMode = SourceMode.TEXT_CARD,
                    sourceLabel = "Desk Nameplate",
                    textConfig = TextCardConfig(
                        layoutStyle = CardLayoutStyle.DESK_NAMEPLATE,
                        headerText = "ROLE / DEPARTMENT",
                        bodyText = "YOUR NAME",
                        footerText = "Room / Desk",
                        fontStyle = CardFontStyle.SERIF_BOLD,
                        alignment = TextAlignOption.CENTER,
                        autoSize = true,
                        backgroundColor = PigmentColor.WHITE,
                        textColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.RED,
                        showBorder = true
                    )
                )
                QuickPreset.PRICE_TAG -> s.copy(
                    sourceMode = SourceMode.TEXT_CARD,
                    sourceLabel = "Price Tag",
                    textConfig = TextCardConfig(
                        layoutStyle = CardLayoutStyle.PRICE_TAG,
                        headerText = "FOR SALE",
                        bodyText = "ITEM NAME\nDetails or size",
                        footerText = "$10.00",
                        fontStyle = CardFontStyle.SANS_BOLD,
                        alignment = TextAlignOption.CENTER,
                        autoSize = true,
                        backgroundColor = PigmentColor.WHITE,
                        textColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.RED,
                        showBorder = true
                    )
                )
                QuickPreset.SALE_TAG -> s.copy(
                    sourceMode = SourceMode.TEXT_CARD,
                    sourceLabel = "Sale Tag",
                    textConfig = TextCardConfig(
                        layoutStyle = CardLayoutStyle.PRICE_TAG,
                        headerText = "SPECIAL OFFER",
                        bodyText = "FEATURED ITEM\nDetails or qty",
                        footerText = "$25",
                        fontStyle = CardFontStyle.SANS_BOLD,
                        alignment = TextAlignOption.CENTER,
                        autoSize = true,
                        backgroundColor = PigmentColor.WHITE,
                        textColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.AMBER,
                        showBorder = true
                    )
                )
                QuickPreset.MEETING_BUSY -> s.copy(
                    sourceMode = SourceMode.TEXT_CARD,
                    sourceLabel = "In a Meeting",
                    textConfig = TextCardConfig(
                        layoutStyle = CardLayoutStyle.STATUS_SIGN,
                        headerText = "IN A MEETING",
                        bodyText = "Do Not Disturb",
                        footerText = "Back Soon",
                        fontStyle = CardFontStyle.SANS_BOLD,
                        alignment = TextAlignOption.CENTER,
                        autoSize = true,
                        backgroundColor = PigmentColor.WHITE,
                        textColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.RED,
                        showBorder = true
                    )
                )
                QuickPreset.MEETING_OPEN -> s.copy(
                    sourceMode = SourceMode.TEXT_CARD,
                    sourceLabel = "Available Sign",
                    textConfig = TextCardConfig(
                        layoutStyle = CardLayoutStyle.STATUS_SIGN,
                        headerText = "AVAILABLE",
                        bodyText = "Welcome — Come On In",
                        footerText = "",
                        fontStyle = CardFontStyle.SANS_BOLD,
                        alignment = TextAlignOption.CENTER,
                        autoSize = true,
                        backgroundColor = PigmentColor.WHITE,
                        textColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.BLACK,
                        showBorder = true
                    )
                )
                QuickPreset.BOOTH_QR -> s.copy(
                    sourceMode = SourceMode.QR_CARD,
                    sourceLabel = "Scan / Info QR",
                    qrConfig = s.qrConfig.copy(
                        kind = QrKind.URL,
                        title = "SCAN FOR INFO",
                        subtitle = "Catalog • Pricing • Info",
                        backgroundColor = PigmentColor.WHITE,
                        qrColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.RED,
                        showBorder = true
                    )
                )
                QuickPreset.WIFI_QR -> s.copy(
                    sourceMode = SourceMode.QR_CARD,
                    sourceLabel = "Wi-Fi QR",
                    qrConfig = s.qrConfig.copy(
                        kind = QrKind.WIFI,
                        title = "GUEST WI-FI",
                        subtitle = "Scan to Connect",
                        backgroundColor = PigmentColor.WHITE,
                        qrColor = PigmentColor.BLACK,
                        accentColor = PigmentColor.BLACK,
                        showBorder = true
                    )
                )
            }
        }
        scheduleRender(immediate = true)
    }

    fun updateTransform(transform: (TransformState) -> TransformState) {
        _uiState.update { it.copy(transform = transform(it.transform)) }
        scheduleRender()
    }

    fun resetTransform() {
        _uiState.update { it.copy(transform = TransformState()) }
        scheduleRender(immediate = true)
    }

    fun updateTextConfig(block: (TextCardConfig) -> TextCardConfig) {
        _uiState.update { it.copy(textConfig = block(it.textConfig), sourceMode = SourceMode.TEXT_CARD) }
        scheduleRender()
    }

    fun updateQrConfig(block: (QrCardConfig) -> QrCardConfig) {
        _uiState.update { it.copy(qrConfig = block(it.qrConfig), sourceMode = SourceMode.QR_CARD) }
        scheduleRender()
    }

    fun updateColorAdjustments(block: (ColorAdjustments) -> ColorAdjustments) {
        _uiState.update { it.copy(colorAdjustments = block(it.colorAdjustments)) }
        scheduleRender()
    }

    fun resetColorAdjustments() {
        _uiState.update { it.copy(colorAdjustments = ColorAdjustments()) }
        scheduleRender(immediate = true)
    }

    fun updateOverlayConfig(block: (OverlayConfig) -> OverlayConfig) {
        _uiState.update { it.copy(overlayConfig = block(it.overlayConfig)) }
        scheduleRender()
    }

    fun setDefaultCompressionMode(mode: CompressionMode) {
        _uiState.update { it.copy(defaultCompressionMode = mode) }
        calibrationStore.saveDefaultCompression(mode)
    }

    /** Another app handed over a file the app must not open (see `IncomingUriPolicy`). */
    fun reportRefusedFile() {
        _uiState.update { it.copy(statusToast = "That file could not be opened. Share it from your Photos or Files app instead.") }
    }

    fun loadImageUri(uri: Uri, displayName: String) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeSampledBitmap(uri, maxEdge = 1600) }
            if (bmp != null) {
                val autoPortrait = bmp.height > bmp.width
                _uiState.update {
                    it.copy(
                        sourceMode = SourceMode.IMAGE,
                        sourceBitmap = bmp,
                        sourceLabel = displayName,
                        pdfUri = null,
                        pdfFile = null,
                        pdfPageCount = 0,
                        canvasIsPortrait = if (it.targetModel.sizeFamily == EzSignSizeFamily.SIZE_4_2 || it.targetModel.sizeFamily == EzSignSizeFamily.SIZE_7_5) autoPortrait else it.canvasIsPortrait,
                        transform = TransformState(),
                        showQrSuggestionBanner = false
                    )
                }
                scheduleRender(immediate = true)
            } else {
                _uiState.update { it.copy(statusToast = "Could not decode image.") }
            }
        }
    }

    fun loadPdfUri(uri: Uri, displayName: String) {
        viewModelScope.launch {
            val (count, bmp) = PdfPageExtractor.renderPage(ctx, pageIndex = 0, uri = uri)
            if (count > 0 && bmp != null) {
                _uiState.update {
                    it.copy(
                        sourceMode = SourceMode.PDF,
                        sourceBitmap = bmp,
                        sourceLabel = displayName,
                        pdfUri = uri,
                        pdfFile = null,
                        pdfPageIndex = 0,
                        pdfPageCount = count,
                        transform = TransformState(),
                        showQrSuggestionBanner = false
                    )
                }
                scheduleRender(immediate = true)
            } else {
                _uiState.update { it.copy(statusToast = "Could not open PDF.") }
            }
        }
    }

    private fun loadPrintJobPdf(jobInfo: ActivePrintJobInfo) {
        viewModelScope.launch {
            val (count, bmp) = PdfPageExtractor.renderPage(ctx, pageIndex = 0, file = jobInfo.pdfFile)
            if (count > 0 && bmp != null) {
                _uiState.update {
                    it.copy(
                        targetModel = jobInfo.requestedModel,
                        canvasIsPortrait = jobInfo.requestedPortrait,
                        sourceMode = SourceMode.PDF,
                        sourceBitmap = bmp,
                        sourceLabel = "Print: ${jobInfo.label}",
                        pdfUri = null,
                        pdfFile = jobInfo.pdfFile,
                        pdfPageIndex = 0,
                        pdfPageCount = count,
                        transform = TransformState(),
                        showQrSuggestionBanner = false
                    )
                }
                scheduleRender(immediate = true)
            }
        }
    }

    fun selectPdfPage(newIndex: Int) {
        val state = _uiState.value
        val count = state.pdfPageCount
        if (count <= 0) return
        val safeIdx = newIndex.coerceIn(0, count - 1)
        if (safeIdx == state.pdfPageIndex) return

        viewModelScope.launch {
            val (_, bmp) = PdfPageExtractor.renderPage(
                context = ctx,
                pageIndex = safeIdx,
                uri = state.pdfUri,
                file = state.pdfFile
            )
            if (bmp != null) {
                _uiState.update { it.copy(pdfPageIndex = safeIdx, sourceBitmap = bmp) }
                scheduleRender(immediate = true)
            }
        }
    }

    fun loadSharedText(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return
        val isQrLike = QrPayloadHelper.detectQrSuggestion(trimmed)
        _uiState.update {
            it.copy(
                sourceMode = if (isQrLike) SourceMode.QR_CARD else SourceMode.TEXT_CARD,
                sourceLabel = if (isQrLike) "Shared QR Link" else "Shared Text",
                textConfig = it.textConfig.copy(bodyText = trimmed),
                qrConfig = QrPayloadHelper.configForSharedText(it.qrConfig, trimmed),
                showQrSuggestionBanner = isQrLike,
                suggestedQrText = trimmed
            )
        }
        scheduleRender(immediate = true)
    }

    fun dismissQrSuggestionBanner() {
        _uiState.update { it.copy(showQrSuggestionBanner = false) }
    }

    fun dismissPassiveReadBanner() {
        _uiState.update { it.copy(passiveReadBanner = PassiveReadBanner.Hidden) }
    }

    fun cancelActivePrintJob() {
        PrintJobBridge.cancelCurrentJob()
        dismissHandoffNotification(ctx)
        _uiState.update { it.copy(activePrintJob = null) }
    }

    fun openCalibrationTestPattern() {
        _uiState.update {
            it.copy(
                sourceMode = SourceMode.TEST_PATTERN,
                sourceLabel = "Calibration Pattern"
            )
        }
        scheduleRender(immediate = true)
    }

    fun startNfcWrite() {
        val state = _uiState.value
        if (state.composed == null) return
        unknownDisplayConfirmed = false
        _uiState.update {
            it.copy(
                reFlashPayload = null,
                passiveReadBanner = PassiveReadBanner.Hidden,
                nfcModal = NfcModalState.WaitingForTag(
                    "Ready for ${state.targetModel.displayName}"
                )
            )
        }
    }

    fun startReFlash(entry: SignHistoryEntry) {
        val indices = historyStore.loadIndices(entry.id)
        if (indices == null) {
            _uiState.update { it.copy(statusToast = "Saved pixel buffer missing for ${entry.title}") }
            return
        }
        val model = EzSignDisplayModel.fromId(entry.modelId)
        unknownDisplayConfirmed = false
        _uiState.update {
            it.copy(
                reFlashPayload = ReFlashPayload(entry, indices, model),
                passiveReadBanner = PassiveReadBanner.Hidden,
                nfcModal = NfcModalState.WaitingForTag("Re-flash: ${entry.title} (${model.displayName})")
            )
        }
    }

    fun startTagInspect() {
        _uiState.update {
            it.copy(
                passiveReadBanner = PassiveReadBanner.Hidden,
                nfcModal = NfcModalState.InspectWaiting
            )
        }
    }

    /** Stops waiting on a passive read that a write, inspection or cancel is about to cut off. */
    private fun abandonPassiveRead() {
        if (!passiveRead.isReading) return
        passiveRead.abandon()
        _uiState.update {
            if (it.passiveReadBanner is PassiveReadBanner.Reading) it.copy(passiveReadBanner = PassiveReadBanner.Hidden) else it
        }
    }

    fun dismissNfcModal() {
        abandonPassiveRead()
        nfcWriter.cancel()
        unknownDisplayConfirmed = false
        _uiState.update { it.copy(nfcModal = NfcModalState.Hidden, reFlashPayload = null) }
    }

    /** The user chose to write with the selected profile to a display the app couldn't recognize. */
    fun confirmUnknownDisplay(prompt: NfcModalState.UnknownDisplayPrompt) {
        unknownDisplayConfirmed = true
        _uiState.update {
            it.copy(nfcModal = NfcModalState.WaitingForTag("Tap again to write as ${prompt.current.displayName}"))
        }
    }

    fun applyMismatchAutoRefit(detected: EzSignDeviceInfo) {
        val matched = detected.matchedModel ?: return
        val savedSign = _uiState.value.reFlashPayload
        if (savedSign != null) {
            // Refit the saved sign itself and leave the design open in the Studio untouched
            viewModelScope.launch {
                val refitted = withContext(Dispatchers.Default) { savedSign.refitTo(matched) }
                _uiState.update {
                    if (it.reFlashPayload !== savedSign) return@update it // Cancelled while refitting
                    it.copy(
                        reFlashPayload = refitted,
                        nfcModal = NfcModalState.WaitingForTag(
                            "${savedSign.entry.title} refitted to ${matched.displayName} — tap again"
                        )
                    )
                }
            }
            return
        }
        _uiState.update {
            it.copy(
                targetModel = matched,
                reFlashPayload = null,
                nfcModal = NfcModalState.WaitingForTag("Refitted to ${matched.displayName} — tap again")
            )
        }
        scheduleRender(immediate = true)
    }

    fun onTagDiscovered(tag: Tag) {
        when (tagTapActionFor(_uiState.value.nfcModal)) {
            TagTapAction.PASSIVE_READ -> {
                val token = passiveRead.tryStart(System.currentTimeMillis()) ?: return
                _uiState.update { it.copy(passiveReadBanner = PassiveReadBanner.Reading) }
                nfcWriter.inspectTag(tag, object : EzSignNfcWriter.InspectCallback {
                    override fun onInspected(info: EzSignDeviceInfo) {
                        if (!passiveRead.finish(token, System.currentTimeMillis())) return
                        ensureCalibrationRegistered(info)
                        val prevModel = _uiState.value.targetModel
                        val matched = info.matchedModel
                        val switchedModel = matched != null && matched != prevModel
                        _uiState.update {
                            it.copy(
                                targetModel = matched ?: it.targetModel,
                                passiveReadBanner = PassiveReadBanner.Detected(info, switchedModel)
                            )
                        }
                        if (switchedModel) {
                            scheduleRender(immediate = true)
                        }
                    }

                    override fun onError(error: String) {
                        if (!passiveRead.finish(token, System.currentTimeMillis())) return
                        _uiState.update {
                            it.copy(passiveReadBanner = PassiveReadBanner.Error(error))
                        }
                    }
                })
            }
            TagTapAction.INSPECT -> {
                abandonPassiveRead()
                nfcWriter.inspectTag(tag, object : EzSignNfcWriter.InspectCallback {
                    override fun onInspected(info: EzSignDeviceInfo) {
                        ensureCalibrationRegistered(info)
                        _uiState.update { it.copy(nfcModal = NfcModalState.InspectResult(info)) }
                    }

                    override fun onError(error: String) {
                        _uiState.update { it.copy(nfcModal = NfcModalState.Error(error, NfcErrorSource.INSPECT)) }
                    }
                })
            }
            TagTapAction.WRITE -> {
                abandonPassiveRead()
                executeNfcWrite(tag)
            }
            TagTapAction.IGNORE -> Unit
        }
    }

    private fun executeNfcWrite(tag: Tag) {
        val snapshot = _uiState.value
        val reFlash = snapshot.reFlashPayload
        val activeModel = reFlash?.model ?: snapshot.targetModel
        val activeIndices = reFlash?.indices ?: snapshot.composed?.logicalIndices ?: return
        val logicalW = reFlash?.entry?.logicalWidth ?: snapshot.composed?.logicalWidth ?: return
        val logicalH = reFlash?.entry?.logicalHeight ?: snapshot.composed?.logicalHeight ?: return
        val isPortrait = reFlash?.entry?.canvasIsPortrait ?: snapshot.canvasIsPortrait
        val previewBmp = if (reFlash != null) historyStore.loadThumbnail(reFlash.entry.id) else snapshot.composed?.ditheredPreviewBitmap
        val forPrintJob = writeBelongsToPrintJob(snapshot.activePrintJob, reFlash != null, snapshot.sourceMode, snapshot.pdfFile)

        nfcWriter.writePrepared(
            tag = tag,
            resolveJob = { deviceInfo ->
                if (deviceInfo != null) {
                    ensureCalibrationRegistered(deviceInfo)
                    val matched = deviceInfo.matchedModel
                    if (matched != null &&
                        (matched.sizeFamily != activeModel.sizeFamily || matched.colorMode != activeModel.colorMode)
                    ) {
                        return@writePrepared ResolvedNfcJob.Mismatch(deviceInfo)
                    }
                }
                if (needsUnknownDisplayConfirm(deviceInfo, unknownDisplayConfirmed)) {
                    return@writePrepared ResolvedNfcJob.Unrecognized(deviceInfo)
                }

                val cal = deviceInfo?.uidHex?.let { calibrationStore.get(it) }
                val flipH = cal?.flipHOverride ?: activeModel.defaultFlipH
                val flipV = cal?.flipVOverride ?: false
                val extraRot = cal?.extraRotate90 ?: 0
                val compression = cal?.compressionMode ?: snapshot.defaultCompressionMode

                // For 2.13" or dynamically aligned devices, honor reported native byte-aligned dimensions when valid
                val overrideW: Int?
                val overrideH: Int?
                if (deviceInfo != null && activeModel.sizeFamily == EzSignSizeFamily.SIZE_2_13 &&
                    deviceInfo.reportedWidth > 0 && deviceInfo.reportedHeight > 0
                ) {
                    val rw = deviceInfo.reportedWidth
                    val rh = deviceInfo.reportedHeight
                    if (rw < rh && rw % 8 == 0) {
                        overrideW = rw
                        overrideH = rh
                    } else {
                        overrideW = null
                        overrideH = null
                    }
                } else {
                    overrideW = null
                    overrideH = null
                }

                val blocks = withContext(Dispatchers.Default) {
                    EzSignProtocol.encodeToBlocks(
                        logicalIndices = activeIndices,
                        logicalW = logicalW,
                        logicalH = logicalH,
                        model = activeModel,
                        canvasIsPortrait = isPortrait,
                        overrideNativeW = overrideW,
                        overrideNativeH = overrideH,
                        flipH = flipH,
                        flipV = flipV,
                        extraRotate90 = extraRot,
                        compressionMode = compression
                    )
                }

                ResolvedNfcJob.Ready(
                    compressedBlocks = blocks,
                    refreshBudgetSeconds = activeModel.refreshBudgetSeconds,
                    deviceInfo = deviceInfo
                )
            },
            callback = object : EzSignNfcWriter.WriteCallback {
                override fun onStatus(stage: String, percent: Int, deviceInfo: EzSignDeviceInfo?) {
                    if (forPrintJob) PrintJobBridge.updateProgress(percent / 100f)
                    _uiState.update { it.copy(nfcModal = NfcModalState.Writing(stage, percent, deviceInfo)) }
                }

                override fun onMismatch(deviceInfo: EzSignDeviceInfo) {
                    _uiState.update { it.copy(nfcModal = NfcModalState.MismatchPrompt(deviceInfo, activeModel, isReFlash = reFlash != null)) }
                }

                override fun onUnrecognized(deviceInfo: EzSignDeviceInfo?) {
                    _uiState.update { it.copy(nfcModal = NfcModalState.UnknownDisplayPrompt(deviceInfo, activeModel)) }
                }

                override fun onSuccess(elapsedSeconds: Int, deviceInfo: EzSignDeviceInfo?) {
                    if (forPrintJob) {
                        PrintJobBridge.completeCurrentJob()
                        dismissHandoffNotification(ctx)
                    }
                    if (reFlash == null && previewBmp != null) {
                        val id = "sign_${System.currentTimeMillis()}"
                        val title = when (snapshot.sourceMode) {
                            SourceMode.TEXT_CARD -> snapshot.textConfig.bodyText.lines().firstOrNull()?.take(28)?.ifBlank { "Text Sign" } ?: "Text Sign"
                            SourceMode.QR_CARD -> snapshot.qrConfig.title.ifBlank { "QR Sign" }
                            else -> snapshot.sourceLabel
                        }
                        val updatedHistory = historyStore.record(
                            entry = SignHistoryEntry(
                                id = id,
                                title = title,
                                summary = "${activeModel.sizeFamily.inchLabel} ${activeModel.colorMode.shortLabel} • ${snapshot.sourceMode.displayName}",
                                timestampMs = System.currentTimeMillis(),
                                pinned = false,
                                modelId = activeModel.id,
                                canvasIsPortrait = isPortrait,
                                logicalWidth = logicalW,
                                logicalHeight = logicalH
                            ),
                            previewBitmap = previewBmp,
                            logicalIndices = activeIndices
                        )
                        _uiState.update { it.copy(history = updatedHistory) }
                    }
                    _uiState.update {
                        it.copy(
                            activePrintJob = PrintJobBridge.activeJobInfo.value,
                            reFlashPayload = null,
                            nfcModal = NfcModalState.Success(elapsedSeconds, deviceInfo)
                        )
                    }
                }

                override fun onError(error: String) {
                    _uiState.update { it.copy(nfcModal = NfcModalState.Error(error, NfcErrorSource.WRITE)) }
                }
            }
        )
    }

    private fun ensureCalibrationRegistered(info: EzSignDeviceInfo) {
        if (info.uidHex.isBlank()) return
        val existing = calibrationStore.get(info.uidHex)
        val entry = existing?.copy(
            lastModelName = info.deviceName.ifBlank { existing.lastModelName },
            lastWidth = info.reportedWidth,
            lastHeight = info.reportedHeight,
            lastBpp = info.bpp
        ) ?: BadgeCalibration(
            uidHex = info.uidHex,
            label = info.matchedModel?.displayName ?: "EZ-Sign ${info.uidHex.take(4)}",
            flipHOverride = info.matchedModel?.defaultFlipH,
            flipVOverride = false,
            extraRotate90 = 0,
            compressionMode = _uiState.value.defaultCompressionMode,
            lastModelName = info.deviceName,
            lastWidth = info.reportedWidth,
            lastHeight = info.reportedHeight,
            lastBpp = info.bpp
        )
        val updated = calibrationStore.upsert(entry)
        _uiState.update { it.copy(calibrations = updated) }
    }

    fun saveCalibration(calibration: BadgeCalibration) {
        val updated = calibrationStore.updateInPlace(calibration)
        _uiState.update { it.copy(calibrations = updated) }
    }

    fun deleteCalibration(uidHex: String) {
        val updated = calibrationStore.delete(uidHex)
        _uiState.update { it.copy(calibrations = updated) }
    }

    fun toggleHistoryPin(id: String) {
        _uiState.update { it.copy(history = historyStore.togglePin(id)) }
    }

    fun deleteHistoryEntry(id: String) {
        _uiState.update { it.copy(history = historyStore.delete(id)) }
    }

    fun loadHistoryThumbnail(id: String): Bitmap? = historyStore.loadThumbnail(id)

    fun clearStatusToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    private fun scheduleRender(immediate: Boolean = false) {
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            if (!immediate) delay(35)
            val s = _uiState.value
            _uiState.update { it.copy(isRendering = true) }
            val result = withContext(Dispatchers.Default) {
                CanvasComposer.compose(
                    model = s.targetModel,
                    canvasIsPortrait = s.canvasIsPortrait,
                    sourceMode = s.sourceMode,
                    sourceBitmap = s.sourceBitmap,
                    transform = s.transform,
                    textConfig = s.textConfig,
                    qrConfig = s.qrConfig,
                    colorAdjustments = s.colorAdjustments,
                    overlayConfig = s.overlayConfig
                )
            }
            _uiState.update { it.copy(composed = result, isRendering = false) }
        }
    }

    private fun decodeSampledBitmap(uri: Uri, maxEdge: Int): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = ImageDecoder.createSource(ctx.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > maxEdge) {
                        val scale = maxEdge.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        }.getOrNull()
    }

    override fun onCleared() {
        nfcWriter.cancel()
        super.onCleared()
    }
}
