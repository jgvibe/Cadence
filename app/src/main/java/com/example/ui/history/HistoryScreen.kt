package com.example.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDateRangePickerState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AnalyticsCalculator
import com.example.domain.CategoryMutationResult
import com.example.domain.AnalyticsGroup
import com.example.domain.AnalyticsPeriod
import com.example.domain.DateRangePreset
import com.example.domain.HistoryDayGroup
import com.example.domain.HistorySummary
import com.example.domain.HistoryViewMode
import com.example.domain.SettingsManager
import com.example.model.Account
import com.example.model.Category
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.ui.BudgetUiState
import com.example.ui.home.EntryFeedbackAlertDialog
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val headerDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)
private val chipDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.CANADA)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
  state: BudgetUiState.Main,
  onSearchChange: (String) -> Unit,
  onAccountFilterChange: (String?) -> Unit,
  onTypeFilterChange: (TransactionType?) -> Unit,
  onCategoryFilterChange: (String?) -> Unit,
  onDateFilterChange: (DateRangePreset, LocalDate?, LocalDate?) -> Unit,
  onClearFilters: () -> Unit,
  onTapTransaction: (Transaction) -> Unit,
  onDismissEdit: () -> Unit,
  onSaveEdited: (String, TransactionType, Long, String, String?, String?, LocalDate, String) -> Unit,
  onSaveCopy: (TransactionType, Long, String, String?, String?, LocalDate, String) -> Unit,
  onSaveAsFavorite: (com.example.model.Transaction, String) -> Unit,
  onDeleteTransaction: (String) -> Unit,
  onDismissFeedbackDialog: () -> Unit,
  onSelectViewMode: (HistoryViewMode) -> Unit,
  onSelectAnalyticsPeriod: (AnalyticsPeriod) -> Unit,
  onSelectAnalyticsGroup: (AnalyticsGroup) -> Unit,
  onChartSubcategoryClick: (String, AnalyticsGroup, AnalyticsPeriod) -> Unit,
  onAddCategory: (parentId: String, name: String) -> CategoryMutationResult,
  onSheetOpenChange: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  var showAccountSheet by remember { mutableStateOf(false) }
  var showTypeSheet by remember { mutableStateOf(false) }
  var showCategorySheet by remember { mutableStateOf(false) }
  var showDateSheet by remember { mutableStateOf(false) }
  var showDateRangePicker by remember { mutableStateOf(false) }

  val anySheetOpen = showAccountSheet ||
    showTypeSheet ||
    showCategorySheet ||
    showDateSheet ||
    showDateRangePicker ||
    state.editingTransaction != null

  androidx.compose.runtime.LaunchedEffect(anySheetOpen) {
    onSheetOpenChange(anySheetOpen)
  }
  androidx.compose.runtime.DisposableEffect(Unit) {
    onDispose { onSheetOpenChange(false) }
  }

  val accountsById = remember(state.data.accounts) { state.data.accounts.associateBy { it.id } }
  val categoriesById = remember(state.data.categories) { state.data.categories.associateBy { it.id } }
  val filter = state.historyFilter
  val today = LocalDate.now()

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 600.dp),
    ) {
      // Header + Filter Chips + Summary
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp)
          .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.history_title),
            style = MaterialTheme.typography.headlineMedium,
            color = cs.onBackground,
          )

          if (filter.categoryId != null) {
            val sumCents = if (state.historySummary.totalExpensesCents > 0L) {
              state.historySummary.totalExpensesCents
            } else {
              state.historySummary.totalIncomeCents
            }
            val isExpense = state.historySummary.totalExpensesCents >= state.historySummary.totalIncomeCents
            val formattedSum = if (isExpense && state.historySummary.totalExpensesCents > 0L) {
              "−${CurrencyFormatter.formatCad(sumCents)}"
            } else if (state.historySummary.totalIncomeCents > 0L) {
              "+${CurrencyFormatter.formatCad(sumCents)}"
            } else {
              CurrencyFormatter.formatCad(sumCents)
            }
            val categoryLabel = when (filter.categoryId) {
              AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID -> stringResource(R.string.chip_general)
              else -> categoriesById[filter.categoryId]?.name ?: ""
            }
            Surface(
              shape = tokens.chipShape,
              color = cs.primaryContainer,
              border = tokens.cardBorder(),
              modifier = Modifier.testTag("history_category_sum_card"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                if (categoryLabel.isNotEmpty()) {
                  Text(
                    text = categoryLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                      color = cs.primary,
                      fontWeight = FontWeight.SemiBold,
                    ),
                  )
                  Text(
                    text = "·",
                    style = MaterialTheme.typography.labelSmall.copy(color = tokens.textTertiary),
                  )
                }
                Text(
                  text = formattedSum,
                  style = MaterialTheme.typography.labelMedium.copy(
                    color = if (isExpense) tokens.statusRed else tokens.statusGreen,
                    fontWeight = FontWeight.Bold,
                  ),
                )
              }
            }
          }

          HistoryViewModeToggle(
            selectedMode = state.historyViewMode,
            onSelectMode = onSelectViewMode,
          )
        }

        if (state.historyViewMode == HistoryViewMode.LIST) {
        // Combinable filter chip row
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("history_filter_row"),
        ) {
          item {
            val selectedAccountName = filter.accountId?.let { accountsById[it]?.name }
            HistoryFilterChip(
              label = if (selectedAccountName != null) {
                stringResource(R.string.history_filter_account_prefix, selectedAccountName)
              } else {
                "Account: ${stringResource(R.string.history_filter_all)}"
              },
              active = filter.accountId != null,
              onClick = { showAccountSheet = true },
              onClear = if (filter.accountId != null) ({ onAccountFilterChange(null) }) else null,
              modifier = Modifier.testTag("filter_chip_account"),
            )
          }

          item {
            val typeLabel = when (filter.type) {
              TransactionType.EXPENSE -> stringResource(R.string.edit_type_expense)
              TransactionType.INCOME -> stringResource(R.string.edit_type_income)
              TransactionType.TRANSFER -> stringResource(R.string.edit_type_transfer)
              null -> stringResource(R.string.history_filter_all)
            }
            HistoryFilterChip(
              label = stringResource(R.string.history_filter_type_prefix, typeLabel),
              active = filter.type != null,
              onClick = { showTypeSheet = true },
              onClear = if (filter.type != null) ({ onTypeFilterChange(null) }) else null,
              modifier = Modifier.testTag("filter_chip_type"),
            )
          }

          item {
            val catName = when (filter.categoryId) {
              AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID -> stringResource(R.string.chip_general)
              else -> filter.categoryId?.let { categoriesById[it]?.name }
            }
            HistoryFilterChip(
              label = catName ?: "Category: ${stringResource(R.string.history_filter_all)}",
              active = filter.categoryId != null,
              onClick = { showCategorySheet = true },
              onClear = if (filter.categoryId != null) ({ onCategoryFilterChange(null) }) else null,
              modifier = Modifier.testTag("filter_chip_category"),
            )
          }

          item {
            val dateLabel = when (filter.datePreset) {
              DateRangePreset.ALL -> "Date: ${stringResource(R.string.history_filter_all)}"
              DateRangePreset.THIS_MONTH -> stringResource(R.string.history_filter_this_month)
              DateRangePreset.LAST_MONTH -> stringResource(R.string.history_filter_last_month)
              DateRangePreset.CUSTOM -> {
                val start = filter.customStartDate?.format(chipDateFormatter) ?: "…"
                val end = filter.customEndDate?.format(chipDateFormatter) ?: "…"
                "$start – $end"
              }
            }
            HistoryFilterChip(
              label = dateLabel,
              active = filter.datePreset != DateRangePreset.ALL,
              onClick = { showDateSheet = true },
              onClear = if (filter.datePreset != DateRangePreset.ALL) {
                { onDateFilterChange(DateRangePreset.ALL, null, null) }
              } else {
                null
              },
              modifier = Modifier.testTag("filter_chip_date"),
            )
          }
        }

        // Live Summary Strip
        HistorySummaryStrip(summary = state.historySummary)
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      if (state.historyViewMode == HistoryViewMode.CHARTS) {
        HistoryChartsContent(
          data = state.data,
          period = state.analyticsPeriod,
          group = state.analyticsGroup,
          onSelectPeriod = onSelectAnalyticsPeriod,
          onSelectGroup = onSelectAnalyticsGroup,
          onSubcategoryClick = onChartSubcategoryClick,
          modifier = Modifier.weight(1f),
        )
      } else {
        if (state.historyViewMode == HistoryViewMode.LIST) {
          Surface(
            shape = tokens.smallShape,
            color = cs.surface,
            border = BorderStroke(2.dp, if (tokens.isDark) Color(0xFFDDDDDD) else Color.Black),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp),
          ) {
            OutlinedTextField(
              value = filter.searchQuery,
              onValueChange = onSearchChange,
              placeholder = {
                Text(
                  text = stringResource(R.string.history_search_hint),
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textTertiary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              supportingText = {
                Text(
                  text = stringResource(R.string.history_search_caption),
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                )
              },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Outlined.Search,
                  contentDescription = null,
                  tint = tokens.textSecondary,
                  modifier = Modifier.size(20.dp),
                )
              },
              trailingIcon = if (filter.searchQuery.isNotEmpty()) {
                {
                  IconButton(
                    onClick = { onSearchChange("") },
                    modifier = Modifier.testTag("history_search_clear"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.Close,
                      contentDescription = stringResource(R.string.cd_clear_search),
                      tint = tokens.textSecondary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              } else {
                null
              },
              singleLine = true,
              shape = tokens.smallShape,
              colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                disabledBorderColor = Color.Transparent,
                errorBorderColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("history_search_input"),
            )
          }
          Spacer(modifier = Modifier.height(6.dp))
        }
        // Empty States or Day-Grouped List
        when {
          state.data.transactions.isEmpty() -> {
            EmptyHistoryState(
              icon = Icons.Outlined.History,
              title = stringResource(R.string.history_empty_title),
              subtitle = stringResource(R.string.history_empty_subtitle),
              showClearButton = false,
              onClearFilters = {},
              modifier = Modifier.weight(1f),
            )
          }
          state.historyDayGroups.isEmpty() -> {
            EmptyHistoryState(
              icon = Icons.Outlined.SearchOff,
              title = stringResource(R.string.history_filtered_empty_title),
              subtitle = stringResource(R.string.history_filtered_empty_subtitle),
              showClearButton = true,
              onClearFilters = onClearFilters,
              modifier = Modifier.weight(1f),
            )
          }
          else -> {
            LazyColumn(
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("history_list"),
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              state.historyDayGroups.forEach { dayGroup ->
                item(key = "header_${dayGroup.date}") {
                  DayGroupHeader(group = dayGroup, today = today)
                }
                items(dayGroup.transactions, key = { it.id }) { tx ->
                  TransactionRowCard(
                    transaction = tx,
                    accountsById = accountsById,
                    categoriesById = categoriesById,
                    onClick = { onTapTransaction(tx) },
                  )
                }
                item(key = "spacer_${dayGroup.date}") {
                  Spacer(modifier = Modifier.height(4.dp))
                }
              }
            }
          }
        }
      }
    }
  }

  // Filter Sheets
  if (showAccountSheet) {
    SimpleFilterSheet(
      title = stringResource(R.string.history_sheet_filter_account),
      options = listOf(null to stringResource(R.string.history_filter_all)) +
        state.data.accounts.map { it.id to it.name },
      selectedKey = filter.accountId,
      applyCoPresentAccountColors = true,
      onSelect = { onAccountFilterChange(it) },
      onDismiss = { showAccountSheet = false },
    )
  }

  if (showTypeSheet) {
    SimpleFilterSheet(
      title = stringResource(R.string.history_sheet_filter_type),
      options = listOf(
        null to stringResource(R.string.history_filter_all),
        TransactionType.EXPENSE to stringResource(R.string.edit_type_expense),
        TransactionType.INCOME to stringResource(R.string.edit_type_income),
        TransactionType.TRANSFER to stringResource(R.string.edit_type_transfer),
      ),
      selectedKey = filter.type,
      onSelect = { onTypeFilterChange(it) },
      onDismiss = { showTypeSheet = false },
    )
  }

  if (showCategorySheet) {
    HistoryCategoryFilterSheet(
      categories = state.data.categories,
      selectedCategoryId = filter.categoryId,
      onSelect = { onCategoryFilterChange(it) },
      onDismiss = { showCategorySheet = false },
    )
  }

  if (showDateSheet) {
    SimpleFilterSheet(
      title = stringResource(R.string.history_sheet_filter_date),
      options = listOf(
        DateRangePreset.ALL to stringResource(R.string.history_filter_all),
        DateRangePreset.THIS_MONTH to stringResource(R.string.history_filter_this_month),
        DateRangePreset.LAST_MONTH to stringResource(R.string.history_filter_last_month),
        DateRangePreset.CUSTOM to stringResource(R.string.history_filter_custom_range),
      ),
      selectedKey = filter.datePreset,
      onSelect = { preset ->
        if (preset == DateRangePreset.CUSTOM) {
          showDateRangePicker = true
        } else {
          onDateFilterChange(preset ?: DateRangePreset.ALL, null, null)
        }
      },
      onDismiss = { showDateSheet = false },
    )
  }

  if (showDateRangePicker) {
    val startMillis = filter.customStartDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val endMillis = filter.customEndDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    val rangeState = rememberDateRangePickerState(
      initialSelectedStartDateMillis = startMillis,
      initialSelectedEndDateMillis = endMillis,
    )
    DatePickerDialog(
      onDismissRequest = { showDateRangePicker = false },
      colors = DatePickerDefaults.colors(containerColor = cs.surface),
      confirmButton = {
        TextButton(
          onClick = {
            val s = rangeState.selectedStartDateMillis?.let {
              Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
            }
            val e = rangeState.selectedEndDateMillis?.let {
              Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
            } ?: s
            if (s != null) {
              onDateFilterChange(DateRangePreset.CUSTOM, s, e)
            }
            showDateRangePicker = false
          },
          modifier = Modifier.testTag("date_range_picker_confirm"),
        ) {
          Text(stringResource(R.string.dialog_ok), color = cs.primary)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDateRangePicker = false }) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
      },
    ) {
      DateRangePicker(
        state = rangeState,
        colors = DatePickerDefaults.colors(
          containerColor = cs.surface,
          selectedDayContainerColor = cs.primary,
          dayInSelectionRangeContainerColor = cs.primaryContainer,
        ),
        modifier = Modifier.height(460.dp),
      )
    }
  }

  state.editingTransaction?.let { editing ->
    EditTransactionSheet(
      transaction = editing,
      accounts = state.data.accounts,
      allCategories = state.data.categories,
      onSave = { type, amountCents, accountId, toAccountId, categoryId, date, note ->
        onSaveEdited(editing.id, type, amountCents, accountId, toAccountId, categoryId, date, note)
      },
      onSaveCopy = onSaveCopy,
      onSaveAsFavorite = { label -> onSaveAsFavorite(editing, label) },
      onDelete = { onDeleteTransaction(editing.id) },
      onDismiss = onDismissEdit,
      onAddCategory = onAddCategory,
    )
  }

  state.feedbackDialog?.let { dialog ->
    EntryFeedbackAlertDialog(
      dialog = dialog,
      onDismiss = onDismissFeedbackDialog,
    )
  }
}

