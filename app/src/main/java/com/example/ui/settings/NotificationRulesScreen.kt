package com.example.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.graphics.Canvas as AndroidCanvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alerts.WatchtowerAlertNotifier
import com.example.data.RecentNotificationStore
import com.example.domain.WatchtowerStage1Helper
import com.example.model.WatchtowerMatchNotificationMode
import com.example.model.Account
import com.example.model.Category
import com.example.model.CategoryKind
import com.example.model.CaughtNotification
import com.example.model.CaughtNotificationOrigin
import com.example.model.NotificationActionType
import com.example.model.NotificationRule
import com.example.model.RecentNotificationItem
import com.example.model.WatchtowerHistoryEntry
import com.example.model.WatchtowerOutcome
import com.example.ui.BudgetUiState
import com.example.ui.BudgetViewModel
import com.example.ui.theme.CadenceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.sin

data class AppInfo(
  val packageName: String,
  val label: String,
  val icon: ImageBitmap?
)

private sealed interface WatchtowerFilterItem {
  data class Contains(val text: String) : WatchtowerFilterItem
  data class Excludes(val text: String) : WatchtowerFilterItem
  data object HasDollarAmount : WatchtowerFilterItem
}

private fun normalizeBuilderFilters(items: List<WatchtowerFilterItem>): List<WatchtowerFilterItem> {
  val hasDollar = items.any { it is WatchtowerFilterItem.HasDollarAmount }
  val containsPhrases = NotificationRule.splitFilterPhrases(
    items.filterIsInstance<WatchtowerFilterItem.Contains>().map { it.text }
  )
  val excludesPhrases = NotificationRule.splitFilterPhrases(
    items.filterIsInstance<WatchtowerFilterItem.Excludes>().map { it.text }
  )
  return buildList {
    if (hasDollar) add(WatchtowerFilterItem.HasDollarAmount)
    containsPhrases.forEach { add(WatchtowerFilterItem.Contains(it)) }
    excludesPhrases.forEach { add(WatchtowerFilterItem.Excludes(it)) }
  }
}

private fun Drawable.toImageBitmap(): ImageBitmap? {
  return runCatching {
    if (this is BitmapDrawable && bitmap != null) {
      bitmap.asImageBitmap()
    } else {
      val w = if (intrinsicWidth > 0) intrinsicWidth else 48
      val h = if (intrinsicHeight > 0) intrinsicHeight else 48
      val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      val canvas = AndroidCanvas(bitmap)
      setBounds(0, 0, canvas.width, canvas.height)
      draw(canvas)
      bitmap.asImageBitmap()
    }
  }.getOrNull()
}

private fun loadInstalledApps(context: Context): List<AppInfo> {
  val pm = context.packageManager
  val intent = Intent(Intent.ACTION_MAIN).apply {
    addCategory(Intent.CATEGORY_LAUNCHER)
  }
  val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
  val seen = HashSet<String>()
  return resolveInfos.mapNotNull { ri ->
    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
    if (!seen.add(pkg)) return@mapNotNull null
    val label = ri.loadLabel(pm)?.toString() ?: pkg
    val icon = runCatching { ri.loadIcon(pm).toImageBitmap() }.getOrNull()
    AppInfo(packageName = pkg, label = label, icon = icon)
  }.sortedBy { it.label.lowercase(Locale.getDefault()) }
}

private val appIconCache = mutableMapOf<String, ImageBitmap?>()

private fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
  synchronized(appIconCache) {
    if (appIconCache.containsKey(packageName)) return appIconCache[packageName]
  }
  val loaded = runCatching {
    context.packageManager.getApplicationIcon(packageName).toImageBitmap()
  }.getOrNull()
  synchronized(appIconCache) {
    appIconCache[packageName] = loaded
  }
  return loaded
}

private fun isNotificationListenerEnabled(context: Context): Boolean {
  return NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
}

internal const val WATCHTOWER_RECENT_PICKER_LIMIT = RecentNotificationStore.MAX_RECENT_ITEMS
internal const val WATCHTOWER_RULE_LOG_PICKER_LIMIT = com.example.domain.WatchtowerRuleEngine.MAX_HISTORY_ENTRIES

private enum class WatchtowerTab {
  RULES,
  PARKED,
  HISTORY,
}

private enum class WatchtowerHistorySubMode {
  ROLLING_RECENT,
  RULE_LOG,
}

internal data class WatchtowerRulePrefill(
  val packageName: String?,
  val appLabel: String?,
  val matchText: String?
)

internal fun caughtToWizardSeed(caught: CaughtNotification): RecentNotificationItem =
  RecentNotificationItem(
    id = caught.id,
    packageName = caught.packageName,
    appLabel = caught.appLabel,
    title = caught.rawTitle,
    body = caught.rawBody,
    timestampMillis = caught.timestampMillis,
    parsedAmount = caught.parsedAmount,
  )

internal fun recentItemsForPicker(
  items: List<RecentNotificationItem>,
  limit: Int = WATCHTOWER_RECENT_PICKER_LIMIT
): List<RecentNotificationItem> {
  if (limit <= 0) return emptyList()
  return items
    .sortedByDescending { it.timestampMillis }
    .take(limit)
}

// TEMPORARY: debugger posts cannot fake notification dates, so hydration draws a month
// separator every 50 rows. Set to 0 after the visual proof and use real date grouping.
internal const val WATCHTOWER_DEMO_SEPARATOR_EVERY_N = 50

private fun watchtowerTabFromName(name: String): WatchtowerTab =
  WatchtowerTab.entries.firstOrNull { it.name == name } ?: WatchtowerTab.RULES

internal fun recentHistoryForPicker(
  history: List<WatchtowerHistoryEntry>,
  limit: Int = WATCHTOWER_RULE_LOG_PICKER_LIMIT
): List<WatchtowerHistoryEntry> {
  if (limit <= 0) return emptyList()
  return history
    .sortedByDescending { it.timestampMillis }
    .take(limit)
}

internal fun recentItemMatchesQuery(item: RecentNotificationItem, query: String): Boolean {
  val needle = query.trim()
  if (needle.isEmpty()) return true
  val amount = item.parsedAmount?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty()
  return listOf(item.appLabel, item.packageName, item.title, item.body, amount)
    .any { it.contains(needle, ignoreCase = true) }
}

internal fun recentSearchAmountTotal(items: List<RecentNotificationItem>): Double =
  items.mapNotNull { amount ->
    amount.parsedAmount?.takeIf { it.isFinite() && it > 0.0 }
  }.sum()

internal data class WatchtowerRecentRow(
  val month: YearMonth? = null,
  val day: LocalDate? = null,
  val item: RecentNotificationItem? = null,
)

internal data class WatchtowerRuleLogRow(
  val month: YearMonth? = null,
  val day: LocalDate? = null,
  val entry: WatchtowerHistoryEntry? = null,
)

internal fun watchtowerLocalDate(
  timestampMillis: Long,
  zoneId: ZoneId = ZoneId.systemDefault(),
): LocalDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()

internal fun watchtowerMonthBanner(yearMonth: YearMonth): String =
  "${yearMonth.month.name} ${yearMonth.year}"

internal fun watchtowerDayBanner(date: LocalDate): String =
  date.format(DateTimeFormatter.ofPattern("MMM d", Locale.CANADA))

internal fun watchtowerPillRowFill(
  cardColor: Color,
  amountBg: Color,
  hasAmountPill: Boolean,
  statusBg: Color?,
): Color = when {
  hasAmountPill && statusBg != null && statusBg != amountBg -> lerp(amountBg, statusBg, 0.5f)
  hasAmountPill -> amountBg
  statusBg != null -> statusBg
  else -> cardColor
}

internal fun watchtowerPillRowAccent(
  amountAccent: Color,
  hasAmountPill: Boolean,
  statusAccent: Color?,
): Color? = when {
  hasAmountPill && statusAccent != null && statusAccent != amountAccent ->
    lerp(amountAccent, statusAccent, 0.5f)
  hasAmountPill -> amountAccent
  else -> statusAccent
}

internal fun demoRecentHistoryRowsEveryN(
  items: List<RecentNotificationItem>,
  everyN: Int = WATCHTOWER_DEMO_SEPARATOR_EVERY_N,
  startMonth: YearMonth = YearMonth.of(2026, 12),
): List<WatchtowerRecentRow> {
  if (items.isEmpty() || everyN <= 0) return recentHistoryRows(items)
  val rows = ArrayList<WatchtowerRecentRow>(items.size + (items.size / everyN) + 1)
  items.forEachIndexed { index, item ->
    if (index % everyN == 0) {
      rows.add(WatchtowerRecentRow(month = startMonth.minusMonths((index / everyN).toLong())))
    }
    rows.add(WatchtowerRecentRow(item = item))
  }
  return rows
}

internal fun recentHistoryRows(
  items: List<RecentNotificationItem>,
  zoneId: ZoneId = ZoneId.systemDefault(),
): List<WatchtowerRecentRow> {
  if (items.isEmpty()) return emptyList()
  val rows = ArrayList<WatchtowerRecentRow>(items.size + 16)
  var lastMonth: YearMonth? = null
  var lastDay: LocalDate? = null
  for (item in items) {
    val day = watchtowerLocalDate(item.timestampMillis, zoneId)
    val month = YearMonth.from(day)
    if (month != lastMonth) {
      rows.add(WatchtowerRecentRow(month = month))
      lastMonth = month
      lastDay = null
    }
    if (day != lastDay) {
      rows.add(WatchtowerRecentRow(day = day))
      lastDay = day
    }
    rows.add(WatchtowerRecentRow(item = item))
  }
  return rows
}

internal fun ruleLogHistoryRows(
  entries: List<WatchtowerHistoryEntry>,
  zoneId: ZoneId = ZoneId.systemDefault(),
): List<WatchtowerRuleLogRow> {
  if (entries.isEmpty()) return emptyList()
  val rows = ArrayList<WatchtowerRuleLogRow>(entries.size + 16)
  var lastMonth: YearMonth? = null
  var lastDay: LocalDate? = null
  for (entry in entries) {
    val day = watchtowerLocalDate(entry.timestampMillis, zoneId)
    val month = YearMonth.from(day)
    if (month != lastMonth) {
      rows.add(WatchtowerRuleLogRow(month = month))
      lastMonth = month
      lastDay = null
    }
    if (day != lastDay) {
      rows.add(WatchtowerRuleLogRow(day = day))
      lastDay = day
    }
    rows.add(WatchtowerRuleLogRow(entry = entry))
  }
  return rows
}

