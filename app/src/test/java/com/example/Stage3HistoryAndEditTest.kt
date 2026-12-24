package com.example

import com.example.domain.BudgetEntryRules
import com.example.domain.BudgetMathCalculator
import com.example.domain.DateRangePreset
import com.example.domain.HistoryEngine
import com.example.domain.HistoryFilterState
import com.example.domain.HistoryMutationResult
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage3HistoryAndEditTest {

  private val zone = ZoneId.of("UTC")
  private val today = LocalDate.of(2026, 4, 21) // 10 days remaining in April
  private val todayMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
  private val yesterdayMillis = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

  private fun baseData(): BudgetData {
    val needs = Account("needs", "Needs", AccountRole.NEEDS, 46000L, 50000L, 50000L)
    val wants = Account("wants", "Wants", AccountRole.WANTS, 114600L, 100000L, 120000L)
    val txs = listOf(
      Transaction(
        id = "tx_groceries",
        type = TransactionType.EXPENSE,
        amountCents = 4000L, // $40.00
        accountId = "needs",
        categoryId = "cat_needs_groceries",
        timestampEpochMillis = todayMillis,
        note = "Milk and eggs",
      ),
      Transaction(
        id = "tx_coffee",
        type = TransactionType.EXPENSE,
        amountCents = 400L, // $4.00
        accountId = "wants",
        categoryId = "cat_wants_online_shopping",
        timestampEpochMillis = todayMillis,
        note = "Latte",
      ),
      Transaction(
        id = "tx_income",
        type = TransactionType.INCOME,
        amountCents = 20000L, // $200.00 mid-month income into Wants
        accountId = "wants",
        categoryId = "cat_income_paypal",
        timestampEpochMillis = yesterdayMillis,
        note = "Freelance gig",
      ),
      Transaction(
        id = "tx_transfer",
        type = TransactionType.TRANSFER,
        amountCents = 5000L, // $50.00 Needs -> Wants
        accountId = "needs",
        toAccountId = "wants",
        categoryId = null,
        timestampEpochMillis = yesterdayMillis,
        note = "Weekend buffer",
      ),
    )
    return BudgetData(
      accounts = listOf(needs, wants),
      categories = TestCategoryFixtures.defaults(),
      transactions = txs,
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
  }

  @Test
  fun `filtering by parent category matches child transactions and excludes transfers`() {
    val data = baseData()
    val filtered = HistoryEngine.filterTransactions(
      data = data,
      filter = HistoryFilterState(categoryId = "cat_wants"),
      today = today,
      zoneId = zone,
    )
    assertEquals(listOf("tx_coffee"), filtered.map { it.id })

    val needsFiltered = HistoryEngine.filterTransactions(
      data = data,
      filter = HistoryFilterState(categoryId = "cat_needs"),
      today = today,
      zoneId = zone,
    )
    assertEquals(listOf("tx_groceries"), needsFiltered.map { it.id })
  }

  @Test
  fun `search matches note, parent and child category, both sides of transfer, and amount`() {
    val data = baseData()

    // Note match (case-insensitive)
    val byNote = HistoryEngine.filterTransactions(data, HistoryFilterState(searchQuery = "latte"), today, zone)
    assertEquals(listOf("tx_coffee"), byNote.map { it.id })

    // Parent category name matches child expense
    val byParent = HistoryEngine.filterTransactions(data, HistoryFilterState(searchQuery = "wants"), today, zone)
    assertTrue(byParent.any { it.id == "tx_coffee" })
    // Also matches transfer because Wants is destination
    assertTrue(byParent.any { it.id == "tx_transfer" })

    // Child category name match
    val byChild = HistoryEngine.filterTransactions(data, HistoryFilterState(searchQuery = "groceries"), today, zone)
    assertEquals(listOf("tx_groceries"), byChild.map { it.id })

    // Account filter matches either side of transfer
    val wantsAccountFilter = HistoryEngine.filterTransactions(data, HistoryFilterState(accountId = "wants"), today, zone)
    assertTrue(wantsAccountFilter.any { it.id == "tx_transfer" })
    val needsAccountFilter = HistoryEngine.filterTransactions(data, HistoryFilterState(accountId = "needs"), today, zone)
    assertTrue(needsAccountFilter.any { it.id == "tx_transfer" })

    // Amount matches "4.00" and "4"
    val byAmountDec = HistoryEngine.filterTransactions(data, HistoryFilterState(searchQuery = "4.00"), today, zone)
    assertEquals(listOf("tx_coffee"), byAmountDec.map { it.id })
    val byAmountWhole = HistoryEngine.filterTransactions(data, HistoryFilterState(searchQuery = "4"), today, zone)
    assertTrue(byAmountWhole.any { it.id == "tx_coffee" })
    assertTrue(byAmountWhole.any { it.id == "tx_groceries" }) // 40.00 contains 4

    // Summary excludes transfers from expense/income totals and rolls up parents
    val all = HistoryEngine.filterTransactions(data, HistoryFilterState(datePreset = DateRangePreset.ALL), today, zone)
    val summary = HistoryEngine.summarizeFiltered(all, data)
    assertEquals(4400L, summary.totalExpensesCents)
    assertEquals(20000L, summary.totalIncomeCents)
    assertEquals(4, summary.entryCount)
    assertEquals(1, summary.transferCount)
    assertEquals(4000L, summary.expenseRollUpByParent.first { it.parentName == "Needs" }.amountCents)
    assertEquals(400L, summary.expenseRollUpByParent.first { it.parentName == "Wants" }.amountCents)
  }

  @Test
  fun `editing expense amount and moving between accounts reverses and reapplies exactly`() {
    val data = baseData()
    // Move tx_groceries ($40.00 on Needs) -> $60.00 on Wants
    val result = HistoryEngine.editTransaction(
      data = data,
      originalId = "tx_groceries",
      updatedType = TransactionType.EXPENSE,
      updatedAmountCents = 6000L,
      updatedAccountId = "wants",
      updatedToAccountId = null,
      updatedCategoryId = "cat_wants_amazon",
      updatedTimestampEpochMillis = todayMillis,
      updatedNote = "Moved to wants",
      today = today,
      zoneId = zone,
    )
    assertTrue(result is HistoryMutationResult.Success)
    val updated = (result as HistoryMutationResult.Success).updatedData

    // Needs: 46000 + 4000 reversed = 50000
    assertEquals(50000L, updated.accounts.first { it.id == "needs" }.currentBalanceCents)
    // Wants: 114600 - 6000 = 108600
    assertEquals(108600L, updated.accounts.first { it.id == "wants" }.currentBalanceCents)
    val editedTx = updated.transactions.first { it.id == "tx_groceries" }
    assertEquals("wants", editedTx.accountId)
    assertEquals(6000L, editedTx.amountCents)
    assertEquals("cat_wants_amazon", editedTx.categoryId)
  }

  @Test
  fun `deleting and editing income recalculates monthInflowCents and wants safe-to-spend`() {
    val data = baseData()
    // Before delete: Wants balance = $1,146, inflow = $1,200, keep 20% = $240, today exp = $4
    // Before today exp: $1,150, pool = $1,150 - $240 = $910 -> $91.00/day
    val beforeSummary = BudgetMathCalculator.calculateWantsSummary(
      account = data.accounts.first { it.id == "wants" },
      transactions = data.transactions,
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(24000L, beforeSummary.keepTargetCents)
    assertEquals(9100L, beforeSummary.dailyBudgetTodayCents)

    // Delete $200 income from Wants
    val delResult = HistoryEngine.deleteTransaction(data, "tx_income", zone)
    assertTrue(delResult is HistoryMutationResult.Success)
    val afterDelete = (delResult as HistoryMutationResult.Success).updatedData
    val wantsAfterDel = afterDelete.accounts.first { it.id == "wants" }
    assertEquals(94600L, wantsAfterDel.currentBalanceCents)
    assertEquals(100000L, wantsAfterDel.monthInflowCents)

    val afterDelSummary = BudgetMathCalculator.calculateWantsSummary(
      account = wantsAfterDel,
      transactions = afterDelete.transactions,
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(20000L, afterDelSummary.keepTargetCents)
    // Before today exp: $950, pool = $950 - $200 = $750 / 10 = $75.00/day
    assertEquals(7500L, afterDelSummary.dailyBudgetTodayCents)
  }

  @Test
  fun `hard floor blocks deleting income or raising expense into negative balance`() {
    val lowData = BudgetData(
      accounts = listOf(
        Account("wants", "Wants", AccountRole.WANTS, 2000L, 0L, 10000L), // $20 left after spending $80 of $100 income
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = listOf(
        Transaction("inc_1", TransactionType.INCOME, 10000L, "wants", categoryId = "cat_income_paycheck", timestampEpochMillis = todayMillis),
        Transaction("exp_1", TransactionType.EXPENSE, 8000L, "wants", categoryId = "cat_wants_amazon", timestampEpochMillis = todayMillis),
      ),
      settings = AppSettings(true, "2026-04", 20),
    )

    // Deleting $100 income when only $20 remains would yield -$80 -> BLOCKED
    val delBlocked = HistoryEngine.deleteTransaction(lowData, "inc_1", zone)
    assertTrue(delBlocked is HistoryMutationResult.OverdraftBlocked)

    // Raising $80 expense to $101 when $20 left would yield -$1 -> BLOCKED
    val editBlocked = HistoryEngine.editTransaction(
      data = lowData,
      originalId = "exp_1",
      updatedType = TransactionType.EXPENSE,
      updatedAmountCents = 10100L,
      updatedAccountId = "wants",
      updatedToAccountId = null,
      updatedCategoryId = "cat_wants_amazon",
      updatedTimestampEpochMillis = todayMillis,
      updatedNote = "",
      today = today,
      zoneId = zone,
    )
    assertTrue(editBlocked is HistoryMutationResult.OverdraftBlocked)

    // Lowering $100 income to $90 leaves +$10 -> ALLOWED
    val editAllowed = HistoryEngine.editTransaction(
      data = lowData,
      originalId = "inc_1",
      updatedType = TransactionType.INCOME,
      updatedAmountCents = 9000L,
      updatedAccountId = "wants",
      updatedToAccountId = null,
      updatedCategoryId = "cat_income_paycheck",
      updatedTimestampEpochMillis = todayMillis,
      updatedNote = "",
      today = today,
      zoneId = zone,
    )
    assertTrue(editAllowed is HistoryMutationResult.Success)
    val wantsUpdated = (editAllowed as HistoryMutationResult.Success).updatedData.accounts.single()
    assertEquals(1000L, wantsUpdated.currentBalanceCents)
    assertEquals(9000L, wantsUpdated.monthInflowCents)
  }

  @Test
  fun `combined mode account switch resets category strictly to new account role`() {
    val all = TestCategoryFixtures.defaults()
    val needsDefault = BudgetEntryRules.defaultCategoryId(all, AccountRole.NEEDS, TransactionType.EXPENSE)
    val wantsDefault = BudgetEntryRules.defaultCategoryId(all, AccountRole.WANTS, TransactionType.EXPENSE)
    val wantsScoped = BudgetEntryRules.scopedCategories(all, AccountRole.WANTS, TransactionType.EXPENSE)

    assertEquals("cat_needs", needsDefault)
    assertEquals("cat_wants", wantsDefault)
    assertFalse(wantsScoped.any { it.id == needsDefault })
    assertFalse(wantsScoped.any { it.id == "cat_needs_groceries" })
    assertEquals(
      "None",
      BudgetEntryRules.formatCategoryChipLabel(
        all.first { it.id == wantsDefault },
        all,
        AccountRole.WANTS,
        TransactionType.EXPENSE,
      ),
    )
  }
}
