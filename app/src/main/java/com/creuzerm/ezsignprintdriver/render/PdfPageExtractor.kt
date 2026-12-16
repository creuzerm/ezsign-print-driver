package com.creuzerm.ezsignprintdriver.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

object PdfPageExtractor {

    suspend fun getPageCount(context: Context, uri: Uri? = null, file: File? = null): Int =
        withContext(Dispatchers.IO) {
            openPfd(context, uri, file)?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            } ?: 0
        }

    suspend fun renderPage(
        context: Context,
        pageIndex: Int,
        maxEdgePx: Int = 1200,
        uri: Uri? = null,
        file: File? = null
    ): Pair<Int, Bitmap?> = withContext(Dispatchers.IO) {
        val pfd = openPfd(context, uri, file) ?: return@withContext (0 to null)
        pfd.use { fd ->
            PdfRenderer(fd).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) return@withContext (0 to null)
                val safeIdx = pageIndex.coerceIn(0, count - 1)
                renderer.openPage(safeIdx).use { page ->
                    val pw = page.width.coerceAtLeast(1)
                    val ph = page.height.coerceAtLeast(1)
                    val scale = maxEdgePx.toFloat() / max(pw, ph).toFloat()
                    val outW = (pw * scale).roundToInt().coerceIn(64, 2400)
                    val outH = (ph * scale).roundToInt().coerceIn(64, 2400)
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    count to bmp
                }
            }
        }
    }

    private fun openPfd(context: Context, uri: Uri?, file: File?): ParcelFileDescriptor? {
        if (file != null && file.exists()) {
            return runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }.getOrNull()
        }
        if (uri != null) {
            return runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")
            }.getOrNull()
        }
        return null
    }
}
