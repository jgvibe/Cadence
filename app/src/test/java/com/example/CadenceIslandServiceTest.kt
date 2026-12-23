package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalJsonRepository
import com.example.island.CadenceBriefPayloadBuilder
import com.example.island.CadenceIslandService
import com.example.island.IslandBriefPublisher
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.StarterCategories
import com.example.model.Transaction
import com.example.model.TransactionType
import com.sameerasw.island.sdk.HostInfo
import com.sameerasw.island.sdk.IslandActionType
import com.sameerasw.island.sdk.IslandCodec
import com.sameerasw.island.sdk.IslandPayload
import com.sameerasw.island.sdk.IslandTone
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
  }

  @After
  fun tearDown() {
    CadenceIslandService.asyncRunnerOverride = null
    CadenceIslandService.todayProvider = { LocalDate.now() }
    CadenceIslandService.zoneIdProvider = { ZoneId.systemDefault() }
    val context = ApplicationProvider.getApplicationContext<Context>()
    File(context.filesDir, LocalJsonRepository.DEFAULT_FILE_NAME).delete()
  }

  @Test
  fun `builder falls back cleanly to zero dollars and zero days when uninitialized or missing`() {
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
    assertEquals(IslandActionType.OPEN_APP, nullCard.onTap?.type)

    val uninitialized = BudgetData(
      accounts = emptyList(),
      categories = StarterCategories.defaults(),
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
      categories = StarterCategories.defaults(),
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
    assertEquals(IslandActionType.OPEN_APP, positiveCard.onTap?.type)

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

    // 1. Attach before onboarding data exists -> fallback $0.00 / 0d + badge bitmap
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
    assertEquals(IslandActionType.OPEN_APP, initialCard.onTap?.type)

    val badgeBitmap = initialAssets[CadenceBriefPayloadBuilder.ICON_ID_DOLLAR_BADGE]
    assertNotNull(badgeBitmap)
    assertTrue(badgeBitmap!!.width > 0 && badgeBitmap.height > 0)

    // Verify SDK codec round-trip encodes & decodes cleanly
    val (schema, json, bundle) = IslandCodec.encode(initialPayload, initialAssets)
    val decoded = IslandCodec.decode(schema, json, bundle)
    assertNotNull(decoded)
    assertEquals("$0.00", decoded!!.payload.briefCards.single().title)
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
      categories = StarterCategories.defaults(),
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
}
