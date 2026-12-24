package com.example.domain

import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.util.CurrencyFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class DateRangePreset {
  ALL,
  THIS_MONTH,
  LAST_MONTH,
  CUSTOM,
}

data class HistoryFilterState(
  val searchQuery: String = "",
  val accountId: String? = null,
  val type: TransactionType? = null,
  val categoryId: String? = null,
  val datePreset: DateRangePreset = DateRangePreset.ALL,
  val customStartDate: LocalDate? = null,
  val customEndDate: LocalDate? = null,
) {
  val hasActiveFilters: Boolean
    get() = searchQuery.isNotBlank() ||
      accountId != null ||
      type != null ||
      categoryId != null ||
      datePreset != DateRangePreset.ALL
}

data class ParentExpenseRollUp(
  val parentName: String,
  val amountCents: Long,
)

data class HistorySummary(
  val totalExpensesCents: Long,
  val totalIncomeCents: Long,
  val entryCount: Int,
  val transferCount: Int,
  val expenseRollUpByParent: List<ParentExpenseRollUp>,
)

data class HistoryDayGroup(
  val date: LocalDate,
  val dayExpenseTotalCents: Long,
  val transactions: List<Transaction>,
)

sealed interface HistoryMutationResult {
  data class Success(
    val updatedData: BudgetData,
    val warning: EntryWarning = EntryWarning.None,
  ) : HistoryMutationResult

  data object NotFound : HistoryMutationResult
  data object InvalidAmount : HistoryMutationResult
  data object InvalidTransferAccounts : HistoryMutationResult
  data class OverdraftBlocked(
    val accountName: String,
    val resultingBalanceCents: Long,
    val availableBalanceCents: Long,
    val reason: String,
  ) : HistoryMutationResult
}

object HistoryEngine {

  fun localDateOf(
    timestampEpochMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): LocalDate = Instant.ofEpochMilli(timestampEpochMillis).atZone(zoneId).toLocalDate()

  fun filterTransactions(
    data: BudgetData,
    filter: HistoryFilterState,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): List<Transaction> {
    val accountsById = data.accounts.associateBy { it.id }
    val categoriesById = data.categories.associateBy { it.id }
    val trimmedQuery = filter.searchQuery.trim().lowercase()

    val (rangeStart, rangeEnd) = resolveDateRange(filter, today)

    val isUncategorizedFilter = filter.categoryId == AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID
    val matchingCategoryIds: Set<String>? = if (isUncategorizedFilter) {
      null
    } else {
      filter.categoryId?.let { selectedId ->
        val selectedCat = categoriesById[selectedId]
        if (selectedCat == null) {
          setOf(selectedId)
        } else if (selectedCat.parentId == null) {
          val childIds = data.categories.filter { it.parentId == selectedCat.id }.map { it.id }
          (childIds + selectedCat.id).toSet()
        } else {
          setOf(selectedCat.id)
        }
      }
    }

    return data.transactions
      .asSequence()
      .filter { tx ->
        if (filter.type != null && tx.type != filter.type) return@filter false

        if (filter.accountId != null) {
          val matchesAccount = if (tx.type == TransactionType.TRANSFER) {
            tx.accountId == filter.accountId || tx.toAccountId == filter.accountId
          } else {
            tx.accountId == filter.accountId
          }
          if (!matchesAccount) return@filter false
        }

        if (isUncategorizedFilter) {
          if (tx.type == TransactionType.TRANSFER) return@filter false
          val cat = tx.categoryId?.let { categoriesById[it] }
          val isUncategorized = cat == null || cat.id in SettingsManager.BUILT_IN_PARENT_IDS
          if (!isUncategorized) return@filter false
        } else if (matchingCategoryIds != null) {
          if (tx.type == TransactionType.TRANSFER) return@filter false
          if (tx.categoryId == null || tx.categoryId !in matchingCategoryIds) return@filter false
        }

        if (rangeStart != null || rangeEnd != null) {
          val txDate = localDateOf(tx.timestampEpochMillis, zoneId)
          if (rangeStart != null && txDate.isBefore(rangeStart)) return@filter false
          if (rangeEnd != null && txDate.isAfter(rangeEnd)) return@filter false
        }

        if (trimmedQuery.isNotEmpty()) {
          if (!matchesQuery(tx, trimmedQuery, accountsById, categoriesById)) return@filter false
        }

        true
      }
      .sortedByDescending { it.timestampEpochMillis }
      .toList()
  }

