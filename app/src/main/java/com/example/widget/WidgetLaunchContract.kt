package com.example.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.MainActivity

sealed interface WidgetLaunchAction {
  data object OpenHome : WidgetLaunchAction
  data object QuickAddNeeds : WidgetLaunchAction
  data object QuickAddWants : WidgetLaunchAction
  data object QuickAddTransfer : WidgetLaunchAction
  data object OpenFavorites : WidgetLaunchAction
  data class EditTransaction(val transactionId: String) : WidgetLaunchAction
}

object WidgetLaunchContract {

  const val EXTRA_WIDGET_ACTION = "com.example.widget.EXTRA_WIDGET_ACTION"
  const val EXTRA_WIDGET_TX_ID = "com.example.widget.EXTRA_WIDGET_TX_ID"

  private const val VALUE_OPEN_HOME = "open_home"
  private const val VALUE_QUICK_NEEDS = "quick_needs"
  private const val VALUE_QUICK_WANTS = "quick_wants"
  private const val VALUE_QUICK_TRANSFER = "quick_transfer"
  private const val VALUE_OPEN_FAVORITES = "open_favorites"
  private const val VALUE_EDIT_TX = "edit_tx"

  private const val ACTION_OPEN_HOME = "com.example.widget.ACTION_OPEN_HOME"
  private const val ACTION_QUICK_NEEDS = "com.example.widget.ACTION_QUICK_NEEDS"
  private const val ACTION_QUICK_WANTS = "com.example.widget.ACTION_QUICK_WANTS"
  private const val ACTION_QUICK_TRANSFER = "com.example.widget.ACTION_QUICK_TRANSFER"
  private const val ACTION_OPEN_FAVORITES = "com.example.widget.ACTION_OPEN_FAVORITES"
  private const val ACTION_EDIT_TX_PREFIX = "com.example.widget.ACTION_EDIT_TX_"

  const val REQ_OPEN_HOME = 4100
  const val REQ_QUICK_NEEDS = 4101
  const val REQ_QUICK_WANTS = 4102
  const val REQ_QUICK_TRANSFER = 4103
  const val REQ_OPEN_FAVORITES = 4104
  const val REQ_RECENT_ROW_BASE = 4110

  fun createLaunchIntent(
    context: Context,
    action: WidgetLaunchAction,
    rowIndex: Int = 0,
  ): Intent = Intent(context, MainActivity::class.java).apply {
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
      Intent.FLAG_ACTIVITY_SINGLE_TOP or
      Intent.FLAG_ACTIVITY_CLEAR_TOP
    when (action) {
      WidgetLaunchAction.OpenHome -> {
        this.action = ACTION_OPEN_HOME
        putExtra(EXTRA_WIDGET_ACTION, VALUE_OPEN_HOME)
      }
      WidgetLaunchAction.QuickAddNeeds -> {
        this.action = ACTION_QUICK_NEEDS
        putExtra(EXTRA_WIDGET_ACTION, VALUE_QUICK_NEEDS)
      }
      WidgetLaunchAction.QuickAddWants -> {
        this.action = ACTION_QUICK_WANTS
        putExtra(EXTRA_WIDGET_ACTION, VALUE_QUICK_WANTS)
      }
      WidgetLaunchAction.QuickAddTransfer -> {
        this.action = ACTION_QUICK_TRANSFER
        putExtra(EXTRA_WIDGET_ACTION, VALUE_QUICK_TRANSFER)
      }
      WidgetLaunchAction.OpenFavorites -> {
        this.action = ACTION_OPEN_FAVORITES
        putExtra(EXTRA_WIDGET_ACTION, VALUE_OPEN_FAVORITES)
      }
      is WidgetLaunchAction.EditTransaction -> {
        this.action = "$ACTION_EDIT_TX_PREFIX$rowIndex"
        putExtra(EXTRA_WIDGET_ACTION, VALUE_EDIT_TX)
        putExtra(EXTRA_WIDGET_TX_ID, action.transactionId)
      }
    }
  }

  fun createPendingIntent(
    context: Context,
    action: WidgetLaunchAction,
    requestCode: Int,
    rowIndex: Int = 0,
  ): PendingIntent {
    val intent = createLaunchIntent(context, action, rowIndex)
    return PendingIntent.getActivity(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  fun parseLaunchAction(intent: Intent?): WidgetLaunchAction? {
    if (intent == null) return null
    val raw = intent.getStringExtra(EXTRA_WIDGET_ACTION) ?: return null
    return when (raw) {
      VALUE_OPEN_HOME -> WidgetLaunchAction.OpenHome
      VALUE_QUICK_NEEDS -> WidgetLaunchAction.QuickAddNeeds
      VALUE_QUICK_WANTS -> WidgetLaunchAction.QuickAddWants
      VALUE_QUICK_TRANSFER -> WidgetLaunchAction.QuickAddTransfer
      VALUE_OPEN_FAVORITES -> WidgetLaunchAction.OpenFavorites
      VALUE_EDIT_TX -> {
        val txId = intent.getStringExtra(EXTRA_WIDGET_TX_ID)?.takeIf { it.isNotBlank() }
        if (txId != null) WidgetLaunchAction.EditTransaction(txId) else null
      }
      else -> null
    }
  }

  fun clearLaunchExtras(intent: Intent?) {
    if (intent == null) return
    intent.removeExtra(EXTRA_WIDGET_ACTION)
    intent.removeExtra(EXTRA_WIDGET_TX_ID)
  }
}
