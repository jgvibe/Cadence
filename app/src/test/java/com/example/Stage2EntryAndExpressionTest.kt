package com.example

import com.example.domain.BudgetEntryRules
import com.example.domain.BudgetMathCalculator
import com.example.domain.EntryWarning
import com.example.domain.SaveTransactionResult
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.CategoryKind
import com.example.model.StarterCategories
import com.example.model.TransactionType
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage2EntryAndExpressionTest {

  private val zone = ZoneId.of("UTC")
  private val today = LocalDate.of(2026, 4, 21) // 10 days left in April (21..30)
  private val todayMillis = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

  private fun sampleData(
    needsBalanceCents: Long = 50000L,
    wantsBalanceCents: Long = 100000L,
    wantsKeepPercent: Int = 20,
  ): BudgetData = BudgetData(
    accounts = listOf(
      Account("needs", "Needs", AccountRole.NEEDS, needsBalanceCents, needsBalanceCents, needsBalanceCents),
      Account("wants", "Wants", AccountRole.WANTS, wantsBalanceCents, wantsBalanceCents, wantsBalanceCents),
      Account("other", "Savings", AccountRole.OTHER, 20000L, 20000L, 20000L),
    ),
    categories = StarterCategories.defaults(),
    transactions = emptyList(),
    settings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = "2026-04",
      wantsKeepPercent = wantsKeepPercent,
    ),
  )

  @Test
  fun `role-scoped category filtering excludes cross-role categories`() {
    val all = StarterCategories.defaults()

    val needsExpense = BudgetEntryRules.scopedCategories(all, AccountRole.NEEDS, TransactionType.EXPENSE)
    assertTrue(needsExpense.any { it.name == "Needs" && it.parentId == null })
    assertTrue(needsExpense.any { it.name == "Groceries" })
    assertFalse(needsExpense.any { it.name == "Wants" || it.name == "Online Shopping" })
    assertFalse(needsExpense.any { it.kind == CategoryKind.INCOME })
    assertEquals(
      listOf("Bills", "Car", "Food", "Groceries", "House", "Other"),
      needsExpense.filter { it.parentId != null }.map { it.name },
    )

    val wantsExpense = BudgetEntryRules.scopedCategories(all, AccountRole.WANTS, TransactionType.EXPENSE)
    assertTrue(wantsExpense.any { it.name == "Wants" && it.parentId == null })
    assertTrue(wantsExpense.any { it.name == "Online Shopping" })
    assertFalse(wantsExpense.any { it.name == "Needs" || it.name == "Groceries" })
    assertFalse(wantsExpense.any { it.kind == CategoryKind.INCOME })

    val otherExpense = BudgetEntryRules.scopedCategories(all, AccountRole.OTHER, TransactionType.EXPENSE)
    assertTrue(otherExpense.any { it.name == "Groceries" })
    assertTrue(otherExpense.any { it.name == "Online Shopping" })
    assertFalse(otherExpense.any { it.kind == CategoryKind.INCOME })

    val incomeCats = BudgetEntryRules.scopedCategories(all, AccountRole.WANTS, TransactionType.INCOME)
    assertTrue(incomeCats.all { it.kind == CategoryKind.INCOME })
    assertEquals(
      listOf("Benefits", "Misc", "PayPal"),
      incomeCats.filter { it.parentId != null }.map { it.name },
    )

    assertTrue(BudgetEntryRules.scopedCategories(all, AccountRole.NEEDS, TransactionType.TRANSFER).isEmpty())

    // Chip labels avoid repeating Needs/Wants prefix except on OTHER
    val onlineShopping = all.first { it.name == "Online Shopping" }
    assertEquals(
      "Online Shopping",
      BudgetEntryRules.formatCategoryChipLabel(onlineShopping, all, AccountRole.WANTS, TransactionType.EXPENSE),
    )
    assertEquals(
      "Wants › Online Shopping",
      BudgetEntryRules.formatCategoryChipLabel(onlineShopping, all, AccountRole.OTHER, TransactionType.EXPENSE),
    )
    val wantsParent = all.first { it.name == "Wants" }
    assertEquals(
      "None",
      BudgetEntryRules.formatCategoryChipLabel(wantsParent, all, AccountRole.WANTS, TransactionType.EXPENSE),
    )
  }

  @Test
  fun `hard floor blocks overdrafts for both expense and transfer`() {
    val data = sampleData(needsBalanceCents = 5000L) // $50.00

    val expenseResult = BudgetEntryRules.applyTransaction(
      data = data,
      type = TransactionType.EXPENSE,
      amountCents = 5001L,
      accountId = "needs",
      toAccountId = null,
      categoryId = "cat_needs_groceries",
      timestampEpochMillis = todayMillis,
      note = "",
      today = today,
      zoneId = zone,
    )
    assertTrue(expenseResult is SaveTransactionResult.OverdraftBlocked)
    val blocked = expenseResult as SaveTransactionResult.OverdraftBlocked
    assertEquals("Needs", blocked.accountName)
    assertEquals(5000L, blocked.availableBalanceCents)

    val transferResult = BudgetEntryRules.applyTransaction(
      data = data,
      type = TransactionType.TRANSFER,
      amountCents = 6000L,
      accountId = "needs",
      toAccountId = "wants",
      categoryId = null,
      timestampEpochMillis = todayMillis,
      note = "",
      today = today,
      zoneId = zone,
    )
    assertTrue(transferResult is SaveTransactionResult.OverdraftBlocked)
  }

  @Test
  fun `wants expense triggers AMBER pace warning and RED keep-goal dip warning`() {
    // $1,000 inflow, 20% keep = $200 keep target, 10 days left -> $80/day budget
    val data = sampleData(wantsBalanceCents = 100000L, wantsKeepPercent = 20)

    // Spend $100 -> balance $900 (>= $200 keep), over today's $80 pace by $20 -> AMBER
    val amberResult = BudgetEntryRules.applyTransaction(
      data = data,
      type = TransactionType.EXPENSE,
      amountCents = 10000L,
      accountId = "wants",
      toAccountId = null,
      categoryId = "cat_wants_amazon",
      timestampEpochMillis = todayMillis,
      note = "Headphones",
      today = today,
      zoneId = zone,
    )
    assertTrue(amberResult is SaveTransactionResult.Success)
    val amberSuccess = amberResult as SaveTransactionResult.Success
    assertTrue(amberSuccess.warning is EntryWarning.WantsPaceOver)
    assertEquals(2000L, (amberSuccess.warning as EntryWarning.WantsPaceOver).overAmountCents)

    // Now spend $750 more -> balance drops to $150 (< $200 keep target) -> RED dipped $50
    val redResult = BudgetEntryRules.applyTransaction(
      data = amberSuccess.updatedData,
      type = TransactionType.EXPENSE,
      amountCents = 75000L,
      accountId = "wants",
      toAccountId = null,
      categoryId = "cat_wants_other",
      timestampEpochMillis = todayMillis,
      note = "",
      today = today,
      zoneId = zone,
    )
    assertTrue(redResult is SaveTransactionResult.Success)
    val redSuccess = redResult as SaveTransactionResult.Success
    assertTrue(redSuccess.warning is EntryWarning.WantsKeepDipped)
    assertEquals(5000L, (redSuccess.warning as EntryWarning.WantsKeepDipped).dippedAmountCents)
    assertEquals(15000L, (redSuccess.warning as EntryWarning.WantsKeepDipped).newBalanceCents)
  }

  @Test
  fun `transfer moves balances without changing needs used percent or monthInflowCents`() {
    val data = sampleData(needsBalanceCents = 50000L, wantsBalanceCents = 100000L)

    val result = BudgetEntryRules.applyTransaction(
      data = data,
      type = TransactionType.TRANSFER,
      amountCents = 20000L, // $200 Needs -> Wants
      accountId = "needs",
      toAccountId = "wants",
      categoryId = "cat_needs_groceries", // should be forced null for transfers
      timestampEpochMillis = todayMillis,
      note = "Rebalance",
      today = today,
      zoneId = zone,
    )
    assertTrue(result is SaveTransactionResult.Success)
    val updated = (result as SaveTransactionResult.Success).updatedData
    val needs = updated.accounts.first { it.id == "needs" }
    val wants = updated.accounts.first { it.id == "wants" }

    assertEquals(30000L, needs.currentBalanceCents)
    assertEquals(120000L, wants.currentBalanceCents)
    // Inflows untouched
    assertEquals(50000L, needs.monthInflowCents)
    assertEquals(100000L, wants.monthInflowCents)
    // Transfer has null categoryId
    assertNull(updated.transactions.single().categoryId)

    // Needs % used remains 0%
    val needsSummary = BudgetMathCalculator.calculateNeedsSummary(
      account = needs,
      transactions = updated.transactions,
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(0L, needsSummary.needsExpensesThisMonthCents)
    assertEquals(0, needsSummary.usedPercent)
    assertEquals(100, needsSummary.leftPercent)
  }

  @Test
  fun `mid-month income on wants raises keepTarget and daily safe-to-spend`() {
    // Initially $1,000 balance/inflow, 20% keep = $200 keep, pool = $800 / 10 days = $80/day
    val data = sampleData(wantsBalanceCents = 100000L, wantsKeepPercent = 20)

    // Add $500 mid-month income -> balance $1,500, inflow $1,500, keep = $300, pool = $1,200 / 10 = $120/day
    val result = BudgetEntryRules.applyTransaction(
      data = data,
      type = TransactionType.INCOME,
      amountCents = 50000L,
      accountId = "wants",
      toAccountId = null,
      categoryId = "cat_income_side",
      timestampEpochMillis = todayMillis,
      note = "Side gig",
      today = today,
      zoneId = zone,
    )
    assertTrue(result is SaveTransactionResult.Success)
    val updated = (result as SaveTransactionResult.Success).updatedData
    val wants = updated.accounts.first { it.id == "wants" }
    assertEquals(150000L, wants.currentBalanceCents)
    assertEquals(150000L, wants.monthInflowCents)

    val summary = BudgetMathCalculator.calculateWantsSummary(
      account = wants,
      transactions = updated.transactions,
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-04",
      zoneId = zone,
    )
    assertEquals(30000L, summary.keepTargetCents)
    assertEquals(12000L, summary.dailyBudgetTodayCents)
  }
}
