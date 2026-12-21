package com.example

import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.AccountMutationResult
import com.example.domain.BudgetEntryRules
import com.example.domain.BudgetMathCalculator
import com.example.domain.CategoryMutationResult
import com.example.domain.EntryWarning
import com.example.domain.FavoriteMutationResult
import com.example.domain.FavoritesManager
import com.example.domain.HistoryEngine
import com.example.domain.HistoryMutationResult
import com.example.domain.SaveTransactionResult
import com.example.domain.SettingsManager
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.FavoriteEntry
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneOffset
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FavoritesTest {

  private val utc = ZoneOffset.UTC
  private val today = LocalDate.of(2026, 12, 20)

  private fun epochAt(date: LocalDate): Long =
    date.atTime(12, 0).toInstant(utc).toEpochMilli()

  private fun tempRepo(): LocalJsonRepository {
    val dir: File = Files.createTempDirectory("cadence_fav_test").toFile()
    dir.deleteOnExit()
    return LocalJsonRepository(storageDir = dir)
  }

  private fun sampleData(
    activeMonthKey: String = "2026-12",
    wantsKeepPercent: Int = 20,
    needsBalanceCents: Long = 100_000L,
    needsInflowCents: Long = 120_000L,
    wantsBalanceCents: Long = 50_000L,
    wantsInflowCents: Long = 100_000L,
    transactions: List<Transaction> = emptyList(),
    favorites: List<FavoriteEntry> = emptyList(),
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
    categories = StarterCategories.defaults(),
    transactions = transactions,
    settings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = activeMonthKey,
      wantsKeepPercent = wantsKeepPercent,
    ),
    favorites = favorites,
  )

  @Test
  fun legacyJsonMissingFavoritesLoadsEmpty_andRoundTripPreservesAllFields() {
    val repo = tempRepo()
    val base = sampleData()
    val exportedLegacy = repo.encodeBudgetData(base).apply { remove("favorites") }

    // Legacy decode
    val decodedLegacy = repo.decodeBudgetData(JSONObject(exportedLegacy.toString()))
    assertTrue(decodedLegacy.favorites.isEmpty())

    // Legacy backup validation
    val legacyBackupResult = repo.parseAndValidateBackup(exportedLegacy.toString())
    assertTrue(legacyBackupResult is BackupValidationResult.Valid)
    assertTrue((legacyBackupResult as BackupValidationResult.Valid).data.favorites.isEmpty())

    // Round-trip with Expense, Income, and Transfer favorites
    val favExpense = FavoriteEntry(
      id = "fav_1",
      label = "McD's #2",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_online_shopping",
      amountCents = 1_249L,
      note = "Drive-thru",
      sortOrder = 0,
    )
    val favIncome = FavoriteEntry(
      id = "fav_2",
      label = "Side Gig",
      type = TransactionType.INCOME,
      accountId = "acc_needs",
      toAccountId = null,
      categoryId = "cat_income_paypal",
      amountCents = 15_000L,
      note = "Weekend",
      sortOrder = 1,
    )
    val favTransfer = FavoriteEntry(
      id = "fav_3",
      label = "Fun Allowance",
      type = TransactionType.TRANSFER,
      accountId = "acc_needs",
      toAccountId = "acc_wants",
      categoryId = null,
      amountCents = 20_000L,
      note = "Monthly",
      sortOrder = 2,
    )
    val withFavorites = sampleData(favorites = listOf(favTransfer, favExpense, favIncome))
    val json = repo.exportJsonString(withFavorites)
    val validated = repo.parseAndValidateBackup(json)
    assertTrue(validated is BackupValidationResult.Valid)
    val restored = (validated as BackupValidationResult.Valid).data
    assertEquals(listOf(favExpense, favIncome, favTransfer), restored.favorites)
  }

  @Test
  fun instantSaveFavorite_createsDistinctTransactionDatedTodayAndLeavesFavoriteUnchanged() {
    val favorite = FavoriteEntry(
      id = "fav_coffee",
      label = "Latte",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_fast_food",
      amountCents = 675L,
      note = "Oat milk",
      sortOrder = 0,
    )
    val data = sampleData(wantsBalanceCents = 40_000L, favorites = listOf(favorite))

    val result = BudgetEntryRules.applyTransaction(
      data = data,
      type = favorite.type,
      amountCents = favorite.amountCents,
      accountId = favorite.accountId,
      toAccountId = favorite.toAccountId,
      categoryId = favorite.categoryId,
      timestampEpochMillis = epochAt(today),
      note = favorite.note,
      today = today,
      zoneId = utc,
    )

    assertTrue(result is SaveTransactionResult.Success)
    val updated = (result as SaveTransactionResult.Success).updatedData
    assertEquals(1, updated.transactions.size)
    val tx = updated.transactions.single()
    assertNotEquals(favorite.id, tx.id)
    assertEquals(favorite.type, tx.type)
    assertEquals(favorite.amountCents, tx.amountCents)
    assertEquals(favorite.accountId, tx.accountId)
    assertEquals(favorite.categoryId, tx.categoryId)
    assertEquals(favorite.note, tx.note)
    assertEquals(today, HistoryEngine.localDateOf(tx.timestampEpochMillis, utc))

    assertEquals(39_325L, updated.accounts.first { it.id == "acc_wants" }.currentBalanceCents)
    assertEquals(listOf(favorite), updated.favorites)
  }

  @Test
  fun undoInstantSave_restoresExactPriorBalanceAndMonthInflowCents() {
    val incomeFav = FavoriteEntry(
      id = "fav_pay",
      label = "Tip Payout",
      type = TransactionType.INCOME,
      accountId = "acc_needs",
      toAccountId = null,
      categoryId = "cat_income_side",
      amountCents = 8_500L,
      note = "Friday shift",
      sortOrder = 0,
    )
    val original = sampleData(
      activeMonthKey = "2026-12",
      needsBalanceCents = 100_000L,
      needsInflowCents = 120_000L,
      favorites = listOf(incomeFav),
    )
    val createdTxId = "tx_instant_1"

    val saveResult = BudgetEntryRules.applyTransaction(
      data = original,
      type = incomeFav.type,
      amountCents = incomeFav.amountCents,
      accountId = incomeFav.accountId,
      toAccountId = null,
      categoryId = incomeFav.categoryId,
      timestampEpochMillis = epochAt(today),
      note = incomeFav.note,
      today = today,
      zoneId = utc,
      transactionId = createdTxId,
    )
    assertTrue(saveResult is SaveTransactionResult.Success)
    val afterSave = (saveResult as SaveTransactionResult.Success).updatedData
    val needsAfterSave = afterSave.accounts.first { it.id == "acc_needs" }
    assertEquals(108_500L, needsAfterSave.currentBalanceCents)
    assertEquals(128_500L, needsAfterSave.monthInflowCents)

    val undoResult = HistoryEngine.deleteTransaction(afterSave, createdTxId, zoneId = utc)
    assertTrue(undoResult is HistoryMutationResult.Success)
    val afterUndo = (undoResult as HistoryMutationResult.Success).updatedData
    val needsAfterUndo = afterUndo.accounts.first { it.id == "acc_needs" }
    assertEquals(100_000L, needsAfterUndo.currentBalanceCents)
    assertEquals(120_000L, needsAfterUndo.monthInflowCents)
    assertTrue(afterUndo.transactions.isEmpty())
    assertEquals(listOf(incomeFav), afterUndo.favorites)
  }

  @Test
  fun instantSaveFavorite_blockedByHardFloorWhenInsufficientFunds() {
    val bigFav = FavoriteEntry(
      id = "fav_rent",
      label = "Rent",
      type = TransactionType.EXPENSE,
      accountId = "acc_needs",
      toAccountId = null,
      categoryId = "cat_needs_bills",
      amountCents = 150_000L,
      note = "",
      sortOrder = 0,
    )
    val data = sampleData(needsBalanceCents = 50_000L, favorites = listOf(bigFav))

    val result = BudgetEntryRules.applyTransaction(
      data = data,
      type = bigFav.type,
      amountCents = bigFav.amountCents,
      accountId = bigFav.accountId,
      toAccountId = bigFav.toAccountId,
      categoryId = bigFav.categoryId,
      timestampEpochMillis = epochAt(today),
      note = bigFav.note,
      today = today,
      zoneId = utc,
    )
    assertTrue(result is SaveTransactionResult.OverdraftBlocked)
    val blocked = result as SaveTransactionResult.OverdraftBlocked
    assertEquals("Needs", blocked.accountName)
    assertEquals(50_000L, blocked.availableBalanceCents)
    assertEquals(150_000L, blocked.attemptedAmountCents)
  }

  @Test
  fun editingFavoriteAmount_doesNotAffectPreviouslyLoggedHistoryTransactions() {
    val fav = FavoriteEntry(
      id = "fav_sub",
      label = "Lunch Sub",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_fast_food",
      amountCents = 1_100L,
      note = "Footlong",
      sortOrder = 0,
    )
    val loggedTx = Transaction(
      id = "tx_past",
      type = TransactionType.EXPENSE,
      amountCents = 1_100L,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_fast_food",
      timestampEpochMillis = epochAt(today.minusDays(2)),
      note = "Footlong",
    )
    val data = sampleData(transactions = listOf(loggedTx), favorites = listOf(fav))

    val editResult = FavoritesManager.updateFavorite(
      data = data,
      favoriteId = fav.id,
      rawLabel = "Lunch Sub",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_fast_food",
      amountCents = 1_450L,
      rawNote = "New price",
    )
    assertTrue(editResult is FavoriteMutationResult.Success)
    val updated = (editResult as FavoriteMutationResult.Success).updatedData

    assertEquals(1_450L, updated.favorites.single().amountCents)
    assertEquals("New price", updated.favorites.single().note)
    assertEquals(loggedTx, updated.transactions.single())
  }

  @Test
  fun deletingSubcategory_reassignsLinkedFavoritesToParentDefault() {
    val fav = FavoriteEntry(
      id = "fav_pizza",
      label = "Pizza Night",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_online_shopping",
      amountCents = 2_400L,
      note = "Pepperoni",
      sortOrder = 0,
    )
    val data = sampleData(favorites = listOf(fav))

    val deleteResult = SettingsManager.deleteSubcategory(data, "cat_wants_online_shopping")
    assertTrue(deleteResult is CategoryMutationResult.Success)
    val updated = (deleteResult as CategoryMutationResult.Success).updatedData
    assertEquals("cat_wants", updated.favorites.single().categoryId)
    assertEquals(2_400L, updated.favorites.single().amountCents)
  }

  @Test
  fun deletingUnreferencedAccount_removesLinkedFavoritesCleanly() {
    val extraAccount = Account(
      id = "acc_other",
      name = "Savings",
      role = AccountRole.OTHER,
      currentBalanceCents = 50_000L,
      startOfMonthBalanceCents = 50_000L,
      monthInflowCents = 50_000L,
    )
    val favOnOther = FavoriteEntry(
      id = "fav_other",
      label = "Other Exp",
      type = TransactionType.EXPENSE,
      accountId = "acc_other",
      amountCents = 1_000L,
      sortOrder = 0,
    )
    val favTransferToOther = FavoriteEntry(
      id = "fav_tr_other",
      label = "Save",
      type = TransactionType.TRANSFER,
      accountId = "acc_needs",
      toAccountId = "acc_other",
      amountCents = 5_000L,
      sortOrder = 1,
    )
    val favOnWants = FavoriteEntry(
      id = "fav_keep",
      label = "Coffee",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      categoryId = "cat_wants",
      amountCents = 500L,
      sortOrder = 2,
    )
    val base = sampleData(favorites = listOf(favOnOther, favTransferToOther, favOnWants))
    val withExtra = base.copy(accounts = base.accounts + extraAccount)

    val result = SettingsManager.deleteAccount(withExtra, "acc_other")
    assertTrue(result is AccountMutationResult.Success)
    val updated = (result as AccountMutationResult.Success).updatedData
    assertEquals(1, updated.favorites.size)
    assertEquals("fav_keep", updated.favorites.single().id)
    assertEquals(0, updated.favorites.single().sortOrder)
  }

  @Test
  fun instantSaveWantsFavorite_belowKeepTargetSavesAndTriggersRedDipAmount() {
    // Keep target = 20% of $1,000.00 = $200.00 (20_000 cents).
    // Balance = $230.00 (23_000 cents). Favorite = $70.00 (7_000 cents) -> balance $160.00, dip $40.00.
    val fav = FavoriteEntry(
      id = "fav_game",
      label = "Video Game",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      toAccountId = null,
      categoryId = "cat_wants_entertainment",
      amountCents = 7_000L,
      note = "Steam sale",
      sortOrder = 0,
    )
    val data = sampleData(
      wantsKeepPercent = 20,
      wantsInflowCents = 100_000L,
      wantsBalanceCents = 23_000L,
      favorites = listOf(fav),
    )

    val result = BudgetEntryRules.applyTransaction(
      data = data,
      type = fav.type,
      amountCents = fav.amountCents,
      accountId = fav.accountId,
      toAccountId = fav.toAccountId,
      categoryId = fav.categoryId,
      timestampEpochMillis = epochAt(today),
      note = fav.note,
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

  @Test
  fun partitionFavoritesForScope_keepsOtherAccountFavoritesVisibleInsteadOfHidingThem() {
    val wantsFav = FavoriteEntry(
      id = "fav_wants",
      label = "Morning Coffee",
      type = TransactionType.EXPENSE,
      accountId = "acc_wants",
      categoryId = "cat_wants_fast_food",
      amountCents = 550L,
      sortOrder = 0,
    )
    val needsFav = FavoriteEntry(
      id = "fav_needs",
      label = "Transit Pass",
      type = TransactionType.EXPENSE,
      accountId = "acc_needs",
      categoryId = "cat_needs_bills",
      amountCents = 325L,
      sortOrder = 1,
    )

    // Case 1: Only a Wants favorite exists, while Home is on Needs pill
    val onlyWantsData = sampleData(favorites = listOf(wantsFav))
    val (needsPrimary, needsOther) = FavoritesManager.partitionFavoritesForScope(
      data = onlyWantsData,
      selectedPillId = "acc_needs",
      combinedPillId = "__COMBINED__",
    )
    assertTrue(needsPrimary.isEmpty())
    assertEquals(listOf(wantsFav), needsOther)

    // Case 2: Both accounts have favorites; Needs is prioritized first and Wants appears under Other accounts
    val bothData = sampleData(favorites = listOf(wantsFav, needsFav))
    val (primaryBoth, otherBoth) = FavoritesManager.partitionFavoritesForScope(
      data = bothData,
      selectedPillId = "acc_needs",
      combinedPillId = "__COMBINED__",
    )
    assertEquals(listOf(needsFav), primaryBoth)
    assertEquals(listOf(wantsFav), otherBoth)

    // Case 3: Combined pill returns all favorites in primary list with no secondary section
    val (combinedPrimary, combinedOther) = FavoritesManager.partitionFavoritesForScope(
      data = bothData,
      selectedPillId = "__COMBINED__",
      combinedPillId = "__COMBINED__",
    )
    assertEquals(listOf(wantsFav, needsFav), combinedPrimary)
    assertTrue(combinedOther.isEmpty())
  }
}

