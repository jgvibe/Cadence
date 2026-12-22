package com.example.ui.dmz

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val dmzRowDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)

@Composable
fun DmzScreen(
  state: BudgetUiState.Main,
  onPayAndLog: (itemId: String, amountCents: Long) -> Boolean,
  onPushBack: (itemId: String) -> Unit,
  onSaveEdit: (DmzItem) -> Unit,
  onDelete: (itemId: String) -> Unit,
  onSelectSubTab: (DmzSubTab) -> Unit = {},
  onAddTally: (Long) -> Unit = {},
  onUndoTally: () -> Unit = {},
  onOpenRecurringWizard: () -> Unit = {},
  onRefreshDmz: () -> Unit = {},
  onSheetOpenChange: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val haptics = LocalHapticFeedback.current
  val today = remember(state.data.dmzItems, state.dmzSyncNonce) { LocalDate.now() }

  var payingItem by remember { mutableStateOf<DmzItem?>(null) }
  var editingItem by remember { mutableStateOf<DmzItem?>(null) }
  var deletingItem by remember { mutableStateOf<DmzItem?>(null) }
  var showCustomTallyDialog by remember { mutableStateOf(false) }

  // Brief feedback state for Refresh / Re-sync (fires even on no-op/unchanged sync)
  var lastHandledSyncNonce by remember { mutableLongStateOf(state.dmzSyncNonce) }
  var showSyncedPill by remember { mutableStateOf(false) }
  val refreshIconRotation = remember { Animatable(0f) }
  val refreshIconScale = remember { Animatable(1f) }

  LaunchedEffect(state.dmzSyncNonce) {
    if (state.dmzSyncNonce > lastHandledSyncNonce) {
      lastHandledSyncNonce = state.dmzSyncNonce
      showSyncedPill = true
      val targetRotation = refreshIconRotation.value + 360f
      val spinJob = launch {
        refreshIconRotation.animateTo(
          targetValue = targetRotation,
          animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        )
      }
      val pulseJob = launch {
        refreshIconScale.animateTo(
          targetValue = 1.18f,
          animationSpec = tween(durationMillis = 140),
        )
        refreshIconScale.animateTo(
          targetValue = 1f,
          animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
          ),
        )
      }
      spinJob.join()
      pulseJob.join()
      delay(1300L)
      showSyncedPill = false
    }
  }

  val anySheetOpen = payingItem != null ||
    editingItem != null ||
    deletingItem != null ||
    showCustomTallyDialog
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
      // Screen title + compact Refresh + direct "+ Add" button (Bills view) + compact Bills | Tallies toggle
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
          Surface(
            shape = tokens.chipShape,
            color = if (showSyncedPill) tokens.statusGreenBg else tokens.cardColor,
            border = if (showSyncedPill) {
              BorderStroke(1.dp, tokens.statusGreen.copy(alpha = 0.65f))
            } else {
              tokens.cardBorder()
            },
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(tokens.chipShape)
              .clickable(enabled = !state.isDmzRefreshing) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onRefreshDmz()
              }
              .testTag("dmz_refresh_button"),
          ) {
            Box(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = stringResource(R.string.dmz_refresh_cd),
                tint = if (showSyncedPill) tokens.statusGreen else tokens.textSecondary,
                modifier = Modifier
                  .size(17.dp)
                  .graphicsLayer {
                    rotationZ = refreshIconRotation.value
                    scaleX = refreshIconScale.value
                    scaleY = refreshIconScale.value
                  },
              )
            }
          }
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
          modifier = Modifier.weight(1f),
        )
      } else {
        LazyColumn(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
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

      // Compact Total BNPL Remaining summary line
      item(key = "dmz_bnpl_remaining_line") {
        Surface(
          shape = tokens.smallShape,
          color = cs.surfaceContainer,
          border = tokens.cardBorder(),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("dmz_bnpl_remaining_row"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.dmz_total_bnpl_remaining),
              style = MaterialTheme.typography.labelLarge.copy(
                color = tokens.textSecondary,
                fontWeight = FontWeight.Medium,
              ),
            )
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
          DmzItemCard(
            item = item,
            today = today,
            account = accountsById[item.accountId],
            category = item.categoryId?.let { categoriesById[it] },
            allCategories = state.data.categories,
            onPayClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              payingItem = item
            },
            onPushBackClick = {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onPushBack(item.id)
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

    // Brief non-shifting "Synced" indicator pill below header on refresh completion
    AnimatedVisibility(
      visible = showSyncedPill,
      enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.92f, animationSpec = tween(150)),
      exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.94f, animationSpec = tween(220)),
      modifier = Modifier
        .align(Alignment.TopCenter)
        .widthIn(max = 560.dp)
        .fillMaxWidth()
        .padding(top = 56.dp, end = 16.dp),
    ) {
      Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterEnd,
      ) {
        Surface(
          shape = tokens.chipShape,
          color = tokens.statusGreenBg,
          border = BorderStroke(1.dp, tokens.statusGreen.copy(alpha = 0.65f)),
          shadowElevation = 2.dp,
          modifier = Modifier.testTag("dmz_synced_indicator"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Check,
              contentDescription = null,
              tint = tokens.statusGreenOnBg,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = stringResource(R.string.dmz_synced_indicator),
              style = MaterialTheme.typography.labelSmall.copy(
                color = tokens.statusGreenOnBg,
                fontWeight = FontWeight.SemiBold,
              ),
              maxLines = 1,
            )
          }
        }
      }
    }
  }

  payingItem?.let { item ->
    val accountName = accountsById[item.accountId]?.name ?: "Account"
    val catLabel = formatParentChildCategory(
      category = item.categoryId?.let { categoriesById[it] },
      allCategories = state.data.categories,
    )
    DmzPayAndLogSheet(
      item = item,
      accountName = accountName,
      categoryLabel = catLabel,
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
      onSave = { updated ->
        onSaveEdit(updated)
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
  onPayClick: () -> Unit,
  onPushBackClick: () -> Unit,
  onEditClick: () -> Unit,
  onDeleteClick: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val isOverdue = item.isOverdue(today)
  val isDueToday = item.nextDueDate == today
  val showInterestBadge = DmzEngine.formatInterestBadge(item.hasInterest) != null

  val cardBorder = when {
    isOverdue -> BorderStroke(1.4.dp, tokens.statusRed)
    item.hasInterest -> BorderStroke(1.2.dp, tokens.statusAmber.copy(alpha = 0.8f))
    else -> tokens.cardBorder()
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
      // Top badge strip: Provider badge + LATE / DUE TODAY + Interest flame pill
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        // Provider badge/icon
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = cs.surfaceContainerHigh,
          border = BorderStroke(0.8.dp, cs.outline),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = providerIcon(item.provider, item.isBnpl),
              contentDescription = null,
              tint = cs.primary,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = if (item.isBnpl) "${item.provider} BNPL" else item.provider,
              style = MaterialTheme.typography.labelSmall.copy(
                color = cs.onSurface,
                fontWeight = FontWeight.SemiBold,
              ),
              maxLines = 1,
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

      // Main details row: Title + Remaining Count pill + date/meta on left, Due Amount + Rolled tag on right
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = item.name,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = cs.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            if (item.isBnpl && item.remainingCount != null) {
              Spacer(modifier = Modifier.width(10.dp))
              DmzRemainingCountPill(
                remainingCount = item.remainingCount,
                modifier = Modifier.testTag("dmz_remaining_count_badge_${item.id}"),
              )
            }
          }
          val dateFormatted = item.nextDueDate.format(dmzRowDateFormatter)
          val cadenceLabel = DmzEngine.formatCadenceLabel(item.intervalCount, item.intervalUnit)
          Text(
            text = "$dateFormatted · $cadenceLabel",
            style = MaterialTheme.typography.bodySmall.copy(
              color = if (isOverdue) tokens.statusRed else tokens.textSecondary,
              fontWeight = if (isOverdue) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val accountLabel = account?.name ?: "Account"
          val catLabel = formatParentChildCategory(category, allCategories)
          Text(
            text = "$accountLabel · $catLabel",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
          horizontalAlignment = Alignment.End,
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = CurrencyFormatter.formatCad(item.currentDueAmountCents),
            style = tokens.moneyTitleStyle.copy(
              fontSize = 20.sp,
              fontWeight = FontWeight.Bold,
              color = if (isOverdue) tokens.statusRed else cs.onSurface,
              fontFeatureSettings = "tnum",
            ),
            modifier = Modifier.testTag("dmz_item_amount_${item.id}"),
          )
          if (item.stackedCount > 1) {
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
        }
      }

      HorizontalDivider(color = tokens.dividerColor)

      // 4 Card Controls: PAY & LOG, PUSH BACK, EDIT, DELETE
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Button(
          onClick = onPayClick,
          shape = tokens.smallShape,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .weight(1.1f)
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

        OutlinedButton(
          onClick = onPushBackClick,
          shape = tokens.smallShape,
          border = BorderStroke(1.dp, cs.outline),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("dmz_push_back_button_${item.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.FastForward,
            contentDescription = null,
            tint = tokens.textSecondary,
            modifier = Modifier.size(15.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.dmz_action_push_back),
            style = MaterialTheme.typography.labelMedium.copy(
              color = cs.onSurface,
              fontWeight = FontWeight.SemiBold,
            ),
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
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
    )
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
