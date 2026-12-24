package io.tether

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.drawToBitmap
import java.io.File
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test @Config(sdk = [30], qualifiers = "w320dp-h620dp-xhdpi") fun compact() = render("compact")

    @Test @Config(sdk = [33], qualifiers = "w430dp-h920dp-xhdpi") fun large() = render("large")

    @Test
    @Config(sdk = [33])
    fun statusCannotAcknowledgeAnAction() {
        val a = rule.activity
        rule.runOnIdle {
            a.paired = true
            a.active = true
            val status =
                org.json
                    .JSONObject()
                    .put("uptime", 120)
                    .put("protocol", 2)
                    .put("interactive", true)
                    .put("camera", true)
            a.busy = "lock"
            a.receive(status, null)
            Assert.assertEquals("lock", a.busy)
            Assert.assertTrue(a.note.isEmpty())
            a.receive(org.json.JSONObject().put("accepted", true).put("locked", true), null)
            Assert.assertEquals("PC locked", a.note)
            val reply = a.activitySignal
            Assert.assertEquals("lock", reply.op)
            Assert.assertTrue(reply.reply && !reply.failed)
            Assert.assertFalse(a.interactive || a.allowed)
            a.receive(status, null)
            Assert.assertTrue(a.interactive && a.allowed)
            Assert.assertEquals(reply, a.activitySignal)
            a.busy = "select"
            a.receive(org.json.JSONObject().put("error", "Missing camera"), null)
            Assert.assertTrue(a.activitySignal.failed)
            a.busy = "force-shutdown"
            a.receive(status, null)
            Assert.assertEquals("force-shutdown", a.busy)
            a.receive(org.json.JSONObject().put("accepted", true), null)
            Assert.assertTrue(a.pendingPower)
            a.receive(status.put("uptime", 3), null)
            Assert.assertFalse(a.pendingPower)
            a.busy = "lock"
            a.receive(org.json.JSONObject().put("accepted", true), null)
            Assert.assertEquals("Lock request accepted", a.note)
            Assert.assertFalse(a.pcLocked)
            Assert.assertEquals("My PC", a.pcName)
            a.receive(status.put("protocol", 3).put("computer", "Studio\u202e PC\n"), null)
            Assert.assertEquals("Studio PC", a.pcName)
            a.receive(status.put("computer", "  "), null)
            Assert.assertEquals("My PC", a.pcName)
        }
    }

    @Test
    @Config(sdk = [33])
    fun v4PermissionsAndMotion() {
        val t = rule.activity.tools
        rule.runOnIdle {
            t.status(org.json.JSONObject("""{"protocol":4,"pulse":true,"files":true}"""))
            Assert.assertEquals(listOf("Home", "Files", "Pulse"), t.screens)
            t.entry = true
            t.path = listOf("Documents")
            t.status(org.json.JSONObject("""{"protocol":3}"""))
            Assert.assertEquals(listOf("Home"), t.screens)
            Assert.assertFalse(t.entry)
            Assert.assertTrue(t.path.isEmpty())
            val motion = Movement()
            motion.x = 0.4f
            Assert.assertNull(motion.take())
            motion.x += 2.3f
            motion.y = -4f
            val first = motion.take()!!
            Assert.assertEquals(2, first.getInt("x"))
            Assert.assertEquals(-4, first.getInt("y"))
            motion.x += .4f
            Assert.assertEquals(1, motion.take()!!.getInt("x"))
            Assert.assertNull(motion.take())
        }
    }

    @Test
    @Config(sdk = [33])
    fun holdSafety() {
        val enabled = androidx.compose.runtime.mutableStateOf(true)
        var count = 0
        fun advance(ms: Long) {
            val from = android.os.SystemClock.uptimeMillis()
            rule.mainClock.advanceTimeBy(ms)
            val remaining = ms - (android.os.SystemClock.uptimeMillis() - from)
            if (remaining > 0)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(
                    remaining,
                    java.util.concurrent.TimeUnit.MILLISECONDS,
                )
            rule.mainClock.advanceTimeByFrame()
        }
        val a = rule.activity
        rule.runOnIdle { a.setContent { Power("Restart", enabled.value) { count++ } } }
        val control = rule.onNodeWithText("Restart")
        control.performTouchInput { down(center) }
        advance(600)
        control.performTouchInput { up() }
        control.performTouchInput {
            down(center)
            moveTo(androidx.compose.ui.geometry.Offset(-15f, -15f))
        }
        advance(2300)
        control.performTouchInput { up() }
        control.performTouchInput { down(center) }
        advance(400)
        rule.runOnIdle { enabled.value = false }
        advance(2400)
        control.performTouchInput { up() }
        rule.runOnIdle {
            Assert.assertEquals(0, count)
            enabled.value = true
        }
        // A system interruption and a stale accessibility dialog must both cancel.
        control.performTouchInput { down(center) }
        advance(1100)
        control.performTouchInput { cancel() }
        advance(1500)
        control.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.onNodeWithText("Confirm").assertIsDisplayed()
        rule.runOnIdle { enabled.value = false }
        rule.onNodeWithText("Confirm").assertDoesNotExist()
        rule.runOnIdle {
            Assert.assertEquals(0, count)
            enabled.value = true
        }
        control.performTouchInput { down(center) }
        advance(1950)
        rule.runOnIdle { Assert.assertEquals(0, count) }
        advance(2300)
        control.performTouchInput { up() }
        rule.runOnIdle { Assert.assertEquals(0, count) }
        rule.onNodeWithText("Confirm").performClick()
        rule.runOnIdle { Assert.assertEquals(1, count) }
    }

    private fun render(size: String) {
        val a = rule.activity
        rule.onNodeWithText("Scan QR code").assertHasClickAction()
        fun snapshot(name: String) {
            rule.waitForIdle()
            rule.runOnIdle {
                val file = File("build/review/$size-$name.png")
                requireNotNull(file.parentFile).mkdirs()
                file.outputStream().use {
                    check(
                        a.window.decorView
                            .drawToBitmap()
                            .compress(Bitmap.CompressFormat.PNG, 100, it)
                    )
                }
            }
        }
        snapshot("pair")
        rule.runOnIdle { a.paired = true }
        rule.onNodeWithText("Unlock").assertHasClickAction()
        snapshot("lock")
        rule.runOnIdle {
            a.active = true
            a.paired = true
            a.status = "Online"
            a.online = true
            a.interactive = true
            a.pcName = "Studio PC"
            a.tools.status(
                org.json.JSONObject("""{"protocol":4,"files":true,"pulse":true,"touch":true}""")
            )
            a.uptime = 32678
            a.allowed = true
            a.cameras = listOf(Lens("1fcc", "Desk camera"))
            a.selected = "1fcc"
            a.battery = "84% · Charging"
        }
        for (night in listOf(false, true)) {
            rule.runOnIdle {
                a.setContent {
                    val d = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides
                            Density(d.density, if (night && size == "compact") 1.45f else 1f)
                    ) {
                        Remote(a, night)
                    }
                }
            }
            rule.waitForIdle()
            rule.onNodeWithText("Lock PC").assertIsDisplayed()
            rule.onNodeWithText("Shut Down").assertHasClickAction()
            snapshot(night.toString())
            rule.onNodeWithText("Never sleep").assertHasClickAction()
            rule.onNodeWithText("Display off").assertHasClickAction()
            if (size == "large") {
                rule.onNodeWithText("Files").performClick()
                rule.onNodeWithText("Browse PC").assertHasClickAction()
                snapshot("files-$night")
                rule.onNodeWithText("Touch").performClick()
                rule.onNodeWithText("Request control").assertHasClickAction()
                snapshot("touch-$night")
                rule.onNodeWithText("Home").performClick()
                rule.waitForIdle()
            }
            rule.onNodeWithContentDescription("PC options").performScrollTo().performClick()
            rule.onNodeWithText("Refresh status").assertHasClickAction()
            rule.onNodeWithText("Cancel").performClick()
            val action = rule.onNodeWithText("Shut Down")
            action.performScrollTo().performTouchInput { click() }
            rule.runOnIdle { Assert.assertEquals("", a.note) }
            if (size == "compact" && night) snapshot("power")
            action.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            rule.onNodeWithText("Force shutdown").assertHasClickAction()
            rule.onNodeWithText("Shut Down normally").assertHasClickAction()
            rule.onNodeWithText("Cancel").performClick()
        }
        rule.runOnIdle { a.cameras = emptyList() }
        rule.onNodeWithText("Capture").assertIsNotEnabled()
        rule.runOnIdle {
            a.online = false
            a.interactive = false
            a.status = "Reconnecting"
        }
        rule.onNodeWithText("Lock PC").assertIsNotEnabled()
        rule.onNodeWithText("Restart").assertIsNotEnabled()
        rule.onNodeWithText("Shut Down").assertIsNotEnabled()
    }
}
