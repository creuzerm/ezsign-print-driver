package com.creuzerm.ezsignprintdriver.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.creuzerm.ezsignprintdriver.protocol.ColorAdjustments
import com.creuzerm.ezsignprintdriver.protocol.ColorQuantizer
import com.creuzerm.ezsignprintdriver.protocol.CornerQrPosition
import com.creuzerm.ezsignprintdriver.protocol.EzSignDisplayModel
import com.creuzerm.ezsignprintdriver.protocol.OverlayConfig
import com.creuzerm.ezsignprintdriver.protocol.PigmentColor
import com.creuzerm.ezsignprintdriver.protocol.ScaleMode
import com.creuzerm.ezsignprintdriver.protocol.BannerPosition
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class SourceMode(val displayName: String) {
    IMAGE("Image"),
    PDF("PDF"),
    TEXT_CARD("Text Card"),
    QR_CARD("QR Code"),
    TEST_PATTERN("Calibration")
}

enum class QrKind(val displayName: String) {
    URL("URL / Link"),
    WIFI("Wi-Fi"),
    VCARD("Contact"),
    TEXT("Plain Text")
}

enum class CardFontStyle(val displayName: String, val typeface: Typeface) {
    SANS_BOLD("Sans Bold", Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)),
    SERIF_BOLD("Serif Bold", Typeface.create(Typeface.SERIF, Typeface.BOLD)),
    MONO_BOLD("Mono Bold", Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)),
    SANS_NORMAL("Sans Clean", Typeface.SANS_SERIF)
}

enum class TextAlignOption(val displayName: String, val alignment: Layout.Alignment) {
    LEFT("Left", Layout.Alignment.ALIGN_NORMAL),
    CENTER("Center", Layout.Alignment.ALIGN_CENTER),
    RIGHT("Right", Layout.Alignment.ALIGN_OPPOSITE)
}

data class TransformState(
    val scaleMode: ScaleMode = ScaleMode.FIT,
    val zoom: Float = 1.0f,
    val panX: Float = 0f, // normalized to canvas width (-1..+1)
    val panY: Float = 0f, // normalized to canvas height (-1..+1)
    val rotationDeg: Int = 0, // 0, 90, 180, 270
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val marginColor: PigmentColor = PigmentColor.WHITE
)

enum class CardLayoutStyle(val displayName: String) {
    STANDARD("Standard"),
    NAME_BADGE("Name Badge"),
    DESK_NAMEPLATE("Nameplate"),
    STATUS_SIGN("Status Sign"),
    PRICE_TAG("Price Tag")
}

enum class QuickPreset(val displayName: String) {
    NAME_BADGE("Name Badge"),
    DESK_NAMEPLATE("Desk Nameplate"),
    PRICE_TAG("Price Tag"),
    SALE_TAG("Sale Tag"),
    MEETING_BUSY("In a Meeting"),
    MEETING_OPEN("Available"),
    BOOTH_QR("Scan / Info QR"),
    WIFI_QR("Wi-Fi QR")
}

data class TextCardConfig(
    val layoutStyle: CardLayoutStyle = CardLayoutStyle.STANDARD,
    val headerText: String = "",
    val bodyText: String = "Hello from\nEZ-Sign Print Driver!",
    val footerText: String = "",
    val fontStyle: CardFontStyle = CardFontStyle.SERIF_BOLD,
    val alignment: TextAlignOption = TextAlignOption.CENTER,
    val autoSize: Boolean = true,
    val manualFontSizeSp: Float = 24f,
    val backgroundColor: PigmentColor = PigmentColor.WHITE,
    val textColor: PigmentColor = PigmentColor.BLACK,
    val accentColor: PigmentColor = PigmentColor.RED,
    val showBorder: Boolean = true
)

data class QrCardConfig(
    val kind: QrKind = QrKind.URL,
    val urlOrText: String = "https://example.com",
    val wifiSsid: String = "MyNetwork",
    val wifiPassword: String = "Password123",
    val wifiSecurity: String = "WPA",
    val vcardName: String = "Alex Mercer",
    val vcardPhone: String = "+1-555-0199",
    val vcardEmail: String = "alex@example.com",
    val vcardOrg: String = "",
    val title: String = "SCAN ME",
    val subtitle: String = "",
    val backgroundColor: PigmentColor = PigmentColor.WHITE,
    val qrColor: PigmentColor = PigmentColor.BLACK,
    val accentColor: PigmentColor = PigmentColor.RED,
    val showBorder: Boolean = true
)

data class ComposedCanvasResult(
    val originalPreviewBitmap: Bitmap,
    val ditheredPreviewBitmap: Bitmap,
    val logicalIndices: ByteArray,
    val logicalWidth: Int,
    val logicalHeight: Int
)

object QrPayloadHelper {
    fun detectQrSuggestion(sharedText: String): Boolean {
        val trimmed = sharedText.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("WIFI:", ignoreCase = true) ||
            trimmed.startsWith("BEGIN:VCARD", ignoreCase = true) ||
            trimmed.contains("://")
    }

    /**
     * Builds a QR card that encodes [sharedText] exactly. Wi-Fi and contact payloads are kept as raw
     * text rather than split into form fields, so nothing the sender included is lost or replaced.
     * Their contents are not printed as a caption because they can include a password.
     */
    fun configForSharedText(base: QrCardConfig, sharedText: String): QrCardConfig {
        val text = sharedText.trim()
        val isLink = text.startsWith("http", ignoreCase = true)
        val isWifi = text.startsWith("WIFI:", ignoreCase = true)
        val isContact = text.startsWith("BEGIN:VCARD", ignoreCase = true)
        return base.copy(
            kind = if (isLink) QrKind.URL else QrKind.TEXT,
            urlOrText = text,
            title = when {
                isLink -> "SCAN LINK"
                isWifi -> "SCAN FOR WI-FI"
                isContact -> "SCAN CONTACT"
                else -> "QR CODE"
            },
            subtitle = when {
                isWifi || isContact -> ""
                text.length <= 42 -> text
                else -> text.take(39) + "..."
            }
        )
    }

