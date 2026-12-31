package com.zh.jianji.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zh.jianji.data.repo.ThemeMode

/**
 * 收支语义色：支出暖橙、收入墨绿、转账蓝，独立于 Material 色板，方便浅/深色分别微调。
 * heroStart/heroEnd/onHero/heroAccent 专门给渐变主卡片（首页概览、预算总览、账户总览等）使用，
 * 浅色和深色下都保持“墨青绿底 + 浅色文字”的统一观感。
 */
@Immutable
data class JianJiExtraColors(
    val expense: Color,
    val income: Color,
    val transfer: Color,
    val expenseSoft: Color,
    val incomeSoft: Color,
    val transferSoft: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val onHero: Color,
    val heroAccent: Color
)

val LocalJianJiColors = staticCompositionLocalOf {
    JianJiExtraColors(
        expense = Color(0xFFE06C4F),
        income = Color(0xFF2F8F6B),
        transfer = Color(0xFF4A90D9),
        expenseSoft = Color(0x1FE06C4F),
        incomeSoft = Color(0x1F2F8F6B),
        transferSoft = Color(0x1F4A90D9),
        heroStart = Color(0xFF3A8F7C),
        heroEnd = Color(0xFF1F6355),
        onHero = Color(0xFFFFFFFF),
        heroAccent = Color(0xFFFFD08A)
    )
}

val MaterialTheme.jianJiColors: JianJiExtraColors
    @Composable
    @ReadOnlyComposable
    get() = LocalJianJiColors.current

private val LightColors = lightColorScheme(
    primary = Color(0xFF2F7D6D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3EDE5),
    onPrimaryContainer = Color(0xFF0C3B31),
    secondary = Color(0xFFC46A45),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFBE3D6),
    onSecondaryContainer = Color(0xFF4A2212),
    tertiary = Color(0xFF5B6E86),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCE6F5),
    onTertiaryContainer = Color(0xFF1F2E42),
    background = Color(0xFFFAF7F2),
    onBackground = Color(0xFF1F2421),
    surface = Color(0xFFFFFDF9),
    onSurface = Color(0xFF1F2421),
    surfaceVariant = Color(0xFFEFE9DF),
    onSurfaceVariant = Color(0xFF5E655F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFCF9F4),
    surfaceContainer = Color(0xFFF6F1E9),
    surfaceContainerHigh = Color(0xFFF0EAE1),
    surfaceContainerHighest = Color(0xFFEAE4DA),
    outline = Color(0xFF8D938D),
    outlineVariant = Color(0xFFE3DCD2),
    error = Color(0xFFC0392B),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE0DC),
    onErrorContainer = Color(0xFF5C1A12)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6FC3B0),
    onPrimary = Color(0xFF062F27),
    primaryContainer = Color(0xFF1F4A41),
    onPrimaryContainer = Color(0xFFC6EFE5),
    secondary = Color(0xFFE39B72),
    onSecondary = Color(0xFF3F1F10),
    secondaryContainer = Color(0xFF4D2E1C),
    onSecondaryContainer = Color(0xFFFBDCC9),
    tertiary = Color(0xFF9FB6D6),
    onTertiary = Color(0xFF1A2A3F),
    tertiaryContainer = Color(0xFF33465F),
    onTertiaryContainer = Color(0xFFD6E4F7),
    background = Color(0xFF121614),
    onBackground = Color(0xFFE4E8E4),
    surface = Color(0xFF191E1B),
    onSurface = Color(0xFFE4E8E4),
    surfaceVariant = Color(0xFF262D29),
    onSurfaceVariant = Color(0xFFB3BBB5),
    surfaceContainerLowest = Color(0xFF0D110F),
    surfaceContainerLow = Color(0xFF171C19),
    surfaceContainer = Color(0xFF1C211E),
    surfaceContainerHigh = Color(0xFF232925),
    surfaceContainerHighest = Color(0xFF2C332F),
    outline = Color(0xFF7E877F),
    outlineVariant = Color(0xFF343C37),
    error = Color(0xFFF08A80),
    onError = Color(0xFF4A0F09),
    errorContainer = Color(0xFF5C1A12),
    onErrorContainer = Color(0xFFFBD8D2)
)

private val LightExtraColors = JianJiExtraColors(
    expense = Color(0xFFE06C4F),
    income = Color(0xFF2F8F6B),
    transfer = Color(0xFF4A90D9),
    expenseSoft = Color(0x1FE06C4F),
    incomeSoft = Color(0x1F2F8F6B),
    transferSoft = Color(0x1F4A90D9),
    heroStart = Color(0xFF3A8F7C),
    heroEnd = Color(0xFF1F6355),
    onHero = Color(0xFFFFFFFF),
    heroAccent = Color(0xFFFFD08A)
)

private val DarkExtraColors = JianJiExtraColors(
    expense = Color(0xFFF08A70),
    income = Color(0xFF58C295),
    transfer = Color(0xFF6FAEEA),
    expenseSoft = Color(0x2EF08A70),
    incomeSoft = Color(0x2E58C295),
    transferSoft = Color(0x2E6FAEEA),
    heroStart = Color(0xFF2E7C6C),
    heroEnd = Color(0xFF153C33),
    onHero = Color(0xFFEAF6F1),
    heroAccent = Color(0xFFFFD08A)
)

private val JianJiTypography = Typography().let { base ->
    base.copy(
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    )
}

/** 统一的大圆角风格，让卡片、弹窗、底部弹层都更柔和。 */
private val JianJiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JianJiTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (dark) DarkColors else LightColors
    val extraColors = if (dark) DarkExtraColors else LightExtraColors
    CompositionLocalProvider(LocalJianJiColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = JianJiTypography,
            shapes = JianJiShapes,
            content = content
        )
    }
}
