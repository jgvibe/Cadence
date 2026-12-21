package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

object WidgetUpdater {

  fun refresh(context: Context) {
    val appContext = context.applicationContext
    val manager = AppWidgetManager.getInstance(appContext) ?: return
    val component = ComponentName(appContext, CadenceDashboardWidgetProvider::class.java)
    val widgetIds = manager.getAppWidgetIds(component)
    if (widgetIds.isEmpty()) return
    CadenceDashboardWidgetProvider.updateWidgets(appContext, manager, widgetIds)
  }
}
