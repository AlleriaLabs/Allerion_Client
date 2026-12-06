package com.example.servermonitor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

const val TAGLINE = "Monitor. Understand. Control."

@Composable
fun LogoMark(size: androidx.compose.ui.unit.Dp) = Image(painterResource(R.drawable.logo_mark), "ALLERION logo", Modifier.size(size))

@Composable
fun Splash(onDone: () -> Unit) {
    val rm = LocalReduceMotion.current
    val a = remember { Animatable(if (rm) 1f else 0f) }
    LaunchedEffect(Unit) { if (!rm) a.animateTo(1f, tween(650, easing = FastOutSlowInEasing)); delay(if (rm) 250L else 650L); onDone() }
    Box(Modifier.fillMaxSize().background(Bg).pointerInput(Unit) {}, contentAlignment = Alignment.Center) {
        Column(Modifier.graphicsLayer { alpha = a.value; scaleX = 0.92f + 0.08f * a.value; scaleY = 0.92f + 0.08f * a.value },
            horizontalAlignment = Alignment.CenterHorizontally) {
            LogoMark(96.dp)
            Spacer(Modifier.height(22.dp))
            Text("ALLERION", fontSize = AppType.displaySmall, fontWeight = FontWeight.Bold, color = Txt, letterSpacing = 6.sp)
            Spacer(Modifier.height(6.dp))
            Text("ALLERIA LABS", fontSize = AppType.caption, color = Dim, letterSpacing = 3.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(18.dp))
            Text(TAGLINE, fontSize = AppType.body, color = Mut)
        }
    }
}

@Composable
fun ModulePageHeader(
    category: String,
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onSettings: () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 5.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HubHeader(onSettings, onBack, trailing)
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(category.uppercase(), color = Red, fontSize = AppType.micro,
                fontWeight = FontWeight.Bold, letterSpacing = 1.35.sp, maxLines = 1)
            Text(title, color = Txt, fontSize = AppType.title,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp, maxLines = 1)
            Text(subtitle, color = Mut, fontSize = AppType.small, maxLines = 2)
        }
    }
}

@Composable
fun HubHeader(
    onSettings: () -> Unit,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    showSettings: Boolean = true
) {
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconBtn(Ic.ChevronL, "Back to control center", plain = true, onClick = onBack)
            Spacer(Modifier.width(8.dp))
        }
        LogoMark(38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("ALLERION", fontSize = AppType.title, fontWeight = FontWeight.Bold, color = Txt, letterSpacing = 2.sp)
            Text("ALLERIA LABS", fontSize = AppType.micro, color = Dim, fontWeight = FontWeight.Medium, letterSpacing = 2.2.sp)
        }
        trailing()
        if (showSettings) IconBtn(Ic.Gear, "Settings", plain = true, onClick = onSettings)
    }
}

@Composable
private fun AboutInfoButton(onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).border(1.dp, Line, CircleShape)
            .tap(onClick),
        contentAlignment = Alignment.Center
    ) {
        Text("i", color = Mut, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ActivityNotificationButton(activeCount: Int, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).clip(CircleShape).tap(onClick), contentAlignment = Alignment.Center) {
        Icon24(Ic.Bell, if (activeCount > 0) Red else Mut, 22.dp)
        if (activeCount > 0) {
            Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp)
                .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                .clip(CircleShape).background(Err).border(1.5.dp, Bg, CircleShape)
                .padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                Text(if (activeCount > 9) "9+" else activeCount.toString(),
                    color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
    }
}

@Composable
fun SummaryStat(label: String, value: String, color: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(19.dp)
    Box(modifier.clip(shape)
        .background(Brush.linearGradient(listOf(color.copy(alpha = 0.15f), Surf2, Surf)))
        .border(1.dp, color.copy(alpha = 0.24f), shape)) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.16f), Color.Transparent)),
                radius = size.minDimension * 0.78f, center = Offset(size.width, 0f))
        }
        Column(Modifier.padding(horizontal = 13.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Text(value, fontSize = AppType.title, fontWeight = FontWeight.ExtraBold, color = Txt, maxLines = 1)
            Text(label, fontSize = AppType.caption, color = Mut, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FleetHeroCard(
    online: Int, offline: Int, checking: Int, total: Int,
    title: String, subtitle: String, modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(27.dp)
    val resolved = online + offline
    val progress = if (resolved == 0) 0 else (online * 100 / resolved)
    val accent = when {
        offline > 0 -> Amber
        checking > 0 || total == 0 -> Blue
        else -> GreenLight
    }
    Box(modifier.clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF28164A), Color(0xFF19132F), Color(0xFF111B31))))
        .border(1.dp, Red.copy(alpha = 0.40f), shape)) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Brush.radialGradient(listOf(Red.copy(alpha = 0.22f), Color.Transparent)),
                radius = size.width * 0.78f, center = Offset(size.width * 0.98f, size.height * 0.04f))
            drawCircle(Brush.radialGradient(listOf(Blue.copy(alpha = 0.18f), Color.Transparent)),
                radius = size.width * 0.66f, center = Offset(size.width * 0.04f, size.height * 1.05f))
            val orbit = size.width * 0.31f
            drawCircle(Color.White.copy(alpha = 0.045f), radius = orbit, center = Offset(size.width * 0.88f, size.height * 0.25f),
                style = Stroke(width = 1.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.035f), radius = orbit * 0.72f, center = Offset(size.width * 0.88f, size.height * 0.25f),
                style = Stroke(width = 1.dp.toPx()))
        }
        Column(Modifier.fillMaxWidth().padding(19.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("FLEET COMMAND", color = Red, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    Text("System health", color = Txt, fontSize = AppType.title, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.30f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(when {
                        total == 0 -> "NO SERVERS"
                        offline > 0 -> "$offline DOWN"
                        checking > 0 -> "CHECKING"
                        else -> "ALL ONLINE"
                    }, color = accent, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(if (resolved == 0) "—" else "$progress%", color = Txt, fontSize = 43.sp,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.8).sp)
                    Text(title, color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, color = Mut, fontSize = AppType.small, lineHeight = 18.sp)
                }
                Box(Modifier.padding(start = 8.dp)) {
                    FleetHealthRing(online, offline, checking, total)
                }
            }
            if (total > 0) {
                FleetDistributionBar(online, offline, checking, total)
            } else {
                Text("Connect a server to activate live fleet monitoring.", color = Mut, fontSize = AppType.small)
            }
        }
    }
}

