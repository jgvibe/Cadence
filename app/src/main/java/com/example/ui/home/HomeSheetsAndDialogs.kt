package com.example.ui.home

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.example.domain.CategoryMutationResult
import com.example.domain.SettingsManager
import com.example.ui.settings.AddCategoryDialog
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Category
import com.example.ui.EntryFeedbackDialog
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(
  categories: List<Category>,
  selectedCategoryId: String?,
  showParentHeaders: Boolean,
  onSelect: (String) -> Unit,
  onDismiss: () -> Unit,
  allCategories: List<Category>? = null,
  onAddCategory: ((parentId: String, name: String) -> CategoryMutationResult)? = null,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showAddDialog by remember { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = cs.surface,
    dragHandle = {
      Box(
        modifier = Modifier
          .padding(top = 12.dp, bottom = 6.dp)
          .width(36.dp)
          .height(4.dp)
          .clip(RoundedCornerShape(2.dp))
          .background(cs.outline),
      )
    },
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
      Text(
        text = stringResource(R.string.sheet_category_title),
        style = MaterialTheme.typography.titleMedium,
        color = cs.onSurface,
        modifier = Modifier.padding(bottom = 12.dp),
      )

      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        if (showParentHeaders) {
          val parents = categories.filter { it.parentId == null }
          parents.forEachIndexed { idx, parent ->
            item(key = "section_${parent.id}") {
              Text(
                text = parent.name.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(
                  color = tokens.textTertiary,
                  fontWeight = FontWeight.SemiBold,
                ),
                modifier = Modifier.padding(top = if (idx == 0) 0.dp else 6.dp, start = 4.dp),
              )
            }
            item(key = "header_${parent.id}") {
              val isSelected = selectedCategoryId == parent.id
              CategoryOptionRow(
                label = stringResource(R.string.chip_general),
                isParent = true,
                selected = isSelected,
                testTagOverride = "category_option_${parent.id}",
                onClick = {
                  onSelect(parent.id)
                  onDismiss()
                },
              )
            }
            val children = categories.filter { it.parentId == parent.id }
            items(children, key = { it.id }) { child ->
              CategoryOptionRow(
                label = child.name,
                isParent = false,
                selected = selectedCategoryId == child.id,
                onClick = {
                  onSelect(child.id)
                  onDismiss()
                },
              )
            }
          }
        } else {
          val parent = categories.firstOrNull { it.parentId == null }
          val children = categories.filter { it.parentId != null }
          if (parent != null) {
            item(key = parent.id) {
              CategoryOptionRow(
                label = stringResource(R.string.chip_general),
                isParent = true,
                selected = selectedCategoryId == parent.id,
                testTagOverride = "category_option_${parent.id}",
                onClick = {
                  onSelect(parent.id)
                  onDismiss()
                },
              )
            }
          }
          items(children, key = { it.id }) { child ->
            CategoryOptionRow(
              label = child.name,
              isParent = false,
              selected = selectedCategoryId == child.id,
              onClick = {
                onSelect(child.id)
                onDismiss()
              },
            )
          }
        }

        if (allCategories != null && onAddCategory != null) {
          item(key = "add_category_action") {
            OutlinedButton(
              onClick = { showAddDialog = true },
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .testTag("picker_add_category_button"),
              shape = tokens.buttonShape,
              border = BorderStroke(1.dp, cs.primary),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.settings_add_category), color = cs.primary)
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }

  if (showAddDialog && allCategories != null && onAddCategory != null) {
    val parentCategories = remember(allCategories) {
      SettingsManager.resolveParentCategories(allCategories)
    }
    AddCategoryDialog(
      parentCategories = parentCategories,
      onSubmit = { parentId, name ->
        val result = onAddCategory(parentId, name)
        if (result is CategoryMutationResult.Success) {
          val newCat = result.updatedData.categories.lastOrNull {
            it.parentId == parentId && it.name.equals(name.trim(), ignoreCase = true)
          }
          if (newCat != null) {
            onSelect(newCat.id)
          }
          onDismiss()
        }
        result
      },
      onDismiss = { showAddDialog = false },
    )
  }
}

@Composable
private fun CategoryOptionRow(
  label: String,
  isParent: Boolean,
  selected: Boolean,
  onClick: () -> Unit,
  testTagOverride: String? = null,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.smallShape,
    color = if (selected) cs.primaryContainer else cs.surfaceContainer,
    border = tokens.chipBorder(selected = selected),
    modifier = Modifier
      .fillMaxWidth()
      .clip(tokens.smallShape)
      .clickable(onClick = onClick)
      .testTag(testTagOverride ?: "category_option_${label.lowercase().replace(" ", "_")}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium.copy(
          fontWeight = if (isParent || selected) FontWeight.SemiBold else FontWeight.Normal,
          color = if (selected) cs.primary else cs.onSurface,
        ),
        modifier = Modifier.padding(start = if (isParent) 0.dp else 10.dp),
      )
      if (selected) {
        Icon(
          imageVector = Icons.Outlined.Check,
          contentDescription = null,
          tint = cs.primary,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorSheet(
  initialNote: String,
  onSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var draftNote by remember(initialNote) { mutableStateOf(initialNote) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = cs.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = stringResource(R.string.sheet_note_title),
        style = MaterialTheme.typography.titleMedium,
        color = cs.onSurface,
      )

      OutlinedTextField(
        value = draftNote,
        onValueChange = { draftNote = it },
        placeholder = { Text(stringResource(R.string.sheet_note_hint), color = tokens.textTertiary) },
        supportingText = { Text(stringResource(R.string.sheet_note_caption), color = tokens.textSecondary) },
        singleLine = false,
        maxLines = 3,
        keyboardOptions = KeyboardOptions(
          capitalization = KeyboardCapitalization.Sentences,
          imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
          onDone = {
            onSave(draftNote)
            onDismiss()
          },
        ),
        shape = tokens.smallShape,
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = cs.primary,
          unfocusedBorderColor = cs.outline,
          focusedContainerColor = cs.surfaceContainer,
          unfocusedContainerColor = cs.surfaceContainer,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("note_sheet_input"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = {
            onSave("")
            onDismiss()
          },
          shape = tokens.buttonShape,
          border = BorderStroke(1.dp, cs.outline),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("note_sheet_clear_button"),
        ) {
          Text(stringResource(R.string.sheet_note_clear), color = tokens.textSecondary)
        }
        Button(
          onClick = {
            onSave(draftNote)
            onDismiss()
          },
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .weight(1.5f)
            .height(48.dp)
            .testTag("note_sheet_save_button"),
        ) {
          Text(stringResource(R.string.sheet_note_save))
        }
      }

      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountPickerSheet(
  title: String,
  accounts: List<Account>,
  selectedAccountId: String?,
  onSelect: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = cs.surface,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = cs.onSurface,
        modifier = Modifier.padding(bottom = 4.dp),
      )

      val bothAccountsPresent = com.example.ui.theme.hasCoPresentAccountRoles(accounts.map { it.role })
      accounts.forEach { account ->
        val selected = account.id == selectedAccountId
        val accentColors = if (account.role == AccountRole.OTHER) {
          com.example.ui.theme.AccountAccentColors(tokens.otherFg, tokens.otherBg, tokens.otherFg)
        } else {
          com.example.ui.theme.resolveAccountRoleColors(
            role = account.role,
            bothAccountsPresent = bothAccountsPresent,
            isDark = tokens.isDark,
            neutralForeground = tokens.textSecondary,
            neutralBackground = cs.surfaceContainerHigh,
          )
        }
        val roleTint = accentColors.foreground
        val roleContainer = accentColors.background
        Surface(
          shape = tokens.cardShape,
          color = if (selected) cs.primaryContainer else cs.surfaceContainer,
          border = tokens.chipBorder(selected = selected),
          modifier = Modifier
            .fillMaxWidth()
            .clip(tokens.cardShape)
            .clickable {
              onSelect(account.id)
              onDismiss()
            }
            .testTag("account_picker_option_${account.id}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Box(
                modifier = Modifier
                  .size(34.dp)
                  .clip(tokens.smallShape)
                  .background(roleContainer),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = when (account.role) {
                    AccountRole.NEEDS -> Icons.Outlined.Shield
                    AccountRole.WANTS -> Icons.Outlined.AutoAwesome
                    AccountRole.OTHER -> Icons.Outlined.AccountBalanceWallet
                  },
                  contentDescription = null,
                  tint = roleTint,
                  modifier = Modifier.size(18.dp),
                )
              }
              Text(
                text = account.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) cs.primary else cs.onSurface,
              )
            }
            Text(
              text = CurrencyFormatter.formatCad(account.currentBalanceCents),
              style = tokens.moneyBodyStyle.copy(color = if (selected) cs.primary else tokens.textSecondary),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDatePickerDialog(
  initialDate: LocalDate,
  onDateSelected: (LocalDate) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val initialUtcMillis = remember(initialDate) {
    initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
  }
  val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

  DatePickerDialog(
    onDismissRequest = onDismiss,
    colors = DatePickerDefaults.colors(containerColor = cs.surface),
    confirmButton = {
      TextButton(
        onClick = {
          val selectedMillis = datePickerState.selectedDateMillis
          if (selectedMillis != null) {
            val pickedDate = Instant.ofEpochMilli(selectedMillis).atZone(ZoneOffset.UTC).toLocalDate()
            onDateSelected(pickedDate)
          }
          onDismiss()
        },
        modifier = Modifier.testTag("date_picker_confirm"),
      ) {
        Text(stringResource(R.string.dialog_ok), color = cs.primary)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  ) {
    DatePicker(
      state = datePickerState,
      colors = DatePickerDefaults.colors(
        containerColor = cs.surface,
        selectedDayContainerColor = cs.primary,
        todayDateBorderColor = cs.primary,
        todayContentColor = cs.primary,
      ),
    )
  }
}

@Composable
fun EntryFeedbackAlertDialog(
  dialog: EntryFeedbackDialog,
  onDismiss: () -> Unit,
  onUndo: ((String) -> Unit)? = null,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  when (dialog) {
    is EntryFeedbackDialog.OverdraftBlocked -> {
      AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surface,
        icon = {
          Box(
            modifier = Modifier
              .size(44.dp)
              .clip(tokens.smallShape)
              .background(tokens.statusRedBg),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.WarningAmber,
              contentDescription = null,
              tint = tokens.statusRed,
              modifier = Modifier.size(24.dp),
            )
          }
        },
        title = {
          Text(
            text = stringResource(R.string.dialog_overdraft_title),
            style = MaterialTheme.typography.titleLarge,
          )
        },
        text = {
          Text(
            text = stringResource(
              R.string.dialog_overdraft_body,
              dialog.accountName,
              CurrencyFormatter.formatCad(dialog.availableBalanceCents),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.textSecondary,
          )
        },
        confirmButton = {
          Button(
            onClick = onDismiss,
            colors = ButtonDefaults.buttonColors(
              containerColor = tokens.statusRed,
              contentColor = cs.onError,
            ),
            shape = tokens.buttonShape,
            modifier = Modifier.testTag("overdraft_dialog_ok"),
          ) {
            Text(stringResource(R.string.dialog_ok))
          }
        },
      )
    }

    is EntryFeedbackDialog.EditBlocked -> {
      AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surface,
        icon = {
          Box(
            modifier = Modifier
              .size(44.dp)
              .clip(tokens.smallShape)
              .background(tokens.statusRedBg),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.WarningAmber,
              contentDescription = null,
              tint = tokens.statusRed,
              modifier = Modifier.size(24.dp),
            )
          }
        },
        title = {
          Text(
            text = stringResource(R.string.dialog_edit_blocked_title),
            style = MaterialTheme.typography.titleLarge,
          )
        },
        text = {
          Text(
            text = dialog.reason,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.textSecondary,
          )
        },
        confirmButton = {
          Button(
            onClick = onDismiss,
            colors = ButtonDefaults.buttonColors(
              containerColor = tokens.statusRed,
              contentColor = cs.onError,
            ),
            shape = tokens.buttonShape,
            modifier = Modifier.testTag("edit_blocked_dialog_ok"),
          ) {
            Text(stringResource(R.string.dialog_ok))
          }
        },
      )
    }

    is EntryFeedbackDialog.WantsKeepDipped -> {
      val undoTxId = dialog.undoTransactionId
      val canUndo = undoTxId != null && onUndo != null
      AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surface,
        icon = {
          Box(
            modifier = Modifier
              .size(44.dp)
              .clip(tokens.smallShape)
              .background(tokens.statusRedBg),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.WarningAmber,
              contentDescription = null,
              tint = tokens.statusRed,
              modifier = Modifier.size(24.dp),
            )
          }
        },
        title = {
          Text(
            text = stringResource(R.string.dialog_wants_keep_title),
            style = MaterialTheme.typography.titleLarge,
          )
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = stringResource(
                R.string.dialog_wants_keep_body,
                CurrencyFormatter.formatCad(dialog.dippedAmountCents),
                dialog.accountName,
                CurrencyFormatter.formatCad(dialog.keepTargetCents),
                CurrencyFormatter.formatCad(dialog.newBalanceCents),
              ),
              style = MaterialTheme.typography.bodyMedium,
              color = tokens.textSecondary,
            )
            HorizontalDivider(color = tokens.dividerColor)
          }
        },
        confirmButton = {
          Button(
            onClick = onDismiss,
            colors = ButtonDefaults.buttonColors(
              containerColor = cs.primary,
              contentColor = cs.onPrimary,
            ),
            shape = tokens.buttonShape,
            modifier = Modifier.testTag(if (canUndo) "wants_keep_dialog_keep" else "wants_keep_dialog_ok"),
          ) {
            Text(stringResource(if (canUndo) R.string.dialog_keep_it else R.string.dialog_ok))
          }
        },
        dismissButton = if (canUndo) {
          {
            TextButton(
              onClick = { onUndo.invoke(undoTxId) },
              modifier = Modifier.testTag("wants_keep_dialog_undo"),
            ) {
              Text(stringResource(R.string.snackbar_action_undo), color = tokens.statusRed)
            }
          }
        } else {
          null
        },
      )
    }
  }
}
