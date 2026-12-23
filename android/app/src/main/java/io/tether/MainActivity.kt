package io.tether

import android.Manifest
import android.app.KeyguardManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.os.*
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*
import org.json.JSONObject

data class Lens(val id: String, val name: String)

class MainActivity : ComponentActivity() {
    val vault by lazy { Vault(this) }
    private val guard by lazy { getSystemService(KeyguardManager::class.java) }
    private var keys: Keys? = null
    private var connection: Link? = null
    private var left: Long? = null
    private var foreground = false
    private var lockJob: Job? = null
    private var generation = 0
    private var deadline = 0L
    private var connectionJob: Job? = null
    private var refresh = 0L
    private var delaySec = 1
    private var uptimeBase = 0L
    private var forceOp = ""
    private var powerAt = 0L
    private var powerUptime = 0L
    private var pendingForce = false
    private var bytes: ByteArray? = null
    var image by mutableStateOf<Bitmap?>(null)
    var paired by mutableStateOf(false)
    var scanning by mutableStateOf(false)
    var code by mutableStateOf("")
    var status by mutableStateOf("Locked")
    var note by mutableStateOf("")
    var last by mutableStateOf("")
    var online by mutableStateOf(false)
    var busy by mutableStateOf("")
    var uptime by mutableLongStateOf(0)
    var battery by mutableStateOf("")
    var allowed by mutableStateOf(false)
    var interactive by mutableStateOf(false)
    var cameras by mutableStateOf(listOf<Lens>())
    var selected by mutableStateOf("")
    var picker by mutableStateOf(false)
    var force by mutableStateOf("")
    var pendingPower by mutableStateOf(false)
    var active by mutableStateOf(false)

    private fun clock() = SystemClock.elapsedRealtime()

