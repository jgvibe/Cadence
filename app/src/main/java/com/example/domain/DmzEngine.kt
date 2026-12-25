package com.example.domain

import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

data class BnplSplit(
  val baseAmountCents: Long,
  val finalAmountCents: Long,
  val remainderCents: Long = finalAmountCents - baseAmountCents,
)

data class DerivedBnplInstallments(
  val baseAmountCents: Long,
  val currentDueAmountCents: Long,
  val finalAmountCents: Long,
  val remainderCents: Long,
  val effectiveStackedCount: Int,
  val scheduleCents: List<Long>,
)

data class DmzMonthlyBnplBreakdown(
  val yearMonth: YearMonth,
  val totalCents: Long,
  val installmentCount: Int,
)

data class DmzBnplHorizonSummary(
  val totalRemainingCents: Long,
  val activePlanCount: Int,
  val clearedYearMonth: YearMonth?,
  val monthlyBreakdown: List<DmzMonthlyBnplBreakdown>,
)

data class DmzItemScheduleProjection(
  val entries: List<DmzSchedulePreviewEntry>,
  val totalRemainingEntries: Int?,
  val payoffDate: LocalDate?,
)

data class DmzRecomputeResult(
  val items: List<DmzItem>,
  val sortedItems: List<DmzItem>,
  val dueThisMonthCents: Long,
  val totalBnplRemainingCents: Long,
  val bnplHorizon: DmzBnplHorizonSummary,
  val hasDueOrOverdue: Boolean,
  val didMutateItems: Boolean,
)

enum class DmzCadencePreset {
  WEEKLY,
  BIWEEKLY,
  MONTHLY,
  CUSTOM,
}

data class DmzProviderSelection(
  val selectedPreset: String,
  val isCustom: Boolean,
  val customText: String,
) {
  fun resolvedFor(type: DmzItemType): String = when (type) {
    DmzItemType.BNPL -> if (isCustom) customText.trim() else selectedPreset.trim()
    DmzItemType.BILL -> customText.trim().ifEmpty { "Bill" }
  }
}

data class DmzWizardScheduleState(
  val cadencePreset: DmzCadencePreset,
  val firstDueDate: LocalDate,
  val payFirstNow: Boolean,
  val hasManuallyPickedDate: Boolean = false,
  val hasManuallyPickedPayMode: Boolean = false,
)

/**
 * Pure Kotlin wizard rules for provider chip filtering and cadence-aware defaults.
 */
object DmzWizardRules {
  val BNPL_PROVIDERS: List<String> = listOf("Amazon", "Affirm", "Klarna", "PayPal")

  fun visibleProviderChips(type: DmzItemType): List<String> = when (type) {
    DmzItemType.BNPL -> BNPL_PROVIDERS
    DmzItemType.BILL -> emptyList()
  }

  fun isBnplOnlyProvider(provider: String): Boolean {
    val trimmed = provider.trim()
    return BNPL_PROVIDERS.any { it.equals(trimmed, ignoreCase = true) }
  }

  fun initialProviderForNew(type: DmzItemType): DmzProviderSelection = when (type) {
    DmzItemType.BNPL -> DmzProviderSelection(
      selectedPreset = BNPL_PROVIDERS.first(),
      isCustom = false,
      customText = "",
    )
    DmzItemType.BILL -> DmzProviderSelection(
      selectedPreset = "",
      isCustom = true,
      customText = "",
    )
  }

  /**
   * Preserves pre-filled provider values when opening an existing DMZ item in Edit mode.
   */
  fun initialProviderForEdit(item: DmzItem): DmzProviderSelection {
    val trimmed = item.provider.trim()
    if (item.type == DmzItemType.BNPL) {
      val presetMatch = BNPL_PROVIDERS.firstOrNull { it.equals(trimmed, ignoreCase = true) }
      if (presetMatch != null) {
        return DmzProviderSelection(selectedPreset = presetMatch, isCustom = false, customText = "")
      }
    }
    return DmzProviderSelection(selectedPreset = "", isCustom = true, customText = trimmed)
  }

  /**
   * Updates provider selection only on direct user mode switches between Bill and BNPL.
   * Clears incompatible BNPL-only providers when switching to Bill, without clobbering
   * custom biller names.
   */
  fun onUserModeSwitchProvider(
    previousType: DmzItemType,
    newType: DmzItemType,
    current: DmzProviderSelection,
  ): DmzProviderSelection {
    if (previousType == newType) return current
    val activeProvider = if (current.isCustom) current.customText.trim() else current.selectedPreset.trim()
    return when (newType) {
      DmzItemType.BILL -> {
        val cleaned = if (isBnplOnlyProvider(activeProvider)) "" else activeProvider
        DmzProviderSelection(selectedPreset = "", isCustom = true, customText = cleaned)
      }
      DmzItemType.BNPL -> {
        val presetMatch = BNPL_PROVIDERS.firstOrNull { it.equals(activeProvider, ignoreCase = true) }
        when {
          presetMatch != null -> DmzProviderSelection(
            selectedPreset = presetMatch,
            isCustom = false,
            customText = "",
          )
          activeProvider.isEmpty() || activeProvider.equals("Bill", ignoreCase = true) ->
            DmzProviderSelection(
              selectedPreset = BNPL_PROVIDERS.first(),
              isCustom = false,
              customText = "",
            )
          else -> DmzProviderSelection(
            selectedPreset = "",
            isCustom = true,
            customText = activeProvider,
          )
        }
      }
    }
  }

  /**
   * Updates a raw provider text field (such as in Edit mode) on direct user mode switch.
   */
  fun onUserModeSwitchRawProvider(
    previousType: DmzItemType,
    newType: DmzItemType,
    currentProvider: String,
  ): String {
    if (previousType == newType) return currentProvider
    val trimmed = currentProvider.trim()
    return when (newType) {
      DmzItemType.BILL -> if (isBnplOnlyProvider(trimmed)) "" else currentProvider
      DmzItemType.BNPL -> if (trimmed.equals("Bill", ignoreCase = true)) "" else currentProvider
    }
  }

