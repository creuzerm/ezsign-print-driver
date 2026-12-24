package com.creuzerm.ezsignprintdriver.protocol

import java.io.ByteArrayOutputStream
import kotlin.math.min

object EzSignProtocol {

    const val BLOCK_SIZE_BYTES = 2000
    const val MAX_FRAGMENT_PAYLOAD = 250

    // SELECT AID: D2 76 00 00 85 01 01
    val APDU_SELECT_AID = byteArrayOf(
        0x00.toByte(), 0xA4.toByte(), 0x04.toByte(), 0x00.toByte(), 0x07.toByte(),
        0xD2.toByte(), 0x76.toByte(), 0x00.toByte(), 0x00.toByte(), 0x85.toByte(), 0x01.toByte(), 0x01.toByte()
    )

    // AUTH: 00 20 00 01 04 20 09 12 10
    val APDU_AUTH = byteArrayOf(
        0x00.toByte(), 0x20.toByte(), 0x00.toByte(), 0x01.toByte(), 0x04.toByte(),
        0x20.toByte(), 0x09.toByte(), 0x12.toByte(), 0x10.toByte()
    )

    // GET INFO: 00 D1 00 00 00
    val APDU_GET_INFO = byteArrayOf(
        0x00.toByte(), 0xD1.toByte(), 0x00.toByte(), 0x00.toByte(), 0x00.toByte()
    )

    // REFRESH non-blocking: F0 D4 85 80 00
    val APDU_REFRESH_NONBLOCKING = byteArrayOf(
        0xF0.toByte(), 0xD4.toByte(), 0x85.toByte(), 0x80.toByte(), 0x00.toByte()
    )

    // POLL STATUS: F0 DE 00 00 01
    val APDU_POLL_STATUS = byteArrayOf(
        0xF0.toByte(), 0xDE.toByte(), 0x00.toByte(), 0x00.toByte(), 0x01.toByte()
    )

    /** Largest width or height accepted from a tag; the biggest known display is 800 × 480. */
    const val MAX_REPORTED_EDGE = 1600

    /**
     * The status byte of a POLL STATUS reply, or null when the reply holds only the two
     * status-word bytes (or failed), so the caller keeps polling.
     */
    fun pollStatusByte(res: ByteArray): Int? =
        if (res.size >= 3 && isSwSuccess(res)) res[0].toInt() and 0xFF else null

    fun isSwSuccess(res: ByteArray): Boolean {
        if (res.size < 2) return false
        val sw1 = res[res.size - 2].toInt() and 0xFF
        val sw2 = res[res.size - 1].toInt() and 0xFF
        return sw1 == 0x90 && sw2 == 0x00
    }

    fun swHex(res: ByteArray): String {
        if (res.size < 2) return "SHORT(${res.size})"
        val sw1 = res[res.size - 2].toInt() and 0xFF
        val sw2 = res[res.size - 1].toInt() and 0xFF
        return "%02X%02X".format(sw1, sw2)
    }

