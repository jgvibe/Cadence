package com.example.domain

import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.TransactionType
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

sealed interface CategoryMutationResult {
  data class Success(val updatedData: BudgetData) : CategoryMutationResult
  data object EmptyName : CategoryMutationResult
  data object DuplicateName : CategoryMutationResult
  data object InvalidParent : CategoryMutationResult
  data object BuiltInParentLocked : CategoryMutationResult
  data object NotFound : CategoryMutationResult
}

sealed interface AccountMutationResult {
  data class Success(val updatedData: BudgetData) : AccountMutationResult
  data object EmptyName : AccountMutationResult
  data object NotFound : AccountMutationResult
}

data class NeedsRolloverRow(
  val accountName: String,
  val endingBalanceCents: Long,
  val usedPercent: Int,
)

data class WantsRolloverRow(
  val accountName: String,
  val endingBalanceCents: Long,
  val keepTargetCents: Long,
  val keepGoalMet: Boolean,
  val dippedAmountCents: Long,
)

data class MonthRolloverSummary(
  val closingMonthKey: String,
  val closingMonthName: String,
  val newMonthKey: String,
  val newMonthName: String,
  val needsRows: List<NeedsRolloverRow>,
  val wantsRows: List<WantsRolloverRow>,
)

/**
 * Pure Kotlin domain rules for Stage 4 Settings:
 * - Category management strictly locked to the 3 built-in parent groups
 * - Account CRUD with history integrity guards
 * - 1st-of-the-month rollover summary and execution
 */
object SettingsManager {

  /** Legacy stored category ID, not an AccountRole value. Must not change. */
  const val CATEGORY_PARENT_NEEDS_ID = "cat_needs"
  /** Legacy stored category ID, not an AccountRole value. Must not change. */
  const val CATEGORY_PARENT_WANTS_ID = "cat_wants"
  const val CATEGORY_PARENT_INCOME_ID = "cat_income"

  val BUILT_IN_PARENT_IDS: Set<String> = setOf(
    CATEGORY_PARENT_NEEDS_ID,
    CATEGORY_PARENT_WANTS_ID,
    CATEGORY_PARENT_INCOME_ID,
  )

  val BUILT_IN_PARENTS: List<Category> = listOf(
    Category(id = CATEGORY_PARENT_NEEDS_ID, name = "Needs", kind = CategoryKind.EXPENSE, parentId = null),
    Category(id = CATEGORY_PARENT_WANTS_ID, name = "Wants", kind = CategoryKind.EXPENSE, parentId = null),
    Category(id = CATEGORY_PARENT_INCOME_ID, name = "Income", kind = CategoryKind.INCOME, parentId = null),
  )

  fun resolveParentCategories(categories: List<Category>): List<Category> =
    BUILT_IN_PARENTS.map { builtIn ->
      categories.firstOrNull { it.id == builtIn.id && it.parentId == null } ?: builtIn
    }

  // --- Category Management ---

  fun sortSubcategories(
    children: List<Category>,
  ): List<Category> = children.sortedWith(
    compareBy<Category> { it.name.lowercase() }.thenBy { it.id },
  )

  fun addSubcategory(
    data: BudgetData,
    parentId: String,
    rawName: String,
    newId: String = "cat_${UUID.randomUUID()}",
  ): CategoryMutationResult {
    if (parentId !in BUILT_IN_PARENT_IDS) return CategoryMutationResult.InvalidParent
    val parent = data.categories.firstOrNull { it.id == parentId && it.parentId == null }
      ?: BUILT_IN_PARENTS.firstOrNull { it.id == parentId }
      ?: return CategoryMutationResult.InvalidParent

    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return CategoryMutationResult.EmptyName

    val isDuplicate = data.categories.any {
      it.parentId == parent.id && it.name.equals(trimmed, ignoreCase = true)
    } || parent.name.equals(trimmed, ignoreCase = true)
    if (isDuplicate) return CategoryMutationResult.DuplicateName

    val newCategory = Category(
      id = newId,
      name = trimmed,
      kind = parent.kind,
      parentId = parent.id,
    )
    val missingParents = BUILT_IN_PARENTS.filter { builtIn ->
      data.categories.none { it.id == builtIn.id && it.parentId == null }
    }
    return CategoryMutationResult.Success(
      data.copy(categories = missingParents + data.categories + newCategory),
    )
  }

  fun renameSubcategory(
    data: BudgetData,
    categoryId: String,
    rawNewName: String,
  ): CategoryMutationResult {
    val existing = data.categories.firstOrNull { it.id == categoryId }
      ?: return CategoryMutationResult.NotFound
    if (existing.id in BUILT_IN_PARENT_IDS || existing.parentId == null) {
      return CategoryMutationResult.BuiltInParentLocked
    }

    val trimmed = rawNewName.trim()
    if (trimmed.isEmpty()) return CategoryMutationResult.EmptyName

    val parent = data.categories.firstOrNull { it.id == existing.parentId }
    val isDuplicate = data.categories.any {
      it.id != existing.id &&
        it.parentId == existing.parentId &&
        it.name.equals(trimmed, ignoreCase = true)
    } || (parent != null && parent.name.equals(trimmed, ignoreCase = true))
    if (isDuplicate) return CategoryMutationResult.DuplicateName

    return CategoryMutationResult.Success(
      data.copy(
        categories = data.categories.map { cat ->
          if (cat.id == categoryId) cat.copy(name = trimmed) else cat
        },
      ),
    )
  }

