package com.creuzerm.ezsignprintdriver.protocol

enum class EzSignColorMode(val bpp: Int, val displayName: String, val shortLabel: String) {
    FOUR_COLOR(bpp = 2, displayName = "4-Color (B/W/Y/R)", shortLabel = "4C"),
    TWO_COLOR(bpp = 1, displayName = "2-Color (B/W)", shortLabel = "2C")
}

enum class EzSignSizeFamily(val inchLabel: String, val logicalW: Int, val logicalH: Int) {
    SIZE_2_13("2.13\"", 250, 122),
    SIZE_2_9("2.9\"", 296, 128),
    SIZE_4_2("4.2\"", 400, 300),
    SIZE_7_5("7.5\"", 800, 480)
}

enum class EzSignDisplayModel(
    val id: String,
    val displayName: String,
    val sizeFamily: EzSignSizeFamily,
    val colorMode: EzSignColorMode,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val nativeWidth: Int,
    val nativeHeight: Int,
    val defaultFlipH: Boolean,
    val defaultNativeRotateCw: Int,
    val mediaSizeId: String,
    val mediaWidthMils: Int,
    val mediaHeightMils: Int,
    val refreshBudgetSeconds: Int
) {
    SIZE_4_2_4C(
        id = "4_2_4c",
        displayName = "4.2\" 4-Color (400×300)",
        sizeFamily = EzSignSizeFamily.SIZE_4_2,
        colorMode = EzSignColorMode.FOUR_COLOR,
        logicalWidth = 400,
        logicalHeight = 300,
        nativeWidth = 400,
        nativeHeight = 300,
        defaultFlipH = true,
        defaultNativeRotateCw = 0,
        mediaSizeId = "EZSIGN_4_2",
        mediaWidthMils = 3346,
        mediaHeightMils = 2508,
        refreshBudgetSeconds = 45
    ),
    SIZE_4_2_2C(
        id = "4_2_2c",
        displayName = "4.2\" 2-Color (400×300)",
        sizeFamily = EzSignSizeFamily.SIZE_4_2,
        colorMode = EzSignColorMode.TWO_COLOR,
        logicalWidth = 400,
        logicalHeight = 300,
        nativeWidth = 400,
        nativeHeight = 300,
        defaultFlipH = true,
        defaultNativeRotateCw = 0,
        mediaSizeId = "EZSIGN_4_2",
        mediaWidthMils = 3346,
        mediaHeightMils = 2508,
        refreshBudgetSeconds = 15
    ),
    SIZE_2_9_4C(
        id = "2_9_4c",
        displayName = "2.9\" 4-Color (296×128)",
        sizeFamily = EzSignSizeFamily.SIZE_2_9,
        colorMode = EzSignColorMode.FOUR_COLOR,
        logicalWidth = 296,
        logicalHeight = 128,
        nativeWidth = 128,
        nativeHeight = 296,
        defaultFlipH = false,
        defaultNativeRotateCw = 90,
        mediaSizeId = "EZSIGN_2_9",
        mediaWidthMils = 2634,
        mediaHeightMils = 1142,
        refreshBudgetSeconds = 45
    ),
    SIZE_2_9_2C(
        id = "2_9_2c",
        displayName = "2.9\" 2-Color (296×128)",
        sizeFamily = EzSignSizeFamily.SIZE_2_9,
        colorMode = EzSignColorMode.TWO_COLOR,
        logicalWidth = 296,
        logicalHeight = 128,
        nativeWidth = 128,
        nativeHeight = 296,
        defaultFlipH = false,
        defaultNativeRotateCw = 90,
        mediaSizeId = "EZSIGN_2_9",
        mediaWidthMils = 2634,
        mediaHeightMils = 1142,
        refreshBudgetSeconds = 15
    ),
    SIZE_2_13_4C(
        id = "2_13_4c",
        displayName = "2.13\" 4-Color (250×122)",
        sizeFamily = EzSignSizeFamily.SIZE_2_13,
        colorMode = EzSignColorMode.FOUR_COLOR,
        logicalWidth = 250,
        logicalHeight = 122,
        nativeWidth = 128,
        nativeHeight = 250,
        defaultFlipH = false,
        defaultNativeRotateCw = 90,
        mediaSizeId = "EZSIGN_2_13",
        mediaWidthMils = 1911,
        mediaHeightMils = 933,
        refreshBudgetSeconds = 45
    ),
    SIZE_2_13_2C(
        id = "2_13_2c",
        displayName = "2.13\" 2-Color (250×122)",
        sizeFamily = EzSignSizeFamily.SIZE_2_13,
        colorMode = EzSignColorMode.TWO_COLOR,
        logicalWidth = 250,
        logicalHeight = 122,
        nativeWidth = 128,
        nativeHeight = 250,
        defaultFlipH = false,
        defaultNativeRotateCw = 90,
        mediaSizeId = "EZSIGN_2_13",
        mediaWidthMils = 1911,
        mediaHeightMils = 933,
        refreshBudgetSeconds = 15
    ),
    SIZE_7_5_4C(
        id = "7_5_4c",
        displayName = "7.5\" 4-Color (800×480)",
        sizeFamily = EzSignSizeFamily.SIZE_7_5,
        colorMode = EzSignColorMode.FOUR_COLOR,
        logicalWidth = 800,
        logicalHeight = 480,
        nativeWidth = 800,
        nativeHeight = 480,
        defaultFlipH = true,
        defaultNativeRotateCw = 0,
        mediaSizeId = "EZSIGN_7_5",
        mediaWidthMils = 6425,
        mediaHeightMils = 3846,
        refreshBudgetSeconds = 50
    ),
    SIZE_7_5_2C(
        id = "7_5_2c",
        displayName = "7.5\" 2-Color (800×480)",
        sizeFamily = EzSignSizeFamily.SIZE_7_5,
        colorMode = EzSignColorMode.TWO_COLOR,
        logicalWidth = 800,
        logicalHeight = 480,
        nativeWidth = 800,
        nativeHeight = 480,
        defaultFlipH = true,
        defaultNativeRotateCw = 0,
        mediaSizeId = "EZSIGN_7_5",
        mediaWidthMils = 6425,
        mediaHeightMils = 3846,
        refreshBudgetSeconds = 18
    );

    /** Canvas width and height for the requested orientation. */
    fun canvasSize(portrait: Boolean): Pair<Int, Int> {
        val long = maxOf(logicalWidth, logicalHeight)
        val short = minOf(logicalWidth, logicalHeight)
        return if (portrait) short to long else long to short
    }

    companion object {
        fun find(family: EzSignSizeFamily, colorMode: EzSignColorMode): EzSignDisplayModel {
            return entries.first { it.sizeFamily == family && it.colorMode == colorMode }
        }

        fun fromId(id: String?): EzSignDisplayModel {
            return entries.firstOrNull { it.id == id } ?: SIZE_4_2_4C
        }

        fun fromMediaSizeId(mediaId: String?, monochrome: Boolean): EzSignDisplayModel {
            val family = when (mediaId) {
                "EZSIGN_2_13" -> EzSignSizeFamily.SIZE_2_13
                "EZSIGN_2_9" -> EzSignSizeFamily.SIZE_2_9
                "EZSIGN_7_5" -> EzSignSizeFamily.SIZE_7_5
                else -> EzSignSizeFamily.SIZE_4_2
            }
            val color = if (monochrome) EzSignColorMode.TWO_COLOR else EzSignColorMode.FOUR_COLOR
            return find(family, color)
        }
    }
}