internal fun buildPrefillFromHistoryEntry(entry: WatchtowerHistoryEntry): WatchtowerRulePrefill {
  val pkg = entry.packageName.trim().ifBlank { null }
  val label = entry.appLabel.trim().ifBlank { pkg }
  val rawText = entry.title.trim().ifBlank { entry.body.trim() }
  val matchText = rawText.ifBlank { null }?.take(40)
  return WatchtowerRulePrefill(
    packageName = pkg,
    appLabel = label,
    matchText = matchText
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationRulesScreen(
  state: BudgetUiState.Main,
  viewModel: BudgetViewModel,
  onBack: () -> Unit
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var listenerGranted by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
  val recentNotifications by viewModel.recentNotifications.collectAsStateWithLifecycle()
  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { }

  LaunchedEffect(Unit) {
    viewModel.refreshRecentNotifications()
    WatchtowerAlertNotifier.ensureChannels(context)
    val mode = state.data.settings.watchtowerMatchNotificationMode
    if (
      mode != WatchtowerMatchNotificationMode.OFF &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !WatchtowerAlertNotifier.hasNotificationPermission(context)
    ) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        listenerGranted = isNotificationListenerEnabled(context)
        viewModel.refreshRecentNotifications()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val installedApps by produceState<List<AppInfo>>(initialValue = emptyList(), context) {
    value = withContext(Dispatchers.IO) { loadInstalledApps(context) }
  }

  var editingRule by remember { mutableStateOf<NotificationRule?>(null) }
  var isCreatingNew by remember { mutableStateOf(false) }
  var prefillPackage by remember { mutableStateOf<String?>(null) }
  var prefillAppLabel by remember { mutableStateOf<String?>(null) }
  var prefillText by remember { mutableStateOf<String?>(null) }
  var wizardSeedItem by remember { mutableStateOf<RecentNotificationItem?>(null) }
  var wizardAppPickerState by remember {
    mutableStateOf<Pair<List<String>, (List<String>) -> Unit>?>(null)
  }

  val activeWizardSeed = wizardSeedItem
  if (activeWizardSeed != null) {
    WatchtowerRuleWizardScreen(
      seedItem = activeWizardSeed,
      installedApps = installedApps,
      accounts = state.data.accounts,
      categories = state.data.categories,
      loadAppIcon = { pkg -> loadAppIcon(context, pkg) },
      onOpenAppPicker = { currentPkgs, onConfirmed ->
        wizardAppPickerState = currentPkgs to onConfirmed
      },
      onCancel = {
        wizardAppPickerState = null
        wizardSeedItem = null
      },
      onSave = { savedRule ->
        viewModel.saveNotificationRule(savedRule, offerHistoryReplay = true)
        wizardAppPickerState = null
        wizardSeedItem = null
        isCreatingNew = false
        editingRule = null
        prefillPackage = null
        prefillAppLabel = null
        prefillText = null
      }
    )

    wizardAppPickerState?.let { (currentSelected, onConfirmed) ->
      AppMultiSelectSheet(
        installedApps = installedApps,
        selectedPackages = currentSelected,
        onDismiss = { wizardAppPickerState = null },
        onConfirm = { pkgs ->
          onConfirmed(pkgs)
          wizardAppPickerState = null
        }
      )
    }
    return
  }

  if (isCreatingNew || editingRule != null) {
    BackHandler {
      isCreatingNew = false
      editingRule = null
      prefillPackage = null
      prefillAppLabel = null
      prefillText = null
    }
    RuleBuilderScreen(
      initialRule = editingRule,
      prefillPackage = prefillPackage,
      prefillAppLabel = prefillAppLabel,
      prefillText = prefillText,
      installedApps = installedApps,
      accounts = state.data.accounts,
      categories = state.data.categories,
      recentItems = recentNotifications,
      parkedItems = state.data.activeParkedNotifications,
      stage1Enabled = WatchtowerStage1Helper.isEnabled,
      onSelectRecentForWizard = { item ->
        wizardSeedItem = item
      },
      onOneTimeActionFromRecent = { item ->
        isCreatingNew = false
        editingRule = null
        viewModel.startOneTimeActionFromRecent(item)
      },
      onParkNearMatch = { item ->
        viewModel.parkRecentNotification(item)
      },
      onDismissNearMatch = { itemId ->
        viewModel.dismissNearMatchPrompt(itemId)
      },
      onBack = {
        isCreatingNew = false
        editingRule = null
        prefillPackage = null
        prefillAppLabel = null
        prefillText = null
      },
      onSave = { savedRule ->
        viewModel.saveNotificationRule(savedRule, offerHistoryReplay = true)
        isCreatingNew = false
        editingRule = null
        prefillPackage = null
        prefillAppLabel = null
        prefillText = null
      },
      onDelete = editingRule?.let { rule ->
        {
          viewModel.deleteNotificationRule(rule.id)
          isCreatingNew = false
          editingRule = null
        }
      }
    )
    return
  }

  BackHandler { onBack() }

  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val stage1Enabled = WatchtowerStage1Helper.isEnabled
  val tabs = remember(stage1Enabled) {
    if (stage1Enabled) {
      listOf(WatchtowerTab.RULES, WatchtowerTab.PARKED, WatchtowerTab.HISTORY)
    } else {
      listOf(WatchtowerTab.RULES, WatchtowerTab.HISTORY)
    }
  }
  val storedWatchtowerTab by viewModel.watchtowerTab.collectAsStateWithLifecycle()
  var selectedTab by remember {
    mutableStateOf(watchtowerTabFromName(storedWatchtowerTab))
  }
  var historySubMode by remember { mutableStateOf(WatchtowerHistorySubMode.ROLLING_RECENT) }
  var historySearchQuery by remember { mutableStateOf("") }
  LaunchedEffect(storedWatchtowerTab) {
    selectedTab = watchtowerTabFromName(storedWatchtowerTab)
  }
  LaunchedEffect(tabs) {
    if (selectedTab !in tabs) {
      selectedTab = WatchtowerTab.RULES
      viewModel.setWatchtowerTab(WatchtowerTab.RULES.name)
    }
  }
  val selectedTabIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

  val parkedNotifications = remember(state.data.caughtNotifications, stage1Enabled) {
    if (stage1Enabled) state.data.activeParkedNotifications else emptyList()
  }
  val rollingRecent = remember(recentNotifications) {
    recentItemsForPicker(recentNotifications, WATCHTOWER_RECENT_PICKER_LIMIT)
  }
  val nearMatchPrompts = remember(rollingRecent, parkedNotifications, stage1Enabled) {
    rollingRecent.filter { item ->
      WatchtowerStage1Helper.shouldOfferNearMatchPrompt(
        item = item,
        parkedItems = parkedNotifications,
        enabled = stage1Enabled,
      )
    }
  }
  val filteredRecent = remember(rollingRecent, historySearchQuery) {
    rollingRecent.filter { recentItemMatchesQuery(it, historySearchQuery) }
  }
  val filteredRecentRows = remember(filteredRecent) {
    if (WATCHTOWER_DEMO_SEPARATOR_EVERY_N > 0) demoRecentHistoryRowsEveryN(filteredRecent)
    else recentHistoryRows(filteredRecent)
  }
  val filteredRecentTotal = remember(filteredRecent) { recentSearchAmountTotal(filteredRecent) }
  val matchedRuleHistory = remember(state.data.watchtowerHistory) {
    state.data.watchtowerHistory.filter { it.outcome != WatchtowerOutcome.SKIPPED }
  }
  val matchedRuleHistoryRows = remember(matchedRuleHistory) { ruleLogHistoryRows(matchedRuleHistory) }

  state.ruleReplayPreview?.let { preview ->
    val totalLabel = String.format(Locale.US, "$%.2f", preview.totalAmountCents / 100.0)
    AlertDialog(
      onDismissRequest = { viewModel.dismissRuleReplayPreview() },
      containerColor = tokens.cardColor,
      modifier = Modifier.testTag("watchtower_rule_replay_dialog"),
      title = {
        Text(
          text = "Apply rule to past History?",
          color = tokens.textPrimary,
          fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text(
          text = if (preview.matchCount == 1) {
            "1 unhandled History row matches this rule, totaling $totalLabel. Apply it on the original notification dates?"
          } else {
            "${preview.matchCount} unhandled History rows match this rule, totaling $totalLabel. Apply them on the original notification dates?"
          },
          color = tokens.textPrimary,
        )
      },
      confirmButton = {
        TextButton(
          onClick = { viewModel.confirmRuleReplay() },
          modifier = Modifier.testTag("watchtower_rule_replay_confirm"),
        ) {
          Text("Apply", color = colorScheme.primary, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { viewModel.dismissRuleReplayPreview() },
          modifier = Modifier.testTag("watchtower_rule_replay_dismiss"),
        ) {
          Text("Not now", color = tokens.textSecondary, fontWeight = FontWeight.SemiBold)
        }
      },
    )
  }

  Scaffold(
    containerColor = colorScheme.background,
    topBar = {
      Surface(color = colorScheme.background) {
        Column(modifier = Modifier.statusBarsPadding()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            IconButton(onClick = onBack) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = tokens.textPrimary
              )
            }
            Text(
              text = "The Watchtower",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = tokens.textPrimary
            )
          }

          if (!listenerGranted) {
            Surface(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
              shape = tokens.cardShape,
              color = colorScheme.primary.copy(alpha = 0.14f),
              border = tokens.chipBorder(selected = true)
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(
                    text = "Notification access required",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary
                  )
                  Text(
                    text = "Enable listener so The Watchtower can inspect alerts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary
                  )
                }
                Button(
                  onClick = {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                  },
                  colors = ButtonDefaults.buttonColors(
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary
                  ),
                  shape = tokens.smallShape,
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                  Text("Enable", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
              }
            }
          }

          TabRow(
            selectedTabIndex = selectedTabIndex,
            containerColor = colorScheme.background,
            contentColor = colorScheme.primary,
            divider = { HorizontalDivider(color = tokens.dividerColor) },
            indicator = { tabPositions ->
              TabRowDefaults.SecondaryIndicator(
                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                color = colorScheme.primary
              )
            }
          ) {
            tabs.forEach { tab ->
              val isSelected = selectedTab == tab
              val label = when (tab) {
                WatchtowerTab.RULES -> "Rules"
                WatchtowerTab.PARKED -> {
                  val waiting = parkedNotifications.size + nearMatchPrompts.size
                  if (waiting > 0) "Review ($waiting)" else "Review"
                }
                WatchtowerTab.HISTORY -> if (rollingRecent.isNotEmpty()) {
                  "History (${rollingRecent.size})"
                } else {
                  "History"
                }
              }
              Tab(
                selected = isSelected,
                onClick = {
                  selectedTab = tab
                  viewModel.setWatchtowerTab(tab.name)
                },
                text = {
                  Text(
                    text = label,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) colorScheme.primary else tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              )
            }
          }
        }
      }
    },
    bottomBar = {
      if (selectedTab == WatchtowerTab.RULES) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(colorScheme.background)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
          Button(
            onClick = {
              editingRule = null
              prefillPackage = null
              prefillAppLabel = null
              prefillText = null
              isCreatingNew = true
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp),
            shape = tokens.buttonShape,
            colors = ButtonDefaults.buttonColors(
              containerColor = colorScheme.primary,
              contentColor = colorScheme.onPrimary
            )
          ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("New rule", fontWeight = FontWeight.Bold, fontSize = 16.sp)
          }
        }
      }
    }
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
    ) {
      when (selectedTab) {
        WatchtowerTab.RULES -> {
          WatchtowerAsciiBanner()

          val rules = state.data.notificationRules
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            item(key = "watchtower_settings_accordion") {
              WatchtowerNotificationSettingsCard(
                mode = state.data.settings.watchtowerMatchNotificationMode,
                onSelectMode = { mode ->
                  viewModel.updateWatchtowerMatchNotificationMode(mode)
                  if (
                    mode != WatchtowerMatchNotificationMode.OFF &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !WatchtowerAlertNotifier.hasNotificationPermission(context)
                  ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                  }
                },
              )
            }

            if (rules.isEmpty()) {
              item(key = "no_rules_empty_state") {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                  contentAlignment = Alignment.Center
                ) {
                  Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                      text = "No Watchtower rules yet",
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.SemiBold,
                      color = tokens.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                      text = "Tap + New rule or inspect History / Parked alerts to create a rule or log a one-time transaction.",
                      style = MaterialTheme.typography.bodySmall,
                      color = tokens.textSecondary,
                      textAlign = TextAlign.Center
                    )
                  }
                }
              }
            } else {
              items(rules, key = { it.id }) { rule ->
                WatchtowerRuleCard(
                  rule = rule,
                  categories = state.data.categories,
                  onToggle = { enabled ->
                    viewModel.saveNotificationRule(rule.copy(enabled = enabled))
                  },
                  onClick = {
                    editingRule = rule
                    isCreatingNew = false
                  }
                )
              }
            }
          }
        }

        WatchtowerTab.PARKED -> {
          if (parkedNotifications.isEmpty() && nearMatchPrompts.isEmpty()) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(32.dp),
              contentAlignment = Alignment.Center
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  text = "Nothing waiting",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = tokens.textPrimary,
                  textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = "Should-see items park here. Maybe items wait here quietly. Both stay out of the 10,000-item Recent History rollover.",
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                  textAlign = TextAlign.Center
                )
              }
            }
          } else {
            LazyColumn(
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              item(key = "parked_isolation_hint") {
                Text(
                  text = "Maybe is quiet. Parked already asked in the shade. Both stay until you act.",
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                )
              }

              if (nearMatchPrompts.isNotEmpty()) {
                item(key = "near_match_section_header") {
                  Text(
                    text = "Maybe (${nearMatchPrompts.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = tokens.statusAmber,
                    modifier = Modifier.padding(top = 4.dp)
                  )
                }
                items(nearMatchPrompts, key = { "nm_${it.id}" }) { nearItem ->
                  RecentNotificationCard(
                    item = nearItem,
                    isAlreadyParked = false,
                    showNearMatchPrompt = true,
                    onCreateRule = { wizardSeedItem = nearItem },
                    onOneTimeAction = { viewModel.startOneTimeActionFromRecent(nearItem) },
                    onParkNearMatch = { viewModel.parkRecentNotification(nearItem) },
                    onDismissNearMatch = { viewModel.dismissNearMatchPrompt(nearItem.id) },
                  )
                }
              }

              if (parkedNotifications.isNotEmpty()) {
                if (nearMatchPrompts.isNotEmpty() || parkedNotifications.isNotEmpty()) {
                  item(key = "parked_queue_header") {
                    Text(
                      text = "Parked (${parkedNotifications.size})",
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.Bold,
                      color = tokens.textPrimary,
                      modifier = Modifier.padding(top = 6.dp)
                    )
                  }
                }
                items(parkedNotifications, key = { it.id }) { parked ->
                  WatchtowerParkedCard(
                    parked = parked,
                    onCreateRule = {
                      wizardSeedItem = caughtToWizardSeed(parked)
                    },
                    onOneTimeAction = {
                      viewModel.startOneTimeActionFromParked(parked)
                    },
                    onDismiss = {
                      viewModel.removeParkedNotification(parked.id)
                    }
                  )
                }
              }
            }
          }
        }

        WatchtowerTab.HISTORY -> {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            val isRollingSelected = historySubMode == WatchtowerHistorySubMode.ROLLING_RECENT
            Surface(
              modifier = Modifier
                .clip(tokens.chipShape)
                .clickable { historySubMode = WatchtowerHistorySubMode.ROLLING_RECENT },
              shape = tokens.chipShape,
              color = if (isRollingSelected) colorScheme.primary.copy(alpha = 0.16f) else tokens.cardColor,
              border = tokens.chipBorder(selected = isRollingSelected)
            ) {
              Text(
                text = "Recent (${rollingRecent.size}/$WATCHTOWER_RECENT_PICKER_LIMIT)",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isRollingSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isRollingSelected) colorScheme.primary else tokens.textSecondary
              )
            }

            val isRuleLogSelected = historySubMode == WatchtowerHistorySubMode.RULE_LOG
            Surface(
              modifier = Modifier
                .clip(tokens.chipShape)
                .clickable { historySubMode = WatchtowerHistorySubMode.RULE_LOG },
              shape = tokens.chipShape,
              color = if (isRuleLogSelected) colorScheme.primary.copy(alpha = 0.16f) else tokens.cardColor,
              border = tokens.chipBorder(selected = isRuleLogSelected)
            ) {
              Text(
                text = "Rule Log (${matchedRuleHistory.size})",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isRuleLogSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isRuleLogSelected) colorScheme.primary else tokens.textSecondary
              )
            }
          }

          if (historySubMode == WatchtowerHistorySubMode.ROLLING_RECENT) {
            if (rollingRecent.isEmpty()) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .weight(1f)
                  .padding(32.dp),
                contentAlignment = Alignment.Center
              ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text(
                    text = "No recent notifications captured yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                    textAlign = TextAlign.Center
                  )
                  Spacer(modifier = Modifier.height(4.dp))
                  Text(
                    text = "Watchtower keeps your latest 10,000 notifications across all apps. Search them, Create Rule, or take a One-Time Action.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center
                  )
                }
              }
            } else {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .weight(1f)
              ) {
                OutlinedTextField(
                  value = historySearchQuery,
                  onValueChange = { historySearchQuery = it },
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("watchtower_history_search"),
                  singleLine = true,
                  placeholder = { Text("Search") },
                  supportingText = { Text("App, title, body, amount") },
                  leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                  trailingIcon = {
                    if (historySearchQuery.isNotEmpty()) {
                      IconButton(onClick = { historySearchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                      }
                    }
                  },
                )
                Text(
                  text = if (historySearchQuery.isBlank()) {
                    "${filteredRecent.size} saved"
                  } else {
                    "${filteredRecent.size} hits · $${String.format(Locale.US, "%.2f", filteredRecentTotal)}"
                  },
                  modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.textSecondary,
                )
                if (filteredRecent.isEmpty()) {
                  Box(
                    modifier = Modifier
                      .fillMaxWidth()
                      .weight(1f)
                      .padding(32.dp),
                    contentAlignment = Alignment.Center
                  ) {
                    Text(
                      text = "No matching notifications",
                      style = MaterialTheme.typography.titleMedium,
                      color = tokens.textPrimary,
                    )
                  }
                } else {
                  LazyColumn(
                    modifier = Modifier
                      .fillMaxWidth()
                      .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                  ) {
                    filteredRecentRows.forEach { row ->
                      when {
                        row.month != null -> item(key = "recent_month_${row.month}") {
                          WatchtowerMonthBanner(row.month)
                        }
                        row.day != null -> item(key = "recent_day_${row.day}") {
                          WatchtowerDayBanner(row.day)
                        }
                        row.item != null -> item(key = row.item.id) {
                          val item = row.item
                          val alreadyParked = stage1Enabled && WatchtowerStage1Helper.isItemParked(item, parkedNotifications)
                          val showNearMatch = WatchtowerStage1Helper.shouldOfferNearMatchPrompt(
                            item = item,
                            parkedItems = parkedNotifications,
                            enabled = stage1Enabled,
                          )
                          RecentNotificationCard(
                            item = item,
                            isAlreadyParked = alreadyParked,
                            showNearMatchPrompt = showNearMatch,
                            collapsible = true,
                            onCreateRule = { wizardSeedItem = item },
                            onOneTimeAction = { viewModel.startOneTimeActionFromRecent(item) },
                            onParkNearMatch = { viewModel.parkRecentNotification(item) },
                            onDismissNearMatch = { viewModel.dismissNearMatchPrompt(item.id) },
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          } else {
            if (matchedRuleHistory.isEmpty()) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .weight(1f)
                  .padding(32.dp),
                contentAlignment = Alignment.Center
              ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text(
                    text = "No matched rule history yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.textPrimary,
                    textAlign = TextAlign.Center
                  )
                  Spacer(modifier = Modifier.height(4.dp))
                  Text(
                    text = "Notifications handled by your active Watchtower rules appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center
                  )
                }
              }
            } else {
              LazyColumn(
                modifier = Modifier
                  .fillMaxWidth()
                  .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                matchedRuleHistoryRows.forEach { row ->
                  when {
                    row.month != null -> item(key = "rule_month_${row.month}") {
                      WatchtowerMonthBanner(row.month)
                    }
                    row.day != null -> item(key = "rule_day_${row.day}") {
                      WatchtowerDayBanner(row.day)
                    }
                    row.entry != null -> item(key = row.entry.id) {
                      val entry = row.entry
                      WatchtowerHistoryCard(
                        entry = entry,
                        collapsible = true,
                        onCreateRule = {
                          wizardSeedItem = RecentNotificationItem(
                            id = entry.id,
                            packageName = entry.packageName,
                            appLabel = entry.appLabel,
                            title = entry.title,
                            body = entry.body,
                            timestampMillis = entry.timestampMillis,
                            parsedAmount = entry.parsedAmount,
                            ruleHandled = true,
                            matchedRuleId = entry.matchedRuleId,
                          )
                        },
                        onOneTimeAction = {
                          viewModel.startOneTimeActionFromHistory(entry)
                        }
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WatchtowerAsciiBanner(modifier: Modifier = Modifier) {
  val asciiRows = listOf(
    "            [] [] [] []            ",
    "           _|__|__|__|_            ",
    "          | []  []  [] |           ",
    "          |____________|           ",
    "          |  |      |  |           ",
    "          |  |  []  |  |           ",
    "          |  |      |  |           ",
    "          |  |  []  |  |           ",
    "          |  | .--. |  |           ",
    "          |  ||    ||  |           ",
    "          |__||____||__|           ",
    "         /______________\\          "
  )

  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val horizontalScrollState = rememberScrollState()

  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .clip(tokens.cardShape)
      .background(
        brush = Brush.verticalGradient(
          colors = listOf(
            tokens.cardColor.copy(alpha = 0.6f),
            colorScheme.background
          )
        )
      )
      .padding(vertical = 8.dp, horizontal = 8.dp),
    contentAlignment = Alignment.Center
  ) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(horizontalScrollState),
      contentAlignment = Alignment.Center
    ) {
      Column(
        modifier = Modifier.padding(start = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(0.5.dp)
      ) {
        asciiRows.forEachIndexed { index, rowText ->
          val alpha = 1f - (index.toFloat() / asciiRows.size) * 0.4f
          Text(
            text = rowText,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            lineHeight = 10.5.sp,
            color = colorScheme.primary.copy(alpha = alpha),
            textAlign = TextAlign.Center,
            softWrap = false,
            maxLines = 1
          )
        }
      }
    }
  }
}

@Composable
private fun WatchtowerNotificationSettingsCard(
  mode: WatchtowerMatchNotificationMode,
  onSelectMode: (WatchtowerMatchNotificationMode) -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  var expanded by remember { mutableStateOf(false) }

  val summaryText = when (mode) {
    WatchtowerMatchNotificationMode.SHOW -> "Show"
    WatchtowerMatchNotificationMode.SILENT -> "Silent"
    WatchtowerMatchNotificationMode.OFF -> "Off"
  }
  val soundLabel = if (mode == WatchtowerMatchNotificationMode.SHOW) "On" else "Off"
  val soundDetail = when (mode) {
    WatchtowerMatchNotificationMode.SHOW -> "Chime and shade alert when Watchtower posts"
    WatchtowerMatchNotificationMode.SILENT -> "Shade alert only"
    WatchtowerMatchNotificationMode.OFF -> "Watchtower alerts are off"
  }

  SettingsAccordionCard(
    title = "Match Alerts & Sound",
    summary = summaryText,
    expanded = expanded,
    onToggleExpand = { expanded = !expanded },
    cardTestTag = "watchtower_notification_settings_card",
    headerTestTag = "watchtower_notification_settings_header",
    iconVector = Icons.Filled.NotificationsActive,
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Text(
        text = "Match Confirmation Notifications",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = tokens.textPrimary
      )
      Text(
        text = "Choose how Watchtower alerts you when a notification rule matches.",
        style = MaterialTheme.typography.bodySmall,
        color = tokens.textSecondary
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        val modes = listOf(
          WatchtowerMatchNotificationMode.SHOW to "Show",
          WatchtowerMatchNotificationMode.SILENT to "Silent",
          WatchtowerMatchNotificationMode.OFF to "Off",
        )
        modes.forEach { (m, label) ->
          val selected = mode == m
          Surface(
            modifier = Modifier
              .weight(1f)
              .height(38.dp)
              .testTag("watchtower_match_mode_${m.name.lowercase(Locale.ROOT)}")
              .clickable { onSelectMode(m) },
            shape = tokens.chipShape,
            color = if (selected) colorScheme.primary.copy(alpha = 0.16f) else colorScheme.surfaceVariant,
            border = if (selected) BorderStroke(1.dp, colorScheme.primary) else tokens.chipBorder(selected = false)
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colorScheme.primary else tokens.textSecondary,
              )
            }
          }
        }
      }

      HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(vertical = 4.dp)
          .testTag("watchtower_alert_sound_bones_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = "Alert sound",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary
          )
          Text(
            text = soundDetail,
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary
          )
        }
        Surface(
          shape = tokens.smallShape,
          color = colorScheme.surfaceVariant,
          border = tokens.cardBorder()
        ) {
          Text(
            text = soundLabel,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textTertiary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
          )
        }
      }
    }
  }
}

@Composable
private fun WatchtowerRuleCard(
  rule: NotificationRule,
  categories: List<Category>,
  onToggle: (Boolean) -> Unit,
  onClick: () -> Unit
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  val packages = rule.effectivePackageNames()
  val appLabels = rule.effectiveAppLabels()

  val appSummary = when {
    packages.isEmpty() -> "any app"
    appLabels.isNotEmpty() -> appLabels.joinToString(", ")
    else -> packages.joinToString(", ")
  }

  val filterParts = buildList {
    if (rule.requireDollarAmount) add("has a dollar amount")
    rule.effectiveContainsFilters().forEach { add("contains \"$it\"") }
    rule.effectiveExcludesFilters().forEach { add("doesn't contain \"$it\"") }
  }
  val filterSummary = if (filterParts.isEmpty()) "contains anything" else filterParts.joinToString(" and ")

  val activeCategoryName = categories.firstOrNull { it.id == rule.defaultCategoryId }?.name
  val actionSummary = when (rule.actionType) {
    NotificationActionType.EXPENSE -> {
      if (activeCategoryName != null) "log as expense ($activeCategoryName)" else "log as expense"
    }
    NotificationActionType.INCOME -> {
      if (activeCategoryName != null) "log as income ($activeCategoryName)" else "log as income"
    }
    NotificationActionType.INBOX,
    NotificationActionType.DMZ_TALLY,
    NotificationActionType.WIZARD_BILL -> "send to inbox"
    NotificationActionType.IGNORE -> "ignore"
  }

  val sentence = "When I get a notification from $appSummary that $filterSummary then $actionSummary"

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("watchtower_rule_card_${rule.id}"),
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder()
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(IntrinsicSize.Min),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
          .testTag("watchtower_rule_edit_${rule.id}")
          .clickable(role = Role.Button, onClick = onClick)
          .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        if (packages.isEmpty()) {
          Box(
            modifier = Modifier
              .size(38.dp)
              .clip(CircleShape)
              .background(colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Filled.NotificationsActive,
              contentDescription = null,
              tint = colorScheme.primary,
              modifier = Modifier.size(20.dp)
            )
          }
        } else {
          val icon = remember(packages.first()) { loadAppIcon(context, packages.first()) }
          if (icon != null) {
            Image(
              bitmap = icon,
              contentDescription = null,
              modifier = Modifier
                .size(38.dp)
                .clip(tokens.smallShape)
            )
          } else {
            Box(
              modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(colorScheme.surfaceVariant),
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = null,
                tint = tokens.textSecondary,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }

        Text(
          text = sentence,
          modifier = Modifier.weight(1f),
          style = MaterialTheme.typography.bodyMedium,
          color = if (rule.enabled) tokens.textPrimary else tokens.textSecondary,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis
        )
      }

      Box(
        modifier = Modifier
          .padding(vertical = 10.dp)
          .fillMaxHeight()
          .width(1.dp)
          .background(tokens.dividerColor)
          .testTag("watchtower_rule_divider_${rule.id}")
      )

      Box(
        modifier = Modifier
          .fillMaxHeight()
          .testTag("watchtower_rule_toggle_${rule.id}")
          .toggleable(
            value = rule.enabled,
            role = Role.Switch,
            onValueChange = onToggle
          )
          .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
      ) {
        Switch(
          checked = rule.enabled,
          onCheckedChange = null,
          colors = SwitchDefaults.colors(
            checkedThumbColor = colorScheme.onPrimary,
            checkedTrackColor = colorScheme.primary,
            uncheckedThumbColor = tokens.textSecondary,
            uncheckedTrackColor = colorScheme.surfaceVariant,
            uncheckedBorderColor = tokens.cardBorderColor
          )
        )
      }
    }
  }
}

@Composable
private fun WatchtowerParkedCard(
  parked: CaughtNotification,
  onCreateRule: () -> Unit,
  onOneTimeAction: () -> Unit,
  onDismiss: () -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  val icon = remember(parked.packageName) { loadAppIcon(context, parked.packageName) }
  val timeText = remember(parked.timestampMillis) {
    val formatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())
    Instant.ofEpochMilli(parked.timestampMillis).atZone(ZoneId.systemDefault()).format(formatter)
  }

  val (originText, originColor) = when (parked.origin) {
    CaughtNotificationOrigin.STAGE1_AUTO_PARK -> "Auto-parked" to tokens.statusAmber
    CaughtNotificationOrigin.STAGE1_NEAR_MATCH -> "Parked" to colorScheme.primary
    CaughtNotificationOrigin.RULE_INBOX -> "Inbox" to tokens.statusAmber
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = tokens.cardShape,
    color = tokens.cardColor,
    border = tokens.cardBorder()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        if (icon != null) {
          Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier
              .size(36.dp)
              .clip(tokens.smallShape)
          )
        } else {
          Box(
            modifier = Modifier
              .size(36.dp)
              .clip(CircleShape)
              .background(colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Filled.NotificationsActive,
              contentDescription = null,
              tint = tokens.textSecondary,
              modifier = Modifier.size(18.dp)
            )
          }
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = parked.appLabel.ifBlank { parked.packageName },
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = tokens.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f)
            )
            Row(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              if (parked.parsedAmount != null && parked.parsedAmount > 0.0) {
                Surface(
                  shape = tokens.smallShape,
                  color = tokens.statusGreen.copy(alpha = 0.16f)
                ) {
                  Text(
                    text = String.format(Locale.US, "$%.2f", parked.parsedAmount),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.statusGreen
                  )
                }
              }
              Surface(
                shape = tokens.smallShape,
                color = originColor.copy(alpha = 0.16f)
              ) {
                Text(
                  text = originText,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = originColor
                )
              }
            }
          }

          if (parked.rawTitle.isNotBlank() || parked.rawBody.isNotBlank()) {
            Text(
              text = listOf(parked.rawTitle, parked.rawBody).filter { it.isNotBlank() }.joinToString(" — "),
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textSecondary,
              maxLines = 3,
              overflow = TextOverflow.Ellipsis
            )
          }

          Text(
            text = listOfNotNull(timeText, parked.parkReason).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary.copy(alpha = 0.75f)
          )
        }
      }

      HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        OutlinedButton(
          onClick = onCreateRule,
          modifier = Modifier.weight(1f),
          shape = tokens.chipShape,
          border = tokens.chipBorder(selected = false),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        ) {
          Text(
            text = "Create Rule",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
          )
        }
        Button(
          onClick = onOneTimeAction,
          modifier = Modifier.weight(1f),
          shape = tokens.chipShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary
          ),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
        ) {
          Text(
            text = "One-Time Action",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
          )
        }
        TextButton(
          onClick = onDismiss,
          shape = tokens.chipShape,
          colors = ButtonDefaults.textButtonColors(contentColor = tokens.textSecondary),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
        ) {
          Text(
            text = "Dismiss",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
          )
        }
      }
    }
  }
}

