package io.tether

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.*

private val light =
    lightColorScheme(
        primary = Color(0xff174FDB),
        onPrimary = Color.White,
        background = Color(0xffF4F0ED),
        surface = Color.White,
        onSurface = Color(0xff111E3D),
        onSurfaceVariant = Color(0xff485D80),
        secondaryContainer = Color(0xffDCE8FF),
        error = Color(0xffA42F29),
        errorContainer = Color(0xffFFE5DF),
    )
private val dark =
    darkColorScheme(
        primary = Color(0xffA9CAFF),
        onPrimary = Color(0xff10265B),
        background = Color(0xff10182C),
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
private fun Symbol(kind: String, tint: Color, side: Dp = 24.dp) {
    Canvas(Modifier.size(side)) {
        val pen = Stroke(size.width / 11, cap = StrokeCap.Round)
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
    val tint = if (label == "Restart") blue else red
    val focus = remember { MutableInteractionSource() }
    val focused by focus.collectIsFocusedAsState()
    var confirm by remember(enabled) { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth()
            .heightIn(max = 235.dp)
            .alpha(if (enabled) 1f else .58f)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!enabled) disabled()
                onClick("Confirm $label") {
                    if (enabled) confirm = true
                    enabled
                }
            }
            .onKeyEvent {
                if (
                    enabled &&
                        it.nativeKeyEvent.keyCode in
                            listOf(
                                android.view.KeyEvent.KEYCODE_ENTER,
                                android.view.KeyEvent.KEYCODE_SPACE,
                                android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                            )
                ) {
                    if (it.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP) confirm = true
                    true
                } else false
            }
            .focusable(enabled, focus)
            .then(if (focused) Modifier.border(2.dp, colors.primary, round) else Modifier)
            .pointerInput(enabled) {
                if (enabled)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val start = android.os.SystemClock.uptimeMillis()
                        var complete = false
                        var notch = 0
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
                                val step = (progress.floatValue * 4).toInt()
                                if (step > notch && step < 4) {
                                    notch = step
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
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
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                Part(R.drawable.dial, Modifier.matchParentSize())
                Canvas(Modifier.matchParentSize()) {
                    val p = progress.floatValue
                    val u = size.width / 164
                    val r = 56 * u
                    val pivot = Offset(center.x, 78 * u)
                    if (p > 0)
                        drawArc(
                            tint,
                            160f,
                            220 * p,
                            false,
                            pivot - Offset(r, r),
                            Size(2 * r, 2 * r),
                            style = Stroke(4 * u, cap = StrokeCap.Round),
                        )
                    val a = Math.toRadians(160 + 220.0 * p)
                    val pos =
                        pivot +
                            Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * r
                    drawCircle(tint, 6 * u, pos)
                    drawCircle(Color.White, 2.8f * u, pos)
                }
                Box(
                    Modifier.graphicsLayer {
                        rotationZ = if (label == "Restart") progress.floatValue * 120 else 0f
                        scaleX = 1 - .13f * progress.floatValue
                        scaleY = scaleX
                    }
                ) {
                    Symbol(label, tint, 33.dp)
                }
            }
            Text(
                label,
                maxLines = 1,
                fontSize = 16.sp,
                color = colors.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    if (confirm) {
        val action = if (label == "Restart") "restart" else "shutdown"
        Tray("Force $action?", { confirm = false }) {
            Text(
                "Windows will close apps immediately. Anyone signed in could lose unsaved work. Authenticate again to continue."
            )
            Cap(
                if (normal == null) "Confirm" else "Force $action",
                {
                    confirm = false
                    send()
                },
                danger = true,
            )
            if (normal != null)
                Cap(
                    "$label normally",
                    {
                        confirm = false
                        normal()
                    },
                )
            Cap("Cancel", { confirm = false })
        }
    }
}

@Composable
private fun Tray(title: String, dismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colors.background,
            contentColor = colors.onSurface,
        ) {
            Column(
                full.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    title,
                    Modifier.padding(bottom = 6.dp),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                body()
            }
        }
    }
}

private val ink = Color(0xff111e3d)
private val mint = Color(0xff14d89f)
private val red = Color(0xffcd3228)
private val blue = Color(0xff154ee0)
private val nightFilter =
    ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                .54f,
                0f,
                0f,
                0f,
                0f,
                0f,
                .60f,
                0f,
                0f,
                5f,
                0f,
                0f,
                .68f,
                0f,
                14f,
                0f,
                0f,
                0f,
                1f,
                0f,
            )
        )
    )
