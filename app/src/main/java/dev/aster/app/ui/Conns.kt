package dev.aster.app.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aster.app.data.AsterState
import dev.aster.app.data.Conn
import dev.aster.app.data.DialogSpec
import dev.aster.app.data.SheetSpec
import dev.aster.app.data.fmtSize
import dev.aster.app.theme.LocalAster

@Composable
fun ConnsScreen(state: AsterState, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    val conns = state.filteredConns()

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
    ) {
        H1("连接")
        Sm(
            "${state.conns.size} 条活动连接，下载 ${fmtSize(state.connDownTotal)}，上传 ${fmtSize(state.connUpTotal)}",
            Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        SearchField(
            value = state.connQuery,
            onValueChange = { state.connQuery = it },
            placeholder = "搜索域名或进程",
        )
        Spacer(Modifier.height(12.dp))
        Segmented(
            options = listOf("全部", "TCP", "UDP"),
            selected = state.connFilter,
            onSelect = { state.connFilter = it },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))

        if (conns.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Sm(if (state.conns.isEmpty()) "当前没有活动连接" else "没有匹配的连接")
            }
        } else {
            CardList(count = conns.size) { index, total ->
                val conn = conns[index]
                RowCard(
                    index = index,
                    count = total,
                    onClick = { state.sheet = SheetSpec.ConnDetail(conn) },
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = conn.host.ifBlank { "未知目标" },
                            color = c.t1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontSize = 15.sp),
                        )
                        Sm("${conn.proc} · ${state.protocolOfConn(conn)}，规则：${conn.rule}")
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        MonoText("↓ ${fmtSize(conn.down)}", 12, c.t2, FontWeight.Normal)
                        MonoText("↑ ${fmtSize(conn.up)}", 12, c.t2, FontWeight.Normal)
                    }
                    Tag(conn.proto)
                }
            }
        }
    }
}

@Composable
fun ConnDetailSheet(state: AsterState, conn: Conn) {
    val c = LocalAster.current
    Column {
        Text(
            "连接详情",
            color = c.t1,
            style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
        )
        Column(Modifier.padding(top = 12.dp)) {
            DetailRow("目标", conn.host)
            DetailRow("进程", conn.proc)
            DetailRow("协议", state.protocolOfConn(conn))
            DetailRow("类型", conn.proto)
            DetailRow("规则", conn.rule)
            DetailRow("链路", conn.chain)
            DetailRow("流量", "↓ ${fmtSize(conn.down)} · ↑ ${fmtSize(conn.up)}", mono = true)
            DetailRow("时长", conn.dur)
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AsterButton(
                text = "关闭",
                onClick = { state.sheet = null },
                modifier = Modifier.weight(1f),
            )
            AsterButton(
                text = "断开连接",
                onClick = {
                    state.dialog = DialogSpec(
                        title = "断开这条连接？",
                        message = "${conn.proc} 将在需要时重新建立连接。",
                        okText = "断开",
                        danger = true,
                        onOk = {
                            state.closeConn(conn.id)
                            state.sheet = null
                        },
                    )
                },
                style = BtnStyle.Danger,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    val c = LocalAster.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            label,
            color = c.t2,
            modifier = Modifier.width(72.dp),
            style = TextStyle(fontSize = 14.sp),
        )
        Text(
            value,
            color = c.t1,
            modifier = Modifier.weight(1f),
            style = TextStyle(
                fontSize = 14.sp,
                fontFamily = if (mono) Mono else null,
            ),
        )
    }
}