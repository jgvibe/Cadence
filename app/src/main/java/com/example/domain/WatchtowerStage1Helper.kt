package com.example.domain

import com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService
import com.example.data.RecentNotificationStore
import com.example.model.BudgetData
import com.example.model.CaughtNotification
import com.example.model.CaughtNotificationOrigin
import com.example.model.NotificationActionType
import com.example.model.RecentNotificationItem
import java.util.Locale
import java.util.UUID

enum class Stage1FinanceSignal {
  NONE,
  NEAR_MATCH_PROMPT,
  STRONG_AUTO_PARK,
}

data class Stage1Evaluation(
  val signal: Stage1FinanceSignal,
  val suggestedAction: NotificationActionType,
  val reason: String? = null,
)

/**
 * Self-contained Stage-1 unhandled finance parking and near-match suggestion helper.
 *
 * Strictly invoked ONLY after active Watchtower rules have evaluated and missed (`matchedRule == null`).
 * Setting [isEnabled] to `false` (or removing this helper in a future stage) disables all
 * auto-parking and near-match prompts without affecting core Watchtower rule evaluation or the
 * 25-item rolling [RecentNotificationStore].
 */
object WatchtowerStage1Helper {

  const val DEFAULT_ENABLED: Boolean = true
  const val MAX_PARKED_ITEMS: Int = 100

  @Volatile
  var isEnabled: Boolean = DEFAULT_ENABLED

  private val OTP_NOISE_PHRASES = listOf(
    "verification code",
    "security code",
    "one-time passcode",
    "one time passcode",
    "passcode is",
    "sign-in code",
    "login code",
    "2fa code",
    "authentication code",
  )

  private val EXPENSE_VERBS = listOf(
    "spent",
    "purchased",
    "purchase",
    "charged",
    "paid",
    "payment of",
    "pos purchase",
    "interac purchase",
    "tap payment",
    "debit",
    "withdrawal",
    "auto-pay",
    "autopay",
    "pre-authorized",
    "billed",
    "authorized",
    "approved",
  )

  private val INCOME_VERBS = listOf(
    "deposited",
    "direct deposit",
    "e-transfer",
    "etransfer",
    "payroll",
    "refunded",
    "refund of",
    "money received",
    "sent you",
    "credited",
  )

  private val KNOWN_FINANCE_IDENTIFIERS = listOf(
    "simplii",
    "tangerine",
    "royalbank",
    "rbcmobile",
    "rbc",
    "tdct",
    "cibc",
    "bmo",
    "scotiabank",
    "desjardins",
    "eqbank",
    "wealthsimple",
    "koho",
    "neofinancial",
    "pcfinancial",
    "americanexpress",
    "amex",
    "capitalone",
    "mbna",
    "rogersbank",
    "interac",
    "chase",
    "wellsfargo",
    "bankofamerica",
    "citibank",
    "discover",
    "usbank",
    "chime",
    "revolut",
    "wise",
    "venmo",
    "paypal",
    "cashapp",
    "squareup",
    "walletnfcrel",
    "google pay",
    "google wallet",
    "samsung pay",
    "samsung wallet",
    "apple pay",
    "klarna",
    "affirm",
    "afterpay",
    "sezzle",
    "paybright",
    "stripe",
  )

  private val FINANCE_SEGMENT_REGEX = Regex(
    """(?i)(?:^|[.\s_-])(bank|banking|wallet|creditcard|finance|fintech)(?:$|[.\s_-])"""
  )

  private val PARTIAL_FINANCE_OR_MERCHANT_CUES = listOf(
    "statement",
    "invoice",
    "bill",
    "payment",
    "due",
    "minimum payment",
    "balance",
    "overdraft",
    "transaction",
    "receipt",
    "order",
    "checkout",
    "subscription",
    "renewal",
    "installment",
    "transfer",
    "deposit",
    "refund",
    "charge",
    "card ending",
    "merchant",
    "starbucks",
    "tim hortons",
    "uber",
    "doordash",
    "amazon",
    "walmart",
    "costco",
  )

  private val LOOSE_MONEY_REGEX = Regex(
    """(?i)(?:[€£¥]\s*[0-9]+(?:\.[0-9]{1,2})?)|(?:\b(?:total|amount|price|due|order|receipt|charged|paid)\b[^0-9]{0,16}[0-9]+(?:\.[0-9]{2}))|(?:\b[0-9]+\.[0-9]{2}\s*(?:cad|usd|eur|gbp|dollars?)\b)"""
  )