@Composable
private fun HistoryViewModeToggle(
  selectedMode: HistoryViewMode,
  onSelectMode: (HistoryViewMode) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.chipShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier.testTag("history_view_mode_toggle"),
  ) {
    Row(
      modifier = Modifier.padding(3.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val items = listOf(
        HistoryViewMode.LIST to stringResource(R.string.history_view_list),
        HistoryViewMode.CHARTS to stringResource(R.string.history_view_charts),
      )
      items.forEach { (mode, label) ->
        val selected = mode == selectedMode
        Surface(
          shape = tokens.chipShape,
          color = if (selected) cs.primaryContainer else Color.Transparent,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(tokens.chipShape)
            .clickable { onSelectMode(mode) }
            .testTag("history_mode_${mode.name.lowercase()}"),
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
              color = if (selected) cs.primary else tokens.textSecondary,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun HistoryFilterChip(
  label: String,
  active: Boolean,
  onClick: () -> Unit,
  onClear: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.chipShape,
    color = if (active) cs.primaryContainer else tokens.cardColor,
    border = tokens.chipBorder(selected = active),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(tokens.chipShape)
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(start = 12.dp, end = if (onClear != null) 6.dp else 10.dp, top = 7.dp, bottom = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(
          color = if (active) cs.primary else tokens.textSecondary,
          fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
        ),
        maxLines = 1,
      )
      if (onClear != null) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = stringResource(R.string.cd_clear_filter),
          tint = cs.primary,
          modifier = Modifier
            .size(16.dp)
            .clip(CircleShape)
            .clickable(onClick = onClear),
        )
      } else {
        Icon(
          imageVector = Icons.Outlined.KeyboardArrowDown,
          contentDescription = null,
          tint = tokens.textTertiary,
          modifier = Modifier.size(15.dp),
        )
      }
    }
  }
}

@Composable
private fun HistorySummaryStrip(summary: HistorySummary) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("history_summary_strip"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 11.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = stringResource(R.string.history_summary_expenses),
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textTertiary,
          )
          Text(
            text = "−${CurrencyFormatter.formatCad(summary.totalExpensesCents)}",
            style = tokens.moneyBodyStyle.copy(
              color = if (summary.totalExpensesCents > 0L) tokens.statusRed else tokens.textSecondary,
              fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.testTag("history_total_expenses"),
          )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = stringResource(R.string.history_summary_income),
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textTertiary,
          )
          Text(
            text = "+${CurrencyFormatter.formatCad(summary.totalIncomeCents)}",
            style = tokens.moneyBodyStyle.copy(
              color = if (summary.totalIncomeCents > 0L) tokens.statusGreen else tokens.textSecondary,
              fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.testTag("history_total_income"),
          )
        }

        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = if (summary.entryCount == 1) {
              stringResource(R.string.history_summary_entry_singular)
            } else {
              stringResource(R.string.history_summary_entries_format, summary.entryCount)
            },
            style = MaterialTheme.typography.labelSmall.copy(color = cs.onSurface),
          )
          if (summary.transferCount > 0) {
            Text(
              text = stringResource(
                R.string.history_summary_transfers_format,
                summary.transferCount,
                if (summary.transferCount == 1) "" else "s",
              ),
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = tokens.textTertiary,
            )
          }
        }
      }

      if (summary.expenseRollUpByParent.isNotEmpty()) {
        HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)
        val renderedLabels = summary.expenseRollUpByParent.map { it.parentName }
        val coPresent = com.example.ui.theme.hasCoPresentAccountLabels(renderedLabels)
        val annotatedRollUp = androidx.compose.ui.text.buildAnnotatedString {
          summary.expenseRollUpByParent.forEachIndexed { index, rollUp ->
            if (index > 0) append("  ·  ")
            val accent = com.example.ui.theme.resolveAccountLabelColors(
              label = rollUp.parentName,
              renderedLabels = renderedLabels,
              isDark = tokens.isDark,
              neutralForeground = tokens.textSecondary,
              neutralBackground = Color.Transparent,
            )
            val isAccount = coPresent && (
              com.example.ui.theme.isSimpliiIdentifier(rollUp.parentName) ||
                com.example.ui.theme.isTangerineIdentifier(rollUp.parentName)
              )
            if (isAccount) {
              pushStyle(
                androidx.compose.ui.text.SpanStyle(
                  color = accent.foreground,
                  fontWeight = FontWeight.SemiBold,
                ),
              )
              append(rollUp.parentName)
              pop()
            } else {
              append(rollUp.parentName)
            }
            append(": ${CurrencyFormatter.formatCad(rollUp.amountCents)}")
          }
        }
        Text(
          text = annotatedRollUp,
          style = MaterialTheme.typography.labelSmall.copy(color = tokens.textSecondary),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.testTag("history_parent_rollup"),
        )
      }
    }
  }
}

