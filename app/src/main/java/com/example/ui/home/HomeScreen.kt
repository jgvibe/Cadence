package com.example.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.FavoriteMutationResult
import com.example.domain.FavoritesManager
import com.example.model.AccountRole
import com.example.model.FavoriteEntry
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.ui.AccountCardUiModel
import com.example.ui.BudgetUiState
import com.example.ui.COMBINED_PILL_ID
import com.example.ui.EntryInlineError
import com.example.ui.favorites.FavoriteEditorDialog
import com.example.ui.favorites.FavoritesBottomSheet
import com.example.ui.theme.CadenceTheme
import com.example.ui.theme.CadenceThemeTokens
import com.example.util.CurrencyFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.CANADA)

@Composable
fun HomeScreen(
  state: BudgetUiState.Main,
  onSelectAccountPill: (String) -> Unit,
  onSelectLoggingAccount: (String) -> Unit,
  onSelectTransactionType: (TransactionType) -> Unit,
  onSelectTransferFrom: (String) -> Unit,
  onSelectTransferTo: (String) -> Unit,
  onSwapTransferAccounts: () -> Unit,
  onDigitPressed: (Char) -> Unit,
  onDecimalPressed: () -> Unit,
  onBackspacePressed: () -> Unit,
  onClearAmountPressed: () -> Unit,
  onSelectCategory: (String) -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onUpdateNote: (String) -> Unit,
  onSaveEntry: () -> Unit,
  onLogFavoriteInstant: (String) -> Boolean,
  onLoadFavoriteIntoKeypad: (String) -> Unit,
  onAddFavorite: (String, TransactionType, String, String?, String?, Long, String) -> FavoriteMutationResult,
  onUndoTransaction: (String) -> Unit,
  onDismissFeedbackDialog: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenRecurringWizard: () -> Unit = {},
  onNavigateToDmz: () -> Unit = {},
  onConsumeOpenFavoritesRequest: () -> Unit = {},
  onSheetOpenChange: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  var showCategorySheet by remember { mutableStateOf(false) }
  var showNoteSheet by remember { mutableStateOf(false) }
  var showDatePicker by remember { mutableStateOf(false) }
  var showLoggingAccountSheet by remember { mutableStateOf(false) }
  var showTransferFromSheet by remember { mutableStateOf(false) }
  var showTransferToSheet by remember { mutableStateOf(false) }
  var showFavoritesSheet by remember { mutableStateOf(false) }
  var showAddFavoriteDialog by remember { mutableStateOf(false) }

  val anySheetOpen = showCategorySheet ||
    showNoteSheet ||
    showLoggingAccountSheet ||
    showTransferFromSheet ||
    showTransferToSheet ||
    showFavoritesSheet ||
    showAddFavoriteDialog

  LaunchedEffect(state.openFavoritesRequestId) {
    if (state.openFavoritesRequestId > 0L) {
      showFavoritesSheet = true
      onConsumeOpenFavoritesRequest()
    }
  }

  LaunchedEffect(anySheetOpen) {
    onSheetOpenChange(anySheetOpen)
  }
  DisposableEffect(Unit) {
    onDispose { onSheetOpenChange(false) }
  }

  val haptics = LocalHapticFeedback.current
  val ambientGlow = cs.primary.copy(alpha = if (tokens.isDark) 0.08f else 0.05f)

  Box(
    modifier = modifier
      .fillMaxSize()
      .drawBehind {
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(ambientGlow, Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.30f),
            radius = size.width * 0.85f,
          ),
          radius = size.width * 0.85f,
          center = Offset(size.width * 0.5f, size.height * 0.30f),
        )
      },
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 560.dp)
        .padding(horizontal = 16.dp)
        .padding(top = 8.dp, bottom = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // 1. Account Switcher Pills + Combined + Top-right Settings Gear
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        AccountPillStrip(
          state = state,
          onSelectPill = onSelectAccountPill,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenSettings()
          },
          modifier = Modifier.testTag("home_settings_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.nav_settings),
            tint = tokens.textSecondary,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      // 2. Compact Live Status Bar (+ "Logging to" chip when Combined is selected)
      CompactLiveStatusStrip(
        state = state,
        onTapLoggingAccount = { showLoggingAccountSheet = true },
      )

      // 3. 3-Way Segmented Control: Expense / Income / Transfer
      TransactionTypeSegmentedControl(
        selectedType = state.transactionType,
        canTransfer = state.canTransfer,
        onSelectType = onSelectTransactionType,
      )
      if (!state.canTransfer) {
        Text(
          text = stringResource(R.string.transfer_single_account_note),
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textTertiary,
          modifier = Modifier.padding(start = 4.dp),
        )
      }

      // 4. Big Amount Readout + Inline Error + Collapsible Calc Bar
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        val display = state.amountDisplayText
        val fontSize = when {
          display.length <= 8 -> 46.sp
          display.length <= 12 -> 36.sp
          display.length <= 16 -> 28.sp
          else -> 22.sp
        }

        Text(
          text = display,
          style = tokens.moneyDisplayStyle.copy(
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            letterSpacing = (-1).sp,
            color = if (state.rawExpression.isEmpty()) tokens.textSecondary else cs.onBackground,
            fontFeatureSettings = "tnum",
          ),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .testTag("amount_readout"),
        )

        val errorText = when (state.inlineError) {
          EntryInlineError.ZERO_OR_NEGATIVE -> stringResource(R.string.error_zero_or_negative)
          EntryInlineError.TRANSFER_SAME_ACCOUNT -> stringResource(R.string.error_transfer_same_account)
          null -> null
        }
        if (errorText != null) {
          Text(
            text = errorText,
            style = MaterialTheme.typography.labelSmall.copy(color = tokens.statusRed),
            textAlign = TextAlign.Center,
            modifier = Modifier
              .padding(top = 4.dp)
              .testTag("entry_inline_error"),
          )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Compact action pill strip: conditional "(!)" DMZ alert pill + Favorites + EventRepeat trigger
        Row(
          modifier = Modifier.heightIn(min = 48.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (state.hasDmzDueOrOverdue) {
            val dmzAlertCd = stringResource(R.string.cd_dmz_alert_pill)
            Surface(
              shape = tokens.chipShape,
              color = tokens.statusRedBg,
              border = BorderStroke(1.dp, tokens.statusRed),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(tokens.chipShape)
                .semantics(mergeDescendants = true) {
                  contentDescription = dmzAlertCd
                  role = Role.Button
                }
                .clickable {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onNavigateToDmz()
                }
                .testTag("dmz_due_alert_pill"),
            ) {
              Text(
                text = stringResource(R.string.dmz_alert_pill),
                style = MaterialTheme.typography.labelSmall.copy(
                  color = tokens.statusRedOnBg,
                  fontWeight = FontWeight.ExtraBold,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }

          Surface(
            shape = tokens.chipShape,
            color = if (showFavoritesSheet) cs.primaryContainer else cs.surfaceContainer,
            border = tokens.chipBorder(selected = showFavoritesSheet),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(tokens.chipShape)
              .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showFavoritesSheet = true
              }
              .testTag("favorites_toggle_button"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Star,
                contentDescription = stringResource(R.string.cd_open_favorites),
                tint = cs.primary,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = stringResource(R.string.favorites_pill),
                style = MaterialTheme.typography.labelSmall.copy(
                  color = if (showFavoritesSheet) cs.primary else tokens.textSecondary,
                  fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
              )
            }
          }

          val wizardCd = stringResource(R.string.cd_open_recurring_wizard)
          Surface(
            shape = tokens.chipShape,
            color = cs.surfaceContainer,
            border = tokens.chipBorder(selected = false),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(tokens.chipShape)
              .semantics(mergeDescendants = true) {
                contentDescription = wizardCd
                role = Role.Button
              }
              .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenRecurringWizard()
              }
              .testTag("numpad_recurring_wizard_button"),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_custom_split),
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }

      // 5. Context Row: Transfer From->To OR Subcategory + Date + Note
      if (state.transactionType == TransactionType.TRANSFER) {
        TransferAccountRow(
          fromName = state.transferFromAccount?.name ?: "-",
          toName = state.transferToAccount?.name ?: "-",
          onTapFrom = { showTransferFromSheet = true },
          onTapTo = { showTransferToSheet = true },
          onSwap = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSwapTransferAccounts()
          },
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DateAndNoteChips(
            selectedDate = state.selectedDate,
            noteText = state.noteText,
            onTapDate = { showDatePicker = true },
            onTapNote = { showNoteSheet = true },
            equalWidth = true,
            modifier = Modifier.weight(1f),
          )
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CompactContextChip(
            icon = Icons.Outlined.LocalOffer,
            iconDescription = stringResource(R.string.cd_pick_category),
            label = state.categoryChipLabel,
            highlighted = true,
            showDropdownChevron = true,
            onClick = { showCategorySheet = true },
            modifier = Modifier
              .weight(1f)
              .testTag("subcategory_chip"),
          )
          DateAndNoteChips(
            selectedDate = state.selectedDate,
            noteText = state.noteText,
            onTapDate = { showDatePicker = true },
            onTapNote = { showNoteSheet = true },
            equalWidth = false,
          )
        }
      }

      // 6. Custom 4-row Calculator Numpad (7-8-9 at top)
      CalculatorNumpad(
        onDigit = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onDigitPressed(it)
        },
        onDecimal = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onDecimalPressed()
        },
        onBackspace = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onBackspacePressed()
        },
        onClear = {
          haptics.performHapticFeedback(HapticFeedbackType.LongPress)
          onClearAmountPressed()
        },
      )

      // 7. Bottom Primary Action Row: Animated Clear ("C") on left + Save Button
      val clearAmountCd = stringResource(R.string.cd_clear_amount)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AnimatedVisibility(
          visible = state.hasNonZeroAmount,
          enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
          exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
              shape = tokens.buttonShape,
              color = cs.surfaceContainer,
              border = BorderStroke(1.dp, tokens.outlineStrong),
              modifier = Modifier
                .width(58.dp)
                .height(52.dp)
                .clip(tokens.buttonShape)
                .semantics(mergeDescendants = true) {
                  contentDescription = clearAmountCd
                  role = Role.Button
                }
                .clickable {
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  onClearAmountPressed()
                }
                .testTag("calc_clear_button"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = stringResource(R.string.calc_clear),
                  style = tokens.moneyTitleStyle.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    fontFeatureSettings = "tnum",
                  ),
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
            Spacer(modifier = Modifier.width(8.dp))
          }
        }

        Button(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSaveEntry()
          },
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .weight(1f)
            .height(52.dp)
            .testTag("save_entry_button"),
        ) {
          Text(
            text = stringResource(
              when (state.transactionType) {
                TransactionType.EXPENSE -> R.string.save_expense
                TransactionType.INCOME -> R.string.save_income
                TransactionType.TRANSFER -> R.string.save_transfer
              },
            ),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }

  // Sheets & Dialogs
  if (showCategorySheet) {
    val role = state.loggingAccount?.role ?: AccountRole.OTHER
    CategoryPickerSheet(
      categories = state.scopedCategories,
      selectedCategoryId = state.selectedCategory?.id,
      showParentHeaders = state.transactionType == TransactionType.EXPENSE && role == AccountRole.OTHER,
      onSelect = onSelectCategory,
      onDismiss = { showCategorySheet = false },
    )
  }

  if (showNoteSheet) {
    NoteEditorSheet(
      initialNote = state.noteText,
      onSave = onUpdateNote,
      onDismiss = { showNoteSheet = false },
    )
  }

  if (showDatePicker) {
    EntryDatePickerDialog(
      initialDate = state.selectedDate,
      onDateSelected = onSelectDate,
      onDismiss = { showDatePicker = false },
    )
  }

  if (showLoggingAccountSheet) {
    AccountPickerSheet(
      title = stringResource(R.string.sheet_account_picker_title),
      accounts = state.data.accounts,
      selectedAccountId = state.loggingAccountId,
      onSelect = onSelectLoggingAccount,
      onDismiss = { showLoggingAccountSheet = false },
    )
  }

  if (showTransferFromSheet) {
    AccountPickerSheet(
      title = stringResource(R.string.sheet_transfer_from_title),
      accounts = state.data.accounts,
      selectedAccountId = state.transferFromAccount?.id,
      onSelect = onSelectTransferFrom,
      onDismiss = { showTransferFromSheet = false },
    )
  }

  if (showTransferToSheet) {
    AccountPickerSheet(
      title = stringResource(R.string.sheet_transfer_to_title),
      accounts = state.data.accounts,
      selectedAccountId = state.transferToAccount?.id,
      onSelect = onSelectTransferTo,
      onDismiss = { showTransferToSheet = false },
    )
  }

  if (showFavoritesSheet) {
    val accountsById = remember(state.data.accounts) { state.data.accounts.associateBy { it.id } }
    val categoriesById = remember(state.data.categories) { state.data.categories.associateBy { it.id } }
    val (scopedFavorites, otherAccountFavorites) = remember(state.data.favorites, state.selectedPillId) {
      FavoritesManager.partitionFavoritesForScope(state.data, state.selectedPillId, COMBINED_PILL_ID)
    }
    val headerTitle = if (state.isCombinedSelected) {
      stringResource(R.string.favorites_header_all_accounts)
    } else {
      val acc = state.loggingAccount
      val roleLabel = when (acc?.role) {
        AccountRole.NEEDS -> stringResource(R.string.role_needs)
        AccountRole.WANTS -> stringResource(R.string.role_wants)
        else -> stringResource(R.string.role_other)
      }
      stringResource(R.string.favorites_header_account_format, acc?.name ?: "", roleLabel)
    }

    FavoritesBottomSheet(
      headerTitle = headerTitle,
      favorites = scopedFavorites,
      otherAccountFavorites = otherAccountFavorites,
      isCombinedScope = state.isCombinedSelected,
      accountsById = accountsById,
      categoriesById = categoriesById,
      onTapFavorite = { fav ->
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val closed = onLogFavoriteInstant(fav.id)
        if (closed) {
          showFavoritesSheet = false
        }
      },
      onLoadIntoKeypad = { fav ->
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        showFavoritesSheet = false
        onLoadFavoriteIntoKeypad(fav.id)
      },
      onClickAdd = {
        showAddFavoriteDialog = true
      },
      onDismiss = { showFavoritesSheet = false },
    )
  }

  if (showAddFavoriteDialog && state.data.accounts.isNotEmpty()) {
    val numpadAmountCents = CurrencyFormatter.parseCadToCents(state.rawExpression)
      ?.takeIf { it > 0L }
    FavoriteEditorDialog(
      existingFavorite = null,
      accounts = state.data.accounts,
      allCategories = state.data.categories,
      defaultAccountId = state.loggingAccountId,
      initialType = state.transactionType,
      initialAmountCents = numpadAmountCents,
      onSave = onAddFavorite,
      onDismiss = { showAddFavoriteDialog = false },
    )
  }

  state.feedbackDialog?.let { dialog ->
    EntryFeedbackAlertDialog(
      dialog = dialog,
      onDismiss = onDismissFeedbackDialog,
      onUndo = onUndoTransaction,
    )
  }
}

