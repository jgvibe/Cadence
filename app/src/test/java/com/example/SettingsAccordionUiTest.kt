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
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.domain.SettingsManager
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.navigation.SettingsGearButton
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.CadenceTheme
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class SettingsAccordionUiTest {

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

  private fun setHostContent(viewModel: BudgetViewModel) {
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
                  onUpdateDmzAlertsEnabled = viewModel::updateDmzAlertsEnabled,
                  onUpdateDmzAlertThreeDaysBefore = viewModel::updateDmzAlertThreeDaysBefore,
                  onUpdateDmzAlertDayOf = viewModel::updateDmzAlertDayOf,
                  onUpdateDmzAlertTime = viewModel::updateDmzAlertTime,
                  onDmzAlertPermissionDenied = viewModel::notifyDmzAlertPermissionDenied,
                  onSelectNavPillMode = viewModel::updateNavPillMode,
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
  }

  private fun assertAbsent(tag: String) {
    assertTrue(
      "Expected node with tag '$tag' to be absent while collapsed",
      composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty(),
    )
  }

  @Test
  fun settingsAccordions_startCollapsed_persistAcrossScroll_andResetOnReentry() {
    val viewModel = BudgetViewModel(app)
    setHostContent(viewModel)

    // Enter Settings
    composeRule.onNodeWithTag("home_settings_button").performClick()
    composeRule.waitForIdle()

    // 1. All 6 collapsed accordion rows are visible with expected summaries
    val subcategoryCount = TestCategoryFixtures.defaults().count { it.parentId != null }
    val monthKey = YearMonth.now().toString()
    composeRule.onNodeWithTag("appearance_header_toggle").assertIsDisplayed()
    composeRule.onNodeWithTag("appearance_summary", useUnmergedTree = true)
      .assertTextEquals("OLED Black · Emerald")
    composeRule.onNodeWithTag("nav_pill_header_toggle").assertIsDisplayed()
    composeRule.onNodeWithTag("nav_pill_summary", useUnmergedTree = true)
      .assertTextEquals("Active-Expanded")
    composeRule.onNodeWithTag("budget_alerts_header_toggle").assertIsDisplayed()
    composeRule.onNodeWithTag("budget_alerts_summary", useUnmergedTree = true)
      .assertTextEquals("Keep 20% · Reminders Off")
    composeRule.onNodeWithTag("accounts_categories_header_toggle").assertIsDisplayed()
    composeRule.onNodeWithTag("accounts_categories_summary", useUnmergedTree = true)
      .assertTextEquals("$subcategoryCount categories")
    composeRule.onNodeWithTag("favorites_header_toggle").assertIsDisplayed()
    composeRule.onNodeWithTag("favorites_summary", useUnmergedTree = true)
      .assertTextEquals("None")
    composeRule.onNodeWithTag("backup_data_header_toggle").assertIsDisplayed()
    composeRule.onNodeWithTag("backup_data_summary", useUnmergedTree = true)
      .assertTextEquals("$monthKey · 0 entries")

    // All 6 section bodies start collapsed (including Appearance Live Preview)
    assertAbsent("appearance_live_preview")
    assertAbsent("nav_pill_live_preview")
    assertAbsent("settings_keep_goal_slider")
    assertAbsent("settings_add_account_button")
    assertAbsent("settings_add_category_button")
    assertAbsent("settings_add_favorite_button")
    assertAbsent("export_backup_button")

    // 2. Expand Appearance, Budget & Alerts, and Accounts & Categories (with nested Needs group)
    composeRule.onNodeWithTag("appearance_header_toggle").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("appearance_live_preview").assertIsDisplayed()
    assertTrue(
      "Expected appearance summary to hide when expanded",
      composeRule.onAllNodes(hasTestTag("appearance_summary"), useUnmergedTree = true)
        .fetchSemanticsNodes().isEmpty(),
    )

    composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("budget_alerts_header_toggle"))
    composeRule.onNodeWithTag("budget_alerts_header_toggle").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_keep_goal_slider"))
    composeRule.onNodeWithTag("settings_keep_goal_slider").assertIsDisplayed()

    composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("accounts_categories_header_toggle"))
    composeRule.onNodeWithTag("accounts_categories_header_toggle").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_add_category_button").assertIsDisplayed()

    // Nested Needs category group starts collapsed until explicitly expanded
    assertAbsent("add_subcat_${SettingsManager.CATEGORY_PARENT_NEEDS_ID}")
    composeRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("cat_group_toggle_${SettingsManager.CATEGORY_PARENT_NEEDS_ID}"))
    composeRule.onNodeWithTag("cat_group_toggle_${SettingsManager.CATEGORY_PARENT_NEEDS_ID}").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("add_subcat_${SettingsManager.CATEGORY_PARENT_NEEDS_ID}"))
    composeRule.onNodeWithTag("add_subcat_${SettingsManager.CATEGORY_PARENT_NEEDS_ID}").assertIsDisplayed()

    // 3. Scroll far down to Backup & App Data and back up to Appearance:
    // Appearance stays expanded and Nav Pill stays collapsed (no scroll-reset bug!)
    composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("backup_data_header_toggle"))
    composeRule.onNodeWithTag("backup_data_header_toggle").assertIsDisplayed()

    composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("appearance_header_toggle"))
    composeRule.onNodeWithTag("appearance_live_preview").assertIsDisplayed()
    assertAbsent("nav_pill_live_preview")

    // 4. Leave Settings and return -> everything resets cleanly to collapsed
    composeRule.onNodeWithTag("settings_back_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("home_settings_button").performClick()
    composeRule.waitForIdle()

    assertAbsent("appearance_live_preview")
    assertAbsent("settings_keep_goal_slider")
    assertAbsent("settings_add_account_button")
    assertAbsent("settings_add_category_button")
    assertAbsent("add_subcat_${SettingsManager.CATEGORY_PARENT_NEEDS_ID}")
    composeRule.onNodeWithTag("appearance_summary", useUnmergedTree = true).assertIsDisplayed()
  }
}
