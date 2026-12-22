package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AccentPreset
import com.example.model.AmountFontStyle
import com.example.model.CardStyle
import com.example.model.CornerStyle
import com.example.model.ThemeMode

@Immutable
data class CadenceAppearance(
  val themeMode: ThemeMode = ThemeMode.OLED_BLACK,
  val accentPreset: AccentPreset = AccentPreset.EMERALD,
  val cardStyle: CardStyle = CardStyle.MINIMAL,
  val cornerStyle: CornerStyle = CornerStyle.BALANCED,
  val amountFontStyle: AmountFontStyle = AmountFontStyle.TABULAR_MONO,
)

@Immutable
data class CadenceThemeTokens(
  val isDark: Boolean,
  val appearance: CadenceAppearance,
  val textPrimary: Color,
  val textSecondary: Color,
  val textTertiary: Color,
  val outlineStrong: Color,
  val cardColor: Color,
  val cardBorderColor: Color,
  val cardBorderWidth: Dp,
  val cardShape: Shape,
  val smallShape: Shape,
  val buttonShape: Shape,
  val chipShape: Shape,
  val keypadKeyColor: Color,
  val keypadKeyBorder: BorderStroke?,
  val needsFg: Color,
  val needsBg: Color,
  val otherFg: Color,
  val otherBg: Color,
  val statusGreen: Color,
  val statusGreenBg: Color,
  val statusGreenOnBg: Color,
  val statusAmber: Color,
  val statusAmberBg: Color,
  val statusAmberOnBg: Color,
  val statusRed: Color,
  val statusRedBg: Color,
  val statusRedOnBg: Color,
  val dmzBillBorder: Color,
  val dmzBnplBorder: Color,
  val moneyDisplayStyle: TextStyle,
  val moneyTitleStyle: TextStyle,
  val moneyBodyStyle: TextStyle,
  private val activePrimary: Color,
) {
  fun cardBorder(selected: Boolean = false): BorderStroke? = when {
    selected -> BorderStroke(1.25.dp, activePrimary)
    appearance.cardStyle == CardStyle.TONAL -> null
    else -> BorderStroke(cardBorderWidth, cardBorderColor)
  }

  fun chipBorder(selected: Boolean = false): BorderStroke? = when {
    selected -> BorderStroke(1.dp, activePrimary)
    appearance.cardStyle == CardStyle.OUTLINED_ACCENT -> BorderStroke(0.9.dp, activePrimary.copy(alpha = 0.35f))
    appearance.cardStyle == CardStyle.TONAL -> null
    else -> BorderStroke(1.dp, cardBorderColor)
  }

  val dividerColor: Color
    get() = if (isDark) {
      if (appearance.themeMode == ThemeMode.OLED_BLACK) OledOutline else SoftDarkOutline
    } else {
      LightOutline
    }
}

private val DefaultTokens = CadenceThemeTokens(
  isDark = true,
  appearance = CadenceAppearance(),
  textPrimary = TextPrimary,
  textSecondary = TextSecondary,
  textTertiary = TextTertiary,
  outlineStrong = OledOutlineStrong,
  cardColor = OledSurface,
  cardBorderColor = OledOutline,
  cardBorderWidth = 1.dp,
  cardShape = RoundedCornerShape(16.dp),
  smallShape = RoundedCornerShape(10.dp),
  buttonShape = RoundedCornerShape(14.dp),
  chipShape = RoundedCornerShape(12.dp),
  keypadKeyColor = OledSurface,
  keypadKeyBorder = BorderStroke(0.6.dp, OledOutline),
  needsFg = SlateNeeds,
  needsBg = SlateNeedsContainer,
  otherFg = TealOther,
  otherBg = TealOtherContainer,
  statusGreen = StatusGreen,
  statusGreenBg = StatusGreenContainer,
  statusGreenOnBg = StatusGreenOnContainer,
  statusAmber = StatusAmber,
  statusAmberBg = StatusAmberContainer,
  statusAmberOnBg = StatusAmberOnContainer,
  statusRed = StatusRed,
  statusRedBg = StatusRedContainer,
  statusRedOnBg = StatusRedOnContainer,
  dmzBillBorder = DmzBillBorderDark.copy(alpha = 0.30f),
  dmzBnplBorder = DmzBnplBorderDark.copy(alpha = 0.28f),
  moneyDisplayStyle = MoneyDisplayStyle,
  moneyTitleStyle = MoneyTitleStyle,
  moneyBodyStyle = MoneyBodyStyle,
  activePrimary = EmeraldPrimary,
)

