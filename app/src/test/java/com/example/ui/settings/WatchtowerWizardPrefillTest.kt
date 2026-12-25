package com.example.ui.settings

import com.example.model.NotificationActionType
import com.example.model.RecentNotificationItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchtowerWizardPrefillTest {

  @Test
  fun paypalReceivedAlert_doesNotPreselectAppNameContains() {
    val prefill = WatchtowerWizardPrefillEngine.buildPrefill(
      RecentNotificationItem(
        id = "paypal-received",
        packageName = "com.paypal.android.p2pmobile",
        appLabel = "PayPal",
        title = "PayPal",
        body = "You've received $25.00 CAD",
        timestampMillis = 1L,
        parsedAmount = 25.0,
      )
    )

    assertEquals("PayPal", prefill.senderChip)
    assertTrue(prefill.preselectedContains.any { it.equals("received", ignoreCase = true) })
    assertFalse(prefill.preselectedContains.any { it.equals("PayPal", ignoreCase = true) })
    assertTrue(prefill.requireDollarAmount)
    assertEquals(NotificationActionType.INCOME, prefill.suggestedAction)
  }

  @Test
  fun smsSenderTitle_stillPreselectsSenderContains() {
    val prefill = WatchtowerWizardPrefillEngine.buildPrefill(
      RecentNotificationItem(
        id = "sms-sender",
        packageName = "com.google.android.apps.messaging",
        appLabel = "Messages",
        title = "John Smith",
        body = "Paid you $40.00",
        timestampMillis = 2L,
        parsedAmount = 40.0,
      )
    )

    assertTrue(prefill.preselectedContains.any { it.equals("John Smith", ignoreCase = true) })
    assertTrue(prefill.preselectedContains.any { it.equals("Paid", ignoreCase = true) })
  }
}
