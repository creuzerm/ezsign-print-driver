package com.creuzerm.ezsignprintdriver.nfc

import android.content.Context
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.creuzerm.ezsignprintdriver.protocol.EzSignDeviceInfo
import com.creuzerm.ezsignprintdriver.protocol.EzSignProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

sealed class ResolvedNfcJob {
    data class Ready(
        val compressedBlocks: List<ByteArray>,
        val refreshBudgetSeconds: Int,
        val deviceInfo: EzSignDeviceInfo?
    ) : ResolvedNfcJob()

    data class Mismatch(val deviceInfo: EzSignDeviceInfo) : ResolvedNfcJob()

    /** The display's size could not be confirmed; nothing is written until the user says to go ahead (G-7). */
    data class Unrecognized(val deviceInfo: EzSignDeviceInfo?) : ResolvedNfcJob()
}

/** The display never confirmed that its refresh finished, so the write must not be reported as a success. */
class RefreshTimeoutException : IOException(
    "The display did not confirm that its refresh finished. Check the screen, then hold steady and tap again to retry."
)

/**
 * Polls until the display reports completion or [budgetMs] elapses. The budget starts when this
 * is called (after upload), so slow uploads on large panels do not eat into the refresh allowance.
 * Returns true only if [isRefreshComplete] confirmed completion.
 */
internal suspend fun awaitRefreshComplete(
    budgetMs: Long,
    pollIntervalMs: Long = 500L,
    nowMs: () -> Long = SystemClock::elapsedRealtime,
    onProgress: suspend (elapsedSeconds: Int) -> Unit = {},
    isRefreshComplete: () -> Boolean
): Boolean {
    val start = nowMs()
    while (nowMs() - start < budgetMs) {
        delay(pollIntervalMs)
        if (isRefreshComplete()) return true
        onProgress(((nowMs() - start) / 1000L).toInt())
    }
    return false
}

class EzSignNfcWriter(private val context: Context) {

    interface WriteCallback {
        fun onStatus(stage: String, percent: Int, deviceInfo: EzSignDeviceInfo? = null)
        fun onMismatch(deviceInfo: EzSignDeviceInfo)
        fun onUnrecognized(deviceInfo: EzSignDeviceInfo?)
        fun onSuccess(elapsedSeconds: Int, deviceInfo: EzSignDeviceInfo?)
        fun onError(error: String)
    }

    interface InspectCallback {
        fun onInspected(info: EzSignDeviceInfo)
        fun onError(error: String)
    }

