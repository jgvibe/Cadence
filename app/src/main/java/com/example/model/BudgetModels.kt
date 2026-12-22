package com.example.model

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
  SYSTEM,
}

enum class AccentPreset {
  EMERALD,
  CRIMSON,
  CYAN,
  VIOLET,
  AMBER,
  DYNAMIC_WALLPAPER,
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
)

data class BudgetData(
  val accounts: List<Account>,
  val categories: List<Category>,
  val transactions: List<Transaction>,
  val settings: AppSettings,
  val favorites: List<FavoriteEntry> = emptyList(),
  val dmzItems: List<DmzItem> = emptyList(),
  val tallyEntries: List<TallyEntry> = emptyList(),
)

data class NeedsBudgetSummary(
  val currentBalanceCents: Long,
  val needsExpensesThisMonthCents: Long,
  val totalAvailableCents: Long,
  val usedPercent: Int,
  val leftPercent: Int,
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
  fun defaults(): List<Category> = listOf(
    // EXPENSE parent: Needs
    Category(id = "cat_needs", name = "Needs", kind = CategoryKind.EXPENSE, parentId = null),
    Category(id = "cat_needs_bills", name = "Bills", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_car", name = "Car", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_food", name = "Food", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_groceries", name = "Groceries", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_house", name = "House", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),
    Category(id = "cat_needs_other", name = "Other", kind = CategoryKind.EXPENSE, parentId = "cat_needs"),

    // EXPENSE parent: Wants
    Category(id = "cat_wants", name = "Wants", kind = CategoryKind.EXPENSE, parentId = null),
    Category(id = "cat_wants_online_shopping", name = "Online Shopping", kind = CategoryKind.EXPENSE, parentId = "cat_wants"),

    // INCOME parent: Income
    Category(id = "cat_income", name = "Income", kind = CategoryKind.INCOME, parentId = null),
    Category(id = "cat_income_benefits", name = "Benefits", kind = CategoryKind.INCOME, parentId = "cat_income"),
    Category(id = "cat_income_misc", name = "Misc", kind = CategoryKind.INCOME, parentId = "cat_income"),
    Category(id = "cat_income_paypal", name = "PayPal", kind = CategoryKind.INCOME, parentId = "cat_income"),
  )
}
