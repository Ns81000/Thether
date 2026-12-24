package io.tether

import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

internal fun args(kind: String) = JSONObject().put("kind", kind)

internal data class Item(val name: String, val folder: Boolean, val bytes: Long)

internal class Workspace(private val a: MainActivity) {
    var v4 by mutableStateOf(false)
    var screens by mutableStateOf(listOf("Home"))
    var awake by mutableStateOf(false)
    var guardEnabled by mutableStateOf(false)
    var guardError by mutableStateOf(false)
    var failures by mutableStateOf(emptyList<Long>())
    var touchPrompt by mutableStateOf(false)
    var entry by mutableStateOf(false)
    var path by mutableStateOf(emptyList<String>())
    var items by mutableStateOf(emptyList<Item>())
    var cursor by mutableIntStateOf(0)
    var more by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var transfer by mutableStateOf("")
    var bytes by mutableLongStateOf(0L)
    var length by mutableLongStateOf(-1L)
    var speed by mutableLongStateOf(0L)
    var info by mutableStateOf("")
    private var seq = 0L
    private val pending = mutableMapOf<Long, CompletableDeferred<JSONObject>>()
    private var job: Job? = null
    private var browse: Job? = null
    private var grant = 0L
    private var nextWindow = 0L
    private var generation = 0
    private var awaitingPicker = false

    fun status(o: JSONObject) {
        v4 = o.optInt("protocol") >= 4
        screens = buildList {
            add("Home")
            if (o.optBoolean("files")) add("Files")
            if (o.optBoolean("pulse")) add("Pulse")
            if (o.optBoolean("touch")) add("Touch")
        }
        if ("Files" !in screens) clearDrop()
        awake = o.optBoolean("awake")
        guardEnabled = o.optBoolean("guardian")
        guardError = o.optBoolean("guardianError")
        failures =
            if (guardEnabled)
                o.optJSONArray("failures")
                    ?.let { list -> List(list.length().coerceAtMost(8)) { list.getLong(it) } }
                    .orEmpty()
            else emptyList()
    }

    fun reset() {
        generation++
        awaitingPicker = false
        clearDrop()
        status(JSONObject())
    }

    private fun clearDrop() {
        entry = false
        grant = 0
        path = emptyList()
        items = emptyList()
        more = false
        job?.cancel()
        browse?.cancel()
        info = ""
        loading = false
    }

    fun offline() {
        val copy = pending.values.toList()
        pending.clear()
        copy.forEach { it.completeExceptionally(IOException("Disconnected")) }
        touchPrompt = false
    }

    fun deliver(o: JSONObject) {
        pending.remove(o.getLong("seq"))?.complete(o)
    }

    // Responses are matched independently of the camera and power state machines.
    suspend fun request(op: String, body: JSONObject = JSONObject()): JSONObject =
        withContext(Dispatchers.Main.immediate) {
            val n = ++seq
            val answer = CompletableDeferred<JSONObject>()
            pending[n] = answer
            try {
                if (!a.feature(op, body.put("seq", n))) throw IOException("Not connected")
                val result =
                    withTimeout(
                        if (op == "touch" && body.optString("kind") == "begin") 18000L else 10000L
                    ) {
                        answer.await()
                    }
                check(result.getString("feature") == op)
                if (result.has("error")) throw IllegalStateException(result.getString("error"))
                result
            } finally {
                pending.remove(n)
            }
        }

    fun chooseUpload() {
        if (job?.isActive == true) return
        awaitingPicker = true
        a.selectFile.launch(arrayOf("*/*"))
    }

    fun chosen(uri: Uri?) {
        if (!awaitingPicker) return
        awaitingPicker = false
        if (uri?.scheme == "content" && a.active && "Files" in screens) authenticate { send(uri) }
    }

    fun authenticate(ok: () -> Unit) {
        val epoch = generation
        a.vault.authorize(null) { k ->
            if (epoch != generation || k == null || !a.matches(k) || "Files" !in screens) {
                info = "Unlock to use Files"
                return@authorize
            }
            grant = SystemClock.elapsedRealtime() + 180000
            entry = true
            ok()
        }
    }

