package com.example.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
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
import com.example.R
import com.example.alerts.DmzDataChangeBus
import com.example.data.LocalJsonRepository
import com.example.domain.TallyEngine
import java.time.YearMonth

/**
 * Isolated DMZ Tally Glance widget.
 *
 * Strictly quarantined from live History, Needs, Wants, and Safe-to-Spend:
 * - Displays active YearMonth USD total (fallback: "$0.00" + "ready to log" when empty)
 * - Background quick-add ActionCallbacks: +$1, +$5, +$10 (no app launch, immediate refresh)
 * - Bottom row: + Custom (deep-links to DMZ Tally custom-add modal) and current-month-only Undo
 *   (cleanly hidden when no current-month entries exist)
 */
class CadenceTallyWidget : GlanceAppWidget() {

  override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

  override val sizeMode: SizeMode = SizeMode.Responsive(
    setOf(SIZE_3X2, SIZE_4X2),
  )

  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val appContext = context.applicationContext

    provideContent {
      val prefs = currentState<Preferences>()
      val dataRevision = prefs[KEY_DATA_REVISION] ?: 0L
      val diskVersion = LocalJsonRepository.fileLastModifiedMillis(appContext)
      val activeYearMonth = YearMonth.now()
      val activeMonthKey = activeYearMonth.toString()

      val renderState = remember(dataRevision, diskVersion, activeMonthKey) {
        val freshData = LocalJsonRepository(
          storageDir = appContext.filesDir,
          onDataChanged = null,
        ).loadSync()
        TallyWidgetRenderState(
          model = TallyWidgetSnapshotBuilder.build(
            entries = freshData.tallyEntries,
            currentYearMonth = activeYearMonth,
          ),
          palette = WidgetTheme.resolve(
            settings = freshData.settings,
            systemCornerRadiusDp = WidgetTheme.resolveSystemCornerRadiusDp(appContext),
          ),
        )
      }

      TallyWidgetContent(
        model = renderState.model,
        palette = renderState.palette,
      )
    }
  }

  companion object {
    val SIZE_3X2 = DpSize(180.dp, 110.dp)
    val SIZE_4X2 = DpSize(250.dp, 110.dp)

    val KEY_DATA_REVISION = longPreferencesKey("cadence_tally_data_revision")

    internal fun resolveHeroFontSizeSp(formattedTotalUsd: String): Int = when {
      formattedTotalUsd.length <= 7 -> 24
      formattedTotalUsd.length <= 9 -> 21
      else -> 18
    }

    internal fun resolveHistoryPillLabel(model: TallyWidgetModel): String? =
      if (model.isEmpty) null else "${model.statusSubtext} ›"
  }
}

private data class TallyWidgetRenderState(
  val model: TallyWidgetModel,
  val palette: WidgetPalette,
)

