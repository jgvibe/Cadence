package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.AccountMutationResult
import com.example.domain.AnalyticsGroup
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
import com.example.model.AccentPreset
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AmountFontStyle
import com.example.model.BudgetData
import com.example.model.CardStyle
import com.example.model.Category
import com.example.model.CornerStyle
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.DmzSubTab
import com.example.model.FavoriteEntry
import com.example.model.NavPillMode
import com.example.model.NeedsBudgetSummary
import com.example.model.ThemeMode
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.model.WantsBudgetStatus
import com.example.model.WantsBudgetSummary
import com.example.ui.dmz.RecurringWizardSubmission
import com.example.ui.theme.CadenceAppearance
import com.example.util.CurrencyFormatter
import com.example.widget.WidgetLaunchAction
import com.example.widget.WidgetRolloverScheduler
import com.example.widget.WidgetUpdater
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID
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
      0L, 0L, 0, 0, 0L, 0L, 0L, 0L, WantsBudgetStatus.GREEN, 0L, 1, "", 20,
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

  private var cachedData: BudgetData? = null
  private var snackbarCounter = 0L
  private var favoritesRequestCounter = 0L
  private var tallyCustomRequestCounter = 0L
  private var tallyHistoryRequestCounter = 0L
  private var pendingWidgetAction: WidgetLaunchAction? = null
  private var pendingOpenDmz: Boolean = false
  private var lastFavoriteLogAtMs = 0L
  private var favoriteLogInFlight = false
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
        val resolvedMain = if (pending != null) applyWidgetAction(baseMain, pending) else baseMain
        _uiState.value = maybeAttachRolloverDialog(resolvedMain)
      } else {
        pendingWidgetAction = null
        pendingOpenDmz = false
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
        OnboardingAccountDraft(name = "Needs", balanceInput = "", role = AccountRole.NEEDS),
        OnboardingAccountDraft(name = "Wants", balanceInput = "", role = AccountRole.WANTS),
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
    overrideIsRecurringWizardOpen: Boolean = previous?.isRecurringWizardOpen ?: false,
    overrideIsDmzRefreshing: Boolean = previous?.isDmzRefreshing ?: false,
    overrideDmzSyncNonce: Long = previous?.dmzSyncNonce ?: 0L,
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

  fun addDraftAccount() {
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding) return@update state
      state.copy(
        drafts = state.drafts + OnboardingAccountDraft(
          name = "",
          balanceInput = "",
          role = AccountRole.OTHER,
        ),
      )
    }
  }

  fun removeDraftAccount(id: String) {
    _uiState.update { state ->
      if (state !is BudgetUiState.Onboarding || state.drafts.size <= 1) return@update state
      state.copy(drafts = state.drafts.filterNot { it.id == id })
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
    if (validatedDrafts.any { it.nameError || it.balanceError } || validatedDrafts.isEmpty()) {
      _uiState.value = current.copy(step = 1, drafts = validatedDrafts)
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
      repository.save(updatedData)
      cachedData = updatedData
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
          is EntryWarning.None -> EntrySnackbarEvent.Saved(
            id = ++snackbarCounter,
            amountCents = amountCents,
          )
          is EntryWarning.WantsKeepDipped -> null
        }

        viewModelScope.launch {
          repository.save(updatedData)
          cachedData = updatedData
          _uiState.value = buildMainState(
            data = updatedData,
            selectedTab = current.selectedTab,
            previous = current,
            overrideRawExpression = "",
            overrideIsAmountPrefilled = true,
            overrideNoteText = "",
            overrideSelectedDate = today,
            overrideFeedbackDialog = dialog,
            overrideSnackbarEvent = snackbar,
          )
        }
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

        cachedData = updatedData
        _uiState.value = buildMainState(
          data = updatedData,
          selectedTab = current.selectedTab,
          previous = current,
          overrideRawExpression = if (typedAmountCents != null) "" else null,
          overrideIsAmountPrefilled = if (typedAmountCents != null) true else null,
          overrideFeedbackDialog = dialog,
          overrideSnackbarEvent = snackbar,
        )
        viewModelScope.launch {
          try {
            repository.save(updatedData)
          } finally {
            favoriteLogInFlight = false
          }
        }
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
      val updatedData = result.updatedData
      cachedData = updatedData
      _uiState.value = buildMainState(
        data = updatedData,
        selectedTab = current.selectedTab,
        previous = current,
        overrideFeedbackDialog = null,
        overrideSnackbarEvent = EntrySnackbarEvent.Undone(id = ++snackbarCounter),
      )
      viewModelScope.launch {
        repository.save(updatedData)
      }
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
      val nextFilter = HistoryFilterState(
        searchQuery = "",
        accountId = null,
        type = type,
        categoryId = categoryId,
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

        viewModelScope.launch {
          repository.save(updatedData)
          cachedData = updatedData
          _uiState.value = buildMainState(
            data = updatedData,
            selectedTab = current.selectedTab,
            previous = current,
            overrideFeedbackDialog = dialog,
            overrideSnackbarEvent = snackbar,
            overrideEditingTransaction = null,
          )
        }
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

        viewModelScope.launch {
          repository.save(updatedData)
          cachedData = updatedData
          _uiState.value = buildMainState(
            data = updatedData,
            selectedTab = current.selectedTab,
            previous = current,
            overrideFeedbackDialog = dialog,
            overrideSnackbarEvent = snackbar,
            overrideEditingTransaction = null,
          )
        }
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
        viewModelScope.launch {
          repository.save(updatedData)
          cachedData = updatedData
          _uiState.value = buildMainState(
            data = updatedData,
            selectedTab = current.selectedTab,
            previous = current,
            overrideSnackbarEvent = snackbar,
            overrideEditingTransaction = null,
          )
        }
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
    cachedData = updatedData
    _uiState.value = buildMainState(
      data = updatedData,
      selectedTab = current.selectedTab,
      previous = current,
    )
    viewModelScope.launch {
      repository.save(updatedData)
    }
  }

  // --- Stage 4.1 Appearance Actions (saved immediately on every tap) ---

  private fun updateAppearance(transform: (com.example.model.AppSettings) -> com.example.model.AppSettings) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val newSettings = transform(current.data.settings)
    if (newSettings == current.data.settings) return

    val updatedData = current.data.copy(settings = newSettings)
    cachedData = updatedData
    syncAppearanceFromData(updatedData)
    _uiState.value = current.copy(data = updatedData)
    viewModelScope.launch {
      repository.save(updatedData)
    }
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
    cachedData = updatedData
    _uiState.value = current.copy(data = updatedData)
    viewModelScope.launch {
      repository.save(updatedData)
    }
  }

  // --- DMZ Alert Settings Actions ---

  private fun updateDmzAlertSettings(transform: (com.example.model.AppSettings) -> com.example.model.AppSettings) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val newSettings = transform(current.data.settings)
    if (newSettings == current.data.settings) return

    val updatedData = current.data.copy(settings = newSettings)
    cachedData = updatedData
    _uiState.value = current.copy(data = updatedData)
    rescheduleDmzAlerts(updatedData)
    viewModelScope.launch {
      repository.save(updatedData)
    }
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
      persistAndRefresh(
        result.updatedData,
        current,
        snackbar = EntrySnackbarEvent.Deleted(id = ++snackbarCounter),
      )
    }
  }

  fun addAccount(name: String, startingBalanceCents: Long, role: AccountRole): AccountMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return AccountMutationResult.EmptyName
    val result = SettingsManager.addAccount(current.data, name, startingBalanceCents, role)
    if (result is AccountMutationResult.Success) {
      persistAndRefresh(result.updatedData, current)
    }
    return result
  }

  fun editAccount(accountId: String, newName: String, newRole: AccountRole): AccountMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return AccountMutationResult.NotFound
    val result = SettingsManager.editAccount(current.data, accountId, newName, newRole)
    if (result is AccountMutationResult.Success) {
      persistAndRefresh(result.updatedData, current)
    }
    return result
  }

  fun deleteAccount(accountId: String): AccountMutationResult {
    val current = _uiState.value as? BudgetUiState.Main ?: return AccountMutationResult.NotFound
    val result = SettingsManager.deleteAccount(current.data, accountId)
    if (result is AccountMutationResult.Success) {
      persistAndRefresh(
        result.updatedData,
        current,
        snackbar = EntrySnackbarEvent.Deleted(id = ++snackbarCounter),
      )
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
    cachedData = updatedData
    _uiState.value = buildMainState(
      data = updatedData,
      selectedTab = current.selectedTab,
      previous = current,
      overrideRolloverDialog = null,
      overrideSnackbarEvent = EntrySnackbarEvent.MonthStarted(
        id = ++snackbarCounter,
        monthName = startedName,
      ),
    )
    viewModelScope.launch {
      repository.save(updatedData)
    }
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
    cachedData = restored
    syncAppearanceFromData(restored)
    _uiState.value = buildMainState(
      data = restored,
      selectedTab = current.selectedTab,
      previous = current,
      overridePendingBackup = null,
      overrideBackupError = null,
      overrideHistoryFilter = HistoryFilterState(),
      overrideSnackbarEvent = EntrySnackbarEvent.BackupRestored(id = ++snackbarCounter),
    )
    viewModelScope.launch {
      repository.save(restored)
      rescheduleDmzAlerts(restored)
    }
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
  ) {
    cachedData = updatedData
    _uiState.value = buildMainState(
      data = updatedData,
      selectedTab = previous.selectedTab,
      previous = previous,
      overrideSnackbarEvent = snackbar,
    )
    viewModelScope.launch {
      repository.save(updatedData)
    }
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
      if (state is BudgetUiState.Main) state.copy(isRecurringWizardOpen = false) else state
    }
  }

  fun saveRecurringWizard(submission: RecurringWizardSubmission) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val today = LocalDate.now()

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
      val updatedData = current.data.copy(dmzItems = current.data.dmzItems + newBill)
      cachedData = updatedData
      _uiState.value = buildMainState(
        data = updatedData,
        selectedTab = current.selectedTab,
        previous = current,
        overrideRawExpression = "",
        overrideIsAmountPrefilled = true,
        overrideNoteText = "",
        overrideSelectedDate = today,
        overrideIsRecurringWizardOpen = false,
        overrideSnackbarEvent = EntrySnackbarEvent.Info(
          id = ++snackbarCounter,
          message = "Saved ${newBill.name} to The DMZ",
        ),
      )
      viewModelScope.launch { repository.save(updatedData) }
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
          _uiState.value = current.copy(
            feedbackDialog = EntryFeedbackDialog.OverdraftBlocked(
              accountName = txResult.accountName,
              availableBalanceCents = txResult.availableBalanceCents,
            ),
          )
          return
        }
        is SaveTransactionResult.InvalidAmount, is SaveTransactionResult.InvalidTransferAccounts -> {
          _uiState.value = current.copy(
            feedbackDialog = EntryFeedbackDialog.EditBlocked("Could not log Payment #1."),
          )
          return
        }
        is SaveTransactionResult.Success -> {
          val updatedDmz = if (plan.stagedItem != null) {
            txResult.updatedData.dmzItems + plan.stagedItem
          } else {
            txResult.updatedData.dmzItems
          }
          val updatedData = txResult.updatedData.copy(dmzItems = updatedDmz)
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

          cachedData = updatedData
          _uiState.value = buildMainState(
            data = updatedData,
            selectedTab = current.selectedTab,
            previous = current,
            overrideRawExpression = "",
            overrideIsAmountPrefilled = true,
            overrideNoteText = "",
            overrideSelectedDate = today,
            overrideIsRecurringWizardOpen = false,
            overrideFeedbackDialog = dialog,
            overrideSnackbarEvent = snackbar,
          )
          viewModelScope.launch { repository.save(updatedData) }
          rescheduleDmzAlerts(updatedData)
          return
        }
      }
    }

    // Send straight to DMZ (no History write)
    val newItem = plan.stagedItem ?: return
    val updatedData = current.data.copy(dmzItems = current.data.dmzItems + newItem)
    cachedData = updatedData
    _uiState.value = buildMainState(
      data = updatedData,
      selectedTab = current.selectedTab,
      previous = current,
      overrideRawExpression = "",
      overrideIsAmountPrefilled = true,
      overrideNoteText = "",
      overrideSelectedDate = today,
      overrideIsRecurringWizardOpen = false,
      overrideSnackbarEvent = EntrySnackbarEvent.Info(
        id = ++snackbarCounter,
        message = "Saved ${newItem.name} to The DMZ",
      ),
    )
    viewModelScope.launch { repository.save(updatedData) }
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

        cachedData = updatedData
        _uiState.value = buildMainState(
          data = updatedData,
          selectedTab = current.selectedTab,
          previous = current,
          overrideFeedbackDialog = dialog,
          overrideSnackbarEvent = snackbar,
        )
        runCatching { DmzAlertScheduler.cancelAlertsForItem(getApplication(), itemId) }
        rescheduleDmzAlerts(updatedData)
        viewModelScope.launch { repository.save(updatedData) }
        return true
      }
    }
  }

  fun updateDmzItem(updatedItem: DmzItem) {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    if (current.data.dmzItems.none { it.id == updatedItem.id }) return
    val reconciledItem = DmzEngine.reconcileDerivedItem(updatedItem)
    val updatedData = current.data.copy(
      dmzItems = current.data.dmzItems.map { if (it.id == reconciledItem.id) reconciledItem else it },
    )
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
        val loaded = repository.load()
        val today = LocalDate.now()
        val recomputed = DmzEngine.recomputeDerivedState(loaded.dmzItems, today)
        val normalizedData = if (recomputed.didMutateItems) {
          loaded.copy(dmzItems = recomputed.items)
        } else {
          loaded
        }
        if (recomputed.didMutateItems) {
          repository.save(normalizedData)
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
    persistTallyAndRefresh(
      updatedData = current.data.copy(tallyEntries = updatedEntries),
      previous = current,
    )
  }

  fun undoLastTallyEntry() {
    val current = _uiState.value as? BudgetUiState.Main ?: return
    val updatedEntries = TallyEngine.undoLastInMonth(
      entries = current.data.tallyEntries,
      currentYearMonth = YearMonth.now(),
    )
    if (updatedEntries.size == current.data.tallyEntries.size) return
    persistTallyAndRefresh(
      updatedData = current.data.copy(tallyEntries = updatedEntries),
      previous = current,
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
    persistTallyAndRefresh(
      updatedData = current.data.copy(tallyEntries = updatedEntries),
      previous = current,
    )
  }

  private fun persistTallyAndRefresh(
    updatedData: BudgetData,
    previous: BudgetUiState.Main,
  ) {
    cachedData = updatedData
    _uiState.value = buildMainState(
      data = updatedData,
      selectedTab = previous.selectedTab,
      previous = previous,
    )
    viewModelScope.launch {
      repository.save(updatedData)
      WidgetUpdater.refreshTallyOnlySuspend(getApplication())
    }
  }

  // --- Main Navigation & Reset ---

  fun selectTab(tab: MainTab) {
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
}
