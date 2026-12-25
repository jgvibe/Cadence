package com.example

import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.model.AccentPreset
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AmountFontStyle
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.CardStyle
import com.example.model.CornerStyle
import com.example.model.StarterCategories
import com.example.model.ThemeMode
import com.example.model.Transaction
import com.example.model.TransactionType
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage41AppearanceTest {

  private fun baseData(
    settings: AppSettings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = "2026-12",
      wantsKeepPercent = 20,
    ),
  ): BudgetData = BudgetData(
    accounts = listOf(
      Account(
        id = "acc_needs",
        name = "Needs",
        role = AccountRole.NEEDS,
        currentBalanceCents = 120_000L,
        startOfMonthBalanceCents = 150_000L,
        monthInflowCents = 150_000L,
      ),
      Account(
        id = "acc_wants",
        name = "Wants",
        role = AccountRole.WANTS,
        currentBalanceCents = 49_600L,
        startOfMonthBalanceCents = 50_000L,
        monthInflowCents = 50_000L,
      ),
    ),
    categories = TestCategoryFixtures.defaults(),
    transactions = listOf(
      Transaction(
        id = "tx_1",
        type = TransactionType.EXPENSE,
        amountCents = 400L,
        accountId = "acc_wants",
        toAccountId = null,
        categoryId = "cat_wants",
        timestampEpochMillis = 1_765_000_000_000L,
        note = "Coffee",
      ),
    ),
    settings = settings,
  )

  private fun stripAppearanceFields(json: String): String {
    val root = JSONObject(json)
    val settings = root.getJSONObject("settings")
    settings.remove("themeMode")
    settings.remove("accentPreset")
    settings.remove("cardStyle")
    settings.remove("cornerStyle")
    settings.remove("amountFontStyle")
    return root.toString(2)
  }

  @Test
  fun appSettingsDefaults_matchPriorLook() {
    val defaults = AppSettings(
      onboardingComplete = false,
      activeMonthKey = "2026-12",
      wantsKeepPercent = 20,
    )
    assertEquals(ThemeMode.OLED_BLACK, defaults.themeMode)
    assertEquals(AccentPreset.EMERALD, defaults.accentPreset)
    assertEquals(CardStyle.MINIMAL, defaults.cardStyle)
    assertEquals(CornerStyle.BALANCED, defaults.cornerStyle)
    assertEquals(AmountFontStyle.TABULAR_MONO, defaults.amountFontStyle)
  }

  @Test
  fun legacyLocalJson_missingAppearanceFields_loadsWithDefaultsWithoutWipe() = runBlocking {
    val dir = createTempDirectory("cadence_legacy_appearance").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      val original = baseData()
      val legacyJson = stripAppearanceFields(repo.exportJsonString(original))
      File(dir, LocalJsonRepository.DEFAULT_FILE_NAME).writeText(legacyJson, Charsets.UTF_8)

      val loaded = repo.load()

      assertEquals(ThemeMode.OLED_BLACK, loaded.settings.themeMode)
      assertEquals(AccentPreset.EMERALD, loaded.settings.accentPreset)
      assertEquals(CardStyle.MINIMAL, loaded.settings.cardStyle)
      assertEquals(CornerStyle.BALANCED, loaded.settings.cornerStyle)
      assertEquals(AmountFontStyle.TABULAR_MONO, loaded.settings.amountFontStyle)
      assertTrue(loaded.settings.onboardingComplete)
      assertEquals(2, loaded.accounts.size)
      assertEquals(120_000L, loaded.accounts[0].currentBalanceCents)
      assertEquals(1, loaded.transactions.size)
      assertEquals("Coffee", loaded.transactions[0].note)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun legacyBackupJson_missingAppearanceFields_isValidAndAppliesDefaults() {
    val dir = createTempDirectory("cadence_legacy_backup").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      val legacyJson = stripAppearanceFields(repo.exportJsonString(baseData()))

      val result = repo.parseAndValidateBackup(legacyJson)
      assertTrue(result is BackupValidationResult.Valid)
      val settings = (result as BackupValidationResult.Valid).data.settings
      assertEquals(ThemeMode.OLED_BLACK, settings.themeMode)
      assertEquals(AccentPreset.EMERALD, settings.accentPreset)
      assertEquals(CardStyle.MINIMAL, settings.cardStyle)
      assertEquals(CornerStyle.BALANCED, settings.cornerStyle)
      assertEquals(AmountFontStyle.TABULAR_MONO, settings.amountFontStyle)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun invalidOrNullAppearanceFields_fallBackSafelyToDefaults() {
    val dir = createTempDirectory("cadence_invalid_appearance").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      val root = JSONObject(repo.exportJsonString(baseData()))
      val settings = root.getJSONObject("settings")
      settings.put("themeMode", "NEON_FUTURE")
      settings.put("accentPreset", JSONObject.NULL)
      settings.put("cardStyle", "   ")
      settings.put("cornerStyle", "ULTRA_ROUND")
      settings.put("amountFontStyle", "COMIC_SANS")

      val decoded = repo.decodeBudgetData(root)
      assertEquals(ThemeMode.OLED_BLACK, decoded.settings.themeMode)
      assertEquals(AccentPreset.EMERALD, decoded.settings.accentPreset)
      assertEquals(CardStyle.MINIMAL, decoded.settings.cardStyle)
      assertEquals(CornerStyle.BALANCED, decoded.settings.cornerStyle)
      assertEquals(AmountFontStyle.TABULAR_MONO, decoded.settings.amountFontStyle)

      val backupResult = repo.parseAndValidateBackup(root.toString(2))
      assertTrue(backupResult is BackupValidationResult.Valid)
      val backupSettings = (backupResult as BackupValidationResult.Valid).data.settings
      assertEquals(ThemeMode.OLED_BLACK, backupSettings.themeMode)
      assertEquals(AccentPreset.EMERALD, backupSettings.accentPreset)
      assertEquals(CardStyle.MINIMAL, backupSettings.cardStyle)
      assertEquals(CornerStyle.BALANCED, backupSettings.cornerStyle)
      assertEquals(AmountFontStyle.TABULAR_MONO, backupSettings.amountFontStyle)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun saveLoadAndBackupRoundTrip_preserveAllFiveAppearanceFields() = runBlocking {
    val dir = createTempDirectory("cadence_roundtrip_appearance").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      val customSettingsList = listOf(
        AppSettings(
          onboardingComplete = true,
          activeMonthKey = "2026-12",
          wantsKeepPercent = 25,
          themeMode = ThemeMode.SOFT_DARK,
          accentPreset = AccentPreset.CRIMSON,
          cardStyle = CardStyle.OUTLINED_ACCENT,
          cornerStyle = CornerStyle.SHARP,
          amountFontStyle = AmountFontStyle.CLEAN_SANS,
        ),
        AppSettings(
          onboardingComplete = true,
          activeMonthKey = "2026-12",
          wantsKeepPercent = 15,
          themeMode = ThemeMode.LIGHT,
          accentPreset = AccentPreset.CYAN,
          cardStyle = CardStyle.TONAL,
          cornerStyle = CornerStyle.PILL,
          amountFontStyle = AmountFontStyle.TABULAR_MONO,
        ),
        AppSettings(
          onboardingComplete = true,
          activeMonthKey = "2026-12",
          wantsKeepPercent = 30,
          themeMode = ThemeMode.OLED_BLACK,
          accentPreset = AccentPreset.COBALT,
          cardStyle = CardStyle.OUTLINED_ACCENT,
          cornerStyle = CornerStyle.BALANCED,
          amountFontStyle = AmountFontStyle.CLEAN_SANS,
        ),
        AppSettings(
          onboardingComplete = true,
          activeMonthKey = "2026-12",
          wantsKeepPercent = 10,
          themeMode = ThemeMode.OLED_BLACK,
          accentPreset = AccentPreset.VIOLET,
          cardStyle = CardStyle.TONAL,
          cornerStyle = CornerStyle.SHARP,
          amountFontStyle = AmountFontStyle.TABULAR_MONO,
        ),
        AppSettings(
          onboardingComplete = true,
          activeMonthKey = "2026-12",
          wantsKeepPercent = 20,
          themeMode = ThemeMode.SOFT_DARK,
          accentPreset = AccentPreset.AMBER,
          cardStyle = CardStyle.MINIMAL,
          cornerStyle = CornerStyle.PILL,
          amountFontStyle = AmountFontStyle.CLEAN_SANS,
        ),
      )

      for (settings in customSettingsList) {
        val data = baseData(settings = settings)
        repo.save(data)
        val loaded = repo.load()
        assertEquals(settings, loaded.settings)

        val exported = repo.exportJsonString(data)
        val validated = repo.parseAndValidateBackup(exported)
        assertTrue(validated is BackupValidationResult.Valid)
        assertEquals(settings, (validated as BackupValidationResult.Valid).data.settings)
      }
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun savedSystemThemePreference_mapsToDarkOnRead() {
    val dir = createTempDirectory("cadence_system_theme_compat").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      val root = JSONObject(repo.exportJsonString(baseData()))
      root.getJSONObject("settings").put("themeMode", "SYSTEM")

      val decoded = repo.decodeBudgetData(root)
      assertEquals(ThemeMode.OLED_BLACK, decoded.settings.themeMode)

      val backupResult = repo.parseAndValidateBackup(root.toString(2))
      assertTrue(backupResult is BackupValidationResult.Valid)
      assertEquals(
        ThemeMode.OLED_BLACK,
        (backupResult as BackupValidationResult.Valid).data.settings.themeMode,
      )
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun legacyDynamicWallpaperAccent_loadsAsEmeraldAndNewPresetsRoundTrip() = runBlocking {
    val dir = createTempDirectory("cadence_accent_compat").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = dir)
      val legacyJson = repo.exportJsonString(baseData()).replace(
        "\"accentPreset\": \"EMERALD\"",
        "\"accentPreset\": \"DYNAMIC_WALLPAPER\"",
      )
      val decodedLegacy = repo.parseAndValidateBackup(legacyJson)
      assertTrue(decodedLegacy is BackupValidationResult.Valid)
      assertEquals(
        AccentPreset.EMERALD,
        (decodedLegacy as BackupValidationResult.Valid).data.settings.accentPreset,
      )

      for (preset in listOf(AccentPreset.COBALT, AccentPreset.MAGENTA, AccentPreset.LIME)) {
        val data = baseData(
          settings = AppSettings(
            onboardingComplete = true,
            activeMonthKey = "2026-12",
            accentPreset = preset,
          ),
        )
        repo.save(data)
        assertEquals(preset, repo.load().settings.accentPreset)
        val validated = repo.parseAndValidateBackup(repo.exportJsonString(data))
        assertTrue(validated is BackupValidationResult.Valid)
        assertEquals(preset, (validated as BackupValidationResult.Valid).data.settings.accentPreset)
      }
    } finally {
      dir.deleteRecursively()
    }
  }
}
