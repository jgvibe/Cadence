package com.example.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceControlViewHost
import android.view.View
import android.view.ViewConfiguration
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.WantsBudgetStatus
import com.example.util.CurrencyFormatter
import com.example.widget.WidgetDashboardModel
import com.example.widget.WidgetLaunchAction
import com.example.widget.WidgetLaunchContract
import com.example.widget.WidgetSnapshotBuilder
import com.sameerasw.island.sdk.BriefCardPayload
import com.sameerasw.island.sdk.HostInfo
import com.sameerasw.island.sdk.IslandHostHandle
import com.sameerasw.island.sdk.IslandPayload
import com.sameerasw.island.sdk.IslandProviderService
import com.sameerasw.island.sdk.IslandSurfaceKey
import com.sameerasw.island.sdk.IslandTone
import com.sameerasw.island.sdk.SurfaceRequest
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal fun interface IslandBriefPublisher {
  fun publish(payload: IslandPayload, assets: Map<String, Bitmap>)
}

internal fun interface IslandOpenAppDispatcher {
  fun openApp(itemKey: String)
}

internal interface BriefSurfaceHost {
  fun setView(view: View, widthPx: Int, heightPx: Int)
  fun relayout(widthPx: Int, heightPx: Int)
  fun surfacePackage(): SurfaceControlViewHost.SurfacePackage?
  fun release()
}

@RequiresApi(Build.VERSION_CODES.R)
private class RealBriefSurfaceHost(
  private val delegate: SurfaceControlViewHost,
) : BriefSurfaceHost {
  override fun setView(view: View, widthPx: Int, heightPx: Int) {
    delegate.setView(view, widthPx, heightPx)
  }

  override fun relayout(widthPx: Int, heightPx: Int) {
    delegate.relayout(widthPx, heightPx)
  }

  override fun surfacePackage(): SurfaceControlViewHost.SurfacePackage? = delegate.surfacePackage

  override fun release() {
    delegate.release()
  }
}

object CadenceBriefPayloadBuilder {
  const val BRIEF_CARD_KEY = "cadence_brief"
  const val ICON_ID_DOLLAR_BADGE = "cadence_dollar_badge"
  const val DEFAULT_SUBTITLE_TODAY = "Today"
  const val EXPANDED_PAGE_HEIGHT_DP = 252

  private const val FALLBACK_DAYS_TEXT = "0d"

  fun isSupportedBriefSurfaceKey(itemKey: String): Boolean =
    itemKey == IslandSurfaceKey.brief(BRIEF_CARD_KEY) || itemKey == BRIEF_CARD_KEY

  fun buildPayload(
    data: BudgetData?,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
    iconId: String? = null,
    subtitle: String = DEFAULT_SUBTITLE_TODAY,
  ): IslandPayload {
    val card = runCatching {
      if (data == null || !data.settings.onboardingComplete || data.accounts.isEmpty()) {
        fallbackCard(iconId = iconId, subtitle = subtitle)
      } else {
        val snapshot = BudgetMathCalculator.buildBriefSnapshot(
          data = data,
          today = today,
          zoneId = zoneId,
        )
        val remainingCents = snapshot.wantsRemainingTodayCents
        val daysRemaining = snapshot.daysRemaining.coerceAtLeast(0)
        val tone = if (remainingCents < 0L || snapshot.wantsStatus == WantsBudgetStatus.RED) {
          IslandTone.ALERT
        } else {
          IslandTone.ACCENT
        }
        BriefCardPayload(
          key = BRIEF_CARD_KEY,
          title = CurrencyFormatter.formatCad(remainingCents),
          subtitle = subtitle,
          iconId = iconId,
          tone = tone,
          trailingText = "${daysRemaining}d",
          pageHeightDp = EXPANDED_PAGE_HEIGHT_DP,
          onTap = null,
        )
      }
    }.getOrElse {
      fallbackCard(iconId = iconId, subtitle = subtitle)
    }

    return IslandPayload(briefCards = listOf(card))
  }

  fun buildExpandedCardModel(
    data: BudgetData?,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): WidgetDashboardModel {
    val effectiveData = data ?: BudgetData(
      accounts = emptyList(),
      categories = emptyList(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = false,
        activeMonthKey = BudgetMathCalculator.currentMonthKey(today),
      ),
    )
    return WidgetSnapshotBuilder.build(
      data = effectiveData,
      today = today,
      zoneId = zoneId,
    )
  }

