package dev.aster.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aster.app.data.AsterState
import dev.aster.app.data.DialogSpec
import dev.aster.app.data.Profile
import dev.aster.app.data.SheetSpec
import dev.aster.app.data.fmtProfileTime
import dev.aster.app.data.fmtSize
import dev.aster.app.theme.LocalAster
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfilesScreen(state: AsterState, onPickFile: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    val current = state.profiles.firstOrNull { it.id == state.activeId }
        ?: state.profiles.firstOrNull()

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
    ) {
        H1("配置")
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(c.card)
                .padding(18.dp),
        ) {
            Sm("当前配置")
            Text(
                text = current?.name ?: "—",
                color = c.t1,
                style = TextStyle(fontSize = 20.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
            )
            if (current != null) {
                Sm(
                    "更新于 ${fmtProfileTime(current.updated)}，${current.nodes} 个节点，" +
                        if (current.source == "订阅") "来自订阅" else "来自${current.source}",
                )
                if (current.total > 0) {
                    val used = current.upload + current.download
                    val expireText = if (current.expire > 0) {
                        " · " + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                            .format(Date(current.expire * 1000)) + " 到期"
                    } else {
                        ""
                    }
                    Sm("已用 ${fmtSize(used)} / ${fmtSize(current.total)}$expireText")
                }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AsterButton(
                    text = "更新",
                    onClick = {
                        if (current == null) return@AsterButton
                        if (current.url.isBlank()) {
                            state.dialog = DialogSpec(
                                title = "无法更新",
                                message = "该配置没有订阅地址，请重新导入。",
                                okText = "知道了",
                            )
                        } else {
                            state.dialog = DialogSpec(
                                title = "更新当前配置？",
                                message = "将从订阅地址重新下载“${current.name}”。",
                                okText = "更新",
                                onOk = { state.updateProfile(current.id) },
                            )
                        }
                    },
                    style = BtnStyle.Primary,
                )
                AsterButton(
                    text = "管理",
                    onClick = { state.sheet = SheetSpec.ManageProfile },
                )
            }
        }
        H2("全部配置")
        CardList(count = state.profiles.size) { index, total ->
            val p = state.profiles[index]
            val selected = p.id == state.activeId
            RowCard(
                index = index,
                count = total,
                selected = selected,
                onClick = {
                    if (!selected) {
                        state.activateProfile(p.id)
                    }
                },
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = c.t1, style = TextStyle(fontSize = 15.sp))
                    Sm("${fmtProfileTime(p.updated)} 更新，${p.nodes} 个节点")
                }
                if (selected) Tag("使用中", on = true)
            }
        }
        Spacer(Modifier.height(12.dp))
        AsterButton(
            text = "导入配置",
            onClick = { state.sheet = SheetSpec.Import },
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.importProgress != null) {
            Sm(
                "正在${state.importProgress}…",
                Modifier.padding(top = 10.dp, start = 2.dp),
            )
        }
    }
}

@Composable
fun ImportSheet(state: AsterState, onPickFile: () -> Unit) {
    val c = LocalAster.current
    var url by remember { mutableStateOf("") }
    Column {
        Text(
            "导入配置",
            color = c.t1,
            style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
        )
        Sm("支持 YAML / JSON，兼容 XML/HTML 包装、base64 与 gzip 订阅", Modifier.padding(top = 4.dp, bottom = 10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(CircleShape)
                .background(c.card)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = url,
                onValueChange = { url = it },
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = c.t1),
                cursorBrush = SolidColor(c.ac),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    if (url.isEmpty()) {
                        Text("订阅链接", color = c.t2, style = TextStyle(fontSize = 14.sp))
                    }
                    inner()
                },
            )
        }
        AsterButton(
            text = if (state.importProgress != null) "下载中" else "导入",
            onClick = {
                state.importUrl(url.trim(), "")
            },
            style = BtnStyle.Primary,
            enabled = url.isNotBlank() && state.importProgress == null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
        Spacer(Modifier.height(12.dp))
        CardList(count = 2) { index, total ->
            RowCard(
                index = index,
                count = total,
                onClick = if (index == 0) onPickFile else null,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (index == 0) "从文件导入" else "订阅二维码",
                        color = c.t1,
                        style = TextStyle(fontSize = 14.sp),
                    )
                    Sm(if (index == 0) "选择本地 YAML 文件" else "请先保存到文件后导入")
                }
                Chevron()
            }
        }
    }
}

@Composable
fun ManageProfileSheet(state: AsterState) {
    val c = LocalAster.current
    val profile = state.profiles.firstOrNull { it.id == state.activeId }
    Column {
        Text(
            "管理“${profile?.name ?: ""}”",
            color = c.t1,
            style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
        )
        Spacer(Modifier.height(12.dp))
        val hasUrl = profile != null && profile.url.isNotBlank()
        CardList(count = 2) { index, total ->
            when (index) {
                0 -> RowCard(
                    index = index,
                    count = total,
                    onClick = {
                        if (profile == null) return@RowCard
                        if (!hasUrl) {
                            state.dialog = DialogSpec(
                                title = "无法更新",
                                message = "该配置没有订阅地址。",
                                okText = "知道了",
                            )
                        } else {
                            state.sheet = null
                            state.updateProfile(profile.id)
                        }
                    },
                ) {
                    Text(
                        "重新下载订阅",
                        color = c.t1,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(fontSize = 14.sp),
                    )
                    Chevron()
                }
                else -> RowCard(
                    index = index,
                    count = total,
                    onClick = {
                        if (profile == null) return@RowCard
                        state.dialog = DialogSpec(
                            title = "删除这个配置？",
                            message = "删除后无法恢复。",
                            okText = "删除",
                            danger = true,
                            onOk = {
                                state.sheet = null
                                state.deleteProfile(profile.id)
                            },
                        )
                    },
                ) {
                    Text(
                        "删除配置",
                        color = c.dg,
                        modifier = Modifier.weight(1f),
                        style = TextStyle(fontSize = 14.sp),
                    )
                }
            }
        }
    }
}