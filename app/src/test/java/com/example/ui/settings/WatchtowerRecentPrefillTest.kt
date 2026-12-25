package com.example.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.data.RecentNotificationStore
import com.example.model.CaughtNotification
import com.example.model.CaughtNotificationOrigin
import com.example.model.NotificationActionType
import com.example.model.RecentNotificationItem
import com.example.model.WatchtowerHistoryEntry
import com.example.model.WatchtowerOutcome
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchtowerRecentPrefillTest {

  private fun entry(
    id: String,
    pkg: String = "com.bank.app",
    label: String = "Bank",
    title: String = "Card purchase",
    body: String = "You spent $12.50",
    ts: Long = 1_000L
  ) = WatchtowerHistoryEntry(
    id = id,
    packageName = pkg,
    appLabel = label,
    title = title,
    body = body,
    timestampMillis = ts,
    outcome = WatchtowerOutcome.INBOX
  )

  @Test
  fun recentHistoryForPicker_sortsNewestFirstAndBoundsToRuleLogCap() {
    assertEquals(10_000, RecentNotificationStore.MAX_RECENT_ITEMS)
    assertEquals(10_000, WATCHTOWER_RECENT_PICKER_LIMIT)
    assertEquals(100, WATCHTOWER_RULE_LOG_PICKER_LIMIT)

    val entries = (1..120).map { idx -> entry(id = "e$idx", ts = idx.toLong() * 100L) }
    val recent = recentHistoryForPicker(entries)

    assertEquals(100, recent.size)
    assertEquals("e120", recent.first().id)
    assertEquals("e21", recent.last().id)
  }

  @Test
  fun recentItemsForPicker_sortsNewestFirstAndKeepsItemsUnderCap() {
    val items = (1..32).map { idx ->
      RecentNotificationItem(
        id = "r$idx",
        packageName = "com.chat.app",
        appLabel = "Chat",
        title = "Sender $idx",
        body = "Message $idx",
        timestampMillis = idx.toLong() * 100L,
      )
    }
    val picked = recentItemsForPicker(items)

    assertEquals(32, picked.size)
    assertEquals("r32", picked.first().id)
    assertEquals("r1", picked.last().id)
  }

  @Test
  fun recentHistorySearch_matchesTextAndSumsParsedAmounts() {
    val items = listOf(
      RecentNotificationItem(
        id = "a",
        packageName = "com.metro.app",
        appLabel = "Metro",
        title = "Purchase",
        body = "19.99 CAD at Metro",
        timestampMillis = 2_000L,
        parsedAmount = 19.99,
      ),
      RecentNotificationItem(
        id = "b",
        packageName = "com.chat.app",
        appLabel = "Chat",
        title = "Hello",
        body = "See you later",
        timestampMillis = 1_000L,
      ),
    )
    val hits = items.filter { recentItemMatchesQuery(it, "metro") }
    assertEquals(1, hits.size)
    assertEquals("a", hits.first().id)
    assertEquals(19.99, recentSearchAmountTotal(hits), 0.001)
  }

  @Test
  fun recentHistoryForPicker_handlesEmptyList() {
    assertEquals(emptyList<WatchtowerHistoryEntry>(), recentHistoryForPicker(emptyList()))
  }

  @Test
  fun buildPrefillFromHistoryEntry_prefillsAppAndTitle() {
    val prefill = buildPrefillFromHistoryEntry(entry(id = "1", pkg = "com.chase", label = "Chase", title = "Purchase alert"))
    assertEquals("com.chase", prefill.packageName)
    assertEquals("Chase", prefill.appLabel)
    assertEquals("Purchase alert", prefill.matchText)
  }

  @Test
  fun buildPrefillFromHistoryEntry_fallsBackToBodyAndHandlesMissingFields() {
    val bodyFallback = buildPrefillFromHistoryEntry(entry(id = "2", pkg = "com.chase", label = "", title = "   ", body = "Charged $24.00 at Coffee"))
    assertEquals("com.chase", bodyFallback.packageName)
    assertEquals("com.chase", bodyFallback.appLabel)
    assertEquals("Charged $24.00 at Coffee", bodyFallback.matchText)

    val allBlank = buildPrefillFromHistoryEntry(entry(id = "3", pkg = " ", label = "", title = "", body = "   "))
    assertNull(allBlank.packageName)
    assertNull(allBlank.appLabel)
    assertNull(allBlank.matchText)
  }

  @Test
  fun demoRecentHistoryRowsEveryN_drawsSeparatorEveryFiftyEntries() {
    val items = (1..120).map { idx ->
      RecentNotificationItem(
        id = "r$idx",
        packageName = "com.chat.app",
        appLabel = "Chat",
        title = "CatchUp Chat $idx",
        body = "Hydration row $idx",
        timestampMillis = idx.toLong(),
      )
    }
    val rows = demoRecentHistoryRowsEveryN(items, everyN = 50)
    val banners = rows.mapNotNull { it.month }
    assertEquals(3, banners.size)
    assertEquals(YearMonth.of(2026, 12), banners[0])
    assertEquals(YearMonth.of(2026, 11), banners[1])
    assertEquals(YearMonth.of(2026, 10), banners[2])
    assertEquals(YearMonth.of(2026, 12), rows[0].month)
    assertEquals("r1", rows[1].item?.id)
    assertEquals(YearMonth.of(2026, 11), rows[51].month)
    assertEquals("r51", rows[52].item?.id)
  }

  @Test
  fun recentHistoryRows_insertsMonthAndDayBannersNewestFirst() {
    val zone = ZoneOffset.UTC
    val december = LocalDate.of(2026, 12, 25).atStartOfDay().toInstant(zone).toEpochMilli()
    val november = LocalDate.of(2026, 11, 30).atStartOfDay().toInstant(zone).toEpochMilli()
    val items = listOf(
      RecentNotificationItem(
        id = "dec",
        packageName = "com.chat.app",
        appLabel = "Chat",
        title = "Hello",
        body = "December note",
        timestampMillis = december,
      ),
      RecentNotificationItem(
        id = "nov",
        packageName = "com.chat.app",
        appLabel = "Chat",
        title = "Older",
        body = "November note",
        timestampMillis = november,
      ),
    )

    val rows = recentHistoryRows(items, zone)
    assertEquals(YearMonth.of(2026, 12), rows[0].month)
    assertEquals(LocalDate.of(2026, 12, 25), rows[1].day)
    assertEquals("dec", rows[2].item?.id)
    assertEquals(YearMonth.of(2026, 11), rows[3].month)
    assertEquals(LocalDate.of(2026, 11, 30), rows[4].day)
    assertEquals("nov", rows[5].item?.id)
    assertEquals("DECEMBER 2026", watchtowerMonthBanner(YearMonth.of(2026, 12)))
    assertEquals("NOVEMBER 2026", watchtowerMonthBanner(YearMonth.of(2026, 11)))
  }

  @Test
  fun pillRowFill_usesAmountAndStatusTokensAndBlendsBoth() {
    val card = Color(0xFF0A0A0A)
    val greenBg = Color(0xFF0A2E1A)
    val amberBg = Color(0xFF332305)
    assertEquals(card, watchtowerPillRowFill(card, greenBg, hasAmountPill = false, statusBg = null))
    assertEquals(greenBg, watchtowerPillRowFill(card, greenBg, hasAmountPill = true, statusBg = null))
    assertEquals(amberBg, watchtowerPillRowFill(card, greenBg, hasAmountPill = false, statusBg = amberBg))
    assertEquals(
      lerp(greenBg, amberBg, 0.5f),
      watchtowerPillRowFill(card, greenBg, hasAmountPill = true, statusBg = amberBg),
    )
  }

  @Test
  fun caughtToWizardSeed_preservesParkedFieldsForCreateRule() {
    val parked = CaughtNotification(
      id = "p1",
      ruleId = "",
      packageName = "com.simplii.mobile",
      appLabel = "Simplii",
      rawTitle = "Purchase Alert",
      rawBody = "You spent $18.75 at Bakery",
      parsedAmount = 18.75,
      suggestedLabel = "Purchase Alert",
      actionType = NotificationActionType.EXPENSE,
      defaultAccountId = "acc_wants",
      defaultCategoryId = null,
      timestampMillis = 99_000L,
      handled = false,
      origin = CaughtNotificationOrigin.STAGE1_AUTO_PARK,
      parkReason = "Unhandled finance transaction",
    )

    val seed = caughtToWizardSeed(parked)
    assertEquals("p1", seed.id)
    assertEquals("com.simplii.mobile", seed.packageName)
    assertEquals("Simplii", seed.appLabel)
    assertEquals("Purchase Alert", seed.title)
    assertEquals("You spent $18.75 at Bakery", seed.body)
    assertEquals(18.75, seed.parsedAmount ?: 0.0, 0.001)
  }
}
