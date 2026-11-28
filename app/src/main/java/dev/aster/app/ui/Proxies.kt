package dev.aster.app.ui

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aster.app.data.AsterState
import dev.aster.app.data.GroupState
import dev.aster.app.data.ProxyNode
import dev.aster.app.data.SheetSpec
import dev.aster.app.data.protocolLabel
import dev.aster.app.theme.AsterMotion
import dev.aster.app.theme.LocalAster

@Composable
fun ProxiesScreen(state: AsterState, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    val group = state.groupInfo()
    val nodes = state.filteredNodes()

    LaunchedEffect(Unit) { state.refreshProxies() }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
    ) {
        H1("代理")
        Spacer(Modifier.height(12.dp))
        GroupSelector(state, group)
        Spacer(Modifier.height(10.dp))
        SearchField(
            value = state.proxyQuery,
            onValueChange = { state.proxyQuery = it },
            placeholder = "搜索节点",
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sm("${nodes.size} 个节点")
            Spacer(Modifier.weight(1f))
            Segmented(
                options = listOf("默认", "延迟"),
                selected = state.proxySort,
                onSelect = { state.proxySort = it },
                modifier = Modifier.width(132.dp),
                variant = SegVariant.Compact,
            )
            Spacer(Modifier.width(8.dp))
            AsterButton(
                text = "刷新",
                onClick = { state.refreshProxies() },
                small = true,
            )
            Spacer(Modifier.width(8.dp))
            AsterButton(
                text = if (state.busy) "测速中" else "测速",
                onClick = { state.testGroup() },
                small = true,
                enabled = !state.busy && group != null,
            )
        }
        Spacer(Modifier.height(12.dp))

        if (nodes.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Sm(if (group == null) "还没有代理组，先在「配置」里导入订阅" else "没有匹配的节点")
                    state.coreError?.let {
                        Spacer(Modifier.height(8.dp))
                        Sm("内核：$it")
                    }
                    Spacer(Modifier.height(12.dp))
                    AsterButton(
                        text = "重新加载节点",
                        onClick = { state.refreshProxies() },
                        small = true,
                    )
                }
            }
        } else {
            CardList(count = nodes.size) { index, total ->
                val node = nodes[index]
                val isCurrent = group?.now == node.name
                RowCard(
                    index = index,
                    count = total,
                    selected = isCurrent,
                    onClick = if (group != null && group.manual) {
                        { state.selectNode(group.name, node.name) }
                    } else {
                        null
                    },
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            node.name,
                            color = c.t1,
                            maxLines = 1,
                            style = TextStyle(fontSize = 15.sp),
                        )
                        Text(
                            text = protocolLabel(node.type),
                            color = c.t2,
                            style = TextStyle(fontSize = 12.sp, letterSpacing = 0.2.sp),
                        )
                    }
                    if (isCurrent) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isCurrent,
                            enter = androidx.compose.animation.fadeIn(tween(180)) +
                                androidx.compose.animation.scaleIn(
                                    initialScale = 0.8f,
                                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                                ),
                            exit = androidx.compose.animation.fadeOut(tween(120)),
                        ) {
                            Tag("当前")
                        }
                    }
                    LatencyBars(node.delay)
                    DelayText(node.delay)
                }
            }
        }

        if (group != null && !group.manual) {
            Text(
                text = "该代理组由内核自动选择（${group.type}），不能手动指定。",
                color = c.t2,
                modifier = Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp),
                style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            )
        }
    }
}

@Composable
private fun GroupSelector(state: AsterState, group: GroupState?) {
    val c = LocalAster.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(c.card)
            .clickableRow { state.sheet = SheetSpec.GroupPicker }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Sm("代理组")
            Text(
                text = group?.name ?: "无代理组",
                color = c.t1,
                style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            )
        }
        Sm(if (group != null) "${group.type} ▾" else "▾")
    }
}

@Composable
fun LatencyBars(delay: Int?) {
    val c = LocalAster.current
    val level = when {
        delay == null -> 0
        delay < 60 -> 4
        delay < 120 -> 3
        delay < 200 -> 2
        else -> 1
    }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(4) { i ->
            val on = i < level
            val color by androidx.compose.animation.animateColorAsState(
                targetValue = if (on) c.ac else c.bc,
                animationSpec = tween(220, easing = AsterMotion.emphasizedDecelerate),
                label = "barColor$i",
            )
            val height by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (on) 12.dp else 7.dp,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                label = "barHeight$i",
            )
            Box(
                Modifier
                    .width(4.dp)
                    .height(height)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun DelayText(delay: Int?) {
    val c = LocalAster.current
    if (delay == null) {
        MonoText("—", 14, c.t2, weight = FontWeight.Normal)
    } else {
        MonoText(
            text = "$delay ms",
            size = 14,
            color = if (delay < 100) c.ac else c.t1,
            weight = if (delay < 100) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
fun GroupPickerSheet(state: AsterState) {
    val c = LocalAster.current
    val current = state.groupInfo()
    Column {
        Text(
            text = "切换代理组",
            color = c.t1,
            style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
        )
        Sm("选择后将显示该组节点", Modifier.padding(top = 4.dp, bottom = 10.dp))
        if (state.groups.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Sm("当前配置没有代理组")
            }
        } else {
            CardList(count = state.groups.size) { index, total ->
                val group = state.groups[index]
                val selected = group.name == current?.name
                RowCard(
                    index = index,
                    count = total,
                    selected = selected,
                    onClick = {
                        state.chooseGroup(group.name)
                        state.sheet = null
                    },
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(group.name, color = c.t1, style = TextStyle(fontSize = 15.sp))
                        Sm("${group.type}，${group.all.size} 个节点，当前 ${group.now}")
                    }
                    if (selected) Tag("当前")
                }
            }
        }
    }
}