    fun toHex(bytes: ByteArray): String = bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    fun parseGetInfoResponse(res: ByteArray): EzSignDeviceInfo {
        val rawHex = toHex(res)
        val bodyEnd = if (res.size >= 2 && isSwSuccess(res)) res.size - 2 else res.size
        var idx = 0

        var uidHex = ""
        var deviceName = ""
        var numColorsByte = 0x07
        var bpp = 2
        var width = 0
        var height = 0
        var imageOrientation = 1

        while (idx + 2 <= bodyEnd) {
            val tag = res[idx].toInt() and 0xFF
            val len = res[idx + 1].toInt() and 0xFF
            idx += 2
            if (idx + len > bodyEnd) break

            when (tag) {
                0xA0 -> if (len >= 7) {
                    numColorsByte = res[idx + 1].toInt() and 0xFF
                    bpp = if (numColorsByte == 0x01 || numColorsByte == 0x47) 1 else 2
                    val heightInBits = ((res[idx + 3].toInt() and 0xFF) shl 8) or (res[idx + 4].toInt() and 0xFF)
                    width = ((res[idx + 5].toInt() and 0xFF) shl 8) or (res[idx + 6].toInt() and 0xFF)
                    height = if (bpp > 0) heightInBits / bpp else heightInBits
                }
                0xA1 -> if (len >= 1) {
                    imageOrientation = res[idx].toInt() and 0xFF
                }
                0xC0 -> {
                    deviceName = res.copyOfRange(idx, idx + len)
                        .toString(Charsets.US_ASCII)
                        .trim { it <= ' ' || it == '\u0000' }
                }
                0xC1 -> {
                    uidHex = res.copyOfRange(idx, idx + len)
                        .joinToString("") { "%02X".format(it.toInt() and 0xFF) }
                }
            }
            idx += len
        }

        // A faulty or hostile tag can claim up to 65535 px per side, and the 2.13" path sizes
        // its bitmap from these values. Anything past MAX_REPORTED_EDGE is treated as unknown.
        if (width !in 0..MAX_REPORTED_EDGE || height !in 0..MAX_REPORTED_EDGE) {
            width = 0
            height = 0
        }

        val colorMode = if (bpp == 1) EzSignColorMode.TWO_COLOR else EzSignColorMode.FOUR_COLOR
        val matchedModel = matchDisplayModel(width, height, colorMode)

        return EzSignDeviceInfo(
            uidHex = uidHex,
            deviceName = deviceName,
            reportedWidth = width,
            reportedHeight = height,
            bpp = bpp,
            numColorsByte = numColorsByte,
            imageOrientation = imageOrientation,
            rawHex = rawHex,
            matchedModel = matchedModel
        )
    }

    fun matchDisplayModel(width: Int, height: Int, colorMode: EzSignColorMode): EzSignDisplayModel? {
        val family = when {
            (width == 400 && height == 300) || (width == 300 && height == 400) -> EzSignSizeFamily.SIZE_4_2
            (width == 296 && height == 128) || (width == 128 && height == 296) -> EzSignSizeFamily.SIZE_2_9
            (width == 250 && (height == 122 || height == 128)) ||
                ((width == 122 || width == 128) && height == 250) -> EzSignSizeFamily.SIZE_2_13
            (width == 800 && height == 480) || (width == 480 && height == 800) -> EzSignSizeFamily.SIZE_7_5
            else -> null
        } ?: return null
        return EzSignDisplayModel.find(family, colorMode)
    }

