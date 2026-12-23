package io.tether

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

private val light =
    lightColorScheme(
        primary = Color(0xff174FDB),
        onPrimary = Color.White,
        background = Color(0xffF4F7FF),
        surface = Color.White,
        onSurface = Color(0xff102448),
        onSurfaceVariant = Color(0xff485D80),
        secondaryContainer = Color(0xffDCE8FF),
        error = Color(0xffA42F29),
        errorContainer = Color(0xffFFE5DF),
    )
private val dark =
    darkColorScheme(
        primary = Color(0xffA9CAFF),
        onPrimary = Color(0xff10265B),
        background = Color(0xff0C1630),
        surface = Color(0xff182746),
        onSurface = Color(0xffF0F6FF),
        onSurfaceVariant = Color(0xffB6C7E9),
        secondaryContainer = Color(0xff233D6D),
        error = Color(0xffFFB4AA),
        errorContainer = Color(0xff542E2A),
    )
private val colors
    @Composable get() = MaterialTheme.colorScheme
private val round = RoundedCornerShape(20.dp)
private val full = Modifier.fillMaxWidth()
private val row = full.heightIn(min = 58.dp)

@Composable
private fun Detail(s: String) =
    Text(s, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Section(s: String) =
    Text(
        s,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        modifier = Modifier.padding(top = 6.dp),
    )

@Composable
private fun Symbol(kind: String, tint: Color) {
    Canvas(Modifier.size(24.dp)) {
        val pen = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
        val u = size.width / 24
        fun point(x: Int, y: Int) = Offset(x * u, y * u)
        fun line(x: Int, y: Int, a: Int, b: Int) =
            drawLine(tint, point(x, y), point(a, b), pen.width, StrokeCap.Round)
        when (kind) {
            "Lock" -> {
                drawRoundRect(tint, point(4, 10), Size(16 * u, 11 * u), CornerRadius(2 * u), pen)
                drawArc(tint, 180f, 180f, false, point(8, 3), Size(8 * u, 8 * u), style = pen)
                line(8, 7, 8, 10)
                line(16, 7, 16, 10)
                line(12, 15, 12, 16)
            }
            "Capture" -> {
                drawArc(tint, 180f, 90f, false, point(2, 6), Size(6 * u, 6 * u), style = pen)
                line(5, 6, 7, 6)
                line(7, 6, 9, 3)
                line(9, 3, 15, 3)
                line(15, 3, 17, 6)
                line(17, 6, 19, 6)
                drawArc(tint, 270f, 90f, false, point(16, 6), Size(6 * u, 6 * u), style = pen)
                line(22, 9, 22, 17)
                drawArc(tint, 0f, 90f, false, point(16, 14), Size(6 * u, 6 * u), style = pen)
                line(19, 20, 5, 20)
                drawArc(tint, 90f, 90f, false, point(2, 14), Size(6 * u, 6 * u), style = pen)
                line(2, 17, 2, 9)
                drawCircle(tint, 4 * u, point(12, 13), style = pen)
            }
            "Restart" -> {
                // At 225 degrees the arc meets (6, 6) tangent to the arrow shaft.
                val radius = 6f * kotlin.math.sqrt(2f) * u
                val origin = point(12, 12) - Offset(radius, radius)
                drawArc(tint, 225f, 303f, false, origin, Size(radius * 2, radius * 2), style = pen)
                line(6, 6, 3, 9)
                line(3, 4, 3, 9)
                line(3, 9, 8, 9)
            }
            "Dropdown" -> {
                line(7, 10, 12, 15)
                line(12, 15, 17, 10)
            }
            else -> {
                drawArc(tint, -52f, 284f, false, point(4, 5), Size(16 * u, 16 * u), style = pen)
                line(12, 2, 12, 11)
            }
        }
    }
}

@Composable
internal fun Power(
    label: String,
    enabled: Boolean,
    normal: (() -> Unit)? = null,
    send: () -> Unit,
) {
    val view = LocalView.current
    val progress = remember { mutableFloatStateOf(0f) }
    val tint = if (label == "Restart") colors.primary else colors.error
    var confirm by remember(enabled) { mutableStateOf(false) }
    Box(
        row.clip(round)
            .background(colors.surface)
            .alpha(if (enabled) 1f else .52f)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!enabled) disabled()
                onClick("Confirm $label") {
                    if (enabled) confirm = true
                    enabled
                }
            }
            .pointerInput(enabled) {
                if (enabled)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val start = android.os.SystemClock.uptimeMillis()
                        var complete = false
                        try {
                            while (true) {
                                val event = withTimeoutOrNull(16L) { awaitPointerEvent() }
                                if (event != null) {
                                    val change = event.changes.singleOrNull() ?: break
                                    if (
                                        change.id != down.id ||
                                            !change.pressed ||
                                            change.isConsumed ||
                                            change.position.x !in 0f..size.width.toFloat() ||
                                            change.position.y !in 0f..size.height.toFloat()
                                    )
                                        break
                                    change.consume()
                                }
                                progress.floatValue =
                                    ((android.os.SystemClock.uptimeMillis() - start) / 2000f)
                                        .coerceAtMost(1f)
                                if (progress.floatValue >= 1f) {
                                    complete = true
                                    break
                                }
                            }
                            if (complete) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                confirm = true
                            }
                        } finally {
                            progress.floatValue = 0f
                        }
                    }
            }
    ) {
        val fill = if (label == "Restart") colors.secondaryContainer else colors.errorContainer
        Canvas(Modifier.matchParentSize()) {
            drawRect(fill, size = Size(size.width * progress.floatValue, size.height))
        }
        Column(
            full.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Symbol(label, tint)
            Text(label, color = colors.onSurface, fontWeight = FontWeight.SemiBold)
            Detail("Hold 2s")
        }
    }
    if (confirm) {
        val action = if (label == "Restart") "restart" else "shutdown"
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Force $action?") },
            text = {
                Column {
                    Text(
                        "Windows will close apps immediately. Anyone signed in could lose unsaved work. Authenticate again to continue."
                    )
                    if (normal != null)
                        TextButton(
                            onClick = {
                                confirm = false
                                normal()
                            }
                        ) {
                            Text("$label normally")
                        }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirm = false
                        send()
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError,
                        ),
                ) {
                    Text(if (normal == null) "Confirm" else "Force $action")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MainActivity.Lake(night: Boolean, forget: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val pulse = remember { Animatable(0f) }
    var taps by remember { mutableIntStateOf(0) }
    val view = LocalView.current
    val locked = pcLocked || (paired && !active)
    val shade by animateFloatAsState(if (locked) .78f else if (active && !online) .48f else 0f)
    val ink = if (night) Color.White else colors.onSurface
    LaunchedEffect(taps, online, pcLocked) {
        if (taps > 0 || online) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(830))
        }
    }
    Box(full.aspectRatio(800f / 560)) {
        Image(
            painterResource(if (night) R.drawable.dusk else R.drawable.dawn),
            null,
            Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
        )
        Canvas(Modifier.matchParentSize()) {
            val u = size.width / 800
            drawRoundRect(
                Color(0xff07163b).copy(alpha = shade),
                Offset(267 * u, 201 * u),
                Size(266 * u, 143 * u),
                CornerRadius(10 * u),
            )
            if (pulse.value > 0f)
                drawCircle(
                    Color.White.copy(alpha = .58f * pulse.value),
                    u * (75 + 246 * (1 - pulse.value)),
                    Offset(400 * u, 277 * u),
                    style = Stroke(5 * u),
                )
        }
        if (locked) Box(Modifier.align(Alignment.Center)) { Symbol("Lock", Color.White) }
        if (active)
            Box(
                Modifier.align(Alignment.Center)
                    .fillMaxWidth(.5f)
                    .fillMaxHeight(.44f)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = "Refresh PC status",
                    ) {
                        if (busy.isEmpty()) {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            taps++
                            refreshNow()
                        }
                    }
                    .semantics { contentDescription = "Refresh PC" }
            )
        Row(
            full.statusBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.mark),
                null,
                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)),
            )
            Text(
                "Tether",
                Modifier.padding(start = 10.dp).weight(1f),
                color = ink,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                letterSpacing = (-.7).sp,
            )
            if (paired)
                Box {
                    IconButton(
                        onClick = { menu = true },
                        modifier =
                            Modifier.background(colors.surface.copy(alpha = .78f), CircleShape)
                                .semantics { contentDescription = "PC options" },
                    ) {
                        Canvas(Modifier.size(24.dp)) {
                            for (i in -1..1) drawCircle(
                                ink,
                                2.dp.toPx(),
                                center + Offset(i * 7.dp.toPx(), 0f),
                            )
                        }
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (active)
                            DropdownMenuItem(
                                text = { Text("Refresh status") },
                                onClick = {
                                    menu = false
                                    refreshNow()
                                },
                            )
                        DropdownMenuItem(
                            text = { Text("Forget PC", color = colors.error) },
                            onClick = {
                                menu = false
                                forget()
                            },
                        )
                    }
                }
        }
    }
}

