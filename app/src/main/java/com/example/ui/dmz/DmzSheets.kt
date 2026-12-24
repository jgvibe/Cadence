package com.example.ui.dmz

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.KeyboardArrowDown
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.BudgetEntryRules
import com.example.domain.DmzEngine
import com.example.domain.DmzPaymentResult
import com.example.domain.DmzWizardRules
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Category
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.TransactionType
import com.example.ui.home.AccountPickerSheet
import com.example.ui.home.CategoryPickerSheet
import com.example.ui.home.EntryDatePickerDialog
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sheetDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DmzPayAndLogSheet(
  item: DmzItem,
  accountName: String,
  categoryLabel: String,
  onConfirmPay: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var amountInput by remember(item.id, item.currentDueAmountCents) {
    mutableStateOf(CurrencyFormatter.formatEditable(item.currentDueAmountCents))
  }
  val parsedCents = CurrencyFormatter.parseCadToCents(amountInput) ?: 0L
  val previewResult = remember(item, parsedCents) {
    if (parsedCents > 0L) DmzEngine.applyPayment(item, parsedCents) else null
  }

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
        .padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.dmz_pay_sheet_title),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = cs.onSurface,
      )

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "${item.provider} · ${item.name}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (item.isBnpl && item.remainingCount != null) {
            DmzRemainingCountPill(remainingCount = item.remainingCount)
          }
        }
        Text(
          text = "$accountName · $categoryLabel · Logs to History today",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
        )
        if (item.isBnpl && item.remainingTotalCents != null) {
          Text(
            text = "Remaining total: ${CurrencyFormatter.formatCad(item.remainingTotalCents)}",
            style = tokens.moneyBodyStyle.copy(fontSize = 12.sp, color = tokens.textSecondary),
          )
        }
      }

      OutlinedTextField(
        value = amountInput,
        onValueChange = { raw -> amountInput = raw.filter { it.isDigit() || it == '.' } },
        label = { Text(stringResource(R.string.dmz_pay_amount_label)) },
        prefix = { Text("$", color = tokens.textSecondary) },
        singleLine = true,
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
          .testTag("dmz_pay_amount_input"),
      )

      // Quick full payoff pill for BNPL when remainingTotal > currentDue
      if (item.isBnpl && item.remainingTotalCents != null && item.remainingTotalCents > item.currentDueAmountCents) {
        Surface(
          shape = tokens.chipShape,
          color = cs.surfaceContainerHigh,
          border = tokens.chipBorder(selected = parsedCents == item.remainingTotalCents),
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(tokens.chipShape)
            .clickable {
              amountInput = CurrencyFormatter.formatEditable(item.remainingTotalCents)
            }
            .testTag("dmz_pay_full_balance_chip"),
        ) {
          Text(
            text = "Pay full balance (${CurrencyFormatter.formatCad(item.remainingTotalCents)})",
            style = MaterialTheme.typography.labelMedium.copy(
              color = cs.primary,
              fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }

      // Live consequence preview
      if (previewResult != null) {
        val outcomeText = when (previewResult) {
          is DmzPaymentResult.PaidOff ->
            "Full payoff — logs to History and deletes from The DMZ."
          is DmzPaymentResult.Updated -> {
            val u = previewResult.updatedItem
            if (u.isBnpl) {
              "Next: ${CurrencyFormatter.formatCad(u.currentDueAmountCents)} on ${u.nextDueDate.format(sheetDateFormatter)} · ${u.remainingCount} left (${CurrencyFormatter.formatCad(u.remainingTotalCents ?: 0L)})"
            } else {
              "Next: ${CurrencyFormatter.formatCad(u.currentDueAmountCents)} on ${u.nextDueDate.format(sheetDateFormatter)}"
            }
          }
          DmzPaymentResult.InvalidAmount -> ""
        }
        if (outcomeText.isNotEmpty()) {
          Surface(
            shape = tokens.smallShape,
            color = if (previewResult is DmzPaymentResult.PaidOff) tokens.statusGreenBg else cs.surfaceContainer,
            border = if (previewResult is DmzPaymentResult.PaidOff) {
              BorderStroke(1.dp, tokens.statusGreen.copy(alpha = 0.5f))
            } else {
              tokens.cardBorder()
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = outcomeText,
              style = MaterialTheme.typography.bodySmall.copy(
                color = if (previewResult is DmzPaymentResult.PaidOff) tokens.statusGreenOnBg else tokens.textSecondary,
                fontWeight = if (previewResult is DmzPaymentResult.PaidOff) FontWeight.SemiBold else FontWeight.Normal,
              ),
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          shape = tokens.buttonShape,
          border = BorderStroke(1.dp, cs.outline),
          modifier = Modifier
            .weight(1f)
            .height(48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
        Button(
          onClick = {
            if (parsedCents > 0L) {
              onConfirmPay(parsedCents)
            }
          },
          enabled = parsedCents > 0L,
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .weight(1.5f)
            .height(48.dp)
            .testTag("dmz_pay_confirm_button"),
        ) {
          Text(
            text = stringResource(R.string.dmz_pay_confirm),
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DmzEditItemSheet(
  item: DmzItem,
  accounts: List<Account>,
  allCategories: List<Category>,
  onSave: (DmzItem, Long?) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var type by remember(item.id) { mutableStateOf(item.type) }
  var name by remember(item.id) { mutableStateOf(item.name) }
  var provider by remember(item.id) { mutableStateOf(item.provider) }
  var accountId by remember(item.id) { mutableStateOf(item.accountId) }
  val selectedAccount = accounts.firstOrNull { it.id == accountId } ?: accounts.firstOrNull()
  val accountRole = selectedAccount?.role ?: AccountRole.OTHER
  val scopedCategories = remember(allCategories, accountRole) {
    BudgetEntryRules.scopedCategories(allCategories, accountRole, TransactionType.EXPENSE)
  }
  var categoryId by remember(item.id) { mutableStateOf(item.categoryId) }
  var nextDueDate by remember(item.id) { mutableStateOf(item.nextDueDate) }
  var intervalCountInput by remember(item.id) { mutableStateOf(item.intervalCount.toString()) }
  var intervalUnit by remember(item.id) { mutableStateOf(item.intervalUnit) }
  var billAmountInput by remember(item.id) { mutableStateOf(CurrencyFormatter.formatEditable(item.baseAmountCents)) }
  var remainingCountInput by remember(item.id) { mutableStateOf((item.remainingCount ?: 1).toString()) }
  var remainingTotalInput by remember(item.id) {
    mutableStateOf(
      CurrencyFormatter.formatEditable(item.remainingTotalCents ?: item.currentDueAmountCents),
    )
  }
  var hasInterest by remember(item.id) { mutableStateOf(item.hasInterest) }
  var customRegularPaymentCents by remember(item.id) { mutableStateOf(item.customRegularPaymentCents) }
  var alsoLogCashExpense by remember(item.id) { mutableStateOf(false) }
  var cashExpenseAmountInput by remember(item.id) {
    mutableStateOf(CurrencyFormatter.formatEditable(item.currentDueAmountCents))
  }

  var showDatePicker by remember { mutableStateOf(false) }
  var showAccountSheet by remember { mutableStateOf(false) }
  var showCategorySheet by remember { mutableStateOf(false) }
  var showCustomSplitDialog by remember { mutableStateOf(false) }

  val parsedBillAmount = CurrencyFormatter.parseCadToCents(billAmountInput) ?: 0L
  val parsedInterval = intervalCountInput.toIntOrNull() ?: 0
  val parsedRemCount = remainingCountInput.toIntOrNull() ?: 0
  val parsedRemTotal = CurrencyFormatter.parseCadToCents(remainingTotalInput) ?: 0L
  val derivedBnpl = remember(parsedRemTotal, parsedRemCount, item.stackedCount, customRegularPaymentCents) {
    if (parsedRemCount >= 1 && parsedRemTotal > 0L) {
      DmzEngine.deriveBnplInstallments(
        remainingTotalCents = parsedRemTotal,
        remainingCount = parsedRemCount,
        stackedCount = item.stackedCount,
        customRegularPaymentCents = customRegularPaymentCents,
      )
    } else {
      null
    }
  }
  val isTotalTooSmallForCount = type == DmzItemType.BNPL &&
    customRegularPaymentCents == null &&
    parsedRemCount >= 1 &&
    parsedRemTotal > 0L &&
    parsedRemTotal < parsedRemCount.toLong()
  val safeBillStacked = item.stackedCount.coerceAtLeast(1)
  val derivedBillCurrentDue = parsedBillAmount * safeBillStacked.toLong()

  val isValid = name.trim().isNotEmpty() &&
    (type == DmzItemType.BILL || provider.trim().isNotEmpty()) &&
    selectedAccount != null &&
    parsedInterval >= 1 &&
    when (type) {
      DmzItemType.BILL -> parsedBillAmount > 0L
      DmzItemType.BNPL -> parsedRemCount >= 1 &&
        parsedRemTotal > 0L &&
        derivedBnpl != null &&
        derivedBnpl.baseAmountCents > 0L &&
        derivedBnpl.currentDueAmountCents > 0L
    }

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
        .padding(horizontal = 20.dp)
        .padding(top = 6.dp, bottom = 14.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.dmz_edit_sheet_title),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = cs.onSurface,
        )
        if (type == DmzItemType.BNPL) {
          val hasCustomSplit = customRegularPaymentCents != null
          val canOpenSplit = parsedRemCount >= 1 && parsedRemTotal > 0L
          IconButton(
            onClick = { showCustomSplitDialog = true },
            enabled = canOpenSplit,
            modifier = Modifier.testTag("dmz_edit_custom_split_button"),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(34.dp)
                .clip(tokens.smallShape)
                .background(if (hasCustomSplit) cs.primaryContainer else Color.Transparent),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_custom_split),
                contentDescription = stringResource(R.string.cd_dmz_custom_split),
                tint = when {
                  !canOpenSplit -> tokens.textTertiary
                  hasCustomSplit -> cs.primary
                  else -> tokens.textSecondary
                },
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }

      Column(
        modifier = Modifier
          .weight(1f, fill = false)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Type toggle
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DmzItemType.entries.forEach { t ->
            val selected = type == t
            Surface(
              shape = tokens.chipShape,
              color = if (selected) cs.primaryContainer else cs.surfaceContainer,
              border = tokens.chipBorder(selected = selected),
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(tokens.chipShape)
                .clickable {
                  val previous = type
                  if (previous != t) {
                    type = t
                    provider = DmzWizardRules.onUserModeSwitchRawProvider(previous, t, provider)
                    if (t == DmzItemType.BILL) {
                      customRegularPaymentCents = null
                      if (derivedBnpl != null && derivedBnpl.baseAmountCents > 0L) {
                        billAmountInput = CurrencyFormatter.formatEditable(derivedBnpl.baseAmountCents)
                      }
                    } else if (t == DmzItemType.BNPL && parsedBillAmount > 0L && item.type == DmzItemType.BILL) {
                      remainingTotalInput = CurrencyFormatter.formatEditable(parsedBillAmount)
                    }
                  }
                },
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                Text(
                  text = if (t == DmzItemType.BILL) "Bill" else "BNPL",
                  style = MaterialTheme.typography.labelLarge.copy(
                    color = if (selected) cs.primary else tokens.textSecondary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  ),
                )
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            shape = tokens.smallShape,
            modifier = Modifier
              .weight(1.2f)
              .testTag("dmz_edit_name_input"),
          )
          OutlinedTextField(
            value = provider,
            onValueChange = { provider = it },
            label = { Text("Provider") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            shape = tokens.smallShape,
            modifier = Modifier.weight(1f),
          )
        }

        if (type == DmzItemType.BNPL) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = remainingTotalInput,
              onValueChange = { raw -> remainingTotalInput = raw.filter { it.isDigit() || it == '.' } },
              label = { Text(stringResource(R.string.dmz_edit_total_left_label)) },
              prefix = { Text("$") },
              singleLine = true,
              isError = isTotalTooSmallForCount,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              shape = tokens.smallShape,
              modifier = Modifier
                .weight(1.15f)
                .testTag("dmz_edit_total_left_input"),
            )
            Row(
              modifier = Modifier.weight(0.85f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              IconButton(
                onClick = {
                  val current = remainingCountInput.toIntOrNull() ?: 0
                  if (current > 0) remainingCountInput = (current - 1).toString()
                },
                modifier = Modifier
                  .size(40.dp)
                  .testTag("dmz_edit_payments_decrement"),
              ) {
                Text("-", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = cs.onSurface)
              }
              OutlinedTextField(
                value = remainingCountInput,
                onValueChange = { raw -> remainingCountInput = raw.filter { it.isDigit() }.take(3) },
                label = { Text("Left") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = tokens.smallShape,
                modifier = Modifier
                  .weight(1f)
                  .testTag("dmz_edit_payments_left_input"),
              )
              IconButton(
                onClick = {
                  val current = remainingCountInput.toIntOrNull() ?: 0
                  remainingCountInput = (current + 1).toString()
                },
                modifier = Modifier
                  .size(40.dp)
                  .testTag("dmz_edit_payments_increment"),
              ) {
                Text("+", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = cs.onSurface)
              }
            }
          }

          if (isTotalTooSmallForCount) {
            Text(
              text = stringResource(R.string.dmz_edit_total_too_small_error),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.statusRed,
            )
          } else if (customRegularPaymentCents != null && derivedBnpl != null) {
            val splitSummary = formatCustomSplitSummary(derivedBnpl.scheduleCents)
            Text(
              text = "${stringResource(R.string.dmz_custom_split_active_badge)} · $splitSummary",
              style = MaterialTheme.typography.labelSmall.copy(
                color = cs.primary,
                fontWeight = FontWeight.SemiBold,
              ),
              modifier = Modifier.testTag("dmz_edit_custom_split_summary"),
            )
          }

          HorizontalDivider(color = tokens.dividerColor)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Also log a cash expense to History",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurface,
              )
              Text(
                text = "Inserts a live expense transaction today",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
              )
            }
            Switch(
              checked = alsoLogCashExpense,
              onCheckedChange = { alsoLogCashExpense = it },
              modifier = Modifier.testTag("dmz_edit_log_cash_switch"),
            )
          }

          if (alsoLogCashExpense) {
            OutlinedTextField(
              value = cashExpenseAmountInput,
              onValueChange = { raw -> cashExpenseAmountInput = raw.filter { it.isDigit() || it == '.' } },
              label = { Text("Cash Expense Amount") },
              prefix = { Text("$") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              shape = tokens.smallShape,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("dmz_edit_cash_expense_amount_input"),
            )
          }
        } else {
          OutlinedTextField(
            value = billAmountInput,
            onValueChange = { raw -> billAmountInput = raw.filter { it.isDigit() || it == '.' } },
            label = { Text(stringResource(R.string.dmz_edit_bill_amount_label)) },
            prefix = { Text("$") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = tokens.smallShape,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("dmz_edit_bill_amount_input"),
          )
          if (safeBillStacked > 1 && parsedBillAmount > 0L) {
            Surface(
              shape = tokens.smallShape,
              color = cs.surfaceContainer,
              border = tokens.cardBorder(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${stringResource(R.string.dmz_edit_current_due_label)} (${safeBillStacked}x rolled)",
                  style = MaterialTheme.typography.labelMedium,
                  color = tokens.textSecondary,
                )
                Text(
                  text = CurrencyFormatter.formatCad(derivedBillCurrentDue),
                  style = tokens.moneyBodyStyle.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = cs.primary,
                    fontFeatureSettings = "tnum",
                  ),
                  modifier = Modifier.testTag("dmz_edit_derived_current_due"),
                )
              }
            }
          }
        }

        OutlinedTextField(
          value = intervalCountInput,
          onValueChange = { raw -> intervalCountInput = raw.filter { it.isDigit() }.take(3) },
          label = { Text("Every") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          shape = tokens.smallShape,
          modifier = Modifier.fillMaxWidth(),
        )

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DmzIntervalUnit.entries.forEach { unit ->
            val selected = intervalUnit == unit
            Surface(
              shape = tokens.chipShape,
              color = if (selected) cs.primaryContainer else cs.surfaceContainer,
              border = tokens.chipBorder(selected = selected),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(tokens.chipShape)
                .clickable { intervalUnit = unit },
            ) {
              Text(
                text = when (unit) {
                  DmzIntervalUnit.DAYS -> "Days"
                  DmzIntervalUnit.WEEKS -> "Weeks"
                  DmzIntervalUnit.MONTHS -> "Months"
                },
                style = MaterialTheme.typography.labelMedium.copy(
                  color = if (selected) cs.primary else tokens.textSecondary,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
              )
            }
          }
        }

        // Next Due Date row
        Surface(
          shape = tokens.smallShape,
          color = cs.surfaceContainer,
          border = tokens.chipBorder(selected = false),
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(tokens.smallShape)
            .clickable { showDatePicker = true },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.CalendarToday,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Next Due: ${nextDueDate.format(sheetDateFormatter)}",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurface,
              )
            }
            Text("Change", style = MaterialTheme.typography.labelMedium, color = cs.primary)
          }
        }

        // Account & Category rows
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            shape = tokens.smallShape,
            color = cs.surfaceContainer,
            border = tokens.chipBorder(selected = false),
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(tokens.smallShape)
              .clickable { showAccountSheet = true },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = selectedAccount?.name ?: "-",
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = tokens.textSecondary, modifier = Modifier.size(16.dp))
            }
          }
          val catObj = scopedCategories.firstOrNull { it.id == categoryId }
          Surface(
            shape = tokens.smallShape,
            color = cs.surfaceContainer,
            border = tokens.chipBorder(selected = false),
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(tokens.smallShape)
              .clickable { showCategorySheet = true },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = formatParentChildCategory(catObj, allCategories),
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = tokens.textSecondary, modifier = Modifier.size(16.dp))
            }
          }
        }

        // Simple "Has interest?" toggle (no numeric APR input)
        if (type == DmzItemType.BNPL) {
          HorizontalDivider(color = tokens.dividerColor)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(
              modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = stringResource(R.string.wizard_has_interest),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onSurface,
              )
              Text(
                text = stringResource(R.string.wizard_has_interest_sub),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
              )
            }
            Switch(
              checked = hasInterest,
              onCheckedChange = { hasInterest = it },
              colors = SwitchDefaults.colors(
                checkedThumbColor = cs.onPrimary,
                checkedTrackColor = tokens.statusAmber,
              ),
              modifier = Modifier.testTag("dmz_edit_has_interest_switch"),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          shape = tokens.buttonShape,
          border = BorderStroke(1.dp, cs.outline),
          modifier = Modifier
            .weight(1f)
            .height(48.dp),
        ) {
          Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
        }
        Button(
          onClick = {
            if (!isValid) return@Button
            val resolvedCategoryId = categoryId?.takeIf { id -> scopedCategories.any { it.id == id } }
              ?: BudgetEntryRules.defaultCategoryId(allCategories, accountRole, TransactionType.EXPENSE)
            val parsedCashCents = if (alsoLogCashExpense) {
              CurrencyFormatter.parseCadToCents(cashExpenseAmountInput)?.coerceAtLeast(0L)
            } else {
              null
            }
            val updated = if (type == DmzItemType.BNPL) {
              item.copy(
                type = DmzItemType.BNPL,
                name = name.trim(),
                provider = provider.trim(),
                accountId = selectedAccount!!.id,
                categoryId = resolvedCategoryId,
                nextDueDate = nextDueDate,
                intervalCount = parsedInterval.coerceAtLeast(1),
                intervalUnit = intervalUnit,
                remainingCount = parsedRemCount.coerceAtLeast(0),
                remainingTotalCents = parsedRemTotal.coerceAtLeast(0L),
                hasInterest = hasInterest,
              )
            } else {
              val dateChanged = nextDueDate != item.nextDueDate
              item.copy(
                type = DmzItemType.BILL,
                name = name.trim(),
                provider = provider.trim().ifEmpty { "Bill" },
                accountId = selectedAccount!!.id,
                categoryId = resolvedCategoryId,
                anchorDate = if (dateChanged) nextDueDate else item.anchorDate,
                nextDueDate = nextDueDate,
                intervalCount = parsedInterval.coerceAtLeast(1),
                intervalUnit = intervalUnit,
                baseAmountCents = parsedBillAmount,
                currentDueAmountCents = derivedBillCurrentDue.coerceAtLeast(1L),
                stackedCount = safeBillStacked,
                remainingCount = null,
                remainingTotalCents = null,
                hasInterest = false,
                customRegularPaymentCents = null,
              )
            }
            onSave(updated, parsedCashCents)
          },
          enabled = isValid,
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .weight(1.5f)
            .height(48.dp)
            .testTag("dmz_edit_save_button"),
        ) {
          Text(stringResource(R.string.dmz_edit_save), fontWeight = FontWeight.Bold)
        }
      }
    }
  }

  if (showDatePicker) {
    EntryDatePickerDialog(
      initialDate = nextDueDate,
      onDateSelected = { nextDueDate = it },
      onDismiss = { showDatePicker = false },
    )
  }

  if (showAccountSheet) {
    AccountPickerSheet(
      title = stringResource(R.string.wizard_account_label),
      accounts = accounts,
      selectedAccountId = accountId,
      onSelect = { newId ->
        accountId = newId
        val newRole = accounts.firstOrNull { it.id == newId }?.role ?: AccountRole.OTHER
        val newScoped = BudgetEntryRules.scopedCategories(allCategories, newRole, TransactionType.EXPENSE)
        if (categoryId == null || newScoped.none { it.id == categoryId }) {
          categoryId = BudgetEntryRules.defaultCategoryId(allCategories, newRole, TransactionType.EXPENSE)
        }
      },
      onDismiss = { showAccountSheet = false },
    )
  }

  if (showCategorySheet) {
    CategoryPickerSheet(
      categories = scopedCategories,
      selectedCategoryId = categoryId,
      showParentHeaders = accountRole == AccountRole.OTHER,
      onSelect = { categoryId = it },
      onDismiss = { showCategorySheet = false },
    )
  }

  if (showCustomSplitDialog && type == DmzItemType.BNPL && parsedRemCount >= 1 && parsedRemTotal > 0L) {
    DmzCustomSplitDialog(
      remainingTotalCents = parsedRemTotal,
      remainingCount = parsedRemCount,
      nextDueDate = nextDueDate,
      anchorDate = if (nextDueDate != item.nextDueDate) nextDueDate else item.anchorDate,
      intervalCount = parsedInterval.coerceAtLeast(1),
      intervalUnit = intervalUnit,
      initialCustomRegularCents = customRegularPaymentCents,
      onApply = { newCustom ->
        customRegularPaymentCents = newCustom
        showCustomSplitDialog = false
      },
      onDismiss = { showCustomSplitDialog = false },
    )
  }
}

