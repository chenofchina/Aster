package dev.aster.app

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.aster.app.data.AsterState
import dev.aster.app.data.Tab
import dev.aster.app.theme.LocalAster
import dev.aster.app.theme.AsterMotion
import dev.aster.app.theme.ThemeMode
import dev.aster.app.ui.AsterIcon
import dev.aster.app.ui.ConnsScreen
import dev.aster.app.ui.HomeScreen
import dev.aster.app.ui.OverlayHost
import dev.aster.app.ui.ProfilesScreen
import dev.aster.app.ui.ProxiesScreen
import dev.aster.app.ui.SettingsScreen
import dev.aster.app.ui.ThemeSwatchButton
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectHorizontalDragGestures

@Composable
fun AsterApp(
    state: AsterState,
    onConnectRequest: () -> Unit,
    onPickFile: () -> Unit,
) {
    val c = LocalAster.current
    val systemDark = isSystemInDarkTheme()
    val dark = when (state.theme) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.Follow -> systemDark
    }

    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top)),
        ) {
            AnimatedContent(
                targetState = state.tab,
                transitionSpec = {
                    // Material 3 fade-through: outgoing 90ms, incoming 210ms with scale.
                    (
                        fadeIn(
                            tween(210, delayMillis = 30, easing = AsterMotion.emphasizedDecelerate),
                        ) + scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(210, delayMillis = 30, easing = AsterMotion.emphasizedDecelerate),
                        )
                        ) togetherWith (
                        fadeOut(tween(90, easing = AsterMotion.emphasizedAccelerate)) +
                            scaleOut(
                                targetScale = 0.94f,
                                animationSpec = tween(90, easing = AsterMotion.emphasizedAccelerate),
                            )
                        )
                },
                label = "pages",
            ) { tab ->
                when (tab) {
                    Tab.Home -> HomeScreen(
                        state = state,
                        onOpen = { t, s ->
                            state.tab = t
                            state.sub = s
                        },
                        onConnectRequest = onConnectRequest,
                    )
                    Tab.Proxies -> ProxiesScreen(state)
                    Tab.Conns -> ConnsScreen(state)
                    Tab.Profiles -> ProfilesScreen(state, onPickFile)
                    Tab.Settings -> SettingsScreen(state)
                }
            }

            ThemeSwatchButton(
                mode = if (dark) ThemeMode.Dark else ThemeMode.Light,
                onClick = {
                    state.theme = if (dark) ThemeMode.Light else ThemeMode.Dark
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 16.dp),
            )

            NavBar(
                state = state,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 12.dp),
            )
        }

        OverlayHost(state, onPickFile)
    }

    LaunchedEffect(Unit) {
        state.bootstrap()
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            state.tick()
        }
    }

    BackHandler(enabled = state.sheet != null || state.dialog != null || state.sub != null) {
        when {
            state.dialog != null -> state.dialog = null
            state.sheet != null -> state.sheet = null
            else -> state.sub = null
        }
    }
}

@Composable
private fun NavBar(state: AsterState, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    val density = LocalDensity.current
    var innerWidth by remember { mutableFloatStateOf(0f) }
    var dragPx by remember { mutableStateOf<Float?>(null) }
    val tabs = Tab.entries
    val itemW = if (innerWidth > 0f) innerWidth / tabs.size else 0f
    val dragging = dragPx != null
    val target = dragPx ?: (itemW * state.tab.ordinal)
    val indicatorX by animateFloatAsState(
        targetValue = target,
        animationSpec = if (dragging) {
            spring(stiffness = 1600f)
        } else {
            spring(dampingRatio = 0.7f, stiffness = 320f)
        },
        label = "navIndicator",
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (dragging) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
        label = "navScale",
    )
    val highlight = if (dragging && itemW > 0f) {
        ((dragPx ?: 0f) / itemW).roundToInt().coerceIn(0, tabs.size - 1)
    } else {
        state.tab.ordinal
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(62.dp)
            .shadow(
                elevation = 10.dp,
                shape = RoundedCornerShape(32.dp),
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.16f),
                spotColor = Color.Black.copy(alpha = 0.20f),
            )
            .clip(RoundedCornerShape(32.dp))
            .background(c.muted)
            .padding(6.dp)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onSizeChanged { innerWidth = it.width.toFloat() }
                .pointerInput(itemW) {
                    if (itemW <= 0f) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragPx = state.tab.ordinal * itemW
                        },
                        onHorizontalDrag = { change, amount ->
                            dragPx = ((dragPx ?: 0f) + amount)
                                .coerceIn(0f, itemW * (tabs.size - 1))
                            change.consume()
                        },
                        onDragEnd = {
                            val idx = ((dragPx ?: 0f) / itemW)
                                .roundToInt()
                                .coerceIn(0, tabs.size - 1)
                            dragPx = null
                            state.go(tabs[idx])
                        },
                        onDragCancel = { dragPx = null },
                    )
                }
        ) {
            Box(
                Modifier
                    .offset { IntOffset(indicatorX.roundToInt(), 0) }
                    .width(with(density) { itemW.toDp() })
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = indicatorScale
                        scaleY = indicatorScale
                    }
                    .clip(CircleShape)
                    .background(c.acs)
            )
            Row(Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val selected = tab.ordinal == highlight
                    val iconShift by animateFloatAsState(
                        targetValue = if (selected) -1f else 0f,
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
                        label = "iconShift",
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { state.go(tab) },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AsterIcon(
                            id = tab.icon,
                            tint = if (selected) c.ac else c.t2,
                            size = 22.dp,
                            modifier = Modifier.graphicsLayer {
                                translationY = iconShift * density.density
                            },
                        )
                        Text(
                            text = tab.label,
                            color = if (selected) c.t1 else c.t2,
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        )
                    }
                }
            }
        }
    }
}