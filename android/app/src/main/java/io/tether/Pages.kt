package io.tether

import android.graphics.Bitmap
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.lifecycleScope
import java.nio.ByteBuffer
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONObject

private val ink
    @Composable get() = MaterialTheme.colorScheme
private val wide = Modifier.fillMaxWidth()
private val shape = RoundedCornerShape(14.dp)

@Composable private fun Hint(s: String) = Text(s, color = ink.onSurfaceVariant, fontSize = 14.sp)

@Composable
private fun Title(s: String) =
    Text(s, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)

@Composable
private fun Panel(body: @Composable ColumnScope.() -> Unit) {
    Surface(
        wide,
        shape = shape,
        color = ink.surface,
        border = BorderStroke(1.dp, ink.onSurface.copy(.13f)),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            content = body,
        )
    }
}

@Composable
private fun Sheet(body: @Composable ColumnScope.() -> Unit) {
    Column(
        wide.padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
        content = body,
    )
}

internal fun amount(n: Long): String {
    if (n < 0) return "—"
    var value = n.toDouble()
    var i = 0
    while (value >= 1024 && i < 4) {
        value /= 1024
        i++
    }
    return String.format(
        Locale.US,
        if (i == 0) "%.0f %s" else "%.1f %s",
        value,
        listOf("B", "KiB", "MiB", "GiB", "TiB")[i],
    )
}

@Composable
internal fun MainActivity.QuickTools() {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    fun change(op: String) {
        if (pending) return
        pending = true
        scope.launch {
            try {
                tools.request(op)
                if (op == "display-off")
                    note = "Display power-off requested. Local input can wake it."
                else {
                    delay(1100)
                    refreshNow()
                }
            } catch (e: Exception) {
                if (isActive) note = "Could not confirm. Check the PC."
            } finally {
                pending = false
            }
        }
    }
    Row(
        wide.padding(top = 8.dp).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Action(
            if (tools.awake) "Never sleep · On" else "Never sleep",
            { change(if (tools.awake) "awake-off" else "awake-on") },
            online && !pending,
            tools.awake,
            Modifier.weight(1f).fillMaxHeight().heightIn(min = 50.dp),
        )
        Action(
            "Display off",
            { change("display-off") },
            online && interactive && !pending,
            false,
            Modifier.weight(1f).fillMaxHeight().heightIn(min = 50.dp),
        )
    }
    if (tools.guardEnabled) {
        val t = tools.failures.firstOrNull() ?: 0L
        var expanded by remember { mutableStateOf(false) }
        if (expanded && online)
            AlertDialog(
                onDismissRequest = { expanded = false },
                title = { Text("Guardian") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Hint(
                            "Latest failed local sign-ins or unlocks recorded by Windows. No photos or passwords."
                        )
                        for (stamp in tools.failures) Text(
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM)
                                .format(Date(stamp * 1000))
                        )
                    }
                },
                confirmButton = { TextButton({ expanded = false }) { Text("Close") } },
            )
        Text(
            when {
                tools.guardError -> "Guardian unavailable · Check Windows auditing"
                t > 0 ->
                    "Guardian · Failed sign-in " +
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(t * 1000))
                else -> "Guardian · Watching for failed sign-ins"
            },
            Modifier.clickable(enabled = online) { expanded = true }.padding(top = 12.dp),
            color = if (t > 0 || tools.guardError) ink.error else ink.onSurfaceVariant,
            fontSize = 13.sp,
        )
    }
}

