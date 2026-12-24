package io.tether

import android.Manifest
import android.app.KeyguardManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.net.ConnectivityManager
import android.net.Network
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
    internal val tools = Workspace(this)
    internal val selectFile =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { tools.chosen(it) }

    internal fun matches(k: Keys) = k == keys && active && !guard.isDeviceLocked

    internal fun feature(op: String, data: JSONObject): Boolean {
        if (!foreground || !online || !active || guard.isDeviceLocked) return false
        return connection?.command(op, data.toString()) == true
    }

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
    private var syncDeadline = 0L
    private var scanDeadline = 0L
    var finding by mutableStateOf(false)
        private set

    private var nextScan = 0L
    private var powerAt = 0L
    private var powerUptime = 0L
    private var prepared: Approval? = null
    private var supportsForce = false
    private var reportModel = false
    var pcName by mutableStateOf("My PC")

    private data class Approval(val op: String, val ticket: String, val until: Long)

    private var lastNetwork: Network? = null
    private val networks =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainExecutor.execute {
                    val changed = lastNetwork != null && lastNetwork != network
                    lastNetwork = network
                    if (
                        foreground &&
                            active &&
                            keys != null &&
                            !guard.isDeviceLocked &&
                            (changed || connection == null)
                    ) {
                        if (prepared != null) note = "Network changed. Confirmation cancelled."
                        prepared = null
                        connect()
                    }
                }
            }
        }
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
    var pcLocked by mutableStateOf(false)
    var cameraConsent by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var pendingPower by mutableStateOf(false)
    var active by mutableStateOf(false)

    // UI events contain no credentials, camera data or action arguments.
    data class Signal(
        val op: String = "",
        val reply: Boolean = false,
        val failed: Boolean = false,
        val serial: Int = 0,
    )

    var activitySignal by mutableStateOf(Signal())
        private set

    private fun signal(op: String, reply: Boolean = false, failed: Boolean = false) {
        activitySignal = Signal(op, reply, failed, activitySignal.serial + 1)
    }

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
        runCatching {
            getSystemService(ConnectivityManager::class.java)
                .registerDefaultNetworkCallback(networks)
        }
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
        prepared = null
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
        runCatching {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networks)
        }
        unregisterReceiver(screen)
        lock()
        super.onDestroy()
    }

    private fun lock() {
        tools.reset()
        vault.cancel()
        keys = null
        active = false
        scanning = false
        prepared = null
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
        powerAt = 0
        powerUptime = 0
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
        activitySignal = Signal()
        generation++
        connection?.stop()
        connection = null
        if (busy.startsWith("prepare-")) note = "Confirmation cancelled"
        else if (busy.isNotEmpty() && busy != "status") note = "Connection ended • outcome unknown"
        busy = ""
        online = false
        tools.offline()
        allowed = false
        interactive = false
        picker = false
        cameras = emptyList()
        connectionJob?.cancel()
        connectionJob = null
        deadline = 0
        syncDeadline = 0L
        scanDeadline = 0L
        finding = false
        refreshing = false
        pcLocked = false
        cameraConsent = false
        supportsForce = false
        reportModel = false
        pcName = "My PC"
    }

    private fun failed(reason: String) {
        disconnect()
        status = reason
        // A newly authenticated socket can race the relay closing the old one.
        // Only retry this handshake. The ticket is removed before sending any action.
        if (
            prepared != null && (reason != "Phone already connected" || clock() >= prepared!!.until)
        ) {
            prepared = null
            note = "Confirmation cancelled. No power request sent."
        }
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
            delaySec = (delaySec * 2).coerceAtMost(if (reason == "Relay limit reached") 60 else 6)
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
        if (
            (deadline != 0L && t >= deadline) ||
                (syncDeadline != 0L && t >= syncDeadline) ||
                (finding && t >= scanDeadline)
        ) {
            failed("Connection timed out")
            return
        }
        if (!online || connection == null) return
        uptime = (t - uptimeBase) / 1000
        pendingPower = powerAt != 0L && t - powerAt < 15000
        if (!tools.touchPrompt && busy.isEmpty() && syncDeadline == 0L && !finding) {
            if (t >= refresh) poll()
            else if (allowed && t >= nextScan && image == null) send("scan")
        }
    }

    // Periodic status is read-only. It must never reset a hold or acknowledge an action.
    private fun poll() {
        if (syncDeadline != 0L || !online || busy.isNotEmpty() || !foreground) return
        if (refreshing) signal("status")
        syncDeadline = clock() + 8000
        // Send the model once per session, inside the existing encrypted status
        // request. Never read a serial number or the user's Android account.
        val label =
            if (reportModel)
                android.os.Build.MODEL.orEmpty()
                    .filter {
                        it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in " ._-+()"
                    }
                    .take(64)
                    .trim()
            else ""
        reportModel = false
        if (connection?.command("status", label) != true) failed("Connection lost")
    }

    fun refreshNow() {
        if (!foreground || guard.isDeviceLocked || keys == null || busy.isNotEmpty()) return
        if (!online) {
            prepared = null
            delaySec = 1
            connect()
        } else {
            refreshing = true
            nextScan = 0
            poll()
        }
    }

    fun requestPower(action: String, force: Boolean) {
        if (action !in listOf("restart", "shutdown") || pendingPower) return
        if (force && !supportsForce) {
            note = "Update Tether on Windows to use forced power actions."
            return
        }
        send(if (force) "prepare-$action" else action)
    }

    fun send(op: String, lens: String = selected) {
        if (!online || busy != "" || !foreground || guard.isDeviceLocked) return
        if (pendingPower && (op.endsWith("restart") || op.endsWith("shutdown"))) return
        if (op == "lock" && !interactive) return
        if (
            op in listOf("capture", "select") &&
                (!allowed || !interactive || cameras.none { it.id == lens })
        )
            return
        if (op == "capture") closePhoto()
        if (op == "scan") {
            if (finding || !allowed) return
            finding = true
            scanDeadline = clock() + 10000
            if (connection?.command(op) != true) failed("Connection lost")
            return
        }
        if (finding && (op == "select" || op == "capture")) return
        signal(op)
        busy = op
        deadline = clock() + if (op == "capture") 22000 else 10000
        note = ""
        val arg = if (op == "capture" || op == "select" || op.startsWith("force-")) lens else ""
        if (connection?.command(op, arg) != true) failed("Connection lost")
    }

    private fun authenticatePower(action: String, ticket: String) {
        require(ticket.matches(Regex("[0-9a-f]{64}")))
        val until = clock() + 55000
        disconnect()
        keys = null
        active = false
        vault.authorize { k ->
            if (k == null || clock() >= until) {
                lock()
                note = "Power request cancelled"
            } else {
                keys = k
                active = true
                prepared = Approval(action, ticket, until)
                if (foreground && !guard.isDeviceLocked) connect()
            }
        }
    }

    internal fun receive(o: JSONObject, photo: ByteArray?) {
        if (o.has("feature") && o.has("seq")) {
            tools.deliver(o)
            return
        }
        val isStatus = o.has("uptime") && paired
        // The PC replies in order. A read can be ahead of an action on the wire.
        // Its reply must not clear the action or consume its deadline.
        val scanReply = finding && !isStatus
        val op = if (scanReply) "scan" else busy
        if (isStatus && (refreshing || !online)) signal("status", true)
        else if (!isStatus && op.isNotEmpty() && !scanReply) signal(op, true, o.has("error"))
        if (scanReply) finding = false else if (!isStatus) busy = ""
        if (!scanReply && (!isStatus || op.isEmpty())) deadline = 0
        delaySec = 1
        last = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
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
            op.startsWith("prepare-") && o.has("confirm") ->
                authenticatePower(op.removePrefix("prepare-"), o.getString("confirm"))
            isStatus -> {
                refreshing = false
                syncDeadline = 0
                tools.status(o)
                refresh = clock() + 4000
                uptime = o.getLong("uptime")
                uptimeBase = clock() - uptime * 1000
                if (!online) reportModel = o.optInt("protocol") >= 3
                pcName =
                    o.optString("computer")
                        .take(63)
                        .filter {
                            !it.isISOControl() && Character.getType(it) != Character.FORMAT.toInt()
                        }
                        .trim()
                        .ifEmpty { "My PC" }
                supportsForce = o.optInt("protocol") >= 2
                pcLocked = o.optBoolean("locked")
                interactive = o.optBoolean("interactive") && !pcLocked
                cameraConsent = o.optBoolean("camera")
                battery =
                    buildList {
                            if (o.has("battery")) add(o.getInt("battery").toString() + "%")
                            if (o.optBoolean("charging")) add("Charging")
                            else if (o.optBoolean("plugged")) add("Plugged in")
                        }
                        .joinToString(" · ")
                online = true
                status = "Online"
                val wasAllowed = allowed
                allowed = cameraConsent && interactive
                if (!allowed) {
                    picker = false
                    cameras = emptyList()
                }
                pendingPower = powerAt != 0L && clock() - powerAt < 15000
                if (uptime + 5 < powerUptime) {
                    powerAt = 0
                    pendingPower = false
                    powerUptime = 0
                    note = "PC back online with a new uptime"
                }
                val approval = prepared
                prepared = null
                if (approval != null) {
                    if (clock() < approval.until && supportsForce && !pendingPower)
                        send("force-" + approval.op, approval.ticket)
                    else note = "Confirmation expired"
                } else if (allowed && !wasAllowed) nextScan = 0
            }
            o.has("devices") && op == "scan" -> {
                nextScan = clock() + if (picker) 4000 else 30000
                if (!allowed) return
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
                note = "Camera selected"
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
                    nextScan = clock() + 10000
                    if (busy.isNotEmpty()) return
                }
                if (op == "lock" || op == "capture") refresh = 0
                if (!o.optBoolean("accepted")) {
                    note = o.optString("error", "Request failed")
                } else if (op == "lock") {
                    pcLocked = o.optBoolean("locked")
                    if (pcLocked) {
                        interactive = false
                        allowed = false
                        cameras = emptyList()
                    }
                    note = if (pcLocked) "PC locked" else "Lock request accepted"
                } else if (op.endsWith("restart") || op.endsWith("shutdown")) {
                    powerAt = clock()
                    powerUptime = uptime
                    pendingPower = true
                    note =
                        if (op.endsWith("restart")) "Windows accepted the restart"
                        else "Windows accepted shutdown"
                    refresh = clock() + 1000
                }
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
