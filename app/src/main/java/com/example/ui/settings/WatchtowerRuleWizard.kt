package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService
import com.example.domain.WatchtowerRuleEngine
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.NotificationActionType
import com.example.model.NotificationRule
import com.example.model.RecentNotificationItem
import com.example.ui.theme.CadenceTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal data class WatchtowerWizardPrefill(
  val packageName: String?,
  val appLabel: String?,
  val senderChip: String?,
  val keywordChips: List<String>,
  val preselectedContains: List<String>,
  val requireDollarAmount: Boolean,
  val suggestedAction: NotificationActionType,
)

internal object WatchtowerWizardPrefillEngine {

  private val DOLLAR_TOKEN_REGEX = Regex(
    """(?i)(?:(?:\$|CAD\s*|USD\s*)\s*[0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)|(?:[0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?\s*(?:CAD|USD))"""
  )

  private val EXPENSE_KEYWORDS = listOf(
    "spent", "purchase", "purchased", "charged", "paid", "payment",
    "debit", "withdrawal", "approved", "authorized", "pos", "order"
  )

  private val INCOME_KEYWORDS = listOf(
    "deposited", "deposit", "received", "payroll", "credit", "refund", "interac"
  )

  private val ALERT_KEYWORDS = listOf(
    "e-transfer", "transfer", "sent", "bill", "statement", "invoice", "alert", "due"
  )

  private val STOP_WORDS = setOf(
    "the", "and", "for", "you", "your", "from", "with", "that", "this", "have",
    "has", "was", "were", "are", "been", "being", "into", "onto", "upon", "about",
    "just", "now", "today", "yesterday", "tomorrow", "jan", "feb", "mar", "apr",
    "may", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec", "est", "edt",
    "pst", "pdt", "mst", "cst", "utc", "msg", "sms", "text", "new", "via", "card",
    "account", "acct", "ending", "balance", "available", "cad", "usd"
  )

