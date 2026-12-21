package com.example.domain

import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

data class BnplSplit(
  val baseAmountCents: Long,
  val finalAmountCents: Long,
)

data class DmzSchedulePreviewEntry(
  val index: Int,
  val date: LocalDate,
  val amountCents: Long,
)

data class DmzSchedulePreview(
  val entries: List<DmzSchedulePreviewEntry>,
  val totalCount: Int?, // null for infinite Bill
  val payoffDate: LocalDate?,
)

sealed interface DmzPaymentResult {
  data object InvalidAmount : DmzPaymentResult

  data class Updated(
    val updatedItem: DmzItem,
    val paidAmountCents: Long,
    val clearedInstallments: Int,
  ) : DmzPaymentResult

  data class PaidOff(
    val itemId: String,
    val itemName: String,
    val paidAmountCents: Long,
  ) : DmzPaymentResult
}

/**
 * Pure Kotlin domain engine for The DMZ (quarantined recurring bills & BNPL).
 * All money values use exact integer CAD cents.
 */
object DmzEngine {

  private const val MAX_PROJECTION_STEPS = 400

  /**
   * Advances [currentDate] by [steps] intervals relative to [anchorDate].
   * - DAYS / WEEKS: exact fixed-day stepping.
   * - MONTHS: preserves [anchorDate].dayOfMonth with month-end clamping
   *   (e.g., anchor Jan 31 -> Feb 28/29 -> Mar 31 -> Apr 30 without drifting).
   */
  fun advanceDate(
    anchorDate: LocalDate,
    currentDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    steps: Int = 1,
  ): LocalDate {
    val safeInterval = intervalCount.coerceAtLeast(1)
    if (steps == 0) return currentDate
    val totalDelta = safeInterval.toLong() * steps.toLong()
    return when (intervalUnit) {
      DmzIntervalUnit.DAYS -> currentDate.plusDays(totalDelta)
      DmzIntervalUnit.WEEKS -> currentDate.plusWeeks(totalDelta)
      DmzIntervalUnit.MONTHS -> {
        val targetYm = YearMonth.from(currentDate).plusMonths(totalDelta)
        val clampedDay = minOf(anchorDate.dayOfMonth, targetYm.lengthOfMonth())
        targetYm.atDay(clampedDay)
      }
    }
  }

  /**
   * Auto-divides a BNPL full total across [paymentCount] payments, absorbing any
   * odd-cent remainder on the final payment.
   */
  fun splitBnplAmount(fullTotalCents: Long, paymentCount: Int): BnplSplit {
    val safeCount = paymentCount.coerceAtLeast(1)
    val safeTotal = fullTotalCents.coerceAtLeast(0L)
    if (safeCount == 1) {
      return BnplSplit(baseAmountCents = safeTotal, finalAmountCents = safeTotal)
    }
    val base = safeTotal / safeCount.toLong()
    val finalAmount = safeTotal - (base * (safeCount - 1).toLong())
    return BnplSplit(baseAmountCents = base, finalAmountCents = finalAmount)
  }

  /**
   * Generates a live schedule/payoff preview for Step 3 of the Setup Wizard.
   * - BNPL: generates all payment dates up to [paymentCount], plus exact payoffDate.
   * - BILL: generates [billPreviewCount] upcoming dates to demonstrate cadence & clamping.
   */
  fun previewSchedule(
    type: DmzItemType,
    amountCents: Long,
    paymentCount: Int,
    firstDueDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    billPreviewCount: Int = 4,
  ): DmzSchedulePreview {
    val safeInterval = intervalCount.coerceAtLeast(1)
    return when (type) {
      DmzItemType.BILL -> {
        val count = billPreviewCount.coerceIn(1, 12)
        val entries = buildList {
          var cursor = firstDueDate
          for (i in 1..count) {
            add(DmzSchedulePreviewEntry(index = i, date = cursor, amountCents = amountCents.coerceAtLeast(0L)))
            cursor = advanceDate(firstDueDate, cursor, safeInterval, intervalUnit, steps = 1)
          }
        }
        DmzSchedulePreview(entries = entries, totalCount = null, payoffDate = null)
      }

      DmzItemType.BNPL -> {
        val safeCount = paymentCount.coerceIn(1, 240)
        val split = splitBnplAmount(amountCents, safeCount)
        val entries = buildList {
          var cursor = firstDueDate
          for (i in 1..safeCount) {
            val amt = if (i == safeCount) split.finalAmountCents else split.baseAmountCents
            add(DmzSchedulePreviewEntry(index = i, date = cursor, amountCents = amt))
            if (i < safeCount) {
              cursor = advanceDate(firstDueDate, cursor, safeInterval, intervalUnit, steps = 1)
            }
          }
        }
        DmzSchedulePreview(
          entries = entries,
          totalCount = safeCount,
          payoffDate = entries.lastOrNull()?.date,
        )
      }
    }
  }