@Composable
private fun Metric(title: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Detail(title)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.35).sp)
    }
}

@Composable
private fun MainActivity.Dashboard() {
    val ready = online && busy.isEmpty()
    Row(full, verticalAlignment = Alignment.CenterVertically) {
        Text(
            "My PC",
            Modifier.weight(1f),
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp,
        )
        val live = online && !pcLocked
        val green =
            if (colors.background.luminance() > .5f) Color(0xff007355) else Color(0xff79EAC4)
        val hue = if (live) green else colors.primary
        Row(
            Modifier.widthIn(
                    max =
                        androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp *
                            .52f
                )
                .clip(CircleShape)
                .background(hue.copy(alpha = .10f))
                .clickable(enabled = busy.isEmpty(), onClickLabel = "Refresh") { refreshNow() }
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(hue, CircleShape))
            Text(
                if (refreshing) "Refreshing" else if (pcLocked) "Locked" else status,
                Modifier.padding(start = 7.dp),
                color = hue,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    val d = uptime / 86400
    Row(
        full.background(colors.surface, round).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Metric(
                "Uptime",
                if (!online) "—"
                else (if (d > 0) "${d}d " else "") + "${uptime/3600%24}h ${uptime/60%60}m",
            )
        }
        Box(Modifier.width(1.dp).height(32.dp).background(colors.secondaryContainer))
        Box(Modifier.weight(1.3f).padding(start = 18.dp)) {
            if (!online) Metric("Last contact", last.ifEmpty { "—" })
            else if (battery.isNotEmpty()) Metric("Power", battery)
            else
                Metric(
                    "Session",
                    when {
                        pcLocked -> "Locked"
                        interactive -> "Active"
                        else -> "Unavailable"
                    },
                )
        }
    }
    Button(
        onClick = { send("lock") },
        enabled = ready && interactive,
        modifier = row,
        shape = round,
    ) {
        Symbol("Lock", LocalContentColor.current)
        Spacer(Modifier.width(10.dp))
        Text(
            if (pcLocked) "PC locked" else if (busy == "lock") "Locking…" else "Lock PC",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (online && !interactive && !pcLocked)
        Detail("Sign in as the PC owner to use Lock and Camera.")
    Section("Camera")
    val camera = cameras.find { it.id == selected }
    val hint =
        when {
            !online -> "Unavailable"
            !interactive -> "Unlock PC"
            !allowed -> "Allow photos on PC"
            camera != null -> camera.name
            finding -> "Finding cameras…"
            selected != "" -> "Camera missing"
            else -> "Find camera"
        }
    Row(
        full,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = {
                picker = true
                send("scan")
            },
            enabled = ready && !finding && allowed && interactive,
            modifier = Modifier.weight(1.35f).heightIn(min = 58.dp),
            shape = round,
            contentPadding = PaddingValues(12.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.surface,
                    contentColor = colors.onSurface,
                ),
        ) {
            Text(
                hint,
                Modifier.weight(1f),
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Symbol("Dropdown", LocalContentColor.current)
        }
        Button(
            onClick = { send("capture") },
            enabled = ready && !finding && allowed && interactive && camera != null,
            modifier = Modifier.weight(1f).heightIn(min = 58.dp),
            shape = round,
            contentPadding = PaddingValues(7.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.primary,
                ),
        ) {
            if (androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.25f) {
                Symbol("Capture", LocalContentColor.current)
                Spacer(Modifier.width(7.dp))
            }
            Text(if (busy == "capture") "Taking…" else "Capture", fontSize = 14.sp)
        }
    }
    Section("Power")
    Row(full, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) {
            Power("Restart", ready && !pendingPower, { requestPower("restart", false) }) {
                requestPower("restart", true)
            }
        }
        Box(Modifier.weight(1f)) {
            Power("Shut Down", ready && !pendingPower, { requestPower("shutdown", false) }) {
                requestPower("shutdown", true)
            }
        }
    }
}

@Composable
private fun Confirm(title: String, body: String, cancel: () -> Unit, yes: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = yes) { Text("Confirm", color = colors.error) } },
        dismissButton = { TextButton(onClick = cancel) { Text("Cancel") } },
    )
}

