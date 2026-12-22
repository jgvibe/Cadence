package com.example.widget

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider
import com.example.model.AccentPreset
import com.example.model.AppSettings
import com.example.model.CardStyle
import com.example.model.CornerStyle
import com.example.model.ThemeMode
import com.example.ui.theme.AmberContainerDark
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerDark
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.AmberOnPrimaryDark
import com.example.ui.theme.AmberOnPrimaryLight
import com.example.ui.theme.AmberPrimaryDark
import com.example.ui.theme.AmberPrimaryLight
import com.example.ui.theme.CrimsonContainerDark
import com.example.ui.theme.CrimsonContainerLight
import com.example.ui.theme.CrimsonOnContainerDark
import com.example.ui.theme.CrimsonOnContainerLight
import com.example.ui.theme.CrimsonOnPrimaryDark
import com.example.ui.theme.CrimsonOnPrimaryLight
import com.example.ui.theme.CrimsonPrimaryDark
import com.example.ui.theme.CrimsonPrimaryLight
import com.example.ui.theme.CyanContainerDark
import com.example.ui.theme.CyanContainerLight
import com.example.ui.theme.CyanOnContainerDark
import com.example.ui.theme.CyanOnContainerLight
import com.example.ui.theme.CyanOnPrimaryDark
import com.example.ui.theme.CyanOnPrimaryLight
import com.example.ui.theme.CyanPrimaryDark
import com.example.ui.theme.CyanPrimaryLight
import com.example.ui.theme.DmzBillBorderDark
import com.example.ui.theme.DmzBillBorderLight
import com.example.ui.theme.DmzBnplBorderDark
import com.example.ui.theme.DmzBnplBorderLight
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldOnPrimaryLight
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldPrimaryLight
import com.example.ui.theme.LightOutline
import com.example.ui.theme.LightOutlineStrong
import com.example.ui.theme.LightSurface
import com.example.ui.theme.LightSurfaceHigh
import com.example.ui.theme.LightSurfaceVariant
import com.example.ui.theme.LightTextPrimary
import com.example.ui.theme.LightTextSecondary
import com.example.ui.theme.LightTextTertiary
import com.example.ui.theme.OledOutline
import com.example.ui.theme.OledOutlineStrong
import com.example.ui.theme.OledSurface
import com.example.ui.theme.OledSurfaceHigh
import com.example.ui.theme.OledSurfaceVariant
import com.example.ui.theme.SlateNeeds
import com.example.ui.theme.SlateNeedsContainer
import com.example.ui.theme.SlateNeedsContainerLight
import com.example.ui.theme.SlateNeedsLight
import com.example.ui.theme.SoftDarkOutline
import com.example.ui.theme.SoftDarkOutlineStrong
import com.example.ui.theme.SoftDarkSurface
import com.example.ui.theme.SoftDarkSurfaceHigh
import com.example.ui.theme.SoftDarkSurfaceVariant
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberContainer
import com.example.ui.theme.StatusAmberContainerLight
import com.example.ui.theme.StatusAmberLight
import com.example.ui.theme.StatusAmberOnContainer
import com.example.ui.theme.StatusAmberOnContainerLight
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusGreenContainer
import com.example.ui.theme.StatusGreenContainerLight
import com.example.ui.theme.StatusGreenLight
import com.example.ui.theme.StatusGreenOnContainer
import com.example.ui.theme.StatusGreenOnContainerLight
import com.example.ui.theme.StatusRed
import com.example.ui.theme.StatusRedContainer
import com.example.ui.theme.StatusRedContainerLight
import com.example.ui.theme.StatusRedLight
import com.example.ui.theme.StatusRedOnContainer
import com.example.ui.theme.StatusRedOnContainerLight
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VioletContainerDark
import com.example.ui.theme.VioletContainerLight
import com.example.ui.theme.VioletOnContainerDark
import com.example.ui.theme.VioletOnContainerLight
import com.example.ui.theme.VioletOnPrimaryDark
import com.example.ui.theme.VioletOnPrimaryLight
import com.example.ui.theme.VioletPrimaryDark
import com.example.ui.theme.VioletPrimaryLight