    fun leaveFiles() {
        browse?.cancel()
        entry = false
        items = emptyList()
        path = emptyList()
        more = false
        if (transfer.isEmpty()) grant = 0
    }

    private suspend fun rpc(body: JSONObject, replay: Boolean = true): JSONObject {
        val until = SystemClock.elapsedRealtime() + 60000
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!a.active || "Files" !in screens || SystemClock.elapsedRealtime() >= until)
                throw IOException("Connection ended")
            if (!a.online) {
                if (!replay) throw IOException("Disconnected")
                delay(350)
                continue
            }
            try {
                return request("files", body)
            } catch (e: IOException) {
                if (!replay) throw e
                delay(500)
            } catch (e: TimeoutCancellationException) {
                if (!replay) throw e
            }
        }
    }

    fun list(parts: List<String>, start: Int = 0) {
        if (!entry || loading) return
        if (SystemClock.elapsedRealtime() >= grant) {
            leaveFiles()
            info = "Unlock to continue"
            return
        }
        browse =
            a.lifecycleScope.launch {
                loading = true
                info = ""
                try {
                    val r = rpc(args("list").put("path", JSONArray(parts)).put("skip", start))
                    val list = r.getJSONArray("entries")
                    items =
                        List(list.length()) { i ->
                                val e = list.getJSONObject(i)
                                Item(e.getString("name"), e.getBoolean("dir"), e.getLong("size"))
                            }
                            .sortedWith(
                                compareByDescending<Item> { it.folder }
                                    .thenBy { it.name.lowercase() }
                            )
                    path = parts
                    cursor = r.optInt("next")
                    more = r.optBoolean("more")
                } catch (e: Exception) {
                    if (isActive) info = "Folder unavailable. Open it again."
                } finally {
                    loading = false
                }
            }
    }

    private fun run(name: String, work: suspend () -> String) {
        if (job?.isActive == true) return
        job =
            a.lifecycleScope.launch {
                transfer = name
                bytes = 0
                speed = 0
                length = -1
                info = ""
                try {
                    info = withContext(Dispatchers.IO) { work() }
                } catch (e: Exception) {
                    info =
                        if (!isActive) ""
                        else if (
                            e is IllegalStateException &&
                                e.message?.startsWith("Name already") == true
                        )
                            e.message.orEmpty()
                        else "Transfer interrupted. Check both devices before retrying."
                } finally {
                    transfer = ""
                }
            }
    }

    fun cancel() {
        job?.cancel()
    }

    // Leave room on the same encrypted relay for status, gestures and acknowledgements.
    private suspend fun pace() {
        val t = SystemClock.elapsedRealtime()
        if (t < nextWindow) delay(nextWindow - t)
        nextWindow = SystemClock.elapsedRealtime() + 55
    }

    private inner class Progress {
        val start = SystemClock.elapsedRealtime()
        var last = start

        fun set(n: Long) {
            val t = SystemClock.elapsedRealtime()
            if (t - last > 125 || n == length) {
                last = t
                bytes = n
                speed = n * 1000 / (t - start).coerceAtLeast(1)
            }
        }
    }

    private val resolver
        get() = a.contentResolver

    private fun send(uri: Uri) =
        run("Sending to PC") {
            var name = "Upload"
            resolver
                .query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )
                ?.use {
                    if (it.moveToFirst()) {
                        name = it.getString(0) ?: "Upload"
                        if (!it.isNull(1)) length = it.getLong(1)
                    }
                }
            transfer = name
            val token = rpc(args("begin").put("name", name)).getString("token")
            var offset = 0L
            val digest = MessageDigest.getInstance("SHA-256")
            val progress = Progress()
            try {
                resolver.openInputStream(uri)!!.use { stream ->
                    val buf = ByteArray(BLOCK)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val batch = mutableListOf<JSONObject>()
                        repeat(WINDOW) {
                            val n = stream.read(buf)
                            if (n > 0) {
                                digest.update(buf, 0, n)
                                batch +=
                                    args("write")
                                        .put("token", token)
                                        .put("offset", offset)
                                        .put(
                                            "data",
                                            Base64.encodeToString(
                                                buf,
                                                0,
                                                n,
                                                Base64.URL_SAFE or Base64.NO_WRAP,
                                            ),
                                        )
                                offset += n
                            }
                        }
                        if (batch.isEmpty()) break
                        // Retry the whole bounded window in order. The PC acknowledges duplicate
                        // offsets.
                        pace()
                        val deadline = SystemClock.elapsedRealtime() + 60000
                        var acknowledged = false
                        for (attempt in 0..3) {
                            try {
                                while (!a.online && SystemClock.elapsedRealtime() < deadline) {
                                    delay(350)
                                }
                                withContext(Dispatchers.Main.immediate) {
                                    val replies =
                                        batch.map { part ->
                                            async { rpc(part, false) }
                                        }
                                    check(replies.awaitAll().last().getLong("next") == offset)
                                }
                                acknowledged = true
                                break
                            } catch (e: TimeoutCancellationException) {
                                currentCoroutineContext().ensureActive()
                            } catch (e: IOException) {
                                delay(550)
                            }
                        }
                        check(acknowledged)
                        progress.set(offset)
                    }
                }
                check(length < 0 || length == offset)
                check(
                    rpc(
                            args("finish")
                                .put("token", token)
                                .put("offset", offset)
                                .put("digest", digest.digest().toHexString()),
                            false,
                        )
                        .getBoolean("saved")
                )
                "Saved on PC"
            } catch (e: Exception) {
                if (a.online)
                    a.lifecycleScope.launch {
                        runCatching { request("files", args("abort").put("token", token)) }
                    }
                throw e
            }
        }

    fun download(item: Item) {
        if (!entry || SystemClock.elapsedRealtime() >= grant) {
            leaveFiles()
            info = "Unlock to continue"
            return
        }
        val parts = path + item.name
        run(item.name) {
            val values =
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, item.name)
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/Tether",
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
            val out =
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Storage unavailable")
            var offset = 0L
            var rev: String? = null
            val progress = Progress()
            try {
                resolver.openOutputStream(out, "w")!!.buffered().use { file ->
                    do {
                        pace()
                        val count =
                            if (rev == null) 1
                            else
                                minOf(WINDOW.toLong(), (length - offset + BLOCK - 1) / BLOCK)
                                    .toInt()
                        coroutineScope {
                            val partsRead =
                                List(count) { idx ->
                                    val pos = offset + idx * BLOCK
                                    async {
                                        rpc(
                                            args("read")
                                                .put("path", JSONArray(parts))
                                                .put("offset", pos)
                                                .put("revision", rev)
                                        )
                                    }
                                }
                            for (part in partsRead) {
                                val r = part.await()
                                if (rev == null) {
                                    rev = r.getString("revision")
                                    length = r.getLong("total")
                                }
                                check(
                                    rev == r.getString("revision") && offset == r.getLong("offset")
                                )
                                val data = Base64.decode(r.getString("data"), Base64.NO_WRAP)
                                check(data.size.toLong() == minOf(BLOCK.toLong(), length - offset))
                                check(
                                    MessageDigest.getInstance("SHA-256")
                                        .digest(data)
                                        .toHexString() == r.getString("sha")
                                )
                                file.write(data)
                                offset += data.size
                                progress.set(offset)
                            }
                        }
                    } while (offset < length)
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                check(resolver.update(out, values, null, null) == 1)
                "Saved in Downloads / Tether"
            } catch (e: Exception) {
                resolver.delete(out, null, null)
                throw e
            }
        }
    }

    companion object {
        const val BLOCK = 42000
        const val WINDOW = 6
    }
}
