package com.example

import com.example.domain.HistoryViewMode
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.ui.AccountCardUiModel
import com.example.ui.BudgetUiState
import com.example.ui.MainTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NavigationStateTest {

  private fun sampleMainState(): BudgetUiState.Main {
    val account = Account(
      id = "acc_wants",
      name = "Wants",
      role = AccountRole.WANTS,
      currentBalanceCents = 50_000L,
      startOfMonthBalanceCents = 50_000L,
      monthInflowCents = 50_000L,
    )
    return BudgetUiState.Main(
      data = BudgetData(
        accounts = listOf(account),
        categories = StarterCategories.defaults(),
        transactions = emptyList(),
        settings = AppSettings(
          onboardingComplete = true,
          activeMonthKey = "2026-12",
          wantsKeepPercent = 20,
        ),
      ),
      accountCards = listOf(AccountCardUiModel(account = account)),
      totalBalanceCents = 50_000L,
      activeMonthName = "December",
      daysRemainingInMonth = 12,
      selectedPillId = account.id,
      loggingAccountId = account.id,
    )
  }

  @Test
  fun mainTab_hasThreePagerPagesWithDmzLeftHomeCenterDefaultAndHistoryRight() {
    assertEquals(listOf(MainTab.DMZ, MainTab.HOME, MainTab.HISTORY), MainTab.entries)
    assertEquals(0, MainTab.DMZ.ordinal)
    assertEquals(1, MainTab.HOME.ordinal)
    assertEquals(2, MainTab.HISTORY.ordinal)
  }

  @Test
  fun mainState_defaultsToHomeWithSettingsOverlayClosed() {
    val state = sampleMainState()
    assertEquals(MainTab.HOME, state.selectedTab)
    assertFalse(state.isSettingsOpen)
  }

  @Test
  fun togglingSettingsOverlayOrSwipingTabs_preservesHomeDraftsAndHistoryMode() {
    val withDrafts = sampleMainState().copy(
      rawExpression = "14.25",
      noteText = "Coffee",
      historyViewMode = HistoryViewMode.CHARTS,
      selectedTab = MainTab.HISTORY,
    )

    val settingsOpened = withDrafts.copy(isSettingsOpen = true)
    assertTrue(settingsOpened.isSettingsOpen)
    assertEquals(MainTab.HISTORY, settingsOpened.selectedTab)
    assertEquals("14.25", settingsOpened.rawExpression)
    assertEquals("Coffee", settingsOpened.noteText)
    assertEquals(HistoryViewMode.CHARTS, settingsOpened.historyViewMode)

    val settingsClosed = settingsOpened.copy(isSettingsOpen = false)
    assertFalse(settingsClosed.isSettingsOpen)
    assertEquals(MainTab.HISTORY, settingsClosed.selectedTab)
    assertEquals("14.25", settingsClosed.rawExpression)
    assertEquals("Coffee", settingsClosed.noteText)
    assertEquals(HistoryViewMode.CHARTS, settingsClosed.historyViewMode)
  }
}