@Composable
private fun FleetHealthRing(online: Int, offline: Int, checking: Int, total: Int) {
    val resolved = online + offline
    val progress = if (resolved == 0) 0f else online.toFloat() / resolved.toFloat()
    val accent = when {
        offline > 0 -> if (online == 0) Err else Amber
        checking > 0 || total == 0 -> Blue
        else -> Green
    }
    Box(Modifier.size(82.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            drawArc(
                color = Line,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (resolved > 0) {
                drawArc(
                    color = Green,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                if (offline > 0) {
                    drawArc(
                        color = Err,
                        startAngle = -90f + 360f * progress,
                        sweepAngle = 360f * offline / resolved.toFloat(),
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            } else {
                drawArc(
                    color = Blue.copy(alpha = 0.75f),
                    startAngle = -90f,
                    sweepAngle = 92f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(if (resolved == 0) "—" else "${(progress * 100).roundToInt()}%",
                color = Txt, fontSize = AppType.titleSmall, fontWeight = FontWeight.ExtraBold)
            Text("ONLINE", color = Dim, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
        }
    }
}

@Composable
private fun FleetDistributionBar(online: Int, offline: Int, checking: Int, total: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(Track)) {
            if (total > 0) {
                if (online > 0) Box(Modifier.weight(online.toFloat()).fillMaxHeight().background(Green))
                if (offline > 0) Box(Modifier.weight(offline.toFloat()).fillMaxHeight().background(Err))
                if (checking > 0) Box(Modifier.weight(checking.toFloat()).fillMaxHeight().background(Blue))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Green))
                Spacer(Modifier.width(5.dp))
                Text("$online online", color = Mut, fontSize = AppType.micro)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Err))
                Spacer(Modifier.width(5.dp))
                Text("$offline offline", color = Mut, fontSize = AppType.micro)
            }
            if (checking > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Blue))
                Spacer(Modifier.width(5.dp))
                Text("$checking checking", color = Mut, fontSize = AppType.micro)
            }
        }
    }
}

@Composable
fun StatusLabel(code: Int) {
    val (c, t) = when (code) { 1 -> Green to "Online"; 2 -> Err to "Offline"; else -> Amber to "Connecting" }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PulseDot(c, code == 1, 7.dp)
        Text(t, fontSize = AppType.small, color = c, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StateMessage(text: String, warn: Boolean) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surf2).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (warn) Amber else Dim)); Spacer(Modifier.width(10.dp))
        Text(text, fontSize = AppType.body, color = Mut)
    }
}

@Composable
fun ActionIcon(ic: Ic, desc: String, tint: Color = Mut, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).tap(onClick), contentAlignment = Alignment.Center) {
        Icon24(ic, tint, 20.dp, desc = desc)
    }
}

@Composable
fun ExpandedBody(sv: Server, j: JSONObject?, err: String?, onOpen: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        if (j == null) StateMessage(err ?: "Connecting to the monitoring service…", err != null)
        else {
            if (err != null) StateMessage("$err Showing the last readings received.", true)
            val up = j.optLong("uptime_s")
            Text("Updated ${fmtClock(j.optLong("ts"))}  ·  Up ${up / 86400}d ${up % 86400 / 3600}h", fontSize = AppType.small, color = Dim)
            Text("API response · ${ApiClient.lastRequestDurationMs} ms", fontSize = AppType.caption, color = Dim)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = onOpen,
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(15.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Line.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.Transparent, contentColor = Txt)
            ) {
                Icon24(Ic.Dash, Mut, 18.dp); Spacer(Modifier.width(8.dp))
                Text("Select server", fontWeight = FontWeight.SemiBold)
            }
            ActionIcon(Ic.Pencil, "Edit server", onClick = onEdit)
            ActionIcon(Ic.Trash, "Delete server", Err, onDelete)
        }
    }
}

