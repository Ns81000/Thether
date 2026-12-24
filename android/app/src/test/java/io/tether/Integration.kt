package io.tether

import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class IntegrationTest {
    @Test
    fun qr() {
        val valid =
            Keys(
                "wss://tether-" + "a".repeat(24) + ".me.workers.dev",
                "a".repeat(64),
                "b".repeat(64),
                "c".repeat(64),
            )
        assertEquals(valid, Keys.scan(valid.encode()))
        for (host in
            listOf(
                "http://example.com",
                "wss://a.workers.dev",
                "wss://tether-" + "a".repeat(24) + ".me.workers.dev@evil.test",
            )) assertTrue(runCatching { Keys.scan(valid.copy(host = host).encode()) }.isFailure)
    }

    @Test
    fun roundtrip() {
        val path = System.getenv("QR_FILE")
        assumeTrue(path != null)
        val fields = File(requireNotNull(path)).readText().split('|')
        val invitation = Keys(fields[1], fields[2], fields[3], fields[4])
        val camera = "a".repeat(64)
        val missing = "b".repeat(64)
        val queue = LinkedBlockingQueue<org.json.JSONObject>()
        fun take() = requireNotNull(queue.poll(8, TimeUnit.SECONDS))
        fun open(keys: Keys): Pair<Link, org.json.JSONObject> {
            repeat(20) {
                val link =
                    Link(
                        keys,
                        { obj, b ->
                            if (b != null)
                                obj.put("synthetic", b.size == 65000 && b.all { it == 5.toByte() })
                            queue.add(obj)
                        },
                        { queue.add(org.json.JSONObject().put("disconnected", it)) },
                    )
                link.start()
                val first = take()
                if (first.optString("disconnected") != "Phone already connected")
                    return link to first
                Thread.sleep(100)
            }
            error("Relay did not release previous phone")
        }
        val (initial, verify) = open(invitation)
        val paired =
            try {
                val rotated = invitation.copy(auth = take().getString("paired"))
                assertNotEquals(rotated.auth, invitation.auth)
                assertEquals(
                    File(requireNotNull(System.getenv("CODE_FILE"))).readText(),
                    verify.getString("code"),
                )
                assertEquals(0, take().getInt("captures"))
                assertTrue(initial.command("select", camera))
                assertEquals(camera, take().getString("selected"))
                assertTrue(initial.command("select", missing))
                assertTrue(take().has("error"))
                rotated
            } finally {
                initial.stop()
            }
        val (reconnected, status) = open(paired)
        try {
            assertEquals(0, status.getInt("captures"))
            assertTrue(reconnected.command("scan"))
            assertEquals(camera, take().getString("selected"))
            assertTrue(reconnected.command("status", "Pixel 8"))
            assertTrue(take().has("uptime"))
            assertTrue(reconnected.command("touch", args("begin").put("seq", 60).toString()))
            assertTrue(take().has("error"))
            assertTrue(reconnected.command("pulse", args("read").put("seq", 61).toString()))
            val m = take()
            assertEquals(61, m.getInt("seq"))
            assertEquals(15, m.getInt("cpu"))
            assertTrue(
                reconnected.command(
                    "files",
                    args("write").put("data", "a".repeat(56000)).put("seq", 62).toString(),
                )
            )
            assertEquals(56000, take().getInt("size"))
            assertTrue(reconnected.command("lock"))
            assertTrue(take().getBoolean("accepted"))
            assertTrue(reconnected.command("capture", missing))
            assertEquals("busy", take().getString("error"))
            assertTrue(reconnected.command("capture", camera))
            assertTrue(take().getBoolean("synthetic"))
            assertTrue(reconnected.command("restart"))
            assertTrue(take().has("error"))
        } finally {
            reconnected.stop()
        }
        val (again, after) = open(paired)
        assertEquals(1, after.getInt("captures"))
        assertTrue(again.command("prepare-restart"))
        val ticket = take().getString("confirm")
        again.stop()
        val (fresh, current) = open(paired)
        assertTrue(current.has("uptime"))
        assertTrue(fresh.command("force-restart", ticket))
        assertTrue(take().getBoolean("accepted"))
        assertTrue(fresh.command("force-restart", ticket))
        assertTrue(take().has("error"))
        fresh.stop()
        // The original invitation must fail even with a valid relay credential.
        // The simulator independently asserts the reason before exiting.
        val (_, rejected) = open(invitation)
        assertTrue(rejected.has("disconnected"))
    }
}
