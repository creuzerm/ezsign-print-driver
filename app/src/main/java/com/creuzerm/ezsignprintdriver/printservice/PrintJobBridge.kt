package com.creuzerm.ezsignprintdriver.printservice

import android.os.Handler
import android.os.Looper
import android.printservice.PrintJob
import com.creuzerm.ezsignprintdriver.protocol.EzSignDisplayModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class ActivePrintJobInfo(
    val jobId: String,
    val label: String,
    val pdfFile: File,
    val requestedModel: EzSignDisplayModel,
    val requestedPortrait: Boolean,
    val createdAtMs: Long
)

/**
 * Thread-safe singleton bridging Android's background [EzSignPrintService] with the
 * foreground [com.creuzerm.ezsignprintdriver.MainActivity] required for NFC ReaderMode.
 */
object PrintJobBridge {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activePrintJob: PrintJob? = null

    private val _activeJobInfo = MutableStateFlow<ActivePrintJobInfo?>(null)
    val activeJobInfo: StateFlow<ActivePrintJobInfo?> = _activeJobInfo.asStateFlow()

    fun register(
        printJob: PrintJob,
        pdfFile: File,
        label: String,
        requestedModel: EzSignDisplayModel,
        requestedPortrait: Boolean
    ) {
        // Clean up any previous abandoned job
        val prev = activePrintJob
        if (prev != null && prev.id != printJob.id) {
            runOnMain {
                if (prev.isStarted || prev.isBlocked || prev.isQueued) {
                    prev.cancel()
                }
            }
        }
        _activeJobInfo.value?.pdfFile?.let { oldFile ->
            if (oldFile.absolutePath != pdfFile.absolutePath) {
                runCatching { oldFile.delete() }
            }
        }

        activePrintJob = printJob
        _activeJobInfo.value = ActivePrintJobInfo(
            jobId = printJob.id.toString(),
            label = label,
            pdfFile = pdfFile,
            requestedModel = requestedModel,
            requestedPortrait = requestedPortrait,
            createdAtMs = System.currentTimeMillis()
        )
    }

    fun updateProgress(fraction: Float) {
        val job = activePrintJob ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        runOnMain {
            if (job.isBlocked) {
                job.start()
            }
            if (job.isStarted) {
                job.setProgress(clamped)
            }
        }
    }

    fun completeCurrentJob() {
        val job = activePrintJob
        val info = _activeJobInfo.value
        activePrintJob = null
        _activeJobInfo.value = null
        if (job != null) {
            runOnMain {
                if (job.isBlocked) job.start()
                if (job.isStarted || job.isQueued) {
                    job.complete()
                }
            }
        }
        info?.pdfFile?.let { runCatching { it.delete() } }
    }

    fun cancelCurrentJob(reason: String? = null) {
        val job = activePrintJob
        val info = _activeJobInfo.value
        activePrintJob = null
        _activeJobInfo.value = null
        if (job != null) {
            runOnMain {
                if (job.isBlocked || job.isStarted || job.isQueued) {
                    if (reason != null) {
                        job.fail(reason)
                    } else {
                        job.cancel()
                    }
                }
            }
        }
        info?.pdfFile?.let { runCatching { it.delete() } }
    }

    fun onServiceCancelled(printJob: PrintJob) {
        if (activePrintJob?.id == printJob.id) {
            val info = _activeJobInfo.value
            activePrintJob = null
            _activeJobInfo.value = null
            info?.pdfFile?.let { runCatching { it.delete() } }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block)
        } else {
            mainHandler.post { runCatching(block) }
        }
    }
}