@Composable
fun ServerCard(sv: Server, statusKey: String, expanded: Boolean, onToggle: () -> Unit, onOpen: () -> Unit, onEdit: () -> Unit,
               onDelete: () -> Unit, onStatus: (Int) -> Unit, modifier: Modifier = Modifier, lastSeen: Long? = null) {
    val r by rememberStats(sv, 10_000L)
    val j = r.json
    val code = when { j != null && r.error == null -> 1; r.error != null -> 2; else -> 0 }
    LaunchedEffect(statusKey, code, j) { onStatus(code) }

    val uptime = j?.optLong("uptime_s")?.takeIf { it >= 0L }?.let { seconds ->
        val days = seconds / 86_400L
        val hours = (seconds % 86_400L) / 3_600L
        val minutes = (seconds % 3_600L) / 60L
        when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${minutes}m"
            else -> "${minutes}m"
        }
    } ?: "—"
    val responseMs = ApiClient.lastRequestDurationMs.takeIf { it >= 0 }?.let { "${it} ms" } ?: "—"
    val accent = when (code) { 1 -> GreenLight; 2 -> Err; else -> Blue }
    val groupKey = sv.category.trim().lowercase()
    val groupAccent = when {
        groupKey == "media" -> Color(0xFF5EDBFF)
        groupKey == "front-end" -> Color(0xFFB56CFF)
        groupKey == "back-end" -> Color(0xFFFFBE78)
        groupKey == "productivity" -> Color(0xFF42D6B0)
        groupKey == "security" -> Color(0xFFFF82B2)
        else -> DeepRed
    }
    val shape = RoundedCornerShape(23.dp)

    Box(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth().clip(shape)
                .background(Brush.linearGradient(listOf(
                    groupAccent.copy(alpha = 0.22f), Color(0xFF1B1430), Color(0xFF111326)
                )))
                .border(1.dp, groupAccent.copy(alpha = 0.30f), shape)
                .tap(onOpen)
        ) {
            Canvas(Modifier.matchParentSize()) {
                val cx = size.width * 0.91f
                val cy = size.height * 0.23f
                val motif = groupAccent.copy(alpha = 0.14f)
                // Group identity is expressed as a subtle oversized background motif,
                // rather than a separate floating server icon.
                when {
                    groupKey == "media" -> {
                        for (i in 0..2) {
                            val y = cy + i * 19.dp.toPx()
                            drawOval(motif, topLeft = Offset(cx - 43.dp.toPx(), y),
                                size = Size(86.dp.toPx(), 25.dp.toPx()), style = Stroke(2.dp.toPx()))
                            drawLine(motif, Offset(cx - 43.dp.toPx(), y + 12.dp.toPx()),
                                Offset(cx - 43.dp.toPx(), y + 19.dp.toPx()), 2.dp.toPx())
                            drawLine(motif, Offset(cx + 43.dp.toPx(), y + 12.dp.toPx()),
                                Offset(cx + 43.dp.toPx(), y + 19.dp.toPx()), 2.dp.toPx())
                        }
                    }
                    groupKey == "security" -> {
                        val nodes = listOf(Offset(cx, cy), Offset(cx - 48.dp.toPx(), cy + 34.dp.toPx()),
                            Offset(cx + 48.dp.toPx(), cy + 34.dp.toPx()), Offset(cx, cy + 68.dp.toPx()))
                        listOf(1, 2, 3).forEach { drawLine(motif, nodes[0], nodes[it], 2.dp.toPx()) }
                        nodes.forEach { drawCircle(motif, 7.dp.toPx(), it) }
                    }
                    groupKey == "front-end" -> {
                        for (i in 1..3) drawCircle(motif, i * 24.dp.toPx(), Offset(cx, cy),
                            style = Stroke(2.dp.toPx()))
                        drawLine(motif, Offset(cx - 72.dp.toPx(), cy), Offset(cx + 72.dp.toPx(), cy), 2.dp.toPx())
                        drawLine(motif, Offset(cx, cy - 72.dp.toPx()), Offset(cx, cy + 72.dp.toPx()), 2.dp.toPx())
                    }
                    groupKey == "back-end" -> {
                        val left = cx - 37.dp.toPx()
                        val right = cx + 37.dp.toPx()
                        drawLine(motif, Offset(left + 15.dp.toPx(), cy - 25.dp.toPx()), Offset(left, cy), 3.dp.toPx())
                        drawLine(motif, Offset(left, cy), Offset(left + 15.dp.toPx(), cy + 25.dp.toPx()), 3.dp.toPx())
                        drawLine(motif, Offset(right - 15.dp.toPx(), cy - 25.dp.toPx()), Offset(right, cy), 3.dp.toPx())
                        drawLine(motif, Offset(right, cy), Offset(right - 15.dp.toPx(), cy + 25.dp.toPx()), 3.dp.toPx())
                        drawLine(motif, Offset(cx - 8.dp.toPx(), cy + 28.dp.toPx()), Offset(cx + 8.dp.toPx(), cy - 28.dp.toPx()), 3.dp.toPx())
                    }
                    else -> {
                        drawCircle(motif, 72.dp.toPx(), Offset(cx, cy), style = Stroke(2.dp.toPx()))
                        drawCircle(motif, 49.dp.toPx(), Offset(cx, cy), style = Stroke(1.5.dp.toPx()))
                        drawCircle(motif, 5.dp.toPx(), Offset(cx + 50.dp.toPx(), cy - 25.dp.toPx()))
                    }
                }
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.14f), Color.Transparent)),
                    radius = size.width * 0.48f, center = Offset(size.width, 0f))
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(sv.name, modifier = Modifier.weight(1f), fontSize = AppType.bodyStrong,
                        fontWeight = FontWeight.Bold, color = Txt, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (sv.group.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.clip(CircleShape).background(groupAccent.copy(alpha = 0.16f))
                            .border(1.dp, groupAccent.copy(alpha = 0.32f), CircleShape)
                            .padding(horizontal = 11.dp, vertical = 6.dp)) {
                            Text(sv.group, color = groupAccent, fontSize = AppType.micro, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(when (code) {
                        1 -> "Monitoring connection is healthy"
                        2 -> "Unable to reach monitoring API"
                        else -> "Waiting for first response"
                    }, modifier = Modifier.weight(1f), fontSize = AppType.caption, color = Mut,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StatusLabel(code)
                    Spacer(Modifier.width(4.dp))
                    Icon24(Ic.ChevronD, Mut, 18.dp, Modifier.graphicsLayer { rotationZ = -90f }, "Open server details")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                        .background(Color.White.copy(alpha = 0.045f)).padding(horizontal = 11.dp, vertical = 9.dp)) {
                        Text("UPTIME", color = Dim, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(uptime, color = Txt, fontSize = AppType.body, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                        .background(Color.White.copy(alpha = 0.045f)).padding(horizontal = 11.dp, vertical = 9.dp)) {
                        Text("API RESPONSE", color = Dim, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(responseMs, color = accent, fontSize = AppType.body, fontWeight = FontWeight.Bold)
                    }
                }
                if (r.error != null) {
                    Text(r.error ?: "", color = Err, fontSize = AppType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
@Composable
fun AddFab(onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Surf2)
            .border(1.dp, Line, RoundedCornerShape(16.dp)).tap(onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon24(Ic.Plus, Txt, 18.dp, desc = "Add server")
        Spacer(Modifier.width(8.dp))
        Text("Add server", fontSize = AppType.body, fontWeight = FontWeight.SemiBold, color = Txt)
    }
}

@Composable
private fun ModuleTileArtwork(accent: Color, modifier: Modifier = Modifier) {
    val reduceMotion = LocalReduceMotion.current
    val motion = rememberInfiniteTransition(label = "tile-art")
    val drift by motion.animateFloat(
        initialValue = if (reduceMotion) 0f else -10f,
        targetValue = if (reduceMotion) 0f else 10f,
        animationSpec = infiniteRepeatable(tween(5200, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "tile-drift"
    )
    Canvas(modifier) {
        val cx = size.width * 0.70f + drift
        val cy = size.height * 0.34f
        val radius = size.minDimension * 0.24f
        drawCircle(accent.copy(alpha = 0.10f), radius * 2.3f, Offset(cx, cy))
        drawCircle(accent.copy(alpha = 0.20f), radius, Offset(cx, cy), style = Stroke(width = 1.2.dp.toPx()))
        drawCircle(accent.copy(alpha = 0.34f), radius * 0.58f, Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
        drawCircle(accent.copy(alpha = 0.72f), 3.dp.toPx(), Offset(cx + radius * 0.72f, cy - radius * 0.68f))
        drawCircle(accent.copy(alpha = 0.52f), 2.dp.toPx(), Offset(cx - radius * 0.82f, cy + radius * 0.50f))
        drawLine(accent.copy(alpha = 0.20f), Offset(cx - radius * 1.65f, cy + radius * 1.25f),
            Offset(cx - radius * 0.82f, cy + radius * 0.50f), 1.dp.toPx())
    }
}

@Composable
fun HubModuleCard(icon: Ic, title: String, subtitle: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit, live: Boolean = false) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier.heightIn(min = 148.dp).clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.19f), Surf, Surf2)))
            .border(1.dp, accent.copy(alpha = 0.28f), shape).tap(onClick)
    ) {
        ModuleTileArtwork(accent, Modifier.fillMaxWidth().height(112.dp).align(Alignment.TopEnd))
        Box(Modifier.fillMaxWidth().height(3.dp).background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.95f), accent.copy(alpha = 0.05f)))))
        Column(Modifier.fillMaxWidth().padding(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(43.dp).clip(RoundedCornerShape(15.dp))
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.10f))))
                    .border(1.dp, accent.copy(alpha = 0.36f), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                    Icon24(icon, accent, 21.dp)
                }
                Spacer(Modifier.weight(1f))
                if (live) PulseDot(accent, true, 7.dp)
                else Icon24(Ic.ChevronD, accent.copy(alpha = 0.85f), 16.dp, Modifier.graphicsLayer { rotationZ = -90f })
            }
            Spacer(Modifier.height(16.dp))
            Text(title, color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Mut, fontSize = AppType.caption, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HomeActivityAlerts(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) { delay(5_000L); revision++ }
    }
    val events = remember(revision) { AlertHistoryStore.load(context, 5) }
    val active = remember(revision) { ActiveAlertStore.load(context) }
    fun time(ts: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts))
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ACTIVITY & ALERTS", color = Red, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
                modifier = Modifier.weight(1f))
            Text(if (active.isEmpty()) "ALL CLEAR" else "${active.size} ACTIVE", color = if (active.isEmpty()) Green else Amber,
                fontSize = AppType.micro, fontWeight = FontWeight.Bold)
        }
        Panel(Modifier.fillMaxWidth().tap(onOpen)) {
            Text("Active alerts", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold)
            if (active.isEmpty()) {
                Text("No active alerts", color = Green, fontSize = AppType.small, modifier = Modifier.padding(top = 5.dp))
            } else active.take(3).forEach { alert ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                    PulseDot(if (alert.severity == "critical") Err else Amber, true, 7.dp)
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(alert.server, color = Txt, fontSize = AppType.small, fontWeight = FontWeight.SemiBold)
                        Text(alert.message, color = Mut, fontSize = AppType.small)
                    }
                    Text(time(alert.timestamp), color = Dim, fontSize = AppType.micro)
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Text("Recent activity", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp))
            if (events.isEmpty()) {
                Text("No recent events recorded", color = Mut, fontSize = AppType.small, modifier = Modifier.padding(top = 5.dp))
            } else events.take(3).forEach { event ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 4.dp).size(7.dp).clip(CircleShape).background(
                        when { event.recovered -> Green; event.severity == "critical" -> Err; else -> Amber }))
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(event.server, color = Txt, fontSize = AppType.small, fontWeight = FontWeight.SemiBold)
                        Text(event.message, color = Mut, fontSize = AppType.small)
                        Text(if (event.recovered) "RECOVERED" else event.severity.uppercase(),
                            color = if (event.recovered) Green else if (event.severity == "critical") Err else Amber,
                            fontSize = AppType.micro, fontWeight = FontWeight.Bold)
                    }
                    Text(time(event.timestamp), color = Dim, fontSize = AppType.micro)
                }
            }
            Text("View all activity  →", color = Red, fontSize = AppType.small, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 12.dp))
        }
    }
}

