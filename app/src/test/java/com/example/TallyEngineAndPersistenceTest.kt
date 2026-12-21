package com.example

import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.domain.TallyEngine
import com.example.model.StarterCategories
import com.example.model.TallyEntry
import com.example.ui.dmz.sanitizeTwoDecimalInput
import com.example.util.CurrencyFormatter
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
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
class TallyEngineAndPersistenceTest {

  @Test
  fun quickAddAndCustomSums_accumulateAccuratelyAndRejectNonPositive() {
    val dec2026 = YearMonth.of(2026, 12)
    var entries = emptyList<TallyEntry>()

    // Quick-adds: +$1, +$5, +$10
    entries = TallyEngine.addEntry(entries, 100L, dec2026, timestampEpochMillis = 1_000L, id = "t1")
    entries = TallyEngine.addEntry(entries, 500L, dec2026, timestampEpochMillis = 2_000L, id = "t2")
    entries = TallyEngine.addEntry(entries, 1_000L, dec2026, timestampEpochMillis = 3_000L, id = "t3")

    // Custom 2-decimal amount: $12.75
    val customCents = CurrencyFormatter.parseCadToCents(sanitizeTwoDecimalInput("12.759"))!!
    assertEquals(1_275L, customCents)
    entries = TallyEngine.addEntry(entries, customCents, dec2026, timestampEpochMillis = 4_000L, id = "t4")

    // Guard: zero and negative increments are ignored
    entries = TallyEngine.addEntry(entries, 0L, dec2026, timestampEpochMillis = 5_000L, id = "t_zero")
    entries = TallyEngine.addEntry(entries, -500L, dec2026, timestampEpochMillis = 6_000L, id = "t_neg")

    val snapshot = TallyEngine.buildSnapshot(entries, dec2026)
    assertEquals("December 2026", snapshot.currentMonthLabel)
    assertEquals(2_875L, snapshot.currentMonthTotalCents) // $1 + $5 + $10 + $12.75 = $28.75
    assertEquals("$28.75", CurrencyFormatter.formatCad(snapshot.currentMonthTotalCents))
    assertEquals(4, snapshot.currentMonthEntryCount)
    assertTrue(snapshot.canUndoCurrentMonth)
    assertTrue(snapshot.pastMonths.isEmpty())
  }

  @Test
  fun undo_removesOnlyMostRecentInCurrentMonthAndNeverCrossesIntoPastMonths() {
    val nov2026 = YearMonth.of(2026, 11)
    val dec2026 = YearMonth.of(2026, 12)

    var entries = emptyList<TallyEntry>()
    // Past month entry ($25.00 in November 2026)
    entries = TallyEngine.addEntry(entries, 2_500L, nov2026, timestampEpochMillis = 1_000L, id = "nov_1")

    // Current month empty: undo is disabled and must not touch November
    assertFalse(TallyEngine.canUndoCurrentMonth(entries, dec2026))
    assertEquals(0L, TallyEngine.currentMonthTotalCents(entries, dec2026))
    val afterEmptyUndo = TallyEngine.undoLastInMonth(entries, dec2026)
    assertEquals(1, afterEmptyUndo.size)
    assertEquals("nov_1", afterEmptyUndo.first().id)

    // Add two December entries with identical timestamps (tie-breaker removes later-appended)
    entries = TallyEngine.addEntry(entries, 100L, dec2026, timestampEpochMillis = 5_000L, id = "dec_1")
    entries = TallyEngine.addEntry(entries, 500L, dec2026, timestampEpochMillis = 5_000L, id = "dec_2")
    assertEquals(600L, TallyEngine.currentMonthTotalCents(entries, dec2026))
    assertTrue(TallyEngine.canUndoCurrentMonth(entries, dec2026))

    // First undo removes dec_2 ($5.00), leaving dec_1 ($1.00) and nov_1 ($25.00)
    entries = TallyEngine.undoLastInMonth(entries, dec2026)
    assertEquals(100L, TallyEngine.currentMonthTotalCents(entries, dec2026))
    assertEquals(listOf("nov_1", "dec_1"), entries.map { it.id })

    // Second undo removes dec_1 ($1.00), leaving $0.00 in Dec and nov_1 intact
    entries = TallyEngine.undoLastInMonth(entries, dec2026)
    assertEquals(0L, TallyEngine.currentMonthTotalCents(entries, dec2026))
    assertFalse(TallyEngine.canUndoCurrentMonth(entries, dec2026))
    assertEquals(listOf("nov_1"), entries.map { it.id })

    // Third undo on empty December does nothing: never negative, never touches November
    entries = TallyEngine.undoLastInMonth(entries, dec2026)
    assertEquals(0L, TallyEngine.currentMonthTotalCents(entries, dec2026))
    assertEquals(listOf("nov_1"), entries.map { it.id })
    assertEquals(2_500L, TallyEngine.currentMonthTotalCents(entries, nov2026))
  }

