package com.example.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

class CadenceAnalyticsWidgetProvider : GlanceAppWidgetReceiver() {

  override val glanceAppWidget: GlanceAppWidget = CadenceAnalyticsWidget()

  override fun onEnabled(context: Context) {
    super.onEnabled(context)
    WidgetRolloverScheduler.scheduleNextMidnight(context.applicationContext)
  }
}
