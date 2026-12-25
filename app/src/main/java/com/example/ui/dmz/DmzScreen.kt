package com.example.ui.dmz

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.DmzEngine
import com.example.domain.DmzItemScheduleProjection
import com.example.model.Account
import com.example.model.Category
import com.example.model.DmzItem
import com.example.model.DmzSubTab
import com.example.ui.BudgetUiState
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dmzRowDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)
private val dmzMonthYearFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

@Composable
fun DmzScreen(
  state: BudgetUiState.Main,
  onPayAndLog: (itemId: String, amountCents: Long) -> Boolean,
  onSaveEdit: (DmzItem, Long?) -> Unit,
  onDelete: (itemId: String) -> Unit,
  onSelectSubTab: (DmzSubTab) -> Unit = {},
  onAddTally: (Long) -> Unit = {},
  onUndoTally: () -> Unit = {},
  onDeleteTallyEntry: (String) -> Unit = {},
  onOpenRecurringWizard: () -> Unit = {},
  onConsumeOpenTallyCustomRequest: () -> Unit = {},
  onConsumeOpenTallyHistoryRequest: () -> Unit = {},
  onSheetOpenChange: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val haptics = LocalHapticFeedback.current
  val today = remember(state.data.dmzItems) { LocalDate.now() }

  var payingItem by remember { mutableStateOf<DmzItem?>(null) }
  var editingItem by remember { mutableStateOf<DmzItem?>(null) }
  var deletingItem by remember { mutableStateOf<DmzItem?>(null) }
  var showCustomTallyDialog by remember { mutableStateOf(false) }
  var historySheetYearMonth by remember { mutableStateOf<String?>(null) }
  var isBnplBreakdownExpanded by remember { mutableStateOf(false) }
  var expandedScheduleIds by remember { mutableStateOf(setOf<String>()) }

  val anySheetOpen = payingItem != null ||
    editingItem != null ||
    deletingItem != null ||
    showCustomTallyDialog ||
    historySheetYearMonth != null
  LaunchedEffect(state.openTallyCustomRequestId) {
    if (state.openTallyCustomRequestId > 0L) {
      showCustomTallyDialog = true
      onConsumeOpenTallyCustomRequest()
    }
  }
  LaunchedEffect(state.openTallyHistoryRequestId) {
    if (state.openTallyHistoryRequestId > 0L) {
      historySheetYearMonth = state.tallySnapshot.currentYearMonthKey
      onConsumeOpenTallyHistoryRequest()
    }
  }
  LaunchedEffect(state.dmzSubTab) {
    if (state.dmzSubTab != DmzSubTab.TALLIES) {
      historySheetYearMonth = null
    }
  }
  LaunchedEffect(anySheetOpen) {
    onSheetOpenChange(anySheetOpen)
  }
  DisposableEffect(Unit) {
    onDispose { onSheetOpenChange(false) }
  }

  val accountsById = remember(state.data.accounts) { state.data.accounts.associateBy { it.id } }
  val categoriesById = remember(state.data.categories) { state.data.categories.associateBy { it.id } }

  val hasOverdue = remember(state.dmzSortedItems, today) {
    state.dmzSortedItems.any { it.isOverdue(today) }
  }
  val heroGlowColor = if (state.dmzSubTab == DmzSubTab.BILLS && hasOverdue) {
    tokens.statusRed.copy(alpha = if (tokens.isDark) 0.12f else 0.08f)
  } else {
    cs.primary.copy(alpha = if (tokens.isDark) 0.09f else 0.06f)
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .drawBehind {
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(heroGlowColor, Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.18f),
            radius = size.width * 0.85f,
          ),
          radius = size.width * 0.85f,
          center = Offset(size.width * 0.5f, size.height * 0.18f),
        )
      }
      .testTag("dmz_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 560.dp),
    ) {
      // Screen title + direct "+ Add" button (Bills view) + compact Bills | Tallies toggle
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(start = 18.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.dmz_title),
          style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
          color = cs.onBackground,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (state.dmzSubTab == DmzSubTab.BILLS) {
            Surface(
              shape = tokens.chipShape,
              color = cs.primaryContainer,
              border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f)),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(tokens.chipShape)
                .clickable {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  onOpenRecurringWizard()
                }
                .testTag("dmz_add_recurring_button"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Add,
                  contentDescription = stringResource(R.string.cd_open_recurring_wizard),
                  tint = cs.primary,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = stringResource(R.string.dmz_add_button),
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
          DmzSubTabToggle(
            selectedTab = state.dmzSubTab,
            onSelectTab = onSelectSubTab,
          )
        }
      }

      if (state.dmzSubTab == DmzSubTab.TALLIES) {
        TalliesContent(
          snapshot = state.tallySnapshot,
          onAddAmount = onAddTally,
          onUndoLast = onUndoTally,
          onOpenCustomDialog = { showCustomTallyDialog = true },
          onOpenActiveHistory = { historySheetYearMonth = state.tallySnapshot.currentYearMonthKey },
          onOpenPastMonthHistory = { yearMonthKey -> historySheetYearMonth = yearMonthKey },
          modifier = Modifier.weight(1f),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .testTag("dmz_bills_list"),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          // Giant solo DUE THIS MONTH Hero (strictly no secondary totals in hero)
      item(key = "dmz_hero") {
        Surface(
          shape = tokens.cardShape,
          color = tokens.cardColor,
          border = if (hasOverdue) {
            BorderStroke(1.dp, tokens.statusRed.copy(alpha = 0.45f))
          } else {
            tokens.cardBorder()
          },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("dmz_hero_card"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = stringResource(R.string.dmz_due_this_month),
              style = MaterialTheme.typography.labelMedium.copy(
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.textSecondary,
              ),
            )
            val heroFormatted = CurrencyFormatter.formatCad(state.dmzDueThisMonthCents)
            val heroFontSize = when {
              heroFormatted.length <= 9 -> 46.sp
              heroFormatted.length <= 12 -> 38.sp
              else -> 30.sp
            }
            Text(
              text = heroFormatted,
              style = tokens.moneyDisplayStyle.copy(
                fontSize = heroFontSize,
                lineHeight = heroFontSize * 1.12f,
                letterSpacing = (-1).sp,
                color = cs.onSurface,
                fontFeatureSettings = "tnum",
              ),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
              modifier = Modifier.testTag("dmz_due_this_month_total"),
            )
          }
        }
      }

      // Compact Total BNPL Remaining summary bar with horizon sub-label & tappable monthly breakdown
      item(key = "dmz_bnpl_remaining_line") {
        val horizon = state.dmzBnplHorizon
        val canExpand = horizon.monthlyBreakdown.isNotEmpty()
        val breakdownOpen = isBnplBreakdownExpanded && canExpand
        val chevronRotation by animateFloatAsState(
          targetValue = if (breakdownOpen) 180f else 0f,
          animationSpec = tween(180),
          label = "bnpl_breakdown_chevron",
        )
        Surface(
          shape = tokens.smallShape,
          color = cs.surfaceContainer,
          border = tokens.cardBorder(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(tokens.smallShape)
                .clickable(enabled = canExpand) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  isBnplBreakdownExpanded = !isBnplBreakdownExpanded
                }
                .padding(horizontal = 14.dp, vertical = 11.dp)
                .testTag("dmz_bnpl_remaining_row"),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = stringResource(R.string.dmz_total_bnpl_remaining),
                  style = MaterialTheme.typography.labelLarge.copy(
                    color = tokens.textSecondary,
                    fontWeight = FontWeight.Medium,
                  ),
                )
                val clearedYm = horizon.clearedYearMonth
                if (horizon.activePlanCount > 0 && clearedYm != null) {
                  val clearedLabel = clearedYm.format(dmzMonthYearFormatter)
                  val horizonText = if (horizon.activePlanCount == 1) {
                    stringResource(R.string.dmz_bnpl_horizon_singular_format, clearedLabel)
                  } else {
                    stringResource(R.string.dmz_bnpl_horizon_plural_format, clearedLabel, horizon.activePlanCount)
                  }
                  Text(
                    text = horizonText,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("dmz_bnpl_horizon_label"),
                  )
                }
              }
              Spacer(modifier = Modifier.width(8.dp))
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = CurrencyFormatter.formatCad(state.dmzTotalBnplRemainingCents),
                  style = tokens.moneyBodyStyle.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    fontFeatureSettings = "tnum",
                  ),
                  modifier = Modifier.testTag("dmz_total_bnpl_remaining_value"),
                )
                if (canExpand) {
                  Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_dmz_toggle_bnpl_breakdown),
                    tint = tokens.textSecondary,
                    modifier = Modifier
                      .size(18.dp)
                      .graphicsLayer { rotationZ = chevronRotation },
                  )
                }
              }
            }

            AnimatedVisibility(
              visible = breakdownOpen,
              enter = expandVertically(tween(180)) + fadeIn(tween(150)),
              exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("dmz_bnpl_breakdown_drawer"),
              ) {
                HorizontalDivider(
                  color = tokens.dividerColor,
                  modifier = Modifier.padding(horizontal = 14.dp),
                )
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = stringResource(R.string.dmz_bnpl_breakdown_title),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textTertiary,
                    modifier = Modifier.testTag("dmz_bnpl_breakdown_title"),
                  )
                  horizon.monthlyBreakdown.forEach { monthRow ->
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dmz_bnpl_breakdown_row_${monthRow.yearMonth}"),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        Text(
                          text = monthRow.yearMonth.format(dmzMonthYearFormatter),
                          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                          color = tokens.textSecondary,
                        )
                        Text(
                          text = if (monthRow.installmentCount == 1) {
                            stringResource(R.string.dmz_bnpl_breakdown_payment_singular)
                          } else {
                            stringResource(R.string.dmz_bnpl_breakdown_payments_format, monthRow.installmentCount)
                          },
                          style = MaterialTheme.typography.labelSmall,
                          color = tokens.textTertiary,
                        )
                      }
                      Text(
                        text = CurrencyFormatter.formatCad(monthRow.totalCents),
                        style = tokens.moneyBodyStyle.copy(
                          fontSize = 13.sp,
                          fontWeight = FontWeight.SemiBold,
                          color = cs.onSurface,
                        ),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Empty state or Chronological list
      if (state.dmzSortedItems.isEmpty()) {
        item(key = "dmz_empty") {
          Surface(
            shape = tokens.cardShape,
            color = tokens.cardColor,
            border = tokens.cardBorder(),
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 8.dp)
              .testTag("dmz_empty_state"),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Box(
                modifier = Modifier
                  .size(48.dp)
                  .clip(tokens.smallShape)
                  .background(cs.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Outlined.EventRepeat,
                  contentDescription = null,
                  tint = cs.primary,
                  modifier = Modifier.size(24.dp),
                )
              }
              Text(
                text = stringResource(R.string.dmz_empty_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurface,
              )
              Text(
                text = stringResource(R.string.dmz_empty_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      } else {
        items(state.dmzSortedItems, key = { it.id }) { item ->
          val isExpanded = item.id in expandedScheduleIds
          DmzItemCard(
            item = item,
            today = today,
            account = accountsById[item.accountId],
            category = item.categoryId?.let { categoriesById[it] },
            allCategories = state.data.categories,
            isExpanded = isExpanded,
            onToggleExpand = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              expandedScheduleIds = if (isExpanded) {
                expandedScheduleIds - item.id
              } else {
                expandedScheduleIds + item.id
              }
            },
            onPayClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              payingItem = item
            },
            onEditClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              editingItem = item
            },
            onDeleteClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              deletingItem = item
            },
          )
        }
      }
        }
      }
    }
  }

  payingItem?.let { item ->
    DmzPayAndLogSheet(
      item = item,
      onConfirmPay = { amountCents ->
        val closed = onPayAndLog(item.id, amountCents)
        if (closed) {
          payingItem = null
        }
      },
      onDismiss = { payingItem = null },
    )
  }

  editingItem?.let { item ->
    DmzEditItemSheet(
      item = item,
      accounts = state.data.accounts,
      allCategories = state.data.categories,
      onSave = { updated, cashCents ->
        onSaveEdit(updated, cashCents)
        editingItem = null
      },
      onDismiss = { editingItem = null },
    )
  }

  deletingItem?.let { item ->
    DmzDeleteConfirmDialog(
      itemName = item.name,
      onConfirmDelete = {
        onDelete(item.id)
        deletingItem = null
      },
      onDismiss = { deletingItem = null },
    )
  }

  if (showCustomTallyDialog) {
    TallyCustomAmountDialog(
      onConfirmAmount = { amountCents ->
        onAddTally(amountCents)
        showCustomTallyDialog = false
      },
      onDismiss = { showCustomTallyDialog = false },
    )
  }

  historySheetYearMonth?.let { targetYm ->
    val snapshot = state.tallySnapshot
    val isActiveMonth = targetYm == snapshot.currentYearMonthKey
    val pastSummary = if (isActiveMonth) null else snapshot.pastMonths.firstOrNull { it.yearMonth == targetYm }
    if (isActiveMonth || pastSummary != null) {
      TallyHistorySheet(
        monthLabel = if (isActiveMonth) snapshot.currentMonthLabel else pastSummary!!.monthLabel,
        totalCents = if (isActiveMonth) snapshot.currentMonthTotalCents else pastSummary!!.totalCents,
        entries = if (isActiveMonth) snapshot.currentMonthEntries else pastSummary!!.entries,
        isActiveMonth = isActiveMonth,
        onDeleteEntry = onDeleteTallyEntry,
        onDismiss = { historySheetYearMonth = null },
      )
    } else {
      historySheetYearMonth = null
    }
  }
}

