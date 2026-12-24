package com.example.ui.favorites

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.BudgetEntryRules
import com.example.domain.FavoriteMutationResult
import com.example.domain.FavoritesManager
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Category
import com.example.model.FavoriteEntry
import com.example.model.TransactionType
import com.example.ui.home.AccountPickerSheet
import com.example.ui.home.CategoryPickerSheet
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesBottomSheet(
  headerTitle: String,
  favorites: List<FavoriteEntry>,
  otherAccountFavorites: List<FavoriteEntry> = emptyList(),
  isCombinedScope: Boolean,
  accountsById: Map<String, Account>,
  categoriesById: Map<String, Category>,
  onTapFavorite: (FavoriteEntry) -> Unit,
  onLoadIntoKeypad: (FavoriteEntry) -> Unit,
  onClickAdd: () -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var tapLocked by remember { mutableStateOf(false) }

  LaunchedEffect(tapLocked) {
    if (tapLocked) {
      delay(950L)
      tapLocked = false
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = cs.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header row: title + compact "+ Add" pill
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = headerTitle,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = cs.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .weight(1f)
            .padding(end = 10.dp)
            .testTag("favorites_sheet_title"),
        )
        Surface(
          shape = tokens.chipShape,
          color = cs.primaryContainer,
          border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f)),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(tokens.chipShape)
            .clickable(onClick = onClickAdd)
            .testTag("favorites_sheet_add_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Add,
              contentDescription = null,
              tint = cs.primary,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = stringResource(R.string.favorites_add_button),
              style = MaterialTheme.typography.labelMedium.copy(
                color = cs.primary,
                fontWeight = FontWeight.SemiBold,
              ),
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }

      if (favorites.isEmpty() && otherAccountFavorites.isEmpty()) {
        Surface(
          shape = tokens.cardShape,
          color = cs.surfaceContainer,
          border = tokens.chipBorder(selected = false),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("favorites_empty_state"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.StarOutline,
              contentDescription = null,
              tint = tokens.textTertiary,
              modifier = Modifier.size(30.dp),
            )
            Text(
              text = stringResource(R.string.favorites_empty_state),
              style = MaterialTheme.typography.bodyMedium,
              color = tokens.textSecondary,
              textAlign = TextAlign.Center,
            )
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .testTag("favorites_sheet_list"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(favorites, key = { it.id }) { fav ->
            val account = accountsById[fav.accountId]
            val subtitle = FavoritesManager.subtitleForFavorite(fav, accountsById, categoriesById)
            FavoriteSheetRowCard(
              favorite = fav,
              subtitle = subtitle,
              accountBadge = if (isCombinedScope) account?.name else null,
              accountRole = account?.role,
              enabled = !tapLocked,
              onTapRow = {
                if (!tapLocked) {
                  tapLocked = true
                  onTapFavorite(fav)
                }
              },
              onTapPencil = { onLoadIntoKeypad(fav) },
            )
          }

          if (otherAccountFavorites.isNotEmpty()) {
            item(key = "favorites_other_accounts_header") {
              Text(
                text = stringResource(R.string.favorites_other_accounts_header).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                  color = tokens.textTertiary,
                  fontWeight = FontWeight.SemiBold,
                ),
                modifier = Modifier
                  .padding(top = if (favorites.isNotEmpty()) 6.dp else 0.dp, start = 2.dp)
                  .testTag("favorites_other_accounts_header"),
              )
            }
            items(otherAccountFavorites, key = { it.id }) { fav ->
              val account = accountsById[fav.accountId]
              val subtitle = FavoritesManager.subtitleForFavorite(fav, accountsById, categoriesById)
              FavoriteSheetRowCard(
                favorite = fav,
                subtitle = subtitle,
                accountBadge = account?.name,
                accountRole = account?.role,
                enabled = !tapLocked,
                onTapRow = {
                  if (!tapLocked) {
                    tapLocked = true
                    onTapFavorite(fav)
                  }
                },
                onTapPencil = { onLoadIntoKeypad(fav) },
              )
            }
          }
        }
      }

      Text(
        text = stringResource(R.string.favorites_helper_hint),
        style = MaterialTheme.typography.labelSmall,
        color = tokens.textTertiary,
        textAlign = TextAlign.Center,
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 2.dp),
      )
    }
  }
}

