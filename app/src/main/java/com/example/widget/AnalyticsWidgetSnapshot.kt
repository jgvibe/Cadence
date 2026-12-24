package com.example.widget

import com.example.domain.BudgetMathCalculator
import com.example.domain.DmzEngine
import com.example.domain.TallyEngine
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.DmzItemType
import com.example.model.TallyEntry
import com.example.model.Transaction
import com.example.model.TransactionType
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class AnalyticsRowTone {
  NEUTRAL,
  STEEL,
  POSITIVE,
  WARNING,
  DANGER,
}

data class AnalyticsWidgetModel(
  val isConfigured: Boolean,
  // Header Master Health LED roll-up (PACE + DMZ only; excludes TALLY and TOP)
  val masterHealthTone: AnalyticsRowTone,
  // Row 1: Wants-only spend pace vs. calendar + projected EOM delta (keep-goal aligned)
  val spendPercent: Int,
  val calendarPercent: Int,
  val projectedEomDeltaCents: Long,
  val paceComparisonText: String,
  val eomDeltaText: String,
  val paceTone: AnalyticsRowTone,
  // Row 2: DMZ BNPL share (this month's DMZ BNPL total / monthly Wants budget) + overdue count
  val dmzBnplThisMonthCents: Long,
  val monthlyWantsBudgetCents: Long,
  val dmzCommittedSharePercent: Int?,
  val dmzOverdueCount: Int,
  val dmzShareText: String,
  val dmzOverdueText: String,
  val dmzShareTone: AnalyticsRowTone,
  val dmzOverdueTone: AnalyticsRowTone,
  val dmzBarTone: AnalyticsRowTone,
  // Row 3: Tallies current-month summary ([currentTally] · [N log(s)]) + recency-weighted EOM trajectory, isolated USD
  val tallyCurrentMonthCents: Long,
  val tallyCurrentMonthLogCount: Int,
  val tallyBaselineCents: Long,
  val tallyCurrentMonthText: String,
  val tallyLogCountText: String,
  val tallySummaryText: String,
  val tallyTrajectoryText: String,
  val tallyTone: AnalyticsRowTone,
  // Row 4: Largest single expense this month + days since last log
  val largestEntryCents: Long?,
  val largestEntryLabel: String?,
  val daysSinceLastLog: Long?,
  val largestEntryText: String,
  val recencyText: String,
  val recencyTone: AnalyticsRowTone,
)

/**
 * Pure read-only snapshot builder for the 4x2 Cadence Analytics Glance widget.
 * Reuses [BudgetMathCalculator], [DmzEngine], and [WidgetSnapshotBuilder] formatting helpers
 * so every readout stays 1-to-1 aligned with live app balances and DMZ/Tallies isolation.
 */
object AnalyticsWidgetSnapshotBuilder {