  fun initialScheduleState(
    type: DmzItemType,
    today: LocalDate = LocalDate.now(),
  ): DmzWizardScheduleState = when (type) {
    DmzItemType.BNPL -> DmzWizardScheduleState(
      cadencePreset = DmzCadencePreset.MONTHLY,
      firstDueDate = today.plusDays(30),
      payFirstNow = false,
      hasManuallyPickedDate = false,
      hasManuallyPickedPayMode = false,
    )
    DmzItemType.BILL -> DmzWizardScheduleState(
      cadencePreset = DmzCadencePreset.MONTHLY,
      firstDueDate = today,
      payFirstNow = false,
      hasManuallyPickedDate = false,
      hasManuallyPickedPayMode = false,
    )
  }

  fun onCadenceTapped(
    state: DmzWizardScheduleState,
    type: DmzItemType,
    newPreset: DmzCadencePreset,
    today: LocalDate = LocalDate.now(),
  ): DmzWizardScheduleState {
    if (type != DmzItemType.BNPL) {
      return state.copy(cadencePreset = newPreset)
    }
    return when (newPreset) {
      DmzCadencePreset.MONTHLY -> state.copy(
        cadencePreset = newPreset,
        firstDueDate = if (state.hasManuallyPickedDate) state.firstDueDate else today.plusDays(30),
        payFirstNow = if (state.hasManuallyPickedPayMode) state.payFirstNow else false,
      )
      DmzCadencePreset.BIWEEKLY -> state.copy(
        cadencePreset = newPreset,
        firstDueDate = if (state.hasManuallyPickedDate) state.firstDueDate else today,
        payFirstNow = if (state.hasManuallyPickedPayMode) state.payFirstNow else true,
      )
      DmzCadencePreset.WEEKLY, DmzCadencePreset.CUSTOM -> state.copy(
        cadencePreset = newPreset,
      )
    }
  }

  fun onTypeSwitchedSchedule(
    state: DmzWizardScheduleState,
    newType: DmzItemType,
    today: LocalDate = LocalDate.now(),
  ): DmzWizardScheduleState = when (newType) {
    DmzItemType.BILL -> state.copy(
      firstDueDate = if (state.hasManuallyPickedDate) state.firstDueDate else today,
      payFirstNow = if (state.hasManuallyPickedPayMode) state.payFirstNow else false,
    )
    DmzItemType.BNPL -> onCadenceTapped(
      state = state,
      type = DmzItemType.BNPL,
      newPreset = state.cadencePreset,
      today = today,
    )
  }

  fun onManualDateSelected(
    state: DmzWizardScheduleState,
    pickedDate: LocalDate,
  ): DmzWizardScheduleState = state.copy(
    firstDueDate = pickedDate,
    hasManuallyPickedDate = true,
  )

  fun onManualPayModeSelected(
    state: DmzWizardScheduleState,
    payFirstNow: Boolean,
  ): DmzWizardScheduleState = state.copy(
    payFirstNow = payFirstNow,
    hasManuallyPickedPayMode = true,
  )

  /**
   * Resolves the anchor date used to create the plan:
   * - If the user chose "Pay #1 now" and did not manually override the date (e.g., Monthly's
   *   default +30d start date), payment #1 is logged today so remaining installments advance
   *   from [today] by one interval.
   * - Otherwise preserves [state.firstDueDate] verbatim.
   */
  fun effectiveFirstDueDate(
    state: DmzWizardScheduleState,
    type: DmzItemType,
    today: LocalDate = LocalDate.now(),
  ): LocalDate = if (type == DmzItemType.BNPL && state.payFirstNow && !state.hasManuallyPickedDate) {
    today
  } else {
    state.firstDueDate
  }

  fun stagedStartDateForPayFirst(
    state: DmzWizardScheduleState,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    today: LocalDate = LocalDate.now(),
  ): LocalDate {
    val anchor = if (state.hasManuallyPickedDate) state.firstDueDate else today
    return DmzEngine.advanceDate(
      anchorDate = anchor,
      currentDate = anchor,
      intervalCount = intervalCount.coerceAtLeast(1),
      intervalUnit = intervalUnit,
      steps = 1,
    )
  }
}

data class DmzSchedulePreviewEntry(
  val index: Int,
  val date: LocalDate,
  val amountCents: Long,
)

data class DmzSchedulePreview(
  val entries: List<DmzSchedulePreviewEntry>,
  val totalCount: Int?, // null for infinite Bill
  val payoffDate: LocalDate?,
)

sealed interface DmzPaymentResult {
  data object InvalidAmount : DmzPaymentResult

  data class Updated(
    val updatedItem: DmzItem,
    val paidAmountCents: Long,
    val clearedInstallments: Int,
  ) : DmzPaymentResult

  data class PaidOff(
    val itemId: String,
    val itemName: String,
    val paidAmountCents: Long,
  ) : DmzPaymentResult
}

/**
 * Pure Kotlin domain engine for The DMZ (isolated recurring bills & BNPL).
 * All money values use exact integer CAD cents.
 */
object DmzEngine {

  const val INTEREST_BADGE_LABEL = "🔥 Interest"
  private const val MAX_PROJECTION_STEPS = 400

