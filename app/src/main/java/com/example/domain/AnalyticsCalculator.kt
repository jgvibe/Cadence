package com.example.domain

import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class HistoryViewMode {
  LIST,
  CHARTS,
}

enum class AnalyticsPeriod {
  THIS_MONTH,
  LAST_MONTH,
  ALL_TIME,
}

enum class AnalyticsGroup(val parentCategoryId: String, val kind: CategoryKind) {
  WANTS(parentCategoryId = SettingsManager.CATEGORY_PARENT_WANTS_ID, kind = CategoryKind.EXPENSE),
  NEEDS(parentCategoryId = SettingsManager.CATEGORY_PARENT_NEEDS_ID, kind = CategoryKind.EXPENSE),
  INCOME(parentCategoryId = SettingsManager.CATEGORY_PARENT_INCOME_ID, kind = CategoryKind.INCOME),
}

data class SubcategoryBreakdownItem(
  val categoryId: String,
  val name: String,
  val isGeneralBucket: Boolean,
  val amountCents: Long,
  val percentage: Int,
  val fraction: Float,
  val entryCount: Int,
)

data class SubcategoryBreakdown(
  val group: AnalyticsGroup,
  val period: AnalyticsPeriod,
  val targetMonth: YearMonth?,
  val totalCents: Long,
  val items: List<SubcategoryBreakdownItem>,
)

data class AccountBucketBreakdownItem(
  val role: AccountRole,
  val accountId: String?,
  val label: String,
  val amountCents: Long,
  val percentage: Int,
  val fraction: Float,
  val entryCount: Int,
)

data class AccountBucketBreakdown(
  val period: AnalyticsPeriod,
  val targetMonth: YearMonth?,
  val totalSpentCents: Long,
  val items: List<AccountBucketBreakdownItem>,
)

data class DailyWantsBar(
  val date: LocalDate,
  val dayOfMonth: Int,
  val spentCents: Long,
  val dailyLimitCents: Long,
  val endOfDayBalanceCents: Long,
  val isBelowKeepGoal: Boolean,
  val status: WantsBudgetStatus,
  val isFutureDay: Boolean,
)

data class DailyWantsPaceChart(
  val yearMonth: YearMonth,
  val isCurrentMonth: Boolean,
  val todayDayOfMonth: Int?,
  val hasWantsAccount: Boolean,
  val keepTargetCents: Long,
  val inflowBaseCents: Long,
  val dailyPaceReferenceCents: Long,
  val totalSpentCents: Long,
  val days: List<DailyWantsBar>,
)

object AnalyticsCalculator {

  const val UNCATEGORIZED_CATEGORY_ID = "__uncategorized__"
  private const val GENERAL_BUCKET_LABEL = "None"
  private const val DEFAULT_SIMPLII_LABEL = "Simplii"
  private const val DEFAULT_TANGERINE_LABEL = "Tangerine"
  private const val DEFAULT_OTHER_LABEL = "Other"

  fun resolveYearMonth(
    period: AnalyticsPeriod,
    today: LocalDate = LocalDate.now(),
  ): YearMonth? = when (period) {
    AnalyticsPeriod.THIS_MONTH -> YearMonth.from(today)
    AnalyticsPeriod.LAST_MONTH -> YearMonth.from(today).minusMonths(1)
    AnalyticsPeriod.ALL_TIME -> null
  }

  /**
   * Resolves the display label for an account bucket without leaking legacy "Needs" or "Wants"
   * role/account labels onto the Analytics screen.
   */
  fun resolveAccountBucketLabel(
    role: AccountRole,
    accounts: List<com.example.model.Account>,
  ): String {
    val matching = accounts.filter { it.role == role }
    val customSingleName = if (matching.size == 1) {
      matching.single().name.trim().takeIf { name ->
        name.isNotEmpty() &&
          !name.equals("Needs", ignoreCase = true) &&
          !name.equals("Wants", ignoreCase = true)
      }
    } else {
      null
    }
    return when (role) {
      AccountRole.NEEDS -> customSingleName ?: DEFAULT_SIMPLII_LABEL
      AccountRole.WANTS -> customSingleName ?: DEFAULT_TANGERINE_LABEL
      AccountRole.OTHER -> customSingleName ?: DEFAULT_OTHER_LABEL
    }
  }