  fun build(
    data: BudgetData,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): AnalyticsWidgetModel {
    val currentYm = YearMonth.from(today)
    val isConfigured = data.settings.onboardingComplete && data.accounts.isNotEmpty()
    if (!isConfigured) {
      return AnalyticsWidgetModel(
        isConfigured = false,
        masterHealthTone = AnalyticsRowTone.NEUTRAL,
        spendPercent = 0,
        calendarPercent = 0,
        projectedEomDeltaCents = 0L,
        paceComparisonText = formatPaceComparison(spendPercent = 0, daysRemaining = 0),
        eomDeltaText = "$0 EOM",
        paceTone = AnalyticsRowTone.NEUTRAL,
        dmzBnplThisMonthCents = 0L,
        monthlyWantsBudgetCents = 0L,
        dmzCommittedSharePercent = 0,
        dmzOverdueCount = 0,
        dmzShareText = "0% of Wants",
        dmzOverdueText = "0 late",
        dmzShareTone = AnalyticsRowTone.NEUTRAL,
        dmzOverdueTone = AnalyticsRowTone.NEUTRAL,
        dmzBarTone = AnalyticsRowTone.NEUTRAL,
        tallyCurrentMonthCents = 0L,
        tallyCurrentMonthLogCount = 0,
        tallyBaselineCents = 0L,
        tallyCurrentMonthText = "$0",
        tallyLogCountText = formatTallyLogCount(logCount = 0),
        tallySummaryText = formatTallySummary(currentMonthCents = 0L, logCount = 0),
        tallyTrajectoryText = "",
        tallyTone = AnalyticsRowTone.NEUTRAL,
        largestEntryCents = null,
        largestEntryLabel = null,
        daysSinceLastLog = null,
        largestEntryText = "None yet",
        recencyText = "No logs",
        recencyTone = AnalyticsRowTone.NEUTRAL,
      )
    }

    val activeMonth = BudgetMathCalculator.parseMonthKey(data.settings.activeMonthKey, fallback = today)
    val totalDaysInMonth = activeMonth.lengthOfMonth().coerceAtLeast(1)
    val daysElapsed = when {
      activeMonth == currentYm -> today.dayOfMonth.coerceIn(1, totalDaysInMonth)
      activeMonth.isBefore(currentYm) -> totalDaysInMonth
      else -> 0
    }
    val daysRemainingInMonth = (totalDaysInMonth - daysElapsed).coerceAtLeast(0)
    val calendarPercent = ((daysElapsed * 100.0) / totalDaysInMonth.toDouble())
      .roundToInt()
      .coerceIn(0, 100)

    val brief = BudgetMathCalculator.buildBriefSnapshot(
      data = data,
      today = today,
      zoneId = zoneId,
    )

    // 1. Wants-only spend pace vs. calendar + projected EOM delta (aligned with keep-goal slider)
    val wantsAccounts = data.accounts.filter { it.role == AccountRole.WANTS }
    val hasWants = wantsAccounts.isNotEmpty()
    val wantsAccountIds = wantsAccounts.map { it.id }.toSet()

    var wantsSpentThisMonthCents = 0L
    var largestExpenseTx: Transaction? = null
    var latestTransactionDate: LocalDate? = null
    var latestTransactionMillis = Long.MIN_VALUE

    for (tx in data.transactions) {
      val txDate = Instant.ofEpochMilli(tx.timestampEpochMillis).atZone(zoneId).toLocalDate()

      // Track most recent logged transaction of any type for "days since last log"
      if (tx.timestampEpochMillis > latestTransactionMillis) {
        latestTransactionMillis = tx.timestampEpochMillis
        latestTransactionDate = txDate
      }

      if (tx.type == TransactionType.EXPENSE && tx.amountCents > 0L && YearMonth.from(txDate) == activeMonth) {
        if (tx.accountId in wantsAccountIds) {
          wantsSpentThisMonthCents += tx.amountCents
        }
        val currentLargest = largestExpenseTx
        if (
          currentLargest == null ||
          tx.amountCents > currentLargest.amountCents ||
          (tx.amountCents == currentLargest.amountCents && tx.timestampEpochMillis > currentLargest.timestampEpochMillis) ||
          (tx.amountCents == currentLargest.amountCents && tx.timestampEpochMillis == currentLargest.timestampEpochMillis && tx.id > currentLargest.id)
        ) {
          largestExpenseTx = tx
        }
      }
    }

    val wantsSpendableBudgetCents = if (hasWants) {
      (brief.wantsBalanceCents + wantsSpentThisMonthCents) - brief.wantsKeepTargetCents
    } else {
      0L
    }
    val spendPercent = when {
      !hasWants -> 0
      wantsSpendableBudgetCents > 0L -> ((wantsSpentThisMonthCents * 100.0) / wantsSpendableBudgetCents.toDouble())
        .roundToInt()
        .coerceAtLeast(0)
      wantsSpentThisMonthCents > 0L -> 100
      else -> 0
    }

    val projectedEomSpendCents = if (hasWants && daysElapsed > 0) {
      ((wantsSpentThisMonthCents.toDouble() / daysElapsed.toDouble()) * totalDaysInMonth.toDouble()).roundToLong()
    } else {
      0L
    }
    val projectedEomDeltaCents = if (hasWants) {
      wantsSpendableBudgetCents - projectedEomSpendCents
    } else {
      0L
    }
    val paceComparisonText = formatPaceComparison(
      spendPercent = spendPercent,
      daysRemaining = daysRemainingInMonth,
    )
    val eomDeltaText = formatSignedWholeDollarsDelta(projectedEomDeltaCents) + " EOM"
    val paceTone = if (!hasWants) {
      AnalyticsRowTone.NEUTRAL
    } else {
      resolvePaceTone(spendPct = spendPercent, timePct = calendarPercent)
    }

    // 2. DMZ BNPL share (this month's DMZ BNPL total / monthly Wants budget) + overdue count
    val monthlyWantsBudgetCents = wantsSpendableBudgetCents.coerceAtLeast(0L)
    val dmzBnplThisMonthCents = DmzEngine.calculateDueThisMonthCents(
      items = data.dmzItems.filter { it.type == DmzItemType.BNPL },
      today = today,
    )
    val dmzOverdueCount = data.dmzItems.count { it.isOverdue(today) }
    val dmzCommittedSharePercent = calculateDmzWantsSharePercent(
      dmzBnplThisMonthCents = dmzBnplThisMonthCents,
      monthlyWantsBudgetCents = wantsSpendableBudgetCents,
    )
    val dmzShareText = when {
      dmzBnplThisMonthCents <= 0L -> "0% of Wants"
      dmzCommittedSharePercent == null -> ">100% of Wants"
      else -> "$dmzCommittedSharePercent% of Wants"
    }
    val dmzOverdueText = "$dmzOverdueCount late"
    val dmzShareTone = when {
      dmzCommittedSharePercent == null || dmzCommittedSharePercent >= 75 -> AnalyticsRowTone.DANGER
      dmzCommittedSharePercent >= 25 -> AnalyticsRowTone.WARNING
      else -> AnalyticsRowTone.POSITIVE
    }
    val dmzOverdueTone = if (dmzOverdueCount >= 1) {
      AnalyticsRowTone.DANGER
    } else {
      AnalyticsRowTone.POSITIVE
    }
    val dmzBarTone = worseTone(dmzShareTone, dmzOverdueTone)

    // 3. Tallies current-month summary ([currentTally] · [N log(s)]) + recency-weighted shrinkage EOM trajectory
    val currentMonthTallyEntries = TallyEngine.entriesForMonthNewestFirst(data.tallyEntries, currentYm)
    val tallyCurrentMonthCents = currentMonthTallyEntries.sumOf { it.amountCents }
    val tallyCurrentMonthLogCount = currentMonthTallyEntries.size
    val tallyBaselineCents = calculateTallyRecencyBaselineCents(
      entries = data.tallyEntries,
      currentYearMonth = currentYm,
    )
    val tallyCurrentMonthText = WidgetSnapshotBuilder.formatCompactDollars(tallyCurrentMonthCents)
    val tallyLogCountText = formatTallyLogCount(logCount = tallyCurrentMonthLogCount)
    val tallySummaryText = formatTallySummary(
      currentMonthCents = tallyCurrentMonthCents,
      logCount = tallyCurrentMonthLogCount,
    )
    val tallyTrajectoryText = formatTallyTrajectory(
      currentMonthCents = tallyCurrentMonthCents,
      currentMonthLogCount = tallyCurrentMonthLogCount,
      baselineCents = tallyBaselineCents,
      dayOfMonth = today.dayOfMonth,
      daysInMonth = currentYm.lengthOfMonth(),
    )
    val tallyTone = AnalyticsRowTone.NEUTRAL

    // 4. Largest single expense this month + days since last log
    val accountsById = data.accounts.associateBy { it.id }
    val categoriesById = data.categories.associateBy { it.id }
    val largestLabel = largestExpenseTx?.let { resolveExpenseLabel(it, accountsById, categoriesById) }
    val largestEntryText = if (largestExpenseTx != null && largestLabel != null) {
      "${WidgetSnapshotBuilder.formatCompactDollars(largestExpenseTx.amountCents)} $largestLabel"
    } else {
      "None yet"
    }

    val daysSinceLastLog = latestTransactionDate?.let { lastDate ->
      ChronoUnit.DAYS.between(lastDate, today).coerceAtLeast(0L)
    }
    val recencyText = when (daysSinceLastLog) {
      null -> "No logs"
      0L -> "Today"
      1L -> "1d ago"
      else -> "${daysSinceLastLog}d ago"
    }
    val recencyTone = AnalyticsRowTone.NEUTRAL

    // Master Health LED roll-up across PACE and DMZ only (explicitly excludes TALLY and TOP)
    val masterHealthTone = when {
      paceTone == AnalyticsRowTone.DANGER || dmzOverdueCount >= 1 -> AnalyticsRowTone.DANGER
      paceTone == AnalyticsRowTone.WARNING ||
        dmzShareTone == AnalyticsRowTone.WARNING ||
        dmzShareTone == AnalyticsRowTone.DANGER -> AnalyticsRowTone.WARNING
      paceTone == AnalyticsRowTone.POSITIVE &&
        dmzOverdueCount == 0 &&
        dmzShareTone == AnalyticsRowTone.POSITIVE -> AnalyticsRowTone.POSITIVE
      else -> AnalyticsRowTone.NEUTRAL
    }

    return AnalyticsWidgetModel(
      isConfigured = true,
      masterHealthTone = masterHealthTone,
      spendPercent = spendPercent,
      calendarPercent = calendarPercent,
      projectedEomDeltaCents = projectedEomDeltaCents,
      paceComparisonText = paceComparisonText,
      eomDeltaText = eomDeltaText,
      paceTone = paceTone,
      dmzBnplThisMonthCents = dmzBnplThisMonthCents,
      monthlyWantsBudgetCents = monthlyWantsBudgetCents,
      dmzCommittedSharePercent = dmzCommittedSharePercent,
      dmzOverdueCount = dmzOverdueCount,
      dmzShareText = dmzShareText,
      dmzOverdueText = dmzOverdueText,
      dmzShareTone = dmzShareTone,
      dmzOverdueTone = dmzOverdueTone,
      dmzBarTone = dmzBarTone,
      tallyCurrentMonthCents = tallyCurrentMonthCents,
      tallyCurrentMonthLogCount = tallyCurrentMonthLogCount,
      tallyBaselineCents = tallyBaselineCents,
      tallyCurrentMonthText = tallyCurrentMonthText,
      tallyLogCountText = tallyLogCountText,
      tallySummaryText = tallySummaryText,
      tallyTrajectoryText = tallyTrajectoryText,
      tallyTone = tallyTone,
      largestEntryCents = largestExpenseTx?.amountCents,
      largestEntryLabel = largestLabel,
      daysSinceLastLog = daysSinceLastLog,
      largestEntryText = largestEntryText,
      recencyText = recencyText,
      recencyTone = recencyTone,
    )
  }