    fun buildPayload(config: QrCardConfig): String {
        return when (config.kind) {
            QrKind.URL, QrKind.TEXT -> config.urlOrText.ifBlank { " " }
            QrKind.WIFI -> buildWifiPayload(config.wifiSsid, config.wifiPassword, config.wifiSecurity)
            QrKind.VCARD -> buildVcardPayload(config)
        }
    }

    fun buildWifiPayload(ssid: String, password: String, security: String): String {
        val sec = when (security.uppercase()) {
            "WEP" -> "WEP"
            "NONE", "OPEN", "NOPASS" -> "nopass"
            else -> "WPA"
        }
        val escSsid = ssid.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
        val escPass = password.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
        return if (sec == "nopass") {
            "WIFI:T:nopass;S:$escSsid;;"
        } else {
            "WIFI:T:$sec;S:$escSsid;P:$escPass;;"
        }
    }

    fun buildVcardPayload(config: QrCardConfig): String {
        return buildString {
            appendLine("BEGIN:VCARD")
            appendLine("VERSION:3.0")
            appendLine("FN:${config.vcardName.trim()}")
            if (config.vcardOrg.isNotBlank()) appendLine("ORG:${config.vcardOrg.trim()}")
            if (config.vcardPhone.isNotBlank()) appendLine("TEL:${config.vcardPhone.trim()}")
            if (config.vcardEmail.isNotBlank()) appendLine("EMAIL:${config.vcardEmail.trim()}")
            append("END:VCARD")
        }
    }

    /** The blank border around a QR code, in modules. The QR standard calls for four (G-6). */
    const val QUIET_ZONE_MODULES = 4

    /**
     * Whole pixels per module when a code of [modules] modules (border included) is drawn in [sidePx], or 0 when it
     * can't fit at one pixel per module and would be clipped.
     */
    fun modulePixels(modules: Int, sidePx: Float): Int =
        if (modules <= 0) 0 else (sidePx / modules).toInt()

    fun encodeQrMatrix(content: String, sizePx: Int = 64, marginModules: Int = QUIET_ZONE_MODULES): BitMatrix {
        val safe = content.ifBlank { " " }
        val hints = mapOf(EncodeHintType.MARGIN to marginModules)
        return MultiFormatWriter().encode(safe, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    }
}

object CanvasComposer {

    fun compose(
        model: EzSignDisplayModel,
        canvasIsPortrait: Boolean,
        sourceMode: SourceMode,
        sourceBitmap: Bitmap?,
        transform: TransformState,
        textConfig: TextCardConfig,
        qrConfig: QrCardConfig,
        colorAdjustments: ColorAdjustments,
        overlayConfig: OverlayConfig
    ): ComposedCanvasResult {
        val canvasW = if (canvasIsPortrait) min(model.logicalWidth, model.logicalHeight) else max(model.logicalWidth, model.logicalHeight)
        val canvasH = if (canvasIsPortrait) max(model.logicalWidth, model.logicalHeight) else min(model.logicalWidth, model.logicalHeight)

        val forceTwoColor = model.colorMode.bpp == 1
        val originalBmp = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(originalBmp)

        val indices: ByteArray = when (sourceMode) {
            SourceMode.IMAGE, SourceMode.PDF -> {
                drawTransformedBitmap(canvas, canvasW, canvasH, sourceBitmap, transform)
                val pixels = IntArray(canvasW * canvasH)
                originalBmp.getPixels(pixels, 0, canvasW, 0, 0, canvasW, canvasH)
                ColorQuantizer.quantize(pixels, canvasW, canvasH, colorAdjustments, forceTwoColor = forceTwoColor)
            }
            SourceMode.TEXT_CARD -> {
                drawTextCard(canvas, canvasW, canvasH, textConfig, forceTwoColor)
                val pixels = IntArray(canvasW * canvasH)
                originalBmp.getPixels(pixels, 0, canvasW, 0, 0, canvasW, canvasH)
                thresholdCrispPalette(pixels, forceTwoColor)
            }
            SourceMode.QR_CARD -> {
                drawQrCard(canvas, canvasW, canvasH, qrConfig, forceTwoColor)
                val pixels = IntArray(canvasW * canvasH)
                originalBmp.getPixels(pixels, 0, canvasW, 0, 0, canvasW, canvasH)
                thresholdCrispPalette(pixels, forceTwoColor)
            }
            SourceMode.TEST_PATTERN -> {
                drawTestPattern(canvas, canvasW, canvasH, model, forceTwoColor)
                val pixels = IntArray(canvasW * canvasH)
                originalBmp.getPixels(pixels, 0, canvasW, 0, 0, canvasW, canvasH)
                thresholdCrispPalette(pixels, forceTwoColor)
            }
        }

        // Apply post-dither overlays directly to quantized indices so text/borders/QR remain razor-sharp
        if (sourceMode != SourceMode.TEST_PATTERN) {
            applyPostDitherOverlays(
                indices = indices,
                width = canvasW,
                height = canvasH,
                overlay = overlayConfig,
                forceTwoColor = forceTwoColor
            )
        }

        val previewArgb = ColorQuantizer.indicesToPreviewArgb(indices)
        val previewBmp = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        previewBmp.setPixels(previewArgb, 0, canvasW, 0, 0, canvasW, canvasH)

        return ComposedCanvasResult(
            originalPreviewBitmap = originalBmp,
            ditheredPreviewBitmap = previewBmp,
            logicalIndices = indices,
            logicalWidth = canvasW,
            logicalHeight = canvasH
        )
    }

