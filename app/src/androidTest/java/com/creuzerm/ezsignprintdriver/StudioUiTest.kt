package com.creuzerm.ezsignprintdriver

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudioUiTest {

    @get:Rule(order = 0)
    val permissionRule: GrantPermissionRule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        GrantPermissionRule.grant()
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun sizeSelectorsAndColorToggleUpdatePreviewAndHeader() {
        composeRule.onNodeWithText("EZ-Sign Print Driver").assertIsDisplayed()

        composeRule.onNodeWithText("2.13\"").performClick()
        composeRule.onAllNodesWithText("250×122", substring = true).onFirst().assertIsDisplayed()

        composeRule.onNodeWithText("7.5\"").performClick()
        composeRule.onAllNodesWithText("800×480", substring = true).onFirst().assertIsDisplayed()

        composeRule.onNodeWithText("4.2\"").performClick()
        composeRule.onAllNodesWithText("400×300", substring = true).onFirst().assertIsDisplayed()

        // Toggle 4C -> 2C -> 4C
        composeRule.onNodeWithText("4C").performClick()
        composeRule.onNodeWithText("2C").assertIsDisplayed()
        composeRule.onNodeWithText("2C").performClick()
        composeRule.onNodeWithText("4C").assertIsDisplayed()
    }

    @Test
    fun quickPresetsAndStudioTabsSwitchCleanly() {
        // Apply Name Badge preset
        composeRule.onAllNodesWithText("Name Badge").onFirst().performScrollTo().performClick()
        composeRule.onAllNodesWithText("Name Badge", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("YOUR NAME").onFirst().performScrollTo().assertIsDisplayed()

        // Apply Price Tag preset
        composeRule.onAllNodesWithText("Price Tag").onFirst().performScrollTo().performClick()
        composeRule.onAllNodesWithText("Price Tag", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("$10.00").onFirst().performScrollTo().assertIsDisplayed()

        // Apply Wi-Fi QR preset
        composeRule.onAllNodesWithText("Wi-Fi QR").onFirst().performScrollTo().performClick()
        composeRule.onAllNodesWithText("Wi-Fi QR", substring = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodesWithText("GUEST WI-FI").onFirst().performScrollTo().assertIsDisplayed()

        // Navigate across Color, Overlay, and History tabs
        composeRule.onNodeWithText("Color").performClick()
        composeRule.onNodeWithText("Dithering Engine").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Atkinson").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Overlay").performClick()
        composeRule.onNodeWithText("Crisp Post-Dither Overlays").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("History").performClick()
        composeRule.onNodeWithText("Test Pattern").performScrollTo().performClick()
        composeRule.onAllNodesWithText("Calibration Pattern", substring = true).onFirst().assertIsDisplayed()
    }

    @Test
    fun nfcInspectModalOpensAndDismissesSafely() {
        composeRule.onNodeWithContentDescription("Inspect Tag").performClick()
        composeRule.onNodeWithText("Tap Tag to Inspect").assertIsDisplayed()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.onNodeWithText("Tap Tag to Inspect").assertDoesNotExist()
    }

    @Test
    fun systemPrintServiceIsRegisteredInManifest() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent("android.printservice.PrintService").apply {
            setPackage(context.packageName)
        }
        val services = context.packageManager.queryIntentServices(intent, PackageManager.MATCH_ALL)
        assertTrue(
            "EzSignPrintService must be discoverable via android.printservice.PrintService",
            services.any { it.serviceInfo.name.endsWith("EzSignPrintService") }
        )
    }
}