val LocalCadenceTokens = staticCompositionLocalOf { DefaultTokens }

object CadenceTheme {
  val tokens: CadenceThemeTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalCadenceTokens.current
}

private data class AccentColors(
  val primary: Color,
  val onPrimary: Color,
  val primaryContainer: Color,
  val onPrimaryContainer: Color,
)

private fun resolveStaticAccent(preset: AccentPreset, isDark: Boolean): AccentColors = when (preset) {
  AccentPreset.EMERALD, AccentPreset.DYNAMIC_WALLPAPER -> if (isDark) {
    AccentColors(EmeraldPrimary, EmeraldOnPrimary, EmeraldContainer, EmeraldOnContainer)
  } else {
    AccentColors(EmeraldPrimaryLight, EmeraldOnPrimaryLight, EmeraldContainerLight, EmeraldOnContainerLight)
  }
  AccentPreset.CRIMSON -> if (isDark) {
    AccentColors(CrimsonPrimaryDark, CrimsonOnPrimaryDark, CrimsonContainerDark, CrimsonOnContainerDark)
  } else {
    AccentColors(CrimsonPrimaryLight, CrimsonOnPrimaryLight, CrimsonContainerLight, CrimsonOnContainerLight)
  }
  AccentPreset.CYAN -> if (isDark) {
    AccentColors(CyanPrimaryDark, CyanOnPrimaryDark, CyanContainerDark, CyanOnContainerDark)
  } else {
    AccentColors(CyanPrimaryLight, CyanOnPrimaryLight, CyanContainerLight, CyanOnContainerLight)
  }
  AccentPreset.VIOLET -> if (isDark) {
    AccentColors(VioletPrimaryDark, VioletOnPrimaryDark, VioletContainerDark, VioletOnContainerDark)
  } else {
    AccentColors(VioletPrimaryLight, VioletOnPrimaryLight, VioletContainerLight, VioletOnContainerLight)
  }
  AccentPreset.AMBER -> if (isDark) {
    AccentColors(AmberPrimaryDark, AmberOnPrimaryDark, AmberContainerDark, AmberOnContainerDark)
  } else {
    AccentColors(AmberPrimaryLight, AmberOnPrimaryLight, AmberContainerLight, AmberOnContainerLight)
  }
}

private fun buildColorScheme(
  isDark: Boolean,
  isPureOled: Boolean,
  accent: AccentColors,
): ColorScheme {
  if (!isDark) {
    return lightColorScheme(
      primary = accent.primary,
      onPrimary = accent.onPrimary,
      primaryContainer = accent.primaryContainer,
      onPrimaryContainer = accent.onPrimaryContainer,
      secondary = SlateNeedsLight,
      onSecondary = Color.White,
      secondaryContainer = SlateNeedsContainerLight,
      onSecondaryContainer = LightTextPrimary,
      tertiary = TealOtherLight,
      onTertiary = Color.White,
      tertiaryContainer = TealOtherContainerLight,
      onTertiaryContainer = LightTextPrimary,
      background = LightBackground,
      onBackground = LightTextPrimary,
      surface = LightSurface,
      onSurface = LightTextPrimary,
      surfaceVariant = LightSurfaceVariant,
      onSurfaceVariant = LightTextSecondary,
      surfaceContainerLowest = LightSurface,
      surfaceContainerLow = Color(0xFFFAFBFD),
      surfaceContainer = LightSurfaceVariant,
      surfaceContainerHigh = LightSurfaceHigh,
      surfaceContainerHighest = LightSurfaceHighest,
      outline = LightOutline,
      outlineVariant = LightOutlineStrong,
      error = StatusRedLight,
      onError = Color.White,
      errorContainer = StatusRedContainerLight,
      onErrorContainer = StatusRedOnContainerLight,
    )
  }

  val bg = if (isPureOled) OledBlack else SoftDarkBackground
  val surface = if (isPureOled) OledSurface else SoftDarkSurface
  val surfaceVar = if (isPureOled) OledSurfaceVariant else SoftDarkSurfaceVariant
  val surfaceHigh = if (isPureOled) OledSurfaceHigh else SoftDarkSurfaceHigh
  val surfaceHighest = if (isPureOled) OledSurfaceHighest else SoftDarkSurfaceHighest
  val outline = if (isPureOled) OledOutline else SoftDarkOutline
  val outlineStrong = if (isPureOled) OledOutlineStrong else SoftDarkOutlineStrong

  return darkColorScheme(
    primary = accent.primary,
    onPrimary = accent.onPrimary,
    primaryContainer = accent.primaryContainer,
    onPrimaryContainer = accent.onPrimaryContainer,
    secondary = SlateNeeds,
    onSecondary = bg,
    secondaryContainer = SlateNeedsContainer,
    onSecondaryContainer = SlateNeedsOnContainer,
    tertiary = TealOther,
    onTertiary = bg,
    tertiaryContainer = TealOtherContainer,
    onTertiaryContainer = TextPrimary,
    background = bg,
    onBackground = TextPrimary,
    surface = surface,
    onSurface = TextPrimary,
    surfaceVariant = surfaceVar,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = bg,
    surfaceContainerLow = surface,
    surfaceContainer = surfaceVar,
    surfaceContainerHigh = surfaceHigh,
    surfaceContainerHighest = surfaceHighest,
    outline = outline,
    outlineVariant = outlineStrong,
    error = StatusRed,
    onError = Color.White,
    errorContainer = StatusRedContainer,
    onErrorContainer = StatusRedOnContainer,
  )
}