  /**
   * Creates a new infinite Static Bill item for The DMZ.
   */
  fun createBillItem(
    name: String,
    provider: String,
    accountId: String,
    categoryId: String?,
    perBillAmountCents: Long,
    firstDueDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    id: String = "dmz_${UUID.randomUUID()}",
  ): DmzItem {
    val safeAmount = perBillAmountCents.coerceAtLeast(1L)
    return DmzItem(
      id = id,
      type = DmzItemType.BILL,
      name = name.trim(),
      provider = provider.trim(),
      accountId = accountId,
      categoryId = categoryId,
      anchorDate = firstDueDate,
      nextDueDate = firstDueDate,
      intervalCount = intervalCount.coerceAtLeast(1),
      intervalUnit = intervalUnit,
      baseAmountCents = safeAmount,
      currentDueAmountCents = safeAmount,
      stackedCount = 1,
      remainingCount = null,
      remainingTotalCents = null,
      hasInterest = false,
      aprPercent = null,
    )
  }

  /**
   * Creates a BNPL item for The DMZ.
   * When [payFirstNow] is true:
   * - Payment #1 is intended to be logged to live History immediately (`firstPaymentCents`).
   * - The returned `quarantinedItem` holds [paymentCount - 1] remaining payments with
   *   `nextDueDate` stepped +1 interval from [firstDueDate] (or null if paymentCount == 1).
   * When [payFirstNow] is false ("Straight quarantine"):
   * - `firstPaymentCents` is null and all [paymentCount] payments are quarantined starting on [firstDueDate].
   */
  data class BnplCreationPlan(
    val firstPaymentCents: Long?,
    val quarantinedItem: DmzItem?,
  )

  fun planBnplCreation(
    name: String,
    provider: String,
    accountId: String,
    categoryId: String?,
    fullTotalCents: Long,
    paymentCount: Int,
    firstDueDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    hasInterest: Boolean,
    aprPercent: Double?,
    payFirstNow: Boolean,
    id: String = "dmz_${UUID.randomUUID()}",
  ): BnplCreationPlan {
    val safeCount = paymentCount.coerceAtLeast(1)
    val safeInterval = intervalCount.coerceAtLeast(1)
    val split = splitBnplAmount(fullTotalCents, safeCount)
    val cleanApr = if (hasInterest) aprPercent else null

    if (!payFirstNow) {
      val initialCurrentDue = if (safeCount == 1) split.finalAmountCents else split.baseAmountCents
      return BnplCreationPlan(
        firstPaymentCents = null,
        quarantinedItem = DmzItem(
          id = id,
          type = DmzItemType.BNPL,
          name = name.trim(),
          provider = provider.trim(),
          accountId = accountId,
          categoryId = categoryId,
          anchorDate = firstDueDate,
          nextDueDate = firstDueDate,
          intervalCount = safeInterval,
          intervalUnit = intervalUnit,
          baseAmountCents = split.baseAmountCents,
          currentDueAmountCents = initialCurrentDue,
          stackedCount = 1,
          remainingCount = safeCount,
          remainingTotalCents = fullTotalCents,
          hasInterest = hasInterest,
          aprPercent = cleanApr,
        ),
      )
    }

    // Pay #1 now & quarantine rest
    val firstPayment = if (safeCount == 1) split.finalAmountCents else split.baseAmountCents
    val remainingCount = safeCount - 1
    if (remainingCount <= 0) {
      return BnplCreationPlan(firstPaymentCents = firstPayment, quarantinedItem = null)
    }
    val remainingTotal = (fullTotalCents - firstPayment).coerceAtLeast(1L)
    val nextDue = advanceDate(
      anchorDate = firstDueDate,
      currentDate = firstDueDate,
      intervalCount = safeInterval,
      intervalUnit = intervalUnit,
      steps = 1,
    )
    val nextCurrentDue = if (remainingCount == 1) remainingTotal else minOf(split.baseAmountCents, remainingTotal)
    return BnplCreationPlan(
      firstPaymentCents = firstPayment,
      quarantinedItem = DmzItem(
        id = id,
        type = DmzItemType.BNPL,
        name = name.trim(),
        provider = provider.trim(),
        accountId = accountId,
        categoryId = categoryId,
        anchorDate = firstDueDate,
        nextDueDate = nextDue,
        intervalCount = safeInterval,
        intervalUnit = intervalUnit,
        baseAmountCents = split.baseAmountCents,
        currentDueAmountCents = nextCurrentDue,
        stackedCount = 1,
        remainingCount = remainingCount,
        remainingTotalCents = remainingTotal,
        hasInterest = hasInterest,
        aprPercent = cleanApr,
      ),
    )
  }

