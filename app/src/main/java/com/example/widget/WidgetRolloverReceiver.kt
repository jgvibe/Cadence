package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Lightweight rollover receiver that refreshes the Tally widget (and main dashboard widget)
 * on midnight/YearMonth boundary changes, clock/timezone changes, boot, or package replacement
 * without opening the app.
 */
class WidgetRolloverReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (action !in HANDLED_ACTIONS) return

    val appContext = context.applicationContext
    val pendingResult = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        WidgetUpdater.refreshAllSuspend(appContext)
        WidgetRolloverScheduler.scheduleNextMidnight(appContext)
      } finally {
        pendingResult.finish()
      }
    }
  }

  companion object {
    private val HANDLED_ACTIONS = setOf(
      Intent.ACTION_DATE_CHANGED,
      Intent.ACTION_TIME_CHANGED,
      Intent.ACTION_TIMEZONE_CHANGED,
      Intent.ACTION_BOOT_COMPLETED,
      Intent.ACTION_MY_PACKAGE_REPLACED,
      WidgetRolloverScheduler.ACTION_MIDNIGHT_ROLLOVER,
    )
  }
}

object WidgetRolloverScheduler {

  const val ACTION_MIDNIGHT_ROLLOVER = "com.example.widget.ACTION_MIDNIGHT_ROLLOVER"
  private const val REQ_MIDNIGHT_ROLLOVER = 4201

  fun nextMidnightEpochMillis(now: ZonedDateTime = ZonedDateTime.now()): Long {
    // 5 seconds past local midnight ensures YearMonth.now() / LocalDate.now() have rolled over
    return now.toLocalDate()
      .plusDays(1)
      .atStartOfDay(now.zone)
      .plusSeconds(5)
      .toInstant()
      .toEpochMilli()
  }

  fun scheduleNextMidnight(
    context: Context,
    now: ZonedDateTime = ZonedDateTime.now(),
  ) {
    val appContext = context.applicationContext
    val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val intent = Intent(appContext, WidgetRolloverReceiver::class.java).apply {
      action = ACTION_MIDNIGHT_ROLLOVER
    }
    val pendingIntent = PendingIntent.getBroadcast(
      appContext,
      REQ_MIDNIGHT_ROLLOVER,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val triggerAtMillis = nextMidnightEpochMillis(now)
    runCatching {
      alarmManager.setAndAllowWhileIdle(
        AlarmManager.RTC,
        triggerAtMillis,
        pendingIntent,
      )
    }
  }
}