private val nightMode
    @Composable get() = colors.background.luminance() < .45f

@Composable
private fun Part(id: Int, modifier: Modifier, muted: Boolean = false) {
    Image(
        painterResource(id),
        null,
        modifier,
        contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
        colorFilter =
            if (muted) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(.12f) })
            else if (nightMode && id == R.drawable.circuit) nightFilter else null,
    )
}

@Composable
private fun Lamp(lit: Boolean, modifier: Modifier = Modifier, hue: Color = mint) {
    val tint by animateColorAsState(if (lit) hue else Color(0xff9a9694))
    Canvas(modifier.size(24.dp)) {
        val r = size.minDimension / 4
        if (lit)
            drawCircle(
                Brush.radialGradient(listOf(tint.copy(alpha = .8f), Color.Transparent)),
                r * 2,
            )
        drawCircle(Color(0xff605d62), r)
        drawCircle(tint, .85f * r)
        drawCircle(Color.White.copy(alpha = .8f), r * .36f, center - Offset(r * .2f, r * .2f))
    }
}

// A real button with an independently sprung keycap. Keeping hit testing on
// the stationary base lets the user slide away to cancel.
@Composable
private fun Key(
    modifier: Modifier,
    enabled: Boolean = true,
    click: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    var tapped by remember { mutableStateOf(false) }
    LaunchedEffect(tapped) {
        if (tapped) {
            delay(85)
            tapped = false
        }
    }
    val down = pressed || tapped
    val depth by
        animateFloatAsState(if (down) 1f else 0f, if (down) tween(55) else spring(.54f, 620f))
    val view = LocalView.current
    Box(
        modifier
            .then(if (focused) Modifier.border(2.dp, colors.primary, round) else Modifier)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                tapped = true
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                click()
            }
    ) {
        Box(
            Modifier.matchParentSize().graphicsLayer {
                translationY = 4.dp.toPx() * depth
                scaleX = 1f - depth * .032f
                scaleY = 1f - depth * .06f
                alpha = if (enabled) 1f else .62f
            },
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

@Composable
private fun Cap(
    label: String,
    click: () -> Unit,
    enabled: Boolean = true,
    primary: Boolean = false,
    modifier: Modifier = full.height(70.dp),
    danger: Boolean = false,
) {
    Key(modifier, enabled, click) {
        Part(
            if (primary) R.drawable.lock_key else R.drawable.ivory,
            Modifier.matchParentSize(),
            !enabled,
        )
        BasicText(
            label,
            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 7.dp),
            style =
                TextStyle(
                    color = if (primary) Color.White else if (danger) red else ink,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                ),
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(11.sp, 17.sp),
        )
    }
}

@Composable
private fun MainActivity.Bar(forget: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        full.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painterResource(R.drawable.mark),
            null,
            Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)),
        )
        Text(
            "Tether",
            Modifier.padding(start = 10.dp).weight(1f),
            fontWeight = FontWeight.Bold,
            fontSize = 25.sp,
            letterSpacing = (-.9).sp,
        )
        if (paired)
            Box {
                Key(
                    Modifier.size(55.dp, 50.dp).semantics { contentDescription = "PC options" },
                    click = { menu = true },
                ) {
                    Part(R.drawable.ivory, Modifier.matchParentSize())
                    Canvas(Modifier.size(24.dp).offset(y = (-3).dp)) {
                        for (i in -1..1) drawCircle(
                            ink,
                            2.dp.toPx(),
                            center + Offset(i * 7.dp.toPx(), 0f),
                        )
                    }
                }
                if (menu)
                    Tray("PC options", { menu = false }) {
                        if (active)
                            Cap(
                                "Refresh status",
                                {
                                    menu = false
                                    refreshNow()
                                },
                                enabled = busy.isEmpty(),
                            )
                        Cap(
                            "Forget PC",
                            {
                                menu = false
                                forget()
                            },
                            danger = true,
                        )
                        Cap("Cancel", { menu = false })
                    }
            }
    }
    HorizontalDivider(color = colors.onSurface.copy(alpha = .17f))
    HorizontalDivider(color = Color.White.copy(alpha = .35f))
}