@Composable
fun Home(servers: List<Server>, expanded: Int?, onExpand: (Int?) -> Unit, onOpen: (Int) -> Unit, onEdit: (Int) -> Unit,
         onDelete: (Int) -> Unit, onAdd: () -> Unit, onSettings: () -> Unit, onIntegrations: () -> Unit, onUsers: () -> Unit,
         onLiveUsers: () -> Unit, onAnalytics: () -> Unit, onActivity: () -> Unit, onSeerrRequests: () -> Unit,
         onServerManagement: () -> Unit, serverManagementPage: Boolean = false, onBack: () -> Unit = {}, updateAvailable: Boolean = false,
         onAbout: () -> Unit = {}) {
    val context = LocalContext.current
    val status = remember { mutableStateMapOf<String, Int>() }
    val groupPreferences = remember(context) {
        context.getSharedPreferences("fleet_preferences", android.content.Context.MODE_PRIVATE)
    }
    var selectedGroup by remember(groupPreferences) {
        mutableStateOf(groupPreferences.getString("selected_group", "All groups") ?: "All groups")
    }
    var groupMenuExpanded by remember { mutableStateOf(false) }
    fun keyOf(i: Int, sv: Server) = "$i|" + sv.url.trim().trimEnd('/').lowercase()

    // Keep fleet health current without blocking the UI; concurrency is bounded for larger installations.
    LaunchedEffect(servers) {
        while (true) {
            val gate = Semaphore(4)
            coroutineScope {
                servers.mapIndexed { index, server ->
                    async {
                        gate.withPermit {
                            val serverKey = keyOf(index, server)
                            try {
                                withContext(Dispatchers.IO) { fetch(server.url, server.token) }
                                status[serverKey] = 1
                                FleetPresenceStore.recordSuccess(context, server)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                status[serverKey] = 2
                            }
                        }
                    }
                }.awaitAll()
            }
            delay(10_000L)
        }
    }

    val groups = servers.map { it.group.trim().ifEmpty { "Ungrouped" } }.distinct().sorted()
    LaunchedEffect(selectedGroup) {
        groupPreferences.edit().putString("selected_group", selectedGroup).apply()
    }
    LaunchedEffect(groups) {
        if (selectedGroup != "All groups" && selectedGroup !in groups) selectedGroup = "All groups"
    }
    val visibleServers = servers.mapIndexed { index, server -> index to server }
        .filter { (_, server) -> selectedGroup == "All groups" || server.group.trim().ifEmpty { "Ungrouped" } == selectedGroup }
    val codes = servers.mapIndexed { i, sv -> status[keyOf(i, sv)] ?: 0 }
    val online = codes.count { it == 1 }
    val offline = codes.count { it == 2 }
    val checking = codes.any { it == 0 }
    val availability = if (online + offline == 0) "–" else "${(online * 100f / (online + offline)).roundToInt()}%"
    val healthTitle = when {
        servers.isEmpty() -> "Your overview starts here"
        offline > 0 -> "${offline} ${if (offline == 1) "server needs" else "servers need"} attention"
        checking -> "Checking your servers"
        else -> "Everything is running smoothly"
    }
    val healthSubtitle = when {
        servers.isEmpty() -> "Connect a server to start seeing clear, useful health information."
        offline > 0 -> "Some servers are not responding. Open Server management to review them."
        checking -> "We're checking your connected servers and updating their status."
        else -> "Your connected infrastructure is online. We'll let you know if anything changes."
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Bg).systemBarsPadding()) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Brush.radialGradient(listOf(Red.copy(alpha = 0.11f), Color.Transparent)),
                radius = size.width * 0.92f, center = Offset(size.width * 1.03f, size.height * 0.03f))
            drawCircle(Brush.radialGradient(listOf(Blue.copy(alpha = 0.09f), Color.Transparent)),
                radius = size.width * 0.78f, center = Offset(-size.width * 0.12f, size.height * 0.56f))
            val stars = listOf(Offset(0.13f,0.10f), Offset(0.82f,0.18f), Offset(0.68f,0.43f),
                Offset(0.91f,0.67f), Offset(0.18f,0.82f), Offset(0.48f,0.93f))
            stars.forEachIndexed { i, p ->
                drawCircle(Color.White.copy(alpha = if (i % 2 == 0) 0.25f else 0.13f),
                    radius = if (i % 3 == 0) 1.7.dp.toPx() else 1.dp.toPx(),
                    center = Offset(size.width * p.x, size.height * p.y))
            }
        }
        val wideLayout = maxWidth >= 720.dp
        Column(
            Modifier.widthIn(max = 1100.dp).fillMaxHeight().fillMaxWidth()
                .align(Alignment.TopCenter).verticalScroll(rememberScrollState())
        ) {
            HubHeader(
                onSettings = onSettings,
                onBack = if (serverManagementPage) onBack else null,
                trailing = {
                    if (!serverManagementPage) {
                        val activeCount = remember { mutableIntStateOf(0) }
                        LaunchedEffect(Unit) {
                            while (true) {
                                activeCount.intValue = ActiveAlertStore.load(context).size
                                delay(5_000L)
                            }
                        }
                        ActivityNotificationButton(activeCount.intValue + if (updateAvailable) 1 else 0, onActivity)
                    }
                },
                showSettings = true
            )
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                if (!serverManagementPage) {
                    Column(Modifier.padding(top = 9.dp, bottom = 1.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("YOUR SPACE", color = Red, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                        Text("Overview", color = Txt, fontSize = AppType.displaySmall, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.7).sp)
                        Text("A clear picture of what's happening across your systems.", color = Mut, fontSize = AppType.small)
                    }

                    FleetHeroCard(
                        online = online,
                        offline = offline,
                        checking = codes.count { it == 0 },
                        total = servers.size,
                        title = healthTitle,
                        subtitle = healthSubtitle,
                        modifier = Modifier.fillMaxWidth().staggerIn(0)
                    )

                    Row(Modifier.fillMaxWidth().staggerIn(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryStat("Servers", servers.size.toString(), Txt, Modifier.weight(1f))
                        SummaryStat("Online", online.toString(), Green, Modifier.weight(1f))
                        SummaryStat("Needs attention", offline.toString(), if (offline > 0) Err else Txt, Modifier.weight(1.2f))
                    }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Your servers", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.Bold)
                            Text(if (servers.isEmpty()) "No connections yet" else "$online online · $offline offline · $availability availability",
                                color = Dim, fontSize = AppType.caption)
                        }
                        TextButton(onClick = onServerManagement) { Text("Manage", color = Red, fontWeight = FontWeight.SemiBold) }
                    }
                    if (servers.isEmpty()) {
                        Panel(Modifier.fillMaxWidth().staggerIn(2)) {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Box(Modifier.size(58.dp).clip(RoundedCornerShape(19.dp)).background(Surf2), contentAlignment = Alignment.Center) {
                                    Icon24(Ic.Server, Blue, 27.dp)
                                }
                                Text("Connect your first server", color = Txt, fontSize = AppType.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Add your Allerion monitoring service to see live performance, alerts and history here.",
                                    color = Mut, fontSize = AppType.small, textAlign = TextAlign.Center, lineHeight = 18.sp)
                                Button(
                                    onClick = onAdd,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)
                                ) {
                                    Icon24(Ic.Plus, Color.White, 17.dp)
                                    Spacer(Modifier.width(7.dp))
                                    Text("Add a server")
                                }
                            }
                        }
                    } else {
                        visibleServers.take(3).forEach { (i, sv) ->
                            key(keyOf(i, sv)) {
                                ServerCard(
                                    sv, keyOf(i, sv), expanded == i,
                                    { onExpand(if (expanded == i) null else i) },
                                    { onOpen(i) }, { onEdit(i) }, { onDelete(i) },
                                    { status[keyOf(i, sv)] = it; if (it == 1) FleetPresenceStore.recordSuccess(context, sv) },
                                    Modifier.staggerIn(i + 2), FleetPresenceStore.lastSeen(context, sv)
                                )
                            }
                        }
                        if (servers.size > 3) {
                            TextButton(onClick = onServerManagement, modifier = Modifier.align(Alignment.End)) {
                                Text("View all ${servers.size} servers", color = Red)
                            }
                        }
                    }


                } else {
                    Column(Modifier.padding(top = 9.dp, bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("INFRASTRUCTURE", color = Red, fontSize = AppType.micro, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Server management", color = Txt, fontSize = AppType.displaySmall, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.7).sp)
                                Text("Manage connections and inspect server health.", color = Mut, fontSize = AppType.small)
                            }
                            IconBtn(Ic.Plus, "Add server", plain = false, onClick = onAdd)
                        }
                    }

                    Panel(Modifier.fillMaxWidth().tap(onIntegrations)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Blue.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center) { Icon24(Ic.Plug, Blue, 20.dp) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("Integration center", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.SemiBold)
                                Text("Connect Allerion with your services and devices.", color = Mut, fontSize = AppType.small)
                            }
                            Icon24(Ic.ChevronD, Dim, 18.dp, Modifier.graphicsLayer { rotationZ = -90f })
                        }
                    }

                    if (servers.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().staggerIn(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SummaryStat("Servers", servers.size.toString(), Txt, Modifier.weight(1f))
                            SummaryStat("Online", online.toString(), Green, Modifier.weight(1f))
                            SummaryStat("Offline", offline.toString(), if (offline > 0) Err else Txt, Modifier.weight(1f))
                            SummaryStat("Availability", availability, Txt, Modifier.weight(1.2f))
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Connected servers", color = Txt, fontSize = AppType.bodyStrong, fontWeight = FontWeight.Bold)
                            Text("${visibleServers.size} of ${servers.size} servers", color = Dim, fontSize = AppType.caption)
                        }
                        if (groups.size > 1) {
                            Box {
                                OutlinedButton(
                                    onClick = { groupMenuExpanded = true },
                                    shape = RoundedCornerShape(13.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Surf2, contentColor = Txt)
                                ) {
                                    Text(selectedGroup, color = Txt, fontSize = AppType.small)
                                    Spacer(Modifier.width(6.dp))
                                    Icon24(Ic.ChevronD, Mut, 16.dp)
                                }
                                DropdownMenu(expanded = groupMenuExpanded, onDismissRequest = { groupMenuExpanded = false }) {
                                    DropdownMenuItem(text = { Text("All groups") }, onClick = { selectedGroup = "All groups"; groupMenuExpanded = false })
                                    groups.forEach { group ->
                                        DropdownMenuItem(text = { Text(group) }, onClick = { selectedGroup = group; groupMenuExpanded = false })
                                    }
                                }
                            }
                        }
                    }

                    if (servers.isEmpty()) {
                        Panel(Modifier.staggerIn(2)) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Box(Modifier.size(58.dp).clip(RoundedCornerShape(19.dp)).background(Surf2), contentAlignment = Alignment.Center) {
                                    Icon24(Ic.Server, Blue, 27.dp)
                                }
                                Text("No servers connected", color = Txt, fontSize = AppType.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Add a server to begin monitoring its health and performance.", color = Mut,
                                    fontSize = AppType.small, textAlign = TextAlign.Center)
                                Button(onClick = onAdd, shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color.White)) {
                                    Icon24(Ic.Plus, Color.White, 17.dp); Spacer(Modifier.width(7.dp)); Text("Add a server")
                                }
                            }
                        }
                    } else if (visibleServers.isEmpty()) {
                        Panel { Text("No servers in this group.", color = Mut, fontSize = AppType.body) }
                    } else if (wideLayout) {
                        visibleServers.chunked(2).forEachIndexed { rowIndex, pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEachIndexed { columnIndex, entry ->
                                    val (i, sv) = entry
                                    key(keyOf(i, sv)) {
                                        ServerCard(sv, keyOf(i, sv), expanded == i,
                                            { onExpand(if (expanded == i) null else i) }, { onOpen(i) }, { onEdit(i) }, { onDelete(i) },
                                            { status[keyOf(i, sv)] = it; if (it == 1) FleetPresenceStore.recordSuccess(context, sv) },
                                            Modifier.weight(1f).staggerIn(rowIndex * 2 + columnIndex + 2), FleetPresenceStore.lastSeen(context, sv))
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        visibleServers.forEach { (i, sv) ->
                            key(keyOf(i, sv)) {
                                ServerCard(sv, keyOf(i, sv), expanded == i,
                                    { onExpand(if (expanded == i) null else i) }, { onOpen(i) }, { onEdit(i) }, { onDelete(i) },
                                    { status[keyOf(i, sv)] = it; if (it == 1) FleetPresenceStore.recordSuccess(context, sv) },
                                    Modifier.staggerIn(i + 2), FleetPresenceStore.lastSeen(context, sv))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(36.dp))
            }
        }
    }
}
@Composable
fun RefreshPanel() {
    val ctx = LocalContext.current
    Panel {
        Label("Refresh interval"); Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 5, 10, 30).forEach { s ->
                Chip("${s}s", AppSettings.refreshMs == s * 1000L) {
                    AppSettings.refreshMs = s * 1000L
                    ctx.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).edit().putLong("refresh_ms", s * 1000L).apply()
                }
            }
        }
        Spacer(Modifier.height(8.dp)); Text("How often live readings update. Graph history is recorded by the server regardless.", fontSize = AppType.small, color = Dim)
    }
}