@Composable
fun Remote(a: MainActivity, night: Boolean = isSystemInDarkTheme()) =
    with(a) {
        MaterialTheme(colorScheme = if (night) dark else light) {
            var forget by remember { mutableStateOf(false) }
            LaunchedEffect(note) {
                if (
                    note == "PC locked" ||
                        note == "Camera selected" ||
                        note.startsWith("Windows accepted") ||
                        note == "Lock request accepted" ||
                        note.startsWith("PC back online")
                ) {
                    delay(5000)
                    note = ""
                }
            }
            BackHandler(image != null || scanning || picker) {
                closePhoto()
                scanning = false
                picker = false
            }
            Surface(
                Modifier.fillMaxSize(),
                color = colors.background,
                contentColor = colors.onSurface,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        Modifier.widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                            )
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                    ) {
                        if (!scanning && image == null && code.isEmpty())
                            Lake(night) { forget = true }
                        else Spacer(Modifier.statusBarsPadding().height(24.dp))
                        Column(
                            full
                                .offset(y = (-18).dp)
                                .background(
                                    colors.background,
                                    RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                )
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (busy.isNotEmpty()) LinearProgressIndicator(modifier = full)
                            AnimatedVisibility(note != "") {
                                Text(
                                    note,
                                    full
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                        .background(colors.surface, round)
                                        .padding(16.dp),
                                )
                            }
                            when {
                                scanning -> {
                                    Section("Scan the PC code")
                                    Scanner(a)
                                    TextButton(onClick = { scanning = false }) { Text("Cancel") }
                                }
                                code != "" -> {
                                    Section("Compare on both devices")
                                    Text(
                                        code.chunked(4).joinToString(" "),
                                        fontSize = 32.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Detail(
                                        "Only confirm on the PC if the codes match. Keep this screen open."
                                    )
                                    OutlinedButton(onClick = { forget() }, modifier = row) {
                                        Text("Cancel pairing")
                                    }
                                }
                                !active -> {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        if (paired) "Remote locked" else "Pair your PC",
                                        fontSize = 32.sp,
                                        lineHeight = 38.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Detail(
                                        if (paired)
                                            "Use biometrics or your screen lock to continue."
                                        else
                                            "Open Tether on Windows and choose Pair new phone. Your PC will display a code for two minutes."
                                    )
                                    Button(onClick = { unlock() }, modifier = row, shape = round) {
                                        Text(if (paired) "Unlock" else "Scan QR code")
                                    }
                                }
                                image != null -> {
                                    Section("Still photo")
                                    Image(
                                        image!!.asImageBitmap(),
                                        "Photo from selected camera",
                                        full.clip(round),
                                    )
                                    Button(
                                        onClick = { save() },
                                        enabled = note != "Saved to gallery",
                                        modifier = row,
                                    ) {
                                        Text("Save to gallery")
                                    }
                                    Row(full, horizontalArrangement = Arrangement.SpaceEvenly) {
                                        TextButton(
                                            onClick = { send("capture") },
                                            enabled =
                                                online &&
                                                    allowed &&
                                                    interactive &&
                                                    busy == "" &&
                                                    cameras.any { it.id == selected },
                                        ) {
                                            Text("Retake")
                                        }
                                        TextButton(onClick = { closePhoto() }) { Text("Close") }
                                    }
                                }
                                else -> Dashboard()
                            }
                        }
                    }
                }
            }
            if (picker)
                AlertDialog(
                    onDismissRequest = { picker = false },
                    title = { Text("Choose camera") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            if (cameras.isEmpty())
                                Text(if (finding) "Scanning…" else "No cameras available")
                            cameras.forEach { lens ->
                                TextButton(
                                    onClick = {
                                        send("select", lens.id)
                                        picker = false
                                    },
                                    enabled =
                                        online &&
                                            allowed &&
                                            interactive &&
                                            !finding &&
                                            busy.isEmpty(),
                                    modifier = full,
                                ) {
                                    Text(lens.name + " · " + lens.id.take(4))
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { picker = false }) { Text("Close") } },
                )
            if (forget)
                Confirm(
                    "Forget this PC?",
                    "Remove local pairing. Also unpair on Windows to revoke this phone.",
                    { forget = false },
                ) {
                    forget = false
                    a.forget()
                }
        }
    }
