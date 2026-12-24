package com.example.alerts

import com.example.domain.DmzEngine
import com.example.model.AppSettings
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.util.CurrencyFormatter
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class DmzAlertKind {
  THREE_DAYS_BEFORE,
  DAY_OF,
  SNOOZE,
}

data class DmzScheduledAlert(
  val itemId: String,
  val kind: DmzAlertKind,
  val dueDateIso: String,
  val triggerAtMillis: Long,
  val requestCode: Int,
)

data class DmzAlertContent(
  val title: String,
  val body: String,
  val amountDueCents: Long,
  val dueDateFormatted: String,
  val typeLabel: String,
)

/**
 * Pure Kotlin DMZ due-date alert trigger & notification content calculator.
 * Reuses [DmzEngine.reconcileDerivedItem] so customRegularPaymentCents and
 * BNPL/Bill installment math remain the single source of truth.
 */
object DmzAlertCalculator {

  const val THREE_DAYS_LEAD: Long = 3L
  const val SNOOZE_HOURS: Long = 3L
  const val SNOOZE_DURATION_MILLIS: Long = SNOOZE_HOURS * 3_600_000L

  private val dueDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)

  fun resolveAmountDueCents(item: DmzItem): Long =
    DmzEngine.reconcileDerivedItem(item).currentDueAmountCents

  fun computeScheduledAlerts(
    item: DmzItem,
    settings: AppSettings,
    now: ZonedDateTime,
  ): List<DmzScheduledAlert> {
    if (!settings.dmzAlertsEnabled) return emptyList()

    val alertTime = LocalTime.of(
      settings.dmzAlertHour.coerceIn(0, 23),
      settings.dmzAlertMinute.coerceIn(0, 59),
    )
    val nowMillis = now.toInstant().toEpochMilli()
    val dueDateIso = item.nextDueDate.toString()

    val triggers = mutableListOf<DmzScheduledAlert>()

    if (settings.dmzAlertThreeDaysBefore) {
      val threeDaysBeforeMillis = item.nextDueDate
        .minusDays(THREE_DAYS_LEAD)
        .atTime(alertTime)
        .atZone(now.zone)
        .toInstant()
        .toEpochMilli()
      if (threeDaysBeforeMillis > nowMillis) {
        triggers.add(
          DmzScheduledAlert(
            itemId = item.id,
            kind = DmzAlertKind.THREE_DAYS_BEFORE,
            dueDateIso = dueDateIso,
            triggerAtMillis = threeDaysBeforeMillis,
            requestCode = alarmRequestCode(item.id, DmzAlertKind.THREE_DAYS_BEFORE),
          ),
        )
      }
    }

    if (settings.dmzAlertDayOf) {
      val dayOfMillis = item.nextDueDate
        .atTime(alertTime)
        .atZone(now.zone)
        .toInstant()
        .toEpochMilli()
      if (dayOfMillis > nowMillis) {
        triggers.add(
          DmzScheduledAlert(
            itemId = item.id,
            kind = DmzAlertKind.DAY_OF,
            dueDateIso = dueDateIso,
            triggerAtMillis = dayOfMillis,
            requestCode = alarmRequestCode(item.id, DmzAlertKind.DAY_OF),
          ),
        )
      }
    }

    return triggers
  }

  fun computeSnoozeTriggerMillis(
    nowMillis: Long,
    snoozeHours: Long = SNOOZE_HOURS,
  ): Long = nowMillis + snoozeHours.coerceAtLeast(1L) * 3_600_000L

  fun buildNotificationContent(
    item: DmzItem,
    kind: DmzAlertKind,
  ): DmzAlertContent {
    val resolved = DmzEngine.reconcileDerivedItem(item)
    val amountDueCents = resolved.currentDueAmountCents
    val amountText = CurrencyFormatter.formatCad(amountDueCents)
    val dueDateFormatted = resolved.nextDueDate.format(dueDateFormatter)
    val typeLabel = if (resolved.type == DmzItemType.BNPL) "BNPL" else "Bill"
    val typeDisplay = if (resolved.type == DmzItemType.BNPL && resolved.provider.isNotBlank()) {
      "BNPL (${resolved.provider})"
    } else {
      typeLabel
    }
    val timingPhrase = when (kind) {
      DmzAlertKind.THREE_DAYS_BEFORE -> "Due in 3 days ($dueDateFormatted)"
      DmzAlertKind.DAY_OF -> "Due today ($dueDateFormatted)"
      DmzAlertKind.SNOOZE -> "Due $dueDateFormatted"
    }
    return DmzAlertContent(
      title = resolved.name,
      body = "$typeDisplay · $amountText · $timingPhrase",
      amountDueCents = amountDueCents,
      dueDateFormatted = dueDateFormatted,
      typeLabel = typeLabel,
    )
  }

  fun formatAlertTime(hour: Int, minute: Int): String {
    val safeHour = hour.coerceIn(0, 23)
    val safeMinute = minute.coerceIn(0, 59)
    val amPm = if (safeHour < 12) "AM" else "PM"
    val hour12 = when (val mod = safeHour % 12) {
      0 -> 12
      else -> mod
    }
    return String.format(Locale.US, "%d:%02d %s", hour12, safeMinute, amPm)
  }

  private fun stableBucket(itemId: String): Int =
    ((itemId.hashCode().toLong() and 0x7FFF_FFFFL) % 50_000_000L).toInt()

  fun alarmRequestCode(itemId: String, kind: DmzAlertKind): Int =
    50_000 + stableBucket(itemId) * 4 + kind.ordinal

  fun actionRequestCode(itemId: String, actionSlot: Int): Int =
    250_000_000 + stableBucket(itemId) * 4 + (actionSlot and 0x3)

  fun notificationId(itemId: String): Int =
    60_000 + stableBucket(itemId)
}