  @Test
  fun automaticYearMonthRollover_movesPreviousMonthIntoSortedMonthlyHistoryAndOmitsZeroMonths() {
    val sep2026 = YearMonth.of(2026, 9)
    val oct2026 = YearMonth.of(2026, 10)
    val nov2026 = YearMonth.of(2026, 11)
    val dec2026 = YearMonth.of(2026, 12)
    val jan2027 = YearMonth.of(2027, 1)

    var entries = emptyList<TallyEntry>()
    // Sep 2026: add $5 then undo -> zero-total month (must be omitted from history)
    entries = TallyEngine.addEntry(entries, 500L, sep2026, timestampEpochMillis = 100L, id = "sep_1")
    entries = TallyEngine.undoLastInMonth(entries, sep2026)

    // Oct 2026: $15.50 across 2 entries
    entries = TallyEngine.addEntry(entries, 1_000L, oct2026, timestampEpochMillis = 200L, id = "oct_1")
    entries = TallyEngine.addEntry(entries, 550L, oct2026, timestampEpochMillis = 250L, id = "oct_2")

    // Nov 2026: $42.00
    entries = TallyEngine.addEntry(entries, 4_200L, nov2026, timestampEpochMillis = 300L, id = "nov_1")

    // Dec 2026: $11.25
    entries = TallyEngine.addEntry(entries, 1_000L, dec2026, timestampEpochMillis = 400L, id = "dec_1")
    entries = TallyEngine.addEntry(entries, 125L, dec2026, timestampEpochMillis = 450L, id = "dec_2")

    // Also include a corrupted zero-amount entry in Aug 2026 to verify zero-total omission
    entries = entries + TallyEntry(
      id = "aug_zero",
      yearMonth = "2026-08",
      amountCents = 0L,
      timestampEpochMillis = 50L,
    )

    // Viewed during December 2026: Dec is current, Nov & Oct are in Monthly History newest-first
    val decSnapshot = TallyEngine.buildSnapshot(entries, dec2026)
    assertEquals("December 2026", decSnapshot.currentMonthLabel)
    assertEquals(1_125L, decSnapshot.currentMonthTotalCents)
    assertEquals(2, decSnapshot.pastMonths.size)
    assertEquals("2026-11", decSnapshot.pastMonths[0].yearMonth)
    assertEquals("November 2026", decSnapshot.pastMonths[0].monthLabel)
    assertEquals(4_200L, decSnapshot.pastMonths[0].totalCents)
    assertEquals("2026-10", decSnapshot.pastMonths[1].yearMonth)
    assertEquals("October 2026", decSnapshot.pastMonths[1].monthLabel)
    assertEquals(1_550L, decSnapshot.pastMonths[1].totalCents)

    // Calendar rolls over to January 2027 automatically (no reset scheduler)
    val janSnapshot = TallyEngine.buildSnapshot(entries, jan2027)
    assertEquals("January 2027", janSnapshot.currentMonthLabel)
    assertEquals(0L, janSnapshot.currentMonthTotalCents)
    assertFalse(janSnapshot.canUndoCurrentMonth)
    assertEquals(listOf("2026-12", "2026-11", "2026-10"), janSnapshot.pastMonths.map { it.yearMonth })
    assertEquals("December 2026", janSnapshot.pastMonths[0].monthLabel)
    assertEquals(1_125L, janSnapshot.pastMonths[0].totalCents)
  }