@Composable
fun CadenceTheme(
  appearance: CadenceAppearance = CadenceAppearance(),
  content: @Composable () -> Unit,
) {
  val systemDark = isSystemInDarkTheme()
  val isDark = when (appearance.themeMode) {
    ThemeMode.OLED_BLACK, ThemeMode.SOFT_DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> systemDark
  }
  val isPureOled = appearance.themeMode == ThemeMode.OLED_BLACK

  val context = LocalContext.current
  val useDynamic = appearance.accentPreset == AccentPreset.DYNAMIC_WALLPAPER &&
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

  val colorScheme = if (useDynamic) {
    val dynamicBase = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val dynamicAccent = AccentColors(
      primary = dynamicBase.primary,
      onPrimary = dynamicBase.onPrimary,
      primaryContainer = dynamicBase.primaryContainer,
      onPrimaryContainer = dynamicBase.onPrimaryContainer,
    )
    buildColorScheme(isDark = isDark, isPureOled = isPureOled, accent = dynamicAccent)
  } else {
    val accent = resolveStaticAccent(appearance.accentPreset, isDark)
    buildColorScheme(isDark = isDark, isPureOled = isPureOled, accent = accent)
  }

  val smallRadius = when (appearance.cornerStyle) {
    CornerStyle.SHARP -> 6.dp
    CornerStyle.BALANCED -> 10.dp
    CornerStyle.PILL -> 16.dp
  }
  val cardRadius = when (appearance.cornerStyle) {
    CornerStyle.SHARP -> 8.dp
    CornerStyle.BALANCED -> 16.dp
    CornerStyle.PILL -> 24.dp
  }
  val buttonShape: Shape = when (appearance.cornerStyle) {
    CornerStyle.SHARP -> RoundedCornerShape(8.dp)
    CornerStyle.BALANCED -> RoundedCornerShape(14.dp)
    CornerStyle.PILL -> CircleShape
  }
  val chipShape: Shape = when (appearance.cornerStyle) {
    CornerStyle.SHARP -> RoundedCornerShape(6.dp)
    CornerStyle.BALANCED -> RoundedCornerShape(12.dp)
    CornerStyle.PILL -> CircleShape
  }
  val cardShape = RoundedCornerShape(cardRadius)

  val shapes = Shapes(
    small = RoundedCornerShape(smallRadius),
    medium = cardShape,
    large = RoundedCornerShape((cardRadius + 4.dp).coerceAtMost(28.dp)),
    extraLarge = RoundedCornerShape(28.dp),
  )

  val cardColor = when (appearance.cardStyle) {
    CardStyle.TONAL -> colorScheme.surfaceContainer
    CardStyle.MINIMAL, CardStyle.OUTLINED_ACCENT -> colorScheme.surface
  }
  val cardBorderColor = when (appearance.cardStyle) {
    CardStyle.OUTLINED_ACCENT -> colorScheme.primary.copy(alpha = if (isDark) 0.45f else 0.55f)
    CardStyle.MINIMAL -> colorScheme.outline
    CardStyle.TONAL -> Color.Transparent
  }
  val cardBorderWidth = when (appearance.cardStyle) {
    CardStyle.OUTLINED_ACCENT -> 1.1.dp
    CardStyle.MINIMAL -> 1.dp
    CardStyle.TONAL -> 0.dp
  }

  val keypadKeyColor = when (appearance.cardStyle) {
    CardStyle.TONAL -> colorScheme.surfaceContainerHigh
    CardStyle.MINIMAL, CardStyle.OUTLINED_ACCENT -> colorScheme.surface
  }
  val keypadKeyBorder: BorderStroke? = when (appearance.cardStyle) {
    CardStyle.TONAL -> null
    CardStyle.OUTLINED_ACCENT -> BorderStroke(1.dp, colorScheme.primary.copy(alpha = if (isDark) 0.35f else 0.45f))
    CardStyle.MINIMAL -> BorderStroke(0.75.dp, colorScheme.outline.copy(alpha = 0.7f))
  }

  val amountFamily = when (appearance.amountFontStyle) {
    AmountFontStyle.TABULAR_MONO -> JetBrainsMono
    AmountFontStyle.CLEAN_SANS -> PlusJakartaSans
  }

  val tokens = CadenceThemeTokens(
    isDark = isDark,
    appearance = appearance,
    textPrimary = colorScheme.onSurface,
    textSecondary = colorScheme.onSurfaceVariant,
    textTertiary = if (isDark) TextTertiary else LightTextTertiary,
    outlineStrong = colorScheme.outlineVariant,
    cardColor = cardColor,
    cardBorderColor = cardBorderColor,
    cardBorderWidth = cardBorderWidth,
    cardShape = cardShape,
    smallShape = RoundedCornerShape(smallRadius),
    buttonShape = buttonShape,
    chipShape = chipShape,
    keypadKeyColor = keypadKeyColor,
    keypadKeyBorder = keypadKeyBorder,
    needsFg = if (isDark) SlateNeeds else SlateNeedsLight,
    needsBg = if (isDark) SlateNeedsContainer else SlateNeedsContainerLight,
    otherFg = if (isDark) TealOther else TealOtherLight,
    otherBg = if (isDark) TealOtherContainer else TealOtherContainerLight,
    statusGreen = if (isDark) StatusGreen else StatusGreenLight,
    statusGreenBg = if (isDark) StatusGreenContainer else StatusGreenContainerLight,
    statusGreenOnBg = if (isDark) StatusGreenOnContainer else StatusGreenOnContainerLight,
    statusAmber = if (isDark) StatusAmber else StatusAmberLight,
    statusAmberBg = if (isDark) StatusAmberContainer else StatusAmberContainerLight,
    statusAmberOnBg = if (isDark) StatusAmberOnContainer else StatusAmberOnContainerLight,
    statusRed = if (isDark) StatusRed else StatusRedLight,
    statusRedBg = if (isDark) StatusRedContainer else StatusRedContainerLight,
    statusRedOnBg = if (isDark) StatusRedOnContainer else StatusRedOnContainerLight,
    dmzBillBorder = if (isDark) DmzBillBorderDark.copy(alpha = 0.30f) else DmzBillBorderLight.copy(alpha = 0.30f),
    dmzBnplBorder = if (isDark) DmzBnplBorderDark.copy(alpha = 0.28f) else DmzBnplBorderLight.copy(alpha = 0.26f),
    moneyDisplayStyle = TextStyle(
      fontFamily = amountFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = 30.sp,
      lineHeight = 36.sp,
      letterSpacing = if (amountFamily == JetBrainsMono) (-0.5).sp else (-0.8).sp,
      fontFeatureSettings = "tnum",
    ),
    moneyTitleStyle = TextStyle(
      fontFamily = amountFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = 20.sp,
      lineHeight = 26.sp,
      letterSpacing = (-0.25).sp,
      fontFeatureSettings = "tnum",
    ),
    moneyBodyStyle = TextStyle(
      fontFamily = amountFamily,
      fontWeight = FontWeight.Medium,
      fontSize = 14.sp,
      lineHeight = 20.sp,
      fontFeatureSettings = "tnum",
    ),
    activePrimary = colorScheme.primary,
  )

  CompositionLocalProvider(LocalCadenceTokens provides tokens) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = shapes,
      content = content,
    )
  }
}