    private fun drawTransformedBitmap(
        canvas: Canvas,
        canvasW: Int,
        canvasH: Int,
        source: Bitmap?,
        transform: TransformState
    ) {
        canvas.drawColor(transform.marginColor.argb)
        if (source == null || source.width <= 0 || source.height <= 0) {
            drawEmptyPlaceholder(canvas, canvasW, canvasH)
            return
        }

        val rot = ((transform.rotationDeg % 360) + 360) % 360
        val effSrcW = if (rot == 90 || rot == 270) source.height.toFloat() else source.width.toFloat()
        val effSrcH = if (rot == 90 || rot == 270) source.width.toFloat() else source.height.toFloat()

        val baseScaleX: Float
        val baseScaleY: Float
        when (transform.scaleMode) {
            ScaleMode.FIT -> {
                val s = min(canvasW / effSrcW, canvasH / effSrcH)
                baseScaleX = s
                baseScaleY = s
            }
            ScaleMode.FILL -> {
                val s = max(canvasW / effSrcW, canvasH / effSrcH)
                baseScaleX = s
                baseScaleY = s
            }
            ScaleMode.STRETCH -> {
                baseScaleX = canvasW / effSrcW
                baseScaleY = canvasH / effSrcH
            }
        }

        val matrix = Matrix()
        matrix.postTranslate(-source.width / 2f, -source.height / 2f)
        if (rot != 0) matrix.postRotate(rot.toFloat())
        val sx = baseScaleX * transform.zoom * (if (transform.flipH) -1f else 1f)
        val sy = baseScaleY * transform.zoom * (if (transform.flipV) -1f else 1f)
        matrix.postScale(sx, sy)
        matrix.postTranslate(
            canvasW / 2f + transform.panX * canvasW,
            canvasH / 2f + transform.panY * canvasH
        )

        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(source, matrix, paint)
    }

    private fun drawEmptyPlaceholder(canvas: Canvas, w: Int, h: Int) {
        val paint = Paint().apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            textSize = min(w, h) * 0.08f
            isAntiAlias = false
        }
        canvas.drawText("Pick Image, PDF, Text or QR", w / 2f, h / 2f, paint)
    }

    private fun contrastOn(fill: PigmentColor): PigmentColor {
        return when (fill) {
            PigmentColor.WHITE, PigmentColor.AMBER -> PigmentColor.BLACK
            PigmentColor.BLACK, PigmentColor.RED -> PigmentColor.WHITE
        }
    }

    private fun drawTextCard(
        canvas: Canvas,
        w: Int,
        h: Int,
        cfg: TextCardConfig,
        forceTwoColor: Boolean
    ) {
        val bg = sanitizeColor(cfg.backgroundColor, forceTwoColor)
        var fg = sanitizeColor(cfg.textColor, forceTwoColor)
        var accent = sanitizeColor(cfg.accentColor, forceTwoColor)
        if (fg == bg) fg = if (bg == PigmentColor.BLACK) PigmentColor.WHITE else PigmentColor.BLACK
        if (accent == bg) accent = fg

        canvas.drawColor(bg.argb)

        when (cfg.layoutStyle) {
            CardLayoutStyle.NAME_BADGE -> {
                drawNameBadgeCard(canvas, w, h, cfg, bg, fg, accent)
                return
            }
            CardLayoutStyle.DESK_NAMEPLATE -> {
                drawNameplateCard(canvas, w, h, cfg, bg, fg, accent)
                return
            }
            CardLayoutStyle.STATUS_SIGN -> {
                drawStatusBannerCard(canvas, w, h, cfg, bg, fg, accent)
                return
            }
            CardLayoutStyle.PRICE_TAG -> {
                drawPriceTagCard(canvas, w, h, cfg, bg, fg, accent)
                return
            }
            CardLayoutStyle.STANDARD -> Unit
        }

        val pad = max(8, (min(w, h) * 0.05f).roundToInt())
        if (cfg.showBorder) {
            val borderPaint = Paint().apply {
                color = accent.argb
                style = Paint.Style.STROKE
                strokeWidth = max(2f, min(w, h) * 0.012f)
                isAntiAlias = false
            }
            canvas.drawRect(pad / 2f, pad / 2f, w - pad / 2f, h - pad / 2f, borderPaint)
        }

        var topY = pad.toFloat() + 4f
        if (cfg.headerText.isNotBlank()) {
            val headerSize = (min(w, h) * 0.065f).coerceIn(10f, 26f)
            val headerPaint = Paint().apply {
                color = accent.argb
                textSize = headerSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                isAntiAlias = false
            }
            canvas.drawText(cfg.headerText.trim().uppercase(), w / 2f, topY + headerSize, headerPaint)
            topY += headerSize * 1.45f
            val rulePaint = Paint().apply {
                color = accent.argb
                strokeWidth = 2f
                isAntiAlias = false
            }
            canvas.drawLine(pad * 1.2f, topY, w - pad * 1.2f, topY, rulePaint)
            topY += 6f
        }

        val footerReserve = if (cfg.footerText.isNotBlank()) (min(w, h) * 0.12f).coerceIn(18f, 36f) else 0f
        val availW = (w - pad * 2.2f).roundToInt().coerceAtLeast(32)
        val availH = (h - topY - pad - footerReserve).roundToInt().coerceAtLeast(24)
        drawAutoFittedText(canvas, cfg.bodyText.ifBlank { " " }, cfg, fg.argb, (w - availW) / 2f, topY, availW, availH)

        if (cfg.footerText.isNotBlank()) {
            val fp = Paint().apply {
                color = accent.argb
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = (footerReserve * 0.6f).coerceIn(10f, 22f)
                isAntiAlias = false
            }
            canvas.drawText(cfg.footerText.trim(), w / 2f, h - pad - 4f, fp)
        }
    }

