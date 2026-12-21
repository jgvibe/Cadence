package com.example.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.example.R
import com.example.data.LocalJsonRepository
import com.example.model.BudgetData
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.time.LocalDate
import java.time.ZoneId

class CadenceDashboardWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    updateWidgets(context.applicationContext, appWidgetManager, appWidgetIds)
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle?,
  ) {
    updateWidgets(context.applicationContext, appWidgetManager, intArrayOf(appWidgetId))
  }

  companion object {
    private val COLOR_PRIMARY_TEXT = Color.parseColor("#F3F5F7")
    private val COLOR_SECONDARY_TEXT = Color.parseColor("#A0AAB4")
    private val COLOR_SLATE_TRANSFER = Color.parseColor("#94A3B8")
    private val COLOR_EMERALD = Color.parseColor("#34D399")
    private val COLOR_STATUS_GREEN_TEXT = Color.parseColor("#86EFAC")
    private val COLOR_STATUS_GREEN_INCOME = Color.parseColor("#22C55E")
    private val COLOR_STATUS_AMBER = Color.parseColor("#FBBF24")
    private val COLOR_STATUS_AMBER_TEXT = Color.parseColor("#FDE68A")
    private val COLOR_STATUS_RED = Color.parseColor("#EF4444")
    private val COLOR_STATUS_RED_TEXT = Color.parseColor("#FCA5A5")

    private val RECENT_ROW_IDS = intArrayOf(
      R.id.widget_recent_row_0,
      R.id.widget_recent_row_1,
      R.id.widget_recent_row_2,
    )
    private val RECENT_LABEL_IDS = intArrayOf(
      R.id.widget_recent_label_0,
      R.id.widget_recent_label_1,
      R.id.widget_recent_label_2,
    )
    private val RECENT_DATE_IDS = intArrayOf(
      R.id.widget_recent_date_0,
      R.id.widget_recent_date_1,
      R.id.widget_recent_date_2,
    )
    private val RECENT_AMOUNT_IDS = intArrayOf(
      R.id.widget_recent_amount_0,
      R.id.widget_recent_amount_1,
      R.id.widget_recent_amount_2,
    )

    fun updateWidgets(
      context: Context,
      appWidgetManager: AppWidgetManager,
      appWidgetIds: IntArray,
    ) {
      if (appWidgetIds.isEmpty()) return
      val data = LocalJsonRepository(context.applicationContext).loadSync()
      val views = buildRemoteViews(context.applicationContext, data)
      for (appWidgetId in appWidgetIds) {
        appWidgetManager.updateAppWidget(appWidgetId, views)
      }
    }

    internal fun buildRemoteViews(
      context: Context,
      data: BudgetData,
      today: LocalDate = LocalDate.now(),
      zoneId: ZoneId = ZoneId.systemDefault(),
    ): RemoteViews {
      val model = WidgetSnapshotBuilder.build(data = data, today = today, zoneId = zoneId)
      val views = RemoteViews(context.packageName, R.layout.widget_cadence_dashboard)

      // 1. TOP SECTION: Pacing & Totals
      views.setOnClickPendingIntent(
        R.id.widget_top_section,
        WidgetLaunchContract.createPendingIntent(
          context = context,
          action = WidgetLaunchAction.OpenHome,
          requestCode = WidgetLaunchContract.REQ_OPEN_HOME,
        ),
      )

      if (!model.isConfigured) {
        views.setTextViewText(R.id.widget_header_label, context.getString(R.string.widget_header_setup))
        views.setViewVisibility(R.id.widget_status_badge, View.GONE)
        views.setTextViewText(R.id.widget_hero_amount, context.getString(R.string.widget_setup_prompt))
        views.setTextColor(R.id.widget_hero_amount, COLOR_PRIMARY_TEXT)
        views.setTextViewText(R.id.widget_days_remaining, model.daysRemainingText)
        views.setViewVisibility(R.id.widget_pacing_subtext, View.GONE)
        views.setViewVisibility(R.id.widget_needs_row, View.GONE)
        views.setViewVisibility(R.id.widget_wants_row, View.GONE)
      } else {
        views.setTextViewText(
          R.id.widget_header_label,
          context.getString(
            if (model.hasWantsAccount) R.string.widget_header_default else R.string.widget_header_total,
          ),
        )
        views.setTextViewText(R.id.widget_hero_amount, model.heroAmountText)
        views.setTextViewText(R.id.widget_days_remaining, model.daysRemainingText)
        views.setViewVisibility(R.id.widget_pacing_subtext, View.VISIBLE)
        views.setTextViewText(R.id.widget_pacing_subtext, model.pacingSubtext)

        if (model.hasWantsAccount) {
          views.setViewVisibility(R.id.widget_status_badge, View.VISIBLE)
          when (model.wantsStatus) {
            WantsBudgetStatus.GREEN -> {
              views.setTextViewText(R.id.widget_status_badge, context.getString(R.string.widget_status_on_track))
              views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.widget_badge_green)
              views.setTextColor(R.id.widget_status_badge, COLOR_STATUS_GREEN_TEXT)
              views.setTextColor(R.id.widget_hero_amount, COLOR_PRIMARY_TEXT)
              views.setTextColor(R.id.widget_pacing_subtext, COLOR_EMERALD)
            }
            WantsBudgetStatus.AMBER -> {
              views.setTextViewText(R.id.widget_status_badge, context.getString(R.string.widget_status_over_pace))
              views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.widget_badge_amber)
              views.setTextColor(R.id.widget_status_badge, COLOR_STATUS_AMBER_TEXT)
              views.setTextColor(R.id.widget_hero_amount, COLOR_STATUS_AMBER)
              views.setTextColor(R.id.widget_pacing_subtext, COLOR_STATUS_AMBER)
            }
            WantsBudgetStatus.RED -> {
              views.setTextViewText(R.id.widget_status_badge, context.getString(R.string.widget_status_keep_dipped))
              views.setInt(R.id.widget_status_badge, "setBackgroundResource", R.drawable.widget_badge_red)
              views.setTextColor(R.id.widget_status_badge, COLOR_STATUS_RED_TEXT)
              views.setTextColor(R.id.widget_hero_amount, COLOR_STATUS_RED)
              views.setTextColor(R.id.widget_pacing_subtext, COLOR_STATUS_RED_TEXT)
            }
          }
        } else {
          views.setViewVisibility(R.id.widget_status_badge, View.GONE)
          views.setTextColor(R.id.widget_hero_amount, COLOR_PRIMARY_TEXT)
          views.setTextColor(R.id.widget_pacing_subtext, COLOR_SECONDARY_TEXT)
        }

        // Needs single-row available balance summary
        if (model.hasNeedsAccount) {
          views.setViewVisibility(R.id.widget_needs_row, View.VISIBLE)
          views.setTextViewText(R.id.widget_needs_summary, model.needsSummaryText)
        } else {
          views.setViewVisibility(R.id.widget_needs_row, View.GONE)
        }

        // Wants summary + status-colored thin progress bar
        if (model.hasWantsAccount) {
          views.setViewVisibility(R.id.widget_wants_row, View.VISIBLE)
          views.setTextViewText(R.id.widget_wants_summary, model.wantsSummaryText)
          val greenVis = if (model.wantsStatus == WantsBudgetStatus.GREEN) View.VISIBLE else View.GONE
          val amberVis = if (model.wantsStatus == WantsBudgetStatus.AMBER) View.VISIBLE else View.GONE
          val redVis = if (model.wantsStatus == WantsBudgetStatus.RED) View.VISIBLE else View.GONE
          views.setViewVisibility(R.id.widget_wants_progress_green, greenVis)
          views.setViewVisibility(R.id.widget_wants_progress_amber, amberVis)
          views.setViewVisibility(R.id.widget_wants_progress_red, redVis)
          views.setProgressBar(R.id.widget_wants_progress_green, 100, model.wantsProgressPercent, false)
          views.setProgressBar(R.id.widget_wants_progress_amber, 100, model.wantsProgressPercent, false)
          views.setProgressBar(R.id.widget_wants_progress_red, 100, model.wantsProgressPercent, false)
        } else {
          views.setViewVisibility(R.id.widget_wants_row, View.GONE)
        }
      }

      // 2. MIDDLE SECTION: Recent Activity (Fixed 3 rows)
      if (model.recentItems.isEmpty()) {
        views.setViewVisibility(R.id.widget_recent_empty, View.VISIBLE)
        for (i in RECENT_ROW_IDS.indices) {
          views.setViewVisibility(RECENT_ROW_IDS[i], View.GONE)
        }
      } else {
        views.setViewVisibility(R.id.widget_recent_empty, View.GONE)
        for (i in RECENT_ROW_IDS.indices) {
          val item = model.recentItems.getOrNull(i)
          if (item == null) {
            views.setViewVisibility(RECENT_ROW_IDS[i], View.GONE)
          } else {
            views.setViewVisibility(RECENT_ROW_IDS[i], View.VISIBLE)
            views.setTextViewText(RECENT_LABEL_IDS[i], item.label)
            views.setTextViewText(RECENT_DATE_IDS[i], item.shortDate)
            views.setTextViewText(RECENT_AMOUNT_IDS[i], item.formattedAmount)
            val amountColor = when (item.type) {
              TransactionType.INCOME -> COLOR_STATUS_GREEN_INCOME
              TransactionType.TRANSFER -> COLOR_SLATE_TRANSFER
              TransactionType.EXPENSE -> COLOR_PRIMARY_TEXT
            }
            views.setTextColor(RECENT_AMOUNT_IDS[i], amountColor)
            views.setOnClickPendingIntent(
              RECENT_ROW_IDS[i],
              WidgetLaunchContract.createPendingIntent(
                context = context,
                action = WidgetLaunchAction.EditTransaction(item.transactionId),
                requestCode = WidgetLaunchContract.REQ_RECENT_ROW_BASE + i,
                rowIndex = i,
              ),
            )
          }
        }
      }

      // 3. BOTTOM SECTION: Quick Action Bar
      views.setOnClickPendingIntent(
        R.id.widget_btn_add_needs,
        WidgetLaunchContract.createPendingIntent(
          context = context,
          action = WidgetLaunchAction.QuickAddNeeds,
          requestCode = WidgetLaunchContract.REQ_QUICK_NEEDS,
        ),
      )
      views.setOnClickPendingIntent(
        R.id.widget_btn_add_wants,
        WidgetLaunchContract.createPendingIntent(
          context = context,
          action = WidgetLaunchAction.QuickAddWants,
          requestCode = WidgetLaunchContract.REQ_QUICK_WANTS,
        ),
      )
      views.setOnClickPendingIntent(
        R.id.widget_btn_add_transfer,
        WidgetLaunchContract.createPendingIntent(
          context = context,
          action = WidgetLaunchAction.QuickAddTransfer,
          requestCode = WidgetLaunchContract.REQ_QUICK_TRANSFER,
        ),
      )
      views.setOnClickPendingIntent(
        R.id.widget_btn_favorites,
        WidgetLaunchContract.createPendingIntent(
          context = context,
          action = WidgetLaunchAction.OpenFavorites,
          requestCode = WidgetLaunchContract.REQ_OPEN_FAVORITES,
        ),
      )

      return views
    }
  }
}
