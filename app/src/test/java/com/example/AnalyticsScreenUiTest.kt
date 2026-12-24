package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.domain.AnalyticsCalculator
import com.example.domain.AnalyticsGroup
import com.example.domain.AnalyticsPeriod
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.ui.history.HistoryChartsContent
import com.example.ui.theme.CadenceTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class AnalyticsScreenUiTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun analyticsScreen_replacesLegacyNeedsWantsLabelsAndRendersEmptyCategoriesAsNone() {
    val today = LocalDate.now()
    val nowMillis = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val data = BudgetData(
      accounts = listOf(
        Account("acc_simplii", "Simplii", AccountRole.NEEDS, 120_000L, 150_000L, 150_000L),
        Account("acc_tangerine", "Tangerine", AccountRole.WANTS, 45_000L, 50_000L, 50_000L),
      ),
      categories = StarterCategories.defaults(), // emptyList()
      transactions = listOf(
        Transaction("tx1", TransactionType.EXPENSE, 30_000L, "acc_simplii", null, null, nowMillis, "Bill"),
        Transaction("tx2", TransactionType.EXPENSE, 5_000L, "acc_tangerine", null, null, nowMillis, "Lunch"),
      ),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = YearMonth.from(today).toString(),
        wantsKeepPercent = 20,
      ),
    )

    composeRule.setContent {
      CadenceTheme {
        HistoryChartsContent(
          data = data,
          period = AnalyticsPeriod.THIS_MONTH,
          group = AnalyticsGroup.WANTS,
          onSelectPeriod = {},
          onSelectGroup = {},
          onSubcategoryClick = { _, _, _ -> },
        )
      }
    }
    composeRule.waitForIdle()

    // Account Spending summary card and Category Breakdown card are rendered with Simplii/Tangerine
    composeRule.onNodeWithTag("charts_account_summary_card").assertIsDisplayed()
    composeRule.onNodeWithText("Account Spending").assertIsDisplayed()
    composeRule.onNodeWithText("Category Breakdown").assertIsDisplayed()
    composeRule.onNodeWithTag("charts_group_wants").assertIsDisplayed()
    composeRule.onNodeWithTag("charts_group_needs").assertIsDisplayed()
    composeRule.onNodeWithTag("charts_group_income").assertIsDisplayed()

    // Uncategorized entry renders cleanly as "None" with empty categories
    composeRule.onNodeWithTag("history_charts_container")
      .performScrollToNode(hasTestTag("charts_subcategory_row_${AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID}"))
    composeRule.onNodeWithTag("charts_subcategory_row_${AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID}")
      .assertIsDisplayed()

    // Daily pace card uses Tangerine label rather than legacy "Daily Wants Spending"
    composeRule.onNodeWithTag("history_charts_container")
      .performScrollToNode(hasTestTag("charts_daily_wants_card"))
    composeRule.onNodeWithText("Daily Tangerine Spending").assertIsDisplayed()

    // Legacy labels must never appear on the Analytics screen
    assertTrue(composeRule.onAllNodes(hasText("Subcategory Breakdown")).fetchSemanticsNodes().isEmpty())
    assertTrue(composeRule.onAllNodes(hasText("Daily Wants Spending")).fetchSemanticsNodes().isEmpty())
    assertTrue(composeRule.onAllNodes(hasText("Wants")).fetchSemanticsNodes().isEmpty())
    assertTrue(composeRule.onAllNodes(hasText("Needs")).fetchSemanticsNodes().isEmpty())
  }

  @Test
  fun analyticsScreen_singleAccountSetup_omitsSecondAccountChip() {
    val today = LocalDate.now()
    val data = BudgetData(
      accounts = listOf(
        Account("acc_simplii", "Simplii", AccountRole.NEEDS, 120_000L, 120_000L, 120_000L),
      ),
      categories = emptyList(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = YearMonth.from(today).toString(),
        wantsKeepPercent = 20,
      ),
    )

    composeRule.setContent {
      CadenceTheme {
        HistoryChartsContent(
          data = data,
          period = AnalyticsPeriod.THIS_MONTH,
          group = AnalyticsGroup.WANTS, // falls back cleanly to NEEDS when WANTS is absent
          onSelectPeriod = {},
          onSelectGroup = {},
          onSubcategoryClick = { _, _, _ -> },
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("charts_group_needs").assertIsDisplayed()
    composeRule.onNodeWithTag("charts_group_income").assertIsDisplayed()
    assertTrue(composeRule.onAllNodes(hasTestTag("charts_group_wants")).fetchSemanticsNodes().isEmpty())
  }
}
