package com.example.alerts

import android.Manifest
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
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LocalJsonRepository
import com.example.model.CaughtNotification
import com.example.model.WatchtowerMatchNotificationMode
import com.example.model.WatchtowerOutcome
import com.example.services.CaughtNotificationDismissReceiver
import java.util.Locale

/**
 * Posts Watchtower shade alerts on the Review and Auto-log channels.
 * Show plays the channel sound. Silent posts a quiet shade item. Off skips posting.
 */
object WatchtowerAlertNotifier {

  const val REVIEW_CHANNEL_ID = "cadence_watchtower_review_v1"
  const val AUTOLOG_CHANNEL_ID = "cadence_watchtower_autolog_v1"
  const val LEGACY_CHANNEL_ID = "cadence_detected_alerts"

  private const val COOLDOWN_MILLIS = 60_000L
  private val postedAlertDedupeMap = mutableMapOf<String, Long>()

  fun ensureChannels(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }

    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    val audioAttributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()

    val review = NotificationChannel(
      REVIEW_CHANNEL_ID,
      context.getString(R.string.watchtower_review_channel_name),
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = context.getString(R.string.watchtower_review_channel_description)
      enableVibration(true)
      setSound(soundUri, audioAttributes)
    }
    val autoLog = NotificationChannel(
      AUTOLOG_CHANNEL_ID,
      context.getString(R.string.watchtower_autolog_channel_name),
      NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
      description = context.getString(R.string.watchtower_autolog_channel_description)
      enableVibration(true)
      setSound(soundUri, audioAttributes)
    }
    manager.createNotificationChannel(review)
    manager.createNotificationChannel(autoLog)
  }

  fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  fun postReviewAlert(context: Context, caught: CaughtNotification) {
    val amountStr = caught.parsedAmount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
    val title = when {
      caught.isStage1Parked && amountStr.isNotEmpty() -> "Review $$amountStr from ${caught.appLabel}"
      caught.isStage1Parked -> "Review ${caught.appLabel}"
      amountStr.isNotEmpty() -> "$$amountStr from ${caught.appLabel}"
      else -> "Matched ${caught.appLabel}"
    }
    post(
      context = context,
      channelId = REVIEW_CHANNEL_ID,
      notificationId = (caught.timestampMillis % Int.MAX_VALUE).toInt(),
      title = title,
      body = caught.rawBody,
      dedupeId = caught.id,
      signature = signature(caught.packageName, caught.rawTitle, caught.rawBody),
      caughtId = caught.id,
      markHandledOnDismiss = !caught.isStage1Parked,
      category = NotificationCompat.CATEGORY_STATUS,
      priority = NotificationCompat.PRIORITY_HIGH,
    )
  }

  fun postAutoLogAlert(
    context: Context,
    outcome: WatchtowerOutcome,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    parsedAmount: Double?,
    timestampMillis: Long,
  ) {
    if (outcome != WatchtowerOutcome.EXPENSE && outcome != WatchtowerOutcome.INCOME) return
    val amountStr = parsedAmount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty()
    val contentTitle = when {
      outcome == WatchtowerOutcome.INCOME && amountStr.isNotEmpty() ->
        "Income $$amountStr from $appLabel"
      outcome == WatchtowerOutcome.INCOME -> "Income logged from $appLabel"
      amountStr.isNotEmpty() -> "Logged $$amountStr from $appLabel"
      else -> "Logged $appLabel"
    }
    val notificationId = 80_000_000 + ((timestampMillis % 10_000_000L).toInt())
    post(
      context = context,
      channelId = AUTOLOG_CHANNEL_ID,
      notificationId = notificationId,
      title = contentTitle,
      body = body.ifBlank { title },
      dedupeId = "autolog|$packageName|$timestampMillis",
      signature = signature(packageName, title, body),
      caughtId = null,
      markHandledOnDismiss = false,
      category = NotificationCompat.CATEGORY_STATUS,
      priority = NotificationCompat.PRIORITY_DEFAULT,
    )
  }

  private fun post(
    context: Context,
    channelId: String,
    notificationId: Int,
    title: String,
    body: String,
    dedupeId: String,
    signature: String,
    caughtId: String?,
    markHandledOnDismiss: Boolean,
    category: String,
    priority: Int,
  ) {
    val appContext = context.applicationContext
    val settings = LocalJsonRepository(appContext).loadSync().settings
    val mode = settings.watchtowerMatchNotificationMode
    if (mode == WatchtowerMatchNotificationMode.OFF) return
    if (!hasNotificationPermission(appContext)) return
    if (isDuplicate(dedupeId, signature)) return

    ensureChannels(appContext)
    val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    val openIntent = Intent(appContext, MainActivity::class.java).apply {
      action = Intent.ACTION_MAIN
      addCategory(Intent.CATEGORY_LAUNCHER)
      if (!caughtId.isNullOrBlank()) {
        putExtra("cadence_caught_notification_id", caughtId)
      }
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      appContext,
      notificationId,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val dismissIntent = Intent(appContext, CaughtNotificationDismissReceiver::class.java).apply {
      action = "com.example.ACTION_DISMISS_CAUGHT"
      putExtra("notification_id", notificationId)
      putExtra("cadence_mark_handled", markHandledOnDismiss)
      if (!caughtId.isNullOrBlank()) {
        putExtra("cadence_caught_notification_id", caughtId)
      }
    }
    val dismissPendingIntent = PendingIntent.getBroadcast(
      appContext,
      notificationId + 17,
      dismissIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val silent = mode == WatchtowerMatchNotificationMode.SILENT
    val builder = NotificationCompat.Builder(appContext, channelId)
      .setSmallIcon(R.drawable.ic_notification_watchtower)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setContentIntent(pendingIntent)
      .setAutoCancel(true)
      .setCategory(category)
      .setPriority(priority)
      .setOnlyAlertOnce(true)
      .addAction(0, "Dismiss", dismissPendingIntent)

    if (silent) {
      builder.setSilent(true)
      builder.setDefaults(0)
    } else {
      builder.setDefaults(NotificationCompat.DEFAULT_ALL)
    }

    manager.notify(notificationId, builder.build())
  }

  private fun isDuplicate(dedupeId: String, signature: String): Boolean {
    val now = System.currentTimeMillis()
    return synchronized(postedAlertDedupeMap) {
      val lastPostedSig = postedAlertDedupeMap[signature]
      val lastPostedId = postedAlertDedupeMap[dedupeId]
      val isDup = (lastPostedSig != null && now - lastPostedSig < COOLDOWN_MILLIS) ||
        (lastPostedId != null && now - lastPostedId < COOLDOWN_MILLIS)
      postedAlertDedupeMap[signature] = now
      postedAlertDedupeMap[dedupeId] = now
      postedAlertDedupeMap.entries.removeIf { now - it.value > COOLDOWN_MILLIS }
      isDup
    }
  }

  private fun signature(packageName: String, title: String, body: String): String =
    "${packageName.lowercase(Locale.ROOT)}|${title.trim().lowercase(Locale.ROOT)}|${body.trim().lowercase(Locale.ROOT)}"
}
