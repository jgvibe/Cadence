package com.example.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.SwipeToDismissValue
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.rememberAmbientModeManager
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.CompactButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwipeToDismissBox
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.example.wear.data.PendingWatchEntry
import com.example.wear.data.WatchAccentPreset
import com.example.wear.data.WatchCurrencyFormatter
import com.example.wear.data.WatchEntryBucket
import com.example.wear.data.WatchEntryDirection
import com.example.wear.data.WatchThemeMode
import com.example.wear.data.WatchThemeSpec
import com.example.wear.sync.WearSyncClient
import com.example.wear.sync.WearUiState
import com.example.wear.ui.PermissionGateScreen
import com.example.wear.ui.QuickLogScreen
import com.example.wear.ui.QuickLogSubmission
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class WearRoute {
  HOME,
  QUICK_LOG,
  PERMISSION_RECHECK,
}

internal data class WearAccentColors(
  val primary: Color,
  val onPrimary: Color,
  val primaryContainer: Color,
  val onPrimaryContainer: Color,
)

internal fun resolveWearAccent(
  themeSpec: WatchThemeSpec,
  isDark: Boolean,
): WearAccentColors {
  if (
    themeSpec.accentPreset == WatchAccentPreset.DYNAMIC_WALLPAPER &&
    themeSpec.dynamicPrimaryArgb != null &&
    themeSpec.dynamicOnPrimaryArgb != null &&
    themeSpec.dynamicContainerArgb != null &&
    themeSpec.dynamicOnContainerArgb != null
  ) {
    return WearAccentColors(
      primary = Color(themeSpec.dynamicPrimaryArgb),
      onPrimary = Color(themeSpec.dynamicOnPrimaryArgb),
      primaryContainer = Color(themeSpec.dynamicContainerArgb),
      onPrimaryContainer = Color(themeSpec.dynamicOnContainerArgb),
    )
  }

  return when (themeSpec.accentPreset) {
    WatchAccentPreset.EMERALD, WatchAccentPreset.DYNAMIC_WALLPAPER -> if (isDark) {
      WearAccentColors(Color(0xFF34D399), Color(0xFF04261B), Color(0xFF0D3327), Color(0xFFA7F3D0))
    } else {
      WearAccentColors(Color(0xFF059669), Color(0xFFFFFFFF), Color(0xFFD1FAE5), Color(0xFF064E3B))
    }
    WatchAccentPreset.CRIMSON -> if (isDark) {
      WearAccentColors(Color(0xFFFF003C), Color(0xFFFFFFFF), Color(0xFF3A0A17), Color(0xFFFFD1DC))
    } else {
      WearAccentColors(Color(0xFFD90436), Color(0xFFFFFFFF), Color(0xFFFFE4EA), Color(0xFF7F001E))
    }
    WatchAccentPreset.CYAN -> if (isDark) {
      WearAccentColors(Color(0xFF00D4FF), Color(0xFF002430), Color(0xFF063240), Color(0xFFB8F2FF))
    } else {
      WearAccentColors(Color(0xFF0284C7), Color(0xFFFFFFFF), Color(0xFFE0F2FE), Color(0xFF0C4A6E))
    }
    WatchAccentPreset.VIOLET -> if (isDark) {
      WearAccentColors(Color(0xFFA855F7), Color(0xFFFFFFFF), Color(0xFF2D124D), Color(0xFFE9D5FF))
    } else {
      WearAccentColors(Color(0xFF7C3AED), Color(0xFFFFFFFF), Color(0xFFEDE9FE), Color(0xFF4C1D95))
    }
    WatchAccentPreset.AMBER -> if (isDark) {
      WearAccentColors(Color(0xFFF59E0B), Color(0xFF261600), Color(0xFF3D2503), Color(0xFFFDE68A))
    } else {
      WearAccentColors(Color(0xFFD97706), Color(0xFFFFFFFF), Color(0xFFFEF3C7), Color(0xFF78350F))
    }
    WatchAccentPreset.COBALT -> if (isDark) {
      WearAccentColors(Color(0xFF3B82F6), Color(0xFFFFFFFF), Color(0xFF0F274F), Color(0xFFBFDBFE))
    } else {
      WearAccentColors(Color(0xFF1D4ED8), Color(0xFFFFFFFF), Color(0xFFDBEAFE), Color(0xFF1E3A8A))
    }
    WatchAccentPreset.MAGENTA -> if (isDark) {
      WearAccentColors(Color(0xFFE879F9), Color(0xFF3B0764), Color(0xFF4A044E), Color(0xFFF5D0FE))
    } else {
      WearAccentColors(Color(0xFFC026D3), Color(0xFFFFFFFF), Color(0xFFFAE8FF), Color(0xFF86198F))
    }
    WatchAccentPreset.LIME -> if (isDark) {
      WearAccentColors(Color(0xFFA3E635), Color(0xFF1A2E05), Color(0xFF243B0B), Color(0xFFD9F99D))
    } else {
      WearAccentColors(Color(0xFF4D7C0F), Color(0xFFFFFFFF), Color(0xFFECFCCB), Color(0xFF365314))
    }
  }
}

