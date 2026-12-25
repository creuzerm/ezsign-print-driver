package com.creuzerm.ezsignprintdriver.printservice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.print.PrintAttributes
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import androidx.core.app.NotificationCompat
import com.creuzerm.ezsignprintdriver.MainActivity
import com.creuzerm.ezsignprintdriver.R
import com.creuzerm.ezsignprintdriver.protocol.EzSignDisplayModel
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Android system [PrintService] exposing Santek EZ-Sign NFC displays as a system printer.
 * Because Android's NFC ReaderMode requires a foreground Activity, queued jobs are staged in
 * [PrintJobBridge] and handed off to [MainActivity] for interactive cropping, color tuning,
 * and NFC tap-and-hold writing.
 */
class EzSignPrintService : PrintService() {

    companion object {
        const val CHANNEL_ID = "ezsign_print_handoff"
        const val NOTIFICATION_ID = 4201
        const val EXTRA_FROM_PRINT_SERVICE = "from_print_service"
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession {
        return EzSignDiscoverySession()
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        PrintJobBridge.onServiceCancelled(printJob)
        dismissNotification()
        if (!printJob.isCompleted && !printJob.isFailed && !printJob.isCancelled) {
            printJob.cancel()
        }
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        val dataFd = printJob.document.data
        if (dataFd == null) {
            printJob.fail("Print document has no PDF stream")
            return
        }

        val tempPdf = try {
            val file = File.createTempFile("ezsign_print_", ".pdf", cacheDir)
            dataFd.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    FileOutputStream(file).use { output ->
                        input.copyTo(output)
                    }
                }
            }
            file
        } catch (e: Exception) {
            printJob.fail("Failed to buffer PDF: ${e.message}")
            return
        }

        val attrs = printJob.info.attributes
        val mediaSize = attrs.mediaSize
        val isMonochrome = attrs.colorMode == PrintAttributes.COLOR_MODE_MONOCHROME
        val requestedModel = EzSignDisplayModel.fromMediaSizeId(mediaSize?.id, isMonochrome)
        val requestedPortrait = mediaSize != null && !mediaSize.isPortrait.not()
        val label = printJob.info.label?.ifBlank { "Print Job" } ?: "Print Job"

        printJob.start()
        printJob.block("Open EZ-Sign Studio to crop, dither & tap NFC")

        PrintJobBridge.register(
            printJob = printJob,
            pdfFile = tempPdf,
            label = label,
            requestedModel = requestedModel,
            requestedPortrait = requestedPortrait
        )

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_PRINT_SERVICE, true)
        }

        // Post notification as guaranteed Android 10+ BAL fallback
        postHandoffNotification(label, launchIntent)

        // Attempt direct foreground launch (succeeds when launched directly from system print spooler)
        runCatching {
            startActivity(launchIntent)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "EZ-Sign Print Handoff",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Opens EZ-Sign Studio to adjust and tap NFC for queued print jobs"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun postHandoffNotification(jobLabel: String, launchIntent: Intent) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val pi = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Ready to Print to EZ-Sign")
            .setContentText("Tap to open '$jobLabel' in Studio and beam via NFC")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, notification) }
    }

    private fun dismissNotification() = dismissHandoffNotification(this)

    private inner class EzSignDiscoverySession : PrinterDiscoverySession() {
        override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
            publishPrinters()
        }

        override fun onStopPrinterDiscovery() = Unit

        override fun onValidatePrinters(printerIds: MutableList<PrinterId>) {
            publishPrinters()
        }

        override fun onStartPrinterStateTracking(printerId: PrinterId) {
            publishPrinters()
        }

        override fun onStopPrinterStateTracking(printerId: PrinterId) = Unit

        override fun onDestroy() = Unit

        private fun publishPrinters() {
            val id = generatePrinterId("santek_ezsign_nfc")
            val caps = PrinterCapabilitiesInfo.Builder(id)
                .addResolution(PrintAttributes.Resolution("100dpi", "E-Ink Native", 100, 100), true)
                .setColorModes(
                    PrintAttributes.COLOR_MODE_COLOR or PrintAttributes.COLOR_MODE_MONOCHROME,
                    PrintAttributes.COLOR_MODE_COLOR
                )
                .setMinMargins(PrintAttributes.Margins(0, 0, 0, 0))
                .addMediaSize(
                    PrintAttributes.MediaSize("EZSIGN_4_2", "4.2\" EZ-Sign (400×300)", 3346, 2508),
                    true
                )
                .addMediaSize(
                    PrintAttributes.MediaSize("EZSIGN_2_9", "2.9\" EZ-Sign (296×128)", 2634, 1142),
                    false
                )
                .addMediaSize(
                    PrintAttributes.MediaSize("EZSIGN_2_13", "2.13\" EZ-Sign (250×122)", 1911, 933),
                    false
                )
                .addMediaSize(
                    PrintAttributes.MediaSize("EZSIGN_7_5", "7.5\" EZ-Sign (800×480)", 6425, 3846),
                    false
                )
                .build()

            val printer = PrinterInfo.Builder(id, "Santek EZ-Sign E-Ink (NFC)", PrinterInfo.STATUS_IDLE)
                .setCapabilities(caps)
                .setDescription("Crop, dither & beam 4-color or 2-color e-paper signs via NFC")
                .build()

            addPrinters(listOf(printer))
        }
    }
}

/** Removes the "Ready to Print" notice once its job is finished or cancelled anywhere (G-15). */
fun dismissHandoffNotification(context: Context) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    runCatching { nm.cancel(EzSignPrintService.NOTIFICATION_ID) }
}