@Composable
private fun AccountPillStrip(
  state: BudgetUiState.Main,
  onSelectPill: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    contentPadding = PaddingValues(vertical = 2.dp),
    modifier = modifier.testTag("account_pill_strip"),
  ) {
    items(state.data.accounts, key = { it.id }) { account ->
      val selected = state.selectedPillId == account.id
      AccountPill(
        label = account.name,
        selected = selected,
        onClick = { onSelectPill(account.id) },
        modifier = Modifier.testTag("account_pill_${account.name.lowercase().replace(" ", "_")}"),
      )
    }
    item(key = COMBINED_PILL_ID) {
      AccountPill(
        label = stringResource(R.string.pill_combined),
        selected = state.isCombinedSelected,
        onClick = { onSelectPill(COMBINED_PILL_ID) },
        modifier = Modifier.testTag("account_pill_combined"),
      )
    }
  }
}

@Composable
private fun AccountPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.chipShape,
    color = if (selected) cs.primaryContainer else tokens.cardColor,
    border = tokens.chipBorder(selected = selected),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(tokens.chipShape)
      .clickable(onClick = onClick),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge.copy(
        color = if (selected) cs.primary else tokens.textSecondary,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      ),
      maxLines = 1,
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
    )
  }
}

private val SUMMARY_CARD_HEIGHT = 84.dp
private val SUMMARY_ROW_1_MIN_HEIGHT = 26.dp
private val SUMMARY_ROW_2_MIN_HEIGHT = 20.dp
private val SUMMARY_PILL_MIN_HEIGHT = 22.dp

