package com.example.domain

import com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService
import com.example.data.LocalJsonRepository
import com.example.data.RecentNotificationStore
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.BudgetData
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.CaughtNotification
import com.example.model.CaughtNotificationOrigin
import com.example.model.NotificationActionType
import com.example.model.NotificationRule
import com.example.model.RecentNotificationItem
import com.example.model.TransactionType
import com.example.model.WatchtowerHistoryEntry
import com.example.model.WatchtowerOutcome
import com.example.model.WatchtowerRuleReplayPreview
import com.example.util.WizardWatchFormatter
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

enum class WatchtowerMatchStage {
  DISABLED,
  APP_MISMATCH,
  MISSING_CURRENCY_AMOUNT,
  MISSING_CONTAINS,
  BLOCKED_BY_EXCLUDES,
  MATCHED,
}

data class WatchtowerEvaluationResult(
  val matchedRule: NotificationRule?,
  val parsedAmount: Double?,
  val outcome: WatchtowerOutcome,
)

data class WatchtowerCategorizationResult(
  val parsedAmount: Double?,
  val amountCents: Long,
  val transactionType: TransactionType,
  val inferredActionType: NotificationActionType,
  val normalizedMerchantOrSender: String,
  val targetAccountId: String?,
  val targetCategoryId: String?,
)

data class WatchtowerListenerPipelineResult(
  val ruleHandled: Boolean,
  val matchedRuleId: String? = null,
  val outcome: WatchtowerOutcome = WatchtowerOutcome.SKIPPED,
  val stage1Signal: Stage1FinanceSignal = Stage1FinanceSignal.NONE,
  val autoParkedItem: CaughtNotification? = null,
  val inboxAlertItem: CaughtNotification? = null,
  val recentSnapshot: List<RecentNotificationItem> = emptyList(),
  val skippedByGate: Boolean = false,
)

object WatchtowerRuleEngine {

  const val MAX_HISTORY_ENTRIES = 100

  private val DOLLAR_STRIP_REGEX = Regex(
    """(?i)(?:(?:\$|CAD\s*|USD\s*)\s*[0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)|(?:[0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?\s*(?:CAD|USD))"""
  )

  private val CARD_TRAILER_REGEX = Regex(
    """(?i)\b(?:on|using|with|for|via|from|to)?\s*(?:credit\s+|debit\s+|visa\s+|mastercard\s+)?(?:card|acct|account)\s*(?:ending(?:\s+in)?|#|\*+|x+)?\s*[0-9*xX-]{2,8}\b.*$"""
  )

  private val POS_PREFIX_REGEX = Regex(
    """(?i)^(?:pos\s+purchase\s*[-:]?\s*|pos\s+|sq\s*\*\s*|tst\s*\*\s*|sp\s*\*\s*|amzn\s+mktp\s*[a-z]{0,2}\*?\s*)"""
  )

  private val GENERIC_ALERT_TITLES = setOf(
    "alert",
    "bank alert",
    "card alert",
    "card purchase",
    "purchase",
    "purchase alert",
    "transaction",
    "transaction alert",
    "payment",
    "payment alert",
    "tap payment",
    "account alert",
    "account notice",
    "notice",
    "notification",
    "new message",
    "direct deposit",
    "deposit alert",
    "interac e-transfer",
    "e-transfer",
    "security alert",
  )

  private val GENERIC_ALERT_TITLE_REGEX = Regex(
    """(?i)^(?:credit\s+|debit\s+|visa\s+|mastercard\s+|amex\s+|bank\s+|card\s+|account\s+|purchase\s+|transaction\s+|payment\s+|security\s+|deposit\s+|interac\s+|mobile\s+|online\s+|new\s+)+(?:alert|alerts|notice|notification|update|message|activity|summary)$"""
  )

  private val TRAILING_COUNTERPARTY_NOISE_REGEX = Regex(
    """(?i)\s+\b(?:checkout|purchase|payment|transaction)\b.*$"""
  )

  private val COUNTERPARTY_EXTRACT_REGEX = Regex(
    """(?i)\b(?:at|from|merchant:?)\s+([A-Za-z0-9][A-Za-z0-9&'./\-\s]{1,48})"""
  )

  private val EXPENSE_DIRECTION_CUES = listOf(
    "spent",
    "purchased",
    "purchase",
    "charged",
    "paid",
    "payment of",
    "payment to",
    "pos purchase",
    "interac purchase",
    "tap payment",
    "debit",
    "withdrawal",
    "auto-pay",
    "autopay",
    "pre-authorized",
    "billed",
    "bill due",
    "invoice due",
    "order",
    "checkout",
    "sent to",
    "transfer to",
  )

  private val INCOME_DIRECTION_CUES = listOf(
    "deposited",
    "direct deposit",
    "deposit from",
    "payroll",
    "salary",
    "paycheque",
    "paycheck",
    "refunded",
    "refund of",
    "refund",
    "reimbursement",
    "cashback",
    "money received",
    "sent you",
    "credited to",
    "tax credit",
    "benefit",
    "benefits",
    "dividend",
  )

  private data class CategoryConceptRule(
    val bucketParentId: String,
    val targetSubcategoryNames: List<String>,
    val keywords: List<String>,
  )

