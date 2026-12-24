package com.example.ui.settings

import com.example.data.RecentNotificationStore
import com.example.model.CaughtNotification
import com.example.model.CaughtNotificationOrigin
import com.example.model.NotificationActionType
import com.example.model.RecentNotificationItem
import com.example.model.WatchtowerHistoryEntry
import com.example.model.WatchtowerOutcome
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
  fun recentHistoryForPicker_sortsNewestFirstAndBoundsTo25() {
    assertEquals(25, RecentNotificationStore.MAX_RECENT_ITEMS)
    assertEquals(25, WATCHTOWER_RECENT_PICKER_LIMIT)

    val entries = (1..30).map { idx -> entry(id = "e$idx", ts = idx.toLong() * 100L) }
    val recent = recentHistoryForPicker(entries)

    assertEquals(25, recent.size)
    assertEquals("e30", recent.first().id)
    assertEquals("e6", recent.last().id)
  }

  @Test
  fun recentItemsForPicker_sortsNewestFirstAndBoundsTo25() {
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

    assertEquals(25, picked.size)
    assertEquals("r32", picked.first().id)
    assertEquals("r8", picked.last().id)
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
