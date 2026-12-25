package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.data.RecentNotificationStore
import com.example.domain.AccountMutationResult
import com.example.domain.AnalyticsGroup
import com.example.domain.BudgetDataRebase
import com.example.domain.AnalyticsPeriod
import com.example.domain.BriefSnapshot
import com.example.domain.BudgetEntryRules
import com.example.domain.BudgetMathCalculator
import com.example.domain.CategoryMutationResult
import com.example.alerts.DmzAlertScheduler
import com.example.alerts.DmzDataChangeBus
import com.example.domain.DateRangePreset
import com.example.domain.DmzBnplHorizonSummary
import com.example.domain.DmzEngine
import com.example.domain.DmzPayExecutionResult
import com.example.domain.DmzPaymentExecutor
import com.example.domain.DmzPaymentResult
import com.example.domain.EntryWarning
import com.example.domain.FavoriteMutationResult
import com.example.domain.FavoritesManager
import com.example.domain.HistoryDayGroup
import com.example.domain.HistoryEngine
import com.example.domain.HistoryFilterState
import com.example.domain.HistoryMutationResult
import com.example.domain.HistorySummary
import com.example.domain.HistoryViewMode
import com.example.domain.MonthRolloverSummary
import com.example.domain.SaveTransactionResult
import com.example.domain.SettingsManager
import com.example.domain.TallyEngine
import com.example.domain.TallySnapshot
import com.example.domain.WatchtowerRuleEngine
import com.example.domain.WatchtowerStage1Helper
import com.example.model.AccentPreset
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AmountFontStyle
import com.example.model.BudgetData
import com.example.model.CardStyle
import com.example.model.Category
import com.example.model.CaughtNotification
import com.example.model.CaughtNotificationOrigin
import com.example.model.CornerStyle
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.DmzSubTab
import com.example.model.FavoriteEntry
import com.example.model.NavPillMode
import com.example.model.NeedsBudgetSummary
import com.example.model.NotificationActionType
import com.example.model.NotificationRule
import com.example.model.RecentNotificationItem
import com.example.model.ThemeMode
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WatchtowerHistoryEntry
import com.example.model.WatchtowerRuleReplayPreview
import com.example.model.WantsBudgetStatus
import com.example.model.WantsBudgetSummary
import com.example.ui.dmz.RecurringWizardSubmission
import com.example.ui.theme.CadenceAppearance
import com.example.util.CurrencyFormatter
import com.example.wear.WearSyncManager
import com.example.widget.WidgetLaunchAction
import com.example.widget.WidgetRolloverScheduler
import com.example.widget.WidgetUpdater
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val COMBINED_PILL_ID = "__COMBINED__"

enum class MainTab {
  DMZ,
  HOME,
  HISTORY,
}

enum class EntryInlineError {
  ZERO_OR_NEGATIVE,
  TRANSFER_SAME_ACCOUNT,
}

sealed interface EntryFeedbackDialog {
  data class OverdraftBlocked(
    val accountName: String,
    val availableBalanceCents: Long,
  ) : EntryFeedbackDialog

  data class EditBlocked(
    val reason: String,
  ) : EntryFeedbackDialog

  data class WantsKeepDipped(
    val accountName: String,
    val dippedAmountCents: Long,
    val keepTargetCents: Long,
    val newBalanceCents: Long,
    val undoTransactionId: String? = null,
  ) : EntryFeedbackDialog
}

sealed interface EntrySnackbarEvent {
  data class WantsPaceOver(val id: Long, val overAmountCents: Long) : EntrySnackbarEvent
  data class Saved(val id: Long, val amountCents: Long) : EntrySnackbarEvent
  data class FavoriteLogged(
    val id: Long,
    val label: String,
    val amountCents: Long,
    val overPace: Boolean,
    val undoTransactionId: String,
  ) : EntrySnackbarEvent
  data class FavoriteSaved(val id: Long, val label: String) : EntrySnackbarEvent
  data class Undone(val id: Long) : EntrySnackbarEvent
  data class Updated(val id: Long) : EntrySnackbarEvent
  data class Copied(val id: Long) : EntrySnackbarEvent
  data class Deleted(val id: Long) : EntrySnackbarEvent
  data class BackupExported(val id: Long) : EntrySnackbarEvent
  data class BackupRestored(val id: Long) : EntrySnackbarEvent
  data class MonthStarted(val id: Long, val monthName: String) : EntrySnackbarEvent
  data class Info(val id: Long, val message: String) : EntrySnackbarEvent
}

data class RolloverDialogState(
  val summary: MonthRolloverSummary,
  val isPreview: Boolean,
  val selectedKeepPercent: Int,
)

data class OnboardingAccountDraft(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val balanceInput: String = "",
  val role: AccountRole,
  val nameError: Boolean = false,
  val balanceError: Boolean = false,
) {
  val parsedBalanceCents: Long?
    get() = CurrencyFormatter.parseCadToCents(balanceInput)
}

data class AccountCardUiModel(
  val account: Account,
  val needsSummary: NeedsBudgetSummary? = null,
  val wantsSummary: WantsBudgetSummary? = null,
)

sealed interface BudgetUiState {
  data object Loading : BudgetUiState

  data class Onboarding(
    val step: Int = 1,
    val drafts: List<OnboardingAccountDraft>,
    val wantsKeepPercent: Int = 20,
    val today: LocalDate = LocalDate.now(),
    val isSaving: Boolean = false,
  ) : BudgetUiState {
    val hasWantsAccount: Boolean
      get() = drafts.any { it.role == AccountRole.WANTS }

    val primaryWantsStartingBalanceCents: Long
      get() = drafts
        .filter { it.role == AccountRole.WANTS }
        .sumOf { it.parsedBalanceCents ?: 0L }

    val wantsPreview: WantsBudgetSummary?
      get() = if (hasWantsAccount) {
        BudgetMathCalculator.calculateWantsOnboardingPreview(
          startingBalanceCents = primaryWantsStartingBalanceCents,
          wantsKeepPercent = wantsKeepPercent,
          today = today,
        )
      } else {
        null
      }

    val activeMonthName: String
      get() = BudgetMathCalculator.monthDisplayName(BudgetMathCalculator.currentMonthKey(today))

    val daysRemainingInMonth: Int
      get() = BudgetMathCalculator.daysRemainingIncludingToday(today = today)
  }

  data class Main(
    val data: BudgetData,
    val selectedTab: MainTab = MainTab.HOME,
    val isSettingsOpen: Boolean = false,
    val isNotificationRulesOpen: Boolean = false,
    val caughtNotificationConfirm: com.example.model.CaughtNotification? = null,
    val accountCards: List<AccountCardUiModel>,
    val totalBalanceCents: Long,
    val activeMonthName: String,
    val daysRemainingInMonth: Int,
    // Stage 2 keypad-first entry state
    val selectedPillId: String,
    val loggingAccountId: String,
    val transactionType: TransactionType = TransactionType.EXPENSE,
    val rawExpression: String = "",
    val isAmountPrefilled: Boolean = true,
    val inlineError: EntryInlineError? = null,
    val selectedCategoryId: String? = null,
    val selectedDate: LocalDate = LocalDate.now(),
    val noteText: String = "",
    val transferFromId: String? = null,
    val transferToId: String? = null,
    val feedbackDialog: EntryFeedbackDialog? = null,
    val snackbarEvent: EntrySnackbarEvent? = null,
    // Stage 3 History & Edit state
    val historyFilter: HistoryFilterState = HistoryFilterState(),
    val historyFiltered: List<Transaction> = emptyList(),
    val historySummary: HistorySummary = HistorySummary(0L, 0L, 0, 0, emptyList()),
    val historyDayGroups: List<HistoryDayGroup> = emptyList(),
    val editingTransaction: Transaction? = null,
    // Stage 4.2 History Charts state
    val historyViewMode: HistoryViewMode = HistoryViewMode.LIST,
    val analyticsPeriod: AnalyticsPeriod = AnalyticsPeriod.THIS_MONTH,
    val analyticsGroup: AnalyticsGroup = AnalyticsGroup.WANTS,
    // Stage 4 Settings, Rollover, Backup & BriefSnapshot
    val rolloverDialog: RolloverDialogState? = null,
    val pendingBackupRestore: BudgetData? = null,
    val backupErrorMessage: String? = null,
    val briefSnapshot: BriefSnapshot = BriefSnapshot(
      0L, 0L, 0, 0L, 0L, 0L, 0L, WantsBudgetStatus.GREEN, 0L, 1, "", 20,
    ),
    val openFavoritesRequestId: Long = 0L,
    val openTallyCustomRequestId: Long = 0L,
    val openTallyHistoryRequestId: Long = 0L,
    // The DMZ quarantined recurring & BNPL state
    val isRecurringWizardOpen: Boolean = false,
    val dmzSubTab: DmzSubTab = DmzSubTab.BILLS,
    val dmzSortedItems: List<DmzItem> = emptyList(),
    val dmzDueThisMonthCents: Long = 0L,
    val dmzTotalBnplRemainingCents: Long = 0L,
    val dmzBnplHorizon: DmzBnplHorizonSummary = DmzBnplHorizonSummary(0L, 0, null, emptyList()),
    val hasDmzDueOrOverdue: Boolean = false,
    val isDmzRefreshing: Boolean = false,
    val dmzSyncNonce: Long = 0L,
    val tallySnapshot: TallySnapshot = TallySnapshot("", "", 0L, 0, emptyList()),
    val activeCaughtNotificationId: String? = null,
    val wizardInitialAmountCents: Long = 0L,
    val wizardInitialAccountId: String = "",
    val wizardInitialCategoryId: String? = null,
    val ruleReplayPreview: WatchtowerRuleReplayPreview? = null,
  ) : BudgetUiState {
    val isCombinedSelected: Boolean
      get() = selectedPillId == COMBINED_PILL_ID

    val selectedAccountCard: AccountCardUiModel?
      get() = accountCards.firstOrNull { it.account.id == loggingAccountId }
        ?: accountCards.firstOrNull()

    val loggingAccount: Account?
      get() = selectedAccountCard?.account

    val canTransfer: Boolean
      get() = data.accounts.size >= 2

    val scopedCategories: List<Category>
      get() {
        val role = loggingAccount?.role ?: AccountRole.OTHER
        return BudgetEntryRules.scopedCategories(
          allCategories = data.categories,
          accountRole = role,
          transactionType = transactionType,
        )
      }

    val selectedCategory: Category?
      get() = scopedCategories.firstOrNull { it.id == selectedCategoryId }
        ?: scopedCategories.firstOrNull { it.parentId == null }
        ?: scopedCategories.firstOrNull()

    val categoryChipLabel: String
      get() {
        val role = loggingAccount?.role ?: AccountRole.OTHER
        return BudgetEntryRules.formatCategoryChipLabel(
          category = selectedCategory,
          allCategories = data.categories,
          accountRole = role,
          transactionType = transactionType,
        )
      }

    val hasNonZeroAmount: Boolean
      get() = (CurrencyFormatter.parseCadToCents(rawExpression) ?: 0L) > 0L

    val amountDisplayText: String
      get() = CurrencyFormatter.formatLiveEntryDisplay(
        raw = rawExpression,
        isCommitted = isAmountPrefilled,
      )

    val combinedNeedsCard: AccountCardUiModel?
      get() = accountCards.firstOrNull { it.account.role == AccountRole.NEEDS }

    val combinedWantsCard: AccountCardUiModel?
      get() = accountCards.firstOrNull { it.account.role == AccountRole.WANTS }

    val transferFromAccount: Account?
      get() = data.accounts.firstOrNull { it.id == transferFromId } ?: loggingAccount

    val transferToAccount: Account?
      get() = data.accounts.firstOrNull { it.id == transferToId && it.id != transferFromAccount?.id }
        ?: data.accounts.firstOrNull { it.id != transferFromAccount?.id }
  }
}

