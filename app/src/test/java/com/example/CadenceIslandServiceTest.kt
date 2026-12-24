package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Binder
import android.text.TextUtils
import android.view.MotionEvent
import android.view.SurfaceControlViewHost
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.island.BriefCardTapTarget
import com.example.island.BriefSurfaceHost
import com.example.island.CadenceBriefExpandedCardView
import com.example.island.CadenceBriefPayloadBuilder
import com.example.island.CadenceIslandService
import com.example.island.IslandBriefPublisher
import com.example.island.IslandOpenAppDispatcher
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.FavoriteEntry
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.example.widget.WidgetLaunchAction
import com.sameerasw.island.sdk.HostInfo
import com.sameerasw.island.sdk.IslandCodec
import com.sameerasw.island.sdk.IslandPayload
import com.sameerasw.island.sdk.IslandSurfaceKey
import com.sameerasw.island.sdk.IslandTone
import com.sameerasw.island.sdk.SurfaceRequest
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CadenceIslandServiceTest {

  private val zone = ZoneId.of("UTC")
  private val today = LocalDate.of(2026, 4, 21) // 10 days remaining in April (21..30)

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    File(context.filesDir, LocalJsonRepository.DEFAULT_FILE_NAME).delete()
    CadenceIslandService.todayProvider = { today }
    CadenceIslandService.zoneIdProvider = { zone }
    CadenceIslandService.asyncRunnerOverride = { block -> block() }
    CadenceIslandService.mainThreadRunnerOverride = { block -> block() }
    CadenceIslandService.surfaceHostFactoryOverride = null
    CadenceIslandService.launchActionDispatcherOverride = null
  }

  @After
  fun tearDown() {
    CadenceIslandService.asyncRunnerOverride = null
    CadenceIslandService.mainThreadRunnerOverride = null
    CadenceIslandService.surfaceHostFactoryOverride = null
    CadenceIslandService.launchActionDispatcherOverride = null
    CadenceIslandService.todayProvider = { LocalDate.now() }
    CadenceIslandService.zoneIdProvider = { ZoneId.systemDefault() }
    val context = ApplicationProvider.getApplicationContext<Context>()
    File(context.filesDir, LocalJsonRepository.DEFAULT_FILE_NAME).delete()
  }

  @Test
  fun `builder falls back cleanly to zero dollars and zero days when uninitialized or missing`() {
    assertTrue(CadenceBriefPayloadBuilder.EXPANDED_PAGE_HEIGHT_DP > 160)
    assertEquals(252, CadenceBriefPayloadBuilder.EXPANDED_PAGE_HEIGHT_DP)

    val nullPayload = CadenceBriefPayloadBuilder.buildPayload(
      data = null,
      today = today,
      zoneId = zone,
      iconId = CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE,
    )
    val nullCard = nullPayload.briefCards.single()
    assertEquals(CadenceBriefPayloadBuilder.BRIEF_CARD_KEY, nullCard.key)
    assertEquals("$0.00", nullCard.title)
    assertEquals("Today", nullCard.subtitle)
    assertEquals("0d", nullCard.trailingText)
    assertEquals(CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE, nullCard.iconId)
    assertEquals(IslandTone.ACCENT, nullCard.tone)
    assertEquals(CadenceBriefPayloadBuilder.EXPANDED_PAGE_HEIGHT_DP, nullCard.pageHeightDp)
    assertFalse(nullCard.drawsContent)
    assertNull(nullCard.onTap)

    val uninitialized = BudgetData(
      accounts = emptyList(),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = false,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    val uninitCard = CadenceBriefPayloadBuilder.buildPayload(
      data = uninitialized,
      today = today,
      zoneId = zone,
    ).briefCards.single()
    assertEquals("$0.00", uninitCard.title)
    assertEquals("Today", uninitCard.subtitle)
    assertEquals("0d", uninitCard.trailingText)
    assertEquals(CadenceBriefPayloadBuilder.EXPANDED_PAGE_HEIGHT_DP, uninitCard.pageHeightDp)
  }

  @Test
  fun `builder maps live positive zero and negative Wants safe-to-spend with exact days remaining`() {
    val todayMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()

    // Month inflow $304.38, keep 20% = $60.88, spendable pool = $243.50 over 10 days -> $24.35/day
    val baseAccount = Account(
      id = "wants_1",
      name = "Wants",
      role = AccountRole.WANTS,
      currentBalanceCents = 30438L,
      startOfMonthBalanceCents = 30438L,
      monthInflowCents = 30438L,
    )

    val positiveData = BudgetData(
      accounts = listOf(baseAccount),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    val positiveCard = CadenceBriefPayloadBuilder.buildPayload(
      data = positiveData,
      today = today,
      zoneId = zone,
    ).briefCards.single()
    assertEquals("$24.35", positiveCard.title)
    assertEquals("Today", positiveCard.subtitle)
    assertEquals("10d", positiveCard.trailingText)
    assertEquals(IslandTone.ACCENT, positiveCard.tone)
    assertEquals(CadenceBriefPayloadBuilder.EXPANDED_PAGE_HEIGHT_DP, positiveCard.pageHeightDp)
    assertNull(positiveCard.onTap)

    // Spent exact $24.35 today -> $0.00 remaining
    val zeroData = positiveData.copy(
      accounts = listOf(baseAccount.copy(currentBalanceCents = 30438L - 2435L)),
      transactions = listOf(
        Transaction(
          id = "tx_exact",
          type = TransactionType.EXPENSE,
          amountCents = 2435L,
          accountId = "wants_1",
          timestampEpochMillis = todayMillis,
        ),
      ),
    )
    val zeroCard = CadenceBriefPayloadBuilder.buildPayload(
      data = zeroData,
      today = today,
      zoneId = zone,
    ).briefCards.single()
    assertEquals("$0.00", zeroCard.title)
    assertEquals("10d", zeroCard.trailingText)
    assertEquals(IslandTone.ACCENT, zeroCard.tone)

    // Spent $30.00 today -> -$5.65 over today's allowance
    val negativeData = positiveData.copy(
      accounts = listOf(baseAccount.copy(currentBalanceCents = 30438L - 3000L)),
      transactions = listOf(
        Transaction(
          id = "tx_over",
          type = TransactionType.EXPENSE,
          amountCents = 3000L,
          accountId = "wants_1",
          timestampEpochMillis = todayMillis,
        ),
      ),
    )
    val negativeCard = CadenceBriefPayloadBuilder.buildPayload(
      data = negativeData,
      today = today,
      zoneId = zone,
    ).briefCards.single()
    assertEquals("-$5.65", negativeCard.title)
    assertEquals("Today", negativeCard.subtitle)
    assertEquals("10d", negativeCard.trailingText)
    assertEquals(IslandTone.ALERT, negativeCard.tone)
  }

  @Test
  fun `service publishes live data with dollar badge on attach and republishes on repository save`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = LocalJsonRepository(context)
    val todayMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()

    val controller = Robolectric.buildService(CadenceIslandService::class.java).create()
    val service = controller.get()

    val published = mutableListOf<Pair<IslandPayload, Map<String, Bitmap>>>()
    val publisher = IslandBriefPublisher { payload, assets ->
      published.add(payload to assets)
    }

    // 1. Attach before onboarding data exists -> fallback $0.00 / 0d + badge bitmap + expandable pageHeightDp
    service.attachPublisher(
      publisher = publisher,
      info = HostInfo(hostPackage = "com.sameerasw.essentials", density = 3f),
    )
    assertEquals(1, published.size)
    val (initialPayload, initialAssets) = published.last()
    val initialCard = initialPayload.briefCards.single()
    assertEquals("$0.00", initialCard.title)
    assertEquals("Today", initialCard.subtitle)
    assertEquals("0d", initialCard.trailingText)
    assertEquals(CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE, initialCard.iconId)
    assertEquals(CadenceBriefPayloadBuilder.EXPANDED_PAGE_HEIGHT_DP, initialCard.pageHeightDp)
    assertNull(initialCard.onTap)

    val badgeBitmap = initialAssets[CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE]
    assertNotNull(badgeBitmap)
    assertTrue(badgeBitmap!!.width > 0 && badgeBitmap.height > 0)

    // Verify SDK codec round-trip encodes & decodes cleanly including raised 252dp pageHeightDp
    val (schema, json, bundle) = IslandCodec.encode(initialPayload, initialAssets)
    val decoded = IslandCodec.decode(schema, json, bundle)
    assertNotNull(decoded)
    val decodedCard = decoded!!.payload.briefCards.single()
    assertEquals("$0.00", decodedCard.title)
    assertEquals(252, decodedCard.pageHeightDp)
    assertNotNull(decoded.assets[CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE])

    // 2. Save live budget data via LocalJsonRepository -> service auto-republishes
    val wantsAccount = Account(
      id = "wants_1",
      name = "Wants",
      role = AccountRole.WANTS,
      currentBalanceCents = 100000L, // $1,000, keep 20% = $200, spendable = $800 / 10d = $80.00
      startOfMonthBalanceCents = 100000L,
      monthInflowCents = 100000L,
    )
    val liveData = BudgetData(
      accounts = listOf(wantsAccount),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    repository.saveSync(liveData)
    assertEquals(2, published.size)
    val liveCard = published.last().first.briefCards.single()
    assertEquals("$80.00", liveCard.title)
    assertEquals("Today", liveCard.subtitle)
    assertEquals("10d", liveCard.trailingText)
    assertEquals(IslandTone.ACCENT, liveCard.tone)

    // 3. Log a $95.00 Wants expense today -> -$15.00 alert tone pushed automatically
    val afterExpense = liveData.copy(
      accounts = listOf(wantsAccount.copy(currentBalanceCents = 90500L)),
      transactions = listOf(
        Transaction(
          id = "tx_dinner",
          type = TransactionType.EXPENSE,
          amountCents = 9500L,
          accountId = "wants_1",
          timestampEpochMillis = todayMillis,
        ),
      ),
    )
    repository.saveSync(afterExpense)
    assertEquals(3, published.size)
    val overCard = published.last().first.briefCards.single()
    assertEquals("-$15.00", overCard.title)
    assertEquals("10d", overCard.trailingText)
    assertEquals(IslandTone.ALERT, overCard.tone)

    // 4. Detach host -> further saves do NOT publish
    service.detachPublisher()
    repository.saveSync(liveData)
    assertEquals(3, published.size)

    controller.destroy()
  }

  @Test
  fun `expandable Brief surface renders full Safe to Spend parity layout, adapts on resize, updates live, and dispatches taps`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = LocalJsonRepository(context)
    val todayMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val yesterdayMillis = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val needsAccount = Account(
      id = "needs_1",
      name = "Needs",
      role = AccountRole.NEEDS,
      currentBalanceCents = 64000L,
      startOfMonthBalanceCents = 64000L,
      monthInflowCents = 64000L,
    )
    val wantsAccount = Account(
      id = "wants_1",
      name = "Wants",
      role = AccountRole.WANTS,
      currentBalanceCents = 100000L, // $1,000, keep 20% = $200, spendable = $800 / 10d = $80.00/day
      startOfMonthBalanceCents = 100000L,
      monthInflowCents = 100000L,
    )
    val liveData = BudgetData(
      accounts = listOf(needsAccount, wantsAccount),
      categories = TestCategoryFixtures.defaults(),
      transactions = emptyList(),
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-04",
        wantsKeepPercent = 20,
      ),
    )
    repository.saveSync(liveData)

    val fakeHosts = mutableListOf<FakeBriefSurfaceHost>()
    CadenceIslandService.surfaceHostFactoryOverride = { _, _ ->
      FakeBriefSurfaceHost().also { fakeHosts.add(it) }
    }

    val dispatchedTargets = mutableListOf<BriefCardTapTarget>()
    CadenceIslandService.launchActionDispatcherOverride = { _, target ->
      dispatchedTargets.add(target)
    }

    val controller = Robolectric.buildService(CadenceIslandService::class.java).create()
    val service = controller.get()

    val openedKeys = mutableListOf<String>()
    service.attachPublisher(
      publisher = IslandBriefPublisher { _, _ -> },
      info = HostInfo(hostPackage = "com.sameerasw.essentials", density = 1f, cornerPx = 20),
      openAppDispatcher = IslandOpenAppDispatcher { key -> openedKeys.add(key) },
    )

    // Unknown surface key is cleanly rejected without allocating a host
    var unknownDelivered = false
    service.handleSurfaceRequest(
      itemKey = "brief.unknown_card",
      request = SurfaceRequest(hostToken = Binder(), displayId = 0, widthPx = 360, heightPx = 252),
    ) { pkg ->
      unknownDelivered = true
      assertNull(pkg)
    }
    assertTrue(unknownDelivered)
    assertTrue(fakeHosts.isEmpty())

    // Request expandable Brief surface at 252dp height (density = 1f in Robolectric default)
    val surfaceKey = IslandSurfaceKey.brief(CadenceBriefPayloadBuilder.BRIEF_CARD_KEY)
    var surfaceDelivered = false
    service.handleSurfaceRequest(
      itemKey = surfaceKey,
      request = SurfaceRequest(hostToken = Binder(), displayId = 0, widthPx = 360, heightPx = 252),
    ) {
      surfaceDelivered = true
    }
    assertTrue(surfaceDelivered)
    assertEquals(1, fakeHosts.size)

    val fakeHost = fakeHosts.single()
    assertEquals(360, fakeHost.widthPx)
    assertEquals(252, fakeHost.heightPx)
    val cardView = fakeHost.attachedView as? CadenceBriefExpandedCardView
    assertNotNull(cardView)
    cardView!!

    // 1. Verify upper Safe to Spend readout + single-line/ellipsize protections
    assertEquals("CADENCE · SAFE TO SPEND", cardView.headerTitleView.text.toString())
    assertEquals("ON TRACK", cardView.statusBadgeView.text.toString())
    assertEquals("$80.00/day", cardView.heroAmountView.text.toString())
    assertEquals("10 days left · Apr", cardView.daysRemainingView.text.toString())
    assertEquals("$80.00 left today", cardView.pacingSubtextView.text.toString())
    assertEquals("$640", cardView.needsAmountView.text.toString())
    assertEquals("$1,000", cardView.wantsAmountView.text.toString())
    assertEquals(View.VISIBLE, cardView.needsColumn.visibility)
    assertEquals(View.VISIBLE, cardView.wantsColumn.visibility)
    assertEquals(TextUtils.TruncateAt.END, cardView.heroAmountView.ellipsize)
    assertEquals(1, cardView.heroAmountView.maxLines)

    // 2. Recent activity section shows empty state when no transactions exist
    assertEquals(View.VISIBLE, cardView.recentSection.visibility)
    assertEquals("RECENT ACTIVITY", cardView.recentHeaderView.text.toString())
    assertEquals(View.VISIBLE, cardView.recentEmptyView.visibility)

    // 3. Default bottom quick-action strip shows + Needs, + Wants, Favorites
    val visibleDefaultPills = cardView.actionPills.filter { it.textView.visibility == View.VISIBLE }
    assertEquals(listOf("+ Needs", "+ Wants", "Favorites"), visibleDefaultPills.map { it.textView.text.toString() })
    visibleDefaultPills.forEach { pill ->
      assertEquals(1, pill.textView.maxLines)
      assertEquals(TextUtils.TruncateAt.END, pill.textView.ellipsize)
    }

    // 4. Live budget update with transactions + favorites updates recent rows & quick-action strip in place
    val updatedData = liveData.copy(
      accounts = listOf(
        needsAccount.copy(currentBalanceCents = 59000L),
        wantsAccount.copy(currentBalanceCents = 90500L),
      ),
      transactions = listOf(
        Transaction(
          id = "tx_coffee",
          type = TransactionType.EXPENSE,
          amountCents = 550L,
          accountId = "wants_1",
          note = "Morning Coffee",
          timestampEpochMillis = yesterdayMillis,
        ),
        Transaction(
          id = "tx_dinner",
          type = TransactionType.EXPENSE,
          amountCents = 9500L,
          accountId = "wants_1",
          note = "Dinner With Friends At Long Restaurant Name",
          timestampEpochMillis = todayMillis,
        ),
      ),
      favorites = listOf(
        FavoriteEntry(
          id = "fav_coffee",
          label = "Coffee",
          type = TransactionType.EXPENSE,
          amountCents = 550L,
          accountId = "wants_1",
          sortOrder = 0,
        ),
      ),
    )
    repository.saveSync(updatedData)

    assertEquals("OVER PACE", cardView.statusBadgeView.text.toString())
    assertEquals("$15.00 over pace", cardView.pacingSubtextView.text.toString())
    assertEquals("$590", cardView.needsAmountView.text.toString())
    assertEquals("$905", cardView.wantsAmountView.text.toString())

    assertEquals(View.GONE, cardView.recentEmptyView.visibility)
    assertEquals(View.VISIBLE, cardView.recentRows[0].container.visibility)
    assertEquals("Dinner With Friends At Long Restaurant Name", cardView.recentRows[0].labelView.text.toString())
    assertEquals("Today", cardView.recentRows[0].dateView.text.toString())
    assertEquals("−$95.00", cardView.recentRows[0].amountView.text.toString())
    assertEquals(1, cardView.recentRows[0].labelView.maxLines)
    assertEquals(TextUtils.TruncateAt.END, cardView.recentRows[0].labelView.ellipsize)

    assertEquals(View.VISIBLE, cardView.recentRows[1].container.visibility)
    assertEquals("Morning Coffee", cardView.recentRows[1].labelView.text.toString())
    assertEquals("Yest", cardView.recentRows[1].dateView.text.toString())
    assertEquals(View.GONE, cardView.recentRows[2].container.visibility)

    val visibleFavPills = cardView.actionPills.filter { it.textView.visibility == View.VISIBLE }
    assertEquals(listOf("Coffee", "+ Log"), visibleFavPills.map { it.textView.text.toString() })

    // 5. Resize below recent-activity threshold collapses recent section cleanly without hiding bottom actions
    service.handleSurfaceResize(surfaceKey, widthPx = 360, heightPx = 150)
    assertEquals(360, fakeHost.widthPx)
    assertEquals(150, fakeHost.heightPx)
    assertEquals(View.GONE, cardView.recentSection.visibility)
    assertEquals(View.VISIBLE, cardView.actionStripContainer.visibility)

    // Resize back to full 252dp height restores recent activity rows cleanly
    service.handleSurfaceResize(surfaceKey, widthPx = 380, heightPx = 252)
    assertEquals(380, fakeHost.widthPx)
    assertEquals(252, fakeHost.heightPx)
    assertEquals(View.VISIBLE, cardView.recentSection.visibility)
    assertEquals(View.VISIBLE, cardView.recentRows[0].container.visibility)
    assertEquals(View.VISIBLE, cardView.recentRows[1].container.visibility)

    // 6. Forwarded tap on upper card area triggers tap-to-open-app (no extra targeted action)
    val downHeader = MotionEvent.obtain(1000L, 1000L, MotionEvent.ACTION_DOWN, 20f, 16f, 0)
    val upHeader = MotionEvent.obtain(1000L, 1020L, MotionEvent.ACTION_UP, 20f, 16f, 0)
    service.handleSurfaceTouch(surfaceKey, downHeader)
    service.handleSurfaceTouch(surfaceKey, upHeader)
    assertEquals(listOf(surfaceKey), openedKeys)
    assertTrue(dispatchedTargets.isEmpty())

    // 7. Forwarded tap on the favorite quick-action pill dispatches QuickLogFavorite + openApp fallback
    ShadowSystemClock.advanceBy(Duration.ofMillis(500))
    val favPillView = visibleFavPills.first().textView
    val pillBounds = Rect(0, 0, favPillView.width, favPillView.height)
    cardView.offsetDescendantRectToMyCoords(favPillView, pillBounds)
    val pillCenterX = pillBounds.exactCenterX()
    val pillCenterY = pillBounds.exactCenterY()
    val downPill = MotionEvent.obtain(2000L, 2000L, MotionEvent.ACTION_DOWN, pillCenterX, pillCenterY, 0)
    val upPill = MotionEvent.obtain(2000L, 2020L, MotionEvent.ACTION_UP, pillCenterX, pillCenterY, 0)
    service.handleSurfaceTouch(surfaceKey, downPill)
    service.handleSurfaceTouch(surfaceKey, upPill)
    assertEquals(2, openedKeys.size)
    assertEquals(listOf(WidgetLaunchAction.QuickLogFavorite("fav_coffee")), dispatchedTargets.map { it.action })

    // 8. Release cleans up the surface host
    service.handleSurfaceRelease(surfaceKey)
    assertTrue(fakeHost.released)

    controller.destroy()
  }

  private class FakeBriefSurfaceHost : BriefSurfaceHost {
    var attachedView: View? = null
    var widthPx: Int = 0
    var heightPx: Int = 0
    var released: Boolean = false

    override fun setView(view: View, widthPx: Int, heightPx: Int) {
      this.attachedView = view
      this.widthPx = widthPx
      this.heightPx = heightPx
      val widthSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
      val heightSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
      view.measure(widthSpec, heightSpec)
      view.layout(0, 0, widthPx, heightPx)
    }

    override fun relayout(widthPx: Int, heightPx: Int) {
      this.widthPx = widthPx
      this.heightPx = heightPx
      attachedView?.let { view ->
        val widthSpec = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        view.measure(widthSpec, heightSpec)
        view.layout(0, 0, widthPx, heightPx)
      }
    }

    override fun surfacePackage(): SurfaceControlViewHost.SurfacePackage? = null

    override fun release() {
      released = true
    }
  }
}


