package com.example

import com.example.domain.AnalyticsCalculator
import com.example.domain.AnalyticsGroup
import com.example.domain.AnalyticsPeriod
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AnalyticsCalculatorTest {

  private val utc = ZoneOffset.UTC

  private fun epochAt(date: LocalDate): Long =
    date.atTime(12, 0).toInstant(utc).toEpochMilli()

  private fun sampleData(
    activeMonthKey: String = "2026-12",
    wantsKeepPercent: Int = 20,
    wantsBalanceCents: Long = 80_000L,
    wantsInflowCents: Long = 100_000L,
    needsBalanceCents: Long = 150_000L,
    transactions: List<Transaction> = emptyList(),
  ): BudgetData = BudgetData(
    accounts = listOf(
      Account(
        id = "acc_needs",
        name = "Needs",
        role = AccountRole.NEEDS,
        currentBalanceCents = needsBalanceCents,
        startOfMonthBalanceCents = needsBalanceCents,
        monthInflowCents = needsBalanceCents,
      ),
      Account(
        id = "acc_wants",
        name = "Wants",
        role = AccountRole.WANTS,
        currentBalanceCents = wantsBalanceCents,
        startOfMonthBalanceCents = wantsInflowCents,
        monthInflowCents = wantsInflowCents,
      ),
    ),
    categories = TestCategoryFixtures.defaults() + listOf(
      Category("cat_wants_fast_food", "Fast Food", CategoryKind.EXPENSE, "cat_wants"),
      Category("cat_wants_amazon", "Amazon", CategoryKind.EXPENSE, "cat_wants"),
      Category("cat_wants_entertainment", "Entertainment", CategoryKind.EXPENSE, "cat_wants"),
      Category("cat_income_paycheck", "Paycheck", CategoryKind.INCOME, "cat_income"),
    ),
    transactions = transactions,
    settings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = activeMonthKey,
      wantsKeepPercent = wantsKeepPercent,
    ),
  )

  @Test
  fun subcategoryBreakdown_rollsUpRanksAndComputesExactPercentages() {
    val today = LocalDate.of(2026, 12, 20)
    val data = sampleData(
      transactions = listOf(
        // Wants: Fast Food = $60.00 (60%), Amazon = $30.00 (30%), General (parent) = $10.00 (10%)
        Transaction("t1", TransactionType.EXPENSE, 4_000L, "acc_wants", null, "cat_wants_fast_food", epochAt(LocalDate.of(2026, 12, 5)), "Burgers"),
        Transaction("t2", TransactionType.EXPENSE, 2_000L, "acc_wants", null, "cat_wants_fast_food", epochAt(LocalDate.of(2026, 12, 12)), "Pizza"),
        Transaction("t3", TransactionType.EXPENSE, 3_000L, "acc_wants", null, "cat_wants_amazon", epochAt(LocalDate.of(2026, 12, 8)), "Cable"),
        Transaction("t4", TransactionType.EXPENSE, 600L, "acc_wants", null, "cat_wants", epochAt(LocalDate.of(2026, 12, 9)), "General item"),
        Transaction("t5", TransactionType.EXPENSE, 400L, "acc_wants", null, null, epochAt(LocalDate.of(2026, 12, 10)), "Uncategorized"),
        // Needs: excluded from Wants breakdown
        Transaction("t6", TransactionType.EXPENSE, 15_000L, "acc_needs", null, "cat_needs_groceries", epochAt(LocalDate.of(2026, 12, 4)), "Market"),
        // Income: included only in Income breakdown
        Transaction("t7", TransactionType.INCOME, 200_000L, "acc_needs", null, "cat_income_paycheck", epochAt(LocalDate.of(2026, 12, 1)), "Job"),
        // Previous month Wants: excluded from THIS_MONTH, included in LAST_MONTH & ALL_TIME
        Transaction("t8", TransactionType.EXPENSE, 5_000L, "acc_wants", null, "cat_wants_entertainment", epochAt(LocalDate.of(2026, 11, 20)), "Movie"),
      ),
    )

    val wantsThisMonth = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = AnalyticsGroup.WANTS,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(10_000L, wantsThisMonth.totalCents)
    assertEquals(3, wantsThisMonth.items.size)
    assertEquals("Fast Food", wantsThisMonth.items[0].name)
    assertEquals(6_000L, wantsThisMonth.items[0].amountCents)
    assertEquals(60, wantsThisMonth.items[0].percentage)
    assertEquals(2, wantsThisMonth.items[0].entryCount)
    assertEquals("Amazon", wantsThisMonth.items[1].name)
    assertEquals(3_000L, wantsThisMonth.items[1].amountCents)
    assertEquals(30, wantsThisMonth.items[1].percentage)
    assertEquals("None", wantsThisMonth.items[2].name)
    assertTrue(wantsThisMonth.items[2].isGeneralBucket)
    assertEquals(1_000L, wantsThisMonth.items[2].amountCents)
    assertEquals(10, wantsThisMonth.items[2].percentage)

    val needsThisMonth = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = AnalyticsGroup.NEEDS,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(15_000L, needsThisMonth.totalCents)
    assertEquals(listOf("Groceries"), needsThisMonth.items.map { it.name })
    assertEquals(100, needsThisMonth.items.first().percentage)

    val incomeThisMonth = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = AnalyticsGroup.INCOME,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(200_000L, incomeThisMonth.totalCents)
    assertEquals(listOf("Paycheck"), incomeThisMonth.items.map { it.name })

    val wantsAllTime = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = AnalyticsGroup.WANTS,
      period = AnalyticsPeriod.ALL_TIME,
      today = today,
      zoneId = utc,
    )
    assertNull(wantsAllTime.targetMonth)
    assertEquals(15_000L, wantsAllTime.totalCents)
    assertEquals(4, wantsAllTime.items.size)
  }

  @Test
  fun transfersAreExcludedFromBothSubcategoryAndDailyWantsCharts() {
    val today = LocalDate.of(2026, 12, 15)
    val data = sampleData(
      wantsBalanceCents = 75_000L,
      wantsInflowCents = 100_000L,
      transactions = listOf(
        Transaction("t1", TransactionType.EXPENSE, 1_500L, "acc_wants", null, "cat_wants_fast_food", epochAt(LocalDate.of(2026, 12, 10)), "Lunch"),
        Transaction("t2", TransactionType.TRANSFER, 25_000L, "acc_wants", "acc_needs", null, epochAt(LocalDate.of(2026, 12, 10)), "Cover bills"),
        Transaction("t3", TransactionType.TRANSFER, 10_000L, "acc_needs", "acc_wants", null, epochAt(LocalDate.of(2026, 12, 11)), "Top up"),
      ),
    )

    val wantsBreakdown = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = AnalyticsGroup.WANTS,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(1_500L, wantsBreakdown.totalCents)
    assertEquals(1, wantsBreakdown.items.size)

    val needsBreakdown = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = AnalyticsGroup.NEEDS,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(0L, needsBreakdown.totalCents)
    assertTrue(needsBreakdown.items.isEmpty())

    val incomeBreakdown = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = data,
      group = AnalyticsGroup.INCOME,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(0L, incomeBreakdown.totalCents)
    assertTrue(incomeBreakdown.items.isEmpty())

    val dailyChart = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2026, 12),
      today = today,
      zoneId = utc,
    )
    assertEquals(1_500L, dailyChart.totalSpentCents)
    assertEquals(1_500L, dailyChart.days[9].spentCents) // Dec 10 excludes $250 transfer
    assertEquals(0L, dailyChart.days[10].spentCents) // Dec 11 excludes $100 transfer
  }

  @Test
  fun emptyPeriodsAndMissingWantsAccount_returnCleanStatesWithoutDivisionByZero() {
    val today = LocalDate.of(2026, 12, 20)
    val noTxData = sampleData(wantsBalanceCents = 0L, wantsInflowCents = 0L, transactions = emptyList())

    val emptyBreakdown = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = noTxData,
      group = AnalyticsGroup.WANTS,
      period = AnalyticsPeriod.LAST_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(0L, emptyBreakdown.totalCents)
    assertTrue(emptyBreakdown.items.isEmpty())
    assertEquals(YearMonth.of(2026, 11), emptyBreakdown.targetMonth)

    val emptyDaily = AnalyticsCalculator.calculateDailyWantsPace(
      data = noTxData,
      yearMonth = YearMonth.of(2026, 12),
      today = today,
      zoneId = utc,
    )
    assertEquals(31, emptyDaily.days.size)
    assertEquals(0L, emptyDaily.dailyPaceReferenceCents)
    assertEquals(0L, emptyDaily.totalSpentCents)

    val noWantsData = BudgetData(
      accounts = listOf(
        Account("acc_needs", "Needs", AccountRole.NEEDS, 50_000L, 50_000L, 50_000L),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-12", wantsKeepPercent = 20),
    )
    val noWantsChart = AnalyticsCalculator.calculateDailyWantsPace(
      data = noWantsData,
      yearMonth = YearMonth.of(2026, 12),
      today = today,
      zoneId = utc,
    )
    assertFalse(noWantsChart.hasWantsAccount)
    assertEquals(31, noWantsChart.days.size)
  }

  @Test
  fun dailyWantsPace_matchesExactCalendarMonthLengths() {
    val data = sampleData(transactions = emptyList())

    val febNonLeap = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2025, 2),
      today = LocalDate.of(2025, 2, 14),
      zoneId = utc,
    )
    assertEquals(28, febNonLeap.days.size)
    assertEquals(LocalDate.of(2025, 2, 1), febNonLeap.days.first().date)
    assertEquals(LocalDate.of(2025, 2, 28), febNonLeap.days.last().date)

    val febLeap = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2024, 2),
      today = LocalDate.of(2024, 2, 29),
      zoneId = utc,
    )
    assertEquals(29, febLeap.days.size)
    assertEquals(LocalDate.of(2024, 2, 29), febLeap.days.last().date)

    val april = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2026, 4),
      today = LocalDate.of(2026, 4, 10),
      zoneId = utc,
    )
    assertEquals(30, april.days.size)

    val december = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2026, 12),
      today = LocalDate.of(2026, 12, 20),
      zoneId = utc,
    )
    assertEquals(31, december.days.size)
  }

  @Test
  fun dailyWantsPace_lastMonthUsesAveragePerDayAndOmitsTodayMarker() {
    // Completed past month (Nov 2026, 30 days)
    // Start balance = $600.00 (60_000c), Keep 20% = $120.00 (12_000c)
    // Expenses: Nov 1 = $16.00, Nov 2 = $20.00, Nov 3 = $460.00 -> Total = $496.00 (49_600c)
    // Avg/day = 49_600 / 30 = 1_653c ($16.53/day)
    val today = LocalDate.of(2026, 12, 5)
    val data = sampleData(
      activeMonthKey = "2026-12",
      wantsKeepPercent = 20,
      wantsInflowCents = 10_400L,
      wantsBalanceCents = 10_400L,
      transactions = listOf(
        Transaction("d1", TransactionType.EXPENSE, 1_600L, "acc_wants", null, "cat_wants_fast_food", epochAt(LocalDate.of(2026, 11, 1)), ""),
        Transaction("d2", TransactionType.EXPENSE, 2_000L, "acc_wants", null, "cat_wants_amazon", epochAt(LocalDate.of(2026, 11, 2)), ""),
        Transaction("d3", TransactionType.EXPENSE, 46_000L, "acc_wants", null, "cat_wants_entertainment", epochAt(LocalDate.of(2026, 11, 3)), ""),
      ),
    )

    val chart = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2026, 11),
      today = today,
      zoneId = utc,
    )

    assertFalse(chart.isCurrentMonth)
    assertNull(chart.todayDayOfMonth)
    assertEquals(30, chart.days.size)
    assertEquals(12_000L, chart.keepTargetCents)
    assertEquals(49_600L, chart.totalSpentCents)
    assertEquals(49_600L / 30, chart.dailyPaceReferenceCents)

    // Nov 1 ($16.00 <= $16.53 avg) -> GREEN
    assertEquals(WantsBudgetStatus.GREEN, chart.days[0].status)
    assertEquals(58_400L, chart.days[0].endOfDayBalanceCents)

    // Nov 2 ($20.00 > $16.53 avg) -> AMBER
    assertEquals(WantsBudgetStatus.AMBER, chart.days[1].status)
    assertEquals(56_400L, chart.days[1].endOfDayBalanceCents)

    // Nov 3 ($460.00, end balance $104.00 < $120.00 keep goal) -> RED
    assertEquals(WantsBudgetStatus.RED, chart.days[2].status)
    assertTrue(chart.days[2].isBelowKeepGoal)
    assertEquals(10_400L, chart.days[2].endOfDayBalanceCents)
  }

  @Test
  fun dailyWantsPace_thisMonthMatchesHomeDailyBudgetTodayAndPreventsRetroactiveFlip() {
    // Dec 2026 (31 days), today = Dec 20 (12 days left)
    // Start balance = $620.00 (62_000c), Keep 20% = $124.00 (12_400c), initial pool = $496.00
    // Day 1 (31 days left): limit = 49_600 / 31 = 1_600c ($16.00). Spent $16.00 -> GREEN!
    //   End of Day 1 balance = $604.00.
    // Day 10 (22 days left): pool = 60_400 - 12_400 = 48_000c, limit = 48_000 / 22 = 2_181c ($21.81).
    //   Spent $180.00 (18_000c) -> HUGE overspend -> AMBER (end balance $424.00 >= $124.00 keep)!
    //   Crucially, Day 1 MUST stay GREEN (never retroactively flipped!).
    // Day 20 / Today (12 days left): pool = 42_400 - 12_400 = 30_000c, limit = 30_000 / 12 = 2_500c ($25.00).
    //   Spent $25.00 -> GREEN on both Home and Charts!
    val today = LocalDate.of(2026, 12, 20)
    val data = sampleData(
      activeMonthKey = "2026-12",
      wantsKeepPercent = 20,
      wantsInflowCents = 62_000L,
      wantsBalanceCents = 39_900L, // 62_000 - 1_600 - 18_000 - 2_500
      transactions = listOf(
        Transaction("d1", TransactionType.EXPENSE, 1_600L, "acc_wants", null, "cat_wants_fast_food", epochAt(LocalDate.of(2026, 12, 1)), ""),
        Transaction("d10", TransactionType.EXPENSE, 18_000L, "acc_wants", null, "cat_wants_amazon", epochAt(LocalDate.of(2026, 12, 10)), ""),
        Transaction("today1", TransactionType.EXPENSE, 2_500L, "acc_wants", null, "cat_wants_entertainment", epochAt(today), ""),
      ),
    )

    val wantsAccount = data.accounts.first { it.role == AccountRole.WANTS }
    val homeSummary = com.example.domain.BudgetMathCalculator.calculateWantsSummary(
      account = wantsAccount,
      transactions = data.transactions,
      wantsKeepPercent = data.settings.wantsKeepPercent,
      today = today,
      activeMonthKey = data.settings.activeMonthKey,
      zoneId = utc,
    )

    val chart = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2026, 12),
      today = today,
      zoneId = utc,
    )

    assertTrue(chart.isCurrentMonth)
    assertEquals(20, chart.todayDayOfMonth)

    // Today matches Home exactly
    assertEquals(12, homeSummary.daysRemainingIncludingToday)
    assertEquals(2_500L, homeSummary.dailyBudgetTodayCents)
    assertEquals(WantsBudgetStatus.GREEN, homeSummary.status)
    assertEquals(homeSummary.keepTargetCents, chart.keepTargetCents)
    assertEquals(homeSummary.dailyBudgetTodayCents, chart.dailyPaceReferenceCents)
    assertEquals(homeSummary.dailyBudgetTodayCents, chart.days[19].dailyLimitCents)
    assertEquals(WantsBudgetStatus.GREEN, chart.days[19].status)

    // Day 1 kept its honest start-of-day limit ($16.00) and stayed GREEN after Day 10's overspend
    assertEquals(1_600L, chart.days[0].dailyLimitCents)
    assertEquals(WantsBudgetStatus.GREEN, chart.days[0].status)

    // Day 10 had limit 48_000 / 22 = 2_181c and $180.00 spend -> AMBER
    assertEquals(48_000L / 22, chart.days[9].dailyLimitCents)
    assertEquals(WantsBudgetStatus.AMBER, chart.days[9].status)

    // Future day (Dec 25) is not flagged RED
    assertTrue(chart.days[24].isFutureDay)
    assertFalse(chart.days[24].isBelowKeepGoal)
    assertEquals(WantsBudgetStatus.GREEN, chart.days[24].status)
  }

  @Test
  fun dailyWantsPace_transfersAffectBalanceWithoutInflatingInflow() {
    // Start balance = $310.00 (31_000c), Keep 20% = $62.00 (6_200c)
    // Day 1: Transfer IN $310.00 from Needs -> balance becomes $620.00,
    //        but inflowUpThroughD MUST stay $310.00 (keepTarget stays $62.00, NOT $124.00!).
    //        Spendable pool on Day 1 = 62_000 - 6_200 = 55_800c -> limit = 55_800 / 31 = 1_800c ($18.00).
    //        Expense on Day 1 = $18.00 -> GREEN!
    // Day 2: Transfer OUT $310.00 to Needs -> balanceBeforeDay2 = 62_000 - 1_800 - 31_000 = 29_200c.
    //        Keep target stays $62.00 -> pool = 23_000c -> limit = 23_000 / 30 = 766c ($7.66).
    val today = LocalDate.of(2026, 12, 3)
    val data = sampleData(
      activeMonthKey = "2026-12",
      wantsKeepPercent = 20,
      wantsInflowCents = 31_000L, // Transfers do not increase monthInflowCents
      wantsBalanceCents = 29_200L, // 31_000 + 31_000 - 1_800 - 31_000
      transactions = listOf(
        Transaction("tr_in", TransactionType.TRANSFER, 31_000L, "acc_needs", "acc_wants", null, epochAt(LocalDate.of(2026, 12, 1)), "Top up"),
        Transaction("exp1", TransactionType.EXPENSE, 1_800L, "acc_wants", null, "cat_wants_fast_food", epochAt(LocalDate.of(2026, 12, 1)), "Lunch"),
        Transaction("tr_out", TransactionType.TRANSFER, 31_000L, "acc_wants", "acc_needs", null, epochAt(LocalDate.of(2026, 12, 2)), "Move back"),
      ),
    )

    val chart = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2026, 12),
      today = today,
      zoneId = utc,
    )

    assertEquals(6_200L, chart.keepTargetCents)
    assertEquals(1_800L, chart.days[0].dailyLimitCents)
    assertEquals(WantsBudgetStatus.GREEN, chart.days[0].status)
    assertEquals(23_000L / 30, chart.days[1].dailyLimitCents)
    assertEquals(29_200L, chart.days[1].endOfDayBalanceCents)
    assertEquals(1_800L, chart.totalSpentCents) // Transfers excluded from spent total
  }

  @Test
  fun dailyWantsPace_zeroLimitAndBelowKeepGoalDoNotCrashOrDivideByZero() {
    val today = LocalDate.of(2026, 12, 15)
    // Wants balance ($50.00) already below Keep target ($100.00 = 50% of $200.00) -> dailyBudgetTodayCents == 0L
    val data = sampleData(
      activeMonthKey = "2026-12",
      wantsKeepPercent = 50,
      wantsInflowCents = 20_000L,
      wantsBalanceCents = 5_000L,
      transactions = listOf(
        Transaction("dip", TransactionType.EXPENSE, 15_000L, "acc_wants", null, "cat_wants_amazon", epochAt(LocalDate.of(2026, 12, 5)), "Big buy"),
      ),
    )

    val chart = AnalyticsCalculator.calculateDailyWantsPace(
      data = data,
      yearMonth = YearMonth.of(2026, 12),
      today = today,
      zoneId = utc,
    )

    assertEquals(0L, chart.dailyPaceReferenceCents)
    assertEquals(0L, chart.days[14].dailyLimitCents)
    assertEquals(WantsBudgetStatus.RED, chart.days[4].status)
    assertTrue(chart.days[4].isBelowKeepGoal)
    assertEquals(WantsBudgetStatus.RED, chart.days[14].status)
  }

  @Test
  fun accountBucketBreakdown_decouplesFromCategoriesAndReplacesLegacyNames() {
    val today = LocalDate.of(2026, 12, 20)
    // Legacy account names ("Needs" / "Wants") and zero seeded categories
    val data = BudgetData(
      accounts = listOf(
        Account("acc_simplii", "Needs", AccountRole.NEEDS, 120_000L, 150_000L, 150_000L),
        Account("acc_tangerine", "Wants", AccountRole.WANTS, 70_000L, 100_000L, 100_000L),
      ),
      categories = StarterCategories.defaults(), // emptyList()
      transactions = listOf(
        Transaction("e1", TransactionType.EXPENSE, 30_000L, "acc_simplii", null, null, epochAt(LocalDate.of(2026, 12, 3)), "Hydro"),
        Transaction("e2", TransactionType.EXPENSE, 10_000L, "acc_tangerine", null, null, epochAt(LocalDate.of(2026, 12, 6)), "Coffee"),
        Transaction("tr1", TransactionType.TRANSFER, 5_000L, "acc_simplii", "acc_tangerine", null, epochAt(LocalDate.of(2026, 12, 7)), "Move"),
        Transaction("in1", TransactionType.INCOME, 50_000L, "acc_simplii", null, null, epochAt(LocalDate.of(2026, 12, 1)), "Pay"),
      ),
      settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-12", wantsKeepPercent = 20),
    )

    val bucketBreakdown = AnalyticsCalculator.calculateAccountBucketBreakdown(
      data = data,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )

    assertEquals(40_000L, bucketBreakdown.totalSpentCents)
    assertEquals(2, bucketBreakdown.items.size)
    assertEquals("Simplii", bucketBreakdown.items[0].label)
    assertEquals(AccountRole.NEEDS, bucketBreakdown.items[0].role)
    assertEquals(30_000L, bucketBreakdown.items[0].amountCents)
    assertEquals(75, bucketBreakdown.items[0].percentage)
    assertEquals("Tangerine", bucketBreakdown.items[1].label)
    assertEquals(AccountRole.WANTS, bucketBreakdown.items[1].role)
    assertEquals(10_000L, bucketBreakdown.items[1].amountCents)
    assertEquals(25, bucketBreakdown.items[1].percentage)
  }

  @Test
  fun categoryBreakdown_withEmptyCategoriesAndDecoupledBuckets_preservesNoneAndFlatCategories() {
    val today = LocalDate.of(2026, 12, 20)
    val sharedCoffeeCategory = Category("cat_coffee", "Coffee", CategoryKind.EXPENSE, parentId = null)

    // 1. Completely empty categories (Pass 2 default) -> uncategorized rolls up into "None"
    val emptyCategoriesData = BudgetData(
      accounts = listOf(
        Account("acc_s", "Simplii", AccountRole.NEEDS, 90_000L, 100_000L, 100_000L),
        Account("acc_t", "Tangerine", AccountRole.WANTS, 45_000L, 50_000L, 50_000L),
      ),
      categories = emptyList(),
      transactions = listOf(
        Transaction("s1", TransactionType.EXPENSE, 10_000L, "acc_s", null, null, epochAt(LocalDate.of(2026, 12, 4)), "Bill"),
        Transaction("t1", TransactionType.EXPENSE, 5_000L, "acc_t", null, "stale_deleted_cat", epochAt(LocalDate.of(2026, 12, 5)), "Snack"),
      ),
      settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-12", wantsKeepPercent = 20),
    )

    val tangerineEmptyCats = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = emptyCategoriesData,
      group = AnalyticsGroup.WANTS,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(5_000L, tangerineEmptyCats.totalCents)
    assertEquals(1, tangerineEmptyCats.items.size)
    assertEquals("None", tangerineEmptyCats.items.single().name)
    assertTrue(tangerineEmptyCats.items.single().isGeneralBucket)
    assertEquals(AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID, tangerineEmptyCats.items.single().categoryId)

    // Uncategorized filter in HistoryEngine matches "None" transactions cleanly
    val filteredUncategorized = com.example.domain.HistoryEngine.filterTransactions(
      data = emptyCategoriesData,
      filter = com.example.domain.HistoryFilterState(
        accountId = "acc_t",
        type = TransactionType.EXPENSE,
        categoryId = AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID,
      ),
      today = today,
      zoneId = utc,
    )
    assertEquals(listOf("t1"), filteredUncategorized.map { it.id })

    // 2. Decoupled flat category used across BOTH Simplii and Tangerine routes strictly by account bucket
    val sharedCatData = emptyCategoriesData.copy(
      categories = listOf(sharedCoffeeCategory),
      transactions = listOf(
        Transaction("s_coffee", TransactionType.EXPENSE, 800L, "acc_s", null, "cat_coffee", epochAt(LocalDate.of(2026, 12, 8)), ""),
        Transaction("t_coffee", TransactionType.EXPENSE, 600L, "acc_t", null, "cat_coffee", epochAt(LocalDate.of(2026, 12, 9)), ""),
        Transaction("t_none", TransactionType.EXPENSE, 400L, "acc_t", null, null, epochAt(LocalDate.of(2026, 12, 9)), ""),
      ),
    )

    val simpliiBreakdown = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = sharedCatData,
      group = AnalyticsGroup.NEEDS,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(800L, simpliiBreakdown.totalCents)
    assertEquals(listOf("Coffee"), simpliiBreakdown.items.map { it.name })

    val tangerineBreakdown = AnalyticsCalculator.calculateSubcategoryBreakdown(
      data = sharedCatData,
      group = AnalyticsGroup.WANTS,
      period = AnalyticsPeriod.THIS_MONTH,
      today = today,
      zoneId = utc,
    )
    assertEquals(1_000L, tangerineBreakdown.totalCents)
    assertEquals(listOf("Coffee", "None"), tangerineBreakdown.items.map { it.name })
  }

  @Test
  fun availableAnalyticsGroups_reflectsConfiguredBucketsForSingleVsDualAccountSetups() {
    val dualData = BudgetData(
      accounts = listOf(
        Account("s", "Simplii", AccountRole.NEEDS, 10_000L, 10_000L, 10_000L),
        Account("t", "Tangerine", AccountRole.WANTS, 10_000L, 10_000L, 10_000L),
      ),
      categories = emptyList(),
      transactions = emptyList(),
      settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-12"),
    )
    assertEquals(
      listOf(AnalyticsGroup.WANTS, AnalyticsGroup.NEEDS, AnalyticsGroup.INCOME),
      AnalyticsCalculator.availableAnalyticsGroups(dualData),
    )

    val singleSimpliiData = dualData.copy(
      accounts = listOf(Account("s", "Simplii", AccountRole.NEEDS, 10_000L, 10_000L, 10_000L)),
    )
    assertEquals(
      listOf(AnalyticsGroup.NEEDS, AnalyticsGroup.INCOME),
      AnalyticsCalculator.availableAnalyticsGroups(singleSimpliiData),
    )
  }
}
