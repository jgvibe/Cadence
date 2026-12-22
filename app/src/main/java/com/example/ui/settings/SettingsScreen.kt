package com.example.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

private const val KEY_SECTION_APPEARANCE = "section_appearance"
private const val KEY_SECTION_NAV_PILL = "section_nav_pill"
private const val KEY_SECTION_BUDGET_ALERTS = "section_budget_alerts"
private const val KEY_SECTION_ACCOUNTS_CATEGORIES = "section_accounts_categories"
private const val KEY_SECTION_FAVORITES = "section_favorites"
private const val KEY_SECTION_BACKUP_DATA = "section_backup_data"
private fun categoryGroupKey(parentId: String): String = "cat_group_$parentId"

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

  // Hoisted screen-level accordion state: all top-level sections & nested category groups start collapsed
  // and remain stable across LazyColumn scroll recycling, resetting to collapsed on every Settings entry.
  var expandedKeys by remember { mutableStateOf(emptySet<String>()) }
  fun toggleExpanded(key: String) {
    expandedKeys = if (key in expandedKeys) expandedKeys - key else expandedKeys + key
  }

  val lastAccountBody = stringResource(R.string.settings_delete_last_account_body)
  val referencedAccountTemplate = stringResource(R.string.settings_delete_referenced_account_body)

  val alertsStatusLabel = stringResource(
    if (state.data.settings.dmzAlertsEnabled) R.string.settings_alerts_on else R.string.settings_alerts_off,
  )
  val budgetAlertsSummary = stringResource(
    R.string.settings_summary_budget_alerts,
    state.data.settings.wantsKeepPercent,
    alertsStatusLabel,
  )

  val accountCount = state.data.accounts.size
  val subcategoryCount = remember(state.data.categories) {
    state.data.categories.count { it.parentId != null }
  }
  val accountsPart = if (accountCount == 1) {
    stringResource(R.string.settings_count_account_singular)
  } else {
    stringResource(R.string.settings_count_accounts_plural, accountCount)
  }
  val categoriesPart = if (subcategoryCount == 1) {
    stringResource(R.string.settings_count_category_singular)
  } else {
    stringResource(R.string.settings_count_categories_plural, subcategoryCount)
  }
  val accountsCategoriesSummary = stringResource(
    R.string.settings_summary_pair_format,
    accountsPart,
    categoriesPart,
  )

  val sortedFavorites = remember(state.data.favorites) {
    FavoritesManager.sortedFavorites(state.data)
  }
  val favoritesSummary = if (sortedFavorites.isEmpty()) {
    stringResource(R.string.settings_summary_favorites_none)
  } else {
    stringResource(R.string.settings_summary_favorites_count, sortedFavorites.size)
  }

  val entriesCount = state.data.transactions.size
  val entriesPart = if (entriesCount == 1) {
    stringResource(R.string.history_summary_entry_singular)
  } else {
    stringResource(R.string.history_summary_entries_format, entriesCount)
  }
  val backupDataSummary = stringResource(
    R.string.settings_summary_pair_format,
    state.data.settings.activeMonthKey,
    entriesPart,
  )

  val parentCategories = remember(state.data.categories) {
    listOf(
      SettingsManager.PARENT_NEEDS_ID,
      SettingsManager.PARENT_WANTS_ID,
      SettingsManager.PARENT_INCOME_ID,
    ).mapNotNull { id -> state.data.categories.firstOrNull { it.id == id } }
  }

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // 1. Appearance
        item(key = KEY_SECTION_APPEARANCE) {
          AppearanceSectionCard(
            settings = state.data.settings,
            expanded = KEY_SECTION_APPEARANCE in expandedKeys,
            onToggleExpand = { toggleExpanded(KEY_SECTION_APPEARANCE) },
            onSelectThemeMode = onSelectThemeMode,
            onSelectAccentPreset = onSelectAccentPreset,
            onSelectCardStyle = onSelectCardStyle,
            onSelectCornerStyle = onSelectCornerStyle,
            onSelectAmountFontStyle = onSelectAmountFontStyle,
            onResetAppearance = onResetAppearance,
          )
        }

        // 2. Navigation Pill
        item(key = KEY_SECTION_NAV_PILL) {
          NavigationPillSectionCard(
            selectedMode = state.data.settings.navPillMode,
            expanded = KEY_SECTION_NAV_PILL in expandedKeys,
            onToggleExpand = { toggleExpanded(KEY_SECTION_NAV_PILL) },
            onSelectMode = onSelectNavPillMode,
          )
        }

        // 3. Budget & Alerts
        item(key = KEY_SECTION_BUDGET_ALERTS) {
          SettingsAccordionCard(
            title = stringResource(R.string.settings_section_budget_alerts),
            summary = budgetAlertsSummary,
            expanded = KEY_SECTION_BUDGET_ALERTS in expandedKeys,
            onToggleExpand = { toggleExpanded(KEY_SECTION_BUDGET_ALERTS) },
            cardTestTag = "budget_alerts_card",
            headerTestTag = "budget_alerts_header_toggle",
            summaryTestTag = "budget_alerts_summary",
            iconVector = Icons.Outlined.Tune,
          ) {
            WantsKeepGoalContent(
              state = state,
              onPercentChange = onUpdateWantsKeepPercent,
            )

            HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

            DmzAlertsSettingsContent(
              settings = state.data.settings,
              onToggleMaster = onUpdateDmzAlertsEnabled,
              onToggleThreeDays = onUpdateDmzAlertThreeDaysBefore,
              onToggleDayOf = onUpdateDmzAlertDayOf,
              onSelectTime = onUpdateDmzAlertTime,
              onPermissionDenied = onDmzAlertPermissionDenied,
            )
          }
        }

        // 4. Accounts & Categories
        item(key = KEY_SECTION_ACCOUNTS_CATEGORIES) {
          SettingsAccordionCard(
            title = stringResource(R.string.settings_section_accounts_categories),
            summary = accountsCategoriesSummary,
            expanded = KEY_SECTION_ACCOUNTS_CATEGORIES in expandedKeys,
            onToggleExpand = { toggleExpanded(KEY_SECTION_ACCOUNTS_CATEGORIES) },
            cardTestTag = "accounts_categories_card",
            headerTestTag = "accounts_categories_header_toggle",
            summaryTestTag = "accounts_categories_summary",
            iconVector = Icons.Outlined.AccountBalanceWallet,
          ) {
            // Accounts sub-section
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = stringResource(R.string.settings_section_accounts),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.textSecondary,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                onClick = { showAddAccountDialog = true },
                modifier = Modifier.testTag("settings_add_account_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = stringResource(R.string.settings_add_account),
                  color = cs.primary,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }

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

            HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

            // Categories sub-section
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = stringResource(R.string.settings_section_categories),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.textSecondary,
              )
              Text(
                text = stringResource(R.string.settings_categories_hint),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textTertiary,
              )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              parentCategories.forEach { parent ->
                val children = SettingsManager.sortSubcategories(
                  state.data.categories.filter { it.parentId == parent.id },
                )
                val groupKey = categoryGroupKey(parent.id)
                val isGroupExpanded = groupKey in expandedKeys
                CategoryGroupCard(
                  parent = parent,
                  children = children,
                  expanded = isGroupExpanded,
                  onToggleExpand = { toggleExpanded(groupKey) },
                  onAddChild = { addingSubcategoryParentId = parent.id },
                  onRenameChild = { renamingCategory = it },
                  onDeleteChild = { deletingCategory = it },
                )
              }
            }
          }
        }

        // 5. Favorites
        item(key = KEY_SECTION_FAVORITES) {
          SettingsAccordionCard(
            title = stringResource(R.string.settings_section_favorites),
            summary = favoritesSummary,
            expanded = KEY_SECTION_FAVORITES in expandedKeys,
            onToggleExpand = { toggleExpanded(KEY_SECTION_FAVORITES) },
            cardTestTag = "favorites_settings_card",
            headerTestTag = "favorites_header_toggle",
            summaryTestTag = "favorites_summary",
            iconVector = Icons.Outlined.Star,
          ) {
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
        }

        // 6. Backup & App Data
        item(key = KEY_SECTION_BACKUP_DATA) {
          SettingsAccordionCard(
            title = stringResource(R.string.settings_section_backup_data),
            summary = backupDataSummary,
            expanded = KEY_SECTION_BACKUP_DATA in expandedKeys,
            onToggleExpand = { toggleExpanded(KEY_SECTION_BACKUP_DATA) },
            cardTestTag = "backup_data_card",
            headerTestTag = "backup_data_header_toggle",
            summaryTestTag = "backup_data_summary",
            iconVector = Icons.Outlined.Storage,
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
              verticalAlignment = Alignment.CenterVertically,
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
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = stringResource(R.string.settings_entries_count_label),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textTertiary,
              )
              Text(
                text = entriesCount.toString(),
                style = tokens.moneyBodyStyle.copy(color = tokens.textSecondary),
              )
            }

            Text(
              text = stringResource(R.string.settings_backup_hint),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textTertiary,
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
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("export_backup_button"),
              ) {
                Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = stringResource(R.string.settings_export_backup),
                  style = MaterialTheme.typography.labelMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              OutlinedButton(
                onClick = onImportBackup,
                shape = tokens.buttonShape,
                border = tokens.chipBorder(selected = false),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.onSurface),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("import_backup_button"),
              ) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = stringResource(R.string.settings_import_backup),
                  style = MaterialTheme.typography.labelMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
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
              Text(
                text = stringResource(R.string.settings_preview_rollover),
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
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
              Text(
                text = stringResource(R.string.settings_reset_all_button),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        item(key = "settings_bottom_spacer") { Spacer(modifier = Modifier.height(14.dp)) }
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
private fun WantsKeepGoalContent(
  state: BudgetUiState.Main,
  onPercentChange: (Int) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val wantsCard = state.combinedWantsCard

  Column(
    modifier = Modifier.fillMaxWidth(),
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
        Spacer(modifier = Modifier.width(8.dp))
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
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(modifier = Modifier.width(8.dp))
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
          maxLines = 1,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DmzAlertsSettingsContent(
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

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("settings_dmz_alerts_card"),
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
            modifier = Modifier.weight(1f),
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
            modifier = Modifier.weight(1f),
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
            .defaultMinSize(minHeight = 48.dp)
            .clickable { showTimePicker = true }
            .padding(vertical = 8.dp)
            .testTag("dmz_alerts_time_row"),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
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
    shape = tokens.smallShape,
    color = cs.surfaceContainer,
    border = tokens.chipBorder(selected = false),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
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
              maxLines = 1,
              softWrap = false,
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
  val chevronRotation by animateFloatAsState(
    targetValue = if (expanded) 180f else 0f,
    animationSpec = tween(durationMillis = 180),
    label = "category_group_chevron_${parent.id}",
  )

  Surface(
    shape = tokens.smallShape,
    color = cs.surfaceContainer,
    border = tokens.chipBorder(selected = false),
    modifier = Modifier
      .fillMaxWidth()
      .animateContentSize(),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .defaultMinSize(minHeight = 48.dp)
          .clickable(onClick = onToggleExpand)
          .padding(horizontal = 12.dp, vertical = 12.dp)
          .testTag("cat_group_toggle_${parent.id}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Text(
            text = parent.name,
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${children.size}",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textTertiary,
          )
        }
        Icon(
          imageVector = Icons.Outlined.ExpandMore,
          contentDescription = stringResource(
            if (expanded) R.string.cd_collapse_section else R.string.cd_expand_section,
          ),
          tint = tokens.textSecondary,
          modifier = Modifier
            .size(20.dp)
            .rotate(chevronRotation),
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 4.dp, bottom = 8.dp),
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
