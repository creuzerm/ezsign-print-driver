package com.creuzerm.ezsignprintdriver

import com.creuzerm.ezsignprintdriver.data.SignHistoryEntry
import com.creuzerm.ezsignprintdriver.nfc.awaitRefreshComplete
import com.creuzerm.ezsignprintdriver.protocol.EzSignDisplayModel
import com.creuzerm.ezsignprintdriver.protocol.PixelRefit
import com.creuzerm.ezsignprintdriver.render.QrCardConfig
import com.creuzerm.ezsignprintdriver.render.QrPayloadHelper
import com.creuzerm.ezsignprintdriver.ui.NfcErrorSource
import com.creuzerm.ezsignprintdriver.ui.NfcModalState
import com.creuzerm.ezsignprintdriver.ui.ReFlashPayload
import com.creuzerm.ezsignprintdriver.ui.TagTapAction
import com.creuzerm.ezsignprintdriver.ui.tagTapActionFor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for writes that could report false success or send the wrong content. */
class WriteSafetyTest {

    @Test
    fun refreshWait_reportsFailureWhenDisplayNeverConfirms() = runBlocking {
        var now = 0L
        var polls = 0
        val completed = awaitRefreshComplete(budgetMs = 5_000, pollIntervalMs = 0, nowMs = { now }) {
            polls++
            now += 500
            false
        }
        assertFalse(completed)
        assertEquals(10, polls)
    }

    @Test
    fun refreshWait_budgetStartsWhenWaitingStartsAndStopsOnConfirmation() = runBlocking {
        var now = 60_000L // A long upload has already happened
        var polls = 0
        val completed = awaitRefreshComplete(budgetMs = 5_000, pollIntervalMs = 0, nowMs = { now }) {
            now += 500
            ++polls == 3
        }
        assertTrue(completed)
        assertEquals(3, polls)
    }

    @Test
    fun tagTap_onlyWritesFromWriteDialogs() {
        assertEquals(TagTapAction.PASSIVE_READ, tagTapActionFor(NfcModalState.Hidden))
        assertEquals(TagTapAction.INSPECT, tagTapActionFor(NfcModalState.InspectWaiting))
        assertEquals(TagTapAction.INSPECT, tagTapActionFor(NfcModalState.Error("lost", NfcErrorSource.INSPECT)))
        assertEquals(TagTapAction.WRITE, tagTapActionFor(NfcModalState.Error("lost", NfcErrorSource.WRITE)))
        assertEquals(TagTapAction.WRITE, tagTapActionFor(NfcModalState.WaitingForTag("Ready")))
        assertEquals(TagTapAction.IGNORE, tagTapActionFor(NfcModalState.Success(28, null)))
    }

    @Test
    fun sharedText_qrEncodesExactPayload() {
        val payloads = listOf(
            "https://example.com/test",
            "WIFI:T:WPA;S:Guest;P:pa\\;ss;H:true;;",
            "BEGIN:VCARD\nVERSION:3.0\nFN:Sam Doe\nADR:;;1 Main St\nEND:VCARD",
            "geo://47.6,-122.3"
        )
        for (payload in payloads) {
            val config = QrPayloadHelper.configForSharedText(QrCardConfig(), payload)
            assertEquals(payload, QrPayloadHelper.buildPayload(config))
        }
    }

    @Test
    fun sharedWifi_doesNotPrintPasswordAsCaption() {
        val config = QrPayloadHelper.configForSharedText(QrCardConfig(), "WIFI:T:WPA;S:Guest;P:secret;;")
        assertFalse(config.title.contains("secret"))
        assertEquals("", config.subtitle)
    }

    @Test
    fun reFlashRefit_keepsSavedSignAndMatchesNewDisplay() {
        val source = EzSignDisplayModel.SIZE_4_2_4C
        val target = EzSignDisplayModel.SIZE_2_9_2C
        val saved = ReFlashPayload(
            entry = SignHistoryEntry("id", "Saved", "", 0L, true, source.id, true, 300, 400),
            indices = ByteArray(300 * 400) { 3 }, // Solid red
            model = source
        )
        val refitted = saved.refitTo(target)

        assertEquals("Saved", refitted.entry.title)
        assertEquals(target, refitted.model)
        assertEquals(target.id, refitted.entry.modelId)
        assertEquals(128, refitted.entry.logicalWidth)
        assertEquals(296, refitted.entry.logicalHeight)
        assertEquals(128 * 296, refitted.indices.size)
        assertEquals(1, refitted.indices.first().toInt()) // White margin
        assertEquals(0, refitted.indices[148 * 128 + 64].toInt()) // Saved red content, now black
    }

    @Test
    fun pixelRefit_scalesCentersAndMapsTwoColor() {
        val pixels = byteArrayOf(0, 1, 2, 3)
        assertArrayEquals(pixels, PixelRefit.fit(pixels, 2, 2, 2, 2, twoColor = false))
        assertArrayEquals(byteArrayOf(0, 1, 1, 0), PixelRefit.fit(pixels, 2, 2, 2, 2, twoColor = true))
        assertArrayEquals(
            byteArrayOf(
                1, 0, 0, 1, 1, 1,
                1, 0, 0, 1, 1, 1,
                1, 2, 2, 3, 3, 1,
                1, 2, 2, 3, 3, 1
            ),
            PixelRefit.fit(pixels, 2, 2, 6, 4, twoColor = false)
        )
    }
}
