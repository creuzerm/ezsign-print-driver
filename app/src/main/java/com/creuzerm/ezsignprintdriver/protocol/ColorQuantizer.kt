package com.creuzerm.ezsignprintdriver.protocol

import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-Kotlin CIELAB quantizer, tone processor, Smart Paper Cleanup, and 4-kernel dither engine
 * calibrated to Santek 4-color and 2-color e-paper pigments.
 */
object ColorQuantizer {

    // Display preview ARGB for each pigment index
    val PALETTE_ARGB = intArrayOf(
        0xFF000000.toInt(), // 0: Black
        0xFFFFFFFF.toInt(), // 1: White
        0xFFE49F0A.toInt(), // 2: Yellow / Amber
        0xFFDC2626.toInt()  // 3: Red
    )

    private val PALETTE_R = intArrayOf(0, 255, 228, 220)
    private val PALETTE_G = intArrayOf(0, 255, 159, 38)
    private val PALETTE_B = intArrayOf(0, 255, 10, 38)

    // Spectrally measured CIELAB coordinates for Santek microcapsules
    private val PALETTE_LAB = arrayOf(
        doubleArrayOf(14.0, 0.0, 0.0),    // 0: Black
        doubleArrayOf(92.0, -1.0, 4.0),   // 1: White
        doubleArrayOf(71.0, 18.0, 75.0),  // 2: Yellow / Amber
        doubleArrayOf(48.0, 64.0, 42.0)   // 3: Red
    )

    private val BAYER_4X4 = arrayOf(
        floatArrayOf(0f / 16f, 8f / 16f, 2f / 16f, 10f / 16f),
        floatArrayOf(12f / 16f, 4f / 16f, 14f / 16f, 6f / 16f),
        floatArrayOf(3f / 16f, 11f / 16f, 1f / 16f, 9f / 16f),
        floatArrayOf(15f / 16f, 7f / 16f, 13f / 16f, 5f / 16f)
    )

    fun rgbToLab(r: Int, g: Int, b: Int): DoubleArray {
        var lr = r.coerceIn(0, 255) / 255.0
        var lg = g.coerceIn(0, 255) / 255.0
        var lb = b.coerceIn(0, 255) / 255.0

        lr = if (lr > 0.04045) ((lr + 0.055) / 1.055).pow(2.4) else lr / 12.92
        lg = if (lg > 0.04045) ((lg + 0.055) / 1.055).pow(2.4) else lg / 12.92
        lb = if (lb > 0.04045) ((lb + 0.055) / 1.055).pow(2.4) else lb / 12.92

        val x = (lr * 0.4124 + lg * 0.3576 + lb * 0.1805) / 0.95047
        val y = (lr * 0.2126 + lg * 0.7152 + lb * 0.0722) / 1.00000
        val z = (lr * 0.0193 + lg * 0.1192 + lb * 0.9505) / 1.08883

        fun f(t: Double): Double = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116.0

        val fx = f(x)
        val fy = f(y)
        val fz = f(z)

        val l = 116.0 * fy - 16.0
        val a = 500.0 * (fx - fy)
        val bb = 200.0 * (fy - fz)
        return doubleArrayOf(l, a, bb)
    }

