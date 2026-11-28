package dev.aster.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aster.app.theme.LocalAster
import dev.aster.app.theme.ThemeMode

val Mono = FontFamily.Monospace

@Composable
fun AsterIcon(
    id: Int,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) {
    Icon(
        painter = painterResource(id),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size),
    )
}

@Composable
fun H1(text: String, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    Text(
        text = text,
        modifier = modifier,
        color = c.t1,
        style = TextStyle(
            fontSize = 32.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Medium,
        ),
    )
}

@Composable
fun H2(text: String, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    Text(
        text = text,
        modifier = modifier.padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 8.dp),
        color = c.ac,
        style = TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
        ),
    )
}

@Composable
fun Sm(text: String, modifier: Modifier = Modifier, color: Color = LocalAster.current.t2) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    )
}

@Composable
fun MonoText(
    text: String,
    size: Int,
    color: Color,
    weight: FontWeight = FontWeight.SemiBold,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = TextStyle(
            fontFamily = Mono,
            fontSize = size.sp,
            lineHeight = (size + 6).sp,
            fontWeight = weight,
        ),
    )
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun Tag(text: String, on: Boolean = false, modifier: Modifier = Modifier) {
    val c = LocalAster.current
    Text(
        text = text,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (on) c.ac else c.acs)
            .padding(horizontal = 10.dp, vertical = 2.dp),
        color = if (on) c.ti else c.on,
        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    )
}

enum class SegVariant { Default, OnStage, Compact }

@Composable
fun Segmented(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    variant: SegVariant = SegVariant.Default,
) {
    val c = LocalAster.current
    val idx = options.indexOf(selected).coerceAtLeast(0)
    val height = if (variant == SegVariant.Compact) 36.dp else 42.dp
    val bg = when (variant) {
        SegVariant.OnStage -> c.bg.copy(alpha = 0.55f)
        else -> c.muted
    }
    val selectedText = if (variant == SegVariant.OnStage) c.ti else c.ti
    val plainText = if (variant == SegVariant.OnStage) c.on else c.t2

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(CircleShape)
            .background(bg)
            .padding(3.dp)
    ) {
        val itemWidth = maxWidth / options.size.toFloat()
        val offset by animateDpAsState(
            targetValue = itemWidth * idx.toFloat(),
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
            label = "segThumb",
        )
        Box(
            Modifier
                .offset(x = offset)
                .width(itemWidth)
                .fillMaxSize()
                .clip(CircleShape)
                .background(c.ac)
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, option ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(option) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = option,
                        color = if (i == idx) selectedText else plainText,
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(
                            fontSize = if (variant == SegVariant.Compact) 13.sp else 14.sp,
                            fontWeight = if (i == idx) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    )
                }
            }
        }
    }
}

enum class BtnStyle { Normal, Primary, Danger }

@Composable
fun AsterButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BtnStyle = BtnStyle.Normal,
    small: Boolean = false,
    enabled: Boolean = true,
    onStage: Boolean = false,
    height: Dp? = null,
) {
    val c = LocalAster.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val baseHeight = height ?: when {
        small -> 36.dp
        onStage -> 48.dp
        else -> 44.dp
    }
    val baseRadius = if (small) 18.dp else 22.dp
    val radius by animateDpAsState(
        targetValue = if (pressed) 12.dp else baseRadius,
        animationSpec = spring(stiffness = 650f),
        label = "btnRadius",
    )
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "btnScale",
    )
    val bg = when (style) {
        BtnStyle.Primary -> c.ac
        BtnStyle.Danger -> c.dgs
        BtnStyle.Normal -> if (onStage) c.bg else c.acs
    }
    val fg = when (style) {
        BtnStyle.Primary -> c.ti
        BtnStyle.Danger -> c.dg
        BtnStyle.Normal -> if (onStage) c.on else c.on
    }

    Box(
        modifier = modifier
            .height(baseHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(RoundedCornerShape(radius))
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = if (small) 16.dp else 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            maxLines = 1,
            style = TextStyle(
                fontSize = if (small) 13.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        )
    }
}

@Composable
fun AsterSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val c = LocalAster.current
    val thumbSize by animateDpAsState(
        targetValue = if (checked) 24.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
        label = "thumbSize",
    )
    val left by animateDpAsState(
        targetValue = if (checked) 20.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
        label = "thumbLeft",
    )
    val trackColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (checked) c.ac else c.muted,
        label = "track",
    )
    val borderColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (checked) c.ac else c.t2,
        label = "trackBorder",
    )
    val thumbColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (checked) c.ti else c.t2,
        label = "thumbColor",
    )
    Box(
        Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .size(52.dp, 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(trackColor)
            .border(2.dp, borderColor, RoundedCornerShape(16.dp))
            .then(
                if (enabled) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onCheckedChange(!checked) } else Modifier
            )
            .then(modifier)
    ) {
        Box(
            Modifier
                .offset(x = left, y = 2.dp + (28.dp - thumbSize) / 2f)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalAster.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(c.muted)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsterIcon(dev.aster.app.R.drawable.ic_search, c.t2, 18.dp)
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, color = c.t1),
            cursorBrush = SolidColor(c.ac),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = c.t2, style = TextStyle(fontSize = 14.sp))
                    }
                    inner()
                }
            },
        )
    }
}

fun rowShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(24.dp)
    index == 0 -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
    else -> RoundedCornerShape(6.dp)
}

