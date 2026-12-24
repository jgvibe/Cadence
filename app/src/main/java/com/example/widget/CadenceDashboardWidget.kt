package com.example.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.R
import com.example.data.LocalJsonRepository
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.time.LocalDate

/**
 * Overhauled Cadence main Safe-to-Spend home-screen Glance widget.
 *
 * Supports:
 * - Clean 2x1 layout (bare Needs/Wants Safe-to-Spend) without text clipping
 * - Standard 4x2 layout (hero pacing, Needs/Wants summary, optional next-due/BNPL micro-badge,
 *   and separated Quick-Log / Favorites bar)
 * - Expanded 4x3+ layout (adds recent activity rows while keeping the Quick-Log bar pinned)
 */
class CadenceDashboardWidget : GlanceAppWidget() {

  override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

  override val sizeMode: SizeMode = SizeMode.Responsive(
    setOf(SIZE_2X1, SIZE_4X2, SIZE_4X3),
  )

  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val appContext = context.applicationContext

    provideContent {
      val prefs = currentState<Preferences>()
      val dataRevision = prefs[KEY_DATA_REVISION] ?: 0L
      val diskVersion = LocalJsonRepository.fileLastModifiedMillis(appContext)
      val today = LocalDate.now()
      val todayEpochDay = today.toEpochDay()

      val renderState = remember(dataRevision, diskVersion, todayEpochDay) {
        val freshData = LocalJsonRepository(
          storageDir = appContext.filesDir,
          onDataChanged = null,
        ).loadSync()
        DashboardWidgetRenderState(
          model = WidgetSnapshotBuilder.build(data = freshData, today = today),
          palette = WidgetTheme.resolve(
            systemCornerRadiusDp = WidgetTheme.resolveSystemCornerRadiusDp(appContext),
          ),
        )
      }

      val size = LocalSize.current
      val isCompact2x1 = size.width < 220.dp || size.height < 105.dp
      val showRecentRows = size.width >= 220.dp && size.height >= 185.dp

      DashboardWidgetRoot(
        model = renderState.model,
        palette = renderState.palette,
        isCompact2x1 = isCompact2x1,
        showRecentRows = showRecentRows,
      )
    }
  }

  companion object {
    val SIZE_2X1 = DpSize(110.dp, 56.dp)
    val SIZE_4X2 = DpSize(250.dp, 110.dp)
    val SIZE_4X3 = DpSize(250.dp, 195.dp)

    val KEY_DATA_REVISION = longPreferencesKey("cadence_dashboard_data_revision")
  }
}

private data class DashboardWidgetRenderState(
  val model: WidgetDashboardModel,
  val palette: WidgetPalette,
)

@Composable
private fun DashboardWidgetRoot(
  model: WidgetDashboardModel,
  palette: WidgetPalette,
  isCompact2x1: Boolean,
  showRecentRows: Boolean,
) {
  val outerBorderColor = if (model.isConfigured && model.hasWantsAccount && model.wantsStatus == WantsBudgetStatus.RED) {
    palette.statusRed
  } else {
    palette.cardBorder
  }
  val outerCornerModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
  } else {
    GlanceModifier.cornerRadius(palette.outerCornerRadius)
  }

  // Outer crisp border frame aligned to One UI / Android system widget corner radius
  Box(
    modifier = GlanceModifier
      .fillMaxSize()
      .appWidgetBackground()
      .then(outerCornerModifier)
      .background(outerBorderColor)
      .padding(palette.cardBorderWidth),
  ) {
    Box(
      modifier = GlanceModifier
        .fillMaxSize()
        .cornerRadius(palette.innerCornerRadius)
        .background(palette.cardBackground),
    ) {
      if (isCompact2x1) {
        Compact2x1Content(
          model = model,
          palette = palette,
        )
      } else {
        Standard4x2Content(
          model = model,
          palette = palette,
          showRecentRows = showRecentRows,
        )
      }
    }
  }
}