/**
 * Glance-compatible visual tokens derived directly from the app's persisted
 * [AppSettings] (ThemeMode, AccentPreset, CardStyle, CornerStyle).
 *
 * Border stroke widths are intentionally 2x–2.5x DPI-scaled (2.dp–2.5.dp outer card,
 * 1.5.dp pills) so accent borders render crisply on high-density displays.
 */
data class WidgetPalette(
  val cardBackground: ColorProvider,
  val cardBorder: ColorProvider,
  val tallyCardBorder: ColorProvider,
  val surfaceContainer: ColorProvider,
  val surfaceContainerHigh: ColorProvider,
  val divider: ColorProvider,
  val textPrimary: ColorProvider,
  val textSecondary: ColorProvider,
  val textTertiary: ColorProvider,
  val accent: ColorProvider,
  val onAccent: ColorProvider,
  val accentContainer: ColorProvider,
  val onAccentContainer: ColorProvider,
  val accentBorder: ColorProvider,
  val pillBackground: ColorProvider,
  val pillBorder: ColorProvider,
  val needsFg: ColorProvider,
  val needsBg: ColorProvider,
  val statusGreen: ColorProvider,
  val statusGreenBg: ColorProvider,
  val statusGreenText: ColorProvider,
  val statusAmber: ColorProvider,
  val statusAmberBg: ColorProvider,
  val statusAmberText: ColorProvider,
  val statusRed: ColorProvider,
  val statusRedBg: ColorProvider,
  val statusRedText: ColorProvider,
  val dmzBadgeBg: ColorProvider,
  val dmzBadgeBorder: ColorProvider,
  val dmzBadgeText: ColorProvider,
  val dmzBnplBorder: ColorProvider,
  val cardBorderWidth: Dp,
  val pillBorderWidth: Dp,
  val outerCornerRadius: Dp,
  val innerCornerRadius: Dp,
  val pillCornerRadius: Dp,
)

object WidgetTheme {

  private data class AccentSet(
    val primary: Color,
    val onPrimary: Color,
    val container: Color,
    val onContainer: Color,
  )

  private fun accentFor(preset: AccentPreset, isDark: Boolean): AccentSet = when (preset) {
    AccentPreset.EMERALD, AccentPreset.DYNAMIC_WALLPAPER -> if (isDark) {
      AccentSet(EmeraldPrimary, EmeraldOnPrimary, EmeraldContainer, EmeraldOnContainer)
    } else {
      AccentSet(EmeraldPrimaryLight, EmeraldOnPrimaryLight, EmeraldContainerLight, EmeraldOnContainerLight)
    }
    AccentPreset.CRIMSON -> if (isDark) {
      AccentSet(CrimsonPrimaryDark, CrimsonOnPrimaryDark, CrimsonContainerDark, CrimsonOnContainerDark)
    } else {
      AccentSet(CrimsonPrimaryLight, CrimsonOnPrimaryLight, CrimsonContainerLight, CrimsonOnContainerLight)
    }
    AccentPreset.CYAN -> if (isDark) {
      AccentSet(CyanPrimaryDark, CyanOnPrimaryDark, CyanContainerDark, CyanOnContainerDark)
    } else {
      AccentSet(CyanPrimaryLight, CyanOnPrimaryLight, CyanContainerLight, CyanOnContainerLight)
    }
    AccentPreset.VIOLET -> if (isDark) {
      AccentSet(VioletPrimaryDark, VioletOnPrimaryDark, VioletContainerDark, VioletOnContainerDark)
    } else {
      AccentSet(VioletPrimaryLight, VioletOnPrimaryLight, VioletContainerLight, VioletOnContainerLight)
    }
    AccentPreset.AMBER -> if (isDark) {
      AccentSet(AmberPrimaryDark, AmberOnPrimaryDark, AmberContainerDark, AmberOnContainerDark)
    } else {
      AccentSet(AmberPrimaryLight, AmberOnPrimaryLight, AmberContainerLight, AmberOnContainerLight)
    }
  }