  private fun resolveDateRange(
    filter: HistoryFilterState,
    today: LocalDate,
  ): Pair<LocalDate?, LocalDate?> = when (filter.datePreset) {
    DateRangePreset.ALL -> null to null
    DateRangePreset.THIS_MONTH -> {
      val ym = YearMonth.from(today)
      ym.atDay(1) to ym.atEndOfMonth()
    }
    DateRangePreset.LAST_MONTH -> {
      val ym = YearMonth.from(today).minusMonths(1)
      ym.atDay(1) to ym.atEndOfMonth()
    }
    DateRangePreset.CUSTOM -> {
      val start = filter.customStartDate
      val end = filter.customEndDate
      if (start != null && end != null && start.isAfter(end)) {
        end to start
      } else {
        start to end
      }
    }
  }

  private fun matchesQuery(
    tx: Transaction,
    query: String,
    accountsById: Map<String, Account>,
    categoriesById: Map<String, Category>,
  ): Boolean {
    if (tx.note.lowercase().contains(query)) return true

    val sourceAccount = accountsById[tx.accountId]?.name?.lowercase().orEmpty()
    if (sourceAccount.contains(query)) return true

    if (tx.type == TransactionType.TRANSFER) {
      val destAccount = tx.toAccountId?.let { accountsById[it]?.name?.lowercase() }.orEmpty()
      if (destAccount.contains(query)) return true
      if ("transfer".contains(query)) return true
    }

    val category = tx.categoryId?.let { categoriesById[it] }
    if (category != null) {
      if (category.name.lowercase().contains(query)) return true
      val parentName = category.parentId?.let { categoriesById[it]?.name?.lowercase() }.orEmpty()
      if (parentName.contains(query)) return true
    }

    // Amount search (matches "$4.00", "4.00", "4", "1,000.00", "1000.00", "1000")
    val formattedCad = CurrencyFormatter.formatCad(tx.amountCents).lowercase()
    val noSymbol = formattedCad.removePrefix("$")
    val noCommas = noSymbol.replace(",", "")
    val wholeDollars = if (tx.amountCents % 100L == 0L) (tx.amountCents / 100L).toString() else ""
    if (formattedCad.contains(query) || noSymbol.contains(query) || noCommas.contains(query)) return true
    if (wholeDollars.isNotEmpty() && wholeDollars.contains(query)) return true

    return false
  }

  fun summarizeFiltered(
    filtered: List<Transaction>,
    data: BudgetData,
  ): HistorySummary {
    val categoriesById = data.categories.associateBy { it.id }
    val accountsById = data.accounts.associateBy { it.id }

    var totalExpenses = 0L
    var totalIncome = 0L
    var transferCount = 0
    val parentTotals = linkedMapOf<String, Long>()

    filtered.forEach { tx ->
      when (tx.type) {
        TransactionType.EXPENSE -> {
          totalExpenses += tx.amountCents
          val parentName = resolveParentCategoryName(tx, categoriesById, accountsById)
          parentTotals[parentName] = (parentTotals[parentName] ?: 0L) + tx.amountCents
        }
        TransactionType.INCOME -> {
          totalIncome += tx.amountCents
        }
        TransactionType.TRANSFER -> {
          transferCount++
        }
      }
    }

    val rollUps = parentTotals.entries.map { (name, cents) ->
      ParentExpenseRollUp(parentName = name, amountCents = cents)
    }

    return HistorySummary(
      totalExpensesCents = totalExpenses,
      totalIncomeCents = totalIncome,
      entryCount = filtered.size,
      transferCount = transferCount,
      expenseRollUpByParent = rollUps,
    )
  }

  private fun resolveParentCategoryName(
    tx: Transaction,
    categoriesById: Map<String, Category>,
    accountsById: Map<String, Account>,
  ): String {
    val cat = tx.categoryId?.let { categoriesById[it] }
    if (cat != null) {
      if (cat.parentId == null) return cat.name
      val parent = categoriesById[cat.parentId]
      if (parent != null) return parent.name
    }
    return when (accountsById[tx.accountId]?.role) {
      AccountRole.NEEDS -> "Simplii"
      AccountRole.WANTS -> "Tangerine"
      else -> "Other"
    }
  }

