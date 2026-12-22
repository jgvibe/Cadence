package com.example.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.alerts.DmzAlertCalculator
import com.example.alerts.DmzAlertScheduler
import com.example.domain.AccountMutationResult
import com.example.domain.CategoryMutationResult
import com.example.domain.FavoriteMutationResult
import com.example.domain.FavoritesManager
import com.example.domain.SettingsManager
import com.example.model.AccentPreset
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AmountFontStyle
import com.example.model.CardStyle
import com.example.model.Category
import com.example.model.CornerStyle
import com.example.model.FavoriteEntry
import com.example.model.NavPillMode
import com.example.model.ThemeMode
import com.example.model.TransactionType
import com.example.ui.BudgetUiState
import com.example.ui.favorites.DeleteFavoriteDialog
import com.example.ui.favorites.FavoriteEditorDialog
import com.example.ui.favorites.SettingsFavoritesSection
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
  state: BudgetUiState.Main,
  onSelectThemeMode: (ThemeMode) -> Unit,
  onSelectAccentPreset: (AccentPreset) -> Unit,
  onSelectCardStyle: (CardStyle) -> Unit,
  onSelectCornerStyle: (CornerStyle) -> Unit,
  onSelectAmountFontStyle: (AmountFontStyle) -> Unit,
  onResetAppearance: () -> Unit,
  onUpdateWantsKeepPercent: (Int) -> Unit,
  onAddSubcategory: (String, String) -> CategoryMutationResult,
  onRenameSubcategory: (String, String) -> CategoryMutationResult,
  onDeleteSubcategory: (String) -> Unit,
  onAddAccount: (String, Long, AccountRole) -> AccountMutationResult,
  onEditAccount: (String, String, AccountRole) -> AccountMutationResult,
  onDeleteAccount: (String) -> AccountMutationResult,
  onAddFavorite: (String, TransactionType, String, String?, String?, Long, String) -> FavoriteMutationResult,
  onUpdateFavorite: (String, String, TransactionType, String, String?, String?, Long, String) -> FavoriteMutationResult,
  onMoveFavorite: (String, Int) -> Unit,
  onDeleteFavorite: (String) -> Unit,
  onPreviewMonthRollover: () -> Unit,
  onExportBackup: () -> Unit,
  onImportBackup: () -> Unit,
  onConfirmBackupRestore: () -> Unit,
  onDismissBackupRestore: () -> Unit,
  onDismissBackupError: () -> Unit,
  onResetOnboarding: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  onUpdateDmzAlertsEnabled: (Boolean) -> Unit = {},
  onUpdateDmzAlertThreeDaysBefore: (Boolean) -> Unit = {},
  onUpdateDmzAlertDayOf: (Boolean) -> Unit = {},
  onUpdateDmzAlertTime: (Int, Int) -> Unit = { _, _ -> },
  onDmzAlertPermissionDenied: (String) -> Unit = {},
  onSelectNavPillMode: (NavPillMode) -> Unit = {},
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  var showAddAccountDialog by remember { mutableStateOf(false) }
  var editingAccount by remember { mutableStateOf<Account?>(null) }
  var deletingAccount by remember { mutableStateOf<Account?>(null) }
  var deleteAccountBlockedMessage by remember { mutableStateOf<String?>(null) }

  var addingSubcategoryParentId by remember { mutableStateOf<String?>(null) }
  var renamingCategory by remember { mutableStateOf<Category?>(null) }
  var deletingCategory by remember { mutableStateOf<Category?>(null) }

  var showAddFavoriteDialog by remember { mutableStateOf(false) }
  var editingFavorite by remember { mutableStateOf<FavoriteEntry?>(null) }
  var deletingFavorite by remember { mutableStateOf<FavoriteEntry?>(null) }

  var resetStep by remember { mutableStateOf(0) } // 0 = hidden, 1 = first confirm, 2 = final confirm

  val expandedSections = remember {
    mutableStateMapOf(
      SettingsManager.PARENT_NEEDS_ID to true,
      SettingsManager.PARENT_WANTS_ID to false,
      SettingsManager.PARENT_INCOME_ID to false,
    )
  }

  val lastAccountBody = stringResource(R.string.settings_delete_last_account_body)
  val referencedAccountTemplate = stringResource(R.string.settings_delete_referenced_account_body)

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 600.dp),
    ) {
      // Top header bar with Back button + "Settings" title
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.testTag("settings_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = stringResource(R.string.cd_navigate_back),
            tint = cs.onBackground,
            modifier = Modifier.size(22.dp),
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = stringResource(R.string.settings_title),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = cs.onBackground,
        )
      }
      HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

      LazyColumn(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .testTag("settings_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {

      // 0. Appearance & Navigation Pill Sections
      item {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          AppearanceSectionCard(
            settings = state.data.settings,
            onSelectThemeMode = onSelectThemeMode,
            onSelectAccentPreset = onSelectAccentPreset,
            onSelectCardStyle = onSelectCardStyle,
            onSelectCornerStyle = onSelectCornerStyle,
            onSelectAmountFontStyle = onSelectAmountFontStyle,
            onResetAppearance = onResetAppearance,
          )
          NavigationPillSectionCard(
            selectedMode = state.data.settings.navPillMode,
            onSelectMode = onSelectNavPillMode,
          )
        }
      }

      // 1. Wants Keep Goal Card
      item {
        SectionHeader(text = stringResource(R.string.settings_section_keep_goal))
        Spacer(modifier = Modifier.height(8.dp))
        WantsKeepGoalCard(
          state = state,
          onPercentChange = onUpdateWantsKeepPercent,
        )
      }

      // 1b. DMZ Alerts Section
      item {
        SectionHeader(text = stringResource(R.string.settings_section_dmz_alerts))
        Spacer(modifier = Modifier.height(8.dp))
        DmzAlertsSettingsCard(
          settings = state.data.settings,
          onToggleMaster = onUpdateDmzAlertsEnabled,
          onToggleThreeDays = onUpdateDmzAlertThreeDaysBefore,
          onToggleDayOf = onUpdateDmzAlertDayOf,
          onSelectTime = onUpdateDmzAlertTime,
          onPermissionDenied = onDmzAlertPermissionDenied,
        )
      }

      // 2. Accounts Manager
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          SectionHeader(text = stringResource(R.string.settings_section_accounts))
          TextButton(
            onClick = { showAddAccountDialog = true },
            modifier = Modifier.testTag("settings_add_account_button"),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(R.string.settings_add_account), color = cs.primary)
          }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          state.data.accounts.forEach { account ->
            SettingsAccountRow(
              account = account,
              onEdit = { editingAccount = account },
              onDelete = {
                val refCount = SettingsManager.countTransactionsForAccount(state.data, account.id)
                when {
                  state.data.accounts.size <= 1 -> deleteAccountBlockedMessage = lastAccountBody
                  refCount > 0 -> deleteAccountBlockedMessage = String.format(referencedAccountTemplate, refCount)
                  else -> deletingAccount = account
                }
              },
            )
          }
        }
      }

      // 3. Category Manager (locked to 3 fixed parents)
      item {
        SectionHeader(text = stringResource(R.string.settings_section_categories))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = stringResource(R.string.settings_categories_hint),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textTertiary,
        )
        Spacer(modifier = Modifier.height(10.dp))

        val parents = listOf(
          SettingsManager.PARENT_NEEDS_ID,
          SettingsManager.PARENT_WANTS_ID,
          SettingsManager.PARENT_INCOME_ID,
        ).mapNotNull { id -> state.data.categories.firstOrNull { it.id == id } }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          parents.forEach { parent ->
            val children = SettingsManager.sortSubcategories(
              state.data.categories.filter { it.parentId == parent.id },
            )
            val isExpanded = expandedSections[parent.id] == true
            CategoryGroupCard(
              parent = parent,
              children = children,
              expanded = isExpanded,
              onToggleExpand = { expandedSections[parent.id] = !isExpanded },
              onAddChild = { addingSubcategoryParentId = parent.id },
              onRenameChild = { renamingCategory = it },
              onDeleteChild = { deletingCategory = it },
            )
          }
        }
      }

      // 3b. Favorites Manager
      item {
        val sortedFavorites = remember(state.data.favorites) {
          FavoritesManager.sortedFavorites(state.data)
        }
        SettingsFavoritesSection(
          favorites = sortedFavorites,
          accounts = state.data.accounts,
          categories = state.data.categories,
          onAdd = { showAddFavoriteDialog = true },
          onEdit = { editingFavorite = it },
          onMoveUp = { onMoveFavorite(it.id, -1) },
          onMoveDown = { onMoveFavorite(it.id, +1) },
          onDelete = { deletingFavorite = it },
        )
      }

      // 4. Backup & Restore
      item {
        SectionHeader(text = stringResource(R.string.settings_section_backup))
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
          shape = tokens.cardShape,
          color = tokens.cardColor,
          border = tokens.cardBorder(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_backup_hint),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textSecondary,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = onExportBackup,
                shape = tokens.buttonShape,
                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.primary),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("export_backup_button"),
              ) {
                Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.settings_export_backup), style = MaterialTheme.typography.labelMedium)
              }

              OutlinedButton(
                onClick = onImportBackup,
                shape = tokens.buttonShape,
                border = tokens.chipBorder(selected = false),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.onSurface),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("import_backup_button"),
              ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.settings_import_backup), style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
      }

      // 5. App Data / Testing Section
      item {
        SectionHeader(text = stringResource(R.string.settings_section_app_data))
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
          shape = tokens.cardShape,
          color = tokens.cardColor,
          border = tokens.cardBorder(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = stringResource(R.string.cd_offline_badge),
                tint = cs.primary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = stringResource(R.string.settings_local_storage_note),
                style = MaterialTheme.typography.bodySmall.copy(color = cs.onSurface),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.settings_active_month_label),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textTertiary,
              )
              Text(
                text = state.data.settings.activeMonthKey,
                style = tokens.moneyBodyStyle.copy(color = tokens.textSecondary),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = stringResource(R.string.settings_entries_count_label),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textTertiary,
              )
              Text(
                text = state.data.transactions.size.toString(),
                style = tokens.moneyBodyStyle.copy(color = tokens.textSecondary),
              )
            }

            HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

            OutlinedButton(
              onClick = onPreviewMonthRollover,
              shape = tokens.buttonShape,
              border = tokens.chipBorder(selected = false),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("preview_rollover_button"),
            ) {
              Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.settings_preview_rollover), color = cs.onSurface)
            }

            OutlinedButton(
              onClick = { resetStep = 1 },
              shape = tokens.buttonShape,
              border = BorderStroke(1.dp, tokens.statusRed.copy(alpha = 0.5f)),
              colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.statusRed),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("reset_onboarding_button"),
            ) {
              Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.settings_reset_all_button))
            }
          }
        }
      }

      item { Spacer(modifier = Modifier.height(14.dp)) }
    }
    }
  }

  // Dialogs
  if (showAddAccountDialog) {
    AccountEditorDialog(
      existingAccount = null,
      onSaveAdd = onAddAccount,
      onSaveEdit = { _, _, _ -> AccountMutationResult.NotFound },
      onDismiss = { showAddAccountDialog = false },
    )
  }

  editingAccount?.let { account ->
    AccountEditorDialog(
      existingAccount = account,
      onSaveAdd = { _, _, _ -> AccountMutationResult.EmptyName },
      onSaveEdit = onEditAccount,
      onDismiss = { editingAccount = null },
    )
  }

  deletingAccount?.let { account ->
    val linkedFavCount = FavoritesManager.countFavoritesForAccount(state.data, account.id)
    AlertDialog(
      onDismissRequest = { deletingAccount = null },
      containerColor = cs.surface,
      title = { Text(stringResource(R.string.settings_delete_account_confirm_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = stringResource(R.string.settings_delete_account_confirm_body, account.name),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.textSecondary,
          )
          if (linkedFavCount > 0) {
            Text(
              text = stringResource(
                R.string.settings_delete_account_favorites_warning,
                linkedFavCount,
                account.name,
              ),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.statusRed,
            )
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteAccount(account.id)
            deletingAccount = null
          },
          colors = ButtonDefaults.textButtonColors(contentColor = tokens.statusRed),
          modifier = Modifier.testTag("confirm_delete_account"),
        ) {
          Text(stringResource(R.string.edit_delete_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingAccount = null }) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
      },
    )
  }

  deleteAccountBlockedMessage?.let { message ->
    AlertDialog(
      onDismissRequest = { deleteAccountBlockedMessage = null },
      containerColor = cs.surface,
      title = { Text(stringResource(R.string.settings_delete_account_blocked_title)) },
      text = { Text(message, color = tokens.textSecondary) },
      confirmButton = {
        TextButton(onClick = { deleteAccountBlockedMessage = null }) {
          Text(stringResource(R.string.dialog_ok), color = cs.primary)
        }
      },
    )
  }

  addingSubcategoryParentId?.let { parentId ->
    SubcategoryEditorDialog(
      title = stringResource(R.string.settings_add_subcategory),
      onSubmit = { name -> onAddSubcategory(parentId, name) },
      onDismiss = { addingSubcategoryParentId = null },
    )
  }

  renamingCategory?.let { cat ->
    SubcategoryEditorDialog(
      title = stringResource(R.string.settings_rename_subcategory),
      initialName = cat.name,
      onSubmit = { newName -> onRenameSubcategory(cat.id, newName) },
      onDismiss = { renamingCategory = null },
    )
  }

  deletingCategory?.let { cat ->
    val parentName = state.data.categories.firstOrNull { it.id == cat.parentId }?.name ?: ""
    val refCount = SettingsManager.countTransactionsForCategory(state.data, cat.id)
    val favRefCount = FavoritesManager.countFavoritesForCategory(state.data, cat.id)
    DeleteSubcategoryDialog(
      category = cat,
      parentName = parentName,
      referenceCount = refCount,
      favoriteReferenceCount = favRefCount,
      onConfirm = {
        onDeleteSubcategory(cat.id)
        deletingCategory = null
      },
      onDismiss = { deletingCategory = null },
    )
  }

  if (showAddFavoriteDialog && state.data.accounts.isNotEmpty()) {
    FavoriteEditorDialog(
      existingFavorite = null,
      accounts = state.data.accounts,
      allCategories = state.data.categories,
      defaultAccountId = state.loggingAccountId,
      onSave = onAddFavorite,
      onDismiss = { showAddFavoriteDialog = false },
    )
  }

  editingFavorite?.let { fav ->
    if (state.data.accounts.isNotEmpty()) {
      FavoriteEditorDialog(
        existingFavorite = fav,
        accounts = state.data.accounts,
        allCategories = state.data.categories,
        defaultAccountId = fav.accountId,
        onSave = { label, type, accountId, toAccountId, categoryId, amountCents, note ->
          onUpdateFavorite(fav.id, label, type, accountId, toAccountId, categoryId, amountCents, note)
        },
        onDismiss = { editingFavorite = null },
      )
    }
  }

  deletingFavorite?.let { fav ->
    DeleteFavoriteDialog(
      favorite = fav,
      onConfirm = {
        onDeleteFavorite(fav.id)
        deletingFavorite = null
      },
      onDismiss = { deletingFavorite = null },
    )
  }

  state.pendingBackupRestore?.let { backupData ->
    BackupRestoreConfirmDialog(
      backupData = backupData,
      onConfirm = onConfirmBackupRestore,
      onDismiss = onDismissBackupRestore,
    )
  }

  state.backupErrorMessage?.let { err ->
    AlertDialog(
      onDismissRequest = onDismissBackupError,
      containerColor = cs.surface,
      title = { Text(stringResource(R.string.settings_restore_error_title)) },
      text = { Text(err, color = tokens.textSecondary) },
      confirmButton = {
        TextButton(onClick = onDismissBackupError) {
          Text(stringResource(R.string.dialog_ok), color = cs.primary)
        }
      },
    )
  }

  // 2-step destructive Reset confirmation
  if (resetStep == 1) {
    AlertDialog(
      onDismissRequest = { resetStep = 0 },
      containerColor = cs.surface,
      title = { Text(stringResource(R.string.settings_reset_dialog_title)) },
      text = { Text(stringResource(R.string.settings_reset_dialog_body), color = tokens.textSecondary) },
      confirmButton = {
        TextButton(
          onClick = { resetStep = 2 },
          colors = ButtonDefaults.textButtonColors(contentColor = tokens.statusRed),
          modifier = Modifier.testTag("reset_step1_continue"),
        ) {
          Text(stringResource(R.string.onboarding_continue))
        }
      },
      dismissButton = {
        TextButton(onClick = { resetStep = 0 }) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
      },
    )
  } else if (resetStep == 2) {
    AlertDialog(
      onDismissRequest = { resetStep = 0 },
      containerColor = cs.surface,
      title = { Text(stringResource(R.string.settings_reset_step2_title), color = tokens.statusRed) },
      text = {
        Text(
          stringResource(R.string.settings_reset_step2_body, state.data.transactions.size),
          color = tokens.textSecondary,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            resetStep = 0
            onResetOnboarding()
          },
          colors = ButtonDefaults.textButtonColors(contentColor = tokens.statusRed),
          modifier = Modifier.testTag("confirm_reset_onboarding_button"),
        ) {
          Text(stringResource(R.string.settings_reset_step2_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { resetStep = 0 }) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
      },
    )
  }
}

@Composable
private fun SectionHeader(text: String) {
  Text(
    text = text.uppercase(),
    style = MaterialTheme.typography.labelSmall.copy(
      color = CadenceTheme.tokens.textTertiary,
      fontWeight = FontWeight.SemiBold,
    ),
    modifier = Modifier.padding(start = 2.dp),
  )
}

@Composable
private fun WantsKeepGoalCard(
  state: BudgetUiState.Main,
  onPercentChange: (Int) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val wantsCard = state.combinedWantsCard

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (wantsCard == null || wantsCard.wantsSummary == null) {
        Text(
          text = stringResource(R.string.settings_keep_goal_no_wants),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
        )
      } else {
        val summary = wantsCard.wantsSummary
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.onboarding_step_2_title),
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = "${state.data.settings.wantsKeepPercent}%",
            style = tokens.moneyTitleStyle.copy(color = cs.primary),
          )
        }

        Slider(
          value = state.data.settings.wantsKeepPercent.toFloat(),
          onValueChange = { onPercentChange(it.roundToInt()) },
          valueRange = 0f..100f,
          steps = 99,
          colors = SliderDefaults.colors(
            thumbColor = cs.primary,
            activeTrackColor = cs.primary,
            inactiveTrackColor = cs.surfaceContainerHigh,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
          ),
          modifier = Modifier.testTag("settings_keep_goal_slider"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Keep target: ${CurrencyFormatter.formatCad(summary.keepTargetCents)}",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
          )
          Text(
            text = if (summary.daysRemainingIncludingToday == 1) {
              stringResource(R.string.home_day_left_singular_format, state.activeMonthName)
            } else {
              stringResource(
                R.string.home_days_left_format,
                summary.daysRemainingIncludingToday,
                state.activeMonthName,
              )
            },
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textTertiary,
          )
        }

        Text(
          text = stringResource(
            R.string.wants_safe_to_spend_format,
            CurrencyFormatter.formatCad(summary.dailyBudgetTodayCents),
          ),
          style = tokens.moneyBodyStyle.copy(color = cs.primary, fontWeight = FontWeight.SemiBold),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DmzAlertsSettingsCard(
  settings: com.example.model.AppSettings,
  onToggleMaster: (Boolean) -> Unit,
  onToggleThreeDays: (Boolean) -> Unit,
  onToggleDayOf: (Boolean) -> Unit,
  onSelectTime: (Int, Int) -> Unit,
  onPermissionDenied: (String) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val context = LocalContext.current
  val permissionDeniedText = stringResource(R.string.settings_dmz_alerts_permission_denied)
  var showTimePicker by remember { mutableStateOf(false) }

  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      onToggleMaster(true)
    } else {
      onToggleMaster(false)
      onPermissionDenied(permissionDeniedText)
    }
  }

  val switchColors = SwitchDefaults.colors(
    checkedThumbColor = cs.onPrimary,
    checkedTrackColor = cs.primary,
    uncheckedThumbColor = tokens.textSecondary,
    uncheckedTrackColor = cs.surfaceContainerHigh,
    uncheckedBorderColor = cs.outline,
  )

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("settings_dmz_alerts_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.NotificationsActive,
            contentDescription = null,
            tint = if (settings.dmzAlertsEnabled) cs.primary else tokens.textSecondary,
            modifier = Modifier.size(20.dp),
          )
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.settings_dmz_alerts_master),
              style = MaterialTheme.typography.titleSmall,
              color = cs.onSurface,
            )
            Text(
              text = stringResource(R.string.settings_dmz_alerts_master_sub),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textTertiary,
            )
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
          checked = settings.dmzAlertsEnabled,
          onCheckedChange = { enable ->
            if (!enable) {
              onToggleMaster(false)
            } else if (
              Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
              !DmzAlertScheduler.hasNotificationPermission(context)
            ) {
              notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
              onToggleMaster(true)
            }
          },
          colors = switchColors,
          modifier = Modifier.testTag("dmz_alerts_master_switch"),
        )
      }

      AnimatedVisibility(visible = settings.dmzAlertsEnabled) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.settings_dmz_alerts_three_days),
              style = MaterialTheme.typography.bodyMedium,
              color = cs.onSurface,
            )
            Switch(
              checked = settings.dmzAlertThreeDaysBefore,
              onCheckedChange = onToggleThreeDays,
              colors = switchColors,
              modifier = Modifier.testTag("dmz_alerts_three_days_switch"),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.settings_dmz_alerts_day_of),
              style = MaterialTheme.typography.bodyMedium,
              color = cs.onSurface,
            )
            Switch(
              checked = settings.dmzAlertDayOf,
              onCheckedChange = onToggleDayOf,
              colors = switchColors,
              modifier = Modifier.testTag("dmz_alerts_day_of_switch"),
            )
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { showTimePicker = true }
              .padding(vertical = 8.dp)
              .testTag("dmz_alerts_time_row"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.AccessTime,
                contentDescription = null,
                tint = tokens.textSecondary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = stringResource(R.string.settings_dmz_alerts_time_label),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurface,
              )
            }
            Surface(
              shape = tokens.chipShape,
              color = cs.primaryContainer,
              border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
            ) {
              Text(
                text = DmzAlertCalculator.formatAlertTime(settings.dmzAlertHour, settings.dmzAlertMinute),
                style = tokens.moneyBodyStyle.copy(
                  color = cs.primary,
                  fontWeight = FontWeight.SemiBold,
                ),
                modifier = Modifier
                  .padding(horizontal = 12.dp, vertical = 6.dp)
                  .testTag("dmz_alerts_time_value"),
              )
            }
          }
        }
      }
    }
  }

  if (showTimePicker) {
    val pickerState = rememberTimePickerState(
      initialHour = settings.dmzAlertHour.coerceIn(0, 23),
      initialMinute = settings.dmzAlertMinute.coerceIn(0, 59),
      is24Hour = false,
    )
    AlertDialog(
      onDismissRequest = { showTimePicker = false },
      containerColor = cs.surface,
      title = {
        Text(
          text = stringResource(R.string.settings_dmz_alerts_time_dialog_title),
          color = cs.onSurface,
        )
      },
      text = {
        Box(
          modifier = Modifier.fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          TimePicker(
            state = pickerState,
            colors = TimePickerDefaults.colors(
              clockDialColor = cs.surfaceContainerHigh,
              selectorColor = cs.primary,
              periodSelectorSelectedContainerColor = cs.primaryContainer,
              periodSelectorSelectedContentColor = cs.primary,
              timeSelectorSelectedContainerColor = cs.primaryContainer,
              timeSelectorSelectedContentColor = cs.primary,
              timeSelectorUnselectedContainerColor = cs.surfaceContainerHigh,
              timeSelectorUnselectedContentColor = cs.onSurface,
            ),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onSelectTime(pickerState.hour, pickerState.minute)
            showTimePicker = false
          },
          modifier = Modifier.testTag("dmz_alerts_time_confirm"),
        ) {
          Text(stringResource(R.string.dialog_ok), color = cs.primary)
        }
      },
      dismissButton = {
        TextButton(onClick = { showTimePicker = false }) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
      },
    )
  }
}

