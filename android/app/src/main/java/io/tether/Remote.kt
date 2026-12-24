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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.*

private val light =
    lightColorScheme(
        primary = Color(0xff103FF2),
        onPrimary = Color.White,
        background = Color(0xffFFFFFF),
        surface = Color.White,
        onSurface = Color(0xff090D16),
        onSurfaceVariant = Color(0xff48505F),
        secondaryContainer = Color(0xffDCE8FF),
        error = Color(0xffB71D2B),
        errorContainer = Color(0xffFFE5DF),
    )
private val dark =
    darkColorScheme(
        primary = Color(0xff92B2FF),
        onPrimary = Color(0xff071C49),
        background = Color(0xff111317),
        surface = Color(0xff1D2027),
        onSurface = Color(0xffF5F6F9),
        onSurfaceVariant = Color(0xffB0B8C6),
        secondaryContainer = Color(0xff233D6D),
        error = Color(0xffFFB4AA),
        errorContainer = Color(0xff542E2A),
    )
private val colors
    @Composable get() = MaterialTheme.colorScheme
private val round = RoundedCornerShape(10.dp)
private val full = Modifier.fillMaxWidth()

@Composable
private fun Detail(s: String) =
    Text(s, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Section(s: String) =
    Text(s, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, letterSpacing = (-.45).sp)

@Composable
private fun Symbol(kind: String, tint: Color, side: Dp = 24.dp) {
    Canvas(Modifier.size(side)) {
        val pen = Stroke(size.width / 13, cap = StrokeCap.Round)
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
            "Video" -> {
                drawRoundRect(tint, point(2, 5), Size(13 * u, 14 * u), CornerRadius(3 * u), pen)
                line(15, 10, 22, 6)
                line(22, 6, 22, 18)
                line(22, 18, 15, 14)
            }
            "Camera" -> {
                val frame =
                    Path().apply {
                        moveTo(5 * u, 6 * u)
                        lineTo(7 * u, 6 * u)
                        lineTo(9 * u, 3 * u)
                        lineTo(15 * u, 3 * u)
                        lineTo(17 * u, 6 * u)
                        lineTo(19 * u, 6 * u)
                        quadraticTo(22 * u, 6 * u, 22 * u, 9 * u)
                        lineTo(22 * u, 17 * u)
                        quadraticTo(22 * u, 20 * u, 19 * u, 20 * u)
                        lineTo(5 * u, 20 * u)
                        quadraticTo(2 * u, 20 * u, 2 * u, 17 * u)
                        lineTo(2 * u, 9 * u)
                        quadraticTo(2 * u, 6 * u, 5 * u, 6 * u)
                        close()
                    }
                drawPath(frame, tint, style = pen)
                drawCircle(tint, 4 * u, point(12, 13), style = pen)
            }
            "Battery" -> {
                line(14, 2, 5, 14)
                line(5, 14, 11, 14)
                line(11, 14, 10, 22)
                line(10, 22, 19, 10)
                line(19, 10, 13, 10)
                line(13, 10, 14, 2)
            }
            "Scan" -> {
                for (x in listOf(3, 21)) for (y in listOf(3, 21)) {
                    line(x, y, if (x == 3) 8 else 16, y)
                    line(x, y, x, if (y == 3) 8 else 16)
                }
                line(5, 12, 19, 12)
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
    val tint = if (label == "Restart") colors.onSurface else colors.error
    val focus = remember { MutableInteractionSource() }
    val focused by focus.collectIsFocusedAsState()
    var confirm by remember(enabled) { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth()
            .heightIn(min = 60.dp)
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
        Canvas(Modifier.matchParentSize()) {
            val progressWidth = size.width * progress.floatValue
            if (progressWidth > 0f) {
                drawRect(tint.copy(alpha = .05f), size = Size(progressWidth, size.height))
                drawLine(
                    tint,
                    Offset(0f, size.height),
                    Offset(progressWidth, size.height),
                    3.dp.toPx(),
                )
            }
        }
        Row(
            full.padding(horizontal = 3.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Symbol(label, tint, 24.dp)
            Text(
                label,
                Modifier.padding(start = 15.dp),
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
                color = tint,
            )
        }
    }
    if (confirm) {
        val action = if (label == "Restart") "restart" else "shutdown"
        Tray("Force $action?", { confirm = false }) {
            Text(
                "Windows will close apps immediately. Anyone signed in could lose unsaved work. Authenticate again to continue."
            )
            Action(
                if (normal == null) "Confirm" else "Force $action",
                {
                    confirm = false
                    send()
                },
                danger = true,
            )
            if (normal != null)
                Action(
                    "$label normally",
                    {
                        confirm = false
                        normal()
                    },
                )
            Action("Cancel", { confirm = false })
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
            shape = RoundedCornerShape(18.dp),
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

private val line
    @Composable get() = colors.onSurface.copy(alpha = .16f)

@Composable
internal fun Action(
    label: String,
    click: () -> Unit,
    enabled: Boolean = true,
    primary: Boolean = false,
    modifier: Modifier = full.heightIn(min = 50.dp),
    danger: Boolean = false,
    icon: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .975f else 1f, tween(120))
    val fg =
        when {
            danger -> colors.error
            primary -> colors.onPrimary
            else -> colors.onSurface
        }
    val fill = if (primary) colors.primary else Color.Transparent
    Button(
        onClick = click,
        enabled = enabled,
        interactionSource = source,
        shape = round,
        modifier =
            modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp),
        border =
            if (primary) null
            else BorderStroke(1.dp, if (danger) colors.error.copy(alpha = .45f) else line),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = fill,
                contentColor = fg,
                disabledContainerColor =
                    if (primary) colors.onSurface.copy(alpha = .08f) else Color.Transparent,
                disabledContentColor = colors.onSurfaceVariant,
            ),
    ) {
        if (icon != null) {
            Symbol(icon, LocalContentColor.current, if (primary) 23.dp else 20.dp)
            Spacer(Modifier.width(9.dp))
        }
        Text(
            label,
            fontSize = if (primary) 18.sp else 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MainActivity.Bar(forget: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        full.heightIn(min = 68.dp).padding(start = 22.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.mark), null, Modifier.size(35.dp), tint = colors.primary)
        Text(
            "Tether",
            Modifier.padding(start = 10.dp).weight(1f),
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            letterSpacing = (-.85).sp,
        )
        if (paired) {
            val ink = colors.onSurface
            IconButton(
                onClick = { menu = true },
                modifier = Modifier.semantics { contentDescription = "PC options" },
            ) {
                Canvas(Modifier.size(24.dp)) {
                    for (i in -1..1) drawCircle(
                        ink,
                        1.9.dp.toPx(),
                        center + Offset(0f, i * 7.dp.toPx()),
                    )
                }
            }
            if (menu)
                Tray("PC options", { menu = false }) {
                    if (active)
                        Action(
                            "Refresh status",
                            {
                                menu = false
                                refreshNow()
                            },
                            enabled = busy.isEmpty(),
                        )
                    Action(
                        "Forget PC",
                        {
                            menu = false
                            forget()
                        },
                        danger = true,
                    )
                    Action("Cancel", { menu = false })
                }
        }
    }
    HorizontalDivider(color = line)
}

// Draw at the actual screen resolution. A single short sweep accompanies
// user activity. Periodic sync never starts an animation.
@Composable
private fun MainActivity.Ribbon(modifier: Modifier, connected: Boolean) {
    val phase = remember { Animatable(1f) }
    val signal = activitySignal
    LaunchedEffect(signal) {
        if (signal.serial > 0 && !signal.failed && connected) {
            phase.snapTo(0f)
            phase.animateTo(1f, tween(if (signal.reply) 800 else 460, easing = FastOutSlowInEasing))
        }
    }
    val tone by
        animateColorAsState(if (connected) colors.primary else colors.onSurfaceVariant, tween(360))
    val path = remember { Path() }
    Canvas(modifier) {
        val f = phase.value
        val amplitude = kotlin.math.sin(Math.PI * f).toFloat()
        val sweep = if (signal.reply) 1 - f else f
        val gradient =
            Brush.horizontalGradient(
                0f to Color.Transparent,
                .32f to tone.copy(alpha = .18f),
                .7f to tone.copy(alpha = .62f),
                1f to tone.copy(alpha = .20f),
            )
        for (i in 0..21) {
            path.rewind()
            for (j in 0..64) {
                val t = j / 64f
                val radians = Math.PI * t
                val baseline = .83 - .65 * t + .16 * kotlin.math.sin(2 * radians)
                val spread = .50 * kotlin.math.sin(1.65 * radians + amplitude * .27)
                val wave =
                    baseline +
                        (i / 21.0 - .5) * spread +
                        amplitude * .07 * kotlin.math.sin(2 * radians + 5 * sweep)
                val y = size.height * wave.toFloat()
                if (j == 0) path.moveTo(0f, y) else path.lineTo(t * size.width, y)
            }
            drawPath(path, gradient, style = Stroke(.65.dp.toPx()))
        }
    }
}

@Composable
private fun MainActivity.Identity(height: Dp) {
    val connected = online
    val state =
        when {
            refreshing -> "Refreshing"
            pcLocked -> "Locked"
            else -> status
        }
    val tint by
        animateColorAsState(
            when {
                pcLocked -> Color(0xffe99b23)
                connected -> Color(0xff0bb86a)
                else -> colors.onSurfaceVariant
            }
        )
    Box(full.heightIn(min = height), contentAlignment = Alignment.CenterStart) {
        Ribbon(
            Modifier.align(Alignment.CenterEnd).fillMaxWidth(.54f).height(height * .89f),
            connected,
        )
        Column(full.padding(horizontal = 24.dp, vertical = 12.dp)) {
            BasicText(
                pcName,
                Modifier.fillMaxWidth(.81f),
                style =
                    TextStyle(
                        color = colors.onSurface,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-1.35).sp,
                    ),
                autoSize = TextAutoSize.StepBased(20.sp, 46.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                Modifier.heightIn(min = 46.dp)
                    .clip(round)
                    .clickable(enabled = busy.isEmpty(), onClickLabel = "Refresh PC status") {
                        refreshNow()
                    }
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(11.dp).background(tint, CircleShape))
                Text(
                    state,
                    Modifier.padding(start = 10.dp, end = 12.dp),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun Metric(title: String, value: String, modifier: Modifier, charging: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontSize = 15.sp, color = colors.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                value,
                Modifier.weight(1f, fill = false),
                style =
                    TextStyle(
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-.7).sp,
                    ),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(13.sp, 30.sp),
            )
            if (charging) {
                Spacer(Modifier.width(6.dp))
                Box(Modifier.semantics { contentDescription = "Charging" }) {
                    Symbol("Battery", colors.onSurface, 18.dp)
                }
            }
        }
    }
}

@Composable
internal fun MainActivity.Dashboard(available: Dp) {
    val ready = online && busy.isEmpty()
    val pad = ((available - 550.dp) / 9).coerceIn(8.dp, 40.dp)
    val view = LocalView.current
    Identity(88.dp + pad * 2)
    Column(full.padding(horizontal = 24.dp)) {
        Row(
            full.heightIn(min = 70.dp).clip(round).clickable(
                onClickLabel = "Refresh PC status",
                enabled = busy.isEmpty(),
            ) {
                refreshNow()
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val d = uptime / 86400
            val time =
                (if (d > 0) "${d}d " else "") +
                    "${uptime/3600%24}h ${(uptime/60%60).toString().padStart(2,'0')}m"
            Metric(
                "Uptime",
                if (online) time else "—",
                Modifier.weight(1f).padding(start = 4.dp, end = 8.dp),
            )
            VerticalDivider(Modifier.height(50.dp), color = line)
            val parts = battery.split(" · ")
            val value =
                when {
                    !online -> last.ifBlank { "—" }
                    battery.isNotEmpty() -> parts.first()
                    pcLocked -> "Locked"
                    interactive -> "Active"
                    else -> "Unavailable"
                }
            val name =
                when {
                    !online -> "Last contact"
                    battery.isEmpty() -> "Session"
                    !value.endsWith("%") -> "Power"
                    parts.last() == "Plugged in" -> "Plugged in"
                    else -> "Battery"
                }
            Metric(
                name,
                value,
                Modifier.weight(1f).padding(start = 22.dp),
                parts.size > 1 && parts.last() == "Charging" && online,
            )
        }
        Spacer(Modifier.height(pad))
        Action(
            when {
                pcLocked -> "PC locked"
                busy == "lock" -> "Locking…"
                else -> "Lock PC"
            },
            {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                send("lock")
            },
            ready && interactive && !pcLocked,
            true,
            full.heightIn(min = 62.dp),
            icon = "Lock",
        )
        if (tools.v4) QuickTools()
        if (online && !interactive && !pcLocked)
            Text(
                "Sign in on the PC to use Lock and Camera.",
                Modifier.padding(top = 12.dp),
                color = colors.onSurfaceVariant,
                fontSize = 14.sp,
            )
        Spacer(Modifier.height(pad))
        HorizontalDivider(color = line)
        Spacer(Modifier.height(pad * .82f))
        Section("Camera")
        Spacer(Modifier.height(minOf(pad, 13.dp)))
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
        val compact = LocalDensity.current.fontScale > 1.22f
        val selector: @Composable (Modifier) -> Unit = { mod ->
            Row(
                mod.heightIn(min = 52.dp).clip(round).clickable(
                    enabled = canPick,
                    role = Role.Button,
                    onClickLabel = "Choose camera",
                ) {
                    picker = true
                    send("scan")
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tint = if (canPick) colors.onSurface else colors.onSurfaceVariant
                Symbol("Video", tint, 22.dp)
                Text(
                    hint,
                    Modifier.padding(horizontal = 8.dp).weight(1f, fill = false),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = tint,
                )
                if (canPick) Symbol("Dropdown", tint, 18.dp)
            }
        }
        val capture: @Composable (Modifier) -> Unit = { mod ->
            Action(
                if (busy == "capture") "Taking…" else "Capture",
                {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                    send("capture")
                },
                canPick && !finding && camera != null,
                modifier = mod.heightIn(min = 48.dp),
                icon = "Camera",
            )
        }
        if (compact) {
            selector(full)
            capture(full)
        } else {
            Row(
                full,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                selector(Modifier.weight(1f))
                capture(Modifier)
            }
        }
        Spacer(Modifier.height(pad))
        HorizontalDivider(color = line)
        Spacer(Modifier.height(pad * .8f))
        Row(full, verticalAlignment = Alignment.CenterVertically) {
            Section("Power")
            Text(
                if (pendingPower) "Request accepted" else "Hold for 2 seconds",
                Modifier.padding(start = 12.dp).weight(1f),
                fontSize = 14.sp,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.height(pad * .4f))
        Power("Restart", ready && !pendingPower, { requestPower("restart", false) }) {
            requestPower("restart", true)
        }
        HorizontalDivider(color = line)
        Power("Shut Down", ready && !pendingPower, { requestPower("shutdown", false) }) {
            requestPower("shutdown", true)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun MainActivity.Welcome() {
    Box(full.height(186.dp), contentAlignment = Alignment.BottomStart) {
        Ribbon(full.height(156.dp).align(Alignment.TopEnd), true)
        Text(
            if (paired) "Remote locked" else "Pair your PC",
            Modifier.padding(horizontal = 24.dp),
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.15).sp,
        )
    }
    Column(
        full.padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            if (paired) "Use biometrics or your screen lock to control your PC."
            else
                "On Windows, open Tether and choose Pair phone. Scan the QR code within two minutes.",
            color = colors.onSurfaceVariant,
            fontSize = 17.sp,
            lineHeight = 25.sp,
        )
        Action(
            if (paired) "Unlock" else "Scan QR code",
            { unlock() },
            primary = true,
            modifier = full.heightIn(min = 62.dp),
            icon = if (paired) "Lock" else "Scan",
        )
    }
}

@Composable
private fun Confirm(title: String, body: String, cancel: () -> Unit, yes: () -> Unit) {
    Tray(title, cancel) {
        Text(body)
        Action("Confirm", yes, danger = true)
        Action("Cancel", cancel)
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
                                    Action("Cancel", { scanning = false })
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
                                    Action("Cancel pairing", { forget() })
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
                                    Action(
                                        if (note == "Saved to gallery") note else "Save to gallery",
                                        { save() },
                                        note != "Saved to gallery",
                                        true,
                                        full.heightIn(min = 56.dp),
                                    )
                                    Row(full, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Action(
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
                                        Action(
                                            "Close",
                                            { closePhoto() },
                                            modifier = Modifier.weight(1f).height(66.dp),
                                        )
                                    }
                                }
                            else -> if (tools.v4) Pages(available, scroll) else Dashboard(available)
                        }
                    }
                    if (note.isNotEmpty() && note != "Saved to gallery" && note != "PC locked") {
                        Surface(
                            Modifier.align(Alignment.TopCenter)
                                .widthIn(max = 490.dp)
                                .fillMaxWidth()
                                .padding(8.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                                .clickable(onClickLabel = "Dismiss message") { note = "" },
                            color = colors.surface,
                            shadowElevation = 4.dp,
                            border = BorderStroke(1.dp, line),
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
                        Action(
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
                    Action("Close", { picker = false })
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