data class EzSignDeviceInfo(
    val uidHex: String,
    val deviceName: String,
    val reportedWidth: Int,
    val reportedHeight: Int,
    val bpp: Int,
    val numColorsByte: Int,
    val imageOrientation: Int,
    val rawHex: String,
    val matchedModel: EzSignDisplayModel?
)

enum class DitherMode(val displayName: String) {
    NONE("None (Crisp)"),
    FLOYD_STEINBERG("Floyd-Steinberg"),
    ATKINSON("Atkinson"),
    BAYER_4X4("Bayer 4×4")
}

enum class PaletteMode(val displayName: String, val allowedIndices: IntArray) {
    FULL_4C("4-Color", intArrayOf(0, 1, 2, 3)),
    BWR_3C("B/W/Red", intArrayOf(0, 1, 3)),
    BWY_3C("B/W/Yellow", intArrayOf(0, 1, 2)),
    BW_2C("B/W Only", intArrayOf(0, 1)),
    DUOTONE("Duotone", intArrayOf(0, 1))
}

enum class CompressionMode(val displayName: String) {
    LITERAL_ONLY("Safe Literal"),
    LZO1X_1_FAST("Fast LZO1X-1")
}

enum class ScaleMode(val displayName: String) {
    FIT("Fit"),
    FILL("Fill"),
    STRETCH("Stretch")
}

enum class PigmentColor(val index: Int, val label: String, val argb: Int) {
    BLACK(0, "Black", 0xFF000000.toInt()),
    WHITE(1, "White", 0xFFFFFFFF.toInt()),
    AMBER(2, "Yellow", 0xFFE49F0A.toInt()),
    RED(3, "Red", 0xFFDC2626.toInt());

    companion object {
        fun fromIndex(idx: Int): PigmentColor = entries.firstOrNull { it.index == idx } ?: BLACK
    }
}

data class ColorAdjustments(
    val ditherMode: DitherMode = DitherMode.ATKINSON,
    val paletteMode: PaletteMode = PaletteMode.FULL_4C,
    val brightness: Int = 0, // -100..+100
    val contrast: Float = 1.0f, // 0.4..2.5
    val saturation: Float = 1.0f, // 0.0..2.0
    val redBoost: Float = 1.0f, // 0.5..2.0
    val yellowBoost: Float = 1.0f, // 0.5..2.0
    val invert: Boolean = false,
    val autoInvertDark: Boolean = false,
    val whitenPaperThreshold: Int = 0, // 0 (off) or 180..250
    val duotoneForeground: PigmentColor = PigmentColor.RED,
    val duotoneBackground: PigmentColor = PigmentColor.WHITE
)

enum class BannerPosition(val displayName: String) {
    NONE("Off"),
    TOP("Top"),
    BOTTOM("Bottom")
}

enum class CornerQrPosition(val displayName: String) {
    NONE("Off"),
    BOTTOM_RIGHT("Bottom Right"),
    BOTTOM_LEFT("Bottom Left"),
    TOP_RIGHT("Top Right")
}

data class OverlayConfig(
    val bannerPosition: BannerPosition = BannerPosition.NONE,
    val bannerText: String = "",
    val bannerBackground: PigmentColor = PigmentColor.BLACK,
    val bannerForeground: PigmentColor = PigmentColor.WHITE,
    val borderWidthPx: Int = 0,
    val borderColor: PigmentColor = PigmentColor.RED,
    val cornerQrPosition: CornerQrPosition = CornerQrPosition.NONE,
    val cornerQrPayload: String = ""
)