@Composable
fun RowCard(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val c = LocalAster.current
    val shape = if (selected) RoundedCornerShape(24.dp) else rowShape(index, count)
    val background by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) c.acs else c.card,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 220,
            easing = dev.aster.app.theme.AsterMotion.emphasizedDecelerate,
        ),
        label = "rowBackground",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ) else Modifier
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun CardList(
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(index: Int, total: Int) -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = 0.85f,
                    stiffness = 380f,
                ),
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (i in 0 until count) {
            content(i, count)
        }
    }
}

@Composable
fun Chevron(tint: Color = LocalAster.current.t2) {
    AsterIcon(dev.aster.app.R.drawable.ic_chevron_right, tint, 18.dp)
}

@Composable
fun NavRow(
    index: Int,
    count: Int,
    label: String,
    value: String,
    onClick: () -> Unit,
    sub: String? = null,
    iconId: Int? = null,
) {
    val c = LocalAster.current
    RowCard(index = index, count = count, onClick = onClick) {
        if (iconId != null) AsterIcon(iconId, c.t2, 20.dp)
        Column(Modifier.weight(1f)) {
            Text(label, color = c.t1, style = TextStyle(fontSize = 14.sp))
            if (sub != null) Sm(sub)
        }
        Text(
            text = value,
            color = c.t2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(max = 150.dp),
            style = TextStyle(fontSize = 13.sp),
        )
        Chevron()
    }
}

@Composable
fun SwitchRow(
    index: Int,
    count: Int,
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    sub: String? = null,
    enabled: Boolean = true,
) {
    val c = LocalAster.current
    RowCard(index = index, count = count) {
        Column(Modifier.weight(1f)) {
            Text(label, color = c.t1, style = TextStyle(fontSize = 14.sp))
            if (sub != null) Sm(sub)
        }
        AsterSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
fun AsterSlider(
    value: Float,
    min: Float,
    max: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    unit: String,
    modifier: Modifier = Modifier,
    showBounds: Boolean = false,
) {
    val c = LocalAster.current
    var width by remember { mutableFloatStateOf(1f) }
    Column(modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(label, color = c.t1, style = TextStyle(fontSize = 14.sp))
            MonoText(
                text = "${value.toInt()} $unit",
                size = 14,
                color = c.t1,
                weight = FontWeight.SemiBold,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(48.dp)
                .onSizeChanged { width = it.width.toFloat() }
                .pointerInput(min, max, width) {
                    fun update(x: Float) {
                        val frac = (x / width).coerceIn(0f, 1f)
                        val v = min + frac * (max - min)
                        onValueChange(kotlin.math.round(v))
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        update(down.position.x)
                        drag(down.id) { change ->
                            update(change.position.x)
                            change.consume()
                        }
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val h = 16.dp.toPx()
                val top = (size.height - h) / 2f
                val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
                drawRoundRect(
                    color = c.acs,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, h),
                    cornerRadius = CornerRadius(h / 2f),
                )
                drawRoundRect(
                    color = c.ac,
                    topLeft = Offset(0f, top),
                    size = Size(size.width * frac, h),
                    cornerRadius = CornerRadius(h / 2f),
                )
                val thumbW = 6.dp.toPx()
                val ringW = 14.dp.toPx()
                val thumbX = (size.width - thumbW) * frac
                drawRoundRect(
                    color = c.card,
                    topLeft = Offset(thumbX - (ringW - thumbW) / 2f, 1.dp.toPx()),
                    size = Size(ringW, size.height - 2.dp.toPx()),
                    cornerRadius = CornerRadius(ringW / 2f),
                )
                drawRoundRect(
                    color = c.ac,
                    topLeft = Offset(thumbX, (size.height - 40.dp.toPx()) / 2f),
                    size = Size(thumbW, 40.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
        }
        if (showBounds) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Sm(min.toInt().toString())
                Sm(max.toInt().toString())
            }
        }
    }
}

@Composable
fun KvTile(
    shape: RoundedCornerShape,
    label: String,
    value: String,
    small: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalAster.current
    Column(
        modifier
            .clip(shape)
            .background(c.card)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Sm(label)
        Spacer(Modifier.height(4.dp))
        MonoText(value, 20, c.t1)
        Sm(small)
    }
}

@Composable
fun ThemeSwatchButton(
    mode: ThemeMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalAster.current
    val dark = mode == ThemeMode.Dark
    val rotation by animateFloatAsState(
        targetValue = if (dark) -80f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 180f),
        label = "themeRot",
    )
    val alpha by animateFloatAsState(
        targetValue = if (dark) 0f else 1f,
        label = "themeAlpha",
    )
    Box(
        modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(c.muted)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AsterIcon(
            dev.aster.app.R.drawable.ic_sun,
            c.t1,
            18.dp,
            Modifier.graphicsLayer {
                rotationZ = rotation
                this.alpha = alpha
            },
        )
        AsterIcon(
            dev.aster.app.R.drawable.ic_moon,
            c.t1,
            18.dp,
            Modifier.graphicsLayer {
                rotationZ = rotation
                this.alpha = 1f - alpha
            },
        )
    }
}

@Composable
fun BackBar(text: String, onClick: () -> Unit) {
    val c = LocalAster.current
    Text(
        text = "‹ $text",
        color = c.t2,
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 8.dp),
        style = TextStyle(fontSize = 14.sp),
    )
}

@Composable
fun defaultTextStyle(): TextStyle = LocalTextStyle.current.copy(fontSize = 14.sp, lineHeight = 21.sp)

fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.composed {
    clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
}