  private fun fallbackCard(
    iconId: String?,
    subtitle: String,
  ): BriefCardPayload = BriefCardPayload(
    key = BRIEF_CARD_KEY,
    title = CurrencyFormatter.formatCad(0L),
    subtitle = subtitle,
    iconId = iconId,
    tone = IslandTone.ACCENT,
    trailingText = FALLBACK_DAYS_TEXT,
    pageHeightDp = EXPANDED_PAGE_HEIGHT_DP,
    onTap = null,
  )
}

class CadenceIslandService : IslandProviderService() {

  private data class ActiveBriefSurface(
    val host: BriefSurfaceHost,
    val view: CadenceBriefExpandedCardView,
    val touchSlopPx: Float,
    var trackingTap: Boolean = false,
    var downX: Float = 0f,
    var downY: Float = 0f,
  )

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val publishLock = Any()
  private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
  private val activeSurfaces = mutableMapOf<String, ActiveBriefSurface>()
  private val lastOpenAppElapsedMs = AtomicLong(Long.MIN_VALUE)

  @Volatile
  private var activePublisher: IslandBriefPublisher? = null

  @Volatile
  private var activeOpenAppDispatcher: IslandOpenAppDispatcher? = null

  @Volatile
  private var activeHostInfo: HostInfo? = null

  @Volatile
  private var latestDashboardModel: WidgetDashboardModel? = null

  private var cachedBadgeSizePx: Int = 0
  private var cachedBadgeBitmap: Bitmap? = null
  private var dateReceiverRegistered: Boolean = false