  fun evaluateUnhandled(
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    parsedAmount: Double? = null,
    hasPreParsedAmount: Boolean = false,
    enabled: Boolean = isEnabled,
  ): Stage1Evaluation {
    if (!enabled) {
      return Stage1Evaluation(
        signal = Stage1FinanceSignal.NONE,
        suggestedAction = NotificationActionType.EXPENSE,
      )
    }

    val combinedText = "$title $body".trim()
    if (combinedText.isEmpty()) {
      return Stage1Evaluation(
        signal = Stage1FinanceSignal.NONE,
        suggestedAction = NotificationActionType.EXPENSE,
      )
    }

    val lowerText = combinedText.lowercase(Locale.ROOT)
    val resolvedAmount = if (hasPreParsedAmount) {
      parsedAmount
    } else {
      parsedAmount ?: CadenceNotificationListenerService.extractParsedAmount(combinedText)
    }
    val hasParsedCurrency = resolvedAmount != null && resolvedAmount.isFinite() && resolvedAmount > 0.0

    val isOtpOnly = !hasParsedCurrency && OTP_NOISE_PHRASES.any { lowerText.contains(it) }
    if (isOtpOnly) {
      return Stage1Evaluation(
        signal = Stage1FinanceSignal.NONE,
        suggestedAction = NotificationActionType.EXPENSE,
      )
    }

    val hasExpenseVerb = containsAnyCue(lowerText, EXPENSE_VERBS)
    val hasIncomeVerb = containsAnyCue(lowerText, INCOME_VERBS)
    val hasStrongVerb = hasExpenseVerb || hasIncomeVerb
    val financeApp = isFinanceSource(packageName, appLabel)
    val hasPartialCue = containsAnyCue(lowerText, PARTIAL_FINANCE_OR_MERCHANT_CUES)
    val hasLooseMoney = LOOSE_MONEY_REGEX.containsMatchIn(combinedText)

    val suggestedAction = inferActionType(title = title, body = body)

    // 1. Strong unhandled finance candidates -> auto-park immediately
    if (hasParsedCurrency && (hasStrongVerb || financeApp)) {
      val reason = if (hasStrongVerb) {
        "Unhandled finance transaction"
      } else {
        "Unhandled finance app amount"
      }
      return Stage1Evaluation(
        signal = Stage1FinanceSignal.STRONG_AUTO_PARK,
        suggestedAction = suggestedAction,
        reason = reason,
      )
    }

    // 2. Partial finance / merchant / currency signals -> offer lightweight near-match park prompt
    val isNearMatch = when {
      hasParsedCurrency -> true
      financeApp && (hasStrongVerb || hasPartialCue || hasLooseMoney) -> true
      hasLooseMoney && (hasStrongVerb || hasPartialCue) -> true
      hasStrongVerb && hasPartialCue -> true
      countMatchingCues(lowerText, PARTIAL_FINANCE_OR_MERCHANT_CUES) >= 2 -> true
      else -> false
    }

    if (isNearMatch) {
      return Stage1Evaluation(
        signal = Stage1FinanceSignal.NEAR_MATCH_PROMPT,
        suggestedAction = suggestedAction,
        reason = "Possible finance or merchant alert",
      )
    }

    return Stage1Evaluation(
      signal = Stage1FinanceSignal.NONE,
      suggestedAction = suggestedAction,
    )
  }

  fun inferActionType(title: String, body: String): NotificationActionType =
    WatchtowerRuleEngine.inferDirectionAction(title = title, body = body)

  fun buildCleanLabel(title: String, appLabel: String, packageName: String, body: String = ""): String =
    WatchtowerRuleEngine.normalizeMerchantOrSender(
      title = title,
      body = body,
      appLabel = appLabel,
      packageName = packageName,
    )

  fun buildParkedNotification(
    data: BudgetData,
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    parsedAmount: Double?,
    timestampMillis: Long,
    origin: CaughtNotificationOrigin,
    parkReason: String?,
    preEvaluatedAction: NotificationActionType? = null,
    hasPreParsedAmount: Boolean = parsedAmount != null,
  ): CaughtNotification {
    val categorization = WatchtowerRuleEngine.categorizeNotification(
      accounts = data.accounts,
      categories = data.categories,
      packageName = packageName,
      appLabel = appLabel,
      title = title,
      body = body,
      preParsedAmount = parsedAmount,
      hasPreParsedAmount = hasPreParsedAmount,
      forcedActionType = preEvaluatedAction,
    )

    return CaughtNotification(
      id = UUID.randomUUID().toString(),
      ruleId = "",
      packageName = packageName.trim(),
      appLabel = appLabel.trim().ifBlank { packageName.trim() },
      rawTitle = title.trim(),
      rawBody = body.trim().take(300),
      parsedAmount = categorization.parsedAmount,
      suggestedLabel = categorization.normalizedMerchantOrSender,
      actionType = categorization.inferredActionType,
      defaultAccountId = categorization.targetAccountId,
      defaultCategoryId = categorization.targetCategoryId,
      timestampMillis = timestampMillis,
      handled = false,
      origin = origin,
      parkReason = parkReason,
    )
  }