@Composable
private fun DmzCustomSplitDialog(
  remainingTotalCents: Long,
  remainingCount: Int,
  nextDueDate: LocalDate,
  anchorDate: LocalDate,
  intervalCount: Int,
  intervalUnit: DmzIntervalUnit,
  initialCustomRegularCents: Long?,
  onApply: (Long?) -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  var regularInput by remember(initialCustomRegularCents) {
    mutableStateOf(initialCustomRegularCents?.let { CurrencyFormatter.formatEditable(it) }.orEmpty())
  }
  val evenSplit = remember(remainingTotalCents, remainingCount) {
    DmzEngine.splitBnplAmount(remainingTotalCents, remainingCount)
  }
  val trimmedInput = regularInput.trim()
  val parsedCustomCents = remember(trimmedInput) {
    if (trimmedInput.isEmpty()) null else CurrencyFormatter.parseCadToCents(trimmedInput)
  }
  val isInputSyntaxValid = trimmedInput.isEmpty() || (parsedCustomCents != null && parsedCustomCents > 0L)
  val effectiveCustomCents = if (isInputSyntaxValid) parsedCustomCents else null

  val scheduleCents = remember(remainingTotalCents, remainingCount, effectiveCustomCents) {
    DmzEngine.buildBnplInstallmentSchedule(
      fullTotalCents = remainingTotalCents,
      paymentCount = remainingCount,
      customRegularPaymentCents = effectiveCustomCents,
    )
  }
  val datedSchedule = remember(scheduleCents, nextDueDate, anchorDate, intervalCount, intervalUnit) {
    var cursor = nextDueDate
    scheduleCents.mapIndexed { idx, amt ->
      val date = cursor
      if (idx < scheduleCents.lastIndex) {
        cursor = DmzEngine.advanceDate(anchorDate, cursor, intervalCount, intervalUnit, steps = 1)
      }
      Triple(idx + 1, date, amt)
    }
  }
  val isClamped = effectiveCustomCents != null && scheduleCents.size < remainingCount

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = stringResource(R.string.dmz_custom_split_title),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = cs.onSurface,
        )
        Text(
          text = stringResource(R.string.dmz_custom_split_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("dmz_custom_split_dialog"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = regularInput,
          onValueChange = { raw -> regularInput = raw.filter { it.isDigit() || it == '.' } },
          label = { Text(stringResource(R.string.dmz_custom_split_regular_label)) },
          placeholder = {
            Text(
              text = stringResource(
                R.string.dmz_custom_split_even_hint_format,
                CurrencyFormatter.formatCad(evenSplit.baseAmountCents),
              ),
              color = tokens.textTertiary,
            )
          },
          supportingText = {
            Text(
              text = stringResource(
                R.string.dmz_custom_split_even_hint_format,
                CurrencyFormatter.formatCad(evenSplit.baseAmountCents),
              ),
              color = tokens.textTertiary,
            )
          },
          prefix = { Text("$", color = tokens.textSecondary) },
          isError = !isInputSyntaxValid,
          singleLine = true,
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
            .testTag("dmz_custom_split_input"),
        )

        // Live schedule preview
        Surface(
          shape = tokens.smallShape,
          color = cs.surfaceContainer,
          border = tokens.cardBorder(),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("dmz_custom_split_preview"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Text(
              text = formatCustomSplitSummary(scheduleCents),
              style = tokens.moneyBodyStyle.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = cs.primary,
              ),
              modifier = Modifier.testTag("dmz_custom_split_preview_summary"),
            )
            if (isClamped) {
              Text(
                text = if (scheduleCents.size == 1) {
                  stringResource(R.string.dmz_custom_split_clamped_singular)
                } else {
                  stringResource(R.string.dmz_custom_split_clamped_plural, scheduleCents.size)
                },
                style = MaterialTheme.typography.labelSmall,
                color = tokens.statusAmberOnBg,
              )
            }
            HorizontalDivider(color = tokens.dividerColor.copy(alpha = 0.6f))
            val shown = if (datedSchedule.size <= 5) datedSchedule else datedSchedule.take(4)
            shown.forEach { (idx, date, amt) ->
              val isFinal = idx == datedSchedule.size
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "#$idx · ${date.format(sheetDateFormatter)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = if (isFinal) cs.onSurface else tokens.textSecondary,
                )
                Text(
                  text = CurrencyFormatter.formatCad(amt),
                  style = tokens.moneyBodyStyle.copy(
                    fontSize = 13.sp,
                    fontWeight = if (isFinal) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isFinal) cs.primary else cs.onSurface,
                  ),
                )
              }
            }
            if (datedSchedule.size > 5) {
              val hiddenCount = datedSchedule.size - 5
              if (hiddenCount > 0) {
                Text(
                  text = stringResource(
                    if (hiddenCount == 1) R.string.dmz_schedule_more_payment_singular else R.string.dmz_schedule_more_payments_format,
                    hiddenCount,
                  ),
                  style = MaterialTheme.typography.labelSmall,
                  color = tokens.textTertiary,
                )
              }
              val (finalIdx, finalDate, finalAmt) = datedSchedule.last()
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "#$finalIdx · ${finalDate.format(sheetDateFormatter)}",
                  style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                  color = cs.onSurface,
                )
                Text(
                  text = CurrencyFormatter.formatCad(finalAmt),
                  style = tokens.moneyBodyStyle.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.primary,
                  ),
                )
              }
            }
          }
        }

        // Reset to Even Split action
        TextButton(
          onClick = { onApply(null) },
          modifier = Modifier
            .align(Alignment.Start)
            .testTag("dmz_custom_split_reset_button"),
        ) {
          Text(
            text = stringResource(R.string.dmz_custom_split_reset),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = cs.primary,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onApply(effectiveCustomCents) },
        enabled = isInputSyntaxValid,
        shape = tokens.buttonShape,
        colors = ButtonDefaults.buttonColors(
          containerColor = cs.primary,
          contentColor = cs.onPrimary,
        ),
        modifier = Modifier.testTag("dmz_custom_split_apply_button"),
      ) {
        Text(
          text = stringResource(R.string.dmz_custom_split_apply),
          fontWeight = FontWeight.Bold,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  )
}