private fun Modifier.watchtowerFullBleed(horizontalInset: Dp): Modifier = layout { measurable, constraints ->
  val insetPx = horizontalInset.roundToPx()
  val wide = constraints.copy(
    minWidth = constraints.maxWidth + insetPx * 2,
    maxWidth = constraints.maxWidth + insetPx * 2,
  )
  val placeable = measurable.measure(wide)
  layout(constraints.maxWidth, placeable.height) {
    placeable.place(-insetPx, 0)
  }
}

@Composable
private fun WatchtowerMonthBanner(
  yearMonth: YearMonth,
  fullBleedInset: Dp = 16.dp,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .watchtowerFullBleed(fullBleedInset)
      .padding(vertical = 28.dp)
      .testTag("watchtower_month_banner_${yearMonth}"),
  ) {
    Text(
      text = watchtowerMonthBanner(yearMonth),
      modifier = Modifier
        .fillMaxWidth()
        .background(Color.White)
        .padding(horizontal = 16.dp, vertical = 18.dp),
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Black,
      color = Color.Black,
      letterSpacing = 1.2.sp,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
private fun WatchtowerDayBanner(date: LocalDate) {
  val tokens = CadenceTheme.tokens
  Text(
    text = watchtowerDayBanner(date),
    modifier = Modifier
      .fillMaxWidth()
      .padding(top = 2.dp)
      .testTag("watchtower_day_banner_$date"),
    style = MaterialTheme.typography.labelMedium,
    fontWeight = FontWeight.SemiBold,
    color = tokens.textSecondary,
  )
}

@Composable
private fun WatchtowerHistoryCard(
  entry: WatchtowerHistoryEntry,
  collapsible: Boolean = false,
  onCreateRule: () -> Unit,
  onOneTimeAction: () -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  val icon = remember(entry.packageName) { loadAppIcon(context, entry.packageName) }
  val timeText = remember(entry.timestampMillis) {
    val formatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())
    Instant.ofEpochMilli(entry.timestampMillis).atZone(ZoneId.systemDefault()).format(formatter)
  }

  val (badgeText, badgeColor) = when (entry.outcome) {
    WatchtowerOutcome.EXPENSE -> "Expense" to tokens.statusGreen
    WatchtowerOutcome.INCOME -> "Income" to tokens.statusGreen
    WatchtowerOutcome.INBOX -> "Inbox" to tokens.statusAmber
    WatchtowerOutcome.IGNORED -> "Ignored" to tokens.textSecondary
    WatchtowerOutcome.SKIPPED -> "Skipped" to tokens.textSecondary
  }

  var expanded by remember(entry.id) { mutableStateOf(!collapsible) }
  val summary = listOf(entry.title, entry.body).filter { it.isNotBlank() }.joinToString(" — ")
  val hasAmountPill = entry.parsedAmount != null && entry.parsedAmount > 0.0
  val statusBg = when (entry.outcome) {
    WatchtowerOutcome.EXPENSE, WatchtowerOutcome.INCOME -> tokens.statusGreenBg
    WatchtowerOutcome.INBOX -> tokens.statusAmberBg
    WatchtowerOutcome.IGNORED, WatchtowerOutcome.SKIPPED ->
      lerp(tokens.cardColor, tokens.textSecondary, 0.16f)
  }
  val rowFill = watchtowerPillRowFill(
    cardColor = tokens.cardColor,
    amountBg = tokens.statusGreenBg,
    hasAmountPill = hasAmountPill,
    statusBg = statusBg,
  )
  val rowAccent = watchtowerPillRowAccent(
    amountAccent = tokens.statusGreen,
    hasAmountPill = hasAmountPill,
    statusAccent = badgeColor,
  )

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .then(
        if (collapsible) {
          Modifier
            .clickable { expanded = !expanded }
            .testTag("watchtower_history_row_${entry.id}")
        } else {
          Modifier
        }
      ),
    shape = tokens.cardShape,
    color = rowFill,
    border = if (rowAccent != null) {
      BorderStroke(tokens.cardBorderWidth.coerceAtLeast(1.dp), rowAccent.copy(alpha = 0.42f))
    } else {
      tokens.cardBorder()
    }
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = if (expanded) 12.dp else 8.dp),
      verticalArrangement = Arrangement.spacedBy(if (expanded) 10.dp else 4.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        if (icon != null) {
          Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier
              .size(if (expanded) 34.dp else 24.dp)
              .clip(tokens.smallShape)
          )
        } else {
          Box(
            modifier = Modifier
              .size(if (expanded) 34.dp else 24.dp)
              .clip(CircleShape)
              .background(colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Filled.NotificationsActive,
              contentDescription = null,
              tint = tokens.textSecondary,
              modifier = Modifier.size(if (expanded) 18.dp else 14.dp)
            )
          }
        }

        Column(modifier = Modifier.weight(1f)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = entry.appLabel.ifBlank { entry.packageName },
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = tokens.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f)
            )
            Row(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              if (entry.parsedAmount != null && entry.parsedAmount > 0.0) {
                Surface(
                  shape = tokens.smallShape,
                  color = tokens.statusGreen.copy(alpha = 0.16f)
                ) {
                  Text(
                    text = String.format(Locale.US, "$%.2f", entry.parsedAmount),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.statusGreen
                  )
                }
              }
              Surface(
                shape = tokens.smallShape,
                color = badgeColor.copy(alpha = 0.16f)
              ) {
                Text(
                  text = badgeText,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = badgeColor
                )
              }
              if (collapsible) {
                Icon(
                  imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                  contentDescription = if (expanded) "Collapse" else "Expand",
                  tint = tokens.textSecondary,
                  modifier = Modifier.size(18.dp)
                )
              }
            }
          }
          if (summary.isNotBlank()) {
            Text(
              text = summary,
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textSecondary,
              maxLines = if (expanded) 4 else 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          if (expanded) {
            Text(
              text = timeText,
              style = MaterialTheme.typography.labelSmall,
              color = tokens.textSecondary.copy(alpha = 0.7f)
            )
          }
        }
      }

      if (expanded) {
        HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)
        WatchtowerUnifiedHistoryActionsRow(
          onCreateRule = onCreateRule,
          onOneTimeAction = onOneTimeAction,
        )
      }
    }
  }
}

