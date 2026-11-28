package dev.aster.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aster.app.R
import dev.aster.app.data.AsterState
import dev.aster.app.data.SubPage
import dev.aster.app.data.Tab
import dev.aster.app.data.fmtSize
import dev.aster.app.data.protocolLabel
import dev.aster.app.theme.LocalAster
import java.util.Locale

@Composable
fun HomeScreen(
    state: AsterState,
    onOpen: (Tab, SubPage?) -> Unit,
    onConnectRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAster.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
    ) {
        BrandHeader()
        Spacer(Modifier.height(42.dp))
        StageCard(state, onConnectRequest)
        Spacer(Modifier.height(24.dp))
        TrafficCard(state)
        Spacer(Modifier.height(20.dp))
        StatsGrid(state)
        Spacer(Modifier.height(20.dp))
        QuickActions(onOpen)
        Text(
            text = if (state.connected) "流量经本机 TUN 转发，数据来自内核" else "未连接时不会接管系统流量",
            color = c.t2,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
            textAlign = TextAlign.Center,
            style = TextStyle(fontSize = 12.sp),
        )
    }
}

@Composable
private fun BrandHeader() {
    val c = LocalAster.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        AsterIcon(R.drawable.ic_aster, c.ac, 22.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Aster",
            color = c.t1,
            style = TextStyle(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
            ),
        )
    }
}

@Composable
private fun StageCard(state: AsterState, onConnectRequest: () -> Unit) {
    val c = LocalAster.current
    val on = state.connected
    val starting = state.starting
    val node = state.currentNode()
    val title = when {
        starting -> "连接中"
        on && node != null -> node.name.substringBefore(" ")
        on -> "已连接"
        else -> "未连接"
    }
    val subtitle = when {
        starting -> "正在建立 VPN 通道"
        on && node != null -> "已连接，${node.name}"
        on -> "已连接，系统流量经 TUN 转发"
        node == null -> "暂无节点，先导入订阅"
        else -> "点击连接后使用代理"
    }
    val coreLine = if (state.coreReady) {
        "Mihomo ${state.coreVersion} 运行中"
    } else {
        state.coreError ?: "内核启动中"
    }

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(if (on) c.acs else c.muted)
    ) {
        OrbRings(
            Modifier.matchParentSize(),
            accent = c.ac,
            secondary = c.t2,
        )
        Column(Modifier.padding(start = 20.dp, end = 18.dp, top = 20.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(if (state.coreReady) c.ac else c.bc)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = coreLine,
                    color = c.on.copy(alpha = 0.78f),
                    style = TextStyle(fontSize = 12.sp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                color = c.on,
                style = TextStyle(
                    fontSize = 48.sp,
                    lineHeight = 56.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-1).sp,
                ),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = c.on.copy(alpha = 0.78f),
                modifier = Modifier.widthIn(max = 240.dp),
                style = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
            )
            if (node != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tag(protocolLabel(node.type))
                    if (node.delay != null) {
                        Spacer(Modifier.width(10.dp))
                        MonoText(
                            text = node.delay.toString(),
                            size = 24,
                            color = c.on,
                            weight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "ms 延迟",
                            color = c.on.copy(alpha = 0.78f),
                            modifier = Modifier.padding(bottom = 2.dp),
                            style = TextStyle(fontSize = 13.sp),
                        )
                    }
                }
            }
            if (state.vpnError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "连接失败：${state.vpnError}",
                    color = c.dg,
                    style = TextStyle(fontSize = 12.sp),
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Segmented(
                    options = listOf("规则", "全局", "直连"),
                    selected = state.modeLabel,
                    onSelect = { state.setMode(it) },
                    modifier = Modifier.weight(1f),
                    variant = SegVariant.OnStage,
                )
                Spacer(Modifier.width(10.dp))
                AsterButton(
                    text = if (starting) "连接中" else if (on) "断开" else "连接",
                    onClick = onConnectRequest,
                    style = if (on) BtnStyle.Normal else BtnStyle.Primary,
                    onStage = true,
                    height = 48.dp,
                    enabled = !starting,
                    modifier = Modifier.width(96.dp),
                )
            }
        }
    }
}

