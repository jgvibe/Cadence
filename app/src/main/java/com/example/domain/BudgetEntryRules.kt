package com.example.domain

import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

sealed interface EntryWarning {
  data object None : EntryWarning
  data class WantsKeepDipped(
    val accountName: String,
    val dippedAmountCents: Long,
    val keepTargetCents: Long,
    val newBalanceCents: Long,
  ) : EntryWarning

  data class WantsPaceOver(
    val accountName: String,
    val overAmountCents: Long,
  ) : EntryWarning
}

sealed interface SaveTransactionResult {
  data class Success(
    val updatedData: BudgetData,
    val warning: EntryWarning,
  ) : SaveTransactionResult

  data object InvalidAmount : SaveTransactionResult
  data object InvalidTransferAccounts : SaveTransactionResult
  data class OverdraftBlocked(
    val accountName: String,
    val availableBalanceCents: Long,
    val attemptedAmountCents: Long,
  ) : SaveTransactionResult
}

object BudgetEntryRules {

  /**
   * Role-scoped category filtering:
   * - NEEDS + EXPENSE -> strictly parent "Needs" and its children.
   * - WANTS + EXPENSE -> strictly parent "Wants" and its children.
   * - OTHER + EXPENSE -> all EXPENSE parents and children.
   * - Any account + INCOME -> strictly INCOME parents and children.
   * - TRANSFER -> empty.
   */
  fun scopedCategories(
    allCategories: List<Category>,
    accountRole: AccountRole,
    transactionType: TransactionType,
  ): List<Category> = when (transactionType) {
    TransactionType.TRANSFER -> emptyList()
    TransactionType.INCOME -> scopeKindSorted(allCategories, CategoryKind.INCOME)
    TransactionType.EXPENSE -> when (accountRole) {
      AccountRole.NEEDS -> scopeUnderParentName(allCategories, CategoryKind.EXPENSE, "Needs")
      AccountRole.WANTS -> scopeUnderParentName(allCategories, CategoryKind.EXPENSE, "Wants")
      AccountRole.OTHER -> scopeKindSorted(allCategories, CategoryKind.EXPENSE)
    }
  }

  private fun scopeKindSorted(
    allCategories: List<Category>,
    kind: CategoryKind,
  ): List<Category> {
    val ofKind = allCategories.filter { it.kind == kind }
    val parents = ofKind.filter { it.parentId == null }
    return buildList {
      parents.forEach { parent ->
        add(parent)
        val children = ofKind.filter { it.parentId == parent.id }
        addAll(SettingsManager.sortSubcategories(children))
      }
      val orphanChildren = ofKind.filter { cat -> cat.parentId != null && parents.none { it.id == cat.parentId } }
      addAll(SettingsManager.sortSubcategories(orphanChildren))
    }
  }

  private fun scopeUnderParentName(
    allCategories: List<Category>,
    kind: CategoryKind,
    parentName: String,
  ): List<Category> {
    val parent = allCategories.firstOrNull {
      it.kind == kind && it.parentId == null && it.name.equals(parentName, ignoreCase = true)
    } ?: return emptyList()

    val children = allCategories.filter { it.parentId == parent.id }
    return listOf(parent) + SettingsManager.sortSubcategories(children)
  }

  fun defaultCategoryId(
    allCategories: List<Category>,
    accountRole: AccountRole,
    transactionType: TransactionType,
  ): String? {
    val scoped = scopedCategories(allCategories, accountRole, transactionType)
    return scoped.firstOrNull { it.parentId == null }?.id ?: scoped.firstOrNull()?.id
  }

  fun formatCategoryChipLabel(
    category: Category?,
    allCategories: List<Category>,
    accountRole: AccountRole,
    transactionType: TransactionType,
  ): String {
    if (category == null || category.parentId == null) return "None"
    return if (transactionType == TransactionType.EXPENSE && accountRole == AccountRole.OTHER) {
      val parentName = allCategories.firstOrNull { it.id == category.parentId }?.name
      if (parentName != null) "$parentName › ${category.name}" else category.name
    } else {
      category.name
    }
  }

  /**
   * Uses current wall-clock millis for today; noon local time for past dates to avoid DST/UTC day shifts.
   */
  fun timestampForDate(
    selectedDate: LocalDate,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    nowMillis: Long = System.currentTimeMillis(),
  ): Long = if (selectedDate == today) {
    nowMillis
  } else {
    selectedDate.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
  }

  fun applyTransaction(
    data: BudgetData,
    type: TransactionType,
    amountCents: Long,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    timestampEpochMillis: Long,
    note: String,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    transactionId: String = UUID.randomUUID().toString(),
  ): SaveTransactionResult {
    if (amountCents <= 0L) return SaveTransactionResult.InvalidAmount

    val sourceAccount = data.accounts.firstOrNull { it.id == accountId }
      ?: return SaveTransactionResult.InvalidAmount

    return when (type) {
      TransactionType.EXPENSE -> applyExpense(
        data = data,
        sourceAccount = sourceAccount,
        amountCents = amountCents,
        categoryId = categoryId,
        timestampEpochMillis = timestampEpochMillis,
        note = note,
        today = today,
        zoneId = zoneId,
        transactionId = transactionId,
      )

      TransactionType.INCOME -> applyIncome(
        data = data,
        targetAccount = sourceAccount,
        amountCents = amountCents,
        categoryId = categoryId,
        timestampEpochMillis = timestampEpochMillis,
        note = note,
        zoneId = zoneId,
        transactionId = transactionId,
      )

      TransactionType.TRANSFER -> applyTransfer(
        data = data,
        fromAccount = sourceAccount,
        toAccountId = toAccountId,
        amountCents = amountCents,
        timestampEpochMillis = timestampEpochMillis,
        note = note,
        transactionId = transactionId,
      )
    }
  }