  fun groupByDate(
    filtered: List<Transaction>,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): List<HistoryDayGroup> = filtered
    .groupBy { localDateOf(it.timestampEpochMillis, zoneId) }
    .entries
    .sortedByDescending { it.key }
    .map { (date, txs) ->
      HistoryDayGroup(
        date = date,
        dayExpenseTotalCents = txs
          .filter { it.type == TransactionType.EXPENSE }
          .sumOf { it.amountCents },
        transactions = txs.sortedByDescending { it.timestampEpochMillis },
      )
    }

  /**
   * Deletes a transaction by reversing its exact balance (and monthInflowCents if INCOME in activeMonthKey).
   * Blocks the delete if ANY account would drop below $0.00.
   */
  fun deleteTransaction(
    data: BudgetData,
    transactionId: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): HistoryMutationResult {
    val original = data.transactions.firstOrNull { it.id == transactionId }
      ?: return HistoryMutationResult.NotFound

    val reversedAccounts = applyReversal(
      accounts = data.accounts,
      original = original,
      activeMonthKey = data.settings.activeMonthKey,
      zoneId = zoneId,
    )

    val overdraftAccount = reversedAccounts.firstOrNull { it.currentBalanceCents < 0L }
    if (overdraftAccount != null) {
      val origAccount = data.accounts.first { it.id == overdraftAccount.id }
      return HistoryMutationResult.OverdraftBlocked(
        accountName = origAccount.name,
        resultingBalanceCents = overdraftAccount.currentBalanceCents,
        availableBalanceCents = origAccount.currentBalanceCents,
        reason = "Deleting this entry would bring ${origAccount.name} below $0.00.",
      )
    }

    val updatedData = data.copy(
      accounts = reversedAccounts,
      transactions = data.transactions.filterNot { it.id == transactionId },
    )
    return HistoryMutationResult.Success(updatedData = updatedData)
  }