@Composable
private fun DmzSubTabToggle(
  selectedTab: DmzSubTab,
  onSelectTab: (DmzSubTab) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.chipShape,
    color = tokens.cardColor,
    border = tokens.cardBorder(),
    modifier = Modifier.testTag("dmz_sub_tab_toggle"),
  ) {
    Row(
      modifier = Modifier.padding(3.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val tabs = listOf(
        DmzSubTab.BILLS to stringResource(R.string.dmz_tab_bills),
        DmzSubTab.TALLIES to stringResource(R.string.dmz_tab_tallies),
      )
      tabs.forEach { (tab, label) ->
        val selected = tab == selectedTab
        Surface(
          shape = tokens.chipShape,
          color = if (selected) cs.primaryContainer else Color.Transparent,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(tokens.chipShape)
            .clickable { onSelectTab(tab) }
            .testTag("dmz_tab_${tab.name.lowercase()}"),
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
              color = if (selected) cs.primary else tokens.textSecondary,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DmzItemCard(
  item: DmzItem,
  today: LocalDate,
  account: Account?,
  category: Category?,
  allCategories: List<Category>,
  isExpanded: Boolean,
  onToggleExpand: () -> Unit,
  onPayClick: () -> Unit,
  onEditClick: () -> Unit,
  onDeleteClick: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val isOverdue = item.isOverdue(today)
  val isDueToday = item.nextDueDate == today
  val remainingBalanceCents = DmzEngine.cardRemainingBalanceCents(item)
  val showInterestBadge = DmzEngine.formatInterestBadge(item.hasInterest) != null
  val scheduleChevronRotation by animateFloatAsState(
    targetValue = if (isExpanded) 180f else 0f,
    animationSpec = tween(180),
    label = "dmz_card_schedule_chevron",
  )

  val cardBorder = when {
    isOverdue -> BorderStroke(2.25.dp, tokens.statusRed)
    item.hasInterest -> BorderStroke(2.25.dp, tokens.statusAmber.copy(alpha = 0.8f))
    item.isBnpl -> BorderStroke(2.25.dp, tokens.dmzBnplBorder)
    else -> BorderStroke(2.25.dp, tokens.dmzBillBorder)
  }

  Surface(
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = cardBorder,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("dmz_item_card_${item.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Top badge strip: Provider pill + BNPL remaining cluster + LATE / DUE TODAY + Interest flame pill
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
      ) {
        DmzProviderPill(
          provider = item.provider,
          isBnpl = item.isBnpl,
          modifier = Modifier.testTag("dmz_provider_badge_${item.id}"),
        )

        if (item.isBnpl && item.remainingCount != null) {
          if (remainingBalanceCents != null) {
            DmzRemainingClusterPill(
              remainingCount = item.remainingCount,
              remainingTotalCents = remainingBalanceCents,
              modifier = Modifier.testTag("dmz_remaining_count_badge_${item.id}"),
              remainingModifier = Modifier.testTag("dmz_item_remaining_${item.id}"),
            )
          } else {
            DmzRemainingCountPill(
              remainingCount = item.remainingCount,
              modifier = Modifier.testTag("dmz_remaining_count_badge_${item.id}"),
            )
          }
        }

        if (isOverdue) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = tokens.statusRed,
            modifier = Modifier.testTag("dmz_late_badge_${item.id}"),
          ) {
            Text(
              text = stringResource(R.string.dmz_badge_late),
              style = MaterialTheme.typography.labelSmall.copy(
                color = cs.onError,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
              ),
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        } else if (isDueToday) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = tokens.statusAmberBg,
            border = BorderStroke(1.dp, tokens.statusAmber.copy(alpha = 0.6f)),
          ) {
            Text(
              text = stringResource(R.string.dmz_badge_due_today),
              style = MaterialTheme.typography.labelSmall.copy(
                color = tokens.statusAmberOnBg,
                fontWeight = FontWeight.Bold,
              ),
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }

        if (showInterestBadge) {
          DmzInterestPill(modifier = Modifier.testTag("dmz_interest_badge_${item.id}"))
        }
      }

      Text(
        text = item.name,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = cs.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
      )

      val dateFormatted = item.nextDueDate.format(dmzRowDateFormatter)
      val cadenceLabel = DmzEngine.formatCadenceLabel(item.intervalCount, item.intervalUnit)
      Surface(
        shape = tokens.smallShape,
        color = cs.surfaceContainer,
        border = BorderStroke(0.8.dp, cs.outline),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("dmz_next_payment_strip_${item.id}"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .width(3.dp)
              .height(32.dp)
              .clip(RoundedCornerShape(2.dp))
              .background(cs.primary),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = stringResource(R.string.dmz_card_next_payment_label),
              style = MaterialTheme.typography.labelSmall.copy(
                color = cs.primary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
              ),
              maxLines = 1,
            )
            Text(
              text = "$dateFormatted · $cadenceLabel",
              style = MaterialTheme.typography.bodySmall.copy(
                color = if (isOverdue) tokens.statusRed else tokens.textSecondary,
                fontWeight = if (isOverdue) FontWeight.SemiBold else FontWeight.Normal,
              ),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = CurrencyFormatter.formatCad(item.currentDueAmountCents),
            style = tokens.moneyTitleStyle.copy(
              fontSize = 20.sp,
              fontWeight = FontWeight.Bold,
              color = if (isOverdue) tokens.statusRed else cs.onSurface,
              fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.End,
            modifier = Modifier.testTag("dmz_item_amount_${item.id}"),
          )
          if (item.stackedCount > 1) {
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = tokens.statusAmberBg,
              border = BorderStroke(0.8.dp, tokens.statusAmber.copy(alpha = 0.6f)),
              modifier = Modifier.testTag("dmz_stacked_tag_${item.id}"),
            ) {
              Text(
                text = stringResource(R.string.dmz_stacked_rolled_format, item.stackedCount),
                style = MaterialTheme.typography.labelSmall.copy(
                  color = tokens.statusAmberOnBg,
                  fontWeight = FontWeight.Bold,
                  fontSize = 10.sp,
                ),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
          IconButton(
            onClick = onToggleExpand,
            modifier = Modifier.testTag("dmz_schedule_toggle_${item.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.KeyboardArrowDown,
              contentDescription = stringResource(
                if (isExpanded) R.string.cd_dmz_collapse_schedule else R.string.cd_dmz_expand_schedule,
              ),
              tint = if (isExpanded) cs.primary else tokens.textSecondary,
              modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = scheduleChevronRotation },
            )
          }
        }
      }

      val accountLabel = account?.name ?: "Account"
      val catLabel = formatParentChildCategory(category, allCategories)
      Text(
        text = "$accountLabel · $catLabel",
        style = MaterialTheme.typography.labelSmall,
        color = tokens.textTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
      )

      AnimatedVisibility(
        visible = isExpanded,
        enter = expandVertically(tween(180)) + fadeIn(tween(150)),
        exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
      ) {
        val projection = remember(item) { DmzEngine.projectItemSchedule(item, maxEntries = 12) }
        DmzInlineScheduleDrawer(
          item = item,
          projection = projection,
          modifier = Modifier.testTag("dmz_schedule_drawer_${item.id}"),
        )
      }

      HorizontalDivider(color = tokens.dividerColor)

      // 3 Card Controls: PAY & LOG, EDIT, DELETE
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onPayClick,
          shape = tokens.smallShape,
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("dmz_pay_button_${item.id}"),
        ) {
          Text(
            text = stringResource(R.string.dmz_action_pay_log),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            softWrap = false,
          )
        }

        IconButton(
          onClick = onEditClick,
          modifier = Modifier.testTag("dmz_edit_button_${item.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = stringResource(R.string.dmz_action_edit),
            tint = tokens.textSecondary,
            modifier = Modifier.size(20.dp),
          )
        }

        IconButton(
          onClick = onDeleteClick,
          modifier = Modifier.testTag("dmz_delete_button_${item.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.dmz_action_delete),
            tint = tokens.statusRed,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun DmzInlineScheduleDrawer(
  item: DmzItem,
  projection: DmzItemScheduleProjection,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Surface(
    shape = tokens.smallShape,
    color = cs.surfaceContainer,
    border = tokens.cardBorder(),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      projection.entries.forEach { entry ->
        val isFinalBnpl = item.isBnpl &&
          projection.totalRemainingEntries != null &&
          entry.index == projection.totalRemainingEntries
        val dateText = entry.date.format(dmzRowDateFormatter)
        val rowLabel = when {
          item.isBnpl && entry.index == 1 && item.stackedCount > 1 ->
            "#${entry.index} (${item.stackedCount}x) · $dateText"
          item.isBnpl ->
            "#${entry.index} · $dateText"
          entry.index == 1 && item.stackedCount > 1 ->
            "$dateText (${item.stackedCount}x)"
          else ->
            dateText
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = rowLabel,
            style = MaterialTheme.typography.bodySmall.copy(
              fontWeight = if (isFinalBnpl) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (isFinalBnpl) cs.onSurface else tokens.textSecondary,
          )
          Text(
            text = CurrencyFormatter.formatCad(entry.amountCents),
            style = tokens.moneyBodyStyle.copy(
              fontSize = 13.sp,
              fontWeight = if (isFinalBnpl) FontWeight.SemiBold else FontWeight.Medium,
              color = if (isFinalBnpl) cs.primary else cs.onSurface,
            ),
          )
        }
      }

      val totalRem = projection.totalRemainingEntries
      if (item.isBnpl && totalRem != null && totalRem > projection.entries.size) {
        val hiddenCount = totalRem - projection.entries.size
        Text(
          text = stringResource(
            if (hiddenCount == 1) R.string.dmz_schedule_more_payment_singular else R.string.dmz_schedule_more_payments_format,
            hiddenCount,
          ),
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textTertiary,
        )
      }

      HorizontalDivider(
        color = tokens.dividerColor.copy(alpha = 0.6f),
        modifier = Modifier.padding(top = 2.dp),
      )

      if (item.isBnpl && projection.payoffDate != null) {
        Text(
          text = stringResource(
            R.string.dmz_schedule_paid_off_format,
            projection.payoffDate.format(dmzMonthYearFormatter),
          ),
          style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            color = cs.primary,
          ),
          modifier = Modifier.testTag("dmz_schedule_footer_${item.id}"),
        )
      } else {
        val ongoingCadence = DmzEngine.formatOngoingCadenceLabel(item.intervalCount, item.intervalUnit)
        Text(
          text = stringResource(R.string.wizard_bill_ongoing_footer, ongoingCadence),
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textTertiary,
          modifier = Modifier.testTag("dmz_schedule_footer_${item.id}"),
        )
      }
    }
  }
}

@Composable
internal fun DmzInterestPill(
  modifier: Modifier = Modifier,
) {
  val tokens = CadenceTheme.tokens
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = tokens.statusAmberBg,
    border = BorderStroke(1.dp, tokens.statusAmber),
    modifier = modifier,
  ) {
    Text(
      text = DmzEngine.INTEREST_BADGE_LABEL,
      style = MaterialTheme.typography.labelSmall.copy(
        color = tokens.statusAmberOnBg,
        fontWeight = FontWeight.ExtraBold,
      ),
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
internal fun DmzRemainingCountPill(
  remainingCount: Int,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = cs.primaryContainer,
    border = BorderStroke(0.8.dp, cs.primary.copy(alpha = 0.45f)),
    modifier = modifier,
  ) {
    Text(
      text = stringResource(R.string.dmz_remaining_count_pill, remainingCount),
      style = MaterialTheme.typography.labelSmall.copy(
        color = cs.primary,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
      ),
      maxLines = 1,
      softWrap = false,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun DmzRemainingClusterPill(
  remainingCount: Int,
  remainingTotalCents: Long,
  modifier: Modifier = Modifier,
  remainingModifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = cs.primaryContainer,
    border = BorderStroke(0.8.dp, cs.primary.copy(alpha = 0.45f)),
    modifier = modifier,
  ) {
    Text(
      text = stringResource(
        R.string.dmz_card_remaining_cluster_format,
        remainingCount,
        CurrencyFormatter.formatCad(remainingTotalCents),
      ),
      style = MaterialTheme.typography.labelSmall.copy(
        color = cs.primary,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
      ),
      maxLines = 1,
      softWrap = false,
      modifier = remainingModifier.padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun DmzProviderPill(
  provider: String,
  isBnpl: Boolean,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = cs.surfaceContainerHigh,
    border = BorderStroke(0.8.dp, cs.outline),
    modifier = modifier,
  ) {
    if (isBnpl) {
      Text(
        text = provider,
        style = MaterialTheme.typography.labelSmall.copy(
          color = cs.onSurface,
          fontWeight = FontWeight.SemiBold,
        ),
        maxLines = 1,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      )
    } else {
      Row(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(
          imageVector = providerIcon(provider, isBnpl = false),
          contentDescription = null,
          tint = cs.primary,
          modifier = Modifier.size(13.dp),
        )
        Text(
          text = provider,
          style = MaterialTheme.typography.labelSmall.copy(
            color = cs.onSurface,
            fontWeight = FontWeight.SemiBold,
          ),
          maxLines = 1,
        )
      }
    }
  }
}

private fun providerIcon(provider: String, isBnpl: Boolean): ImageVector =
  when (provider.trim().lowercase(Locale.ROOT)) {
    "amazon" -> Icons.Outlined.ShoppingBag
    "affirm", "klarna" -> Icons.Outlined.CreditCard
    "paypal" -> Icons.Outlined.AccountBalanceWallet
    "bill" -> Icons.Outlined.ReceiptLong
    else -> if (isBnpl) Icons.Outlined.CreditCard else Icons.Outlined.EventRepeat
  }