@Composable
private fun FavoriteSheetRowCard(
  favorite: FavoriteEntry,
  subtitle: String,
  accountBadge: String?,
  accountRole: AccountRole?,
  enabled: Boolean,
  onTapRow: () -> Unit,
  onTapPencil: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val amountColor = when (favorite.type) {
    TransactionType.INCOME -> tokens.statusGreen
    TransactionType.TRANSFER -> tokens.textSecondary
    TransactionType.EXPENSE -> cs.onSurface
  }
  val amountText = when (favorite.type) {
    TransactionType.INCOME -> "+${CurrencyFormatter.formatCad(favorite.amountCents)}"
    TransactionType.TRANSFER -> CurrencyFormatter.formatCad(favorite.amountCents)
    TransactionType.EXPENSE -> CurrencyFormatter.formatCad(favorite.amountCents)
  }

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .clip(tokens.cardShape)
      .clickable(enabled = enabled, onClick = onTapRow)
      .testTag("favorite_row_${favorite.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(tokens.smallShape)
          .background(cs.primaryContainer.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.Star,
          contentDescription = null,
          tint = cs.primary,
          modifier = Modifier.size(18.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = favorite.label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (!accountBadge.isNullOrBlank()) {
            val accentColors = if (accountRole == AccountRole.OTHER) {
              com.example.ui.theme.AccountAccentColors(tokens.otherFg, tokens.otherBg, tokens.otherFg)
            } else {
              com.example.ui.theme.resolveAccountRoleColors(
                role = accountRole,
                bothAccountsPresent = false,
                isDark = tokens.isDark,
                neutralForeground = tokens.textSecondary,
                neutralBackground = cs.surfaceContainerHigh,
              )
            }
            val badgeBg = accentColors.background
            val badgeFg = accentColors.foreground
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = badgeBg,
            ) {
              Text(
                text = accountBadge,
                style = MaterialTheme.typography.labelSmall.copy(
                  color = badgeFg,
                  fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
              )
            }
          }
        }
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Text(
        text = amountText,
        style = tokens.moneyBodyStyle.copy(
          color = amountColor,
          fontWeight = FontWeight.SemiBold,
        ),
        maxLines = 1,
        softWrap = false,
      )

      IconButton(
        onClick = onTapPencil,
        modifier = Modifier.testTag("favorite_load_${favorite.id}"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Edit,
          contentDescription = stringResource(R.string.cd_load_favorite_keypad),
          tint = tokens.textSecondary,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

internal data class FavoriteEditorInitialValues(
  val type: TransactionType,
  val amountText: String,
)

internal fun formatFavoriteAmountInput(amountCents: Long): String {
  val safeCents = amountCents.coerceAtLeast(0L)
  val dollars = safeCents / 100L
  val cents = safeCents % 100L
  return "$dollars.${cents.toString().padStart(2, '0')}"
}

internal fun resolveFavoriteEditorInitialValues(
  existingFavorite: FavoriteEntry?,
  initialType: TransactionType = TransactionType.EXPENSE,
  initialAmountCents: Long? = null,
  canTransfer: Boolean = true,
): FavoriteEditorInitialValues {
  if (existingFavorite != null) {
    return FavoriteEditorInitialValues(
      type = existingFavorite.type,
      amountText = formatFavoriteAmountInput(existingFavorite.amountCents),
    )
  }
  val resolvedType = if (initialType == TransactionType.TRANSFER && !canTransfer) {
    TransactionType.EXPENSE
  } else {
    initialType
  }
  val resolvedAmountText = if (initialAmountCents != null && initialAmountCents > 0L) {
    formatFavoriteAmountInput(initialAmountCents)
  } else {
    ""
  }
  return FavoriteEditorInitialValues(
    type = resolvedType,
    amountText = resolvedAmountText,
  )
}

@Composable
fun FavoriteEditorDialog(
  existingFavorite: FavoriteEntry?,
  accounts: List<Account>,
  allCategories: List<Category>,
  defaultAccountId: String,
  initialType: TransactionType = TransactionType.EXPENSE,
  initialAmountCents: Long? = null,
  onSave: (
    label: String,
    type: TransactionType,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    amountCents: Long,
    note: String,
  ) -> FavoriteMutationResult,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val canTransfer = accounts.size >= 2
  val initialValues = remember(existingFavorite?.id, initialType, initialAmountCents, canTransfer) {
    resolveFavoriteEditorInitialValues(
      existingFavorite = existingFavorite,
      initialType = initialType,
      initialAmountCents = initialAmountCents,
      canTransfer = canTransfer,
    )
  }

  var label by remember(existingFavorite?.id) {
    mutableStateOf(existingFavorite?.label.orEmpty())
  }
  var type by remember(existingFavorite?.id, initialValues.type) {
    mutableStateOf(initialValues.type)
  }
  var accountId by remember(existingFavorite?.id, defaultAccountId) {
    val preferred = existingFavorite?.accountId ?: defaultAccountId
    mutableStateOf(accounts.firstOrNull { it.id == preferred }?.id ?: accounts.first().id)
  }
  var toAccountId by remember(existingFavorite?.id) {
    mutableStateOf(
      existingFavorite?.toAccountId
        ?: accounts.firstOrNull { it.id != accountId }?.id,
    )
  }
  var categoryId by remember(existingFavorite?.id) {
    mutableStateOf(existingFavorite?.categoryId)
  }
  var amountText by remember(existingFavorite?.id, initialValues.amountText) {
    mutableStateOf(initialValues.amountText)
  }
  var noteText by remember(existingFavorite?.id) {
    mutableStateOf(existingFavorite?.note.orEmpty())
  }

  var labelError by remember { mutableStateOf(false) }
  var amountError by remember { mutableStateOf(false) }
  var transferError by remember { mutableStateOf(false) }

  var showFromPicker by remember { mutableStateOf(false) }
  var showToPicker by remember { mutableStateOf(false) }
  var showCategoryPicker by remember { mutableStateOf(false) }

  val currentAccount = accounts.firstOrNull { it.id == accountId } ?: accounts.first()
  val currentToAccount = accounts.firstOrNull { it.id == toAccountId && it.id != currentAccount.id }
    ?: accounts.firstOrNull { it.id != currentAccount.id }

  val scopedCategories = remember(allCategories, currentAccount.role, type) {
    BudgetEntryRules.scopedCategories(allCategories, currentAccount.role, type)
  }
  val activeCategory = scopedCategories.firstOrNull { it.id == categoryId }
    ?: scopedCategories.firstOrNull { it.parentId == null }
    ?: scopedCategories.firstOrNull()
  val categoryDisplayLabel = remember(activeCategory, allCategories, currentAccount.role, type) {
    BudgetEntryRules.formatCategoryChipLabel(activeCategory, allCategories, currentAccount.role, type)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = {
      Text(
        text = stringResource(
          if (existingFavorite == null) R.string.favorites_editor_add_title else R.string.favorites_editor_edit_title,
        ),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Label
        OutlinedTextField(
          value = label,
          onValueChange = {
            label = it
            labelError = false
          },
          label = { Text(stringResource(R.string.favorites_label_field)) },
          placeholder = { Text(stringResource(R.string.favorites_label_hint)) },
          singleLine = true,
          isError = labelError,
          supportingText = if (labelError) {
            { Text(stringResource(R.string.favorites_label_error)) }
          } else {
            null
          },
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
          shape = tokens.smallShape,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outline,
            focusedContainerColor = cs.surfaceContainer,
            unfocusedContainerColor = cs.surfaceContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("favorite_editor_label"),
        )

        // Type selector
        Surface(
          shape = tokens.chipShape,
          color = cs.surfaceContainer,
          border = tokens.chipBorder(selected = false),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        ) {
          Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            val options = listOf(
              Triple(TransactionType.EXPENSE, R.string.edit_type_expense, true),
              Triple(TransactionType.INCOME, R.string.edit_type_income, true),
              Triple(TransactionType.TRANSFER, R.string.edit_type_transfer, canTransfer),
            )
            options.forEach { (optionType, labelRes, enabled) ->
              val isSelected = type == optionType
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .weight(1f)
                  .height(40.dp)
                  .clip(tokens.chipShape)
                  .background(if (isSelected) cs.primaryContainer else Color.Transparent)
                  .semantics { selected = isSelected }
                  .clickable(enabled = enabled) {
                    type = optionType
                    transferError = false
                    categoryId = BudgetEntryRules.defaultCategoryId(allCategories, currentAccount.role, optionType)
                    if (optionType == TransactionType.TRANSFER && (toAccountId == null || toAccountId == accountId)) {
                      toAccountId = accounts.firstOrNull { it.id != accountId }?.id
                    }
                  }
                  .testTag("favorite_editor_type_${optionType.name.lowercase()}"),
              ) {
                Text(
                  text = stringResource(labelRes),
                  style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = when {
                      !enabled -> tokens.textTertiary.copy(alpha = 0.45f)
                      isSelected -> cs.primary
                      else -> tokens.textSecondary
                    },
                  ),
                )
              }
            }
          }
        }

        // Amount input
        OutlinedTextField(
          value = amountText,
          onValueChange = { input ->
            amountText = input.filter { it.isDigit() || it == '.' || it == ',' || it == '$' }
            amountError = false
          },
          label = { Text(stringResource(R.string.edit_amount_label)) },
          prefix = { Text("$ ", style = tokens.moneyBodyStyle, color = tokens.textSecondary) },
          textStyle = tokens.moneyBodyStyle.copy(color = cs.onSurface),
          singleLine = true,
          isError = amountError,
          supportingText = if (amountError) {
            { Text(stringResource(R.string.edit_amount_error)) }
          } else {
            null
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          shape = tokens.smallShape,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outline,
            focusedContainerColor = cs.surfaceContainer,
            unfocusedContainerColor = cs.surfaceContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("favorite_editor_amount"),
        )

        // Account picker
        FavoritePickerField(
          label = stringResource(
            if (type == TransactionType.TRANSFER) R.string.edit_from_account_label else R.string.edit_account_label,
          ),
          value = currentAccount.name,
          onClick = { showFromPicker = true },
          modifier = Modifier.testTag("favorite_editor_account"),
        )

        if (type == TransactionType.TRANSFER) {
          FavoritePickerField(
            label = stringResource(R.string.edit_to_account_label),
            value = currentToAccount?.name ?: "-",
            onClick = { showToPicker = true },
            modifier = Modifier.testTag("favorite_editor_to_account"),
          )
          if (transferError) {
            Text(
              text = stringResource(R.string.error_transfer_same_account),
              style = MaterialTheme.typography.labelSmall,
              color = tokens.statusRed,
            )
          }
        } else {
          FavoritePickerField(
            label = stringResource(R.string.edit_category_label),
            value = categoryDisplayLabel,
            icon = Icons.Outlined.LocalOffer,
            onClick = { showCategoryPicker = true },
            modifier = Modifier.testTag("favorite_editor_category"),
          )
        }

        // Optional note
        OutlinedTextField(
          value = noteText,
          onValueChange = { noteText = it },
          label = { Text(stringResource(R.string.edit_note_label)) },
          singleLine = false,
          maxLines = 2,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
          shape = tokens.smallShape,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outline,
            focusedContainerColor = cs.surfaceContainer,
            unfocusedContainerColor = cs.surfaceContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("favorite_editor_note"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val trimmedLabel = label.trim()
          val parsedCents = CurrencyFormatter.parseCadToCents(amountText)
          var hasErr = false
          if (trimmedLabel.isEmpty()) {
            labelError = true
            hasErr = true
          }
          if (parsedCents == null || parsedCents <= 0L) {
            amountError = true
            hasErr = true
          }
          if (type == TransactionType.TRANSFER && (currentToAccount == null || currentToAccount.id == currentAccount.id)) {
            transferError = true
            hasErr = true
          }
          if (hasErr || parsedCents == null) return@Button

          val result = onSave(
            trimmedLabel,
            type,
            currentAccount.id,
            if (type == TransactionType.TRANSFER) currentToAccount?.id else null,
            if (type == TransactionType.TRANSFER) null else activeCategory?.id,
            parsedCents,
            noteText,
          )
          when (result) {
            is FavoriteMutationResult.Success -> onDismiss()
            is FavoriteMutationResult.EmptyLabel -> labelError = true
            is FavoriteMutationResult.InvalidAmount -> amountError = true
            is FavoriteMutationResult.InvalidTransferAccounts -> transferError = true
            else -> Unit
          }
        },
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("favorite_editor_save"),
      ) {
        Text(stringResource(R.string.favorites_save_button))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  )

  if (showFromPicker) {
    AccountPickerSheet(
      title = stringResource(
        if (type == TransactionType.TRANSFER) R.string.sheet_transfer_from_title else R.string.edit_account_label,
      ),
      accounts = accounts,
      selectedAccountId = currentAccount.id,
      onSelect = { pickedId ->
        accountId = pickedId
        transferError = false
        val newRole = accounts.firstOrNull { it.id == pickedId }?.role ?: AccountRole.OTHER
        categoryId = BudgetEntryRules.defaultCategoryId(allCategories, newRole, type)
        if (toAccountId == pickedId) {
          toAccountId = accounts.firstOrNull { it.id != pickedId }?.id
        }
      },
      onDismiss = { showFromPicker = false },
    )
  }

  if (showToPicker) {
    AccountPickerSheet(
      title = stringResource(R.string.sheet_transfer_to_title),
      accounts = accounts,
      selectedAccountId = currentToAccount?.id,
      onSelect = { pickedId ->
        toAccountId = pickedId
        transferError = false
        if (accountId == pickedId) {
          accountId = accounts.firstOrNull { it.id != pickedId }?.id ?: accountId
        }
      },
      onDismiss = { showToPicker = false },
    )
  }

  if (showCategoryPicker) {
    CategoryPickerSheet(
      categories = scopedCategories,
      selectedCategoryId = activeCategory?.id,
      showParentHeaders = type == TransactionType.EXPENSE && currentAccount.role == AccountRole.OTHER,
      onSelect = { categoryId = it },
      onDismiss = { showCategoryPicker = false },
    )
  }
}

@Composable
fun SaveAsFavoriteDialog(
  suggestedLabel: String,
  onSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  var label by remember(suggestedLabel) { mutableStateOf(suggestedLabel) }
  var showError by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = {
      Text(
        text = stringResource(R.string.favorites_save_as_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = stringResource(R.string.favorites_save_as_body),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
        )
        OutlinedTextField(
          value = label,
          onValueChange = {
            label = it
            showError = false
          },
          label = { Text(stringResource(R.string.favorites_label_field)) },
          placeholder = { Text(stringResource(R.string.favorites_label_hint)) },
          singleLine = true,
          isError = showError,
          supportingText = if (showError) {
            { Text(stringResource(R.string.favorites_label_error)) }
          } else {
            null
          },
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
          shape = tokens.smallShape,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outline,
            focusedContainerColor = cs.surfaceContainer,
            unfocusedContainerColor = cs.surfaceContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("save_as_favorite_label_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val trimmed = label.trim()
          if (trimmed.isEmpty()) {
            showError = true
            return@Button
          }
          onSave(trimmed)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("save_as_favorite_confirm"),
      ) {
        Text(stringResource(R.string.favorites_save_button))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  )
}

@Composable
private fun FavoritePickerField(
  label: String,
  value: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = tokens.textTertiary,
      modifier = Modifier.padding(start = 4.dp),
    )
    Surface(
      shape = tokens.smallShape,
      color = cs.surfaceContainer,
      border = tokens.chipBorder(selected = false),
      modifier = modifier
        .fillMaxWidth()
        .height(48.dp)
        .clip(tokens.smallShape)
        .clickable(onClick = onClick),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          if (icon != null) {
            Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
          }
          Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Icon(
          imageVector = Icons.Outlined.KeyboardArrowDown,
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}
