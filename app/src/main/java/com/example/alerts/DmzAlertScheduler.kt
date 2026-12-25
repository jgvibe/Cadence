package com.example.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.BudgetData
import com.example.model.DmzItem
import java.time.ZonedDateTime

/**
 * Manages AlarmManager scheduling, snooze tracking, and high-importance audible
 * notification posting for DMZ due-date alerts.
 */
object DmzAlertScheduler {

  private const val PREFS_NAME = "cadence_dmz_alerts_prefs"
  private const val KEY_TRACKED_ITEM_IDS = "tracked_item_ids"
  private const val KEY_SNOOZE_PREFIX = "snooze_"

  fun ensureNotificationChannel(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    val audioAttributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()
    val channel = NotificationChannel(
      DmzAlertContract.CHANNEL_ID,
      context.getString(R.string.dmz_alert_channel_name),
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = context.getString(R.string.dmz_alert_channel_description)
      enableVibration(true)
      setSound(soundUri, audioAttributes)
    }
    manager.createNotificationChannel(channel)
  }

  fun rescheduleAll(
    context: Context,
    data: BudgetData,
    now: ZonedDateTime = ZonedDateTime.now(),
  ) {
    val appContext = context.applicationContext
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val previousIds = prefs.getStringSet(KEY_TRACKED_ITEM_IDS, emptySet()).orEmpty()
    val currentIds = data.dmzItems.map { it.id }.toSet()

    // Cancel all alarms for removed items (or for every item if master toggle is disabled)
    val idsToCancelCompletely = if (data.settings.dmzAlertsEnabled) {
      previousIds - currentIds
    } else {
      previousIds + currentIds
    }
    idsToCancelCompletely.forEach { itemId ->
      cancelAlertsForItem(appContext, itemId)
    }

    if (!data.settings.dmzAlertsEnabled) {
      prefs.edit().remove(KEY_TRACKED_ITEM_IDS).apply()
      return
    }

    ensureNotificationChannel(appContext)
    val nowMillis = now.toInstant().toEpochMilli()

    data.dmzItems.forEach { item ->
      cancelAlarmKind(appContext, item.id, DmzAlertKind.THREE_DAYS_BEFORE)
      cancelAlarmKind(appContext, item.id, DmzAlertKind.DAY_OF)

      val scheduledAlerts = DmzAlertCalculator.computeScheduledAlerts(
        item = item,
        settings = data.settings,
        now = now,
      )
      scheduledAlerts.forEach { alert ->
        scheduleAlarm(appContext, alert)
      }

      // Preserve any valid future snooze for the exact same cycle; clear stale snoozes
      val snoozeRaw = prefs.getString(snoozeKey(item.id), null)
      if (snoozeRaw != null) {
        val parsed = parseSnoozeRecord(snoozeRaw)
        if (parsed != null && parsed.first == item.nextDueDate.toString() && parsed.second > nowMillis) {
          scheduleAlarm(
            appContext,
            DmzScheduledAlert(
              itemId = item.id,
              kind = DmzAlertKind.SNOOZE,
              dueDateIso = parsed.first,
              triggerAtMillis = parsed.second,
              requestCode = DmzAlertCalculator.alarmRequestCode(item.id, DmzAlertKind.SNOOZE),
            ),
          )
        } else {
          cancelAlarmKind(appContext, item.id, DmzAlertKind.SNOOZE)
          prefs.edit().remove(snoozeKey(item.id)).apply()
        }
      }
    }

    prefs.edit().putStringSet(KEY_TRACKED_ITEM_IDS, currentIds).apply()
  }

  fun cancelAlertsForItem(context: Context, itemId: String) {
    val appContext = context.applicationContext
    DmzAlertKind.entries.forEach { kind ->
      cancelAlarmKind(appContext, itemId, kind)
    }
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().remove(snoozeKey(itemId)).apply()
    dismissNotification(appContext, itemId)
  }

