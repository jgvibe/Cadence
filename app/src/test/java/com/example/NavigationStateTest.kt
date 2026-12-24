package com.example

import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.HistoryViewMode
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.NavPillMode
import com.example.model.StarterCategories
import com.example.ui.AccountCardUiModel
import com.example.ui.BudgetUiState
import com.example.ui.MainTab
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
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
        categories = TestCategoryFixtures.defaults(),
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

  @Test
  fun navPillMode_defaultsToActiveExpandedAndRoundTripsAllFiveModes() = runBlocking {
    val state = sampleMainState()
    assertEquals(NavPillMode.ACTIVE_EXPANDED, state.data.settings.navPillMode)
    assertEquals(5, NavPillMode.entries.size)

    val dir = createTempDirectory("cadence_nav_pill_roundtrip").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      for (mode in NavPillMode.entries) {
        val data = state.data.copy(settings = state.data.settings.copy(navPillMode = mode))
        repo.save(data)
        val loaded = repo.load()
        assertEquals(mode, loaded.settings.navPillMode)

        val backupResult = repo.parseAndValidateBackup(repo.exportJsonString(data))
        assertTrue(backupResult is BackupValidationResult.Valid)
        assertEquals(mode, (backupResult as BackupValidationResult.Valid).data.settings.navPillMode)
      }
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun navPillMode_missingOrInvalidInLegacyJsonAndBackup_fallsBackToActiveExpanded() = runBlocking {
    val state = sampleMainState()
    val dir = createTempDirectory("cadence_nav_pill_legacy").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      val root = JSONObject(repo.exportJsonString(state.data))
      root.getJSONObject("settings").remove("navPillMode")

      File(dir, LocalJsonRepository.DEFAULT_FILE_NAME).writeText(root.toString(2), Charsets.UTF_8)
      val loadedLegacy = repo.load()
      assertEquals(NavPillMode.ACTIVE_EXPANDED, loadedLegacy.settings.navPillMode)

      val legacyBackup = repo.parseAndValidateBackup(root.toString(2))
      assertTrue(legacyBackup is BackupValidationResult.Valid)
      assertEquals(NavPillMode.ACTIVE_EXPANDED, (legacyBackup as BackupValidationResult.Valid).data.settings.navPillMode)

      root.getJSONObject("settings").put("navPillMode", "UNKNOWN_MODE")
      val decodedInvalid = repo.decodeBudgetData(root)
      assertEquals(NavPillMode.ACTIVE_EXPANDED, decodedInvalid.settings.navPillMode)

      val invalidBackup = repo.parseAndValidateBackup(root.toString(2))
      assertTrue(invalidBackup is BackupValidationResult.Valid)
      assertEquals(NavPillMode.ACTIVE_EXPANDED, (invalidBackup as BackupValidationResult.Valid).data.settings.navPillMode)
    } finally {
      dir.deleteRecursively()
    }
  }
}
