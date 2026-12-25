package com.example.model

/**
 * Wire-stable. Constant names are persisted and synced. Do not rename.
 * User-facing account copy is Simplii for NEEDS and Tangerine for WANTS.
 */
enum class AccountRole {
  NEEDS,
  WANTS,
  OTHER,
}

enum class CategoryKind {
  EXPENSE,
  INCOME,
}

enum class TransactionType {
  EXPENSE,
  INCOME,
  TRANSFER,
}

enum class WantsBudgetStatus {
  GREEN,
  AMBER,
  RED,
}

data class Account(
  val id: String,
  val name: String,
  val role: AccountRole,
  val currentBalanceCents: Long,
  val startOfMonthBalanceCents: Long,
  val monthInflowCents: Long,
)

data class Category(
  val id: String,
  val name: String,
  val kind: CategoryKind,
  val parentId: String? = null,
)

data class Transaction(
  val id: String,
  val type: TransactionType,
  val amountCents: Long,
  val accountId: String,
  val toAccountId: String? = null,
  val categoryId: String? = null,
  val timestampEpochMillis: Long,
  val note: String = "",
)

data class FavoriteEntry(
  val id: String,
  val label: String,
  val type: TransactionType,
  val accountId: String,
  val toAccountId: String? = null,
  val categoryId: String? = null,
  val amountCents: Long,
  val note: String = "",
  val sortOrder: Int = 0,
)

enum class ThemeMode {
  OLED_BLACK,
  SOFT_DARK,
  LIGHT,
}

enum class AccentPreset {
  EMERALD,
  CRIMSON,
  CYAN,
  VIOLET,
  AMBER,
  COBALT,
  MAGENTA,
  LIME,
  DYNAMIC_WALLPAPER,
  ;

  fun resolvedForUi(): AccentPreset =
    if (this == DYNAMIC_WALLPAPER) EMERALD else this

  companion object {
    val pickerPresets: List<AccentPreset> = listOf(
      EMERALD,
      LIME,
      CYAN,
      COBALT,
      VIOLET,
      MAGENTA,
      CRIMSON,
      AMBER,
    )
  }
}

enum class CardStyle {
  MINIMAL,
  OUTLINED_ACCENT,
  TONAL,
}

enum class CornerStyle {
  SHARP,
  BALANCED,
  PILL,
}

enum class AmountFontStyle {
  TABULAR_MONO,
  CLEAN_SANS,
}

enum class NavPillMode {
  ACTIVE_EXPANDED,
  ICONS_ONLY,
  TITLE_ONLY,
  ICON_AND_TITLE,
  LEGACY_DOTS,
}

data class AppSettings(
  val onboardingComplete: Boolean = false,
  val activeMonthKey: String,
  val wantsKeepPercent: Int = 20,
  val themeMode: ThemeMode = ThemeMode.OLED_BLACK,
  val accentPreset: AccentPreset = AccentPreset.EMERALD,
  val cardStyle: CardStyle = CardStyle.MINIMAL,
  val cornerStyle: CornerStyle = CornerStyle.BALANCED,
  val amountFontStyle: AmountFontStyle = AmountFontStyle.TABULAR_MONO,
  val dmzAlertsEnabled: Boolean = false,
  val dmzAlertThreeDaysBefore: Boolean = true,
  val dmzAlertDayOf: Boolean = true,
  val dmzAlertHour: Int = 9,
  val dmzAlertMinute: Int = 0,
  val navPillMode: NavPillMode = NavPillMode.ACTIVE_EXPANDED,
  val masterNotificationToggle: Boolean = true,
  val watchtowerMatchNotificationMode: WatchtowerMatchNotificationMode = WatchtowerMatchNotificationMode.SHOW,
  val watchtowerAlertSoundEnabled: Boolean = false,
)

data class BudgetData(
  val accounts: List<Account>,
  val categories: List<Category>,
  val transactions: List<Transaction>,
  val settings: AppSettings,
  val favorites: List<FavoriteEntry> = emptyList(),
  val dmzItems: List<DmzItem> = emptyList(),
  val tallyEntries: List<TallyEntry> = emptyList(),
  val notificationRules: List<NotificationRule> = emptyList(),
  val caughtNotifications: List<CaughtNotification> = emptyList(),
  val watchtowerHistory: List<WatchtowerHistoryEntry> = emptyList(),
) {
  val activeParkedNotifications: List<CaughtNotification>
    get() = caughtNotifications
      .filter { it.isStage1Parked && !it.handled }
      .sortedByDescending { it.timestampMillis }
}

data class NeedsBudgetSummary(
  val currentBalanceCents: Long,
  val needsExpensesThisMonthCents: Long,
  val totalAvailableCents: Long,
  val usedPercent: Int,
)

data class WantsBudgetSummary(
  val currentBalanceCents: Long,
  val keepTargetCents: Long,
  val wantsExpensesTodayCents: Long,
  val balanceBeforeTodayExpensesCents: Long,
  val spendablePoolForTodayCents: Long,
  val dailyBudgetTodayCents: Long,
  val remainingTodayCents: Long,
  val daysRemainingIncludingToday: Int,
  val status: WantsBudgetStatus,
  val dippedAmountCents: Long,
)

object StarterCategories {
  fun defaults(): List<Category> = emptyList()
}