  fun buildPrefill(item: RecentNotificationItem): WatchtowerWizardPrefill {
    val pkg = item.packageName.trim().ifBlank { null }
    val label = item.appLabel.trim().ifBlank { pkg }
    val combinedRaw = "${item.title} ${item.body}".trim()
    val detectedAmount = item.parsedAmount ?: CadenceNotificationListenerService.extractParsedAmount(combinedRaw)
    val hasDollarAmount = detectedAmount != null

    val strippedTitle = stripDynamicMoney(item.title).trim()
    val senderChip = strippedTitle
      .takeIf { it.isNotBlank() && it.length <= 36 && combinedRaw.contains(it, ignoreCase = true) }

    val strippedBody = stripDynamicMoney(item.body)
    val candidatePool = if (strippedTitle.length > 36) "$strippedTitle $strippedBody" else strippedBody
    val rawTokens = Regex("""[A-Za-z][A-Za-z0-9'-]{2,23}""")
      .findAll(candidatePool)
      .map { it.value.trim('\'', '-') }
      .filter { token ->
        token.length >= 3 &&
          token.lowercase(Locale.ROOT) !in STOP_WORDS &&
          !token.all { ch -> ch.isDigit() } &&
          combinedRaw.contains(token, ignoreCase = true)
      }
      .toList()

    val triggerPriority = (EXPENSE_KEYWORDS + INCOME_KEYWORDS + ALERT_KEYWORDS)
    val prioritizedTriggers = mutableListOf<String>()
    val regularKeywords = mutableListOf<String>()
    val seenLower = mutableSetOf<String>()
    senderChip?.lowercase(Locale.ROOT)?.let { seenLower.add(it) }

    for (token in rawTokens) {
      val lower = token.lowercase(Locale.ROOT)
      if (!seenLower.add(lower)) continue
      if (lower in triggerPriority) {
        prioritizedTriggers.add(token)
      } else {
        regularKeywords.add(token)
      }
    }

    val keywordChips = (prioritizedTriggers + regularKeywords).take(10)

    val preselected = mutableListOf<String>()
    val senderRepeatsSelectedApp = senderChip != null && (
      (!label.isNullOrBlank() && senderChip.equals(label, ignoreCase = true)) ||
        (!pkg.isNullOrBlank() && senderChip.equals(pkg, ignoreCase = true))
      )
    val senderIsAutoSafe = senderChip != null && !senderRepeatsSelectedApp && (
      senderChip.any { it.isLetter() } ||
        (senderChip.all { it.isDigit() } && senderChip.length in 4..6)
      )

    if (senderIsAutoSafe) {
      preselected.add(senderChip)
    }
    if (prioritizedTriggers.isNotEmpty()) {
      preselected.add(prioritizedTriggers.first())
    } else if (preselected.isEmpty() && !hasDollarAmount && keywordChips.isNotEmpty()) {
      preselected.add(keywordChips.first())
    } else if (preselected.isEmpty() && senderChip != null && !senderRepeatsSelectedApp) {
      preselected.add(senderChip)
    }

    val lowerCombined = combinedRaw.lowercase(Locale.ROOT)
    val hasIncomeCue = INCOME_KEYWORDS.any { cue ->
      Regex("""\b${Regex.escape(cue)}\b""").containsMatchIn(lowerCombined)
    }
    val hasExpenseCue = EXPENSE_KEYWORDS.any { cue ->
      Regex("""\b${Regex.escape(cue)}\b""").containsMatchIn(lowerCombined)
    }

    val suggestedAction = when {
      hasDollarAmount && hasIncomeCue && !hasExpenseCue -> NotificationActionType.INCOME
      hasDollarAmount && hasExpenseCue -> NotificationActionType.EXPENSE
      else -> NotificationActionType.INBOX
    }

    return WatchtowerWizardPrefill(
      packageName = pkg,
      appLabel = label,
      senderChip = senderChip,
      keywordChips = keywordChips,
      preselectedContains = preselected.distinct(),
      requireDollarAmount = hasDollarAmount,
      suggestedAction = suggestedAction,
    )
  }

