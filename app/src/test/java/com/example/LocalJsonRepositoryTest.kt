package com.example

import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.CategoryKind
import com.example.model.StarterCategories
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalJsonRepositoryTest {

  @Test
  fun `first load creates starter categories and defaults onboardingComplete to false`() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_test").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)
      val loaded = repo.load()

      assertFalse(loaded.settings.onboardingComplete)
      assertEquals(20, loaded.settings.wantsKeepPercent)
      assertTrue(loaded.accounts.isEmpty())
      assertTrue(loaded.transactions.isEmpty())

      val parents = loaded.categories.filter { it.parentId == null }
      assertEquals(0, parents.size)
      assertEquals(0, loaded.categories.size)
      assertTrue(File(tempDir, LocalJsonRepository.DEFAULT_FILE_NAME).exists())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `save and reload preserves accounts and settings with exact integer cents`() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_test_rw").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)
      val original = BudgetData(
        accounts = listOf(
          Account("a1", "Needs", AccountRole.NEEDS, 123456L, 123456L, 123456L),
          Account("a2", "Wants", AccountRole.WANTS, 50000L, 50000L, 50000L),
        ),
        categories = StarterCategories.defaults(),
        transactions = emptyList(),
        settings = AppSettings(
          onboardingComplete = true,
          activeMonthKey = "2026-12",
          wantsKeepPercent = 35,
        ),
      )

      repo.save(original)
      val reloaded = repo.load()

      assertTrue(reloaded.settings.onboardingComplete)
      assertEquals(35, reloaded.settings.wantsKeepPercent)
      assertEquals("2026-12", reloaded.settings.activeMonthKey)
      assertEquals(2, reloaded.accounts.size)
      assertEquals(123456L, reloaded.accounts[0].currentBalanceCents)
      assertEquals(AccountRole.WANTS, reloaded.accounts[1].role)
      assertEquals(50000L, reloaded.accounts[1].monthInflowCents)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `save rejects persisting more than two accounts`() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_test_cap").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)
      val threeAccounts = BudgetData(
        accounts = listOf(
          Account("a1", "Simplii", AccountRole.NEEDS, 10000L, 10000L, 10000L),
          Account("a2", "Tangerine", AccountRole.WANTS, 20000L, 20000L, 20000L),
          Account("a3", "Extra", AccountRole.OTHER, 30000L, 30000L, 30000L),
        ),
        categories = StarterCategories.defaults(),
        transactions = emptyList(),
        settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-12"),
      )

      var threw = false
      try {
        repo.save(threeAccounts)
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Expected IllegalArgumentException when saving >2 accounts", threw)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun `parseAndValidateBackup rejects backups with more than two accounts`() {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_test_backup_cap").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)
      val threeAccountData = BudgetData(
        accounts = listOf(
          Account("a1", "Simplii", AccountRole.NEEDS, 10000L, 10000L, 10000L),
          Account("a2", "Tangerine", AccountRole.WANTS, 20000L, 20000L, 20000L),
          Account("a3", "Extra", AccountRole.OTHER, 30000L, 30000L, 30000L),
        ),
        categories = StarterCategories.defaults(),
        transactions = emptyList(),
        settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-12"),
      )
      val json = repo.exportJsonString(threeAccountData)
      val result = repo.parseAndValidateBackup(json)
      assertTrue(result is BackupValidationResult.Invalid)
    } finally {
      tempDir.deleteRecursively()
    }
  }
}