@Composable
private fun WatchtowerUnifiedHistoryActionsRow(
  onCreateRule: () -> Unit,
  onOneTimeAction: () -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    OutlinedButton(
      onClick = onCreateRule,
      modifier = Modifier.weight(1f),
      shape = tokens.chipShape,
      border = tokens.chipBorder(selected = false),
      colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    ) {
      Text(
        text = "Create Rule",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
    }
    Button(
      onClick = onOneTimeAction,
      modifier = Modifier.weight(1f),
      shape = tokens.chipShape,
      colors = ButtonDefaults.buttonColors(
        containerColor = colorScheme.primary,
        contentColor = colorScheme.onPrimary
      ),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
    ) {
      Text(
        text = "One-Time Action",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun RuleBuilderScreen(
  initialRule: NotificationRule?,
  prefillPackage: String?,
  prefillAppLabel: String?,
  prefillText: String?,
  installedApps: List<AppInfo>,
  accounts: List<Account>,
  categories: List<Category>,
  recentItems: List<RecentNotificationItem>,
  parkedItems: List<CaughtNotification>,
  stage1Enabled: Boolean,
  onSelectRecentForWizard: (RecentNotificationItem) -> Unit,
  onOneTimeActionFromRecent: (RecentNotificationItem) -> Unit,
  onParkNearMatch: (RecentNotificationItem) -> Unit,
  onDismissNearMatch: (String) -> Unit,
  onBack: () -> Unit,
  onSave: (NotificationRule) -> Unit,
  onDelete: (() -> Unit)?
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme

  var selectedPackages by remember(initialRule, prefillPackage) {
    mutableStateOf(
      when {
        initialRule != null -> initialRule.effectivePackageNames()
        !prefillPackage.isNullOrBlank() -> listOf(prefillPackage)
        else -> emptyList()
      }
    )
  }

  var recentPrefillPackage by remember(initialRule, prefillPackage) {
    mutableStateOf(prefillPackage)
  }
  var recentPrefillAppLabel by remember(initialRule, prefillAppLabel) {
    mutableStateOf(prefillAppLabel)
  }

  var filters by remember(initialRule, prefillText) {
    mutableStateOf(
      normalizeBuilderFilters(
        if (initialRule != null) {
          buildList {
            if (initialRule.requireDollarAmount) add(WatchtowerFilterItem.HasDollarAmount)
            initialRule.effectiveContainsFilters().forEach { add(WatchtowerFilterItem.Contains(it)) }
            initialRule.effectiveExcludesFilters().forEach { add(WatchtowerFilterItem.Excludes(it)) }
          }
        } else if (!prefillText.isNullOrBlank()) {
          NotificationRule.splitFilterPhrase(prefillText).map { WatchtowerFilterItem.Contains(it) }
        } else {
          emptyList()
        }
      )
    )
  }

  var selectedAction by remember(initialRule) {
    mutableStateOf(initialRule?.actionType)
  }
  var selectedAccountId by remember(initialRule, accounts) {
    mutableStateOf(
      initialRule?.defaultAccountId?.takeIf { id -> accounts.any { it.id == id } }
        ?: accounts.firstOrNull()?.id
    )
  }
  var selectedCategoryId by remember(initialRule, categories) {
    mutableStateOf(
      initialRule?.defaultCategoryId?.takeIf { id -> categories.any { it.id == id } }
    )
  }

  var showAppPicker by remember { mutableStateOf(false) }
  var showFilterPicker by remember { mutableStateOf(false) }
  var editingFilterIndex by remember { mutableStateOf<Int?>(null) }
  var initialFilterDialogMode by remember { mutableIntStateOf(0) }
  var inlineFilterMode by remember { mutableStateOf<Int?>(null) } // 0 = Contains, 1 = Excludes
  var inlineFilterInput by remember { mutableStateOf("") }
  var showActionPicker by remember { mutableStateOf(false) }
  var showRecentPicker by remember { mutableStateOf(false) }
  var showDeleteConfirm by remember { mutableStateOf(false) }
  var showMatchOrderHelp by remember { mutableStateOf(false) }

  val appSlotText = remember(selectedPackages, installedApps, recentPrefillPackage, recentPrefillAppLabel) {
    if (selectedPackages.isEmpty()) {
      "any app"
    } else {
      selectedPackages.joinToString(", ") { pkg ->
        installedApps.firstOrNull { it.packageName == pkg }?.label
          ?: recentPrefillAppLabel?.takeIf { pkg == recentPrefillPackage }
          ?: pkg
      }
    }
  }

  val selectedSingleAppIcon = remember(selectedPackages, installedApps) {
    if (selectedPackages.size == 1) {
      installedApps.firstOrNull { it.packageName == selectedPackages.first() }?.icon
    } else null
  }

  val actionSlotText = remember(selectedAction, selectedAccountId, selectedCategoryId, accounts, categories) {
    val accountName = accounts.firstOrNull { it.id == selectedAccountId }?.name
    val catName = categories.firstOrNull { it.id == selectedCategoryId }?.name
    val suffix = listOfNotNull(accountName, catName).joinToString(" · ")
      .let { if (it.isNotEmpty()) " ($it)" else "" }
    when (selectedAction) {
      null -> "do nothing"
      NotificationActionType.EXPENSE -> "log as expense$suffix"
      NotificationActionType.INCOME -> "log as income$suffix"
      NotificationActionType.INBOX,
      NotificationActionType.DMZ_TALLY,
      NotificationActionType.WIZARD_BILL -> "send to inbox$suffix"
      NotificationActionType.IGNORE -> "ignore"
    }
  }

  Scaffold(
    containerColor = colorScheme.background,
    topBar = {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onBack) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = tokens.textPrimary
            )
          }
          Text(
            text = if (initialRule == null) "New rule" else "Edit rule",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = tokens.textPrimary
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          if (initialRule == null) {
            val recentCount = recentItems.size.coerceAtMost(WATCHTOWER_RECENT_PICKER_LIMIT)
            Surface(
              modifier = Modifier
                .padding(end = 8.dp)
                .clip(tokens.chipShape)
                .clickable { showRecentPicker = true },
              shape = tokens.chipShape,
              color = tokens.cardColor,
              border = tokens.chipBorder()
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                Icon(
                  imageVector = Icons.Filled.History,
                  contentDescription = null,
                  tint = colorScheme.primary,
                  modifier = Modifier.size(16.dp)
                )
                Text(
                  text = if (recentCount > 0) "Recent ($recentCount)" else "Recent",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                  color = tokens.textPrimary
                )
              }
            }
          }
          if (onDelete != null) {
            IconButton(onClick = { showDeleteConfirm = true }) {
              Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = "Delete rule",
                tint = tokens.statusRed
              )
            }
          }
        }
      }
    },
    bottomBar = {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .background(colorScheme.background)
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp)
      ) {
        val canSave = selectedAction != null
        Button(
          onClick = {
            val action = selectedAction ?: return@Button
            val labels = selectedPackages.map { pkg ->
              installedApps.firstOrNull { it.packageName == pkg }?.label
                ?: recentPrefillAppLabel?.takeIf { pkg == recentPrefillPackage }
                ?: pkg
            }
            val normalizedFilters = normalizeBuilderFilters(filters)
            val validCategoryId = selectedCategoryId?.takeIf { id ->
              categories.any { cat ->
                cat.id == id && (
                  (action == NotificationActionType.INCOME && cat.kind == CategoryKind.INCOME) ||
                    (action != NotificationActionType.INCOME && cat.kind == CategoryKind.EXPENSE)
                  )
              }
            }
            val validAccountId = selectedAccountId?.takeIf { id -> accounts.any { it.id == id } }
            val rule = NotificationRule(
              id = initialRule?.id ?: UUID.randomUUID().toString(),
              enabled = initialRule?.enabled ?: true,
              packageName = selectedPackages.firstOrNull(),
              appLabel = labels.firstOrNull(),
              packageNames = selectedPackages,
              appLabels = labels,
              containsFilters = normalizedFilters.filterIsInstance<WatchtowerFilterItem.Contains>().map { it.text },
              excludesFilters = normalizedFilters.filterIsInstance<WatchtowerFilterItem.Excludes>().map { it.text },
              requireDollarAmount = normalizedFilters.any { it is WatchtowerFilterItem.HasDollarAmount },
              actionType = action,
              defaultAccountId = if (action == NotificationActionType.IGNORE) null else validAccountId,
              defaultCategoryId = if (action == NotificationActionType.IGNORE) null else validCategoryId,
              createdAtMillis = initialRule?.createdAtMillis ?: System.currentTimeMillis()
            )
            onSave(rule)
          },
          enabled = canSave,
          modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
            disabledContainerColor = colorScheme.surfaceVariant,
            disabledContentColor = tokens.textSecondary
          )
        ) {
          Text("Save rule", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      }
    }
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically
      ) {
        SentenceText("When I get a notification from", tokens.textPrimary)

        WavySlotText(
          text = appSlotText,
          accentColor = colorScheme.primary,
          leadingIcon = selectedSingleAppIcon,
          onClick = { showAppPicker = true }
        )

        SentenceText("that", tokens.textPrimary)

        if (filters.isEmpty()) {
          WavySlotText(
            text = "contains anything",
            accentColor = colorScheme.primary,
            onClick = {
              editingFilterIndex = null
              initialFilterDialogMode = 0
              showFilterPicker = true
            }
          )
        } else {
          filters.forEachIndexed { index, item ->
            if (index > 0) {
              SentenceText("and", tokens.textPrimary)
            }
            val onEditFilter = {
              editingFilterIndex = index
              showFilterPicker = true
            }
            when (item) {
              is WatchtowerFilterItem.Contains -> {
                WavySlotText(
                  text = "contains",
                  accentColor = colorScheme.primary,
                  onClick = onEditFilter
                )
                WavySlotText(
                  text = "\"${item.text}\"",
                  accentColor = colorScheme.primary,
                  onClick = onEditFilter
                )
              }
              is WatchtowerFilterItem.Excludes -> {
                WavySlotText(
                  text = "doesn't contain",
                  accentColor = colorScheme.primary,
                  onClick = onEditFilter
                )
                WavySlotText(
                  text = "\"${item.text}\"",
                  accentColor = colorScheme.primary,
                  onClick = onEditFilter
                )
              }
              WatchtowerFilterItem.HasDollarAmount -> {
                WavySlotText(
                  text = "has a dollar amount",
                  accentColor = colorScheme.primary,
                  onClick = onEditFilter
                )
              }
            }
          }

          Surface(
            modifier = Modifier
              .padding(bottom = 8.dp)
              .clip(tokens.chipShape)
              .clickable {
                editingFilterIndex = null
                initialFilterDialogMode = 0
                showFilterPicker = true
              }
              .testTag("builder_add_filter_slot"),
            shape = tokens.chipShape,
            color = colorScheme.primary.copy(alpha = 0.14f),
            border = tokens.chipBorder(selected = true)
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(16.dp)
              )
              Text(
                text = "and…",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary
              )
            }
          }
        }

        SentenceText("then", tokens.textPrimary)

        WavySlotText(
          text = actionSlotText,
          accentColor = colorScheme.primary,
          onClick = { showActionPicker = true }
        )
      }

      Spacer(modifier = Modifier.height(20.dp))

      val hasDollarFilter = filters.any { it is WatchtowerFilterItem.HasDollarAmount }
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Surface(
              modifier = Modifier
                .clip(tokens.chipShape)
                .testTag("builder_toggle_dollar_amount")
                .clickable {
                  filters = if (hasDollarFilter) {
                    filters.filterNot { it is WatchtowerFilterItem.HasDollarAmount }
                  } else {
                    normalizeBuilderFilters(filters + WatchtowerFilterItem.HasDollarAmount)
                  }
                },
              shape = tokens.chipShape,
              color = if (hasDollarFilter) colorScheme.primary.copy(alpha = 0.16f) else colorScheme.surfaceVariant.copy(alpha = 0.5f),
              border = tokens.chipBorder(selected = hasDollarFilter)
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
              ) {
                if (hasDollarFilter) {
                  Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                  )
                }
                Text(
                  text = "Has dollar amount",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (hasDollarFilter) FontWeight.Bold else FontWeight.Medium,
                  color = if (hasDollarFilter) colorScheme.primary else tokens.textPrimary
                )
              }
            }

            Surface(
              modifier = Modifier
                .clip(tokens.chipShape)
                .testTag("builder_add_contains_chip")
                .clickable {
                  inlineFilterMode = if (inlineFilterMode == 0) null else 0
                },
              shape = tokens.chipShape,
              color = if (inlineFilterMode == 0) colorScheme.primary.copy(alpha = 0.16f) else colorScheme.surfaceVariant.copy(alpha = 0.5f),
              border = tokens.chipBorder(selected = inlineFilterMode == 0)
            ) {
              Text(
                text = "+ Contains",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.primary
              )
            }

            Surface(
              modifier = Modifier
                .clip(tokens.chipShape)
                .testTag("builder_add_excludes_chip")
                .clickable {
                  inlineFilterMode = if (inlineFilterMode == 1) null else 1
                },
              shape = tokens.chipShape,
              color = if (inlineFilterMode == 1) tokens.statusAmber.copy(alpha = 0.16f) else colorScheme.surfaceVariant.copy(alpha = 0.5f),
              border = tokens.chipBorder(selected = inlineFilterMode == 1)
            ) {
              Text(
                text = "+ Exclude",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (inlineFilterMode == 1) tokens.statusAmber else colorScheme.primary
              )
            }

            Surface(
              modifier = Modifier
                .clip(CircleShape)
                .testTag("builder_match_order_help")
                .semantics { contentDescription = "Match condition order" }
                .clickable { showMatchOrderHelp = true },
              shape = CircleShape,
              color = colorScheme.surfaceVariant.copy(alpha = 0.5f),
              border = tokens.chipBorder(selected = false)
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(32.dp)
              ) {
                Text(
                  text = "?",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = tokens.textSecondary
                )
              }
            }
          }

          if (inlineFilterMode != null) {
            val activeInlineMode = inlineFilterMode ?: 0
            val parsedInline = remember(inlineFilterInput) {
              NotificationRule.splitFilterPhrase(inlineFilterInput)
            }
            Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedTextField(
                value = inlineFilterInput,
                onValueChange = { inlineFilterInput = it },
                modifier = Modifier
                  .weight(1f)
                  .testTag("builder_inline_filter_input"),
                placeholder = {
                  Text(
                    if (activeInlineMode == 0) "Match phrase"
                    else "Exclude phrase"
                  )
                },
                singleLine = true,
                shape = tokens.chipShape
              )
              OutlinedButton(
                enabled = parsedInline.isNotEmpty(),
                onClick = {
                  val additions = parsedInline.map { phrase ->
                    if (activeInlineMode == 0) WatchtowerFilterItem.Contains(phrase)
                    else WatchtowerFilterItem.Excludes(phrase)
                  }
                  filters = normalizeBuilderFilters(filters + additions)
                  inlineFilterInput = ""
                  inlineFilterMode = null
                },
                shape = tokens.chipShape,
                border = tokens.chipBorder(selected = parsedInline.isNotEmpty()),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                modifier = Modifier.testTag("builder_inline_filter_add")
              ) {
                Text(
                  text = "Add",
                  fontWeight = FontWeight.Bold,
                  color = if (parsedInline.isNotEmpty()) colorScheme.primary else tokens.textSecondary
                )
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

          val textFilters = filters.mapIndexedNotNull { idx, item ->
            when (item) {
              is WatchtowerFilterItem.Contains -> idx to item
              is WatchtowerFilterItem.Excludes -> idx to item
              WatchtowerFilterItem.HasDollarAmount -> null
            }
          }
          if (textFilters.isNotEmpty()) {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              textFilters.forEach { (idx, item) ->
                val isExclude = item is WatchtowerFilterItem.Excludes
                val chipText = when (item) {
                  is WatchtowerFilterItem.Contains -> "Contains \"${item.text}\" ×"
                  is WatchtowerFilterItem.Excludes -> "Exclude \"${item.text}\" ×"
                  WatchtowerFilterItem.HasDollarAmount -> ""
                }
                val chipColor = if (isExclude) tokens.statusAmber else colorScheme.primary
                Surface(
                  modifier = Modifier
                    .clip(tokens.chipShape)
                    .clickable {
                      filters = filters.toMutableList().apply { removeAt(idx) }
                    },
                  shape = tokens.chipShape,
                  color = chipColor.copy(alpha = 0.14f),
                  border = BorderStroke(1.dp, chipColor.copy(alpha = 0.45f))
                ) {
                  Text(
                    text = chipText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = chipColor
                  )
                }
              }
            }
          }
      }
    }
  }

  if (showMatchOrderHelp) {
    AlertDialog(
      onDismissRequest = { showMatchOrderHelp = false },
      containerColor = tokens.cardColor,
      modifier = Modifier.testTag("builder_match_order_help_dialog"),
      text = {
        Text(
          text = "Evaluated in order: app → dollar amount → contains → doesn't contain.",
          color = tokens.textPrimary
        )
      },
      confirmButton = {
        TextButton(onClick = { showMatchOrderHelp = false }) {
          Text("OK", color = colorScheme.primary, fontWeight = FontWeight.Bold)
        }
      }
    )
  }

  if (showAppPicker) {
    AppMultiSelectSheet(
      installedApps = installedApps,
      selectedPackages = selectedPackages,
      onDismiss = { showAppPicker = false },
      onConfirm = { pkgs ->
        selectedPackages = pkgs
        showAppPicker = false
      }
    )
  }

  if (showFilterPicker) {
    val existingItem = editingFilterIndex?.let { filters.getOrNull(it) }
    FilterEditorDialog(
      existingItem = existingItem,
      defaultMode = initialFilterDialogMode,
      onDismiss = { showFilterPicker = false },
      onSave = { newItems ->
        val updated = if (editingFilterIndex != null) {
          val idx = editingFilterIndex!!
          buildList {
            addAll(filters.subList(0, idx))
            addAll(newItems)
            if (idx + 1 < filters.size) {
              addAll(filters.subList(idx + 1, filters.size))
            }
          }
        } else {
          filters + newItems
        }
        filters = normalizeBuilderFilters(updated)
        showFilterPicker = false
      },
      onRemove = if (editingFilterIndex != null) {
        {
          filters = filters.toMutableList().apply { removeAt(editingFilterIndex!!) }
          showFilterPicker = false
        }
      } else null
    )
  }

  if (showActionPicker) {
    ActionPickerSheet(
      currentAction = selectedAction,
      currentAccountId = selectedAccountId,
      currentCategoryId = selectedCategoryId,
      accounts = accounts,
      categories = categories,
      onDismiss = { showActionPicker = false },
      onSelect = { action, accId, catId ->
        selectedAction = action
        selectedAccountId = accId
        selectedCategoryId = catId
        showActionPicker = false
      }
    )
  }

  if (showRecentPicker) {
    RecentNotificationsSheet(
      recentEntries = remember(recentItems) { recentItemsForPicker(recentItems) },
      parkedItems = parkedItems,
      stage1Enabled = stage1Enabled,
      onDismiss = { showRecentPicker = false },
      onCreateRule = { item ->
        showRecentPicker = false
        onSelectRecentForWizard(item)
      },
      onOneTimeAction = { item ->
        showRecentPicker = false
        onOneTimeActionFromRecent(item)
      },
      onParkNearMatch = onParkNearMatch,
      onDismissNearMatch = onDismissNearMatch,
    )
  }

  if (showDeleteConfirm && onDelete != null) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      containerColor = tokens.cardColor,
      title = { Text("Delete rule?", color = tokens.textPrimary) },
      text = { Text("This Watchtower rule will be permanently removed.", color = tokens.textSecondary) },
      confirmButton = {
        TextButton(onClick = {
          showDeleteConfirm = false
          onDelete()
        }) {
          Text("Delete", color = tokens.statusRed, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) {
          Text("Cancel", color = tokens.textSecondary)
        }
      }
    )
  }
}

