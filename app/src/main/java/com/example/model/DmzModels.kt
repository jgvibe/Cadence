package com.example.model

import java.time.LocalDate

enum class DmzItemType {
  BILL,
  BNPL,
}

enum class DmzIntervalUnit {
  DAYS,
  WEEKS,
  MONTHS,
}

/**
 * Isolated recurring bill / BNPL obligation stored in The DMZ.
 * Never affects Needs, Wants, Safe-to-Spend pacing, or widget math until
 * explicitly committed to live History.
 */
data class DmzItem(
  val id: String,
  val type: DmzItemType,
  val name: String,
  val provider: String,
  val accountId: String,
  val categoryId: String? = null,
  val anchorDate: LocalDate,
  val nextDueDate: LocalDate,
  val intervalCount: Int,
  val intervalUnit: DmzIntervalUnit,
  val baseAmountCents: Long,
  val currentDueAmountCents: Long,
  val stackedCount: Int = 1,
  val remainingCount: Int? = null,
  val remainingTotalCents: Long? = null,
  val hasInterest: Boolean = false,
  val customRegularPaymentCents: Long? = null,
) {
  val isBnpl: Boolean
    get() = type == DmzItemType.BNPL

  fun isOverdue(today: LocalDate = LocalDate.now()): Boolean = nextDueDate.isBefore(today)

  fun isDueTodayOrOverdue(today: LocalDate = LocalDate.now()): Boolean = !nextDueDate.isAfter(today)
}

enum class DmzSubTab {
  BILLS,
  TALLIES,
}

/**
 * Lightweight, strictly isolated tally increment entry stored in The DMZ -> Tallies.
 * Uses exact integer cents (consistent with the app's currency representation) and never
 * affects History, account balances, or Safe-to-Spend calculations.
 */
data class TallyEntry(
  val id: String,
  val yearMonth: String, // "yyyy-MM"
  val amountCents: Long,
  val timestampEpochMillis: Long,
)

data class MonthlyTallySummary(
  val yearMonth: String, // "yyyy-MM"
  val monthLabel: String, // e.g. "November 2026"
  val totalCents: Long,
  val entryCount: Int,
  val entries: List<TallyEntry> = emptyList(),
)

