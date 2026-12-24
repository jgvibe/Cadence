package com.example.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Glance AppWidgetReceiver preserving the exact component name
 * (`com.example.widget.CadenceDashboardWidgetProvider`) so existing
 * pinned home-screen widget instances upgrade in-place without breaking.
 */
class CadenceDashboardWidgetProvider : GlanceAppWidgetReceiver() {

  override val glanceAppWidget: GlanceAppWidget = CadenceDashboardWidget()

  override fun onEnabled(context: Context) {
    super.onEnabled(context)
    WidgetRolloverScheduler.scheduleNextMidnight(context.applicationContext)
  }
}