private fun buildWearColorScheme(
  themeSpec: WatchThemeSpec,
  isSystemDark: Boolean,
): ColorScheme {
  val isDark = when (themeSpec.themeMode) {
    WatchThemeMode.OLED_BLACK, WatchThemeMode.SOFT_DARK -> true
    WatchThemeMode.LIGHT -> false
    WatchThemeMode.SYSTEM -> isSystemDark
  }
  val accent = resolveWearAccent(themeSpec = themeSpec, isDark = isDark)

  if (!isDark) {
    return ColorScheme(
      primary = accent.primary,
      onPrimary = accent.onPrimary,
      primaryContainer = accent.primaryContainer,
      onPrimaryContainer = accent.onPrimaryContainer,
      secondary = Color(0xFF15803D),
      onSecondary = Color(0xFFFFFFFF),
      secondaryContainer = Color(0xFFE2E8F0),
      onSecondaryContainer = Color(0xFF11161C),
      background = Color(0xFFF7F8FA),
      onBackground = Color(0xFF11161C),
      surfaceContainer = Color(0xFFEEF1F4),
      onSurface = Color(0xFF11161C),
      onSurfaceVariant = Color(0xFF4B5563),
      error = Color(0xFFB91C1C),
      onError = Color(0xFFFFFFFF),
      errorContainer = Color(0xFFFEE2E2),
      onErrorContainer = Color(0xFF7F1D1D),
    )
  }

  val isSoftDark = themeSpec.themeMode == WatchThemeMode.SOFT_DARK
  return ColorScheme(
    primary = accent.primary,
    onPrimary = accent.onPrimary,
    primaryContainer = accent.primaryContainer,
    onPrimaryContainer = accent.onPrimaryContainer,
    secondary = Color(0xFF22C55E),
    onSecondary = Color(0xFF052E16),
    secondaryContainer = if (isSoftDark) Color(0xFF22272E) else Color(0xFF1F2937),
    onSecondaryContainer = Color(0xFFE5E7EB),
    background = if (isSoftDark) Color(0xFF121417) else Color(0xFF000000),
    onBackground = Color(0xFFF3F5F7),
    surfaceContainer = if (isSoftDark) Color(0xFF1B1F24) else Color(0xFF141414),
    onSurface = Color(0xFFF3F5F7),
    onSurfaceVariant = Color(0xFFA0AAB4),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF),
    errorContainer = if (isSoftDark) Color(0xFF381012) else Color(0xFF3B1219),
    onErrorContainer = if (isSoftDark) Color(0xFFFCA5A5) else Color(0xFFFECACA),
  )
}

/**
 * Cadence v4.0 Wear OS activity hosting the one-shot first-open [PermissionGateScreen], the
 * Safe to Spend Home screen (with pending-queue count badge and one-tap pre-drain Undo), and
 * [QuickLogScreen] via Wear Compose Material 3 [AppScaffold] and [SwipeToDismissBox].
 */
class MainActivity : ComponentActivity() {

  private val syncClient by lazy { WearSyncClient.getInstance(applicationContext) }
  private val notificationGrantedState = mutableStateOf(true)
  private val homeResetSignal = mutableIntStateOf(0)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    refreshNotificationPermissionState()

