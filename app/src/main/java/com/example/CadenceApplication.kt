package com.example

import android.app.Application
import com.example.wear.WearSyncManager

class CadenceApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    WearSyncManager.pushSafeToSpendAsync(this)
  }
}
