package com.example

import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.domain.DmzEngine
import com.example.domain.DmzPaymentResult
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.StarterCategories
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DmzEngineAndPersistenceTest {

  // --- 1. Month-End Clamping & Exact Interval Stepping ---

  @Test
  fun monthEndClamping_31stClampsToFeb28AndRecoversMar31WithoutDrift() {
    val anchor = LocalDate.of(2026, 1, 31)

    val feb = DmzEngine.advanceDate(anchor, anchor, 1, DmzIntervalUnit.MONTHS)
    assertEquals(LocalDate.of(2026, 2, 28), feb)

    val mar = DmzEngine.advanceDate(anchor, feb, 1, DmzIntervalUnit.MONTHS)
    assertEquals(LocalDate.of(2026, 3, 31), mar)

    val apr = DmzEngine.advanceDate(anchor, mar, 1, DmzIntervalUnit.MONTHS)
    assertEquals(LocalDate.of(2026, 4, 30), apr)

    val may = DmzEngine.advanceDate(anchor, apr, 1, DmzIntervalUnit.MONTHS)
    assertEquals(LocalDate.of(2026, 5, 31), may)
  }

  @Test
  fun monthEndClamping_leapYearFeb29AndRecoversMar31() {
    val anchor = LocalDate.of(2028, 1, 31)

    val febLeap = DmzEngine.advanceDate(anchor, anchor, 1, DmzIntervalUnit.MONTHS)
    assertEquals(LocalDate.of(2028, 2, 29), febLeap)

    val mar = DmzEngine.advanceDate(anchor, febLeap, 1, DmzIntervalUnit.MONTHS)
    assertEquals(LocalDate.of(2028, 3, 31), mar)
  }

  @Test
  fun exactIntervalStepping_biweeklyAndCustomDays() {
    val anchor = LocalDate.of(2026, 3, 5)
    val nextBiweekly = DmzEngine.advanceDate(anchor, anchor, 2, DmzIntervalUnit.WEEKS)
    assertEquals(LocalDate.of(2026, 3, 19), nextBiweekly)

    val secondBiweekly = DmzEngine.advanceDate(anchor, nextBiweekly, 2, DmzIntervalUnit.WEEKS)
    assertEquals(LocalDate.of(2026, 4, 2), secondBiweekly)

    val customTenDays = DmzEngine.advanceDate(anchor, anchor, 10, DmzIntervalUnit.DAYS)
    assertEquals(LocalDate.of(2026, 3, 15), customTenDays)
  }

  // --- 2. Overdue Month Rollover & Hero DUE THIS MONTH ---

  @Test
  fun dueThisMonth_includesPriorMonthOverdueAndCurrentMonthExcludesNextMonthAndUpdatesLive() {
    val today = LocalDate.of(2026, 3, 10)

    // Overdue from Feb 20 (1 payment left BNPL $50.00 -> rolled over from prior month)
    val overdueBnpl = DmzItem(
      id = "dmz_1",
      type = DmzItemType.BNPL,
      name = "Headset",
      provider = "Amazon",
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      anchorDate = LocalDate.of(2026, 1, 20),
      nextDueDate = LocalDate.of(2026, 2, 20),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      baseAmountCents = 5_000L,
      currentDueAmountCents = 5_000L,
      stackedCount = 1,
      remainingCount = 1,
      remainingTotalCents = 5_000L,
    )

    // Due exact last day of March (Mar 31, $120.00 monthly bill)
    val endOfMonthBill = DmzEngine.createBillItem(
      id = "dmz_2",
      name = "Internet",
      provider = "Bill",
      accountId = "acc_needs",
      categoryId = "cat_needs_bills",
      perBillAmountCents = 12_000L,
      firstDueDate = LocalDate.of(2026, 3, 31),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
    )

    // Due Apr 1 (strictly next month -> $0 in March)
    val nextMonthBill = DmzEngine.createBillItem(
      id = "dmz_3",
      name = "Rent",
      provider = "Bill",
      accountId = "acc_needs",
      categoryId = "cat_needs_house",
      perBillAmountCents = 150_000L,
      firstDueDate = LocalDate.of(2026, 4, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
    )

    // Biweekly BNPL with 2 occurrences in March (Mar 12 + Mar 26 @ $25 each = $50)
    val biweeklyBnpl = DmzEngine.planBnplCreation(
      id = "dmz_4",
      name = "Keyboard",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      fullTotalCents = 10_000L,
      paymentCount = 4,
      firstDueDate = LocalDate.of(2026, 3, 12),
      intervalCount = 2,
      intervalUnit = DmzIntervalUnit.WEEKS,
      hasInterest = false,
      aprPercent = null,
      payFirstNow = false,
    ).quarantinedItem!!

    val items = listOf(overdueBnpl, endOfMonthBill, nextMonthBill, biweeklyBnpl)

    // $50 (Feb overdue) + $120 (Mar 31) + $0 (Apr 1) + $50 (Mar 12 + Mar 26) = $220.00
    assertEquals(22_000L, DmzEngine.calculateDueThisMonthCents(items, today))
    assertTrue(DmzEngine.hasDueTodayOrOverdue(items, today))

    // Overdue pinned first, then ascending nextDueDate
    val sorted = DmzEngine.sortItems(items, today)
    assertEquals(listOf("dmz_1", "dmz_4", "dmz_2", "dmz_3"), sorted.map { it.id })

    // Paying the overdue item removes it -> live hero drops from $220 to $170
    val afterPayOverdue = items.filterNot { it.id == "dmz_1" }
    assertEquals(17_000L, DmzEngine.calculateDueThisMonthCents(afterPayOverdue, today))
    // No items due today or overdue anymore -> (!) pill disappears
    assertFalse(DmzEngine.hasDueTodayOrOverdue(afterPayOverdue, today))
  }

  // --- 3. Non-Decrementing PUSH BACK Stacking ---

  @Test
  fun pushBack_neverDecrementsRemainingCountAndStacksAmountAndCount() {
    val bnpl = DmzEngine.planBnplCreation(
      id = "bnpl_mouse",
      name = "Razer Mouse",
      provider = "Amazon",
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      fullTotalCents = 8_000L,
      paymentCount = 4,
      firstDueDate = LocalDate.of(2026, 3, 5),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      aprPercent = null,
      payFirstNow = false,
    ).quarantinedItem!!

    assertEquals(4, bnpl.remainingCount)
    assertEquals(2_000L, bnpl.currentDueAmountCents)
    assertEquals(1, bnpl.stackedCount)

    // [4] $20 -> [4] $40 next interval (Apr 5)
    val pushed1 = DmzEngine.pushBack(bnpl)
    assertEquals(4, pushed1.remainingCount)
    assertEquals(4_000L, pushed1.currentDueAmountCents)
    assertEquals(2, pushed1.stackedCount)
    assertEquals(LocalDate.of(2026, 4, 5), pushed1.nextDueDate)
    assertEquals(8_000L, pushed1.remainingTotalCents)

    // Push back again -> [4] $60 on May 5
    val pushed2 = DmzEngine.pushBack(pushed1)
    assertEquals(4, pushed2.remainingCount)
    assertEquals(6_000L, pushed2.currentDueAmountCents)
    assertEquals(3, pushed2.stackedCount)
    assertEquals(LocalDate.of(2026, 5, 5), pushed2.nextDueDate)
  }

  @Test
  fun pushBack_bnplWithOneRemainingAdvancesDateAtSameAmount() {
    val finalBnpl = DmzItem(
      id = "bnpl_final",
      type = DmzItemType.BNPL,
      name = "Monitor",
      provider = "Klarna",
      accountId = "acc_wants",
      categoryId = null,
      anchorDate = LocalDate.of(2026, 1, 31),
      nextDueDate = LocalDate.of(2026, 2, 28),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      baseAmountCents = 3_333L,
      currentDueAmountCents = 3_334L,
      stackedCount = 1,
      remainingCount = 1,
      remainingTotalCents = 3_334L,
    )

    val pushed = DmzEngine.pushBack(finalBnpl)
    assertEquals(1, pushed.remainingCount)
    assertEquals(1, pushed.stackedCount)
    assertEquals(3_334L, pushed.currentDueAmountCents)
    assertEquals(LocalDate.of(2026, 3, 31), pushed.nextDueDate)
  }

  // --- 4. BNPL Odd-Cent Division, Partial Stacked, Cascading Overpayment & Auto-Payoff ---

  @Test
  fun bnplSplit_absorbsOddCentRemainderOnFinalPayment() {
    val split = DmzEngine.splitBnplAmount(fullTotalCents = 10_000L, paymentCount = 3)
    assertEquals(3_333L, split.baseAmountCents)
    assertEquals(3_334L, split.finalAmountCents)
    assertEquals(10_000L, split.baseAmountCents * 2 + split.finalAmountCents)

    // Pay #1 now & quarantine rest -> Payment #1 is $33.33, remaining 2 totaling $66.67
    val plan = DmzEngine.planBnplCreation(
      name = "Desk",
      provider = "PayPal",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 10_000L,
      paymentCount = 3,
      firstDueDate = LocalDate.of(2026, 3, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = true,
      aprPercent = 29.9,
      payFirstNow = true,
    )
    assertEquals(3_333L, plan.firstPaymentCents)
    val item = plan.quarantinedItem!!
    assertEquals(2, item.remainingCount)
    assertEquals(6_667L, item.remainingTotalCents)
    assertEquals(3_333L, item.currentDueAmountCents)
    assertEquals(LocalDate.of(2026, 4, 1), item.nextDueDate)

    // Pay #2 ($33.33) -> final payment #3 automatically absorbs remainder ($33.34)
    val after2 = DmzEngine.applyPayment(item, 3_333L) as DmzPaymentResult.Updated
    assertEquals(1, after2.updatedItem.remainingCount)
    assertEquals(3_334L, after2.updatedItem.currentDueAmountCents)
    assertEquals(3_334L, after2.updatedItem.remainingTotalCents)
    assertEquals(LocalDate.of(2026, 5, 1), after2.updatedItem.nextDueDate)

    // Pay #3 ($33.34) -> PaidOff!
    val after3 = DmzEngine.applyPayment(after2.updatedItem, 3_334L)
    assertTrue(after3 is DmzPaymentResult.PaidOff)
  }

  @Test
  fun bnplOverpayment_cascadesAcrossSingleAndMultipleInstallmentsAndAutoPayoff() {
    val bnpl = DmzEngine.planBnplCreation(
      id = "bnpl_cascade",
      name = "Camera",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 10_000L, // 4 x $25
      paymentCount = 4,
      firstDueDate = LocalDate.of(2026, 3, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      aprPercent = null,
      payFirstNow = false,
    ).quarantinedItem!!

    // Case A: Overpay $35 ($25 clears Mar 1 + $10 cascades off Apr 1 -> Apr 1 becomes $15, 3 left)
    val resA = DmzEngine.applyPayment(bnpl, 3_500L) as DmzPaymentResult.Updated
    assertEquals(3, resA.updatedItem.remainingCount)
    assertEquals(6_500L, resA.updatedItem.remainingTotalCents)
    assertEquals(1_500L, resA.updatedItem.currentDueAmountCents)
    assertEquals(1, resA.updatedItem.stackedCount)
    assertEquals(LocalDate.of(2026, 4, 1), resA.updatedItem.nextDueDate)

    // Case B: Overpay $60 on original ($25 clears Mar 1, $25 clears Apr 1, $10 off May 1 -> May 1 = $15, 2 left)
    val resB = DmzEngine.applyPayment(bnpl, 6_000L) as DmzPaymentResult.Updated
    assertEquals(2, resB.updatedItem.remainingCount)
    assertEquals(4_000L, resB.updatedItem.remainingTotalCents)
    assertEquals(1_500L, resB.updatedItem.currentDueAmountCents)
    assertEquals(LocalDate.of(2026, 5, 1), resB.updatedItem.nextDueDate)

    // Case C: Full payoff (>= remainingTotal $40) -> PaidOff (auto-deleted)
    val resC = DmzEngine.applyPayment(resB.updatedItem, 4_000L)
    assertTrue(resC is DmzPaymentResult.PaidOff)
    assertEquals("bnpl_cascade", (resC as DmzPaymentResult.PaidOff).itemId)

    // Overpaying above remainingTotal also triggers PaidOff
    val resOverPayoff = DmzEngine.applyPayment(resB.updatedItem, 4_500L)
    assertTrue(resOverPayoff is DmzPaymentResult.PaidOff)
  }

  @Test
  fun partialPaymentAgainstStackedBnpl_decrementsOnlyFullInstallmentsCovered() {
    val bnpl = DmzEngine.planBnplCreation(
      id = "bnpl_stacked",
      name = "Chair",
      provider = "Klarna",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 8_000L, // 4 x $20
      paymentCount = 4,
      firstDueDate = LocalDate.of(2026, 3, 5),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      aprPercent = null,
      payFirstNow = false,
    ).quarantinedItem!!

    // Push back once -> [4] $40 (stackedCount = 2) on Apr 5
    val stacked = DmzEngine.pushBack(bnpl)
    assertEquals(4, stacked.remainingCount)
    assertEquals(4_000L, stacked.currentDueAmountCents)
    assertEquals(2, stacked.stackedCount)

    // Partial $10 (< 1 full installment): remainingCount stays 4, stacked stays 2, currentDue = $30
    val after10 = DmzEngine.applyPayment(stacked, 1_000L) as DmzPaymentResult.Updated
    assertEquals(4, after10.updatedItem.remainingCount)
    assertEquals(2, after10.updatedItem.stackedCount)
    assertEquals(3_000L, after10.updatedItem.currentDueAmountCents)
    assertEquals(7_000L, after10.updatedItem.remainingTotalCents)
    assertEquals(LocalDate.of(2026, 4, 5), after10.updatedItem.nextDueDate)

    // Partial $25 against $40 stacked (clears 1 full $20 installment + $5 off 2nd):
    // remainingCount -> 3, stacked -> 1, currentDue -> $15, remainingTotal -> $55
    val after25 = DmzEngine.applyPayment(stacked, 2_500L) as DmzPaymentResult.Updated
    assertEquals(3, after25.updatedItem.remainingCount)
    assertEquals(1, after25.updatedItem.stackedCount)
    assertEquals(1_500L, after25.updatedItem.currentDueAmountCents)
    assertEquals(5_500L, after25.updatedItem.remainingTotalCents)
  }

  // --- 5. Strict Quarantine & Backward-Compatible Persistence ---

  @Test
  fun persistence_legacyJsonWithoutDmzLoadsEmptyAndRoundTripPreservesDmzAndQuarantine() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_dmz_test").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)

      // Write legacy JSON missing "dmzItems"
      val legacyJson = """
        {
          "schemaVersion": 1,
          "settings": {
            "onboardingComplete": true,
            "activeMonthKey": "2026-03",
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
          "categories": [],
          "transactions": []
        }
      """.trimIndent()
      File(tempDir, LocalJsonRepository.DEFAULT_FILE_NAME).writeText(legacyJson)

      val loadedLegacy = repo.load()
      assertTrue(loadedLegacy.dmzItems.isEmpty())

      // Save quarantined BNPL item with APR
      val dmzItem = DmzEngine.planBnplCreation(
        id = "dmz_saved_1",
        name = "Razer Mouse",
        provider = "Amazon",
        accountId = "acc_wants",
        categoryId = "cat_wants_online_shopping",
        fullTotalCents = 4_000L,
        paymentCount = 4,
        firstDueDate = LocalDate.of(2026, 3, 5),
        intervalCount = 1,
        intervalUnit = DmzIntervalUnit.MONTHS,
        hasInterest = true,
        aprPercent = 29.9,
        payFirstNow = false,
      ).quarantinedItem!!

      val withDmz = loadedLegacy.copy(
        categories = StarterCategories.defaults(),
        dmzItems = listOf(dmzItem),
      )

      // Verify strict quarantine: Wants Safe-to-Spend math is 100% unaffected by DMZ
      val wantsBefore = BudgetMathCalculator.calculateWantsSummary(
        account = loadedLegacy.accounts.first(),
        transactions = loadedLegacy.transactions,
        wantsKeepPercent = 20,
        today = LocalDate.of(2026, 3, 10),
        activeMonthKey = "2026-03",
      )
      val wantsAfter = BudgetMathCalculator.calculateWantsSummary(
        account = withDmz.accounts.first(),
        transactions = withDmz.transactions,
        wantsKeepPercent = 20,
        today = LocalDate.of(2026, 3, 10),
        activeMonthKey = "2026-03",
      )
      assertEquals(wantsBefore, wantsAfter)

      repo.save(withDmz)
      val reloaded = repo.load()
      assertEquals(1, reloaded.dmzItems.size)
      assertEquals(dmzItem, reloaded.dmzItems.first())
      assertEquals("🔥 29.9%", DmzEngine.formatAprBadge(true, 29.9))
      assertEquals("🔥 INTEREST", DmzEngine.formatAprBadge(true, null))
      assertNull(DmzEngine.formatAprBadge(false, 29.9))

      // Verify backup export & validation round-trip
      val exported = repo.exportJsonString(withDmz)
      val validated = repo.parseAndValidateBackup(exported)
      assertTrue(validated is BackupValidationResult.Valid)
      assertEquals(listOf(dmzItem), (validated as BackupValidationResult.Valid).data.dmzItems)
    } finally {
      tempDir.deleteRecursively()
    }
  }
}
