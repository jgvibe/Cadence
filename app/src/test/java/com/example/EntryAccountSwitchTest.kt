package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.FavoriteEntry
import com.example.model.StarterCategories
import com.example.model.TransactionType
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.COMBINED_PILL_ID
import com.example.widget.WidgetLaunchAction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EntryAccountSwitchTest {

  private lateinit var app: Application

  @Before
  fun setup() {
    app = ApplicationProvider.getApplicationContext()
    val repo = LocalJsonRepository(app.applicationContext)
    val seed = BudgetData(
      accounts = listOf(
        Account("acc_needs", "Needs", AccountRole.NEEDS, 1000_00L, 1000_00L, 1000_00L),
        Account("acc_wants", "Wants", AccountRole.WANTS, 500_00L, 500_00L, 500_00L),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-12",
        wantsKeepPercent = 20,
      ),
      favorites = listOf(
        FavoriteEntry(
          id = "fav_income",
          label = "PayPal Payout",
          type = TransactionType.INCOME,
          accountId = "acc_wants",
          categoryId = "cat_income_paypal",
          amountCents = 125_00L,
        ),
        FavoriteEntry(
          id = "fav_transfer",
          label = "Top up Wants",
          type = TransactionType.TRANSFER,
          accountId = "acc_needs",
          toAccountId = "acc_wants",
          amountCents = 50_00L,
        ),
      ),
    )
    runBlocking { repo.save(seed) }
  }

  private fun createLoadedViewModel(): BudgetViewModel {
    val vm = BudgetViewModel(app)
    repeat(20) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (vm.uiState.value is BudgetUiState.Main) return vm
      Thread.sleep(15)
    }
    assertTrue("Expected BudgetUiState.Main", vm.uiState.value is BudgetUiState.Main)
    return vm
  }

  @Test
  fun `tapping account pill resets Income or Transfer to Expense and resets invalid category`() {
    val vm = createLoadedViewModel()

    // Switch to Income + PayPal on Needs
    vm.selectTransactionType(TransactionType.INCOME)
    vm.selectCategory("cat_income_paypal")
    var main = vm.uiState.value as BudgetUiState.Main
    assertEquals(TransactionType.INCOME, main.transactionType)
    assertEquals("cat_income_paypal", main.selectedCategoryId)

    // Tap Wants account pill -> resets to Expense and resets category to Wants default ("None" chip)
    vm.selectAccountPill("acc_wants")
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals("acc_wants", main.selectedPillId)
    assertEquals("acc_wants", main.loggingAccountId)
    assertEquals(TransactionType.EXPENSE, main.transactionType)
    assertEquals("cat_wants", main.selectedCategoryId)
    assertEquals("None", main.categoryChipLabel)

    // Switch to Transfer, then tap Needs account pill -> resets to Expense and Needs default
    vm.selectTransactionType(TransactionType.TRANSFER)
    assertEquals(TransactionType.TRANSFER, (vm.uiState.value as BudgetUiState.Main).transactionType)

    vm.selectAccountPill("acc_needs")
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals("acc_needs", main.selectedPillId)
    assertEquals(TransactionType.EXPENSE, main.transactionType)
    assertEquals("cat_needs", main.selectedCategoryId)
    assertEquals("None", main.categoryChipLabel)

    // Pick Needs Expense subcategory (Groceries), then switch to Wants -> clears/resets invalid Needs category
    vm.selectCategory("cat_needs_groceries")
    assertEquals("Groceries", (vm.uiState.value as BudgetUiState.Main).categoryChipLabel)

    vm.selectAccountPill("acc_wants")
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(TransactionType.EXPENSE, main.transactionType)
    assertEquals("cat_wants", main.selectedCategoryId)
    assertEquals("None", main.categoryChipLabel)
  }

  @Test
  fun `switching logging account in Combined mode resets to Expense and clears invalid category`() {
    val vm = createLoadedViewModel()
    vm.selectAccountPill(COMBINED_PILL_ID)
    vm.selectTransactionType(TransactionType.INCOME)
    vm.selectCategory("cat_income_paypal")

    vm.selectLoggingAccount("acc_wants")
    val main = vm.uiState.value as BudgetUiState.Main
    assertEquals(COMBINED_PILL_ID, main.selectedPillId)
    assertEquals("acc_wants", main.loggingAccountId)
    assertEquals(TransactionType.EXPENSE, main.transactionType)
    assertEquals("cat_wants", main.selectedCategoryId)
    assertEquals("None", main.categoryChipLabel)
  }

  @Test
  fun `favorites preload and widget deep links preserve their intended entry type`() {
    val vm = createLoadedViewModel()

    // Favorite Income preload must keep INCOME + PayPal
    vm.loadFavoriteIntoKeypad("fav_income")
    var main = vm.uiState.value as BudgetUiState.Main
    assertEquals(TransactionType.INCOME, main.transactionType)
    assertEquals("acc_wants", main.loggingAccountId)
    assertEquals("cat_income_paypal", main.selectedCategoryId)

    // Favorite Transfer preload must keep TRANSFER
    vm.loadFavoriteIntoKeypad("fav_transfer")
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(TransactionType.TRANSFER, main.transactionType)

    // Widget + Transfer deep link must keep TRANSFER
    vm.selectAccountPill("acc_needs")
    vm.handleWidgetLaunchAction(WidgetLaunchAction.QuickAddTransfer)
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(TransactionType.TRANSFER, main.transactionType)
  }

  @Test
  fun `favorites preserve user-typed non-zero amount and apply preset amount when numpad is zero`() {
    val vm = createLoadedViewModel()

    // 1. Numpad at $0.00 -> loading favorite applies its default $125.00
    vm.loadFavoriteIntoKeypad("fav_income")
    var main = vm.uiState.value as BudgetUiState.Main
    assertEquals("125.00", main.rawExpression)
    assertTrue(main.isAmountPrefilled)

    // 2. User types a custom non-zero amount ($42.50) -> loading favorite preserves "42.50"
    vm.onClearAmountPressed()
    "42.50".forEach { ch ->
      if (ch == '.') vm.onDecimalPressed() else vm.onDigitPressed(ch)
    }
    vm.loadFavoriteIntoKeypad("fav_income")
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals("42.50", main.rawExpression)
    assertEquals(TransactionType.INCOME, main.transactionType)
    assertEquals("acc_wants", main.loggingAccountId)
    assertEquals("cat_income_paypal", main.selectedCategoryId)

    // 3. Instant-logging a favorite while a non-zero typed amount ($18.75) is on the numpad uses $18.75
    vm.onClearAmountPressed()
    "18.75".forEach { ch ->
      if (ch == '.') vm.onDecimalPressed() else vm.onDigitPressed(ch)
    }
    assertTrue(vm.logFavoriteInstant("fav_income"))
    main = vm.uiState.value as BudgetUiState.Main
    assertEquals(1, main.data.transactions.size)
    assertEquals(1875L, main.data.transactions.first().amountCents)
    assertEquals("", main.rawExpression)
  }
}