  internal fun stripDynamicMoney(text: String): String {
    return DOLLAR_TOKEN_REGEX.replace(text, " ")
      .replace(Regex("""\$[0-9,]+(?:\.[0-9]{1,2})?"""), " ")
      .replace(Regex("""\s+"""), " ")
      .trim()
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchtowerRuleWizardScreen(
  seedItem: RecentNotificationItem,
  installedApps: List<AppInfo>,
  accounts: List<Account>,
  categories: List<Category>,
  loadAppIcon: (String) -> ImageBitmap?,
  onOpenAppPicker: (List<String>, (List<String>) -> Unit) -> Unit,
  onCancel: () -> Unit,
  onSave: (NotificationRule) -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val prefill = remember(seedItem) { WatchtowerWizardPrefillEngine.buildPrefill(seedItem) }

  var step by remember(seedItem.id) { mutableIntStateOf(1) }
  val scrollState = rememberScrollState()
  LaunchedEffect(step) { scrollState.scrollTo(0) }

  var selectedPackages by remember(seedItem.id) {
    mutableStateOf(listOfNotNull(prefill.packageName))
  }
  var containsFilters by remember(seedItem.id) {
    mutableStateOf(prefill.preselectedContains)
  }
  var excludesFilters by remember(seedItem.id) {
    mutableStateOf<List<String>>(emptyList())
  }
  var requireDollarAmount by remember(seedItem.id) {
    mutableStateOf(prefill.requireDollarAmount)
  }

  var customContainsInput by remember(seedItem.id) { mutableStateOf("") }
  var customExcludesInput by remember(seedItem.id) { mutableStateOf("") }

  val prefillCategorization = remember(seedItem, accounts, categories) {
    WatchtowerRuleEngine.categorizeNotification(
      accounts = accounts,
      categories = categories,
      packageName = seedItem.packageName,
      appLabel = seedItem.appLabel,
      title = seedItem.title,
      body = seedItem.body,
      preParsedAmount = seedItem.parsedAmount,
      hasPreParsedAmount = seedItem.parsedAmount != null,
    )
  }

  var selectedAction by remember(seedItem.id) {
    mutableStateOf(prefill.suggestedAction)
  }

  val defaultAccountForAction = remember(selectedAction, accounts, prefillCategorization) {
    when (selectedAction) {
      NotificationActionType.EXPENSE -> {
        if (prefillCategorization.transactionType == com.example.model.TransactionType.EXPENSE &&
          prefillCategorization.targetAccountId != null
        ) {
          prefillCategorization.targetAccountId
        } else {
          accounts.firstOrNull { it.role == AccountRole.WANTS }?.id ?: accounts.firstOrNull()?.id
        }
      }
      NotificationActionType.INCOME -> accounts.firstOrNull { it.role == AccountRole.NEEDS }?.id
        ?: accounts.firstOrNull()?.id
      else -> prefillCategorization.targetAccountId ?: accounts.firstOrNull()?.id
    }
  }
  var selectedAccountId by remember(seedItem.id) {
    mutableStateOf(defaultAccountForAction)
  }

  val scopedCategories = remember(selectedAction, categories) {
    when (selectedAction) {
      NotificationActionType.INCOME -> categories.filter { it.kind == CategoryKind.INCOME }
      NotificationActionType.EXPENSE,
      NotificationActionType.INBOX,
      NotificationActionType.DMZ_TALLY,
      NotificationActionType.WIZARD_BILL -> categories.filter { it.kind == CategoryKind.EXPENSE }
      NotificationActionType.IGNORE -> emptyList()
    }
  }

  var selectedCategoryId by remember(seedItem.id) {
    mutableStateOf(
      prefillCategorization.targetCategoryId?.takeIf { id ->
        categories.any { it.id == id && it.parentId != null }
      }
    )
  }
  LaunchedEffect(selectedAction) {
    if (selectedCategoryId != null && scopedCategories.none { it.id == selectedCategoryId }) {
      selectedCategoryId = null
    }
  }

  val resolvedAppLabels = remember(selectedPackages, installedApps, prefill) {
    selectedPackages.map { pkg ->
      installedApps.firstOrNull { it.packageName == pkg }?.label
        ?: prefill.appLabel?.takeIf { pkg == prefill.packageName }
        ?: pkg
    }
  }

  val draftRule = remember(
    selectedPackages,
    resolvedAppLabels,
    containsFilters,
    excludesFilters,
    requireDollarAmount,
    selectedAction,
    selectedAccountId,
    selectedCategoryId,
  ) {
    NotificationRule(
      id = "wizard_preview",
      enabled = true,
      packageName = selectedPackages.firstOrNull(),
      appLabel = resolvedAppLabels.firstOrNull(),
      packageNames = selectedPackages,
      appLabels = resolvedAppLabels,
      containsFilters = containsFilters,
      excludesFilters = excludesFilters,
      requireDollarAmount = requireDollarAmount,
      actionType = selectedAction,
      defaultAccountId = if (selectedAction == NotificationActionType.IGNORE) null else selectedAccountId,
      defaultCategoryId = if (selectedAction == NotificationActionType.IGNORE) null else selectedCategoryId,
    )
  }

  val matchesSample = remember(draftRule, seedItem) {
    WatchtowerRuleEngine.matches(
      rule = draftRule,
      packageName = seedItem.packageName,
      title = seedItem.title,
      body = seedItem.body,
    )
  }

  val detectedSampleAmount = remember(seedItem) {
    seedItem.parsedAmount
      ?: CadenceNotificationListenerService.extractParsedAmount("${seedItem.title} ${seedItem.body}")
  }

  BackHandler {
    if (step > 1) step -= 1 else onCancel()
  }

  Surface(
    color = colorScheme.background,
    modifier = Modifier
      .fillMaxSize()
      .testTag("watchtower_rule_wizard"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
      // Top header + progress
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(onClick = { if (step > 1) step -= 1 else onCancel() }) {
            Icon(
              imageVector = if (step > 1) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
              contentDescription = if (step > 1) "Previous step" else "Close wizard",
              tint = tokens.textPrimary,
            )
          }
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = "Watchtower Rule Wizard",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary,
            )
            Text(
              text = when (step) {
                1 -> "Step 1 of 3 · Match Conditions"
                2 -> "Step 2 of 3 · Action & Account"
                else -> "Step 3 of 3 · Review & Save"
              },
              style = MaterialTheme.typography.labelSmall,
              color = tokens.textSecondary,
            )
          }
          if (step > 1) {
            IconButton(onClick = onCancel) {
              Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Cancel",
                tint = tokens.textSecondary,
              )
            }
          } else {
            Spacer(modifier = Modifier.size(48.dp))
          }
        }