  fun resolveAnalyticsGroupLabel(
    group: AnalyticsGroup,
    accounts: List<com.example.model.Account>,
    incomeLabel: String = "Income",
  ): String = when (group) {
    AnalyticsGroup.WANTS -> resolveAccountBucketLabel(AccountRole.WANTS, accounts)
    AnalyticsGroup.NEEDS -> resolveAccountBucketLabel(AccountRole.NEEDS, accounts)
    AnalyticsGroup.INCOME -> incomeLabel
  }

  /**
   * Returns the analytics filter groups backed by configured accounts (or recorded activity)
   * plus Income, so single-account setups do not render an unconfigured second account bucket.
   */
  fun availableAnalyticsGroups(data: BudgetData): List<AnalyticsGroup> {
    val accountsById = data.accounts.associateBy { it.id }
    val hasWants = data.accounts.any { it.role == AccountRole.WANTS } ||
      data.transactions.any { tx ->
        tx.type == TransactionType.EXPENSE && accountsById[tx.accountId]?.role == AccountRole.WANTS
      }
    val hasNeeds = data.accounts.any { it.role == AccountRole.NEEDS } ||
      data.transactions.any { tx ->
        tx.type == TransactionType.EXPENSE && accountsById[tx.accountId]?.role == AccountRole.NEEDS
      }
    return buildList {
      if (hasWants) add(AnalyticsGroup.WANTS)
      if (hasNeeds) add(AnalyticsGroup.NEEDS)
      add(AnalyticsGroup.INCOME)
    }
  }

  /**
   * Computes spending grouped strictly by decoupled account bucket (Tangerine / Simplii / Other),
   * independent of transaction categories. Transfers and income are excluded.
   */
  fun calculateAccountBucketBreakdown(
    data: BudgetData,
    period: AnalyticsPeriod,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): AccountBucketBreakdown {
    val targetMonth = resolveYearMonth(period, today)
    val accountsById = data.accounts.associateBy { it.id }

    data class RoleAccumulator(
      val role: AccountRole,
      var amountCents: Long = 0L,
      var count: Int = 0,
    )

    val accumulators = linkedMapOf<AccountRole, RoleAccumulator>()
    listOf(AccountRole.WANTS, AccountRole.NEEDS, AccountRole.OTHER).forEach { role ->
      if (data.accounts.any { it.role == role }) {
        accumulators[role] = RoleAccumulator(role = role)
      }
    }

    data.transactions.forEach { tx ->
      if (tx.type != TransactionType.EXPENSE) return@forEach
      if (tx.amountCents <= 0L) return@forEach
      if (targetMonth != null) {
        val txMonth = YearMonth.from(localDateOf(tx.timestampEpochMillis, zoneId))
        if (txMonth != targetMonth) return@forEach
      }
      val role = accountsById[tx.accountId]?.role ?: AccountRole.OTHER
      val acc = accumulators.getOrPut(role) { RoleAccumulator(role = role) }
      acc.amountCents += tx.amountCents
      acc.count += 1
    }

    val totalSpentCents = accumulators.values.sumOf { it.amountCents }
    val ordered = if (totalSpentCents > 0L) {
      accumulators.values.sortedWith(
        compareByDescending<RoleAccumulator> { it.amountCents }
          .thenBy { roleDisplayOrder(it.role) },
      )
    } else {
      accumulators.values.sortedBy { roleDisplayOrder(it.role) }
    }

    val items = ordered.map { acc ->
      val matchingAccounts = data.accounts.filter { it.role == acc.role }
      val singleAccountId = if (matchingAccounts.size == 1) matchingAccounts.single().id else null
      val fraction = if (totalSpentCents > 0L) {
        (acc.amountCents.toDouble() / totalSpentCents.toDouble()).toFloat().coerceIn(0f, 1f)
      } else {
        0f
      }
      val percentage = if (totalSpentCents > 0L) {
        ((acc.amountCents * 100.0) / totalSpentCents).roundToInt().coerceIn(0, 100)
      } else {
        0
      }
      AccountBucketBreakdownItem(
        role = acc.role,
        accountId = singleAccountId,
        label = resolveAccountBucketLabel(acc.role, data.accounts),
        amountCents = acc.amountCents,
        percentage = percentage,
        fraction = fraction,
        entryCount = acc.count,
      )
    }

    return AccountBucketBreakdown(
      period = period,
      targetMonth = targetMonth,
      totalSpentCents = totalSpentCents,
      items = items,
    )
  }

