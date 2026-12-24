package com.example.ui.history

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.BudgetEntryRules
import com.example.domain.CategoryMutationResult
import com.example.domain.FavoritesManager
import com.example.domain.HistoryEngine
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Category
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.ui.favorites.SaveAsFavoriteDialog
import com.example.ui.home.AccountPickerSheet
import com.example.ui.home.CategoryPickerSheet
import com.example.ui.home.EntryDatePickerDialog
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val editDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTransactionSheet(
  transaction: Transaction,
  accounts: List<Account>,
  allCategories: List<Category>,
  onSave: (
    type: TransactionType,
    amountCents: Long,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    date: LocalDate,
    note: String,
  ) -> Unit,
  onSaveCopy: (
    type: TransactionType,
    amountCents: Long,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    date: LocalDate,
    note: String,
  ) -> Unit,
  onSaveAsFavorite: (label: String) -> Unit,
  onDelete: () -> Unit,
  onDismiss: () -> Unit,
  onAddCategory: (parentId: String, name: String) -> CategoryMutationResult,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var type by remember(transaction.id) { mutableStateOf(transaction.type) }
  var amountText by remember(transaction.id) {
    mutableStateOf(
      String.format(Locale.ROOT, "%.2f", transaction.amountCents / 100.0),
    )
  }
  var amountError by remember(transaction.id) { mutableStateOf(false) }
  var accountId by remember(transaction.id) { mutableStateOf(transaction.accountId) }
  var toAccountId by remember(transaction.id) {
    mutableStateOf(
      transaction.toAccountId
        ?: accounts.firstOrNull { it.id != transaction.accountId }?.id,
    )
  }
  var categoryId by remember(transaction.id) { mutableStateOf(transaction.categoryId) }
  var selectedDate by remember(transaction.id) {
    mutableStateOf(HistoryEngine.localDateOf(transaction.timestampEpochMillis))
  }
  var noteText by remember(transaction.id) { mutableStateOf(transaction.note) }
  var isCopyMode by remember(transaction.id) { mutableStateOf(false) }

  var showFromPicker by remember { mutableStateOf(false) }
  var showToPicker by remember { mutableStateOf(false) }
  var showCategoryPicker by remember { mutableStateOf(false) }
  var showDatePicker by remember { mutableStateOf(false) }
  var showDeleteConfirm by remember { mutableStateOf(false) }
  var showSaveAsFavoriteDialog by remember { mutableStateOf(false) }

  val currentAccount = accounts.firstOrNull { it.id == accountId } ?: accounts.first()
  val currentToAccount = accounts.firstOrNull { it.id == toAccountId && it.id != accountId }
    ?: accounts.firstOrNull { it.id != accountId }
  val canTransfer = accounts.size >= 2

  val scopedCategories = remember(allCategories, currentAccount.role, type) {
    BudgetEntryRules.scopedCategories(allCategories, currentAccount.role, type)
  }
  val activeCategory = scopedCategories.firstOrNull { it.id == categoryId }
    ?: scopedCategories.firstOrNull { it.parentId == null }
    ?: scopedCategories.firstOrNull()

  val categoryDisplayLabel = remember(activeCategory, allCategories, currentAccount.role, type) {
    BudgetEntryRules.formatCategoryChipLabel(activeCategory, allCategories, currentAccount.role, type)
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
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(if (isCopyMode) R.string.copy_sheet_title else R.string.edit_sheet_title),
        style = MaterialTheme.typography.titleLarge,
        color = cs.onSurface,
        modifier = Modifier.testTag(if (isCopyMode) "copy_sheet_title" else "edit_sheet_title"),
      )

      // Type segmented control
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
            val selected = type == optionType
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(tokens.chipShape)
                .background(if (selected) cs.primaryContainer else Color.Transparent)
                .clickable(enabled = enabled) {
                  type = optionType
                  categoryId = BudgetEntryRules.defaultCategoryId(allCategories, currentAccount.role, optionType)
                  if (optionType == TransactionType.TRANSFER && (toAccountId == null || toAccountId == accountId)) {
                    toAccountId = accounts.firstOrNull { it.id != accountId }?.id
                  }
                }
                .testTag("edit_type_${optionType.name.lowercase()}"),
            ) {
              Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium.copy(
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                  color = when {
                    !enabled -> tokens.textTertiary.copy(alpha = 0.45f)
                    selected -> cs.primary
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
          .testTag("edit_amount_input"),
      )

      // Account picker(s)
      EditPickerField(
        label = stringResource(
          if (type == TransactionType.TRANSFER) R.string.edit_from_account_label else R.string.edit_account_label,
        ),
        value = currentAccount.name,
        onClick = { showFromPicker = true },
        modifier = Modifier.testTag("edit_account_picker"),
      )

      if (type == TransactionType.TRANSFER) {
        EditPickerField(
          label = stringResource(R.string.edit_to_account_label),
          value = currentToAccount?.name ?: "-",
          onClick = { showToPicker = true },
          modifier = Modifier.testTag("edit_to_account_picker"),
        )
      } else {
        EditPickerField(
          label = stringResource(R.string.edit_category_label),
          value = categoryDisplayLabel,
          icon = Icons.Outlined.LocalOffer,
          onClick = { showCategoryPicker = true },
          modifier = Modifier.testTag("edit_category_picker"),
        )
      }

      // Date picker button
      EditPickerField(
        label = stringResource(R.string.edit_date_label),
        value = selectedDate.format(editDateFormatter),
        icon = Icons.Outlined.CalendarToday,
        onClick = { showDatePicker = true },
        modifier = Modifier.testTag("edit_date_picker"),
      )

      // Note input
      OutlinedTextField(
        value = noteText,
        onValueChange = { noteText = it },
        label = { Text(stringResource(R.string.edit_note_label)) },
        singleLine = false,
        maxLines = 3,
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
          .testTag("edit_note_input"),
      )

      Spacer(modifier = Modifier.height(4.dp))

      // Primary Save Changes / Save Copy button
      Button(
        onClick = {
          val parsedCents = CurrencyFormatter.parseCadToCents(amountText)
          if (parsedCents == null || parsedCents <= 0L) {
            amountError = true
            return@Button
          }
          val resolvedToAccountId = if (type == TransactionType.TRANSFER) currentToAccount?.id else null
          val resolvedCategoryId = if (type == TransactionType.TRANSFER) null else activeCategory?.id
          if (isCopyMode) {
            onSaveCopy(
              type,
              parsedCents,
              currentAccount.id,
              resolvedToAccountId,
              resolvedCategoryId,
              selectedDate,
              noteText,
            )
          } else {
            onSave(
              type,
              parsedCents,
              currentAccount.id,
              resolvedToAccountId,
              resolvedCategoryId,
              selectedDate,
              noteText,
            )
          }
        },
        shape = tokens.buttonShape,
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag(if (isCopyMode) "copy_save_button" else "edit_save_button"),
      ) {
        Text(
          text = stringResource(if (isCopyMode) R.string.copy_save_button else R.string.edit_save_changes),
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )
      }

      if (!isCopyMode) {
        // Secondary actions row: Copy + Save as Favorite
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = {
              isCopyMode = true
              selectedDate = LocalDate.now()
              amountError = false
            },
            shape = tokens.buttonShape,
            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.primary),
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("edit_copy_button"),
          ) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = stringResource(R.string.edit_copy_entry),
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          OutlinedButton(
            onClick = { showSaveAsFavoriteDialog = true },
            shape = tokens.buttonShape,
            border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.primary),
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("edit_save_as_favorite_button"),
          ) {
            Icon(Icons.Outlined.StarOutline, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
              text = stringResource(R.string.favorites_pill),
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        HorizontalDivider(
          color = tokens.dividerColor,
          thickness = 0.5.dp,
          modifier = Modifier.padding(vertical = 2.dp),
        )

        // Destructive Delete Entry button
        OutlinedButton(
          onClick = { showDeleteConfirm = true },
          shape = tokens.buttonShape,
          border = BorderStroke(1.dp, tokens.statusRed.copy(alpha = 0.5f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.statusRed),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("edit_delete_button"),
        ) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.edit_delete_entry))
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
    }
  }

  if (showFromPicker) {
    AccountPickerSheet(
      title = stringResource(
        if (type == TransactionType.TRANSFER) R.string.sheet_transfer_from_title else R.string.edit_account_label,
      ),
      accounts = accounts,
      selectedAccountId = currentAccount.id,
      onSelect = { pickedId ->
        accountId = pickedId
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
      allCategories = allCategories,
      onAddCategory = onAddCategory,
    )
  }

  if (showDatePicker) {
    EntryDatePickerDialog(
      initialDate = selectedDate,
      onDateSelected = { selectedDate = it },
      onDismiss = { showDatePicker = false },
    )
  }

  if (showSaveAsFavoriteDialog) {
    val suggested = remember(transaction.id, allCategories) {
      FavoritesManager.suggestLabelFromTransaction(transaction, allCategories)
    }
    SaveAsFavoriteDialog(
      suggestedLabel = suggested,
      onSave = onSaveAsFavorite,
      onDismiss = { showSaveAsFavoriteDialog = false },
    )
  }

  if (showDeleteConfirm) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      containerColor = cs.surface,
      title = {
        Text(
          text = stringResource(R.string.edit_delete_dialog_title),
          style = MaterialTheme.typography.titleLarge,
        )
      },
      text = {
        Text(
          text = stringResource(R.string.edit_delete_dialog_body),
          style = MaterialTheme.typography.bodyMedium,
          color = tokens.textSecondary,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteConfirm = false
            onDelete()
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = tokens.statusRed,
            contentColor = cs.onError,
          ),
          shape = tokens.buttonShape,
          modifier = Modifier.testTag("confirm_delete_entry_button"),
        ) {
          Text(stringResource(R.string.edit_delete_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
      },
    )
  }
}

@Composable
private fun EditPickerField(
  label: String,
  value: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
        .height(50.dp)
        .clip(tokens.smallShape)
        .clickable(onClick = onClick),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (icon != null) {
            Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
          }
          Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
          )
        }
        Icon(
          imageVector = Icons.Outlined.KeyboardArrowDown,
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