    private fun drawNameBadgeCard(
        canvas: Canvas,
        w: Int,
        h: Int,
        cfg: TextCardConfig,
        bg: PigmentColor,
        fg: PigmentColor,
        accent: PigmentColor
    ) {
        val headerH = (h * 0.28f).coerceIn(28f, h * 0.34f)
        val footerH = (h * 0.13f).coerceIn(14f, h * 0.18f)
        val fillPaint = Paint().apply { color = accent.argb; style = Paint.Style.FILL; isAntiAlias = false }
        canvas.drawRect(0f, 0f, w.toFloat(), headerH, fillPaint)
        canvas.drawRect(0f, h - footerH, w.toFloat(), h.toFloat(), fillPaint)

        if (cfg.showBorder) {
            val border = Paint().apply {
                color = accent.argb
                style = Paint.Style.STROKE
                strokeWidth = max(3f, min(w, h) * 0.015f)
                isAntiAlias = false
            }
            canvas.drawRect(1.5f, 1.5f, w - 1.5f, h - 1.5f, border)
        }

        val onAccent = contrastOn(accent).argb
        val headerLabel = cfg.headerText.ifBlank { "HELLO\nMY NAME IS" }.trim().uppercase()
        drawBlockTextCentered(
            canvas = canvas,
            text = headerLabel,
            colorArgb = onAccent,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            left = 10f,
            top = 4f,
            availW = (w - 20).coerceAtLeast(32),
            availH = (headerH - 8f).roundToInt().coerceAtLeast(16),
            alignment = Layout.Alignment.ALIGN_CENTER
        )

        val padX = max(12, (w * 0.06f).roundToInt())
        val midTop = headerH + 6f
        val midH = (h - headerH - footerH - 12f).roundToInt().coerceAtLeast(24)
        drawAutoFittedText(
            canvas = canvas,
            text = cfg.bodyText.ifBlank { "YOUR NAME" },
            cfg = cfg,
            colorArgb = fg.argb,
            left = padX.toFloat(),
            top = midTop,
            availW = (w - padX * 2).coerceAtLeast(32),
            availH = midH
        )

        if (cfg.footerText.isNotBlank()) {
            drawBlockTextCentered(
                canvas = canvas,
                text = cfg.footerText.trim(),
                colorArgb = onAccent,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                left = 10f,
                top = h - footerH + 2f,
                availW = (w - 20).coerceAtLeast(32),
                availH = (footerH - 4f).roundToInt().coerceAtLeast(12),
                alignment = Layout.Alignment.ALIGN_CENTER
            )
        }
    }

    private fun drawNameplateCard(
        canvas: Canvas,
        w: Int,
        h: Int,
        cfg: TextCardConfig,
        bg: PigmentColor,
        fg: PigmentColor,
        accent: PigmentColor
    ) {
        val pad = max(8, (min(w, h) * 0.045f).roundToInt())
        if (cfg.showBorder) {
            val outer = Paint().apply {
                color = accent.argb
                style = Paint.Style.STROKE
                strokeWidth = max(3f, min(w, h) * 0.018f)
                isAntiAlias = false
            }
            canvas.drawRect(pad / 2f, pad / 2f, w - pad / 2f, h - pad / 2f, outer)
            val inner = Paint().apply {
                color = fg.argb
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
                isAntiAlias = false
            }
            canvas.drawRect(pad * 0.9f, pad * 0.9f, w - pad * 0.9f, h - pad * 0.9f, inner)
        }

        val headerReserve = if (cfg.headerText.isNotBlank()) (h * 0.18f).coerceIn(18f, 44f) else 0f
        val footerReserve = if (cfg.footerText.isNotBlank()) (h * 0.18f).coerceIn(18f, 44f) else 0f

        if (cfg.headerText.isNotBlank()) {
            drawBlockTextCentered(
                canvas = canvas,
                text = cfg.headerText.trim().uppercase(),
                colorArgb = accent.argb,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                left = pad * 1.4f,
                top = pad * 1.1f,
                availW = (w - pad * 2.8f).roundToInt().coerceAtLeast(32),
                availH = headerReserve.roundToInt().coerceAtLeast(14),
                alignment = Layout.Alignment.ALIGN_CENTER
            )
        }

        val bodyTop = pad * 1.1f + headerReserve
        val bodyH = (h - bodyTop - pad * 1.2f - footerReserve - 8f).roundToInt().coerceAtLeast(24)
        drawAutoFittedText(
            canvas = canvas,
            text = cfg.bodyText.ifBlank { "YOUR NAME" },
            cfg = cfg,
            colorArgb = fg.argb,
            left = pad * 1.4f,
            top = bodyTop,
            availW = (w - pad * 2.8f).roundToInt().coerceAtLeast(32),
            availH = bodyH
        )

        if (cfg.footerText.isNotBlank()) {
            val ruleY = h - pad * 1.1f - footerReserve - 4f
            val rule = Paint().apply { color = accent.argb; strokeWidth = max(2f, min(w, h) * 0.01f); isAntiAlias = false }
            canvas.drawLine(w * 0.18f, ruleY, w * 0.82f, ruleY, rule)
            drawBlockTextCentered(
                canvas = canvas,
                text = cfg.footerText.trim(),
                colorArgb = fg.argb,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                left = pad * 1.4f,
                top = ruleY + 4f,
                availW = (w - pad * 2.8f).roundToInt().coerceAtLeast(32),
                availH = footerReserve.roundToInt().coerceAtLeast(14),
                alignment = Layout.Alignment.ALIGN_CENTER
            )
        }
    }

