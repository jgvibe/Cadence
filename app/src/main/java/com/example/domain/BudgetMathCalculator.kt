package com.example.domain

import com.example.model.Account
import com.example.model.NeedsBudgetSummary
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.model.WantsBudgetSummary
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object BudgetMathCalculator {

  private val monthKeyFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT)

  fun currentMonthKey(today: LocalDate = LocalDate.now()): String =
    YearMonth.from(today).format(monthKeyFormatter)

  fun parseMonthKey(monthKey: String, fallback: LocalDate = LocalDate.now()): YearMonth =
    try {
      YearMonth.parse(monthKey, monthKeyFormatter)
    } catch (_: Exception) {
      YearMonth.from(fallback)
    }

  fun monthDisplayName(monthKey: String, locale: Locale = Locale.CANADA): String {
    val ym = parseMonthKey(monthKey)
    val name = ym.month.getDisplayName(java.time.format.TextStyle.FULL, locale)
    return name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
  }

  /**
   * Exact calendar days remaining in the month including today.
   * Uses YearMonth.lengthOfMonth() so February is 28 (29 in leap years), April is 30, Dec is 31.
   */
  fun daysRemainingIncludingToday(
    today: LocalDate = LocalDate.now(),
    yearMonth: YearMonth = YearMonth.from(today),
  ): Int {
    val currentYm = YearMonth.from(today)
    return when {
      yearMonth == currentYm -> (yearMonth.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)
      yearMonth.isAfter(currentYm) -> yearMonth.lengthOfMonth()
      else -> 1
    }
  }

  fun calculateNeedsSummary(
    account: Account,
    transactions: List<Transaction>,
    activeMonthKey: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): NeedsBudgetSummary {
    val activeMonth = parseMonthKey(activeMonthKey)
    val needsExpensesThisMonthCents = transactions
      .asSequence()
      .filter { tx ->
        tx.type == TransactionType.EXPENSE &&
          tx.accountId == account.id &&
          YearMonth.from(Instant.ofEpochMilli(tx.timestampEpochMillis).atZone(zoneId).toLocalDate()) == activeMonth
      }
      .sumOf { it.amountCents }

    val totalAvailableCents = account.currentBalanceCents + needsExpensesThisMonthCents
    val usedPercent = if (totalAvailableCents > 0L) {
      ((needsExpensesThisMonthCents * 100.0) / totalAvailableCents).roundToInt().coerceIn(0, 100)
    } else {
      0
    }
    val leftPercent = if (totalAvailableCents > 0L) {
      100 - usedPercent
    } else {
      0
    }

    return NeedsBudgetSummary(
      currentBalanceCents = account.currentBalanceCents,
      needsExpensesThisMonthCents = needsExpensesThisMonthCents,
      totalAvailableCents = totalAvailableCents,
      usedPercent = usedPercent,
      leftPercent = leftPercent,
    )
  }

  fun calculateWantsSummary(
    account: Account,
    transactions: List<Transaction>,
    wantsKeepPercent: Int,
    today: LocalDate = LocalDate.now(),
    activeMonthKey: String = currentMonthKey(today),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): WantsBudgetSummary {
    val clampedPercent = wantsKeepPercent.coerceIn(0, 100)
    val yearMonth = parseMonthKey(activeMonthKey, fallback = today)
    val daysRemaining = daysRemainingIncludingToday(today = today, yearMonth = yearMonth)

    val keepTargetCents = (account.monthInflowCents * clampedPercent / 100.0).roundToLong()

    val wantsExpensesTodayCents = transactions
      .asSequence()
      .filter { tx ->
        tx.type == TransactionType.EXPENSE &&
          tx.accountId == account.id &&
          Instant.ofEpochMilli(tx.timestampEpochMillis).atZone(zoneId).toLocalDate() == today
      }
      .sumOf { it.amountCents }

    val balanceBeforeTodayExpensesCents = account.currentBalanceCents + wantsExpensesTodayCents
    val spendablePoolForTodayCents = balanceBeforeTodayExpensesCents - keepTargetCents
    val dailyBudgetTodayCents = if (spendablePoolForTodayCents > 0L) {
      spendablePoolForTodayCents / daysRemaining
    } else {
      0L
    }
    val remainingTodayCents = dailyBudgetTodayCents - wantsExpensesTodayCents

    val dippedAmountCents = if (account.currentBalanceCents < keepTargetCents) {
      keepTargetCents - account.currentBalanceCents
    } else {
      0L
    }

    val status = when {
      account.currentBalanceCents < keepTargetCents -> WantsBudgetStatus.RED
      remainingTodayCents < 0L -> WantsBudgetStatus.AMBER
      else -> WantsBudgetStatus.GREEN
    }

    return WantsBudgetSummary(
      currentBalanceCents = account.currentBalanceCents,
      keepTargetCents = keepTargetCents,
      wantsExpensesTodayCents = wantsExpensesTodayCents,
      balanceBeforeTodayExpensesCents = balanceBeforeTodayExpensesCents,
      spendablePoolForTodayCents = spendablePoolForTodayCents,
      dailyBudgetTodayCents = dailyBudgetTodayCents,
      remainingTodayCents = remainingTodayCents,
      daysRemainingIncludingToday = daysRemaining,
      status = status,
      dippedAmountCents = dippedAmountCents,
    )
  }

  /**
   * Preview calculation for Onboarding Step 2 using starting balance directly.
   */
  fun calculateWantsOnboardingPreview(
    startingBalanceCents: Long,
    wantsKeepPercent: Int,
    today: LocalDate = LocalDate.now(),
  ): WantsBudgetSummary {
    val previewAccount = Account(
      id = "preview_wants",
      name = "Wants",
      role = com.example.model.AccountRole.WANTS,
      currentBalanceCents = startingBalanceCents,
      startOfMonthBalanceCents = startingBalanceCents,
      monthInflowCents = startingBalanceCents,
    )
    return calculateWantsSummary(
      account = previewAccount,
      transactions = emptyList(),
      wantsKeepPercent = wantsKeepPercent,
      today = today,
      activeMonthKey = currentMonthKey(today),
    )
  }

  /**
   * Hard floor rule (used by Stage 2 transactions):
   * No EXPENSE or TRANSFER out can ever make an account's currentBalanceCents negative.
   */
  fun canApplyOutgoing(currentBalanceCents: Long, outgoingAmountCents: Long): Boolean {
    if (outgoingAmountCents < 0L) return false
    return try {
      Math.subtractExact(currentBalanceCents, outgoingAmountCents) >= 0L
    } catch (_: ArithmeticException) {
      false
    }
  }

  fun applyOutgoingOrNull(currentBalanceCents: Long, outgoingAmountCents: Long): Long? =
    if (canApplyOutgoing(currentBalanceCents, outgoingAmountCents)) {
      currentBalanceCents - outgoingAmountCents
    } else {
      null
    }

  /**
   * Read-only snapshot helper prepared for future brief integration.
   * No broadcast/Intent/notification is wired in Stage 4.
   */
  fun buildBriefSnapshot(
    data: com.example.model.BudgetData,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): BriefSnapshot {
    val activeMonthKey = data.settings.activeMonthKey
    val yearMonth = parseMonthKey(activeMonthKey, fallback = today)
    val daysRemaining = daysRemainingIncludingToday(today = today, yearMonth = yearMonth)
    val monthName = monthDisplayName(activeMonthKey)
    val wantsKeepPercent = data.settings.wantsKeepPercent.coerceIn(0, 100)

    val combinedBalanceCents = data.accounts.sumOf { it.currentBalanceCents }

    val needsAccounts = data.accounts.filter { it.role == com.example.model.AccountRole.NEEDS }
    val needsBalanceCents = needsAccounts.sumOf { it.currentBalanceCents }
    val needsExpensesThisMonth = needsAccounts.sumOf { account ->
      calculateNeedsSummary(
        account = account,
        transactions = data.transactions,
        activeMonthKey = activeMonthKey,
        zoneId = zoneId,
      ).needsExpensesThisMonthCents
    }
    val needsTotalAvailable = needsBalanceCents + needsExpensesThisMonth
    val needsUsedPercent = if (needsTotalAvailable > 0L) {
      ((needsExpensesThisMonth * 100.0) / needsTotalAvailable).roundToInt().coerceIn(0, 100)
    } else {
      0
    }
    val needsLeftPercent = if (needsTotalAvailable > 0L) 100 - needsUsedPercent else 0

    val wantsAccounts = data.accounts.filter { it.role == com.example.model.AccountRole.WANTS }
    val wantsSummary = if (wantsAccounts.isEmpty()) {
      null
    } else {
      val aggregateWants = Account(
        id = wantsAccounts.first().id,
        name = wantsAccounts.first().name,
        role = com.example.model.AccountRole.WANTS,
        currentBalanceCents = wantsAccounts.sumOf { it.currentBalanceCents },
        startOfMonthBalanceCents = wantsAccounts.sumOf { it.startOfMonthBalanceCents },
        monthInflowCents = wantsAccounts.sumOf { it.monthInflowCents },
      )
      val wantsIds = wantsAccounts.map { it.id }.toSet()
      val wantsExpensesToday = data.transactions
        .asSequence()
        .filter { tx ->
          tx.type == TransactionType.EXPENSE &&
            tx.accountId in wantsIds &&
            Instant.ofEpochMilli(tx.timestampEpochMillis).atZone(zoneId).toLocalDate() == today
        }
        .sumOf { it.amountCents }

      val keepTargetCents = (aggregateWants.monthInflowCents * wantsKeepPercent / 100.0).roundToLong()
      val balanceBeforeToday = aggregateWants.currentBalanceCents + wantsExpensesToday
      val spendablePool = balanceBeforeToday - keepTargetCents
      val dailyBudget = if (spendablePool > 0L) spendablePool / daysRemaining else 0L
      val remainingToday = dailyBudget - wantsExpensesToday
      val dipped = if (aggregateWants.currentBalanceCents < keepTargetCents) {
        keepTargetCents - aggregateWants.currentBalanceCents
      } else {
        0L
      }
      val status = when {
        aggregateWants.currentBalanceCents < keepTargetCents -> WantsBudgetStatus.RED
        remainingToday < 0L -> WantsBudgetStatus.AMBER
        else -> WantsBudgetStatus.GREEN
      }
      WantsBudgetSummary(
        currentBalanceCents = aggregateWants.currentBalanceCents,
        keepTargetCents = keepTargetCents,
        wantsExpensesTodayCents = wantsExpensesToday,
        balanceBeforeTodayExpensesCents = balanceBeforeToday,
        spendablePoolForTodayCents = spendablePool,
        dailyBudgetTodayCents = dailyBudget,
        remainingTodayCents = remainingToday,
        daysRemainingIncludingToday = daysRemaining,
        status = status,
        dippedAmountCents = dipped,
      )
    }

    return BriefSnapshot(
      combinedBalanceCents = combinedBalanceCents,
      needsBalanceCents = needsBalanceCents,
      needsLeftPercent = needsLeftPercent,
      needsUsedPercent = needsUsedPercent,
      wantsBalanceCents = wantsSummary?.currentBalanceCents ?: 0L,
      wantsKeepTargetCents = wantsSummary?.keepTargetCents ?: 0L,
      wantsDailyBudgetCents = wantsSummary?.dailyBudgetTodayCents ?: 0L,
      wantsRemainingTodayCents = wantsSummary?.remainingTodayCents ?: 0L,
      wantsStatus = wantsSummary?.status ?: WantsBudgetStatus.GREEN,
      wantsDippedAmountCents = wantsSummary?.dippedAmountCents ?: 0L,
      daysRemaining = daysRemaining,
      monthName = monthName,
      wantsKeepPercent = wantsKeepPercent,
    )
  }
}

data class BriefSnapshot(
  val combinedBalanceCents: Long,
  val needsBalanceCents: Long,
  val needsLeftPercent: Int,
  val needsUsedPercent: Int,
  val wantsBalanceCents: Long,
  val wantsKeepTargetCents: Long,
  val wantsDailyBudgetCents: Long,
  val wantsRemainingTodayCents: Long,
  val wantsStatus: WantsBudgetStatus,
  val wantsDippedAmountCents: Long,
  val daysRemaining: Int,
  val monthName: String,
  val wantsKeepPercent: Int,
)