    /**
     * Maps logical preview canvas indices (0..3) into the hardware's native transmission buffer
     * dimensions and orientation, applying any per-badge mirror/rotation overrides.
     *
     * Verified orientation parity:
     * - 4.2" Portrait (300x400) with default flipH=true matches verified 4.2" hardware
     *   orientation: source(sx = 299 - ty, sy = 399 - tx) for native(tx, ty).
     * - 2.9" Logical Landscape (296x128) with defaultNativeRotateCw=90 maps to native 128x296
     *   via txX = 127 - y, txY = x.
     */
    fun mapCanvasToNativeBuffer(
        logicalIndices: ByteArray,
        logicalW: Int,
        logicalH: Int,
        model: EzSignDisplayModel,
        canvasIsPortrait: Boolean,
        overrideNativeW: Int? = null,
        overrideNativeH: Int? = null,
        flipH: Boolean = model.defaultFlipH,
        flipV: Boolean = false,
        extraRotate90: Int = 0
    ): Pair<Pair<Int, Int>, ByteArray> {
        val txW = overrideNativeW ?: model.nativeWidth
        val txH = overrideNativeH ?: model.nativeHeight
        val out = ByteArray(txW * txH) { 1 } // White padding for any stride alignment (e.g. 2.13" 122->128)

        val normExtra = ((extraRotate90 % 360) + 360) % 360

        for (ty in 0 until txH) {
            for (tx in 0 until txW) {
                var fx = if (flipH) txW - 1 - tx else tx
                var fy = if (flipV) txH - 1 - ty else ty

                // Undo extra user/calibration clockwise rotation inside native dimensions (for 180 or square/aspect)
                val (ux, uy, uw, uh) = when (normExtra) {
                    180 -> Quad(txW - 1 - fx, txH - 1 - fy, txW, txH)
                    90 -> Quad(fy, txW - 1 - fx, txH, txW)
                    270 -> Quad(txH - 1 - fy, fx, txH, txW)
                    else -> Quad(fx, fy, txW, txH)
                }

                // Map from un-flipped native hardware coordinates (ux, uy) back to logical canvas (lx, ly)
                var lx: Int
                var ly: Int

                if (model.defaultNativeRotateCw == 90) {
                    // Hardware expects 90° CW relative to logical landscape (e.g., 2.9": 296x128 -> 128x296)
                    // Logical landscape coords (landX, landY):
                    val landX = uy
                    val landY = uw - 1 - ux
                    if (canvasIsPortrait) {
                        // Logical canvas was portrait (e.g. 128x296) -> rotate 90° CCW to landscape
                        lx = logicalW - 1 - landY
                        ly = landX
                    } else {
                        lx = landX
                        ly = landY
                    }
                } else {
                    // Native landscape hardware (4.2" 400x300, 7.5" 800x480)
                    if (canvasIsPortrait) {
                        // Canvas is portrait (e.g. 300x400), native is 400x300.
                        // Map native (ux, uy) -> portrait (logicalW - 1 - uy, ux)
                        lx = logicalW - 1 - uy
                        ly = ux
                    } else {
                        lx = ux
                        ly = uy
                    }
                }

                if (lx in 0 until logicalW && ly in 0 until logicalH) {
                    out[ty * txW + tx] = logicalIndices[ly * logicalW + lx]
                } else {
                    out[ty * txW + tx] = 1
                }
            }
        }
        return (txW to txH) to out
    }

    private data class Quad(val x: Int, val y: Int, val w: Int, val h: Int)

