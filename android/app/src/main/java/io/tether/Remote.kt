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
        primary = Color(0xff08665B),
        onPrimary = Color.White,
        background = Color(0xffF4F7F5),
        surface = Color.White,
        onSurface = Color(0xff152521),
        onSurfaceVariant = Color(0xff4C625C),
        secondaryContainer = Color(0xffD6EEE5),
        error = Color(0xffA42F29),
        errorContainer = Color(0xffFFE5DF),
    )
private val dark =
    darkColorScheme(
        primary = Color(0xff83DFCA),
        onPrimary = Color(0xff053831),
        background = Color(0xff101614),
        surface = Color(0xff1B2421),
        onSurface = Color(0xffEEF6F3),
        onSurfaceVariant = Color(0xffB6CAC3),
        secondaryContainer = Color(0xff1E433C),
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
        modifier = Modifier.padding(top = 12.dp),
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
internal fun Power(label: String, enabled: Boolean, send: () -> Unit) {
    val view = LocalView.current
    val progress = remember { mutableFloatStateOf(0f) }
    val tint = colors.error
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
                                send()
                            }
                        } finally {
                            progress.floatValue = 0f
                        }
                    }
            }
    ) {
        val fill = colors.errorContainer
        Canvas(Modifier.matchParentSize()) {
            drawRect(fill, size = Size(size.width * progress.floatValue, size.height))
        }
        Row(
            row.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Symbol(label, tint)
            Text(
                label,
                Modifier.padding(horizontal = 14.dp).weight(1f),
                color = tint,
                fontWeight = FontWeight.SemiBold,
            )
            Detail("Hold 2s")
        }
    }
    if (confirm)
        Confirm(label, "Request a normal Windows $label?", { confirm = false }) {
            confirm = false
            send()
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
            var strong by remember(force, online) { mutableStateOf(false) }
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
                Column(
                    Modifier.safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .widthIn(max = 540.dp)
                        .padding(horizontal = 21.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(row, verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painterResource(R.drawable.mark),
                            null,
                            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)),
                        )
                        Text(
                            "Tether",
                            Modifier.padding(start = 10.dp).weight(1f),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-.6).sp,
                        )
                        if (paired) TextButton(onClick = { forget = true }) { Text("Forget") }
                    }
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
                            Spacer(Modifier.height(56.dp))
                            Text(
                                if (paired) "Remote locked" else "Pair your PC",
                                fontSize = 32.sp,
                                lineHeight = 38.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Detail(
                                if (paired) "Use biometrics or your screen lock to continue."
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
                        else -> {
                            val ready = online && busy == ""
                            Column(
                                full
                                    .clip(round)
                                    .background(colors.secondaryContainer)
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(9.dp)
                                            .background(
                                                if (online) colors.primary
                                                else colors.onSurfaceVariant,
                                                CircleShape,
                                            )
                                    )
                                    Text(
                                        status,
                                        Modifier.padding(start = 9.dp).semantics {
                                            liveRegion = LiveRegionMode.Polite
                                        },
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                val d = uptime / 86400
                                Text(
                                    if (online)
                                        buildString {
                                            if (d > 0) append("${d}d ")
                                            append("${uptime/3600%24}h ${uptime/60%60}m")
                                        }
                                    else "—",
                                    fontSize = 34.sp,
                                    lineHeight = 40.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Detail(
                                    if (online)
                                        "Uptime" + if (battery != "") "   ·   $battery" else ""
                                    else if (last != "") "Last contact $last"
                                    else "Waiting for PC status"
                                )
                            }
                            Box(full.height(4.dp)) {
                                if (busy != "" && busy != "status")
                                    LinearProgressIndicator(modifier = full)
                            }
                            OutlinedButton(
                                onClick = { send("lock") },
                                enabled = ready && interactive,
                                modifier = row,
                                shape = round,
                            ) {
                                Symbol(
                                    "Lock",
                                    if (ready && interactive) colors.primary
                                    else colors.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Lock PC")
                            }
                            Section("Camera")
                            val camera = cameras.find { it.id == selected }
                            val hint =
                                when {
                                    !online -> "Unavailable"
                                    !interactive -> "Unlock PC"
                                    !allowed -> "Enable photos on PC"
                                    camera != null -> camera.name + " · " + camera.id.take(4)
                                    selected != "" -> "Camera missing"
                                    else -> "Find camera"
                                }
                            Row(
                                full,
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        picker = true
                                        send("scan")
                                    },
                                    enabled = ready && interactive && allowed,
                                    modifier = Modifier.weight(1f).heightIn(min = 58.dp),
                                    shape = round,
                                    contentPadding = PaddingValues(10.dp),
                                ) {
                                    Text(hint, Modifier.weight(1f, fill = false))
                                    Symbol("Dropdown", LocalContentColor.current)
                                }
                                Button(
                                    onClick = { send("capture") },
                                    enabled = ready && interactive && allowed && camera != null,
                                    modifier = Modifier.heightIn(min = 58.dp),
                                    shape = round,
                                    contentPadding = PaddingValues(14.dp),
                                ) {
                                    Symbol(
                                        "Capture",
                                        if (ready && interactive && allowed && camera != null)
                                            colors.onPrimary
                                        else colors.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Capture")
                                }
                            }
                            Section("Power")
                            Power("Restart", ready && !pendingPower) { send("restart") }
                            Power("Shut Down", ready && !pendingPower) { send("shutdown") }
                            if (force != "")
                                TextButton(onClick = { strong = true }, enabled = ready) {
                                    Text("Force $force…", color = colors.error)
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
                                Text(if (busy != "") "Scanning…" else "No cameras available")
                            cameras.forEach { lens ->
                                TextButton(
                                    onClick = {
                                        send("select", lens.id)
                                        picker = false
                                    },
                                    enabled = online && allowed && interactive && busy.isEmpty(),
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
            if (strong)
                Confirm(
                    "Force $force?",
                    "Unsaved work may be lost for every signed-in user. Authenticate again to continue.",
                    { strong = false },
                ) {
                    strong = false
                    confirmForce()
                }
        }
    }