private fun wantsStatusTint(
  status: WantsBudgetStatus,
  tokens: CadenceThemeTokens,
): Color = when (status) {
  WantsBudgetStatus.GREEN -> tokens.statusGreen
  WantsBudgetStatus.AMBER -> tokens.statusAmber
  WantsBudgetStatus.RED -> tokens.statusRed
}

@Composable
private fun SummaryCardRows(
  row1Left: @Composable () -> Unit,
  row1Right: (@Composable () -> Unit)? = null,
  row2Left: @Composable RowScope.() -> Unit,
  daysRemaining: Int,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = SUMMARY_ROW_1_MIN_HEIGHT),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    row1Left()
    if (row1Right != null) {
      Spacer(modifier = Modifier.width(8.dp))
      row1Right()
    }
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = SUMMARY_ROW_2_MIN_HEIGHT),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    row2Left()
    SummaryDaysLeftText(daysRemaining = daysRemaining)
  }
}

@Composable
private fun SummaryDaysLeftText(daysRemaining: Int) {
  val tokens = CadenceTheme.tokens
  Text(
    text = if (daysRemaining == 1) {
      stringResource(R.string.home_day_left_short_singular)
    } else {
      stringResource(R.string.home_days_left_short_format, daysRemaining)
    },
    style = MaterialTheme.typography.labelSmall.copy(
      color = tokens.textSecondary,
      fontFeatureSettings = "tnum",
    ),
    maxLines = 1,
    softWrap = false,
  )
}

