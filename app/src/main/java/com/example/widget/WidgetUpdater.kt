package com.example.widget

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object WidgetUpdater {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @VisibleForTesting
  @Volatile
  internal var onTallyRefreshListener: (() -> Unit)? = null

  @VisibleForTesting
  @Volatile
  internal var onAnalyticsRefreshListener: (() -> Unit)? = null

  fun refresh(context: Context) {
    val appContext = context.applicationContext
    scope.launch {
      refreshAllSuspend(appContext)
    }
  }

  fun refreshTallyOnly(context: Context) {
    val appContext = context.applicationContext
    scope.launch {
      refreshTallyOnlySuspend(appContext)
    }
  }

  suspend fun refreshAllSuspend(context: Context) {
    val appContext = context.applicationContext
    refreshDashboardOnlySuspend(appContext)
    refreshTallyOnlySuspend(appContext)
  }

  suspend fun refreshDashboardOnlySuspend(context: Context) {
    val appContext = context.applicationContext
    runCatching {
      val revision = System.nanoTime()
      val manager = GlanceAppWidgetManager(appContext)
      val ids = manager.getGlanceIds(CadenceDashboardWidget::class.java)
      for (id in ids) {
        updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, id) { prefs ->
          prefs.toMutablePreferences().apply {
            this[CadenceDashboardWidget.KEY_DATA_REVISION] = revision
          }
        }
      }
      CadenceDashboardWidget().updateAll(appContext)
    }
  }

  suspend fun refreshTallyOnlySuspend(context: Context) {
    val appContext = context.applicationContext
    onTallyRefreshListener?.invoke()
    runCatching {
      val revision = System.nanoTime()
      val manager = GlanceAppWidgetManager(appContext)
      val ids = manager.getGlanceIds(CadenceTallyWidget::class.java)
      for (id in ids) {
        updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, id) { prefs ->
          prefs.toMutablePreferences().apply {
            this[CadenceTallyWidget.KEY_DATA_REVISION] = revision
          }
        }
      }
      CadenceTallyWidget().updateAll(appContext)
    }
    refreshAnalyticsOnlySuspend(appContext)
  }

  suspend fun refreshAnalyticsOnlySuspend(context: Context) {
    val appContext = context.applicationContext
    onAnalyticsRefreshListener?.invoke()
    runCatching {
      val revision = System.nanoTime()
      val manager = GlanceAppWidgetManager(appContext)
      val ids = manager.getGlanceIds(CadenceAnalyticsWidget::class.java)
      for (id in ids) {
        updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, id) { prefs ->
          prefs.toMutablePreferences().apply {
            this[CadenceAnalyticsWidget.KEY_DATA_REVISION] = revision
          }
        }
      }
      CadenceAnalyticsWidget().updateAll(appContext)
    }
  }
}