    setContent {
      val ambientModeManager = rememberAmbientModeManager()
      CompositionLocalProvider(LocalAmbientModeManager provides ambientModeManager) {
        val state by syncClient.uiState.collectAsStateWithLifecycle()
        val hasNotifPermission by notificationGrantedState
        val resetSignal by homeResetSignal

        CadenceWearTheme(themeSpec = state.theme) {
          CadenceWearApp(
            state = state,
            homeResetSignal = resetSignal,
            hasNotificationPermission = hasNotifPermission,
            onRefreshPermission = ::refreshNotificationPermissionState,
            onCompletePermissionGate = syncClient::markPermissionGateCompleted,
            onOpenNotificationSettings = ::openAppNotificationSettings,
            onUndoLatestEntry = syncClient::undoLatestEntry,
            onSubmitQuickEntry = { submission ->
              syncClient.enqueueEntry(
                direction = submission.direction,
                bucket = submission.bucket,
                amountCents = submission.amountCents,
                label = submission.label,
                favoriteId = submission.favoriteId,
              )
            },
          )
        }
      }
    }
  }

  override fun onStart() {
    super.onStart()
    homeResetSignal.intValue += 1
    syncClient.onForegroundStart()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    homeResetSignal.intValue += 1
  }

  override fun onResume() {
    super.onResume()
    refreshNotificationPermissionState()
    syncClient.onForegroundResume()
  }

  override fun onStop() {
    syncClient.onForegroundStop()
    super.onStop()
  }

  private fun refreshNotificationPermissionState(): Boolean {
    val granted = isNotificationPermissionGranted(this)
    notificationGrantedState.value = granted
    if (granted) {
      syncClient.markPermissionGateCompleted()
    }
    return granted
  }

  private fun openAppNotificationSettings() {
    runCatching {
      val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
      }
      startActivity(intent)
    }
  }

  companion object {
    fun isNotificationPermissionGranted(context: Context): Boolean =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
          context,
          Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
      } else {
        true
      }
  }
}

@Composable
private fun CadenceWearTheme(
  themeSpec: WatchThemeSpec = WatchThemeSpec(),
  content: @Composable () -> Unit,
) {
  val isSystemDark = isSystemInDarkTheme()
  MaterialTheme(
    colorScheme = buildWearColorScheme(themeSpec = themeSpec, isSystemDark = isSystemDark),
    content = content,
  )
}

@Composable
private fun CadenceWearApp(
  state: WearUiState,
  homeResetSignal: Int,
  hasNotificationPermission: Boolean,
  onRefreshPermission: () -> Boolean,
  onCompletePermissionGate: () -> Unit,
  onOpenNotificationSettings: () -> Unit,
  onUndoLatestEntry: () -> Unit,
  onSubmitQuickEntry: (QuickLogSubmission) -> Unit,
) {
  val context = LocalContext.current
  var route by remember { mutableStateOf(WearRoute.HOME) }
  val saveableStateHolder = rememberSaveableStateHolder()
  val swipeState = rememberSwipeToDismissBoxState()

  LaunchedEffect(homeResetSignal) {
    route = WearRoute.HOME
    swipeState.snapTo(SwipeToDismissValue.Default)
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { _ ->
    onRefreshPermission()
    onCompletePermissionGate()
    route = WearRoute.HOME
  }

  val showFirstOpenPermissionGate =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      !hasNotificationPermission &&
      !state.permissionGateCompleted

  LaunchedEffect(swipeState.currentValue) {
    if (swipeState.currentValue == SwipeToDismissValue.Dismissed) {
      swipeState.snapTo(SwipeToDismissValue.Default)
      route = WearRoute.HOME
    }
  }

  BackHandler(enabled = !showFirstOpenPermissionGate && route != WearRoute.HOME) {
    route = WearRoute.HOME
  }

  val cs = MaterialTheme.colorScheme
  AppScaffold(
    modifier = Modifier.background(cs.background),
  ) {
    if (showFirstOpenPermissionGate) {
      PermissionGateScreen(
        isManualRecheck = false,
        onAllowClick = {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          } else {
            onCompletePermissionGate()
          }
        },
        onOpenSystemSettingsClick = onOpenNotificationSettings,
        onRecheckClick = {
          if (MainActivity.isNotificationPermissionGranted(context)) {
            onRefreshPermission()
          }
        },
        onSkipOrBackClick = {
          onCompletePermissionGate()
        },
      )
    } else {
      val isHome = route == WearRoute.HOME
      SwipeToDismissBox(
        state = swipeState,
        userSwipeEnabled = !isHome,
        backgroundKey = if (!isHome) "HomeKey" else "RootBg",
        contentKey = if (isHome) "HomeKey" else route.name,
      ) { isBackground ->
        if (isBackground || isHome) {
          saveableStateHolder.SaveableStateProvider(key = "HomeKey") {
            SafeToSpendHomeScreen(
              state = state,
              homeResetSignal = homeResetSignal,
              showAlertsRecheckChip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasNotificationPermission,
              onOpenQuickLog = { route = WearRoute.QUICK_LOG },
              onUndoLatest = onUndoLatestEntry,
              onRecheckAlerts = {
                if (!onRefreshPermission()) {
                  route = WearRoute.PERMISSION_RECHECK
                }
              },
            )
          }
        } else {
          when (route) {
            WearRoute.QUICK_LOG -> QuickLogScreen(
              favorites = state.favorites,
              onSubmitEntry = { submission ->
                onSubmitQuickEntry(submission)
                route = WearRoute.HOME
              },
            )

            WearRoute.PERMISSION_RECHECK -> PermissionGateScreen(
              isManualRecheck = true,
              onAllowClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                  permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                  route = WearRoute.HOME
                }
              },
              onOpenSystemSettingsClick = onOpenNotificationSettings,
              onRecheckClick = {
                if (onRefreshPermission()) {
                  route = WearRoute.HOME
                }
              },
              onSkipOrBackClick = { route = WearRoute.HOME },
            )

            WearRoute.HOME -> Unit
          }
        }
      }
    }
  }
}