@Composable
private fun TallyWidgetContent(
  model: TallyWidgetModel,
  palette: WidgetPalette,
) {
  val context = LocalContext.current
  val outerCornerModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
  } else {
    GlanceModifier.cornerRadius(palette.outerCornerRadius)
  }

  // Outer crisp border frame aligned to One UI / system widget corner radius
  Box(
    modifier = GlanceModifier
      .fillMaxSize()
      .appWidgetBackground()
      .then(outerCornerModifier)
      .background(palette.tallyCardBorder)
      .padding(palette.cardBorderWidth),
  ) {
    Box(
      modifier = GlanceModifier
        .fillMaxSize()
        .cornerRadius(palette.innerCornerRadius)
        .background(palette.cardBackground)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
      Column(
        modifier = GlanceModifier.fillMaxSize(),
      ) {
        // 1. HEADER ROW: Active YearMonth label + isolated DMZ · USD badge (taps open DMZ -> Tallies)
        Row(
          modifier = GlanceModifier
            .fillMaxWidth()
            .clickable(
              actionStartActivity(
                WidgetLaunchContract.createLaunchIntent(
                  context = context,
                  action = WidgetLaunchAction.OpenDmzTallies,
                ),
              ),
            ),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = model.monthLabel,
            style = TextStyle(
              color = palette.textSecondary,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
          )

          Spacer(modifier = GlanceModifier.width(6.dp))

          Box(
            modifier = GlanceModifier
              .cornerRadius(7.dp)
              .background(palette.dmzBadgeBorder)
              .padding(1.5.dp),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier = GlanceModifier
                .cornerRadius(5.5.dp)
                .background(palette.dmzBadgeBg)
                .padding(horizontal = 6.dp, vertical = 2.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = context.getString(R.string.widget_tally_badge_usd),
                style = TextStyle(
                  color = palette.dmzBadgeText,
                  fontSize = 9.sp,
                  fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
              )
            }
          }
        }

        // 2. HERO TOTAL ROW: Left dollar total (opens DMZ -> Tallies) + right-aligned History pill (opens History sheet)
        // Kept as separate sibling click targets so RemoteViews hitboxes never nest or overlap.
        val heroFontSize = CadenceTallyWidget.resolveHeroFontSizeSp(model.formattedTotalUsd).sp
        val historyPillLabel = CadenceTallyWidget.resolveHistoryPillLabel(model)
        Row(
          modifier = GlanceModifier
            .fillMaxWidth()
            .height(44.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = GlanceModifier
              .defaultWeight()
              .fillMaxHeight()
              .clickable(
                actionStartActivity(
                  WidgetLaunchContract.createLaunchIntent(
                    context = context,
                    action = WidgetLaunchAction.OpenDmzTallies,
                  ),
                ),
              ),
            contentAlignment = Alignment.CenterStart,
          ) {
            Text(
              text = model.formattedTotalUsd,
              style = TextStyle(
                color = palette.textPrimary,
                fontSize = heroFontSize,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
              ),
              maxLines = 1,
            )
          }

          Spacer(modifier = GlanceModifier.width(6.dp))

          if (historyPillLabel != null) {
            TallyHistoryPill(
              label = historyPillLabel,
              palette = palette,
              context = context,
            )
          } else {
            Box(
              modifier = GlanceModifier
                .fillMaxHeight()
                .clickable(
                  actionStartActivity(
                    WidgetLaunchContract.createLaunchIntent(
                      context = context,
                      action = WidgetLaunchAction.OpenDmzTallies,
                    ),
                  ),
                ),
              contentAlignment = Alignment.CenterEnd,
            ) {
              Text(
                text = model.statusSubtext,
                style = TextStyle(
                  color = palette.textTertiary,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Medium,
                  textAlign = TextAlign.End,
                ),
                maxLines = 1,
              )
            }
          }
        }

        Spacer(modifier = GlanceModifier.defaultWeight())

        // 3. QUICK-ADD ROW: +$1, +$5, +$10 background ActionCallbacks (no app launch)
        Row(
          modifier = GlanceModifier
            .fillMaxWidth()
            .height(34.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TallyQuickAddPill(
            label = context.getString(R.string.tallies_quick_add_1),
            amountCents = 100L,
            palette = palette,
            modifier = GlanceModifier
              .defaultWeight()
              .fillMaxHeight(),
          )
          Spacer(modifier = GlanceModifier.width(6.dp))
          TallyQuickAddPill(
            label = context.getString(R.string.tallies_quick_add_5),
            amountCents = 500L,
            palette = palette,
            modifier = GlanceModifier
              .defaultWeight()
              .fillMaxHeight(),
          )
          Spacer(modifier = GlanceModifier.width(6.dp))
          TallyQuickAddPill(
            label = context.getString(R.string.tallies_quick_add_10),
            amountCents = 1_000L,
            palette = palette,
            modifier = GlanceModifier
              .defaultWeight()
              .fillMaxHeight(),
          )
        }

        // 4. BOTTOM ROW: + Custom (deep-links to DMZ Tally custom-add modal) & current-month-only Undo
        Row(
          modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .height(38.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = GlanceModifier
              .defaultWeight()
              .fillMaxHeight()
              .cornerRadius(palette.pillCornerRadius)
              .background(palette.accentBorder)
              .padding(palette.pillBorderWidth)
              .clickable(
                actionStartActivity(
                  WidgetLaunchContract.createLaunchIntent(
                    context = context,
                    action = WidgetLaunchAction.OpenDmzTallyCustom,
                  ),
                ),
              ),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius((palette.pillCornerRadius - palette.pillBorderWidth).coerceAtLeast(6.dp))
                .background(palette.accentContainer)
                .padding(horizontal = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = context.getString(R.string.tallies_quick_add_custom),
                style = TextStyle(
                  color = palette.accent,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  textAlign = TextAlign.Center,
                ),
                maxLines = 1,
              )
            }
          }

          if (model.canUndoCurrentMonth) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
              modifier = GlanceModifier
                .width(74.dp)
                .fillMaxHeight()
                .cornerRadius(palette.pillCornerRadius)
                .background(palette.pillBorder)
                .padding(palette.pillBorderWidth)
                .clickable(actionRunCallback<TallyUndoAction>()),
              contentAlignment = Alignment.Center,
            ) {
              Box(
                modifier = GlanceModifier
                  .fillMaxSize()
                  .cornerRadius((palette.pillCornerRadius - palette.pillBorderWidth).coerceAtLeast(6.dp))
                  .background(palette.pillBackground)
                  .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = context.getString(R.string.tallies_undo),
                  style = TextStyle(
                    color = palette.textSecondary,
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
    }
  }
}

@Composable
private fun TallyHistoryPill(
  label: String,
  palette: WidgetPalette,
  context: Context,
) {
  val pillCorner = palette.pillCornerRadius
  val borderWidth = 1.2.dp
  // Full 44dp-tall RemoteViews touch container with generous horizontal padding
  // wrapping a subtle rounded pill matching the in-app Tallies entry-count chip.
  Box(
    modifier = GlanceModifier
      .fillMaxHeight()
      .clickable(
        actionStartActivity(
          WidgetLaunchContract.createLaunchIntent(
            context = context,
            action = WidgetLaunchAction.OpenDmzTallyHistory,
          ),
        ),
      )
      .padding(start = 4.dp),
    contentAlignment = Alignment.CenterEnd,
  ) {
    Box(
      modifier = GlanceModifier
        .height(34.dp)
        .cornerRadius(pillCorner)
        .background(palette.divider)
        .padding(borderWidth),
      contentAlignment = Alignment.Center,
    ) {
      Box(
        modifier = GlanceModifier
          .fillMaxHeight()
          .cornerRadius((pillCorner - borderWidth).coerceAtLeast(6.dp))
          .background(palette.surfaceContainer)
          .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = label,
          style = TextStyle(
            color = palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
          ),
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun TallyQuickAddPill(
  label: String,
  amountCents: Long,
  palette: WidgetPalette,
  modifier: GlanceModifier,
) {
  Box(
    modifier = modifier
      .cornerRadius(palette.pillCornerRadius)
      .background(palette.pillBorder)
      .padding(palette.pillBorderWidth)
      .clickable(
        actionRunCallback<TallyQuickAddAction>(
          actionParametersOf(TallyQuickAddAction.KEY_AMOUNT_CENTS to amountCents),
        ),
      ),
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
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          fontFamily = FontFamily.Monospace,
          textAlign = TextAlign.Center,
        ),
        maxLines = 1,
      )
    }
  }
}

/**
 * Isolated background mutation helpers used by Tally widget ActionCallbacks and unit tests.
 * Touches ONLY `BudgetData.tallyEntries`; zero mutation of History, Accounts, Needs, Wants, or DMZ Bills.
 */
object TallyWidgetMutations {

  suspend fun appendQuickAdd(
    repository: LocalJsonRepository,
    amountCents: Long,
    currentYearMonth: YearMonth = YearMonth.now(),
    timestampEpochMillis: Long = System.currentTimeMillis(),
  ): Boolean {
    if (amountCents <= 0L) return false
    val currentData = repository.load()
    val updatedEntries = TallyEngine.addEntry(
      entries = currentData.tallyEntries,
      amountCents = amountCents,
      currentYearMonth = currentYearMonth,
      timestampEpochMillis = timestampEpochMillis,
    )
    if (updatedEntries === currentData.tallyEntries) return false
    repository.save(currentData.copy(tallyEntries = updatedEntries))
    return true
  }

  suspend fun undoCurrentMonth(
    repository: LocalJsonRepository,
    currentYearMonth: YearMonth = YearMonth.now(),
  ): Boolean {
    val currentData = repository.load()
    if (!TallyEngine.canUndoCurrentMonth(currentData.tallyEntries, currentYearMonth)) {
      return false
    }
    val updatedEntries = TallyEngine.undoLastInMonth(
      entries = currentData.tallyEntries,
      currentYearMonth = currentYearMonth,
    )
    if (updatedEntries.size == currentData.tallyEntries.size) return false
    repository.save(currentData.copy(tallyEntries = updatedEntries))
    return true
  }
}

/**
 * Background Glance ActionCallback for +$1, +$5, and +$10 Tally increments.
 * Appends strictly to DMZ `tallyEntries` without opening the app and refreshes the Tally widget.
 */
class TallyQuickAddAction : ActionCallback {

  override suspend fun onAction(
    context: Context,
    glanceId: GlanceId,
    parameters: ActionParameters,
  ) {
    val amountCents = parameters[KEY_AMOUNT_CENTS] ?: return
    val appContext = context.applicationContext
    val repository = LocalJsonRepository(
      storageDir = appContext.filesDir,
      onDataChanged = null,
    )
    if (TallyWidgetMutations.appendQuickAdd(repository, amountCents, YearMonth.now())) {
      DmzDataChangeBus.notifyExternalChange()
      WidgetUpdater.refreshTallyOnlySuspend(appContext)
    }
  }

  companion object {
    val KEY_AMOUNT_CENTS = ActionParameters.Key<Long>("tally_amount_cents")
  }
}

/**
 * Background Glance ActionCallback for current-month-only Tally Undo.
 * Never touches past months or live budget data.
 */
class TallyUndoAction : ActionCallback {

  override suspend fun onAction(
    context: Context,
    glanceId: GlanceId,
    parameters: ActionParameters,
  ) {
    val appContext = context.applicationContext
    val repository = LocalJsonRepository(
      storageDir = appContext.filesDir,
      onDataChanged = null,
    )
    if (TallyWidgetMutations.undoCurrentMonth(repository, YearMonth.now())) {
      DmzDataChangeBus.notifyExternalChange()
      WidgetUpdater.refreshTallyOnlySuspend(appContext)
    }
  }
}
