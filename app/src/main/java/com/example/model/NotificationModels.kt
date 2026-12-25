package com.example.model

import java.util.Locale

enum class NotificationActionType {
  EXPENSE,
  INCOME,
  INBOX,
  IGNORE,
  DMZ_TALLY,
  WIZARD_BILL
}

enum class WatchtowerOutcome {
  EXPENSE,
  INCOME,
  INBOX,
  IGNORED,
  SKIPPED
}

enum class CaughtNotificationOrigin {
  RULE_INBOX,
  STAGE1_AUTO_PARK,
  STAGE1_NEAR_MATCH
}

enum class WatchtowerMatchNotificationMode {
  SHOW,
  SILENT,
  OFF
}

data class NotificationRule(
  val id: String,
  val enabled: Boolean,
  val packageName: String? = null,
  val appLabel: String? = null,
  val packageNames: List<String> = emptyList(),
  val appLabels: List<String> = emptyList(),
  val containsFilters: List<String> = emptyList(),
  val excludesFilters: List<String> = emptyList(),
  val requireDollarAmount: Boolean = false,
  val actionType: NotificationActionType,
  val defaultAccountId: String? = null,
  val defaultCategoryId: String? = null,
  val createdAtMillis: Long = 0L,
) {
  fun effectivePackageNames(): List<String> {
    return if (packageNames.isNotEmpty()) packageNames
    else listOfNotNull(packageName?.takeIf { it.isNotBlank() })
  }

  fun effectiveAppLabels(): List<String> {
    return if (appLabels.isNotEmpty()) appLabels
    else listOfNotNull(appLabel?.takeIf { it.isNotBlank() })
  }

  fun effectiveContainsFilters(): List<String> = splitFilterPhrases(containsFilters)

  fun effectiveExcludesFilters(): List<String> = splitFilterPhrases(excludesFilters)

  companion object {
    // Splits comma-separated phrase entries while keeping thousands-formatted numbers like "1,000" intact.
    private val FILTER_COMMA_SPLIT_REGEX = Regex("""\s*,\s*(?![0-9]{3}(?:\b|\.))""")

    fun splitFilterPhrase(rawInput: String): List<String> =
      splitFilterPhrases(listOf(rawInput))

    fun splitFilterPhrases(rawFilters: List<String>): List<String> {
      if (rawFilters.isEmpty()) return emptyList()
      val seenLower = HashSet<String>()
      val result = ArrayList<String>(rawFilters.size)
      for (entry in rawFilters) {
        if (entry.isBlank()) continue
        val parts = FILTER_COMMA_SPLIT_REGEX.split(entry)
        for (part in parts) {
          val trimmed = part.trim()
          if (trimmed.isNotEmpty() && seenLower.add(trimmed.lowercase(Locale.ROOT))) {
            result.add(trimmed)
          }
        }
      }
      return result
    }
  }
}

data class WatchtowerHistoryEntry(
  val id: String,
  val packageName: String,
  val appLabel: String,
  val title: String,
  val body: String,
  val timestampMillis: Long,
  val matchedRuleId: String? = null,
  val outcome: WatchtowerOutcome,
  val parsedAmount: Double? = null,
)

data class RecentNotificationItem(
  val id: String,
  val notificationKey: String = "",
  val packageName: String,
  val appLabel: String,
  val title: String,
  val body: String,
  val timestampMillis: Long,
  val parsedAmount: Double? = null,
  val ruleHandled: Boolean = false,
  val matchedRuleId: String? = null,
  val nearMatchCandidate: Boolean = false,
  val nearMatchDismissed: Boolean = false,
)

data class WatchtowerRuleReplayPreview(
  val ruleId: String,
  val matchCount: Int,
  val totalAmountCents: Long,
  val itemIds: List<String>,
)

data class CaughtNotification(
  val id: String,
  val ruleId: String,
  val packageName: String,
  val appLabel: String,
  val rawTitle: String,
  val rawBody: String,
  val parsedAmount: Double?,
  val suggestedLabel: String,
  val actionType: NotificationActionType,
  val defaultAccountId: String?,
  val defaultCategoryId: String?,
  val timestampMillis: Long,
  val handled: Boolean,
  val origin: CaughtNotificationOrigin = CaughtNotificationOrigin.RULE_INBOX,
  val parkReason: String? = null,
) {
  val isStage1Parked: Boolean
    get() = origin == CaughtNotificationOrigin.STAGE1_AUTO_PARK ||
      origin == CaughtNotificationOrigin.STAGE1_NEAR_MATCH
}
