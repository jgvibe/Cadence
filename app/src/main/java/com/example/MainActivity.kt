package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alerts.DmzAlertContract
import com.example.domain.WatchtowerStage1Helper
import com.example.model.NavPillMode
import com.example.model.ThemeMode
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.EntrySnackbarEvent
import com.example.ui.MainTab
import com.example.ui.dmz.DmzScreen
import com.example.ui.dmz.RecurringWizardOverlay
import com.example.ui.history.HistoryScreen
import com.example.ui.home.HomeScreen
import com.example.ui.navigation.FloatingNavPill
import com.example.ui.navigation.SettingsGearButton
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.rollover.MonthRolloverDialog
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.CadenceAppearance
import com.example.ui.theme.CadenceTheme
import com.example.util.CurrencyFormatter
import com.example.widget.WidgetLaunchContract
import java.time.LocalDate
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  private val viewModel: BudgetViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    handleWidgetIntent(intent)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
      navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
    )
    setContent {
      val appearance by viewModel.appearance.collectAsStateWithLifecycle()
      val isDark = when (appearance.themeMode) {
        ThemeMode.OLED_BLACK, ThemeMode.SOFT_DARK -> true
        ThemeMode.LIGHT -> false
      }

      // Sync system status/navigation bar icon brightness live when theme mode changes
      LaunchedEffect(isDark) {
        enableEdgeToEdge(
          statusBarStyle = if (isDark) {
            SystemBarStyle.dark(Color.Transparent.toArgb())
          } else {
            SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
          },
          navigationBarStyle = if (isDark) {
            SystemBarStyle.dark(Color.Transparent.toArgb())
          } else {
            SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
          },
        )
      }

      CadenceTheme(appearance = appearance) {
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val lifecycleOwner = LocalLifecycleOwner.current

        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
              viewModel.checkMonthRolloverOnForeground()
            }
          }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
          }
        }

        CadenceApp(
          uiState = uiState,
          viewModel = viewModel,
          appearance = appearance,
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleWidgetIntent(intent)
  }

  private fun handleWidgetIntent(intent: Intent?) {
    val caughtId = intent?.getStringExtra("cadence_caught_notification_id")
    if (!caughtId.isNullOrEmpty()) {
      intent.removeExtra("cadence_caught_notification_id")
      viewModel.handleCaughtNotification(caughtId)
      return
    }
    val dismissId = DmzAlertContract.extractDismissNotificationId(intent)
    if (dismissId != null) {
      runCatching { NotificationManagerCompat.from(this).cancel(dismissId) }
    }
    if (DmzAlertContract.isOpenDmzIntent(intent)) {
      DmzAlertContract.clearOpenDmzExtras(intent)
      viewModel.openDmzFromNotification()
      return
    }
    val action = WidgetLaunchContract.parseLaunchAction(intent)
    WidgetLaunchContract.clearLaunchExtras(intent)
    if (action != null) {
      viewModel.handleWidgetLaunchAction(action)
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CadenceApp(
  uiState: BudgetUiState,
  viewModel: BudgetViewModel,
  appearance: CadenceAppearance,
) {
  val cs = MaterialTheme.colorScheme
  val tokens = CadenceTheme.tokens

  when (uiState) {
    is BudgetUiState.Loading -> {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(cs.background),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator(color = cs.primary)
      }
    }

    is BudgetUiState.Onboarding -> {
      OnboardingScreen(
        state = uiState,
        onUpdateName = viewModel::updateDraftName,
        onUpdateBalance = viewModel::updateDraftBalance,
        onUpdateRole = viewModel::updateDraftRole,
        onContinue = viewModel::goToOnboardingStep2,
        onBack = viewModel::backToOnboardingStep1,
        onUpdateKeepPercent = viewModel::updateWantsKeepPercent,
        onFinish = viewModel::finishOnboarding,
      )
    }

    is BudgetUiState.Main -> {
      val recentNotifications by viewModel.recentNotifications.collectAsStateWithLifecycle()
      val pagerState = rememberPagerState(
        initialPage = uiState.selectedTab.ordinal,
        pageCount = { MainTab.entries.size },
      )
      val coroutineScope = rememberCoroutineScope()
      var homeSheetOpen by remember { mutableStateOf(false) }
      var historySheetOpen by remember { mutableStateOf(false) }
      var dmzSheetOpen by remember { mutableStateOf(false) }

      // Keep pager in sync when tab changes programmatically (e.g. rollover transfer, favorite load, or DMZ alert pill)
      LaunchedEffect(uiState.selectedTab) {
        val targetPage = uiState.selectedTab.ordinal
        if (pagerState.currentPage != targetPage) {
          pagerState.animateScrollToPage(targetPage)
        }
      }

      // Keep ViewModel state in sync when user swipes between pages
      LaunchedEffect(pagerState.settledPage) {
        val settledTab = MainTab.entries.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        if (settledTab != uiState.selectedTab) {
          viewModel.selectTab(settledTab)
        }
      }

      // Back handling: close Settings first, otherwise animate back from DMZ/History -> Home
      BackHandler(enabled = uiState.isSettingsOpen && !uiState.isRecurringWizardOpen) {
        viewModel.closeSettings()
      }
      BackHandler(
        enabled = !uiState.isSettingsOpen &&
          !uiState.isRecurringWizardOpen &&
          pagerState.currentPage != MainTab.HOME.ordinal,
      ) {
        coroutineScope.launch {
          pagerState.animateScrollToPage(MainTab.HOME.ordinal)
        }
      }

      val snackbarHostState = remember { SnackbarHostState() }
      val context = LocalContext.current
      val isAmberSnackbar = uiState.snackbarEvent is EntrySnackbarEvent.WantsPaceOver ||
        (uiState.snackbarEvent as? EntrySnackbarEvent.FavoriteLogged)?.overPace == true

      // Zero-permission SAF Backup & Restore launchers
      val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
      ) { uri ->
        if (uri != null) {
          val json = viewModel.buildBackupJson() ?: return@rememberLauncherForActivityResult
          try {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
              stream.write(json.toByteArray(Charsets.UTF_8))
              stream.flush()
            }
            viewModel.notifyBackupExported()
          } catch (e: Exception) {
            viewModel.notifyBackupError("Could not write backup file: ${e.message ?: "unknown error"}")
          }
        }
      }

      val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
      ) { uri ->
        if (uri != null) {
          try {
            val content = context.contentResolver.openInputStream(uri)?.use { stream ->
              stream.bufferedReader(Charsets.UTF_8).readText()
            }.orEmpty()
            viewModel.stageBackupRestore(content)
          } catch (e: Exception) {
            viewModel.notifyBackupError("Could not read backup file: ${e.message ?: "unknown error"}")
          }
        }
      }

      LaunchedEffect(uiState.snackbarEvent) {
        val event = uiState.snackbarEvent ?: return@LaunchedEffect
        val message = when (event) {
          is EntrySnackbarEvent.WantsPaceOver -> context.getString(
            R.string.snackbar_wants_pace_format,
            CurrencyFormatter.formatCad(event.overAmountCents),
          )
          is EntrySnackbarEvent.Saved -> context.getString(
            R.string.snackbar_saved_format,
            CurrencyFormatter.formatCad(event.amountCents),
          )
          is EntrySnackbarEvent.FavoriteLogged -> context.getString(
            if (event.overPace) R.string.snackbar_favorite_logged_over_format else R.string.snackbar_favorite_logged_format,
            event.label,
            CurrencyFormatter.formatCad(event.amountCents),
          )
          is EntrySnackbarEvent.FavoriteSaved -> context.getString(
            R.string.snackbar_favorite_saved_format,
            event.label,
          )
          is EntrySnackbarEvent.Undone -> context.getString(R.string.snackbar_undone)
          is EntrySnackbarEvent.Updated -> context.getString(R.string.snackbar_entry_updated)
          is EntrySnackbarEvent.Copied -> context.getString(R.string.snackbar_entry_copied)
          is EntrySnackbarEvent.Deleted -> context.getString(R.string.snackbar_entry_deleted)
          is EntrySnackbarEvent.BackupExported -> context.getString(R.string.snackbar_backup_exported)
          is EntrySnackbarEvent.BackupRestored -> context.getString(R.string.snackbar_backup_restored)
          is EntrySnackbarEvent.MonthStarted -> context.getString(R.string.snackbar_month_started_format, event.monthName)
          is EntrySnackbarEvent.Info -> event.message
        }
        val actionLabel = if (event is EntrySnackbarEvent.FavoriteLogged) {
          context.getString(R.string.snackbar_action_undo)
        } else {
          null
        }
        val result = snackbarHostState.showSnackbar(
          message = message,
          actionLabel = actionLabel,
          duration = if (event is EntrySnackbarEvent.WantsPaceOver || event is EntrySnackbarEvent.FavoriteLogged) {
            SnackbarDuration.Long
          } else {
            SnackbarDuration.Short
          },
        )
        if (result == SnackbarResult.ActionPerformed && event is EntrySnackbarEvent.FavoriteLogged) {
          viewModel.undoTransaction(event.undoTransactionId)
        } else {
          viewModel.clearSnackbarEvent()
        }
      }

      val showNavPill = !uiState.isRecurringWizardOpen &&
        (uiState.isSettingsOpen || uiState.isNotificationRulesOpen || (
          !homeSheetOpen &&
            !historySheetOpen &&
            !dmzSheetOpen &&
            uiState.editingTransaction == null
          ))

      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(cs.background),
      ) {
        // Primary 3-page HorizontalPager + Settings overlay sharing the single bottom FloatingNavPill
        Column(
          modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
          ) {
            HorizontalPager(
              state = pagerState,
              beyondViewportPageCount = 1,
              userScrollEnabled = !uiState.isSettingsOpen,
              modifier = Modifier
                .fillMaxSize()
                .testTag("main_horizontal_pager"),
            ) { page ->
              when (MainTab.entries[page]) {
                MainTab.DMZ -> DmzScreen(
                  state = uiState,
                  onPayAndLog = viewModel::payAndLogDmzItem,
                  onSaveEdit = viewModel::updateDmzItem,
                  onDelete = viewModel::deleteDmzItem,
                  onSelectSubTab = viewModel::selectDmzSubTab,
                  onAddTally = viewModel::addTallyEntry,
                  onUndoTally = viewModel::undoLastTallyEntry,
                  onDeleteTallyEntry = viewModel::deleteTallyEntry,
                  onOpenRecurringWizard = viewModel::openRecurringWizard,
                  onConsumeOpenTallyCustomRequest = viewModel::consumeOpenTallyCustomRequest,
                  onConsumeOpenTallyHistoryRequest = viewModel::consumeOpenTallyHistoryRequest,
                  onSheetOpenChange = { dmzSheetOpen = it },
                  modifier = Modifier.fillMaxSize(),
                )

                MainTab.HOME -> HomeScreen(
                  state = uiState,
                  onSelectAccountPill = viewModel::selectAccountPill,
                  onSelectLoggingAccount = viewModel::selectLoggingAccount,
                  onSelectTransactionType = viewModel::selectTransactionType,
                  onSelectTransferFrom = viewModel::selectTransferFrom,
                  onSelectTransferTo = viewModel::selectTransferTo,
                  onSwapTransferAccounts = viewModel::swapTransferAccounts,
                  onDigitPressed = viewModel::onDigitPressed,
                  onDecimalPressed = viewModel::onDecimalPressed,
                  onBackspacePressed = viewModel::onBackspacePressed,
                  onClearAmountPressed = viewModel::onClearAmountPressed,
                  onSelectCategory = viewModel::selectCategory,
                  onSelectDate = viewModel::selectDate,
                  onUpdateNote = viewModel::updateNote,
                  onSaveEntry = viewModel::saveEntry,
                  onLogFavoriteInstant = viewModel::logFavoriteInstant,
                  onLoadFavoriteIntoKeypad = viewModel::loadFavoriteIntoKeypad,
                  onAddFavorite = viewModel::addFavorite,
                  onUndoTransaction = viewModel::undoTransaction,
                  onDismissFeedbackDialog = viewModel::dismissFeedbackDialog,
                  onOpenRecurringWizard = viewModel::openRecurringWizard,
                  onOpenWatchtower = viewModel::openNotificationRules,
                  watchtowerWaiting = uiState.data.activeParkedNotifications.isNotEmpty() ||
                    recentNotifications.any { item ->
                      WatchtowerStage1Helper.shouldOfferNearMatchPrompt(
                        item = item,
                        parkedItems = uiState.data.activeParkedNotifications,
                      )
                    },
                  onNavigateToDmz = { viewModel.selectTab(MainTab.DMZ) },
                  onConsumeOpenFavoritesRequest = viewModel::consumeOpenFavoritesRequest,
                  onSheetOpenChange = { homeSheetOpen = it },
                  modifier = Modifier.fillMaxSize(),
                )

                MainTab.HISTORY -> HistoryScreen(
                  state = uiState,
                  onSearchChange = viewModel::updateHistorySearch,
                  onAccountFilterChange = viewModel::setHistoryAccountFilter,
                  onTypeFilterChange = viewModel::setHistoryTypeFilter,
                  onCategoryFilterChange = viewModel::setHistoryCategoryFilter,
                  onDateFilterChange = viewModel::setHistoryDateFilter,
                  onClearFilters = viewModel::clearHistoryFilters,
                  onTapTransaction = viewModel::openEditTransaction,
                  onDismissEdit = viewModel::dismissEditTransaction,
                  onSaveEdited = viewModel::saveEditedTransaction,
                  onSaveCopy = viewModel::saveCopiedTransaction,
                  onSaveAsFavorite = viewModel::saveTransactionAsFavorite,
                  onDeleteTransaction = viewModel::deleteTransaction,
                  onDismissFeedbackDialog = viewModel::dismissFeedbackDialog,
                  onSelectViewMode = viewModel::setHistoryViewMode,
                  onSelectAnalyticsPeriod = viewModel::setAnalyticsPeriod,
                  onSelectAnalyticsGroup = viewModel::setAnalyticsGroup,
                  onChartSubcategoryClick = viewModel::jumpToHistoryFromChart,
                  onAddCategory = viewModel::addSubcategory,
                  onSheetOpenChange = { historySheetOpen = it },
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }

            androidx.compose.animation.AnimatedVisibility(
              visible = uiState.isSettingsOpen,
              enter = slideInHorizontally(tween(220)) { fullWidth -> fullWidth } + fadeIn(tween(180)),
              exit = slideOutHorizontally(tween(200)) { fullWidth -> fullWidth } + fadeOut(tween(150)),
            ) {
              Surface(
                color = cs.background,
                modifier = Modifier.fillMaxSize(),
              ) {
                SettingsScreen(
                  state = uiState,
                  onSelectThemeMode = viewModel::updateThemeMode,
                  onSelectAccentPreset = viewModel::updateAccentPreset,
                  onSelectCardStyle = viewModel::updateCardStyle,
                  onSelectCornerStyle = viewModel::updateCornerStyle,
                  onSelectAmountFontStyle = viewModel::updateAmountFontStyle,
                  onResetAppearance = viewModel::resetAppearance,
                  onUpdateWantsKeepPercent = viewModel::updateSettingsWantsKeepPercent,
                  onAddSubcategory = viewModel::addSubcategory,
                  onRenameSubcategory = viewModel::renameSubcategory,
                  onDeleteSubcategory = viewModel::deleteSubcategory,
                  onEditAccount = viewModel::editAccount,
                  onAddFavorite = viewModel::addFavorite,
                  onUpdateFavorite = viewModel::updateFavorite,
                  onMoveFavorite = viewModel::moveFavorite,
                  onDeleteFavorite = viewModel::deleteFavorite,
                  onPreviewMonthRollover = viewModel::showRolloverPreview,
                  onExportBackup = {
                    val defaultName = "cadence-backup-${LocalDate.now()}.json"
                    exportBackupLauncher.launch(defaultName)
                  },
                  onImportBackup = {
                    importBackupLauncher.launch(arrayOf("application/json", "text/json", "*/*"))
                  },
                  onConfirmBackupRestore = viewModel::confirmBackupRestore,
                  onDismissBackupRestore = viewModel::dismissBackupRestore,
                  onDismissBackupError = viewModel::dismissBackupError,
                  onResetOnboarding = viewModel::resetOnboarding,
                  onBack = viewModel::closeSettings,
                  onUpdateDmzAlertsEnabled = viewModel::updateDmzAlertsEnabled,
                  onUpdateDmzAlertThreeDaysBefore = viewModel::updateDmzAlertThreeDaysBefore,
                  onUpdateDmzAlertDayOf = viewModel::updateDmzAlertDayOf,
                  onUpdateDmzAlertTime = viewModel::updateDmzAlertTime,
                  onDmzAlertPermissionDenied = viewModel::notifyDmzAlertPermissionDenied,
                  onSelectNavPillMode = viewModel::updateNavPillMode,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }

            // Notification Rules overlay (renders above SettingsScreen)
            androidx.compose.animation.AnimatedVisibility(
              visible = uiState.isNotificationRulesOpen,
              enter = slideInHorizontally(tween(220)) { fullWidth -> fullWidth } + fadeIn(tween(180)),
              exit = slideOutHorizontally(tween(200)) { fullWidth -> fullWidth } + fadeOut(tween(150)),
            ) {
              Surface(
                color = cs.background,
                modifier = Modifier.fillMaxSize(),
              ) {
                com.example.ui.settings.NotificationRulesScreen(
                  state = uiState,
                  viewModel = viewModel,
                  onBack = viewModel::closeNotificationRules
                )
              }
            }
          }

          AnimatedVisibility(
            visible = showNavPill,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
          ) {
            Box(modifier = Modifier.fillMaxWidth()) {
              FloatingNavPill(
                currentPage = if (uiState.isSettingsOpen || uiState.isNotificationRulesOpen) -1 else pagerState.currentPage,
                mode = uiState.data.settings.navPillMode,
                onSelectPage = { target ->
                  val targetTab = MainTab.entries.getOrNull(target) ?: return@FloatingNavPill
                  if (uiState.isSettingsOpen || uiState.isNotificationRulesOpen) {
                    viewModel.closeNotificationRules()
                    viewModel.closeSettings()
                    viewModel.selectTab(targetTab)
                    coroutineScope.launch {
                      pagerState.scrollToPage(target)
                    }
                  } else {
                    coroutineScope.launch {
                      pagerState.animateScrollToPage(target)
                    }
                  }
                },
              )
              if (!uiState.isSettingsOpen || uiState.isNotificationRulesOpen) {
                SettingsGearButton(
                  onClick = {
                    if (uiState.isNotificationRulesOpen) {
                      viewModel.closeNotificationRules()
                    }
                    viewModel.openSettings()
                  },
                  appearance = appearance,
                  modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp),
                )
              }
            }
          }
        }

        // Full-screen Recurring Setup Wizard overlay (entry from Numpad or DMZ Bills; preserves Numpad on cancel)
        AnimatedVisibility(
          visible = uiState.isRecurringWizardOpen,
          enter = fadeIn(tween(180)),
          exit = fadeOut(tween(150)),
        ) {
          RecurringWizardOverlay(
            initialAmountCents = uiState.wizardInitialAmountCents.takeIf { it > 0L }
              ?: (CurrencyFormatter.parseCadToCents(uiState.rawExpression) ?: 0L),
            initialAccountId = uiState.wizardInitialAccountId.ifBlank { uiState.loggingAccountId },
            initialCategoryId = uiState.wizardInitialCategoryId ?: uiState.selectedCategory?.id,
            accounts = uiState.data.accounts,
            allCategories = uiState.data.categories,
            onCancel = viewModel::closeRecurringWizard,
            onSave = viewModel::saveRecurringWizard,
          )
        }

        // Global SnackbarHost visible on DMZ, Home, History, and Settings above the gesture bar
        val snackbarBottomPadding = when {
          !showNavPill -> 10.dp
          uiState.data.settings.navPillMode == NavPillMode.LEGACY_DOTS -> 24.dp
          else -> 64.dp
        }
        SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = snackbarBottomPadding, top = 10.dp),
        ) { data ->
          Snackbar(
            snackbarData = data,
            containerColor = if (isAmberSnackbar) tokens.statusAmberBg else cs.surfaceContainerHigh,
            contentColor = if (isAmberSnackbar) tokens.statusAmberOnBg else cs.onSurface,
            actionColor = if (isAmberSnackbar) tokens.statusAmberOnBg else cs.primary,
          )
        }
      }

      uiState.rolloverDialog?.let { dialogState ->
        MonthRolloverDialog(
          state = dialogState,
          onKeepPercentChange = viewModel::updateRolloverKeepPercent,
          onMakeTransferFirst = viewModel::startTransferFromRollover,
          onConfirmStartMonth = viewModel::confirmMonthRollover,
          onDismiss = viewModel::dismissRolloverDialog,
        )
      }

      uiState.caughtNotificationConfirm?.let { caught ->
        com.example.ui.settings.CaughtNotificationConfirmationModal(
          caught = caught,
          accounts = uiState.data.accounts,
          categories = uiState.data.categories,
          onConfirm = { accountId, categoryId ->
            viewModel.confirmCaughtNotification(caught, accountId, categoryId)
          },
          onOpenInKeypad = {
            viewModel.startOneTimeActionFromParked(caught)
          },
          onDismiss = viewModel::dismissCaughtNotification
        )
      }
    }
  }
}