@Composable
private fun Compact2x1Content(
  model: WidgetDashboardModel,
  palette: WidgetPalette,
) {
  val context = LocalContext.current
  val heroColor = heroAmountColor(model, palette)

  Column(
    modifier = GlanceModifier
      .fillMaxSize()
      .padding(horizontal = 10.dp, vertical = 7.dp)
      .clickable(
        actionStartActivity(
          WidgetLaunchContract.createLaunchIntent(context, WidgetLaunchAction.OpenHome),
        ),
      ),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val headerText = if (!model.isConfigured) {
      context.getString(R.string.widget_header_setup)
    } else {
      context.getString(R.string.widget_compact_safe_label)
    }

    Text(
      text = headerText,
      style = TextStyle(
        color = palette.textTertiary,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
      ),
      maxLines = 1,
      modifier = GlanceModifier.fillMaxWidth(),
    )

    Text(
      text = if (model.isConfigured) model.heroAmountText else context.getString(R.string.widget_setup_prompt_short),
      style = TextStyle(
        color = heroColor,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
      ),
      maxLines = 1,
      modifier = GlanceModifier.fillMaxWidth(),
    )

    if (model.isConfigured) {
      val bareLine = buildList {
        if (model.compactNeedsText.isNotEmpty()) add(model.compactNeedsText)
        if (model.compactWantsText.isNotEmpty()) add(model.compactWantsText)
      }.joinToString(" · ").ifEmpty { model.pacingSubtext }

      if (bareLine.isNotEmpty()) {
        Text(
          text = bareLine,
          style = TextStyle(
            color = palette.textSecondary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
          ),
          maxLines = 1,
          modifier = GlanceModifier.fillMaxWidth(),
        )
      }
    }
  }
}

