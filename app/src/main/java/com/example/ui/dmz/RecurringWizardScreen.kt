package com.example.ui.dmz

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.BudgetEntryRules
import com.example.domain.DmzCadencePreset
import com.example.domain.DmzEngine
import com.example.domain.DmzWizardRules
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Category
import com.example.model.DmzIntervalUnit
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

private val wizardDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)

data class RecurringWizardSubmission(
  val type: DmzItemType,
  val name: String,
  val provider: String,
  val amountCents: Long,
  val paymentCount: Int,
  val hasInterest: Boolean,
  val firstDueDate: LocalDate,
  val intervalCount: Int,
  val intervalUnit: DmzIntervalUnit,
  val accountId: String,
  val categoryId: String?,
  val payFirstNow: Boolean,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecurringWizardOverlay(
  initialAmountCents: Long,
  initialAccountId: String,
  initialCategoryId: String?,
  accounts: List<Account>,
  allCategories: List<Category>,
  onCancel: () -> Unit,
  onSave: (RecurringWizardSubmission) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  val today = remember { LocalDate.now() }
  val totalSteps = WIZARD_TOTAL_STEPS
  var step by remember { mutableIntStateOf(1) }
  val bodyScrollState = rememberScrollState()
  LaunchedEffect(step) {
    bodyScrollState.scrollTo(0)
  }

  // Step 1
  var itemType by remember { mutableStateOf(DmzItemType.BNPL) }
  var name by remember { mutableStateOf("") }
  var providerState by remember { mutableStateOf(DmzWizardRules.initialProviderForNew(DmzItemType.BNPL)) }

  // Step 2
  var amountInput by remember(initialAmountCents) {
    mutableStateOf(if (initialAmountCents > 0L) CurrencyFormatter.formatEditable(initialAmountCents) else "")
  }
  var paymentCountInput by remember { mutableStateOf("4") }
  var hasInterest by remember { mutableStateOf(false) }

  // Step 3 & Step 4 cadence-aware defaults
  var scheduleState by remember { mutableStateOf(DmzWizardRules.initialScheduleState(DmzItemType.BNPL, today)) }
  var customIntervalInput by remember { mutableStateOf("2") }
  var customIntervalUnit by remember { mutableStateOf(DmzIntervalUnit.WEEKS) }
  var showDatePicker by remember { mutableStateOf(false) }

  // Step 4 account/category
  val resolvedInitialAccountId = remember(initialAccountId, accounts) {
    initialAccountId.takeIf { id -> accounts.any { it.id == id } } ?: accounts.firstOrNull()?.id.orEmpty()
  }
  var accountId by remember(resolvedInitialAccountId) { mutableStateOf(resolvedInitialAccountId) }
  val selectedAccount = accounts.firstOrNull { it.id == accountId } ?: accounts.firstOrNull()
  val accountRole = selectedAccount?.role ?: AccountRole.OTHER
  val scopedCategories = remember(allCategories, accountRole) {
    BudgetEntryRules.scopedCategories(
      allCategories = allCategories,
      accountRole = accountRole,
      transactionType = TransactionType.EXPENSE,
    )
  }
  var categoryId by remember(initialCategoryId, resolvedInitialAccountId) {
    val initialValid = initialCategoryId?.takeIf { id -> scopedCategories.any { it.id == id } }
      ?: BudgetEntryRules.defaultCategoryId(allCategories, accountRole, TransactionType.EXPENSE)
    mutableStateOf(initialValid)
  }
  var showAccountSheet by remember { mutableStateOf(false) }
  var showCategorySheet by remember { mutableStateOf(false) }

  // Derived parsed values
  val resolvedProvider = providerState.resolvedFor(itemType)
  val parsedAmountCents = CurrencyFormatter.parseCadToCents(amountInput) ?: 0L
  val parsedPaymentCount = paymentCountInput.toIntOrNull()?.coerceIn(1, 240) ?: 0

  val resolvedIntervalCount = when (scheduleState.cadencePreset) {
    DmzCadencePreset.WEEKLY -> 1
    DmzCadencePreset.BIWEEKLY -> 2
    DmzCadencePreset.MONTHLY -> 1
    DmzCadencePreset.CUSTOM -> (customIntervalInput.toIntOrNull() ?: 0)
  }
  val resolvedIntervalUnit = when (scheduleState.cadencePreset) {
    DmzCadencePreset.WEEKLY, DmzCadencePreset.BIWEEKLY -> DmzIntervalUnit.WEEKS
    DmzCadencePreset.MONTHLY -> DmzIntervalUnit.MONTHS
    DmzCadencePreset.CUSTOM -> customIntervalUnit
  }

  val step1Valid = name.trim().isNotEmpty() &&
    (itemType == DmzItemType.BILL || resolvedProvider.isNotEmpty())
  val step2Valid = parsedAmountCents > 0L && (itemType == DmzItemType.BILL || parsedPaymentCount >= 1)
  val step3Valid = resolvedIntervalCount >= 1
  val step4Valid = selectedAccount != null

  val canProceed = when (step) {
    1 -> step1Valid
    2 -> step2Valid
    3 -> step3Valid
    4 -> step4Valid
    else -> false
  }

  BackHandler {
    if (step > 1) {
      step -= 1
    } else {
      onCancel()
    }
  }

  Surface(
    color = cs.background,
    modifier = Modifier
      .fillMaxSize()
      .testTag("recurring_wizard_overlay"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 16.dp)
        .padding(top = 8.dp, bottom = 14.dp),
    ) {
      // Top Bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = {
            if (step > 1) step -= 1 else onCancel()
          },
          modifier = Modifier.testTag("wizard_back_or_close"),
        ) {
          Icon(
            imageVector = if (step > 1) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Close,
            contentDescription = stringResource(if (step > 1) R.string.wizard_back else R.string.dialog_cancel),
            tint = cs.onSurface,
          )
        }
        Column(
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = 4.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Text(
            text = stringResource(R.string.wizard_header_title),
            style = MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
            ),
            color = cs.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("wizard_header_title"),
          )
          Text(
            text = stringResource(R.string.wizard_header_subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("wizard_header_subtitle"),
          )
        }
        if (step > 1) {
          IconButton(
            onClick = onCancel,
            modifier = Modifier.testTag("wizard_cancel_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Close,
              contentDescription = stringResource(R.string.dialog_cancel),
              tint = tokens.textSecondary,
            )
          }
        } else {
          Spacer(modifier = Modifier.size(48.dp))
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        LinearProgressIndicator(
          progress = { step / 4f },
          color = cs.primary,
          trackColor = cs.surfaceContainerHigh,
          strokeCap = StrokeCap.Round,
          drawStopIndicator = {},
          modifier = Modifier
            .weight(1f)
            .height(4.dp),
        )
        Text(
          text = stringResource(R.string.wizard_step_format, step),
          style = MaterialTheme.typography.labelSmall.copy(
            color = tokens.textSecondary,
            fontWeight = FontWeight.SemiBold,
          ),
          modifier = Modifier.testTag("wizard_step_label"),
        )
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Scrollable step body with flexible lower open space for The Lair ASCII cave
      BoxWithConstraints(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(bodyScrollState)
            .heightIn(min = maxHeight),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            when (step) {
          1 -> {
            Text(
              text = stringResource(R.string.wizard_step1_title),
              style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
              color = cs.onBackground,
            )

            // Type selector: Bill vs BNPL
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              WizardTypeCard(
                title = stringResource(R.string.wizard_type_bill),
                subtitle = stringResource(R.string.wizard_type_bill_sub),
                selected = itemType == DmzItemType.BILL,
                onClick = {
                  val previous = itemType
                  itemType = DmzItemType.BILL
                  providerState = DmzWizardRules.onUserModeSwitchProvider(previous, DmzItemType.BILL, providerState)
                  scheduleState = DmzWizardRules.onTypeSwitchedSchedule(scheduleState, DmzItemType.BILL, today)
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("wizard_type_bill"),
              )
              WizardTypeCard(
                title = stringResource(R.string.wizard_type_bnpl),
                subtitle = stringResource(R.string.wizard_type_bnpl_sub),
                selected = itemType == DmzItemType.BNPL,
                onClick = {
                  val previous = itemType
                  itemType = DmzItemType.BNPL
                  providerState = DmzWizardRules.onUserModeSwitchProvider(previous, DmzItemType.BNPL, providerState)
                  scheduleState = DmzWizardRules.onTypeSwitchedSchedule(scheduleState, DmzItemType.BNPL, today)
                },
                modifier = Modifier
                  .weight(1f)
                  .testTag("wizard_type_bnpl"),
              )
            }

            // Name
            OutlinedTextField(
              value = name,
              onValueChange = { name = it },
              label = { Text(stringResource(R.string.wizard_name_label)) },
              placeholder = { Text(stringResource(R.string.wizard_name_hint), color = tokens.textTertiary) },
              singleLine = true,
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
                .testTag("wizard_name_input"),
            )

            // Provider selector: BNPL shows BNPL-only chips + Custom; Bill hides BNPL-only chips
            val visibleChips = DmzWizardRules.visibleProviderChips(itemType)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = stringResource(R.string.wizard_provider_label),
                style = MaterialTheme.typography.labelLarge,
                color = tokens.textSecondary,
              )
              if (visibleChips.isNotEmpty()) {
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  visibleChips.forEach { provider ->
                    val selected = !providerState.isCustom && providerState.selectedPreset == provider
                    WizardChoiceChip(
                      label = provider,
                      selected = selected,
                      onClick = {
                        providerState = providerState.copy(
                          selectedPreset = provider,
                          isCustom = false,
                        )
                      },
                      modifier = Modifier.testTag("wizard_provider_${provider.lowercase()}"),
                    )
                  }
                  WizardChoiceChip(
                    label = stringResource(R.string.wizard_cadence_custom),
                    selected = providerState.isCustom,
                    onClick = {
                      providerState = providerState.copy(isCustom = true)
                    },
                    modifier = Modifier.testTag("wizard_provider_custom"),
                  )
                }

                if (providerState.isCustom) {
                  OutlinedTextField(
                    value = providerState.customText,
                    onValueChange = { providerState = providerState.copy(customText = it) },
                    label = { Text(stringResource(R.string.wizard_provider_custom_label)) },
                    singleLine = true,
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
                      .testTag("wizard_custom_provider_input"),
                  )
                }
              } else {
                OutlinedTextField(
                  value = providerState.customText,
                  onValueChange = { providerState = providerState.copy(isCustom = true, customText = it) },
                  label = { Text(stringResource(R.string.wizard_provider_bill_label)) },
                  placeholder = { Text(stringResource(R.string.wizard_provider_bill_hint), color = tokens.textTertiary) },
                  singleLine = true,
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
                    .testTag("wizard_bill_provider_input"),
                )
              }
            }
          }

          2 -> {
            Text(
              text = stringResource(
                if (itemType == DmzItemType.BILL) R.string.wizard_step2_title_bill else R.string.wizard_step2_title_bnpl,
              ),
              style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
              color = cs.onBackground,
            )

            OutlinedTextField(
              value = amountInput,
              onValueChange = { raw ->
                amountInput = raw.filter { it.isDigit() || it == '.' }
              },
              label = {
                Text(
                  stringResource(
                    if (itemType == DmzItemType.BILL) R.string.wizard_amount_bill_label else R.string.wizard_amount_bnpl_label,
                  ),
                )
              },
              supportingText = if (itemType == DmzItemType.BNPL) {
                { Text(stringResource(R.string.wizard_amount_bnpl_caption)) }
              } else {
                null
              },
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
                .testTag("wizard_amount_input"),
            )

            if (itemType == DmzItemType.BNPL) {
              // Payment Count presets + stepper
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = stringResource(R.string.wizard_payments_label),
                  style = MaterialTheme.typography.labelLarge,
                  color = tokens.textSecondary,
                )
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  listOf(2, 3, 4, 6, 12).forEach { count ->
                    WizardChoiceChip(
                      label = count.toString(),
                      selected = parsedPaymentCount == count,
                      onClick = { paymentCountInput = count.toString() },
                      modifier = Modifier.testTag("wizard_count_$count"),
                    )
                  }
                }
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  IconButton(
                    onClick = {
                      val next = (parsedPaymentCount - 1).coerceAtLeast(1)
                      paymentCountInput = next.toString()
                    },
                    modifier = Modifier.testTag("wizard_count_minus"),
                  ) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Decrease payments", tint = cs.onSurface)
                  }
                  OutlinedTextField(
                    value = paymentCountInput,
                    onValueChange = { raw ->
                      paymentCountInput = raw.filter { it.isDigit() }.take(3)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = tokens.smallShape,
                    colors = OutlinedTextFieldDefaults.colors(
                      focusedBorderColor = cs.primary,
                      unfocusedBorderColor = cs.outline,
                      focusedContainerColor = cs.surfaceContainer,
                      unfocusedContainerColor = cs.surfaceContainer,
                    ),
                    modifier = Modifier
                      .weight(1f)
                      .testTag("wizard_count_input"),
                  )
                  IconButton(
                    onClick = {
                      val next = (parsedPaymentCount + 1).coerceAtMost(240)
                      paymentCountInput = next.toString()
                    },
                    modifier = Modifier.testTag("wizard_count_plus"),
                  ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Increase payments", tint = cs.onSurface)
                  }
                }
              }

              // Live auto-division summary
              if (parsedAmountCents > 0L && parsedPaymentCount >= 1) {
                val split = DmzEngine.splitBnplAmount(parsedAmountCents, parsedPaymentCount)
                val summaryText = if (parsedPaymentCount == 1) {
                  "1 payment · ${CurrencyFormatter.formatCad(split.finalAmountCents)}"
                } else if (split.baseAmountCents == split.finalAmountCents) {
                  "$parsedPaymentCount payments · ${CurrencyFormatter.formatCad(split.baseAmountCents)} each"
                } else {
                  "${parsedPaymentCount - 1} × ${CurrencyFormatter.formatCad(split.baseAmountCents)} · final ${CurrencyFormatter.formatCad(split.finalAmountCents)}"
                }
                Surface(
                  shape = tokens.smallShape,
                  color = cs.primaryContainer,
                  border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.4f)),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = summaryText,
                    style = tokens.moneyBodyStyle.copy(
                      color = cs.primary,
                      fontWeight = FontWeight.SemiBold,
                    ),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                  )
                }
              }

              // Simple "Has interest?" toggle (no numeric APR/APY input)
              Surface(
                shape = tokens.cardShape,
                color = tokens.cardColor,
                border = if (hasInterest) BorderStroke(1.dp, tokens.statusAmber.copy(alpha = 0.7f)) else tokens.cardBorder(),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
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
                    modifier = Modifier.testTag("wizard_has_interest_switch"),
                  )
                }
              }
            }
          }

          3 -> {
            Text(
              text = stringResource(R.string.wizard_step3_title),
              style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
              color = cs.onBackground,
            )

            // Cadence chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = stringResource(R.string.wizard_cadence_label),
                style = MaterialTheme.typography.labelLarge,
                color = tokens.textSecondary,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                WizardChoiceChip(
                  label = stringResource(R.string.wizard_cadence_weekly),
                  selected = scheduleState.cadencePreset == DmzCadencePreset.WEEKLY,
                  onClick = {
                    scheduleState = DmzWizardRules.onCadenceTapped(scheduleState, itemType, DmzCadencePreset.WEEKLY, today)
                  },
                  modifier = Modifier.testTag("wizard_cadence_weekly"),
                )
                WizardChoiceChip(
                  label = stringResource(R.string.wizard_cadence_biweekly),
                  selected = scheduleState.cadencePreset == DmzCadencePreset.BIWEEKLY,
                  onClick = {
                    scheduleState = DmzWizardRules.onCadenceTapped(scheduleState, itemType, DmzCadencePreset.BIWEEKLY, today)
                  },
                  modifier = Modifier.testTag("wizard_cadence_biweekly"),
                )
                WizardChoiceChip(
                  label = stringResource(R.string.wizard_cadence_monthly),
                  selected = scheduleState.cadencePreset == DmzCadencePreset.MONTHLY,
                  onClick = {
                    scheduleState = DmzWizardRules.onCadenceTapped(scheduleState, itemType, DmzCadencePreset.MONTHLY, today)
                  },
                  modifier = Modifier.testTag("wizard_cadence_monthly"),
                )
                WizardChoiceChip(
                  label = stringResource(R.string.wizard_cadence_custom),
                  selected = scheduleState.cadencePreset == DmzCadencePreset.CUSTOM,
                  onClick = {
                    scheduleState = DmzWizardRules.onCadenceTapped(scheduleState, itemType, DmzCadencePreset.CUSTOM, today)
                  },
                  modifier = Modifier.testTag("wizard_cadence_custom"),
                )
              }

              if (scheduleState.cadencePreset == DmzCadencePreset.CUSTOM) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text("Every", style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
                  OutlinedTextField(
                    value = customIntervalInput,
                    onValueChange = { raw -> customIntervalInput = raw.filter { it.isDigit() }.take(3) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = tokens.smallShape,
                    colors = OutlinedTextFieldDefaults.colors(
                      focusedBorderColor = cs.primary,
                      unfocusedBorderColor = cs.outline,
                      focusedContainerColor = cs.surfaceContainer,
                      unfocusedContainerColor = cs.surfaceContainer,
                    ),
                    modifier = Modifier
                      .width(76.dp)
                      .testTag("wizard_custom_interval_input"),
                  )
                  Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    DmzIntervalUnit.entries.forEach { unit ->
                      val label = when (unit) {
                        DmzIntervalUnit.DAYS -> "Days"
                        DmzIntervalUnit.WEEKS -> "Wks"
                        DmzIntervalUnit.MONTHS -> "Mos"
                      }
                      WizardChoiceChip(
                        label = label,
                        selected = customIntervalUnit == unit,
                        onClick = { customIntervalUnit = unit },
                        modifier = Modifier.testTag("wizard_unit_${unit.name.lowercase()}"),
                      )
                    }
                  }
                }
              }
            }

            // Next Due Date selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = stringResource(R.string.wizard_next_due_label),
                style = MaterialTheme.typography.labelLarge,
                color = tokens.textSecondary,
              )
              Surface(
                shape = tokens.smallShape,
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clip(tokens.smallShape)
                  .clickable { showDatePicker = true }
                  .testTag("wizard_next_due_button"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Outlined.CalendarToday,
                      contentDescription = null,
                      tint = cs.primary,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text = scheduleState.firstDueDate.format(wizardDateFormatter),
                      style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                      color = cs.onSurface,
                    )
                  }
                  Text(
                    text = "Change",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                  )
                }
              }
            }

            // Live auto-generated schedule / payoff preview
            if (resolvedIntervalCount >= 1) {
              val preview = remember(
                itemType,
                parsedAmountCents,
                parsedPaymentCount,
                scheduleState.firstDueDate,
                resolvedIntervalCount,
                resolvedIntervalUnit,
              ) {
                DmzEngine.previewSchedule(
                  type = itemType,
                  amountCents = parsedAmountCents,
                  paymentCount = parsedPaymentCount.coerceAtLeast(1),
                  firstDueDate = scheduleState.firstDueDate,
                  intervalCount = resolvedIntervalCount,
                  intervalUnit = resolvedIntervalUnit,
                )
              }
              Surface(
                shape = tokens.cardShape,
                color = tokens.cardColor,
                border = tokens.cardBorder(),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("wizard_schedule_preview"),
              ) {
                Column(
                  modifier = Modifier.padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = stringResource(R.string.wizard_schedule_preview),
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                      color = cs.onSurface,
                    )
                    if (preview.payoffDate != null) {
                      Text(
                        text = "Payoff: ${preview.payoffDate.format(wizardDateFormatter)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                          color = cs.primary,
                          fontWeight = FontWeight.SemiBold,
                        ),
                      )
                    }
                  }
                  HorizontalDivider(color = tokens.dividerColor)

                  val isBillPreview = itemType == DmzItemType.BILL
                  val shown = if (preview.entries.size <= 6) {
                    preview.entries
                  } else {
                    preview.entries.take(5)
                  }
                  shown.forEach { entry ->
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(
                        text = if (isBillPreview) {
                          entry.date.format(wizardDateFormatter)
                        } else {
                          "#${entry.index} · ${entry.date.format(wizardDateFormatter)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                      )
                      Text(
                        text = CurrencyFormatter.formatCad(entry.amountCents),
                        style = tokens.moneyBodyStyle.copy(fontSize = 13.sp, color = cs.onSurface),
                      )
                    }
                  }
                  if (isBillPreview) {
                    HorizontalDivider(color = tokens.dividerColor.copy(alpha = 0.5f))
                    val ongoingCadence = if (resolvedIntervalCount == 1 && resolvedIntervalUnit == DmzIntervalUnit.DAYS) {
                      "daily"
                    } else {
                      DmzEngine.formatCadenceLabel(resolvedIntervalCount, resolvedIntervalUnit).lowercase(Locale.ROOT)
                    }
                    Text(
                      text = stringResource(R.string.wizard_bill_ongoing_footer, ongoingCadence),
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.textTertiary,
                      modifier = Modifier.testTag("wizard_bill_ongoing_footer"),
                    )
                  }
                  if (preview.entries.size > 6) {
                    val last = preview.entries.last()
                    val hiddenCount = preview.entries.size - 6
                    if (hiddenCount > 0) {
                      Text(
                        text = "… $hiddenCount more payments",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textTertiary,
                      )
                    }
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(
                        text = "#${last.index} (Final) · ${last.date.format(wizardDateFormatter)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface,
                      )
                      Text(
                        text = CurrencyFormatter.formatCad(last.amountCents),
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
            }
          }

          4 -> {
            // Summary Card
            val split = if (itemType == DmzItemType.BNPL) {
              DmzEngine.splitBnplAmount(parsedAmountCents, parsedPaymentCount.coerceAtLeast(1))
            } else {
              null
            }
            Surface(
              shape = tokens.cardShape,
              color = tokens.cardColor,
              border = tokens.cardBorder(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "$resolvedProvider · ${name.trim()}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    text = CurrencyFormatter.formatCad(parsedAmountCents),
                    style = tokens.moneyTitleStyle.copy(fontSize = 18.sp, color = cs.primary),
                  )
                }
                val cadenceStr = DmzEngine.formatCadenceLabel(resolvedIntervalCount, resolvedIntervalUnit)
                val payFirstStagedDate = DmzWizardRules.stagedStartDateForPayFirst(
                  state = scheduleState,
                  intervalCount = resolvedIntervalCount.coerceAtLeast(1),
                  intervalUnit = resolvedIntervalUnit,
                  today = today,
                )
                val detailLine = if (itemType == DmzItemType.BNPL && split != null) {
                  val splitSummary = when {
                    parsedPaymentCount <= 1 -> "1 payment (${CurrencyFormatter.formatCad(split.finalAmountCents)})"
                    split.baseAmountCents == split.finalAmountCents ->
                      "$parsedPaymentCount × ${CurrencyFormatter.formatCad(split.baseAmountCents)}"
                    else ->
                      "${parsedPaymentCount - 1} × ${CurrencyFormatter.formatCad(split.baseAmountCents)} + final ${CurrencyFormatter.formatCad(split.finalAmountCents)}"
                  }
                  val startSummary = when {
                    scheduleState.payFirstNow && parsedPaymentCount > 1 ->
                      "#1 today · DMZ ${payFirstStagedDate.format(wizardDateFormatter)}"
                    scheduleState.payFirstNow -> "Logs today"
                    else -> "Starts ${scheduleState.firstDueDate.format(wizardDateFormatter)}"
                  }
                  "$splitSummary · $cadenceStr · $startSummary"
                } else {
                  "Static Bill · $cadenceStr · Starts ${scheduleState.firstDueDate.format(wizardDateFormatter)}"
                }
                Text(
                  text = detailLine,
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                )
                if (itemType == DmzItemType.BNPL && hasInterest) {
                  DmzInterestPill(modifier = Modifier.testTag("wizard_interest_pill"))
                }
              }
            }

            // Inherited Account selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = stringResource(R.string.wizard_account_label),
                style = MaterialTheme.typography.labelLarge,
                color = tokens.textSecondary,
              )
              WizardPickerRow(
                label = selectedAccount?.name ?: "-",
                onClick = { showAccountSheet = true },
                modifier = Modifier.testTag("wizard_account_picker"),
              )
            }

            // Inherited Category selector (Parent -> Child)
            val resolvedCatObj = scopedCategories.firstOrNull { it.id == categoryId }
            val categoryDisplay = remember(resolvedCatObj, allCategories) {
              formatParentChildCategory(resolvedCatObj, allCategories)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = stringResource(R.string.wizard_category_label),
                style = MaterialTheme.typography.labelLarge,
                color = tokens.textSecondary,
              )
              WizardPickerRow(
                label = categoryDisplay,
                onClick = { showCategorySheet = true },
                modifier = Modifier.testTag("wizard_category_picker"),
              )
            }

            // BNPL DMZ staging choice
            if (itemType == DmzItemType.BNPL && split != null) {
              val firstAmt = if (parsedPaymentCount == 1) split.finalAmountCents else split.baseAmountCents
              val steppedDate = DmzWizardRules.stagedStartDateForPayFirst(
                state = scheduleState,
                intervalCount = resolvedIntervalCount.coerceAtLeast(1),
                intervalUnit = resolvedIntervalUnit,
                today = today,
              )
              val payNowSub = if (parsedPaymentCount <= 1) {
                "Logs ${CurrencyFormatter.formatCad(firstAmt)} to History today · Nothing left to stage in DMZ"
              } else {
                "Logs ${CurrencyFormatter.formatCad(firstAmt)} to History today · Stages remaining ${parsedPaymentCount - 1} in DMZ starting ${steppedDate.format(wizardDateFormatter)}"
              }
              val straightSub = "No History entry · Stages all $parsedPaymentCount in DMZ starting ${scheduleState.firstDueDate.format(wizardDateFormatter)}"

              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = stringResource(R.string.wizard_bnpl_mode_label),
                  style = MaterialTheme.typography.labelLarge,
                  color = tokens.textSecondary,
                )
                WizardOptionCard(
                  title = stringResource(R.string.wizard_bnpl_pay_first),
                  subtitle = payNowSub,
                  selected = scheduleState.payFirstNow,
                  onClick = {
                    scheduleState = DmzWizardRules.onManualPayModeSelected(scheduleState, payFirstNow = true)
                  },
                  modifier = Modifier.testTag("wizard_mode_pay_first"),
                )
                WizardOptionCard(
                  title = stringResource(R.string.wizard_bnpl_straight),
                  subtitle = straightSub,
                  selected = !scheduleState.payFirstNow,
                  onClick = {
                    scheduleState = DmzWizardRules.onManualPayModeSelected(scheduleState, payFirstNow = false)
                  },
                  modifier = Modifier.testTag("wizard_mode_straight"),
                )
              }
            }
          }
            }
          }

          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            WizardLairArt(
              modifier = Modifier.padding(top = 20.dp),
            )
            Spacer(modifier = Modifier.height(96.dp))
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Bottom navigation bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (step > 1) {
          OutlinedButton(
            onClick = { step -= 1 },
            shape = tokens.buttonShape,
            border = BorderStroke(1.dp, cs.outline),
            modifier = Modifier
              .weight(1f)
              .height(52.dp)
              .testTag("wizard_prev_button"),
          ) {
            Text(stringResource(R.string.wizard_back), color = cs.onSurface)
          }
        }
        val isFinalStep = step >= totalSteps
        Button(
          onClick = {
            if (!isFinalStep) {
              step += 1
            } else {
              val submissionDate = DmzWizardRules.effectiveFirstDueDate(scheduleState, itemType, today)
              onSave(
                RecurringWizardSubmission(
                  type = itemType,
                  name = name.trim(),
                  provider = resolvedProvider,
                  amountCents = parsedAmountCents,
                  paymentCount = if (itemType == DmzItemType.BNPL) parsedPaymentCount.coerceAtLeast(1) else 1,
                  hasInterest = itemType == DmzItemType.BNPL && hasInterest,
                  firstDueDate = submissionDate,
                  intervalCount = resolvedIntervalCount.coerceAtLeast(1),
                  intervalUnit = resolvedIntervalUnit,
                  accountId = selectedAccount?.id.orEmpty(),
                  categoryId = resolvedCatId(scopedCategories, categoryId),
                  payFirstNow = itemType == DmzItemType.BNPL && scheduleState.payFirstNow,
                ),
              )
            }
          },
          enabled = canProceed,
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .weight(if (step > 1) 1.6f else 1f)
            .height(52.dp)
            .testTag(if (!isFinalStep) "wizard_next_button" else "wizard_save_button"),
        ) {
          Text(
            text = stringResource(wizardPrimaryCtaResId(step = step, totalSteps = totalSteps)),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }

  if (showDatePicker) {
    EntryDatePickerDialog(
      initialDate = scheduleState.firstDueDate,
      onDateSelected = { picked ->
        scheduleState = DmzWizardRules.onManualDateSelected(scheduleState, picked)
      },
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
}

private const val WIZARD_TOTAL_STEPS = 4

private val WIZARD_PRE_CAST_CTA_RES_IDS = listOf(
  R.string.wizard_cta_choose_target,
  R.string.wizard_cta_meditate,
  R.string.wizard_cta_channel,
)

/**
 * Resolves the primary bottom CTA label dynamically for any wizard step count:
 * the final confirmation step always uses "Cast Spell", while earlier steps pull
 * in order from the pre-cast progression ("Choose Target", "Meditate", "Channel").
 */
internal fun wizardPrimaryCtaResId(step: Int, totalSteps: Int): Int {
  if (step >= totalSteps) return R.string.wizard_cta_cast_spell
  val preCastIndex = (step - 1).coerceIn(0, WIZARD_PRE_CAST_CTA_RES_IDS.lastIndex)
  return WIZARD_PRE_CAST_CTA_RES_IDS[preCastIndex]
}

private fun resolvedCatId(scoped: List<Category>, candidate: String?): String? =
  candidate?.takeIf { id -> scoped.any { it.id == id } }
    ?: scoped.firstOrNull { it.parentId == null }?.id
    ?: scoped.firstOrNull()?.id

internal fun formatParentChildCategory(
  category: Category?,
  allCategories: List<Category>,
): String {
  if (category == null) return "None"
  if (category.parentId == null) return "${category.name} › None"
  val parent = allCategories.firstOrNull { it.id == category.parentId }
  return if (parent != null) "${parent.name} › ${category.name}" else category.name
}

@Composable
private fun WizardTypeCard(
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  Surface(
    shape = tokens.cardShape,
    color = if (selected) cs.primaryContainer else tokens.cardColor,
    border = tokens.cardBorder(selected = selected),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(tokens.cardShape)
      .clickable(onClick = onClick),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = if (selected) cs.primary else cs.onSurface,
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
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = if (selected) cs.onPrimaryContainer else tokens.textSecondary,
      )
    }
  }
}

@Composable
private fun WizardChoiceChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  Surface(
    shape = tokens.chipShape,
    color = if (selected) cs.primaryContainer else cs.surfaceContainer,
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
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
    )
  }
}

@Composable
private fun WizardPickerRow(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  Surface(
    shape = tokens.smallShape,
    color = cs.surfaceContainer,
    border = tokens.chipBorder(selected = false),
    modifier = modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .clip(tokens.smallShape)
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        color = cs.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Icon(
        imageVector = Icons.Outlined.KeyboardArrowDown,
        contentDescription = null,
        tint = tokens.textSecondary,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

@Composable
private fun WizardOptionCard(
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens
  Surface(
    shape = tokens.cardShape,
    color = if (selected) cs.primaryContainer else tokens.cardColor,
    border = tokens.cardBorder(selected = selected),
    modifier = modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .clip(tokens.cardShape)
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = if (selected) cs.primary else cs.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = if (selected) cs.onPrimaryContainer else tokens.textSecondary,
        )
      }
      if (selected) {
        Spacer(modifier = Modifier.width(10.dp))
        Icon(
          imageVector = Icons.Outlined.Check,
          contentDescription = null,
          tint = cs.primary,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}