  /**
   * Advances [currentDate] by [steps] intervals relative to [anchorDate].
   * - DAYS / WEEKS: exact fixed-day stepping.
   * - MONTHS: preserves [anchorDate].dayOfMonth with month-end clamping
   *   (e.g., anchor Jan 31 -> Feb 28/29 -> Mar 31 -> Apr 30 without drifting).
   */
  fun advanceDate(
    anchorDate: LocalDate,
    currentDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    steps: Int = 1,
  ): LocalDate {
    val safeInterval = intervalCount.coerceAtLeast(1)
    if (steps == 0) return currentDate
    val totalDelta = safeInterval.toLong() * steps.toLong()
    return when (intervalUnit) {
      DmzIntervalUnit.DAYS -> currentDate.plusDays(totalDelta)
      DmzIntervalUnit.WEEKS -> currentDate.plusWeeks(totalDelta)
      DmzIntervalUnit.MONTHS -> {
        val targetYm = YearMonth.from(currentDate).plusMonths(totalDelta)
        val clampedDay = minOf(anchorDate.dayOfMonth, targetYm.lengthOfMonth())
        targetYm.atDay(clampedDay)
      }
    }
  }

  /**
   * Computes BNPL installment splits in exact integer cents:
   * base = totalCents / count, remainder = totalCents % count.
   * Payments 1..(count - 1) get base cents; the final (Nth) payment gets (base + remainder) cents.
   */
  fun splitBnplAmount(fullTotalCents: Long, paymentCount: Int): BnplSplit {
    val safeCount = paymentCount.coerceAtLeast(1)
    val safeTotal = fullTotalCents.coerceAtLeast(0L)
    if (safeCount == 1) {
      return BnplSplit(baseAmountCents = safeTotal, finalAmountCents = safeTotal, remainderCents = 0L)
    }
    val base = safeTotal / safeCount.toLong()
    val remainder = safeTotal % safeCount.toLong()
    val finalAmount = base + remainder
    return BnplSplit(
      baseAmountCents = base,
      finalAmountCents = finalAmount,
      remainderCents = remainder,
    )
  }

  /**
   * Returns the exact per-installment cent amounts for payments 1..[paymentCount]:
   * - When [customRegularPaymentCents] is null/non-positive: even split with remainder on final payment.
   * - When [customRegularPaymentCents] is positive: (N - 1) payments at custom regular amount plus the
   *   final payment absorbing the exact remainder, safely clamping if remaining balance <= regular payment,
   *   1 payment remains, or regular payments exhaust the balance earlier.
   */
  fun buildBnplInstallmentSchedule(
    fullTotalCents: Long,
    paymentCount: Int,
    customRegularPaymentCents: Long? = null,
  ): List<Long> {
    val safeCount = paymentCount.coerceAtLeast(1)
    val safeTotal = fullTotalCents.coerceAtLeast(0L)
    if (safeTotal == 0L) return List(safeCount) { 0L }
    if (safeCount == 1) return listOf(safeTotal)

    val custom = customRegularPaymentCents?.takeIf { it > 0L }
    if (custom == null) {
      val split = splitBnplAmount(safeTotal, safeCount)
      return List(safeCount) { index ->
        if (index == safeCount - 1) split.finalAmountCents else split.baseAmountCents
      }
    }

    if (safeTotal <= custom) {
      return listOf(safeTotal)
    }

    val entries = ArrayList<Long>(safeCount)
    var remaining = safeTotal
    for (i in 1..safeCount) {
      if (remaining <= 0L) break
      val amount = if (i == safeCount) {
        remaining
      } else {
        minOf(custom, remaining)
      }
      entries.add(amount)
      remaining -= amount
    }
    return entries
  }

  /**
   * Derives Base Amount and Current Due strictly from [remainingTotalCents], [remainingCount],
   * and optional [customRegularPaymentCents] so all remaining installments sum exactly to
   * [remainingTotalCents].
   */
  fun deriveBnplInstallments(
    remainingTotalCents: Long,
    remainingCount: Int,
    stackedCount: Int = 1,
    customRegularPaymentCents: Long? = null,
  ): DerivedBnplInstallments {
    val safeCount = remainingCount.coerceAtLeast(1)
    val safeTotal = remainingTotalCents.coerceAtLeast(0L)
    val custom = customRegularPaymentCents?.takeIf { it > 0L }
    val schedule = buildBnplInstallmentSchedule(safeTotal, safeCount, custom)
    val effectiveCount = schedule.size.coerceAtLeast(1)
    val safeStacked = stackedCount.coerceIn(1, effectiveCount)
    val baseAmount = if (custom != null) {
      if (effectiveCount == 1) safeTotal else minOf(custom, safeTotal)
    } else {
      splitBnplAmount(safeTotal, safeCount).baseAmountCents
    }
    val finalAmount = schedule.lastOrNull() ?: safeTotal
    val currentDue = schedule.take(safeStacked).sum().coerceAtMost(safeTotal)
    return DerivedBnplInstallments(
      baseAmountCents = baseAmount,
      currentDueAmountCents = currentDue,
      finalAmountCents = finalAmount,
      remainderCents = finalAmount - baseAmount,
      effectiveStackedCount = safeStacked,
      scheduleCents = schedule,
    )
  }

  /**
   * Builds an updated BNPL item from edit-sheet inputs, treating [remainingTotalCents],
   * [remainingCount], and optional [customRegularPaymentCents] as the source of truth
   * for Base Amount and Current Due.
   */
  fun applyBnplEdit(
    original: DmzItem,
    name: String,
    provider: String,
    accountId: String,
    categoryId: String?,
    nextDueDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    remainingCount: Int,
    remainingTotalCents: Long,
    hasInterest: Boolean,
    customRegularPaymentCents: Long? = original.customRegularPaymentCents,
  ): DmzItem {
    val safeCount = remainingCount.coerceAtLeast(1)
    val safeTotal = remainingTotalCents.coerceAtLeast(1L)
    val normalizedCustom = customRegularPaymentCents?.takeIf { it > 0L }
    val derived = deriveBnplInstallments(
      remainingTotalCents = safeTotal,
      remainingCount = safeCount,
      stackedCount = original.stackedCount,
      customRegularPaymentCents = normalizedCustom,
    )
    val effectiveRemainingCount = derived.scheduleCents.size.coerceAtLeast(1)
    val dateChanged = nextDueDate != original.nextDueDate
    return original.copy(
      type = DmzItemType.BNPL,
      name = name.trim(),
      provider = provider.trim(),
      accountId = accountId,
      categoryId = categoryId,
      anchorDate = if (dateChanged) nextDueDate else original.anchorDate,
      nextDueDate = nextDueDate,
      intervalCount = intervalCount.coerceAtLeast(1),
      intervalUnit = intervalUnit,
      baseAmountCents = derived.baseAmountCents.coerceAtLeast(1L),
      currentDueAmountCents = derived.currentDueAmountCents.coerceAtLeast(1L),
      stackedCount = derived.effectiveStackedCount,
      remainingCount = effectiveRemainingCount,
      remainingTotalCents = safeTotal,
      hasInterest = hasInterest,
      customRegularPaymentCents = normalizedCustom,
    )
  }

