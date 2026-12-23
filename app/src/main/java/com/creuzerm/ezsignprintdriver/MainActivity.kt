package com.creuzerm.ezsignprintdriver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.creuzerm.ezsignprintdriver.security.IncomingUriPolicy
import com.creuzerm.ezsignprintdriver.ui.EzSignStudioApp
import com.creuzerm.ezsignprintdriver.ui.NfcModalState
import com.creuzerm.ezsignprintdriver.ui.StudioViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), NfcAdapter.ReaderCallback {

    private val viewModel: StudioViewModel by viewModels()
    private var nfcAdapter: NfcAdapter? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.loadImageUri(uri, queryDisplayName(uri) ?: "Image")
        }
    }

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.loadPdfUri(uri, queryDisplayName(uri) ?: "Document.pdf")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        lifecycleScope.launch {
            viewModel.uiState
                .map { it.nfcModal !is NfcModalState.Hidden }
                .distinctUntilChanged()
                .collect { keepScreenOn ->
                    if (keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
        }

        setContent {
            EzSignStudioApp(
                viewModel = viewModel,
                onPickImage = { pickImageLauncher.launch(arrayOf("image/*")) },
                onPickPdf = { pickPdfLauncher.launch(arrayOf("application/pdf")) },
                onOpenNfcSettings = {
                    runCatching { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: NfcAdapter.getDefaultAdapter(this).also { nfcAdapter = it }
        val nfcEnabled = adapter?.isEnabled == true
        viewModel.updateNfcAvailability(
            available = adapter != null,
            enabled = nfcEnabled
        )
        if (nfcEnabled) {
            enableNfcReaderMode()
        }
    }

    override fun onPause() {
        super.onPause()
        disableNfcReaderMode()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return

        when (action) {
            Intent.ACTION_SEND -> {
                val mime = intent.type ?: ""
                @Suppress("DEPRECATION")
                val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }

                if (streamUri != null && !IncomingUriPolicy.isAllowedExternalUri(this, streamUri)) {
                    viewModel.reportRefusedFile()
                } else if (streamUri != null) {
                    val resolvedMime = contentResolver.getType(streamUri) ?: mime
                    val name = queryDisplayName(streamUri) ?: "Shared Item"
                    if (resolvedMime.contains("pdf", ignoreCase = true)) {
                        viewModel.loadPdfUri(streamUri, name)
                    } else {
                        viewModel.loadImageUri(streamUri, name)
                    }
                } else {
                    var sharedText = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                    if (sharedText.isEmpty() && intent.clipData != null && (intent.clipData?.itemCount ?: 0) > 0) {
                        sharedText = intent.clipData?.getItemAt(0)?.text?.toString() ?: ""
                    }
                    if (sharedText.isNotBlank()) {
                        viewModel.loadSharedText(sharedText)
                    }
                }
                // Deduplicate across config/fold-unfold changes
                intent.action = null
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                if (uri != null && !IncomingUriPolicy.isAllowedExternalUri(this, uri)) {
                    viewModel.reportRefusedFile()
                } else if (uri != null) {
                    val mime = intent.type ?: contentResolver.getType(uri) ?: ""
                    val name = queryDisplayName(uri) ?: "Document"
                    if (mime.contains("pdf", ignoreCase = true)) {
                        viewModel.loadPdfUri(uri, name)
                    } else {
                        viewModel.loadImageUri(uri, name)
                    }
                }
                intent.action = null
            }
            NfcAdapter.ACTION_TECH_DISCOVERED -> {
                @Suppress("DEPRECATION")
                val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
                } else {
                    intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
                }
                if (tag != null) {
                    viewModel.onTagDiscovered(tag)
                }
                intent.action = null
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun enableNfcReaderMode() {
        nfcAdapter?.enableReaderMode(
            this,
            this,
            NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
                NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS,
            null
        )
    }

    private fun disableNfcReaderMode() {
        nfcAdapter?.disableReaderMode(this)
    }

    override fun onTagDiscovered(tag: Tag?) {
        if (tag != null) {
            viewModel.onTagDiscovered(tag)
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}