  /**
   * Computes the giant solo "DUE THIS MONTH" hero total:
   * - Covers strictly Day 1 through the exact last day of [today]'s calendar month.
   * - Includes unpaid overdue obligations rolled over from prior months.
   * - Includes multiple occurrences within the current month (e.g., weekly/biweekly),
   *   capped cleanly by BNPL remaining count/total.
   * - Updates live as items are paid or pushed back.
   */
  fun calculateDueThisMonthCents(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): Long {
    val monthEnd = YearMonth.from(today).atEndOfMonth()
    return items.sumOf { item -> itemDueThroughDateCents(item, monthEnd) }
  }

  private fun itemDueThroughDateCents(
    item: DmzItem,
    cutoffDate: LocalDate,
  ): Long {
    if (item.nextDueDate.isAfter(cutoffDate)) return 0L

    var total = 0L
    var cursorDate = item.nextDueDate
    var steps = 0

    if (item.type == DmzItemType.BILL) {
      // First obligation includes any stacked / rolled amount
      total += item.currentDueAmountCents.coerceAtLeast(0L)
      cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
      steps++
      while (!cursorDate.isAfter(cutoffDate) && steps < MAX_PROJECTION_STEPS) {
        total += item.baseAmountCents.coerceAtLeast(0L)
        cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
        steps++
      }
      return total
    }

    // BNPL: cap strictly by remainingCount and remainingTotalCents
    var remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    var remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents).coerceAtLeast(0L)
    if (remTotal <= 0L) return 0L

    val firstAmount = minOf(item.currentDueAmountCents.coerceAtLeast(0L), remTotal)
    total += firstAmount
    remTotal -= firstAmount
    remCount -= item.stackedCount.coerceIn(1, remCount)

    cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
    steps++

