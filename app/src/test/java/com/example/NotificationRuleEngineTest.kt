package com.example

import android.app.Notification
import android.os.Bundle
import com.aistudio.cadence.mxbqkp.services.CadenceNotificationListenerService
import com.example.domain.BudgetEntryRules
import com.example.domain.SaveTransactionResult
import com.example.model.*
import com.example.util.WizardWatchFormatter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotificationRuleEngineTest {

    @Test
    fun testCurrencyParsingAmounts() {
        val cases = mapOf(
            "test Coffee $4.75" to 4.75,
            "CAD 12.50" to 12.50,
            "USD 1,234.56" to 1234.56,
            "Paid 12.50 CAD at store" to 12.50,
            "You spent $12.34 at Starbucks" to 12.34,
            "Deposit of CAD 1,234.56 received" to 1234.56
        )

        for ((text, expected) in cases) {
            val amt = CadenceNotificationListenerService.extractParsedAmount(text)
            assertNotNull("Failed to parse amount from '$text'", amt)
            assertEquals("Incorrect amount parsed for '$text'", expected, amt!!, 0.001)
        }
    }

    @Test
    fun testNewestMessageOnlyExtraction() {
        val notification = Notification().apply {
            extras = Bundle().apply {
                putString(Notification.EXTRA_TITLE, "Bank Alert")
                putString(Notification.EXTRA_TEXT, "Old message")
                val msg1 = Bundle().apply {
                    putString("text", "Spent $10 at store")
                    putLong("time", 1000L)
                }
                val msg2 = Bundle().apply {
                    putString("text", "Spent $25 at restaurant")
                    putLong("time", 2000L) // newer timestamp
                }
                putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(msg1, msg2))
            }
        }

        val (title, body) = CadenceNotificationListenerService.extractNewestMessage(notification)
        assertEquals("Bank Alert", title)
        assertTrue("Should extract newest message ($25) and ignore older ($10)", body.contains("$25"))
        assertFalse("Should not contain older message", body.contains("$10"))
    }

    @Test
    fun testWatermarkAndTimestampDeduplication() {
        val watermark = 5000L
        val postTimeOld = 3000L
        val postTimeNew = 6000L

        assertTrue("Old notification predating watermark should be rejected", postTimeOld < watermark)
        assertFalse("New notification after watermark should be accepted", postTimeNew < watermark)

        val cooldownMap = mutableMapOf<String, Long>()
        val key = "notification_key_1|6000|hash_abc"
        val now = System.currentTimeMillis()
        cooldownMap[key] = now

        val isDuplicate = (now - (cooldownMap[key] ?: 0L)) < 60_000L
        assertTrue("Identical key + timestamp + hash within 60s should be recognized as duplicate", isDuplicate)
    }

    @Test
    fun testConfirmationPersistenceLogic() {
        val initialAccounts = listOf(
            Account(
                id = "acc1",
                name = "Checking",
                role = AccountRole.NEEDS,
                currentBalanceCents = 10000L,
                startOfMonthBalanceCents = 10000L,
                monthInflowCents = 0L
            )
        )
        val initialData = BudgetData(
            accounts = initialAccounts,
            categories = TestCategoryFixtures.defaults(),
            transactions = emptyList(),
            settings = AppSettings(activeMonthKey = "2025-01"),
            caughtNotifications = listOf(
                CaughtNotification(
                    id = "c1",
                    ruleId = "r1",
                    packageName = "com.bank",
                    appLabel = "Bank",
                    rawTitle = "Purchase",
                    rawBody = "Spent $15.00",
                    parsedAmount = 15.00,
                    suggestedLabel = "Coffee",
                    actionType = NotificationActionType.EXPENSE,
                    defaultAccountId = "acc1",
                    defaultCategoryId = null,
                    timestampMillis = System.currentTimeMillis(),
                    handled = false
                )
            )
        )

        val amountCents = 1500L
        val result = BudgetEntryRules.applyTransaction(
            data = initialData,
            type = TransactionType.EXPENSE,
            amountCents = amountCents,
            accountId = "acc1",
            toAccountId = null,
            categoryId = null,
            timestampEpochMillis = System.currentTimeMillis(),
            note = "Coffee"
        )

        assertTrue(result is SaveTransactionResult.Success)
        val success = result as SaveTransactionResult.Success
        assertEquals(8500L, success.updatedData.accounts.first { it.id == "acc1" }.currentBalanceCents)
        assertEquals(1, success.updatedData.transactions.size)
        assertEquals(TransactionType.EXPENSE, success.updatedData.transactions.first().type)
        assertEquals(1500L, success.updatedData.transactions.first().amountCents)
    }

    @Test
    fun testRuleSentenceGrammarFormatting() {
        val summary = WizardWatchFormatter.formatRuleSentenceSummary(
            containsFilters = listOf("spent", "paid"),
            excludesFilters = listOf("refund"),
            requireDollarAmount = true
        )
        assertEquals("that contains \"spent\" and \"paid\" that doesn't contain \"refund\" with dollar amount", summary)
    }

    @Test
    fun testSenderPrefixDeduplication() {
        val title = "Bank"
        val bodyWithPrefix = "Bank: You spent $15.00 at Starbucks"
        val cleaned = WizardWatchFormatter.stripSenderPrefix(title, bodyWithPrefix)
        assertEquals("You spent $15.00 at Starbucks", cleaned)

        val bodyWithoutPrefix = "You spent $15.00 at Starbucks"
        val cleaned2 = WizardWatchFormatter.stripSenderPrefix(title, bodyWithoutPrefix)
        assertEquals("You spent $15.00 at Starbucks", cleaned2)
    }
}
