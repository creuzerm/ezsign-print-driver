package com.creuzerm.ezsignprintdriver

import com.creuzerm.ezsignprintdriver.data.BadgeCalibration
import com.creuzerm.ezsignprintdriver.data.CalibrationStore
import com.creuzerm.ezsignprintdriver.printservice.ActivePrintJobInfo
import com.creuzerm.ezsignprintdriver.protocol.CompressionMode
import com.creuzerm.ezsignprintdriver.protocol.EzSignDeviceInfo
import com.creuzerm.ezsignprintdriver.protocol.EzSignDisplayModel
import com.creuzerm.ezsignprintdriver.render.QrPayloadHelper
import com.creuzerm.ezsignprintdriver.render.SourceMode
import com.creuzerm.ezsignprintdriver.ui.PassiveReadGate
import com.creuzerm.ezsignprintdriver.ui.needsUnknownDisplayConfirm
import com.creuzerm.ezsignprintdriver.ui.nfcBlockedMessage
import com.creuzerm.ezsignprintdriver.ui.writeBelongsToPrintJob
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for the PRD section 8 gaps G-5 to G-10, G-13 and G-14. */
class KnownGapsTest {

    private val job = ActivePrintJobInfo(
        jobId = "job-1",
        label = "Menu",
        pdfFile = File("/cache/print_job.pdf"),
        requestedModel = EzSignDisplayModel.entries.first(),
        requestedPortrait = false,
        createdAtMs = 0L
    )

    @Test
    fun onlyAWriteOfThePrintedDocument_finishesThePrintJob() {
        assertTrue(writeBelongsToPrintJob(job, isReFlash = false, sourceMode = SourceMode.PDF, sourcePdfFile = File("/cache/print_job.pdf")))
        assertFalse("a re-flash of a saved sign", writeBelongsToPrintJob(job, isReFlash = true, sourceMode = SourceMode.PDF, sourcePdfFile = File("/cache/print_job.pdf")))
        assertFalse("another design", writeBelongsToPrintJob(job, isReFlash = false, sourceMode = SourceMode.TEXT_CARD, sourcePdfFile = File("/cache/print_job.pdf")))
        assertFalse("another PDF", writeBelongsToPrintJob(job, isReFlash = false, sourceMode = SourceMode.PDF, sourcePdfFile = File("/cache/other.pdf")))
        assertFalse("no print job", writeBelongsToPrintJob(null, isReFlash = false, sourceMode = SourceMode.PDF, sourcePdfFile = File("/cache/print_job.pdf")))
    }

    @Test
    fun aPhoneWithoutNfc_isNotToldToTurnItOn() {
        val noNfc = nfcBlockedMessage(isNfcAvailable = false, isNfcEnabled = false)
        assertNotNull(noNfc)
        assertFalse(noNfc!!.contains("turned off"))
        assertTrue(nfcBlockedMessage(isNfcAvailable = true, isNfcEnabled = false)!!.contains("turned off"))
        assertNull(nfcBlockedMessage(isNfcAvailable = true, isNfcEnabled = true))
    }

    @Test
    fun savedDefaultCompression_readsBack() {
        CompressionMode.entries.forEach { assertEquals(it, CalibrationStore.parseCompression(it.name)) }
        assertEquals(CompressionMode.LITERAL_ONLY, CalibrationStore.parseCompression(null))
        assertEquals(CompressionMode.LITERAL_ONLY, CalibrationStore.parseCompression("SOMETHING_OLD"))
    }

    @Test
    fun editingADisplayLabel_keepsItsPlaceInTheList() {
        val list = listOf(BadgeCalibration("AA", "Kitchen"), BadgeCalibration("BB", "Office"), BadgeCalibration("CC", "Door"))
        val edited = CalibrationStore.replaceInPlace(list, BadgeCalibration("bb", "Office 2"))
        assertEquals(listOf("AA", "bb", "CC"), edited.map { it.uidHex })
        assertEquals("Office 2", edited[1].label)
        val added = CalibrationStore.replaceInPlace(list, BadgeCalibration("DD", "Garage"))
        assertEquals(listOf("DD", "AA", "BB", "CC"), added.map { it.uidHex })
    }

    @Test
    fun aWriteThatCutsOffAPassiveRead_letsTapToReadWorkAgain() {
        val gate = PassiveReadGate(cooldownMs = 2000L)
        val first = gate.tryStart(nowMs = 10_000L)
        assertNotNull(first)
        assertNull("busy while reading", gate.tryStart(nowMs = 10_100L))

        gate.abandon() // a write took the tag; the read never calls back
        assertFalse(gate.isReading)
        val second = gate.tryStart(nowMs = 10_200L)
        assertNotNull("Tap-to-Read works again", second)

        assertFalse("the cut-off read's late result is ignored", gate.finish(first!!, nowMs = 10_300L))
        assertTrue(gate.finish(second!!, nowMs = 10_400L))
        assertNull("short pause after a read", gate.tryStart(nowMs = 11_000L))
        assertNotNull(gate.tryStart(nowMs = 12_500L))
    }

    @Test
    fun qrCodes_haveTheStandardFourModuleBorder() {
        // G-6: a version 1 code is 21 modules wide; four blank modules each side make 29.
        val matrix = QrPayloadHelper.encodeQrMatrix("HELLO", 1)
        assertEquals(21 + 2 * QrPayloadHelper.QUIET_ZONE_MODULES, matrix.width)
        assertEquals(4, QrPayloadHelper.QUIET_ZONE_MODULES)
        assertFalse("corner module is blank", matrix[0, 0])
        assertTrue("finder pattern starts after the border", matrix[4, 4])
    }

    @Test
    fun aQrCodeTooBigForItsSpace_isCaught() {
        assertEquals(3, QrPayloadHelper.modulePixels(29, 90f))
        assertEquals(1, QrPayloadHelper.modulePixels(29, 29f))
        assertEquals("would be clipped", 0, QrPayloadHelper.modulePixels(29, 28f))
        assertEquals(0, QrPayloadHelper.modulePixels(0, 100f))
    }

    @Test
    fun anUnrecognizedDisplay_warnsBeforeWriting() {
        val known = deviceInfo(EzSignDisplayModel.entries.first())
        val unknown = deviceInfo(null)
        assertFalse(needsUnknownDisplayConfirm(known, confirmed = false))
        assertTrue("size matches no profile", needsUnknownDisplayConfirm(unknown, confirmed = false))
        assertTrue("size could not be read", needsUnknownDisplayConfirm(null, confirmed = false))
        assertFalse("user chose Write Anyway", needsUnknownDisplayConfirm(unknown, confirmed = true))
        assertFalse(needsUnknownDisplayConfirm(null, confirmed = true))
    }

    @Test
    fun rotate180_togglesOnAndOff() {
        assertEquals(180, CalibrationStore.toggledRotation(0))
        assertEquals(0, CalibrationStore.toggledRotation(180))
        assertEquals(0, CalibrationStore.toggledRotation(-180))
        assertEquals(180, CalibrationStore.toggledRotation(90))
    }

    private fun deviceInfo(model: EzSignDisplayModel?) = EzSignDeviceInfo(
        uidHex = "04A1B2C3",
        deviceName = "EZ-Sign",
        reportedWidth = 123,
        reportedHeight = 45,
        bpp = 2,
        numColorsByte = 2,
        imageOrientation = 0,
        rawHex = "",
        matchedModel = model
    )
}