  private fun roleDisplayOrder(role: AccountRole): Int = when (role) {
    AccountRole.WANTS -> 0
    AccountRole.NEEDS -> 1
    AccountRole.OTHER -> 2
  }

  /**
   * Computes ranked category breakdown for the selected decoupled account bucket (or Income)
   * and period. Transfers are strictly excluded. Uncategorized, missing-category, or legacy
   * parent-placeholder entries roll up cleanly into "None" without requiring seeded categories.
   */
  fun calculateSubcategoryBreakdown(
    data: BudgetData,
    group: AnalyticsGroup,
    period: AnalyticsPeriod,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): SubcategoryBreakdown {
    val targetMonth = resolveYearMonth(period, today)
    val categoriesById = data.categories.associateBy { it.id }
    val accountsById = data.accounts.associateBy { it.id }
    val expectedTxType = if (group == AnalyticsGroup.INCOME) {
      TransactionType.INCOME
    } else {
      TransactionType.EXPENSE
    }

    data class BucketAccumulator(
      val categoryId: String,
      val name: String,
      val isGeneral: Boolean,
      var amountCents: Long = 0L,
      var count: Int = 0,
    )

    val buckets = linkedMapOf<String, BucketAccumulator>()

    data.transactions.forEach { tx ->
      if (tx.type == TransactionType.TRANSFER) return@forEach
      if (tx.type != expectedTxType) return@forEach
      if (tx.amountCents <= 0L) return@forEach

      if (targetMonth != null) {
        val txMonth = YearMonth.from(localDateOf(tx.timestampEpochMillis, zoneId))
        if (txMonth != targetMonth) return@forEach
      }

      if (!matchesAnalyticsBucket(tx, group, accountsById)) return@forEach

      val txCategory = tx.categoryId?.let { categoriesById[it] }
      val isUncategorized = txCategory == null || txCategory.id in SettingsManager.BUILT_IN_PARENT_IDS
      val bucketKey = if (isUncategorized) UNCATEGORIZED_CATEGORY_ID else txCategory.id
      val bucketName = if (isUncategorized) GENERAL_BUCKET_LABEL else txCategory.name

      val acc = buckets.getOrPut(bucketKey) {
        BucketAccumulator(
          categoryId = bucketKey,
          name = bucketName,
          isGeneral = isUncategorized,
        )
      }
      acc.amountCents += tx.amountCents
      acc.count += 1
    }

    val totalCents = buckets.values.sumOf { it.amountCents }
    val items = buckets.values
      .sortedWith(compareByDescending<BucketAccumulator> { it.amountCents }.thenBy { it.name.lowercase() })
      .map { acc ->
        val fraction = if (totalCents > 0L) {
          (acc.amountCents.toDouble() / totalCents.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
          0f
        }
        val percentage = if (totalCents > 0L) {
          ((acc.amountCents * 100.0) / totalCents).roundToInt().coerceIn(0, 100)
        } else {
          0
        }
        SubcategoryBreakdownItem(
          categoryId = acc.categoryId,
          name = acc.name,
          isGeneralBucket = acc.isGeneral,
          amountCents = acc.amountCents,
          percentage = percentage,
          fraction = fraction,
          entryCount = acc.count,
        )
      }

    return SubcategoryBreakdown(
      group = group,
      period = period,
      targetMonth = targetMonth,
      totalCents = totalCents,
      items = items,
    )
  }

  /**
   * Computes daily Wants spending bars across every calendar day (1..lengthOfMonth)
   * of the given YearMonth.
   *
   * - For the current month ("This Month"): each past day is evaluated against its own
   *   start-of-day spendable limit (so a later overspend never retroactively flips an
   *   earlier Green day to Amber), Transfers affect balances without inflating inflow,
   *   and Today matches Home's BudgetMathCalculator.calculateWantsSummary exactly.
   * - For completed past months ("Last Month"): uses total Wants expenses ÷ lengthOfMonth
   *   for the average reference line and Green/Amber threshold (Red remains end-of-day < keep).
   */
  fun calculateDailyWantsPace(
    data: BudgetData,
    yearMonth: YearMonth,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): DailyWantsPaceChart {
    val wantsAccounts = data.accounts.filter { it.role == AccountRole.WANTS }
    val lengthOfMonth = yearMonth.lengthOfMonth()
    val isCurrentMonth = yearMonth == YearMonth.from(today)
    val todayDayOfMonth = if (isCurrentMonth) today.dayOfMonth else null

    if (wantsAccounts.isEmpty()) {
      val emptyDays = (1..lengthOfMonth).map { day ->
        val date = yearMonth.atDay(day)
        DailyWantsBar(
          date = date,
          dayOfMonth = day,
          spentCents = 0L,
          dailyLimitCents = 0L,
          endOfDayBalanceCents = 0L,
          isBelowKeepGoal = false,
          status = WantsBudgetStatus.GREEN,
          isFutureDay = date.isAfter(today),
        )
      }
      return DailyWantsPaceChart(
        yearMonth = yearMonth,
        isCurrentMonth = isCurrentMonth,
        todayDayOfMonth = todayDayOfMonth,
        hasWantsAccount = false,
        keepTargetCents = 0L,
        inflowBaseCents = 0L,
        dailyPaceReferenceCents = 0L,
        totalSpentCents = 0L,
        days = emptyDays,
      )
    }

    val wantsIds = wantsAccounts.map { it.id }.toSet()
    val currentTotalWantsBalanceCents = wantsAccounts.sumOf { it.currentBalanceCents }
    val clampedKeepPercent = data.settings.wantsKeepPercent.coerceIn(0, 100)

    // Pre-index daily Wants flows across this month (and net deltas for historical reconstruction)
    val spentByDate = mutableMapOf<LocalDate, Long>()
    val incomeByDate = mutableMapOf<LocalDate, Long>()
    val transferInByDate = mutableMapOf<LocalDate, Long>()
    val transferOutByDate = mutableMapOf<LocalDate, Long>()
    val netDeltaByDate = mutableMapOf<LocalDate, Long>()

    data.transactions.forEach { tx ->
      val txDate = localDateOf(tx.timestampEpochMillis, zoneId)
      val delta = wantsBalanceDelta(tx, wantsIds)
      if (delta != 0L) {
        netDeltaByDate[txDate] = (netDeltaByDate[txDate] ?: 0L) + delta
      }

      if (YearMonth.from(txDate) != yearMonth) return@forEach

      when (tx.type) {
        TransactionType.EXPENSE -> {
          if (tx.accountId in wantsIds) {
            spentByDate[txDate] = (spentByDate[txDate] ?: 0L) + tx.amountCents
          }
        }
        TransactionType.INCOME -> {
          if (tx.accountId in wantsIds) {
            incomeByDate[txDate] = (incomeByDate[txDate] ?: 0L) + tx.amountCents
          }
        }
        TransactionType.TRANSFER -> {
          val fromWants = tx.accountId in wantsIds
          val toWants = tx.toAccountId != null && tx.toAccountId in wantsIds
          if (fromWants && !toWants) {
            transferOutByDate[txDate] = (transferOutByDate[txDate] ?: 0L) + tx.amountCents
          } else if (!fromWants && toWants) {
            transferInByDate[txDate] = (transferInByDate[txDate] ?: 0L) + tx.amountCents
          }
        }
      }
    }

    val totalSpentCents = spentByDate.values.sum()

    if (isCurrentMonth) {
      val startOfMonthBalanceCents = wantsAccounts.sumOf { it.startOfMonthBalanceCents }
      val aggregateWants = com.example.model.Account(
        id = wantsAccounts.first().id,
        name = wantsAccounts.first().name,
        role = AccountRole.WANTS,
        currentBalanceCents = currentTotalWantsBalanceCents,
        startOfMonthBalanceCents = startOfMonthBalanceCents,
        monthInflowCents = wantsAccounts.sumOf { it.monthInflowCents },
      )
      val aggregateTransactions = if (wantsIds.size == 1) {
        data.transactions
      } else {
        data.transactions.map { tx ->
          if (tx.type != TransactionType.TRANSFER && tx.accountId in wantsIds) {
            tx.copy(accountId = aggregateWants.id)
          } else {
            tx
          }
        }
      }
      val liveWantsSummary = BudgetMathCalculator.calculateWantsSummary(
        account = aggregateWants,
        transactions = aggregateTransactions,
        wantsKeepPercent = clampedKeepPercent,
        today = today,
        activeMonthKey = data.settings.activeMonthKey,
        zoneId = zoneId,
      )

      var cumulativeIncome = 0L
      var cumulativeTransferIn = 0L
      var cumulativeTransferOut = 0L
      var cumulativeExpenseBeforeDay = 0L

      val bars = (1..lengthOfMonth).map { day ->
        val date = yearMonth.atDay(day)
        val spentToday = spentByDate[date] ?: 0L
        val incomeToday = incomeByDate[date] ?: 0L
        val transferInToday = transferInByDate[date] ?: 0L
        val transferOutToday = transferOutByDate[date] ?: 0L

        cumulativeIncome += incomeToday
        cumulativeTransferIn += transferInToday
        cumulativeTransferOut += transferOutToday

        val isFuture = date.isAfter(today)
        val isToday = date == today

        val bar = if (isToday) {
          val balanceEnd = liveWantsSummary.currentBalanceCents
          val keepTarget = liveWantsSummary.keepTargetCents
          val dailyLimit = liveWantsSummary.dailyBudgetTodayCents
          val belowKeep = balanceEnd < keepTarget
          DailyWantsBar(
            date = date,
            dayOfMonth = day,
            spentCents = spentToday,
            dailyLimitCents = dailyLimit,
            endOfDayBalanceCents = balanceEnd,
            isBelowKeepGoal = belowKeep,
            status = liveWantsSummary.status,
            isFutureDay = false,
          )
        } else if (isFuture) {
          DailyWantsBar(
            date = date,
            dayOfMonth = day,
            spentCents = spentToday,
            dailyLimitCents = liveWantsSummary.dailyBudgetTodayCents,
            endOfDayBalanceCents = liveWantsSummary.currentBalanceCents,
            isBelowKeepGoal = false,
            status = WantsBudgetStatus.GREEN,
            isFutureDay = true,
          )
        } else {
          // Honest start-of-day evaluation for day d < today (no retroactive flipping)
          val inflowUpThroughD = startOfMonthBalanceCents + cumulativeIncome
          val balanceBeforeD = startOfMonthBalanceCents +
            cumulativeIncome +
            cumulativeTransferIn -
            cumulativeTransferOut -
            cumulativeExpenseBeforeDay
          val keepTargetUpThroughD = (inflowUpThroughD * clampedKeepPercent / 100.0).roundToLong()
          val spendablePoolForD = balanceBeforeD - keepTargetUpThroughD
          val daysRemainingOnD = (lengthOfMonth - day + 1).coerceAtLeast(1)
          val dailyLimitOnD = if (spendablePoolForD > 0L) spendablePoolForD / daysRemainingOnD else 0L
          val balanceEndOfD = balanceBeforeD - spentToday
          val belowKeep = balanceEndOfD < keepTargetUpThroughD

          val status = when {
            belowKeep -> WantsBudgetStatus.RED
            spentToday > dailyLimitOnD -> WantsBudgetStatus.AMBER
            else -> WantsBudgetStatus.GREEN
          }

          DailyWantsBar(
            date = date,
            dayOfMonth = day,
            spentCents = spentToday,
            dailyLimitCents = dailyLimitOnD,
            endOfDayBalanceCents = balanceEndOfD,
            isBelowKeepGoal = belowKeep,
            status = status,
            isFutureDay = false,
          )
        }

        cumulativeExpenseBeforeDay += spentToday
        bar
      }

      return DailyWantsPaceChart(
        yearMonth = yearMonth,
        isCurrentMonth = true,
        todayDayOfMonth = today.dayOfMonth,
        hasWantsAccount = true,
        keepTargetCents = liveWantsSummary.keepTargetCents,
        inflowBaseCents = aggregateWants.monthInflowCents,
        dailyPaceReferenceCents = liveWantsSummary.dailyBudgetTodayCents,
        totalSpentCents = totalSpentCents,
        days = bars,
      )
    }

    // Completed past month ("Last Month"): reconstruct end-of-day balance & use avg/day
    val startOfMonth = yearMonth.atDay(1)
    val endOfDayBalanceByDay = LongArray(lengthOfMonth)
    val netDeltaAfterStartOfMonth = netDeltaByDate.entries
      .filter { !it.key.isBefore(startOfMonth) }
      .sumOf { it.value }
    val reconstructedStartOfMonthBalance = (currentTotalWantsBalanceCents - netDeltaAfterStartOfMonth)
      .coerceAtLeast(0L)

    var runningBalance = reconstructedStartOfMonthBalance
    for (day in 1..lengthOfMonth) {
      val date = yearMonth.atDay(day)
      runningBalance += netDeltaByDate[date] ?: 0L
      endOfDayBalanceByDay[day - 1] = runningBalance
    }

    val monthIncome = incomeByDate.values.sum()
    val inflowBaseCents = (reconstructedStartOfMonthBalance + monthIncome).coerceAtLeast(0L)
    val keepTargetCents = (inflowBaseCents * clampedKeepPercent / 100.0).roundToLong()
    val avgDailySpentCents = if (lengthOfMonth > 0) totalSpentCents / lengthOfMonth else 0L

    val bars = (1..lengthOfMonth).map { day ->
      val date = yearMonth.atDay(day)
      val spent = spentByDate[date] ?: 0L
      val endBalance = endOfDayBalanceByDay[day - 1]
      val isBelowKeep = endBalance < keepTargetCents

      val status = when {
        isBelowKeep -> WantsBudgetStatus.RED
        spent > avgDailySpentCents -> WantsBudgetStatus.AMBER
        else -> WantsBudgetStatus.GREEN
      }

      DailyWantsBar(
        date = date,
        dayOfMonth = day,
        spentCents = spent,
        dailyLimitCents = avgDailySpentCents,
        endOfDayBalanceCents = endBalance,
        isBelowKeepGoal = isBelowKeep,
        status = status,
        isFutureDay = false,
      )
    }

    return DailyWantsPaceChart(
      yearMonth = yearMonth,
      isCurrentMonth = false,
      todayDayOfMonth = null,
      hasWantsAccount = true,
      keepTargetCents = keepTargetCents,
      inflowBaseCents = inflowBaseCents,
      dailyPaceReferenceCents = avgDailySpentCents,
      totalSpentCents = totalSpentCents,
      days = bars,
    )
  }

  private fun wantsBalanceDelta(
    tx: Transaction,
    wantsIds: Set<String>,
  ): Long = when (tx.type) {
    TransactionType.EXPENSE -> if (tx.accountId in wantsIds) -tx.amountCents else 0L
    TransactionType.INCOME -> if (tx.accountId in wantsIds) tx.amountCents else 0L
    TransactionType.TRANSFER -> {
      var delta = 0L
      if (tx.accountId in wantsIds) delta -= tx.amountCents
      if (tx.toAccountId != null && tx.toAccountId in wantsIds) delta += tx.amountCents
      delta
    }
  }

  private fun matchesAnalyticsBucket(
    tx: Transaction,
    group: AnalyticsGroup,
    accountsById: Map<String, com.example.model.Account>,
  ): Boolean = when (group) {
    AnalyticsGroup.INCOME -> tx.type == TransactionType.INCOME
    AnalyticsGroup.WANTS -> tx.type == TransactionType.EXPENSE &&
      accountsById[tx.accountId]?.role == AccountRole.WANTS
    AnalyticsGroup.NEEDS -> tx.type == TransactionType.EXPENSE &&
      accountsById[tx.accountId]?.role == AccountRole.NEEDS
  }

  private fun localDateOf(
    timestampEpochMillis: Long,
    zoneId: ZoneId,
  ): LocalDate = Instant.ofEpochMilli(timestampEpochMillis).atZone(zoneId).toLocalDate()
}