        LinearProgressIndicator(
          progress = { step / 3f },
          color = colorScheme.primary,
          trackColor = colorScheme.surfaceVariant,
          strokeCap = StrokeCap.Round,
          drawStopIndicator = {},
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .height(4.dp),
        )
      }

      // Scrollable Wizard Body
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(scrollState)
          .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Pinned sample notification card for context across all 3 steps
        WizardSampleNotificationBanner(
          item = seedItem,
          detectedAmount = detectedSampleAmount,
          icon = remember(seedItem.packageName) { loadAppIcon(seedItem.packageName) },
        )

        when (step) {
          1 -> {
            // 1. Source App Card
            Surface(
              shape = tokens.cardShape,
              color = tokens.cardColor,
              border = tokens.cardBorder(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Source app",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.textSecondary,
                  )
                  Text(
                    text = if (selectedPackages.isEmpty()) {
                      "Any app"
                    } else {
                      resolvedAppLabels.joinToString(", ")
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary,
                  )
                }
                TextButton(
                  onClick = {
                    onOpenAppPicker(selectedPackages) { updated ->
                      selectedPackages = updated
                    }
                  }
                ) {
                  Text("Change", color = colorScheme.primary, fontWeight = FontWeight.Bold)
                }
              }
            }

            // 2. Suggested Keywords from Notification
            Surface(
              shape = tokens.cardShape,
              color = tokens.cardColor,
              border = tokens.cardBorder(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = "Keywords to match (Contains)",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = tokens.textPrimary,
                )
                Text(
                  text = "Tap words from this notification to require them, or leave empty to match any text from this app.",
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                )

                val allSuggestedChips = remember(prefill) {
                  buildList {
                    prefill.senderChip?.let { add(it) }
                    prefill.keywordChips.forEach { chip ->
                      if (none { it.equals(chip, ignoreCase = true) }) add(chip)
                    }
                  }
                }

                if (allSuggestedChips.isNotEmpty()) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    allSuggestedChips.forEach { chip ->
                      val isSelected = containsFilters.any { it.equals(chip, ignoreCase = true) }
                      val isSender = prefill.senderChip != null && chip.equals(prefill.senderChip, ignoreCase = true)
                      WizardSelectableChip(
                        label = if (isSender) "Sender: $chip" else chip,
                        selected = isSelected,
                        onClick = {
                          containsFilters = if (isSelected) {
                            containsFilters.filterNot { it.equals(chip, ignoreCase = true) }
                          } else {
                            containsFilters + chip
                          }
                        }
                      )
                    }
                  }
                }

                // Custom contains chips that weren't in suggested list
                val customOnlyContains = containsFilters.filter { active ->
                  allSuggestedChips.none { it.equals(active, ignoreCase = true) }
                }
                if (customOnlyContains.isNotEmpty()) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    customOnlyContains.forEach { customChip ->
                      WizardSelectableChip(
                        label = "\"$customChip\" ×",
                        selected = true,
                        onClick = {
                          containsFilters = containsFilters.filterNot { it.equals(customChip, ignoreCase = true) }
                        }
                      )
                    }
                  }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedTextField(
                    value = customContainsInput,
                    onValueChange = { customContainsInput = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Match phrase") },
                    singleLine = true,
                    shape = tokens.chipShape,
                  )
                  OutlinedButton(
                    enabled = customContainsInput.trim().isNotEmpty(),
                    onClick = {
                      val phrases = NotificationRule.splitFilterPhrase(customContainsInput)
                      val additions = phrases.filter { candidate ->
                        containsFilters.none { it.equals(candidate, ignoreCase = true) }
                      }
                      if (additions.isNotEmpty()) {
                        containsFilters = containsFilters + additions
                      }
                      customContainsInput = ""
                    },
                    shape = tokens.chipShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                  ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add", modifier = Modifier.size(18.dp))
                  }
                }
                Text(
                  text = "Comma-separated. Any one phrase can match.",
                  modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                )
                }
              }
            }

            // 3. Require Dollar Amount toggle
            Surface(
              shape = tokens.cardShape,
              color = tokens.cardColor,
              border = tokens.cardBorder(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { requireDollarAmount = !requireDollarAmount }
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                  Text(
                    text = "Require a dollar amount",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary,
                  )
                  Text(
                    text = "Matches any $, CAD, or USD amount without locking to one exact price.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                  )
                }
                Switch(
                  checked = requireDollarAmount,
                  onCheckedChange = { requireDollarAmount = it },
                  colors = SwitchDefaults.colors(
                    checkedThumbColor = colorScheme.onPrimary,
                    checkedTrackColor = colorScheme.primary,
                  ),
                )
              }
            }

            // 4. Optional Exclude keywords
            Surface(
              shape = tokens.cardShape,
              color = tokens.cardColor,
              border = tokens.cardBorder(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Exclude words (Optional)",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = tokens.textPrimary,
                )
                val quickExcludes = listOf("refund", "declined", "verification code")
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  quickExcludes.forEach { preset ->
                    val active = excludesFilters.any { it.equals(preset, ignoreCase = true) }
                    WizardSelectableChip(
                      label = "Not \"$preset\"",
                      selected = active,
                      onClick = {
                        excludesFilters = if (active) {
                          excludesFilters.filterNot { it.equals(preset, ignoreCase = true) }
                        } else {
                          excludesFilters + preset
                        }
                      }
                    )
                  }
                  excludesFilters
                    .filter { ex -> quickExcludes.none { it.equals(ex, ignoreCase = true) } }
                    .forEach { customEx ->
                      WizardSelectableChip(
                        label = "Not \"$customEx\" ×",
                        selected = true,
                        onClick = {
                          excludesFilters = excludesFilters.filterNot { it.equals(customEx, ignoreCase = true) }
                        }
                      )
                    }
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedTextField(
                    value = customExcludesInput,
                    onValueChange = { customExcludesInput = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Exclude phrase") },
                    singleLine = true,
                    shape = tokens.chipShape,
                  )
                  OutlinedButton(
                    enabled = customExcludesInput.trim().isNotEmpty(),
                    onClick = {
                      val phrases = NotificationRule.splitFilterPhrase(customExcludesInput)
                      val additions = phrases.filter { candidate ->
                        excludesFilters.none { it.equals(candidate, ignoreCase = true) }
                      }
                      if (additions.isNotEmpty()) {
                        excludesFilters = excludesFilters + additions
                      }
                      customExcludesInput = ""
                    },
                    shape = tokens.chipShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                  ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add exclusion", modifier = Modifier.size(18.dp))
                  }
                }
                Text(
                  text = "Comma-separated. Any one phrase can match.",
                  modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                )
                }
              }
            }

            // Live sample verification pill
            WizardLiveMatchBanner(
              matchesSample = matchesSample,
              detectedAmount = detectedSampleAmount,
            )
          }

          2 -> {
            Text(
              text = "Choose what Watchtower does when matched",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary,
            )

            WizardActionChoiceCard(
              title = "Log as Expense",
              subtitle = "Automatically deducts parsed dollar amount (or sends to Inbox if no amount)",
              selected = selectedAction == NotificationActionType.EXPENSE,
              onClick = {
                selectedAction = NotificationActionType.EXPENSE
                if (selectedAccountId == null) {
                  selectedAccountId = accounts.firstOrNull { it.role == AccountRole.WANTS }?.id
                    ?: accounts.firstOrNull()?.id
                }
              }
            )
            WizardActionChoiceCard(
              title = "Log as Income",
              subtitle = "Automatically adds parsed dollar amount to your chosen account",
              selected = selectedAction == NotificationActionType.INCOME,
              onClick = {
                selectedAction = NotificationActionType.INCOME
                if (selectedAccountId == null) {
                  selectedAccountId = accounts.firstOrNull { it.role == AccountRole.NEEDS }?.id
                    ?: accounts.firstOrNull()?.id
                }
              }
            )
            WizardActionChoiceCard(
              title = "Send to Inbox for Review",
              subtitle = "Posts a Cadence confirmation alert so you approve before logging",
              selected = selectedAction == NotificationActionType.INBOX,
              onClick = { selectedAction = NotificationActionType.INBOX }
            )
            WizardActionChoiceCard(
              title = "Ignore",
              subtitle = "Silently skip matching notifications without logging",
              selected = selectedAction == NotificationActionType.IGNORE,
              onClick = { selectedAction = NotificationActionType.IGNORE }
            )

            if (selectedAction != NotificationActionType.IGNORE && accounts.isNotEmpty()) {
              Surface(
                shape = tokens.cardShape,
                color = tokens.cardColor,
                border = tokens.cardBorder(),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    text = "Target account",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    accounts.forEach { acc ->
                      WizardSelectableChip(
                        label = acc.name,
                        selected = selectedAccountId == acc.id,
                        onClick = { selectedAccountId = acc.id }
                      )
                    }
                  }

                  if (scopedCategories.isNotEmpty()) {
                    HorizontalDivider(color = tokens.dividerColor)
                    Text(
                      text = "Default category (Optional)",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = tokens.textPrimary,
                    )
                    FlowRow(
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      WizardSelectableChip(
                        label = "Auto / Default",
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null }
                      )
                      scopedCategories.forEach { cat ->
                        WizardSelectableChip(
                          label = cat.name,
                          selected = selectedCategoryId == cat.id,
                          onClick = { selectedCategoryId = cat.id }
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          else -> {
            val accountName = accounts.firstOrNull { it.id == selectedAccountId }?.name
            val categoryName = categories.firstOrNull { it.id == selectedCategoryId }?.name
            val summarySentence = buildWizardRuleSentence(
              appNames = resolvedAppLabels,
              contains = containsFilters,
              excludes = excludesFilters,
              requireDollar = requireDollarAmount,
              action = selectedAction,
              accountName = accountName,
              categoryName = categoryName,
            )

            Surface(
              shape = tokens.cardShape,
              color = tokens.cardColor,
              border = tokens.cardBorder(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Rule Summary",
                  style = MaterialTheme.typography.labelLarge,
                  color = colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = summarySentence,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = tokens.textPrimary,
                )
              }
            }

            WizardLiveMatchBanner(
              matchesSample = matchesSample,
              detectedAmount = detectedSampleAmount,
              simulationDetail = buildSimulationDetail(
                matchesSample = matchesSample,
                detectedAmount = detectedSampleAmount,
                action = selectedAction,
                accountName = accountName,
                categoryName = categoryName,
              ),
            )
          }
        }
      }

      // Bottom navigation bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(colorScheme.background)
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (step > 1) {
          OutlinedButton(
            onClick = { step -= 1 },
            modifier = Modifier
              .weight(1f)
              .height(52.dp),
            shape = tokens.buttonShape,
          ) {
            Text("Back", fontWeight = FontWeight.SemiBold)
          }
        }
        Button(
          onClick = {
            if (step < 3) {
              step += 1
            } else {
              val savedRule = NotificationRule(
                id = UUID.randomUUID().toString(),
                enabled = true,
                packageName = selectedPackages.firstOrNull(),
                appLabel = resolvedAppLabels.firstOrNull(),
                packageNames = selectedPackages,
                appLabels = resolvedAppLabels,
                containsFilters = NotificationRule.splitFilterPhrases(containsFilters),
                excludesFilters = NotificationRule.splitFilterPhrases(excludesFilters),
                requireDollarAmount = requireDollarAmount,
                actionType = selectedAction,
                defaultAccountId = if (selectedAction == NotificationActionType.IGNORE) null else selectedAccountId,
                defaultCategoryId = if (selectedAction == NotificationActionType.IGNORE) null else selectedCategoryId?.takeIf { id -> categories.any { it.id == id } },
                createdAtMillis = System.currentTimeMillis(),
              )
              onSave(savedRule)
            }
          },
          modifier = Modifier
            .weight(2f)
            .height(52.dp),
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
          ),
        ) {
          Text(
            text = if (step < 3) "Next" else "Save rule",
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
          )
        }
      }
    }
  }
}

