package com.example.widget

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.unit.ColorProvider

// Fixed widget-scoped dark neutral surfaces & borders (decoupled from in-app dynamic theme)
internal val WidgetCardBgColor = Color(0xFF0E1013)
internal val WidgetCardBorderColor = Color(0xFF2D323B)
internal val WidgetDividerColor = Color(0xFF23272F)
internal val WidgetPillBgColor = Color(0xFF1A1D22)
internal val WidgetPillBorderColor = Color(0xFF343A44)

// Fixed widget-scoped neutral text hierarchy
internal val WidgetTextPrimaryColor = Color(0xFFF5F7FA)
internal val WidgetTextSecondaryColor = Color(0xFFA0AAB4)
internal val WidgetTextTertiaryColor = Color(0xFF838C97)

// Locked Cadence Emerald semantic tokens (Safe to Spend positive cues & + Log primary action)
internal val WidgetEmeraldColor = Color(0xFF34D399)
internal val WidgetOnEmeraldColor = Color(0xFF04261B)
internal val WidgetEmeraldContainerColor = Color(0xFF0D3327)
internal val WidgetOnEmeraldContainerColor = Color(0xFF34D399)

// Locked transfer slate token
internal val WidgetTransferSlateColor = Color(0xFF94A3B8)

// Locked warning & danger semantic tokens
internal val WidgetStatusAmberColor = Color(0xFFFBBF24)
internal val WidgetStatusAmberBgColor = Color(0xFF332305)
internal val WidgetStatusAmberTextColor = Color(0xFFFDE68A)

internal val WidgetStatusRedColor = Color(0xFFEF4444)
internal val WidgetStatusRedBgColor = Color(0xFF381012)
internal val WidgetStatusRedTextColor = Color(0xFFFCA5A5)

// Locked red semantic treatment for DMZ Tally Undo
internal val WidgetUndoRedBgColor = Color(0xFF2C1115)
internal val WidgetUndoRedBorderColor = Color(0xFFEF4444)
internal val WidgetUndoRedTextColor = Color(0xFFF87171)

// Locked steel/slate blue semantic tokens for DMZ accents (DMZ · USD badge, + Custom, Next: bill chip)
internal val WidgetDmzBlueBgColor = Color(0xFF122234)
internal val WidgetDmzBlueBorderColor = Color(0xFF5B8BC0)
internal val WidgetDmzBlueTextColor = Color(0xFF93C5FD)

// Preserved red-outlined Next: BNPL micro-badge border
internal val WidgetDmzBnplBorderColor = Color(0xFFE05A64).copy(alpha = 0.78f)

/**
 * Fixed dark-neutral Glance visual tokens shared by both homescreen widgets.
 * Intentionally decoupled from the active in-app theme so widgets always render
 * with consistent dark neutral surfaces, subtle neutral card borders, and locked
 * semantic accent colors.
 */
data class WidgetPalette(
  val cardBackground: ColorProvider,
  val cardBorder: ColorProvider,
  val divider: ColorProvider,
  val textPrimary: ColorProvider,
  val textSecondary: ColorProvider,
  val textTertiary: ColorProvider,
  val pillBackground: ColorProvider,
  val pillBorder: ColorProvider,
  val emerald: ColorProvider,
  val onEmerald: ColorProvider,
  val emeraldContainer: ColorProvider,
  val onEmeraldContainer: ColorProvider,
  val transferFg: ColorProvider,
  val statusAmber: ColorProvider,
  val statusAmberBg: ColorProvider,
  val statusAmberText: ColorProvider,
  val statusRed: ColorProvider,
  val statusRedBg: ColorProvider,
  val statusRedText: ColorProvider,
  val undoBg: ColorProvider,
  val undoBorder: ColorProvider,
  val undoText: ColorProvider,
  val dmzBlueBg: ColorProvider,
  val dmzBlueBorder: ColorProvider,
  val dmzBlueText: ColorProvider,
  val dmzBnplBorder: ColorProvider,
  val cardBorderWidth: Dp,
  val pillBorderWidth: Dp,
  val outerCornerRadius: Dp,
  val innerCornerRadius: Dp,
  val pillCornerRadius: Dp,
)

object WidgetTheme {

  private val DEFAULT_OUTER_RADIUS = 20.dp
  private val CARD_BORDER_WIDTH = 2.dp
  private val PILL_BORDER_WIDTH = 1.5.dp
  private val PILL_CORNER_RADIUS = 12.dp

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
    systemCornerRadiusDp: Dp? = null,
  ): WidgetPalette {
    val outerRadius = if (systemCornerRadiusDp != null && systemCornerRadiusDp > 0.dp) {
      systemCornerRadiusDp
    } else {
      DEFAULT_OUTER_RADIUS
    }
    val innerRadius = (outerRadius - CARD_BORDER_WIDTH).coerceAtLeast(8.dp)

    return WidgetPalette(
      cardBackground = ColorProvider(WidgetCardBgColor),
      cardBorder = ColorProvider(WidgetCardBorderColor),
      divider = ColorProvider(WidgetDividerColor),
      textPrimary = ColorProvider(WidgetTextPrimaryColor),
      textSecondary = ColorProvider(WidgetTextSecondaryColor),
      textTertiary = ColorProvider(WidgetTextTertiaryColor),
      pillBackground = ColorProvider(WidgetPillBgColor),
      pillBorder = ColorProvider(WidgetPillBorderColor),
      emerald = ColorProvider(WidgetEmeraldColor),
      onEmerald = ColorProvider(WidgetOnEmeraldColor),
      emeraldContainer = ColorProvider(WidgetEmeraldContainerColor),
      onEmeraldContainer = ColorProvider(WidgetOnEmeraldContainerColor),
      transferFg = ColorProvider(WidgetTransferSlateColor),
      statusAmber = ColorProvider(WidgetStatusAmberColor),
      statusAmberBg = ColorProvider(WidgetStatusAmberBgColor),
      statusAmberText = ColorProvider(WidgetStatusAmberTextColor),
      statusRed = ColorProvider(WidgetStatusRedColor),
      statusRedBg = ColorProvider(WidgetStatusRedBgColor),
      statusRedText = ColorProvider(WidgetStatusRedTextColor),
      undoBg = ColorProvider(WidgetUndoRedBgColor),
      undoBorder = ColorProvider(WidgetUndoRedBorderColor),
      undoText = ColorProvider(WidgetUndoRedTextColor),
      dmzBlueBg = ColorProvider(WidgetDmzBlueBgColor),
      dmzBlueBorder = ColorProvider(WidgetDmzBlueBorderColor),
      dmzBlueText = ColorProvider(WidgetDmzBlueTextColor),
      dmzBnplBorder = ColorProvider(WidgetDmzBnplBorderColor),
      cardBorderWidth = CARD_BORDER_WIDTH,
      pillBorderWidth = PILL_BORDER_WIDTH,
      outerCornerRadius = outerRadius,
      innerCornerRadius = innerRadius,
      pillCornerRadius = PILL_CORNER_RADIUS,
    )
  }
}
