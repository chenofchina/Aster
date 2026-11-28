package dev.aster.app.theme

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String) {
    Light("浅色"),
    Dark("深色"),
    Follow("跟随"),
}

@Immutable
data class AsterColors(
    val bg: Color,
    val card: Color,
    val muted: Color,
    val t1: Color,
    val t2: Color,
    val ac: Color,
    val ti: Color,
    val acs: Color,
    val on: Color,
    val bs: Color,
    val bc: Color,
    val dg: Color,
    val dgs: Color,
    val star: Color,
    val scrim: Color,
)

val LightColors = AsterColors(
    bg = Color(0xFFF4FAFA),
    card = Color(0xFFE7F3F2),
    muted = Color(0xFFDBEAE9),
    t1 = Color(0xFF121D1D),
    t2 = Color(0xFF49595A),
    ac = Color(0xFF006E6F),
    ti = Color(0xFFFCFCFC),
    acs = Color(0xFFB5EAE6),
    on = Color(0xFF002A2A),
    bs = Color(0xFFD7E0E0),
    bc = Color(0xFFBAC7C7),
    dg = Color(0xFFB02A2D),
    dgs = Color(0xFFFBD8D4),
    star = Color(0xFFE7B643),
    scrim = Color(0x73000000),
)

val DarkColors = AsterColors(
    bg = Color(0xFF0A1111),
    card = Color(0xFF141C1D),
    muted = Color(0xFF1F2929),
    t1 = Color(0xFFDFE6E7),
    t2 = Color(0xFFA7B4B5),
    ac = Color(0xFF67D2CC),
    ti = Color(0xFF002A2A),
    acs = Color(0xFF004443),
    on = Color(0xFFBFF0EC),
    bs = Color(0xFF273030),
    bc = Color(0xFF445050),
    dg = Color(0xFFFF958D),
    dgs = Color(0xFF542523),
    star = Color(0xFFFAC547),
    scrim = Color(0x99000000),
)

val LocalAster = staticCompositionLocalOf { LightColors }

private val AsterTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 48.sp,
        lineHeight = 56.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.9).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Medium,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Normal,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
    ),
)

@Composable
private fun Transition<Boolean>.palette(): AsterColors {
    val l = LightColors
    val d = DarkColors
    return AsterColors(
        bg = animateColor(label = "bg") { if (it) d.bg else l.bg }.value,
        card = animateColor(label = "card") { if (it) d.card else l.card }.value,
        muted = animateColor(label = "muted") { if (it) d.muted else l.muted }.value,
        t1 = animateColor(label = "t1") { if (it) d.t1 else l.t1 }.value,
        t2 = animateColor(label = "t2") { if (it) d.t2 else l.t2 }.value,
        ac = animateColor(label = "ac") { if (it) d.ac else l.ac }.value,
        ti = animateColor(label = "ti") { if (it) d.ti else l.ti }.value,
        acs = animateColor(label = "acs") { if (it) d.acs else l.acs }.value,
        on = animateColor(label = "on") { if (it) d.on else l.on }.value,
        bs = animateColor(label = "bs") { if (it) d.bs else l.bs }.value,
        bc = animateColor(label = "bc") { if (it) d.bc else l.bc }.value,
        dg = animateColor(label = "dg") { if (it) d.dg else l.dg }.value,
        dgs = animateColor(label = "dgs") { if (it) d.dgs else l.dgs }.value,
        star = animateColor(label = "star") { if (it) d.star else l.star }.value,
        scrim = animateColor(label = "scrim") { if (it) d.scrim else l.scrim }.value,
    )
}

@Composable
fun AsterTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.Follow -> systemDark
    }
    val transition = updateTransition(dark, label = "theme")
    val colors = transition.palette()

    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.ac,
            onPrimary = colors.ti,
            background = colors.bg,
            onBackground = colors.t1,
            surface = colors.card,
            onSurface = colors.t1,
            surfaceVariant = colors.muted,
            onSurfaceVariant = colors.t2,
            error = colors.dg,
        )
    } else {
        lightColorScheme(
            primary = colors.ac,
            onPrimary = colors.ti,
            background = colors.bg,
            onBackground = colors.t1,
            surface = colors.card,
            onSurface = colors.t1,
            surfaceVariant = colors.muted,
            onSurfaceVariant = colors.t2,
            error = colors.dg,
        )
    }

    CompositionLocalProvider(LocalAster provides colors) {
        MaterialTheme(colorScheme = scheme, typography = AsterTypography, content = content)
    }
}