  private val dateRolloverReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      val action = intent?.action ?: return
      if (action in DATE_ROLLOVER_ACTIONS) {
        scheduleRefresh()
      }
    }
  }

  override fun onHostAttached(host: IslandHostHandle, info: HostInfo) {
    attachPublisher(
      publisher = IslandBriefPublisher { payload, assets -> host.publish(payload, assets) },
      info = info,
      openAppDispatcher = IslandOpenAppDispatcher { itemKey -> host.openApp(itemKey) },
    )
  }

  override fun onHostInfoChanged(info: HostInfo) {
    synchronized(publishLock) {
      activeHostInfo = info
    }
    publishCurrentSnapshot()
  }

  override fun onHostDetached() {
    detachPublisher()
  }

  override fun onRequestSurface(
    itemKey: String,
    request: SurfaceRequest,
    deliver: (SurfaceControlViewHost.SurfacePackage?) -> Unit,
  ) {
    handleSurfaceRequest(itemKey = itemKey, request = request, deliver = deliver)
  }

  override fun onResizeSurface(itemKey: String, widthPx: Int, heightPx: Int) {
    handleSurfaceResize(itemKey = itemKey, widthPx = widthPx, heightPx = heightPx)
  }

  override fun onReleaseSurface(itemKey: String) {
    handleSurfaceRelease(itemKey = itemKey)
  }

  override fun onSurfaceTouch(itemKey: String, event: MotionEvent) {
    handleSurfaceTouch(itemKey = itemKey, event = event)
  }

  override fun onDestroy() {
    detachPublisher()
    serviceScope.cancel()
    synchronized(publishLock) {
      cachedBadgeBitmap = null
      cachedBadgeSizePx = 0
      latestDashboardModel = null
    }
    super.onDestroy()
  }

  @VisibleForTesting
  internal fun attachPublisher(
    publisher: IslandBriefPublisher,
    info: HostInfo,
    openAppDispatcher: IslandOpenAppDispatcher? = null,
  ) {
    synchronized(publishLock) {
      activePublisher = publisher
      activeOpenAppDispatcher = openAppDispatcher
      activeHostInfo = info
    }
    activeService.set(this)
    registerDateRolloverReceiver()
    publishCurrentSnapshot()
  }

  @VisibleForTesting
  internal fun detachPublisher() {
    activeService.compareAndSet(this, null)
    synchronized(publishLock) {
      activePublisher = null
      activeOpenAppDispatcher = null
      activeHostInfo = null
    }
    unregisterDateRolloverReceiver()
    releaseAllSurfaces()
  }

  @VisibleForTesting
  internal fun handleSurfaceRequest(
    itemKey: String,
    request: SurfaceRequest,
    deliver: (SurfaceControlViewHost.SurfacePackage?) -> Unit,
  ) {
    if (!CadenceBriefPayloadBuilder.isSupportedBriefSurfaceKey(itemKey)) {
      deliver(null)
      return
    }
    val customFactory = surfaceHostFactoryOverride
    if (customFactory == null && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
      deliver(null)
      return
    }

    val appContext = applicationContext ?: this
    val hostInfoSnapshot = activeHostInfo
    val model = latestDashboardModel ?: loadCurrentDashboardModel(appContext).also {
      latestDashboardModel = it
    }

    runOnMainThread {
      var createdHost: BriefSurfaceHost? = null
      try {
        activeSurfaces.remove(itemKey)?.let { previous ->
          runCatching { previous.host.release() }
        }

        val density = hostInfoSnapshot?.density?.takeIf { it > 0f }
          ?: appContext.resources.displayMetrics.density.takeIf { it > 0f }
          ?: 1f
        val widthPx = request.widthPx.takeIf { it > 0 }
          ?: hostInfoSnapshot?.expandedWidthPx?.takeIf { it > 0 }
          ?: (DEFAULT_SURFACE_WIDTH_DP * density).roundToInt().coerceAtLeast(1)
        val heightPx = request.heightPx.takeIf { it > 0 }
          ?: (CadenceBriefPayloadBuilder.EXPANDED_PAGE_HEIGHT_DP * density).roundToInt().coerceAtLeast(1)

        val surfaceHost = if (customFactory != null) {
          customFactory(appContext, request)
        } else {
          createPlatformSurfaceHost(appContext, request)
        }
        if (surfaceHost == null) {
          deliver(null)
          return@runOnMainThread
        }
        createdHost = surfaceHost

        val viewContext = resolveSurfaceContext(appContext, request.displayId)
        val cardView = CadenceBriefExpandedCardView(viewContext).apply {
          bind(
            model = model,
            hostInfo = hostInfoSnapshot,
            availableHeightPx = heightPx,
          )
          setOnBriefActionClickListener { target -> requestLaunchAction(itemKey, target) }
        }

        surfaceHost.setView(cardView, widthPx, heightPx)
        val touchSlopPx = ViewConfiguration.get(viewContext).scaledTouchSlop.toFloat()
        activeSurfaces[itemKey] = ActiveBriefSurface(
          host = surfaceHost,
          view = cardView,
          touchSlopPx = touchSlopPx,
        )
        deliver(surfaceHost.surfacePackage())
      } catch (_: Exception) {
        activeSurfaces.remove(itemKey)
        runCatching { createdHost?.release() }
        runCatching { deliver(null) }
      }
    }
  }

  @VisibleForTesting
  internal fun handleSurfaceResize(itemKey: String, widthPx: Int, heightPx: Int) {
    if (!CadenceBriefPayloadBuilder.isSupportedBriefSurfaceKey(itemKey)) return
    val clampedWidth = widthPx.coerceAtLeast(1)
    val clampedHeight = heightPx.coerceAtLeast(1)
    runOnMainThread {
      val entry = activeSurfaces[itemKey] ?: return@runOnMainThread
      runCatching { entry.view.applyAvailableHeight(clampedHeight) }
      runCatching { entry.host.relayout(clampedWidth, clampedHeight) }
    }
  }

  @VisibleForTesting
  internal fun handleSurfaceRelease(itemKey: String) {
    runOnMainThread {
      activeSurfaces.remove(itemKey)?.let { entry ->
        runCatching { entry.host.release() }
      }
    }
  }

  @VisibleForTesting
  internal fun handleSurfaceTouch(itemKey: String, event: MotionEvent) {
    if (!CadenceBriefPayloadBuilder.isSupportedBriefSurfaceKey(itemKey)) {
      event.recycle()
      return
    }
    val copied = MotionEvent.obtain(event)
    event.recycle()
    runOnMainThread {
      try {
        val surface = activeSurfaces[itemKey] ?: return@runOnMainThread
        surface.view.dispatchTouchEvent(copied)
        when (copied.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            surface.trackingTap = true
            surface.downX = copied.x
            surface.downY = copied.y
          }
          MotionEvent.ACTION_MOVE -> {
            if (surface.trackingTap && hypot(copied.x - surface.downX, copied.y - surface.downY) > surface.touchSlopPx) {
              surface.trackingTap = false
            }
          }
          MotionEvent.ACTION_UP -> {
            val isTap = surface.trackingTap &&
              hypot(copied.x - surface.downX, copied.y - surface.downY) <= surface.touchSlopPx
            surface.trackingTap = false
            if (isTap) {
              val target = surface.view.resolveTapTarget(copied.x, copied.y)
              requestLaunchAction(itemKey, target)
            }
          }
          MotionEvent.ACTION_CANCEL -> {
            surface.trackingTap = false
          }
        }
      } finally {
        copied.recycle()
      }
    }
  }

  internal fun scheduleRefresh() {
    val runner = asyncRunnerOverride
    if (runner != null) {
      runner { publishCurrentSnapshot() }
      return
    }
    serviceScope.launch {
      publishCurrentSnapshot()
    }
  }

  private fun publishCurrentSnapshot() {
    var updatedModel: WidgetDashboardModel? = null
    var hostInfoSnapshot: HostInfo? = null

    synchronized(publishLock) {
      val publisher = activePublisher ?: return
      val appContext = applicationContext ?: this
      val data = loadBudgetData(appContext)
      val today = todayProvider()
      val zoneId = zoneIdProvider()
      hostInfoSnapshot = activeHostInfo

      val badgeBitmap = resolveDollarBadgeBitmap(appContext, hostInfoSnapshot)
      val iconId = if (badgeBitmap != null) CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE else null
      val assets = if (badgeBitmap != null) {
        mapOf(CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE to badgeBitmap)
      } else {
        emptyMap()
      }
      val subtitle = runCatching {
        appContext.getString(R.string.island_brief_subtitle_today)
      }.getOrDefault(CadenceBriefPayloadBuilder.DEFAULT_SUBTITLE_TODAY)

      val payload = CadenceBriefPayloadBuilder.buildPayload(
        data = data,
        today = today,
        zoneId = zoneId,
        iconId = iconId,
        subtitle = subtitle,
      )
      updatedModel = CadenceBriefPayloadBuilder.buildExpandedCardModel(
        data = data,
        today = today,
        zoneId = zoneId,
      )
      latestDashboardModel = updatedModel

      runCatching {
        publisher.publish(payload, assets)
      }
    }

    val modelToBind = updatedModel ?: return
    runOnMainThread {
      if (activeSurfaces.isEmpty()) return@runOnMainThread
      activeSurfaces.values.forEach { surface ->
        runCatching { surface.view.bind(model = modelToBind, hostInfo = hostInfoSnapshot) }
      }
    }
  }

  private fun loadBudgetData(context: Context): BudgetData? = runCatching {
    LocalJsonRepository(
      storageDir = context.filesDir,
      onDataChanged = null,
    ).loadSync()
  }.getOrNull()

  private fun loadCurrentDashboardModel(context: Context): WidgetDashboardModel =
    CadenceBriefPayloadBuilder.buildExpandedCardModel(
      data = loadBudgetData(context),
      today = todayProvider(),
      zoneId = zoneIdProvider(),
    )

  private fun resolveSurfaceContext(appContext: Context, displayId: Int): Context {
    val display = resolveDisplay(appContext, displayId) ?: return appContext
    return runCatching { appContext.createDisplayContext(display) }.getOrElse { appContext }
  }

  private fun resolveDisplay(context: Context, displayId: Int): Display? {
    val displayManager = context.getSystemService(DisplayManager::class.java) ?: return null
    return displayManager.getDisplay(displayId)
      ?: displayManager.getDisplay(Display.DEFAULT_DISPLAY)
  }

  @Suppress("DEPRECATION")
  @RequiresApi(Build.VERSION_CODES.R)
  private fun createPlatformSurfaceHost(
    appContext: Context,
    request: SurfaceRequest,
  ): BriefSurfaceHost? {
    val display = resolveDisplay(appContext, request.displayId) ?: return null
    val displayContext = runCatching { appContext.createDisplayContext(display) }.getOrElse { appContext }
    return RealBriefSurfaceHost(SurfaceControlViewHost(displayContext, display, request.hostToken))
  }

  private fun requestLaunchAction(itemKey: String, target: BriefCardTapTarget) {
    val now = SystemClock.elapsedRealtime()
    val previous = lastOpenAppElapsedMs.get()
    if (previous != Long.MIN_VALUE && now - previous in 0 until OPEN_APP_DEBOUNCE_MS) return
    if (!lastOpenAppElapsedMs.compareAndSet(previous, now)) return

    if (target.action != WidgetLaunchAction.OpenHome) {
      val appContext = applicationContext ?: this
      val override = launchActionDispatcherOverride
      if (override != null) {
        runCatching { override(appContext, target) }
      } else {
        runCatching {
          appContext.startActivity(
            WidgetLaunchContract.createLaunchIntent(
              context = appContext,
              action = target.action,
              rowIndex = target.rowIndex,
            ),
          )
        }
      }
    }

    runCatching {
      activeOpenAppDispatcher?.openApp(itemKey)
    }
  }

  private fun releaseAllSurfaces() {
    runOnMainThread {
      val snapshot = activeSurfaces.values.toList()
      activeSurfaces.clear()
      snapshot.forEach { entry ->
        runCatching { entry.host.release() }
      }
    }
  }

  private fun runOnMainThread(block: () -> Unit) {
    val override = mainThreadRunnerOverride
    if (override != null) {
      override(block)
      return
    }
    if (Looper.myLooper() == Looper.getMainLooper()) {
      block()
    } else {
      mainHandler.post(block)
    }
  }

  private fun resolveDollarBadgeBitmap(
    context: Context,
    info: HostInfo?,
  ): Bitmap? = runCatching {
    val density = info?.density?.takeIf { it > 0f }
      ?: context.resources.displayMetrics.density.takeIf { it > 0f }
      ?: 1f
    val sizePx = (BADGE_ICON_DP * density).roundToInt().coerceIn(MIN_BADGE_PX, MAX_BADGE_PX)

    val existing = cachedBadgeBitmap
    if (existing != null && !existing.isRecycled && cachedBadgeSizePx == sizePx) {
      return@runCatching existing
    }

    val drawable = ContextCompat.getDrawable(context, R.drawable.ic_cadence_brief_dollar)
      ?.mutate()
      ?: return@runCatching null

    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, sizePx, sizePx)
    drawable.draw(canvas)

    cachedBadgeBitmap = bitmap
    cachedBadgeSizePx = sizePx
    bitmap
  }.getOrNull()

  private fun registerDateRolloverReceiver() {
    synchronized(publishLock) {
      if (dateReceiverRegistered) return
      val filter = IntentFilter().apply {
        DATE_ROLLOVER_ACTIONS.forEach { addAction(it) }
      }
      runCatching {
        ContextCompat.registerReceiver(
          this,
          dateRolloverReceiver,
          filter,
          ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        dateReceiverRegistered = true
      }
    }
  }

  private fun unregisterDateRolloverReceiver() {
    synchronized(publishLock) {
      if (!dateReceiverRegistered) return
      runCatching { unregisterReceiver(dateRolloverReceiver) }
      dateReceiverRegistered = false
    }
  }

  companion object {
    private const val BADGE_ICON_DP = 24f
    private const val MIN_BADGE_PX = 24
    private const val MAX_BADGE_PX = 144
    private const val DEFAULT_SURFACE_WIDTH_DP = 320f
    private const val OPEN_APP_DEBOUNCE_MS = 350L

    private val DATE_ROLLOVER_ACTIONS = setOf(
      Intent.ACTION_DATE_CHANGED,
      Intent.ACTION_TIME_CHANGED,
      Intent.ACTION_TIMEZONE_CHANGED,
    )

    private val activeService = AtomicReference<CadenceIslandService?>(null)

    @VisibleForTesting
    @Volatile
    internal var asyncRunnerOverride: (((() -> Unit) -> Unit))? = null

    @VisibleForTesting
    @Volatile
    internal var mainThreadRunnerOverride: (((() -> Unit) -> Unit))? = null

    @VisibleForTesting
    @Volatile
    internal var surfaceHostFactoryOverride: ((Context, SurfaceRequest) -> BriefSurfaceHost?)? = null

    @VisibleForTesting
    @Volatile
    internal var launchActionDispatcherOverride: ((Context, BriefCardTapTarget) -> Unit)? = null

    @VisibleForTesting
    @Volatile
    internal var todayProvider: () -> LocalDate = { LocalDate.now() }

    @VisibleForTesting
    @Volatile
    internal var zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }

    fun notifyBudgetDataChanged() {
      activeService.get()?.scheduleRefresh()
    }
  }
}

