package com.example

import android.app.Application
import android.content.Context
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.domain.DmzEngine
import com.example.domain.HistoryFilterState
import com.example.domain.HistoryViewMode
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.StarterCategories
import com.example.model.TallyEntry
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.MainTab
import com.example.widget.AnalyticsRowTone
import com.example.widget.AnalyticsWidgetSnapshotBuilder
import com.example.widget.AnalyticsWidgetSnapshotCache
import com.example.widget.CadenceAnalyticsWidget
import com.example.widget.CadenceAnalyticsWidgetProvider
import com.example.widget.WidgetLaunchAction
import com.example.widget.WidgetLaunchContract
import com.example.widget.WidgetTheme
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CadenceAnalyticsWidgetTest {

  private val zoneUtc = ZoneOffset.UTC
  private val today = LocalDate.of(2026, 12, 20) // day 20 of 31 -> 65% calendar elapsed

  private fun epochAt(date: LocalDate, hour: Int = 12): Long =
    date.atTime(hour, 0).toInstant(zoneUtc).toEpochMilli()

  private fun sampleData(
    needsBalanceCents: Long = 800_00L,
    needsInflowCents: Long = 1000_00L,
    wantsBalanceCents: Long = 400_00L,
    wantsInflowCents: Long = 600_00L,
    wantsKeepPercent: Int = 20, // keep = $120, remaining STS = $400 - $120 = $280
    transactions: List<Transaction> = emptyList(),
    dmzItems: List<DmzItem> = emptyList(),
    tallyEntries: List<TallyEntry> = emptyList(),
    onboardingComplete: Boolean = true,
  ): BudgetData = BudgetData(
    accounts = listOf(
      Account(
        id = "acc_needs",
        name = "Needs",
        role = AccountRole.NEEDS,
        currentBalanceCents = needsBalanceCents,
        startOfMonthBalanceCents = needsInflowCents,
        monthInflowCents = needsInflowCents,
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
    categories = TestCategoryFixtures.defaults(),
    transactions = transactions,
    settings = AppSettings(
      onboardingComplete = onboardingComplete,
      activeMonthKey = "2026-12",
      wantsKeepPercent = wantsKeepPercent,
    ),
    dmzItems = dmzItems,
    tallyEntries = tallyEntries,
  )

  @Test
  fun `snapshot builder aligns all 4 readouts with existing balances DMZ and Tallies math`() {
    val txs = listOf(
      // Needs expense this month ($200)
      Transaction(
        id = "tx_needs",
        type = TransactionType.EXPENSE,
        amountCents = 200_00L,
        accountId = "acc_needs",
        categoryId = "cat_needs_groceries",
        timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 10)),
      ),
      // Wants expense this month ($100)
      Transaction(
        id = "tx_wants",
        type = TransactionType.EXPENSE,
        amountCents = 100_00L,
        accountId = "acc_wants",
        categoryId = "cat_wants_online_shopping",
        timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 18)),
      ),
      // Transfer this month ($500) — must be excluded from spend & largest expense
      Transaction(
        id = "tx_transfer",
        type = TransactionType.TRANSFER,
        amountCents = 500_00L,
        accountId = "acc_needs",
        toAccountId = "acc_wants",
        timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 19)),
      ),
      // Prior month huge expense ($900) — must be excluded from this month's pace & largest
      Transaction(
        id = "tx_prior_month",
        type = TransactionType.EXPENSE,
        amountCents = 900_00L,
        accountId = "acc_needs",
        categoryId = "cat_needs_bills",
        timestampEpochMillis = epochAt(LocalDate.of(2026, 11, 25)),
      ),
    )

    val dmzItems = listOf(
      // Overdue bill ($50 due Dec 18)
      DmzItem(
        id = "dmz_late",
        type = DmzItemType.BILL,
        name = "Phone",
        provider = "Rogers",
        accountId = "acc_needs",
        anchorDate = LocalDate.of(2026, 12, 18),
        nextDueDate = LocalDate.of(2026, 12, 18),
        intervalCount = 1,
        intervalUnit = DmzIntervalUnit.MONTHS,
        baseAmountCents = 50_00L,
        currentDueAmountCents = 50_00L,
      ),
      // Upcoming BNPL this month ($20 due Dec 28)
      DmzItem(
        id = "dmz_upcoming",
        type = DmzItemType.BNPL,
        name = "Mouse",
        provider = "Affirm",
        accountId = "acc_wants",
        anchorDate = LocalDate.of(2026, 12, 28),
        nextDueDate = LocalDate.of(2026, 12, 28),
        intervalCount = 1,
        intervalUnit = DmzIntervalUnit.MONTHS,
        baseAmountCents = 20_00L,
        currentDueAmountCents = 20_00L,
        remainingCount = 2,
        remainingTotalCents = 40_00L,
      ),
      // Next month bill ($100 due Jan 5) — excluded from Due This Month
      DmzItem(
        id = "dmz_next_month",
        type = DmzItemType.BILL,
        name = "Rent",
        provider = "Landlord",
        accountId = "acc_needs",
        anchorDate = LocalDate.of(2027, 1, 5),
        nextDueDate = LocalDate.of(2027, 1, 5),
        intervalCount = 1,
        intervalUnit = DmzIntervalUnit.MONTHS,
        baseAmountCents = 100_00L,
        currentDueAmountCents = 100_00L,
      ),
    )

    val tallies = listOf(
      // Last 7 days: [Dec 14 .. Dec 20] -> Dec 17 (Thu) = $18, Dec 20 (Sun) = $12 -> total $30, peak Thu $18
      TallyEntry("t_1", "2026-12", 10_00L, epochAt(LocalDate.of(2026, 12, 17), 9)),
      TallyEntry("t_2", "2026-12", 8_00L, epochAt(LocalDate.of(2026, 12, 17), 16)),
      TallyEntry("t_3", "2026-12", 12_00L, epochAt(LocalDate.of(2026, 12, 20), 10)),
      // Prior 7 days: [Dec 7 .. Dec 13] -> total $20
      TallyEntry("t_4", "2026-12", 20_00L, epochAt(LocalDate.of(2026, 12, 10), 11)),
      // Older than 14 days: Dec 6 -> ignored
      TallyEntry("t_5", "2026-12", 99_00L, epochAt(LocalDate.of(2026, 12, 6), 11)),
    )

    val data = sampleData(transactions = txs, dmzItems = dmzItems, tallyEntries = tallies)
    val bnplDue = DmzEngine.calculateDueThisMonthCents(dmzItems.filter { it.type == DmzItemType.BNPL }, today)
    val model = AnalyticsWidgetSnapshotBuilder.build(data, today, zoneUtc)

    assertTrue(model.isConfigured)

    // Row 1: Wants-only spendable budget = Wants ($400) + Wants spent ($100) - Keep ($120) = $380
    // Needs balance ($800) and Needs expense ($200) are excluded from PACE.
    // Spend % = 100 / 380 = 26%; Calendar % = 20 / 31 = 65%; delta = -39 <= 0 -> POSITIVE
    // Projected EOM spend = 100 / 20 * 31 = $155; Projected EOM delta = $380 - $155 = +$225
    assertEquals(26, model.spendPercent)
    assertEquals(65, model.calendarPercent)
    assertEquals(225_00L, model.projectedEomDeltaCents)
    assertEquals("26% w/ 11d left", model.paceComparisonText)
    assertEquals("+$225 EOM", model.eomDeltaText)
    assertEquals(AnalyticsRowTone.POSITIVE, model.paceTone)

    // Row 2: DMZ BNPL due this month = $20 (excludes $50 BILL & next-month BILL)
    // Monthly Wants budget = $380 -> 20 / 380 = 5% of Wants; 1 overdue (the overdue Phone bill)
    assertEquals(bnplDue, model.dmzBnplThisMonthCents)
    assertEquals(380_00L, model.monthlyWantsBudgetCents)
    assertEquals(5, model.dmzCommittedSharePercent)
    assertEquals("5% of Wants", model.dmzShareText)
    assertEquals(AnalyticsRowTone.POSITIVE, model.dmzShareTone)
    assertEquals(1, model.dmzOverdueCount)
    assertEquals("1 late", model.dmzOverdueText)
    assertEquals(AnalyticsRowTone.DANGER, model.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.DANGER, model.dmzBarTone)

    // Row 3: Tallies current-month summary = "$149 · 5 logs" + cold-start linear trajectory ($231 EOM on day 20/31) & neutral white
    assertEquals(149_00L, model.tallyCurrentMonthCents)
    assertEquals(5, model.tallyCurrentMonthLogCount)
    assertEquals(0L, model.tallyBaselineCents)
    assertEquals("$149", model.tallyCurrentMonthText)
    assertEquals("5 logs", model.tallyLogCountText)
    assertEquals("$149 · 5 logs", model.tallySummaryText)
    assertEquals("$231 EOM", model.tallyTrajectoryText)
    assertEquals(AnalyticsRowTone.NEUTRAL, model.tallyTone)

    // Row 4: Largest single expense this month = $200 Groceries; newest tx is Dec 19 transfer -> 1d ago (neutral)
    assertEquals(200_00L, model.largestEntryCents)
    assertEquals("Groceries", model.largestEntryLabel)
    assertEquals("$200 Groceries", model.largestEntryText)
    assertEquals(1L, model.daysSinceLastLog)
    assertEquals("1d ago", model.recencyText)
    assertEquals(AnalyticsRowTone.NEUTRAL, model.recencyTone)

    // Header Master Health LED: Red due to 1 overdue DMZ item
    assertEquals(AnalyticsRowTone.DANGER, model.masterHealthTone)
  }

  @Test
  fun `semantic tones and tally directional arrows reflect pace dmz tally and recency cues`() {
    // 1. PACE slightly ahead of calendar (65%): Wants spendable $480, spent $336 -> 70% vs 65% (delta = +5) -> WARNING
    val amberPaceData = sampleData(
      wantsBalanceCents = 264_00L,
      wantsInflowCents = 600_00L,
      wantsKeepPercent = 20, // keep $120 -> monthly Wants budget $480
      transactions = listOf(
        Transaction(
          id = "tx_amber_pace",
          type = TransactionType.EXPENSE,
          amountCents = 336_00L,
          accountId = "acc_wants",
          categoryId = "cat_wants_dining_out",
          timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 14)), // 6d ago -> neutral recency
        ),
      ),
      dmzItems = listOf(
        DmzItem(
          id = "dmz_low_bnpl",
          type = DmzItemType.BNPL,
          name = "Keyboard",
          provider = "Affirm",
          accountId = "acc_wants",
          anchorDate = LocalDate.of(2026, 12, 26),
          nextDueDate = LocalDate.of(2026, 12, 26),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 48_00L,
          currentDueAmountCents = 48_00L,
          remainingCount = 2,
          remainingTotalCents = 96_00L,
        ),
      ),
      tallyEntries = listOf(
        // Downward velocity: last 7d = $12 vs prior 7d = $25 -> neutral tone + ↓ arrow
        TallyEntry("t_down_1", "2026-12", 12_00L, epochAt(LocalDate.of(2026, 12, 18), 10)),
        TallyEntry("t_down_2", "2026-12", 25_00L, epochAt(LocalDate.of(2026, 12, 11), 10)),
      ),
    )
    val amberPaceModel = AnalyticsWidgetSnapshotBuilder.build(amberPaceData, today, zoneUtc)
    assertEquals(70, amberPaceModel.spendPercent)
    assertEquals(AnalyticsRowTone.WARNING, amberPaceModel.paceTone)
    // DMZ: 0 late + low Wants share (48 / 480 = 10% < 25%) -> green share, green 0 late pill, green left bar
    assertEquals("10% of Wants", amberPaceModel.dmzShareText)
    assertEquals(AnalyticsRowTone.POSITIVE, amberPaceModel.dmzShareTone)
    assertEquals(AnalyticsRowTone.POSITIVE, amberPaceModel.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.POSITIVE, amberPaceModel.dmzBarTone)
    // TALLY stays neutral white (never blue/green/amber) with current-month summary + cold-start linear trajectory
    assertEquals(AnalyticsRowTone.NEUTRAL, amberPaceModel.tallyTone)
    assertEquals("$37 · 2 logs", amberPaceModel.tallySummaryText)
    assertEquals("$57 EOM", amberPaceModel.tallyTrajectoryText)
    // TOP recency stays NEUTRAL even when 6d ago (no recency color shift)
    assertEquals("6d ago", amberPaceModel.recencyText)
    assertEquals(AnalyticsRowTone.NEUTRAL, amberPaceModel.recencyTone)
    // Master Health LED: Amber (PACE warning)
    assertEquals(AnalyticsRowTone.WARNING, amberPaceModel.masterHealthTone)

    // 2. DMZ heavy BNPL load (80% of Wants >= 75%) with 0 late -> DANGER share & bar, POSITIVE 0 late pill; TALLY flat -> — arrow
    val heavyLoadFlatTally = sampleData(
      wantsBalanceCents = 320_00L,
      wantsInflowCents = 600_00L, // keep $120 -> monthly Wants budget $200
      dmzItems = listOf(
        DmzItem(
          id = "dmz_heavy_bnpl",
          type = DmzItemType.BNPL,
          name = "Monitor",
          provider = "Affirm",
          accountId = "acc_wants",
          anchorDate = LocalDate.of(2026, 12, 27),
          nextDueDate = LocalDate.of(2026, 12, 27),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 160_00L, // 80% of $200 Wants budget
          currentDueAmountCents = 160_00L,
          remainingCount = 2,
          remainingTotalCents = 320_00L,
        ),
      ),
      tallyEntries = listOf(
        TallyEntry("t_flat_1", "2026-12", 15_00L, epochAt(LocalDate.of(2026, 12, 19), 10)),
        TallyEntry("t_flat_2", "2026-12", 15_00L, epochAt(LocalDate.of(2026, 12, 12), 10)),
      ),
    )
    val heavyFlatModel = AnalyticsWidgetSnapshotBuilder.build(heavyLoadFlatTally, today, zoneUtc)
    assertEquals(80, heavyFlatModel.dmzCommittedSharePercent)
    assertEquals("80% of Wants", heavyFlatModel.dmzShareText)
    assertEquals(AnalyticsRowTone.DANGER, heavyFlatModel.dmzShareTone)
    assertEquals(AnalyticsRowTone.POSITIVE, heavyFlatModel.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.DANGER, heavyFlatModel.dmzBarTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, heavyFlatModel.tallyTone)
    assertEquals("$30 · 2 logs", heavyFlatModel.tallySummaryText)
    assertEquals("$47 EOM", heavyFlatModel.tallyTrajectoryText)
    assertEquals(AnalyticsRowTone.WARNING, heavyFlatModel.masterHealthTone)

    // 3. DMZ multiple overdue items (2 late) -> DANGER pill & bar even with 0% BNPL share; zero tallies -> "$0 · 0 logs" + ""
    val multiLateData = sampleData(
      dmzItems = listOf(
        DmzItem(
          id = "dmz_late_1",
          type = DmzItemType.BILL,
          name = "Bill A",
          provider = "A",
          accountId = "acc_needs",
          anchorDate = LocalDate.of(2026, 12, 15),
          nextDueDate = LocalDate.of(2026, 12, 15),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 20_00L,
          currentDueAmountCents = 20_00L,
        ),
        DmzItem(
          id = "dmz_late_2",
          type = DmzItemType.BILL,
          name = "Bill B",
          provider = "B",
          accountId = "acc_needs",
          anchorDate = LocalDate.of(2026, 12, 16),
          nextDueDate = LocalDate.of(2026, 12, 16),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 20_00L,
          currentDueAmountCents = 20_00L,
        ),
      ),
    )
    val multiLateModel = AnalyticsWidgetSnapshotBuilder.build(multiLateData, today, zoneUtc)
    assertEquals("0% of Wants", multiLateModel.dmzShareText)
    assertEquals(AnalyticsRowTone.POSITIVE, multiLateModel.dmzShareTone)
    assertEquals(AnalyticsRowTone.DANGER, multiLateModel.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.DANGER, multiLateModel.dmzBarTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, multiLateModel.tallyTone)
    assertEquals("$0 · 0 logs", multiLateModel.tallySummaryText)
    assertEquals("", multiLateModel.tallyTrajectoryText)
    assertEquals(AnalyticsRowTone.DANGER, multiLateModel.masterHealthTone)
  }

  @Test
  fun `pace is strictly wants-only responds to keep-goal slider and ignores needs`() {
    val wantsTx = Transaction(
      id = "tx_wants_1",
      type = TransactionType.EXPENSE,
      amountCents = 200_00L,
      accountId = "acc_wants",
      categoryId = "cat_wants_dining_out",
      timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 12)),
    )
    val hugeNeedsTx = Transaction(
      id = "tx_needs_huge",
      type = TransactionType.EXPENSE,
      amountCents = 2500_00L,
      accountId = "acc_needs",
      categoryId = "cat_needs_bills",
      timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 14)),
    )

    // Baseline Wants: inflow $600, spent $200, balance $400, keep 20% ($120) -> spendable $480
    // Burn = 200 / 480 = 42%; Projected EOM spend = 200 / 20 * 31 = $310; Delta = $480 - $310 = +$170
    val base = sampleData(
      needsBalanceCents = 1000_00L,
      needsInflowCents = 1000_00L,
      wantsBalanceCents = 400_00L,
      wantsInflowCents = 600_00L,
      wantsKeepPercent = 20,
      transactions = listOf(wantsTx),
    )
    val withHugeNeeds = sampleData(
      needsBalanceCents = 50_00L,
      needsInflowCents = 2550_00L,
      wantsBalanceCents = 400_00L,
      wantsInflowCents = 600_00L,
      wantsKeepPercent = 20,
      transactions = listOf(wantsTx, hugeNeedsTx),
    )

    val baseModel = AnalyticsWidgetSnapshotBuilder.build(base, today, zoneUtc)
    val needsChangedModel = AnalyticsWidgetSnapshotBuilder.build(withHugeNeeds, today, zoneUtc)

    assertEquals(42, baseModel.spendPercent)
    assertEquals(65, baseModel.calendarPercent)
    assertEquals(170_00L, baseModel.projectedEomDeltaCents)
    assertEquals("42% w/ 11d left", baseModel.paceComparisonText)
    assertEquals("+$170 EOM", baseModel.eomDeltaText)
    assertEquals(AnalyticsRowTone.POSITIVE, baseModel.paceTone)

    // Needs balance and Needs expenses must have zero impact on PACE
    assertEquals(baseModel.spendPercent, needsChangedModel.spendPercent)
    assertEquals(baseModel.calendarPercent, needsChangedModel.calendarPercent)
    assertEquals(baseModel.projectedEomDeltaCents, needsChangedModel.projectedEomDeltaCents)
    assertEquals(baseModel.paceComparisonText, needsChangedModel.paceComparisonText)
    assertEquals(baseModel.eomDeltaText, needsChangedModel.eomDeltaText)
    assertEquals(baseModel.paceTone, needsChangedModel.paceTone)
    // TOP still sees the largest expense overall (Needs $2,500)
    assertEquals(2500_00L, needsChangedModel.largestEntryCents)

    // Raising keep-goal slider to 50% ($300 keep) shrinks Wants spendable budget to $300:
    // Burn = 200 / 300 = 67% vs 65% (delta = +2 in 1..15) -> WARNING (Amber); EOM text unchanged (-$10 EOM)
    val higherKeep = sampleData(
      wantsBalanceCents = 400_00L,
      wantsInflowCents = 600_00L,
      wantsKeepPercent = 50,
      transactions = listOf(wantsTx),
    )
    val higherKeepModel = AnalyticsWidgetSnapshotBuilder.build(higherKeep, today, zoneUtc)
    assertEquals(67, higherKeepModel.spendPercent)
    assertEquals(-10_00L, higherKeepModel.projectedEomDeltaCents)
    assertEquals("67% w/ 11d left", higherKeepModel.paceComparisonText)
    assertEquals("-$10 EOM", higherKeepModel.eomDeltaText)
    assertEquals(AnalyticsRowTone.WARNING, higherKeepModel.paceTone)

    // Needs-only setup (no Wants account) never falls back to Needs for PACE
    val needsOnly = base.copy(
      accounts = base.accounts.filter { it.role == AccountRole.NEEDS },
      transactions = listOf(hugeNeedsTx),
    )
    val needsOnlyModel = AnalyticsWidgetSnapshotBuilder.build(needsOnly, today, zoneUtc)
    assertEquals(0, needsOnlyModel.spendPercent)
    assertEquals(65, needsOnlyModel.calendarPercent)
    assertEquals(0L, needsOnlyModel.projectedEomDeltaCents)
    assertEquals("0% w/ 11d left", needsOnlyModel.paceComparisonText)
    assertEquals("$0 EOM", needsOnlyModel.eomDeltaText)
    assertEquals(AnalyticsRowTone.NEUTRAL, needsOnlyModel.paceTone)
  }

  @Test
  fun `pace delta color bucket boundaries map cleanly across green amber red and over 100 percent`() {
    // Direct boundary verification for resolvePaceTone(spendPct, timePct)
    // Green: delta <= 0 && spendPct <= 100
    assertEquals(AnalyticsRowTone.POSITIVE, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 0, timePct = 65))
    assertEquals(AnalyticsRowTone.POSITIVE, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 64, timePct = 65))
    assertEquals(AnalyticsRowTone.POSITIVE, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 65, timePct = 65))
    assertEquals(AnalyticsRowTone.POSITIVE, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 100, timePct = 100))

    // Amber: 0 < delta <= 15 && spendPct <= 100
    assertEquals(AnalyticsRowTone.WARNING, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 66, timePct = 65))
    assertEquals(AnalyticsRowTone.WARNING, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 75, timePct = 65))
    assertEquals(AnalyticsRowTone.WARNING, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 80, timePct = 65))
    assertEquals(AnalyticsRowTone.WARNING, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 100, timePct = 85))

    // Red: delta > 15 || spendPct > 100
    assertEquals(AnalyticsRowTone.DANGER, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 81, timePct = 65))
    assertEquals(AnalyticsRowTone.DANGER, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 101, timePct = 100))
    assertEquals(AnalyticsRowTone.DANGER, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 101, timePct = 90))
    assertEquals(AnalyticsRowTone.DANGER, AnalyticsWidgetSnapshotBuilder.resolvePaceTone(spendPct = 120, timePct = 65))

    // End-to-end snapshot builder verification on day 20 of 31 (timePct = 65%, monthly Wants budget = $100)
    fun buildWithSpendDollars(dollarsSpent: Long, date: LocalDate = today): com.example.widget.AnalyticsWidgetModel {
      val spentCents = dollarsSpent * 100L
      val data = sampleData(
        wantsBalanceCents = (100_00L - spentCents).coerceAtLeast(0L),
        wantsInflowCents = 100_00L,
        wantsKeepPercent = 0, // monthly Wants budget = balance + spent
        transactions = if (spentCents > 0L) {
          listOf(
            Transaction(
              id = "tx_pace_bound_$dollarsSpent",
              type = TransactionType.EXPENSE,
              amountCents = spentCents,
              accountId = "acc_wants",
              categoryId = "cat_wants_online_shopping",
              timestampEpochMillis = epochAt(date),
            ),
          )
        } else {
          emptyList()
        },
      )
      return AnalyticsWidgetSnapshotBuilder.build(data, date, zoneUtc)
    }

    // delta = 0 (65% vs 65%, 11 days left in Dec) -> Green
    val atParity = buildWithSpendDollars(65)
    assertEquals("65% w/ 11d left", atParity.paceComparisonText)
    assertEquals(AnalyticsRowTone.POSITIVE, atParity.paceTone)

    // delta = +1 (66% vs 65%, 11 days left in Dec) -> Amber
    val delta1 = buildWithSpendDollars(66)
    assertEquals("66% w/ 11d left", delta1.paceComparisonText)
    assertEquals(AnalyticsRowTone.WARNING, delta1.paceTone)

    // delta = +15 (80% vs 65%, 11 days left in Dec) -> Amber
    val delta15 = buildWithSpendDollars(80)
    assertEquals("80% w/ 11d left", delta15.paceComparisonText)
    assertEquals(AnalyticsRowTone.WARNING, delta15.paceTone)

    // delta = +16 (81% vs 65%, 11 days left in Dec) -> Red
    val delta16 = buildWithSpendDollars(81)
    assertEquals("81% w/ 11d left", delta16.paceComparisonText)
    assertEquals(AnalyticsRowTone.DANGER, delta16.paceTone)

    // Direct formatter clamping verification (including negative days remaining clamped to 0d left)
    assertEquals("26% w/ 11d left", AnalyticsWidgetSnapshotBuilder.formatPaceComparison(26, 11))
    assertEquals("100% w/ 0d left", AnalyticsWidgetSnapshotBuilder.formatPaceComparison(100, 0))
    assertEquals("42% w/ 0d left", AnalyticsWidgetSnapshotBuilder.formatPaceComparison(42, -3))

    // spendPct > 100 even when delta <= 15 (on Dec 31: timePct = 100%, 0d left, budget $96, spent $101 -> 105% w/ 0d left) -> Red
    val dec31 = LocalDate.of(2026, 12, 31)
    val over100Data = sampleData(
      wantsBalanceCents = 19_00L,
      wantsInflowCents = 120_00L,
      wantsKeepPercent = 20, // keep $24 -> spendable = ($19 + $101) - $24 = $96; spent $101 -> 105% vs 100%
      transactions = listOf(
        Transaction(
          id = "tx_over_100",
          type = TransactionType.EXPENSE,
          amountCents = 101_00L,
          accountId = "acc_wants",
          categoryId = "cat_wants_online_shopping",
          timestampEpochMillis = epochAt(dec31),
        ),
      ),
    )
    val over100Model = AnalyticsWidgetSnapshotBuilder.build(over100Data, dec31, zoneUtc)
    assertEquals(105, over100Model.spendPercent)
    assertEquals(100, over100Model.calendarPercent)
    assertEquals("105% w/ 0d left", over100Model.paceComparisonText)
    assertEquals(AnalyticsRowTone.DANGER, over100Model.paceTone)

    // Past active month (Nov 2026 viewed on Dec 20, 2026) clamps remaining days cleanly to 0d left
    val pastMonthData = sampleData(
      wantsBalanceCents = 400_00L,
      wantsInflowCents = 500_00L,
      wantsKeepPercent = 0,
      transactions = listOf(
        Transaction(
          id = "tx_nov",
          type = TransactionType.EXPENSE,
          amountCents = 100_00L,
          accountId = "acc_wants",
          categoryId = "cat_wants_online_shopping",
          timestampEpochMillis = epochAt(LocalDate.of(2026, 11, 15)),
        ),
      ),
    ).let { d -> d.copy(settings = d.settings.copy(activeMonthKey = "2026-11")) }
    val pastMonthModel = AnalyticsWidgetSnapshotBuilder.build(pastMonthData, today, zoneUtc)
    assertEquals("20% w/ 0d left", pastMonthModel.paceComparisonText)
    assertEquals(AnalyticsRowTone.POSITIVE, pastMonthModel.paceTone)
  }

  @Test
  fun `dmz percent of wants uses this months bnpl total and guards zero or negative wants budget`() {
    // Direct helper verification including <= 0 budget guard
    assertEquals(0, AnalyticsWidgetSnapshotBuilder.calculateDmzWantsSharePercent(0L, 400_00L))
    assertEquals(0, AnalyticsWidgetSnapshotBuilder.calculateDmzWantsSharePercent(0L, 0L))
    assertEquals(0, AnalyticsWidgetSnapshotBuilder.calculateDmzWantsSharePercent(0L, -50_00L))
    assertNull(AnalyticsWidgetSnapshotBuilder.calculateDmzWantsSharePercent(50_00L, 0L))
    assertNull(AnalyticsWidgetSnapshotBuilder.calculateDmzWantsSharePercent(50_00L, -100_00L))
    assertEquals(25, AnalyticsWidgetSnapshotBuilder.calculateDmzWantsSharePercent(100_00L, 400_00L))
    assertEquals(1, AnalyticsWidgetSnapshotBuilder.calculateDmzWantsSharePercent(1_00L, 1000_00L))

    // Multiple BNPL installments this month ($60 + $60 = $120) vs monthly Wants budget ($480) = 25% of Wants;
    // Bills ($200) and next-month BNPL ($90) are excluded from the DMZ BNPL share numerator.
    val mixedDmzData = sampleData(
      wantsBalanceCents = 400_00L,
      wantsInflowCents = 600_00L,
      wantsKeepPercent = 20, // keep $120
      transactions = listOf(
        Transaction(
          id = "tx_wants_spent",
          type = TransactionType.EXPENSE,
          amountCents = 200_00L, // monthly Wants budget stays ($400 + $200) - $120 = $480
          accountId = "acc_wants",
          categoryId = "cat_wants_online_shopping",
          timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 10)),
        ),
      ),
      dmzItems = listOf(
        DmzItem(
          id = "bill_rent",
          type = DmzItemType.BILL,
          name = "Rent",
          provider = "Landlord",
          accountId = "acc_needs",
          anchorDate = LocalDate.of(2026, 12, 25),
          nextDueDate = LocalDate.of(2026, 12, 25),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 200_00L,
          currentDueAmountCents = 200_00L,
        ),
        DmzItem(
          id = "bnpl_biweekly",
          type = DmzItemType.BNPL,
          name = "Headphones",
          provider = "Affirm",
          accountId = "acc_wants",
          anchorDate = LocalDate.of(2026, 12, 21),
          nextDueDate = LocalDate.of(2026, 12, 21),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.WEEKS,
          baseAmountCents = 60_00L,
          currentDueAmountCents = 60_00L,
          remainingCount = 3,
          remainingTotalCents = 180_00L, // Dec 21 ($60) + Dec 28 ($60) = $120 in Dec
        ),
        DmzItem(
          id = "bnpl_next_month",
          type = DmzItemType.BNPL,
          name = "Desk",
          provider = "Klarna",
          accountId = "acc_wants",
          anchorDate = LocalDate.of(2027, 1, 5),
          nextDueDate = LocalDate.of(2027, 1, 5),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 90_00L,
          currentDueAmountCents = 90_00L,
          remainingCount = 2,
          remainingTotalCents = 180_00L,
        ),
      ),
    )
    val mixedModel = AnalyticsWidgetSnapshotBuilder.build(mixedDmzData, today, zoneUtc)
    assertEquals(120_00L, mixedModel.dmzBnplThisMonthCents)
    assertEquals(480_00L, mixedModel.monthlyWantsBudgetCents)
    assertEquals(25, mixedModel.dmzCommittedSharePercent)
    assertEquals("25% of Wants", mixedModel.dmzShareText)
    assertEquals(AnalyticsRowTone.WARNING, mixedModel.dmzShareTone)
    assertEquals("0 late", mixedModel.dmzOverdueText)
    assertEquals(AnalyticsRowTone.POSITIVE, mixedModel.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.WARNING, mixedModel.dmzBarTone)

    // Zero Wants budget guard (keep 100% -> monthly Wants budget == $0) with active BNPL due this month
    val zeroWantsWithBnpl = sampleData(
      wantsBalanceCents = 500_00L,
      wantsInflowCents = 500_00L,
      wantsKeepPercent = 100, // keep = $500 -> monthly Wants budget = $0
      dmzItems = listOf(
        DmzItem(
          id = "bnpl_zero_budget",
          type = DmzItemType.BNPL,
          name = "GPU",
          provider = "Affirm",
          accountId = "acc_wants",
          anchorDate = today.plusDays(2),
          nextDueDate = today.plusDays(2),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 90_00L,
          currentDueAmountCents = 90_00L,
          remainingCount = 2,
          remainingTotalCents = 180_00L,
        ),
      ),
    )
    val zeroBudgetModel = AnalyticsWidgetSnapshotBuilder.build(zeroWantsWithBnpl, today, zoneUtc)
    assertEquals(0L, zeroBudgetModel.monthlyWantsBudgetCents)
    assertEquals(90_00L, zeroBudgetModel.dmzBnplThisMonthCents)
    assertNull(zeroBudgetModel.dmzCommittedSharePercent)
    assertEquals(">100% of Wants", zeroBudgetModel.dmzShareText)
    assertEquals(AnalyticsRowTone.DANGER, zeroBudgetModel.dmzShareTone)
    assertEquals(AnalyticsRowTone.POSITIVE, zeroBudgetModel.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.DANGER, zeroBudgetModel.dmzBarTone)

    // Zero Wants budget guard with $0 BNPL due this month -> safely returns 0% of Wants
    val zeroWantsNoBnpl = sampleData(
      wantsBalanceCents = 0L,
      wantsInflowCents = 0L,
      wantsKeepPercent = 20,
      dmzItems = emptyList(),
    )
    val zeroNoBnplModel = AnalyticsWidgetSnapshotBuilder.build(zeroWantsNoBnpl, today, zoneUtc)
    assertEquals(0L, zeroNoBnplModel.monthlyWantsBudgetCents)
    assertEquals(0, zeroNoBnplModel.dmzCommittedSharePercent)
    assertEquals("0% of Wants", zeroNoBnplModel.dmzShareText)
    assertEquals(AnalyticsRowTone.POSITIVE, zeroNoBnplModel.dmzShareTone)
  }

  @Test
  fun `snapshot builder handles overspending and empty state safely`() {
    val overspentData = sampleData(
      needsBalanceCents = 100_00L,
      wantsBalanceCents = 100_00L,
      wantsInflowCents = 600_00L, // keep = $120 -> monthly Wants budget = ($100 + $500) - $120 = $480
      transactions = listOf(
        Transaction(
          id = "tx_big_needs",
          type = TransactionType.EXPENSE,
          amountCents = 800_00L,
          accountId = "acc_needs",
          categoryId = "cat_needs_bills",
          timestampEpochMillis = epochAt(today),
        ),
        Transaction(
          id = "tx_big_wants",
          type = TransactionType.EXPENSE,
          amountCents = 500_00L,
          accountId = "acc_wants",
          categoryId = "cat_wants_online_shopping",
          timestampEpochMillis = epochAt(today),
        ),
      ),
      dmzItems = listOf(
        DmzItem(
          id = "dmz_1",
          type = DmzItemType.BILL,
          name = "Hydro",
          provider = "Hydro",
          accountId = "acc_needs",
          anchorDate = today.plusDays(2),
          nextDueDate = today.plusDays(2),
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 90_00L,
          currentDueAmountCents = 90_00L,
        ),
      ),
    )

    val model = AnalyticsWidgetSnapshotBuilder.build(overspentData, today, zoneUtc)
    // Hydro is a BILL (not BNPL), so DMZ BNPL share of Wants is 0%
    assertEquals(0, model.dmzCommittedSharePercent)
    assertEquals("0% of Wants", model.dmzShareText)
    assertEquals(AnalyticsRowTone.POSITIVE, model.dmzShareTone)
    assertEquals(0, model.dmzOverdueCount)
    assertEquals(AnalyticsRowTone.POSITIVE, model.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.POSITIVE, model.dmzBarTone)
    assertEquals("Today", model.recencyText)
    assertEquals(AnalyticsRowTone.NEUTRAL, model.recencyTone)
    // Wants spendable = $100 + $500 - $120 = $480; spent = $500 -> 104% burn (> 100%) -> DANGER
    assertEquals(104, model.spendPercent)
    assertEquals(-295_00L, model.projectedEomDeltaCents)
    assertEquals("104% w/ 11d left", model.paceComparisonText)
    assertEquals("-$295 EOM", model.eomDeltaText)
    assertEquals(AnalyticsRowTone.DANGER, model.paceTone)
    assertEquals(AnalyticsRowTone.DANGER, model.masterHealthTone)

    val unconfigured = sampleData(onboardingComplete = false)
    val unconfiguredModel = AnalyticsWidgetSnapshotBuilder.build(unconfigured, today, zoneUtc)
    assertFalse(unconfiguredModel.isConfigured)
    assertEquals("0% w/ 0d left", unconfiguredModel.paceComparisonText)
    assertEquals("0% of Wants", unconfiguredModel.dmzShareText)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.masterHealthTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.paceTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.dmzShareTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.dmzBarTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.tallyTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.recencyTone)
  }

  @Test
  fun `master health LED rolls up pace and dmz while excluding tally and top recency shifts`() {
    fun makeCleanData(
      wantsBalanceCents: Long = 540_00L,
      wantsSpentCents: Long = 60_00L, // monthly Wants budget = ($540 + $60) - $120 = $480 -> 60 / 480 = 13% vs 65%
      lastLogDaysAgo: Long? = 1L,
      dmzBnplDueCents: Long = 0L,
      dmzOverdue: Boolean = false,
      tallyLast7Cents: Long = 79_92L, // surging tally — must NOT affect Master Health LED
      tallyPrior7Cents: Long = 0L,
    ): BudgetData {
      val txs = if (lastLogDaysAgo != null) {
        listOf(
          Transaction(
            id = "tx_wants_clean",
            type = TransactionType.EXPENSE,
            amountCents = wantsSpentCents,
            accountId = "acc_wants",
            categoryId = "cat_wants_fast_food",
            timestampEpochMillis = epochAt(today.minusDays(lastLogDaysAgo)),
          ),
        )
      } else {
        emptyList()
      }
      val dmz = if (dmzBnplDueCents > 0L) {
        val dueDate = if (dmzOverdue) today.minusDays(1) else today.plusDays(5)
        listOf(
          DmzItem(
            id = "dmz_probe",
            type = DmzItemType.BNPL,
            name = "Installment",
            provider = "Affirm",
            accountId = "acc_wants",
            anchorDate = dueDate,
            nextDueDate = dueDate,
            intervalCount = 1,
            intervalUnit = DmzIntervalUnit.MONTHS,
            baseAmountCents = dmzBnplDueCents,
            currentDueAmountCents = dmzBnplDueCents,
            remainingCount = 2,
            remainingTotalCents = dmzBnplDueCents * 2L,
          ),
        )
      } else {
        emptyList()
      }
      val tallies = buildList {
        if (tallyLast7Cents > 0L) {
          add(TallyEntry("t_cur", "2026-12", tallyLast7Cents, epochAt(today.minusDays(1), 12)))
        }
        if (tallyPrior7Cents > 0L) {
          add(TallyEntry("t_prev", "2026-12", tallyPrior7Cents, epochAt(today.minusDays(9), 12)))
        }
      }
      return sampleData(
        wantsBalanceCents = wantsBalanceCents,
        wantsInflowCents = 600_00L,
        wantsKeepPercent = 20, // keep $120
        transactions = txs,
        dmzItems = dmz,
        tallyEntries = tallies,
      )
    }

    // 1. All clear with surging TALLY -> TALLY stays NEUTRAL, Master LED stays GREEN
    val allClear = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(), today, zoneUtc)
    assertEquals(AnalyticsRowTone.POSITIVE, allClear.paceTone)
    assertEquals(AnalyticsRowTone.POSITIVE, allClear.dmzShareTone)
    assertEquals(AnalyticsRowTone.POSITIVE, allClear.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.POSITIVE, allClear.dmzBarTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, allClear.tallyTone)
    assertEquals(AnalyticsRowTone.NEUTRAL, allClear.recencyTone)
    assertEquals(AnalyticsRowTone.POSITIVE, allClear.masterHealthTone)

    // 1b. Dropping TALLY and zero TALLY also never change Master LED
    val dropTally = AnalyticsWidgetSnapshotBuilder.build(
      makeCleanData(tallyLast7Cents = 10_00L, tallyPrior7Cents = 50_00L),
      today,
      zoneUtc,
    )
    assertEquals(AnalyticsRowTone.NEUTRAL, dropTally.tallyTone)
    assertEquals(AnalyticsRowTone.POSITIVE, dropTally.masterHealthTone)

    val zeroTally = AnalyticsWidgetSnapshotBuilder.build(
      makeCleanData(tallyLast7Cents = 0L, tallyPrior7Cents = 0L),
      today,
      zoneUtc,
    )
    assertEquals(AnalyticsRowTone.NEUTRAL, zeroTally.tallyTone)
    assertEquals(AnalyticsRowTone.POSITIVE, zeroTally.masterHealthTone)

    // 2. TOP recency never color-shifts: 3d ago, 4d ago, 10d ago, and No logs all stay NEUTRAL without shifting Master LED
    val fresh3d = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(lastLogDaysAgo = 3L), today, zoneUtc)
    assertEquals("3d ago", fresh3d.recencyText)
    assertEquals(AnalyticsRowTone.NEUTRAL, fresh3d.recencyTone)
    assertEquals(AnalyticsRowTone.POSITIVE, fresh3d.masterHealthTone)

    val stale4d = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(lastLogDaysAgo = 4L), today, zoneUtc)
    assertEquals("4d ago", stale4d.recencyText)
    assertEquals(AnalyticsRowTone.NEUTRAL, stale4d.recencyTone)
    assertEquals(AnalyticsRowTone.POSITIVE, stale4d.masterHealthTone)

    val stale10d = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(lastLogDaysAgo = 10L), today, zoneUtc)
    assertEquals("10d ago", stale10d.recencyText)
    assertEquals(AnalyticsRowTone.NEUTRAL, stale10d.recencyTone)
    assertEquals(AnalyticsRowTone.POSITIVE, stale10d.masterHealthTone)

    // 3. Configured with empty logs (No logs, PACE green, DMZ green) -> TOP NEUTRAL, Master LED stays GREEN
    val emptyLogs = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(lastLogDaysAgo = null), today, zoneUtc)
    assertEquals("No logs", emptyLogs.recencyText)
    assertEquals(AnalyticsRowTone.NEUTRAL, emptyLogs.recencyTone)
    assertEquals(AnalyticsRowTone.POSITIVE, emptyLogs.masterHealthTone)

    // 4. PACE delta buckets on day 20 (65% elapsed):
    // 65% vs 65% (delta = 0) -> GREEN; 66% vs 65% (delta = +1) -> AMBER + Master AMBER; 81% vs 65% (delta = +16) -> RED + Master RED
    val paceAtZeroDelta = AnalyticsWidgetSnapshotBuilder.build(
      makeCleanData(wantsBalanceCents = 288_00L, wantsSpentCents = 312_00L), // 312 / 480 = 65% vs 65%
      today,
      zoneUtc,
    )
    assertEquals(65, paceAtZeroDelta.spendPercent)
    assertEquals(AnalyticsRowTone.POSITIVE, paceAtZeroDelta.paceTone)
    assertEquals(AnalyticsRowTone.POSITIVE, paceAtZeroDelta.masterHealthTone)

    val paceAmber = AnalyticsWidgetSnapshotBuilder.build(
      makeCleanData(wantsBalanceCents = 283_00L, wantsSpentCents = 317_00L), // 317 / 480 = 66% vs 65%
      today,
      zoneUtc,
    )
    assertEquals(66, paceAmber.spendPercent)
    assertEquals(AnalyticsRowTone.WARNING, paceAmber.paceTone)
    assertEquals(AnalyticsRowTone.WARNING, paceAmber.masterHealthTone)

    // 5. DMZ Wants share thresholds (monthly Wants budget = $480):
    // 24% -> GREEN; 25% -> AMBER + Master AMBER; 74% -> AMBER; 75% -> RED bar/share + Master AMBER (0 late)
    val dmz24 = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(dmzBnplDueCents = 115_00L), today, zoneUtc) // 24%
    assertEquals(24, dmz24.dmzCommittedSharePercent)
    assertEquals(AnalyticsRowTone.POSITIVE, dmz24.dmzShareTone)
    assertEquals(AnalyticsRowTone.POSITIVE, dmz24.dmzBarTone)
    assertEquals(AnalyticsRowTone.POSITIVE, dmz24.masterHealthTone)

    val dmz25 = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(dmzBnplDueCents = 120_00L), today, zoneUtc) // 25%
    assertEquals(25, dmz25.dmzCommittedSharePercent)
    assertEquals(AnalyticsRowTone.WARNING, dmz25.dmzShareTone)
    assertEquals(AnalyticsRowTone.POSITIVE, dmz25.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.WARNING, dmz25.dmzBarTone)
    assertEquals(AnalyticsRowTone.WARNING, dmz25.masterHealthTone)

    val dmz74 = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(dmzBnplDueCents = 355_00L), today, zoneUtc) // 74%
    assertEquals(74, dmz74.dmzCommittedSharePercent)
    assertEquals(AnalyticsRowTone.WARNING, dmz74.dmzShareTone)
    assertEquals(AnalyticsRowTone.WARNING, dmz74.dmzBarTone)
    assertEquals(AnalyticsRowTone.WARNING, dmz74.masterHealthTone)

    val dmz75 = AnalyticsWidgetSnapshotBuilder.build(makeCleanData(dmzBnplDueCents = 360_00L), today, zoneUtc) // 75%
    assertEquals(75, dmz75.dmzCommittedSharePercent)
    assertEquals(AnalyticsRowTone.DANGER, dmz75.dmzShareTone)
    assertEquals(AnalyticsRowTone.POSITIVE, dmz75.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.DANGER, dmz75.dmzBarTone)
    assertEquals(AnalyticsRowTone.WARNING, dmz75.masterHealthTone)

    // 6. Red triggers: single overdue DMZ item OR PACE delta > 15 -> Master LED RED
    val singleOverdue = AnalyticsWidgetSnapshotBuilder.build(
      makeCleanData(dmzBnplDueCents = 20_00L, dmzOverdue = true),
      today,
      zoneUtc,
    )
    assertEquals(AnalyticsRowTone.POSITIVE, singleOverdue.dmzShareTone)
    assertEquals(AnalyticsRowTone.DANGER, singleOverdue.dmzOverdueTone)
    assertEquals(AnalyticsRowTone.DANGER, singleOverdue.dmzBarTone)
    assertEquals(AnalyticsRowTone.DANGER, singleOverdue.masterHealthTone)

    val overPace = AnalyticsWidgetSnapshotBuilder.build(
      makeCleanData(wantsBalanceCents = 211_00L, wantsSpentCents = 389_00L), // 389 / 480 = 81% vs 65% (delta = +16)
      today,
      zoneUtc,
    )
    assertEquals(81, overPace.spendPercent)
    assertEquals(AnalyticsRowTone.DANGER, overPace.paceTone)
    assertEquals(AnalyticsRowTone.DANGER, overPace.masterHealthTone)
  }

  @Test
  fun `semantic drawables and unified neutral white tokens map cleanly for all analytics rows`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val palette = WidgetTheme.resolve()

    val tones = listOf(
      AnalyticsRowTone.POSITIVE to Triple(
        R.drawable.widget_analytics_dot_green,
        R.drawable.widget_analytics_bar_green,
        R.drawable.widget_analytics_pill_green,
      ),
      AnalyticsRowTone.WARNING to Triple(
        R.drawable.widget_analytics_dot_amber,
        R.drawable.widget_analytics_bar_amber,
        R.drawable.widget_analytics_pill_amber,
      ),
      AnalyticsRowTone.DANGER to Triple(
        R.drawable.widget_analytics_dot_red,
        R.drawable.widget_analytics_bar_red,
        R.drawable.widget_analytics_pill_red,
      ),
      AnalyticsRowTone.STEEL to Triple(
        R.drawable.widget_analytics_dot_slate,
        R.drawable.widget_analytics_bar_steel,
        R.drawable.widget_analytics_pill_slate,
      ),
      AnalyticsRowTone.NEUTRAL to Triple(
        R.drawable.widget_analytics_dot_slate,
        R.drawable.widget_analytics_bar_slate,
        R.drawable.widget_analytics_pill_slate,
      ),
    )

    for ((tone, expected) in tones) {
      val (expectedDot, expectedBar, expectedPill) = expected
      assertEquals(expectedDot, CadenceAnalyticsWidget.resolveDotDrawable(tone))
      assertEquals(expectedBar, CadenceAnalyticsWidget.resolveBarDrawable(tone))
      assertEquals(expectedPill, CadenceAnalyticsWidget.resolvePillDrawable(tone))
      assertNotNull(context.getDrawable(expectedDot))
      assertNotNull(context.getDrawable(expectedBar))
      assertNotNull(context.getDrawable(expectedPill))
    }

    // PACE semantic bucket text colors match emerald / amber / red tokens uniformly
    assertEquals(
      palette.emerald.getColor(context),
      CadenceAnalyticsWidget.resolveToneTextColor(AnalyticsRowTone.POSITIVE, palette).getColor(context),
    )
    assertEquals(
      palette.statusAmber.getColor(context),
      CadenceAnalyticsWidget.resolveToneTextColor(AnalyticsRowTone.WARNING, palette).getColor(context),
    )
    assertEquals(
      palette.undoText.getColor(context),
      CadenceAnalyticsWidget.resolveToneTextColor(AnalyticsRowTone.DANGER, palette).getColor(context),
    )

    // Unified neutral white token: TALLY row text stays on NeutralWhiteColor (never blue)
    assertEquals(
      palette.textPrimary.getColor(context),
      CadenceAnalyticsWidget.NeutralWhiteColor.getColor(context),
    )
    assertEquals(
      CadenceAnalyticsWidget.NeutralWhiteColor.getColor(context),
      CadenceAnalyticsWidget.resolveTallyPrimaryColor(AnalyticsRowTone.STEEL, palette).getColor(context),
    )
    assertEquals(
      CadenceAnalyticsWidget.NeutralWhiteColor.getColor(context),
      CadenceAnalyticsWidget.resolveTallyPrimaryColor(AnalyticsRowTone.NEUTRAL, palette).getColor(context),
    )
    assertEquals(
      CadenceAnalyticsWidget.NeutralWhiteColor.getColor(context),
      CadenceAnalyticsWidget.resolveToneTextColor(AnalyticsRowTone.NEUTRAL, palette).getColor(context),
    )
  }

  @Test
  fun `tally left cluster formats balanced middot spacing with 0 1 and 28 logs and 3-digit-with-cents sums`() {
    // Direct formatter checks: exact single space on both sides of middot
    assertEquals("0 logs", AnalyticsWidgetSnapshotBuilder.formatTallyLogCount(-2))
    assertEquals("0 logs", AnalyticsWidgetSnapshotBuilder.formatTallyLogCount(0))
    assertEquals("1 log", AnalyticsWidgetSnapshotBuilder.formatTallyLogCount(1))
    assertEquals("28 logs", AnalyticsWidgetSnapshotBuilder.formatTallyLogCount(28))
    assertEquals("$0 · 0 logs", AnalyticsWidgetSnapshotBuilder.formatTallySummary(0L, 0))
    assertEquals("$25 · 1 log", AnalyticsWidgetSnapshotBuilder.formatTallySummary(25_00L, 1))
    assertEquals("$79.92 · 2 logs", AnalyticsWidgetSnapshotBuilder.formatTallySummary(79_92L, 2))
    assertEquals("$642.85 · 28 logs", AnalyticsWidgetSnapshotBuilder.formatTallySummary(642_85L, 28))
    assertEquals("$1,250 · 12 logs", AnalyticsWidgetSnapshotBuilder.formatTallySummary(1_250_00L, 12))

    // 1. Strict YearMonth.from(today) filtering: prior-month, future-month, and <= 0 entries excluded from left cluster
    val jan2 = LocalDate.of(2027, 1, 2)
    val priorOnlyEntries = listOf(
      TallyEntry("t_dec_30", "2026-12", 250_00L, epochAt(LocalDate.of(2026, 12, 30), 14)),
      TallyEntry("t_dec_31", "2026-12", 80_00L, epochAt(LocalDate.of(2026, 12, 31), 19)),
      TallyEntry("t_jan_zero", "2027-01", 0L, epochAt(LocalDate.of(2027, 1, 1), 10)),
      TallyEntry("t_jan_neg", "2027-01", -15_00L, epochAt(LocalDate.of(2027, 1, 2), 10)),
      TallyEntry("t_feb_future", "2027-02", 99_99L, epochAt(LocalDate.of(2027, 2, 1), 10)),
    )
    val janZeroModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(tallyEntries = priorOnlyEntries)
        .let { d -> d.copy(settings = d.settings.copy(activeMonthKey = "2027-01")) },
      jan2,
      zoneUtc,
    )
    assertEquals(0L, janZeroModel.tallyCurrentMonthCents)
    assertEquals(0, janZeroModel.tallyCurrentMonthLogCount)
    assertEquals("$0", janZeroModel.tallyCurrentMonthText)
    assertEquals("0 logs", janZeroModel.tallyLogCountText)
    assertEquals("$0 · 0 logs", janZeroModel.tallySummaryText)
    assertEquals(AnalyticsRowTone.NEUTRAL, janZeroModel.tallyTone)

    // 2. Single positive current-month entry -> singular "1 log" (with exact cents when non-zero)
    val singleEntryModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = priorOnlyEntries + TallyEntry(
          id = "t_jan_single",
          yearMonth = "2027-01",
          amountCents = 18_75L,
          timestampEpochMillis = epochAt(jan2, 11),
        ),
      ).let { d -> d.copy(settings = d.settings.copy(activeMonthKey = "2027-01")) },
      jan2,
      zoneUtc,
    )
    assertEquals(18_75L, singleEntryModel.tallyCurrentMonthCents)
    assertEquals(1, singleEntryModel.tallyCurrentMonthLogCount)
    assertEquals("$18.75 · 1 log", singleEntryModel.tallySummaryText)

    // 3. Realistic 3-digit-with-cents sum ($642.85) across 28 positive current-month entries
    val dec20 = LocalDate.of(2026, 12, 20)
    val decCurrentEntries = (1..27).map { index ->
      TallyEntry(
        id = "t_dec_$index",
        yearMonth = "2026-12",
        amountCents = 22_95L,
        timestampEpochMillis = epochAt(LocalDate.of(2026, 12, ((index - 1) % 20) + 1), 10),
      )
    } + TallyEntry(
      id = "t_dec_28",
      yearMonth = "2026-12",
      amountCents = 23_20L,
      timestampEpochMillis = epochAt(dec20, 18),
    )
    val ignoredEntries = listOf(
      TallyEntry("t_dec_zero", "2026-12", 0L, epochAt(LocalDate.of(2026, 12, 10), 9)),
      TallyEntry("t_dec_neg", "2026-12", -5_00L, epochAt(LocalDate.of(2026, 12, 11), 9)),
      TallyEntry("t_nov_prior", "2026-11", 580_40L, epochAt(LocalDate.of(2026, 11, 28), 15)),
      TallyEntry("t_jan_future", "2027-01", 199_99L, epochAt(LocalDate.of(2027, 1, 1), 10)),
    )
    val realisticModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(tallyEntries = decCurrentEntries + ignoredEntries),
      dec20,
      zoneUtc,
    )
    assertEquals(642_85L, realisticModel.tallyCurrentMonthCents)
    assertEquals(28, realisticModel.tallyCurrentMonthLogCount)
    assertEquals("$642.85", realisticModel.tallyCurrentMonthText)
    assertEquals("28 logs", realisticModel.tallyLogCountText)
    assertEquals("$642.85 · 28 logs", realisticModel.tallySummaryText)
    assertEquals(AnalyticsRowTone.NEUTRAL, realisticModel.tallyTone)

    // 4. Unconfigured widget keeps "$0 · 0 logs" and empty trajectory on neutral white
    val unconfiguredModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(onboardingComplete = false),
      dec20,
      zoneUtc,
    )
    assertEquals("$0 · 0 logs", unconfiguredModel.tallySummaryText)
    assertEquals("", unconfiguredModel.tallyTrajectoryText)
    assertEquals(AnalyticsRowTone.NEUTRAL, unconfiguredModel.tallyTone)
  }

  @Test
  fun `tally recency weighted 6-month baseline ignores zero months and caps at 6 most recent completed months`() {
    // Direct linear weight check: empty -> 0, single -> exact, 6 chronological months -> weights 1..6 (sum = 21)
    assertEquals(0L, AnalyticsWidgetSnapshotBuilder.calculateLinearRecencyWeightedAverageCents(emptyList()))
    assertEquals(540_00L, AnalyticsWidgetSnapshotBuilder.calculateLinearRecencyWeightedAverageCents(listOf(540_00L)))
    assertEquals(
      433_33L, // (1*100 + 2*200 + 3*300 + 4*400 + 5*500 + 6*600) / 21 = 9100 / 21 = 433.3333 -> 43333c
      AnalyticsWidgetSnapshotBuilder.calculateLinearRecencyWeightedAverageCents(
        listOf(100_00L, 200_00L, 300_00L, 400_00L, 500_00L, 600_00L),
      ),
    )

    // End-to-end history with 7 non-zero completed months, 2 zero/empty months interspersed, plus current & future months
    val currentYm = YearMonth.of(2026, 12)
    val historyEntries = listOf(
      // 7th non-zero completed month back — MUST be dropped by 6-month cap
      TallyEntry("m_mar", "2026-03", 9_999_00L, epochAt(LocalDate.of(2026, 3, 15))),
      // 6 most recent non-zero completed months (chronological weights 1..6):
      TallyEntry("m_apr", "2026-04", 100_00L, epochAt(LocalDate.of(2026, 4, 15))), // weight 1
      TallyEntry("m_may", "2026-05", 200_00L, epochAt(LocalDate.of(2026, 5, 15))), // weight 2
      // Zero/negative-only completed month — MUST be ignored
      TallyEntry("m_jun_zero", "2026-06", 0L, epochAt(LocalDate.of(2026, 6, 10))),
      TallyEntry("m_jun_neg", "2026-06", -50_00L, epochAt(LocalDate.of(2026, 6, 12))),
      TallyEntry("m_jul_a", "2026-07", 120_00L, epochAt(LocalDate.of(2026, 7, 5))),
      TallyEntry("m_jul_b", "2026-07", 180_00L, epochAt(LocalDate.of(2026, 7, 20))), // $300, weight 3
      // 2026-08 absent completely ($0 month) — MUST be ignored
      TallyEntry("m_sep", "2026-09", 400_00L, epochAt(LocalDate.of(2026, 9, 18))), // weight 4
      TallyEntry("m_oct", "2026-10", 500_00L, epochAt(LocalDate.of(2026, 10, 18))), // weight 5
      TallyEntry("m_nov", "2026-11", 600_00L, epochAt(LocalDate.of(2026, 11, 18))), // weight 6
      // Current month & future month — MUST be excluded from completed prior baseline
      TallyEntry("m_dec_cur", "2026-12", 850_00L, epochAt(LocalDate.of(2026, 12, 10))),
      TallyEntry("m_jan_fut", "2027-01", 950_00L, epochAt(LocalDate.of(2027, 1, 2))),
    )

    val baselineCents = AnalyticsWidgetSnapshotBuilder.calculateTallyRecencyBaselineCents(
      entries = historyEntries,
      currentYearMonth = currentYm,
    )
    assertEquals(433_33L, baselineCents)

    // Fewer than 6 non-zero completed months uses weights 1..k (k = 3 -> weights 1, 2, 3, sum = 6)
    val threeMonthEntries = listOf(
      TallyEntry("t_sep", "2026-09", 300_00L, epochAt(LocalDate.of(2026, 9, 10))), // weight 1
      TallyEntry("t_oct", "2026-10", 400_00L, epochAt(LocalDate.of(2026, 10, 10))), // weight 2
      TallyEntry("t_nov", "2026-11", 500_00L, epochAt(LocalDate.of(2026, 11, 10))), // weight 3
    )
    assertEquals(
      433_33L, // (1*30000 + 2*40000 + 3*50000) / 6 = 260000 / 6 = 43333.33 -> 43333c
      AnalyticsWidgetSnapshotBuilder.calculateTallyRecencyBaselineCents(threeMonthEntries, currentYm),
    )
  }

  @Test
  fun `tally shrinkage trajectory handles Day 1 zero vs early windfall mid-month comma grouping and final-day avg switch`() {
    val priorMonth600 = listOf(
      TallyEntry("p_nov", "2026-11", 600_00L, epochAt(LocalDate.of(2026, 11, 15))),
    )

    // 1. Day 1 with $0 earned (31-day month): 0 + round(60000 * 30 / 31) = 58065c -> $581 EOM
    val dec1 = LocalDate.of(2026, 12, 1)
    val day1ZeroModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(tallyEntries = priorMonth600),
      dec1,
      zoneUtc,
    )
    assertEquals(600_00L, day1ZeroModel.tallyBaselineCents)
    assertEquals("$0 · 0 logs", day1ZeroModel.tallySummaryText)
    assertEquals("$581 EOM", day1ZeroModel.tallyTrajectoryText)

    // 2. Day 1 with early windfall ($200): shrinkage anchors remaining 30/31 days to baseline (20000 + 58065 = 78065c -> $781 EOM)
    val day1WindfallModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = priorMonth600 + TallyEntry("d1_windfall", "2026-12", 200_00L, epochAt(dec1, 9)),
      ),
      dec1,
      zoneUtc,
    )
    assertEquals("$200 · 1 log", day1WindfallModel.tallySummaryText)
    assertEquals("$781 EOM", day1WindfallModel.tallyTrajectoryText)

    // 3. Mid-month (Dec 15, day 15/31): $288.40 + round(60000 * 16 / 31) = 28840 + 30968 = 59808c -> $598 EOM
    val dec15 = LocalDate.of(2026, 12, 15)
    val midMonthModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = priorMonth600 + listOf(
          TallyEntry("d15_1", "2026-12", 188_40L, epochAt(LocalDate.of(2026, 12, 5))),
          TallyEntry("d15_2", "2026-12", 100_00L, epochAt(dec15)),
        ),
      ),
      dec15,
      zoneUtc,
    )
    assertEquals("$288.40 · 2 logs", midMonthModel.tallySummaryText)
    assertEquals("$598 EOM", midMonthModel.tallyTrajectoryText)

    // 4. Comma grouping when shrinkage projection >= $1,000 ($650 + round(120000 * 16 / 31) = 126935c -> $1,269 EOM)
    val highBaselineModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = listOf(
          TallyEntry("p_nov_high", "2026-11", 1_200_00L, epochAt(LocalDate.of(2026, 11, 20))),
          TallyEntry("d15_high", "2026-12", 650_00L, epochAt(dec15)),
        ),
      ),
      dec15,
      zoneUtc,
    )
    assertEquals("$650 · 1 log", highBaselineModel.tallySummaryText)
    assertEquals("$1,269 EOM", highBaselineModel.tallyTrajectoryText)

    // 5. Final day of month (Dec 31, dayOfMonth == daysInMonth): switches to "$X avg" using baselineCents
    val dec31 = LocalDate.of(2026, 12, 31)
    val finalDayModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = listOf(
          TallyEntry("p_nov_540", "2026-11", 540_00L, epochAt(LocalDate.of(2026, 11, 18))),
          TallyEntry("d31_cur", "2026-12", 612_50L, epochAt(dec31)),
        ),
      ),
      dec31,
      zoneUtc,
    )
    assertEquals("$612.50 · 1 log", finalDayModel.tallySummaryText)
    assertEquals("$540 avg", finalDayModel.tallyTrajectoryText)

    // Final day comma grouping & rounding on baseline >= $1,000 (1_240_60L -> $1,241 avg)
    assertEquals(
      "$1,241 avg",
      AnalyticsWidgetSnapshotBuilder.formatTallyTrajectory(
        currentMonthCents = 900_00L,
        currentMonthLogCount = 10,
        baselineCents = 1_240_60L,
        dayOfMonth = 31,
        daysInMonth = 31,
      ),
    )
  }

  @Test
  fun `tally cold start branches handle zero logs early days 1-4 linear run rate days 5 to end-1 and final day per-log`() {
    // Only zero/negative prior-month entries -> baselineCents stays 0L (true cold start)
    val zeroPriorEntries = listOf(
      TallyEntry("p_nov_zero", "2026-11", 0L, epochAt(LocalDate.of(2026, 11, 10))),
      TallyEntry("p_nov_neg", "2026-11", -25_00L, epochAt(LocalDate.of(2026, 11, 12))),
    )

    // 1. 0 logs -> empty right string "" on early, mid, and final day
    for (day in listOf(1, 15, 31)) {
      val date = LocalDate.of(2026, 12, day)
      val zeroLogsModel = AnalyticsWidgetSnapshotBuilder.build(
        sampleData(tallyEntries = zeroPriorEntries),
        date,
        zoneUtc,
      )
      assertEquals(0L, zeroLogsModel.tallyBaselineCents)
      assertEquals("$0 · 0 logs", zeroLogsModel.tallySummaryText)
      assertEquals("", zeroLogsModel.tallyTrajectoryText)
    }

    // 2. Days 1–4 with logs -> "$X/log" (whole dollars when >= $10, exact cents when < $10 and non-whole, whole when < $10 and .00)
    val dec1 = LocalDate.of(2026, 12, 1)
    val dec4 = LocalDate.of(2026, 12, 4)

    // Day 1: $45.60 / 2 logs = $22.80 -> >= $10 rounded to whole dollars -> "$23/log"
    val day1OverTenModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = zeroPriorEntries + listOf(
          TallyEntry("d1_a", "2026-12", 25_60L, epochAt(dec1, 9)),
          TallyEntry("d1_b", "2026-12", 20_00L, epochAt(dec1, 15)),
        ),
      ),
      dec1,
      zoneUtc,
    )
    assertEquals("$45.60 · 2 logs", day1OverTenModel.tallySummaryText)
    assertEquals("$23/log", day1OverTenModel.tallyTrajectoryText)

    // Day 4: $17.50 / 2 logs = $8.75 -> < $10 non-whole preserves exact cents -> "$8.75/log"
    val day4SubTenCentsModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = listOf(
          TallyEntry("d4_a", "2026-12", 9_00L, epochAt(LocalDate.of(2026, 12, 2))),
          TallyEntry("d4_b", "2026-12", 8_50L, epochAt(dec4)),
        ),
      ),
      dec4,
      zoneUtc,
    )
    assertEquals("$17.50 · 2 logs", day4SubTenCentsModel.tallySummaryText)
    assertEquals("$8.75/log", day4SubTenCentsModel.tallyTrajectoryText)

    // Day 4: $16.00 / 2 logs = $8.00 -> < $10 whole dollars -> "$8/log"
    assertEquals(
      "$8/log",
      AnalyticsWidgetSnapshotBuilder.formatTallyTrajectory(
        currentMonthCents = 16_00L,
        currentMonthLogCount = 2,
        baselineCents = 0L,
        dayOfMonth = 4,
        daysInMonth = 31,
      ),
    )

    // 3. Days 5 .. (daysInMonth - 1) -> elapsed linear run-rate "$X EOM"
    val dec5 = LocalDate.of(2026, 12, 5)
    val day5Model = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = listOf(
          TallyEntry("d5_1", "2026-12", 100_00L, epochAt(dec5)),
        ),
      ),
      dec5,
      zoneUtc,
    )
    // round(10000 * (31.0 / 5.0)) = 62000c -> $620 EOM
    assertEquals("$100 · 1 log", day5Model.tallySummaryText)
    assertEquals("$620 EOM", day5Model.tallyTrajectoryText)

    // Day 30 (daysInMonth - 1) with >= $1,000 comma grouping: round(98000 * (31.0 / 30.0)) = 101267c -> $1,013 EOM
    val dec30 = LocalDate.of(2026, 12, 30)
    val day30Model = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(
        tallyEntries = listOf(
          TallyEntry("d30_1", "2026-12", 980_00L, epochAt(dec30)),
        ),
      ),
      dec30,
      zoneUtc,
    )
    assertEquals("$980 · 1 log", day30Model.tallySummaryText)
    assertEquals("$1,013 EOM", day30Model.tallyTrajectoryText)

    // 4. Final day (dayOfMonth == daysInMonth) with cold start -> "$X/log"
    val dec31 = LocalDate.of(2026, 12, 31)
    val finalDayColdStartEntries = (1..27).map { index ->
      TallyEntry("d31_$index", "2026-12", 22_95L, epochAt(LocalDate.of(2026, 12, ((index - 1) % 28) + 1)))
    } + TallyEntry("d31_28", "2026-12", 23_20L, epochAt(dec31))
    val finalDayColdStartModel = AnalyticsWidgetSnapshotBuilder.build(
      sampleData(tallyEntries = finalDayColdStartEntries),
      dec31,
      zoneUtc,
    )
    // 64285 / 28 = 2295.89 -> 2296c -> >= $10 rounded whole dollar -> "$23/log"
    assertEquals("$642.85 · 28 logs", finalDayColdStartModel.tallySummaryText)
    assertEquals("$23/log", finalDayColdStartModel.tallyTrajectoryText)

    // Final day cold start with < $10/log non-whole -> exact cents ("$6.50/log")
    assertEquals(
      "$6.50/log",
      AnalyticsWidgetSnapshotBuilder.formatTallyTrajectory(
        currentMonthCents = 19_50L,
        currentMonthLogCount = 3,
        baselineCents = 0L,
        dayOfMonth = 31,
        daysInMonth = 31,
      ),
    )
  }

  @Test
  fun `snapshot cache avoids recomputing until disk timestamp or calendar day changes`() {
    AnalyticsWidgetSnapshotCache.clearForTesting()
    val storageDir = File("/tmp/cadence_analytics_cache_test")
    val loadCalls = AtomicInteger(0)
    val baseData = sampleData()

    val first = AnalyticsWidgetSnapshotCache.getOrCompute(
      storageDir = storageDir,
      diskVersionMillis = 1000L,
      today = today,
      zoneId = zoneUtc,
    ) {
      loadCalls.incrementAndGet()
      baseData
    }
    val second = AnalyticsWidgetSnapshotCache.getOrCompute(
      storageDir = storageDir,
      diskVersionMillis = 1000L,
      today = today,
      zoneId = zoneUtc,
    ) {
      loadCalls.incrementAndGet()
      baseData
    }

    assertEquals(1, loadCalls.get())
    assertEquals(first, second)

    // Data mutation (disk timestamp changes) triggers recompute
    AnalyticsWidgetSnapshotCache.getOrCompute(
      storageDir = storageDir,
      diskVersionMillis = 2000L,
      today = today,
      zoneId = zoneUtc,
    ) {
      loadCalls.incrementAndGet()
      baseData
    }
    assertEquals(2, loadCalls.get())

    // Day rollover (today changes) triggers recompute
    AnalyticsWidgetSnapshotCache.getOrCompute(
      storageDir = storageDir,
      diskVersionMillis = 2000L,
      today = today.plusDays(1),
      zoneId = zoneUtc,
    ) {
      loadCalls.incrementAndGet()
      baseData
    }
    assertEquals(3, loadCalls.get())
  }

  @Test
  fun `analytics provider binds widget preview layout inflates and OpenHistory routes to default History`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertTrue(CadenceAnalyticsWidgetProvider().glanceAppWidget is CadenceAnalyticsWidget)

    val preview = LayoutInflater.from(context).inflate(
      R.layout.widget_cadence_analytics,
      FrameLayout(context),
      false,
    ) as ViewGroup
    assertNotNull(preview)

    // Verify Glance cluster gap guardrail and XML preview TALLY two-zone layout (no prior-month pill, >= 8dp gap, unclipped right readout)
    assertTrue(CadenceAnalyticsWidget.TALLY_CLUSTER_GAP in 8.dp..12.dp)
    val tallyRow = preview.getChildAt(6) as LinearLayout
    assertEquals(3, tallyRow.childCount)
    val leadingSummaryView = tallyRow.getChildAt(1) as TextView
    assertEquals("$642.85 · 28 logs", leadingSummaryView.text.toString())
    assertEquals(1, leadingSummaryView.maxLines)
    assertEquals(TextUtils.TruncateAt.END, leadingSummaryView.ellipsize)
    val leadingParams = leadingSummaryView.layoutParams as LinearLayout.LayoutParams
    assertEquals(0, leadingParams.width)
    assertEquals(1f, leadingParams.weight, 0.001f)
    val trailingTrajectoryView = tallyRow.getChildAt(2) as TextView
    assertEquals("$598 EOM", trailingTrajectoryView.text.toString())
    assertEquals(1, trailingTrajectoryView.maxLines)
    assertNull(trailingTrajectoryView.ellipsize)
    val trailingParams = trailingTrajectoryView.layoutParams as LinearLayout.LayoutParams
    val gapDp = trailingParams.marginStart / context.resources.displayMetrics.density
    assertTrue("Expected TALLY gap in 8dp..12dp, was ${gapDp}dp", gapDp in 8f..12f)

    val intent = WidgetLaunchContract.createLaunchIntent(context, WidgetLaunchAction.OpenHistory)
    assertEquals(WidgetLaunchAction.OpenHistory, WidgetLaunchContract.parseLaunchAction(intent))
    WidgetLaunchContract.clearLaunchExtras(intent)
    assertNull(WidgetLaunchContract.parseLaunchAction(intent))

    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app.applicationContext)
    runBlocking { repo.save(sampleData()) }

    val vm = BudgetViewModel(app)
    repeat(20) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (vm.uiState.value is BudgetUiState.Main) return@repeat
      Thread.sleep(15)
    }
    assertTrue(vm.uiState.value is BudgetUiState.Main)

    // Switch to Charts + apply a search filter + open Settings, then tap Analytics widget
    vm.setHistoryViewMode(HistoryViewMode.CHARTS)
    vm.updateHistorySearch("coffee")
    vm.openSettings()

    vm.handleWidgetLaunchAction(WidgetLaunchAction.OpenHistory)
    val main = vm.uiState.value as BudgetUiState.Main
    assertEquals(MainTab.HISTORY, main.selectedTab)
    assertFalse(main.isSettingsOpen)
    assertNull(main.editingTransaction)
    assertEquals(HistoryViewMode.LIST, main.historyViewMode)
    assertEquals(HistoryFilterState(), main.historyFilter)
  }
}