  internal fun formatTallyLogCount(logCount: Int): String {
    val safeLogCount = logCount.coerceAtLeast(0)
    val logUnit = if (safeLogCount == 1) "log" else "logs"
    return "$safeLogCount $logUnit"
  }

  internal fun formatTallySummary(
    currentMonthCents: Long,
    logCount: Int,
  ): String {
    val amountText = WidgetSnapshotBuilder.formatCompactDollars(currentMonthCents.coerceAtLeast(0L))
    return "$amountText · ${formatTallyLogCount(logCount)}"
  }

  internal fun calculateTallyRecencyBaselineCents(
    entries: List<TallyEntry>,
    currentYearMonth: YearMonth,
  ): Long {
    val recentNonZeroMonthTotalsChronological = TallyEngine
      .pastMonthlySummaries(entries = entries, currentYearMonth = currentYearMonth)
      .take(6)
      .asReversed()
      .map { it.totalCents }
    return calculateLinearRecencyWeightedAverageCents(recentNonZeroMonthTotalsChronological)
  }

  internal fun calculateLinearRecencyWeightedAverageCents(
    chronologicalTotalsCents: List<Long>,
  ): Long {
    if (chronologicalTotalsCents.isEmpty()) return 0L
    var weightedSum = 0L
    var weightTotal = 0L
    chronologicalTotalsCents.forEachIndexed { index, monthTotalCents ->
      val weight = (index + 1).toLong()
      weightedSum += monthTotalCents * weight
      weightTotal += weight
    }
    return if (weightTotal <= 0L) 0L else (weightedSum.toDouble() / weightTotal.toDouble()).roundToLong()
  }