  fun clearSnoozeRecord(context: Context, itemId: String) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().remove(snoozeKey(itemId)).apply()
  }

  fun scheduleSnooze3h(
    context: Context,
    itemId: String,
    dueDateIso: String,
    nowMillis: Long = System.currentTimeMillis(),
  ): Long {
    val appContext = context.applicationContext
    dismissNotification(appContext, itemId)
    cancelAlarmKind(appContext, itemId, DmzAlertKind.SNOOZE)

    val triggerAtMillis = DmzAlertCalculator.computeSnoozeTriggerMillis(nowMillis)
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val tracked = prefs.getStringSet(KEY_TRACKED_ITEM_IDS, emptySet()).orEmpty().toMutableSet()
    tracked.add(itemId)
    prefs.edit()
      .putStringSet(KEY_TRACKED_ITEM_IDS, tracked)
      .putString(snoozeKey(itemId), "$dueDateIso|$triggerAtMillis")
      .apply()

    scheduleAlarm(
      appContext,
      DmzScheduledAlert(
        itemId = itemId,
        kind = DmzAlertKind.SNOOZE,
        dueDateIso = dueDateIso,
        triggerAtMillis = triggerAtMillis,
        requestCode = DmzAlertCalculator.alarmRequestCode(itemId, DmzAlertKind.SNOOZE),
      ),
    )
    return triggerAtMillis
  }

  fun dismissNotification(context: Context, itemId: String) {
    runCatching {
      NotificationManagerCompat.from(context.applicationContext)
        .cancel(DmzAlertCalculator.notificationId(itemId))
    }
  }

  @SuppressLint("MissingPermission")
  fun showAlertNotification(
    context: Context,
    item: DmzItem,
    kind: DmzAlertKind,
  ): Boolean {
    val appContext = context.applicationContext
    if (!hasNotificationPermission(appContext)) return false

    ensureNotificationChannel(appContext)
    val content = DmzAlertCalculator.buildNotificationContent(item, kind)
    val notificationId = DmzAlertCalculator.notificationId(item.id)
    val dueDateIso = item.nextDueDate.toString()

    val payIntent = Intent(appContext, DmzAlertReceiver::class.java).apply {
      action = DmzAlertContract.ACTION_PAY_AND_LOG
      putExtra(DmzAlertContract.EXTRA_ITEM_ID, item.id)
      putExtra(DmzAlertContract.EXTRA_DUE_DATE, dueDateIso)
    }
    val payPendingIntent = PendingIntent.getBroadcast(
      appContext,
      DmzAlertCalculator.actionRequestCode(item.id, DmzAlertContract.ACTION_SLOT_PAY_LOG),
      payIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val snoozeIntent = Intent(appContext, DmzAlertReceiver::class.java).apply {
      action = DmzAlertContract.ACTION_SNOOZE_3H
      putExtra(DmzAlertContract.EXTRA_ITEM_ID, item.id)
      putExtra(DmzAlertContract.EXTRA_DUE_DATE, dueDateIso)
    }
    val snoozePendingIntent = PendingIntent.getBroadcast(
      appContext,
      DmzAlertCalculator.actionRequestCode(item.id, DmzAlertContract.ACTION_SLOT_SNOOZE_3H),
      snoozeIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val returnIntent = DmzAlertContract.createOpenDmzIntent(
      context = appContext,
      itemId = item.id,
      notificationId = notificationId,
    )
    val returnPendingIntent = PendingIntent.getActivity(
      appContext,
      DmzAlertCalculator.actionRequestCode(item.id, DmzAlertContract.ACTION_SLOT_RETURN_DMZ),
      returnIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(appContext, DmzAlertContract.CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_notification_dmz)
      .setContentTitle(content.title)
      .setContentText(content.body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(content.body))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_REMINDER)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .setOnlyAlertOnce(false)
      .setAutoCancel(true)
      .setContentIntent(returnPendingIntent)
      .addAction(
        0,
        appContext.getString(R.string.dmz_alert_action_pay_log),
        payPendingIntent,
      )
      .addAction(
        0,
        appContext.getString(R.string.dmz_alert_action_snooze_3h),
        snoozePendingIntent,
      )
      .addAction(
        0,
        appContext.getString(R.string.dmz_alert_action_return_dmz),
        returnPendingIntent,
      )
      .build()

    NotificationManagerCompat.from(appContext).notify(notificationId, notification)
    return true
  }

  @SuppressLint("MissingPermission")
  fun showOverdraftNotice(
    context: Context,
    item: DmzItem,
    accountName: String,
  ) {
    val appContext = context.applicationContext
    if (!hasNotificationPermission(appContext)) return
    ensureNotificationChannel(appContext)
    val notificationId = DmzAlertCalculator.notificationId(item.id)
    val returnPendingIntent = PendingIntent.getActivity(
      appContext,
      DmzAlertCalculator.actionRequestCode(item.id, DmzAlertContract.ACTION_SLOT_RETURN_DMZ),
      DmzAlertContract.createOpenDmzIntent(appContext, item.id, notificationId),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(appContext, DmzAlertContract.CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_notification_dmz)
      .setContentTitle(item.name)
      .setContentText("Not enough funds in $accountName · Tap to open The DMZ")
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_REMINDER)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .setAutoCancel(true)
      .setContentIntent(returnPendingIntent)
      .build()
    NotificationManagerCompat.from(appContext).notify(notificationId, notification)
  }

  fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  private fun scheduleAlarm(context: Context, alert: DmzScheduledAlert) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val pendingIntent = buildAlarmPendingIntent(
      context = context,
      itemId = alert.itemId,
      kind = alert.kind,
      dueDateIso = alert.dueDateIso,
      createIfMissing = true,
    ) ?: return

    val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
      runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
    runCatching {
      if (canExact) {
        alarmManager.setExactAndAllowWhileIdle(
          AlarmManager.RTC_WAKEUP,
          alert.triggerAtMillis,
          pendingIntent,
        )
      } else {
        alarmManager.setAndAllowWhileIdle(
          AlarmManager.RTC_WAKEUP,
          alert.triggerAtMillis,
          pendingIntent,
        )
      }
    }.onFailure {
      runCatching {
        alarmManager.setAndAllowWhileIdle(
          AlarmManager.RTC_WAKEUP,
          alert.triggerAtMillis,
          pendingIntent,
        )
      }
    }
  }

  private fun cancelAlarmKind(context: Context, itemId: String, kind: DmzAlertKind) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val existing = buildAlarmPendingIntent(
      context = context,
      itemId = itemId,
      kind = kind,
      dueDateIso = "",
      createIfMissing = false,
    ) ?: return
    runCatching { alarmManager.cancel(existing) }
    existing.cancel()
  }

  private fun buildAlarmPendingIntent(
    context: Context,
    itemId: String,
    kind: DmzAlertKind,
    dueDateIso: String,
    createIfMissing: Boolean,
  ): PendingIntent? {
    val intent = Intent(context, DmzAlertReceiver::class.java).apply {
      action = DmzAlertContract.ACTION_FIRE_ALERT
      putExtra(DmzAlertContract.EXTRA_ITEM_ID, itemId)
      putExtra(DmzAlertContract.EXTRA_ALERT_KIND, kind.name)
      if (dueDateIso.isNotEmpty()) {
        putExtra(DmzAlertContract.EXTRA_DUE_DATE, dueDateIso)
      }
    }
    val flags = if (createIfMissing) {
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    } else {
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
    }
    return PendingIntent.getBroadcast(
      context,
      DmzAlertCalculator.alarmRequestCode(itemId, kind),
      intent,
      flags,
    )
  }

  private fun snoozeKey(itemId: String): String = "$KEY_SNOOZE_PREFIX$itemId"

  private fun parseSnoozeRecord(raw: String): Pair<String, Long>? {
    val parts = raw.split('|')
    if (parts.size != 2) return null
    val millis = parts[1].toLongOrNull() ?: return null
    return parts[0] to millis
  }
}
