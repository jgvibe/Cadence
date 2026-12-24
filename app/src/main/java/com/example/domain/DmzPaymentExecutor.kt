package com.example.domain

import com.example.model.BudgetData
import com.example.model.TransactionType
import java.time.LocalDate

sealed interface DmzPayExecutionResult {
  data object ItemNotFound : DmzPayExecutionResult
  data object NoAccountAvailable : DmzPayExecutionResult
  data object InvalidAmount : DmzPayExecutionResult
  data class OverdraftBlocked(
    val accountName: String,
    val availableBalanceCents: Long,
  ) : DmzPayExecutionResult
  data class Success(
    val updatedData: BudgetData,
    val paymentResult: DmzPaymentResult,
    val warning: EntryWarning,
    val paidAmountCents: Long,
  ) : DmzPayExecutionResult
}

/**
 * Shared execution path for paying and logging a DMZ item.
 * Used by both [com.example.ui.BudgetViewModel.payAndLogDmzItem] and the
 * DMZ notification "Pay & Log" action so core budget rules stay unified.
 */
object DmzPaymentExecutor {

  fun payAndLog(
    data: BudgetData,
    itemId: String,
    paidAmountCents: Long? = null,
    today: LocalDate = LocalDate.now(),
  ): DmzPayExecutionResult {
    val rawItem = data.dmzItems.firstOrNull { it.id == itemId }
      ?: return DmzPayExecutionResult.ItemNotFound
    val item = DmzEngine.reconcileDerivedItem(rawItem)
    val effectiveAmountCents = paidAmountCents ?: item.currentDueAmountCents

    val paymentResult = DmzEngine.applyPayment(item, effectiveAmountCents)
    if (paymentResult is DmzPaymentResult.InvalidAmount) {
      return DmzPayExecutionResult.InvalidAmount
    }

    val resolvedAccountId = item.accountId.takeIf { id -> data.accounts.any { it.id == id } }
      ?: data.accounts.firstOrNull()?.id
      ?: return DmzPayExecutionResult.NoAccountAvailable
    val resolvedCategoryId = item.categoryId?.takeIf { id -> data.categories.any { it.id == id } }

    val timestamp = BudgetEntryRules.timestampForDate(selectedDate = today, today = today)
    val note = "${item.provider} - ${item.name}"

    val txResult = BudgetEntryRules.applyTransaction(
      data = data,
      type = TransactionType.EXPENSE,
      amountCents = effectiveAmountCents,
      accountId = resolvedAccountId,
      toAccountId = null,
      categoryId = resolvedCategoryId,
      timestampEpochMillis = timestamp,
      note = note,
      today = today,
    )

    return when (txResult) {
      is SaveTransactionResult.OverdraftBlocked -> DmzPayExecutionResult.OverdraftBlocked(
        accountName = txResult.accountName,
        availableBalanceCents = txResult.availableBalanceCents,
      )
      is SaveTransactionResult.InvalidAmount,
      is SaveTransactionResult.InvalidTransferAccounts -> DmzPayExecutionResult.InvalidAmount
      is SaveTransactionResult.Success -> {
        val updatedDmzItems = when (paymentResult) {
          is DmzPaymentResult.PaidOff -> txResult.updatedData.dmzItems.filterNot { it.id == item.id }
          is DmzPaymentResult.Updated -> txResult.updatedData.dmzItems.map {
            if (it.id == item.id) paymentResult.updatedItem else it
          }
          DmzPaymentResult.InvalidAmount -> txResult.updatedData.dmzItems
        }
        DmzPayExecutionResult.Success(
          updatedData = txResult.updatedData.copy(dmzItems = updatedDmzItems),
          paymentResult = paymentResult,
          warning = txResult.warning,
          paidAmountCents = effectiveAmountCents,
        )
      }
    }
  }
}
