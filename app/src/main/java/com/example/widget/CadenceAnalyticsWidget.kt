package com.example.widget

import android.content.Context
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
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
import java.time.LocalDate
import java.time.ZoneId

/**
 * Compact 4x2 Cadence Analytics Glance widget.
 *
 * Displays tactical chrome with a Master Health LED header strip and 4 analytical rows:
 * - Header: Master Health LED dot (PACE + DMZ roll-up; excludes TALLY and TOP) + CADENCE · ANALYTICS
 * 1. PACE  — Wants-only spend pace (X% w/ Yd left) + projected EOM pill (uniform green/amber/red bucket styling)
 * 2. DMZ   — This month's DMZ BNPL share of monthly Wants budget + overdue pill
 * 3. TALLY — Isolated USD tallies current-month summary ([current] · [N log(s)]) + recency-weighted EOM trajectory (no bar, unified neutral white)
 * 4. TOP   — Largest single expense this month + days since last log (no bar, unified neutral white)
 *
 * Single tap anywhere on the widget opens History (default all-entries view).
 * Refreshes strictly on data or day changes via [WidgetUpdater] and [WidgetRolloverReceiver],
 * backed by [AnalyticsWidgetSnapshotCache] so history is never recomputed on launcher swipes.
 */
class CadenceAnalyticsWidget : GlanceAppWidget() {

  override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

  override val sizeMode: SizeMode = SizeMode.Single

  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val appContext = context.applicationContext

    provideContent {
      val prefs = currentState<Preferences>()
      val dataRevision = prefs[KEY_DATA_REVISION] ?: 0L
      val diskVersion = LocalJsonRepository.fileLastModifiedMillis(appContext)
      val today = LocalDate.now()
      val todayEpochDay = today.toEpochDay()
      val zoneId = ZoneId.systemDefault()

      val renderState = remember(dataRevision, diskVersion, todayEpochDay, zoneId.id) {
        val model = AnalyticsWidgetSnapshotCache.getOrCompute(
          storageDir = appContext.filesDir,
          diskVersionMillis = diskVersion,
          today = today,
          zoneId = zoneId,
        ) {
          LocalJsonRepository(
            storageDir = appContext.filesDir,
            onDataChanged = null,
          ).loadSync()
        }
        AnalyticsWidgetRenderState(
          model = model,
          palette = WidgetTheme.resolve(
            systemCornerRadiusDp = WidgetTheme.resolveSystemCornerRadiusDp(appContext),
          ),
        )
      }

      AnalyticsWidgetContent(
        model = renderState.model,
        palette = renderState.palette,
      )
    }
  }

  companion object {
    val KEY_DATA_REVISION = longPreferencesKey("cadence_analytics_data_revision")

    internal val NeutralWhiteColor: ColorProvider = ColorProvider(WidgetTextPrimaryColor)

    internal val TALLY_CLUSTER_GAP = 10.dp

    @DrawableRes
    internal fun resolveDotDrawable(tone: AnalyticsRowTone): Int = when (tone) {
      AnalyticsRowTone.POSITIVE -> R.drawable.widget_analytics_dot_green
      AnalyticsRowTone.WARNING -> R.drawable.widget_analytics_dot_amber
      AnalyticsRowTone.DANGER -> R.drawable.widget_analytics_dot_red
      AnalyticsRowTone.STEEL, AnalyticsRowTone.NEUTRAL -> R.drawable.widget_analytics_dot_slate
    }

    @DrawableRes
    internal fun resolveBarDrawable(tone: AnalyticsRowTone): Int = when (tone) {
      AnalyticsRowTone.POSITIVE -> R.drawable.widget_analytics_bar_green
      AnalyticsRowTone.WARNING -> R.drawable.widget_analytics_bar_amber
      AnalyticsRowTone.DANGER -> R.drawable.widget_analytics_bar_red
      AnalyticsRowTone.STEEL -> R.drawable.widget_analytics_bar_steel
      AnalyticsRowTone.NEUTRAL -> R.drawable.widget_analytics_bar_slate
    }

    @DrawableRes
    internal fun resolvePillDrawable(tone: AnalyticsRowTone): Int = when (tone) {
      AnalyticsRowTone.POSITIVE -> R.drawable.widget_analytics_pill_green
      AnalyticsRowTone.WARNING -> R.drawable.widget_analytics_pill_amber
      AnalyticsRowTone.DANGER -> R.drawable.widget_analytics_pill_red
      AnalyticsRowTone.STEEL, AnalyticsRowTone.NEUTRAL -> R.drawable.widget_analytics_pill_slate
    }

    internal fun resolveToneTextColor(
      tone: AnalyticsRowTone,
      palette: WidgetPalette,
    ): ColorProvider = when (tone) {
      AnalyticsRowTone.NEUTRAL -> NeutralWhiteColor
      AnalyticsRowTone.STEEL -> NeutralWhiteColor
      AnalyticsRowTone.POSITIVE -> palette.emerald
      AnalyticsRowTone.WARNING -> palette.statusAmber
      AnalyticsRowTone.DANGER -> palette.undoText
    }

    internal fun resolveTallyPrimaryColor(
      @Suppress("UNUSED_PARAMETER") tone: AnalyticsRowTone,
      @Suppress("UNUSED_PARAMETER") palette: WidgetPalette,
    ): ColorProvider = NeutralWhiteColor
  }
}

