package com.creuzerm.ezsignprintdriver.protocol

import kotlin.math.min
import kotlin.math.roundToInt

/** Refits already-quantized palette pixels to another display without re-dithering them. */
object PixelRefit {

    /**
     * Scales [source] to fit the target canvas (nearest neighbor, centered on white).
     * For 2-color targets, yellow becomes white and red becomes black, which matches the
     * contrast colors the card layouts pair with them.
     */
    fun fit(
        source: ByteArray,
        sourceW: Int,
        sourceH: Int,
        targetW: Int,
        targetH: Int,
        twoColor: Boolean
    ): ByteArray {
        require(sourceW > 0 && sourceH > 0 && source.size == sourceW * sourceH) {
            "Pixel buffer (${source.size}) does not match ${sourceW}x$sourceH"
        }
        val white = PigmentColor.WHITE.index.toByte()
        val out = ByteArray(targetW * targetH) { white }
        val scale = min(targetW.toFloat() / sourceW, targetH.toFloat() / sourceH)
        val fitW = (sourceW * scale).roundToInt().coerceIn(1, targetW)
        val fitH = (sourceH * scale).roundToInt().coerceIn(1, targetH)
        val offsetX = (targetW - fitW) / 2
        val offsetY = (targetH - fitH) / 2

        for (y in 0 until fitH) {
            val sourceRow = (y * sourceH / fitH) * sourceW
            val targetRow = (offsetY + y) * targetW + offsetX
            for (x in 0 until fitW) {
                val pixel = source[sourceRow + x * sourceW / fitW]
                out[targetRow + x] = if (twoColor) toBlackWhite(pixel) else pixel
            }
        }
        return out
    }

    private fun toBlackWhite(pixel: Byte): Byte = when (pixel.toInt()) {
        PigmentColor.WHITE.index, PigmentColor.AMBER.index -> PigmentColor.WHITE.index.toByte()
        else -> PigmentColor.BLACK.index.toByte()
    }
}