  fun countTransactionsForCategory(data: BudgetData, categoryId: String): Int =
    data.transactions.count { it.categoryId == categoryId }

  /**
   * Deletes a subcategory and safely reassigns every transaction referencing it
   * to the same parent's general default ID (never losing amounts or balances).
   */
  fun deleteSubcategory(
    data: BudgetData,
    categoryId: String,
  ): CategoryMutationResult {
    val existing = data.categories.firstOrNull { it.id == categoryId }
      ?: return CategoryMutationResult.NotFound
    if (existing.id in BUILT_IN_PARENT_IDS || existing.parentId == null) {
      return CategoryMutationResult.BuiltInParentLocked
    }

    val fallbackParentId = existing.parentId
    val updatedTransactions = data.transactions.map { tx ->
      if (tx.categoryId == categoryId) tx.copy(categoryId = fallbackParentId) else tx
    }
    val updatedFavorites = data.favorites.map { fav ->
      if (fav.categoryId == categoryId) fav.copy(categoryId = fallbackParentId) else fav
    }
    val updatedCategories = data.categories.filterNot { it.id == categoryId }

    return CategoryMutationResult.Success(
      data.copy(
        categories = updatedCategories,
        transactions = updatedTransactions,
        favorites = updatedFavorites,
      ),
    )
  }

  // --- Account Management ---

  fun editAccount(
    data: BudgetData,
    accountId: String,
    rawNewName: String,
    newRole: AccountRole,
  ): AccountMutationResult {
    if (data.accounts.none { it.id == accountId }) return AccountMutationResult.NotFound
    val trimmed = rawNewName.trim()
    if (trimmed.isEmpty()) return AccountMutationResult.EmptyName

    return AccountMutationResult.Success(
      data.copy(
        accounts = data.accounts.map { account ->
          if (account.id == accountId) {
            account.copy(name = trimmed, role = newRole)
          } else {
            account
          }
        },
      ),
    )
  }

  // --- Month Rollover ---

  fun needsMonthRollover(
    activeMonthKey: String,
    today: LocalDate = LocalDate.now(),
  ): Boolean = YearMonth.from(today).toString() != activeMonthKey

  fun buildRolloverSummary(
    data: BudgetData,
    newMonthKey: String = YearMonth.now().toString(),
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): MonthRolloverSummary {
    val closingMonthKey = data.settings.activeMonthKey
    val closingMonthName = BudgetMathCalculator.monthDisplayName(closingMonthKey)
    val newMonthName = BudgetMathCalculator.monthDisplayName(newMonthKey)

    val needsRows = data.accounts
      .filter { it.role == AccountRole.NEEDS }
      .map { account ->
        val summary = BudgetMathCalculator.calculateNeedsSummary(
          account = account,
          transactions = data.transactions,
          activeMonthKey = closingMonthKey,
          zoneId = zoneId,
        )
        NeedsRolloverRow(
          accountName = account.name,
          endingBalanceCents = account.currentBalanceCents,
          usedPercent = summary.usedPercent,
        )
      }

    val wantsRows = data.accounts
      .filter { it.role == AccountRole.WANTS }
      .map { account ->
        val summary = BudgetMathCalculator.calculateWantsSummary(
          account = account,
          transactions = data.transactions,
          wantsKeepPercent = data.settings.wantsKeepPercent,
          today = today,
          activeMonthKey = closingMonthKey,
          zoneId = zoneId,
        )
        WantsRolloverRow(
          accountName = account.name,
          endingBalanceCents = account.currentBalanceCents,
          keepTargetCents = summary.keepTargetCents,
          keepGoalMet = account.currentBalanceCents >= summary.keepTargetCents,
          dippedAmountCents = summary.dippedAmountCents,
        )
      }

    return MonthRolloverSummary(
      closingMonthKey = closingMonthKey,
      closingMonthName = closingMonthName,
      newMonthKey = newMonthKey,
      newMonthName = newMonthName,
      needsRows = needsRows,
      wantsRows = wantsRows,
    )
  }

  /**
   * Starts the new month: preserves every account's real currentBalanceCents,
   * resets startOfMonthBalanceCents and monthInflowCents to currentBalanceCents,
   * saves the chosen wantsKeepPercent, and updates activeMonthKey.
   */
  fun applyMonthRollover(
    data: BudgetData,
    newMonthKey: String,
    newWantsKeepPercent: Int,
  ): BudgetData {
    val updatedAccounts = data.accounts.map { account ->
      account.copy(
        startOfMonthBalanceCents = account.currentBalanceCents,
        monthInflowCents = account.currentBalanceCents,
      )
    }
    return data.copy(
      accounts = updatedAccounts,
      settings = data.settings.copy(
        activeMonthKey = newMonthKey,
        wantsKeepPercent = newWantsKeepPercent.coerceIn(0, 100),
      ),
    )
  }
}