  fun upsertParkedNotification(
    existingList: List<CaughtNotification>,
    incoming: CaughtNotification,
  ): List<CaughtNotification> {
    val incomingSig = RecentNotificationStore.contentSignature(
      packageName = incoming.packageName,
      title = incoming.rawTitle,
      body = incoming.rawBody,
    )
    var matchedExisting = false
    val updated = existingList.map { current ->
      if (
        !matchedExisting &&
        current.isStage1Parked &&
        !current.handled &&
        RecentNotificationStore.contentSignature(
          packageName = current.packageName,
          title = current.rawTitle,
          body = current.rawBody,
        ) == incomingSig
      ) {
        matchedExisting = true
        current.copy(
          timestampMillis = maxOf(current.timestampMillis, incoming.timestampMillis),
          parsedAmount = incoming.parsedAmount ?: current.parsedAmount,
          appLabel = incoming.appLabel.ifBlank { current.appLabel },
          suggestedLabel = incoming.suggestedLabel.ifBlank { current.suggestedLabel },
          defaultAccountId = incoming.defaultAccountId ?: current.defaultAccountId,
          defaultCategoryId = incoming.defaultCategoryId ?: current.defaultCategoryId,
        )
      } else {
        current
      }
    }

    val combined = if (matchedExisting) updated else updated + incoming

    // Preserve active Stage-1 parked items separately from rule-inbox or handled entries
    val activeParked = combined
      .filter { it.isStage1Parked && !it.handled }
      .sortedByDescending { it.timestampMillis }
      .take(MAX_PARKED_ITEMS)
    val nonParkedUnhandled = combined
      .filter { !it.isStage1Parked && !it.handled }
      .takeLast(50)
    val recentHandled = combined
      .filter { it.handled }
      .takeLast(25)

    return nonParkedUnhandled + recentHandled + activeParked
  }

  fun parkFromRecentItem(
    data: BudgetData,
    item: RecentNotificationItem,
    origin: CaughtNotificationOrigin = CaughtNotificationOrigin.STAGE1_NEAR_MATCH,
    parkReason: String = "Parked for later",
  ): BudgetData {
    val parked = buildParkedNotification(
      data = data,
      packageName = item.packageName,
      appLabel = item.appLabel,
      title = item.title,
      body = item.body,
      parsedAmount = item.parsedAmount,
      timestampMillis = item.timestampMillis,
      origin = origin,
      parkReason = parkReason,
      hasPreParsedAmount = item.parsedAmount != null,
    )
    return data.copy(
      caughtNotifications = upsertParkedNotification(data.caughtNotifications, parked),
    )
  }

  fun isItemParked(
    item: RecentNotificationItem,
    parkedItems: List<CaughtNotification>,
  ): Boolean {
    val sig = RecentNotificationStore.contentSignature(item.packageName, item.title, item.body)
    return parkedItems.any { parked ->
      parked.isStage1Parked &&
        !parked.handled &&
        RecentNotificationStore.contentSignature(
          packageName = parked.packageName,
          title = parked.rawTitle,
          body = parked.rawBody,
        ) == sig
    }
  }

  fun shouldOfferNearMatchPrompt(
    item: RecentNotificationItem,
    parkedItems: List<CaughtNotification>,
    enabled: Boolean = isEnabled,
  ): Boolean {
    if (!enabled) return false
    if (item.ruleHandled || !item.nearMatchCandidate || item.nearMatchDismissed) return false
    return !isItemParked(item, parkedItems)
  }

  internal fun isFinanceSource(packageName: String, appLabel: String): Boolean {
    val combinedSource = "${packageName.lowercase(Locale.ROOT)} ${appLabel.lowercase(Locale.ROOT)}"
    if (KNOWN_FINANCE_IDENTIFIERS.any { id -> containsWordOrSegment(combinedSource, id) }) {
      return true
    }
    return FINANCE_SEGMENT_REGEX.containsMatchIn(combinedSource)
  }

  private fun containsWordOrSegment(haystack: String, needle: String): Boolean {
    if (needle.contains(' ')) return haystack.contains(needle)
    return Regex("""(?:^|[.\s_-])${Regex.escape(needle)}(?:$|[.\s_-])""").containsMatchIn(haystack)
  }

  private fun containsAnyCue(lowerText: String, cues: List<String>): Boolean =
    cues.any { cue -> matchesCue(lowerText, cue) }

  private fun countMatchingCues(lowerText: String, cues: List<String>): Int =
    cues.count { cue -> matchesCue(lowerText, cue) }

  private fun matchesCue(lowerText: String, cue: String): Boolean {
    return if (cue.contains(' ') || cue.contains('-')) {
      lowerText.contains(cue)
    } else {
      Regex("""\b${Regex.escape(cue)}\b""").containsMatchIn(lowerText)
    }
  }
}