  /**
   * Reconciles a persisted DMZ item's derived installment fields against its source-of-truth
   * remaining total, remaining count, and optional custom regular payment while preserving
   * valid mid-cycle partial/overpayment reductions. Returns the same instance when no values
   * need repair.
   */
  fun reconcileDerivedItem(item: DmzItem): DmzItem {
    if (item.type != DmzItemType.BNPL) {
      val safeStacked = item.stackedCount.coerceAtLeast(1)
      return if (safeStacked != item.stackedCount || item.customRegularPaymentCents != null) {
        item.copy(stackedCount = safeStacked, customRegularPaymentCents = null)
      } else {
        item
      }
    }

    val remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    val safeStacked = item.stackedCount.coerceIn(1, remCount)
    val remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents).coerceAtLeast(1L)
    val normalizedCustom = item.customRegularPaymentCents?.takeIf { it > 0L }

    val futureCount = remCount - safeStacked
    val isValidMidCycleAdjustment =
      futureCount > 0 &&
        item.baseAmountCents > 0L &&
        item.currentDueAmountCents in 1L until (item.baseAmountCents * safeStacked.toLong()).coerceAtMost(remTotal) &&
        run {
          val futureTotal = remTotal - item.currentDueAmountCents
          if (normalizedCustom != null) {
            item.baseAmountCents == minOf(normalizedCustom, remTotal) && futureTotal > 0L
          } else {
            val expectedFutureBaseSum = item.baseAmountCents * futureCount.toLong()
            val remainder = futureTotal - expectedFutureBaseSum
            remainder in 0L until remCount.toLong()
          }
        }

    if (isValidMidCycleAdjustment) {
      return if (
        item.remainingCount != remCount ||
        item.remainingTotalCents != remTotal ||
        item.stackedCount != safeStacked ||
        item.customRegularPaymentCents != normalizedCustom
      ) {
        item.copy(
          remainingCount = remCount,
          remainingTotalCents = remTotal,
          stackedCount = safeStacked,
          customRegularPaymentCents = normalizedCustom,
        )
      } else {
        item
      }
    }

    val derived = deriveBnplInstallments(
      remainingTotalCents = remTotal,
      remainingCount = remCount,
      stackedCount = safeStacked,
      customRegularPaymentCents = normalizedCustom,
    )
    val resolvedCount = derived.scheduleCents.size.coerceAtLeast(1)
    val resolvedBase = derived.baseAmountCents.coerceAtLeast(1L)
    val resolvedCurrentDue = derived.currentDueAmountCents.coerceAtLeast(1L)