@Composable
fun AboutPanel() {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoMark(54.dp); Spacer(Modifier.width(14.dp))
            Column {
                Text("ALLERION", fontSize = AppType.title, fontWeight = FontWeight.Bold, color = Txt, letterSpacing = 2.sp)
                Text("by ALLERIA LABS", fontSize = AppType.small, color = Mut)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(TAGLINE, fontSize = AppType.body, color = Mut)
        Spacer(Modifier.height(8.dp))
        KV("Category", "Home & Server Monitoring")
        KV("Version", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")")
        KV("History and energy totals", "Stored on your server")
    }
}

@Composable
fun ReportExportPanel(sv: Server) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingReport by remember { mutableStateOf<String?>(null) }
    var pendingPdf by remember { mutableStateOf<ByteArray?>(null) }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) {
            try {
                val report = pendingReport ?: error("Report data is unavailable.")
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(report) }
                    ?: error("Could not create the CSV file.")
                status = "Seven-day CSV report saved successfully."
            } catch (error: Exception) {
                status = "CSV export failed: " + (error.message ?: "Unable to write file.")
            }
        }
        busy = false
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            try {
                val pdf = pendingPdf ?: error("PDF report data is unavailable.")
                context.contentResolver.openOutputStream(uri)?.use { it.write(pdf) }
                    ?: error("Could not create the PDF file.")
                status = "Seven-day PDF report saved successfully."
            } catch (error: Exception) {
                status = "PDF export failed: " + (error.message ?: "Unable to write file.")
            }
        }
        busy = false
    }

    fun prepareReport(asPdf: Boolean) {
        busy = true
        status = null
        scope.launch {
            try {
                val report = withContext(Dispatchers.IO) { buildMonitoringReport(sv) }
                val safeName = sv.name.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "server" }
                if (asPdf) {
                    pendingPdf = withContext(Dispatchers.IO) { PdfReport.render("ALLERION · 7-day report", report) }
                    pdfLauncher.launch("ALLERION-" + safeName + "-7d.pdf")
                    status = "Choose where to save the PDF report."
                } else {
                    pendingReport = report
                    csvLauncher.launch("ALLERION-" + safeName + "-7d.csv")
                    status = "Choose where to save the CSV report."
                }
            } catch (error: Exception) {
                status = friendlyError(error)
                busy = false
            }
        }
    }

    Panel {
        Label("Monitoring report")
        Spacer(Modifier.height(6.dp))
        Text("Export seven days of timestamped CPU, memory, temperature, network, power, GPU and storage readings, plus daily energy totals when available.", color = Mut, fontSize = AppType.small)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { prepareReport(false) }, Modifier.weight(1f).height(48.dp).border(1.dp, Line, RoundedCornerShape(15.dp)), enabled = !busy,
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Surf2, contentColor = Txt),
                border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                Text(if (busy) "Preparing…" else "Export CSV")
            }
            OutlinedButton(onClick = { prepareReport(true) }, Modifier.weight(1f).height(48.dp).border(1.dp, Line, RoundedCornerShape(15.dp)), enabled = !busy,
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Surf2, contentColor = Mut),
                border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                Text("Export PDF", color = Txt)
            }
        }
        status?.let { Text(it, color = if (it.contains("saved successfully")) Green else Amber, fontSize = AppType.small) }
    }
}