@Composable
private fun OrbRings(
    modifier: Modifier,
    accent: Color,
    secondary: Color,
) {
    Canvas(modifier) {
        val s = size.width / 360f
        val cx = size.width - 50f * s
        val cy = 62f * s
        val stroke = 1.dp.toPx()
        val radii = listOf(46f, 92f, 150f, 212f)
        radii.forEachIndexed { index, r ->
            drawCircle(
                color = accent.copy(alpha = 0.28f),
                radius = r * s,
                center = Offset(cx, cy),
                style = Stroke(
                    width = stroke,
                    pathEffect = if (index == 2) {
                        PathEffect.dashPathEffect(floatArrayOf(2f * s, 6f * s))
                    } else {
                        null
                    },
                ),
            )
        }
        drawCircle(accent, 4f * s, Offset(cx - 65f * s, cy + 65f * s))
        drawCircle(secondary, 2.5f * s, Offset(cx - 141f * s, cy - 51f * s))
    }
}

@Composable
private fun TrafficCard(state: AsterState) {
    val c = LocalAster.current
    val t = state.traffic
    val on = state.connected
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(c.card)
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            TrafficValue("下载", c.ac, t.lastDown, on, Modifier.weight(1f))
            TrafficValue("上传", c.t2, t.lastUp, on, Modifier.weight(1f))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Sm("实时速率 · 近 60 秒")
            Sm("纵轴上限 16 MB/s")
        }
        TrafficChart(
            down = t.down,
            up = t.up,
            connected = on,
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .padding(top = 6.dp),
        )
    }
}

@Composable
private fun TrafficValue(
    label: String,
    dotColor: Color,
    value: Float,
    on: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = LocalAster.current
    val animated by animateFloatAsState(
        targetValue = if (on) value else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 160f),
        label = "rate",
    )
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(dotColor)
            Spacer(Modifier.width(6.dp))
            Sm(label)
        }
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
            MonoText(
                text = String.format(Locale.US, "%.1f", animated),
                size = 32,
                color = c.t1,
                weight = FontWeight.SemiBold,
            )
            Text(
                text = " MB/s",
                color = c.t2,
                modifier = Modifier.padding(bottom = 3.dp),
                style = TextStyle(fontSize = 13.sp),
            )
        }
    }
}