    while (!cursorDate.isAfter(cutoffDate) && remCount > 0 && remTotal > 0L && steps < MAX_PROJECTION_STEPS) {
      val nextAmt = if (remCount == 1) remTotal else minOf(item.baseAmountCents.coerceAtLeast(0L), remTotal)
      total += nextAmt
      remTotal -= nextAmt
      remCount -= 1
      cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
      steps++
    }
    return total
  }

  fun calculateTotalBnplRemainingCents(items: List<DmzItem>): Long =
    items
      .filter { it.type == DmzItemType.BNPL }
      .sumOf { (it.remainingTotalCents ?: it.currentDueAmountCents).coerceAtLeast(0L) }

  fun countDueTodayOrOverdue(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): Int = items.count { it.isDueTodayOrOverdue(today) }

  fun hasDueTodayOrOverdue(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): Boolean = items.any { it.isDueTodayOrOverdue(today) }

  /**
   * Chronological list ordering:
   * Overdue items pinned first (oldest overdue first), then ascending nextDueDate.
   */
  fun sortItems(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): List<DmzItem> = items.sortedWith(
    compareByDescending<DmzItem> { it.isOverdue(today) }
      .thenBy { it.nextDueDate }
      .thenBy { it.name.lowercase(Locale.ROOT) }
      .thenBy { it.id },
  )

  /**
   * PAY & LOG math:
   * - Normal payment: clears stackedCount installments, resets stackedCount to 1,
   *   resets currentDueAmount to baseAmount (or final remainder), advances nextDueDate.
   * - Overpayment (BNPL): excess cascades off the next installment and further forward
   *   if exceeding one installment, decrementing remainingCount only for fully covered installments.
   * - Partial payment against a stacked (or single) amount: subtracts paid amount from
   *   currentDueAmount and decrements remainingCount/stackedCount only for full installments covered.
   * - Full BNPL payoff (paidAmountCents >= remainingTotalCents): returns [DmzPaymentResult.PaidOff]
   *   so the finished BNPL is auto-deleted from The DMZ.
   */
  fun applyPayment(
    item: DmzItem,
    paidAmountCents: Long,
  ): DmzPaymentResult {
    if (paidAmountCents <= 0L) return DmzPaymentResult.InvalidAmount

    val safeBase = item.baseAmountCents.coerceAtLeast(1L)
    val safeStacked = item.stackedCount.coerceAtLeast(1)

    if (item.type == DmzItemType.BILL) {
      if (paidAmountCents < item.currentDueAmountCents) {
        val newCurrentDue = item.currentDueAmountCents - paidAmountCents
        val newStacked = ceilDiv(newCurrentDue, safeBase).coerceIn(1, safeStacked)
        val cleared = (safeStacked - newStacked).coerceAtLeast(0)
        return DmzPaymentResult.Updated(
          updatedItem = item.copy(
            currentDueAmountCents = newCurrentDue,
            stackedCount = newStacked,
          ),
          paidAmountCents = paidAmountCents,
          clearedInstallments = cleared,
        )
      }

      val nextDue = advanceDate(
        anchorDate = item.anchorDate,
        currentDate = item.nextDueDate,
        intervalCount = item.intervalCount,
        intervalUnit = item.intervalUnit,
        steps = 1,
      )
      return DmzPaymentResult.Updated(
        updatedItem = item.copy(
          nextDueDate = nextDue,
          currentDueAmountCents = safeBase,
          stackedCount = 1,
        ),
        paidAmountCents = paidAmountCents,
        clearedInstallments = safeStacked,
      )
    }

    // BNPL
    val remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    val remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents)
      .coerceAtLeast(item.currentDueAmountCents)

    // Full BNPL payoff
    if (paidAmountCents >= remTotal) {
      return DmzPaymentResult.PaidOff(
        itemId = item.id,
        itemName = item.name,
        paidAmountCents = paidAmountCents,
      )
    }

    // Partial payment (paid < currentDueAmountCents)
    if (paidAmountCents < item.currentDueAmountCents) {
      val newRemainingTotal = remTotal - paidAmountCents
      val newCurrentDue = item.currentDueAmountCents - paidAmountCents
      val newStacked = if (safeStacked == 1) {
        1
      } else {
        ceilDiv(newCurrentDue, safeBase).coerceIn(1, safeStacked)
      }
      val cleared = (safeStacked - newStacked).coerceAtLeast(0)
      val newRemainingCount = (remCount - cleared).coerceAtLeast(newStacked).coerceAtLeast(1)
      val finalCurrentDue = if (newRemainingCount == 1) newRemainingTotal else minOf(newCurrentDue, newRemainingTotal)
      return DmzPaymentResult.Updated(
        updatedItem = item.copy(
          currentDueAmountCents = finalCurrentDue,
          stackedCount = newStacked,
          remainingCount = newRemainingCount,
          remainingTotalCents = newRemainingTotal,
        ),
        paidAmountCents = paidAmountCents,
        clearedInstallments = cleared,
      )
    }

    // Exact or Overpayment (currentDueAmountCents <= paidAmountCents < remTotal)
    val newRemainingTotal = remTotal - paidAmountCents
    val initialCleared = safeStacked.coerceIn(1, (remCount - 1).coerceAtLeast(1))
    var newRemainingCount = (remCount - initialCleared).coerceAtLeast(1)
    var newNextDue = advanceDate(
      anchorDate = item.anchorDate,
      currentDate = item.nextDueDate,
      intervalCount = item.intervalCount,
      intervalUnit = item.intervalUnit,
      steps = 1,
    )
    var totalCleared = initialCleared
    var excess = paidAmountCents - item.currentDueAmountCents

    // Cascade any overpayment excess forward across subsequent installments
    while (newRemainingCount > 1 && excess >= safeBase) {
      excess -= safeBase
      newRemainingCount -= 1
      totalCleared += 1
      newNextDue = advanceDate(
        anchorDate = item.anchorDate,
        currentDate = newNextDue,
        intervalCount = item.intervalCount,
        intervalUnit = item.intervalUnit,
        steps = 1,
      )
    }

    val newCurrentDue = if (newRemainingCount == 1) {
      newRemainingTotal
    } else {
      (safeBase - excess).coerceIn(1L, newRemainingTotal)
    }

    return DmzPaymentResult.Updated(
      updatedItem = item.copy(
        nextDueDate = newNextDue,
        currentDueAmountCents = newCurrentDue,
        stackedCount = 1,
        remainingCount = newRemainingCount,
        remainingTotalCents = newRemainingTotal,
      ),
      paidAmountCents = paidAmountCents,
      clearedInstallments = totalCleared,
    )
  }

  /**
   * PUSH BACK math:
   * - NEVER decrements remainingCount.
   * - Rolls the unpaid obligation forward by +1 interval so nextDueDate advances one interval,
   *   currentDueAmount increases by baseAmount, and stackedCount increments by 1
   *   (e.g., [4] $20 -> [4] $40 next interval).
   * - Edge case: if BNPL has remainingCount == 1 (or all remaining installments are already
   *   stacked), advance nextDueDate +1 interval at the same amount.
   */
  fun pushBack(item: DmzItem): DmzItem {
    val nextDue = advanceDate(
      anchorDate = item.anchorDate,
      currentDate = item.nextDueDate,
      intervalCount = item.intervalCount,
      intervalUnit = item.intervalUnit,
      steps = 1,
    )
    val safeStacked = item.stackedCount.coerceAtLeast(1)

    if (item.type == DmzItemType.BILL) {
      return item.copy(
        nextDueDate = nextDue,
        currentDueAmountCents = item.currentDueAmountCents + item.baseAmountCents,
        stackedCount = safeStacked + 1,
      )
    }

    // BNPL
    val remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    val remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents)
      .coerceAtLeast(item.currentDueAmountCents)

    if (remCount <= 1 || safeStacked >= remCount || item.currentDueAmountCents >= remTotal) {
      return item.copy(nextDueDate = nextDue)
    }

    val newStacked = safeStacked + 1
    val newCurrentDue = if (newStacked >= remCount) {
      remTotal
    } else {
      minOf(item.currentDueAmountCents + item.baseAmountCents, remTotal)
    }

    return item.copy(
      nextDueDate = nextDue,
      currentDueAmountCents = newCurrentDue,
      stackedCount = newStacked,
    )
  }

  fun formatAprBadge(hasInterest: Boolean, aprPercent: Double?): String? {
    if (!hasInterest) return null
    if (aprPercent == null) return "🔥 INTEREST"
    val formatted = if (aprPercent % 1.0 == 0.0) {
      aprPercent.toLong().toString()
    } else {
      String.format(Locale.US, "%.2f", aprPercent).trimEnd('0').trimEnd('.')
    }
    return "🔥 $formatted%"
  }

  fun formatCadenceLabel(intervalCount: Int, intervalUnit: DmzIntervalUnit): String {
    val n = intervalCount.coerceAtLeast(1)
    return when {
      n == 1 && intervalUnit == DmzIntervalUnit.WEEKS -> "Weekly"
      n == 2 && intervalUnit == DmzIntervalUnit.WEEKS -> "Every 2 Weeks"
      n == 1 && intervalUnit == DmzIntervalUnit.MONTHS -> "Monthly"
      else -> {
        val unitLabel = when (intervalUnit) {
          DmzIntervalUnit.DAYS -> if (n == 1) "Day" else "Days"
          DmzIntervalUnit.WEEKS -> if (n == 1) "Week" else "Weeks"
          DmzIntervalUnit.MONTHS -> if (n == 1) "Month" else "Months"
        }
        "Every $n $unitLabel"
      }
    }
  }

  private fun ceilDiv(numerator: Long, denominator: Long): Int {
    if (numerator <= 0L) return 0
    val safeDenom = denominator.coerceAtLeast(1L)
    return ((numerator + safeDenom - 1L) / safeDenom).toInt()
  }
}
