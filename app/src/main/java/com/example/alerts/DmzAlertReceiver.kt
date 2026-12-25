package com.example.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.LocalJsonRepository
import com.example.domain.DmzPayExecutionResult
import com.example.domain.DmzPaymentExecutor
import java.time.LocalDate

/**
 * Handles DMZ due-date alarm firings, notification actions ("Pay & Log", "Snooze 3h"),
 * and system reschedule broadcasts (BOOT_COMPLETED, package update, clock/timezone changes).
 */
class DmzAlertReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val appContext = context.applicationContext

    when (action) {
      Intent.ACTION_BOOT_COMPLETED,
      Intent.ACTION_MY_PACKAGE_REPLACED,
      Intent.ACTION_TIME_CHANGED,
      Intent.ACTION_TIMEZONE_CHANGED -> {
        val data = LocalJsonRepository(appContext).loadSync()
        DmzAlertScheduler.rescheduleAll(appContext, data)
      }

      DmzAlertContract.ACTION_FIRE_ALERT -> {
        val itemId = intent.getStringExtra(DmzAlertContract.EXTRA_ITEM_ID) ?: return
        val dueDateIso = intent.getStringExtra(DmzAlertContract.EXTRA_DUE_DATE)
        val kind = runCatching {
          DmzAlertKind.valueOf(intent.getStringExtra(DmzAlertContract.EXTRA_ALERT_KIND).orEmpty())
        }.getOrDefault(DmzAlertKind.DAY_OF)

        if (kind == DmzAlertKind.SNOOZE) {
          DmzAlertScheduler.clearSnoozeRecord(appContext, itemId)
        }

        val data = LocalJsonRepository(appContext).loadSync()
        if (!data.settings.dmzAlertsEnabled) return
        val item = data.dmzItems.firstOrNull { it.id == itemId } ?: return
        if (!dueDateIso.isNullOrBlank() && item.nextDueDate.toString() != dueDateIso) {
          // Stale alarm from an already-paid or edited cycle
          return
        }
        DmzAlertScheduler.showAlertNotification(appContext, item, kind)
      }

      DmzAlertContract.ACTION_PAY_AND_LOG -> {
        val itemId = intent.getStringExtra(DmzAlertContract.EXTRA_ITEM_ID) ?: return
        val dueDateIso = intent.getStringExtra(DmzAlertContract.EXTRA_DUE_DATE)
        val repository = LocalJsonRepository(appContext)
        var itemForNotice: com.example.model.DmzItem? = null
        var payResult: DmzPayExecutionResult? = null
        val saved = repository.mutateSync { data ->
          val item = data.dmzItems.firstOrNull { it.id == itemId }
          itemForNotice = item
          if (item == null || (!dueDateIso.isNullOrBlank() && item.nextDueDate.toString() != dueDateIso)) {
            payResult = DmzPayExecutionResult.ItemNotFound
            return@mutateSync data
          }
          val result = DmzPaymentExecutor.payAndLog(
            data = data,
            itemId = itemId,
            paidAmountCents = null,
            today = LocalDate.now(),
          )
          payResult = result
          if (result is DmzPayExecutionResult.Success) result.updatedData else data
        }

        when (val result = payResult) {
          is DmzPayExecutionResult.Success -> {
            DmzAlertScheduler.cancelAlertsForItem(appContext, itemId)
            DmzAlertScheduler.rescheduleAll(appContext, saved)
            DmzDataChangeBus.notifyExternalChange()
          }
          is DmzPayExecutionResult.OverdraftBlocked -> {
            val item = itemForNotice
            if (item != null) {
              DmzAlertScheduler.showOverdraftNotice(appContext, item, result.accountName)
            }
          }
          DmzPayExecutionResult.ItemNotFound,
          null -> {
            DmzAlertScheduler.cancelAlertsForItem(appContext, itemId)
          }
          DmzPayExecutionResult.NoAccountAvailable,
          DmzPayExecutionResult.InvalidAmount -> {
            DmzAlertScheduler.dismissNotification(appContext, itemId)
          }
        }
      }

      DmzAlertContract.ACTION_SNOOZE_3H -> {
        val itemId = intent.getStringExtra(DmzAlertContract.EXTRA_ITEM_ID) ?: return
        val dueDateIso = intent.getStringExtra(DmzAlertContract.EXTRA_DUE_DATE)
        val data = LocalJsonRepository(appContext).loadSync()
        val item = data.dmzItems.firstOrNull { it.id == itemId }
        if (item == null || !data.settings.dmzAlertsEnabled) {
          DmzAlertScheduler.cancelAlertsForItem(appContext, itemId)
          return
        }
        val effectiveDueDate = dueDateIso?.takeIf { it.isNotBlank() } ?: item.nextDueDate.toString()
        DmzAlertScheduler.scheduleSnooze3h(
          context = appContext,
          itemId = item.id,
          dueDateIso = effectiveDueDate,
        )
      }
    }
  }
}