@Composable
private fun DayGroupHeader(
  group: HistoryDayGroup,
  today: LocalDate,
) {
  val tokens = CadenceTheme.tokens
  val formattedDate = group.date.format(headerDateFormatter)
  val title = when (group.date) {
    today -> stringResource(R.string.history_today_header, formattedDate)
    today.minusDays(1) -> stringResource(R.string.history_yesterday_header, formattedDate)
    else -> formattedDate
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 4.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelMedium.copy(
        color = tokens.textSecondary,
        fontWeight = FontWeight.SemiBold,
      ),
    )
    if (group.dayExpenseTotalCents > 0L) {
      Text(
        text = "−${CurrencyFormatter.formatCad(group.dayExpenseTotalCents)}",
        style = tokens.moneyBodyStyle.copy(fontSize = 12.sp, color = tokens.statusRed),
      )
    }
  }
}

@Composable
private fun TransactionRowCard(
  transaction: Transaction,
  accountsById: Map<String, Account>,
  categoriesById: Map<String, Category>,
  onClick: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sourceName = accountsById[transaction.accountId]?.name ?: "Account"
  val destName = transaction.toAccountId?.let { accountsById[it]?.name } ?: "Account"

  val (icon, tint, containerBg) = when (transaction.type) {
    TransactionType.EXPENSE -> Triple(Icons.AutoMirrored.Outlined.TrendingDown, tokens.statusRed, tokens.statusRedBg)
    TransactionType.INCOME -> Triple(Icons.AutoMirrored.Outlined.TrendingUp, tokens.statusGreen, tokens.statusGreenBg)
    TransactionType.TRANSFER -> Triple(Icons.Outlined.SwapHoriz, tokens.needsFg, tokens.needsBg)
  }

  val transferAnnotatedText = if (transaction.type == TransactionType.TRANSFER) {
    val rawTransfer = stringResource(R.string.history_transfer_row_format, sourceName, destName)
    val pairLabels = listOf(sourceName, destName)
    if (com.example.ui.theme.hasCoPresentAccountLabels(pairLabels)) {
      androidx.compose.ui.text.buildAnnotatedString {
        append(rawTransfer)
        listOf(sourceName, destName).forEach { accName ->
          val startIdx = rawTransfer.indexOf(accName)
          if (startIdx >= 0) {
            val accent = com.example.ui.theme.resolveAccountLabelColors(
              label = accName,
              renderedLabels = pairLabels,
              isDark = tokens.isDark,
              neutralForeground = cs.onSurface,
              neutralBackground = Color.Transparent,
            )
            addStyle(
              style = androidx.compose.ui.text.SpanStyle(color = accent.foreground),
              start = startIdx,
              end = startIdx + accName.length,
            )
          }
        }
      }
    } else {
      androidx.compose.ui.text.AnnotatedString(rawTransfer)
    }
  } else {
    null
  }

  val primaryText = when (transaction.type) {
    TransactionType.TRANSFER -> ""
    else -> {
      val cat = transaction.categoryId?.let { categoriesById[it] }
      when {
        cat == null || cat.id in SettingsManager.BUILT_IN_PARENT_IDS -> stringResource(R.string.chip_general)
        else -> cat.name
      }
    }
  }

  val secondaryParts = buildList {
    if (transaction.type != TransactionType.TRANSFER) add(sourceName)
    if (transaction.note.isNotBlank()) add(transaction.note)
  }
  val secondaryText = secondaryParts.joinToString(" · ")

  val amountText = when (transaction.type) {
    TransactionType.EXPENSE -> "−${CurrencyFormatter.formatCad(transaction.amountCents)}"
    TransactionType.INCOME -> "+${CurrencyFormatter.formatCad(transaction.amountCents)}"
    TransactionType.TRANSFER -> CurrencyFormatter.formatCad(transaction.amountCents)
  }
  val amountColor = when (transaction.type) {
    TransactionType.EXPENSE -> tokens.statusRed
    TransactionType.INCOME -> tokens.statusGreen
    TransactionType.TRANSFER -> tokens.needsFg
  }

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .clip(tokens.cardShape)
      .clickable(onClick = onClick)
      .testTag("history_row_${transaction.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier
          .size(38.dp)
          .clip(tokens.smallShape)
          .background(containerBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = tint,
          modifier = Modifier.size(19.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        if (transferAnnotatedText != null) {
          Text(
            text = transferAnnotatedText,
            style = MaterialTheme.typography.bodyMedium.copy(
              fontWeight = FontWeight.SemiBold,
              color = cs.onSurface,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        } else {
          Text(
            text = primaryText,
            style = MaterialTheme.typography.bodyMedium.copy(
              fontWeight = FontWeight.SemiBold,
              color = cs.onSurface,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (secondaryText.isNotEmpty()) {
          Text(
            text = secondaryText,
            style = MaterialTheme.typography.bodySmall.copy(color = tokens.textTertiary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Text(
        text = amountText,
        style = tokens.moneyBodyStyle.copy(
          color = amountColor,
          fontWeight = FontWeight.SemiBold,
        ),
      )
    }
  }
}

@Composable
private fun EmptyHistoryState(
  icon: ImageVector,
  title: String,
  subtitle: String,
  showClearButton: Boolean,
  onClearFilters: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(28.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.widthIn(max = 320.dp),
    ) {
      Box(
        modifier = Modifier
          .size(58.dp)
          .clip(CircleShape)
          .background(cs.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(28.dp),
        )
      }
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = cs.onBackground,
        textAlign = TextAlign.Center,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = tokens.textSecondary,
        textAlign = TextAlign.Center,
      )
      if (showClearButton) {
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedButton(
          onClick = onClearFilters,
          shape = tokens.buttonShape,
          border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.primary),
          modifier = Modifier.testTag("history_clear_filters_button"),
        ) {
          Text(stringResource(R.string.history_clear_filters))
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SimpleFilterSheet(
  title: String,
  options: List<Pair<T, String>>,
  selectedKey: T,
  applyCoPresentAccountColors: Boolean = false,
  onSelect: (T) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val renderedLabels = remember(options) { options.map { it.second } }
  val coPresent = remember(renderedLabels, applyCoPresentAccountColors) {
    applyCoPresentAccountColors && com.example.ui.theme.hasCoPresentAccountLabels(renderedLabels)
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
        .padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = cs.onSurface,
        modifier = Modifier.padding(bottom = 4.dp),
      )
      options.forEach { (key, label) ->
        val selected = key == selectedKey
        val isAccountOption = coPresent && (
          com.example.ui.theme.isSimpliiIdentifier(label) ||
            com.example.ui.theme.isTangerineIdentifier(label)
          )
        val accent = if (isAccountOption) {
          com.example.ui.theme.resolveAccountLabelColors(
            label = label,
            renderedLabels = renderedLabels,
            isDark = tokens.isDark,
            neutralForeground = cs.onSurface,
            neutralBackground = cs.surfaceContainer,
          )
        } else {
          null
        }
        Surface(
          shape = tokens.smallShape,
          color = when {
            selected && accent != null -> accent.background
            selected -> cs.primaryContainer
            else -> cs.surfaceContainer
          },
          border = if (selected && accent != null) {
            BorderStroke(1.dp, accent.foreground.copy(alpha = 0.7f))
          } else {
            tokens.chipBorder(selected = selected)
          },
          modifier = Modifier
            .fillMaxWidth()
            .clip(tokens.smallShape)
            .clickable {
              onSelect(key)
              onDismiss()
            },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (accent != null) {
                Box(
                  modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent.foreground),
                )
              }
              Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                  color = when {
                    accent != null -> accent.foreground
                    selected -> cs.primary
                    else -> cs.onSurface
                  },
                ),
              )
            }
            if (selected) {
              Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                tint = accent?.foreground ?: cs.primary,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryCategoryFilterSheet(
  categories: List<Category>,
  selectedCategoryId: String?,
  onSelect: (String?) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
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
    ) {
      Text(
        text = stringResource(R.string.history_sheet_filter_category),
        style = MaterialTheme.typography.titleMedium,
        color = cs.onSurface,
        modifier = Modifier.padding(bottom = 10.dp),
      )

      LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        item {
          CategoryFilterOption(
            label = stringResource(R.string.history_all_entries),
            isParent = true,
            selected = selectedCategoryId == null,
            onClick = {
              onSelect(null)
              onDismiss()
            },
          )
        }
        item(key = "uncategorized_none") {
          CategoryFilterOption(
            label = stringResource(R.string.chip_general),
            isParent = true,
            selected = selectedCategoryId == AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID,
            onClick = {
              onSelect(AnalyticsCalculator.UNCATEGORIZED_CATEGORY_ID)
              onDismiss()
            },
          )
        }
        val parents = categories.filter {
          it.parentId == null &&
            it.id != SettingsManager.CATEGORY_PARENT_NEEDS_ID &&
            it.id != SettingsManager.CATEGORY_PARENT_WANTS_ID &&
            !it.name.equals("Needs", ignoreCase = true) &&
            !it.name.equals("Wants", ignoreCase = true)
        }
        parents.forEach { parent ->
          val children = SettingsManager.sortSubcategories(
            categories.filter { it.parentId == parent.id },
          )
          item(key = "p_${parent.id}") {
            CategoryFilterOption(
              label = if (children.isNotEmpty()) {
                stringResource(R.string.history_all_parent_format, parent.name)
              } else {
                parent.name
              },
              isParent = true,
              selected = selectedCategoryId == parent.id,
              onClick = {
                onSelect(parent.id)
                onDismiss()
              },
            )
          }
          items(children, key = { it.id }) { child ->
            CategoryFilterOption(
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
      }
      Spacer(modifier = Modifier.height(14.dp))
    }
  }
}

@Composable
private fun CategoryFilterOption(
  label: String,
  isParent: Boolean,
  selected: Boolean,
  onClick: () -> Unit,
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
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 13.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium.copy(
          fontWeight = if (isParent || selected) FontWeight.SemiBold else FontWeight.Normal,
          color = if (selected) cs.primary else cs.onSurface,
        ),
        modifier = Modifier.padding(start = if (isParent) 0.dp else 12.dp),
      )
      if (selected) {
        Icon(Icons.Outlined.Check, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
      }
    }
  }
}
