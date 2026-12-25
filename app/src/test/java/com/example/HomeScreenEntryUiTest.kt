package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.domain.FavoriteMutationResult
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.COMBINED_PILL_ID
import com.example.ui.home.HomeScreen
import com.example.ui.theme.CadenceTheme
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class HomeScreenEntryUiTest {

  @get:Rule
  val composeRule = createComposeRule()

  private lateinit var app: Application

  @Before
  fun seedData() {
    app = ApplicationProvider.getApplicationContext()
    val repo = LocalJsonRepository(app)
    runBlocking {
      repo.save(
        BudgetData(
          accounts = listOf(
            Account(
              id = "acc_simplii",
              name = "Simplii",
              role = AccountRole.NEEDS,
              currentBalanceCents = 120_000L,
              startOfMonthBalanceCents = 120_000L,
              monthInflowCents = 120_000L,
            ),
            Account(
              id = "acc_tangerine",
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
            activeMonthKey = YearMonth.now().toString(),
            wantsKeepPercent = 20,
          ),
          favorites = emptyList(),
        ),
      )
    }
  }

  @Test
  fun homeScreen_rendersFlippedNumpadRowsAndBucketPills() {
    val viewModel = BudgetViewModel(app)

    composeRule.setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      CadenceTheme {
        val main = uiState as? BudgetUiState.Main
        if (main != null) {
          Box(modifier = Modifier.fillMaxSize()) {
            HomeScreen(
              state = main,
              onSelectAccountPill = viewModel::selectAccountPill,
              onSelectLoggingAccount = viewModel::selectLoggingAccount,
              onSelectTransactionType = viewModel::selectTransactionType,
              onSelectTransferFrom = viewModel::selectTransferFrom,
              onSelectTransferTo = viewModel::selectTransferTo,
              onSwapTransferAccounts = viewModel::swapTransferAccounts,
              onDigitPressed = viewModel::onDigitPressed,
              onDecimalPressed = viewModel::onDecimalPressed,
              onBackspacePressed = viewModel::onBackspacePressed,
              onClearAmountPressed = viewModel::onClearAmountPressed,
              onSelectCategory = viewModel::selectCategory,
              onSelectDate = viewModel::selectDate,
              onUpdateNote = viewModel::updateNote,
              onSaveEntry = viewModel::saveEntry,
              onLogFavoriteInstant = viewModel::logFavoriteInstant,
              onLoadFavoriteIntoKeypad = viewModel::loadFavoriteIntoKeypad,
              onAddFavorite = { _, _, _, _, _, _, _ -> FavoriteMutationResult.EmptyLabel },
              onUndoTransaction = viewModel::undoTransaction,
              onDismissFeedbackDialog = viewModel::dismissFeedbackDialog,
            )
          }
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      viewModel.uiState.value is BudgetUiState.Main
    }
    composeRule.waitForIdle()

    // Account bucket pills + lower metadata pills render
    composeRule.onNodeWithTag("account_pill_simplii").assertIsDisplayed()
    composeRule.onNodeWithTag("account_pill_tangerine").assertIsDisplayed()
    composeRule.onNodeWithTag("account_pill_combined").assertIsDisplayed()
    composeRule.onNodeWithTag("subcategory_chip").assertIsDisplayed()
    composeRule.onNodeWithTag("date_chip").assertIsDisplayed()
    composeRule.onNodeWithTag("note_chip").assertIsDisplayed()

    // Verify switching account pills still updates selection properly
    composeRule.onNodeWithTag("account_pill_tangerine").performClick()
    composeRule.waitForIdle()
    assertEquals("acc_tangerine", (viewModel.uiState.value as BudgetUiState.Main).selectedPillId)

    composeRule.onNodeWithTag("account_pill_combined").performClick()
    composeRule.waitForIdle()
    assertEquals(COMBINED_PILL_ID, (viewModel.uiState.value as BudgetUiState.Main).selectedPillId)

    // Verify flipped numpad order:
    // Row 1: 1, 2, 3
    // Row 2: 4, 5, 6
    // Row 3: 7, 8, 9
    // Row 4: ., 0, backspace
    val b1 = composeRule.onNodeWithTag("numpad_key_1").getUnclippedBoundsInRoot()
    val b2 = composeRule.onNodeWithTag("numpad_key_2").getUnclippedBoundsInRoot()
    val b3 = composeRule.onNodeWithTag("numpad_key_3").getUnclippedBoundsInRoot()
    val b4 = composeRule.onNodeWithTag("numpad_key_4").getUnclippedBoundsInRoot()
    val b5 = composeRule.onNodeWithTag("numpad_key_5").getUnclippedBoundsInRoot()
    val b6 = composeRule.onNodeWithTag("numpad_key_6").getUnclippedBoundsInRoot()
    val b7 = composeRule.onNodeWithTag("numpad_key_7").getUnclippedBoundsInRoot()
    val b8 = composeRule.onNodeWithTag("numpad_key_8").getUnclippedBoundsInRoot()
    val b9 = composeRule.onNodeWithTag("numpad_key_9").getUnclippedBoundsInRoot()
    val bDec = composeRule.onNodeWithTag("numpad_key_decimal").getUnclippedBoundsInRoot()
    val b0 = composeRule.onNodeWithTag("numpad_key_0").getUnclippedBoundsInRoot()
    val bBack = composeRule.onNodeWithTag("numpad_key_backspace").getUnclippedBoundsInRoot()

    // Horizontal order within each row
    assertTrue(b1.left < b2.left && b2.left < b3.left)
    assertTrue(b4.left < b5.left && b5.left < b6.left)
    assertTrue(b7.left < b8.left && b8.left < b9.left)
    assertTrue(bDec.left < b0.left && b0.left < bBack.left)

    // Vertical order across rows (1-2-3 top, 4-5-6 middle, 7-8-9 bottom, ./0/back below)
    assertEquals(b1.top, b2.top)
    assertEquals(b2.top, b3.top)
    assertEquals(b4.top, b5.top)
    assertEquals(b5.top, b6.top)
    assertEquals(b7.top, b8.top)
    assertEquals(b8.top, b9.top)
    assertEquals(bDec.top, b0.top)
    assertEquals(b0.top, bBack.top)

    assertTrue("Expected row 1-2-3 above row 4-5-6", b1.top < b4.top)
    assertTrue("Expected row 4-5-6 above row 7-8-9", b4.top < b7.top)
    assertTrue("Expected row 7-8-9 above row ./0/backspace", b7.top < b0.top)

    val referenceHeight = b1.bottom - b1.top
    listOf(b1, b2, b3, b4, b5, b6, b7, b8, b9, bDec, b0, bBack).forEach { bounds ->
      assertEquals(referenceHeight, bounds.bottom - bounds.top)
    }
  }
}