private data class AnalyticsWidgetRenderState(
  val model: AnalyticsWidgetModel,
  val palette: WidgetPalette,
)

@Composable
private fun AnalyticsWidgetContent(
  model: AnalyticsWidgetModel,
  palette: WidgetPalette,
) {
  val context = LocalContext.current
  val outerCornerModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
  } else {
    GlanceModifier.cornerRadius(palette.outerCornerRadius)
  }

  val tapAction = actionStartActivity(
    WidgetLaunchContract.createLaunchIntent(
      context = context,
      action = if (model.isConfigured) {
        WidgetLaunchAction.OpenHistory
      } else {
        WidgetLaunchAction.OpenHome
      },
    ),
  )

  Box(
    modifier = GlanceModifier
      .fillMaxSize()
      .appWidgetBackground()
      .then(outerCornerModifier)
      .background(palette.cardBorder)
      .padding(palette.cardBorderWidth),
  ) {
    Box(
      modifier = GlanceModifier
        .fillMaxSize()
        .cornerRadius(palette.innerCornerRadius)
        .background(palette.cardBackground)
        .clickable(tapAction)
        .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
      // 9 direct children max (header + header divider + 4 equal-weight rows + 3 dividers): stays within Glance's 10-child Column limit.
      Column(
        modifier = GlanceModifier.fillMaxSize(),
      ) {
        AnalyticsHeaderStrip(
          masterHealthTone = model.masterHealthTone,
          palette = palette,
        )

        RowDivider()

        if (!model.isConfigured) {
          Box(
            modifier = GlanceModifier
              .fillMaxWidth()
              .defaultWeight(),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = context.getString(R.string.widget_setup_prompt),
              style = TextStyle(
                color = palette.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
              ),
              maxLines = 1,
            )
          }
        } else {
          val paceColor = CadenceAnalyticsWidget.resolveToneTextColor(model.paceTone, palette)
          val neutralWhite = CadenceAnalyticsWidget.NeutralWhiteColor

          AnalyticsReadoutRow(
            barTone = model.paceTone,
            label = context.getString(R.string.widget_analytics_row_pace),
            primaryText = model.paceComparisonText,
            primaryColor = paceColor,
            secondaryText = model.eomDeltaText,
            secondaryColor = paceColor,
            secondaryPillTone = model.paceTone,
            modifier = GlanceModifier
              .fillMaxWidth()
              .defaultWeight(),
          )

          RowDivider()

          AnalyticsReadoutRow(
            barTone = model.dmzBarTone,
            label = context.getString(R.string.widget_analytics_row_dmz),
            primaryText = model.dmzShareText,
            primaryColor = CadenceAnalyticsWidget.resolveToneTextColor(model.dmzShareTone, palette),
            secondaryText = model.dmzOverdueText,
            secondaryColor = CadenceAnalyticsWidget.resolveToneTextColor(model.dmzOverdueTone, palette),
            secondaryPillTone = model.dmzOverdueTone,
            modifier = GlanceModifier
              .fillMaxWidth()
              .defaultWeight(),
          )

          RowDivider()

          TallyReadoutRow(
            label = context.getString(R.string.widget_analytics_row_tally),
            summaryText = model.tallySummaryText,
            trajectoryText = model.tallyTrajectoryText,
            textColor = neutralWhite,
            modifier = GlanceModifier
              .fillMaxWidth()
              .defaultWeight(),
          )

          RowDivider()

          AnalyticsReadoutRow(
            barTone = null,
            label = context.getString(R.string.widget_analytics_row_top),
            primaryText = model.largestEntryText,
            primaryColor = neutralWhite,
            secondaryText = model.recencyText,
            secondaryColor = neutralWhite,
            secondaryPillTone = null,
            modifier = GlanceModifier
              .fillMaxWidth()
              .defaultWeight(),
          )
        }
      }
    }
  }
}