@Composable
fun HubSettings(onRestore: (List<Server>) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var backupPassword by remember { mutableStateOf("") }
    var backupAction by remember { mutableStateOf<String?>(null) }
    var backupPayload by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<List<Server>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var alertsEnabled by remember {
        mutableStateOf(context.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE).getBoolean("alerts_enabled", false))
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            alertsEnabled = true
            AlertScheduler.setEnabled(context, true)
        } else {
            alertsEnabled = false
            AlertScheduler.setEnabled(context, false)
            message = "Notifications are not enabled. Allow ALLERION notifications in Android settings to receive alerts."
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            try {
                val payload = backupPayload ?: error("Backup data is unavailable.")
                context.contentResolver.openOutputStream(uri)?.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                    ?: error("Could not create the backup file.")
                message = "Encrypted backup saved successfully."
            } catch (error: Exception) {
                message = "Backup failed: " + (error.message ?: "Unable to write file.")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                backupPayload = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not read the selected file.")
                backupAction = "restore"
            } catch (error: Exception) {
                message = "Could not open backup: " + (error.message ?: "Unknown error.")
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.ChevronL, "Back to servers", onClick = onBack)
            Text("Settings", fontSize = AppType.section, fontWeight = FontWeight.Bold, color = Txt)
        }
        RefreshPanel()
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("Smart health alerts")
                    Spacer(Modifier.height(4.dp))
                    Text("Check registered servers every 15 minutes. Choose alert categories below for availability, resource thresholds, Docker container failures and newly detected LAN devices.", color = Mut, fontSize = AppType.small)
                }
                Switch(checked = alertsEnabled, onCheckedChange = { enabled ->
                    if (!enabled) {
                        alertsEnabled = false
                        AlertScheduler.setEnabled(context, false)
                    } else if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        alertsEnabled = true
                        AlertScheduler.setEnabled(context, true)
                    }
                })
            }
            Spacer(Modifier.height(8.dp))
            Text("Alerts are transition-based and include recovery notifications. Customize thresholds and review recent events below.", color = Dim, fontSize = AppType.caption)
        }
        AlertSettingsPanel()
        Panel {
            Label("Server backup and restore")
            Spacer(Modifier.height(6.dp))
            Text("Create a password-protected backup of your server names, addresses and access tokens. The backup can be restored on another ALLERION installation.", color = Mut, fontSize = AppType.body)
            Spacer(Modifier.height(12.dp))
            Button({ backupPassword = ""; backupAction = "export" }, Modifier.fillMaxWidth().height(48.dp).border(1.dp, Line, RoundedCornerShape(15.dp)),
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Surf2, contentColor = Txt),
                border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                Text("Create encrypted backup")
            }
            OutlinedButton({ importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                Modifier.fillMaxWidth().height(48.dp).border(1.dp, Line, RoundedCornerShape(15.dp)), shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Surf2, contentColor = Mut),
                border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                Text("Restore from backup", color = Txt)
            }
            Text("Keep the backup password safe. It cannot be recovered if lost. Exported backup files contain encrypted credentials.", color = Dim, fontSize = AppType.caption)
            message?.let { Spacer(Modifier.height(8.dp)); Text(it, color = if (it.startsWith("Encrypted")) Green else Amber, fontSize = AppType.small) }
        }
    }

    if (backupAction != null) {
        AlertDialog(
            onDismissRequest = { backupAction = null; backupPassword = "" },
            title = { Text(if (backupAction == "export") "Protect your backup" else "Unlock backup", color = Txt) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (backupAction == "export") "Set a password with at least 8 characters. You will need it to restore this backup." else "Enter the password used when this backup was created.", color = Mut)
                    OutlinedTextField(
                        value = backupPassword,
                        onValueChange = { backupPassword = it },
                        label = { Text("Backup password") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        if (backupAction == "export") {
                            val servers = loadServers(context.getSharedPreferences("cfg", android.content.Context.MODE_PRIVATE))
                            backupPayload = BackupManager.encrypt(servers, backupPassword.toCharArray())
                            backupAction = null
                            exportLauncher.launch("ALLERION-backup.json")
                        } else {
                            val restored = BackupManager.decrypt(backupPayload ?: error("Backup file is missing."), backupPassword.toCharArray())
                            pendingRestore = restored
                            backupAction = null
                        }
                        backupPassword = ""
                    } catch (error: Exception) {
                        message = error.message ?: "Backup operation failed."
                    }
                }) { Text(if (backupAction == "export") "Continue" else "Unlock", color = Red) }
            },
            dismissButton = { TextButton(onClick = { backupAction = null; backupPassword = "" }) { Text("Cancel", color = Mut) } },
            containerColor = Surf2,
            titleContentColor = Txt,
            textContentColor = Mut
        )
    }

    pendingRestore?.let { restored ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Replace saved servers?", color = Txt) },
            text = { Text("This backup contains " + restored.size + " server(s). Restoring will replace the current server list on this device. This does not change or delete anything on the monitoring servers.", color = Mut) },
            confirmButton = {
                TextButton(onClick = {
                    onRestore(restored)
                    pendingRestore = null
                    message = "Server list restored. Reopen a server to reconnect."
                }) { Text("Replace servers", color = Red) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel", color = Mut) } },
            containerColor = Surf2,
            titleContentColor = Txt,
            textContentColor = Mut
        )
    }
}

