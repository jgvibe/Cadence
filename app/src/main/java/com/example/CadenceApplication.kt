package com.example

import android.app.Application
import com.example.alerts.DmzAlertScheduler
import com.example.alerts.WatchtowerAlertNotifier
import com.example.wear.WearSyncManager

class CadenceApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    WatchtowerAlertNotifier.ensureChannels(this)
    DmzAlertScheduler.ensureNotificationChannel(this)
    WearSyncManager.pushSafeToSpendAsync(this)
  }
}