@Composable
private fun WizardSampleNotificationBanner(
  item: RecentNotificationItem,
  detectedAmount: Double?,
  icon: ImageBitmap?,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val timeText = remember(item.timestampMillis) {
    val formatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())
    Instant.ofEpochMilli(item.timestampMillis).atZone(ZoneId.systemDefault()).format(formatter)
  }

  Surface(
    shape = tokens.cardShape,
    color = colorScheme.primary.copy(alpha = 0.10f),
    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (icon != null) {
          Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier
              .size(24.dp)
              .clip(RoundedCornerShape(6.dp)),
          )
        } else {
          Box(
            modifier = Modifier
              .size(24.dp)
              .clip(CircleShape)
              .background(colorScheme.primary.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Filled.NotificationsActive,
              contentDescription = null,
              tint = colorScheme.primary,
              modifier = Modifier.size(14.dp),
            )
          }
        }
        Text(
          text = "Sample · ${item.appLabel.ifBlank { item.packageName }}",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (detectedAmount != null) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = tokens.statusGreen.copy(alpha = 0.18f),
          ) {
            Text(
              text = String.format(Locale.US, "$%.2f", detectedAmount),
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = tokens.statusGreen,
            )
          }
        }
        Text(
          text = timeText,
          style = MaterialTheme.typography.labelSmall,
          color = tokens.textSecondary,
        )
      }
      if (item.title.isNotBlank()) {
        Text(
          text = item.title,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          color = tokens.textPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (item.body.isNotBlank()) {
        Text(
          text = item.body,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun WizardSelectableChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  Surface(
    modifier = Modifier
      .clip(tokens.chipShape)
      .clickable { onClick() },
    shape = tokens.chipShape,
    color = if (selected) colorScheme.primary.copy(alpha = 0.18f) else colorScheme.surfaceVariant.copy(alpha = 0.55f),
    border = tokens.chipBorder(selected = selected),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (selected) {
        Icon(
          imageVector = Icons.Filled.Check,
          contentDescription = null,
          tint = colorScheme.primary,
          modifier = Modifier.size(15.dp),
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = if (selected) colorScheme.primary else tokens.textPrimary,
      )
    }
  }
}

@Composable
private fun WizardActionChoiceCard(
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onClick() },
    shape = tokens.cardShape,
    color = if (selected) colorScheme.primary.copy(alpha = 0.14f) else tokens.cardColor,
    border = tokens.chipBorder(selected = selected),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary,
        )
      }
      if (selected) {
        Icon(
          imageVector = Icons.Filled.Check,
          contentDescription = null,
          tint = colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun WizardLiveMatchBanner(
  matchesSample: Boolean,
  detectedAmount: Double?,
  simulationDetail: String? = null,
) {
  val tokens = CadenceTheme.tokens
  val statusColor = if (matchesSample) tokens.statusGreen else tokens.statusAmber
  val headline = if (matchesSample) {
    if (detectedAmount != null) {
      String.format(Locale.US, "Matches sample notification · Parsed $%.2f", detectedAmount)
    } else {
      "Matches sample notification"
    }
  } else {
    "Current filters do not match this sample notification"
  }

  Surface(
    shape = tokens.cardShape,
    color = statusColor.copy(alpha = 0.14f),
    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = if (matchesSample) Icons.Filled.Check else Icons.Filled.Warning,
        contentDescription = null,
        tint = statusColor,
        modifier = Modifier.size(20.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = headline,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          color = statusColor,
        )
        if (!simulationDetail.isNullOrBlank()) {
          Text(
            text = simulationDetail,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textPrimary,
          )
        }
      }
    }
  }
}

private fun buildWizardRuleSentence(
  appNames: List<String>,
  contains: List<String>,
  excludes: List<String>,
  requireDollar: Boolean,
  action: NotificationActionType,
  accountName: String?,
  categoryName: String?,
): String {
  val appPart = if (appNames.isEmpty()) "any app" else appNames.joinToString(", ")
  val filterParts = buildList {
    if (requireDollar) add("has a dollar amount")
    NotificationRule.splitFilterPhrases(contains).forEach { add("contains \"$it\"") }
    NotificationRule.splitFilterPhrases(excludes).forEach { add("doesn't contain \"$it\"") }
  }
  val filterPart = if (filterParts.isEmpty()) "contains anything" else filterParts.joinToString(" and ")
  val destSuffix = listOfNotNull(accountName, categoryName).joinToString(" · ")
    .let { if (it.isNotEmpty()) " ($it)" else "" }

  val actionPart = when (action) {
    NotificationActionType.EXPENSE -> "log as expense$destSuffix"
    NotificationActionType.INCOME -> "log as income$destSuffix"
    NotificationActionType.INBOX,
    NotificationActionType.DMZ_TALLY,
    NotificationActionType.WIZARD_BILL -> "send to inbox$destSuffix"
    NotificationActionType.IGNORE -> "ignore"
  }
  return "When I get a notification from $appPart that $filterPart, then $actionPart."
}

private fun buildSimulationDetail(
  matchesSample: Boolean,
  detectedAmount: Double?,
  action: NotificationActionType,
  accountName: String?,
  categoryName: String?,
): String {
  if (!matchesSample) {
    return "Adjust Step 1 filters if you want future alerts like this sample to match."
  }
  val amtStr = detectedAmount?.let { String.format(Locale.US, "$%.2f", it) }
  val dest = listOfNotNull(accountName, categoryName).joinToString(" · ").ifBlank { "default account" }
  return when (action) {
    NotificationActionType.EXPENSE -> if (amtStr != null) {
      "Sample outcome: Auto-logs $amtStr Expense to $dest."
    } else {
      "Sample outcome: No dollar amount detected in sample, so Watchtower holds it in Inbox for review."
    }
    NotificationActionType.INCOME -> if (amtStr != null) {
      "Sample outcome: Auto-logs $amtStr Income to $dest."
    } else {
      "Sample outcome: No dollar amount detected in sample, so Watchtower holds it in Inbox for review."
    }
    NotificationActionType.INBOX,
    NotificationActionType.DMZ_TALLY,
    NotificationActionType.WIZARD_BILL -> "Sample outcome: Sends alert to Cadence Inbox for confirmation."
    NotificationActionType.IGNORE -> "Sample outcome: Silently ignored without logging."
  }
}