  @Test
  fun persistence_legacyJsonWithoutTalliesLoadsEmptyAndRoundTripPreservesIsolation() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_tally_test").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)

      // Legacy JSON completely missing "tallyEntries"
      val legacyJson = """
        {
          "schemaVersion": 1,
          "settings": {
            "onboardingComplete": true,
            "activeMonthKey": "2026-12",
            "wantsKeepPercent": 20
          },
          "accounts": [
            {
              "id": "acc_wants",
              "name": "Wants",
              "role": "WANTS",
              "currentBalanceCents": 100000,
              "startOfMonthBalanceCents": 100000,
              "monthInflowCents": 100000
            }
          ],
          "categories": [
            { "id": "cat_needs", "name": "Needs", "kind": "EXPENSE", "parentId": null },
            { "id": "cat_wants", "name": "Wants", "kind": "EXPENSE", "parentId": null },
            { "id": "cat_income", "name": "Income", "kind": "INCOME", "parentId": null }
          ],
          "transactions": []
        }
      """.trimIndent()
      File(tempDir, LocalJsonRepository.DEFAULT_FILE_NAME).writeText(legacyJson)

      // 1. Direct local load succeeds with empty tallyEntries
      val loadedLegacy = repo.load()
      assertTrue(loadedLegacy.tallyEntries.isEmpty())

      // 2. Legacy backup validation also loads cleanly with empty tallyEntries
      val legacyBackup = repo.parseAndValidateBackup(legacyJson)
      assertTrue(legacyBackup is BackupValidationResult.Valid)
      assertTrue((legacyBackup as BackupValidationResult.Valid).data.tallyEntries.isEmpty())

      // 3. Add tally entries and verify strict isolation from balances, History & Safe-to-Spend
      val tallyEntries = listOf(
        TallyEntry(id = "t_nov", yearMonth = "2026-11", amountCents = 2_000L, timestampEpochMillis = 1_700_000_000_000L),
        TallyEntry(id = "t_dec", yearMonth = "2026-12", amountCents = 750L, timestampEpochMillis = 1_702_000_000_000L),
      )
      val withTallies = loadedLegacy.copy(
        categories = StarterCategories.defaults(),
        tallyEntries = tallyEntries,
      )

      val wantsBefore = BudgetMathCalculator.calculateWantsSummary(
        account = loadedLegacy.accounts.first(),
        transactions = loadedLegacy.transactions,
        wantsKeepPercent = 20,
        today = LocalDate.of(2026, 12, 21),
        activeMonthKey = "2026-12",
      )
      val wantsAfter = BudgetMathCalculator.calculateWantsSummary(
        account = withTallies.accounts.first(),
        transactions = withTallies.transactions,
        wantsKeepPercent = 20,
        today = LocalDate.of(2026, 12, 21),
        activeMonthKey = "2026-12",
      )
      assertEquals(wantsBefore, wantsAfter)
      assertTrue(withTallies.transactions.isEmpty())
      assertEquals(100_000L, withTallies.accounts.first().currentBalanceCents)

      // 4. Save + reload preserves tallyEntries identically
      repo.save(withTallies)
      val reloaded = repo.load()
      assertEquals(tallyEntries, reloaded.tallyEntries)

      // 5. Export + backup restore validation preserves tallyEntries identically
      val exported = repo.exportJsonString(withTallies)
      val validated = repo.parseAndValidateBackup(exported)
      assertTrue(validated is BackupValidationResult.Valid)
      assertEquals(tallyEntries, (validated as BackupValidationResult.Valid).data.tallyEntries)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun sanitizeTwoDecimalInput_limitsDecimalsAndStripsInvalidCharacters() {
    assertEquals("12.34", sanitizeTwoDecimalInput("12.3456"))
    assertEquals("12.34", sanitizeTwoDecimalInput("-$12.3.4"))
    assertEquals(".5", sanitizeTwoDecimalInput(".5"))
    assertEquals(50L, CurrencyFormatter.parseCadToCents(sanitizeTwoDecimalInput(".5")))
  }
}