@Composable
internal fun MainActivity.Pages(height: Dp, scroll: ScrollState) {
    val pages = tools.screens
    if (pages.size == 1) {
        Dashboard(height)
        return
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val activePage = pages.getOrNull(pager.settledPage)
    var controlling by remember { mutableStateOf(false) }
    LaunchedEffect(activePage) {
        scroll.scrollTo(0)
        if (activePage != "Files") tools.leaveFiles()
        if (activePage != "Touch") controlling = false
    }
    BackHandler(pager.currentPage != 0) { scope.launch { pager.animateScrollToPage(0) } }
    Row(wide.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        pages.forEachIndexed { i, s ->
            val selected = pager.currentPage == i
            TextButton(
                { scope.launch { pager.animateScrollToPage(i) } },
                Modifier.weight(1f),
                contentPadding = PaddingValues(1.dp),
                shape = shape,
                colors =
                    ButtonDefaults.textButtonColors(
                        containerColor =
                            if (selected) ink.secondaryContainer else Color.Transparent,
                        contentColor = if (selected) ink.primary else ink.onSurfaceVariant,
                    ),
            ) {
                Text(s, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
    HorizontalPager(
        pager,
        modifier = wide,
        userScrollEnabled = !controlling,
        verticalAlignment = Alignment.Top,
        key = { pages[it] },
    ) { idx ->
        val name = pages[idx]
        when (name) {
            "Home" -> Column(wide) { Dashboard(height - 48.dp) }
            "Files" -> Files()
            "Pulse" -> Pulse(activePage == name && online)
            "Touch" -> Touch(activePage == name && online && interactive) { controlling = it }
        }
    }
}

@Composable
private fun MainActivity.Files() =
    with(tools) {
        Sheet {
            Title("Tether Drop")
            Hint(
                if (!online) "Waiting for your PC…"
                else "Encrypted · Only shared folders are visible"
            )
            if (transfer.isNotEmpty()) {
                Panel {
                    Text(transfer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (length > 0)
                        LinearProgressIndicator(
                            progress = { (bytes.toFloat() / length).coerceIn(0f, 1f) },
                            modifier = wide,
                        )
                    else LinearProgressIndicator(wide)
                    Hint(amount(bytes) + " of " + amount(length) + "   ·   " + amount(speed) + "/s")
                    TextButton({ cancel() }) { Text("Cancel transfer") }
                }
            } else {
                Row(wide, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action(
                        "Browse PC",
                        { authenticate { list(emptyList()) } },
                        online && !loading,
                        true,
                        Modifier.weight(1f).height(54.dp),
                    )
                    Action(
                        "Send file",
                        { chooseUpload() },
                        online && !loading,
                        false,
                        Modifier.weight(1f).height(54.dp),
                    )
                }
            }
            if (info.isNotEmpty()) Hint(info)
            if (entry) {
                Row(wide, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (listOf("Shared") + path).joinToString(" / "),
                        Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (path.isNotEmpty())
                        TextButton({ list(path.dropLast(1)) }, enabled = !loading) { Text("Up") }
                    TextButton({ leaveFiles() }) { Text("Close") }
                }
                if (loading) LinearProgressIndicator(wide)
                if (items.isEmpty() && !loading) Hint("No visible files")
                for (item in items) {
                    Row(
                        wide
                            .clickable(enabled = online && !loading && transfer.isEmpty()) {
                                if (item.folder) list(path + item.name) else download(item)
                            }
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (!item.folder) Hint(amount(item.bytes))
                        }
                        Text(
                            if (item.folder) "Open ›" else "Download",
                            color = ink.primary,
                            fontSize = 14.sp,
                        )
                    }
                    HorizontalDivider(color = ink.onSurface.copy(.1f))
                }
                if (more) Action("Next files", { list(path, cursor) }, !loading)
                if (cursor > items.size) TextButton({ list(path) }) { Text("First page") }
            } else if (transfer.isEmpty()) {
                Panel {
                    Text("Private by default", fontWeight = FontWeight.SemiBold)
                    Hint(
                        "Unlock to browse. Incoming files go to your selected PC folder. Existing files stay untouched."
                    )
                }
            }
        }
    }

@Composable
private fun MainActivity.Pulse(live: Boolean) {
    var history by remember { mutableStateOf(emptyList<JSONObject>()) }
    var message by remember { mutableStateOf("Taking a reading…") }
    LaunchedEffect(live) {
        if (live) {
            while (isActive) {
                try {
                    val r = tools.request("pulse")
                    history = (history + r).takeLast(24)
                    message = "Live   ·   Last 60 seconds"
                } catch (e: Exception) {
                    if (isActive) message = "Reading unavailable · Retrying"
                }
                delay(2500)
            }
        } else {
            history = emptyList()
            message = "Waiting for connection"
        }
    }
    val r = history.lastOrNull() ?: JSONObject()
    Sheet {
        Title("Pulse")
        Hint(message)
        Row(wide, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (k in listOf("cpu", "gpu")) {
                val color = ink.primary
                Column(
                    Modifier.weight(1f)
                        .background(ink.secondaryContainer.copy(.42f), shape)
                        .padding(14.dp)
                ) {
                    Hint(if (k == "cpu") "CPU" else "GPU process peak")
                    Text(
                        if (r.has(k)) r.optString(k) + "%" else "—",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 29.sp,
                    )
                    val series = history.map { it.optInt(k, -1) }
                    Canvas(wide.height(54.dp)) {
                        for (i in series.indices) {
                            if (series[i] < 0) continue
                            fun point(n: Int) =
                                Offset(
                                    3 + (size.width - 6) * (23 - series.lastIndex + n) / 23f,
                                    3 + (size.height - 6) * (1 - series[n] / 100f),
                                )
                            if (i > 0 && series[i - 1] >= 0)
                                drawLine(
                                    color,
                                    point(i - 1),
                                    point(i),
                                    2.dp.toPx(),
                                    StrokeCap.Round,
                                )
                            if (i == series.lastIndex) drawCircle(color, 2.dp.toPx(), point(i))
                        }
                    }
                }
            }
        }
        Panel {
            if (r.has("memory")) {
                Text("Memory   " + amount(r.optLong("memory")) + " / " + amount(r.optLong("total")))
                LinearProgressIndicator(
                    progress = {
                        r.optLong("memory").toFloat() / r.optLong("total").coerceAtLeast(1)
                    },
                    modifier = wide,
                )
            }
            Hint(
                "Network   ↓ " +
                    amount(r.optLong("rx", -1)) +
                    "/s    ↑ " +
                    amount(r.optLong("tx", -1)) +
                    "/s"
            )
            if (battery.isNotEmpty()) Hint("Battery   " + battery)
        }
        r.optJSONArray("drives")?.let { ds ->
            if (ds.length() > 0)
                Panel {
                    Text("Storage", fontWeight = FontWeight.SemiBold)
                    repeat(ds.length()) {
                        val d = ds.getJSONObject(it)
                        Hint(
                            d.getString("name") +
                                "   " +
                                amount(d.getLong("free")) +
                                " free of " +
                                amount(d.getLong("total"))
                        )
                    }
                }
        }
        r.optJSONArray("top")?.let { apps ->
            if (apps.length() > 0)
                Panel {
                    Text("Largest working sets", fontWeight = FontWeight.SemiBold)
                    repeat(apps.length()) {
                        val p = apps.getJSONObject(it)
                        Row(wide) {
                            Text(
                                p.getString("name"),
                                Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Hint(amount(p.getLong("bytes")))
                        }
                    }
                }
        }
    }
}

// Only coalesce adjacent motion. Never merge a click, drag boundary or text event.
internal class Movement {
    var x = 0f
    var y = 0f
    var wheel = 0f

    fun take(): JSONObject? {
        val dx = x.toInt()
        val dy = y.toInt()
        val scroll = wheel.toInt()
        if (dx != 0 || dy != 0) {
            x -= dx
            y -= dy
            return args("move").put("x", dx).put("y", dy)
        }
        if (scroll != 0) {
            wheel -= scroll
            return args("wheel").put("y", scroll)
        }
        return null
    }
}

@Composable
private fun MainActivity.Touch(available: Boolean, onSession: (Boolean) -> Unit) {
    var live by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    var keyboard by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var crop by remember { mutableStateOf<Bitmap?>(null) }
    val scope = rememberCoroutineScope()
    val movement = remember(live) { Movement() }
    var inflight by remember { mutableIntStateOf(0) }
    var sensitivity by remember { mutableFloatStateOf(1f) }
    val room = tools
    fun stop() {
        if (live && online)
            this@Touch.lifecycleScope.launch { runCatching { room.request("touch", args("stop")) } }
        live = false
        held = false
        crop = null
        keyboard = false
        text = ""
        onSession(false)
    }
    fun emit(body: JSONObject) {
        if (!live || !available) return
        if (inflight >= 12) {
            stop()
            message = "Connection too slow. Request control again."
            return
        }
        inflight++
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                room.request("touch", body)
            } catch (e: Exception) {
                if (isActive && live) {
                    message = "Touch stopped. Approve a new session on the PC."
                    stop()
                }
            } finally {
                inflight--
            }
        }
    }
    fun action(kind: String) {
        movement.take()?.let { emit(it) }
        emit(args(kind))
    }
    DisposableEffect(available) {
        onDispose {
            stop()
            room.touchPrompt = false
        }
    }
    LaunchedEffect(live) {
        if (!live) return@LaunchedEffect
        launch {
            while (isActive) {
                delay(1800)
                if (inflight < 5) emit(args("keep"))
            }
        }
        while (isActive) {
            delay(25)
            if (inflight < 5) movement.take()?.let { emit(it) }
        }
    }
    LaunchedEffect(held, live) {
        if (!held || !live) {
            crop = null
            return@LaunchedEffect
        }
        try {
            while (isActive) {
                val bytes = Base64.decode(room.request("peek").getString("crop"), Base64.NO_WRAP)
                require(bytes.size == 32000)
                crop =
                    Bitmap.createBitmap(160, 100, Bitmap.Config.RGB_565).apply {
                        copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
                    }
                delay(140)
            }
        } catch (e: Exception) {
            if (isActive) {
                held = false
                message = "Preview unavailable."
            }
        }
    }
    Sheet {
        Row(
            wide,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Title("Touch")
            if (live) TextButton({ stop() }) { Text("Stop") }
        }
        if (!live) {
            Hint(
                if (!available) "Unlock the PC to use Touch."
                else
                    "Approve on the PC to use the trackpad, keyboard and preview. Press Esc on the PC to stop."
            )
            Action(
                if (prompt) "Approve on Windows…" else "Request control",
                {
                    prompt = true
                    room.touchPrompt = true
                    scope.launch {
                        try {
                            val r = room.request("touch", args("begin"))
                            if (r.optBoolean("ready") && available) {
                                live = true
                                message = ""
                                onSession(true)
                            }
                        } catch (e: Exception) {
                            message = "Request declined or timed out."
                        } finally {
                            prompt = false
                            room.touchPrompt = false
                        }
                    }
                },
                available && !prompt,
                true,
            )
        } else {
            Hint("Tap to click · Two fingers to scroll · Hold to drag")
            val padColor = ink.primary
            Box(
                wide
                    .height(230.dp)
                    .background(ink.secondaryContainer.copy(.36f), shape)
                    .pointerInput(live, sensitivity) {
                        awaitEachGesture {
                            val first = awaitFirstDown(requireUnconsumed = false)
                            first.consume()
                            var moved = false
                            var drag = false
                            var multi = false
                            var offset = Offset.Zero
                            try {
                                while (true) {
                                    val event =
                                        withTimeoutOrNull(
                                            if (!moved && !multi && !drag) 430L else 15000L
                                        ) {
                                            awaitPointerEvent()
                                        }
                                    if (event == null) {
                                        if (!moved && !multi && !drag) {
                                            drag = true
                                            action("drag")
                                            continue
                                        }
                                        break
                                    }
                                    val fingers = event.changes.filter { it.pressed }
                                    if (fingers.isEmpty()) {
                                        if (!moved && !drag) action(if (multi) "right" else "left")
                                        break
                                    }
                                    if (fingers.size > 1) multi = true
                                    val delta = event.calculatePan()
                                    offset += delta
                                    if (offset.getDistance() > viewConfiguration.touchSlop * .6f)
                                        moved = true
                                    if (moved || drag) {
                                        if (multi) {
                                            if (fingers.size > 1) movement.wheel += delta.y * 1.3f
                                        } else {
                                            movement.x += delta.x * sensitivity
                                            movement.y += delta.y * sensitivity
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } finally {
                                if (drag) action("up")
                            }
                        }
                    }
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    for (i in 1..12) for (j in 1..7) drawCircle(
                        padColor.copy(.22f),
                        1.dp.toPx(),
                        Offset(i * size.width / 13, j * size.height / 8),
                    )
                }
                val pic = crop
                if (pic != null && held) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Image(pic.asImageBitmap(), "Area around PC cursor", Modifier.fillMaxHeight())
                        Canvas(Modifier.size(14.dp)) {
                            drawCircle(
                                Color.White,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(5f),
                            )
                            drawCircle(
                                Color.Black,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(2f),
                            )
                        }
                    }
                }
            }
            Row(wide, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("Left", { action("left") }, modifier = Modifier.weight(1f))
                Action("Right", { action("right") }, modifier = Modifier.weight(1f))
            }
            Row(wide, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("Keyboard", { keyboard = !keyboard }, modifier = Modifier.weight(1f))
                Box(
                    Modifier.weight(1f)
                        .height(50.dp)
                        .background(ink.secondaryContainer, shape)
                        .pointerInput(live) {
                            detectTapGestures(
                                onPress = {
                                    held = true
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        held = false
                                        crop = null
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Hold to peek", color = ink.primary)
                }
            }
            if (keyboard) {
                OutlinedTextField(
                    text,
                    { if (it.toByteArray().size <= 512 && !it.any(Char::isISOControl)) text = it },
                    wide,
                    singleLine = true,
                    label = { Text("Text for focused PC window") },
                )
                Action(
                    "Type on PC",
                    {
                        emit(args("text").put("text", text))
                        text = ""
                    },
                    text.isNotEmpty(),
                    true,
                )
            }
            Hint("Pointer speed")
            Slider(sensitivity, { sensitivity = it }, valueRange = .3f..2.2f)
        }
        if (message.isNotEmpty()) Hint(message)
    }
}
