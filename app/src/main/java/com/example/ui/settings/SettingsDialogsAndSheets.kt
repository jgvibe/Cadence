package com.example.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.AccountMutationResult
import com.example.domain.CategoryMutationResult
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter

@Composable
fun AddCategoryDialog(
  parentCategories: List<Category>,
  onSubmit: (parentId: String, name: String) -> CategoryMutationResult,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  var selectedParentId by remember(parentCategories) {
    mutableStateOf(parentCategories.firstOrNull()?.id.orEmpty())
  }
  var name by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }
  val emptyError = stringResource(R.string.settings_subcategory_empty_error)
  val dupError = stringResource(R.string.settings_subcategory_duplicate_error)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = { Text(stringResource(R.string.settings_add_category), style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = stringResource(R.string.settings_add_category_group_label),
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textSecondary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          parentCategories.forEach { parent ->
            val selected = selectedParentId == parent.id
            FilterChip(
              selected = selected,
              onClick = {
                selectedParentId = parent.id
                errorText = null
              },
              label = {
                Text(
                  text = parent.name,
                  style = MaterialTheme.typography.labelSmall,
                )
              },
              shape = tokens.chipShape,
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = cs.primaryContainer,
                selectedLabelColor = cs.onPrimaryContainer,
                containerColor = cs.surfaceContainer,
                labelColor = tokens.textSecondary,
              ),
              modifier = Modifier
                .weight(1f)
                .testTag("add_category_parent_${parent.id}"),
            )
          }
        }
        OutlinedTextField(
          value = name,
          onValueChange = {
            name = it
            errorText = null
          },
          label = { Text(stringResource(R.string.settings_subcategory_name_label)) },
          singleLine = true,
          isError = errorText != null,
          supportingText = errorText?.let { err -> { Text(err) } },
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
            .testTag("subcategory_editor_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          when (onSubmit(selectedParentId, name)) {
            is CategoryMutationResult.Success -> onDismiss()
            is CategoryMutationResult.EmptyName -> errorText = emptyError
            is CategoryMutationResult.DuplicateName -> errorText = dupError
            else -> errorText = emptyError
          }
        },
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("subcategory_editor_confirm"),
      ) {
        Text(stringResource(R.string.dialog_ok))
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
fun SubcategoryEditorDialog(
  title: String,
  initialName: String = "",
  onSubmit: (String) -> CategoryMutationResult,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  var name by remember(initialName) { mutableStateOf(initialName) }
  var errorText by remember { mutableStateOf<String?>(null) }
  val emptyError = stringResource(R.string.settings_subcategory_empty_error)
  val dupError = stringResource(R.string.settings_subcategory_duplicate_error)

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = {
          name = it
          errorText = null
        },
        label = { Text(stringResource(R.string.settings_subcategory_name_label)) },
        singleLine = true,
        isError = errorText != null,
        supportingText = errorText?.let { err -> { Text(err) } },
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
          .testTag("subcategory_editor_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = {
          when (onSubmit(name)) {
            is CategoryMutationResult.Success -> onDismiss()
            is CategoryMutationResult.EmptyName -> errorText = emptyError
            is CategoryMutationResult.DuplicateName -> errorText = dupError
            else -> errorText = emptyError
          }
        },
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("subcategory_editor_confirm"),
      ) {
        Text(stringResource(R.string.dialog_ok))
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
fun DeleteSubcategoryDialog(
  category: Category,
  parentName: String,
  referenceCount: Int,
  favoriteReferenceCount: Int = 0,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = { Text(stringResource(R.string.settings_delete_subcategory_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = if (referenceCount > 0) {
            stringResource(
              R.string.settings_delete_subcategory_reassign_body,
              referenceCount,
              category.name,
              parentName,
            )
          } else {
            stringResource(R.string.settings_delete_subcategory_unused_body, category.name)
          },
          style = MaterialTheme.typography.bodyMedium,
          color = tokens.textSecondary,
        )
        if (favoriteReferenceCount > 0) {
          Text(
            text = stringResource(
              R.string.settings_delete_subcategory_favorites_note,
              favoriteReferenceCount,
              parentName,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = cs.primary,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(
          containerColor = tokens.statusRed,
          contentColor = cs.onError,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("confirm_delete_subcategory"),
      ) {
        Text(stringResource(R.string.edit_delete_confirm))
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
fun AccountEditorDialog(
  existingAccount: Account,
  onSaveEdit: (String, String, AccountRole) -> AccountMutationResult,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  var name by remember(existingAccount.id) { mutableStateOf(existingAccount.name) }
  var role by remember(existingAccount.id) { mutableStateOf(existingAccount.role) }
  var nameError by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = {
      Text(
        text = stringResource(R.string.settings_edit_account_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = {
            name = it
            nameError = false
          },
          label = { Text(stringResource(R.string.onboarding_account_name_label)) },
          singleLine = true,
          isError = nameError,
          supportingText = if (nameError) ({ Text(stringResource(R.string.onboarding_name_error)) }) else null,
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
            .testTag("settings_account_name_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          AccountRole.entries.forEach { option ->
            val selected = role == option
            FilterChip(
              selected = selected,
              onClick = { role = option },
              label = {
                Text(
                  text = stringResource(
                    when (option) {
                      AccountRole.NEEDS -> R.string.role_simplii
                      AccountRole.WANTS -> R.string.role_tangerine
                      AccountRole.OTHER -> R.string.role_other
                    },
                  ),
                  style = MaterialTheme.typography.labelSmall,
                )
              },
              shape = tokens.chipShape,
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = when (option) {
                  AccountRole.NEEDS, AccountRole.WANTS -> com.example.ui.theme.resolveAccountRoleColors(
                    role = option,
                    bothAccountsPresent = true,
                    isDark = tokens.isDark,
                    neutralForeground = tokens.textSecondary,
                    neutralBackground = cs.surfaceContainer,
                  ).background
                  AccountRole.OTHER -> tokens.otherBg
                },
                selectedLabelColor = when (option) {
                  AccountRole.NEEDS, AccountRole.WANTS -> com.example.ui.theme.resolveAccountRoleColors(
                    role = option,
                    bothAccountsPresent = true,
                    isDark = tokens.isDark,
                    neutralForeground = tokens.textSecondary,
                    neutralBackground = cs.surfaceContainer,
                  ).foreground
                  AccountRole.OTHER -> tokens.otherFg
                },
                containerColor = cs.surfaceContainer,
                labelColor = tokens.textSecondary,
              ),
              border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = cs.outline,
                selectedBorderColor = when (option) {
                  AccountRole.NEEDS, AccountRole.WANTS -> com.example.ui.theme.resolveAccountRoleColors(
                    role = option,
                    bothAccountsPresent = true,
                    isDark = tokens.isDark,
                    neutralForeground = tokens.textSecondary,
                    neutralBackground = cs.surfaceContainer,
                  ).foreground.copy(alpha = 0.5f)
                  AccountRole.OTHER -> tokens.otherFg.copy(alpha = 0.5f)
                },
              ),
              modifier = Modifier.weight(1f),
            )
          }
        }

        Text(
          text = stringResource(R.string.settings_account_role_note),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          when (onSaveEdit(existingAccount.id, name, role)) {
            is AccountMutationResult.Success -> onDismiss()
            is AccountMutationResult.EmptyName -> nameError = true
            else -> onDismiss()
          }
        },
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("settings_account_save_button"),
      ) {
        Text(stringResource(R.string.dialog_ok))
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
fun BackupRestoreConfirmDialog(
  backupData: BudgetData,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = { Text(stringResource(R.string.settings_restore_confirm_title)) },
    text = {
      Text(
        text = stringResource(
          R.string.settings_restore_confirm_body,
          backupData.accounts.size,
          backupData.transactions.size,
          backupData.settings.activeMonthKey,
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = tokens.textSecondary,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("confirm_restore_backup_button"),
      ) {
        Text(stringResource(R.string.settings_restore_confirm_button))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  )
}