class BudgetViewModel(
  application: Application,
) : AndroidViewModel(application) {

  private val repository = LocalJsonRepository(application.applicationContext)

  private val _uiState = MutableStateFlow<BudgetUiState>(BudgetUiState.Loading)
  val uiState: StateFlow<BudgetUiState> = _uiState.asStateFlow()

  private val _appearance = MutableStateFlow(CadenceAppearance())
  val appearance: StateFlow<CadenceAppearance> = _appearance.asStateFlow()

  val recentNotifications: StateFlow<List<RecentNotificationItem>> =
    RecentNotificationStore.observe(application.applicationContext)

  private var cachedData: BudgetData? = null
  private var snackbarCounter = 0L
  private var favoritesRequestCounter = 0L
  private var tallyCustomRequestCounter = 0L
  private var tallyHistoryRequestCounter = 0L
  private var pendingWidgetAction: WidgetLaunchAction? = null
  private var pendingOpenDmz: Boolean = false
  private var pendingCaughtNotificationId: String? = null
  private var lastFavoriteLogAtMs = 0L
  private var favoriteLogInFlight = false
  private var pendingWatchtowerOneTime = false
  private var pendingOneTimeRecentId: String? = null
  private var pendingOneTimePackage: String? = null
  private var pendingOneTimeTitle: String? = null
  private var pendingOneTimeBody: String? = null
  private var pendingReplayRule: NotificationRule? = null

  private val _watchtowerTab = MutableStateFlow("RULES")
  val watchtowerTab: StateFlow<String> = _watchtowerTab.asStateFlow()
  private var dmzRefreshInFlight = false
  private var dmzSyncCounter = 0L

  init {
    loadData()
    viewModelScope.launch {
      DmzDataChangeBus.events.collect {
        syncFromDiskIfChanged()
      }
    }
  }

  private fun rescheduleDmzAlerts(data: BudgetData) {
    runCatching { DmzAlertScheduler.rescheduleAll(getApplication(), data) }
  }

  private fun syncAppearanceFromData(data: BudgetData) {
    _appearance.value = CadenceAppearance(
      themeMode = data.settings.themeMode,
      accentPreset = data.settings.accentPreset,
      cardStyle = data.settings.cardStyle,
      cornerStyle = data.settings.cornerStyle,
      amountFontStyle = data.settings.amountFontStyle,
    )
  }

  private fun loadData() {
    viewModelScope.launch {
      val data = repository.load()
      cachedData = data
      syncAppearanceFromData(data)
      rescheduleDmzAlerts(data)
      runCatching { WidgetRolloverScheduler.scheduleNextMidnight(getApplication()) }
      if (data.settings.onboardingComplete && data.accounts.isNotEmpty()) {
        val initialTab = if (pendingOpenDmz) MainTab.DMZ else MainTab.HOME
        val shouldOpenDmz = pendingOpenDmz
        pendingOpenDmz = false
        val baseMain = buildMainState(data = data, selectedTab = initialTab).let { state ->
          if (shouldOpenDmz) state.copy(dmzSubTab = DmzSubTab.BILLS) else state
        }
        val pending = pendingWidgetAction
        pendingWidgetAction = null
        val pendingCaughtId = pendingCaughtNotificationId
        pendingCaughtNotificationId = null
        val resolvedMain = if (pending != null) applyWidgetAction(baseMain, pending) else baseMain
        _uiState.value = maybeAttachRolloverDialog(resolvedMain)
        if (!pendingCaughtId.isNullOrEmpty()) {
          handleCaughtNotification(pendingCaughtId)
        }
      } else {
        pendingWidgetAction = null
        pendingOpenDmz = false
        pendingCaughtNotificationId = null
        _uiState.value = createInitialOnboardingState(
          wantsKeepPercent = data.settings.wantsKeepPercent,
        )
      }
    }
  }

  private fun syncFromDiskIfChanged() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    viewModelScope.launch {
      val diskData = repository.load()
      if (diskData != cachedData && diskData.settings.onboardingComplete && diskData.accounts.isNotEmpty()) {
        cachedData = diskData
        syncAppearanceFromData(diskData)
        val latest = _uiState.value as? BudgetUiState.Main ?: current
        _uiState.value = maybeAttachRolloverDialog(
          buildMainState(
            data = diskData,
            selectedTab = latest.selectedTab,
            previous = latest,
          ),
        )
      }
    }
  }

  private fun maybeAttachRolloverDialog(state: BudgetUiState.Main): BudgetUiState.Main {
    if (state.rolloverDialog != null) return state
    val today = LocalDate.now()
    if (!SettingsManager.needsMonthRollover(state.data.settings.activeMonthKey, today)) {
      return state
    }
    val newMonthKey = YearMonth.from(today).toString()
    val summary = SettingsManager.buildRolloverSummary(
      data = state.data,
      newMonthKey = newMonthKey,
      today = today,
    )
    return state.copy(
      rolloverDialog = RolloverDialogState(
        summary = summary,
        isPreview = false,
        selectedKeepPercent = state.data.settings.wantsKeepPercent,
      ),
    )
  }

  fun checkMonthRolloverOnForeground() {
    val today = LocalDate.now()
    _uiState.update { state ->
      if (state is BudgetUiState.Main) {
        val bnplHorizon = DmzEngine.calculateBnplHorizonSummary(state.data.dmzItems)
        val refreshedDmz = state.copy(
          dmzSortedItems = DmzEngine.sortItems(state.data.dmzItems, today),
          dmzDueThisMonthCents = DmzEngine.calculateDueThisMonthCents(state.data.dmzItems, today),
          dmzTotalBnplRemainingCents = bnplHorizon.totalRemainingCents,
          dmzBnplHorizon = bnplHorizon,
          hasDmzDueOrOverdue = DmzEngine.hasDueTodayOrOverdue(state.data.dmzItems, today),
          tallySnapshot = TallyEngine.buildSnapshot(state.data.tallyEntries, YearMonth.from(today)),
        )
        maybeAttachRolloverDialog(refreshedDmz)
      } else {
        state
      }
    }
    syncFromDiskIfChanged()
    runCatching { WidgetUpdater.refresh(getApplication()) }
    runCatching { WidgetRolloverScheduler.scheduleNextMidnight(getApplication()) }
    runCatching { WearSyncManager.pushSafeToSpendAsync(getApplication()) }
  }

  fun openDmzFromNotification() {
    when (val current = _uiState.value) {
      is BudgetUiState.Main -> {
        _uiState.value = current.copy(
          selectedTab = MainTab.DMZ,
          dmzSubTab = DmzSubTab.BILLS,
          isSettingsOpen = false,
          isRecurringWizardOpen = false,
          editingTransaction = null,
        )
        syncFromDiskIfChanged()
      }
      is BudgetUiState.Loading -> {
        pendingOpenDmz = true
      }
      is BudgetUiState.Onboarding -> {
        pendingOpenDmz = false
      }
    }
  }

  fun handleWidgetLaunchAction(action: WidgetLaunchAction) {
    val current = _uiState.value
    when (current) {
      is BudgetUiState.Main -> {
        _uiState.value = applyWidgetAction(current, action)
        if (
          action == WidgetLaunchAction.OpenDmzBills ||
          action == WidgetLaunchAction.OpenDmzTallies ||
          action == WidgetLaunchAction.OpenDmzTallyCustom ||
          action == WidgetLaunchAction.OpenDmzTallyHistory
        ) {
          syncFromDiskIfChanged()
        }
      }
      is BudgetUiState.Loading -> {
        pendingWidgetAction = action
      }
      is BudgetUiState.Onboarding -> {
        pendingWidgetAction = null
      }
    }
  }

  fun consumeOpenFavoritesRequest() {
    _uiState.update { state ->
      if (state is BudgetUiState.Main && state.openFavoritesRequestId != 0L) {
        state.copy(openFavoritesRequestId = 0L)
      } else {
        state
      }
    }
  }

  fun consumeOpenTallyCustomRequest() {
    _uiState.update { state ->
      if (state is BudgetUiState.Main && state.openTallyCustomRequestId != 0L) {
        state.copy(openTallyCustomRequestId = 0L)
      } else {
        state
      }
    }
  }

  fun consumeOpenTallyHistoryRequest() {
    _uiState.update { state ->
      if (state is BudgetUiState.Main && state.openTallyHistoryRequestId != 0L) {
        state.copy(openTallyHistoryRequestId = 0L)
      } else {
        state
      }
    }
  }

  private fun applyWidgetAction(
    state: BudgetUiState.Main,
    action: WidgetLaunchAction,
  ): BudgetUiState.Main = when (action) {
    WidgetLaunchAction.OpenHome -> state.copy(
      selectedTab = MainTab.HOME,
      isSettingsOpen = false,
      editingTransaction = null,
    )

    WidgetLaunchAction.QuickAddNeeds -> prepareQuickExpense(state, AccountRole.NEEDS)

    WidgetLaunchAction.QuickAddWants -> prepareQuickExpense(state, AccountRole.WANTS)

    WidgetLaunchAction.QuickAddTransfer -> {
      val canTransfer = state.data.accounts.size >= 2
      val fromId = state.loggingAccountId.takeIf { id -> state.data.accounts.any { it.id == id } }
        ?: state.data.accounts.firstOrNull()?.id
      val toId = state.transferToId
        ?.takeIf { id -> id != fromId && state.data.accounts.any { it.id == id } }
        ?: state.data.accounts.firstOrNull { it.id != fromId }?.id
      val targetType = if (canTransfer) TransactionType.TRANSFER else TransactionType.EXPENSE
      val role = state.data.accounts.firstOrNull { it.id == fromId }?.role ?: AccountRole.OTHER
      state.copy(
        selectedTab = MainTab.HOME,
        isSettingsOpen = false,
        editingTransaction = null,
        transactionType = targetType,
        selectedCategoryId = BudgetEntryRules.defaultCategoryId(state.data.categories, role, targetType),
        transferFromId = fromId,
        transferToId = toId,
        rawExpression = "",
        isAmountPrefilled = true,
        noteText = "",
        selectedDate = LocalDate.now(),
        inlineError = null,
      )
    }

    WidgetLaunchAction.OpenFavorites -> state.copy(
      selectedTab = MainTab.HOME,
      isSettingsOpen = false,
      editingTransaction = null,
      openFavoritesRequestId = ++favoritesRequestCounter,
    )

    is WidgetLaunchAction.EditTransaction -> {
      val tx = state.data.transactions.firstOrNull { it.id == action.transactionId }
      state.copy(
        selectedTab = MainTab.HISTORY,
        isSettingsOpen = false,
        historyViewMode = HistoryViewMode.LIST,
        editingTransaction = tx,
      )
    }

    is WidgetLaunchAction.QuickLogFavorite -> {
      val favorite = state.data.favorites.firstOrNull { it.id == action.favoriteId }
      val targetAccount = favorite?.let { fav ->
        state.data.accounts.firstOrNull { it.id == fav.accountId }
      }
      if (favorite == null || targetAccount == null) {
        prepareQuickExpense(state, AccountRole.WANTS)
      } else {
        val nextTransferFrom = if (favorite.type == TransactionType.TRANSFER) {
          targetAccount.id
        } else {
          targetAccount.id
        }
        val nextTransferTo = if (favorite.type == TransactionType.TRANSFER) {
          favorite.toAccountId?.takeIf { id -> id != targetAccount.id && state.data.accounts.any { it.id == id } }
            ?: state.data.accounts.firstOrNull { it.id != targetAccount.id }?.id
        } else {
          state.transferToId?.takeIf { id -> id != targetAccount.id && state.data.accounts.any { it.id == id } }
            ?: state.data.accounts.firstOrNull { it.id != targetAccount.id }?.id
        }
        val scoped = BudgetEntryRules.scopedCategories(
          allCategories = state.data.categories,
          accountRole = targetAccount.role,
          transactionType = favorite.type,
        )
        val validCategoryId = favorite.categoryId?.takeIf { id -> scoped.any { it.id == id } }
          ?: BudgetEntryRules.defaultCategoryId(state.data.categories, targetAccount.role, favorite.type)

        state.copy(
          selectedTab = MainTab.HOME,
          isSettingsOpen = false,
          isRecurringWizardOpen = false,
          editingTransaction = null,
          selectedPillId = targetAccount.id,
          loggingAccountId = targetAccount.id,
          transactionType = favorite.type,
          transferFromId = nextTransferFrom,
          transferToId = nextTransferTo,
          selectedCategoryId = if (favorite.type == TransactionType.TRANSFER) null else validCategoryId,
          rawExpression = String.format(Locale.ROOT, "%.2f", favorite.amountCents / 100.0),
          isAmountPrefilled = true,
          inlineError = null,
          noteText = favorite.note,
          selectedDate = LocalDate.now(),
        )
      }
    }

    WidgetLaunchAction.OpenDmzBills -> state.copy(
      selectedTab = MainTab.DMZ,
      dmzSubTab = DmzSubTab.BILLS,
      isSettingsOpen = false,
      isRecurringWizardOpen = false,
      editingTransaction = null,
    )

    WidgetLaunchAction.OpenDmzTallies -> state.copy(
      selectedTab = MainTab.DMZ,
      dmzSubTab = DmzSubTab.TALLIES,
      isSettingsOpen = false,
      isRecurringWizardOpen = false,
      editingTransaction = null,
    )

    WidgetLaunchAction.OpenDmzTallyCustom -> state.copy(
      selectedTab = MainTab.DMZ,
      dmzSubTab = DmzSubTab.TALLIES,
      isSettingsOpen = false,
      isRecurringWizardOpen = false,
      editingTransaction = null,
      openTallyCustomRequestId = ++tallyCustomRequestCounter,
    )

    WidgetLaunchAction.OpenDmzTallyHistory -> state.copy(
      selectedTab = MainTab.DMZ,
      dmzSubTab = DmzSubTab.TALLIES,
      isSettingsOpen = false,
      isRecurringWizardOpen = false,
      editingTransaction = null,
      openTallyHistoryRequestId = ++tallyHistoryRequestCounter,
    )

    WidgetLaunchAction.OpenHistory -> refreshHistory(
      state = state.copy(
        selectedTab = MainTab.HISTORY,
        isSettingsOpen = false,
        isRecurringWizardOpen = false,
        editingTransaction = null,
        historyViewMode = HistoryViewMode.LIST,
      ),
      newFilter = HistoryFilterState(),
    )
  }

  private fun prepareQuickExpense(
    state: BudgetUiState.Main,
    preferredRole: AccountRole,
  ): BudgetUiState.Main {
    val account = state.data.accounts.firstOrNull { it.role == preferredRole }
      ?: state.loggingAccount
      ?: state.data.accounts.firstOrNull()
      ?: return state.copy(selectedTab = MainTab.HOME, isSettingsOpen = false)
    val defaultCatId = BudgetEntryRules.defaultCategoryId(
      allCategories = state.data.categories,
      accountRole = account.role,
      transactionType = TransactionType.EXPENSE,
    )
    val nextToId = state.transferToId
      ?.takeIf { it != account.id && state.data.accounts.any { acc -> acc.id == it } }
      ?: state.data.accounts.firstOrNull { it.id != account.id }?.id
    return state.copy(
      selectedTab = MainTab.HOME,
      isSettingsOpen = false,
      editingTransaction = null,
      selectedPillId = account.id,
      loggingAccountId = account.id,
      transactionType = TransactionType.EXPENSE,
      selectedCategoryId = defaultCatId,
      transferFromId = account.id,
      transferToId = nextToId,
      rawExpression = "",
      isAmountPrefilled = true,
      noteText = "",
      selectedDate = LocalDate.now(),
      inlineError = null,
    )
  }

  /**
   * Read-only BriefSnapshot hook prepared for a future brief integration stage.
   */
  fun getBriefSnapshot(): BriefSnapshot? =
    (_uiState.value as? BudgetUiState.Main)?.briefSnapshot

  private fun createInitialOnboardingState(wantsKeepPercent: Int = 20): BudgetUiState.Onboarding =
    BudgetUiState.Onboarding(
      step = 1,
      drafts = listOf(
        OnboardingAccountDraft(name = "Simplii", balanceInput = "", role = AccountRole.NEEDS),
        OnboardingAccountDraft(name = "Tangerine", balanceInput = "", role = AccountRole.WANTS),
      ),
      wantsKeepPercent = wantsKeepPercent.coerceIn(0, 100),
      today = LocalDate.now(),
    )

  private fun buildMainState(
    data: BudgetData,
    selectedTab: MainTab,
    previous: BudgetUiState.Main? = null,
    overrideRawExpression: String? = null,
    overrideIsAmountPrefilled: Boolean? = null,
    overrideNoteText: String? = null,
    overrideSelectedDate: LocalDate? = null,
    overrideFeedbackDialog: EntryFeedbackDialog? = null,
    overrideSnackbarEvent: EntrySnackbarEvent? = null,
    overrideHistoryFilter: HistoryFilterState? = null,
    overrideEditingTransaction: Transaction? = previous?.editingTransaction,
    overrideRolloverDialog: RolloverDialogState? = previous?.rolloverDialog,
    overridePendingBackup: BudgetData? = previous?.pendingBackupRestore,
    overrideBackupError: String? = previous?.backupErrorMessage,
    overrideTransactionType: TransactionType? = null,
    overrideIsSettingsOpen: Boolean = previous?.isSettingsOpen ?: false,
    overrideIsNotificationRulesOpen: Boolean = previous?.isNotificationRulesOpen ?: false,
    overrideCaughtNotificationConfirm: CaughtNotification? = previous?.caughtNotificationConfirm,
    overrideIsRecurringWizardOpen: Boolean = previous?.isRecurringWizardOpen ?: false,
    overrideIsDmzRefreshing: Boolean = previous?.isDmzRefreshing ?: false,
    overrideDmzSyncNonce: Long = previous?.dmzSyncNonce ?: 0L,
    overrideActiveCaughtNotificationId: String? = previous?.activeCaughtNotificationId,
    overrideWizardInitialAmountCents: Long = previous?.wizardInitialAmountCents ?: 0L,
    overrideWizardInitialAccountId: String = previous?.wizardInitialAccountId ?: "",
    overrideWizardInitialCategoryId: String? = previous?.wizardInitialCategoryId,
  ): BudgetUiState.Main {
    val today = LocalDate.now()
    val activeMonthKey = data.settings.activeMonthKey
    val yearMonth = BudgetMathCalculator.parseMonthKey(activeMonthKey, fallback = today)
    val daysRemaining = BudgetMathCalculator.daysRemainingIncludingToday(today = today, yearMonth = yearMonth)

    val cards = data.accounts.map { account ->
      when (account.role) {
        AccountRole.NEEDS -> AccountCardUiModel(
          account = account,
          needsSummary = BudgetMathCalculator.calculateNeedsSummary(
            account = account,
            transactions = data.transactions,
            activeMonthKey = activeMonthKey,
          ),
        )
        AccountRole.WANTS -> AccountCardUiModel(
          account = account,
          wantsSummary = BudgetMathCalculator.calculateWantsSummary(
            account = account,
            transactions = data.transactions,
            wantsKeepPercent = data.settings.wantsKeepPercent,
            today = today,
            activeMonthKey = activeMonthKey,
          ),
        )
        AccountRole.OTHER -> AccountCardUiModel(account = account)
      }
    }

    val defaultLoggingId = data.accounts.firstOrNull()?.id.orEmpty()
    val resolvedLoggingId = previous?.loggingAccountId
      ?.takeIf { prevId -> data.accounts.any { it.id == prevId } }
      ?: defaultLoggingId
    val resolvedPillId = previous?.selectedPillId
      ?.takeIf { pillId -> pillId == COMBINED_PILL_ID || data.accounts.any { it.id == pillId } }
      ?: resolvedLoggingId

    val loggingRole = data.accounts.firstOrNull { it.id == resolvedLoggingId }?.role ?: AccountRole.OTHER
    val desiredType = overrideTransactionType ?: previous?.transactionType ?: TransactionType.EXPENSE
    val resolvedType = if (desiredType == TransactionType.TRANSFER && data.accounts.size < 2) {
      TransactionType.EXPENSE
    } else {
      desiredType
    }

    val scoped = BudgetEntryRules.scopedCategories(data.categories, loggingRole, resolvedType)
    val resolvedCategoryId = previous?.selectedCategoryId
      ?.takeIf { prevCatId -> scoped.any { it.id == prevCatId } }
      ?: BudgetEntryRules.defaultCategoryId(data.categories, loggingRole, resolvedType)

    val resolvedFromId = previous?.transferFromId
      ?.takeIf { fromId -> data.accounts.any { it.id == fromId } }
      ?: resolvedLoggingId
    val resolvedToId = previous?.transferToId
      ?.takeIf { toId -> toId != resolvedFromId && data.accounts.any { it.id == toId } }
      ?: data.accounts.firstOrNull { it.id != resolvedFromId }?.id

    val resolvedFilter = overrideHistoryFilter ?: previous?.historyFilter ?: HistoryFilterState()
    val filtered = HistoryEngine.filterTransactions(data = data, filter = resolvedFilter, today = today)
    val summary = HistoryEngine.summarizeFiltered(filtered = filtered, data = data)
    val dayGroups = HistoryEngine.groupByDate(filtered = filtered)
    val snapshot = BudgetMathCalculator.buildBriefSnapshot(data = data, today = today)
    val dmzSorted = DmzEngine.sortItems(data.dmzItems, today)
    val dmzDueThisMonth = DmzEngine.calculateDueThisMonthCents(data.dmzItems, today)
    val dmzBnplHorizon = DmzEngine.calculateBnplHorizonSummary(data.dmzItems)
    val dmzBnplRemaining = dmzBnplHorizon.totalRemainingCents
    val hasDmzAlert = DmzEngine.hasDueTodayOrOverdue(data.dmzItems, today)
    val tallySnapshot = TallyEngine.buildSnapshot(data.tallyEntries, YearMonth.from(today))

    return BudgetUiState.Main(
      data = data,
      selectedTab = selectedTab,
      isSettingsOpen = overrideIsSettingsOpen,
      isNotificationRulesOpen = overrideIsNotificationRulesOpen,
      caughtNotificationConfirm = overrideCaughtNotificationConfirm,
      accountCards = cards,
      totalBalanceCents = data.accounts.sumOf { it.currentBalanceCents },
      activeMonthName = BudgetMathCalculator.monthDisplayName(activeMonthKey),
      daysRemainingInMonth = daysRemaining,
      selectedPillId = resolvedPillId,
      loggingAccountId = resolvedLoggingId,
      transactionType = resolvedType,
      rawExpression = overrideRawExpression ?: previous?.rawExpression.orEmpty(),
      isAmountPrefilled = overrideIsAmountPrefilled ?: previous?.isAmountPrefilled ?: true,
      inlineError = null,
      selectedCategoryId = resolvedCategoryId,
      selectedDate = overrideSelectedDate ?: previous?.selectedDate ?: today,
      noteText = overrideNoteText ?: previous?.noteText.orEmpty(),
      transferFromId = resolvedFromId,
      transferToId = resolvedToId,
      feedbackDialog = overrideFeedbackDialog,
      snackbarEvent = overrideSnackbarEvent,
      historyFilter = resolvedFilter,
      historyFiltered = filtered,
      historySummary = summary,
      historyDayGroups = dayGroups,
      editingTransaction = overrideEditingTransaction,
      historyViewMode = previous?.historyViewMode ?: HistoryViewMode.LIST,
      analyticsPeriod = previous?.analyticsPeriod ?: AnalyticsPeriod.THIS_MONTH,
      analyticsGroup = previous?.analyticsGroup ?: AnalyticsGroup.WANTS,
      rolloverDialog = overrideRolloverDialog,
      pendingBackupRestore = overridePendingBackup,
      backupErrorMessage = overrideBackupError,
      briefSnapshot = snapshot,
      openFavoritesRequestId = previous?.openFavoritesRequestId ?: 0L,
      openTallyCustomRequestId = previous?.openTallyCustomRequestId ?: 0L,
      openTallyHistoryRequestId = previous?.openTallyHistoryRequestId ?: 0L,
      isRecurringWizardOpen = overrideIsRecurringWizardOpen,
      dmzSubTab = previous?.dmzSubTab ?: DmzSubTab.BILLS,
      dmzSortedItems = dmzSorted,
      dmzDueThisMonthCents = dmzDueThisMonth,
      dmzTotalBnplRemainingCents = dmzBnplRemaining,
      dmzBnplHorizon = dmzBnplHorizon,
      hasDmzDueOrOverdue = hasDmzAlert,
      isDmzRefreshing = overrideIsDmzRefreshing,
      dmzSyncNonce = overrideDmzSyncNonce,
      tallySnapshot = tallySnapshot,
      activeCaughtNotificationId = overrideActiveCaughtNotificationId,
      wizardInitialAmountCents = overrideWizardInitialAmountCents,
      wizardInitialAccountId = overrideWizardInitialAccountId,
      wizardInitialCategoryId = overrideWizardInitialCategoryId,
      ruleReplayPreview = previous?.ruleReplayPreview,
    )
  }

  private fun refreshHistory(state: BudgetUiState.Main, newFilter: HistoryFilterState): BudgetUiState.Main {
    val filtered = HistoryEngine.filterTransactions(data = state.data, filter = newFilter)
    return state.copy(
      historyFilter = newFilter,
      historyFiltered = filtered,
      historySummary = HistoryEngine.summarizeFiltered(filtered = filtered, data = state.data),
      historyDayGroups = HistoryEngine.groupByDate(filtered = filtered),
    )
  }

  // --- Onboarding Actions ---

  fun updateDraftName(id: String, newName: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding) return@update state
      state.copy(
        drafts = state.drafts.map { draft ->
          if (draft.id == id) draft.copy(name = newName, nameError = false) else draft
        },
      )
    }
  }

  fun updateDraftBalance(id: String, newInput: String) {
    val filtered = newInput.filter { it.isDigit() || it == '.' || it == ',' || it == '$' }
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding) return@update state
      state.copy(
        drafts = state.drafts.map { draft ->
          if (draft.id == id) {
            val isValid = filtered.isBlank() || CurrencyFormatter.parseCadToCents(filtered) != null
            draft.copy(balanceInput = filtered, balanceError = !isValid)
          } else {
            draft
          }
        },
      )
    }
  }

  fun updateDraftRole(id: String, newRole: AccountRole) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding) return@update state
      state.copy(
        drafts = state.drafts.map { draft ->
          if (draft.id == id) draft.copy(role = newRole) else draft
        },
      )
    }
  }

  fun goToOnboardingStep2() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding) return@update state
      val validatedDrafts = state.drafts.map { draft ->
        draft.copy(
          nameError = draft.name.trim().isEmpty(),
          balanceError = draft.parsedBalanceCents == null,
        )
      }
      val hasError = validatedDrafts.any { it.nameError || it.balanceError }
      if (hasError || validatedDrafts.isEmpty()) {
        state.copy(drafts = validatedDrafts)
      } else {
        state.copy(drafts = validatedDrafts, step = 2)
      }
    }
  }

  fun backToOnboardingStep1() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding) return@update state
      state.copy(step = 1)
    }
  }

  fun updateWantsKeepPercent(percent: Int) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding) return@update state
      state.copy(wantsKeepPercent = percent.coerceIn(0, 100))
    }
  }

  fun finishOnboarding() {
    val current = _uiState.value as? BudgetUiState.Onboarding ?: return
    if (current.isSaving) return

    val validatedDrafts = current.drafts.map { draft ->
      draft.copy(
        nameError = draft.name.trim().isEmpty(),
        balanceError = draft.parsedBalanceCents == null,
      )
    }
    if (validatedDrafts.any { it.nameError || it.balanceError } || validatedDrafts.isEmpty() || validatedDrafts.size > LocalJsonRepository.MAX_ACCOUNTS) {
      _uiState.value = current.copy(step = 1, drafts = validatedDrafts.take(LocalJsonRepository.MAX_ACCOUNTS))
      return
    }

    _uiState.value = current.copy(isSaving = true)

    viewModelScope.launch {
      val baseData = cachedData ?: repository.defaultBudgetData()
      val createdAccounts = validatedDrafts.map { draft ->
        val startCents = draft.parsedBalanceCents ?: 0L
        Account(
          id = draft.id,
          name = draft.name.trim(),
          role = draft.role,
          currentBalanceCents = startCents,
          startOfMonthBalanceCents = startCents,
          monthInflowCents = startCents,
        )
      }
      val updatedData = baseData.copy(
        accounts = createdAccounts,
        transactions = emptyList(),
        settings = baseData.settings.copy(
          onboardingComplete = true,
          activeMonthKey = BudgetMathCalculator.currentMonthKey(current.today),
          wantsKeepPercent = current.wantsKeepPercent.coerceIn(0, 100),
        ),
      )
      persistFreshMutation { updatedData }
      _uiState.value = buildMainState(updatedData, MainTab.HOME)
    }
  }

  // --- Stage 2 Home Entry Actions ---

  fun selectAccountPill(pillId: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      if (pillId == COMBINED_PILL_ID) {
        return@update state.copy(
          selectedPillId = COMBINED_PILL_ID,
          inlineError = null,
        )
      }
      val account = state.data.accounts.firstOrNull { it.id == pillId } ?: return@update state
      val targetType = TransactionType.EXPENSE
      val scoped = BudgetEntryRules.scopedCategories(
        allCategories = state.data.categories,
        accountRole = account.role,
        transactionType = targetType,
      )
      val newCategoryId = state.selectedCategoryId
        ?.takeIf { prevId -> scoped.any { it.id == prevId } }
        ?: BudgetEntryRules.defaultCategoryId(
          allCategories = state.data.categories,
          accountRole = account.role,
          transactionType = targetType,
        )
      val newToId = if (state.transferToId == account.id || state.transferToId == null) {
        state.data.accounts.firstOrNull { it.id != account.id }?.id
      } else {
        state.transferToId
      }
      state.copy(
        selectedPillId = account.id,
        loggingAccountId = account.id,
        transactionType = targetType,
        selectedCategoryId = newCategoryId,
        transferFromId = account.id,
        transferToId = newToId,
        inlineError = null,
      )
    }
  }

  fun selectLoggingAccount(accountId: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val account = state.data.accounts.firstOrNull { it.id == accountId } ?: return@update state
      val targetType = TransactionType.EXPENSE
      val scoped = BudgetEntryRules.scopedCategories(
        allCategories = state.data.categories,
        accountRole = account.role,
        transactionType = targetType,
      )
      val newCategoryId = state.selectedCategoryId
        ?.takeIf { prevId -> scoped.any { it.id == prevId } }
        ?: BudgetEntryRules.defaultCategoryId(
          allCategories = state.data.categories,
          accountRole = account.role,
          transactionType = targetType,
        )
      val newToId = if (state.transferToId == account.id || state.transferToId == null) {
        state.data.accounts.firstOrNull { it.id != account.id }?.id
      } else {
        state.transferToId
      }
      state.copy(
        loggingAccountId = account.id,
        transactionType = targetType,
        selectedCategoryId = newCategoryId,
        transferFromId = account.id,
        transferToId = newToId,
        inlineError = null,
      )
    }
  }

  fun selectTransactionType(type: TransactionType) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      if (type == TransactionType.TRANSFER && state.data.accounts.size < 2) {
        return@update state
      }
      val role = state.loggingAccount?.role ?: AccountRole.OTHER
      val newCategoryId = BudgetEntryRules.defaultCategoryId(
        allCategories = state.data.categories,
        accountRole = role,
        transactionType = type,
      )
      val fromId = state.loggingAccountId
      val toId = state.transferToId
        ?.takeIf { it != fromId && state.data.accounts.any { acc -> acc.id == it } }
        ?: state.data.accounts.firstOrNull { it.id != fromId }?.id

      state.copy(
        transactionType = type,
        selectedCategoryId = newCategoryId,
        transferFromId = if (type == TransactionType.TRANSFER) fromId else state.transferFromId,
        transferToId = if (type == TransactionType.TRANSFER) toId else state.transferToId,
        inlineError = null,
      )
    }
  }

  fun selectTransferFrom(accountId: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val nextTo = if (state.transferToId == accountId) {
        state.data.accounts.firstOrNull { it.id != accountId }?.id
      } else {
        state.transferToId
      }
      state.copy(transferFromId = accountId, transferToId = nextTo, inlineError = null)
    }
  }

  fun selectTransferTo(accountId: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val nextFrom = if (state.transferFromId == accountId) {
        state.data.accounts.firstOrNull { it.id != accountId }?.id
      } else {
        state.transferFromId
      }
      state.copy(transferFromId = nextFrom, transferToId = accountId, inlineError = null)
    }
  }

  fun swapTransferAccounts() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main || state.data.accounts.size < 2) return@update state
      val currentFrom = state.transferFromAccount?.id ?: return@update state
      val currentTo = state.transferToAccount?.id ?: return@update state
      state.copy(transferFromId = currentTo, transferToId = currentFrom, inlineError = null)
    }
  }

  fun onDigitPressed(digit: Char) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val base = if (state.isAmountPrefilled) "" else state.rawExpression
      val dotIndex = base.indexOf('.')
      if (dotIndex != -1 && base.length - dotIndex - 1 >= 2) {
        return@update state
      }
      if (dotIndex == -1 && base.length >= 10) {
        return@update state
      }
      val updated = when {
        base == "0" && digit == '0' -> base
        base == "0" && digit != '0' -> digit.toString()
        else -> base + digit
      }
      state.copy(
        rawExpression = updated,
        isAmountPrefilled = false,
        inlineError = null,
      )
    }
  }

  fun onDecimalPressed() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val base = if (state.isAmountPrefilled) "" else state.rawExpression
      if (base.contains('.')) return@update state
      val updated = if (base.isEmpty()) "0." else "$base."
      state.copy(
        rawExpression = updated,
        isAmountPrefilled = false,
        inlineError = null,
      )
    }
  }

  fun onBackspacePressed() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      if (state.rawExpression.isEmpty()) return@update state
      if (state.isAmountPrefilled) {
        return@update state.copy(rawExpression = "", isAmountPrefilled = true, inlineError = null)
      }
      val trimmed = state.rawExpression.dropLast(1)
      state.copy(
        rawExpression = trimmed,
        isAmountPrefilled = trimmed.isEmpty(),
        inlineError = null,
      )
    }
  }

  fun onClearAmountPressed() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(rawExpression = "", isAmountPrefilled = true, inlineError = null)
    }
  }

  fun selectCategory(categoryId: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(selectedCategoryId = categoryId)
    }
  }

  fun selectDate(date: LocalDate) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(selectedDate = date)
    }
  }

  fun updateNote(note: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(noteText = note.trim())
    }
  }

  fun dismissFeedbackDialog() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(feedbackDialog = null)
    }
  }

  fun clearSnackbarEvent() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(snackbarEvent = null)
    }
  }

  fun saveEntry() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val amountCents = CurrencyFormatter.parseCadToCents(current.rawExpression)
    if (amountCents == null || amountCents <= 0L) {
      _uiState.value = current.copy(
        rawExpression = "",
        isAmountPrefilled = true,
        inlineError = EntryInlineError.ZERO_OR_NEGATIVE,
      )
      return
    }

    val sourceAccountId = if (current.transactionType == TransactionType.TRANSFER) {
      current.transferFromAccount?.id ?: return
    } else {
      current.loggingAccount?.id ?: return
    }
    val toAccountId = if (current.transactionType == TransactionType.TRANSFER) {
      current.transferToAccount?.id
    } else {
      null
    }
    val categoryId = if (current.transactionType == TransactionType.TRANSFER) {
      null
    } else {
      current.selectedCategory?.id
    }

    val today = LocalDate.now()
    val timestamp = BudgetEntryRules.timestampForDate(
      selectedDate = current.selectedDate,
      today = today,
    )

    val result = BudgetEntryRules.applyTransaction(
      data = current.data,
      type = current.transactionType,
      amountCents = amountCents,
      accountId = sourceAccountId,
      toAccountId = toAccountId,
      categoryId = categoryId,
      timestampEpochMillis = timestamp,
      note = current.noteText,
      today = today,
    )

    when (result) {
      is SaveTransactionResult.InvalidAmount -> {
        _uiState.value = current.copy(inlineError = EntryInlineError.ZERO_OR_NEGATIVE)
      }
      is SaveTransactionResult.InvalidTransferAccounts -> {
        _uiState.value = current.copy(inlineError = EntryInlineError.TRANSFER_SAME_ACCOUNT)
      }
      is SaveTransactionResult.OverdraftBlocked -> {
        _uiState.value = current.copy(
          rawExpression = CurrencyFormatter.formatEditable(amountCents),
          isAmountPrefilled = true,
          inlineError = null,
          feedbackDialog = EntryFeedbackDialog.OverdraftBlocked(
            accountName = result.accountName,
            availableBalanceCents = result.availableBalanceCents,
          ),
        )
      }
      is SaveTransactionResult.Success -> {
        val caughtId = current.activeCaughtNotificationId
        val updatedData = if (caughtId != null) {
          result.updatedData.copy(
            caughtNotifications = result.updatedData.caughtNotifications
              .filterNot { it.id == caughtId && it.isStage1Parked }
              .map { if (it.id == caughtId) it.copy(handled = true) else it },
          )
        } else {
          result.updatedData
        }
        val warning = result.warning
        val dialog = if (warning is EntryWarning.WantsKeepDipped) {
          EntryFeedbackDialog.WantsKeepDipped(
            accountName = warning.accountName,
            dippedAmountCents = warning.dippedAmountCents,
            keepTargetCents = warning.keepTargetCents,
            newBalanceCents = warning.newBalanceCents,
          )
        } else {
          null
        }
        val snackbar = when (warning) {
          is EntryWarning.WantsPaceOver -> EntrySnackbarEvent.WantsPaceOver(
            id = ++snackbarCounter,
            overAmountCents = warning.overAmountCents,
          )
          is EntryWarning.None -> EntrySnackbarEvent.Saved(
            id = ++snackbarCounter,
            amountCents = amountCents,
          )
          is EntryWarning.WantsKeepDipped -> null
        }

        val returnToWatchtower = pendingWatchtowerOneTime
        val recentId = pendingOneTimeRecentId
        val recentPackage = pendingOneTimePackage
        val recentTitle = pendingOneTimeTitle
        val recentBody = pendingOneTimeBody
        clearPendingWatchtowerOneTime()
        if (recentId != null || recentPackage != null) {
          runCatching {
            RecentNotificationStore.markHandled(
              context = getApplication(),
              itemId = recentId,
              packageName = recentPackage,
              title = recentTitle,
              body = recentBody,
            )
          }
        }
        persistAndRefresh(
          updatedData = updatedData,
          previous = current,
          snackbar = snackbar,
          overrideRawExpression = "",
          overrideIsAmountPrefilled = true,
          overrideNoteText = "",
          overrideSelectedDate = today,
          overrideFeedbackDialog = dialog,
          overrideActiveCaughtNotificationId = null,
          overrideIsNotificationRulesOpen = if (returnToWatchtower) true else current.isNotificationRulesOpen,
        )
      }
    }
  }

  // --- Favorites Speed-Dial Actions ---

  /**
   * Instantly logs a Favorite template dated LocalDate.now() using Home's exact
   * validation & math pipeline. Includes a ~1s debounce / in-flight guard so rapid
   * double-taps cannot log duplicates.
   *
   * @return true if the Favorites bottom sheet should close (save succeeded or overdraft dialog shown).
   */
  fun logFavoriteInstant(favoriteId: String): Boolean {
    val current = _uiState.value as? BudgetUiState.Main ?: return false
    val favorite = current.data.favorites.firstOrNull { it.id == favoriteId } ?: return false

    val nowMs = System.currentTimeMillis()
    if (favoriteLogInFlight || (nowMs - lastFavoriteLogAtMs) < 1_000L) {
      return false
    }
    favoriteLogInFlight = true
    lastFavoriteLogAtMs = nowMs

    val today = LocalDate.now()
    val timestamp = BudgetEntryRules.timestampForDate(selectedDate = today, today = today)
    val newTxId = UUID.randomUUID().toString()
    val typedAmountCents = if (!current.isAmountPrefilled) {
      CurrencyFormatter.parseCadToCents(current.rawExpression)?.takeIf { it > 0L }
    } else {
      null
    }
    val effectiveAmountCents = typedAmountCents ?: favorite.amountCents

    val result = BudgetEntryRules.applyTransaction(
      data = current.data,
      type = favorite.type,
      amountCents = effectiveAmountCents,
      accountId = favorite.accountId,
      toAccountId = favorite.toAccountId,
      categoryId = favorite.categoryId,
      timestampEpochMillis = timestamp,
      note = favorite.note,
      today = today,
      transactionId = newTxId,
    )

    when (result) {
      is SaveTransactionResult.InvalidAmount -> {
        favoriteLogInFlight = false
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked("Favorite amount must be greater than $0.00."),
        )
        return true
      }
      is SaveTransactionResult.InvalidTransferAccounts -> {
        favoriteLogInFlight = false
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked("Pick two different accounts for a transfer favorite."),
        )
        return true
      }
      is SaveTransactionResult.OverdraftBlocked -> {
        favoriteLogInFlight = false
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.OverdraftBlocked(
            accountName = result.accountName,
            availableBalanceCents = result.availableBalanceCents,
          ),
        )
        return true
      }
      is SaveTransactionResult.Success -> {
        val updatedData = result.updatedData
        val warning = result.warning
        val dialog = if (warning is EntryWarning.WantsKeepDipped) {
          EntryFeedbackDialog.WantsKeepDipped(
            accountName = warning.accountName,
            dippedAmountCents = warning.dippedAmountCents,
            keepTargetCents = warning.keepTargetCents,
            newBalanceCents = warning.newBalanceCents,
            undoTransactionId = newTxId,
          )
        } else {
          null
        }
        val snackbar = when (warning) {
          is EntryWarning.WantsPaceOver -> EntrySnackbarEvent.FavoriteLogged(
            id = ++snackbarCounter,
            label = favorite.label,
            amountCents = effectiveAmountCents,
            overPace = true,
            undoTransactionId = newTxId,
          )
          is EntryWarning.None -> EntrySnackbarEvent.FavoriteLogged(
            id = ++snackbarCounter,
            label = favorite.label,
            amountCents = effectiveAmountCents,
            overPace = false,
            undoTransactionId = newTxId,
          )
          is EntryWarning.WantsKeepDipped -> null
        }

        persistAndRefresh(
          updatedData = updatedData,
          previous = current,
          snackbar = snackbar,
          overrideRawExpression = if (typedAmountCents != null) "" else null,
          overrideIsAmountPrefilled = if (typedAmountCents != null) true else null,
          overrideFeedbackDialog = dialog,
          onSaveFinished = { favoriteLogInFlight = false },
        )
        return true
      }
    }
  }

  /**
   * Reverts a newly created transaction (e.g., from Favorite instant-log Undo),
   * restoring exact prior account balances and monthInflowCents.
   */
  fun undoTransaction(transactionId: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val result = HistoryEngine.deleteTransaction(current.data, transactionId)
    if (result is HistoryMutationResult.Success) {
      persistAndRefresh(
        updatedData = result.updatedData,
        previous = current,
        snackbar = EntrySnackbarEvent.Undone(id = ++snackbarCounter),
      )
    } else {
      _uiState.value = current.copy(feedbackDialog = null)
    }
  }

  /**
   * Loads a Favorite template into the Home keypad without saving,
   * setting date to Today so the user can adjust before tapping Save.
   */
  fun loadFavoriteIntoKeypad(favoriteId: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val favorite = current.data.favorites.firstOrNull { it.id == favoriteId } ?: return
    val targetAccount = current.data.accounts.firstOrNull { it.id == favorite.accountId } ?: return

    val nextPillId = if (current.isCombinedSelected) COMBINED_PILL_ID else targetAccount.id
    val nextTransferFrom = if (favorite.type == TransactionType.TRANSFER) {
      targetAccount.id
    } else {
      current.transferFromId
    }
    val nextTransferTo = if (favorite.type == TransactionType.TRANSFER) {
      favorite.toAccountId?.takeIf { id -> id != targetAccount.id && current.data.accounts.any { it.id == id } }
        ?: current.data.accounts.firstOrNull { it.id != targetAccount.id }?.id
    } else {
      current.transferToId
    }
    val scoped = BudgetEntryRules.scopedCategories(
      allCategories = current.data.categories,
      accountRole = targetAccount.role,
      transactionType = favorite.type,
    )
    val validCategoryId = favorite.categoryId?.takeIf { id -> scoped.any { it.id == id } }
      ?: BudgetEntryRules.defaultCategoryId(current.data.categories, targetAccount.role, favorite.type)

    val preserveTypedAmount = !current.isAmountPrefilled && current.hasNonZeroAmount
    val nextRawExpression = if (preserveTypedAmount) {
      current.rawExpression
    } else {
      String.format(Locale.ROOT, "%.2f", favorite.amountCents / 100.0)
    }
    _uiState.value = current.copy(
      selectedTab = MainTab.HOME,
      isSettingsOpen = false,
      selectedPillId = nextPillId,
      loggingAccountId = targetAccount.id,
      transactionType = favorite.type,
      transferFromId = nextTransferFrom,
      transferToId = nextTransferTo,
      selectedCategoryId = if (favorite.type == TransactionType.TRANSFER) null else validCategoryId,
      rawExpression = nextRawExpression,
      isAmountPrefilled = !preserveTypedAmount,
      inlineError = null,
      noteText = favorite.note,
      selectedDate = LocalDate.now(),
    )
  }

  fun addFavorite(
    label: String,
    type: TransactionType,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    amountCents: Long,
    note: String,
  ): FavoriteMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return FavoriteMutationResult.EmptyLabel
    val result = FavoritesManager.addFavorite(
      data = current.data,
      rawLabel = label,
      type = type,
      accountId = accountId,
      toAccountId = toAccountId,
      categoryId = categoryId,
      amountCents = amountCents,
      rawNote = note,
    )
    if (result is FavoriteMutationResult.Success) {
      persistAndRefresh(
        updatedData = result.updatedData,
        previous = current,
        snackbar = EntrySnackbarEvent.FavoriteSaved(
          id = ++snackbarCounter,
          label = result.favorite?.label ?: label.trim(),
        ),
      )
    }
    return result
  }

  fun updateFavorite(
    favoriteId: String,
    label: String,
    type: TransactionType,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    amountCents: Long,
    note: String,
  ): FavoriteMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return FavoriteMutationResult.NotFound
    val result = FavoritesManager.updateFavorite(
      data = current.data,
      favoriteId = favoriteId,
      rawLabel = label,
      type = type,
      accountId = accountId,
      toAccountId = toAccountId,
      categoryId = categoryId,
      amountCents = amountCents,
      rawNote = note,
    )
    if (result is FavoriteMutationResult.Success) {
      persistAndRefresh(result.updatedData, current)
    }
    return result
  }

  fun moveFavorite(favoriteId: String, direction: Int) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val result = FavoritesManager.moveFavorite(current.data, favoriteId, direction)
    if (result is FavoriteMutationResult.Success) {
      persistAndRefresh(result.updatedData, current)
    }
  }

  fun deleteFavorite(favoriteId: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val result = FavoritesManager.deleteFavorite(current.data, favoriteId)
    if (result is FavoriteMutationResult.Success) {
      persistAndRefresh(
        updatedData = result.updatedData,
        previous = current,
        snackbar = EntrySnackbarEvent.Deleted(id = ++snackbarCounter),
      )
    }
  }

  fun saveTransactionAsFavorite(transaction: Transaction, label: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val result = FavoritesManager.addFavorite(
      data = current.data,
      rawLabel = label,
      type = transaction.type,
      accountId = transaction.accountId,
      toAccountId = transaction.toAccountId,
      categoryId = transaction.categoryId,
      amountCents = transaction.amountCents,
      rawNote = transaction.note,
    )
    if (result is FavoriteMutationResult.Success) {
      persistAndRefresh(
        updatedData = result.updatedData,
        previous = current,
        snackbar = EntrySnackbarEvent.FavoriteSaved(
          id = ++snackbarCounter,
          label = result.favorite?.label ?: label.trim(),
        ),
      )
    }
  }

  // --- Stage 3 History Search, Filter & Edit/Delete Actions ---

  fun updateHistorySearch(query: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      refreshHistory(state, state.historyFilter.copy(searchQuery = query))
    }
  }

  fun setHistoryAccountFilter(accountId: String?) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      refreshHistory(state, state.historyFilter.copy(accountId = accountId))
    }
  }

  fun setHistoryTypeFilter(type: TransactionType?) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val nextCat = if (type == TransactionType.TRANSFER) null else state.historyFilter.categoryId
      refreshHistory(state, state.historyFilter.copy(type = type, categoryId = nextCat))
    }
  }

  fun setHistoryCategoryFilter(categoryId: String?) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      refreshHistory(state, state.historyFilter.copy(categoryId = categoryId))
    }
  }

  fun setHistoryDateFilter(
    preset: DateRangePreset,
    customStartDate: LocalDate? = null,
    customEndDate: LocalDate? = null,
  ) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      refreshHistory(
        state,
        state.historyFilter.copy(
          datePreset = preset,
          customStartDate = if (preset == DateRangePreset.CUSTOM) customStartDate else null,
          customEndDate = if (preset == DateRangePreset.CUSTOM) customEndDate else null,
        ),
      )
    }
  }

  fun clearHistoryFilters() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      refreshHistory(state, HistoryFilterState())
    }
  }

  // --- Stage 4.2 History Charts Actions ---

  fun setHistoryViewMode(mode: HistoryViewMode) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(historyViewMode = mode)
    }
  }

  fun setAnalyticsPeriod(period: AnalyticsPeriod) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(analyticsPeriod = period)
    }
  }

  fun setAnalyticsGroup(group: AnalyticsGroup) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(analyticsGroup = group)
    }
  }

  fun jumpToHistoryFromChart(
    categoryId: String,
    group: AnalyticsGroup,
    period: AnalyticsPeriod,
  ) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val datePreset = when (period) {
        AnalyticsPeriod.THIS_MONTH -> DateRangePreset.THIS_MONTH
        AnalyticsPeriod.LAST_MONTH -> DateRangePreset.LAST_MONTH
        AnalyticsPeriod.ALL_TIME -> DateRangePreset.ALL
      }
      val type = if (group == AnalyticsGroup.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
      val scopedAccountId = when (group) {
        AnalyticsGroup.WANTS -> state.data.accounts
          .filter { it.role == AccountRole.WANTS }
          .singleOrNull()
          ?.id
        AnalyticsGroup.NEEDS -> state.data.accounts
          .filter { it.role == AccountRole.NEEDS }
          .singleOrNull()
          ?.id
        AnalyticsGroup.INCOME -> null
      }
      val nextFilter = HistoryFilterState(
        searchQuery = "",
        accountId = scopedAccountId,
        type = type,
        categoryId = categoryId.takeIf { it.isNotEmpty() },
        datePreset = datePreset,
      )
      refreshHistory(state.copy(historyViewMode = HistoryViewMode.LIST), nextFilter)
    }
  }

  fun openEditTransaction(transaction: Transaction) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(editingTransaction = transaction)
    }
  }

  fun dismissEditTransaction() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(editingTransaction = null)
    }
  }

  fun saveEditedTransaction(
    originalId: String,
    updatedType: TransactionType,
    updatedAmountCents: Long,
    updatedAccountId: String,
    updatedToAccountId: String?,
    updatedCategoryId: String?,
    updatedDate: LocalDate,
    updatedNote: String,
  ) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val today = LocalDate.now()
    val timestamp = BudgetEntryRules.timestampForDate(
      selectedDate = updatedDate,
      today = today,
    )

    val result = HistoryEngine.editTransaction(
      data = current.data,
      originalId = originalId,
      updatedType = updatedType,
      updatedAmountCents = updatedAmountCents,
      updatedAccountId = updatedAccountId,
      updatedToAccountId = updatedToAccountId,
      updatedCategoryId = updatedCategoryId,
      updatedTimestampEpochMillis = timestamp,
      updatedNote = updatedNote,
      today = today,
    )

    when (result) {
      is HistoryMutationResult.OverdraftBlocked -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked(reason = result.reason),
        )
      }
      is HistoryMutationResult.InvalidAmount -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked("Enter a valid amount greater than $0.00."),
        )
      }
      is HistoryMutationResult.InvalidTransferAccounts -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked("Pick two different accounts for a transfer."),
        )
      }
      is HistoryMutationResult.NotFound -> {
        _uiState.value = current.copy(editingTransaction = null)
      }
      is HistoryMutationResult.Success -> {
        val updatedData = result.updatedData
        val warning = result.warning
        val dialog = if (warning is EntryWarning.WantsKeepDipped) {
          EntryFeedbackDialog.WantsKeepDipped(
            accountName = warning.accountName,
            dippedAmountCents = warning.dippedAmountCents,
            keepTargetCents = warning.keepTargetCents,
            newBalanceCents = warning.newBalanceCents,
          )
        } else {
          null
        }
        val snackbar = when (warning) {
          is EntryWarning.WantsPaceOver -> EntrySnackbarEvent.WantsPaceOver(
            id = ++snackbarCounter,
            overAmountCents = warning.overAmountCents,
          )
          is EntryWarning.None -> EntrySnackbarEvent.Updated(id = ++snackbarCounter)
          is EntryWarning.WantsKeepDipped -> null
        }

        persistAndRefresh(
          updatedData = updatedData,
          previous = current,
          snackbar = snackbar,
          overrideFeedbackDialog = dialog,
          overrideEditingTransaction = null,
        )
      }
    }
  }

  fun saveCopiedTransaction(
    type: TransactionType,
    amountCents: Long,
    accountId: String,
    toAccountId: String?,
    categoryId: String?,
    date: LocalDate,
    note: String,
  ) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val today = LocalDate.now()
    val timestamp = BudgetEntryRules.timestampForDate(
      selectedDate = date,
      today = today,
    )

    val result = BudgetEntryRules.applyTransaction(
      data = current.data,
      type = type,
      amountCents = amountCents,
      accountId = accountId,
      toAccountId = toAccountId,
      categoryId = categoryId,
      timestampEpochMillis = timestamp,
      note = note,
      today = today,
    )

    when (result) {
      is SaveTransactionResult.InvalidAmount -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked("Enter a valid amount greater than $0.00."),
        )
      }
      is SaveTransactionResult.InvalidTransferAccounts -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked("Pick two different accounts for a transfer."),
        )
      }
      is SaveTransactionResult.OverdraftBlocked -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.OverdraftBlocked(
            accountName = result.accountName,
            availableBalanceCents = result.availableBalanceCents,
          ),
        )
      }
      is SaveTransactionResult.Success -> {
        val updatedData = result.updatedData
        val warning = result.warning
        val dialog = if (warning is EntryWarning.WantsKeepDipped) {
          EntryFeedbackDialog.WantsKeepDipped(
            accountName = warning.accountName,
            dippedAmountCents = warning.dippedAmountCents,
            keepTargetCents = warning.keepTargetCents,
            newBalanceCents = warning.newBalanceCents,
          )
        } else {
          null
        }
        val snackbar = when (warning) {
          is EntryWarning.WantsPaceOver -> EntrySnackbarEvent.WantsPaceOver(
            id = ++snackbarCounter,
            overAmountCents = warning.overAmountCents,
          )
          is EntryWarning.None -> EntrySnackbarEvent.Copied(id = ++snackbarCounter)
          is EntryWarning.WantsKeepDipped -> null
        }

        persistAndRefresh(
          updatedData = updatedData,
          previous = current,
          snackbar = snackbar,
          overrideFeedbackDialog = dialog,
          overrideEditingTransaction = null,
        )
      }
    }
  }

  fun deleteTransaction(transactionId: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val result = HistoryEngine.deleteTransaction(
      data = current.data,
      transactionId = transactionId,
    )

    when (result) {
      is HistoryMutationResult.OverdraftBlocked -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked(reason = result.reason),
        )
      }
      is HistoryMutationResult.Success -> {
        val updatedData = result.updatedData
        val snackbar = EntrySnackbarEvent.Deleted(id = ++snackbarCounter)
        persistAndRefresh(
          updatedData = updatedData,
          previous = current,
          snackbar = snackbar,
          overrideEditingTransaction = null,
        )
      }
      else -> {
        _uiState.value = current.copy(editingTransaction = null)
      }
    }
  }

  // --- Stage 4 Settings, Rollover & Backup Actions ---

  fun updateSettingsWantsKeepPercent(percent: Int) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val clamped = percent.coerceIn(0, 100)
    if (clamped == current.data.settings.wantsKeepPercent) return

    val updatedData = current.data.copy(
      settings = current.data.settings.copy(wantsKeepPercent = clamped),
    )
    persistAndRefresh(updatedData, current)
  }

  // --- Stage 4.1 Appearance Actions (saved immediately on every tap) ---

  private fun updateAppearance(transform: (com.example.model.AppSettings) -> com.example.model.AppSettings) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val newSettings = transform(current.data.settings)
    if (newSettings == current.data.settings) return

    val updatedData = current.data.copy(settings = newSettings)
    syncAppearanceFromData(updatedData)
    persistAndRefresh(updatedData, current)
  }

  fun updateThemeMode(mode: ThemeMode) = updateAppearance { it.copy(themeMode = mode) }

  fun updateAccentPreset(preset: AccentPreset) = updateAppearance { it.copy(accentPreset = preset) }

  fun updateCardStyle(style: CardStyle) = updateAppearance { it.copy(cardStyle = style) }

  fun updateCornerStyle(style: CornerStyle) = updateAppearance { it.copy(cornerStyle = style) }

  fun updateAmountFontStyle(style: AmountFontStyle) = updateAppearance { it.copy(amountFontStyle = style) }

  fun resetAppearance() = updateAppearance {
    it.copy(
      themeMode = ThemeMode.OLED_BLACK,
      accentPreset = AccentPreset.EMERALD,
      cardStyle = CardStyle.MINIMAL,
      cornerStyle = CornerStyle.BALANCED,
      amountFontStyle = AmountFontStyle.TABULAR_MONO,
    )
  }

  fun updateNavPillMode(mode: NavPillMode) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    if (current.data.settings.navPillMode == mode) return

    val updatedData = current.data.copy(
      settings = current.data.settings.copy(navPillMode = mode),
    )
    persistAndRefresh(updatedData, current)
  }

  // --- DMZ Alert Settings Actions ---

  private fun updateDmzAlertSettings(transform: (com.example.model.AppSettings) -> com.example.model.AppSettings) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val newSettings = transform(current.data.settings)
    if (newSettings == current.data.settings) return

    val updatedData = current.data.copy(settings = newSettings)
    persistAndRefresh(updatedData, current)
    rescheduleDmzAlerts(updatedData)
  }

  fun updateDmzAlertsEnabled(enabled: Boolean) = updateDmzAlertSettings {
    it.copy(dmzAlertsEnabled = enabled)
  }

  fun updateDmzAlertThreeDaysBefore(enabled: Boolean) = updateDmzAlertSettings {
    it.copy(dmzAlertThreeDaysBefore = enabled)
  }

  fun updateDmzAlertDayOf(enabled: Boolean) = updateDmzAlertSettings {
    it.copy(dmzAlertDayOf = enabled)
  }

  fun updateDmzAlertTime(hour: Int, minute: Int) = updateDmzAlertSettings {
    it.copy(
      dmzAlertHour = hour.coerceIn(0, 23),
      dmzAlertMinute = minute.coerceIn(0, 59),
    )
  }

  fun notifyDmzAlertPermissionDenied(message: String) {
    _uiState.update { state ->
      if (state is BudgetUiState.Main) {
        state.copy(
          snackbarEvent = EntrySnackbarEvent.Info(
            id = ++snackbarCounter,
            message = message,
          ),
        )
      } else {
        state
      }
    }
  }

  fun addSubcategory(parentId: String, name: String): CategoryMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return CategoryMutationResult.InvalidParent
    val result = SettingsManager.addSubcategory(current.data, parentId, name)
    if (result is CategoryMutationResult.Success) {
      persistAndRefresh(result.updatedData, current)
    }
    return result
  }

  fun renameSubcategory(categoryId: String, newName: String): CategoryMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return CategoryMutationResult.NotFound
    val result = SettingsManager.renameSubcategory(current.data, categoryId, newName)
    if (result is CategoryMutationResult.Success) {
      persistAndRefresh(result.updatedData, current)
    }
    return result
  }

  fun deleteSubcategory(categoryId: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val result = SettingsManager.deleteSubcategory(current.data, categoryId)
    if (result is CategoryMutationResult.Success) {
      val sanitizedData = result.updatedData.copy(
        notificationRules = result.updatedData.notificationRules.map { rule ->
          if (rule.defaultCategoryId == categoryId) rule.copy(defaultCategoryId = null) else rule
        },
        caughtNotifications = result.updatedData.caughtNotifications.map { caught ->
          if (caught.defaultCategoryId == categoryId) caught.copy(defaultCategoryId = null) else caught
        },
      )
      persistAndRefresh(
        sanitizedData,
        current,
        snackbar = EntrySnackbarEvent.Deleted(id = ++snackbarCounter),
      )
    }
  }

  fun editAccount(accountId: String, newName: String, newRole: AccountRole): AccountMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return AccountMutationResult.NotFound
    val result = SettingsManager.editAccount(current.data, accountId, newName, newRole)
    if (result is AccountMutationResult.Success) {
      persistAndRefresh(result.updatedData, current)
    }
    return result
  }

  // Month Rollover
  fun showRolloverPreview() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val previewNextMonth = BudgetMathCalculator.parseMonthKey(current.data.settings.activeMonthKey)
      .plusMonths(1)
      .toString()
    val summary = SettingsManager.buildRolloverSummary(
      data = current.data,
      newMonthKey = previewNextMonth,
    )
    _uiState.value = current.copy(
      rolloverDialog = RolloverDialogState(
        summary = summary,
        isPreview = true,
        selectedKeepPercent = current.data.settings.wantsKeepPercent,
      ),
    )
  }

  fun updateRolloverKeepPercent(percent: Int) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      val dialog = state.rolloverDialog ?: return@update state
      state.copy(rolloverDialog = dialog.copy(selectedKeepPercent = percent.coerceIn(0, 100)))
    }
  }

  fun dismissRolloverDialog() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(rolloverDialog = null)
    }
  }

  fun startTransferFromRollover() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val nextType = if (current.data.accounts.size >= 2) TransactionType.TRANSFER else TransactionType.EXPENSE
    _uiState.value = buildMainState(
      data = current.data,
      selectedTab = MainTab.HOME,
      previous = current,
      overrideRolloverDialog = null,
      overrideTransactionType = nextType,
      overrideIsSettingsOpen = false,
    )
  }

  fun confirmMonthRollover() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val dialog = current.rolloverDialog ?: return
    if (dialog.isPreview) {
      // Read-only preview never mutates saved data
      _uiState.value = current.copy(rolloverDialog = null)
      return
    }
    val updatedData = SettingsManager.applyMonthRollover(
      data = current.data,
      newMonthKey = dialog.summary.newMonthKey,
      newWantsKeepPercent = dialog.selectedKeepPercent,
    )
    val startedName = dialog.summary.newMonthName
    persistAndRefresh(
      updatedData = updatedData,
      previous = current,
      snackbar = EntrySnackbarEvent.MonthStarted(
        id = ++snackbarCounter,
        monthName = startedName,
      ),
      overrideRolloverDialog = null,
    )
  }

  // Backup & Restore
  fun buildBackupJson(): String? {
    val current = _uiState.value as? BudgetUiState.Main ?: return null
    return repository.exportJsonString(current.data)
  }

  fun notifyBackupExported() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(snackbarEvent = EntrySnackbarEvent.BackupExported(id = ++snackbarCounter))
    }
  }

  fun notifyBackupError(message: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(backupErrorMessage = message)
    }
  }

  fun stageBackupRestore(rawJson: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    when (val result = repository.parseAndValidateBackup(rawJson)) {
      is BackupValidationResult.Valid -> {
        _uiState.value = current.copy(
          pendingBackupRestore = result.data,
          backupErrorMessage = null,
        )
      }
      is BackupValidationResult.Invalid -> {
        _uiState.value = current.copy(
          pendingBackupRestore = null,
          backupErrorMessage = result.reason,
        )
      }
    }
  }

  fun confirmBackupRestore() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val restored = current.pendingBackupRestore ?: return
    syncAppearanceFromData(restored)
    persistAndRefresh(
      updatedData = restored,
      previous = current,
      snackbar = EntrySnackbarEvent.BackupRestored(id = ++snackbarCounter),
      overridePendingBackup = null,
      overrideBackupError = null,
      overrideHistoryFilter = HistoryFilterState(),
      replaceEntireSnapshot = true,
    )
    rescheduleDmzAlerts(restored)
  }

  fun dismissBackupRestore() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(pendingBackupRestore = null)
    }
  }

  fun dismissBackupError() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Main) return@update state
      state.copy(backupErrorMessage = null)
    }
  }

  private fun persistAndRefresh(
    updatedData: BudgetData,
    previous: BudgetUiState.Main,
    snackbar: EntrySnackbarEvent? = null,
    overrideRawExpression: String? = null,
    overrideIsAmountPrefilled: Boolean? = null,
    overrideNoteText: String? = null,
    overrideSelectedDate: LocalDate? = null,
    overrideFeedbackDialog: EntryFeedbackDialog? = null,
    overrideRolloverDialog: RolloverDialogState? = previous.rolloverDialog,
    overrideIsRecurringWizardOpen: Boolean = previous.isRecurringWizardOpen,
    overrideActiveCaughtNotificationId: String? = previous.activeCaughtNotificationId,
    overridePendingBackup: BudgetData? = previous.pendingBackupRestore,
    overrideBackupError: String? = previous.backupErrorMessage,
    overrideHistoryFilter: HistoryFilterState? = null,
    overrideEditingTransaction: Transaction? = previous.editingTransaction,
    overrideIsNotificationRulesOpen: Boolean = previous.isNotificationRulesOpen,
    replaceEntireSnapshot: Boolean = false,
    refreshTallyWidget: Boolean = false,
    onSaveFinished: (() -> Unit)? = null,
  ) {
    cachedData = updatedData
    _uiState.value = buildMainState(
      data = updatedData,
      selectedTab = previous.selectedTab,
      previous = previous,
      overrideRawExpression = overrideRawExpression,
      overrideIsAmountPrefilled = overrideIsAmountPrefilled,
      overrideNoteText = overrideNoteText,
      overrideSelectedDate = overrideSelectedDate,
      overrideFeedbackDialog = overrideFeedbackDialog,
      overrideSnackbarEvent = snackbar,
      overrideRolloverDialog = overrideRolloverDialog,
      overrideIsRecurringWizardOpen = overrideIsRecurringWizardOpen,
      overrideActiveCaughtNotificationId = overrideActiveCaughtNotificationId,
      overridePendingBackup = overridePendingBackup,
      overrideBackupError = overrideBackupError,
      overrideHistoryFilter = overrideHistoryFilter,
      overrideEditingTransaction = overrideEditingTransaction,
      overrideIsNotificationRulesOpen = overrideIsNotificationRulesOpen,
    )
    viewModelScope.launch {
      try {
        val saved = repository.mutate { latest ->
          if (replaceEntireSnapshot) {
            updatedData
          } else {
            BudgetDataRebase.rebase(
              latest = latest,
              base = previous.data,
              mutated = updatedData,
            )
          }
        }
        if (saved != updatedData) {
          cachedData = saved
          syncAppearanceFromData(saved)
          val latestMain = _uiState.value as? BudgetUiState.Main
          if (latestMain != null) {
            _uiState.value = buildMainState(
              data = saved,
              selectedTab = latestMain.selectedTab,
              previous = latestMain,
              overrideRawExpression = overrideRawExpression,
              overrideIsAmountPrefilled = overrideIsAmountPrefilled,
              overrideNoteText = overrideNoteText,
              overrideSelectedDate = overrideSelectedDate,
              overrideFeedbackDialog = overrideFeedbackDialog,
              overrideSnackbarEvent = snackbar,
              overrideRolloverDialog = overrideRolloverDialog,
              overrideIsRecurringWizardOpen = overrideIsRecurringWizardOpen,
              overrideActiveCaughtNotificationId = overrideActiveCaughtNotificationId,
              overridePendingBackup = overridePendingBackup,
              overrideBackupError = overrideBackupError,
              overrideHistoryFilter = overrideHistoryFilter,
              overrideEditingTransaction = overrideEditingTransaction,
              overrideIsNotificationRulesOpen = overrideIsNotificationRulesOpen,
            )
          }
        } else {
          cachedData = saved
        }
        if (refreshTallyWidget) {
          WidgetUpdater.refreshTallyOnlySuspend(getApplication())
        }
      } finally {
        onSaveFinished?.invoke()
      }
    }
  }

  private suspend fun persistFreshMutation(transform: (BudgetData) -> BudgetData): BudgetData {
    val saved = repository.mutate(transform)
    cachedData = saved
    return saved
  }

  // --- The DMZ (Quarantined Recurring & BNPL) Actions ---

  fun openRecurringWizard() {
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(isRecurringWizardOpen = true) else state
    }
  }

  fun closeRecurringWizard() {
    // Canceling strictly preserves Numpad state
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(isRecurringWizardOpen = false, activeCaughtNotificationId = null) else state
    }
  }

  fun saveRecurringWizard(submission: RecurringWizardSubmission) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val today = LocalDate.now()
    val caughtId = current.activeCaughtNotificationId

    fun finalizeData(data: BudgetData): BudgetData {
      if (caughtId == null) return data
      return data.copy(
        caughtNotifications = data.caughtNotifications
          .filterNot { it.id == caughtId && it.isStage1Parked }
          .map { if (it.id == caughtId) it.copy(handled = true) else it }
      )
    }

    if (submission.type == DmzItemType.BILL) {
      val newBill = DmzEngine.createBillItem(
        name = submission.name,
        provider = submission.provider,
        accountId = submission.accountId,
        categoryId = submission.categoryId,
        perBillAmountCents = submission.amountCents,
        firstDueDate = submission.firstDueDate,
        intervalCount = submission.intervalCount,
        intervalUnit = submission.intervalUnit,
      )
      val updatedData = finalizeData(current.data.copy(dmzItems = current.data.dmzItems + newBill))
      persistAndRefresh(
        updatedData = updatedData,
        previous = current,
        snackbar = EntrySnackbarEvent.Info(
          id = ++snackbarCounter,
          message = "Saved ${newBill.name} to The DMZ",
        ),
        overrideRawExpression = "",
        overrideIsAmountPrefilled = true,
        overrideNoteText = "",
        overrideSelectedDate = today,
        overrideIsRecurringWizardOpen = false,
        overrideActiveCaughtNotificationId = null,
      )
      rescheduleDmzAlerts(updatedData)
      return
    }

    // BNPL
    val plan = DmzEngine.planBnplCreation(
      name = submission.name,
      provider = submission.provider,
      accountId = submission.accountId,
      categoryId = submission.categoryId,
      fullTotalCents = submission.amountCents,
      paymentCount = submission.paymentCount,
      firstDueDate = submission.firstDueDate,
      intervalCount = submission.intervalCount,
      intervalUnit = submission.intervalUnit,
      hasInterest = submission.hasInterest,
      payFirstNow = submission.payFirstNow,
    )

    val firstPayment = plan.firstPaymentCents
    if (firstPayment != null) {
      val timestamp = BudgetEntryRules.timestampForDate(selectedDate = today, today = today)
      val note = "${submission.provider} - ${submission.name} (1/${submission.paymentCount})"
      val txResult = BudgetEntryRules.applyTransaction(
        data = current.data,
        type = TransactionType.EXPENSE,
        amountCents = firstPayment,
        accountId = submission.accountId,
        toAccountId = null,
        categoryId = submission.categoryId,
        timestampEpochMillis = timestamp,
        note = note,
        today = today,
      )
      when (txResult) {
        is SaveTransactionResult.OverdraftBlocked -> {
          _uiState.update { state ->
            if (state is BudgetUiState.Main) {
              state.copy(
                feedbackDialog = EntryFeedbackDialog.OverdraftBlocked(
                  accountName = txResult.accountName,
                  availableBalanceCents = txResult.availableBalanceCents,
                ),
              )
            } else state
          }
          return
        }
        is SaveTransactionResult.InvalidAmount, is SaveTransactionResult.InvalidTransferAccounts -> {
          _uiState.update { state ->
            if (state is BudgetUiState.Main) {
              state.copy(
                feedbackDialog = EntryFeedbackDialog.EditBlocked("Could not log Payment #1."),
              )
            } else state
          }
          return
        }
        is SaveTransactionResult.Success -> {
          val updatedDmz = if (plan.stagedItem != null) {
            txResult.updatedData.dmzItems + plan.stagedItem
          } else {
            txResult.updatedData.dmzItems
          }
          val updatedData = finalizeData(txResult.updatedData.copy(dmzItems = updatedDmz))
          val warning = txResult.warning
          val dialog = if (warning is EntryWarning.WantsKeepDipped) {
            EntryFeedbackDialog.WantsKeepDipped(
              accountName = warning.accountName,
              dippedAmountCents = warning.dippedAmountCents,
              keepTargetCents = warning.keepTargetCents,
              newBalanceCents = warning.newBalanceCents,
            )
          } else {
            null
          }
          val snackbar = when (warning) {
            is EntryWarning.WantsPaceOver -> EntrySnackbarEvent.WantsPaceOver(
              id = ++snackbarCounter,
              overAmountCents = warning.overAmountCents,
            )
            is EntryWarning.None -> EntrySnackbarEvent.Info(
              id = ++snackbarCounter,
              message = if (plan.stagedItem != null) {
                "Logged #1 (${CurrencyFormatter.formatCad(firstPayment)}) · ${plan.stagedItem.remainingCount} staged in DMZ"
              } else {
                "Logged ${submission.name} (${CurrencyFormatter.formatCad(firstPayment)})"
              },
            )
            is EntryWarning.WantsKeepDipped -> null
          }

          persistAndRefresh(
            updatedData = updatedData,
            previous = current,
            snackbar = snackbar,
            overrideRawExpression = "",
            overrideIsAmountPrefilled = true,
            overrideNoteText = "",
            overrideSelectedDate = today,
            overrideFeedbackDialog = dialog,
            overrideIsRecurringWizardOpen = false,
            overrideActiveCaughtNotificationId = null,
          )
          rescheduleDmzAlerts(updatedData)
          return
        }
      }
    }

    // Send straight to DMZ (no History write)
    val newItem = plan.stagedItem ?: return
    val updatedData = finalizeData(current.data.copy(dmzItems = current.data.dmzItems + newItem))
    persistAndRefresh(
      updatedData = updatedData,
      previous = current,
      snackbar = EntrySnackbarEvent.Info(
        id = ++snackbarCounter,
        message = "Saved ${newItem.name} to The DMZ",
      ),
      overrideRawExpression = "",
      overrideIsAmountPrefilled = true,
      overrideNoteText = "",
      overrideSelectedDate = today,
      overrideIsRecurringWizardOpen = false,
      overrideActiveCaughtNotificationId = null,
    )
    rescheduleDmzAlerts(updatedData)
  }

  fun payAndLogDmzItem(itemId: String, paidAmountCents: Long): Boolean {
    val current = _uiState.value as? BudgetUiState.Main ?: return false
    val today = LocalDate.now()

    when (
      val result = DmzPaymentExecutor.payAndLog(
        data = current.data,
        itemId = itemId,
        paidAmountCents = paidAmountCents,
        today = today,
      )
    ) {
      DmzPayExecutionResult.ItemNotFound,
      DmzPayExecutionResult.NoAccountAvailable -> return false

      DmzPayExecutionResult.InvalidAmount -> {
        if (paidAmountCents <= 0L) return false
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.EditBlocked("Enter a valid amount greater than $0.00."),
        )
        return true
      }

      is DmzPayExecutionResult.OverdraftBlocked -> {
        _uiState.value = current.copy(
          feedbackDialog = EntryFeedbackDialog.OverdraftBlocked(
            accountName = result.accountName,
            availableBalanceCents = result.availableBalanceCents,
          ),
        )
        return true
      }

      is DmzPayExecutionResult.Success -> {
        val updatedData = result.updatedData
        val paymentResult = result.paymentResult
        val warning = result.warning
        val dialog = if (warning is EntryWarning.WantsKeepDipped) {
          EntryFeedbackDialog.WantsKeepDipped(
            accountName = warning.accountName,
            dippedAmountCents = warning.dippedAmountCents,
            keepTargetCents = warning.keepTargetCents,
            newBalanceCents = warning.newBalanceCents,
          )
        } else {
          null
        }
        val snackbar = when {
          paymentResult is DmzPaymentResult.PaidOff -> EntrySnackbarEvent.Info(
            id = ++snackbarCounter,
            message = "Paid off ${paymentResult.itemName} (${CurrencyFormatter.formatCad(paidAmountCents)}) · Removed from The DMZ",
          )
          warning is EntryWarning.WantsPaceOver -> EntrySnackbarEvent.WantsPaceOver(
            id = ++snackbarCounter,
            overAmountCents = warning.overAmountCents,
          )
          warning is EntryWarning.WantsKeepDipped -> null
          else -> EntrySnackbarEvent.Saved(
            id = ++snackbarCounter,
            amountCents = paidAmountCents,
          )
        }

        persistAndRefresh(
          updatedData = updatedData,
          previous = current,
          snackbar = snackbar,
          overrideFeedbackDialog = dialog,
        )
        runCatching { DmzAlertScheduler.cancelAlertsForItem(getApplication(), itemId) }
        rescheduleDmzAlerts(updatedData)
        return true
      }
    }
  }

  fun updateDmzItem(updatedItem: DmzItem, cashExpenseAmountCents: Long? = null) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    if (current.data.dmzItems.none { it.id == updatedItem.id }) return
    val reconciledItem = if (updatedItem.type == DmzItemType.BNPL) {
      updatedItem.copy(
        remainingCount = (updatedItem.remainingCount ?: 1).coerceAtLeast(0),
        remainingTotalCents = (updatedItem.remainingTotalCents ?: 0L).coerceAtLeast(0L),
      )
    } else {
      DmzEngine.reconcileDerivedItem(updatedItem)
    }
    var updatedData = current.data.copy(
      dmzItems = current.data.dmzItems.map { if (it.id == reconciledItem.id) reconciledItem else it },
    )
    if (cashExpenseAmountCents != null && cashExpenseAmountCents > 0L) {
      val resolvedAccountId = reconciledItem.accountId.takeIf { id -> updatedData.accounts.any { it.id == id } }
        ?: updatedData.accounts.firstOrNull()?.id
      val resolvedCategoryId = reconciledItem.categoryId?.takeIf { id -> updatedData.categories.any { it.id == id } }
      val today = LocalDate.now()
      val timestamp = BudgetEntryRules.timestampForDate(selectedDate = today, today = today)
      val note = "${reconciledItem.provider} - ${reconciledItem.name}"

      val txResult = BudgetEntryRules.applyTransaction(
        data = updatedData,
        type = TransactionType.EXPENSE,
        amountCents = cashExpenseAmountCents,
        accountId = resolvedAccountId ?: "",
        toAccountId = null,
        categoryId = resolvedCategoryId,
        timestampEpochMillis = timestamp,
        note = note,
        today = today,
      )
      if (txResult is SaveTransactionResult.Success) {
        updatedData = txResult.updatedData
      }
    }
    rescheduleDmzAlerts(updatedData)
    persistAndRefresh(
      updatedData = updatedData,
      previous = current,
      snackbar = EntrySnackbarEvent.Updated(id = ++snackbarCounter),
    )
  }

  /**
   * Reusable DMZ reload + derived-math recompute pass.
   * Reloads persisted local JSON, reconciles any stale BNPL installment math against Total Left,
   * persists repairs if needed, and always increments [BudgetUiState.Main.dmzSyncNonce] so
   * the UI displays completion feedback even on a no-op/unchanged pass.
   */
  fun refreshDmz() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    if (dmzRefreshInFlight) return
    dmzRefreshInFlight = true
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(isDmzRefreshing = true) else state
    }

    viewModelScope.launch {
      try {
        val today = LocalDate.now()
        val normalizedData = persistFreshMutation { loaded ->
          val recomputed = DmzEngine.recomputeDerivedState(loaded.dmzItems, today)
          if (recomputed.didMutateItems) {
            loaded.copy(dmzItems = recomputed.items)
          } else {
            loaded
          }
        }
        rescheduleDmzAlerts(normalizedData)
        cachedData = normalizedData
        syncAppearanceFromData(normalizedData)
        val latest = _uiState.value as? BudgetUiState.Main ?: current
        val nextNonce = ++dmzSyncCounter
        val rebuilt = buildMainState(
          data = normalizedData,
          selectedTab = latest.selectedTab,
          previous = latest,
          overrideIsDmzRefreshing = false,
          overrideDmzSyncNonce = nextNonce,
        )
        _uiState.value = maybeAttachRolloverDialog(rebuilt)
      } finally {
        dmzRefreshInFlight = false
        _uiState.update { state ->
          if (state is BudgetUiState.Main && state.isDmzRefreshing) {
            state.copy(isDmzRefreshing = false)
          } else {
            state
          }
        }
      }
    }
  }

  fun deleteDmzItem(itemId: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    if (current.data.dmzItems.none { it.id == itemId }) return
    val updatedData = current.data.copy(
      dmzItems = current.data.dmzItems.filterNot { it.id == itemId },
    )
    runCatching { DmzAlertScheduler.cancelAlertsForItem(getApplication(), itemId) }
    rescheduleDmzAlerts(updatedData)
    persistAndRefresh(
      updatedData = updatedData,
      previous = current,
      snackbar = EntrySnackbarEvent.Deleted(id = ++snackbarCounter),
    )
  }

  // --- The DMZ Isolated Monthly Tallies Actions ---

  fun selectDmzSubTab(subTab: DmzSubTab) {
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(dmzSubTab = subTab) else state
    }
  }

  fun addTallyEntry(amountCents: Long) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    if (amountCents <= 0L) return
    val updatedEntries = TallyEngine.addEntry(
      entries = current.data.tallyEntries,
      amountCents = amountCents,
      currentYearMonth = YearMonth.now(),
    )
    if (updatedEntries === current.data.tallyEntries) return
    persistAndRefresh(
      updatedData = current.data.copy(tallyEntries = updatedEntries),
      previous = current,
      refreshTallyWidget = true,
    )
  }

  fun undoLastTallyEntry() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val updatedEntries = TallyEngine.undoLastInMonth(
      entries = current.data.tallyEntries,
      currentYearMonth = YearMonth.now(),
    )
    if (updatedEntries.size == current.data.tallyEntries.size) return
    persistAndRefresh(
      updatedData = current.data.copy(tallyEntries = updatedEntries),
      previous = current,
      refreshTallyWidget = true,
    )
  }

  fun deleteTallyEntry(entryId: String) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val updatedEntries = TallyEngine.deleteEntryInMonth(
      entries = current.data.tallyEntries,
      entryId = entryId,
      currentYearMonth = YearMonth.now(),
    )
    if (updatedEntries.size == current.data.tallyEntries.size) return
    persistAndRefresh(
      updatedData = current.data.copy(tallyEntries = updatedEntries),
      previous = current,
      refreshTallyWidget = true,
    )
  }

  // --- Main Navigation & Reset ---

  fun selectTab(tab: MainTab) {
    clearPendingWatchtowerOneTime()
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(selectedTab = tab) else state
    }
  }

  fun openSettings() {
    _uiState.update { state ->
      if (state is BudgetUiState.Main && !state.isSettingsOpen) {
        state.copy(isSettingsOpen = true)
      } else {
        state
      }
    }
  }

  fun closeSettings() {
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(isSettingsOpen = false) else state
    }
  }

  fun resetOnboarding() {
    viewModelScope.launch {
      val resetData = repository.resetForOnboarding()
      cachedData = resetData
      syncAppearanceFromData(resetData)
      rescheduleDmzAlerts(resetData)
      _uiState.value = createInitialOnboardingState(wantsKeepPercent = 20)
    }
  }

  fun setWatchtowerTab(tabName: String) {
    _watchtowerTab.value = tabName
  }

  fun openNotificationRules() {
    clearPendingWatchtowerOneTime()
    _watchtowerTab.value = "RULES"
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(isNotificationRulesOpen = true) else state
    }
    viewModelScope.launch {
      val fresh = repository.load()
      val current = _uiState.value as? BudgetUiState.Main
      if (current != null && fresh.transactions.size < current.data.transactions.size) {
        return@launch
      }
      cachedData = fresh
      val latest = _uiState.value as? BudgetUiState.Main
      if (latest != null) {
        _uiState.value = buildMainState(
          data = fresh,
          selectedTab = latest.selectedTab,
          previous = latest,
          overrideIsNotificationRulesOpen = true,
        )
      }
    }
    refreshRecentNotifications()
  }

  fun refreshRecentNotifications() {
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.requestActiveShadeSync(
          getApplication()
        )
      }
    }
  }

  fun closeNotificationRules() {
    dismissRuleReplayPreview()
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(isNotificationRulesOpen = false, ruleReplayPreview = null) else state
    }
  }

  fun updateSettingsMasterNotificationToggle(enabled: Boolean) {
    updateWatchtowerSettings { it.copy(masterNotificationToggle = enabled) }
  }

  fun updateWatchtowerMatchNotificationMode(mode: com.example.model.WatchtowerMatchNotificationMode) {
    updateWatchtowerSettings { it.copy(watchtowerMatchNotificationMode = mode) }
  }

  fun updateWatchtowerAlertSoundEnabled(enabled: Boolean) {
    updateWatchtowerSettings { it.copy(watchtowerAlertSoundEnabled = enabled) }
  }

  private fun updateWatchtowerSettings(
    transform: (com.example.model.AppSettings) -> com.example.model.AppSettings,
  ) {
    viewModelScope.launch {
      val updated = persistFreshMutation { fresh ->
        fresh.copy(settings = transform(fresh.settings))
      }
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(data = updated) else state
      }
    }
  }

  fun saveNotificationRule(
    rule: com.example.model.NotificationRule,
    offerHistoryReplay: Boolean = false,
  ) {
    val base = (_uiState.value as? BudgetUiState.Main)?.data ?: cachedData
    if (base != null) {
      val sanitizedRule = sanitizeRuleForData(rule, base)
      val existing = base.notificationRules.firstOrNull { it.id == sanitizedRule.id }
      val updatedRules = if (existing != null) {
        base.notificationRules.map { if (it.id == sanitizedRule.id) sanitizedRule else it }
      } else {
        base.notificationRules + sanitizedRule
      }
      val optimisticData = base.copy(notificationRules = updatedRules)
      cachedData = optimisticData
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(data = optimisticData) else state
      }
    }
    viewModelScope.launch {
      val newData = persistFreshMutation { fresh ->
        val sanitizedRule = sanitizeRuleForData(rule, fresh)
        val existing = fresh.notificationRules.firstOrNull { it.id == sanitizedRule.id }
        val updatedRules = if (existing != null) {
          fresh.notificationRules.map { if (it.id == sanitizedRule.id) sanitizedRule else it }
        } else {
          fresh.notificationRules + sanitizedRule
        }
        fresh.copy(notificationRules = updatedRules)
      }
      val savedRule = newData.notificationRules.firstOrNull { it.id == rule.id }
        ?: sanitizeRuleForData(rule, newData)
      val preview = if (offerHistoryReplay && savedRule.enabled) {
        WatchtowerRuleEngine.replayPreview(
          rule = savedRule,
          items = RecentNotificationStore.loadSync(getApplication()),
        ).takeIf { it.matchCount > 0 }
      } else {
        null
      }
      pendingReplayRule = if (preview != null) savedRule else null
      _uiState.update { state ->
        if (state is BudgetUiState.Main) {
          state.copy(data = newData, ruleReplayPreview = preview)
        } else {
          state
        }
      }
    }
  }

  fun confirmRuleReplay() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val preview = current.ruleReplayPreview ?: return
    val rule = pendingReplayRule
      ?: current.data.notificationRules.firstOrNull { it.id == preview.ruleId }
      ?: return
    viewModelScope.launch {
      val recentItems = RecentNotificationStore.loadSync(getApplication())
      val matches = WatchtowerRuleEngine.unhandledRecentMatches(rule, recentItems)
        .filter { it.id in preview.itemIds.toSet() }
      val updated = persistFreshMutation { fresh ->
        var working = fresh
        matches.forEach { item ->
          working = WatchtowerRuleEngine.applySavedRuleToRecentItem(working, rule, item).first
        }
        working
      }
      runCatching {
        RecentNotificationStore.markHandledIds(
          context = getApplication(),
          itemIds = matches.map { it.id },
          matchedRuleId = rule.id,
        )
      }
      pendingReplayRule = null
      val latest = _uiState.value as? BudgetUiState.Main
      if (latest != null) {
        _uiState.value = buildMainState(
          data = updated,
          selectedTab = latest.selectedTab,
          previous = latest.copy(ruleReplayPreview = null),
          overrideSnackbarEvent = EntrySnackbarEvent.Info(
            id = ++snackbarCounter,
            message = if (matches.size == 1) {
              "Logged 1 past match"
            } else {
              "Logged ${matches.size} past matches"
            },
          ),
          overrideIsNotificationRulesOpen = latest.isNotificationRulesOpen,
        )
      }
      refreshRecentNotifications()
    }
  }

  fun dismissRuleReplayPreview() {
    pendingReplayRule = null
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(ruleReplayPreview = null) else state
    }
  }

  private fun sanitizeRuleForData(
    rule: com.example.model.NotificationRule,
    data: BudgetData,
  ): com.example.model.NotificationRule = rule.copy(
    containsFilters = rule.effectiveContainsFilters(),
    excludesFilters = rule.effectiveExcludesFilters(),
    defaultAccountId = if (rule.actionType == NotificationActionType.IGNORE) {
      null
    } else {
      rule.defaultAccountId?.takeIf { id -> data.accounts.any { it.id == id } }
    },
    defaultCategoryId = if (rule.actionType == NotificationActionType.IGNORE) {
      null
    } else {
      rule.defaultCategoryId?.takeIf { id -> data.categories.any { it.id == id } }
    },
  )

  fun deleteNotificationRule(ruleId: String) {
    val base = (_uiState.value as? BudgetUiState.Main)?.data ?: cachedData
    if (base != null) {
      val optimistic = base.copy(notificationRules = base.notificationRules.filterNot { it.id == ruleId })
      cachedData = optimistic
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(data = optimistic) else state
      }
    }
    viewModelScope.launch {
      val newData = persistFreshMutation { fresh ->
        fresh.copy(notificationRules = fresh.notificationRules.filterNot { it.id == ruleId })
      }
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(data = newData) else state
      }
    }
  }

  fun testNotificationRule(rule: com.example.model.NotificationRule) {
    viewModelScope.launch {
      val context = getApplication<android.app.Application>()
      val sampleText = "CAD $12.50 spent at Coffee Shop"
      val amount = com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.extractParsedAmount(sampleText)
      val caught = com.example.model.CaughtNotification(
        id = UUID.randomUUID().toString(),
        ruleId = rule.id,
        packageName = rule.packageName ?: "com.example.sampleapp",
        appLabel = rule.appLabel ?: "Sample App",
        rawTitle = "Test Transaction Alert",
        rawBody = sampleText,
        parsedAmount = amount ?: 12.50,
        suggestedLabel = "Coffee Shop",
        actionType = rule.actionType,
        defaultAccountId = rule.defaultAccountId ?: cachedData?.accounts?.firstOrNull()?.id,
        defaultCategoryId = rule.defaultCategoryId ?: cachedData?.categories?.firstOrNull()?.id,
        timestampMillis = System.currentTimeMillis(),
        handled = false
      )
      val newData = persistFreshMutation { fresh ->
        fresh.copy(caughtNotifications = (fresh.caughtNotifications + caught).takeLast(25))
      }
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(data = newData) else state
      }
      com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService.postAlertNotification(context, caught)
    }
  }

  fun handleCaughtNotification(caughtId: String) {
    val current = _uiState.value as? BudgetUiState.Main
    if (current == null) {
      pendingCaughtNotificationId = caughtId
      return
    }
    val caught = current.data.caughtNotifications.firstOrNull { it.id == caughtId }
    if (caught != null) {
      presentCaughtNotification(caught, current)
      return
    }
    viewModelScope.launch {
      val disk = repository.load()
      val latestMain = _uiState.value as? BudgetUiState.Main ?: return@launch
      if (disk != latestMain.data) {
        cachedData = disk
        syncAppearanceFromData(disk)
        _uiState.value = buildMainState(
          data = disk,
          selectedTab = latestMain.selectedTab,
          previous = latestMain,
        )
      }
      val reloadedCaught = disk.caughtNotifications.firstOrNull { it.id == caughtId } ?: return@launch
      val refreshed = _uiState.value as? BudgetUiState.Main ?: return@launch
      presentCaughtNotification(reloadedCaught, refreshed)
    }
  }

  private fun presentCaughtNotification(
    caught: com.example.model.CaughtNotification,
    current: BudgetUiState.Main,
  ) {
    if (caught.actionType == com.example.model.NotificationActionType.WIZARD_BILL) {
      val amountCents = ((caught.parsedAmount ?: 0.0) * 100).roundToLong()
      val accId = caught.defaultAccountId ?: current.data.accounts.firstOrNull()?.id ?: ""
      _uiState.update { state ->
        if (state is BudgetUiState.Main) {
          state.copy(
            selectedTab = MainTab.DMZ,
            dmzSubTab = DmzSubTab.BILLS,
            isSettingsOpen = false,
            activeCaughtNotificationId = caught.id,
            wizardInitialAmountCents = amountCents,
            wizardInitialAccountId = accId,
            wizardInitialCategoryId = caught.defaultCategoryId,
            isRecurringWizardOpen = true,
            caughtNotificationConfirm = null
          )
        } else state
      }
    } else {
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(caughtNotificationConfirm = caught) else state
      }
    }
  }

  fun dismissCaughtNotification() {
    _uiState.update { state ->
      if (state is BudgetUiState.Main) state.copy(caughtNotificationConfirm = null, activeCaughtNotificationId = null) else state
    }
  }

  fun startOneTimeActionFromRecent(item: RecentNotificationItem) {
    rememberPendingWatchtowerOneTime(
      recentId = item.id,
      packageName = item.packageName,
      title = item.title,
      body = item.body,
    )
    handoffNotificationToHomeEntry(
      packageName = item.packageName,
      appLabel = item.appLabel,
      title = item.title,
      body = item.body,
      parsedAmount = item.parsedAmount,
      explicitAction = null,
      preferredAccountId = null,
      preferredCategoryId = null,
      suggestedLabel = null,
      caughtId = null,
      timestampMillis = item.timestampMillis,
    )
  }

  fun startOneTimeActionFromHistory(entry: WatchtowerHistoryEntry) {
    val explicitAction = when (entry.outcome) {
      com.example.model.WatchtowerOutcome.INCOME -> NotificationActionType.INCOME
      com.example.model.WatchtowerOutcome.EXPENSE -> NotificationActionType.EXPENSE
      else -> null
    }
    rememberPendingWatchtowerOneTime(
      recentId = null,
      packageName = entry.packageName,
      title = entry.title,
      body = entry.body,
    )
    handoffNotificationToHomeEntry(
      packageName = entry.packageName,
      appLabel = entry.appLabel,
      title = entry.title,
      body = entry.body,
      parsedAmount = entry.parsedAmount,
      explicitAction = explicitAction,
      preferredAccountId = null,
      preferredCategoryId = null,
      suggestedLabel = null,
      caughtId = null,
      timestampMillis = entry.timestampMillis,
    )
  }

  fun startOneTimeActionFromParked(caught: CaughtNotification) {
    if (caught.actionType == NotificationActionType.WIZARD_BILL) {
      handleCaughtNotification(caught.id)
      return
    }
    val explicitAction = when (caught.actionType) {
      NotificationActionType.INCOME -> NotificationActionType.INCOME
      NotificationActionType.EXPENSE -> NotificationActionType.EXPENSE
      else -> null
    }
    rememberPendingWatchtowerOneTime(
      recentId = null,
      packageName = caught.packageName,
      title = caught.rawTitle,
      body = caught.rawBody,
    )
    handoffNotificationToHomeEntry(
      packageName = caught.packageName,
      appLabel = caught.appLabel,
      title = caught.rawTitle,
      body = caught.rawBody,
      parsedAmount = caught.parsedAmount,
      explicitAction = explicitAction,
      preferredAccountId = caught.defaultAccountId,
      preferredCategoryId = caught.defaultCategoryId,
      suggestedLabel = caught.suggestedLabel,
      caughtId = caught.id,
      timestampMillis = caught.timestampMillis,
    )
  }

  private fun handoffNotificationToHomeEntry(
    packageName: String,
    appLabel: String,
    title: String,
    body: String,
    parsedAmount: Double?,
    explicitAction: NotificationActionType?,
    preferredAccountId: String?,
    preferredCategoryId: String?,
    suggestedLabel: String?,
    caughtId: String?,
    timestampMillis: Long,
  ) {
    val current = _uiState.value as? BudgetUiState.Main ?: return

    // Fast path: if a CaughtNotification/Parked item already carries active, non-deleted account,
    // role-scoped category, and normalized label from its single capture pass, reuse them without
    // running a redundant categorization pass. Otherwise run the shared Watchtower categorizer once.
    val preResolvedTxType = when (explicitAction) {
      NotificationActionType.INCOME -> TransactionType.INCOME
      NotificationActionType.EXPENSE -> TransactionType.EXPENSE
      else -> null
    }
    val preResolvedAccount = preferredAccountId?.let { id ->
      current.data.accounts.firstOrNull { it.id == id }
    }
    val preResolvedScoped = if (preResolvedTxType != null && preResolvedAccount != null) {
      BudgetEntryRules.scopedCategories(
        allCategories = current.data.categories,
        accountRole = preResolvedAccount.role,
        transactionType = preResolvedTxType,
      )
    } else {
      emptyList()
    }
    val preResolvedCategory = preferredCategoryId?.takeIf { id ->
      preResolvedScoped.any { it.id == id }
    }
    val preResolvedNote = suggestedLabel?.trim()?.takeIf { it.isNotEmpty() }

    val txType: TransactionType
    val targetAccount: Account
    val validCategoryId: String?
    val cleanNote: String
    val amountCents: Long

    if (
      preResolvedTxType != null &&
      preResolvedAccount != null &&
      preResolvedCategory != null &&
      preResolvedNote != null &&
      parsedAmount != null
    ) {
      txType = preResolvedTxType
      targetAccount = preResolvedAccount
      validCategoryId = preResolvedCategory
      cleanNote = preResolvedNote.take(80)
      amountCents = (parsedAmount * 100.0).roundToLong().coerceAtLeast(0L)
    } else {
      val categorization = WatchtowerRuleEngine.categorizeNotification(
        accounts = current.data.accounts,
        categories = current.data.categories,
        packageName = packageName,
        appLabel = appLabel,
        title = title,
        body = body,
        preParsedAmount = parsedAmount,
        hasPreParsedAmount = parsedAmount != null,
        forcedActionType = explicitAction,
        preferredAccountId = preferredAccountId,
        preferredCategoryId = preferredCategoryId,
      )
      txType = categorization.transactionType
      targetAccount = categorization.targetAccountId?.let { id ->
        current.data.accounts.firstOrNull { it.id == id }
      } ?: current.loggingAccount
        ?: current.data.accounts.firstOrNull()
        ?: return

      val scoped = BudgetEntryRules.scopedCategories(
        allCategories = current.data.categories,
        accountRole = targetAccount.role,
        transactionType = txType,
      )
      validCategoryId = categorization.targetCategoryId?.takeIf { id -> scoped.any { it.id == id } }
        ?: BudgetEntryRules.defaultCategoryId(current.data.categories, targetAccount.role, txType)
      cleanNote = (preResolvedNote ?: categorization.normalizedMerchantOrSender).take(80)
      amountCents = categorization.amountCents
    }

    val nextPillId = if (current.isCombinedSelected) COMBINED_PILL_ID else targetAccount.id
    val nextTransferTo = current.transferToId
      ?.takeIf { it != targetAccount.id && current.data.accounts.any { acc -> acc.id == it } }
      ?: current.data.accounts.firstOrNull { it.id != targetAccount.id }?.id
    val prefillRaw = if (amountCents > 0L) {
      String.format(Locale.ROOT, "%.2f", amountCents / 100.0)
    } else {
      ""
    }
    val infoMessage = if (amountCents > 0L) {
      "Loaded into keypad — review & tap Save"
    } else {
      "Enter amount on keypad & tap Save"
    }

    _uiState.value = current.copy(
      selectedTab = MainTab.HOME,
      isSettingsOpen = false,
      isNotificationRulesOpen = false,
      isRecurringWizardOpen = false,
      editingTransaction = null,
      caughtNotificationConfirm = null,
      selectedPillId = nextPillId,
      loggingAccountId = targetAccount.id,
      transactionType = txType,
      transferFromId = targetAccount.id,
      transferToId = nextTransferTo,
      selectedCategoryId = validCategoryId,
      rawExpression = prefillRaw,
      isAmountPrefilled = true,
      inlineError = null,
      noteText = cleanNote,
      selectedDate = notificationLocalDate(timestampMillis),
      activeCaughtNotificationId = caughtId,
      snackbarEvent = EntrySnackbarEvent.Info(
        id = ++snackbarCounter,
        message = infoMessage,
      ),
    )
  }

  private fun rememberPendingWatchtowerOneTime(
    recentId: String?,
    packageName: String,
    title: String,
    body: String,
  ) {
    pendingWatchtowerOneTime = true
    pendingOneTimeRecentId = recentId
    pendingOneTimePackage = packageName
    pendingOneTimeTitle = title
    pendingOneTimeBody = body
  }

  private fun clearPendingWatchtowerOneTime() {
    pendingWatchtowerOneTime = false
    pendingOneTimeRecentId = null
    pendingOneTimePackage = null
    pendingOneTimeTitle = null
    pendingOneTimeBody = null
  }

  private fun notificationLocalDate(timestampMillis: Long): LocalDate {
    if (timestampMillis <= 0L) return LocalDate.now()
    return Instant.ofEpochMilli(timestampMillis).atZone(ZoneId.systemDefault()).toLocalDate()
  }

  fun parkRecentNotification(item: RecentNotificationItem) {
    if (!WatchtowerStage1Helper.isEnabled) return
    viewModelScope.launch {
      runCatching {
        RecentNotificationStore.dismissNearMatch(getApplication(), item.id)
      }
      val updatedData = persistFreshMutation { fresh ->
        WatchtowerStage1Helper.parkFromRecentItem(
          data = fresh,
          item = item,
          origin = CaughtNotificationOrigin.STAGE1_NEAR_MATCH,
          parkReason = "Parked for later",
        )
      }
      _uiState.update { state ->
        if (state is BudgetUiState.Main) {
          state.copy(
            data = updatedData,
            snackbarEvent = EntrySnackbarEvent.Info(
              id = ++snackbarCounter,
              message = "Parked notification for later",
            ),
          )
        } else {
          state
        }
      }
    }
  }

  fun dismissNearMatchPrompt(itemId: String) {
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        RecentNotificationStore.dismissNearMatch(getApplication(), itemId)
      }
    }
  }

  fun removeParkedNotification(caughtId: String) {
    viewModelScope.launch {
      val newData = persistFreshMutation { fresh ->
        val updatedList = fresh.caughtNotifications
          .filterNot { it.id == caughtId && it.isStage1Parked }
          .map { if (it.id == caughtId) it.copy(handled = true) else it }
        fresh.copy(caughtNotifications = updatedList)
      }
      _uiState.update { state ->
        if (state is BudgetUiState.Main) {
          state.copy(
            data = newData,
            activeCaughtNotificationId = state.activeCaughtNotificationId?.takeIf { it != caughtId },
          )
        } else {
          state
        }
      }
    }
  }

  fun confirmCaughtNotification(caught: com.example.model.CaughtNotification, accountId: String, categoryId: String?) {
    viewModelScope.launch {
      val current = repository.load()
      cachedData = current

      // Guard against duplicate confirmation if already handled/dismissed in background
      val existingCaught = current.caughtNotifications.firstOrNull { it.id == caught.id }
      if (existingCaught != null && existingCaught.handled) {
        dismissCaughtNotification()
        return@launch
      }

      val categorization = WatchtowerRuleEngine.categorizeNotification(
        accounts = current.accounts,
        categories = current.categories,
        packageName = caught.packageName,
        appLabel = caught.appLabel,
        title = caught.rawTitle,
        body = caught.rawBody,
        preParsedAmount = caught.parsedAmount,
        hasPreParsedAmount = caught.parsedAmount != null,
        forcedActionType = caught.actionType.takeIf {
          it == NotificationActionType.EXPENSE || it == NotificationActionType.INCOME
        },
        preferredAccountId = accountId.ifBlank { caught.defaultAccountId },
        preferredCategoryId = categoryId ?: caught.defaultCategoryId,
      )

      val amountCents = categorization.amountCents
      if (amountCents <= 0L) {
        startOneTimeActionFromParked(caught)
        return@launch
      }

      val resolvedAccountId = categorization.targetAccountId ?: accountId
      val today = LocalDate.now()
      val timestamp = BudgetEntryRules.timestampForDate(selectedDate = today, today = today)
      val note = caught.suggestedLabel.ifBlank { categorization.normalizedMerchantOrSender }
      val effectiveAction = if (caught.actionType == NotificationActionType.INBOX) {
        categorization.inferredActionType
      } else {
        caught.actionType
      }

      when (effectiveAction) {
        com.example.model.NotificationActionType.EXPENSE,
        com.example.model.NotificationActionType.INCOME -> {
          val txType = if (effectiveAction == com.example.model.NotificationActionType.EXPENSE) TransactionType.EXPENSE else TransactionType.INCOME
          val result = BudgetEntryRules.applyTransaction(
            data = current,
            type = txType,
            amountCents = amountCents,
            accountId = resolvedAccountId,
            toAccountId = null,
            categoryId = categorization.targetCategoryId,
            timestampEpochMillis = timestamp,
            note = note,
            today = today,
          )

          when (result) {
            is SaveTransactionResult.OverdraftBlocked -> {
              _uiState.update { state ->
                if (state is BudgetUiState.Main) {
                  state.copy(
                    feedbackDialog = EntryFeedbackDialog.OverdraftBlocked(
                      accountName = result.accountName,
                      availableBalanceCents = result.availableBalanceCents,
                    ),
                  )
                } else state
              }
              return@launch
            }
            is SaveTransactionResult.InvalidAmount, is SaveTransactionResult.InvalidTransferAccounts -> {
              _uiState.update { state ->
                if (state is BudgetUiState.Main) {
                  state.copy(
                    feedbackDialog = EntryFeedbackDialog.EditBlocked("Could not log confirmed transaction."),
                  )
                } else state
              }
              return@launch
            }
            is SaveTransactionResult.Success -> {
              val updatedData = persistFreshMutation { latest ->
                val applied = BudgetEntryRules.applyTransaction(
                  data = latest,
                  type = txType,
                  amountCents = amountCents,
                  accountId = resolvedAccountId,
                  toAccountId = null,
                  categoryId = categorization.targetCategoryId,
                  timestampEpochMillis = timestamp,
                  note = note,
                  today = today,
                )
                if (applied is SaveTransactionResult.Success) {
                  applied.updatedData.copy(
                    caughtNotifications = applied.updatedData.caughtNotifications
                      .filterNot { it.id == caught.id && it.isStage1Parked }
                      .map { if (it.id == caught.id) it.copy(handled = true) else it },
                  )
                } else {
                  latest
                }
              }
              _uiState.update { state ->
                if (state is BudgetUiState.Main) {
                  buildMainState(
                    data = updatedData,
                    selectedTab = state.selectedTab,
                    previous = state,
                    overrideCaughtNotificationConfirm = null,
                    overrideActiveCaughtNotificationId = null,
                  )
                } else state
              }
            }
          }
        }

        com.example.model.NotificationActionType.DMZ_TALLY -> {
          val updatedData = persistFreshMutation { latest ->
            val updatedEntries = TallyEngine.addEntry(
              entries = latest.tallyEntries,
              amountCents = amountCents,
              currentYearMonth = java.time.YearMonth.now(),
            )
            latest.copy(
              tallyEntries = updatedEntries,
              caughtNotifications = latest.caughtNotifications
                .filterNot { it.id == caught.id && it.isStage1Parked }
                .map { if (it.id == caught.id) it.copy(handled = true) else it },
            )
          }
          _uiState.update { state ->
            if (state is BudgetUiState.Main) {
              buildMainState(
                data = updatedData,
                selectedTab = state.selectedTab,
                previous = state,
                overrideCaughtNotificationConfirm = null,
                overrideActiveCaughtNotificationId = null,
              )
            } else state
          }
          WidgetUpdater.refreshTallyOnlySuspend(getApplication())
        }

        com.example.model.NotificationActionType.WIZARD_BILL,
        com.example.model.NotificationActionType.INBOX,
        com.example.model.NotificationActionType.IGNORE -> {
          dismissCaughtNotification()
        }
      }
    }
  }

  fun dismissCaughtNotificationItem(caughtId: String) {
    viewModelScope.launch {
      val newData = persistFreshMutation { current ->
        val updatedList = current.caughtNotifications
          .filterNot { it.id == caughtId && it.isStage1Parked }
          .map { if (it.id == caughtId) it.copy(handled = true) else it }
        current.copy(caughtNotifications = updatedList)
      }
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(data = newData) else state
      }
    }
  }

  fun clearHandledCaughtNotifications() {
    viewModelScope.launch {
      val newData = persistFreshMutation { current ->
        current.copy(caughtNotifications = current.caughtNotifications.filterNot { it.handled })
      }
      _uiState.update { state ->
        if (state is BudgetUiState.Main) state.copy(data = newData) else state
      }
    }
  }
}