    companion object {
        private const val TAG = "EzSignNfcWriter"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    fun inspectTag(tag: Tag, callback: InspectCallback) {
        activeJob?.cancel()
        activeJob = scope.launch {
            val isoDep = IsoDep.get(tag)
            if (isoDep == null) {
                withContext(Dispatchers.Main) {
                    callback.onError("Tag does not support IsoDep (ISO 14443-4)")
                }
                return@launch
            }
            try {
                isoDep.timeout = 5000
                isoDep.connect()

                val aidRes = isoDep.transceive(EzSignProtocol.APDU_SELECT_AID)
                if (!EzSignProtocol.isSwSuccess(aidRes)) {
                    throw IOException("SELECT AID failed (${EzSignProtocol.swHex(aidRes)})")
                }

                val authRes = isoDep.transceive(EzSignProtocol.APDU_AUTH)
                if (!EzSignProtocol.isSwSuccess(authRes)) {
                    throw IOException("AUTH failed (${EzSignProtocol.swHex(authRes)})")
                }

                val infoRes = isoDep.transceive(EzSignProtocol.APDU_GET_INFO)
                if (!EzSignProtocol.isSwSuccess(infoRes)) {
                    throw IOException("GET INFO failed (${EzSignProtocol.swHex(infoRes)})")
                }

                val parsed = EzSignProtocol.parseGetInfoResponse(infoRes)
                triggerHapticSuccess()
                withContext(Dispatchers.Main) {
                    callback.onInspected(parsed)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Inspect error", e)
                withContext(Dispatchers.Main) {
                    callback.onError(e.message ?: "Failed to read EZ-Sign tag info")
                }
            } finally {
                runCatching { isoDep.close() }
            }
        }
    }

    fun writePrepared(
        tag: Tag,
        resolveJob: suspend (EzSignDeviceInfo?) -> ResolvedNfcJob,
        callback: WriteCallback
    ) {
        activeJob?.cancel()
        activeJob = scope.launch {
            val isoDep = IsoDep.get(tag)
            if (isoDep == null) {
                withContext(Dispatchers.Main) {
                    callback.onError("Tag does not support IsoDep (ISO 14443-4)")
                }
                return@launch
            }

            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EzSignPrintDriver:NfcWrite")
            wakeLock?.acquire(180_000L) // Upload plus the full refresh budget

            val startTime = System.currentTimeMillis()
            var deviceInfo: EzSignDeviceInfo? = null
            try {
                isoDep.timeout = 5000
                isoDep.connect()

                withContext(Dispatchers.Main) {
                    callback.onStatus("Connecting to Santek Display...", 5, null)
                }

                // 1. SELECT AID
                val aidRes = isoDep.transceive(EzSignProtocol.APDU_SELECT_AID)
                if (!EzSignProtocol.isSwSuccess(aidRes)) {
                    throw IOException("SELECT AID failed (${EzSignProtocol.swHex(aidRes)})")
                }

                // 2. AUTH
                val authRes = isoDep.transceive(EzSignProtocol.APDU_AUTH)
                if (!EzSignProtocol.isSwSuccess(authRes)) {
                    throw IOException("AUTH failed (${EzSignProtocol.swHex(authRes)})")
                }

                // 3. GET INFO
                val infoRes = isoDep.transceive(EzSignProtocol.APDU_GET_INFO)
                if (EzSignProtocol.isSwSuccess(infoRes)) {
                    deviceInfo = EzSignProtocol.parseGetInfoResponse(infoRes)
                } else {
                    Log.w(TAG, "GET INFO returned ${EzSignProtocol.swHex(infoRes)}; proceeding with selected profile")
                }

                withContext(Dispatchers.Main) {
                    val label = deviceInfo?.matchedModel?.displayName ?: "Santek Display"
                    callback.onStatus("Detected $label. Preparing blocks...", 8, deviceInfo)
                }

                // Resolve compressed blocks or detect hardware mismatch before writing
                val resolved = resolveJob(deviceInfo)
                if (resolved is ResolvedNfcJob.Mismatch) {
                    withContext(Dispatchers.Main) {
                        callback.onMismatch(resolved.deviceInfo)
                    }
                    return@launch
                }
                if (resolved is ResolvedNfcJob.Unrecognized) {
                    withContext(Dispatchers.Main) {
                        callback.onUnrecognized(resolved.deviceInfo)
                    }
                    return@launch
                }

                val ready = resolved as ResolvedNfcJob.Ready
                val blocks = ready.compressedBlocks
                val totalBlocks = blocks.size

                // 4. Stream image blocks via F0 D3
                for (blockIdx in 0 until totalBlocks) {
                    val apdus = EzSignProtocol.buildFragmentApdus(blockIdx, blocks[blockIdx])
                    for ((fragIdx, apdu) in apdus.withIndex()) {
                        val fragRes = isoDep.transceive(apdu)
                        if (!EzSignProtocol.isSwSuccess(fragRes)) {
                            throw IOException("Block $blockIdx Frag $fragIdx failed (${EzSignProtocol.swHex(fragRes)})")
                        }
                        delay(10)
                    }

                    val blockProgress = 10 + (((blockIdx + 1).toFloat() / totalBlocks.coerceAtLeast(1)) * 40f).toInt()
                    withContext(Dispatchers.Main) {
                        callback.onStatus("Streaming image blocks (${blockIdx + 1}/$totalBlocks)...", blockProgress, deviceInfo)
                    }
                }

                // 5. REFRESH Non-blocking
                withContext(Dispatchers.Main) {
                    callback.onStatus("Starting e-paper refresh...", 52, deviceInfo)
                }
                val refreshRes = isoDep.transceive(EzSignProtocol.APDU_REFRESH_NONBLOCKING)
                if (!EzSignProtocol.isSwSuccess(refreshRes)) {
                    throw IOException("REFRESH failed (${EzSignProtocol.swHex(refreshRes)})")
                }

                // 6. Poll status every 500ms while holding continuous RF power.
                // NEVER re-send AUTH during transient polling glitches as it resets the waveform.
                val expectedSeconds = if (deviceInfo?.bpp == 1) 3f else 28f
                val completed = awaitRefreshComplete(
                    budgetMs = ready.refreshBudgetSeconds * 1000L,
                    onProgress = { pollSeconds ->
                        val refreshProgress = 52 + ((pollSeconds.toFloat() / expectedSeconds) * 46f).toInt().coerceAtMost(46)
                        withContext(Dispatchers.Main) {
                            callback.onStatus(
                                "Updating e-ink pigments (${pollSeconds}s / ~${expectedSeconds.toInt()}s)... Hold steady!",
                                refreshProgress,
                                deviceInfo
                            )
                        }
                    }
                ) {
                    try {
                        if (!isoDep.isConnected) {
                            runCatching { isoDep.close() }
                            isoDep.connect()
                            isoDep.transceive(EzSignProtocol.APDU_SELECT_AID)
                        }
                        val pollRes = isoDep.transceive(EzSignProtocol.APDU_POLL_STATUS)
                        EzSignProtocol.pollStatusByte(pollRes) == 0x00
                    } catch (e: Exception) {
                        Log.w(TAG, "Transient poll glitch (continuing without re-AUTH): ${e.message}")
                        false
                    }
                }
                if (!completed) throw RefreshTimeoutException()

                val elapsed = ((System.currentTimeMillis() - startTime) / 1000L).toInt()
                triggerHapticSuccess()
                withContext(Dispatchers.Main) {
                    callback.onSuccess(elapsed, deviceInfo)
                }
            } catch (e: Exception) {
                Log.e(TAG, "NFC transmission error", e)
                withContext(Dispatchers.Main) {
                    callback.onError(
                        if (e is RefreshTimeoutException) {
                            e.message.orEmpty()
                        } else {
                            "Transfer error: ${e.message}. Hold phone steady against display."
                        }
                    )
                }
            } finally {
                runCatching { isoDep.close() }
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            }
        }
    }

    private fun triggerHapticSuccess() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(150)
            }
        }
    }

    fun cancel() {
        activeJob?.cancel()
    }
}
