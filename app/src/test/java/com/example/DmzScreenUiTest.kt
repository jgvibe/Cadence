package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertTrue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.dmz.DmzScreen
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class DmzScreenUiTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var app: Application
  private val today = LocalDate.now()

  @Before
  fun seedData() {
    app = ApplicationProvider.getApplicationContext()
    val repo = LocalJsonRepository(app)
    runBlocking {
      repo.save(
        BudgetData(
          accounts = listOf(
            Account(
              id = "acc_wants",
              name = "Tangerine",
              role = AccountRole.WANTS,
              currentBalanceCents = 60_000L,
              startOfMonthBalanceCents = 60_000L,
              monthInflowCents = 60_000L,
            ),
          ),
          categories = TestCategoryFixtures.defaults(),
          transactions = emptyList(),
          settings = AppSettings(
            onboardingComplete = true,
            activeMonthKey = BudgetMathCalculator.currentMonthKey(today),
            wantsKeepPercent = 20,
          ),
          dmzItems = listOf(
            DmzItem(
              id = "bnpl_multi",
              type = DmzItemType.BNPL,
              name = "Desk Lamp",
              provider = "PayPal",
              accountId = "acc_wants",
              categoryId = "cat_wants_online_shopping",
              anchorDate = today,
              nextDueDate = today,
              intervalCount = 1,
              intervalUnit = DmzIntervalUnit.MONTHS,
              baseAmountCents = 3_333L,
              currentDueAmountCents = 3_333L,
              remainingCount = 2,
              remainingTotalCents = 6_667L,
              hasInterest = true,
            ),
            DmzItem(
              id = "bnpl_final",
              type = DmzItemType.BNPL,
              name = "Final Payment",
              provider = "Affirm",
              accountId = "acc_wants",
              categoryId = null,
              anchorDate = today.plusDays(3),
              nextDueDate = today.plusDays(3),
              intervalCount = 1,
              intervalUnit = DmzIntervalUnit.MONTHS,
              baseAmountCents = 3_334L,
              currentDueAmountCents = 3_334L,
              remainingCount = 1,
              remainingTotalCents = 3_334L,
            ),
            DmzItem(
              id = "bill_rent",
              type = DmzItemType.BILL,
              name = "Internet",
              provider = "Rogers",
              accountId = "acc_wants",
              categoryId = "cat_needs_bills",
              anchorDate = today.plusDays(5),
              nextDueDate = today.plusDays(5),
              intervalCount = 1,
              intervalUnit = DmzIntervalUnit.MONTHS,
              baseAmountCents = 8_500L,
              currentDueAmountCents = 8_500L,
            ),
          ),
        ),
      )
    }
  }

  @Test
  fun dmzCards_showRemainingBalanceOnlyForMultiInstallmentPlans() {
    val viewModel = BudgetViewModel(app)

    composeRule.setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      CadenceTheme {
        val main = uiState as? BudgetUiState.Main
        if (main != null) {
          Box(modifier = Modifier.fillMaxSize()) {
            DmzScreen(
              state = main,
              onPayAndLog = { _, _ -> true },
              onSaveEdit = { _, _ -> },
              onDelete = {},
            )
          }
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      val main = viewModel.uiState.value as? BudgetUiState.Main
      main != null && main.dmzSortedItems.size == 3
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("dmz_bills_list")
      .performScrollToNode(hasTestTag("dmz_item_card_bnpl_multi"))
    composeRule.onNodeWithTag("dmz_item_amount_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithText(CurrencyFormatter.formatCad(3_333L)).assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_item_remaining_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithText("2 left · ${CurrencyFormatter.formatCad(6_667L)} remaining").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_remaining_count_badge_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_next_payment_strip_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_provider_badge_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithText("PayPal").assertIsDisplayed()
    composeRule.onNodeWithText("PayPal BNPL").assertDoesNotExist()
    composeRule.onNodeWithTag("dmz_interest_badge_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_pay_button_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_edit_button_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_delete_button_bnpl_multi").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_schedule_toggle_bnpl_multi").assertIsDisplayed()

    composeRule.onNodeWithTag("dmz_bills_list")
      .performScrollToNode(hasTestTag("dmz_item_card_bnpl_final"))
    composeRule.onNodeWithTag("dmz_item_amount_bnpl_final").assertIsDisplayed()
    composeRule.onNodeWithText("Affirm").assertIsDisplayed()
    composeRule.onNodeWithText("Affirm BNPL").assertDoesNotExist()
    composeRule.onNodeWithTag("dmz_next_payment_strip_bnpl_final").assertIsDisplayed()
    assertTrue(
      composeRule.onAllNodes(hasTestTag("dmz_item_remaining_bnpl_final")).fetchSemanticsNodes().isEmpty(),
    )

    composeRule.onNodeWithTag("dmz_bills_list")
      .performScrollToNode(hasTestTag("dmz_item_card_bill_rent"))
    composeRule.onNodeWithTag("dmz_item_amount_bill_rent").assertIsDisplayed()
    composeRule.onNodeWithTag("dmz_next_payment_strip_bill_rent").assertIsDisplayed()
    assertTrue(
      composeRule.onAllNodes(hasTestTag("dmz_item_remaining_bill_rent")).fetchSemanticsNodes().isEmpty(),
    )
  }
}
