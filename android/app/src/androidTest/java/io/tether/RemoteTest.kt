package io.tether

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.drawToBitmap
import androidx.lifecycle.Lifecycle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RemoteTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun controlsAndPrivacy() {
        val a = rule.activity
        rule.onNodeWithText("Scan QR code").assertHasClickAction()
        rule.runOnIdle {
            assertTrue(a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            check(!a.paired)
            a.active = true
            a.paired = true
            a.status = "Online"
            a.online = true
            a.interactive = true
            a.battery = "89% · Plugged in"
            a.allowed = true
            a.cameras = listOf(Lens("abcd", "Front camera"))
            a.selected = "abcd"
        }
        rule.onNodeWithText("Lock PC").assertIsEnabled()
        rule.onNodeWithText("Capture").assertHasClickAction()
        val down = rule.onNodeWithText("Shut Down")
        down.performScrollTo().assertHasClickAction().performTouchInput { click() }
        rule.runOnIdle {
            assertEquals("", a.busy)
            assertEquals("", a.note)
        }
        down.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle { a.cameras = emptyList() }
        rule.onNodeWithText("Capture").assertIsNotEnabled()
        rule.runOnIdle { a.image = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888) }
        rule.onNodeWithText("Save to gallery").assertHasClickAction()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertNull(a.image)
        assertFalse(a.online)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.runOnIdle {
            a.online = true
            a.busy = "restart"
            a.force = "restart"
        }
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.runOnIdle {
            assertFalse(a.online)
            assertTrue(a.busy.isEmpty() && a.force.isEmpty())
            assertTrue(a.note.contains("unknown"))
        }
    }

    @Test
    fun corruptedPairingFailsClosed() {
        val a = rule.activity
        rule.runOnIdle {
            check(!a.vault.paired)
            val file = a.noBackupFilesDir.resolve("owner")
            try {
                file.writeBytes(byteArrayOf(1, 2, 3))
                var failed = false
                a.vault.authorize { failed = it == null }
                assertTrue(failed)
                assertFalse(a.active || a.online)
            } finally {
                file.delete()
            }
        }
    }

    @Test
    fun syntheticScreens() {
        val a = rule.activity
        rule.runOnIdle {
            check(!a.paired)
            a.active = true
            a.paired = true
            a.status = "Online"
            a.online = true
            a.interactive = true
            a.allowed = true
            a.cameras = listOf(Lens("1fcc", "Desk camera"))
            a.selected = "1fcc"
            a.battery = "84% · Charging"
            a.uptime = 32678
        }
        for (night in listOf(false, true)) {
            rule.runOnIdle {
                a.setContent {
                    val d = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(d.density, if (night) 1.45f else 1f)
                    ) {
                        Remote(a, night)
                    }
                }
            }
            rule.waitForIdle()
            rule.onNodeWithText("Lock PC").assertIsDisplayed()
            rule.onNodeWithText("Shut Down").assertHasClickAction()
            val screen = rule.runOnIdle { a.window.decorView.drawToBitmap() }
            a.filesDir.resolve("theme-$night.png").outputStream().use {
                check(screen.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
    }
}