    private fun drawStatusBannerCard(
        canvas: Canvas,
        w: Int,
        h: Int,
        cfg: TextCardConfig,
        bg: PigmentColor,
        fg: PigmentColor,
        accent: PigmentColor
    ) {
        val headerH = (h * 0.30f).coerceIn(28f, h * 0.36f)
        val bannerPaint = Paint().apply { color = accent.argb; style = Paint.Style.FILL; isAntiAlias = false }
        canvas.drawRect(0f, 0f, w.toFloat(), headerH, bannerPaint)

        if (cfg.showBorder) {
            val border = Paint().apply {
                color = accent.argb
                style = Paint.Style.STROKE
                strokeWidth = max(3f, min(w, h) * 0.016f)
                isAntiAlias = false
            }
            canvas.drawRect(1.5f, 1.5f, w - 1.5f, h - 1.5f, border)
        }

        val onAccent = contrastOn(accent).argb
        val statusHeader = cfg.headerText.ifBlank { "STATUS" }.trim().uppercase()
        drawBlockTextCentered(
            canvas = canvas,
            text = statusHeader,
            colorArgb = onAccent,
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
            left = 10f,
            top = 4f,
            availW = (w - 20).coerceAtLeast(32),
            availH = (headerH - 8f).roundToInt().coerceAtLeast(16),
            alignment = Layout.Alignment.ALIGN_CENTER
        )

        val footerReserve = if (cfg.footerText.isNotBlank()) (h * 0.16f).coerceIn(16f, 40f) else 0f
        val padX = max(10, (w * 0.05f).roundToInt())
        val midTop = headerH + 8f
        val midH = (h - headerH - footerReserve - 16f).roundToInt().coerceAtLeast(24)
        drawAutoFittedText(
            canvas = canvas,
            text = cfg.bodyText.ifBlank { "Do Not Disturb" },
            cfg = cfg,
            colorArgb = fg.argb,
            left = padX.toFloat(),
            top = midTop,
            availW = (w - padX * 2).coerceAtLeast(32),
            availH = midH
        )

        if (cfg.footerText.isNotBlank()) {
            drawBlockTextCentered(
                canvas = canvas,
                text = cfg.footerText.trim(),
                colorArgb = accent.argb,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                left = padX.toFloat(),
                top = h - footerReserve - 4f,
                availW = (w - padX * 2).coerceAtLeast(32),
                availH = footerReserve.roundToInt().coerceAtLeast(14),
                alignment = Layout.Alignment.ALIGN_CENTER
            )
        }
    }

    private fun drawPriceTagCard(
        canvas: Canvas,
        w: Int,
        h: Int,
        cfg: TextCardConfig,
        bg: PigmentColor,
        fg: PigmentColor,
        accent: PigmentColor
    ) {
        val pad = max(8, (min(w, h) * 0.04f).roundToInt())
        if (cfg.showBorder) {
            val border = Paint().apply {
                color = fg.argb
                style = Paint.Style.STROKE
                strokeWidth = max(2.5f, min(w, h) * 0.014f)
                isAntiAlias = false
            }
            canvas.drawRect(2f, 2f, w - 2f, h - 2f, border)
        }

        val onAccent = contrastOn(accent).argb
        val isWideShelf = w > h * 1.65f // 2.13" (250x122) or 2.9" (296x128) landscape shelf tag
        val priceText = cfg.footerText.ifBlank { "$10.00" }.trim()

        if (isWideShelf) {
            // Left 58%: optional category pill + item title; Right 42%: high-visibility solid price block
            val splitX = (w * 0.58f).roundToInt()
            val priceRectFill = Paint().apply { color = accent.argb; style = Paint.Style.FILL; isAntiAlias = false }
            canvas.drawRect(splitX.toFloat(), 0f, w.toFloat(), h.toFloat(), priceRectFill)

            val tagH = if (cfg.headerText.isNotBlank()) (h * 0.24f).coerceIn(18f, 34f) else 0f
            if (cfg.headerText.isNotBlank()) {
                val pillPaint = Paint().apply { color = accent.argb; style = Paint.Style.FILL; isAntiAlias = false }
                canvas.drawRect(0f, 0f, splitX.toFloat(), tagH, pillPaint)
                drawBlockTextCentered(
                    canvas = canvas,
                    text = cfg.headerText.trim().uppercase(),
                    colorArgb = onAccent,
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                    left = 6f,
                    top = 2f,
                    availW = (splitX - 12).coerceAtLeast(24),
                    availH = (tagH - 4f).roundToInt().coerceAtLeast(14),
                    alignment = Layout.Alignment.ALIGN_CENTER
                )
            }

            drawAutoFittedText(
                canvas = canvas,
                text = cfg.bodyText.ifBlank { "ITEM NAME" },
                cfg = cfg,
                colorArgb = fg.argb,
                left = pad.toFloat(),
                top = tagH + 4f,
                availW = (splitX - pad * 2).coerceAtLeast(32),
                availH = (h - tagH - pad - 4f).roundToInt().coerceAtLeast(24)
            )

            drawBlockTextCentered(
                canvas = canvas,
                text = priceText,
                colorArgb = onAccent,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                left = splitX + 6f,
                top = 8f,
                availW = (w - splitX - 12).coerceAtLeast(32),
                availH = (h - 16).coerceAtLeast(24),
                alignment = Layout.Alignment.ALIGN_CENTER
            )
        } else {
            // Stacked retail placard (4.2", 7.5", portrait): header strip + large item text + bold bottom price block
            val headerH = if (cfg.headerText.isNotBlank()) (h * 0.16f).coerceIn(22f, 52f) else 0f
            val priceH = (h * 0.36f).coerceIn(40f, h * 0.42f)

            if (cfg.headerText.isNotBlank()) {
                val hp = Paint().apply { color = fg.argb; style = Paint.Style.FILL; isAntiAlias = false }
                canvas.drawRect(0f, 0f, w.toFloat(), headerH, hp)
                drawBlockTextCentered(
                    canvas = canvas,
                    text = cfg.headerText.trim().uppercase(),
                    colorArgb = contrastOn(fg).argb,
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                    left = pad.toFloat(),
                    top = 3f,
                    availW = (w - pad * 2).coerceAtLeast(32),
                    availH = (headerH - 6f).roundToInt().coerceAtLeast(14),
                    alignment = Layout.Alignment.ALIGN_CENTER
                )
            }

            val priceFill = Paint().apply { color = accent.argb; style = Paint.Style.FILL; isAntiAlias = false }
            canvas.drawRect(0f, h - priceH, w.toFloat(), h.toFloat(), priceFill)

            val midTop = headerH + pad * 0.6f
            val midH = (h - headerH - priceH - pad * 1.2f).roundToInt().coerceAtLeast(24)
            drawAutoFittedText(
                canvas = canvas,
                text = cfg.bodyText.ifBlank { "ITEM NAME" },
                cfg = cfg,
                colorArgb = fg.argb,
                left = pad.toFloat(),
                top = midTop,
                availW = (w - pad * 2).coerceAtLeast(32),
                availH = midH
            )

            drawBlockTextCentered(
                canvas = canvas,
                text = priceText,
                colorArgb = onAccent,
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                left = pad.toFloat(),
                top = h - priceH + 6f,
                availW = (w - pad * 2).coerceAtLeast(32),
                availH = (priceH - 12f).roundToInt().coerceAtLeast(20),
                alignment = Layout.Alignment.ALIGN_CENTER
            )
        }
    }