  private val EXPENSE_CONCEPT_RULES = listOf(
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_NEEDS_ID,
      targetSubcategoryNames = listOf("groceries", "grocery", "supermarket", "food"),
      keywords = listOf(
        "groceries", "grocery", "supermarket", "loblaws", "no frills", "nofrills",
        "metro", "sobeys", "freshco", "food basics", "safeway", "whole foods",
        "costco", "farm boy", "superstore", "produce",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_NEEDS_ID,
      targetSubcategoryNames = listOf("bills", "bill", "utilities", "utility", "internet", "phone", "insurance"),
      keywords = listOf(
        "hydro", "electricity", "electric bill", "water bill", "gas bill", "utility",
        "utilities", "internet", "telecom", "rogers", "bell", "telus", "fido", "koodo",
        "insurance", "property tax", "bill payment", "monthly bill", "statement due",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_NEEDS_ID,
      targetSubcategoryNames = listOf("car", "auto", "gas", "fuel", "transit", "transport", "transportation"),
      keywords = listOf(
        "petro", "petro-canada", "esso", "shell", "chevron", "husky", "ultramar",
        "gas station", "fuel", "parking", "presto", "transit", "mechanic", "auto repair",
        "oil change", "toll",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_NEEDS_ID,
      targetSubcategoryNames = listOf("house", "home", "housing", "rent", "mortgage"),
      keywords = listOf(
        "rent", "mortgage", "condo fee", "landlord", "home depot", "rona",
        "lowe's", "lowes", "hardware", "plumber", "electrician",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_NEEDS_ID,
      targetSubcategoryNames = listOf("health", "pharmacy", "medical", "other"),
      keywords = listOf(
        "pharmacy", "shoppers drug mart", "rexall", "prescription", "dental",
        "dentist", "clinic", "optometrist", "medical",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_WANTS_ID,
      targetSubcategoryNames = listOf("online shopping", "shopping", "retail"),
      keywords = listOf(
        "amazon", "amzn", "ebay", "etsy", "aliexpress", "temu", "shein",
        "shopify", "online order", "order shipped", "checkout",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_WANTS_ID,
      targetSubcategoryNames = listOf("dining", "coffee", "restaurants", "takeout", "eating out", "food"),
      keywords = listOf(
        "starbucks", "tim hortons", "second cup", "cafe", "coffee", "espresso",
        "bakery", "bistro", "restaurant", "pizza", "sushi", "burger", "doordash",
        "uber eats", "ubereats", "skip the dishes", "skipthedishes", "diner", "pub",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_WANTS_ID,
      targetSubcategoryNames = listOf("entertainment", "subscriptions", "games", "gaming", "media", "movies"),
      keywords = listOf(
        "netflix", "spotify", "disney", "youtube", "apple.com/bill", "steam",
        "playstation", "xbox", "nintendo", "cinema", "cineplex", "concert",
      ),
    ),
  )

  private val INCOME_CONCEPT_RULES = listOf(
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_INCOME_ID,
      targetSubcategoryNames = listOf("paypal"),
      keywords = listOf("paypal"),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_INCOME_ID,
      targetSubcategoryNames = listOf("benefits", "benefit", "government"),
      keywords = listOf(
        "benefit", "benefits", "gst", "hst", "tax credit", "canada child",
        "cpp", "oas", "employment insurance", "government of canada", "rebate",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_INCOME_ID,
      targetSubcategoryNames = listOf("payroll", "salary", "paycheque", "wages", "work", "misc"),
      keywords = listOf(
        "payroll", "salary", "paycheque", "paycheck", "wages", "direct deposit",
      ),
    ),
    CategoryConceptRule(
      bucketParentId = SettingsManager.CATEGORY_PARENT_INCOME_ID,
      targetSubcategoryNames = listOf("refunds", "refund", "transfers", "misc"),
      keywords = listOf(
        "refund", "refunded", "reimbursement", "cashback", "e-transfer", "etransfer", "dividend",
      ),
    ),
  )

  private val GENERIC_SUBCATEGORY_NAMES = setOf("other", "misc", "miscellaneous", "general", "none")

  /**
   * Evaluates a single [NotificationRule] in strict short-circuit order:
   * 1. Enabled check
   * 2. App match (case-insensitive)
   * 3. Currency / dollar-amount check (if enabled)
   * 4. Case-insensitive "contains" phrase filters (if set)
   * 5. Case-insensitive "excludes" phrase filters (if set — blocks match if any excluded phrase matches)
   */
  fun evaluateMatchStage(
    rule: NotificationRule,
    packageName: String,
    title: String,
    body: String,
    preParsedAmount: Double? = null,
    hasPreParsedAmount: Boolean = false,
  ): WatchtowerMatchStage {
    if (!rule.enabled) return WatchtowerMatchStage.DISABLED

    // 1. App match
    val packages = rule.effectivePackageNames()
    if (packages.isNotEmpty()) {
      val cleanPkg = packageName.trim()
      if (packages.none { it.trim().equals(cleanPkg, ignoreCase = true) }) {
        return WatchtowerMatchStage.APP_MISMATCH
      }
    }

    val combinedText = "$title $body"

    // 2. Currency / amount check (if enabled)
    if (rule.requireDollarAmount) {
      val amount = if (hasPreParsedAmount) {
        preParsedAmount
      } else {
        CadenceNotificationListenerService.extractParsedAmount(combinedText)
      }
      if (amount == null || !amount.isFinite() || amount <= 0.0) {
        return WatchtowerMatchStage.MISSING_CURRENCY_AMOUNT
      }
    }

    // 3. Contains check (if set, case-insensitive across all normalized phrases)
    val containsPhrases = rule.effectiveContainsFilters()
    for (phrase in containsPhrases) {
      if (!combinedText.contains(phrase, ignoreCase = true)) {
        return WatchtowerMatchStage.MISSING_CONTAINS
      }
    }

    // 4. Excludes check (if set, case-insensitive — any match blocks trigger)
    val excludesPhrases = rule.effectiveExcludesFilters()
    for (phrase in excludesPhrases) {
      if (combinedText.contains(phrase, ignoreCase = true)) {
        return WatchtowerMatchStage.BLOCKED_BY_EXCLUDES
      }
    }

    return WatchtowerMatchStage.MATCHED
  }

  fun matches(
    rule: NotificationRule,
    packageName: String,
    title: String,
    body: String,
  ): Boolean = evaluateMatchStage(
    rule = rule,
    packageName = packageName,
    title = title,
    body = body,
  ) == WatchtowerMatchStage.MATCHED

  internal fun matchesWithParsedAmount(
    rule: NotificationRule,
    packageName: String,
    title: String,
    body: String,
    parsedAmount: Double?,
  ): Boolean = evaluateMatchStage(
    rule = rule,
    packageName = packageName,
    title = title,
    body = body,
    preParsedAmount = parsedAmount,
    hasPreParsedAmount = true,
  ) == WatchtowerMatchStage.MATCHED

  internal fun evaluateWithParsedAmount(
    rules: List<NotificationRule>,
    packageName: String,
    title: String,
    body: String,
    parsedAmount: Double?,
  ): WatchtowerEvaluationResult {
    val matchedRule = rules.firstOrNull {
      matchesWithParsedAmount(it, packageName, title, body, parsedAmount)
    }
    if (matchedRule == null) {
      return WatchtowerEvaluationResult(
        matchedRule = null,
        parsedAmount = parsedAmount,
        outcome = WatchtowerOutcome.SKIPPED,
      )
    }

    val outcome = when (matchedRule.actionType) {
      NotificationActionType.EXPENSE -> WatchtowerOutcome.EXPENSE
      NotificationActionType.INCOME -> WatchtowerOutcome.INCOME
      NotificationActionType.INBOX,
      NotificationActionType.DMZ_TALLY,
      NotificationActionType.WIZARD_BILL -> WatchtowerOutcome.INBOX
      NotificationActionType.IGNORE -> WatchtowerOutcome.IGNORED
    }

    return WatchtowerEvaluationResult(
      matchedRule = matchedRule,
      parsedAmount = parsedAmount,
      outcome = outcome,
    )
  }

  /**
   * Shared Watchtower auto-categorization pass used across rule matches, Stage-1 parked items,
   * Rule Wizard prefills, and one-time logging handoffs:
   * - Extracts dollar/currency amount once (or reuses [preParsedAmount])
   * - Normalizes merchant/sender label
   * - Classifies direction ([TransactionType.EXPENSE] vs [TransactionType.INCOME])
   * - Resolves an active [Account] and active role-scoped [Category] under Needs, Wants, or Income,
   *   guarding against stale/deleted category IDs with a deterministic fallback.
   */
  fun categorizeNotification(
    accounts: List<Account>,
    categories: List<Category>,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    preParsedAmount: Double? = null,
    hasPreParsedAmount: Boolean = false,
    forcedActionType: NotificationActionType? = null,
    preferredAccountId: String? = null,
    preferredCategoryId: String? = null,
  ): WatchtowerCategorizationResult {
    val combinedText = "$title $body".trim()
    val rawAmount = if (hasPreParsedAmount) {
      preParsedAmount
    } else {
      preParsedAmount ?: CadenceNotificationListenerService.extractParsedAmount(combinedText)
    }
    val validAmount = rawAmount?.takeIf { it.isFinite() && it > 0.0 }
    val amountCents = validAmount?.let { (it * 100.0).roundToLong() }?.coerceAtLeast(0L) ?: 0L

    val inferredAction = when (forcedActionType) {
      NotificationActionType.INCOME -> NotificationActionType.INCOME
      NotificationActionType.EXPENSE -> NotificationActionType.EXPENSE
      else -> inferDirectionAction(title = title, body = body)
    }
    val txType = if (inferredAction == NotificationActionType.INCOME) {
      TransactionType.INCOME
    } else {
      TransactionType.EXPENSE
    }

    val normalizedLabel = normalizeMerchantOrSender(
      title = title,
      body = body,
      appLabel = appLabel,
      packageName = packageName,
    )

    val validPreferredAccount = preferredAccountId?.let { id ->
      accounts.firstOrNull { it.id == id }
    }
    val targetKind = if (txType == TransactionType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
    val validPreferredCategory = preferredCategoryId?.let { id ->
      categories.firstOrNull { it.id == id && it.kind == targetKind }
    }

    val searchCorpus = "$title $body $appLabel".lowercase(Locale.ROOT)
    val matchedConcept = matchBestCategoryConcept(
      searchCorpus = searchCorpus,
      categories = categories,
      txType = txType,
    )

    // Resolve target account cleanly
    val targetAccount = when {
      validPreferredAccount != null -> validPreferredAccount
      txType == TransactionType.INCOME -> {
        accounts.firstOrNull { it.role == AccountRole.NEEDS } ?: accounts.firstOrNull()
      }
      else -> {
        val preferredBucketRole = CategoryAccountPolicy.roleForCategory(validPreferredCategory)
          ?: CategoryAccountPolicy.roleForBucketParentId(matchedConcept?.bucketParentId)
        accounts.firstOrNull { it.role == preferredBucketRole } ?: accounts.firstOrNull()
      }
    }

    // Resolve target category strictly within active scoped categories for (accountRole, txType),
    // guarding against stale/deleted category IDs with deterministic fallback.
    val resolvedCategoryId = if (categories.isEmpty()) {
      null
    } else {
      val effectiveRole = targetAccount?.role ?: when {
        txType == TransactionType.INCOME -> AccountRole.NEEDS
        else -> CategoryAccountPolicy.roleForBucketParentId(matchedConcept?.bucketParentId)
      }
      val scoped = BudgetEntryRules.scopedCategories(
        allCategories = categories,
        accountRole = effectiveRole,
        transactionType = txType,
      )
      val activePreferredInScope = validPreferredCategory?.takeIf { pref ->
        scoped.any { it.id == pref.id }
      }
      val conceptMatchedInScope = resolveCategoryInScope(
        scopedCategories = scoped,
        searchCorpus = searchCorpus,
        concept = matchedConcept,
      )
      activePreferredInScope?.id
        ?: conceptMatchedInScope?.id
        ?: BudgetEntryRules.defaultCategoryId(
          allCategories = categories,
          accountRole = effectiveRole,
          transactionType = txType,
        )
        ?: categories.firstOrNull { it.kind == targetKind && it.parentId == null }?.id
        ?: categories.firstOrNull { it.kind == targetKind }?.id
    }

    return WatchtowerCategorizationResult(
      parsedAmount = validAmount,
      amountCents = amountCents,
      transactionType = txType,
      inferredActionType = inferredAction,
      normalizedMerchantOrSender = normalizedLabel,
      targetAccountId = targetAccount?.id,
      targetCategoryId = resolvedCategoryId,
    )
  }

  fun inferDirectionAction(title: String, body: String): NotificationActionType {
    val lower = "$title $body".lowercase(Locale.ROOT)
    // Mask "credit card" so "credit" inside "credit card" never triggers false income signals
    val sanitized = lower.replace("credit card", "card")

    val incomeHits = INCOME_DIRECTION_CUES.count { cue -> matchesWordOrPhrase(sanitized, cue) } +
      if (Regex("""\b(?:received|deposit)\b""").containsMatchIn(sanitized) &&
        !Regex("""\b(?:sent to|paid|charged|spent)\b""").containsMatchIn(sanitized)
      ) 1 else 0

    val expenseHits = EXPENSE_DIRECTION_CUES.count { cue -> matchesWordOrPhrase(sanitized, cue) }

    return if (incomeHits > 0 && incomeHits > expenseHits) {
      NotificationActionType.INCOME
    } else {
      NotificationActionType.EXPENSE
    }
  }

  fun normalizeMerchantOrSender(
    title: String,
    body: String,
    appLabel: String,
    packageName: String,
  ): String {
    val cleanedAppLabel = appLabel.trim()
    val rawTitleNoPrefix = if (cleanedAppLabel.isNotEmpty()) {
      WizardWatchFormatter.stripSenderPrefix(cleanedAppLabel, title)
    } else {
      title.trim()
    }
    val cleanedTitle = cleanLabelText(rawTitleNoPrefix)
    val titleLower = cleanedTitle.lowercase(Locale.ROOT)
    val isShortCodeOrDigits = cleanedTitle.isNotEmpty() && cleanedTitle.all { it.isDigit() || it == '-' || it == '+' }
    val isGenericTitle = cleanedTitle.isEmpty() ||
      isShortCodeOrDigits ||
      titleLower in GENERIC_ALERT_TITLES ||
      GENERIC_ALERT_TITLE_REGEX.matches(cleanedTitle) ||
      (cleanedAppLabel.isNotEmpty() && cleanedTitle.equals(cleanedAppLabel, ignoreCase = true))

    if (!isGenericTitle) {
      return cleanedTitle.take(80)
    }

    // Try extracting counterparty ("at <Merchant>" or "from <Sender>") from body when title is generic
    val strippedBody = CARD_TRAILER_REGEX.replace(DOLLAR_STRIP_REGEX.replace(body, " "), " ")
    val match = COUNTERPARTY_EXTRACT_REGEX.find(strippedBody)
    if (match != null) {
      val rawCounterparty = match.groupValues[1]
        .substringBefore(" on ")
        .substringBefore(" for ")
        .substringBefore(" (")
        .substringBefore(", ")
      val withoutTrailingNoise = TRAILING_COUNTERPARTY_NOISE_REGEX.replace(rawCounterparty, "")
      val extracted = cleanLabelText(withoutTrailingNoise)
      if (
        extracted.length >= 2 &&
        extracted.lowercase(Locale.ROOT) !in GENERIC_ALERT_TITLES &&
        !GENERIC_ALERT_TITLE_REGEX.matches(extracted)
      ) {
        return extracted.take(80)
      }
    }

    return cleanedTitle
      .ifBlank { cleanLabelText(cleanedAppLabel) }
      .ifBlank { packageName.trim() }
      .take(80)
  }

  private fun cleanLabelText(raw: String): String {
    if (raw.isBlank()) return ""
    val withoutMoney = DOLLAR_STRIP_REGEX.replace(raw, " ")
    val withoutCard = CARD_TRAILER_REGEX.replace(withoutMoney, " ")
    val withoutPos = POS_PREFIX_REGEX.replace(withoutCard.trim(), "")
    return withoutPos
      .replace(Regex("""\s+"""), " ")
      .trim(' ', '-', ':', '·', '|', '.', ',')
  }

  private data class MatchedConcept(
    val bucketParentId: String,
    val directCategory: Category? = null,
    val conceptRule: CategoryConceptRule? = null,
  )

  private fun matchBestCategoryConcept(
    searchCorpus: String,
    categories: List<Category>,
    txType: TransactionType,
  ): MatchedConcept? {
    val targetKind = if (txType == TransactionType.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE

    // 1. Direct match against active user/starter subcategory names (excluding generic "Other"/"Misc")
    val activeSubcategories = SettingsManager.sortSubcategories(
      categories.filter { it.kind == targetKind && it.parentId != null }
    )
    val directHit = activeSubcategories
      .filter { it.name.trim().lowercase(Locale.ROOT) !in GENERIC_SUBCATEGORY_NAMES }
      .sortedByDescending { it.name.length }
      .firstOrNull { subcat ->
        matchesWordOrPhrase(searchCorpus, subcat.name.trim().lowercase(Locale.ROOT))
      }
    if (directHit != null) {
      val bucket = directHit.parentId ?: if (txType == TransactionType.INCOME) {
        SettingsManager.CATEGORY_PARENT_INCOME_ID
      } else {
        SettingsManager.CATEGORY_PARENT_WANTS_ID
      }
      return MatchedConcept(bucketParentId = bucket, directCategory = directHit)
    }

    // 2. Semantic concept keyword rules
    val rules = if (txType == TransactionType.INCOME) INCOME_CONCEPT_RULES else EXPENSE_CONCEPT_RULES
    var bestRule: CategoryConceptRule? = null
    var bestScore = 0
    for (rule in rules) {
      val score = rule.keywords.count { kw -> matchesWordOrPhrase(searchCorpus, kw) }
      if (score > bestScore) {
        bestScore = score
        bestRule = rule
      }
    }
    return bestRule?.let {
      MatchedConcept(bucketParentId = it.bucketParentId, conceptRule = it)
    }
  }

  private fun resolveCategoryInScope(
    scopedCategories: List<Category>,
    searchCorpus: String,
    concept: MatchedConcept?,
  ): Category? {
    if (scopedCategories.isEmpty()) return null
    val scopedSubcategories = scopedCategories.filter { it.parentId != null }

    // 1. Direct subcategory name match within active scoped categories
    val directInScope = scopedSubcategories
      .filter { it.name.trim().lowercase(Locale.ROOT) !in GENERIC_SUBCATEGORY_NAMES }
      .sortedByDescending { it.name.length }
      .firstOrNull { subcat ->
        matchesWordOrPhrase(searchCorpus, subcat.name.trim().lowercase(Locale.ROOT))
      }
    if (directInScope != null) return directInScope

    // 2. Concept target names within active scoped categories
    val conceptRule = concept?.conceptRule
    if (conceptRule != null) {
      for (candidateName in conceptRule.targetSubcategoryNames) {
        val found = scopedSubcategories.firstOrNull {
          it.name.trim().equals(candidateName, ignoreCase = true)
        }
        if (found != null) return found
      }
    }

    // 3. Also check if any concept rule inside this exact scope matches (e.g. when preferredAccount forced role)
    val scopeParentId = scopedCategories.firstOrNull { it.parentId == null }?.id
    val candidateRules = (EXPENSE_CONCEPT_RULES + INCOME_CONCEPT_RULES)
      .filter { scopeParentId == null || it.bucketParentId == scopeParentId }
    for (rule in candidateRules) {
      if (rule.keywords.any { kw -> matchesWordOrPhrase(searchCorpus, kw) }) {
        for (candidateName in rule.targetSubcategoryNames) {
          val found = scopedSubcategories.firstOrNull {
            it.name.trim().equals(candidateName, ignoreCase = true)
          }
          if (found != null) return found
        }
      }
    }

    return null
  }

  private fun matchesWordOrPhrase(lowerCorpus: String, lowerNeedle: String): Boolean {
    if (lowerNeedle.isBlank()) return false
    return if (lowerNeedle.any { !it.isLetterOrDigit() }) {
      Regex("""(?:^|[^a-z0-9])${Regex.escape(lowerNeedle)}(?:$|[^a-z0-9])""").containsMatchIn(lowerCorpus)
    } else {
      Regex("""\b${Regex.escape(lowerNeedle)}\b""").containsMatchIn(lowerCorpus)
    }
  }

  fun applyNotification(
    data: BudgetData,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    timestampMillis: Long,
  ): Pair<BudgetData, WatchtowerEvaluationResult> {
    val parsedAmount = CadenceNotificationListenerService.extractParsedAmount("$title $body")
    return applyNotificationWithParsedAmount(
      data = data,
      packageName = packageName,
      appLabel = appLabel,
      title = title,
      body = body,
      timestampMillis = timestampMillis,
      parsedAmount = parsedAmount,
    )
  }

  internal fun applyNotificationWithParsedAmount(
    data: BudgetData,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    timestampMillis: Long,
    parsedAmount: Double?,
  ): Pair<BudgetData, WatchtowerEvaluationResult> {
    val result = evaluateWithParsedAmount(
      rules = data.notificationRules,
      packageName = packageName,
      title = title,
      body = body,
      parsedAmount = parsedAmount,
    )
    return applyEvaluatedRule(
      data = data,
      result = result,
      packageName = packageName,
      appLabel = appLabel,
      title = title,
      body = body,
      timestampMillis = timestampMillis,
    )
  }

  fun unhandledRecentMatches(
    rule: NotificationRule,
    items: List<RecentNotificationItem>,
  ): List<RecentNotificationItem> {
    if (!rule.enabled) return emptyList()
    return items
      .filter { item ->
        !item.ruleHandled &&
          matchesWithParsedAmount(
            rule = rule,
            packageName = item.packageName,
            title = item.title,
            body = item.body,
            parsedAmount = item.parsedAmount,
          )
      }
      .sortedBy { it.timestampMillis }
  }

  fun replayPreview(
    rule: NotificationRule,
    items: List<RecentNotificationItem>,
  ): WatchtowerRuleReplayPreview {
    val matches = unhandledRecentMatches(rule, items)
    val totalCents = matches.sumOf { item ->
      val amount = item.parsedAmount
      if (amount != null && amount.isFinite() && amount > 0.0) {
        kotlin.math.round(amount * 100.0).toLong()
      } else {
        0L
      }
    }
    return WatchtowerRuleReplayPreview(
      ruleId = rule.id,
      matchCount = matches.size,
      totalAmountCents = totalCents,
      itemIds = matches.map { it.id },
    )
  }

  fun applySavedRuleToRecentItem(
    data: BudgetData,
    rule: NotificationRule,
    item: RecentNotificationItem,
  ): Pair<BudgetData, WatchtowerEvaluationResult> {
    val parsedAmount = item.parsedAmount
      ?: CadenceNotificationListenerService.extractParsedAmount("${item.title} ${item.body}")
    val matched = matchesWithParsedAmount(
      rule = rule,
      packageName = item.packageName,
      title = item.title,
      body = item.body,
      parsedAmount = parsedAmount,
    )
    val outcome = if (!rule.enabled || !matched) {
      WatchtowerOutcome.SKIPPED
    } else {
      when (rule.actionType) {
        NotificationActionType.EXPENSE -> WatchtowerOutcome.EXPENSE
        NotificationActionType.INCOME -> WatchtowerOutcome.INCOME
        NotificationActionType.INBOX,
        NotificationActionType.DMZ_TALLY,
        NotificationActionType.WIZARD_BILL -> WatchtowerOutcome.INBOX
        NotificationActionType.IGNORE -> WatchtowerOutcome.IGNORED
      }
    }
    val result = WatchtowerEvaluationResult(
      matchedRule = if (matched && rule.enabled) rule else null,
      parsedAmount = parsedAmount,
      outcome = outcome,
    )
    val applied = applyEvaluatedRule(
      data = data,
      result = result,
      packageName = item.packageName,
      appLabel = item.appLabel,
      title = item.title,
      body = item.body,
      timestampMillis = item.timestampMillis,
    )
    val clearedParked = applied.first.copy(
      caughtNotifications = applied.first.caughtNotifications.filterNot { caught ->
        caught.isStage1Parked &&
          !caught.handled &&
          RecentNotificationStore.contentSignature(
            caught.packageName,
            caught.rawTitle,
            caught.rawBody,
          ) == RecentNotificationStore.contentSignature(
            item.packageName,
            item.title,
            item.body,
          )
      },
    )
    return Pair(clearedParked, applied.second)
  }

  private fun applyEvaluatedRule(
    data: BudgetData,
    result: WatchtowerEvaluationResult,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    timestampMillis: Long,
  ): Pair<BudgetData, WatchtowerEvaluationResult> {
    val rule = result.matchedRule

    val historyEntry = WatchtowerHistoryEntry(
      id = UUID.randomUUID().toString(),
      packageName = packageName,
      appLabel = appLabel,
      title = title,
      body = body,
      timestampMillis = timestampMillis,
      matchedRuleId = rule?.id,
      outcome = result.outcome,
      parsedAmount = result.parsedAmount,
    )

    val updatedHistory = (listOf(historyEntry) + data.watchtowerHistory).take(MAX_HISTORY_ENTRIES)
    var updatedData = data.copy(watchtowerHistory = updatedHistory)

    if (rule == null || result.outcome == WatchtowerOutcome.SKIPPED || result.outcome == WatchtowerOutcome.IGNORED) {
      return Pair(updatedData, result)
    }

    // Single shared categorization pass for the matched rule (guards against stale/deleted category & account IDs)
    val categorization = categorizeNotification(
      accounts = updatedData.accounts,
      categories = updatedData.categories,
      packageName = packageName,
      appLabel = appLabel,
      title = title,
      body = body,
      preParsedAmount = result.parsedAmount,
      hasPreParsedAmount = true,
      forcedActionType = rule.actionType,
      preferredAccountId = rule.defaultAccountId,
      preferredCategoryId = rule.defaultCategoryId,
    )

    var evaluationResult = result

    when (result.outcome) {
      WatchtowerOutcome.EXPENSE,
      WatchtowerOutcome.INCOME -> {
        val applied = applyMatchedAutoLog(
          data = updatedData,
          rule = rule,
          result = result,
          packageName = packageName,
          appLabel = appLabel,
          title = title,
          body = body,
          categorization = categorization,
          timestampMillis = timestampMillis,
          transactionType = if (result.outcome == WatchtowerOutcome.EXPENSE) {
            TransactionType.EXPENSE
          } else {
            TransactionType.INCOME
          },
        )
        updatedData = applied.first
        evaluationResult = applied.second
      }
      WatchtowerOutcome.INBOX -> {
        updatedData = appendCaughtNotification(
          data = updatedData,
          rule = rule,
          packageName = packageName,
          appLabel = appLabel,
          title = title,
          body = body,
          categorization = categorization,
          timestampMillis = timestampMillis,
        )
      }
      WatchtowerOutcome.IGNORED,
      WatchtowerOutcome.SKIPPED -> Unit
    }

    return Pair(updatedData, evaluationResult)
  }

  internal fun applyMatchedAutoLog(
    data: BudgetData,
    rule: NotificationRule,
    result: WatchtowerEvaluationResult,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    categorization: WatchtowerCategorizationResult,
    timestampMillis: Long,
    transactionType: TransactionType,
    toAccountId: String? = null,
  ): Pair<BudgetData, WatchtowerEvaluationResult> {
    val amountCents = categorization.amountCents
    val targetAccountId = categorization.targetAccountId
    if (amountCents <= 0L || targetAccountId == null) {
      return Pair(
        appendCaughtNotification(
          data = data,
          rule = rule,
          packageName = packageName,
          appLabel = appLabel,
          title = title,
          body = body,
          categorization = categorization,
          timestampMillis = timestampMillis,
        ),
        result,
      )
    }

    val date = Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    val saveResult = BudgetEntryRules.applyTransaction(
      data = data,
      type = transactionType,
      amountCents = amountCents,
      accountId = targetAccountId,
      toAccountId = toAccountId,
      categoryId = categorization.targetCategoryId,
      timestampEpochMillis = timestampMillis,
      note = categorization.normalizedMerchantOrSender,
      today = date,
    )
    return when (saveResult) {
      is SaveTransactionResult.Success -> Pair(saveResult.updatedData, result)
      is SaveTransactionResult.OverdraftBlocked,
      SaveTransactionResult.InvalidAmount,
      SaveTransactionResult.InvalidTransferAccounts -> Pair(
        parkFailedAutoLogToInbox(
          data = data,
          rule = rule,
          packageName = packageName,
          appLabel = appLabel,
          title = title,
          body = body,
          categorization = categorization,
          timestampMillis = timestampMillis,
        ),
        result.copy(outcome = WatchtowerOutcome.INBOX),
      )
    }
  }

  private fun parkFailedAutoLogToInbox(
    data: BudgetData,
    rule: NotificationRule,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    categorization: WatchtowerCategorizationResult,
    timestampMillis: Long,
  ): BudgetData {
    val historyWithInboxOutcome = data.watchtowerHistory.mapIndexed { index, entry ->
      if (index == 0) entry.copy(outcome = WatchtowerOutcome.INBOX) else entry
    }
    return appendCaughtNotification(
      data = data.copy(watchtowerHistory = historyWithInboxOutcome),
      rule = rule,
      packageName = packageName,
      appLabel = appLabel,
      title = title,
      body = body,
      categorization = categorization,
      timestampMillis = timestampMillis,
    )
  }

  /**
   * Executes the strict rule-first Watchtower listener pipeline on an incoming notification:
   * 1. Extracts amount once and evaluates active Watchtower rules FIRST (independent of Recent History cap).
   * 2. If any active rule matches, marks the notification `ruleHandled = true` and immediately
   *    short-circuits so Stage-1 auto-parking and near-match prompts never run or double-dip.
   * 3. Only when no active rule matches, delegates to [WatchtowerStage1Helper] to auto-park strong
   *    unhandled finance candidates into the separate Parked queue or flag near-matches for prompt.
   */
  fun processListenerNotification(
    recentStorageDir: File,
    publishRecentToGlobalFlow: Boolean,
    repository: LocalJsonRepository,
    notificationKey: String,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    postTimeMillis: Long,
    messageTimestampMillis: Long,
    watermarkMillis: Long,
    cooldownMap: MutableMap<String, Long>,
    cooldownWindowMillis: Long = 60_000L,
    nowMillis: Long = System.currentTimeMillis(),
    stage1Enabled: Boolean = WatchtowerStage1Helper.isEnabled,
    onBudgetDataSaved: (() -> Unit)? = null,
  ): WatchtowerListenerPipelineResult {
    val trimmedBody = body.take(300)
    // Single currency extraction pass shared across recent recording, rule matching, and Stage-1 parking
    val parsedAmount = CadenceNotificationListenerService.extractParsedAmount("$title $trimmedBody")

    fun recordRecent(
      ruleHandled: Boolean,
      matchedRuleId: String? = null,
      nearMatchCandidate: Boolean = false,
    ): List<RecentNotificationItem> = RecentNotificationStore.recordLiveInDir(
      storageDir = recentStorageDir,
      item = RecentNotificationItem(
        id = UUID.randomUUID().toString(),
        notificationKey = notificationKey,
        packageName = packageName,
        appLabel = appLabel,
        title = title,
        body = trimmedBody,
        timestampMillis = messageTimestampMillis,
        parsedAmount = parsedAmount,
        ruleHandled = ruleHandled,
        matchedRuleId = matchedRuleId,
        nearMatchCandidate = if (ruleHandled) false else nearMatchCandidate,
      ),
      publishToGlobalFlow = publishRecentToGlobalFlow,
    )

    if (watermarkMillis > 0L && (postTimeMillis < watermarkMillis || messageTimestampMillis < watermarkMillis)) {
      val snapshot = recordRecent(ruleHandled = false)
      return WatchtowerListenerPipelineResult(
        ruleHandled = false,
        recentSnapshot = snapshot,
        skippedByGate = true,
      )
    }

    val gatedData = repository.loadSync()
    if (!gatedData.settings.masterNotificationToggle) {
      val snapshot = recordRecent(ruleHandled = false)
      return WatchtowerListenerPipelineResult(
        ruleHandled = false,
        recentSnapshot = snapshot,
        skippedByGate = true,
      )
    }

    val textHash = trimmedBody.hashCode().toString()
    val contentSigKey = "${packageName.lowercase()}|${title.trim().lowercase()}|$textHash"
    val dedupeKey = "$notificationKey|$messageTimestampMillis|$textHash"
    val isDuplicateInCooldown = synchronized(cooldownMap) {
      val lastSeenByNotifKey = cooldownMap[dedupeKey]
      val lastSeenBySig = cooldownMap[contentSigKey]
      val isDup = (lastSeenByNotifKey != null && nowMillis - lastSeenByNotifKey < cooldownWindowMillis) ||
        (lastSeenBySig != null && nowMillis - lastSeenBySig < cooldownWindowMillis)

      cooldownMap[dedupeKey] = nowMillis
      cooldownMap[contentSigKey] = nowMillis
      cooldownMap.entries.removeIf { nowMillis - it.value > cooldownWindowMillis }
      isDup
    }
    if (isDuplicateInCooldown) {
      val snapshot = recordRecent(ruleHandled = false)
      return WatchtowerListenerPipelineResult(
        ruleHandled = false,
        recentSnapshot = snapshot,
        skippedByGate = true,
      )
    }

    var pipelineResult: WatchtowerListenerPipelineResult? = null
    var budgetSaved = false
    repository.mutateSync { latestData ->
      if (!latestData.settings.masterNotificationToggle) {
        pipelineResult = WatchtowerListenerPipelineResult(
          ruleHandled = false,
          skippedByGate = true,
        )
        return@mutateSync latestData
      }

      // 1. STRICT RULE-FIRST GATE: Evaluate active Watchtower rules first and short-circuit on match
      val (afterRulesData, result) = applyNotificationWithParsedAmount(
        data = latestData,
        packageName = packageName,
        appLabel = appLabel,
        title = title,
        body = trimmedBody,
        timestampMillis = messageTimestampMillis,
        parsedAmount = parsedAmount,
      )

      val matchedRule = result.matchedRule
      if (matchedRule != null) {
        // Ensure any previously parked Stage-1 item with the identical signature is also reconciled
        // so a notification never simultaneously lives as rule-handled and Stage-1 parked.
        val incomingSig = RecentNotificationStore.contentSignature(packageName, title, trimmedBody)
        val cleanedCaught = afterRulesData.caughtNotifications.filterNot { existing ->
          existing.isStage1Parked &&
            !existing.handled &&
            RecentNotificationStore.contentSignature(existing.packageName, existing.rawTitle, existing.rawBody) == incomingSig
        }
        val reconciledData = if (cleanedCaught.size != afterRulesData.caughtNotifications.size) {
          afterRulesData.copy(caughtNotifications = cleanedCaught)
        } else {
          afterRulesData
        }
        val inboxAlert = if (result.outcome == WatchtowerOutcome.INBOX) {
          reconciledData.caughtNotifications.lastOrNull {
            !it.isStage1Parked && it.ruleId == matchedRule.id && !it.handled
          }
        } else {
          null
        }
        budgetSaved = true
        pipelineResult = WatchtowerListenerPipelineResult(
          ruleHandled = true,
          matchedRuleId = matchedRule.id,
          outcome = result.outcome,
          stage1Signal = Stage1FinanceSignal.NONE,
          autoParkedItem = null,
          inboxAlertItem = inboxAlert,
        )
        return@mutateSync reconciledData
      }

      // 2. STAGE-1 ISOLATED HELPER: Only reached when no active Watchtower rule matched
      val stage1 = WatchtowerStage1Helper.evaluateUnhandled(
        packageName = packageName,
        appLabel = appLabel,
        title = title,
        body = trimmedBody,
        parsedAmount = parsedAmount,
        hasPreParsedAmount = true,
        enabled = stage1Enabled,
      )

      when (stage1.signal) {
        Stage1FinanceSignal.STRONG_AUTO_PARK -> {
          val parked = WatchtowerStage1Helper.buildParkedNotification(
            data = latestData,
            packageName = packageName,
            appLabel = appLabel,
            title = title,
            body = trimmedBody,
            parsedAmount = parsedAmount,
            timestampMillis = messageTimestampMillis,
            origin = CaughtNotificationOrigin.STAGE1_AUTO_PARK,
            parkReason = stage1.reason,
            preEvaluatedAction = stage1.suggestedAction,
            hasPreParsedAmount = true,
          )
          val updatedCaught = WatchtowerStage1Helper.upsertParkedNotification(
            existingList = latestData.caughtNotifications,
            incoming = parked,
          )
          budgetSaved = true
          pipelineResult = WatchtowerListenerPipelineResult(
            ruleHandled = false,
            outcome = WatchtowerOutcome.SKIPPED,
            stage1Signal = Stage1FinanceSignal.STRONG_AUTO_PARK,
            autoParkedItem = parked,
          )
          latestData.copy(caughtNotifications = updatedCaught)
        }

        Stage1FinanceSignal.NEAR_MATCH_PROMPT -> {
          pipelineResult = WatchtowerListenerPipelineResult(
            ruleHandled = false,
            outcome = WatchtowerOutcome.SKIPPED,
            stage1Signal = Stage1FinanceSignal.NEAR_MATCH_PROMPT,
          )
          latestData
        }

        Stage1FinanceSignal.NONE -> {
          pipelineResult = WatchtowerListenerPipelineResult(
            ruleHandled = false,
            outcome = WatchtowerOutcome.SKIPPED,
            stage1Signal = Stage1FinanceSignal.NONE,
          )
          latestData
        }
      }
    }

    if (budgetSaved) {
      onBudgetDataSaved?.invoke()
    }

    val resolved = pipelineResult ?: WatchtowerListenerPipelineResult(ruleHandled = false)
    val snapshot = recordRecent(
      ruleHandled = resolved.ruleHandled,
      matchedRuleId = resolved.matchedRuleId,
      nearMatchCandidate = resolved.stage1Signal == Stage1FinanceSignal.NEAR_MATCH_PROMPT,
    )
    return resolved.copy(recentSnapshot = snapshot)
  }

  private fun appendCaughtNotification(
    data: BudgetData,
    rule: NotificationRule,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    categorization: WatchtowerCategorizationResult,
    timestampMillis: Long,
  ): BudgetData {
    val sig = RecentNotificationStore.contentSignature(packageName, title, body)
    var updatedExisting = false
    val deduplicated = data.caughtNotifications.map { current ->
      if (
        !updatedExisting &&
        !current.isStage1Parked &&
        !current.handled &&
        current.ruleId == rule.id &&
        RecentNotificationStore.contentSignature(current.packageName, current.rawTitle, current.rawBody) == sig
      ) {
        updatedExisting = true
        current.copy(
          timestampMillis = maxOf(current.timestampMillis, timestampMillis),
          parsedAmount = categorization.parsedAmount ?: current.parsedAmount,
          suggestedLabel = categorization.normalizedMerchantOrSender,
          defaultAccountId = categorization.targetAccountId,
          defaultCategoryId = categorization.targetCategoryId,
        )
      } else {
        current
      }
    }

    if (updatedExisting) {
      return data.copy(caughtNotifications = deduplicated)
    }

    val caught = CaughtNotification(
      id = UUID.randomUUID().toString(),
      ruleId = rule.id,
      packageName = packageName,
      appLabel = appLabel,
      rawTitle = title,
      rawBody = body,
      parsedAmount = categorization.parsedAmount,
      suggestedLabel = categorization.normalizedMerchantOrSender,
      actionType = rule.actionType,
      defaultAccountId = categorization.targetAccountId,
      defaultCategoryId = categorization.targetCategoryId,
      timestampMillis = timestampMillis,
      handled = false,
      origin = CaughtNotificationOrigin.RULE_INBOX,
    )
    val activeParked = data.caughtNotifications.filter { it.isStage1Parked && !it.handled }
    val nonParked = (data.caughtNotifications.filterNot { it.isStage1Parked && !it.handled } + caught).takeLast(50)
    return data.copy(caughtNotifications = activeParked + nonParked)
  }
}