    fun nearestPaletteIndex(
        r: Int,
        g: Int,
        b: Int,
        allowedIndices: IntArray = PaletteMode.FULL_4C.allowedIndices
    ): Int {
        // High-saturation heuristic fast-path when full 4-color or matching accent pigment is enabled
        if (allowedIndices.size >= 3) {
            if (r > 150 && g < 75 && b < 75 && 3 in allowedIndices) return 3
            if (r > 150 && g > 100 && b < 90 && 2 in allowedIndices) return 2
        }

        val lab = rgbToLab(r, g, b)
        val l = lab[0]
        val a = lab[1]
        val bb = lab[2]

        var bestIdx = allowedIndices[0]
        var bestDist = Double.POSITIVE_INFINITY

        for (i in allowedIndices) {
            val p = PALETTE_LAB[i]
            val dL = l - p[0]
            val da = a - p[1]
            val db = bb - p[2]
            val dist = dL * dL * 1.5 + da * da + db * db
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun detectDarkBackground(argbPixels: IntArray): Boolean {
        if (argbPixels.isEmpty()) return false
        val step = max(1, argbPixels.size / 1024)
        var darkCount = 0
        var total = 0
        var i = 0
        while (i < argbPixels.size) {
            val c = argbPixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            if (luma < 72f) darkCount++
            total++
            i += step
        }
        return total > 0 && (darkCount.toFloat() / total.toFloat()) >= 0.55f
    }

    fun quantize(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        adjustments: ColorAdjustments,
        forceTwoColor: Boolean = false
    ): ByteArray {
        val total = width * height
        val bufR = FloatArray(total)
        val bufG = FloatArray(total)
        val bufB = FloatArray(total)

        val effectiveInvert = adjustments.invert xor (adjustments.autoInvertDark && detectDarkBackground(argbPixels))
        val effectivePalette = if (forceTwoColor) {
            PaletteMode.BW_2C
        } else {
            adjustments.paletteMode
        }
        val allowed = effectivePalette.allowedIndices

        // Pre-dither tone, saturation, red/yellow boost, invert, and whiten-paper cleanup
        for (i in 0 until total) {
            val c = argbPixels[i]
            var r = ((c ushr 16) and 0xFF).toFloat()
            var g = ((c ushr 8) and 0xFF).toFloat()
            var b = (c and 0xFF).toFloat()

            if (effectiveInvert) {
                r = 255f - r
                g = 255f - g
                b = 255f - b
            }

            // Brightness & Contrast
            r = (r - 128f) * adjustments.contrast + 128f + adjustments.brightness
            g = (g - 128f) * adjustments.contrast + 128f + adjustments.brightness
            b = (b - 128f) * adjustments.contrast + 128f + adjustments.brightness

            // Saturation
            if (adjustments.saturation != 1.0f) {
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                r = luma + (r - luma) * adjustments.saturation
                g = luma + (g - luma) * adjustments.saturation
                b = luma + (b - luma) * adjustments.saturation
            }

            // Red / Yellow boosts (push warm tones toward clean microcapsule thresholds)
            if (adjustments.redBoost != 1.0f && r > g && r > b) {
                val excess = (r - max(g, b)) * (adjustments.redBoost - 1.0f)
                r += excess
                g -= excess * 0.35f
                b -= excess * 0.35f
            }
            if (adjustments.yellowBoost != 1.0f && r > b && g > b) {
                val warm = (min(r, g) - b) * (adjustments.yellowBoost - 1.0f)
                r += warm * 0.5f
                g += warm * 0.5f
                b -= warm * 0.5f
            }

            r = r.coerceIn(0f, 255f)
            g = g.coerceIn(0f, 255f)
            b = b.coerceIn(0f, 255f)

            // Whiten paper background cleanup (snaps light gray/off-white to pure white)
            if (adjustments.whitenPaperThreshold > 0) {
                val minCh = min(r, min(g, b))
                if (minCh >= adjustments.whitenPaperThreshold.toFloat()) {
                    r = 255f
                    g = 255f
                    b = 255f
                }
            }

            bufR[i] = r
            bufG[i] = g
            bufB[i] = b
        }

        val out = ByteArray(total)

        when (adjustments.ditherMode) {
            DitherMode.BAYER_4X4 -> {
                for (y in 0 until height) {
                    val row = y * width
                    val bRow = BAYER_4X4[y and 3]
                    for (x in 0 until width) {
                        val idx = row + x
                        val offset = (bRow[x and 3] - 0.5f) * 48f
                        val r = (bufR[idx] + offset).roundToInt().coerceIn(0, 255)
                        val g = (bufG[idx] + offset).roundToInt().coerceIn(0, 255)
                        val b = (bufB[idx] + offset).roundToInt().coerceIn(0, 255)
                        out[idx] = nearestPaletteIndex(r, g, b, allowed).toByte()
                    }
                }
            }
            DitherMode.FLOYD_STEINBERG -> {
                for (y in 0 until height) {
                    val row = y * width
                    for (x in 0 until width) {
                        val idx = row + x
                        val r = bufR[idx].roundToInt().coerceIn(0, 255)
                        val g = bufG[idx].roundToInt().coerceIn(0, 255)
                        val b = bufB[idx].roundToInt().coerceIn(0, 255)
                        val pIdx = nearestPaletteIndex(r, g, b, allowed)
                        out[idx] = pIdx.toByte()

                        val er = (r - PALETTE_R[pIdx]).toFloat()
                        val eg = (g - PALETTE_G[pIdx]).toFloat()
                        val eb = (b - PALETTE_B[pIdx]).toFloat()

                        fun addErr(nx: Int, ny: Int, factor: Float) {
                            if (nx in 0 until width && ny in 0 until height) {
                                val nIdx = ny * width + nx
                                bufR[nIdx] += er * factor
                                bufG[nIdx] += eg * factor
                                bufB[nIdx] += eb * factor
                            }
                        }

                        addErr(x + 1, y, 7f / 16f)
                        addErr(x - 1, y + 1, 3f / 16f)
                        addErr(x, y + 1, 5f / 16f)
                        addErr(x + 1, y + 1, 1f / 16f)
                    }
                }
            }
            DitherMode.ATKINSON -> {
                for (y in 0 until height) {
                    val row = y * width
                    for (x in 0 until width) {
                        val idx = row + x
                        val r = bufR[idx].roundToInt().coerceIn(0, 255)
                        val g = bufG[idx].roundToInt().coerceIn(0, 255)
                        val b = bufB[idx].roundToInt().coerceIn(0, 255)
                        val pIdx = nearestPaletteIndex(r, g, b, allowed)
                        out[idx] = pIdx.toByte()

                        val er = (r - PALETTE_R[pIdx]) / 8f
                        val eg = (g - PALETTE_G[pIdx]) / 8f
                        val eb = (b - PALETTE_B[pIdx]) / 8f

                        fun addAtk(nx: Int, ny: Int) {
                            if (nx in 0 until width && ny in 0 until height) {
                                val nIdx = ny * width + nx
                                bufR[nIdx] += er
                                bufG[nIdx] += eg
                                bufB[nIdx] += eb
                            }
                        }

                        addAtk(x + 1, y)
                        addAtk(x + 2, y)
                        addAtk(x - 1, y + 1)
                        addAtk(x, y + 1)
                        addAtk(x + 1, y + 1)
                        addAtk(x, y + 2)
                    }
                }
            }
            DitherMode.NONE -> {
                for (i in 0 until total) {
                    val r = bufR[i].roundToInt().coerceIn(0, 255)
                    val g = bufG[i].roundToInt().coerceIn(0, 255)
                    val b = bufB[i].roundToInt().coerceIn(0, 255)
                    out[i] = nearestPaletteIndex(r, g, b, allowed).toByte()
                }
            }
        }

        // Apply Duotone pigment remap when selected on 4-color hardware
        if (!forceTwoColor && effectivePalette == PaletteMode.DUOTONE) {
            val fg = adjustments.duotoneForeground.index.toByte()
            val bg = adjustments.duotoneBackground.index.toByte()
            for (i in 0 until total) {
                out[i] = if (out[i].toInt() == 0) fg else bg
            }
        }

        return out
    }

    fun indicesToPreviewArgb(indices: ByteArray): IntArray {
        val out = IntArray(indices.size)
        for (i in indices.indices) {
            out[i] = PALETTE_ARGB[indices[i].toInt() and 0x03]
        }
        return out
    }
}