  private fun colorForMode(mode: ThemeMode, light: Color, dark: Color): ColorProvider = when (mode) {
    ThemeMode.LIGHT -> ColorProvider(light)
    ThemeMode.OLED_BLACK, ThemeMode.SOFT_DARK -> ColorProvider(dark)
    ThemeMode.SYSTEM -> ColorProvider(day = light, night = dark)
  }

  fun resolveSystemCornerRadiusDp(context: Context): Dp {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val resolved = runCatching {
        val px = context.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        (px / density).dp
      }.getOrNull()
      if (resolved != null && resolved > 0.dp) {
        return resolved.coerceIn(16.dp, 32.dp)
      }
    }
    return 24.dp
  }

  fun resolve(
    settings: AppSettings,
    systemCornerRadiusDp: Dp? = null,
  ): WidgetPalette {
    val mode = settings.themeMode
    val isPureOled = mode == ThemeMode.OLED_BLACK
    val darkAccent = accentFor(settings.accentPreset, isDark = true)
    val lightAccent = accentFor(settings.accentPreset, isDark = false)

    val darkSurface = if (isPureOled) OledSurface else SoftDarkSurface
    val darkSurfaceVar = if (isPureOled) OledSurfaceVariant else SoftDarkSurfaceVariant
    val darkSurfaceHigh = if (isPureOled) OledSurfaceHigh else SoftDarkSurfaceHigh
    val darkOutline = if (isPureOled) OledOutline else SoftDarkOutline
    val darkOutlineStrong = if (isPureOled) OledOutlineStrong else SoftDarkOutlineStrong

    val darkCardBg = when (settings.cardStyle) {
      CardStyle.TONAL -> darkSurfaceVar
      CardStyle.MINIMAL, CardStyle.OUTLINED_ACCENT -> darkSurface
    }
    val lightCardBg = when (settings.cardStyle) {
      CardStyle.TONAL -> LightSurfaceVariant
      CardStyle.MINIMAL, CardStyle.OUTLINED_ACCENT -> LightSurface
    }

    val darkCardBorder = when (settings.cardStyle) {
      CardStyle.OUTLINED_ACCENT -> darkAccent.primary.copy(alpha = 0.78f)
      CardStyle.MINIMAL -> darkOutlineStrong
      CardStyle.TONAL -> darkAccent.primary.copy(alpha = 0.45f)
    }
    val lightCardBorder = when (settings.cardStyle) {
      CardStyle.OUTLINED_ACCENT -> lightAccent.primary.copy(alpha = 0.80f)
      CardStyle.MINIMAL -> LightOutlineStrong
      CardStyle.TONAL -> lightAccent.primary.copy(alpha = 0.45f)
    }

    // Crisp 2x-2.5x DPI-scaled borders for QHD+ high-density displays
    val cardBorderWidth = when (settings.cardStyle) {
      CardStyle.OUTLINED_ACCENT -> 2.5.dp
      CardStyle.MINIMAL, CardStyle.TONAL -> 2.dp
    }
    val pillBorderWidth = 1.5.dp

    val configuredRadius = when (settings.cornerStyle) {
      CornerStyle.SHARP -> 12.dp
      CornerStyle.BALANCED -> 20.dp
      CornerStyle.PILL -> 24.dp
    }
    val outerRadius = if (systemCornerRadiusDp != null && systemCornerRadiusDp > 0.dp) {
      systemCornerRadiusDp
    } else {
      configuredRadius
    }
    val innerRadius = (outerRadius - cardBorderWidth).coerceAtLeast(8.dp)
    val pillRadius = when (settings.cornerStyle) {
      CornerStyle.SHARP -> 8.dp
      CornerStyle.BALANCED -> 12.dp
      CornerStyle.PILL -> 18.dp
    }

    // Distinct DMZ/Tally slate-blue border accent so Tally widget is visually separated from Safe-to-Spend
    val darkTallyBorder = DmzBillBorderDark.copy(alpha = 0.72f)
    val lightTallyBorder = DmzBillBorderLight.copy(alpha = 0.75f)

    return WidgetPalette(
      cardBackground = colorForMode(mode, lightCardBg, darkCardBg),
      cardBorder = colorForMode(mode, lightCardBorder, darkCardBorder),
      tallyCardBorder = colorForMode(mode, lightTallyBorder, darkTallyBorder),
      surfaceContainer = colorForMode(mode, LightSurfaceVariant, darkSurfaceVar),
      surfaceContainerHigh = colorForMode(mode, LightSurfaceHigh, darkSurfaceHigh),
      divider = colorForMode(mode, LightOutline, darkOutline),
      textPrimary = colorForMode(mode, LightTextPrimary, TextPrimary),
      textSecondary = colorForMode(mode, LightTextSecondary, TextSecondary),
      textTertiary = colorForMode(mode, LightTextTertiary, TextTertiary),
      accent = colorForMode(mode, lightAccent.primary, darkAccent.primary),
      onAccent = colorForMode(mode, lightAccent.onPrimary, darkAccent.onPrimary),
      accentContainer = colorForMode(mode, lightAccent.container, darkAccent.container),
      onAccentContainer = colorForMode(mode, lightAccent.onContainer, darkAccent.onContainer),
      accentBorder = colorForMode(
        mode,
        lightAccent.primary.copy(alpha = 0.72f),
        darkAccent.primary.copy(alpha = 0.70f),
      ),
      pillBackground = colorForMode(mode, LightSurfaceHigh, darkSurfaceHigh),
      pillBorder = colorForMode(mode, LightOutlineStrong, darkOutlineStrong),
      needsFg = colorForMode(mode, SlateNeedsLight, SlateNeeds),
      needsBg = colorForMode(mode, SlateNeedsContainerLight, SlateNeedsContainer),
      statusGreen = colorForMode(mode, StatusGreenLight, StatusGreen),
      statusGreenBg = colorForMode(mode, StatusGreenContainerLight, StatusGreenContainer),
      statusGreenText = colorForMode(mode, StatusGreenOnContainerLight, StatusGreenOnContainer),
      statusAmber = colorForMode(mode, StatusAmberLight, StatusAmber),
      statusAmberBg = colorForMode(mode, StatusAmberContainerLight, StatusAmberContainer),
      statusAmberText = colorForMode(mode, StatusAmberOnContainerLight, StatusAmberOnContainer),
      statusRed = colorForMode(mode, StatusRedLight, StatusRed),
      statusRedBg = colorForMode(mode, StatusRedContainerLight, StatusRedContainer),
      statusRedText = colorForMode(mode, StatusRedOnContainerLight, StatusRedOnContainer),
      dmzBadgeBg = colorForMode(mode, Color(0xFFE0ECFF), Color(0xFF102033)),
      dmzBadgeBorder = colorForMode(mode, DmzBillBorderLight.copy(alpha = 0.75f), DmzBillBorderDark.copy(alpha = 0.75f)),
      dmzBadgeText = colorForMode(mode, Color(0xFF1D4ED8), Color(0xFF93C5FD)),
      dmzBnplBorder = colorForMode(mode, DmzBnplBorderLight.copy(alpha = 0.78f), DmzBnplBorderDark.copy(alpha = 0.78f)),
      cardBorderWidth = cardBorderWidth,
      pillBorderWidth = pillBorderWidth,
      outerCornerRadius = outerRadius,
      innerCornerRadius = innerRadius,
      pillCornerRadius = pillRadius,
    )
  }
}