@Composable
private fun Standard4x2Content(
  model: WidgetDashboardModel,
  palette: WidgetPalette,
  showRecentRows: Boolean,
) {
  val context = LocalContext.current
  val heroColor = heroAmountColor(model, palette)

  // Keep direct child count compact (4 children) so Glance never truncates the bottom Quick-Log bar.
  Column(
    modifier = GlanceModifier
      .fillMaxSize()
      .padding(horizontal = 12.dp, vertical = if (showRecentRows) 10.dp else 8.dp),
  ) {
    // 1. TOP HEADER ROW: Title + Wants status badge
    Row(
      modifier = GlanceModifier
        .fillMaxWidth()
        .clickable(
          actionStartActivity(
            WidgetLaunchContract.createLaunchIntent(context, WidgetLaunchAction.OpenHome),
          ),
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = when {
          !model.isConfigured -> context.getString(R.string.widget_header_setup)
          model.hasWantsAccount -> context.getString(R.string.widget_header_default)
          else -> context.getString(R.string.widget_header_total)
        },
        style = TextStyle(
          color = palette.textTertiary,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
        modifier = GlanceModifier.defaultWeight(),
      )

      if (model.isConfigured && model.hasWantsAccount) {
        Spacer(modifier = GlanceModifier.width(6.dp))
        val (statusText, statusBg, statusBorder, statusTextColor) = when (model.wantsStatus) {
          WantsBudgetStatus.GREEN -> Quad(
            context.getString(R.string.widget_status_on_track),
            palette.emeraldContainer,
            palette.emerald,
            palette.onEmeraldContainer,
          )
          WantsBudgetStatus.AMBER -> Quad(
            context.getString(R.string.widget_status_over_pace),
            palette.statusAmberBg,
            palette.statusAmber,
            palette.statusAmberText,
          )
          WantsBudgetStatus.RED -> Quad(
            context.getString(R.string.widget_status_keep_dipped),
            palette.statusRedBg,
            palette.statusRed,
            palette.statusRedText,
          )
        }
        BorderedBadge(
          text = statusText,
          bgColor = statusBg,
          borderColor = statusBorder,
          textColor = statusTextColor,
          borderWidth = palette.pillBorderWidth,
        )
      }
    }

    // 2. HERO SAFE-TO-SPEND & PACING SECTION
    Column(
      modifier = GlanceModifier
        .fillMaxWidth()
        .padding(top = if (showRecentRows) 4.dp else 2.dp)
        .clickable(
          actionStartActivity(
            WidgetLaunchContract.createLaunchIntent(context, WidgetLaunchAction.OpenHome),
          ),
        ),
    ) {
      if (!model.isConfigured) {
        Text(
          text = context.getString(R.string.widget_setup_prompt),
          style = TextStyle(
            color = palette.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
          ),
          maxLines = 1,
        )
        Text(
          text = model.daysRemainingText,
          style = TextStyle(
            color = palette.textSecondary,
            fontSize = 10.sp,
          ),
          maxLines = 1,
        )
      } else {
        Row(
          modifier = GlanceModifier.fillMaxWidth(),
          verticalAlignment = Alignment.Bottom,
        ) {
          Text(
            text = model.heroAmountText,
            style = TextStyle(
              color = heroColor,
              fontSize = 20.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
          )
          Spacer(modifier = GlanceModifier.width(6.dp))
          Column(horizontalAlignment = Alignment.End) {
            Text(
              text = model.daysRemainingText,
              style = TextStyle(
                color = palette.textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
              ),
              maxLines = 1,
            )
            if (model.pacingSubtext.isNotEmpty()) {
              Text(
                text = model.pacingSubtext,
                style = TextStyle(
                  color = pacingSubtextColor(model, palette),
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
              )
            }
          }
        }

        // Locked 2-account Needs/Wants stacked micro-stats + optional Next-Due / BNPL micro-badge
        val needsAmount = if (model.hasNeedsAccount) {
          extractSubtotalAmount(model.compactNeedsText, prefix = "Needs ")
        } else {
          ""
        }
        val wantsAmount = if (model.hasWantsAccount) {
          extractSubtotalAmount(model.compactWantsText, prefix = "Wants ")
        } else {
          ""
        }

        Row(
          modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = if (showRecentRows) 5.dp else 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (needsAmount.isNotEmpty()) {
              SubtotalMicroStatColumn(
                label = context.getString(R.string.widget_subtotal_simplii_label),
                amountText = needsAmount,
                palette = palette,
              )
            }
            if (needsAmount.isNotEmpty() && wantsAmount.isNotEmpty()) {
              Spacer(modifier = GlanceModifier.width(18.dp))
            }
            if (wantsAmount.isNotEmpty()) {
              SubtotalMicroStatColumn(
                label = context.getString(R.string.widget_subtotal_tangerine_label),
                amountText = wantsAmount,
                palette = palette,
                modifier = GlanceModifier.defaultWeight(),
              )
            }
          }

          val badge = model.nextDueBadge
          if (badge != null) {
            Spacer(modifier = GlanceModifier.width(8.dp))
            NextDueMicroBadge(
              badge = badge,
              palette = palette,
            )
          }
        }
      }
    }

    // 3. FLEXIBLE MIDDLE SECTION: Optional recent activity on taller 4x3+ widgets
    if (showRecentRows && model.isConfigured) {
      Column(
        modifier = GlanceModifier
          .fillMaxWidth()
          .defaultWeight()
          .padding(top = 6.dp),
      ) {
        Box(
          modifier = GlanceModifier
            .fillMaxWidth()
            .height(1.5.dp)
            .background(palette.divider),
        ) {}

        Text(
          text = context.getString(R.string.widget_recent_activity_header),
          style = TextStyle(
            color = palette.textTertiary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
          ),
          maxLines = 1,
          modifier = GlanceModifier.padding(top = 5.dp, bottom = 3.dp),
        )

        if (model.recentItems.isEmpty()) {
          Text(
            text = context.getString(R.string.widget_recent_empty),
            style = TextStyle(
              color = palette.textTertiary,
              fontSize = 11.sp,
            ),
            maxLines = 1,
          )
        } else {
          model.recentItems.take(3).forEachIndexed { index, item ->
            Row(
              modifier = GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .clickable(
                  actionStartActivity(
                    WidgetLaunchContract.createLaunchIntent(
                      context = context,
                      action = WidgetLaunchAction.EditTransaction(item.transactionId),
                      rowIndex = index,
                    ),
                  ),
                ),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = item.label,
                style = TextStyle(
                  color = palette.textPrimary,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
              )
              Spacer(modifier = GlanceModifier.width(6.dp))
              Text(
                text = item.shortDate,
                style = TextStyle(
                  color = palette.textTertiary,
                  fontSize = 10.sp,
                ),
                maxLines = 1,
              )
              Spacer(modifier = GlanceModifier.width(6.dp))
              val amtColor = when (item.type) {
                TransactionType.INCOME -> palette.emerald
                TransactionType.TRANSFER -> palette.transferFg
                TransactionType.EXPENSE -> palette.textPrimary
              }
              Text(
                text = item.formattedAmount,
                style = TextStyle(
                  color = amtColor,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  fontFamily = FontFamily.Monospace,
                ),
                maxLines = 1,
              )
            }
          }
        }
      }
    } else {
      Spacer(modifier = GlanceModifier.defaultWeight())
    }

    // 4. BOTTOM QUICK-LOG / FAVORITES SECTION (Live budget actions only — zero DMZ/Tally leakage)
    Column(
      modifier = GlanceModifier
        .fillMaxWidth()
        .padding(top = 6.dp),
    ) {
      Box(
        modifier = GlanceModifier
          .fillMaxWidth()
          .height(1.5.dp)
          .background(palette.divider),
      ) {}

      Box(
        modifier = GlanceModifier
          .fillMaxWidth()
          .padding(top = 6.dp),
      ) {
        QuickLogFavoritesBar(
          model = model,
          palette = palette,
        )
      }
    }
  }
}

@Composable
private fun QuickLogFavoritesBar(
  model: WidgetDashboardModel,
  palette: WidgetPalette,
) {
  val context = LocalContext.current
  val favorites = model.quickLogFavorites

  Row(
    modifier = GlanceModifier
      .fillMaxWidth()
      .height(34.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (favorites.isNotEmpty()) {
      favorites.take(3).forEachIndexed { index, fav ->
        if (index > 0) {
          Spacer(modifier = GlanceModifier.width(5.dp))
        }
        QuickLogPill(
          label = fav.label,
          palette = palette,
          style = QuickLogPillStyle.NEUTRAL,
          modifier = GlanceModifier
            .defaultWeight()
            .fillMaxHeight(),
          actionIntent = WidgetLaunchContract.createLaunchIntent(
            context = context,
            action = WidgetLaunchAction.QuickLogFavorite(fav.favoriteId),
            rowIndex = index,
          ),
        )
      }
      Spacer(modifier = GlanceModifier.width(5.dp))
      val defaultLogAction = if (model.hasWantsAccount) {
        WidgetLaunchAction.QuickAddWants
      } else {
        WidgetLaunchAction.QuickAddNeeds
      }
      QuickLogPill(
        label = context.getString(R.string.widget_action_quick_log),
        palette = palette,
        style = QuickLogPillStyle.PRIMARY_EMERALD,
        modifier = GlanceModifier
          .width(58.dp)
          .fillMaxHeight(),
        actionIntent = WidgetLaunchContract.createLaunchIntent(
          context = context,
          action = defaultLogAction,
        ),
      )
    } else {
      QuickLogPill(
        label = context.getString(R.string.widget_action_add_needs),
        palette = palette,
        style = QuickLogPillStyle.NEUTRAL,
        modifier = GlanceModifier
          .defaultWeight()
          .fillMaxHeight(),
        actionIntent = WidgetLaunchContract.createLaunchIntent(
          context = context,
          action = WidgetLaunchAction.QuickAddNeeds,
        ),
      )
      Spacer(modifier = GlanceModifier.width(5.dp))
      QuickLogPill(
        label = context.getString(R.string.widget_action_add_wants),
        palette = palette,
        style = QuickLogPillStyle.PRIMARY_EMERALD,
        modifier = GlanceModifier
          .defaultWeight()
          .fillMaxHeight(),
        actionIntent = WidgetLaunchContract.createLaunchIntent(
          context = context,
          action = WidgetLaunchAction.QuickAddWants,
        ),
      )
      Spacer(modifier = GlanceModifier.width(5.dp))
      QuickLogPill(
        label = context.getString(R.string.widget_action_favorites),
        palette = palette,
        style = QuickLogPillStyle.NEUTRAL,
        modifier = GlanceModifier
          .defaultWeight()
          .fillMaxHeight(),
        actionIntent = WidgetLaunchContract.createLaunchIntent(
          context = context,
          action = WidgetLaunchAction.OpenFavorites,
        ),
      )
    }
  }
}

private enum class QuickLogPillStyle {
  NEUTRAL,
  PRIMARY_EMERALD,
}

@Composable
private fun QuickLogPill(
  label: String,
  palette: WidgetPalette,
  style: QuickLogPillStyle,
  modifier: GlanceModifier,
  actionIntent: android.content.Intent,
) {
  when (style) {
    QuickLogPillStyle.PRIMARY_EMERALD -> {
      Box(
        modifier = modifier
          .cornerRadius(palette.pillCornerRadius)
          .background(palette.emerald)
          .clickable(actionStartActivity(actionIntent))
          .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = label,
          style = TextStyle(
            color = palette.onEmerald,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
          ),
          maxLines = 1,
        )
      }
    }
    QuickLogPillStyle.NEUTRAL -> {
      Box(
        modifier = modifier
          .cornerRadius(palette.pillCornerRadius)
          .background(palette.pillBorder)
          .padding(palette.pillBorderWidth)
          .clickable(actionStartActivity(actionIntent)),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius((palette.pillCornerRadius - palette.pillBorderWidth).coerceAtLeast(6.dp))
            .background(palette.pillBackground)
            .padding(horizontal = 6.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = label,
            style = TextStyle(
              color = palette.textPrimary,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
            ),
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun NextDueMicroBadge(
  badge: WidgetNextDueBadge,
  palette: WidgetPalette,
) {
  val context = LocalContext.current
  val bgColor = when {
    badge.isOverdue -> palette.statusRedBg
    badge.isUrgent -> palette.statusAmberBg
    else -> palette.dmzBlueBg
  }
  val borderColor = when {
    badge.isOverdue -> palette.statusRed
    badge.isUrgent -> palette.statusAmber
    badge.isBnpl -> palette.dmzBnplBorder
    else -> palette.dmzBlueBorder
  }
  val textColor = when {
    badge.isOverdue -> palette.statusRedText
    badge.isUrgent -> palette.statusAmberText
    else -> palette.dmzBlueText
  }

  Box(
    modifier = GlanceModifier
      .cornerRadius(8.dp)
      .background(borderColor)
      .padding(palette.pillBorderWidth)
      .clickable(
        actionStartActivity(
          WidgetLaunchContract.createLaunchIntent(context, WidgetLaunchAction.OpenDmzBills),
        ),
      ),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = GlanceModifier
        .cornerRadius(6.5.dp)
        .background(bgColor)
        .padding(horizontal = 6.dp, vertical = 2.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = badge.text,
        style = TextStyle(
          color = textColor,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun BorderedBadge(
  text: String,
  bgColor: ColorProvider,
  borderColor: ColorProvider,
  textColor: ColorProvider,
  borderWidth: Dp,
) {
  Box(
    modifier = GlanceModifier
      .cornerRadius(8.dp)
      .background(borderColor)
      .padding(borderWidth),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = GlanceModifier
        .cornerRadius(6.5.dp)
        .background(bgColor)
        .padding(horizontal = 6.dp, vertical = 2.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = text,
        style = TextStyle(
          color = textColor,
          fontSize = 8.sp,
          fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
      )
    }
  }
}

private fun heroAmountColor(
  model: WidgetDashboardModel,
  palette: WidgetPalette,
): ColorProvider {
  if (!model.isConfigured || !model.hasWantsAccount) return palette.textPrimary
  return when (model.wantsStatus) {
    WantsBudgetStatus.GREEN -> palette.textPrimary
    WantsBudgetStatus.AMBER -> palette.statusAmber
    WantsBudgetStatus.RED -> palette.statusRed
  }
}

private fun pacingSubtextColor(
  model: WidgetDashboardModel,
  palette: WidgetPalette,
): ColorProvider {
  if (!model.hasWantsAccount) return palette.textSecondary
  return when (model.wantsStatus) {
    WantsBudgetStatus.GREEN -> palette.emerald
    WantsBudgetStatus.AMBER -> palette.statusAmber
    WantsBudgetStatus.RED -> palette.statusRedText
  }
}

@Composable
private fun SubtotalMicroStatColumn(
  label: String,
  amountText: String,
  palette: WidgetPalette,
  modifier: GlanceModifier = GlanceModifier,
) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.Start,
  ) {
    Text(
      text = label,
      style = TextStyle(
        color = palette.textTertiary,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.SansSerif,
      ),
      maxLines = 1,
    )
    Text(
      text = amountText,
      style = TextStyle(
        color = palette.textPrimary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.SansSerif,
      ),
      maxLines = 1,
    )
  }
}

private fun extractSubtotalAmount(compactText: String, prefix: String): String =
  compactText.removePrefix(prefix).trim()

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