    private fun drawAutoFittedText(
        canvas: Canvas,
        text: String,
        cfg: TextCardConfig,
        colorArgb: Int,
        left: Float,
        top: Float,
        availW: Int,
        availH: Int
    ) {
        val textPaint = TextPaint().apply {
            color = colorArgb
            typeface = cfg.fontStyle.typeface
            isAntiAlias = false // Crisp bi-level edges for e-ink
        }

        val chosenSize = if (cfg.autoSize) {
            findBestFontSize(text, textPaint, availW, availH, cfg.alignment.alignment)
        } else {
            cfg.manualFontSizeSp.coerceIn(8f, 96f)
        }
        textPaint.textSize = chosenSize

        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, textPaint, availW)
            .setAlignment(cfg.alignment.alignment)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.15f)
            .build()

        val startY = top + max(0f, (availH - layout.height) / 2f)
        canvas.save()
        canvas.translate(left, startY)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun drawBlockTextCentered(
        canvas: Canvas,
        text: String,
        colorArgb: Int,
        typeface: Typeface,
        left: Float,
        top: Float,
        availW: Int,
        availH: Int,
        alignment: Layout.Alignment
    ) {
        val paint = TextPaint().apply {
            color = colorArgb
            this.typeface = typeface
            isAntiAlias = false
        }
        paint.textSize = findBestFontSize(text, paint, availW, availH, alignment, maxCap = 120f)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, availW)
            .setAlignment(alignment)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.08f)
            .build()
        val startY = top + max(0f, (availH - layout.height) / 2f)
        canvas.save()
        canvas.translate(left, startY)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun findBestFontSize(
        text: String,
        paint: TextPaint,
        maxW: Int,
        maxH: Int,
        alignment: Layout.Alignment,
        maxCap: Float = 84f
    ): Float {
        var lo = 9f
        var hi = min(maxW, maxH).toFloat().coerceAtMost(maxCap)
        var best = lo
        while (hi - lo > 0.5f) {
            val mid = (lo + hi) / 2f
            paint.textSize = mid
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, maxW)
                .setAlignment(alignment)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.15f)
                .build()
            if (layout.height <= maxH) {
                best = mid
                lo = mid
            } else {
                hi = mid
            }
        }
        return best
    }

    private fun drawQrCard(
        canvas: Canvas,
        w: Int,
        h: Int,
        cfg: QrCardConfig,
        forceTwoColor: Boolean
    ) {
        val bg = sanitizeColor(cfg.backgroundColor, forceTwoColor)
        var qrCol = sanitizeColor(cfg.qrColor, forceTwoColor)
        var accent = sanitizeColor(cfg.accentColor, forceTwoColor)
        if (qrCol == bg) qrCol = if (bg == PigmentColor.BLACK) PigmentColor.WHITE else PigmentColor.BLACK
        if (accent == bg) accent = qrCol

        canvas.drawColor(bg.argb)
        val pad = max(6, (min(w, h) * 0.04f).roundToInt())

        if (cfg.showBorder) {
            val borderPaint = Paint().apply {
                color = accent.argb
                style = Paint.Style.STROKE
                strokeWidth = max(2f, min(w, h) * 0.012f)
                isAntiAlias = false
            }
            canvas.drawRect(pad / 2f, pad / 2f, w - pad / 2f, h - pad / 2f, borderPaint)
        }

        val payload = QrPayloadHelper.buildPayload(cfg)
        val matrix = runCatching { QrPayloadHelper.encodeQrMatrix(payload, 1) }.getOrNull()

        val hasTitle = cfg.title.isNotBlank()
        val hasSubtitle = cfg.subtitle.isNotBlank()
        val isWide = w > h * 1.35f

        if (matrix != null) {
            if (isWide && (hasTitle || hasSubtitle)) {
                // Side-by-side layout for wide displays (2.9", 2.13", landscape 4.2"/7.5")
                val qrSide = (h - pad * 2.2f).roundToInt().coerceAtLeast(40)
                val qrLeft = pad.toFloat() + 2f
                val qrTop = (h - qrSide) / 2f
                if (QrPayloadHelper.modulePixels(matrix.width, qrSide.toFloat()) == 0) {
                    drawQrTooLong(canvas, w, h, qrCol.argb)
                    return
                }
                drawCrispBitMatrix(canvas, matrix, qrLeft, qrTop, qrSide.toFloat(), qrSide.toFloat(), qrCol.argb, bg.argb)

                val textLeft = qrLeft + qrSide + pad
                val textW = (w - textLeft - pad).roundToInt().coerceAtLeast(32)
                drawQrSideCaption(canvas, textLeft, pad.toFloat(), textW, h - pad * 2, cfg, accent.argb, qrCol.argb)
            } else {
                // Stacked layout
                val reserveTop = if (hasTitle) (h * 0.14f) else 0f
                val reserveBottom = if (hasSubtitle) (h * 0.13f) else 0f
                val maxQr = min((w - pad * 2.4f), (h - pad * 2.4f - reserveTop - reserveBottom)).roundToInt().coerceAtLeast(40)
                val qrLeft = (w - maxQr) / 2f
                val qrTop = pad + reserveTop + ((h - pad * 2 - reserveTop - reserveBottom) - maxQr) / 2f
                if (QrPayloadHelper.modulePixels(matrix.width, maxQr.toFloat()) == 0) {
                    drawQrTooLong(canvas, w, h, qrCol.argb)
                    return
                }
                drawCrispBitMatrix(canvas, matrix, qrLeft, qrTop, maxQr.toFloat(), maxQr.toFloat(), qrCol.argb, bg.argb)

                if (hasTitle) {
                    val p = Paint().apply {
                        color = accent.argb
                        textAlign = Paint.Align.CENTER
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textSize = (reserveTop * 0.65f).coerceIn(10f, 28f)
                        isAntiAlias = false
                    }
                    canvas.drawText(cfg.title.trim(), w / 2f, pad + p.textSize, p)
                }
                if (hasSubtitle) {
                    val p = Paint().apply {
                        color = qrCol.argb
                        textAlign = Paint.Align.CENTER
                        typeface = Typeface.SANS_SERIF
                        textSize = (reserveBottom * 0.55f).coerceIn(9f, 20f)
                        isAntiAlias = false
                    }
                    canvas.drawText(cfg.subtitle.trim(), w / 2f, h - pad - 4f, p)
                }
            }
        } else {
            drawQrTooLong(canvas, w, h, qrCol.argb)
        }
    }

    /** Shown in place of a code that can't be made or won't fit, so it never just goes missing (G-6). */
    private fun drawQrTooLong(canvas: Canvas, w: Int, h: Int, textArgb: Int) {
        val p = Paint().apply {
            color = textArgb
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = (min(w, h) * 0.08f).coerceIn(10f, 24f)
            isAntiAlias = false
        }
        canvas.drawText("QR text too long", w / 2f, h / 2f - p.textSize * 0.2f, p)
        canvas.drawText("for this display", w / 2f, h / 2f + p.textSize * 1.0f, p)
    }

    private fun drawQrSideCaption(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Int,
        height: Int,
        cfg: QrCardConfig,
        accentArgb: Int,
        bodyArgb: Int
    ) {
        var curY = top + 6f
        if (cfg.title.isNotBlank()) {
            val tp = TextPaint().apply {
                color = accentArgb
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = (height * 0.18f).coerceIn(12f, 34f)
                isAntiAlias = false
            }
            val layout = StaticLayout.Builder.obtain(cfg.title.trim(), 0, cfg.title.trim().length, tp, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            canvas.save()
            canvas.translate(left, curY)
            layout.draw(canvas)
            canvas.restore()
            curY += layout.height + 6f
        }
        if (cfg.subtitle.isNotBlank()) {
            val sp = TextPaint().apply {
                color = bodyArgb
                typeface = Typeface.SANS_SERIF
                textSize = (height * 0.12f).coerceIn(10f, 22f)
                isAntiAlias = false
            }
            val sub = cfg.subtitle.trim()
            val layout = StaticLayout.Builder.obtain(sub, 0, sub.length, sp, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            canvas.save()
            canvas.translate(left, curY)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun drawCrispBitMatrix(
        canvas: Canvas,
        matrix: BitMatrix,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        fgArgb: Int,
        bgArgb: Int
    ) {
        val bgPaint = Paint().apply { color = bgArgb; style = Paint.Style.FILL; isAntiAlias = false }
        canvas.drawRect(left, top, left + width, top + height, bgPaint)

        val mw = matrix.width.coerceAtLeast(1)
        val mh = matrix.height.coerceAtLeast(1)
        // Integer module scaling ensures crisp, scannable modules on low-DPI e-ink
        val modulePx = max(1, min(width / mw, height / mh).toInt())
        val actualW = modulePx * mw
        val actualH = modulePx * mh
        val ox = left + (width - actualW) / 2f
        val oy = top + (height - actualH) / 2f

        val fgPaint = Paint().apply { color = fgArgb; style = Paint.Style.FILL; isAntiAlias = false }
        for (y in 0 until mh) {
            for (x in 0 until mw) {
                if (matrix[x, y]) {
                    val rx = ox + x * modulePx
                    val ry = oy + y * modulePx
                    canvas.drawRect(rx, ry, rx + modulePx, ry + modulePx, fgPaint)
                }
            }
        }
    }

    private fun drawTestPattern(
        canvas: Canvas,
        w: Int,
        h: Int,
        model: EzSignDisplayModel,
        forceTwoColor: Boolean
    ) {
        canvas.drawColor(Color.WHITE)
        val barH = max(16, (h * 0.16f).roundToInt())
        val colors = if (forceTwoColor) {
            listOf(PigmentColor.BLACK, PigmentColor.WHITE)
        } else {
            listOf(PigmentColor.BLACK, PigmentColor.WHITE, PigmentColor.AMBER, PigmentColor.RED)
        }
        val barW = w.toFloat() / colors.size
        val p = Paint().apply { style = Paint.Style.FILL; isAntiAlias = false }
        colors.forEachIndexed { idx, col ->
            p.color = col.argb
            canvas.drawRect(idx * barW, 0f, (idx + 1) * barW, barH.toFloat(), p)
        }

        val border = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 3f
            isAntiAlias = false
        }
        canvas.drawRect(1.5f, 1.5f, w - 1.5f, h - 1.5f, border)

        val tp = Paint().apply {
            color = Color.BLACK
            textSize = (min(w, h) * 0.08f).coerceIn(10f, 24f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            isAntiAlias = false
        }
        // Corner orientation markers
        canvas.drawText("TL", 6f, barH + tp.textSize + 4f, tp)
        tp.textAlign = Paint.Align.RIGHT
        canvas.drawText("TR", w - 6f, barH + tp.textSize + 4f, tp)
        tp.textAlign = Paint.Align.LEFT
        canvas.drawText("BL", 6f, h - 8f, tp)
        tp.textAlign = Paint.Align.RIGHT
        canvas.drawText("BR", w - 6f, h - 8f, tp)

        // Center directional arrow & model info
        tp.textAlign = Paint.Align.CENTER
        val cy = barH + (h - barH) / 2f
        canvas.drawText("▲ UP ▲", w / 2f, cy - tp.textSize * 0.6f, tp)
        canvas.drawText("${model.sizeFamily.inchLabel} ${model.colorMode.shortLabel} ${w}x${h}", w / 2f, cy + tp.textSize * 0.8f, tp)
    }

    fun applyPostDitherOverlays(
        indices: ByteArray,
        width: Int,
        height: Int,
        overlay: OverlayConfig,
        forceTwoColor: Boolean
    ) {
        if (overlay.bannerPosition != BannerPosition.NONE && overlay.bannerText.isNotBlank()) {
            val bg = sanitizeColor(overlay.bannerBackground, forceTwoColor).index.toByte()
            val fg = sanitizeColor(overlay.bannerForeground, forceTwoColor).index.toByte()
            val bannerH = max(20, (height * 0.14f).roundToInt()).coerceAtMost(height / 3)
            val startY = if (overlay.bannerPosition == BannerPosition.TOP) 0 else height - bannerH

            // Render crisp banner text onto scratch bitmap then composite exact index
            val scratch = Bitmap.createBitmap(width, bannerH, Bitmap.Config.ARGB_8888)
            val c = Canvas(scratch)
            c.drawColor(Color.WHITE)
            val p = Paint().apply {
                color = Color.BLACK
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = (bannerH * 0.58f).coerceIn(11f, 36f)
                isAntiAlias = false
            }
            val bounds = Rect()
            val text = overlay.bannerText.trim()
            p.getTextBounds(text, 0, text.length, bounds)
            val baseline = (bannerH - bounds.height()) / 2f - bounds.top
            c.drawText(text, width / 2f, baseline, p)

            val rowPx = IntArray(width)
            for (y in 0 until bannerH) {
                scratch.getPixels(rowPx, 0, width, 0, y, width, 1)
                val destRow = (startY + y) * width
                for (x in 0 until width) {
                    val lum = (rowPx[x] ushr 16) and 0xFF
                    indices[destRow + x] = if (lum < 128) fg else bg
                }
            }
            scratch.recycle()
        }

        if (overlay.cornerQrPosition != CornerQrPosition.NONE && overlay.cornerQrPayload.isNotBlank()) {
            val matrix = runCatching {
                QrPayloadHelper.encodeQrMatrix(overlay.cornerQrPayload, 1)
            }.getOrNull()
            // Grow the corner code up to the display's short side if it needs to; skip it only if it can't fit at all.
            val qrTarget = matrix?.let { max(max(36, (min(width, height) * 0.28f).roundToInt()), max(it.width, it.height)) } ?: 0
            if (matrix != null && qrTarget <= min(width, height)) {
                val modulePx = max(1, qrTarget / max(matrix.width, matrix.height))
                val boxW = modulePx * matrix.width
                val boxH = modulePx * matrix.height
                val margin = 4
                val ox = when (overlay.cornerQrPosition) {
                    CornerQrPosition.BOTTOM_LEFT -> margin
                    CornerQrPosition.BOTTOM_RIGHT, CornerQrPosition.TOP_RIGHT -> (width - boxW - margin).coerceAtLeast(0)
                    CornerQrPosition.NONE -> 0
                }
                val oy = when (overlay.cornerQrPosition) {
                    CornerQrPosition.TOP_RIGHT -> margin
                    CornerQrPosition.BOTTOM_LEFT, CornerQrPosition.BOTTOM_RIGHT -> (height - boxH - margin).coerceAtLeast(0)
                    CornerQrPosition.NONE -> 0
                }

                // White quiet background + crisp black modules
                for (dy in 0 until boxH) {
                    val py = oy + dy
                    if (py !in 0 until height) continue
                    val my = dy / modulePx
                    for (dx in 0 until boxW) {
                        val px = ox + dx
                        if (px !in 0 until width) continue
                        val mx = dx / modulePx
                        val isSet = mx < matrix.width && my < matrix.height && matrix[mx, my]
                        indices[py * width + px] = if (isSet) 0 else 1
                    }
                }
            }
        }

        if (overlay.borderWidthPx > 0) {
            val bw = overlay.borderWidthPx.coerceIn(1, 16)
            val bc = sanitizeColor(overlay.borderColor, forceTwoColor).index.toByte()
            for (y in 0 until height) {
                for (x in 0 until width) {
                    if (x < bw || x >= width - bw || y < bw || y >= height - bw) {
                        indices[y * width + x] = bc
                    }
                }
            }
        }
    }

    private fun sanitizeColor(color: PigmentColor, forceTwoColor: Boolean): PigmentColor {
        return if (forceTwoColor && (color == PigmentColor.AMBER || color == PigmentColor.RED)) {
            PigmentColor.BLACK
        } else {
            color
        }
    }

    private fun thresholdCrispPalette(pixels: IntArray, forceTwoColor: Boolean): ByteArray {
        val allowed = if (forceTwoColor) {
            intArrayOf(0, 1)
        } else {
            intArrayOf(0, 1, 2, 3)
        }
        val out = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            out[i] = ColorQuantizer.nearestPaletteIndex(r, g, b, allowed).toByte()
        }
        return out
    }
}