  internal fun formatTallyPerLogDollars(cents: Long): String {
    val safeCents = cents.coerceAtLeast(0L)
    return if (safeCents >= 10_00L) {
      WidgetSnapshotBuilder.formatRoundedWholeDollars(safeCents)
    } else {
      WidgetSnapshotBuilder.formatCompactDollars(safeCents)
    }
  }

  internal fun formatTallyTrajectory(
    currentMonthCents: Long,
    currentMonthLogCount: Int,
    baselineCents: Long,
    dayOfMonth: Int,
    daysInMonth: Int,
  ): String {
    val safeCurrentCents = currentMonthCents.coerceAtLeast(0L)
    val safeLogCount = currentMonthLogCount.coerceAtLeast(0)
    val safeBaselineCents = baselineCents.coerceAtLeast(0L)
    val safeDaysInMonth = daysInMonth.coerceAtLeast(1)
    val safeDayOfMonth = dayOfMonth.coerceIn(1, safeDaysInMonth)

    return if (safeBaselineCents > 0L) {
      if (safeDayOfMonth < safeDaysInMonth) {
        val remainingFraction = (safeDaysInMonth - safeDayOfMonth).toDouble() / safeDaysInMonth.toDouble()
        val projectedCents = safeCurrentCents + (safeBaselineCents.toDouble() * remainingFraction).roundToLong()
        "${WidgetSnapshotBuilder.formatRoundedWholeDollars(projectedCents)} EOM"
      } else {
        "${WidgetSnapshotBuilder.formatRoundedWholeDollars(safeBaselineCents)} avg"
      }
    } else {
      when {
        safeLogCount == 0 -> ""
        safeDayOfMonth in 5 until safeDaysInMonth -> {
          val linearProjectedCents = (
            safeCurrentCents.toDouble() * (safeDaysInMonth.toDouble() / safeDayOfMonth.toDouble())
            ).roundToLong()
          "${WidgetSnapshotBuilder.formatRoundedWholeDollars(linearProjectedCents)} EOM"
        }
        else -> {
          val avgPerLogCents = (safeCurrentCents.toDouble() / safeLogCount.toDouble()).roundToLong()
          "${formatTallyPerLogDollars(avgPerLogCents)}/log"
        }
      }
    }
  }

