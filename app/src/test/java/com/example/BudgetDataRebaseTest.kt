package com.example

import com.example.domain.BudgetDataRebase
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.TallyEntry
import com.example.model.ThemeMode
import com.example.model.Transaction
import com.example.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetDataRebaseTest {

  private fun baseData(): BudgetData = BudgetData(
    accounts = listOf(
      Account("acc_needs", "Simplii", AccountRole.NEEDS, 200_000L, 200_000L, 200_000L),
      Account("acc_wants", "Tangerine", AccountRole.WANTS, 100_000L, 100_000L, 100_000L),
    ),
    categories = TestCategoryFixtures.defaults(),
    transactions = emptyList(),
    settings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = "2026-12",
      themeMode = ThemeMode.OLED_BLACK,
    ),
  )

  @Test
  fun appearanceMutation_preservesConcurrentTallyWrite() {
    val base = baseData()
    val latest = base.copy(
      tallyEntries = listOf(
        TallyEntry(
          id = "tally_concurrent",
          yearMonth = "2026-12",
          amountCents = 500L,
          timestampEpochMillis = 2_000L,
        ),
      ),
    )
    val mutated = base.copy(
      settings = base.settings.copy(themeMode = ThemeMode.LIGHT),
    )

    val rebased = BudgetDataRebase.rebase(latest = latest, base = base, mutated = mutated)

    assertEquals(ThemeMode.LIGHT, rebased.settings.themeMode)
    assertEquals(1, rebased.tallyEntries.size)
    assertEquals("tally_concurrent", rebased.tallyEntries.single().id)
    assertEquals(200_000L, rebased.accounts.first { it.id == "acc_needs" }.currentBalanceCents)
  }

  @Test
  fun saveEntryMutation_replaysTransactionOntoLatestBalancesAndKeepsTally() {
    val base = baseData()
    val latest = base.copy(
      tallyEntries = listOf(
        TallyEntry(
          id = "tally_widget",
          yearMonth = "2026-12",
          amountCents = 1_000L,
          timestampEpochMillis = 3_000L,
        ),
      ),
    )
    val expense = Transaction(
      id = "tx_home",
      type = TransactionType.EXPENSE,
      amountCents = 1_250L,
      accountId = "acc_needs",
      categoryId = "cat_needs_groceries",
      timestampEpochMillis = 1_700_000_000_000L,
      note = "Groceries",
    )
    val mutated = base.copy(
      accounts = base.accounts.map { account ->
        if (account.id == "acc_needs") account.copy(currentBalanceCents = 198_750L) else account
      },
      transactions = listOf(expense),
    )

    val rebased = BudgetDataRebase.rebase(latest = latest, base = base, mutated = mutated)

    assertEquals(1, rebased.transactions.size)
    assertEquals("tx_home", rebased.transactions.single().id)
    assertEquals(198_750L, rebased.accounts.first { it.id == "acc_needs" }.currentBalanceCents)
    assertEquals("tally_widget", rebased.tallyEntries.single().id)
    assertTrue(rebased.accounts.first { it.id == "acc_wants" }.currentBalanceCents == 100_000L)
  }
}
