package com.example.island

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.LocalJsonRepository
import com.example.domain.BudgetMathCalculator
import com.example.model.BudgetData
import com.example.model.WantsBudgetStatus
import com.example.util.CurrencyFormatter
import com.sameerasw.island.sdk.BriefCardPayload
import com.sameerasw.island.sdk.HostInfo
import com.sameerasw.island.sdk.IslandAction
import com.sameerasw.island.sdk.IslandActionType
import com.sameerasw.island.sdk.IslandHostHandle
import com.sameerasw.island.sdk.IslandPayload
import com.sameerasw.island.sdk.IslandProviderService
import com.sameerasw.island.sdk.IslandTone
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal fun interface IslandBriefPublisher {
  fun publish(payload: IslandPayload, assets: Map<String, Bitmap>)
}

object CadenceBriefPayloadBuilder {
  const val BRIEF_CARD_KEY = "cadence_brief"
  const val ICON_ID_DOLLAR_BADGE = "cadence_dollar_badge"
  const val DEFAULT_SUBTITLE_TODAY = "Today"

  private const val FALLBACK_DAYS_TEXT = "0d"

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
          onTap = IslandAction(type = IslandActionType.OPEN_APP),
        )
      }
    }.getOrElse {
      fallbackCard(iconId = iconId, subtitle = subtitle)
    }

    return IslandPayload(briefCards = listOf(card))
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
    onTap = IslandAction(type = IslandActionType.OPEN_APP),
  )
}

class CadenceIslandService : IslandProviderService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val publishLock = Any()

  @Volatile
  private var activePublisher: IslandBriefPublisher? = null

  @Volatile
  private var activeHostInfo: HostInfo? = null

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

  override fun onDestroy() {
    detachPublisher()
    serviceScope.cancel()
    synchronized(publishLock) {
      cachedBadgeBitmap = null
      cachedBadgeSizePx = 0
    }
    super.onDestroy()
  }

  @VisibleForTesting
  internal fun attachPublisher(
    publisher: IslandBriefPublisher,
    info: HostInfo,
  ) {
    synchronized(publishLock) {
      activePublisher = publisher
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
      activeHostInfo = null
    }
    unregisterDateRolloverReceiver()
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
    synchronized(publishLock) {
      val publisher = activePublisher ?: return
      val appContext = applicationContext ?: this
      val data = runCatching {
        LocalJsonRepository(
          storageDir = appContext.filesDir,
          onDataChanged = null,
        ).loadSync()
      }.getOrNull()

      val badgeBitmap = resolveDollarBadgeBitmap(appContext, activeHostInfo)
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
        today = todayProvider(),
        zoneId = zoneIdProvider(),
        iconId = iconId,
        subtitle = subtitle,
      )

      runCatching {
        publisher.publish(payload, assets)
      }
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
    internal var todayProvider: () -> LocalDate = { LocalDate.now() }

    @VisibleForTesting
    @Volatile
    internal var zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }

    fun notifyBudgetDataChanged() {
      activeService.get()?.scheduleRefresh()
    }
  }
}