@Composable
private fun SettingsAccountRow(
  account: Account,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val (roleBg, roleFg) = when (account.role) {
    AccountRole.NEEDS -> tokens.needsBg to tokens.needsFg
    AccountRole.WANTS -> cs.primaryContainer to cs.primary
    AccountRole.OTHER -> tokens.otherBg to tokens.otherFg
  }
  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = account.name,
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
          )
          Surface(
            shape = RoundedCornerShape(6.dp),
            color = roleBg,
          ) {
            Text(
              text = account.role.name,
              style = MaterialTheme.typography.labelSmall.copy(
                color = roleFg,
                fontWeight = FontWeight.Bold,
              ),
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
        Text(
          text = CurrencyFormatter.formatCad(account.currentBalanceCents),
          style = tokens.moneyBodyStyle.copy(color = tokens.textSecondary),
        )
      }

      Row {
        IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_account_${account.id}")) {
          Icon(
            Icons.Outlined.Edit,
            contentDescription = stringResource(R.string.cd_edit_item),
            tint = tokens.textSecondary,
            modifier = Modifier.size(19.dp),
          )
        }
        IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_account_${account.id}")) {
          Icon(
            Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.cd_delete_item),
            tint = tokens.statusRed.copy(alpha = 0.85f),
            modifier = Modifier.size(19.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun CategoryGroupCard(
  parent: Category,
  children: List<Category>,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onAddChild: () -> Unit,
  onRenameChild: (Category) -> Unit,
  onDeleteChild: (Category) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(onClick = onToggleExpand)
          .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = parent.name,
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
          )
          Text(
            text = "${children.size}",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textTertiary,
          )
        }
        Icon(
          imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
          contentDescription = stringResource(
            if (expanded) R.string.cd_collapse_section else R.string.cd_expand_section,
          ),
          tint = tokens.textSecondary,
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, bottom = 10.dp),
        ) {
          HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)
          children.forEach { child ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = child.name,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurface,
                modifier = Modifier.weight(1f),
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                  onClick = { onRenameChild(child) },
                  modifier = Modifier.testTag("rename_cat_${child.id}"),
                ) {
                  Icon(
                    Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.cd_edit_item),
                    tint = tokens.textSecondary,
                    modifier = Modifier.size(18.dp),
                  )
                }
                IconButton(
                  onClick = { onDeleteChild(child) },
                  modifier = Modifier.testTag("delete_cat_${child.id}"),
                ) {
                  Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete_item),
                    tint = tokens.statusRed.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }

          TextButton(
            onClick = onAddChild,
            modifier = Modifier
              .padding(top = 4.dp)
              .testTag("add_subcat_${parent.id}"),
          ) {
            Icon(Icons.Outlined.Add, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.settings_add_subcategory), color = cs.primary)
          }
        }
      }
    }
  }
}