    private val screen =
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                lock()
            }
        }
    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) scanning = true
            else note = "Allow camera permission in Settings to scan the PC code."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        paired = vault.paired
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF))
        setContent { Remote(this) }
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        lockJob?.cancel()
        if (mustLock(clock(), left, guard.isDeviceLocked)) lock()
        left = null
        if (keys != null && connection == null) connect()
    }

    override fun onPause() {
        foreground = false
        pendingForce = false
        left = clock()
        lockJob =
            lifecycleScope.launch {
                delay(30000)
                if (!foreground) lock()
            }
        if (!paired) {
            keys = null
            code = ""
        }
        disconnect()
        closePhoto()
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(screen)
        lock()
        super.onDestroy()
    }

    private fun lock() {
        vault.cancel()
        keys = null
        active = false
        scanning = false
        pendingForce = false
        disconnect()
        closePhoto()
        code = ""
        note = ""
        status = "Locked"
    }

    fun forget() {
        lock()
        vault.clear()
        paired = false
        selected = ""
        forceOp = ""
        pendingPower = false
        last = ""
        note = "Pair a new phone in Tether on the PC."
    }

    fun unlock() {
        if (!guard.isDeviceSecure) {
            note = "Set a secure device lock first."
            return
        }
        note = ""
        if (!paired) {
            if (
                checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            )
                scanning = true
            else permission.launch(Manifest.permission.CAMERA)
            return
        }
        authorize(null)
    }

    private fun authorize(save: Keys?) {
        vault.authorize(save) { k ->
            if (k == null) {
                lock()
                note =
                    if (save == null)
                        "Unlock failed. If your device lock changed, forget and pair again."
                    else "Pairing was not saved. Pair again on the PC."
            } else {
                keys = k
                active = true
                paired = true
                code = ""
                if (foreground && !guard.isDeviceLocked) connect()
            }
        }
    }

    fun scanned(raw: String) {
        if (!scanning || !foreground) return
        scanning = false
        keys = runCatching { Keys.scan(raw) }.getOrNull()
        if (keys == null) {
            note = "Invalid Tether code. Scan again."
            return
        }
        note = "Connecting to your PC…"
        connect()
    }

    private fun disconnect() {
        generation++
        connection?.stop()
        connection = null
        if (busy.isNotEmpty() && busy != "scan" && busy != "status")
            note = "Connection ended • outcome unknown"
        busy = ""
        online = false
        allowed = false
        interactive = false
        picker = false
        cameras = emptyList()
        connectionJob?.cancel()
        connectionJob = null
        deadline = 0
        force = ""
    }

    private fun failed(reason: String) {
        disconnect()
        status = reason
        pendingForce = false
        if (!paired) {
            keys = null
            code = ""
            note = "$reason. Start a new pairing on the PC."
        } else if (reason != "Pair again on PC") {
            val wait = delaySec * 1000L
            connectionJob =
                lifecycleScope.launch {
                    delay(wait)
                    if (foreground && !guard.isDeviceLocked) connect() else lock()
                }
            delaySec = (delaySec * 2).coerceAtMost(20)
        } else lock().also { note = reason }
    }

    private fun connect() {
        val k = keys ?: return
        disconnect()
        status = if (delaySec == 1) "Connecting" else "Reconnecting"
        val g = generation
        deadline = clock() + 15000
        val link =
            Link(
                k,
                { obj, photo ->
                    mainExecutor.execute {
                        if (g == generation && foreground)
                            runCatching { receive(obj, photo) }
                                .onFailure { failed("Invalid PC response") }
                    }
                },
                { reason -> mainExecutor.execute { if (g == generation) failed(reason) } },
            )
        connection = link
        connectionJob =
            lifecycleScope.launch {
                while (isActive && foreground && g == generation) {
                    delay(500)
                    if (foreground && g == generation) tick()
                }
            }
        runCatching { link.start() }.onFailure { failed("Connection failed") }
    }

    private fun tick() {
        val t = clock()
        if (guard.isDeviceLocked) {
            lock()
            return
        }
        if (deadline != 0L && t >= deadline) {
            failed("Connection timed out")
            return
        }
        if (!online || connection == null) return
        uptime = (t - uptimeBase) / 1000
        pendingPower = forceOp != "" && t - powerAt < 180000
        force = if (pendingPower && t - powerAt >= 30000) forceOp else ""
        if (busy == "" && t >= refresh) send(if (picker) "scan" else "status")
    }

    fun send(op: String, lens: String = selected) {
        if (!online || busy != "" || !foreground || guard.isDeviceLocked) return
        if (pendingPower && op in listOf("restart", "shutdown")) return
        if (
            op in listOf("capture", "select") &&
                (!allowed || !interactive || cameras.none { it.id == lens })
        )
            return
        if (op == "capture") closePhoto()
        if (op == "capture" || op == "lock")
            window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
        busy = op
        deadline = clock() + if (op == "capture") 22000 else 10000
        if (!listOf("scan", "status").contains(op)) note = ""
        if (connection?.command(op, if (op == "capture" || op == "select") lens else "") != true)
            failed("Connection lost")
    }

    fun confirmForce() {
        if (force == "" || busy != "") return
        val action = force
        disconnect()
        keys = null
        active = false
        vault.authorize { k ->
            if (k != null && action == forceOp && clock() - powerAt in 30000..179999) {
                keys = k
                active = true
                pendingForce = true
                if (foreground) connect()
            } else lock()
        }
    }

    private fun receive(o: JSONObject, photo: ByteArray?) {
        val op = busy
        busy = ""
        deadline = 0
        delaySec = 1
        last = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        refresh = clock() + if (picker) 5000 else 20000
        when {
            o.has("verify") && !paired -> {
                note = ""
                code = o.getString("code").uppercase()
                deadline = clock() + 120000
            }
            o.has("paired") && !paired -> {
                val k = keys!!.copy(auth = o.getString("paired"))
                Keys.scan(k.encode())
                keys = null
                disconnect()
                code = ""
                authorize(k)
            }
            o.has("uptime") && paired -> {
                uptime = o.getLong("uptime")
                uptimeBase = clock() - uptime * 1000
                interactive = o.optBoolean("interactive")
                battery =
                    buildList {
                            if (o.has("battery")) add(o.getInt("battery").toString() + "%")
                            if (o.optBoolean("charging")) add("Charging")
                            else if (o.optBoolean("plugged")) add("Plugged in")
                        }
                        .joinToString(" · ")
                online = true
                status = "Online"
                allowed = o.optBoolean("camera") && interactive
                if (!allowed) {
                    picker = false
                    cameras = emptyList()
                }
                if (uptime + 5 < powerUptime) {
                    powerUptime = 0
                    forceOp = ""
                    note = "PC online with a new uptime"
                }
                if (pendingForce) {
                    pendingForce = false
                    if (forceOp != "" && clock() - powerAt in 30000..179999)
                        send("force-" + forceOp)
                } else if (allowed) send("scan")
            }
            o.has("devices") -> {
                val list = o.getJSONArray("devices")
                cameras =
                    List(list.length()) { i ->
                        val v = list.getJSONObject(i)
                        Lens(v.getString("id"), v.getString("name"))
                    }
                selected =
                    o.optString("selected").ifEmpty {
                        selected.ifEmpty { cameras.firstOrNull()?.id.orEmpty() }
                    }
            }
            op == "select" && o.has("selected") -> {
                val saved = o.getString("selected")
                require(cameras.any { it.id == saved })
                selected = saved
            }
            photo != null && op == "capture" -> {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(photo, 0, photo.size, opts)
                if (!validImage(opts.outWidth, opts.outHeight, opts.outMimeType)) {
                    note = "Invalid photo"
                    return
                }
                image = BitmapFactory.decodeByteArray(photo, 0, photo.size)
                if (image == null) note = "Invalid photo" else bytes = photo
            }
            else -> {
                if (op == "scan" || op == "select") {
                    cameras = emptyList()
                    picker = false
                }
                if (
                    op in listOf("restart", "shutdown") &&
                        (o.optBoolean("accepted") || o.optBoolean("blocked"))
                ) {
                    powerAt = clock()
                    powerUptime = uptime
                    forceOp = op
                    pendingPower = true
                }
                if (op.startsWith("force-")) {
                    forceOp = ""
                    force = ""
                    pendingPower = false
                }
                note =
                    if (o.optBoolean("accepted")) "Windows accepted $op • completion unconfirmed"
                    else o.optString("error", "Request failed")
            }
        }
    }

    fun closePhoto() {
        bytes = null
        image = null
    }

    fun save() {
        if (note == "Saved to gallery") return
        val data = bytes ?: return
        val uri = runCatching {
            val values =
                ContentValues().apply {
                    put(
                        MediaStore.Images.Media.DISPLAY_NAME,
                        "Tether-${System.currentTimeMillis()}.jpg",
                    )
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            val dest =
                checkNotNull(
                    contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                )
            try {
                checkNotNull(contentResolver.openOutputStream(dest)).use { it.write(data) }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                check(contentResolver.update(dest, values, null, null) == 1)
            } catch (e: Exception) {
                contentResolver.delete(dest, null, null)
                throw e
            }
        }
        note = if (uri.isSuccess) "Saved to gallery" else "Save failed"
    }
}
