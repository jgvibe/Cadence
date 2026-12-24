package com.example.domain

import com.example.model.Account
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.FavoriteEntry
import com.example.model.Transaction
import com.example.model.TransactionType
import java.util.UUID

sealed interface FavoriteMutationResult {
  data class Success(val updatedData: BudgetData, val favorite: FavoriteEntry? = null) : FavoriteMutationResult
  data object EmptyLabel : FavoriteMutationResult
  data object InvalidAmount : FavoriteMutationResult
  data object InvalidAccount : FavoriteMutationResult
  data object InvalidTransferAccounts : FavoriteMutationResult
  data object NotFound : FavoriteMutationResult
}

/**
 * Pure Kotlin domain rules for Favorites speed-dial templates:
 * - Reusable templates (no date stored)
 * - Updating/deleting a Favorite never mutates existing History transactions
 * - Ordering normalized by contiguous sortOrder
 */
object FavoritesManager {

  fun sortedFavorites(data: BudgetData): List<FavoriteEntry> =
    data.favorites.sortedBy { it.sortOrder }

  fun favoritesForScope(
    data: BudgetData,
    selectedPillId: String,
    combinedPillId: String,
  ): List<FavoriteEntry> {
    val ordered = sortedFavorites(data)
    return if (selectedPillId == combinedPillId) {
      ordered
    } else {
      ordered.filter { it.accountId == selectedPillId }
    }
  }

  /**
   * Partitions sorted favorites into (currentScopeFavorites, otherAccountFavorites).
   * When Combined is selected, all favorites are returned in the first list and the second is empty.
   */
  fun partitionFavoritesForScope(
    data: BudgetData,
    selectedPillId: String,
    combinedPillId: String,
  ): Pair<List<FavoriteEntry>, List<FavoriteEntry>> {
    val ordered = sortedFavorites(data)
    if (selectedPillId == combinedPillId) {
      return ordered to emptyList()
    }
    return ordered.partition { it.accountId == selectedPillId }
  }

  fun countFavoritesForCategory(data: BudgetData, categoryId: String): Int =
    data.favorites.count { it.categoryId == categoryId }

  fun countFavoritesForAccount(data: BudgetData, accountId: String): Int =
    data.favorites.count { fav ->
      fav.accountId == accountId || (fav.type == TransactionType.TRANSFER && fav.toAccountId == accountId)
    }

  fun addFavorite(
    data: BudgetData,
    rawLabel: String,
    type: TransactionType,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    amountCents: Long,
    rawNote: String,
    newId: String = "fav_${UUID.randomUUID()}",
  ): FavoriteMutationResult {
    val label = rawLabel.trim()
    if (label.isEmpty()) return FavoriteMutationResult.EmptyLabel
    if (amountCents <= 0L) return FavoriteMutationResult.InvalidAmount

    val account = data.accounts.firstOrNull { it.id == accountId }
      ?: return FavoriteMutationResult.InvalidAccount

    val resolvedToAccountId: String?
    val resolvedCategoryId: String?
    if (type == TransactionType.TRANSFER) {
      if (toAccountId.isNullOrBlank() || toAccountId == accountId || data.accounts.none { it.id == toAccountId }) {
        return FavoriteMutationResult.InvalidTransferAccounts
      }
      resolvedToAccountId = toAccountId
      resolvedCategoryId = null
    } else {
      resolvedToAccountId = null
      resolvedCategoryId = categoryId?.takeIf { id -> data.categories.any { it.id == id } }
        ?: BudgetEntryRules.defaultCategoryId(data.categories, account.role, type)
    }

    val nextSortOrder = (data.favorites.maxOfOrNull { it.sortOrder } ?: -1) + 1
    val favorite = FavoriteEntry(
      id = newId,
      label = label,
      type = type,
      accountId = account.id,
      toAccountId = resolvedToAccountId,
      categoryId = resolvedCategoryId,
      amountCents = amountCents,
      note = rawNote.trim(),
      sortOrder = nextSortOrder,
    )
    return FavoriteMutationResult.Success(
      updatedData = data.copy(favorites = (data.favorites + favorite).sortedBy { it.sortOrder }),
      favorite = favorite,
    )
  }

