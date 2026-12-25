package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.domain.FavoriteMutationResult
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.model.TransactionType
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.COMBINED_PILL_ID
import com.example.ui.home.HomeScreen
import com.example.ui.navigation.SettingsGearButton
import com.example.ui.settings.SettingsScreen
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
class SettingsToHomeFavoritesUiTest {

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
              id = "acc_needs",
              name = "Needs",
              role = AccountRole.NEEDS,
              currentBalanceCents = 100_000L,
              startOfMonthBalanceCents = 100_000L,
              monthInflowCents = 100_000L,
            ),
            Account(
              id = "acc_wants",
              name = "Wants",
              role = AccountRole.WANTS,
              currentBalanceCents = 50_000L,
              startOfMonthBalanceCents = 50_000L,
              monthInflowCents = 50_000L,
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
  fun favoritesCreatedInSettings_immediatelyAppearInHomeFavoritesSheet_forSameAndOtherAccounts() {
    val viewModel = BudgetViewModel(app)

    composeRule.setContent {
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      val appearance by viewModel.appearance.collectAsStateWithLifecycle()
      CadenceTheme(appearance = appearance) {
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
              onAddFavorite = viewModel::addFavorite,
              onUndoTransaction = viewModel::undoTransaction,
              onDismissFeedbackDialog = viewModel::dismissFeedbackDialog,
              modifier = Modifier.fillMaxSize(),
            )

            if (!main.isSettingsOpen) {
              SettingsGearButton(
                onClick = viewModel::openSettings,
                appearance = appearance,
                modifier = Modifier
                  .align(Alignment.BottomEnd)
                  .padding(end = 16.dp, bottom = 4.dp),
              )
            }

            if (main.isSettingsOpen) {
              Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize(),
              ) {
                SettingsScreen(
                  state = main,
                  onSelectThemeMode = viewModel::updateThemeMode,
                  onSelectAccentPreset = viewModel::updateAccentPreset,
                  onSelectCardStyle = viewModel::updateCardStyle,
                  onSelectCornerStyle = viewModel::updateCornerStyle,
                  onSelectAmountFontStyle = viewModel::updateAmountFontStyle,
                  onResetAppearance = viewModel::resetAppearance,
                  onUpdateWantsKeepPercent = viewModel::updateSettingsWantsKeepPercent,
                  onAddSubcategory = viewModel::addSubcategory,
                  onRenameSubcategory = viewModel::renameSubcategory,
                  onDeleteSubcategory = viewModel::deleteSubcategory,
                  onEditAccount = viewModel::editAccount,
                  onAddFavorite = viewModel::addFavorite,
                  onUpdateFavorite = viewModel::updateFavorite,
                  onMoveFavorite = viewModel::moveFavorite,
                  onDeleteFavorite = viewModel::deleteFavorite,
                  onPreviewMonthRollover = viewModel::showRolloverPreview,
                  onExportBackup = {},
                  onImportBackup = {},
                  onConfirmBackupRestore = viewModel::confirmBackupRestore,
                  onDismissBackupRestore = viewModel::dismissBackupRestore,
                  onDismissBackupError = viewModel::dismissBackupError,
                  onResetOnboarding = viewModel::resetOnboarding,
                  onBack = viewModel::closeSettings,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }
          }
        }
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000L) {
      composeRule.onAllNodes(hasTestTag("home_settings_button")).fetchSemanticsNodes().isNotEmpty()
    }

    // 1. Go to Settings while Home is on the Needs pill
    composeRule.onNodeWithTag("home_settings_button").performClick()
    composeRule.waitForIdle()

    // 2. Create a Favorite on Wants (different account from active Needs pill) and one on Needs
    var wantsFavoriteId = ""
    composeRule.runOnIdle {
      val wantsResult = viewModel.addFavorite(
        label = "Morning Latte",
        type = TransactionType.EXPENSE,
        accountId = "acc_wants",
        toAccountId = null,
        categoryId = "cat_dining",
        amountCents = 575L,
        note = "Oat milk",
      )
      assertTrue("Expected Success for Wants favorite", wantsResult is FavoriteMutationResult.Success)
      wantsFavoriteId = requireNotNull((wantsResult as FavoriteMutationResult.Success).favorite).id

      val needsResult = viewModel.addFavorite(
        label = "Transit Pass",
        type = TransactionType.EXPENSE,
        accountId = "acc_needs",
        toAccountId = null,
        categoryId = "cat_transport",
        amountCents = 335L,
        note = "",
      )
      assertTrue("Expected Success for Needs favorite", needsResult is FavoriteMutationResult.Success)
    }
    composeRule.waitForIdle()

    // Confirm both favorites appear in Settings once the Favorites accordion is expanded
    composeRule.onNodeWithTag("favorites_header_toggle").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Morning Latte").assertIsDisplayed()
    composeRule.onNodeWithText("Transit Pass").assertIsDisplayed()

    // 3. Return to Home screen
    composeRule.onNodeWithTag("settings_back_button").performClick()
    composeRule.waitForIdle()

    // 4. Click "★ Favorites" on Home (still on Needs pill)
    composeRule.onNodeWithTag("favorites_toggle_button").performClick()
    composeRule.waitForIdle()

    // 5. Both the active-account favorite AND the other-account favorite MUST show up immediately
    composeRule.onNodeWithTag("favorites_sheet_title").assertIsDisplayed()
    composeRule.onNodeWithText("Transit Pass").assertIsDisplayed()
    composeRule.onNodeWithTag("favorites_other_accounts_header").assertIsDisplayed()
    composeRule.onNodeWithText("Morning Latte").assertIsDisplayed()

    // 6. Switch Home to Combined pill and confirm both appear without "Other accounts" header
    composeRule.runOnIdle {
      viewModel.selectAccountPill(COMBINED_PILL_ID)
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithText("Transit Pass").assertIsDisplayed()
    composeRule.onNodeWithText("Morning Latte").assertIsDisplayed()
    assertTrue(
      "Combined scope should not show Other accounts header",
      composeRule.onAllNodes(hasTestTag("favorites_other_accounts_header")).fetchSemanticsNodes().isEmpty(),
    )

    // 7. Tap the pencil button on the Wants favorite while in Combined scope:
    // keeps Combined selected while setting loggingAccountId to acc_wants and prefilling 5.75
    composeRule.onNodeWithTag("favorite_load_$wantsFavoriteId").performClick()
    composeRule.waitForIdle()

    val mainAfterLoad = viewModel.uiState.value as BudgetUiState.Main
    assertEquals(COMBINED_PILL_ID, mainAfterLoad.selectedPillId)
    assertEquals("acc_wants", mainAfterLoad.loggingAccountId)
    assertEquals("5.75", mainAfterLoad.rawExpression)
  }
}