    /**
     * Packs 2-bit palette indices (0..3) into bytes, 4 pixels per byte.
     * Row bytes run left-to-right; within each byte, pixels pack right-to-left:
     * p0 = rightmost pixel (bits 0..1), p3 = leftmost pixel (bits 6..7).
     */
    fun pack2bpp(indices: ByteArray, width: Int, height: Int): ByteArray {
        require(width % 4 == 0) { "Width ($width) must be divisible by 4 for 2bpp packing" }
        val bytesPerRow = width / 4
        val out = ByteArray(bytesPerRow * height)
        var oi = 0
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width step 4) {
                val p3 = indices[row + x].toInt() and 0x03
                val p2 = indices[row + x + 1].toInt() and 0x03
                val p1 = indices[row + x + 2].toInt() and 0x03
                val p0 = indices[row + x + 3].toInt() and 0x03
                out[oi++] = (p0 or (p1 shl 2) or (p2 shl 4) or (p3 shl 6)).toByte()
            }
        }
        return out
    }

    /**
     * Packs 1-bit palette indices (0=Black, 1=White) into bytes, 8 pixels per byte.
     * Row bytes run left-to-right; within each byte, p0 is rightmost (bit 0) and p7 is leftmost (bit 7).
     */
    fun pack1bpp(indices: ByteArray, width: Int, height: Int): ByteArray {
        require(width % 8 == 0) { "Width ($width) must be divisible by 8 for 1bpp packing" }
        val bytesPerRow = width / 8
        val out = ByteArray(bytesPerRow * height)
        var oi = 0
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width step 8) {
                var b = 0
                for (bit in 0 until 8) {
                    val p = (indices[row + x + (7 - bit)].toInt() and 0x01)
                    b = b or (p shl bit)
                }
                out[oi++] = b.toByte()
            }
        }
        return out
    }

    fun splitBlocks(packed: ByteArray, blockSize: Int = BLOCK_SIZE_BYTES): List<ByteArray> {
        val blocks = ArrayList<ByteArray>((packed.size + blockSize - 1) / blockSize)
        var offset = 0
        while (offset < packed.size) {
            val end = min(offset + blockSize, packed.size)
            blocks.add(packed.copyOfRange(offset, end))
            offset = end
        }
        return blocks
    }

    /**
     * LZO1X-compatible literal-only stream (proven on physical Santek 4.2" hardware).
     * Uses 0x00 continuation bytes for lengths > 238, followed by raw bytes and EOF 11 00 00.
     */
    fun lzo1xLiteralCompress(raw: ByteArray): ByteArray {
        val n = raw.size
        val out = ByteArrayOutputStream(n + 16)
        if (n <= 238) {
            out.write(n + 17)
        } else {
            out.write(0x00)
            var rem = n - 18
            while (rem > 255) {
                out.write(0x00)
                rem -= 255
            }
            out.write(rem and 0xFF)
        }
        out.write(raw)
        out.write(0x11)
        out.write(0x00)
        out.write(0x00)
        return out.toByteArray()
    }

    /**
     * Pure-Kotlin LZO1X-1 block compressor (miniLZO 2.10 wire-compatible).
     * Falls back automatically to [lzo1xLiteralCompress] if compressed output is not smaller.
     */
    fun lzo1x1Compress(raw: ByteArray): ByteArray {
        if (raw.size < 16) return lzo1xLiteralCompress(raw)
        val compressed = lzo1x1CompressCore(raw)
        val literal = lzo1xLiteralCompress(raw)
        return if (compressed.size < literal.size) compressed else literal
    }

    private fun lzo1x1CompressCore(input: ByteArray): ByteArray {
        val n = input.size
        val out = ByteArrayOutputStream(n + 32)
        val dict = IntArray(16384) { -1 }

        var ip = 0
        var literalStart = 0
        val ipLimit = n - 12 // Ensure safe 4-byte reads & trailing margin
        var isFirstToken = true

        fun emitLongLiteral(litLen: Int) {
            if (isFirstToken && litLen in 4..238) {
                out.write(litLen + 17)
            } else if (litLen <= 18) {
                out.write(litLen - 3)
            } else {
                out.write(0x00)
                var rem = litLen - 18
                while (rem > 255) {
                    out.write(0x00)
                    rem -= 255
                }
                out.write(rem and 0xFF)
            }
            out.write(input, literalStart, litLen)
            isFirstToken = false
        }

        while (ip < ipLimit) {
            // Compute 14-bit hash over 4 bytes at ip
            val v = (input[ip].toInt() and 0xFF) or
                ((input[ip + 1].toInt() and 0xFF) shl 8) or
                ((input[ip + 2].toInt() and 0xFF) shl 16) or
                ((input[ip + 3].toInt() and 0xFF) shl 24)
            val hash = ((v * 0x1824429D) ushr 18) and 0x3FFF
            val mPos = dict[hash]
            dict[hash] = ip

            val off = if (mPos >= 0) ip - mPos else -1
            if (off !in 1..49151 ||
                input[mPos] != input[ip] ||
                input[mPos + 1] != input[ip + 1] ||
                input[mPos + 2] != input[ip + 2]
            ) {
                ip++
                continue
            }

            // Note: M1 / M2 / M3 / M4 all support len >= 3, EXCEPT M4 requires off > 16384.
            var mLen = 3
            val maxMatch = n - ip
            while (mLen < maxMatch && input[mPos + mLen] == input[ip + mLen]) {
                mLen++
            }

            // Emit any preceding literals
            val litLen = ip - literalStart
            if (litLen > 0) {
                if (isFirstToken && litLen < 4) {
                    // At stream start, cannot encode <4 literals as 1..15; use 17+litLen ONLY if we have a match immediately after,
                    // which we do! (miniLZO: *ip in 18..20 -> t = 1..3 -> goto match_next)
                    out.write(17 + litLen)
                    out.write(input, literalStart, litLen)
                    isFirstToken = false
                } else if (!isFirstToken && litLen <= 3) {
                    // Patch the previous match's last-2-bits? Wait: we only reach here if previous match already ended,
                    // OR we could only patch if we buffered the previous match. Since we write directly to out,
                    // just defer small literals only if > 3 OR flush via literal-4+ when needed:
                    // Actually, in LZO1X a standalone literal run MUST be >= 4 (1..15 = 4..18).
                    // If !isFirstToken && litLen <= 3, we can't emit 1..3 standalone without patching the previous match!
                    // So simply skip match if !isFirstToken && litLen in 1..3 so litLen grows to 4!
                    ip++
                    continue
                } else {
                    emitLongLiteral(litLen)
                }
            } else if (isFirstToken) {
                // First token is a match with 0 preceding literals -> miniLZO enters normal loop if *ip <= 17?
                // Careful: in miniLZO, at start if *ip <= 17 it falls through to normal loop:
                // if (*ip >= 16) -> 16..17 are M4 matches, and M4 off > 16384 is impossible at ip=0!
                // Wait: at ip=0, off cannot exist anyway (mPos < 0). If ip > 0, litLen > 0!
                // Still, just in case, skip if isFirstToken && litLen == 0.
                ip++
                continue
            }

            // Encode match (off in 1..49151, mLen >= 3)
            when {
                mLen <= 8 && off <= 2048 -> {
                    val off1 = off - 1
                    out.write(((mLen - 1) shl 5) or ((off1 and 7) shl 2))
                    out.write((off1 ushr 3) and 0xFF)
                }
                off <= 16384 -> {
                    val off1 = off - 1
                    if (mLen <= 33) {
                        out.write(32 or (mLen - 2))
                    } else {
                        out.write(32)
                        var rem = mLen - 33
                        while (rem > 255) {
                            out.write(0x00)
                            rem -= 255
                        }
                        out.write(rem and 0xFF)
                    }
                    out.write((off1 and 63) shl 2)
                    out.write((off1 ushr 6) and 0xFF)
                }
                else -> {
                    val off1 = off - 16384
                    val hBit = (off1 and 16384) ushr 11
                    if (mLen <= 9) {
                        out.write(16 or hBit or (mLen - 2))
                    } else {
                        out.write(16 or hBit)
                        var rem = mLen - 9
                        while (rem > 255) {
                            out.write(0x00)
                            rem -= 255
                        }
                        out.write(rem and 0xFF)
                    }
                    out.write((off1 and 63) shl 2)
                    out.write((off1 ushr 6) and 0xFF)
                }
            }

            ip += mLen
            literalStart = ip
        }

        // Flush remaining literals safely
        val remLit = n - literalStart
        if (remLit > 0) {
            if (isFirstToken) {
                return lzo1xLiteralCompress(input)
            } else if (remLit <= 3) {
                // Can't emit standalone 1..3 literal op without patching previous match;
                // Wait: we can patch the byte at size-2 of `out`? Let's check!
                // Every match ends with 2 offset bytes whose LOW 2 BITS of byte[size-2] are ALWAYS `00`!
                // Patching `buf[buf.size - 2] |= remLit` followed by `remLit` bytes is 100% valid LZO1X!
                val bytes = out.toByteArray()
                bytes[bytes.size - 2] = (bytes[bytes.size - 2].toInt() or remLit).toByte()
                val patched = ByteArrayOutputStream(bytes.size + remLit + 3)
                patched.write(bytes)
                patched.write(input, literalStart, remLit)
                patched.write(0x11)
                patched.write(0x00)
                patched.write(0x00)
                return patched.toByteArray()
            } else {
                emitLongLiteral(remLit)
            }
        }

        out.write(0x11)
        out.write(0x00)
        out.write(0x00)
        return out.toByteArray()
    }

    /**
     * Reference LZO1X decompressor matching miniLZO 2.10 semantics (used in unit tests to verify
     * both literal-only and LZO1X-1 streams).
     */
    fun lzo1xDecompress(compressed: ByteArray, expectedSize: Int): ByteArray {
        val out = ByteArray(expectedSize)
        var ip = 0
        var op = 0
        var t: Int

        fun copyLiterals(count: Int) {
            System.arraycopy(compressed, ip, out, op, count)
            ip += count
            op += count
        }

        fun copyMatch(off: Int, len: Int) {
            var mPos = op - off
            for (i in 0 until len) {
                out[op++] = out[mPos++]
            }
        }

        var skipInitialRead = false
        val first = compressed[ip].toInt() and 0xFF
        if (first > 17) {
            ip++
            t = first - 17
            if (t < 4) {
                copyLiterals(t)
                // match_next
                t = compressed[ip++].toInt() and 0xFF
                skipInitialRead = true
            } else {
                copyLiterals(t)
                // first_literal_run
                t = compressed[ip++].toInt() and 0xFF
                if (t < 16) {
                    val off = 1 + 2048 + (t ushr 2) + ((compressed[ip++].toInt() and 0xFF) shl 2)
                    copyMatch(off, 3)
                    // match_done -> check trailing literals in previous byte
                    val trail = compressed[ip - 2].toInt() and 0x03
                    if (trail > 0) {
                        copyLiterals(trail)
                        t = compressed[ip++].toInt() and 0xFF
                        skipInitialRead = true
                    }
                } else {
                    skipInitialRead = true
                }
            }
        }

        while (ip < compressed.size) {
            if (!skipInitialRead) {
                t = compressed[ip++].toInt() and 0xFF
            } else {
                // t already holds match opcode
                t = compressed[ip - 1].toInt() and 0xFF
                skipInitialRead = false
            }

            if (t < 16) {
                val litLen = if (t == 0) {
                    var extra = 0
                    while ((compressed[ip].toInt() and 0xFF) == 0) {
                        extra += 255
                        ip++
                    }
                    18 + extra + (compressed[ip++].toInt() and 0xFF)
                } else {
                    t + 3
                }
                copyLiterals(litLen)
                t = compressed[ip++].toInt() and 0xFF
                if (t < 16) {
                    val off = 1 + 2048 + (t ushr 2) + ((compressed[ip++].toInt() and 0xFF) shl 2)
                    copyMatch(off, 3)
                    val trail = compressed[ip - 2].toInt() and 0x03
                    if (trail > 0) {
                        copyLiterals(trail)
                        t = compressed[ip++].toInt() and 0xFF
                        skipInitialRead = true
                    }
                    continue
                }
            }

            // Match loop
            while (true) {
                val matchLen: Int
                val matchOff: Int
                if (t >= 64) {
                    matchOff = 1 + ((t ushr 2) and 7) + ((compressed[ip++].toInt() and 0xFF) shl 3)
                    matchLen = (t ushr 5) - 1 + 2
                } else if (t >= 32) {
                    var len = t and 31
                    if (len == 0) {
                        var extra = 0
                        while ((compressed[ip].toInt() and 0xFF) == 0) {
                            extra += 255
                            ip++
                        }
                        len = 31 + extra + (compressed[ip++].toInt() and 0xFF)
                    }
                    val b1 = compressed[ip++].toInt() and 0xFF
                    val b2 = compressed[ip++].toInt() and 0xFF
                    matchOff = 1 + (b1 ushr 2) + (b2 shl 6)
                    matchLen = len + 2
                } else if (t >= 16) {
                    var off = (t and 8) shl 11
                    var len = t and 7
                    if (len == 0) {
                        var extra = 0
                        while ((compressed[ip].toInt() and 0xFF) == 0) {
                            extra += 255
                            ip++
                        }
                        len = 7 + extra + (compressed[ip++].toInt() and 0xFF)
                    }
                    val b1 = compressed[ip++].toInt() and 0xFF
                    val b2 = compressed[ip++].toInt() and 0xFF
                    off += (b1 ushr 2) + (b2 shl 6)
                    if (off == 0) {
                        // EOF marker (11 00 00)
                        return out.copyOf(op)
                    }
                    matchOff = off + 16384
                    matchLen = len + 2
                } else {
                    val b1 = compressed[ip++].toInt() and 0xFF
                    matchOff = 1 + (t ushr 2) + (b1 shl 2)
                    matchLen = 2
                }

                copyMatch(matchOff, matchLen)
                val trail = compressed[ip - 2].toInt() and 0x03
                if (trail == 0) break
                copyLiterals(trail)
                t = compressed[ip++].toInt() and 0xFF
            }
        }
        return out.copyOf(op)
    }

    fun buildFragmentApdus(
        blockIdx: Int,
        compressedBytes: ByteArray,
        maxFragmentPayload: Int = MAX_FRAGMENT_PAYLOAD
    ): List<ByteArray> {
        val apdus = ArrayList<ByteArray>()
        var offset = 0
        var fragIdx = 0
        while (offset < compressedBytes.size) {
            val remaining = compressedBytes.size - offset
            val chunkSize = min(maxFragmentPayload, remaining)
            val isLast = (offset + chunkSize >= compressedBytes.size)

            val apdu = ByteArray(7 + chunkSize)
            apdu[0] = 0xF0.toByte()
            apdu[1] = 0xD3.toByte()
            apdu[2] = 0x00.toByte()
            apdu[3] = if (isLast) 0x01.toByte() else 0x00.toByte()
            apdu[4] = ((chunkSize + 2) and 0xFF).toByte()
            apdu[5] = (blockIdx and 0xFF).toByte()
            apdu[6] = (fragIdx and 0xFF).toByte()
            System.arraycopy(compressedBytes, offset, apdu, 7, chunkSize)
            apdus.add(apdu)

            offset += chunkSize
            fragIdx++
        }
        return apdus
    }

    fun encodeToBlocks(
        logicalIndices: ByteArray,
        logicalW: Int,
        logicalH: Int,
        model: EzSignDisplayModel,
        canvasIsPortrait: Boolean,
        overrideNativeW: Int? = null,
        overrideNativeH: Int? = null,
        flipH: Boolean = model.defaultFlipH,
        flipV: Boolean = false,
        extraRotate90: Int = 0,
        compressionMode: CompressionMode = CompressionMode.LITERAL_ONLY
    ): List<ByteArray> {
        val (dims, nativeIndices) = mapCanvasToNativeBuffer(
            logicalIndices = logicalIndices,
            logicalW = logicalW,
            logicalH = logicalH,
            model = model,
            canvasIsPortrait = canvasIsPortrait,
            overrideNativeW = overrideNativeW,
            overrideNativeH = overrideNativeH,
            flipH = flipH,
            flipV = flipV,
            extraRotate90 = extraRotate90
        )
        val packed = if (model.colorMode == EzSignColorMode.TWO_COLOR) {
            pack1bpp(nativeIndices, dims.first, dims.second)
        } else {
            pack2bpp(nativeIndices, dims.first, dims.second)
        }
        val blocks = splitBlocks(packed, BLOCK_SIZE_BYTES)
        return blocks.map { rawBlock ->
            when (compressionMode) {
                CompressionMode.LITERAL_ONLY -> lzo1xLiteralCompress(rawBlock)
                CompressionMode.LZO1X_1_FAST -> lzo1x1Compress(rawBlock)
            }
        }
    }
}
