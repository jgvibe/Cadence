package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.CaughtNotification
import com.example.model.CaughtNotificationOrigin
import com.example.model.NotificationActionType
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchtowerCaughtNotificationLaunchTest {

  private fun seedBudget(caught: CaughtNotification): BudgetData = BudgetData(
    accounts = listOf(
      Account("acc_needs", "Simplii", AccountRole.NEEDS, 200_000L, 200_000L, 200_000L),
      Account("acc_wants", "Tangerine", AccountRole.WANTS, 100_000L, 100_000L, 100_000L),
    ),
    categories = TestCategoryFixtures.defaults(),
    transactions = emptyList(),
    settings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = YearMonth.now().toString(),
      wantsKeepPercent = 20,
    ),
    caughtNotifications = listOf(caught),
  )

  private fun awaitMain(vm: BudgetViewModel): BudgetUiState.Main {
    val deadline = System.currentTimeMillis() + 5_000L
    while (vm.uiState.value !is BudgetUiState.Main && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
    }
    val state = vm.uiState.value
    assertTrue("Timed out waiting for BudgetUiState.Main", state is BudgetUiState.Main)
    return state as BudgetUiState.Main
  }

  @Test
  fun coldStartCaughtNotificationTap_isReplayAfterLoadDataCompletes() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val caught = CaughtNotification(
      id = "caught_cold_start",
      ruleId = "rule_inbox",
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      rawTitle = "Card Alert",
      rawBody = "You spent $12.34 at Loblaws",
      parsedAmount = 12.34,
      suggestedLabel = "Loblaws",
      actionType = NotificationActionType.INBOX,
      defaultAccountId = "acc_needs",
      defaultCategoryId = "cat_needs_groceries",
      timestampMillis = 1_700_000_000_000L,
      handled = false,
      origin = CaughtNotificationOrigin.RULE_INBOX,
    )
    runBlocking { LocalJsonRepository(app).save(seedBudget(caught)) }

    val vm = BudgetViewModel(app)
    vm.handleCaughtNotification(caught.id)

    val deadline = System.currentTimeMillis() + 5_000L
    var main: BudgetUiState.Main? = null
    while (System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      val state = vm.uiState.value
      if (state is BudgetUiState.Main && state.caughtNotificationConfirm?.id == caught.id) {
        main = state
        break
      }
      Thread.sleep(20)
    }

    assertNotNull(main)
    assertEquals(caught.id, main!!.caughtNotificationConfirm?.id)
  }

  @Test
  fun wizardBillCaughtNotification_roundsParsedAmountToNearestCent() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val caught = CaughtNotification(
      id = "caught_wizard_bill",
      ruleId = "rule_wizard",
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      rawTitle = "Bill Alert",
      rawBody = "Hydro bill $19.99 due",
      parsedAmount = 19.99,
      suggestedLabel = "Hydro",
      actionType = NotificationActionType.WIZARD_BILL,
      defaultAccountId = "acc_needs",
      defaultCategoryId = "cat_needs_bills",
      timestampMillis = 1_700_000_000_000L,
      handled = false,
      origin = CaughtNotificationOrigin.RULE_INBOX,
    )
    runBlocking { LocalJsonRepository(app).save(seedBudget(caught)) }

    val vm = BudgetViewModel(app)
    awaitMain(vm)
    vm.handleCaughtNotification(caught.id)
    shadowOf(Looper.getMainLooper()).idle()

    val main = vm.uiState.value as BudgetUiState.Main
    assertTrue(main.isRecurringWizardOpen)
    assertEquals(1_999L, main.wizardInitialAmountCents)
    assertEquals(caught.id, main.activeCaughtNotificationId)
  }

  @Test
  fun handleCaughtNotification_reloadsDiskWhenMainUiIsMissingCaughtId() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val caught = CaughtNotification(
      id = "caught_late_disk",
      ruleId = "rule_inbox",
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      rawTitle = "Card Alert",
      rawBody = "You spent $8.00 at Shoppers",
      parsedAmount = 8.00,
      suggestedLabel = "Shoppers",
      actionType = NotificationActionType.INBOX,
      defaultAccountId = "acc_needs",
      defaultCategoryId = "cat_needs_groceries",
      timestampMillis = 1_700_000_000_000L,
      handled = false,
      origin = CaughtNotificationOrigin.RULE_INBOX,
    )
    val repo = LocalJsonRepository(app)
    runBlocking { repo.save(seedBudget(caught).copy(caughtNotifications = emptyList())) }

    val vm = BudgetViewModel(app)
    awaitMain(vm)
    assertTrue((vm.uiState.value as BudgetUiState.Main).data.caughtNotifications.none { it.id == caught.id })

    repo.mutateSync { data -> data.copy(caughtNotifications = listOf(caught)) }
    vm.handleCaughtNotification(caught.id)

    val deadline = System.currentTimeMillis() + 5_000L
    var main: BudgetUiState.Main? = null
    while (System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      val state = vm.uiState.value
      if (state is BudgetUiState.Main && state.caughtNotificationConfirm?.id == caught.id) {
        main = state
        break
      }
      Thread.sleep(20)
    }

    assertNotNull(main)
    assertEquals(caught.id, main!!.caughtNotificationConfirm?.id)
  }
}