@Composable
private fun SentenceText(text: String, color: Color) {
  Text(
    text = text,
    modifier = Modifier.padding(bottom = 8.dp),
    fontSize = 24.sp,
    lineHeight = 32.sp,
    fontWeight = FontWeight.Bold,
    color = color
  )
}

@Composable
private fun WavySlotText(
  text: String,
  accentColor: Color,
  leadingIcon: ImageBitmap? = null,
  onClick: () -> Unit
) {
  Row(
    modifier = Modifier
      .clickable { onClick() }
      .padding(bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    if (leadingIcon != null) {
      Image(
        bitmap = leadingIcon,
        contentDescription = null,
        modifier = Modifier
          .size(24.dp)
          .clip(RoundedCornerShape(6.dp))
      )
    }
    Text(
      text = text,
      fontSize = 24.sp,
      lineHeight = 32.sp,
      fontWeight = FontWeight.Bold,
      color = accentColor,
      modifier = Modifier.drawBehind {
        val path = Path()
        val amplitude = 2.5.dp.toPx()
        val wavelength = 18.dp.toPx()
        val midY = size.height + 4.dp.toPx()
        path.moveTo(0f, midY)
        var x = 0f
        while (x <= size.width) {
          val y = midY + amplitude * sin((x / wavelength) * 2f * Math.PI.toFloat())
          path.lineTo(x, y)
          x += 2f
        }
        drawPath(
          path = path,
          color = accentColor,
          style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppMultiSelectSheet(
  installedApps: List<AppInfo>,
  selectedPackages: List<String>,
  onDismiss: () -> Unit,
  onConfirm: (List<String>) -> Unit
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  var searchQuery by remember { mutableStateOf("") }
  var currentSelection by remember { mutableStateOf(selectedPackages.toSet()) }

  val filteredApps = remember(installedApps, searchQuery) {
    if (searchQuery.isBlank()) installedApps
    else installedApps.filter {
      it.label.contains(searchQuery, ignoreCase = true) ||
        it.packageName.contains(searchQuery, ignoreCase = true)
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = tokens.cardColor
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Select apps",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary
        )
        TextButton(onClick = { onConfirm(emptyList()) }) {
          Text("Any app", color = colorScheme.primary, fontWeight = FontWeight.Bold)
        }
      }

      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Search") },
        supportingText = { Text("Installed apps") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Filled.Close, contentDescription = "Clear")
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp)
      )

      Spacer(modifier = Modifier.height(10.dp))

      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 360.dp)
      ) {
        items(filteredApps, key = { it.packageName }) { app ->
          val checked = app.packageName in currentSelection
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                currentSelection = if (checked) currentSelection - app.packageName else currentSelection + app.packageName
              }
              .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            if (app.icon != null) {
              Image(
                bitmap = app.icon,
                contentDescription = null,
                modifier = Modifier
                  .size(32.dp)
                  .clip(RoundedCornerShape(8.dp))
              )
            } else {
              Spacer(modifier = Modifier.size(32.dp))
            }
            Text(
              text = app.label,
              modifier = Modifier.weight(1f),
              color = tokens.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
            Checkbox(
              checked = checked,
              onCheckedChange = { isChecked ->
                currentSelection = if (isChecked) currentSelection + app.packageName else currentSelection - app.packageName
              }
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      Button(
        onClick = { onConfirm(currentSelection.toList()) },
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = tokens.buttonShape,
        colors = ButtonDefaults.buttonColors(
          containerColor = colorScheme.primary,
          contentColor = colorScheme.onPrimary
        )
      ) {
        Text(
          text = if (currentSelection.isEmpty()) "Use any app" else "Apply (${currentSelection.size})",
          fontWeight = FontWeight.Bold
        )
      }
    }
  }
}

@Composable
private fun FilterEditorDialog(
  existingItem: WatchtowerFilterItem?,
  defaultMode: Int = 0,
  onDismiss: () -> Unit,
  onSave: (List<WatchtowerFilterItem>) -> Unit,
  onRemove: (() -> Unit)?
) {
  val tokens = CadenceTheme.tokens
  var mode by remember(existingItem, defaultMode) {
    mutableIntStateOf(
      when (existingItem) {
        is WatchtowerFilterItem.Contains -> 0
        is WatchtowerFilterItem.Excludes -> 1
        WatchtowerFilterItem.HasDollarAmount -> 2
        null -> defaultMode.coerceIn(0, 2)
      }
    )
  }
  var textValue by remember(existingItem) {
    mutableStateOf(
      when (existingItem) {
        is WatchtowerFilterItem.Contains -> existingItem.text
        is WatchtowerFilterItem.Excludes -> existingItem.text
        else -> ""
      }
    )
  }

  val colorScheme = MaterialTheme.colorScheme

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = tokens.cardColor,
    title = { Text(if (existingItem == null) "Add filter" else "Edit filter", color = tokens.textPrimary) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth().clickable { mode = 0 },
          verticalAlignment = Alignment.CenterVertically
        ) {
          RadioButton(selected = mode == 0, onClick = { mode = 0 })
          Text("Contains phrase", color = tokens.textPrimary)
        }
        Row(
          modifier = Modifier.fillMaxWidth().clickable { mode = 1 },
          verticalAlignment = Alignment.CenterVertically
        ) {
          RadioButton(selected = mode == 1, onClick = { mode = 1 })
          Text("Doesn't contain phrase", color = tokens.textPrimary)
        }
        Row(
          modifier = Modifier.fillMaxWidth().clickable { mode = 2 },
          verticalAlignment = Alignment.CenterVertically
        ) {
          RadioButton(selected = mode == 2, onClick = { mode = 2 })
          Text("Has a dollar amount", color = tokens.textPrimary)
        }

        if (mode == 0 || mode == 1) {
          OutlinedTextField(
            value = textValue,
            onValueChange = { textValue = it },
            placeholder = {
              Text(
                if (mode == 0) "Match phrase"
                else "Exclude phrase"
              )
            },
            supportingText = { Text("Comma-separated. Any one phrase can match.") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("filter_editor_text_input")
          )
        }
      }
    },
    confirmButton = {
      val parsedPhrases = remember(textValue) { NotificationRule.splitFilterPhrase(textValue) }
      val canSave = mode == 2 || parsedPhrases.isNotEmpty()
      TextButton(
        enabled = canSave,
        onClick = {
          val items = when (mode) {
            0 -> parsedPhrases.map { WatchtowerFilterItem.Contains(it) }
            1 -> parsedPhrases.map { WatchtowerFilterItem.Excludes(it) }
            else -> listOf(WatchtowerFilterItem.HasDollarAmount)
          }
          onSave(items)
        }
      ) {
        Text("Apply", color = colorScheme.primary, fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      Row {
        if (onRemove != null) {
          TextButton(onClick = onRemove) {
            Text("Remove", color = tokens.statusRed)
          }
        }
        TextButton(onClick = onDismiss) {
          Text("Cancel", color = tokens.textSecondary)
        }
      }
    }
  )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ActionPickerSheet(
  currentAction: NotificationActionType?,
  currentAccountId: String?,
  currentCategoryId: String?,
  accounts: List<Account>,
  categories: List<Category>,
  onDismiss: () -> Unit,
  onSelect: (NotificationActionType, String?, String?) -> Unit
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sheetHeight = (LocalConfiguration.current.screenHeightDp * 0.90f).dp
  var pendingAction by remember(currentAction) { mutableStateOf(currentAction) }
  var selectedAccountId by remember(currentAccountId, accounts) {
    mutableStateOf(currentAccountId ?: accounts.firstOrNull()?.id)
  }
  var selectedCategoryId by remember(currentCategoryId) { mutableStateOf(currentCategoryId) }
  val expenseCategories = remember(categories) { categories.filter { it.kind == CategoryKind.EXPENSE } }
  val incomeCategories = remember(categories) { categories.filter { it.kind == CategoryKind.INCOME } }
  val listScroll = rememberScrollState()

  fun selectAction(action: NotificationActionType) {
    pendingAction = action
    val allowed = when (action) {
      NotificationActionType.EXPENSE -> expenseCategories
      NotificationActionType.INCOME -> incomeCategories
      else -> emptyList()
    }
    if (selectedCategoryId != null && allowed.none { it.id == selectedCategoryId }) {
      selectedCategoryId = null
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = tokens.cardColor
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .height(sheetHeight)
        .testTag("watchtower_action_sheet")
    ) {
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .verticalScroll(listScroll)
          .padding(horizontal = 16.dp)
          .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Text(
          text = "Choose action",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary
        )

        if (accounts.isNotEmpty()) {
          Text(
            text = "Target account",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textSecondary
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            accounts.forEach { acc ->
              val accSelected = selectedAccountId == acc.id
              Surface(
                modifier = Modifier
                  .clip(tokens.chipShape)
                  .clickable { selectedAccountId = acc.id },
                shape = tokens.chipShape,
                color = if (accSelected) colorScheme.primary.copy(alpha = 0.16f) else colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = tokens.chipBorder(selected = accSelected)
              ) {
                Text(
                  text = acc.name,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = if (accSelected) FontWeight.Bold else FontWeight.Medium,
                  color = if (accSelected) colorScheme.primary else tokens.textPrimary
                )
              }
            }
          }
          HorizontalDivider(color = tokens.dividerColor)
        }

        ActionOptionRow(
          title = "Log as expense",
          subtitle = "Automatically record an expense transaction",
          selected = pendingAction == NotificationActionType.EXPENSE,
          onClick = { selectAction(NotificationActionType.EXPENSE) }
        )

        if (expenseCategories.isNotEmpty()) {
          Column(modifier = Modifier.padding(start = 16.dp)) {
            expenseCategories.forEach { cat ->
              ActionCategoryRow(
                name = cat.name,
                selected = selectedCategoryId == cat.id,
                onClick = {
                  val nextSelected = selectedCategoryId != cat.id
                  selectedCategoryId = if (nextSelected) cat.id else null
                  if (nextSelected) pendingAction = NotificationActionType.EXPENSE
                }
              )
            }
          }
        }

        HorizontalDivider(color = tokens.dividerColor)

        ActionOptionRow(
          title = "Log as income",
          subtitle = "Automatically record an income transaction",
          selected = pendingAction == NotificationActionType.INCOME,
          onClick = { selectAction(NotificationActionType.INCOME) }
        )

        if (incomeCategories.isNotEmpty()) {
          Column(modifier = Modifier.padding(start = 16.dp)) {
            incomeCategories.forEach { cat ->
              ActionCategoryRow(
                name = cat.name,
                selected = selectedCategoryId == cat.id,
                onClick = {
                  val nextSelected = selectedCategoryId != cat.id
                  selectedCategoryId = if (nextSelected) cat.id else null
                  if (nextSelected) pendingAction = NotificationActionType.INCOME
                }
              )
            }
          }
        }

        ActionOptionRow(
          title = "Send to inbox for review",
          subtitle = "Hold in Cadence inbox until you confirm",
          selected = pendingAction == NotificationActionType.INBOX,
          onClick = { selectAction(NotificationActionType.INBOX) }
        )

        ActionOptionRow(
          title = "Ignore",
          subtitle = "Match and dismiss without logging",
          selected = pendingAction == NotificationActionType.IGNORE,
          onClick = { selectAction(NotificationActionType.IGNORE) }
        )
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(tokens.cardColor)
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp)
      ) {
        HorizontalDivider(color = tokens.dividerColor)
        Spacer(modifier = Modifier.height(12.dp))
        Button(
          onClick = {
            val action = pendingAction ?: return@Button
            val validCategoryId = when (action) {
              NotificationActionType.EXPENSE ->
                selectedCategoryId?.takeIf { id -> expenseCategories.any { it.id == id } }
              NotificationActionType.INCOME ->
                selectedCategoryId?.takeIf { id -> incomeCategories.any { it.id == id } }
              else -> null
            }
            onSelect(
              action,
              if (action == NotificationActionType.IGNORE) null else selectedAccountId,
              validCategoryId
            )
          },
          enabled = pendingAction != null,
          modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("watchtower_action_save"),
          shape = tokens.buttonShape,
          colors = ButtonDefaults.buttonColors(
            containerColor = colorScheme.primary,
            contentColor = colorScheme.onPrimary,
            disabledContainerColor = colorScheme.surfaceVariant,
            disabledContentColor = tokens.textSecondary
          )
        ) {
          Text("Save", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
      }
    }
  }
}

@Composable
private fun ActionCategoryRow(
  name: String,
  selected: Boolean,
  onClick: () -> Unit
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween
  ) {
    Text(
      text = "Preset category: $name",
      style = MaterialTheme.typography.bodySmall,
      color = if (selected) colorScheme.primary else tokens.textSecondary
    )
    if (selected) {
      Icon(Icons.Filled.Check, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
    }
  }
}

@Composable
private fun ActionOptionRow(
  title: String,
  subtitle: String,
  selected: Boolean,
  onClick: () -> Unit
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onClick() },
    shape = tokens.chipShape,
    color = if (selected) colorScheme.primary.copy(alpha = 0.14f) else colorScheme.surfaceVariant.copy(alpha = 0.5f),
    border = tokens.chipBorder(selected = selected)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.SemiBold,
          color = tokens.textPrimary
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary
        )
      }
      if (selected) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = colorScheme.primary)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentNotificationsSheet(
  recentEntries: List<RecentNotificationItem>,
  parkedItems: List<CaughtNotification>,
  stage1Enabled: Boolean,
  onDismiss: () -> Unit,
  onCreateRule: (RecentNotificationItem) -> Unit,
  onOneTimeAction: (RecentNotificationItem) -> Unit,
  onParkNearMatch: (RecentNotificationItem) -> Unit,
  onDismissNearMatch: (String) -> Unit,
) {
  val tokens = CadenceTheme.tokens
  var pickerSearchQuery by remember { mutableStateOf("") }
  val filteredEntries = remember(recentEntries, pickerSearchQuery) {
    recentEntries.filter { recentItemMatchesQuery(it, pickerSearchQuery) }
  }
  val filteredTotal = remember(filteredEntries) { recentSearchAmountTotal(filteredEntries) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = tokens.cardColor
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = "Recent notifications",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = tokens.textPrimary
        )
        Text(
          text = "Last $WATCHTOWER_RECENT_PICKER_LIMIT across all apps · Create Rule or One-Time Action",
          style = MaterialTheme.typography.bodySmall,
          color = tokens.textSecondary
        )
      }

      OutlinedTextField(
        value = pickerSearchQuery,
        onValueChange = { pickerSearchQuery = it },
        modifier = Modifier
          .fillMaxWidth()
          .testTag("watchtower_wizard_history_search"),
        singleLine = true,
        placeholder = { Text("Search") },
        supportingText = { Text("App, title, body, amount") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
      )
      Text(
        text = if (pickerSearchQuery.isBlank()) {
          "${filteredEntries.size} saved"
        } else {
          "${filteredEntries.size} hits · $${String.format(Locale.US, "%.2f", filteredTotal)}"
        },
        style = MaterialTheme.typography.bodySmall,
        color = tokens.textSecondary,
      )

      if (recentEntries.isEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          Text(
            text = "No recent notifications captured yet",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary
          )
          Text(
            text = "Ensure Notification Access is enabled for Cadence. Active shade notifications and new alerts from all apps automatically appear here.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
            textAlign = TextAlign.Center
          )
        }
      } else if (filteredEntries.isEmpty()) {
        Text(
          text = "No matching notifications",
          style = MaterialTheme.typography.bodyMedium,
          color = tokens.textSecondary,
          modifier = Modifier.padding(vertical = 16.dp)
        )
      } else {
        val pickerRows = remember(filteredEntries) {
          if (WATCHTOWER_DEMO_SEPARATOR_EVERY_N > 0) demoRecentHistoryRowsEveryN(filteredEntries)
          else recentHistoryRows(filteredEntries)
        }
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 440.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          pickerRows.forEach { row ->
            when {
              row.month != null -> item(key = "picker_month_${row.month}") {
                WatchtowerMonthBanner(row.month)
              }
              row.day != null -> item(key = "picker_day_${row.day}") {
                WatchtowerDayBanner(row.day)
              }
              row.item != null -> item(key = row.item.id) {
                val item = row.item
                val alreadyParked = stage1Enabled && WatchtowerStage1Helper.isItemParked(item, parkedItems)
                val showNearMatch = WatchtowerStage1Helper.shouldOfferNearMatchPrompt(
                  item = item,
                  parkedItems = parkedItems,
                  enabled = stage1Enabled,
                )
                RecentNotificationCard(
                  item = item,
                  isAlreadyParked = alreadyParked,
                  showNearMatchPrompt = showNearMatch,
                  collapsible = true,
                  onCreateRule = { onCreateRule(item) },
                  onOneTimeAction = { onOneTimeAction(item) },
                  onParkNearMatch = { onParkNearMatch(item) },
                  onDismissNearMatch = { onDismissNearMatch(item.id) },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RecentNotificationCard(
  item: RecentNotificationItem,
  isAlreadyParked: Boolean,
  showNearMatchPrompt: Boolean,
  collapsible: Boolean = false,
  onCreateRule: () -> Unit,
  onOneTimeAction: () -> Unit,
  onParkNearMatch: () -> Unit,
  onDismissNearMatch: () -> Unit,
) {
  val tokens = CadenceTheme.tokens
  val colorScheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  val icon = remember(item.packageName) { loadAppIcon(context, item.packageName) }
  val timeText = remember(item.timestampMillis) {
    val formatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())
    Instant.ofEpochMilli(item.timestampMillis).atZone(ZoneId.systemDefault()).format(formatter)
  }

  var expanded by remember(item.id) { mutableStateOf(!collapsible) }
  val summary = listOf(item.title, item.body).filter { it.isNotBlank() }.joinToString(" — ")
  val hasAmountPill = item.parsedAmount != null && item.parsedAmount > 0.0
  val statusBg = when {
    item.ruleHandled -> lerp(tokens.cardColor, colorScheme.primary, 0.22f)
    isAlreadyParked -> tokens.statusAmberBg
    else -> null
  }
  val statusAccent = when {
    item.ruleHandled -> colorScheme.primary
    isAlreadyParked -> tokens.statusAmber
    else -> null
  }
  val rowFill = watchtowerPillRowFill(
    cardColor = tokens.cardColor,
    amountBg = tokens.statusGreenBg,
    hasAmountPill = hasAmountPill,
    statusBg = statusBg,
  )
  val rowAccent = watchtowerPillRowAccent(
    amountAccent = tokens.statusGreen,
    hasAmountPill = hasAmountPill,
    statusAccent = statusAccent,
  )

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .then(
        if (collapsible) {
          Modifier
            .clickable { expanded = !expanded }
            .testTag("watchtower_recent_row_${item.id}")
        } else {
          Modifier
        }
      ),
    shape = tokens.cardShape,
    color = rowFill,
    border = if (rowAccent != null) {
      BorderStroke(tokens.cardBorderWidth.coerceAtLeast(1.dp), rowAccent.copy(alpha = 0.42f))
    } else {
      tokens.cardBorder()
    }
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = if (expanded) 12.dp else 8.dp),
      verticalArrangement = Arrangement.spacedBy(if (expanded) 10.dp else 4.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        if (icon != null) {
          Image(
            bitmap = icon,
            contentDescription = null,
            modifier = Modifier
              .size(if (expanded) 34.dp else 24.dp)
              .clip(tokens.smallShape)
          )
        } else {
          Box(
            modifier = Modifier
              .size(if (expanded) 34.dp else 24.dp)
              .clip(CircleShape)
              .background(colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Filled.NotificationsActive,
              contentDescription = null,
              tint = tokens.textSecondary,
              modifier = Modifier.size(if (expanded) 18.dp else 14.dp)
            )
          }
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = item.appLabel.ifBlank { item.packageName },
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = tokens.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f)
            )
            Row(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              if (item.parsedAmount != null && item.parsedAmount > 0.0) {
                Surface(
                  shape = tokens.smallShape,
                  color = tokens.statusGreen.copy(alpha = 0.16f)
                ) {
                  Text(
                    text = String.format(Locale.US, "$%.2f", item.parsedAmount),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.statusGreen
                  )
                }
              }
              when {
                item.ruleHandled -> {
                  Surface(
                    shape = tokens.smallShape,
                    color = colorScheme.primary.copy(alpha = 0.16f)
                  ) {
                    Text(
                      text = "Rule handled",
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = colorScheme.primary
                    )
                  }
                }
                isAlreadyParked -> {
                  Surface(
                    shape = tokens.smallShape,
                    color = tokens.statusAmber.copy(alpha = 0.16f)
                  ) {
                    Text(
                      text = "Parked",
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = tokens.statusAmber
                    )
                  }
                }
              }
              if (collapsible) {
                Icon(
                  imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                  contentDescription = if (expanded) "Collapse" else "Expand",
                  tint = tokens.textSecondary,
                  modifier = Modifier.size(18.dp)
                )
              }
            }
          }
          if (summary.isNotBlank()) {
            Text(
              text = summary,
              style = MaterialTheme.typography.bodySmall,
              color = tokens.textSecondary,
              maxLines = if (expanded) 4 else 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          if (expanded) {
            Text(
              text = timeText,
              style = MaterialTheme.typography.labelSmall,
              color = tokens.textSecondary.copy(alpha = 0.7f)
            )
          }
        }
      }

      if (expanded && showNearMatchPrompt) {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = tokens.smallShape,
          color = tokens.statusAmberBg,
          border = BorderStroke(1.dp, tokens.statusAmber.copy(alpha = 0.45f))
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = "Possible finance alert · Park for later?",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = tokens.statusAmberOnBg,
              modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp)
            )
            Row(
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              TextButton(
                onClick = onParkNearMatch,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
              ) {
                Text(
                  text = "Park",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = tokens.statusAmber
                )
              }
              TextButton(
                onClick = onDismissNearMatch,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
              ) {
                Text(
                  text = "Remove",
                  style = MaterialTheme.typography.labelSmall,
                  color = tokens.textSecondary
                )
              }
            }
          }
        }
      }

      if (expanded) {
        HorizontalDivider(color = tokens.dividerColor, thickness = 0.5.dp)
        WatchtowerUnifiedHistoryActionsRow(
          onCreateRule = onCreateRule,
          onOneTimeAction = onOneTimeAction,
        )
      }
    }
  }
}
