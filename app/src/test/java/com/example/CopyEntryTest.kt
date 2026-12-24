package com.example

import com.example.domain.BudgetEntryRules
import com.example.domain.BudgetMathCalculator
import com.example.domain.EntryWarning
import com.example.domain.HistoryEngine
import com.example.domain.SaveTransactionResult
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CopyEntryTest {

  private val utc = ZoneOffset.UTC
  private val today = LocalDate.of(2026, 12, 20)

  private fun epochAt(date: LocalDate): Long =
    date.atTime(12, 0).toInstant(utc).toEpochMilli()

  private fun sampleData(
    activeMonthKey: String = "2026-12",
    wantsKeepPercent: Int = 20,
    needsBalanceCents: Long = 100_000L,
    needsInflowCents: Long = 120_000L,
    wantsBalanceCents: Long = 50_000L,
    wantsInflowCents: Long = 100_000L,
    transactions: List<Transaction> = emptyList(),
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
      onboardingComplete = true,
      activeMonthKey = activeMonthKey,
      wantsKeepPercent = wantsKeepPercent,
    ),
  )

  @Test
  fun copyExpense_createsDistinctIdLeavesOriginalIntactDefaultsDateToTodayAndUpdatesBalance() {
    val pastDate = LocalDate.of(2026, 11, 14)
    val original = Transaction(
      id = "orig_exp_1",
      type = TransactionType.EXPENSE,
      amountCents = 4_550L,
      accountId = "acc_needs",
      toAccountId = null,
      categoryId = "cat_needs_groceries",
      timestampEpochMillis = epochAt(pastDate),
      note = "No Frills",
    )
    val data = sampleData(needsBalanceCents = 100_000L, transactions = listOf(original))

    val copyTimestamp = BudgetEntryRules.timestampForDate(
      selectedDate = today,
      today = today,
      zoneId = utc,
      nowMillis = epochAt(today),
    )
    val result = BudgetEntryRules.applyTransaction(
      data = data,
      type = original.type,
      amountCents = original.amountCents,
      accountId = original.accountId,
      toAccountId = original.toAccountId,
      categoryId = original.categoryId,
      timestampEpochMillis = copyTimestamp,
      note = original.note,
      today = today,
      zoneId = utc,
    )

    assertTrue(result is SaveTransactionResult.Success)
    val updated = (result as SaveTransactionResult.Success).updatedData
    assertEquals(2, updated.transactions.size)

    val retainedOriginal = updated.transactions.first { it.id == original.id }
    assertEquals(original, retainedOriginal)

    val copied = updated.transactions.first { it.id != original.id }
    assertNotEquals(original.id, copied.id)
    assertEquals(original.type, copied.type)
    assertEquals(original.amountCents, copied.amountCents)
    assertEquals(original.accountId, copied.accountId)
    assertEquals(original.categoryId, copied.categoryId)
    assertEquals(original.note, copied.note)
    assertEquals(today, HistoryEngine.localDateOf(copied.timestampEpochMillis, utc))

    val needsAfter = updated.accounts.first { it.id == "acc_needs" }
    assertEquals(95_450L, needsAfter.currentBalanceCents)
  }

  @Test
  fun copyIncome_inActiveMonthUpdatesBothBalanceAndInflow_priorMonthUpdatesOnlyBalance() {
    val priorDate = LocalDate.of(2026, 11, 25)
    val original = Transaction(
      id = "orig_inc_1",
      type = TransactionType.INCOME,
      amountCents = 25_000L,
      accountId = "acc_needs",
      toAccountId = null,
      categoryId = "cat_income",
      timestampEpochMillis = epochAt(priorDate),
      note = "Paycheck",
    )
    val base = sampleData(
      activeMonthKey = "2026-12",
      needsBalanceCents = 100_000L,
      needsInflowCents = 120_000L,
      transactions = listOf(original),
    )

    // Copy dated in active month (Today = 2026-12-20)
    val activeMonthResult = BudgetEntryRules.applyTransaction(
      data = base,
      type = original.type,
      amountCents = original.amountCents,
      accountId = original.accountId,
      toAccountId = null,
      categoryId = original.categoryId,
      timestampEpochMillis = epochAt(today),
      note = original.note,
      today = today,
      zoneId = utc,
    )
    assertTrue(activeMonthResult is SaveTransactionResult.Success)
    val needsActive = (activeMonthResult as SaveTransactionResult.Success)
      .updatedData.accounts.first { it.id == "acc_needs" }
    assertEquals(125_000L, needsActive.currentBalanceCents)
    assertEquals(145_000L, needsActive.monthInflowCents)

    // Copy backdated to prior month (2026-11-25)
    val priorMonthResult = BudgetEntryRules.applyTransaction(
      data = base,
      type = original.type,
      amountCents = original.amountCents,
      accountId = original.accountId,
      toAccountId = null,
      categoryId = original.categoryId,
      timestampEpochMillis = epochAt(priorDate),
      note = original.note,
      today = today,
      zoneId = utc,
    )
    assertTrue(priorMonthResult is SaveTransactionResult.Success)
    val needsPrior = (priorMonthResult as SaveTransactionResult.Success)
      .updatedData.accounts.first { it.id == "acc_needs" }
    assertEquals(125_000L, needsPrior.currentBalanceCents)
    assertEquals(120_000L, needsPrior.monthInflowCents)
  }

  @Test
  fun copyTransfer_movesBalancesWithoutChangingSpendingTotalsInflowOrNeedsPercentUsed() {
    val original = Transaction(
      id = "orig_tr_1",
      type = TransactionType.TRANSFER,
      amountCents = 15_000L,
      accountId = "acc_needs",
      toAccountId = "acc_wants",
      categoryId = null,
      timestampEpochMillis = epochAt(LocalDate.of(2026, 12, 2)),
      note = "Move to Wants",
    )
    val base = sampleData(
      needsBalanceCents = 100_000L,
      needsInflowCents = 120_000L,
      wantsBalanceCents = 50_000L,
      wantsInflowCents = 100_000L,
      transactions = listOf(original),
    )

    val beforeNeedsSummary = BudgetMathCalculator.calculateNeedsSummary(
      account = base.accounts.first { it.id == "acc_needs" },
      transactions = base.transactions,
      activeMonthKey = base.settings.activeMonthKey,
      zoneId = utc,
    )

    val result = BudgetEntryRules.applyTransaction(
      data = base,
      type = original.type,
      amountCents = original.amountCents,
      accountId = original.accountId,
      toAccountId = original.toAccountId,
      categoryId = null,
      timestampEpochMillis = epochAt(today),
      note = original.note,
      today = today,
      zoneId = utc,
    )

    assertTrue(result is SaveTransactionResult.Success)
    val success = result as SaveTransactionResult.Success
    assertEquals(EntryWarning.None, success.warning)

    val needsAfter = success.updatedData.accounts.first { it.id == "acc_needs" }
    val wantsAfter = success.updatedData.accounts.first { it.id == "acc_wants" }
    assertEquals(85_000L, needsAfter.currentBalanceCents)
    assertEquals(65_000L, wantsAfter.currentBalanceCents)
    assertEquals(120_000L, needsAfter.monthInflowCents)
    assertEquals(100_000L, wantsAfter.monthInflowCents)

    val afterNeedsSummary = BudgetMathCalculator.calculateNeedsSummary(
      account = needsAfter,
      transactions = success.updatedData.transactions,
      activeMonthKey = success.updatedData.settings.activeMonthKey,
      zoneId = utc,
    )
    assertEquals(beforeNeedsSummary.usedPercent, afterNeedsSummary.usedPercent)
    assertEquals(beforeNeedsSummary.needsExpensesThisMonthCents, afterNeedsSummary.needsExpensesThisMonthCents)
    assertEquals(0L, afterNeedsSummary.needsExpensesThisMonthCents)
  }

  @Test
  fun copyOutgoing_blockedByHardFloorWhenInsufficientFunds() {
    val base = sampleData(
      needsBalanceCents = 2_000L,
      wantsBalanceCents = 50_000L,
    )

    // Blocked Expense
    val expenseResult = BudgetEntryRules.applyTransaction(
      data = base,
      type = TransactionType.EXPENSE,
      amountCents = 2_500L,
      accountId = "acc_needs",
      toAccountId = null,
      categoryId = "cat_needs",
      timestampEpochMillis = epochAt(today),
      note = "Too big",
      today = today,
      zoneId = utc,
    )
    assertTrue(expenseResult is SaveTransactionResult.OverdraftBlocked)
    val expBlocked = expenseResult as SaveTransactionResult.OverdraftBlocked
    assertEquals("Needs", expBlocked.accountName)
    assertEquals(2_000L, expBlocked.availableBalanceCents)
    assertEquals(2_500L, expBlocked.attemptedAmountCents)

    // Blocked Transfer
    val transferResult = BudgetEntryRules.applyTransaction(
      data = base,
      type = TransactionType.TRANSFER,
      amountCents = 3_000L,
      accountId = "acc_needs",
      toAccountId = "acc_wants",
      categoryId = null,
      timestampEpochMillis = epochAt(today),
      note = "Too big transfer",
      today = today,
      zoneId = utc,
    )
    assertTrue(transferResult is SaveTransactionResult.OverdraftBlocked)
    val trBlocked = transferResult as SaveTransactionResult.OverdraftBlocked
    assertEquals("Needs", trBlocked.accountName)
    assertEquals(2_000L, trBlocked.availableBalanceCents)
    assertEquals(3_000L, trBlocked.attemptedAmountCents)
  }

  @Test
  fun copyWantsExpense_dippingBelowKeepTargetSavesAndReportsRedDipAmount() {
    // Keep target = 20% of $1,000.00 inflow = $200.00 (20_000 cents).
    // Current balance = $250.00 (25_000 cents).
    // Copying a $90.00 expense drops balance to $160.00 -> dipped $40.00 (4_000 cents) below keep target.
    val base = sampleData(
      wantsKeepPercent = 20,
      wantsInflowCents = 100_000L,
      wantsBalanceCents = 25_000L,
    )

    val result = BudgetEntryRules.applyTransaction(
      data = base,
      type = TransactionType.EXPENSE,
      amountCents = 9_000L,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_amazon",
      timestampEpochMillis = epochAt(today),
      note = "Headphones",
      today = today,
      zoneId = utc,
    )

    assertTrue(result is SaveTransactionResult.Success)
    val success = result as SaveTransactionResult.Success
    val wantsAfter = success.updatedData.accounts.first { it.id == "acc_wants" }
    assertEquals(16_000L, wantsAfter.currentBalanceCents)

    assertTrue(success.warning is EntryWarning.WantsKeepDipped)
    val warning = success.warning as EntryWarning.WantsKeepDipped
    assertEquals("Wants", warning.accountName)
    assertEquals(4_000L, warning.dippedAmountCents)
    assertEquals(20_000L, warning.keepTargetCents)
    assertEquals(16_000L, warning.newBalanceCents)

    val summary = BudgetMathCalculator.calculateWantsSummary(
      account = wantsAfter,
      transactions = success.updatedData.transactions,
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-12",
      zoneId = utc,
    )
    assertEquals(WantsBudgetStatus.RED, summary.status)
    assertEquals(4_000L, summary.dippedAmountCents)
  }
}