  private fun applyExpense(
    data: BudgetData,
    sourceAccount: Account,
    amountCents: Long,
    categoryId: String?,
    timestampEpochMillis: Long,
    note: String,
    today: LocalDate,
    zoneId: ZoneId,
    transactionId: String,
  ): SaveTransactionResult {
    if (!BudgetMathCalculator.canApplyOutgoing(sourceAccount.currentBalanceCents, amountCents)) {
      return SaveTransactionResult.OverdraftBlocked(
        accountName = sourceAccount.name,
        availableBalanceCents = sourceAccount.currentBalanceCents,
        attemptedAmountCents = amountCents,
      )
    }

    val updatedAccount = sourceAccount.copy(
      currentBalanceCents = sourceAccount.currentBalanceCents - amountCents,
    )
    val tx = Transaction(
      id = transactionId,
      type = TransactionType.EXPENSE,
      amountCents = amountCents,
      accountId = sourceAccount.id,
      toAccountId = null,
      categoryId = categoryId,
      timestampEpochMillis = timestampEpochMillis,
      note = note.trim(),
    )
    val updatedData = data.copy(
      accounts = data.accounts.map { if (it.id == sourceAccount.id) updatedAccount else it },
      transactions = data.transactions + tx,
    )

    val warning = if (updatedAccount.role == AccountRole.WANTS) {
      val wantsSummary = BudgetMathCalculator.calculateWantsSummary(
        account = updatedAccount,
        transactions = updatedData.transactions,
        wantsKeepPercent = updatedData.settings.wantsKeepPercent,
        today = today,
        activeMonthKey = updatedData.settings.activeMonthKey,
        zoneId = zoneId,
      )
      when (wantsSummary.status) {
        WantsBudgetStatus.RED -> EntryWarning.WantsKeepDipped(
          accountName = updatedAccount.name,
          dippedAmountCents = wantsSummary.dippedAmountCents,
          keepTargetCents = wantsSummary.keepTargetCents,
          newBalanceCents = updatedAccount.currentBalanceCents,
        )
        WantsBudgetStatus.AMBER -> EntryWarning.WantsPaceOver(
          accountName = updatedAccount.name,
          overAmountCents = -wantsSummary.remainingTodayCents,
        )
        WantsBudgetStatus.GREEN -> EntryWarning.None
      }
    } else {
      EntryWarning.None
    }

    return SaveTransactionResult.Success(updatedData = updatedData, warning = warning)
  }

  private fun applyIncome(
    data: BudgetData,
    targetAccount: Account,
    amountCents: Long,
    categoryId: String?,
    timestampEpochMillis: Long,
    note: String,
    zoneId: ZoneId,
    transactionId: String,
  ): SaveTransactionResult {
    val activeMonth = BudgetMathCalculator.parseMonthKey(data.settings.activeMonthKey)
    val txDate = HistoryEngine.localDateOf(timestampEpochMillis, zoneId)
    val isInActiveMonth = java.time.YearMonth.from(txDate) == activeMonth

    val updatedAccount = targetAccount.copy(
      currentBalanceCents = targetAccount.currentBalanceCents + amountCents,
      monthInflowCents = if (isInActiveMonth) {
        targetAccount.monthInflowCents + amountCents
      } else {
        targetAccount.monthInflowCents
      },
    )
    val tx = Transaction(
      id = transactionId,
      type = TransactionType.INCOME,
      amountCents = amountCents,
      accountId = targetAccount.id,
      toAccountId = null,
      categoryId = categoryId,
      timestampEpochMillis = timestampEpochMillis,
      note = note.trim(),
    )
    val updatedData = data.copy(
      accounts = data.accounts.map { if (it.id == targetAccount.id) updatedAccount else it },
      transactions = data.transactions + tx,
    )
    return SaveTransactionResult.Success(updatedData = updatedData, warning = EntryWarning.None)
  }

  private fun applyTransfer(
    data: BudgetData,
    fromAccount: Account,
    toAccountId: String?,
    amountCents: Long,
    timestampEpochMillis: Long,
    note: String,
    transactionId: String,
  ): SaveTransactionResult {
    val toAccount = data.accounts.firstOrNull { it.id == toAccountId }
      ?: return SaveTransactionResult.InvalidTransferAccounts
    if (toAccount.id == fromAccount.id) return SaveTransactionResult.InvalidTransferAccounts

    if (!BudgetMathCalculator.canApplyOutgoing(fromAccount.currentBalanceCents, amountCents)) {
      return SaveTransactionResult.OverdraftBlocked(
        accountName = fromAccount.name,
        availableBalanceCents = fromAccount.currentBalanceCents,
        attemptedAmountCents = amountCents,
      )
    }

    // Transfers only move balances: do NOT modify monthInflowCents or category totals.
    val updatedFrom = fromAccount.copy(
      currentBalanceCents = fromAccount.currentBalanceCents - amountCents,
    )
    val updatedTo = toAccount.copy(
      currentBalanceCents = toAccount.currentBalanceCents + amountCents,
    )
    val tx = Transaction(
      id = transactionId,
      type = TransactionType.TRANSFER,
      amountCents = amountCents,
      accountId = fromAccount.id,
      toAccountId = toAccount.id,
      categoryId = null,
      timestampEpochMillis = timestampEpochMillis,
      note = note.trim(),
    )
    val updatedData = data.copy(
      accounts = data.accounts.map { account ->
        when (account.id) {
          fromAccount.id -> updatedFrom
          toAccount.id -> updatedTo
          else -> account
        }
      },
      transactions = data.transactions + tx,
    )
    return SaveTransactionResult.Success(updatedData = updatedData, warning = EntryWarning.None)
  }
}