@Composable
private fun SafeToSpendHomeScreen(
  state: WearUiState,
  homeResetSignal: Int = 0,
  showAlertsRecheckChip: Boolean,
  onOpenQuickLog: () -> Unit,
  onUndoLatest: () -> Unit,
  onRecheckAlerts: () -> Unit,
) {
  val columnState = rememberTransformingLazyColumnState()
  LaunchedEffect(homeResetSignal) {
    columnState.scrollToItem(0)
  }
  val transformationSpec = rememberTransformationSpec()
  val scrollCaptureInProgress = LocalScrollCaptureInProgress.current
  val isRound = LocalConfiguration.current.isScreenRound
  val layoutDirection = LocalLayoutDirection.current
  val cs = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  ScreenScaffold(
    scrollState = columnState,
    scrollIndicator = {
      if (!scrollCaptureInProgress) {
        ScrollIndicator(
          state = columnState,
          modifier = Modifier.align(Alignment.CenterEnd),
        )
      }
    },
  ) { contentPadding ->
    val safeHorizontal = if (isRound) 14.dp else 8.dp
    val safePadding = PaddingValues(
      start = contentPadding.calculateStartPadding(layoutDirection) + safeHorizontal,
      end = contentPadding.calculateEndPadding(layoutDirection) + safeHorizontal,
      top = contentPadding.calculateTopPadding() + if (isRound) 12.dp else 4.dp,
      bottom = contentPadding.calculateBottomPadding() + if (isRound) 24.dp else 12.dp,
    )

    TransformingLazyColumn(
      state = columnState,
      contentPadding = safePadding,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (state.pendingCount > 0) {
        item(key = "home_pending_badge") {
          PendingQueueBadge(
            pendingCount = state.pendingCount,
            isDraining = state.isDraining,
            modifier = Modifier.transformedHeight(this, transformationSpec),
          )
        }
      }

      item(key = "home_hero") {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, transformationSpec),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = stringResource(R.string.wear_safe_to_spend_title),
            style = typography.labelSmall,
            color = Color(0xFF22C55E),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          if (state.formattedAmount != null) {
            Text(
              text = state.formattedAmount,
              style = typography.numeralMedium,
              fontWeight = FontWeight.Bold,
              color = cs.onBackground,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          } else {
            Text(
              text = stringResource(R.string.wear_waiting_for_phone),
              style = typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = cs.onSurfaceVariant,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      val undoEntry = state.latestUndoableEntry
      if (undoEntry != null) {
        item(key = "home_undo_${undoEntry.clientEntryId}") {
          val signedAmount = WatchCurrencyFormatter.formatSigned(
            undoEntry.direction,
            undoEntry.amountCents,
          )
          FilledTonalButton(
            onClick = onUndoLatest,
            colors = ButtonDefaults.buttonColors(
              containerColor = cs.errorContainer,
              contentColor = cs.onErrorContainer,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
              .transformedHeight(this, transformationSpec),
            transformation = SurfaceTransformation(transformationSpec),
            label = {
              Text(
                text = stringResource(R.string.wear_undo_title, signedAmount),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            secondaryLabel = {
              Text(
                text = stringResource(R.string.wear_undo_subtitle, undoEntry.label),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
          )
        }
      }

      if (!state.syncBannerMessage.isNullOrBlank()) {
        item(key = "home_sync_banner") {
          Text(
            text = state.syncBannerMessage,
            style = typography.labelSmall,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .fillMaxWidth()
              .transformedHeight(this, transformationSpec),
          )
        }
      }

      item(key = "home_quick_log_cta") {
        Button(
          onClick = onOpenQuickLog,
          colors = ButtonDefaults.buttonColors(
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
            .transformedHeight(this, transformationSpec),
          transformation = SurfaceTransformation(transformationSpec),
          label = {
            Text(
              text = stringResource(R.string.wear_quick_log_cta),
              style = typography.labelLarge,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth(),
            )
          },
        )
      }

      val syncedText = state.syncedAtMillis?.let(::formatSyncedTime)
      if (syncedText != null) {
        item(key = "home_synced_status") {
          Text(
            text = stringResource(R.string.wear_synced_format, syncedText),
            style = typography.labelSmall,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .fillMaxWidth()
              .transformedHeight(this, transformationSpec),
          )
        }
      }

      if (showAlertsRecheckChip) {
        item(key = "home_alerts_recheck") {
          CompactButton(
            onClick = onRecheckAlerts,
            colors = ButtonDefaults.filledTonalButtonColors(),
            modifier = Modifier
              .minimumVerticalContentPadding(CompactButtonDefaults.minimumVerticalListContentPadding)
              .transformedHeight(this, transformationSpec),
            transformation = SurfaceTransformation(transformationSpec),
            label = {
              Text(
                text = stringResource(R.string.wear_alerts_recheck),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
          )
        }
      }
    }
  }
}

@Composable
private fun PendingQueueBadge(
  pendingCount: Int,
  isDraining: Boolean,
  modifier: Modifier = Modifier,
) {
  val cs = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val text = if (isDraining) {
    stringResource(R.string.wear_queue_badge_syncing, pendingCount)
  } else {
    stringResource(R.string.wear_queue_badge_queued, pendingCount)
  }
  Text(
    text = text,
    style = typography.labelSmall,
    fontWeight = FontWeight.SemiBold,
    color = cs.onPrimaryContainer,
    textAlign = TextAlign.Center,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier
      .clip(CircleShape)
      .background(cs.primaryContainer)
      .padding(horizontal = 10.dp, vertical = 3.dp),
  )
}

private val syncedTimeFormatter: DateTimeFormatter =
  DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

private fun formatSyncedTime(epochMillis: Long): String =
  Instant.ofEpochMilli(epochMillis)
    .atZone(ZoneId.systemDefault())
    .format(syncedTimeFormatter)

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun CadenceWearHomePreviewQueuedWithUndo() {
  CadenceWearTheme {
    AppScaffold {
      SafeToSpendHomeScreen(
        state = WearUiState(
          formattedAmount = "$24.35",
          amountCents = 2_435L,
          syncedAtMillis = 1_776_780_000_000L,
          pendingCount = 2,
          latestUndoableEntry = PendingWatchEntry(
            clientEntryId = "w_preview_1",
            direction = WatchEntryDirection.EXPENSE,
            bucket = WatchEntryBucket.WANTS,
            amountCents = 550L,
            label = "Coffee",
            createdAtMillis = 1_776_780_005_000L,
          ),
        ),
        showAlertsRecheckChip = false,
        onOpenQuickLog = {},
        onUndoLatest = {},
        onRecheckAlerts = {},
      )
    }
  }
}

@WearPreviewDevices
@Composable
private fun CadenceWearHomePreviewWaiting() {
  CadenceWearTheme {
    AppScaffold {
      SafeToSpendHomeScreen(
        state = WearUiState(),
        showAlertsRecheckChip = true,
        onOpenQuickLog = {},
        onUndoLatest = {},
        onRecheckAlerts = {},
      )
    }
  }
}
