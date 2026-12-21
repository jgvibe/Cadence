package com.example

import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.AccountMutationResult
import com.example.domain.BudgetEntryRules
import com.example.domain.BudgetMathCalculator
import com.example.domain.CategoryMutationResult
import com.example.domain.SaveTransactionResult
import com.example.domain.SettingsManager
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.CategoryKind
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.io.path.createTempDirectory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage4SettingsAndRolloverTest {

  private val utc = ZoneOffset.UTC

  private fun epochAt(date: LocalDate): Long =
    date.atTime(12, 0).toInstant(utc).toEpochMilli()

  private fun sampleData(
    monthKey: String = "2026-12",
    wantsKeepPercent: Int = 20,
    needsBalance: Long = 100_000L,
    wantsBalance: Long = 50_000L,
    transactions: List<Transaction> = emptyList(),
  ): BudgetData = BudgetData(
    accounts = listOf(
      Account(
        id = "acc_needs",
        name = "Needs",
        role = AccountRole.NEEDS,
        currentBalanceCents = needsBalance,
        startOfMonthBalanceCents = needsBalance,
        monthInflowCents = needsBalance,
      ),
      Account(
        id = "acc_wants",
        name = "Wants",
        role = AccountRole.WANTS,
        currentBalanceCents = wantsBalance,
        startOfMonthBalanceCents = wantsBalance,
        monthInflowCents = wantsBalance,
      ),
    ),
    categories = StarterCategories.defaults(),
    transactions = transactions,
    settings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = monthKey,
      wantsKeepPercent = wantsKeepPercent,
    ),
  )

  private fun childCategoryId(data: BudgetData, parentId: String, name: String): String =
    data.categories.first { it.parentId == parentId && it.name == name }.id

  // --- Category Management Tests ---

  @Test
  fun deleteSubcategory_reassignsTransactionsToParentDefaultWithoutChangingBalances() {
    val base = sampleData()
    val groceriesId = childCategoryId(base, SettingsManager.PARENT_NEEDS_ID, "Groceries")
    val onlineShoppingId = childCategoryId(base, SettingsManager.PARENT_WANTS_ID, "Online Shopping")
    val benefitsId = childCategoryId(base, SettingsManager.PARENT_INCOME_ID, "Benefits")
    val txTime = epochAt(LocalDate.of(2026, 12, 10))

    val txs = listOf(
      Transaction("t1", TransactionType.EXPENSE, 4_500L, "acc_needs", null, groceriesId, txTime, "Store"),
      Transaction("t2", TransactionType.EXPENSE, 1_250L, "acc_wants", null, onlineShoppingId, txTime, "Order"),
      Transaction("t3", TransactionType.INCOME, 25_000L, "acc_needs", null, benefitsId, txTime, "Benefit"),
    )
    val data = base.copy(transactions = txs)

    // Delete Groceries -> reassigned to cat_needs
    val afterNeeds = SettingsManager.deleteSubcategory(data, groceriesId) as CategoryMutationResult.Success
    assertEquals(SettingsManager.PARENT_NEEDS_ID, afterNeeds.updatedData.transactions.first { it.id == "t1" }.categoryId)
    assertEquals(4_500L, afterNeeds.updatedData.transactions.first { it.id == "t1" }.amountCents)
    assertEquals(data.accounts, afterNeeds.updatedData.accounts)
    assertTrue(afterNeeds.updatedData.categories.none { it.id == groceriesId })

    // Delete Online Shopping -> reassigned to cat_wants
    val afterWants = SettingsManager.deleteSubcategory(afterNeeds.updatedData, onlineShoppingId) as CategoryMutationResult.Success
    assertEquals(SettingsManager.PARENT_WANTS_ID, afterWants.updatedData.transactions.first { it.id == "t2" }.categoryId)

    // Delete Benefits -> reassigned to cat_income
    val afterIncome = SettingsManager.deleteSubcategory(afterWants.updatedData, benefitsId) as CategoryMutationResult.Success
    assertEquals(SettingsManager.PARENT_INCOME_ID, afterIncome.updatedData.transactions.first { it.id == "t3" }.categoryId)
    assertEquals(3, afterIncome.updatedData.transactions.size)
  }

  @Test
  fun categorySorting_alwaysSortsAlphabeticallyCaseInsensitive() {
    var data = sampleData()
    data = (SettingsManager.addSubcategory(data, SettingsManager.PARENT_NEEDS_ID, "appliances", "cat_needs_appliances") as CategoryMutationResult.Success).updatedData
    data = (SettingsManager.addSubcategory(data, SettingsManager.PARENT_NEEDS_ID, "Zoo", "cat_needs_zoo") as CategoryMutationResult.Success).updatedData

    val sortedNames = SettingsManager.sortSubcategories(
      data.categories.filter { it.parentId == SettingsManager.PARENT_NEEDS_ID },
    ).map { it.name }
    assertEquals(listOf("appliances", "Bills", "Car", "Food", "Groceries", "House", "Other", "Zoo"), sortedNames)

    val scopedNeedsNames = BudgetEntryRules.scopedCategories(
      allCategories = data.categories,
      accountRole = AccountRole.NEEDS,
      transactionType = TransactionType.EXPENSE,
    ).filter { it.parentId != null }.map { it.name }
    assertEquals(listOf("appliances", "Bills", "Car", "Food", "Groceries", "House", "Other", "Zoo"), scopedNeedsNames)
  }

  @Test
  fun legacyJsonWithCategorySortOrder_loadsAndValidatesCleanly() {
    val tempDir = createTempDirectory("cadence_legacy_sort_test").toFile()
    val repo = LocalJsonRepository(tempDir)
    val base = sampleData()
    val legacyJsonObj = repo.encodeBudgetData(base).apply {
      getJSONObject("settings").put("categorySortOrder", "CUSTOM")
      val cats = getJSONArray("categories")
      for (i in 0 until cats.length()) {
        cats.getJSONObject(i).put("sortOrder", 99 - i)
      }
    }

    val decoded = repo.decodeBudgetData(legacyJsonObj)
    assertEquals(base, decoded)

    val backupResult = repo.parseAndValidateBackup(legacyJsonObj.toString())
    assertTrue(backupResult is BackupValidationResult.Valid)
    assertEquals(base, (backupResult as BackupValidationResult.Valid).data)

    tempDir.deleteRecursively()
  }

  @Test
  fun categoryRules_rejectDuplicatesEmptyAndBuiltInParentMutations() {
    val data = sampleData()

    // Case-insensitive duplicate within same parent rejected
    assertEquals(
      CategoryMutationResult.DuplicateName,
      SettingsManager.addSubcategory(data, SettingsManager.PARENT_NEEDS_ID, "  groceries "),
    )
    // Duplicate matching parent name rejected
    assertEquals(
      CategoryMutationResult.DuplicateName,
      SettingsManager.addSubcategory(data, SettingsManager.PARENT_WANTS_ID, "WANTS"),
    )
    // Empty name rejected
    assertEquals(
      CategoryMutationResult.EmptyName,
      SettingsManager.addSubcategory(data, SettingsManager.PARENT_INCOME_ID, "   "),
    )
    // Invalid parent rejected
    assertEquals(
      CategoryMutationResult.InvalidParent,
      SettingsManager.addSubcategory(data, "cat_custom_parent", "Pets"),
    )
    // Same name under a DIFFERENT parent is allowed
    val crossParent = SettingsManager.addSubcategory(data, SettingsManager.PARENT_WANTS_ID, "Groceries")
    assertTrue(crossParent is CategoryMutationResult.Success)

    // Renaming duplicate within same parent rejected
    val billsId = childCategoryId(data, SettingsManager.PARENT_NEEDS_ID, "Bills")
    assertEquals(
      CategoryMutationResult.DuplicateName,
      SettingsManager.renameSubcategory(data, billsId, "GROCERIES"),
    )
    // Renaming / deleting built-in parents blocked
    for (parentId in SettingsManager.BUILT_IN_PARENT_IDS) {
      assertEquals(
        CategoryMutationResult.BuiltInParentLocked,
        SettingsManager.renameSubcategory(data, parentId, "Renamed"),
      )
      assertEquals(
        CategoryMutationResult.BuiltInParentLocked,
        SettingsManager.deleteSubcategory(data, parentId),
      )
    }
  }

  // --- Account Management Tests ---

  @Test
  fun deleteAccount_blocksLastAccountAndReferencedTransactionsAndTransfers() {
    val base = sampleData()
    val added = SettingsManager.addAccount(base, "Savings", 20_000L, AccountRole.OTHER, newId = "acc_extra")
      as AccountMutationResult.Success
    val withExtra = added.updatedData

    // Expense referencing acc_needs blocks deletion
    val txExpense = Transaction(
      "t_exp", TransactionType.EXPENSE, 1_000L, "acc_needs", null,
      SettingsManager.PARENT_NEEDS_ID, epochAt(LocalDate.of(2026, 12, 5)), "",
    )
    // Transfer from acc_wants to acc_extra blocks deletion on BOTH sides
    val txTransfer = Transaction(
      "t_tr", TransactionType.TRANSFER, 2_000L, "acc_wants", "acc_extra",
      null, epochAt(LocalDate.of(2026, 12, 6)), "",
    )
    val referenced = withExtra.copy(transactions = listOf(txExpense, txTransfer))

    val blockNeeds = SettingsManager.deleteAccount(referenced, "acc_needs")
    assertEquals(AccountMutationResult.ReferencedByTransactionsBlocked(1), blockNeeds)
    val blockWants = SettingsManager.deleteAccount(referenced, "acc_wants")
    assertEquals(AccountMutationResult.ReferencedByTransactionsBlocked(1), blockWants)
    val blockExtra = SettingsManager.deleteAccount(referenced, "acc_extra")
    assertEquals(AccountMutationResult.ReferencedByTransactionsBlocked(1), blockExtra)

    // Unreferenced extra account can be deleted
    val deletedExtra = SettingsManager.deleteAccount(withExtra, "acc_extra") as AccountMutationResult.Success
    assertEquals(2, deletedExtra.updatedData.accounts.size)

    // Delete second unreferenced account -> only 1 remains
    val oneLeft = SettingsManager.deleteAccount(deletedExtra.updatedData, "acc_wants") as AccountMutationResult.Success
    assertEquals(1, oneLeft.updatedData.accounts.size)

    // Last remaining account cannot be deleted
    assertEquals(
      AccountMutationResult.LastAccountBlocked,
      SettingsManager.deleteAccount(oneLeft.updatedData, "acc_needs"),
    )
  }

  // --- Month Rollover Tests ---

  @Test
  fun monthRollover_updatesMonthAndBaselinesWhilePreservingRealBalances() {
    val data = sampleData(
      monthKey = "2026-12",
      wantsKeepPercent = 20,
      needsBalance = 64_000L,
      wantsBalance = 32_000L,
    ).let { d ->
      d.copy(
        accounts = d.accounts.map { acc ->
          if (acc.id == "acc_needs") acc.copy(startOfMonthBalanceCents = 100_000L, monthInflowCents = 100_000L)
          else acc.copy(startOfMonthBalanceCents = 50_000L, monthInflowCents = 50_000L)
        },
      )
    }

    assertFalse(SettingsManager.needsMonthRollover("2026-12", LocalDate.of(2026, 12, 31)))
    assertTrue(SettingsManager.needsMonthRollover("2026-12", LocalDate.of(2027, 1, 1)))

    val rolled = SettingsManager.applyMonthRollover(
      data = data,
      newMonthKey = "2027-01",
      newWantsKeepPercent = 30,
    )
    assertEquals("2027-01", rolled.settings.activeMonthKey)
    assertEquals(30, rolled.settings.wantsKeepPercent)

    val needsAfter = rolled.accounts.first { it.id == "acc_needs" }
    assertEquals(64_000L, needsAfter.currentBalanceCents)
    assertEquals(64_000L, needsAfter.startOfMonthBalanceCents)
    assertEquals(64_000L, needsAfter.monthInflowCents)

    val wantsAfter = rolled.accounts.first { it.id == "acc_wants" }
    assertEquals(32_000L, wantsAfter.currentBalanceCents)
    assertEquals(32_000L, wantsAfter.startOfMonthBalanceCents)
    assertEquals(32_000L, wantsAfter.monthInflowCents)

    // Verify exact calendar lengths across Feb non-leap, Feb leap, and Dec 31
    assertEquals(28, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2026, 2, 1)))
    assertEquals(29, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2028, 2, 1)))
    assertEquals(1, BudgetMathCalculator.daysRemainingIncludingToday(LocalDate.of(2026, 12, 31)))
  }

  // --- Backup Export & Validation Tests ---

  @Test
  fun backupExportAndValidation_roundTripsValidAndRejectsInvalidPayloads() {
    val tempDir = createTempDirectory("cadence_stage4_test").toFile()
    val repo = LocalJsonRepository(tempDir)
    val txTime = epochAt(LocalDate.of(2026, 12, 15))
    val data = sampleData(
      transactions = listOf(
        Transaction(
          id = "tx_1",
          type = TransactionType.EXPENSE,
          amountCents = 2_550L,
          accountId = "acc_needs",
          toAccountId = null,
          categoryId = SettingsManager.PARENT_NEEDS_ID,
          timestampEpochMillis = txTime,
          note = "Coffee beans",
        ),
        Transaction(
          id = "tx_2",
          type = TransactionType.TRANSFER,
          amountCents = 5_000L,
          accountId = "acc_needs",
          toAccountId = "acc_wants",
          categoryId = null,
          timestampEpochMillis = txTime,
          note = "Top up",
        ),
      ),
    )

    val exported = repo.exportJsonString(data)
    val validResult = repo.parseAndValidateBackup(exported)
    assertTrue(validResult is BackupValidationResult.Valid)
    assertEquals(data, (validResult as BackupValidationResult.Valid).data)

    // Corrupted JSON
    assertTrue(repo.parseAndValidateBackup("{not json") is BackupValidationResult.Invalid)
    assertTrue(repo.parseAndValidateBackup("   ") is BackupValidationResult.Invalid)

    // Empty accounts
    val emptyAccounts = JSONObject(exported).put("accounts", org.json.JSONArray()).toString()
    assertTrue(repo.parseAndValidateBackup(emptyAccounts) is BackupValidationResult.Invalid)

    // Negative balance
    val negBalance = JSONObject(exported).apply {
      getJSONArray("accounts").getJSONObject(0).put("currentBalanceCents", -100L)
    }.toString()
    assertTrue(repo.parseAndValidateBackup(negBalance) is BackupValidationResult.Invalid)

    // Missing built-in parent category
    val missingParent = JSONObject(exported).apply {
      val cats = getJSONArray("categories")
      val filtered = org.json.JSONArray()
      for (i in 0 until cats.length()) {
        val c = cats.getJSONObject(i)
        if (c.getString("id") != SettingsManager.PARENT_WANTS_ID) filtered.put(c)
      }
      put("categories", filtered)
    }.toString()
    assertTrue(repo.parseAndValidateBackup(missingParent) is BackupValidationResult.Invalid)

    // Bad activeMonthKey
    val badMonth = JSONObject(exported).apply {
      getJSONObject("settings").put("activeMonthKey", "2026-13")
    }.toString()
    assertTrue(repo.parseAndValidateBackup(badMonth) is BackupValidationResult.Invalid)

    // Out-of-range wantsKeepPercent
    val badKeep = JSONObject(exported).apply {
      getJSONObject("settings").put("wantsKeepPercent", 101)
    }.toString()
    assertTrue(repo.parseAndValidateBackup(badKeep) is BackupValidationResult.Invalid)

    // Unknown account reference in transaction
    val badAccountRef = JSONObject(exported).apply {
      getJSONArray("transactions").getJSONObject(0).put("accountId", "ghost_account")
    }.toString()
    assertTrue(repo.parseAndValidateBackup(badAccountRef) is BackupValidationResult.Invalid)

    // Unknown category reference in transaction
    val badCategoryRef = JSONObject(exported).apply {
      getJSONArray("transactions").getJSONObject(0).put("categoryId", "ghost_cat")
    }.toString()
    assertTrue(repo.parseAndValidateBackup(badCategoryRef) is BackupValidationResult.Invalid)

    tempDir.deleteRecursively()
  }

  // --- BriefSnapshot Tests ---

  @Test
  fun buildBriefSnapshot_matchesExactNeedsAndWantsCalculations() {
    val today = LocalDate.of(2026, 12, 22) // 10 days left inclusive (22..31)
    val base = sampleData(
      monthKey = "2026-12",
      wantsKeepPercent = 20,
      needsBalance = 75_000L,
      wantsBalance = 45_000L,
    ).let { d ->
      d.copy(
        accounts = d.accounts.map { acc ->
          if (acc.id == "acc_needs") acc.copy(startOfMonthBalanceCents = 100_000L, monthInflowCents = 100_000L)
          else acc.copy(startOfMonthBalanceCents = 50_000L, monthInflowCents = 50_000L)
        },
        transactions = listOf(
          Transaction("n1", TransactionType.EXPENSE, 25_000L, "acc_needs", null, SettingsManager.PARENT_NEEDS_ID, epochAt(today), ""),
          Transaction("w1", TransactionType.EXPENSE, 5_000L, "acc_wants", null, SettingsManager.PARENT_WANTS_ID, epochAt(today), ""),
        ),
      )
    }

    val needsSummary = BudgetMathCalculator.calculateNeedsSummary(
      account = base.accounts.first { it.id == "acc_needs" },
      transactions = base.transactions,
      activeMonthKey = "2026-12",
      zoneId = utc,
    )
    val wantsSummary = BudgetMathCalculator.calculateWantsSummary(
      account = base.accounts.first { it.id == "acc_wants" },
      transactions = base.transactions,
      wantsKeepPercent = 20,
      today = today,
      activeMonthKey = "2026-12",
      zoneId = utc,
    )

    val snapshot = BudgetMathCalculator.buildBriefSnapshot(base, today = today, zoneId = utc)
    assertEquals(120_000L, snapshot.combinedBalanceCents)
    assertEquals(75_000L, snapshot.needsBalanceCents)
    assertEquals(needsSummary.leftPercent, snapshot.needsLeftPercent)
    assertEquals(needsSummary.usedPercent, snapshot.needsUsedPercent)
    assertEquals(wantsSummary.currentBalanceCents, snapshot.wantsBalanceCents)
    assertEquals(wantsSummary.keepTargetCents, snapshot.wantsKeepTargetCents)
    assertEquals(wantsSummary.dailyBudgetTodayCents, snapshot.wantsDailyBudgetCents)
    assertEquals(wantsSummary.remainingTodayCents, snapshot.wantsRemainingTodayCents)
    assertEquals(wantsSummary.status, snapshot.wantsStatus)
    assertEquals(wantsSummary.dippedAmountCents, snapshot.wantsDippedAmountCents)
    assertEquals(10, snapshot.daysRemaining)
    assertEquals("December", snapshot.monthName)
    assertEquals(20, snapshot.wantsKeepPercent)
  }

  // --- Income Verification Tests ---

  @Test
  fun incomeOnNeeds_inActiveMonth_updatesBalanceInflowAndPercentagesWithoutKeepGoal() {
    val today = LocalDate.of(2026, 12, 15)
    val initial = sampleData(
      monthKey = "2026-12",
      wantsKeepPercent = 25,
      needsBalance = 50_000L,
      wantsBalance = 40_000L,
    ).let { d ->
      d.copy(
        accounts = d.accounts.map { acc ->
          if (acc.id == "acc_needs") acc.copy(startOfMonthBalanceCents = 100_000L, monthInflowCents = 100_000L)
          else acc
        },
        transactions = listOf(
          Transaction("exp1", TransactionType.EXPENSE, 50_000L, "acc_needs", null, SettingsManager.PARENT_NEEDS_ID, epochAt(today), "Rent"),
        ),
      )
    }

    val beforeNeeds = BudgetMathCalculator.calculateNeedsSummary(
      initial.accounts.first { it.id == "acc_needs" },
      initial.transactions,
      "2026-12",
      utc,
    )
    assertEquals(50, beforeNeeds.usedPercent)
    assertEquals(50, beforeNeeds.leftPercent)

    val incomeResult = BudgetEntryRules.applyTransaction(
      data = initial,
      type = TransactionType.INCOME,
      amountCents = 100_000L,
      accountId = "acc_needs",
      toAccountId = null,
      categoryId = SettingsManager.PARENT_INCOME_ID,
      timestampEpochMillis = epochAt(today),
      note = "Paycheck",
      today = today,
      zoneId = utc,
      transactionId = "inc_needs",
    ) as SaveTransactionResult.Success

    val needsAfterAccount = incomeResult.updatedData.accounts.first { it.id == "acc_needs" }
    assertEquals(150_000L, needsAfterAccount.currentBalanceCents)
    assertEquals(200_000L, needsAfterAccount.monthInflowCents)

    val afterNeeds = BudgetMathCalculator.calculateNeedsSummary(
      needsAfterAccount,
      incomeResult.updatedData.transactions,
      "2026-12",
      utc,
    )
    // 50,000 / 200,000 = 25% used, 75% left — no keep goal deducted
    assertEquals(25, afterNeeds.usedPercent)
    assertEquals(75, afterNeeds.leftPercent)
    assertEquals(150_000L, afterNeeds.currentBalanceCents)
  }

  @Test
  fun incomeOnWants_inActiveMonth_raisesKeepTargetAndDailyBudgetWithoutAffectingNeeds() {
    val today = LocalDate.of(2026, 12, 22) // 10 days left inclusive
    val initial = sampleData(
      monthKey = "2026-12",
      wantsKeepPercent = 20,
      needsBalance = 80_000L,
      wantsBalance = 50_000L,
    )
    val needsBefore = initial.accounts.first { it.id == "acc_needs" }
    val wantsBeforeSummary = BudgetMathCalculator.calculateWantsSummary(
      initial.accounts.first { it.id == "acc_wants" },
      initial.transactions,
      20,
      today,
      "2026-12",
      utc,
    )
    // Keep target = 20% of 50,000 = 10,000; spendable = 40,000; /10 days = 4,000/day
    assertEquals(10_000L, wantsBeforeSummary.keepTargetCents)
    assertEquals(4_000L, wantsBeforeSummary.dailyBudgetTodayCents)

    val incomeResult = BudgetEntryRules.applyTransaction(
      data = initial,
      type = TransactionType.INCOME,
      amountCents = 25_000L,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = SettingsManager.PARENT_INCOME_ID,
      timestampEpochMillis = epochAt(today),
      note = "Refund",
      today = today,
      zoneId = utc,
      transactionId = "inc_wants",
    ) as SaveTransactionResult.Success

    val needsAfter = incomeResult.updatedData.accounts.first { it.id == "acc_needs" }
    assertEquals(needsBefore, needsAfter)

    val wantsAfterAccount = incomeResult.updatedData.accounts.first { it.id == "acc_wants" }
    assertEquals(75_000L, wantsAfterAccount.currentBalanceCents)
    assertEquals(75_000L, wantsAfterAccount.monthInflowCents)

    val wantsAfterSummary = BudgetMathCalculator.calculateWantsSummary(
      wantsAfterAccount,
      incomeResult.updatedData.transactions,
      20,
      today,
      "2026-12",
      utc,
    )
    // Keep target = 20% of 75,000 = 15,000; spendable = 60,000; /10 days = 6,000/day
    assertEquals(15_000L, wantsAfterSummary.keepTargetCents)
    assertEquals(6_000L, wantsAfterSummary.dailyBudgetTodayCents)
    assertEquals(WantsBudgetStatus.GREEN, wantsAfterSummary.status)
  }

  @Test
  fun backdatedPriorMonthIncome_updatesBalanceButNotActiveMonthInflow() {
    val today = LocalDate.of(2026, 12, 15)
    val priorMonthDate = LocalDate.of(2026, 11, 28)
    val initial = sampleData(
      monthKey = "2026-12",
      wantsKeepPercent = 20,
      needsBalance = 50_000L,
      wantsBalance = 40_000L,
    )

    val result = BudgetEntryRules.applyTransaction(
      data = initial,
      type = TransactionType.INCOME,
      amountCents = 10_000L,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = SettingsManager.PARENT_INCOME_ID,
      timestampEpochMillis = epochAt(priorMonthDate),
      note = "Late Nov refund",
      today = today,
      zoneId = utc,
      transactionId = "inc_nov",
    ) as SaveTransactionResult.Success

    val wantsAfter = result.updatedData.accounts.first { it.id == "acc_wants" }
    assertEquals(50_000L, wantsAfter.currentBalanceCents)
    assertEquals(40_000L, wantsAfter.monthInflowCents)
  }
}
