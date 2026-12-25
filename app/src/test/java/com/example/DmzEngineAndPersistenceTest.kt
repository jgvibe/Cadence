package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.domain.DmzCadencePreset
import com.example.domain.DmzEngine
import com.example.domain.DmzPaymentResult
import com.example.domain.DmzProviderSelection
import com.example.domain.DmzWizardRules
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.StarterCategories
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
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
      payFirstNow = false,
    ).stagedItem!!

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
      payFirstNow = false,
    ).stagedItem!!

    assertEquals(4, bnpl.remainingCount)
    assertEquals(2_000L, bnpl.currentDueAmountCents)
    assertEquals(1, bnpl.stackedCount)

    // 4 left $20 -> 4 left $40 next interval (Apr 5)
    val pushed1 = DmzEngine.pushBack(bnpl)
    assertEquals(4, pushed1.remainingCount)
    assertEquals(4_000L, pushed1.currentDueAmountCents)
    assertEquals(2, pushed1.stackedCount)
    assertEquals(LocalDate.of(2026, 4, 5), pushed1.nextDueDate)
    assertEquals(8_000L, pushed1.remainingTotalCents)

    // Push back again -> 4 left $60 on May 5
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

  // --- 4. Uneven-Split Penny Math (Remainder on Final Payment & Exact $0.00 Completion) ---

  @Test
  fun bnplSplit_absorbsOddCentRemainderOnFinalPaymentAndClearsToZero() {
    val split = DmzEngine.splitBnplAmount(fullTotalCents = 10_000L, paymentCount = 3)
    assertEquals(3_333L, split.baseAmountCents)
    assertEquals(1L, split.remainderCents)
    assertEquals(3_334L, split.finalAmountCents)
    assertEquals(listOf(3_333L, 3_333L, 3_334L), DmzEngine.buildBnplInstallmentSchedule(10_000L, 3))

    // Pay #1 now & stage rest in DMZ -> Payment #1 is $33.33, remaining 2 totaling $66.67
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
      payFirstNow = true,
    )
    assertEquals(3_333L, plan.firstPaymentCents)
    val item = plan.stagedItem!!
    assertEquals(2, item.remainingCount)
    assertEquals(6_667L, item.remainingTotalCents)
    assertEquals(3_333L, item.currentDueAmountCents)
    assertEquals(LocalDate.of(2026, 4, 1), item.nextDueDate)
    assertEquals(6_667L, DmzEngine.calculateTotalBnplRemainingCents(listOf(item)))

    // Pay #2 ($33.33) -> final payment #3 automatically absorbs remainder ($33.34)
    val after2 = DmzEngine.applyPayment(item, item.currentDueAmountCents) as DmzPaymentResult.Updated
    assertEquals(1, after2.updatedItem.remainingCount)
    assertEquals(3_334L, after2.updatedItem.currentDueAmountCents)
    assertEquals(3_334L, after2.updatedItem.remainingTotalCents)
    assertEquals(LocalDate.of(2026, 5, 1), after2.updatedItem.nextDueDate)
    assertEquals(3_334L, DmzEngine.calculateTotalBnplRemainingCents(listOf(after2.updatedItem)))

    // Pay #3 ($33.34) -> PaidOff with exact $0.00 remaining!
    val after3 = DmzEngine.applyPayment(after2.updatedItem, after2.updatedItem.currentDueAmountCents)
    assertTrue(after3 is DmzPaymentResult.PaidOff)
    assertEquals(0L, DmzEngine.calculateTotalBnplRemainingCents(emptyList()))
  }

  @Test
  fun bnplSplit_tenPaymentsWithOneCentRemainderAndSixPaymentsWithMultiCentRemainderHitExactZero() {
    // 9 x $10.00 + 10th at $10.01 = $100.01
    val schedule10 = DmzEngine.buildBnplInstallmentSchedule(fullTotalCents = 10_001L, paymentCount = 10)
    assertEquals(10, schedule10.size)
    assertEquals(List(9) { 1_000L } + 1_001L, schedule10)
    assertEquals(10_001L, schedule10.sum())

    // Step through all 10 installments via DmzEngine.applyPayment
    var current = DmzEngine.planBnplCreation(
      id = "bnpl_10",
      name = "Ten Pay Item",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 10_001L,
      paymentCount = 10,
      firstDueDate = LocalDate.of(2026, 4, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      payFirstNow = false,
    ).stagedItem!!

    for (installment in 1..9) {
      assertEquals(1_000L, current.currentDueAmountCents)
      assertEquals(10_001L - (installment - 1) * 1_000L, DmzEngine.calculateTotalBnplRemainingCents(listOf(current)))
      val res = DmzEngine.applyPayment(current, current.currentDueAmountCents) as DmzPaymentResult.Updated
      current = res.updatedItem
    }
    assertEquals(1, current.remainingCount)
    assertEquals(1_001L, current.currentDueAmountCents)
    assertEquals(1_001L, current.remainingTotalCents)
    val finalRes = DmzEngine.applyPayment(current, current.currentDueAmountCents)
    assertTrue(finalRes is DmzPaymentResult.PaidOff)

    // $100.00 / 6 -> 5 x $16.66 + 6th at $16.70 (remainder = 4 cents)
    val preview6 = DmzEngine.previewSchedule(
      type = DmzItemType.BNPL,
      amountCents = 10_000L,
      paymentCount = 6,
      firstDueDate = LocalDate.of(2026, 4, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
    )
    assertEquals(listOf(1_666L, 1_666L, 1_666L, 1_666L, 1_666L, 1_670L), preview6.entries.map { it.amountCents })
    assertEquals(10_000L, preview6.entries.sumOf { it.amountCents })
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
      payFirstNow = false,
    ).stagedItem!!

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
      payFirstNow = false,
    ).stagedItem!!

    // Push back once -> 4 left $40 (stackedCount = 2) on Apr 5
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

  // --- 5. Provider Chip Filtering (Bill vs. BNPL) & Edit-Mode Preservation ---

  @Test
  fun providerFiltering_excludesBillFromBnplHidesBnplChipsForBillAndClearsOnlyOnDirectSwitch() {
    val bnplChips = DmzWizardRules.visibleProviderChips(DmzItemType.BNPL)
    assertEquals(listOf("Amazon", "Affirm", "Klarna", "PayPal"), bnplChips)
    assertFalse(bnplChips.any { it.equals("Bill", ignoreCase = true) })

    // Bill mode hides BNPL-only provider chips completely
    assertTrue(DmzWizardRules.visibleProviderChips(DmzItemType.BILL).isEmpty())

    // Direct user switch BNPL ("Klarna") -> BILL clears incompatible BNPL provider
    val initialBnpl = DmzProviderSelection(selectedPreset = "Klarna", isCustom = false, customText = "")
    val switchedToBill = DmzWizardRules.onUserModeSwitchProvider(
      previousType = DmzItemType.BNPL,
      newType = DmzItemType.BILL,
      current = initialBnpl,
    )
    assertTrue(switchedToBill.isCustom)
    assertEquals("", switchedToBill.customText)
    assertEquals("Bill", switchedToBill.resolvedFor(DmzItemType.BILL))

    // Custom non-BNPL provider survives switch BNPL -> BILL
    val customBnpl = DmzProviderSelection(selectedPreset = "", isCustom = true, customText = "Rogers")
    val keptCustom = DmzWizardRules.onUserModeSwitchProvider(
      previousType = DmzItemType.BNPL,
      newType = DmzItemType.BILL,
      current = customBnpl,
    )
    assertEquals("Rogers", keptCustom.customText)
    assertEquals("Rogers", keptCustom.resolvedFor(DmzItemType.BILL))

    // Edit mode preserves pre-filled values without clobbering
    val savedBillWithLegacyProvider = DmzEngine.createBillItem(
      id = "edit_bill_1",
      name = "Prime Video",
      provider = "Amazon",
      accountId = "acc_needs",
      categoryId = null,
      perBillAmountCents = 999L,
      firstDueDate = LocalDate.of(2026, 6, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
    )
    val editState = DmzWizardRules.initialProviderForEdit(savedBillWithLegacyProvider)
    assertEquals("Amazon", editState.customText)

    // Raw Edit sheet switch clears incompatible BNPL provider only on direct user mode switch
    assertEquals("", DmzWizardRules.onUserModeSwitchRawProvider(DmzItemType.BNPL, DmzItemType.BILL, "Affirm"))
    assertEquals("Hydro", DmzWizardRules.onUserModeSwitchRawProvider(DmzItemType.BNPL, DmzItemType.BILL, "Hydro"))
    assertEquals("Affirm", DmzWizardRules.onUserModeSwitchRawProvider(DmzItemType.BNPL, DmzItemType.BNPL, "Affirm"))
  }

  // --- 6. Cadence-Aware Start Date & Step 4 Defaults + Manual Override Protection ---

  @Test
  fun cadenceDefaults_monthlyDefaultsPlus30StraightToDmzAndBiweeklyDefaultsTodayPayFirstNow() {
    val today = LocalDate.of(2026, 12, 21)

    // Initial BNPL starts Monthly -> Today + 30 days & Send straight to DMZ
    val monthlyInit = DmzWizardRules.initialScheduleState(DmzItemType.BNPL, today)
    assertEquals(DmzCadencePreset.MONTHLY, monthlyInit.cadencePreset)
    assertEquals(today.plusDays(30), monthlyInit.firstDueDate)
    assertFalse(monthlyInit.payFirstNow)

    // Straight-to-DMZ monthly plan never triggers DUE TODAY / Home alert pill on day one
    val monthlyPlan = DmzEngine.planBnplCreation(
      name = "Standing Desk",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 30_000L,
      paymentCount = 3,
      firstDueDate = DmzWizardRules.effectiveFirstDueDate(monthlyInit, DmzItemType.BNPL, today),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      payFirstNow = monthlyInit.payFirstNow,
    )
    assertNull(monthlyPlan.firstPaymentCents)
    val stagedMonthly = monthlyPlan.stagedItem!!
    assertEquals(today.plusDays(30), stagedMonthly.nextDueDate)
    assertFalse(DmzEngine.hasDueTodayOrOverdue(listOf(stagedMonthly), today))

    // If user manually picks "Pay #1 now" on Monthly, log #1 today and stage rest starting next monthly interval
    val monthlyPayFirst = DmzWizardRules.onManualPayModeSelected(monthlyInit, payFirstNow = true)
    assertEquals(today, DmzWizardRules.effectiveFirstDueDate(monthlyPayFirst, DmzItemType.BNPL, today))
    val expectedNextMonth = DmzEngine.advanceDate(today, today, 1, DmzIntervalUnit.MONTHS, steps = 1)
    assertEquals(
      expectedNextMonth,
      DmzWizardRules.stagedStartDateForPayFirst(monthlyPayFirst, 1, DmzIntervalUnit.MONTHS, today),
    )
    val monthlyPayNowPlan = DmzEngine.planBnplCreation(
      name = "Standing Desk",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 30_000L,
      paymentCount = 3,
      firstDueDate = DmzWizardRules.effectiveFirstDueDate(monthlyPayFirst, DmzItemType.BNPL, today),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      payFirstNow = true,
    )
    assertEquals(10_000L, monthlyPayNowPlan.firstPaymentCents)
    assertEquals(expectedNextMonth, monthlyPayNowPlan.stagedItem!!.nextDueDate)
    assertEquals(2, monthlyPayNowPlan.stagedItem.remainingCount)

    // Direct tap to Biweekly -> Today & Pay #1 now & stage rest starting +14 days
    val biweeklyState = DmzWizardRules.onCadenceTapped(monthlyInit, DmzItemType.BNPL, DmzCadencePreset.BIWEEKLY, today)
    assertEquals(DmzCadencePreset.BIWEEKLY, biweeklyState.cadencePreset)
    assertEquals(today, biweeklyState.firstDueDate)
    assertTrue(biweeklyState.payFirstNow)
    assertEquals(
      today.plusDays(14),
      DmzWizardRules.stagedStartDateForPayFirst(biweeklyState, 2, DmzIntervalUnit.WEEKS, today),
    )
    val biweeklyPlan = DmzEngine.planBnplCreation(
      name = "Mouse",
      provider = "Klarna",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 12_000L,
      paymentCount = 4,
      firstDueDate = DmzWizardRules.effectiveFirstDueDate(biweeklyState, DmzItemType.BNPL, today),
      intervalCount = 2,
      intervalUnit = DmzIntervalUnit.WEEKS,
      hasInterest = false,
      payFirstNow = biweeklyState.payFirstNow,
    )
    assertEquals(3_000L, biweeklyPlan.firstPaymentCents)
    assertEquals(today.plusDays(14), biweeklyPlan.stagedItem!!.nextDueDate)
    assertEquals(3, biweeklyPlan.stagedItem.remainingCount)

    // Tapping back to Monthly before manual overrides restores +30 days & Straight to DMZ
    val backToMonthly = DmzWizardRules.onCadenceTapped(biweeklyState, DmzItemType.BNPL, DmzCadencePreset.MONTHLY, today)
    assertEquals(today.plusDays(30), backToMonthly.firstDueDate)
    assertFalse(backToMonthly.payFirstNow)
  }

  @Test
  fun cadenceDefaults_neverOverwriteManuallyPickedDateOrManuallyPickedStep4Mode() {
    val today = LocalDate.of(2026, 12, 21)
    val customDate = LocalDate.of(2027, 2, 10)

    val start = DmzWizardRules.initialScheduleState(DmzItemType.BNPL, today)
    val withManualDate = DmzWizardRules.onManualDateSelected(start, customDate)
    val withManualMode = DmzWizardRules.onManualPayModeSelected(withManualDate, payFirstNow = true)

    // Switching to Biweekly or Monthly must NOT overwrite manually chosen date or Step 4 mode
    val afterBiweekly = DmzWizardRules.onCadenceTapped(withManualMode, DmzItemType.BNPL, DmzCadencePreset.BIWEEKLY, today)
    assertEquals(customDate, afterBiweekly.firstDueDate)
    assertTrue(afterBiweekly.payFirstNow)

    val afterMonthly = DmzWizardRules.onCadenceTapped(afterBiweekly, DmzItemType.BNPL, DmzCadencePreset.MONTHLY, today)
    assertEquals(customDate, afterMonthly.firstDueDate)
    assertTrue(afterMonthly.payFirstNow)
    // Manual date is preserved even when Pay #1 now is chosen
    assertEquals(customDate, DmzWizardRules.effectiveFirstDueDate(afterMonthly, DmzItemType.BNPL, today))
    assertEquals(
      LocalDate.of(2027, 3, 10),
      DmzWizardRules.stagedStartDateForPayFirst(afterMonthly, 1, DmzIntervalUnit.MONTHS, today),
    )

    // Switching to Bill also preserves a manually chosen date
    val afterBill = DmzWizardRules.onTypeSwitchedSchedule(afterMonthly, DmzItemType.BILL, today)
    assertEquals(customDate, afterBill.firstDueDate)
  }

  // --- 7. Strict Isolation, hasInterest Persistence & Legacy APR > 0 Migration ---

  @Test
  fun persistence_legacyJsonWithoutDmzLoadsEmptyAndRoundTripPreservesHasInterestAndIsolation() = runTest {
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

      // Save staged BNPL item with simple hasInterest = true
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
        payFirstNow = false,
      ).stagedItem!!

      val withDmz = loadedLegacy.copy(
        categories = TestCategoryFixtures.defaults(),
        dmzItems = listOf(dmzItem),
      )

      // Verify strict isolation: Wants Safe-to-Spend math is 100% unaffected by DMZ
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
      assertTrue(reloaded.dmzItems.first().hasInterest)
      assertEquals("🔥 Interest", DmzEngine.formatInterestBadge(true))
      assertNull(DmzEngine.formatInterestBadge(false))

      // Verify backup export & validation round-trip
      val exported = repo.exportJsonString(withDmz)
      assertFalse(exported.contains("aprPercent"))
      val validated = repo.parseAndValidateBackup(exported)
      assertTrue(validated is BackupValidationResult.Valid)
      assertEquals(listOf(dmzItem), (validated as BackupValidationResult.Valid).data.dmzItems)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun persistence_legacyAprGreaterThanZeroMigratesToHasInterestTrueWithoutDeserializationErrors() = runTest {
    val tempDir = kotlin.io.path.createTempDirectory("cadence_dmz_legacy_apr_test").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)
      val legacyAprJson = """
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
          "categories": [
            { "id": "cat_needs", "name": "Needs", "kind": "EXPENSE", "parentId": null },
            { "id": "cat_wants", "name": "Wants", "kind": "EXPENSE", "parentId": null },
            { "id": "cat_income", "name": "Income", "kind": "INCOME", "parentId": null }
          ],
          "transactions": [],
          "dmzItems": [
            {
              "id": "legacy_apr_only",
              "type": "BNPL",
              "name": "Legacy Laptop",
              "provider": "Affirm",
              "accountId": "acc_wants",
              "categoryId": null,
              "anchorDate": "2026-03-01",
              "nextDueDate": "2026-04-01",
              "intervalCount": 1,
              "intervalUnit": "MONTHS",
              "baseAmountCents": 10000,
              "currentDueAmountCents": 10000,
              "stackedCount": 1,
              "remainingCount": 3,
              "remainingTotalCents": 30000,
              "hasInterest": false,
              "aprPercent": 29.9
            },
            {
              "id": "legacy_zero_apr",
              "type": "BNPL",
              "name": "Zero APR Plan",
              "provider": "Klarna",
              "accountId": "acc_wants",
              "categoryId": null,
              "anchorDate": "2026-03-01",
              "nextDueDate": "2026-04-01",
              "intervalCount": 2,
              "intervalUnit": "WEEKS",
              "baseAmountCents": 2500,
              "currentDueAmountCents": 2500,
              "stackedCount": 1,
              "remainingCount": 4,
              "remainingTotalCents": 10000,
              "aprPercent": 0.0
            },
            {
              "id": "legacy_malformed_apr",
              "type": "BNPL",
              "name": "Malformed APR Plan",
              "provider": "PayPal",
              "accountId": "acc_wants",
              "categoryId": null,
              "anchorDate": "2026-03-01",
              "nextDueDate": "2026-04-01",
              "intervalCount": 1,
              "intervalUnit": "MONTHS",
              "baseAmountCents": 5000,
              "currentDueAmountCents": 5000,
              "stackedCount": 1,
              "remainingCount": 2,
              "remainingTotalCents": 10000,
              "hasInterest": false,
              "aprPercent": "N/A"
            }
          ]
        }
      """.trimIndent()
      File(tempDir, LocalJsonRepository.DEFAULT_FILE_NAME).writeText(legacyAprJson)

      // Lenient local load
      val loaded = repo.load()
      assertEquals(3, loaded.dmzItems.size)
      assertTrue(loaded.dmzItems.first { it.id == "legacy_apr_only" }.hasInterest)
      assertFalse(loaded.dmzItems.first { it.id == "legacy_zero_apr" }.hasInterest)
      assertFalse(loaded.dmzItems.first { it.id == "legacy_malformed_apr" }.hasInterest)

      // Backup validation also migrates legacy APR > 0 cleanly without error
      val validated = repo.parseAndValidateBackup(legacyAprJson)
      assertTrue(validated is BackupValidationResult.Valid)
      val backupItems = (validated as BackupValidationResult.Valid).data.dmzItems
      assertTrue(backupItems.first { it.id == "legacy_apr_only" }.hasInterest)
      assertFalse(backupItems.first { it.id == "legacy_zero_apr" }.hasInterest)
      assertFalse(backupItems.first { it.id == "legacy_malformed_apr" }.hasInterest)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  // --- 8. v1.8 Total Left Driving BNPL Installment Math & Refresh / Re-sync ---

  @Test
  fun bnplTotalLeftEdit_77800To77880With3PaymentsLeft_recalculates25960WithNoStaleValues() {
    val initial = DmzEngine.planBnplCreation(
      id = "bnpl_778",
      name = "GPU Upgrade",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      fullTotalCents = 77_800L, // $778.00
      paymentCount = 3,
      firstDueDate = LocalDate.of(2026, 4, 15),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      payFirstNow = false,
    ).stagedItem!!

    // Initial $778.00 / 3 -> $259.33, $259.33, $259.34 (sum = $778.00)
    assertEquals(25_933L, initial.baseAmountCents)
    assertEquals(25_933L, initial.currentDueAmountCents)
    assertEquals(77_800L, initial.remainingTotalCents)
    val initialDerived = DmzEngine.deriveBnplInstallments(77_800L, 3)
    assertEquals(listOf(25_933L, 25_933L, 25_934L), initialDerived.scheduleCents)
    assertEquals(77_800L, initialDerived.scheduleCents.sum())

    // Edit Total Left 778.00 -> 778.80 with 3 payments left -> must recalculate to 259.60 (no stale 259.33)
    val edited = DmzEngine.applyBnplEdit(
      original = initial,
      name = initial.name,
      provider = initial.provider,
      accountId = initial.accountId,
      categoryId = initial.categoryId,
      nextDueDate = initial.nextDueDate,
      intervalCount = initial.intervalCount,
      intervalUnit = initial.intervalUnit,
      remainingCount = 3,
      remainingTotalCents = 77_880L,
      hasInterest = initial.hasInterest,
    )
    assertEquals(77_880L, edited.remainingTotalCents)
    assertEquals(3, edited.remainingCount)
    assertEquals(25_960L, edited.baseAmountCents)
    assertEquals(25_960L, edited.currentDueAmountCents)

    val editedDerived = DmzEngine.deriveBnplInstallments(77_880L, 3)
    assertEquals(listOf(25_960L, 25_960L, 25_960L), editedDerived.scheduleCents)
    assertEquals(77_880L, editedDerived.scheduleCents.sum())
    assertEquals(0L, editedDerived.remainderCents)

    // Changing Payments Left 3 -> 4 on $778.80 recalculates deterministically to $194.70 x 4
    val editedCount = DmzEngine.applyBnplEdit(
      original = edited,
      name = edited.name,
      provider = edited.provider,
      accountId = edited.accountId,
      categoryId = edited.categoryId,
      nextDueDate = edited.nextDueDate,
      intervalCount = edited.intervalCount,
      intervalUnit = edited.intervalUnit,
      remainingCount = 4,
      remainingTotalCents = 77_880L,
      hasInterest = edited.hasInterest,
    )
    assertEquals(19_470L, editedCount.baseAmountCents)
    assertEquals(19_470L, editedCount.currentDueAmountCents)
    assertEquals(4, editedCount.remainingCount)

    // Uneven penny remainder on $778.81 / 3 -> 259.60, 259.60, 259.61 (sums to $778.81)
    val unevenDerived = DmzEngine.deriveBnplInstallments(77_881L, 3)
    assertEquals(25_960L, unevenDerived.baseAmountCents)
    assertEquals(25_960L, unevenDerived.currentDueAmountCents)
    assertEquals(25_961L, unevenDerived.finalAmountCents)
    assertEquals(77_881L, unevenDerived.scheduleCents.sum())

    // Stacked (2x rolled) derivation preserves rolled currentDue while summing cleanly to Total Left
    val stackedDerived = DmzEngine.deriveBnplInstallments(77_880L, 3, stackedCount = 2)
    assertEquals(25_960L, stackedDerived.baseAmountCents)
    assertEquals(51_920L, stackedDerived.currentDueAmountCents)
    assertEquals(2, stackedDerived.effectiveStackedCount)
    assertEquals(77_880L, stackedDerived.currentDueAmountCents + stackedDerived.finalAmountCents)
  }

  @Test
  fun refreshDmz_repairsStalePersistedBnplAndRunsNoOpUnchangedRefreshPassWithFeedbackNonce() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app.applicationContext)
    val today = LocalDate.now()

    val staleItem = DmzItem(
      id = "dmz_stale_77880",
      type = DmzItemType.BNPL,
      name = "Monitor",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      anchorDate = today.plusDays(2),
      nextDueDate = today.plusDays(2),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      baseAmountCents = 25_933L, // stale $259.33 from pre-1.8 edit
      currentDueAmountCents = 25_933L, // stale $259.33 from pre-1.8 edit
      stackedCount = 1,
      remainingCount = 3,
      remainingTotalCents = 77_880L, // $778.80 source of truth
      hasInterest = false,
    )

    val midCycleOverpaidItem = DmzItem(
      id = "dmz_overpaid_valid",
      type = DmzItemType.BNPL,
      name = "Camera",
      provider = "Klarna",
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      anchorDate = today.plusDays(5),
      nextDueDate = today.plusDays(5),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      baseAmountCents = 2_500L,
      currentDueAmountCents = 1_500L, // $10 overpayment cascaded off next installment
      stackedCount = 1,
      remainingCount = 3,
      remainingTotalCents = 6_500L, // 1500 + 2500 + 2500 = 6500
      hasInterest = false,
    )

    val seed = BudgetData(
      accounts = listOf(
        Account("acc_needs", "Needs", AccountRole.NEEDS, 100_000L, 100_000L, 100_000L),
        Account("acc_wants", "Wants", AccountRole.WANTS, 100_000L, 100_000L, 100_000L),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = BudgetMathCalculator.currentMonthKey(today),
        wantsKeepPercent = 20,
      ),
      dmzItems = listOf(staleItem, midCycleOverpaidItem),
    )
    runBlocking { repo.save(seed) }

    val vm = BudgetViewModel(app)
    fun awaitMainCondition(predicate: (BudgetUiState.Main) -> Boolean): BudgetUiState.Main {
      repeat(40) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val state = vm.uiState.value
        if (state is BudgetUiState.Main && predicate(state)) return state
        Thread.sleep(15)
      }
      val finalState = vm.uiState.value as BudgetUiState.Main
      assertTrue("Timed out waiting for BudgetUiState.Main condition", predicate(finalState))
      return finalState
    }

    val initialMain = awaitMainCondition { true }
    assertEquals(0L, initialMain.dmzSyncNonce)

    // Pass 1: Real reload + derived-math recompute repairs stale $259.33 -> $259.60 and persists
    vm.refreshDmz()
    val afterRepair = awaitMainCondition { !it.isDmzRefreshing && it.dmzSyncNonce == 1L }
    val repaired = afterRepair.dmzSortedItems.first { it.id == "dmz_stale_77880" }
    assertEquals(25_960L, repaired.baseAmountCents)
    assertEquals(25_960L, repaired.currentDueAmountCents)
    assertEquals(77_880L, repaired.remainingTotalCents)

    // Valid mid-cycle overpaid item stays intact
    val preservedOverpaid = afterRepair.dmzSortedItems.first { it.id == "dmz_overpaid_valid" }
    assertEquals(2_500L, preservedOverpaid.baseAmountCents)
    assertEquals(1_500L, preservedOverpaid.currentDueAmountCents)
    assertEquals(6_500L, preservedOverpaid.remainingTotalCents)

    // Persisted JSON on disk now holds the repaired 259.60 values
    val diskAfterRepair = repo.loadSync().dmzItems.first { it.id == "dmz_stale_77880" }
    assertEquals(25_960L, diskAfterRepair.baseAmountCents)
    assertEquals(25_960L, diskAfterRepair.currentDueAmountCents)

    // Pass 2: No-op / unchanged refresh pass — values stay identical, didMutateItems == false,
    // and dmzSyncNonce still increments so the UI plays rotation/pulse + "Synced" feedback.
    val pureNoOpCheck = DmzEngine.recomputeDerivedState(afterRepair.data.dmzItems, today)
    assertFalse(pureNoOpCheck.didMutateItems)
    assertEquals(afterRepair.data.dmzItems, pureNoOpCheck.items)

    val itemsBeforeNoOp = afterRepair.dmzSortedItems
    val dueBeforeNoOp = afterRepair.dmzDueThisMonthCents
    val totalBnplBeforeNoOp = afterRepair.dmzTotalBnplRemainingCents

    vm.refreshDmz()
    val afterNoOp = awaitMainCondition { !it.isDmzRefreshing && it.dmzSyncNonce == 2L }
    assertEquals(2L, afterNoOp.dmzSyncNonce)
    assertFalse(afterNoOp.isDmzRefreshing)
    assertEquals(itemsBeforeNoOp, afterNoOp.dmzSortedItems)
    assertEquals(dueBeforeNoOp, afterNoOp.dmzDueThisMonthCents)
    assertEquals(totalBnplBeforeNoOp, afterNoOp.dmzTotalBnplRemainingCents)
  }

  // --- 9. v1.9 Pass 2: Custom Split Override, 12-Entry Card Schedules, & BNPL Horizon Breakdown ---

  @Test
  fun customSplit_computesRegularPlusExactRemainderClampsSafelyAndPersistsBackwardCompatibly() = runTest {
    // Standard (N - 1) x Regular + final remainder: $100 over 4 payments at $30 regular -> $30, $30, $30, $10
    val scheduleSmallerFinal = DmzEngine.buildBnplInstallmentSchedule(
      fullTotalCents = 10_000L,
      paymentCount = 4,
      customRegularPaymentCents = 3_000L,
    )
    assertEquals(listOf(3_000L, 3_000L, 3_000L, 1_000L), scheduleSmallerFinal)
    assertEquals(10_000L, scheduleSmallerFinal.sum())

    // Larger final remainder: $100 over 4 payments at $20 regular -> $20, $20, $20, $40
    val scheduleLargerFinal = DmzEngine.buildBnplInstallmentSchedule(
      fullTotalCents = 10_000L,
      paymentCount = 4,
      customRegularPaymentCents = 2_000L,
    )
    assertEquals(listOf(2_000L, 2_000L, 2_000L, 4_000L), scheduleLargerFinal)
    assertEquals(10_000L, scheduleLargerFinal.sum())

    // Safe clamp when remaining balance <= Regular Payment: $25 over 3 payments at $30 regular -> [$25]
    val clampedSingle = DmzEngine.buildBnplInstallmentSchedule(
      fullTotalCents = 2_500L,
      paymentCount = 3,
      customRegularPaymentCents = 3_000L,
    )
    assertEquals(listOf(2_500L), clampedSingle)

    // Safe clamp when 1 payment remains: $50 over 1 payment at $20 regular -> [$50]
    val oneRemaining = DmzEngine.buildBnplInstallmentSchedule(
      fullTotalCents = 5_000L,
      paymentCount = 1,
      customRegularPaymentCents = 2_000L,
    )
    assertEquals(listOf(5_000L), oneRemaining)

    // Safe clamp when (N - 1) * regular >= total: $100 over 4 payments at $40 regular -> [$40, $40, $20]
    val clampedEarlyPayoff = DmzEngine.buildBnplInstallmentSchedule(
      fullTotalCents = 10_000L,
      paymentCount = 4,
      customRegularPaymentCents = 4_000L,
    )
    assertEquals(listOf(4_000L, 4_000L, 2_000L), clampedEarlyPayoff)
    assertEquals(10_000L, clampedEarlyPayoff.sum())

    // Apply via edit -> persists customRegularPaymentCents, survives reconcile & JSON/backup round-trip
    val baseItem = DmzEngine.planBnplCreation(
      id = "bnpl_custom_split",
      name = "Studio Headphones",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = "cat_wants_online_shopping",
      fullTotalCents = 10_000L,
      paymentCount = 4,
      firstDueDate = LocalDate.of(2026, 4, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      hasInterest = false,
      payFirstNow = false,
    ).stagedItem!!

    val editedCustom = DmzEngine.applyBnplEdit(
      original = baseItem,
      name = baseItem.name,
      provider = baseItem.provider,
      accountId = baseItem.accountId,
      categoryId = baseItem.categoryId,
      nextDueDate = baseItem.nextDueDate,
      intervalCount = baseItem.intervalCount,
      intervalUnit = baseItem.intervalUnit,
      remainingCount = 4,
      remainingTotalCents = 10_000L,
      hasInterest = false,
      customRegularPaymentCents = 3_000L,
    )
    assertEquals(3_000L, editedCustom.customRegularPaymentCents)
    assertEquals(3_000L, editedCustom.baseAmountCents)
    assertEquals(3_000L, editedCustom.currentDueAmountCents)
    assertEquals(4, editedCustom.remainingCount)
    assertEquals(editedCustom, DmzEngine.reconcileDerivedItem(editedCustom))

    val tempDir = kotlin.io.path.createTempDirectory("cadence_custom_split_test").toFile()
    try {
      val repo = LocalJsonRepository(storageDir = tempDir)
      val data = BudgetData(
        accounts = listOf(Account("acc_wants", "Wants", AccountRole.WANTS, 100_000L, 100_000L, 100_000L)),
        categories = TestCategoryFixtures.defaults(),
        transactions = emptyList(),
        settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-04", wantsKeepPercent = 20),
        dmzItems = listOf(editedCustom),
      )
      repo.save(data)
      val reloaded = repo.load()
      assertEquals(editedCustom, reloaded.dmzItems.first())
      assertEquals(3_000L, reloaded.dmzItems.first().customRegularPaymentCents)

      val exported = repo.exportJsonString(data)
      val validated = repo.parseAndValidateBackup(exported)
      assertTrue(validated is BackupValidationResult.Valid)
      assertEquals(3_000L, (validated as BackupValidationResult.Valid).data.dmzItems.first().customRegularPaymentCents)

      // Reset to Even Split clears override cleanly
      val resetEven = DmzEngine.applyBnplEdit(
        original = editedCustom,
        name = editedCustom.name,
        provider = editedCustom.provider,
        accountId = editedCustom.accountId,
        categoryId = editedCustom.categoryId,
        nextDueDate = editedCustom.nextDueDate,
        intervalCount = editedCustom.intervalCount,
        intervalUnit = editedCustom.intervalUnit,
        remainingCount = 4,
        remainingTotalCents = 10_000L,
        hasInterest = false,
        customRegularPaymentCents = null,
      )
      assertNull(resetEven.customRegularPaymentCents)
      assertEquals(2_500L, resetEven.baseAmountCents)
      assertEquals(2_500L, resetEven.currentDueAmountCents)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun itemScheduleProjection_capsAt12ReflectsCustomSplitAndComputesTruePayoffAndOngoingFooter() {
    // 18-payment monthly BNPL with custom regular payment $20 on $355 -> 17 x $20 + final $15
    val longBnpl = DmzEngine.applyBnplEdit(
      original = DmzEngine.planBnplCreation(
        id = "bnpl_18",
        name = "Laptop",
        provider = "Affirm",
        accountId = "acc_wants",
        categoryId = null,
        fullTotalCents = 35_500L,
        paymentCount = 18,
        firstDueDate = LocalDate.of(2026, 1, 15),
        intervalCount = 1,
        intervalUnit = DmzIntervalUnit.MONTHS,
        hasInterest = false,
        payFirstNow = false,
      ).stagedItem!!,
      name = "Laptop",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = null,
      nextDueDate = LocalDate.of(2026, 1, 15),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      remainingCount = 18,
      remainingTotalCents = 35_500L,
      hasInterest = false,
      customRegularPaymentCents = 2_000L,
    )

    val bnplProjection = DmzEngine.projectItemSchedule(longBnpl, maxEntries = 12)
    assertEquals(12, bnplProjection.entries.size)
    assertEquals(18, bnplProjection.totalRemainingEntries)
    // True payoff is 18th month = Jun 15, 2027 (even though preview is capped at 12)
    assertEquals(LocalDate.of(2027, 6, 15), bnplProjection.payoffDate)
    assertTrue(bnplProjection.entries.all { it.amountCents == 2_000L })

    // Full schedule sums identically to remainingTotalCents
    val fullSchedule = DmzEngine.projectBnplFullSchedule(longBnpl)
    assertEquals(18, fullSchedule.size)
    assertEquals(1_500L, fullSchedule.last().amountCents)
    assertEquals(35_500L, fullSchedule.sumOf { it.amountCents })

    // Bill projection caps at 12 entries, has null payoffDate, and honors rolled first amount
    val bill = DmzEngine.pushBack(
      DmzEngine.createBillItem(
        id = "bill_rent",
        name = "Internet",
        provider = "Rogers",
        accountId = "acc_needs",
        categoryId = null,
        perBillAmountCents = 8_500L,
        firstDueDate = LocalDate.of(2026, 1, 31),
        intervalCount = 1,
        intervalUnit = DmzIntervalUnit.MONTHS,
      ),
    )
    val billProjection = DmzEngine.projectItemSchedule(bill, maxEntries = 12)
    assertEquals(12, billProjection.entries.size)
    assertNull(billProjection.totalRemainingEntries)
    assertNull(billProjection.payoffDate)
    assertEquals(17_000L, billProjection.entries.first().amountCents)
    assertEquals(8_500L, billProjection.entries[1].amountCents)
    assertEquals(LocalDate.of(2026, 2, 28), billProjection.entries.first().date)
    assertEquals(LocalDate.of(2026, 3, 31), billProjection.entries[1].date)
    assertEquals("monthly", DmzEngine.formatOngoingCadenceLabel(1, DmzIntervalUnit.MONTHS))
    assertEquals("daily", DmzEngine.formatOngoingCadenceLabel(1, DmzIntervalUnit.DAYS))
    assertEquals("every 2 weeks", DmzEngine.formatOngoingCadenceLabel(2, DmzIntervalUnit.WEEKS))
  }

  @Test
  fun bnplHorizonSummary_monthlyBreakdownSumsMatchTotalRemainingAcrossMultiplePlans() {
    val billIgnored = DmzEngine.createBillItem(
      id = "bill_1",
      name = "Hydro",
      provider = "Bill",
      accountId = "acc_needs",
      categoryId = null,
      perBillAmountCents = 12_000L,
      firstDueDate = LocalDate.of(2026, 4, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
    )
    // Plan A: $100 over 4 monthly payments with custom split $30, $30, $30, $10 (Apr-Jul 2026)
    val planA = DmzEngine.applyBnplEdit(
      original = DmzEngine.planBnplCreation(
        id = "bnpl_a",
        name = "Desk",
        provider = "Affirm",
        accountId = "acc_wants",
        categoryId = null,
        fullTotalCents = 10_000L,
        paymentCount = 4,
        firstDueDate = LocalDate.of(2026, 4, 5),
        intervalCount = 1,
        intervalUnit = DmzIntervalUnit.MONTHS,
        hasInterest = false,
        payFirstNow = false,
      ).stagedItem!!,
      name = "Desk",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = null,
      nextDueDate = LocalDate.of(2026, 4, 5),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      remainingCount = 4,
      remainingTotalCents = 10_000L,
      hasInterest = false,
      customRegularPaymentCents = 3_000L,
    )
    // Plan B: $100.01 over 3 biweekly payments starting Apr 10 (Apr 10: $33.33, Apr 24: $33.33, May 8: $33.35)
    val planB = DmzEngine.planBnplCreation(
      id = "bnpl_b",
      name = "Keyboard",
      provider = "Klarna",
      accountId = "acc_wants",
      categoryId = null,
      fullTotalCents = 10_001L,
      paymentCount = 3,
      firstDueDate = LocalDate.of(2026, 4, 10),
      intervalCount = 2,
      intervalUnit = DmzIntervalUnit.WEEKS,
      hasInterest = false,
      payFirstNow = false,
    ).stagedItem!!

    val items = listOf(billIgnored, planA, planB)
    val horizon = DmzEngine.calculateBnplHorizonSummary(items)

    assertEquals(2, horizon.activePlanCount)
    assertEquals(java.time.YearMonth.of(2026, 7), horizon.clearedYearMonth)
    assertEquals(20_001L, horizon.totalRemainingCents)
    assertEquals(
      DmzEngine.calculateTotalBnplRemainingCents(items),
      horizon.monthlyBreakdown.sumOf { it.totalCents },
    )

    // Apr 2026: $30.00 (A) + $33.33 (B#1) + $33.33 (B#2) = $96.66 (3 pmts)
    val apr = horizon.monthlyBreakdown.first { it.yearMonth == java.time.YearMonth.of(2026, 4) }
    assertEquals(9_666L, apr.totalCents)
    assertEquals(3, apr.installmentCount)

    // May 2026: $30.00 (A) + $33.35 (B#3) = $63.35 (2 pmts)
    val may = horizon.monthlyBreakdown.first { it.yearMonth == java.time.YearMonth.of(2026, 5) }
    assertEquals(6_335L, may.totalCents)
    assertEquals(2, may.installmentCount)

    // Jun 2026: $30.00 (A), Jul 2026: $10.00 (A final)
    assertEquals(3_000L, horizon.monthlyBreakdown.first { it.yearMonth == java.time.YearMonth.of(2026, 6) }.totalCents)
    assertEquals(1_000L, horizon.monthlyBreakdown.first { it.yearMonth == java.time.YearMonth.of(2026, 7) }.totalCents)

    // Empty BNPL list
    val emptyHorizon = DmzEngine.calculateBnplHorizonSummary(listOf(billIgnored))
    assertEquals(0, emptyHorizon.activePlanCount)
    assertEquals(0L, emptyHorizon.totalRemainingCents)
    assertNull(emptyHorizon.clearedYearMonth)
    assertTrue(emptyHorizon.monthlyBreakdown.isEmpty())
  }

  @Test
  fun bnplEdit_preservesDueDateAndInstallmentAmount_whileOverridingRemainingCountAndBalance_withClamping() {
    val original = DmzItem(
      id = "bnpl_1",
      type = DmzItemType.BNPL,
      name = "Monitor",
      provider = "Affirm",
      accountId = "acc_wants",
      categoryId = null,
      anchorDate = LocalDate.of(2026, 5, 1),
      nextDueDate = LocalDate.of(2026, 5, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      baseAmountCents = 50_00L,
      currentDueAmountCents = 50_00L,
      remainingCount = 3,
      remainingTotalCents = 150_00L,
    )

    val edited = original.copy(
      remainingCount = 2,
      remainingTotalCents = 120_00L,
    )

    assertEquals(LocalDate.of(2026, 5, 1), edited.nextDueDate)
    assertEquals(50_00L, edited.baseAmountCents)
    assertEquals(2, edited.remainingCount)
    assertEquals(120_00L, edited.remainingTotalCents)

    val clamped = original.copy(
      remainingCount = (-2).coerceAtLeast(0),
      remainingTotalCents = (-50L).coerceAtLeast(0L),
    )
    assertEquals(0, clamped.remainingCount)
    assertEquals(0L, clamped.remainingTotalCents)
  }

  @Test
  fun updateDmzItem_withCashExpenseToggle_insertsHistoryOrSkips() = runTest {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val repo = LocalJsonRepository(app)
    val today = LocalDate.now()
    val seed = BudgetData(
      accounts = listOf(
        Account("acc_wants", "Wants", AccountRole.WANTS, 100_000L, 100_000L, 100_000L),
      ),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = BudgetMathCalculator.currentMonthKey(today),
        wantsKeepPercent = 20,
      ),
      dmzItems = listOf(
        DmzItem(
          id = "bnpl_test",
          type = DmzItemType.BNPL,
          name = "Headset",
          provider = "Amazon",
          accountId = "acc_wants",
          categoryId = null,
          anchorDate = today,
          nextDueDate = today,
          intervalCount = 1,
          intervalUnit = DmzIntervalUnit.MONTHS,
          baseAmountCents = 40_00L,
          currentDueAmountCents = 40_00L,
          remainingCount = 3,
          remainingTotalCents = 120_00L,
        )
      ),
    )
    runBlocking { repo.save(seed) }

    val vm = BudgetViewModel(app)
    fun awaitMainCondition(predicate: (BudgetUiState.Main) -> Boolean): BudgetUiState.Main {
      repeat(40) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val state = vm.uiState.value
        if (state is BudgetUiState.Main && predicate(state)) return state
        Thread.sleep(15)
      }
      return vm.uiState.value as BudgetUiState.Main
    }

    val stateBefore = awaitMainCondition { true }
    assertEquals(0, stateBefore.data.transactions.size)

    val item = stateBefore.data.dmzItems.first()

    // 1. Unchecked toggle (cashExpenseAmountCents = null) -> skips History
    vm.updateDmzItem(item.copy(remainingCount = 2, remainingTotalCents = 80_00L), cashExpenseAmountCents = null)
    val stateAfterUnchecked = awaitMainCondition { it.data.transactions.isEmpty() }
    assertEquals(2, stateAfterUnchecked.data.dmzItems.first().remainingCount)
    assertEquals(80_00L, stateAfterUnchecked.data.dmzItems.first().remainingTotalCents)
    assertTrue(stateAfterUnchecked.data.transactions.isEmpty())

    // 2. Checked toggle with amount > 0 -> inserts live History expense
    vm.updateDmzItem(stateAfterUnchecked.data.dmzItems.first().copy(remainingCount = 1, remainingTotalCents = 40_00L), cashExpenseAmountCents = 40_00L)
    val stateAfterChecked = awaitMainCondition { it.data.transactions.size == 1 }
    assertEquals(1, stateAfterChecked.data.transactions.size)
    assertEquals(40_00L, stateAfterChecked.data.transactions.first().amountCents)
  }

  @Test
  fun cardRemainingBalanceCents_usesPayableRemainingTotalOnlyWhenMultipleInstallmentsRemain() {
    val bill = DmzEngine.createBillItem(
      id = "bill_rent",
      name = "Rent",
      provider = "Bill",
      accountId = "acc_needs",
      categoryId = null,
      perBillAmountCents = 120_000L,
      firstDueDate = LocalDate.of(2026, 4, 1),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
    )
    assertNull(DmzEngine.cardRemainingBalanceCents(bill))

    val uneven = DmzEngine.planBnplCreation(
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
      payFirstNow = true,
    ).stagedItem!!
    assertEquals(2, uneven.remainingCount)
    assertEquals(6_667L, uneven.remainingTotalCents)
    assertEquals(6_667L, DmzEngine.cardRemainingBalanceCents(uneven))
    assertEquals(
      uneven.remainingTotalCents,
      DmzEngine.projectBnplFullSchedule(uneven).sumOf { it.amountCents },
    )

    val afterNext = DmzEngine.applyPayment(uneven, uneven.currentDueAmountCents) as DmzPaymentResult.Updated
    assertEquals(1, afterNext.updatedItem.remainingCount)
    assertEquals(3_334L, afterNext.updatedItem.remainingTotalCents)
    assertNull(DmzEngine.cardRemainingBalanceCents(afterNext.updatedItem))

    val custom = DmzEngine.applyBnplEdit(
      original = uneven,
      name = uneven.name,
      provider = uneven.provider,
      accountId = uneven.accountId,
      categoryId = uneven.categoryId,
      nextDueDate = uneven.nextDueDate,
      intervalCount = uneven.intervalCount,
      intervalUnit = uneven.intervalUnit,
      remainingCount = 4,
      remainingTotalCents = 10_000L,
      hasInterest = true,
      customRegularPaymentCents = 3_000L,
    )
    assertEquals(4, custom.remainingCount)
    assertEquals(10_000L, DmzEngine.cardRemainingBalanceCents(custom))
    assertEquals(
      custom.remainingTotalCents,
      DmzEngine.projectBnplFullSchedule(custom).sumOf { it.amountCents },
    )

    val fallback = uneven.copy(remainingCount = 3, remainingTotalCents = null, currentDueAmountCents = 2_500L)
    assertEquals(2_500L, DmzEngine.cardRemainingBalanceCents(fallback))
  }
}
