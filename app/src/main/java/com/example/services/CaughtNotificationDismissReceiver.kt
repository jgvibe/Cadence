package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.data.LocalJsonRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CaughtNotificationDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra("notification_id", -1)
        if (notificationId != -1) {
            runCatching {
                NotificationManagerCompat.from(context.applicationContext).cancel(notificationId)
            }
        }
        val markHandled = intent.getBooleanExtra("cadence_mark_handled", true)
        val caughtId = intent.getStringExtra("cadence_caught_notification_id")
        if (!markHandled || caughtId.isNullOrBlank()) return
        val repo = LocalJsonRepository(context.applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            repo.mutateSync { data ->
                val updatedList = data.caughtNotifications.map {
                    if (it.id == caughtId) it.copy(handled = true) else it
                }
                data.copy(caughtNotifications = updatedList)
            }
        }
    }
}