  fun updateFavorite(
    data: BudgetData,
    favoriteId: String,
    rawLabel: String,
    type: TransactionType,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    amountCents: Long,
    rawNote: String,
  ): FavoriteMutationResult {
    val existing = data.favorites.firstOrNull { it.id == favoriteId }
      ?: return FavoriteMutationResult.NotFound
    val label = rawLabel.trim()
    if (label.isEmpty()) return FavoriteMutationResult.EmptyLabel
    if (amountCents <= 0L) return FavoriteMutationResult.InvalidAmount

    val account = data.accounts.firstOrNull { it.id == accountId }
      ?: return FavoriteMutationResult.InvalidAccount

    val resolvedToAccountId: String?
    val resolvedCategoryId: String?
    if (type == TransactionType.TRANSFER) {
      if (toAccountId.isNullOrBlank() || toAccountId == accountId || data.accounts.none { it.id == toAccountId }) {
        return FavoriteMutationResult.InvalidTransferAccounts
      }
      resolvedToAccountId = toAccountId
      resolvedCategoryId = null
    } else {
      resolvedToAccountId = null
      resolvedCategoryId = categoryId?.takeIf { id -> data.categories.any { it.id == id } }
        ?: BudgetEntryRules.defaultCategoryId(data.categories, account.role, type)
    }

    val updated = existing.copy(
      label = label,
      type = type,
      accountId = account.id,
      toAccountId = resolvedToAccountId,
      categoryId = resolvedCategoryId,
      amountCents = amountCents,
      note = rawNote.trim(),
    )
    return FavoriteMutationResult.Success(
      updatedData = data.copy(
        favorites = data.favorites.map { if (it.id == favoriteId) updated else it }.sortedBy { it.sortOrder },
      ),
      favorite = updated,
    )
  }

  fun deleteFavorite(
    data: BudgetData,
    favoriteId: String,
  ): FavoriteMutationResult {
    if (data.favorites.none { it.id == favoriteId }) return FavoriteMutationResult.NotFound
    val normalized = data.favorites
      .filterNot { it.id == favoriteId }
      .sortedBy { it.sortOrder }
      .mapIndexed { index, fav -> fav.copy(sortOrder = index) }
    return FavoriteMutationResult.Success(updatedData = data.copy(favorites = normalized))
  }

  /**
   * Moves a favorite one position up (direction = -1) or down (direction = +1).
   */
  fun moveFavorite(
    data: BudgetData,
    favoriteId: String,
    direction: Int,
  ): FavoriteMutationResult {
    val ordered = sortedFavorites(data).toMutableList()
    val index = ordered.indexOfFirst { it.id == favoriteId }
    if (index == -1) return FavoriteMutationResult.NotFound
    val targetIndex = (index + direction).coerceIn(0, ordered.lastIndex)
    if (targetIndex == index) {
      return FavoriteMutationResult.Success(updatedData = data)
    }
    val item = ordered.removeAt(index)
    ordered.add(targetIndex, item)
    val reindexed = ordered.mapIndexed { idx, fav -> fav.copy(sortOrder = idx) }
    return FavoriteMutationResult.Success(updatedData = data.copy(favorites = reindexed))
  }

  fun suggestLabelFromTransaction(
    transaction: Transaction,
    categories: List<Category>,
  ): String {
    val trimmedNote = transaction.note.trim()
    if (trimmedNote.isNotEmpty()) {
      return if (trimmedNote.length > 28) trimmedNote.take(28).trimEnd() else trimmedNote
    }
    if (transaction.type == TransactionType.TRANSFER) {
      return "Transfer"
    }
    val catName = categories.firstOrNull { it.id == transaction.categoryId }?.name?.trim()
    return if (!catName.isNullOrEmpty()) catName else "Quick Entry"
  }

  fun subtitleForFavorite(
    favorite: FavoriteEntry,
    accountsById: Map<String, Account>,
    categoriesById: Map<String, Category>,
  ): String {
    if (favorite.type == TransactionType.TRANSFER) {
      val fromName = accountsById[favorite.accountId]?.name ?: "Account"
      val toName = accountsById[favorite.toAccountId]?.name ?: "Account"
      val base = "$fromName → $toName"
      val note = favorite.note.trim()
      return if (note.isNotEmpty()) "$base · $note" else base
    }
    val cat = categoriesById[favorite.categoryId]
    val categoryName = if (cat == null || cat.parentId == null) "None" else cat.name
    val note = favorite.note.trim()
    return if (note.isNotEmpty()) "$categoryName · $note" else categoryName
  }
}