@Composable
private fun Metric(value: String, title: String, modifier: Modifier) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(
            value,
            style =
                TextStyle(
                    color = ink,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    letterSpacing = (-.5).sp,
                ),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(10.sp, 22.sp),
        )
        BasicText(
            title,
            style = TextStyle(color = ink, textAlign = TextAlign.Center),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(9.sp, 15.sp),
        )
    }
}

private val track =
    Path().apply {
        moveTo(47f, 40f)
        lineTo(47f, 92f)
        quadraticTo(47f, 116f, 75f, 116f)
        lineTo(305f, 116f)
        quadraticTo(357f, 116f, 357f, 166f)
        lineTo(357f, 276f)
        quadraticTo(357f, 307f, 317f, 307f)
        lineTo(80f, 307f)
        quadraticTo(32f, 307f, 32f, 353f)
        lineTo(32f, 403f)
        quadraticTo(32f, 431f, 67f, 431f)
        lineTo(307f, 431f)
        quadraticTo(358f, 431f, 358f, 474f)
        lineTo(358f, 561f)
        quadraticTo(358f, 603f, 312f, 603f)
        lineTo(77f, 603f)
        quadraticTo(32f, 603f, 32f, 560f)
        lineTo(32f, 495f)
        quadraticTo(32f, 460f, 61f, 460f)
    }

// No idle animation. Draw only while sending or receiving a real message.
@Composable
private fun MainActivity.Cord(modifier: Modifier) {
    val travel = remember { Animatable(1f) }
    val measure = remember { PathMeasure().apply { setPath(track, false) } }
    val signal = activitySignal
    val limit =
        when (signal.op) {
            "lock" -> .28f
            "select",
            "scan" -> .48f
            "capture" -> .65f
            "status" -> .21f
            else -> if (signal.op.endsWith("shutdown")) .78f else .97f
        }
    LaunchedEffect(signal) {
        if (signal.serial != 0 && online && !signal.failed) {
            travel.snapTo(0f)
            travel.animateTo(1f, tween((310 + limit * 370).toInt(), easing = LinearEasing))
        }
    }
    Box(modifier) {
        Part(R.drawable.circuit, Modifier.matchParentSize(), !online)
        Canvas(Modifier.matchParentSize()) {
            if (travel.value >= 1f || !online) return@Canvas
            val f = if (signal.reply) travel.value else 1 - travel.value
            val p = measure.getPosition(f * limit * measure.length)
            val xy = Offset(size.width * p.x / 390, size.height * p.y / 628)
            val halo = if (signal.reply) mint else Color(0xff89eaff)
            drawCircle(
                Brush.radialGradient(listOf(halo, Color.Transparent), xy, 17.dp.toPx()),
                17.dp.toPx(),
                xy,
            )
            drawCircle(Color.White, 4.3.dp.toPx(), xy)
        }
    }
}