@Composable
private fun TrafficChart(
    down: List<Float>,
    up: List<Float>,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val c = LocalAster.current
    val targetDown = if (connected) down else List(down.size) { 0f }
    val targetUp = if (connected) up else List(up.size) { 0f }

    // Morph between samples instead of jumping once per second (M3 spatial motion).
    var fromDown by remember { mutableStateOf(targetDown) }
    var fromUp by remember { mutableStateOf(targetUp) }
    var toDown by remember { mutableStateOf(targetDown) }
    var toUp by remember { mutableStateOf(targetUp) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(targetDown, targetUp) {
        fromDown = blend(fromDown, toDown, progress.value)
        fromUp = blend(fromUp, toUp, progress.value)
        toDown = targetDown
        toUp = targetUp
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 900, easing = LinearOutSlowInEasing))
    }

    val drawDown = blend(fromDown, toDown, progress.value)
    val drawUp = blend(fromUp, toUp, progress.value)

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        for (f in listOf(0.25f, 0.5f, 0.75f)) {
            drawLine(
                color = c.bs,
                start = Offset(0f, h * f),
                end = Offset(w, h * f),
                strokeWidth = 1.dp.toPx(),
            )
        }
        fun points(values: List<Float>): List<Offset> {
            val n = values.size.coerceAtLeast(2)
            return (0 until n).map { i ->
                val v = values.getOrElse(i) { 0f }
                val y = h - 4.dp.toPx() - (v / 16f) * (h - 10.dp.toPx())
                Offset(i.toFloat() / (n - 1) * w, y)
            }
        }

        fun smoothPath(pts: List<Offset>): Path {
            val path = Path()
            path.moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val cur = pts[i]
                path.quadraticTo(prev.x, prev.y, (prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
            }
            path.lineTo(pts.last().x, pts.last().y)
            return path
        }

        val downPts = points(drawDown)
        val upPts = points(drawUp)

        val area = smoothPath(downPts)
        area.lineTo(w, h)
        area.lineTo(0f, h)
        area.close()
        drawPath(
            path = area,
            brush = Brush.verticalGradient(
                colors = listOf(c.ac.copy(alpha = 0.18f), c.ac.copy(alpha = 0f)),
            ),
        )
        drawPath(
            path = smoothPath(upPts),
            color = c.t2,
            style = Stroke(width = 1.5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
        drawPath(
            path = smoothPath(downPts),
            color = c.ac,
            style = Stroke(width = 2.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
        drawCircle(c.ac, 3.5.dp.toPx(), downPts.last())
    }
}

private fun blend(a: List<Float>, b: List<Float>, t: Float): List<Float> {
    if (a.size != b.size) return b
    return List(a.size) { i -> a[i] + (b[i] - a[i]) * t }
}

@Composable
private fun StatsGrid(state: AsterState) {
    val upTime = if (state.sessionStart > 0) {
        val minutes = ((System.currentTimeMillis() - state.sessionStart) / 60000).coerceAtLeast(0)
        if (minutes < 60) "$minutes 分" else "${minutes / 60} 时 ${minutes % 60} 分"
    } else {
        "—"
    }
    val memoryMb = state.memoryBytes / (1024 * 1024)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KvTile(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 8.dp),
                label = "本次流量",
                value = fmtSize(state.totalDown),
                small = "上传 ${fmtSize(state.totalUp)}",
                modifier = Modifier.weight(1f),
            )
            KvTile(
                shape = RoundedCornerShape(topStart = 8.dp, topEnd = 28.dp, bottomStart = 8.dp, bottomEnd = 8.dp),
                label = "活动连接",
                value = state.conns.size.toString(),
                small = "TCP ${state.tcpCount()}，UDP ${state.udpCount()}",
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KvTile(
                shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 28.dp, bottomEnd = 8.dp),
                label = "进程内存",
                value = if (memoryMb > 0) "$memoryMb MiB" else "—",
                small = "RSS · 含 Aster UI",
                modifier = Modifier.weight(1f),
            )
            KvTile(
                shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 8.dp, bottomEnd = 28.dp),
                label = "运行时间",
                value = upTime,
                small = if (state.coreReady) "内核已加载" else "未加载",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickActions(onOpen: (Tab, SubPage?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QaButton("代理节点", R.drawable.ic_network, Modifier.weight(1f)) {
                onOpen(Tab.Proxies, null)
            }
            QaButton("活动连接", R.drawable.ic_swap, Modifier.weight(1f)) {
                onOpen(Tab.Conns, null)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QaButton("应用分流", R.drawable.ic_layers, Modifier.weight(1f)) {
                onOpen(Tab.Settings, SubPage.Apps)
            }
            QaButton("更新配置", R.drawable.ic_refresh, Modifier.weight(1f)) {
                onOpen(Tab.Profiles, null)
            }
        }
    }
}

@Composable
private fun QaButton(
    label: String,
    iconId: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = LocalAster.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val radius by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (pressed) 14.dp else 28.dp,
        animationSpec = androidx.compose.animation.core.spring(stiffness = 600f),
        label = "qaRadius",
    )
    Box(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(radius))
            .background(c.card)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsterIcon(iconId, c.ac, 20.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                label,
                color = c.t1,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            )
        }
    }
}