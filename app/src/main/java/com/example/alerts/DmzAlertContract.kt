package com.example.alerts

import android.content.Context
import android.content.Intent
import com.example.MainActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object DmzAlertContract {
  const val CHANNEL_ID = "dmz_due_alerts_v1"

  const val ACTION_FIRE_ALERT = "com.example.alerts.ACTION_FIRE_DMZ_ALERT"
  const val ACTION_PAY_AND_LOG = "com.example.alerts.ACTION_PAY_AND_LOG_DMZ"
  const val ACTION_SNOOZE_3H = "com.example.alerts.ACTION_SNOOZE_3H_DMZ"
  const val ACTION_OPEN_DMZ = "com.example.alerts.ACTION_OPEN_DMZ"

  const val EXTRA_ITEM_ID = "com.example.alerts.EXTRA_ITEM_ID"
  const val EXTRA_ALERT_KIND = "com.example.alerts.EXTRA_ALERT_KIND"
  const val EXTRA_DUE_DATE = "com.example.alerts.EXTRA_DUE_DATE"
  const val EXTRA_OPEN_DMZ = "com.example.alerts.EXTRA_OPEN_DMZ"
  const val EXTRA_DISMISS_NOTIFICATION_ID = "com.example.alerts.EXTRA_DISMISS_NOTIFICATION_ID"

  const val ACTION_SLOT_PAY_LOG = 0
  const val ACTION_SLOT_SNOOZE_3H = 1
  const val ACTION_SLOT_RETURN_DMZ = 2

  fun createOpenDmzIntent(
    context: Context,
    itemId: String,
    notificationId: Int,
  ): Intent = Intent(context, MainActivity::class.java).apply {
    action = "$ACTION_OPEN_DMZ.$itemId"
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
      Intent.FLAG_ACTIVITY_SINGLE_TOP or
      Intent.FLAG_ACTIVITY_CLEAR_TOP
    putExtra(EXTRA_OPEN_DMZ, true)
    putExtra(EXTRA_ITEM_ID, itemId)
    putExtra(EXTRA_DISMISS_NOTIFICATION_ID, notificationId)
  }

  fun isOpenDmzIntent(intent: Intent?): Boolean =
    intent?.getBooleanExtra(EXTRA_OPEN_DMZ, false) == true

  fun extractDismissNotificationId(intent: Intent?): Int? {
    val id = intent?.getIntExtra(EXTRA_DISMISS_NOTIFICATION_ID, -1) ?: -1
    return if (id >= 0) id else null
  }

  fun clearOpenDmzExtras(intent: Intent?) {
    if (intent == null) return
    intent.removeExtra(EXTRA_OPEN_DMZ)
    intent.removeExtra(EXTRA_ITEM_ID)
    intent.removeExtra(EXTRA_DISMISS_NOTIFICATION_ID)
  }
}

/**
 * In-process signal emitted when a background DMZ notification action (e.g., Pay & Log)
 * mutates local JSON so an active ViewModel refreshes immediately.
 */
object DmzDataChangeBus {
  private val _events = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
  val events: SharedFlow<Unit> = _events.asSharedFlow()

  fun notifyExternalChange() {
    _events.tryEmit(Unit)
  }
}
