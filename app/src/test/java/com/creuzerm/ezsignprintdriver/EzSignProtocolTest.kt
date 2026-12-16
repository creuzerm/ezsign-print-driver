package com.creuzerm.ezsignprintdriver

import com.creuzerm.ezsignprintdriver.data.BadgeCalibration
import com.creuzerm.ezsignprintdriver.data.CalibrationStore
import com.creuzerm.ezsignprintdriver.protocol.ColorAdjustments
import com.creuzerm.ezsignprintdriver.protocol.ColorQuantizer
import com.creuzerm.ezsignprintdriver.protocol.CompressionMode
import com.creuzerm.ezsignprintdriver.protocol.DitherMode
import com.creuzerm.ezsignprintdriver.protocol.EzSignColorMode
import com.creuzerm.ezsignprintdriver.protocol.EzSignDisplayModel
import com.creuzerm.ezsignprintdriver.protocol.EzSignProtocol
import com.creuzerm.ezsignprintdriver.protocol.PaletteMode
import com.creuzerm.ezsignprintdriver.protocol.PigmentColor
import com.creuzerm.ezsignprintdriver.render.CardLayoutStyle
import com.creuzerm.ezsignprintdriver.render.QrPayloadHelper
import com.creuzerm.ezsignprintdriver.render.QuickPreset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class EzSignProtocolTest {

    @Test
    fun pack2bpp_packsRightToLeftPixelsWithinEachByte() {
        // 4 pixels: 0, 1, 2, 3 -> p3=0 (bits 6..7), p2=1 (bits 4..5), p1=2 (bits 2..3), p0=3 (bits 0..1)
        val indices = byteArrayOf(0, 1, 2, 3)
        val packed = EzSignProtocol.pack2bpp(indices, width = 4, height = 1)
        assertEquals(1, packed.size)
        val expected = 3 or (2 shl 2) or (1 shl 4) or (0 shl 6)
        assertEquals(expected, packed[0].toInt() and 0xFF)
    }

    @Test
    fun pack1bpp_packsRightToLeftPixelsWithinEachByte() {
        // 8 pixels: [1,0,1,0,0,0,1,1] -> p7=1(b7), p6=0(b6), p5=1(b5), p4=0(b4), p3=0(b3), p2=0(b2), p1=1(b1), p0=1(b0)
        // Binary: 10100011 = 0xA3
        val indices = byteArrayOf(1, 0, 1, 0, 0, 0, 1, 1)
        val packed = EzSignProtocol.pack1bpp(indices, width = 8, height = 1)
        assertEquals(1, packed.size)
        assertEquals(0xA3, packed[0].toInt() and 0xFF)
    }

    @Test
    fun mapCanvasToNativeBuffer_4_2_portraitMatchesVerifiedHardwareCoords() {
        val w = 300
        val h = 400
        val logical = ByteArray(w * h)
        // Mark distinct corners in portrait (300x400):
        // top-left (0,0)=3 (Red), top-right (299,0)=2 (Amber), bottom-left (0,399)=0 (Black), bottom-right (299,399)=1 (White)
        logical.fill(1)
        logical[0 * w + 0] = 3
        logical[0 * w + 299] = 2
        logical[399 * w + 0] = 0
        logical[399 * w + 299] = 1

        val (dims, nativeBuf) = EzSignProtocol.mapCanvasToNativeBuffer(
            logicalIndices = logical,
            logicalW = w,
            logicalH = h,
            model = EzSignDisplayModel.SIZE_4_2_4C,
            canvasIsPortrait = true,
            flipH = true
        )
        assertEquals(400, dims.first)
        assertEquals(300, dims.second)

        // Verify expected 4.2" hardware orientation: source(sx = 299 - ty, sy = 399 - tx) at native(tx, ty)
        // tx=399, ty=299 -> sx=0, sy=0 (Red=3)
        assertEquals(3, nativeBuf[299 * 400 + 399].toInt())
        // tx=399, ty=0 -> sx=299, sy=0 (Amber=2)
        assertEquals(2, nativeBuf[0 * 400 + 399].toInt())
        // tx=0, ty=299 -> sx=0, sy=399 (Black=0)
        assertEquals(0, nativeBuf[299 * 400 + 0].toInt())
        // tx=0, ty=0 -> sx=299, sy=399 (White=1)
        assertEquals(1, nativeBuf[0 * 400 + 0].toInt())
    }

    @Test
    fun mapCanvasToNativeBuffer_4_2_landscapeWithFlipH() {
        val logical = ByteArray(400 * 300) { 1 }
        logical[0] = 3 // (0,0) = Red
        val (dims, nativeBuf) = EzSignProtocol.mapCanvasToNativeBuffer(
            logicalIndices = logical,
            logicalW = 400,
            logicalH = 300,
            model = EzSignDisplayModel.SIZE_4_2_4C,
            canvasIsPortrait = false,
            flipH = true
        )
        assertEquals(400 to 300, dims)
        assertEquals(3, nativeBuf[399].toInt())
        assertEquals(1, nativeBuf[0].toInt())
    }

    @Test
    fun encodeToBlocks_allSizesAndColorDepthsProduceExpectedBlockCounts() {
        // 4.2" 4C -> 15 blocks
        val blocks42_4c = EzSignProtocol.encodeToBlocks(
            ByteArray(400 * 300) { 1 }, 400, 300,
            EzSignDisplayModel.SIZE_4_2_4C, canvasIsPortrait = false
        )
        assertEquals(15, blocks42_4c.size)

        // 4.2" 2C -> 15,000 B -> 8 blocks
        val blocks42_2c = EzSignProtocol.encodeToBlocks(
            ByteArray(400 * 300) { 1 }, 400, 300,
            EzSignDisplayModel.SIZE_4_2_2C, canvasIsPortrait = false
        )
        assertEquals(8, blocks42_2c.size)

        // 2.9" 4C -> 9,472 B -> 5 blocks
        val blocks29_4c = EzSignProtocol.encodeToBlocks(
            ByteArray(296 * 128) { 1 }, 296, 128,
            EzSignDisplayModel.SIZE_2_9_4C, canvasIsPortrait = false
        )
        assertEquals(5, blocks29_4c.size)

        // 2.9" 2C -> 4,736 B -> 3 blocks
        val blocks29_2c = EzSignProtocol.encodeToBlocks(
            ByteArray(296 * 128) { 1 }, 296, 128,
            EzSignDisplayModel.SIZE_2_9_2C, canvasIsPortrait = false
        )
        assertEquals(3, blocks29_2c.size)

        // 7.5" 4C -> 96,000 B -> 48 blocks
        val blocks75_4c = EzSignProtocol.encodeToBlocks(
            ByteArray(800 * 480) { 1 }, 800, 480,
            EzSignDisplayModel.SIZE_7_5_4C, canvasIsPortrait = false
        )
        assertEquals(48, blocks75_4c.size)

        // 7.5" 2C -> 48,000 B -> 24 blocks
        val blocks75_2c = EzSignProtocol.encodeToBlocks(
            ByteArray(800 * 480) { 1 }, 800, 480,
            EzSignDisplayModel.SIZE_7_5_2C, canvasIsPortrait = false
        )
        assertEquals(24, blocks75_2c.size)

        // 2.13" 4C -> 250x122 padded to 128x250 = 8,000 B -> 4 blocks
        val blocks213_4c = EzSignProtocol.encodeToBlocks(
            ByteArray(250 * 122) { 1 }, 250, 122,
            EzSignDisplayModel.SIZE_2_13_4C, canvasIsPortrait = false
        )
        assertEquals(4, blocks213_4c.size)
    }

    @Test
    fun lzo1xLiteralCompress_exactFramingAnd2012ByteBlock() {
        val raw2000 = ByteArray(2000) { (it and 0xFF).toByte() }
        val comp = EzSignProtocol.lzo1xLiteralCompress(raw2000)
        // 9 header bytes (0x00 + seven 0x00 + 0xC5) + 2000 payload + 3 EOF bytes = 2012
        assertEquals(2012, comp.size)
        assertEquals(0x00, comp[0].toInt() and 0xFF)
        assertEquals(0xC5, comp[8].toInt() and 0xFF)
        assertEquals(0x11, comp[comp.size - 3].toInt() and 0xFF)
        assertEquals(0x00, comp[comp.size - 2].toInt() and 0xFF)
        assertEquals(0x00, comp[comp.size - 1].toInt() and 0xFF)

        val roundTrip = EzSignProtocol.lzo1xDecompress(comp, 2000)
        assertArrayEquals(raw2000, roundTrip)
    }

    @Test
    fun lzo1x1Compress_roundTripsAndShrinksSolidAndPatternedBlocks() {
        val solidWhite = ByteArray(2000) { 0x55.toByte() }
        val compSolid = EzSignProtocol.lzo1x1Compress(solidWhite)
        assertTrue("Expected solid block to compress well below 2000B, got ${compSolid.size}", compSolid.size < 100)
        assertArrayEquals(solidWhite, EzSignProtocol.lzo1xDecompress(compSolid, 2000))

        // Patterned block with literals + repeats
        val patterned = ByteArray(2000) { idx ->
            when {
                idx < 40 -> (idx * 7).toByte()
                idx < 400 -> 0x55.toByte()
                idx < 600 -> ((idx % 16) * 13).toByte()
                else -> (idx and 0x03).toByte()
            }
        }
        val compPat = EzSignProtocol.lzo1x1Compress(patterned)
        assertTrue("Expected patterned block to shrink below 2000B, got ${compPat.size}", compPat.size < 2000)
        assertArrayEquals(patterned, EzSignProtocol.lzo1xDecompress(compPat, 2000))

        // Random uncompressible noise falls back cleanly and round-trips
        val rng = Random(42)
        val noise = rng.nextBytes(2000)
        val compNoise = EzSignProtocol.lzo1x1Compress(noise)
        assertArrayEquals(noise, EzSignProtocol.lzo1xDecompress(compNoise, 2000))

        // Short trailing block (1472 bytes like 2.9" last block)
        val tail1472 = ByteArray(1472) { if (it % 50 < 10) it.toByte() else 0x00 }
        val compTail = EzSignProtocol.lzo1x1Compress(tail1472)
        assertArrayEquals(tail1472, EzSignProtocol.lzo1xDecompress(compTail, 1472))
    }

    @Test
    fun buildFragmentApdus_splitsAt250BytesWithCorrectHeader() {
        val comp = ByteArray(600) { 0x55.toByte() }
        val apdus = EzSignProtocol.buildFragmentApdus(blockIdx = 3, compressedBytes = comp)
        assertEquals(3, apdus.size)

        // First fragment: 250 payload, P2=0x00, Lc=252
        assertEquals(0xF0, apdus[0][0].toInt() and 0xFF)
        assertEquals(0xD3, apdus[0][1].toInt() and 0xFF)
        assertEquals(0x00, apdus[0][2].toInt() and 0xFF)
        assertEquals(0x00, apdus[0][3].toInt() and 0xFF)
        assertEquals(252, apdus[0][4].toInt() and 0xFF)
        assertEquals(3, apdus[0][5].toInt() and 0xFF)
        assertEquals(0, apdus[0][6].toInt() and 0xFF)

        // Last fragment: 100 payload, P2=0x01, Lc=102, fragIdx=2
        assertEquals(0x01, apdus[2][3].toInt() and 0xFF)
        assertEquals(102, apdus[2][4].toInt() and 0xFF)
        assertEquals(3, apdus[2][5].toInt() and 0xFF)
        assertEquals(2, apdus[2][6].toInt() and 0xFF)
    }

    @Test
    fun parseGetInfoResponse_decodesTlvsAndSwapped29Dimensions() {
        // Construct mock GET INFO TLV for 4.2" 4-color:
        // A0 len=7: [00, 07, 00, heightInBits=600 (0x0258), width=400 (0x0190)]
        // A1 len=7: [01, 00..00]
        // C0 len=10: "SE04204000"
        // C1 len=4: [DE, AD, BE, EF]
        // + 90 00
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xA0.toByte(), 7, 0x00, 0x07, 0x00, 0x02, 0x58, 0x01, 0x90.toByte()))
        out.write(byteArrayOf(0xA1.toByte(), 7, 0x01, 0, 0, 0, 0, 0, 0))
        out.write(byteArrayOf(0xC0.toByte(), 10))
        out.write("SE04204000".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0xC1.toByte(), 4, 0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte()))
        out.write(byteArrayOf(0x90.toByte(), 0x00))

        val info = EzSignProtocol.parseGetInfoResponse(out.toByteArray())
        assertEquals(400, info.reportedWidth)
        assertEquals(300, info.reportedHeight)
        assertEquals(2, info.bpp)
        assertEquals("SE04204000", info.deviceName)
        assertEquals("DEADBEEF", info.uidHex)
        assertEquals(EzSignDisplayModel.SIZE_4_2_4C, info.matchedModel)

        // Swapped 2.9" 2-color (numColors=0x01, width=296, heightInBits=128)
        val out29 = ByteArrayOutputStream()
        out29.write(byteArrayOf(0xA0.toByte(), 7, 0x00, 0x01, 0x00, 0x00, 0x80.toByte(), 0x01, 0x28))
        out29.write(byteArrayOf(0x90.toByte(), 0x00))
        val info29 = EzSignProtocol.parseGetInfoResponse(out29.toByteArray())
        assertEquals(296, info29.reportedWidth)
        assertEquals(128, info29.reportedHeight)
        assertEquals(1, info29.bpp)
        assertEquals(EzSignDisplayModel.SIZE_2_9_2C, info29.matchedModel)
    }

    @Test
    fun colorQuantizer_cielabPaletteSubsetDuotoneAndSmartCleanup() {
        val pixels = intArrayOf(
            0xFF000000.toInt(), // Black
            0xFFFFFFFF.toInt(), // White
            0xFFE49F0A.toInt(), // Amber
            0xFFDC2626.toInt()  // Red
        )
        val full = ColorQuantizer.quantize(pixels, 4, 1, ColorAdjustments(ditherMode = DitherMode.NONE))
        assertArrayEquals(byteArrayOf(0, 1, 2, 3), full)

        // B/W/Red subset excludes Amber (index 2)
        val bwr = ColorQuantizer.quantize(
            pixels, 4, 1,
            ColorAdjustments(ditherMode = DitherMode.NONE, paletteMode = PaletteMode.BWR_3C)
        )
        assertFalse(bwr.any { it.toInt() == 2 })

        // Duotone maps Black->Red (3) and White->Amber (2)
        val duotone = ColorQuantizer.quantize(
            intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 2, 1,
            ColorAdjustments(
                ditherMode = DitherMode.NONE,
                paletteMode = PaletteMode.DUOTONE,
                duotoneForeground = PigmentColor.RED,
                duotoneBackground = PigmentColor.AMBER
            )
        )
        assertArrayEquals(byteArrayOf(3, 2), duotone)

        // Smart Paper Cleanup: light gray (210,210,210) becomes White (1), dark background auto-inverts
        val grayCleanup = ColorQuantizer.quantize(
            intArrayOf(0xFFD2D2D2.toInt(), 0xFF101010.toInt()), 2, 1,
            ColorAdjustments(ditherMode = DitherMode.NONE, whitenPaperThreshold = 200)
        )
        assertArrayEquals(byteArrayOf(1, 0), grayCleanup)

        val darkScreen = IntArray(16) { if (it < 14) 0xFF101010.toInt() else 0xFFFFFFFF.toInt() }
        val autoInv = ColorQuantizer.quantize(
            darkScreen, 4, 4,
            ColorAdjustments(ditherMode = DitherMode.NONE, autoInvertDark = true)
        )
        assertEquals(1, autoInv[0].toInt())
        assertEquals(0, autoInv[15].toInt())

        // All 4 dither kernels execute cleanly
        for (mode in DitherMode.entries) {
            val res = ColorQuantizer.quantize(
                IntArray(64) { 0xFF888888.toInt() },
                8,
                8,
                ColorAdjustments(ditherMode = mode)
            )
            assertEquals(64, res.size)
        }
    }

    @Test
    fun calibrationStoreJsonRoundTripAndQrDetection() {
        val list = listOf(
            BadgeCalibration(
                uidHex = "DEADBEEF",
                label = "Office Door",
                flipHOverride = true,
                flipVOverride = false,
                extraRotate90 = 90,
                compressionMode = CompressionMode.LZO1X_1_FAST,
                lastModelName = "SE04204000",
                lastWidth = 400,
                lastHeight = 300,
                lastBpp = 2
            )
        )
        val json = CalibrationStore.toJson(list)
        val decoded = CalibrationStore.fromJson(json)
        assertEquals(1, decoded.size)
        assertEquals(list[0], decoded[0])

        assertTrue(QrPayloadHelper.detectQrSuggestion("https://example.com/test"))
        assertTrue(QrPayloadHelper.detectQrSuggestion("WIFI:T:WPA;S:Guest;P:pass;;"))
        assertFalse(QrPayloadHelper.detectQrSuggestion("Meeting in progress"))
        assertEquals("WIFI:T:WPA;S:My\\;Net;P:Secret;;", QrPayloadHelper.buildWifiPayload("My;Net", "Secret", "WPA"))
        val matrix = QrPayloadHelper.encodeQrMatrix("https://example.com")
        assertNotNull(matrix)
        assertTrue(matrix.width >= 21)

        // Verify broad quick presets and card layouts exist
        assertTrue(QuickPreset.entries.any { it == QuickPreset.NAME_BADGE })
        assertTrue(QuickPreset.entries.any { it == QuickPreset.PRICE_TAG })
        assertTrue(QuickPreset.entries.any { it == QuickPreset.DESK_NAMEPLATE })
        assertTrue(CardLayoutStyle.entries.size >= 5)
    }
}