@Composable
private fun CompactLiveStatusStrip(
  state: BudgetUiState.Main,
  onTapLoggingAccount: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val heroBalanceStyle = tokens.moneyBodyStyle.copy(
    fontSize = 16.sp,
    fontWeight = FontWeight.SemiBold,
    color = cs.onSurface,
    fontFeatureSettings = "tnum",
  )

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .height(SUMMARY_CARD_HEIGHT)
      .testTag("live_status_strip"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 14.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      if (state.isCombinedSelected) {
        val needsPart = state.combinedNeedsCard?.needsSummary?.let {
          stringResource(R.string.combined_mini_needs_format, it.leftPercent)
        }
        val wantsSummary = state.combinedWantsCard?.wantsSummary
        val wantsPart = wantsSummary?.let {
          stringResource(R.string.combined_mini_wants_format, CurrencyFormatter.formatCad(it.dailyBudgetTodayCents))
        }
        SummaryCardRows(
          row1Left = {
            Text(
              text = CurrencyFormatter.formatCad(state.totalBalanceCents),
              style = heroBalanceStyle,
              maxLines = 1,
              softWrap = false,
              modifier = Modifier.testTag("combined_total_value"),
            )
          },
          row1Right = {
            Surface(
              shape = CircleShape,
              color = cs.surfaceContainerHigh,
              border = BorderStroke(1.dp, tokens.outlineStrong.copy(alpha = 0.75f)),
              modifier = Modifier
                .heightIn(min = SUMMARY_PILL_MIN_HEIGHT)
                .clip(CircleShape)
                .clickable(onClick = onTapLoggingAccount)
                .testTag("logging_to_chip"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Text(
                  text = stringResource(
                    R.string.logging_to_format,
                    state.loggingAccount?.name ?: "-",
                  ),
                  style = MaterialTheme.typography.labelSmall.copy(
                    color = cs.onSurface,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                  ),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                  imageVector = Icons.Outlined.KeyboardArrowDown,
                  contentDescription = null,
                  tint = cs.onSurface,
                  modifier = Modifier.size(13.dp),
                )
              }
            }
          },
          row2Left = {
            if (needsPart != null || wantsPart != null) {
              val wantsPaceColor = wantsSummary?.let { wantsStatusTint(it.status, tokens) }
              val annotatedSummary = buildAnnotatedString {
                if (needsPart != null) {
                  withStyle(SpanStyle(color = tokens.textSecondary)) {
                    append(needsPart)
                  }
                }
                if (needsPart != null && wantsPart != null) {
                  withStyle(SpanStyle(color = tokens.textSecondary)) {
                    append(" · ")
                  }
                }
                if (wantsPart != null) {
                  withStyle(
                    SpanStyle(
                      color = wantsPaceColor ?: tokens.textSecondary,
                      fontWeight = FontWeight.SemiBold,
                      fontFeatureSettings = "tnum",
                    ),
                  ) {
                    append(wantsPart)
                  }
                }
              }
              Text(
                text = annotatedSummary,
                style = MaterialTheme.typography.bodySmall.copy(
                  color = tokens.textSecondary,
                  fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            } else {
              Spacer(modifier = Modifier.weight(1f))
            }
          },
          daysRemaining = state.daysRemainingInMonth,
        )
      } else {
        val card = state.selectedAccountCard ?: return@Column
        when (card.account.role) {
          AccountRole.NEEDS -> NeedsCompactStatus(
            card = card,
            daysRemaining = state.daysRemainingInMonth,
          )
          AccountRole.WANTS -> WantsCompactStatus(card = card)
          AccountRole.OTHER -> OtherCompactStatus(
            card = card,
            daysRemaining = state.daysRemainingInMonth,
          )
        }
      }
    }
  }
}

@Composable
private fun NeedsCompactStatus(
  card: AccountCardUiModel,
  daysRemaining: Int,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val summary = card.needsSummary ?: return

  SummaryCardRows(
    row1Left = {
      Text(
        text = CurrencyFormatter.formatCad(summary.currentBalanceCents),
        style = tokens.moneyBodyStyle.copy(
          fontSize = 16.sp,
          fontWeight = FontWeight.SemiBold,
          color = cs.onSurface,
          fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.testTag("needs_status_value"),
      )
    },
    row1Right = {
      Surface(
        shape = CircleShape,
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, tokens.outlineStrong.copy(alpha = 0.75f)),
        modifier = Modifier.heightIn(min = SUMMARY_PILL_MIN_HEIGHT),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${summary.leftPercent}% left",
            style = MaterialTheme.typography.labelSmall.copy(
              color = cs.onSurface,
              fontWeight = FontWeight.Medium,
              fontSize = 11.sp,
              lineHeight = 14.sp,
              fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
          )
        }
      }
    },
    row2Left = {
      Text(
        text = "${summary.usedPercent}% used",
        style = MaterialTheme.typography.bodySmall.copy(
          color = tokens.textSecondary,
          fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    },
    daysRemaining = daysRemaining,
  )
}

@Composable
private fun WantsCompactStatus(card: AccountCardUiModel) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val summary = card.wantsSummary ?: return
  val paceTint = wantsStatusTint(summary.status, tokens)
  val statusStyle = when (summary.status) {
    WantsBudgetStatus.GREEN -> WantsStatusVisual(
      bg = tokens.statusGreenBg,
      fg = tokens.statusGreenOnBg,
      tint = paceTint,
      icon = Icons.Outlined.CheckCircle,
      labelRes = R.string.status_green,
    )
    WantsBudgetStatus.AMBER -> WantsStatusVisual(
      bg = tokens.statusAmberBg,
      fg = tokens.statusAmberOnBg,
      tint = paceTint,
      icon = Icons.Outlined.WarningAmber,
      labelRes = R.string.status_amber,
    )
    WantsBudgetStatus.RED -> WantsStatusVisual(
      bg = tokens.statusRedBg,
      fg = tokens.statusRedOnBg,
      tint = paceTint,
      icon = Icons.Outlined.ErrorOutline,
      labelRes = R.string.status_red,
    )
  }

  val trailingDetail = when (summary.status) {
    WantsBudgetStatus.RED -> stringResource(
      R.string.status_dipped_short_format,
      CurrencyFormatter.formatCad(summary.dippedAmountCents),
    )
    WantsBudgetStatus.AMBER -> stringResource(
      R.string.status_over_pace_format,
      CurrencyFormatter.formatCad(-summary.remainingTodayCents),
    )
    WantsBudgetStatus.GREEN -> "${CurrencyFormatter.formatCad(summary.remainingTodayCents)} left"
  }

  val wantsRow2Text = buildAnnotatedString {
    withStyle(
      SpanStyle(
        color = paceTint,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
      ),
    ) {
      append("${CurrencyFormatter.formatCad(summary.dailyBudgetTodayCents)}/day")
    }
    withStyle(SpanStyle(color = tokens.textSecondary)) {
      append(" · ")
      append(trailingDetail)
    }
  }

  SummaryCardRows(
    row1Left = {
      Text(
        text = CurrencyFormatter.formatCad(summary.currentBalanceCents),
        style = tokens.moneyBodyStyle.copy(
          fontSize = 16.sp,
          fontWeight = FontWeight.SemiBold,
          color = cs.onSurface,
          fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.testTag("wants_status_balance"),
      )
    },
    row1Right = {
      // Distinct icon + label semantic status capsule pill (never confused with UI accent)
      Surface(
        shape = CircleShape,
        color = statusStyle.bg,
        border = BorderStroke(1.dp, statusStyle.tint.copy(alpha = 0.5f)),
        modifier = Modifier
          .heightIn(min = SUMMARY_PILL_MIN_HEIGHT)
          .testTag("wants_status_badge"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = statusStyle.icon,
            contentDescription = null,
            tint = statusStyle.tint,
            modifier = Modifier.size(11.dp),
          )
          Text(
            text = stringResource(statusStyle.labelRes),
            style = MaterialTheme.typography.labelSmall.copy(
              color = statusStyle.fg,
              fontWeight = FontWeight.Bold,
              fontSize = 10.sp,
              lineHeight = 14.sp,
            ),
            maxLines = 1,
            softWrap = false,
          )
        }
      }
    },
    row2Left = {
      Text(
        text = wantsRow2Text,
        style = MaterialTheme.typography.bodySmall.copy(
          color = tokens.textSecondary,
          fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    },
    daysRemaining = summary.daysRemainingIncludingToday,
  )
}

private data class WantsStatusVisual(
  val bg: Color,
  val fg: Color,
  val tint: Color,
  val icon: ImageVector,
  val labelRes: Int,
)

@Composable
private fun OtherCompactStatus(
  card: AccountCardUiModel,
  daysRemaining: Int,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  SummaryCardRows(
    row1Left = {
      Text(
        text = CurrencyFormatter.formatCad(card.account.currentBalanceCents),
        style = tokens.moneyBodyStyle.copy(
          fontSize = 16.sp,
          fontWeight = FontWeight.SemiBold,
          color = cs.onSurface,
          fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        softWrap = false,
      )
    },
    row2Left = {
      Text(
        text = card.account.name,
        style = MaterialTheme.typography.bodySmall.copy(color = tokens.textSecondary),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    },
    daysRemaining = daysRemaining,
  )
}

@Composable
private fun TransactionTypeSegmentedControl(
  selectedType: TransactionType,
  canTransfer: Boolean,
  onSelectType: (TransactionType) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.chipShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier
      .fillMaxWidth()
      .height(48.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      val items = listOf(
        Triple(TransactionType.EXPENSE, R.string.type_expense, true),
        Triple(TransactionType.INCOME, R.string.type_income, true),
        Triple(TransactionType.TRANSFER, R.string.type_transfer, canTransfer),
      )
      items.forEach { (type, labelRes, enabled) ->
        val selected = selectedType == type
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .weight(1f)
            .height(40.dp)
            .clip(tokens.chipShape)
            .background(if (selected) cs.primaryContainer else Color.Transparent)
            .clickable(enabled = enabled) { onSelectType(type) }
            .testTag("type_segment_${type.name.lowercase()}"),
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
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun TransferAccountRow(
  fromName: String,
  toName: String,
  onTapFrom: () -> Unit,
  onTapTo: () -> Unit,
  onSwap: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Surface(
      shape = tokens.smallShape,
      color = cs.surfaceContainer,
      border = tokens.chipBorder(selected = false),
      modifier = Modifier
        .weight(1f)
        .height(44.dp)
        .minimumInteractiveComponentSize()
        .clip(tokens.smallShape)
        .clickable(onClick = onTapFrom)
        .testTag("transfer_from_chip"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = fromName,
          style = MaterialTheme.typography.labelMedium.copy(color = cs.onSurface),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Icon(
          imageVector = Icons.Outlined.KeyboardArrowDown,
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(16.dp),
        )
      }
    }

    Surface(
      shape = CircleShape,
      color = cs.primaryContainer,
      border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .size(40.dp)
        .clip(CircleShape)
        .clickable(onClick = onSwap)
        .testTag("transfer_swap_button"),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Outlined.SwapHoriz,
          contentDescription = stringResource(R.string.cd_swap_accounts),
          tint = cs.primary,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    Surface(
      shape = tokens.smallShape,
      color = cs.surfaceContainer,
      border = tokens.chipBorder(selected = false),
      modifier = Modifier
        .weight(1f)
        .height(44.dp)
        .minimumInteractiveComponentSize()
        .clip(tokens.smallShape)
        .clickable(onClick = onTapTo)
        .testTag("transfer_to_chip"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = toName,
          style = MaterialTheme.typography.labelMedium.copy(color = cs.onSurface),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Icon(
          imageVector = Icons.Outlined.KeyboardArrowDown,
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@Composable
private fun DateAndNoteChips(
  selectedDate: LocalDate,
  noteText: String,
  onTapDate: () -> Unit,
  onTapNote: () -> Unit,
  equalWidth: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val isToday = selectedDate == LocalDate.now()
  val dateLabel = if (isToday) {
    stringResource(R.string.chip_today)
  } else {
    selectedDate.format(shortDateFormatter)
  }
  val noteLabel = noteText.ifBlank { stringResource(R.string.chip_note) }

  Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(if (equalWidth) 8.dp else 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CompactContextChip(
      icon = Icons.Outlined.CalendarToday,
      iconDescription = stringResource(R.string.cd_pick_date),
      label = dateLabel,
      highlighted = !isToday,
      onClick = onTapDate,
      fillContainer = equalWidth,
      modifier = (if (equalWidth) Modifier.weight(1f) else Modifier)
        .testTag("date_chip"),
    )
    CompactContextChip(
      icon = Icons.Outlined.EditNote,
      iconDescription = stringResource(R.string.cd_edit_note),
      label = noteLabel,
      highlighted = noteText.isNotBlank(),
      onClick = onTapNote,
      fillContainer = equalWidth,
      modifier = (if (equalWidth) Modifier.weight(1f) else Modifier.widthIn(max = 104.dp))
        .testTag("note_chip"),
    )
  }
}

@Composable
private fun CompactContextChip(
  icon: ImageVector,
  iconDescription: String,
  label: String,
  highlighted: Boolean,
  showDropdownChevron: Boolean = false,
  fillContainer: Boolean = true,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.smallShape,
    color = if (highlighted) cs.surfaceContainerHigh else cs.surfaceContainer,
    border = when {
      showDropdownChevron -> BorderStroke(1.dp, cs.primary.copy(alpha = 0.65f))
      highlighted -> BorderStroke(1.dp, cs.primary.copy(alpha = 0.4f))
      else -> tokens.chipBorder(selected = false)
    },
    modifier = modifier
      .height(44.dp)
      .minimumInteractiveComponentSize()
      .clip(tokens.smallShape)
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = (if (fillContainer) Modifier.fillMaxSize() else Modifier.height(44.dp))
        .padding(horizontal = if (fillContainer) 9.dp else 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = iconDescription,
        tint = if (highlighted) cs.primary else tokens.textSecondary,
        modifier = Modifier.size(if (fillContainer) 15.dp else 14.dp),
      )
      Spacer(modifier = Modifier.width(if (fillContainer) 4.dp else 3.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(
          color = if (highlighted) cs.onSurface else tokens.textSecondary,
          fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = if (showDropdownChevron) Modifier.weight(1f, fill = false) else Modifier,
      )
      if (showDropdownChevron) {
        Spacer(modifier = Modifier.width(2.dp))
        Icon(
          imageVector = Icons.Outlined.KeyboardArrowDown,
          contentDescription = null,
          tint = cs.primary,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@Composable
private fun CalculatorNumpad(
  onDigit: (Char) -> Unit,
  onDecimal: () -> Unit,
  onBackspace: () -> Unit,
  onClear: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val gridLineColor = cs.primary.copy(alpha = if (tokens.isDark) 0.35f else 0.32f)

  val rows = listOf(
    listOf('7', '8', '9'),
    listOf('4', '5', '6'),
    listOf('1', '2', '3'),
  )
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 4.dp)
      .drawBehind {
        val thickness = 1.dp.toPx().roundToInt().coerceAtLeast(1).toFloat()
        val half = thickness / 2f
        val vx1 = (size.width / 3f - half).roundToInt().toFloat()
        val vx2 = (size.width * 2f / 3f - half).roundToInt().toFloat()
        val hLines = floatArrayOf(
          (size.height / 4f - half).roundToInt().toFloat(),
          (size.height * 2f / 4f - half).roundToInt().toFloat(),
          (size.height * 3f / 4f - half).roundToInt().toFloat(),
        )

        // Two continuous vertical hairlines spanning Row 1 top to Row 4 bottom
        drawRect(
          color = gridLineColor,
          topLeft = Offset(vx1, 0f),
          size = Size(thickness, size.height),
        )
        drawRect(
          color = gridLineColor,
          topLeft = Offset(vx2, 0f),
          size = Size(thickness, size.height),
        )

        // Three horizontal hairlines split around vertical dividers so alpha never doubles at intersections
        val seg1Width = vx1.coerceAtLeast(0f)
        val seg2Start = vx1 + thickness
        val seg2Width = (vx2 - seg2Start).coerceAtLeast(0f)
        val seg3Start = vx2 + thickness
        val seg3Width = (size.width - seg3Start).coerceAtLeast(0f)

        hLines.forEach { y ->
          if (seg1Width > 0f) {
            drawRect(color = gridLineColor, topLeft = Offset(0f, y), size = Size(seg1Width, thickness))
          }
          if (seg2Width > 0f) {
            drawRect(color = gridLineColor, topLeft = Offset(seg2Start, y), size = Size(seg2Width, thickness))
          }
          if (seg3Width > 0f) {
            drawRect(color = gridLineColor, topLeft = Offset(seg3Start, y), size = Size(seg3Width, thickness))
          }
        }
      }
      .testTag("calculator_numpad"),
  ) {
    rows.forEach { row ->
      Row(modifier = Modifier.fillMaxWidth()) {
        row.forEach { digit ->
          NumpadKey(
            label = digit.toString(),
            onClick = { onDigit(digit) },
            modifier = Modifier
              .weight(1f)
              .testTag("numpad_key_$digit"),
          )
        }
      }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
      NumpadKey(
        label = ".",
        onClick = onDecimal,
        modifier = Modifier
          .weight(1f)
          .testTag("numpad_key_decimal"),
      )
      NumpadKey(
        label = "0",
        onClick = { onDigit('0') },
        modifier = Modifier
          .weight(1f)
          .testTag("numpad_key_0"),
      )
      NumpadCell(
        onClick = onBackspace,
        onLongClick = onClear,
        modifier = Modifier
          .weight(1f)
          .testTag("numpad_key_backspace"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.Backspace,
          contentDescription = stringResource(R.string.cd_backspace),
          tint = cs.onBackground,
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}

@Composable
private fun NumpadKey(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  NumpadCell(
    onClick = onClick,
    modifier = modifier,
  ) {
    Text(
      text = label,
      style = tokens.moneyTitleStyle.copy(
        fontSize = 23.sp,
        fontWeight = FontWeight.Medium,
        color = cs.onBackground,
        fontFeatureSettings = "tnum",
      ),
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NumpadCell(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onLongClick: (() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val pressedBg by animateColorAsState(
    targetValue = if (isPressed) {
      cs.primary.copy(alpha = if (tokens.isDark) 0.14f else 0.10f)
    } else {
      Color.Transparent
    },
    animationSpec = tween(durationMillis = if (isPressed) 0 else 120),
    label = "numpad_cell_highlight",
  )

  val touchModifier = if (onLongClick != null) {
    Modifier.combinedClickable(
      interactionSource = interactionSource,
      indication = ripple(bounded = true, color = cs.primary),
      onClick = onClick,
      onLongClick = onLongClick,
    )
  } else {
    Modifier.clickable(
      interactionSource = interactionSource,
      indication = ripple(bounded = true, color = cs.primary),
      onClick = onClick,
    )
  }

  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .height(58.dp)
      .clipToBounds()
      .background(pressedBg)
      .then(touchModifier),
  ) {
    content()
  }
}