@Composable
private fun AnalyticsHeaderStrip(
  masterHealthTone: AnalyticsRowTone,
  palette: WidgetPalette,
) {
  val context = LocalContext.current
  Row(
    modifier = GlanceModifier
      .fillMaxWidth()
      .padding(bottom = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = GlanceModifier
        .size(6.dp)
        .background(ImageProvider(CadenceAnalyticsWidget.resolveDotDrawable(masterHealthTone))),
    ) {}

    Spacer(modifier = GlanceModifier.width(6.dp))

    Text(
      text = context.getString(R.string.widget_analytics_header),
      style = TextStyle(
        color = palette.textTertiary,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.SansSerif,
      ),
      maxLines = 1,
    )
  }
}

@Composable
private fun AnalyticsReadoutRow(
  barTone: AnalyticsRowTone?,
  label: String,
  primaryText: String,
  primaryColor: ColorProvider,
  secondaryText: String,
  secondaryColor: ColorProvider,
  secondaryPillTone: AnalyticsRowTone?,
  modifier: GlanceModifier,
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (barTone != null) {
      Box(
        modifier = GlanceModifier
          .width(3.dp)
          .height(15.dp)
          .background(ImageProvider(CadenceAnalyticsWidget.resolveBarDrawable(barTone))),
      ) {}

      Spacer(modifier = GlanceModifier.width(7.dp))
    } else {
      Spacer(modifier = GlanceModifier.width(10.dp))
    }

    Text(
      text = label,
      style = TextStyle(
        color = AnalyticsRowLabelColor,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.SansSerif,
      ),
      maxLines = 1,
      modifier = GlanceModifier.width(38.dp),
    )

    Spacer(modifier = GlanceModifier.width(4.dp))

    Text(
      text = primaryText,
      style = TextStyle(
        color = primaryColor,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
      ),
      maxLines = 1,
      modifier = GlanceModifier.defaultWeight(),
    )

    Spacer(modifier = GlanceModifier.width(6.dp))

    if (secondaryPillTone != null) {
      Box(
        modifier = GlanceModifier
          .background(ImageProvider(CadenceAnalyticsWidget.resolvePillDrawable(secondaryPillTone)))
          .padding(horizontal = 7.dp, vertical = 1.5.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = secondaryText,
          style = TextStyle(
            color = secondaryColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.End,
          ),
          maxLines = 1,
        )
      }
    } else {
      Text(
        text = secondaryText,
        style = TextStyle(
          color = secondaryColor,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace,
          textAlign = TextAlign.End,
        ),
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun TallyReadoutRow(
  label: String,
  summaryText: String,
  trajectoryText: String,
  textColor: ColorProvider,
  modifier: GlanceModifier,
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Matches 3dp accent bar + 7dp gap from PACE/DMZ rows
    Spacer(modifier = GlanceModifier.width(10.dp))

    Text(
      text = label,
      style = TextStyle(
        color = AnalyticsRowLabelColor,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.SansSerif,
      ),
      maxLines = 1,
      modifier = GlanceModifier.width(38.dp),
    )

    Spacer(modifier = GlanceModifier.width(4.dp))

    // Leading zone: balanced current-month summary ([currentTally] · [N log(s)])
    Text(
      text = summaryText,
      style = TextStyle(
        color = textColor,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
      ),
      maxLines = 1,
      modifier = GlanceModifier.defaultWeight(),
    )

    if (trajectoryText.isNotEmpty()) {
      Spacer(modifier = GlanceModifier.width(CadenceAnalyticsWidget.TALLY_CLUSTER_GAP))

      // Trailing zone: unclipped EOM trajectory readout (~$X est, avg $X, or $X/log)
      Text(
        text = trajectoryText,
        style = TextStyle(
          color = textColor,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace,
          textAlign = TextAlign.End,
        ),
        maxLines = 1,
      )
    }
  }
}

private val AnalyticsRowDividerColor = ColorProvider(WidgetDividerColor.copy(alpha = 0.55f))
private val AnalyticsRowLabelColor = ColorProvider(Color(0xFF6B7380))

@Composable
private fun RowDivider() {
  Box(
    modifier = GlanceModifier
      .fillMaxWidth()
      .height(1.dp)
      .background(AnalyticsRowDividerColor),
  ) {}
}
