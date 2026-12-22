package com.example.ui.dmz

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.TallyEngine
import com.example.domain.TallySnapshot
import com.example.model.TallyEntry
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter

@Composable
fun TalliesContent(
  snapshot: TallySnapshot,
  onAddAmount: (Long) -> Unit,
  onUndoLast: () -> Unit,
  onOpenCustomDialog: () -> Unit,
  onOpenActiveHistory: () -> Unit = {},
  onOpenPastMonthHistory: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val haptics = LocalHapticFeedback.current

  LazyColumn(
    modifier = modifier
      .fillMaxSize()
      .testTag("tallies_screen"),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Hero card: current month label + subtle USD indicator + running sum
    item(key = "tallies_hero") {
      Surface(
        shape = tokens.cardShape,
        color = tokens.cardColor,
        border = tokens.cardBorder(),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("tallies_hero_card"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 26.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = snapshot.currentMonthLabel,
              style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp,
                color = tokens.textSecondary,
              ),
              modifier = Modifier.testTag("tallies_current_month_label"),
            )
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = cs.surfaceContainerHigh,
              border = BorderStroke(0.8.dp, cs.outline),
              modifier = Modifier.testTag("tallies_usd_indicator"),
            ) {
              Text(
                text = stringResource(R.string.tallies_currency_usd),
                style = MaterialTheme.typography.labelSmall.copy(
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 0.8.sp,
                  color = tokens.textTertiary,
                ),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }

          val heroFormatted = CurrencyFormatter.formatCad(snapshot.currentMonthTotalCents)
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
            modifier = Modifier.testTag("tallies_current_total"),
          )
        }
      }
    }

    // Quick-add row: +$1, +$5, +$10, + Custom
    item(key = "tallies_quick_add") {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("tallies_quick_add_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        TallyQuickAddButton(
          label = stringResource(R.string.tallies_quick_add_1),
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onAddAmount(100L)
          },
          accented = false,
          modifier = Modifier
            .weight(1f)
            .testTag("tallies_add_1"),
        )
        TallyQuickAddButton(
          label = stringResource(R.string.tallies_quick_add_5),
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onAddAmount(500L)
          },
          accented = false,
          modifier = Modifier
            .weight(1f)
            .testTag("tallies_add_5"),
        )
        TallyQuickAddButton(
          label = stringResource(R.string.tallies_quick_add_10),
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onAddAmount(1_000L)
          },
          accented = false,
          modifier = Modifier
            .weight(1f)
            .testTag("tallies_add_10"),
        )
        TallyQuickAddButton(
          label = stringResource(R.string.tallies_quick_add_custom),
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenCustomDialog()
          },
          accented = true,
          modifier = Modifier
            .weight(1.35f)
            .testTag("tallies_add_custom"),
        )
      }
    }

    // Compact tappable entry-count pill (opens active-month Tally History sheet) + Undo button row
    item(key = "tallies_undo_row") {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val countLabel = when (snapshot.currentMonthEntryCount) {
          0 -> stringResource(R.string.tallies_history_trigger_empty)
          1 -> stringResource(R.string.tallies_history_entry_count_singular)
          else -> stringResource(R.string.tallies_history_entry_count_plural, snapshot.currentMonthEntryCount)
        }
        Surface(
          shape = tokens.chipShape,
          color = cs.surfaceContainer,
          border = BorderStroke(0.8.dp, cs.outline.copy(alpha = 0.65f)),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(tokens.chipShape)
            .clickable(role = Role.Button) {
              haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onOpenActiveHistory()
            }
            .testTag("tallies_active_history_trigger"),
        ) {
          Row(
            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = countLabel,
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Medium,
              ),
              color = if (snapshot.currentMonthEntryCount > 0) tokens.textSecondary else tokens.textTertiary,
              modifier = Modifier.testTag("tallies_entry_count"),
            )
            Icon(
              imageVector = Icons.Outlined.ChevronRight,
              contentDescription = stringResource(R.string.cd_tallies_open_history),
              tint = tokens.textTertiary,
              modifier = Modifier.size(16.dp),
            )
          }
        }

        OutlinedButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onUndoLast()
          },
          enabled = snapshot.canUndoCurrentMonth,
          shape = tokens.smallShape,
          border = BorderStroke(
            width = 1.dp,
            color = if (snapshot.canUndoCurrentMonth) cs.outline else cs.outline.copy(alpha = 0.35f),
          ),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
          modifier = Modifier
            .height(48.dp)
            .testTag("tallies_undo_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.Undo,
            contentDescription = null,
            tint = if (snapshot.canUndoCurrentMonth) tokens.textSecondary else tokens.textTertiary.copy(alpha = 0.45f),
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.tallies_undo),
            style = MaterialTheme.typography.labelLarge.copy(
              fontWeight = FontWeight.SemiBold,
              color = if (snapshot.canUndoCurrentMonth) cs.onSurface else tokens.textTertiary.copy(alpha = 0.45f),
            ),
            maxLines = 1,
            softWrap = false,
          )
        }
      }
    }

    // Monthly History Log section header
    item(key = "tallies_history_header") {
      Text(
        text = stringResource(R.string.tallies_history_title),
        style = MaterialTheme.typography.labelLarge.copy(
          fontWeight = FontWeight.SemiBold,
          color = tokens.textSecondary,
        ),
        modifier = Modifier.padding(top = 6.dp, start = 2.dp),
      )
    }

    // Monthly History Log card (empty state or sorted newest-first past months)
    if (snapshot.pastMonths.isEmpty()) {
      item(key = "tallies_history_empty") {
        Surface(
          shape = tokens.cardShape,
          color = tokens.cardColor,
          border = tokens.cardBorder(),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("tallies_history_empty"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(tokens.smallShape)
                .background(cs.surfaceContainerHigh),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = tokens.textSecondary,
                modifier = Modifier.size(20.dp),
              )
            }
            Text(
              text = stringResource(R.string.tallies_history_empty_title),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = cs.onSurface,
            )
            Text(
              text = stringResource(R.string.tallies_history_empty_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textSecondary,
              textAlign = TextAlign.Center,
            )
          }
        }
      }
    } else {
      item(key = "tallies_history_card") {
        Surface(
          shape = tokens.cardShape,
          color = tokens.cardColor,
          border = tokens.cardBorder(),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("tallies_history_list"),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            snapshot.pastMonths.forEachIndexed { index, summary ->
              val hasArchivedEntries = summary.entries.isNotEmpty()
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable(enabled = hasArchivedEntries) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenPastMonthHistory(summary.yearMonth)
                  }
                  .padding(horizontal = 16.dp, vertical = 14.dp)
                  .testTag("tallies_history_row_${summary.yearMonth}"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = summary.monthLabel,
                  style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                  ),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = CurrencyFormatter.formatCad(summary.totalCents),
                    style = tokens.moneyBodyStyle.copy(
                      fontSize = 15.sp,
                      fontWeight = FontWeight.Bold,
                      color = cs.onSurface,
                      fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                  )
                  Text(
                    text = stringResource(R.string.tallies_currency_usd),
                    style = MaterialTheme.typography.labelSmall.copy(
                      fontSize = 10.sp,
                      fontWeight = FontWeight.SemiBold,
                      color = tokens.textTertiary,
                    ),
                  )
                }
              }
              if (index < snapshot.pastMonths.lastIndex) {
                HorizontalDivider(
                  color = tokens.dividerColor,
                  modifier = Modifier.padding(horizontal = 16.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TallyHistorySheet(
  monthLabel: String,
  totalCents: Long,
  entries: List<TallyEntry>,
  isActiveMonth: Boolean,
  onDeleteEntry: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val haptics = LocalHapticFeedback.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = cs.surface,
    contentColor = cs.onSurface,
    modifier = Modifier.testTag("tallies_history_sheet"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp)
        .padding(bottom = 20.dp),
    ) {
      // Sheet header: Month title + USD badge (+ Archived pill when read-only)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = monthLabel,
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
              color = cs.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("tallies_history_sheet_title"),
            )
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = cs.surfaceContainerHigh,
              border = BorderStroke(0.8.dp, cs.outline),
            ) {
              Text(
                text = stringResource(R.string.tallies_currency_usd),
                style = MaterialTheme.typography.labelSmall.copy(
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 0.6.sp,
                  color = tokens.textTertiary,
                ),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            if (!isActiveMonth) {
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(0.8.dp, cs.outline.copy(alpha = 0.6f)),
                modifier = Modifier.testTag("tallies_history_sheet_archived_badge"),
              ) {
                Text(
                  text = stringResource(R.string.tallies_history_sheet_archived_badge),
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textSecondary,
                  ),
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }

          val countText = when (entries.size) {
            1 -> stringResource(R.string.tallies_history_entry_count_singular)
            else -> stringResource(R.string.tallies_history_entry_count_plural, entries.size)
          }
          Text(
            text = "${CurrencyFormatter.formatCad(totalCents)} · $countText",
            style = tokens.moneyBodyStyle.copy(
              fontSize = 13.sp,
              fontWeight = FontWeight.SemiBold,
              color = tokens.textSecondary,
              fontFeatureSettings = "tnum",
            ),
            modifier = Modifier.testTag("tallies_history_sheet_summary"),
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))
      HorizontalDivider(color = tokens.dividerColor)

      if (entries.isEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp)
            .testTag("tallies_history_sheet_empty"),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            modifier = Modifier
              .size(44.dp)
              .clip(tokens.smallShape)
              .background(cs.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.History,
              contentDescription = null,
              tint = tokens.textSecondary,
              modifier = Modifier.size(22.dp),
            )
          }
          Text(
            text = stringResource(R.string.tallies_history_sheet_empty_title),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
          )
          Text(
            text = stringResource(R.string.tallies_history_sheet_empty_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
            textAlign = TextAlign.Center,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 400.dp)
            .testTag("tallies_history_sheet_list"),
          contentPadding = PaddingValues(vertical = 6.dp),
        ) {
          itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (isActiveMonth) 4.dp else 12.dp)
                .testTag("tally_history_entry_${entry.id}"),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = TallyEngine.formatEntryTimestamp(entry.timestampEpochMillis),
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = CurrencyFormatter.formatCad(entry.amountCents),
                  style = tokens.moneyBodyStyle.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    fontFeatureSettings = "tnum",
                  ),
                  maxLines = 1,
                )
                if (isActiveMonth) {
                  IconButton(
                    onClick = {
                      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      onDeleteEntry(entry.id)
                    },
                    modifier = Modifier.testTag("tally_history_delete_${entry.id}"),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.DeleteOutline,
                      contentDescription = stringResource(R.string.cd_tallies_delete_entry),
                      tint = tokens.statusRed,
                      modifier = Modifier.size(19.dp),
                    )
                  }
                }
              }
            }
            if (index < entries.lastIndex) {
              HorizontalDivider(color = tokens.dividerColor.copy(alpha = 0.65f))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TallyQuickAddButton(
  label: String,
  onClick: () -> Unit,
  accented: Boolean,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  Button(
    onClick = onClick,
    shape = tokens.buttonShape,
    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    border = if (accented) {
      tokens.chipBorder(selected = true)
    } else {
      tokens.cardBorder()
    },
    colors = ButtonDefaults.buttonColors(
      containerColor = if (accented) cs.primaryContainer else cs.surfaceContainerHigh,
      contentColor = if (accented) cs.primary else cs.onSurface,
    ),
    modifier = modifier.height(48.dp),
  ) {
    Text(
      text = label,
      style = tokens.moneyBodyStyle.copy(
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = if (accented) cs.primary else cs.onSurface,
        fontFeatureSettings = "tnum",
      ),
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Clip,
    )
  }
}

@Composable
fun TallyCustomAmountDialog(
  onConfirmAmount: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  var amountInput by remember { mutableStateOf("") }
  val parsedCents = CurrencyFormatter.parseCadToCents(amountInput)
  val isValid = parsedCents != null && parsedCents > 0L
  val showError = amountInput.isNotBlank() && !isValid

  fun submitIfValid() {
    if (isValid && parsedCents != null) {
      onConfirmAmount(parsedCents)
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    modifier = Modifier.testTag("tallies_custom_dialog"),
    title = {
      Text(
        text = stringResource(R.string.tallies_custom_dialog_title),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = cs.onSurface,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
          value = amountInput,
          onValueChange = { raw -> amountInput = sanitizeTwoDecimalInput(raw) },
          label = { Text(stringResource(R.string.tallies_custom_amount_label)) },
          prefix = { Text("$", color = tokens.textSecondary) },
          suffix = {
            Text(
              text = stringResource(R.string.tallies_currency_usd),
              style = MaterialTheme.typography.labelSmall,
              color = tokens.textTertiary,
            )
          },
          isError = showError,
          supportingText = if (showError) {
            { Text(stringResource(R.string.tallies_custom_amount_error)) }
          } else {
            null
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
          ),
          keyboardActions = KeyboardActions(onDone = { submitIfValid() }),
          shape = tokens.smallShape,
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outline,
            focusedContainerColor = cs.surfaceContainer,
            unfocusedContainerColor = cs.surfaceContainer,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("tallies_custom_amount_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { submitIfValid() },
        enabled = isValid,
        shape = tokens.buttonShape,
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        modifier = Modifier
          .height(48.dp)
          .testTag("tallies_custom_confirm_button"),
      ) {
        Text(
          text = stringResource(R.string.tallies_custom_confirm),
          fontWeight = FontWeight.Bold,
        )
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier
          .height(48.dp)
          .testTag("tallies_custom_cancel_button"),
      ) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  )
}

/**
 * Restricts custom numeric input to positive decimal numbers with at most 2 fractional digits.
 */
internal fun sanitizeTwoDecimalInput(raw: String): String {
  val filtered = buildString {
    var seenDot = false
    var decimalDigits = 0
    for (ch in raw) {
      when {
        ch.isDigit() -> {
          if (!seenDot) {
            append(ch)
          } else if (decimalDigits < 2) {
            append(ch)
            decimalDigits++
          }
        }
        ch == '.' && !seenDot -> {
          seenDot = true
          append(ch)
        }
      }
    }
  }
  return filtered
}