    return if (
      item.baseAmountCents == resolvedBase &&
      item.currentDueAmountCents == resolvedCurrentDue &&
      item.stackedCount == derived.effectiveStackedCount &&
      item.remainingCount == resolvedCount &&
      item.remainingTotalCents == remTotal &&
      item.customRegularPaymentCents == normalizedCustom
    ) {
      item
    } else {
      item.copy(
        baseAmountCents = resolvedBase,
        currentDueAmountCents = resolvedCurrentDue,
        stackedCount = derived.effectiveStackedCount,
        remainingCount = resolvedCount,
        remainingTotalCents = remTotal,
        customRegularPaymentCents = normalizedCustom,
      )
    }
  }

  /**
   * Runs a full derived-math recompute pass across all DMZ items and hero aggregates.
   */
  fun recomputeDerivedState(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): DmzRecomputeResult {
    var mutated = false
    val reconciled = items.map { item ->
      val updated = reconcileDerivedItem(item)
      if (updated != item) {
        mutated = true
      }
      updated
    }
    val horizon = calculateBnplHorizonSummary(reconciled)
    return DmzRecomputeResult(
      items = reconciled,
      sortedItems = sortItems(reconciled, today),
      dueThisMonthCents = calculateDueThisMonthCents(reconciled, today),
      totalBnplRemainingCents = horizon.totalRemainingCents,
      bnplHorizon = horizon,
      hasDueOrOverdue = hasDueTodayOrOverdue(reconciled, today),
      didMutateItems = mutated,
    )
  }

  /**
   * Generates a live schedule/payoff preview for Step 3 of the Setup Wizard.
   * - BNPL: generates all payment dates up to [paymentCount], plus exact payoffDate.
   * - BILL: generates [billPreviewCount] upcoming dates to demonstrate cadence & clamping.
   */
  fun previewSchedule(
    type: DmzItemType,
    amountCents: Long,
    paymentCount: Int,
    firstDueDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    billPreviewCount: Int = 4,
  ): DmzSchedulePreview {
    val safeInterval = intervalCount.coerceAtLeast(1)
    return when (type) {
      DmzItemType.BILL -> {
        val count = billPreviewCount.coerceIn(1, 12)
        val entries = buildList {
          var cursor = firstDueDate
          for (i in 1..count) {
            add(DmzSchedulePreviewEntry(index = i, date = cursor, amountCents = amountCents.coerceAtLeast(0L)))
            cursor = advanceDate(firstDueDate, cursor, safeInterval, intervalUnit, steps = 1)
          }
        }
        DmzSchedulePreview(entries = entries, totalCount = null, payoffDate = null)
      }

      DmzItemType.BNPL -> {
        val safeCount = paymentCount.coerceIn(1, 240)
        val split = splitBnplAmount(amountCents, safeCount)
        val entries = buildList {
          var cursor = firstDueDate
          for (i in 1..safeCount) {
            val amt = if (i == safeCount) split.finalAmountCents else split.baseAmountCents
            add(DmzSchedulePreviewEntry(index = i, date = cursor, amountCents = amt))
            if (i < safeCount) {
              cursor = advanceDate(firstDueDate, cursor, safeInterval, intervalUnit, steps = 1)
            }
          }
        }
        DmzSchedulePreview(
          entries = entries,
          totalCount = safeCount,
          payoffDate = entries.lastOrNull()?.date,
        )
      }
    }
  }

  /**
   * Creates a new infinite Static Bill item for The DMZ.
   */
  fun createBillItem(
    name: String,
    provider: String,
    accountId: String,
    categoryId: String?,
    perBillAmountCents: Long,
    firstDueDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    id: String = "dmz_${UUID.randomUUID()}",
  ): DmzItem {
    val safeAmount = perBillAmountCents.coerceAtLeast(1L)
    return DmzItem(
      id = id,
      type = DmzItemType.BILL,
      name = name.trim(),
      provider = provider.trim(),
      accountId = accountId,
      categoryId = categoryId,
      anchorDate = firstDueDate,
      nextDueDate = firstDueDate,
      intervalCount = intervalCount.coerceAtLeast(1),
      intervalUnit = intervalUnit,
      baseAmountCents = safeAmount,
      currentDueAmountCents = safeAmount,
      stackedCount = 1,
      remainingCount = null,
      remainingTotalCents = null,
      hasInterest = false,
    )
  }

  /**
   * Creates a BNPL item for The DMZ.
   * When [payFirstNow] is true ("Pay #1 now & stage rest in DMZ"):
   * - Payment #1 is intended to be logged to live History immediately (`firstPaymentCents`).
   * - The returned `stagedItem` holds [paymentCount - 1] remaining payments with
   *   `nextDueDate` stepped +1 interval from [firstDueDate] (or null if paymentCount == 1).
   * When [payFirstNow] is false ("Send straight to DMZ"):
   * - `firstPaymentCents` is null and all [paymentCount] payments are staged in The DMZ starting on [firstDueDate].
   */
  data class BnplCreationPlan(
    val firstPaymentCents: Long?,
    val stagedItem: DmzItem?,
  )

  fun planBnplCreation(
    name: String,
    provider: String,
    accountId: String,
    categoryId: String?,
    fullTotalCents: Long,
    paymentCount: Int,
    firstDueDate: LocalDate,
    intervalCount: Int,
    intervalUnit: DmzIntervalUnit,
    hasInterest: Boolean,
    payFirstNow: Boolean,
    id: String = "dmz_${UUID.randomUUID()}",
  ): BnplCreationPlan {
    val safeCount = paymentCount.coerceAtLeast(1)
    val safeInterval = intervalCount.coerceAtLeast(1)
    val split = splitBnplAmount(fullTotalCents, safeCount)

    if (!payFirstNow) {
      val initialCurrentDue = if (safeCount == 1) split.finalAmountCents else split.baseAmountCents
      return BnplCreationPlan(
        firstPaymentCents = null,
        stagedItem = DmzItem(
          id = id,
          type = DmzItemType.BNPL,
          name = name.trim(),
          provider = provider.trim(),
          accountId = accountId,
          categoryId = categoryId,
          anchorDate = firstDueDate,
          nextDueDate = firstDueDate,
          intervalCount = safeInterval,
          intervalUnit = intervalUnit,
          baseAmountCents = split.baseAmountCents,
          currentDueAmountCents = initialCurrentDue,
          stackedCount = 1,
          remainingCount = safeCount,
          remainingTotalCents = fullTotalCents,
          hasInterest = hasInterest,
        ),
      )
    }

    // Pay #1 now & stage rest in DMZ
    val firstPayment = if (safeCount == 1) split.finalAmountCents else split.baseAmountCents
    val remainingCount = safeCount - 1
    if (remainingCount <= 0) {
      return BnplCreationPlan(firstPaymentCents = firstPayment, stagedItem = null)
    }
    val remainingTotal = (fullTotalCents - firstPayment).coerceAtLeast(1L)
    val nextDue = advanceDate(
      anchorDate = firstDueDate,
      currentDate = firstDueDate,
      intervalCount = safeInterval,
      intervalUnit = intervalUnit,
      steps = 1,
    )
    val nextCurrentDue = if (remainingCount == 1) remainingTotal else minOf(split.baseAmountCents, remainingTotal)
    return BnplCreationPlan(
      firstPaymentCents = firstPayment,
      stagedItem = DmzItem(
        id = id,
        type = DmzItemType.BNPL,
        name = name.trim(),
        provider = provider.trim(),
        accountId = accountId,
        categoryId = categoryId,
        anchorDate = firstDueDate,
        nextDueDate = nextDue,
        intervalCount = safeInterval,
        intervalUnit = intervalUnit,
        baseAmountCents = split.baseAmountCents,
        currentDueAmountCents = nextCurrentDue,
        stackedCount = 1,
        remainingCount = remainingCount,
        remainingTotalCents = remainingTotal,
        hasInterest = hasInterest,
      ),
    )
  }

  /**
   * Computes the giant solo "DUE THIS MONTH" hero total:
   * - Covers strictly Day 1 through the exact last day of [today]'s calendar month.
   * - Includes unpaid overdue obligations rolled over from prior months.
   * - Includes multiple occurrences within the current month (e.g., weekly/biweekly),
   *   capped cleanly by BNPL remaining count/total.
   * - Updates live as items are paid or pushed back.
   */
  fun calculateDueThisMonthCents(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): Long {
    val monthEnd = YearMonth.from(today).atEndOfMonth()
    return items.sumOf { item -> itemDueThroughDateCents(item, monthEnd) }
  }

  private fun itemDueThroughDateCents(
    item: DmzItem,
    cutoffDate: LocalDate,
  ): Long {
    if (item.nextDueDate.isAfter(cutoffDate)) return 0L

    var total = 0L
    var cursorDate = item.nextDueDate
    var steps = 0

    if (item.type == DmzItemType.BILL) {
      // First obligation includes any stacked / rolled amount
      total += item.currentDueAmountCents.coerceAtLeast(0L)
      cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
      steps++
      while (!cursorDate.isAfter(cutoffDate) && steps < MAX_PROJECTION_STEPS) {
        total += item.baseAmountCents.coerceAtLeast(0L)
        cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
        steps++
      }
      return total
    }

    // BNPL: cap strictly by remainingCount and remainingTotalCents
    var remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    var remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents).coerceAtLeast(0L)
    if (remTotal <= 0L) return 0L

    val firstAmount = minOf(item.currentDueAmountCents.coerceAtLeast(0L), remTotal)
    total += firstAmount
    remTotal -= firstAmount
    remCount -= item.stackedCount.coerceIn(1, remCount)

    cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
    steps++

    while (!cursorDate.isAfter(cutoffDate) && remCount > 0 && remTotal > 0L && steps < MAX_PROJECTION_STEPS) {
      val nextAmt = if (remCount == 1) remTotal else minOf(item.baseAmountCents.coerceAtLeast(0L), remTotal)
      total += nextAmt
      remTotal -= nextAmt
      remCount -= 1
      cursorDate = advanceDate(item.anchorDate, cursorDate, item.intervalCount, item.intervalUnit, steps = 1)
      steps++
    }
    return total
  }

  fun calculateTotalBnplRemainingCents(items: List<DmzItem>): Long =
    items
      .filter { it.type == DmzItemType.BNPL }
      .sumOf { (it.remainingTotalCents ?: it.currentDueAmountCents).coerceAtLeast(0L) }

  /**
   * Remaining payable balance for a phone DMZ card.
   * Uses the same remainingTotalCents source of truth (with currentDue fallback) as
   * [calculateTotalBnplRemainingCents]. Interest is already included in that payable total.
   * Returns null for bills, single remaining payments, and cleared plans so those cards
   * keep showing only the next payment.
   */
  fun cardRemainingBalanceCents(item: DmzItem): Long? {
    if (item.type != DmzItemType.BNPL) return null
    val remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    if (remCount <= 1) return null
    val remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents).coerceAtLeast(0L)
    return remTotal.takeIf { it > 0L }
  }

  /**
   * Projects all remaining installments for an existing BNPL item, honoring its current due
   * amount (including rolled/stacked or mid-cycle partial adjustments), optional custom regular
   * payment override, and exact final-payment remainder so the projected sum always equals
   * `remainingTotalCents`.
   */
  fun projectBnplFullSchedule(item: DmzItem): List<DmzSchedulePreviewEntry> {
    if (item.type != DmzItemType.BNPL) return emptyList()
    val remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents).coerceAtLeast(0L)
    if (remTotal <= 0L) return emptyList()

    val remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    val safeStacked = item.stackedCount.coerceIn(1, remCount)
    val safeInterval = item.intervalCount.coerceAtLeast(1)
    val firstAmount = minOf(item.currentDueAmountCents.coerceAtLeast(1L), remTotal)

    val entries = ArrayList<DmzSchedulePreviewEntry>(minOf(remCount, MAX_PROJECTION_STEPS))
    entries.add(DmzSchedulePreviewEntry(index = 1, date = item.nextDueDate, amountCents = firstAmount))

    val remainingAfterFirst = (remTotal - firstAmount).coerceAtLeast(0L)
    if (remainingAfterFirst <= 0L) {
      return entries
    }

    val futureCount = (remCount - safeStacked).coerceAtLeast(1).coerceAtMost(MAX_PROJECTION_STEPS - 1)
    val futureRegular = item.customRegularPaymentCents?.takeIf { it > 0L }
      ?: item.baseAmountCents.takeIf { it > 0L }
    val futureAmounts = buildBnplInstallmentSchedule(
      fullTotalCents = remainingAfterFirst,
      paymentCount = futureCount,
      customRegularPaymentCents = futureRegular,
    )
    var cursor = item.nextDueDate
    futureAmounts.forEachIndexed { idx, amt ->
      cursor = advanceDate(item.anchorDate, cursor, safeInterval, item.intervalUnit, steps = 1)
      entries.add(DmzSchedulePreviewEntry(index = idx + 2, date = cursor, amountCents = amt))
    }
    return entries
  }

  /**
   * Projects upcoming schedule entries for an existing DMZ card (capped at [maxEntries], max 12):
   * - BNPL: remaining installments reflecting custom split / remainder math, plus true final payoffDate.
   * - BILL: next projected dates/amounts (first includes any rolled/stacked due), with null payoffDate.
   */
  fun projectItemSchedule(
    item: DmzItem,
    maxEntries: Int = 12,
  ): DmzItemScheduleProjection {
    val cap = maxEntries.coerceIn(1, 12)
    val safeInterval = item.intervalCount.coerceAtLeast(1)
    return when (item.type) {
      DmzItemType.BILL -> {
        val entries = buildList(cap) {
          var cursor = item.nextDueDate
          for (i in 1..cap) {
            val amt = if (i == 1) item.currentDueAmountCents.coerceAtLeast(0L) else item.baseAmountCents.coerceAtLeast(0L)
            add(DmzSchedulePreviewEntry(index = i, date = cursor, amountCents = amt))
            if (i < cap) {
              cursor = advanceDate(item.anchorDate, cursor, safeInterval, item.intervalUnit, steps = 1)
            }
          }
        }
        DmzItemScheduleProjection(entries = entries, totalRemainingEntries = null, payoffDate = null)
      }

      DmzItemType.BNPL -> {
        val full = projectBnplFullSchedule(item)
        DmzItemScheduleProjection(
          entries = full.take(cap),
          totalRemainingEntries = full.size,
          payoffDate = full.lastOrNull()?.date,
        )
      }
    }
  }

  /**
   * Aggregates all active BNPL plans into a month-by-month breakdown and payoff horizon.
   * The sum of [DmzBnplHorizonSummary.monthlyBreakdown] always matches [calculateTotalBnplRemainingCents].
   */
  fun calculateBnplHorizonSummary(items: List<DmzItem>): DmzBnplHorizonSummary {
    val activeBnpl = items.filter {
      it.type == DmzItemType.BNPL && (it.remainingTotalCents ?: it.currentDueAmountCents) > 0L
    }
    if (activeBnpl.isEmpty()) {
      return DmzBnplHorizonSummary(
        totalRemainingCents = 0L,
        activePlanCount = 0,
        clearedYearMonth = null,
        monthlyBreakdown = emptyList(),
      )
    }

    val totalsByMonth = sortedMapOf<YearMonth, Pair<Long, Int>>()
    for (item in activeBnpl) {
      for (entry in projectBnplFullSchedule(item)) {
        val ym = YearMonth.from(entry.date)
        val existing = totalsByMonth[ym]
        if (existing == null) {
          totalsByMonth[ym] = entry.amountCents to 1
        } else {
          totalsByMonth[ym] = (existing.first + entry.amountCents) to (existing.second + 1)
        }
      }
    }

    val breakdown = totalsByMonth.entries.map { (ym, pair) ->
      DmzMonthlyBnplBreakdown(
        yearMonth = ym,
        totalCents = pair.first,
        installmentCount = pair.second,
      )
    }
    return DmzBnplHorizonSummary(
      totalRemainingCents = breakdown.sumOf { it.totalCents },
      activePlanCount = activeBnpl.size,
      clearedYearMonth = breakdown.lastOrNull()?.yearMonth,
      monthlyBreakdown = breakdown,
    )
  }

  fun countDueTodayOrOverdue(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): Int = items.count { it.isDueTodayOrOverdue(today) }

  fun hasDueTodayOrOverdue(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): Boolean = items.any { it.isDueTodayOrOverdue(today) }

  /**
   * Chronological list ordering:
   * Overdue items pinned first (oldest overdue first), then ascending nextDueDate.
   */
  fun sortItems(
    items: List<DmzItem>,
    today: LocalDate = LocalDate.now(),
  ): List<DmzItem> = items.sortedWith(
    compareByDescending<DmzItem> { it.isOverdue(today) }
      .thenBy { it.nextDueDate }
      .thenBy { it.name.lowercase(Locale.ROOT) }
      .thenBy { it.id },
  )

  /**
   * PAY & LOG math:
   * - Normal payment: clears stackedCount installments, resets stackedCount to 1,
   *   resets currentDueAmount to baseAmount (or final remainder), advances nextDueDate.
   * - Overpayment (BNPL): excess cascades off the next installment and further forward
   *   if exceeding one installment, decrementing remainingCount only for fully covered installments.
   * - Partial payment against a stacked (or single) amount: subtracts paid amount from
   *   currentDueAmount and decrements remainingCount/stackedCount only for full installments covered.
   * - Full BNPL payoff (paidAmountCents >= remainingTotalCents): returns [DmzPaymentResult.PaidOff]
   *   so the finished BNPL is auto-deleted from The DMZ.
   */
  fun applyPayment(
    item: DmzItem,
    paidAmountCents: Long,
  ): DmzPaymentResult {
    if (paidAmountCents <= 0L) return DmzPaymentResult.InvalidAmount

    val safeBase = item.baseAmountCents.coerceAtLeast(1L)
    val safeStacked = item.stackedCount.coerceAtLeast(1)

    if (item.type == DmzItemType.BILL) {
      if (paidAmountCents < item.currentDueAmountCents) {
        val newCurrentDue = item.currentDueAmountCents - paidAmountCents
        val newStacked = ceilDiv(newCurrentDue, safeBase).coerceIn(1, safeStacked)
        val cleared = (safeStacked - newStacked).coerceAtLeast(0)
        return DmzPaymentResult.Updated(
          updatedItem = item.copy(
            currentDueAmountCents = newCurrentDue,
            stackedCount = newStacked,
          ),
          paidAmountCents = paidAmountCents,
          clearedInstallments = cleared,
        )
      }

      val nextDue = advanceDate(
        anchorDate = item.anchorDate,
        currentDate = item.nextDueDate,
        intervalCount = item.intervalCount,
        intervalUnit = item.intervalUnit,
        steps = 1,
      )
      return DmzPaymentResult.Updated(
        updatedItem = item.copy(
          nextDueDate = nextDue,
          currentDueAmountCents = safeBase,
          stackedCount = 1,
        ),
        paidAmountCents = paidAmountCents,
        clearedInstallments = safeStacked,
      )
    }

    // BNPL
    val remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    val remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents)
      .coerceAtLeast(item.currentDueAmountCents)

    // Full BNPL payoff
    if (paidAmountCents >= remTotal) {
      return DmzPaymentResult.PaidOff(
        itemId = item.id,
        itemName = item.name,
        paidAmountCents = paidAmountCents,
      )
    }

    // Partial payment (paid < currentDueAmountCents)
    if (paidAmountCents < item.currentDueAmountCents) {
      val newRemainingTotal = remTotal - paidAmountCents
      val newCurrentDue = item.currentDueAmountCents - paidAmountCents
      val newStacked = if (safeStacked == 1) {
        1
      } else {
        ceilDiv(newCurrentDue, safeBase).coerceIn(1, safeStacked)
      }
      val cleared = (safeStacked - newStacked).coerceAtLeast(0)
      val newRemainingCount = (remCount - cleared).coerceAtLeast(newStacked).coerceAtLeast(1)
      val finalCurrentDue = if (newRemainingCount == 1) newRemainingTotal else minOf(newCurrentDue, newRemainingTotal)
      return DmzPaymentResult.Updated(
        updatedItem = item.copy(
          currentDueAmountCents = finalCurrentDue,
          stackedCount = newStacked,
          remainingCount = newRemainingCount,
          remainingTotalCents = newRemainingTotal,
        ),
        paidAmountCents = paidAmountCents,
        clearedInstallments = cleared,
      )
    }

    // Exact or Overpayment (currentDueAmountCents <= paidAmountCents < remTotal)
    val newRemainingTotal = remTotal - paidAmountCents
    val initialCleared = safeStacked.coerceIn(1, (remCount - 1).coerceAtLeast(1))
    var newRemainingCount = (remCount - initialCleared).coerceAtLeast(1)
    var newNextDue = advanceDate(
      anchorDate = item.anchorDate,
      currentDate = item.nextDueDate,
      intervalCount = item.intervalCount,
      intervalUnit = item.intervalUnit,
      steps = 1,
    )
    var totalCleared = initialCleared
    var excess = paidAmountCents - item.currentDueAmountCents

    // Cascade any overpayment excess forward across subsequent installments
    while (newRemainingCount > 1 && excess >= safeBase) {
      excess -= safeBase
      newRemainingCount -= 1
      totalCleared += 1
      newNextDue = advanceDate(
        anchorDate = item.anchorDate,
        currentDate = newNextDue,
        intervalCount = item.intervalCount,
        intervalUnit = item.intervalUnit,
        steps = 1,
      )
    }

    val rawNextDue = if (newRemainingCount == 1) {
      newRemainingTotal
    } else {
      (safeBase - excess).coerceIn(1L, newRemainingTotal)
    }
    if (newRemainingCount > 1 && rawNextDue >= newRemainingTotal) {
      newRemainingCount = 1
    }
    val newCurrentDue = if (newRemainingCount == 1) newRemainingTotal else rawNextDue

    return DmzPaymentResult.Updated(
      updatedItem = item.copy(
        nextDueDate = newNextDue,
        currentDueAmountCents = newCurrentDue,
        stackedCount = 1,
        remainingCount = newRemainingCount,
        remainingTotalCents = newRemainingTotal,
      ),
      paidAmountCents = paidAmountCents,
      clearedInstallments = totalCleared,
    )
  }

  /**
   * PUSH BACK math:
   * - NEVER decrements remainingCount.
   * - Rolls the unpaid obligation forward by +1 interval so nextDueDate advances one interval,
   *   currentDueAmount increases by baseAmount, and stackedCount increments by 1
   *   (e.g., [4] $20 -> [4] $40 next interval).
   * - Edge case: if BNPL has remainingCount == 1 (or all remaining installments are already
   *   stacked), advance nextDueDate +1 interval at the same amount.
   */
  fun pushBack(item: DmzItem): DmzItem {
    val nextDue = advanceDate(
      anchorDate = item.anchorDate,
      currentDate = item.nextDueDate,
      intervalCount = item.intervalCount,
      intervalUnit = item.intervalUnit,
      steps = 1,
    )
    val safeStacked = item.stackedCount.coerceAtLeast(1)

    if (item.type == DmzItemType.BILL) {
      return item.copy(
        nextDueDate = nextDue,
        currentDueAmountCents = item.currentDueAmountCents + item.baseAmountCents,
        stackedCount = safeStacked + 1,
      )
    }

    // BNPL
    val remCount = (item.remainingCount ?: 1).coerceAtLeast(1)
    val remTotal = (item.remainingTotalCents ?: item.currentDueAmountCents)
      .coerceAtLeast(item.currentDueAmountCents)

    if (remCount <= 1 || safeStacked >= remCount || item.currentDueAmountCents >= remTotal) {
      return item.copy(nextDueDate = nextDue)
    }

    val newStacked = safeStacked + 1
    val newCurrentDue = if (newStacked >= remCount) {
      remTotal
    } else {
      minOf(item.currentDueAmountCents + item.baseAmountCents, remTotal)
    }

    return item.copy(
      nextDueDate = nextDue,
      currentDueAmountCents = newCurrentDue,
      stackedCount = newStacked,
    )
  }

  fun formatInterestBadge(hasInterest: Boolean): String? =
    if (hasInterest) INTEREST_BADGE_LABEL else null

  fun formatCadenceLabel(intervalCount: Int, intervalUnit: DmzIntervalUnit): String {
    val n = intervalCount.coerceAtLeast(1)
    return when {
      n == 1 && intervalUnit == DmzIntervalUnit.WEEKS -> "Weekly"
      n == 2 && intervalUnit == DmzIntervalUnit.WEEKS -> "Every 2 Weeks"
      n == 1 && intervalUnit == DmzIntervalUnit.MONTHS -> "Monthly"
      else -> {
        val unitLabel = when (intervalUnit) {
          DmzIntervalUnit.DAYS -> if (n == 1) "Day" else "Days"
          DmzIntervalUnit.WEEKS -> if (n == 1) "Week" else "Weeks"
          DmzIntervalUnit.MONTHS -> if (n == 1) "Month" else "Months"
        }
        "Every $n $unitLabel"
      }
    }
  }

  fun formatOngoingCadenceLabel(intervalCount: Int, intervalUnit: DmzIntervalUnit): String {
    val n = intervalCount.coerceAtLeast(1)
    return if (n == 1 && intervalUnit == DmzIntervalUnit.DAYS) {
      "daily"
    } else {
      formatCadenceLabel(n, intervalUnit).lowercase(Locale.ROOT)
    }
  }

  private fun ceilDiv(numerator: Long, denominator: Long): Int {
    if (numerator <= 0L) return 0
    val safeDenom = denominator.coerceAtLeast(1L)
    return ((numerator + safeDenom - 1L) / safeDenom).toInt()
  }
}