  internal fun formatPaceComparison(
    spendPercent: Int,
    daysRemaining: Int,
  ): String = "$spendPercent% w/ ${daysRemaining.coerceAtLeast(0)}d left"

  internal fun resolvePaceTone(
    spendPct: Int,
    timePct: Int,
  ): AnalyticsRowTone {
    val delta = spendPct - timePct
    return when {
      spendPct > 100 || delta > 15 -> AnalyticsRowTone.DANGER
      delta > 0 -> AnalyticsRowTone.WARNING
      else -> AnalyticsRowTone.POSITIVE
    }
  }

  internal fun calculateDmzWantsSharePercent(
    dmzBnplThisMonthCents: Long,
    monthlyWantsBudgetCents: Long,
  ): Int? = when {
    dmzBnplThisMonthCents <= 0L -> 0
    monthlyWantsBudgetCents <= 0L -> null
    else -> ((dmzBnplThisMonthCents * 100.0) / monthlyWantsBudgetCents.toDouble())
      .roundToInt()
      .coerceAtLeast(1)
  }

  internal fun worseTone(
    first: AnalyticsRowTone,
    second: AnalyticsRowTone,
  ): AnalyticsRowTone = if (severityRank(first) >= severityRank(second)) first else second

  private fun severityRank(tone: AnalyticsRowTone): Int = when (tone) {
    AnalyticsRowTone.NEUTRAL -> 0
    AnalyticsRowTone.STEEL -> 0
    AnalyticsRowTone.POSITIVE -> 1
    AnalyticsRowTone.WARNING -> 2
    AnalyticsRowTone.DANGER -> 3
  }

  internal fun formatSignedWholeDollarsDelta(cents: Long): String {
    val formatted = WidgetSnapshotBuilder.formatRoundedWholeDollars(cents)
    return if (cents > 0L && formatted != "$0" && !formatted.startsWith("+")) {
      "+$formatted"
    } else {
      formatted
    }
  }

  private fun resolveExpenseLabel(
    tx: Transaction,
    accountsById: Map<String, Account>,
    categoriesById: Map<String, Category>,
  ): String {
    if (tx.type == TransactionType.TRANSFER) {
      val from = accountsById[tx.accountId]?.name ?: "Account"
      val to = tx.toAccountId?.let { accountsById[it]?.name } ?: "Account"
      return "$from → $to"
    }
    val category = tx.categoryId?.let { categoriesById[it] }
    return when {
      category != null && category.parentId != null -> category.name
      tx.note.isNotBlank() -> tx.note.trim()
      category != null -> category.name
      else -> "None"
    }
  }
}

/**
 * Lightweight in-memory snapshot cache keyed strictly by storage location, disk modification
 * timestamp, local epoch day, and timezone so launcher swipes or redundant Glance passes never
 * re-read JSON or recompute transaction history unless data or the calendar day actually changed.
 */
object AnalyticsWidgetSnapshotCache {

  private data class CacheKey(
    val storagePath: String,
    val diskVersionMillis: Long,
    val todayEpochDay: Long,
    val zoneId: String,
  )

  private var lastKey: CacheKey? = null
  private var lastModel: AnalyticsWidgetModel? = null

  @Synchronized
  fun getOrCompute(
    storageDir: File,
    diskVersionMillis: Long,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    loadData: () -> BudgetData,
  ): AnalyticsWidgetModel {
    val key = CacheKey(
      storagePath = storageDir.absolutePath,
      diskVersionMillis = diskVersionMillis,
      todayEpochDay = today.toEpochDay(),
      zoneId = zoneId.id,
    )
    val cached = lastModel
    if (lastKey == key && cached != null) {
      return cached
    }
    val freshModel = AnalyticsWidgetSnapshotBuilder.build(
      data = loadData(),
      today = today,
      zoneId = zoneId,
    )
    lastKey = key
    lastModel = freshModel
    return freshModel
  }

  @Synchronized
  internal fun clearForTesting() {
    lastKey = null
    lastModel = null
  }
}