@Composable
fun EditServer(sv: Server?, onSave: (Server) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(sv?.name ?: "") }
    var addr by remember { mutableStateOf(sv?.url?.removePrefix("http://") ?: "") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var setupToken by remember { mutableStateOf("") }
    // Existing legacy credentials are retained privately for one-time account migration.
    var legacyToken by remember { mutableStateOf(sv?.token?.takeUnless { it.startsWith("bearer:") } ?: "") }
    var sessionToken by remember { mutableStateOf(sv?.token?.takeIf { it.startsWith("bearer:") } ?: "") }
    var group by remember { mutableStateOf(sv?.group ?: "Ungrouped") }
    val categories = listOf("Media", "Security", "Front-end", "Back-end", "Productivity", "Others")
    var category by remember { mutableStateOf(sv?.category?.takeIf { it in categories } ?: "Others") }
    var categoryExpanded by remember { mutableStateOf(false) }
    var setupRequired by remember { mutableStateOf<Boolean?>(null) }
    var testing by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    fun clean(): String {
        var c = addr.trim().trimEnd('/')
        if (!c.startsWith("http")) c = "http://$c"
        return c
    }
    fun valid(): Boolean = try { java.net.URL(clean()).host.isNotEmpty() } catch (e: Exception) { false }
    fun connectAndAuthenticate(): String {
        if (username.isNotBlank() && password.isNotBlank()) {
            val status = ApiClient.getPublicJson(clean(), "/api/auth/status")
            val response = if (status.optBoolean("setup_required", false)) {
                val bootstrap = legacyToken.ifBlank { setupToken.trim() }
                if (bootstrap.isBlank()) throw ApiException("First-time setup needs the existing server setup credential once.")
                ApiClient.postPublicJson(clean(), "/api/auth/setup", org.json.JSONObject()
                    .put("username", username.trim()).put("password", password).put("setup_token", bootstrap))
            } else {
                ApiClient.postPublicJson(clean(), "/api/auth/login", org.json.JSONObject()
                    .put("username", username.trim()).put("password", password))
            }
            return "bearer:" + response.getString("access_token")
        }
        if (sessionToken.isNotBlank()) return sessionToken
        if (legacyToken.isNotBlank()) return legacyToken
        throw ApiException("Enter your username and password to sign in.")
    }
    Column(Modifier.fillMaxSize().background(Bg).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.ChevronL, "Back", onClick = onCancel)
            Text(if (sv == null) "Add server" else "Edit server", fontSize = AppType.section, fontWeight = FontWeight.Bold, color = Txt)
        }
        Text("Connect with your Allerion account. Each person can have their own login.", color = Mut, fontSize = AppType.body)
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Server name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(group, { group = it }, label = { Text("Group / location") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { categoryExpanded = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.Start) {
                                Text("SERVER CATEGORY", color = Mut, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(category, color = Txt, fontSize = AppType.body, fontWeight = FontWeight.SemiBold)
                            }
                            Text("⌄", color = Red, fontSize = 20.sp)
                        }
                    }
                    DropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                        categories.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { category = option; categoryExpanded = false }) }
                    }
                }
                OutlinedTextField(addr, { addr = it; test = null }, label = { Text("Server address") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(username, { username = it; test = null }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                OutlinedTextField(password, { password = it; test = null }, label = { Text("Password (12 characters minimum)") }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                if (sv == null || legacyToken.isBlank()) {
                    OutlinedTextField(setupToken, { setupToken = it }, label = { Text("One-time setup token (first account only)") }, singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
                }
                Text("The long server token is only needed once when creating the first administrator. After that, sign in with your own password.", color = Dim, fontSize = AppType.caption)
                Text("Security: this server currently uses HTTP. Use password sign-in only on a trusted private network; enable HTTPS before remote access.", color = Amber, fontSize = AppType.caption)
            }
        }
        test?.let { (ok, msg) -> StateMessage(msg, !ok) }
        OutlinedButton({
            if (!valid()) { test = false to "Invalid server address."; return@OutlinedButton }
            testing = true
            test = null
            scope.launch {
                try {
                    val credential = withContext(Dispatchers.IO) { connectAndAuthenticate() }
                    val j = withContext(Dispatchers.IO) { fetch(clean(), credential) }
                    sessionToken = credential
                    test = true to "Connected to ${j.str("host").ifEmpty { "server" }}. Your login is ready to save."
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { test = false to friendlyError(e) }
                finally { testing = false }
            }
        }, Modifier.fillMaxWidth().height(50.dp), enabled = addr.isNotBlank() && !testing, shape = RoundedCornerShape(14.dp)) {
            Text(if (testing) "Signing in…" else "Sign in & test connection", color = Txt)
        }
        Button({
            if (!valid()) test = false to "Invalid server address."
            else if (sessionToken.isBlank() && legacyToken.isBlank()) test = false to "Sign in and test the connection before saving."
            else onSave(Server(name.trim().ifEmpty { "My server" }, clean(), sessionToken.ifBlank { legacyToken }, group.trim().ifEmpty { "Ungrouped" }, category))
        }, Modifier.fillMaxWidth().height(52.dp), enabled = addr.isNotBlank() && (sessionToken.isNotBlank() || legacyToken.isNotBlank()), shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Txt)) { Text("Save server", fontWeight = FontWeight.SemiBold) }
        if (sv != null) OutlinedButton(onDelete, Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) { Text("Remove server", color = Err) }
        TextButton(onCancel, Modifier.fillMaxWidth()) { Text("Cancel", color = Mut) }
    }
}
