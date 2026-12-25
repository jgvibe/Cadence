package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.TallyEntry
import com.example.model.ThemeMode
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BudgetWritePathTest {

  private fun seedBudget(): BudgetData = BudgetData(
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
      themeMode = ThemeMode.OLED_BLACK,
    ),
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

  private fun awaitDisk(
    repo: LocalJsonRepository,
    predicate: (BudgetData) -> Boolean,
  ): BudgetData {
    val deadline = System.currentTimeMillis() + 5_000L
    var loaded = repo.loadSync()
    while (!predicate(loaded) && System.currentTimeMillis() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(20)
      loaded = repo.loadSync()
    }
    assertTrue("Timed out waiting for persisted budget state", predicate(loaded))
    return loaded
  }

  private fun concurrentTally(): TallyEntry = TallyEntry(
    id = "tally_concurrent",
    yearMonth = YearMonth.now().toString(),
    amountCents = 500L,
    timestampEpochMillis = 4_000L,
  )

  @Test
  fun saveEntry_routesThroughSerializedWriteAndKeepsConcurrentTally() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    runBlocking { repo.save(seedBudget()) }

    val vm = BudgetViewModel(app)
    awaitMain(vm)
    repo.mutateSync { data -> data.copy(tallyEntries = data.tallyEntries + concurrentTally()) }

    vm.onDigitPressed('5')
    vm.saveEntry()

    val disk = awaitDisk(repo) { it.transactions.size == 1 && it.tallyEntries.any { entry -> entry.id == "tally_concurrent" } }
    assertEquals(500L, disk.transactions.single().amountCents)
    assertEquals("tally_concurrent", disk.tallyEntries.single().id)
  }

  @Test
  fun updateAppearance_routesThroughSerializedWriteAndKeepsConcurrentTally() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    runBlocking { repo.save(seedBudget()) }

    val vm = BudgetViewModel(app)
    awaitMain(vm)
    repo.mutateSync { data -> data.copy(tallyEntries = data.tallyEntries + concurrentTally()) }

    vm.updateThemeMode(ThemeMode.LIGHT)

    val disk = awaitDisk(repo) {
      it.settings.themeMode == ThemeMode.LIGHT && it.tallyEntries.any { entry -> entry.id == "tally_concurrent" }
    }
    assertEquals(ThemeMode.LIGHT, disk.settings.themeMode)
    assertEquals("tally_concurrent", disk.tallyEntries.single().id)
  }

  @Test
  fun confirmBackupRestore_routesThroughSerializedWritePath() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val original = seedBudget()
    runBlocking { repo.save(original) }

    val vm = BudgetViewModel(app)
    awaitMain(vm)

    val restored = original.copy(
      settings = original.settings.copy(themeMode = ThemeMode.LIGHT),
      accounts = original.accounts.map { account ->
        if (account.id == "acc_needs") account.copy(currentBalanceCents = 150_000L) else account
      },
    )
    vm.stageBackupRestore(repo.exportJsonString(restored))
    shadowOf(Looper.getMainLooper()).idle()
    vm.confirmBackupRestore()

    val disk = awaitDisk(repo) {
      it.settings.themeMode == ThemeMode.LIGHT &&
        it.accounts.first { account -> account.id == "acc_needs" }.currentBalanceCents == 150_000L
    }
    assertEquals(ThemeMode.LIGHT, disk.settings.themeMode)
    assertEquals(150_000L, disk.accounts.first { it.id == "acc_needs" }.currentBalanceCents)
  }
}
