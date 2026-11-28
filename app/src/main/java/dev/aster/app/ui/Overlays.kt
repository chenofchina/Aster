package dev.aster.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aster.app.data.AsterState
import dev.aster.app.data.DialogSpec
import dev.aster.app.data.SheetSpec
import dev.aster.app.theme.AsterMotion
import dev.aster.app.theme.LocalAster

@Composable
fun OverlayHost(state: AsterState, onPickFile: () -> Unit) {
    val c = LocalAster.current
    var cachedSheet by remember { mutableStateOf<SheetSpec?>(null) }
    var cachedDialog by remember { mutableStateOf<DialogSpec?>(null) }

    val sheetSpec = state.sheet
    if (sheetSpec != null) cachedSheet = sheetSpec
    val dialogSpec = state.dialog
    if (dialogSpec != null) cachedDialog = dialogSpec

    val anyOverlay = sheetSpec != null || dialogSpec != null

    AnimatedVisibility(
        visible = anyOverlay,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(160)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(c.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    state.sheet = null
                    state.dialog = null
                },
        )
    }

    AnimatedVisibility(
        visible = sheetSpec != null && dialogSpec == null,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
            initialOffsetY = { it },
        ) + fadeIn(tween(150)),
        exit = slideOutVertically(
            animationSpec = tween(220, easing = AsterMotion.emphasizedAccelerate),
            targetOffsetY = { it },
        ) + fadeOut(tween(160)),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .imePadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val maxSheetHeight = maxHeight * 0.82f
            Column(
                Modifier
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .clip(RoundedCornerShape(32.dp))
                    .background(c.bg)
                    .animateContentSize(
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f),
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(36.dp, 4.dp)
                        .clip(CircleShape)
                        .background(c.bc),
                )
                Spacer(Modifier.height(14.dp))
                when (val spec = cachedSheet) {
                    is SheetSpec.GroupPicker -> GroupPickerSheet(state)
                    is SheetSpec.Import -> ImportSheet(state, onPickFile)
                    is SheetSpec.ManageProfile -> ManageProfileSheet(state)
                    is SheetSpec.ConnDetail -> ConnDetailSheet(state, spec.conn)
                    null -> Unit
                }
            }
        }
    }

    AnimatedVisibility(
        visible = dialogSpec != null,
        enter = fadeIn(tween(140)) + scaleIn(
            initialScale = 0.88f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        ),
        exit = fadeOut(tween(120)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val spec = cachedDialog
            if (spec != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(c.muted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {}
                        .padding(24.dp),
                ) {
                    Text(
                        text = spec.title,
                        color = c.t1,
                        style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
                    )
                    Text(
                        text = spec.message,
                        color = c.t2,
                        modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
                        style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "取消",
                            color = c.ac,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { state.dialog = null }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        )
                        Text(
                            text = spec.okText,
                            color = if (spec.danger) c.dg else c.ac,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    state.dialog = null
                                    spec.onOk?.invoke()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }
        }
    }
}