@Composable
private fun MainActivity.Dashboard(available: Dp) {
    val ready = online && busy.isEmpty()
    val statusText =
        when {
            refreshing -> "Refreshing"
            pcLocked -> "Locked"
            else -> status
        }
    Row(
        full.padding(start = 22.dp, end = 14.dp).heightIn(min = 63.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("My PC", fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.weight(1f)
                .heightIn(min = 48.dp)
                .clip(round)
                .clickable(enabled = busy.isEmpty(), onClickLabel = "Refresh PC status") {
                    refreshNow()
                }
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Lamp(online, hue = if (pcLocked) Color(0xffffab28) else mint)
            Text(
                statusText,
                Modifier.padding(end = 5.dp),
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
            )
        }
    }
    val font = LocalDensity.current.fontScale
    BoxWithConstraints(full) {
        val u = maxWidth / 390
        val v =
            (available - 130.dp).coerceIn(u * 590, u * 704) / 628 * (if (font > 1.2f) 1.17f else 1f)
        fun slot(x: Int, y: Int, w: Int, h: Int) = Modifier.offset(u * x, v * y).size(u * w, v * h)
        Box(Modifier.fillMaxWidth().height(v * 628)) {
            Cord(Modifier.matchParentSize())
            Key(
                slot(79, 4, 294, 98).semantics {
                    onClick(label = "Refresh PC status", action = null)
                },
                enabled = busy.isEmpty(),
                click = { refreshNow() },
            ) {
                Part(R.drawable.readout, Modifier.matchParentSize())
                val d = uptime / 86400
                val time = (if (d > 0) "${d}d " else "") + "${uptime/3600%24}h ${uptime/60%60}m"
                Row(Modifier.fillMaxSize().padding(horizontal = u * 12, vertical = v * 11)) {
                    Metric(
                        if (online) time else "—",
                        "Uptime",
                        Modifier.weight(1f).fillMaxHeight().padding(horizontal = 5.dp),
                    )
                    val pieces = battery.split(" · ")
                    val value =
                        when {
                            !online -> last.ifBlank { "—" }
                            battery.isNotBlank() -> pieces.first()
                            pcLocked -> "Locked"
                            interactive -> "Active"
                            else -> "Unavailable"
                        }
                    val title =
                        when {
                            !online -> "Last contact"
                            battery.isEmpty() -> "Session"
                            pieces.size > 1 -> pieces.last()
                            else -> "Power"
                        }
                    Metric(
                        value,
                        title,
                        Modifier.weight(1.05f).fillMaxHeight().padding(horizontal = 5.dp),
                    )
                }
            }
            val lockEnabled = ready && interactive && !pcLocked
            Key(slot(43, 121, 304, 184), lockEnabled, { send("lock") }) {
                Part(
                    R.drawable.lock_key,
                    Modifier.matchParentSize(),
                    !lockEnabled && busy != "lock",
                )
                Column(
                    Modifier.offset(y = -v * 12),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Symbol("Lock", Color.White, u * 49)
                    Spacer(Modifier.height(v * 7))
                    Text(
                        if (pcLocked) "PC locked"
                        else if (busy == "lock") "Locking…" else "Lock PC",
                        fontSize = if (font > 1.3f) 23.sp else 29.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = (-.7).sp,
                    )
                }
            }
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
            val canPick = ready && allowed && interactive
            Key(
                slot(41, 323, 201, 101),
                canPick,
                {
                    picker = true
                    send("scan")
                },
            ) {
                Part(R.drawable.ivory, Modifier.matchParentSize())
                Row(
                    Modifier.padding(horizontal = u * 20).offset(y = -v * 6),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        hint,
                        Modifier.weight(1f, fill = false),
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = TextStyle(color = ink, fontWeight = FontWeight.SemiBold),
                        autoSize = TextAutoSize.StepBased(11.sp, 16.sp),
                    )
                    Symbol("Dropdown", ink, 21.dp)
                }
            }
            Key(
                slot(241, 309, 108, 116),
                canPick && !finding && camera != null,
                { send("capture") },
            ) {
                val aperture by animateFloatAsState(if (busy == "capture") 1f else 0f, tween(165))
                Box(Modifier.align(Alignment.TopCenter).size(u * 96, v * 96)) {
                    Part(R.drawable.shutter, Modifier.matchParentSize())
                    Canvas(Modifier.matchParentSize()) {
                        if (aperture > 0)
                            drawCircle(
                                ink,
                                size.minDimension * .25f * aperture,
                                Offset(center.x, size.height * .44f),
                            )
                    }
                }
                Text(
                    if (busy == "capture") "Taking…" else "Capture",
                    Modifier.align(Alignment.BottomCenter),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
            for ((index, action) in listOf("restart", "shutdown").withIndex()) {
                val label = if (index == 0) "Restart" else "Shut Down"
                Box(slot(41 + index * 155, 432, 153, 155)) {
                    Power(label, ready && !pendingPower, { requestPower(action, false) }) {
                        requestPower(action, true)
                    }
                }
            }
            Box(slot(124, 582, 142, 47), contentAlignment = Alignment.Center) {
                Part(R.drawable.ivory, Modifier.matchParentSize())
                Text(
                    if (pendingPower) "Accepted" else "Hold 2s",
                    Modifier.offset(y = (-3).dp),
                    color = ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MainActivity.Welcome() {
    Spacer(Modifier.height(24.dp))
    Part(R.drawable.bridge, full.aspectRatio(780f / 320))
    Column(
        full.padding(horizontal = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (paired) "Remote locked" else "Pair your PC",
            fontSize = 31.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-.9).sp,
        )
        Text(
            if (paired) "Use biometrics or your screen lock to control your PC."
            else "On Windows, open Tether and choose Pair phone. Scan the code within two minutes.",
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Cap(
            if (paired) "Unlock" else "Scan QR code",
            { unlock() },
            primary = true,
            modifier = full.height(92.dp),
        )
    }
}

@Composable
private fun Confirm(title: String, body: String, cancel: () -> Unit, yes: () -> Unit) {
    Tray(title, cancel) {
        Text(body)
        Cap("Confirm", yes, danger = true)
        Cap("Cancel", cancel)
    }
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
                BoxWithConstraints(
                    Modifier.fillMaxSize().safeDrawingPadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val available = maxHeight
                    val scroll = rememberScrollState()
                    LaunchedEffect(active, image, scanning, code) { scroll.scrollTo(0) }
                    Column(Modifier.widthIn(max = 500.dp).fillMaxWidth().verticalScroll(scroll)) {
                        Bar { forget = true }
                        when {
                            scanning ->
                                Column(full.padding(20.dp)) {
                                    Section("Scan the PC code")
                                    Scanner(a)
                                    Cap("Cancel", { scanning = false })
                                }
                            code.isNotEmpty() ->
                                Column(
                                    full.padding(25.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Section("Compare on both devices")
                                    Text(
                                        code.chunked(4).joinToString(" "),
                                        fontSize = 32.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Detail(
                                        "Only confirm on the PC if the codes match. Keep this screen open."
                                    )
                                    Cap("Cancel pairing", { forget() })
                                }
                            !active -> Welcome()
                            image != null ->
                                Column(
                                    full.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Section("Still photo")
                                    Image(
                                        image!!.asImageBitmap(),
                                        "Photo from selected camera",
                                        full.clip(round),
                                    )
                                    Cap(
                                        if (note == "Saved to gallery") note else "Save to gallery",
                                        { save() },
                                        note != "Saved to gallery",
                                        true,
                                        full.height(76.dp),
                                    )
                                    Row(full) {
                                        Cap(
                                            "Retake",
                                            { send("capture") },
                                            online &&
                                                allowed &&
                                                interactive &&
                                                busy.isEmpty() &&
                                                !finding &&
                                                cameras.any { it.id == selected },
                                            modifier = Modifier.weight(1f).height(66.dp),
                                        )
                                        Cap(
                                            "Close",
                                            { closePhoto() },
                                            modifier = Modifier.weight(1f).height(66.dp),
                                        )
                                    }
                                }
                            else -> Dashboard(available)
                        }
                    }
                    if (note.isNotEmpty() && note != "Saved to gallery") {
                        Surface(
                            Modifier.align(Alignment.TopCenter)
                                .widthIn(max = 490.dp)
                                .fillMaxWidth()
                                .padding(8.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                                .clickable(onClickLabel = "Dismiss message") { note = "" },
                            color = colors.surface,
                            shadowElevation = 7.dp,
                            shape = round,
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(note, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                Text("×", color = colors.primary, fontSize = 22.sp)
                            }
                        }
                    }
                }
            }
            if (picker)
                Tray("Choose camera", { picker = false }) {
                    if (cameras.isEmpty())
                        Text(if (finding) "Scanning…" else "No cameras available")
                    cameras.forEach { lens ->
                        Cap(
                            lens.name + " · " + lens.id.take(4),
                            {
                                send("select", lens.id)
                                picker = false
                            },
                            enabled =
                                online && interactive && allowed && !finding && busy.isEmpty(),
                            primary = lens.id == selected,
                        )
                    }
                    Cap("Close", { picker = false })
                }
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