  /**
   * Edits a transaction strictly as:
   * (1) Reverse original balance effect (& monthInflowCents if original was INCOME in activeMonthKey),
   * (2) Apply updated transaction (& monthInflowCents only if updated is INCOME in activeMonthKey).
   * Checks the final balance of EVERY account so no account can ever become negative.
   */
  fun editTransaction(
    data: BudgetData,
    originalId: String,
    updatedType: TransactionType,
    updatedAmountCents: Long,
    updatedAccountId: String,
    updatedToAccountId: String?,
    updatedCategoryId: String?,
    updatedTimestampEpochMillis: Long,
    updatedNote: String,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): HistoryMutationResult {
    val original = data.transactions.firstOrNull { it.id == originalId }
      ?: return HistoryMutationResult.NotFound

    if (updatedAmountCents <= 0L) return HistoryMutationResult.InvalidAmount
    if (data.accounts.none { it.id == updatedAccountId }) return HistoryMutationResult.InvalidAmount

    if (updatedType == TransactionType.TRANSFER) {
      if (updatedToAccountId == null || updatedToAccountId == updatedAccountId) {
        return HistoryMutationResult.InvalidTransferAccounts
      }
      if (data.accounts.none { it.id == updatedToAccountId }) {
        return HistoryMutationResult.InvalidTransferAccounts
      }
    }

    val activeMonthKey = data.settings.activeMonthKey
    val activeMonth = BudgetMathCalculator.parseMonthKey(activeMonthKey, fallback = today)

    // Step 1: Reverse original transaction
    val afterReversal = applyReversal(
      accounts = data.accounts,
      original = original,
      activeMonthKey = activeMonthKey,
      zoneId = zoneId,
    )

    // Step 2: Apply updated transaction
    val updatedTx = Transaction(
      id = original.id,
      type = updatedType,
      amountCents = updatedAmountCents,
      accountId = updatedAccountId,
      toAccountId = if (updatedType == TransactionType.TRANSFER) updatedToAccountId else null,
      categoryId = if (updatedType == TransactionType.TRANSFER) null else updatedCategoryId,
      timestampEpochMillis = updatedTimestampEpochMillis,
      note = updatedNote.trim(),
    )
    val updatedIsInActiveMonth = YearMonth.from(localDateOf(updatedTimestampEpochMillis, zoneId)) == activeMonth

    val afterApply = afterReversal.map { account ->
      when (updatedType) {
        TransactionType.EXPENSE -> {
          if (account.id == updatedAccountId) {
            account.copy(currentBalanceCents = account.currentBalanceCents - updatedAmountCents)
          } else {
            account
          }
        }
        TransactionType.INCOME -> {
          if (account.id == updatedAccountId) {
            account.copy(
              currentBalanceCents = account.currentBalanceCents + updatedAmountCents,
              monthInflowCents = if (updatedIsInActiveMonth) {
                account.monthInflowCents + updatedAmountCents
              } else {
                account.monthInflowCents
              },
            )
          } else {
            account
          }
        }
        TransactionType.TRANSFER -> {
          when (account.id) {
            updatedAccountId -> account.copy(
              currentBalanceCents = account.currentBalanceCents - updatedAmountCents,
            )
            updatedToAccountId -> account.copy(
              currentBalanceCents = account.currentBalanceCents + updatedAmountCents,
            )
            else -> account
          }
        }
      }
    }

    // Hard-floor check across ALL accounts
    val overdraftAccount = afterApply.firstOrNull { it.currentBalanceCents < 0L }
    if (overdraftAccount != null) {
      val origAccount = data.accounts.first { it.id == overdraftAccount.id }
      return HistoryMutationResult.OverdraftBlocked(
        accountName = origAccount.name,
        resultingBalanceCents = overdraftAccount.currentBalanceCents,
        availableBalanceCents = origAccount.currentBalanceCents,
        reason = "This change would bring ${origAccount.name} below $0.00.",
      )
    }

    val updatedData = data.copy(
      accounts = afterApply,
      transactions = data.transactions.map { if (it.id == original.id) updatedTx else it },
    )

    // Check Wants warnings if edited transaction is a WANTS expense
    val warning = if (updatedType == TransactionType.EXPENSE) {
      val targetAcc = updatedData.accounts.firstOrNull { it.id == updatedAccountId }
      if (targetAcc?.role == AccountRole.WANTS) {
        val wantsSummary = BudgetMathCalculator.calculateWantsSummary(
          account = targetAcc,
          transactions = updatedData.transactions,
          wantsKeepPercent = updatedData.settings.wantsKeepPercent,
          today = today,
          activeMonthKey = activeMonthKey,
          zoneId = zoneId,
        )
        when (wantsSummary.status) {
          WantsBudgetStatus.RED -> EntryWarning.WantsKeepDipped(
            accountName = targetAcc.name,
            dippedAmountCents = wantsSummary.dippedAmountCents,
            keepTargetCents = wantsSummary.keepTargetCents,
            newBalanceCents = targetAcc.currentBalanceCents,
          )
          WantsBudgetStatus.AMBER -> EntryWarning.WantsPaceOver(
            accountName = targetAcc.name,
            overAmountCents = -wantsSummary.remainingTodayCents,
          )
          WantsBudgetStatus.GREEN -> EntryWarning.None
        }
      } else {
        EntryWarning.None
      }
    } else {
      EntryWarning.None
    }

    return HistoryMutationResult.Success(updatedData = updatedData, warning = warning)
  }

  private fun applyReversal(
    accounts: List<Account>,
    original: Transaction,
    activeMonthKey: String,
    zoneId: ZoneId,
  ): List<Account> {
    val activeMonth = BudgetMathCalculator.parseMonthKey(activeMonthKey)
    val origInActiveMonth = YearMonth.from(localDateOf(original.timestampEpochMillis, zoneId)) == activeMonth

    return accounts.map { account ->
      when (original.type) {
        TransactionType.EXPENSE -> {
          if (account.id == original.accountId) {
            account.copy(currentBalanceCents = account.currentBalanceCents + original.amountCents)
          } else {
            account
          }
        }
        TransactionType.INCOME -> {
          if (account.id == original.accountId) {
            account.copy(
              currentBalanceCents = account.currentBalanceCents - original.amountCents,
              monthInflowCents = if (origInActiveMonth) {
                (account.monthInflowCents - original.amountCents).coerceAtLeast(0L)
              } else {
                account.monthInflowCents
              },
            )
          } else {
            account
          }
        }
        TransactionType.TRANSFER -> {
          when (account.id) {
            original.accountId -> account.copy(
              currentBalanceCents = account.currentBalanceCents + original.amountCents,
            )
            original.toAccountId -> account.copy(
              currentBalanceCents = account.currentBalanceCents - original.amountCents,
            )
            else -> account
          }
        }
      }
    }
  }
}
