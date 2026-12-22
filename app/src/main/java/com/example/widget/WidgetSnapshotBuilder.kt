package com.example.widget

import com.example.domain.BudgetMathCalculator
import com.example.domain.DmzEngine
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.util.CurrencyFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

data class WidgetRecentItem(
  val transactionId: String,
  val label: String,
  val shortDate: String,
  val formattedAmount: String,
  val type: TransactionType,
)

data class WidgetNextDueBadge(
  val text: String,
  val isUrgent: Boolean,
  val isOverdue: Boolean,
  val isBnpl: Boolean,
)

data class WidgetFavoritePill(
  val favoriteId: String,
  val label: String,
  val amountText: String,
  val accountId: String,
  val isWantsAccount: Boolean,
)

data class WidgetDashboardModel(
  val isConfigured: Boolean,
  val hasNeedsAccount: Boolean,
  val hasWantsAccount: Boolean,
  val heroAmountText: String,
  val daysRemainingText: String,
  val pacingSubtext: String,
  val wantsStatus: WantsBudgetStatus,
  val needsSummaryText: String,
  val wantsSummaryText: String,
  val wantsProgressPercent: Int,
  val recentItems: List<WidgetRecentItem>,
  val compactNeedsText: String = "",
  val compactWantsText: String = "",
  val nextDueBadge: WidgetNextDueBadge? = null,
  val quickLogFavorites: List<WidgetFavoritePill> = emptyList(),
)

object WidgetSnapshotBuilder {

