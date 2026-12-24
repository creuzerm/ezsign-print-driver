package com.creuzerm.ezsignprintdriver

import com.creuzerm.ezsignprintdriver.protocol.EzSignProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Replies from a tag are untrusted input: odd values must not size bitmaps or end a refresh early. */
class TagReplySafetyTest {

    /** A GET INFO reply holding one A0 block for a 4-colour display, then status word 90 00. */
    private fun infoReply(width: Int, heightInBits: Int) = byteArrayOf(
        0xA0.toByte(), 7,
        0x00, 0x07, 0x00,
        (heightInBits shr 8).toByte(), heightInBits.toByte(),
        (width shr 8).toByte(), width.toByte(),
        0x90.toByte(), 0x00
    )

    @Test
    fun aKnownDisplaySize_isReportedAndMatched() {
        val info = EzSignProtocol.parseGetInfoResponse(infoReply(width = 400, heightInBits = 600))
        assertEquals(400, info.reportedWidth)
        assertEquals(300, info.reportedHeight)
        assertNotNull(info.matchedModel)
    }

    @Test
    fun anImpossiblyLargeSize_isTreatedAsUnknown() {
        val info = EzSignProtocol.parseGetInfoResponse(infoReply(width = 0xFFFF, heightInBits = 0xFFFE))
        assertEquals(0, info.reportedWidth)
        assertEquals(0, info.reportedHeight)
        assertNull(info.matchedModel)
    }

    @Test
    fun pollStatus_needsAStatusByteBeforeTheStatusWord() {
        assertEquals(0x00, EzSignProtocol.pollStatusByte(byteArrayOf(0x00, 0x90.toByte(), 0x00)))
        assertEquals(0x01, EzSignProtocol.pollStatusByte(byteArrayOf(0x01, 0x90.toByte(), 0x00)))
        // Only the status word: no status yet, so keep polling rather than reading 0x90 as one.
        assertNull(EzSignProtocol.pollStatusByte(byteArrayOf(0x90.toByte(), 0x00)))
        // A failed command never counts as done.
        assertNull(EzSignProtocol.pollStatusByte(byteArrayOf(0x00, 0x6A, 0x82.toByte())))
        assertNull(EzSignProtocol.pollStatusByte(byteArrayOf()))
    }
}