private fun formatCustomSplitSummary(scheduleCents: List<Long>): String {
  if (scheduleCents.isEmpty()) return ""
  if (scheduleCents.size == 1) {
    return "1 payment · ${CurrencyFormatter.formatCad(scheduleCents[0])}"
  }
  val regular = scheduleCents.first()
  val finalAmt = scheduleCents.last()
  return if (regular == finalAmt) {
    "${scheduleCents.size} × ${CurrencyFormatter.formatCad(regular)}"
  } else {
    "${scheduleCents.size - 1} × ${CurrencyFormatter.formatCad(regular)} + final ${CurrencyFormatter.formatCad(finalAmt)}"
  }
}

@Composable
fun DmzDeleteConfirmDialog(
  itemName: String,
  onConfirmDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = cs.surface,
    title = {
      Text(
        text = stringResource(R.string.dmz_delete_title),
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Text(
        text = stringResource(R.string.dmz_delete_body, itemName),
        style = MaterialTheme.typography.bodyMedium,
        color = tokens.textSecondary,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirmDelete,
        colors = ButtonDefaults.buttonColors(
          containerColor = tokens.statusRed,
          contentColor = cs.onError,
        ),
        shape = tokens.buttonShape,
        modifier = Modifier.testTag("dmz_delete_confirm_button"),
      ) {
        Text(stringResource(R.string.dmz_delete_confirm))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.dialog_cancel), color = tokens.textSecondary)
      }
    },
  )
}