  private val shortDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.CANADA)

  fun build(
    data: BudgetData,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): WidgetDashboardModel {
    val nextDueBadge = buildNextDueBadge(data.dmzItems, today)
    val isConfigured = data.settings.onboardingComplete && data.accounts.isNotEmpty()
    if (!isConfigured) {
      val daysLeft = BudgetMathCalculator.daysRemainingIncludingToday(today = today)
      val shortMonth = today.month.getDisplayName(TextStyle.SHORT, Locale.CANADA)
      return WidgetDashboardModel(
        isConfigured = false,
        hasNeedsAccount = false,
        hasWantsAccount = false,
        heroAmountText = "$0.00/day",
        daysRemainingText = formatDaysLeft(daysLeft, shortMonth),
        pacingSubtext = "",
        wantsStatus = WantsBudgetStatus.GREEN,
        needsSummaryText = "",
        wantsSummaryText = "",
        wantsProgressPercent = 0,
        recentItems = emptyList(),
        compactNeedsText = "",
        compactWantsText = "",
        nextDueBadge = nextDueBadge,
        quickLogFavorites = emptyList(),
      )
    }

    val snapshot = BudgetMathCalculator.buildBriefSnapshot(
      data = data,
      today = today,
      zoneId = zoneId,
    )
    val activeMonth = BudgetMathCalculator.parseMonthKey(data.settings.activeMonthKey, fallback = today)
    val shortMonth = activeMonth.month.getDisplayName(TextStyle.SHORT, Locale.CANADA)
    val daysRemainingText = formatDaysLeft(snapshot.daysRemaining, shortMonth)

    val needsAccounts = data.accounts.filter { it.role == AccountRole.NEEDS }
    val wantsAccounts = data.accounts.filter { it.role == AccountRole.WANTS }
    val hasNeeds = needsAccounts.isNotEmpty()
    val hasWants = wantsAccounts.isNotEmpty()

    val heroAmountText = if (hasWants) {
      "${CurrencyFormatter.formatCad(snapshot.wantsDailyBudgetCents)}/day"
    } else {
      CurrencyFormatter.formatCad(snapshot.combinedBalanceCents)
    }

    val pacingSubtext = if (hasWants) {
      when (snapshot.wantsStatus) {
        WantsBudgetStatus.GREEN -> "${CurrencyFormatter.formatCad(snapshot.wantsRemainingTodayCents)} left today"
        WantsBudgetStatus.AMBER -> "${CurrencyFormatter.formatCad(-snapshot.wantsRemainingTodayCents)} over pace"
        WantsBudgetStatus.RED -> "Dipped ${CurrencyFormatter.formatCad(snapshot.wantsDippedAmountCents)} into keep"
      }
    } else {
      "${data.accounts.size} ${if (data.accounts.size == 1) "account" else "accounts"}"
    }

    val needsSummaryText = if (hasNeeds) {
      "${CurrencyFormatter.formatCad(snapshot.needsBalanceCents)} available"
    } else {
      ""
    }

    val wantsProgressPercent = if (hasWants) {
      computeWantsMonthProgressPercent(
        data = data,
        wantsAccountIds = wantsAccounts.map { it.id }.toSet(),
        wantsMonthInflowCents = wantsAccounts.sumOf { it.monthInflowCents },
        keepTargetCents = snapshot.wantsKeepTargetCents,
        wantsStatus = snapshot.wantsStatus,
        activeMonth = activeMonth,
        zoneId = zoneId,
      )
    } else {
      0
    }

    val wantsSummaryText = if (hasWants) {
      "${CurrencyFormatter.formatCad(snapshot.wantsBalanceCents)} · Keep ${CurrencyFormatter.formatCad(snapshot.wantsKeepTargetCents)}"
    } else {
      ""
    }

    val compactNeedsText = if (hasNeeds) {
      "Needs ${formatRoundedWholeDollars(snapshot.needsBalanceCents)}"
    } else {
      ""
    }
    val compactWantsText = if (hasWants) {
      "Wants ${formatRoundedWholeDollars(snapshot.wantsBalanceCents)}"
    } else {
      ""
    }

    val accountsById = data.accounts.associateBy { it.id }
    val categoriesById = data.categories.associateBy { it.id }
    val recentItems = data.transactions
      .sortedWith(compareByDescending<Transaction> { it.timestampEpochMillis }.thenByDescending { it.id })
      .take(3)
      .map { tx ->
        val txDate = Instant.ofEpochMilli(tx.timestampEpochMillis).atZone(zoneId).toLocalDate()
        val label = resolveTransactionLabel(tx, accountsById, categoriesById)
        val formattedAmount = when (tx.type) {
          TransactionType.EXPENSE -> "−${CurrencyFormatter.formatCad(tx.amountCents)}"
          TransactionType.INCOME -> "+${CurrencyFormatter.formatCad(tx.amountCents)}"
          TransactionType.TRANSFER -> CurrencyFormatter.formatCad(tx.amountCents)
        }
        WidgetRecentItem(
          transactionId = tx.id,
          label = label,
          shortDate = formatShortDate(txDate, today),
          formattedAmount = formattedAmount,
          type = tx.type,
        )
      }

    // Prioritize Expense favorites (matching 1-tap quick-log default), then any other favorites
    val quickLogFavorites = data.favorites
      .asSequence()
      .filter { fav -> accountsById.containsKey(fav.accountId) }
      .sortedWith(
        compareBy<com.example.model.FavoriteEntry> { it.type != TransactionType.EXPENSE }
          .thenBy { it.sortOrder },
      )
      .take(3)
      .map { fav ->
        val account = accountsById[fav.accountId]
        WidgetFavoritePill(
          favoriteId = fav.id,
          label = fav.label,
          amountText = formatCompactDollars(fav.amountCents),
          accountId = fav.accountId,
          isWantsAccount = account?.role == AccountRole.WANTS,
        )
      }
      .toList()

    return WidgetDashboardModel(
      isConfigured = true,
      hasNeedsAccount = hasNeeds,
      hasWantsAccount = hasWants,
      heroAmountText = heroAmountText,
      daysRemainingText = daysRemainingText,
      pacingSubtext = pacingSubtext,
      wantsStatus = snapshot.wantsStatus,
      needsSummaryText = needsSummaryText,
      wantsSummaryText = wantsSummaryText,
      wantsProgressPercent = wantsProgressPercent,
      recentItems = recentItems,
      compactNeedsText = compactNeedsText,
      compactWantsText = compactWantsText,
      nextDueBadge = nextDueBadge,
      quickLogFavorites = quickLogFavorites,
    )
  }

  /**
   * Builds a compact read-only DMZ next-due / BNPL micro-badge (e.g. "Next: $45 in 3d"
   * or "Next: $45 · 3 left"). Returns null cleanly when no DMZ items are pending.
   * Never mutates live History, Needs, Wants, or Safe-to-Spend math.
   */
  internal fun buildNextDueBadge(
    dmzItems: List<DmzItem>,
    today: LocalDate,
  ): WidgetNextDueBadge? {
    if (dmzItems.isEmpty()) return null
    val nextItem = DmzEngine.sortItems(dmzItems, today).firstOrNull() ?: return null
    val daysDelta = ChronoUnit.DAYS.between(today, nextItem.nextDueDate)
    val amount = formatCompactDollars(nextItem.currentDueAmountCents)
    val isBnpl = nextItem.type == DmzItemType.BNPL
    val remaining = nextItem.remainingCount?.takeIf { isBnpl && it > 0 }

    val text = when {
      daysDelta < 0L -> {
        val lateDays = -daysDelta
        if (remaining != null) "Late: $amount · $remaining left" else "Late: $amount (${lateDays}d)"
      }
      daysDelta == 0L -> {
        if (remaining != null) "Due today: $amount · $remaining left" else "Due: $amount today"
      }
      daysDelta <= 30L -> {
        if (remaining != null) "Next: $amount in ${daysDelta}d · $remaining left" else "Next: $amount in ${daysDelta}d"
      }
      else -> {
        if (remaining != null) "Next: $amount · $remaining left" else "Next: $amount in ${daysDelta}d"
      }
    }

    return WidgetNextDueBadge(
      text = text,
      isUrgent = daysDelta <= 0L,
      isOverdue = daysDelta < 0L,
      isBnpl = isBnpl,
    )
  }

  internal fun formatRoundedWholeDollars(cents: Long): String {
    val isNegative = cents < 0L
    val absCents = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(cents)
    val roundedDollars = (absCents / 100L) + if (absCents % 100L >= 50L) 1L else 0L
    val formatted = CurrencyFormatter.formatCad(roundedDollars * 100L).removeSuffix(".00")
    return if (isNegative && roundedDollars > 0L) "-$formatted" else formatted
  }

  internal fun formatCompactDollars(cents: Long): String {
    val isNegative = cents < 0L
    val absCents = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(cents)
    return if (absCents % 100L == 0L) {
      val formatted = CurrencyFormatter.formatCad(absCents).removeSuffix(".00")
      if (isNegative) "-$formatted" else formatted
    } else {
      CurrencyFormatter.formatCad(cents)
    }
  }

  private fun computeWantsMonthProgressPercent(
    data: BudgetData,
    wantsAccountIds: Set<String>,
    wantsMonthInflowCents: Long,
    keepTargetCents: Long,
    wantsStatus: WantsBudgetStatus,
    activeMonth: YearMonth,
    zoneId: ZoneId,
  ): Int {
    if (wantsStatus == WantsBudgetStatus.RED) return 100
    val wantsExpensesThisMonth = data.transactions
      .asSequence()
      .filter { tx ->
        tx.type == TransactionType.EXPENSE &&
          tx.accountId in wantsAccountIds &&
          YearMonth.from(Instant.ofEpochMilli(tx.timestampEpochMillis).atZone(zoneId).toLocalDate()) == activeMonth
      }
      .sumOf { it.amountCents }

    val spendableBudgetCents = (wantsMonthInflowCents - keepTargetCents).coerceAtLeast(0L)
    return when {
      spendableBudgetCents > 0L -> ((wantsExpensesThisMonth * 100.0) / spendableBudgetCents).roundToInt().coerceIn(0, 100)
      wantsExpensesThisMonth > 0L -> 100
      else -> 0
    }
  }

  private fun resolveTransactionLabel(
    tx: Transaction,
    accountsById: Map<String, com.example.model.Account>,
    categoriesById: Map<String, com.example.model.Category>,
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

  private fun formatDaysLeft(days: Int, shortMonth: String): String =
    if (days == 1) "1 day left · $shortMonth" else "$days days left · $shortMonth"

  private fun formatShortDate(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yest"
    else -> date.format(shortDateFormatter)
  }
}
