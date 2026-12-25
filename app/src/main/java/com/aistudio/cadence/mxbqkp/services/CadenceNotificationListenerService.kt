package com.aistudio.cadence.mxbqkp.services

import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.alerts.DmzDataChangeBus
import com.example.alerts.WatchtowerAlertNotifier
import com.example.data.LocalJsonRepository
import com.example.data.RecentNotificationStore
import com.example.domain.WatchtowerRuleEngine
import com.example.model.CaughtNotification
import com.example.model.RecentNotificationItem
import com.example.model.WatchtowerOutcome
import com.example.util.WizardWatchFormatter
import java.util.UUID
import java.util.regex.Pattern

class CadenceNotificationListenerService : NotificationListenerService() {

    data class ExtractedNotificationPayload(
        val title: String,
        val body: String,
        val newestTimestampMillis: Long,
    )

    companion object {
        private const val LOG_TAG = "CadenceNoti"
        private const val PREF_NAME = "cadence_listener_prefs"
        private const val KEY_WATERMARK = "listener_watermark_millis"

        @Volatile
        private var activeInstance: CadenceNotificationListenerService? = null

        // Cooldown map for Watchtower rule execution: key is "${sbn.key}|$newestTimestamp|$textHash", value is epoch millis.
        private val cooldownMap = mutableMapOf<String, Long>()
        private const val COOLDOWN_MILLIS = 60_000L

        // Regex for parsing currency anywhere in string: $4.75, $1,234.56, CAD 12.50, USD 12.50, 12.50 CAD
        val CURRENCY_PATTERN: Pattern = Pattern.compile(
            """(?:(?:\$|CAD\s*|USD\s*)\s*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?))|(?:([0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)\s*(?:CAD|USD))""",
            Pattern.CASE_INSENSITIVE
        )

        fun extractParsedAmount(text: String): Double? {
            val matcher = CURRENCY_PATTERN.matcher(text)
            if (matcher.find()) {
                val group = matcher.group(1) ?: matcher.group(2)
                val clean = group?.replace(",", "")
                return clean?.toDoubleOrNull()
            }
            return null
        }

        /**
         * Requests an immediate active-shade hydration into [RecentNotificationStore] if the
         * listener is bound, or requests an OS rebind when permission is granted but the service
         * was disconnected by the system.
         */
        fun requestActiveShadeSync(context: Context): List<RecentNotificationItem> {
            val appContext = context.applicationContext
            val listenerEnabled = runCatching {
                NotificationManagerCompat.getEnabledListenerPackages(appContext)
                    .contains(appContext.packageName)
            }.getOrDefault(false)

            val instance = activeInstance
            if (instance != null) {
                return runCatching { instance.syncActiveShadeToRecent() }
                    .getOrElse { RecentNotificationStore.reloadFromDisk(appContext) }
            }

            if (listenerEnabled) {
                runCatching {
                    requestRebind(
                        ComponentName(appContext, CadenceNotificationListenerService::class.java)
                    )
                }.onFailure { e ->
                    Log.w(LOG_TAG, "Failed to request listener rebind", e)
                }
            }
            return RecentNotificationStore.reloadFromDisk(appContext)
        }

        fun extractNewestMessage(notification: Notification): Pair<String, String> {
            val payload = extractNotificationPayload(notification, fallbackPostTime = 0L)
            return Pair(payload.title, payload.body)
        }

        fun extractNotificationPayload(
            notification: Notification,
            fallbackPostTime: Long,
        ): ExtractedNotificationPayload {
            val extras = notification.extras
                ?: return ExtractedNotificationPayload("", "", fallbackPostTime)

            val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
            val bigTitle = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty()

            // 1. Try MessagingStyle EXTRA_MESSAGES & EXTRA_HISTORIC_MESSAGES (newest message by timestamp)
            try {
                val bundles = buildList {
                    @Suppress("DEPRECATION")
                    extras.getParcelableArray(Notification.EXTRA_HISTORIC_MESSAGES)?.forEach { item ->
                        if (item is Bundle) add(item)
                    }
                    @Suppress("DEPRECATION")
                    extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.forEach { item ->
                        if (item is Bundle) add(item)
                    }
                }
                if (bundles.isNotEmpty()) {
                    var newestText: String? = null
                    var newestSender: String? = null
                    var highestTimestamp = Long.MIN_VALUE

                    for (bundle in bundles) {
                        val msgText = bundle.getCharSequence("text")?.toString()?.trim()
                        val sender = extractSenderFromMessageBundle(bundle)
                        val time = bundle.getLong("time", 0L)
                        if (!msgText.isNullOrBlank() && time >= highestTimestamp) {
                            highestTimestamp = time
                            newestText = msgText
                            newestSender = sender
                        }
                    }

                    if (!newestText.isNullOrBlank()) {
                        val resolvedTitle = rawTitle
                            .ifBlank { conversationTitle }
                            .ifBlank { bigTitle }
                            .ifBlank { newestSender.orEmpty() }
                        val combinedRaw = if (!newestSender.isNullOrBlank()) {
                            "$newestSender: $newestText"
                        } else {
                            newestText
                        }
                        val cleanedBody = WizardWatchFormatter.stripSenderPrefix(resolvedTitle, combinedRaw)
                            .ifBlank { newestText }
                        val resolvedTime = if (highestTimestamp > 0L) highestTimestamp else fallbackPostTime
                        return ExtractedNotificationPayload(
                            title = resolvedTitle,
                            body = cleanedBody,
                            newestTimestampMillis = resolvedTime,
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(LOG_TAG, "Failed to parse MessagingStyle bundles", e)
            }

            val baseTitle = rawTitle
                .ifBlank { conversationTitle }
                .ifBlank { bigTitle }

            // 2. Try InboxStyle EXTRA_TEXT_LINES (take only the final entry)
            val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.mapNotNull { it?.toString()?.trim() }
                ?.filter { it.isNotBlank() }
            if (!textLines.isNullOrEmpty()) {
                val finalLine = WizardWatchFormatter.stripSenderPrefix(baseTitle, textLines.last())
                    .ifBlank { textLines.last() }
                return ExtractedNotificationPayload(baseTitle, finalLine, fallbackPostTime)
            }

            // 3. Fall back across EXTRA_BIG_TEXT -> EXTRA_TEXT -> EXTRA_SUB_TEXT -> tickerText
            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
            if (bigText.isNotBlank()) {
                val cleaned = WizardWatchFormatter.stripSenderPrefix(baseTitle, bigText).ifBlank { bigText }
                return ExtractedNotificationPayload(baseTitle, cleaned, fallbackPostTime)
            }

            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            if (text.isNotBlank()) {
                val cleaned = WizardWatchFormatter.stripSenderPrefix(baseTitle, text).ifBlank { text }
                return ExtractedNotificationPayload(baseTitle, cleaned, fallbackPostTime)
            }

            val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
            if (subText.isNotBlank()) {
                return ExtractedNotificationPayload(baseTitle, subText, fallbackPostTime)
            }

            val ticker = notification.tickerText?.toString()?.trim().orEmpty()
            val cleanedTicker = WizardWatchFormatter.stripSenderPrefix(baseTitle, ticker).ifBlank { ticker }
            return ExtractedNotificationPayload(baseTitle, cleanedTicker, fallbackPostTime)
        }

        private fun extractSenderFromMessageBundle(bundle: Bundle): String? {
            val directSender = bundle.getCharSequence("sender")?.toString()?.trim()
            if (!directSender.isNullOrBlank()) return directSender

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val person = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        bundle.getParcelable("sender_person", Person::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        bundle.getParcelable("sender_person") as? Person
                    }
                }.getOrNull()
                val personName = person?.name?.toString()?.trim()
                if (!personName.isNullOrBlank()) return personName
            }
            return null
        }

        internal fun resolveAppLabel(
            context: Context,
            packageName: String,
            notification: Notification?,
        ): String {
            val pmLabel = runCatching {
                val ai = context.packageManager.getApplicationInfo(packageName, 0)
                context.packageManager.getApplicationLabel(ai).toString().trim()
            }.getOrNull()
            if (!pmLabel.isNullOrBlank() && !pmLabel.equals(packageName, ignoreCase = true)) {
                return pmLabel
            }

            val substName = runCatching {
                notification?.extras?.getCharSequence("android.substName")?.toString()?.trim()
            }.getOrNull()
            if (!substName.isNullOrBlank()) {
                return substName
            }

            return pmLabel?.takeIf { it.isNotBlank() } ?: packageName
        }

        internal fun shouldIgnoreStatusBarNotification(
            selfPackageName: String,
            sbn: StatusBarNotification,
        ): Boolean {
            val pkgName = sbn.packageName ?: return true
            if (pkgName.isBlank() || pkgName == selfPackageName) return true
            val notification = sbn.notification ?: return true
            if (sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) {
                return true
            }
            if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
                return true
            }
            return false
        }

        fun createAlertNotificationChannel(context: Context) {
            WatchtowerAlertNotifier.ensureChannels(context)
        }

        fun postAlertNotification(context: Context, caught: CaughtNotification) {
            WatchtowerAlertNotifier.postReviewAlert(context, caught)
        }
    }

    private lateinit var repo: LocalJsonRepository
    private var watermarkMillis: Long = 0L

    override fun onCreate() {
        super.onCreate()
        repo = LocalJsonRepository(this)
        createAlertNotificationChannel()
        loadWatermark()
        RecentNotificationStore.loadSync(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        loadWatermark()
        val synced = syncActiveShadeToRecent()
        Log.d(LOG_TAG, "Notification listener connected. Watermark=$watermarkMillis, activeShadeRecentCount=${synced.size}")
    }

    override fun onListenerDisconnected() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    private fun loadWatermark() {
        val prefs = getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        watermarkMillis = prefs.getLong(KEY_WATERMARK, 0L)
        if (watermarkMillis == 0L) {
            watermarkMillis = System.currentTimeMillis()
            prefs.edit().putLong(KEY_WATERMARK, watermarkMillis).apply()
        }
    }

    internal fun syncActiveShadeToRecent(): List<RecentNotificationItem> {
        val active = runCatching { activeNotifications }.getOrNull()
            ?: return RecentNotificationStore.reloadFromDisk(this)

        val shadeItems = mutableListOf<RecentNotificationItem>()
        for (sbn in active) {
            if (sbn == null || shouldIgnoreStatusBarNotification(this.packageName, sbn)) continue
            val notification = sbn.notification ?: continue
            val payload = extractNotificationPayload(notification, fallbackPostTime = sbn.postTime)
            if (payload.title.isBlank() && payload.body.isBlank()) continue

            val pkgName = sbn.packageName.orEmpty()
            val appLabel = resolveAppLabel(this, pkgName, notification)
            val combinedText = "${payload.title} ${payload.body}"
            val parsedAmount = extractParsedAmount(combinedText)
            val timestamp = if (payload.newestTimestampMillis > 0L) payload.newestTimestampMillis else System.currentTimeMillis()

            shadeItems.add(
                RecentNotificationItem(
                    id = UUID.randomUUID().toString(),
                    notificationKey = sbn.key.orEmpty(),
                    packageName = pkgName,
                    appLabel = appLabel,
                    title = payload.title,
                    body = payload.body.take(300),
                    timestampMillis = timestamp,
                    parsedAmount = parsedAmount,
                )
            )
        }

        return RecentNotificationStore.mergeActiveShadeSnapshot(this, shadeItems)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val pkgName = sbn.packageName ?: ""
        Log.d(LOG_TAG, "Incoming notification from pkg=$pkgName")

        if (pkgName == this.packageName) {
            Log.d(LOG_TAG, "Skipping: Notification from Cadence itself")
            return
        }
        val notification = sbn.notification ?: return
        if (sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) {
            Log.d(LOG_TAG, "Skipping: Ongoing notification")
            return
        }
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            Log.d(LOG_TAG, "Skipping: Group summary notification")
            return
        }

        val postTime = sbn.postTime
        val payload = extractNotificationPayload(notification, fallbackPostTime = postTime)
        val extractedTitle = payload.title
        val newestMessageText = payload.body
        if (extractedTitle.isBlank() && newestMessageText.isBlank()) {
            Log.d(LOG_TAG, "Skipping: Empty notification title and text")
            return
        }

        val messageTimestamp = if (payload.newestTimestampMillis > 0L) {
            payload.newestTimestampMillis
        } else {
            System.currentTimeMillis()
        }
        val appLabel = resolveAppLabel(this, pkgName, notification)
        val trimmedBody = newestMessageText.take(300)

        val pipelineResult = WatchtowerRuleEngine.processListenerNotification(
            recentStorageDir = this.applicationContext.filesDir,
            publishRecentToGlobalFlow = true,
            repository = repo,
            notificationKey = sbn.key.orEmpty(),
            packageName = pkgName,
            appLabel = appLabel,
            title = extractedTitle,
            body = trimmedBody,
            postTimeMillis = postTime,
            messageTimestampMillis = messageTimestamp,
            watermarkMillis = watermarkMillis,
            cooldownMap = cooldownMap,
            cooldownWindowMillis = COOLDOWN_MILLIS,
            onBudgetDataSaved = { DmzDataChangeBus.notifyExternalChange() },
        )

        when {
            pipelineResult.skippedByGate -> {
                Log.d(LOG_TAG, "Recent recorded; rule evaluation skipped by watermark/toggle/cooldown gate for pkg=$pkgName")
            }
            pipelineResult.ruleHandled -> {
                Log.d(LOG_TAG, "Rule '${pipelineResult.matchedRuleId}' MATCHED first for pkg=$pkgName, outcome=${pipelineResult.outcome}; Stage-1 short-circuited")
                when (pipelineResult.outcome) {
                    WatchtowerOutcome.INBOX -> {
                        pipelineResult.inboxAlertItem?.let { caught ->
                            postAlertNotification(this, caught)
                        }
                    }
                    WatchtowerOutcome.EXPENSE,
                    WatchtowerOutcome.INCOME -> {
                        WatchtowerAlertNotifier.postAutoLogAlert(
                            context = this,
                            outcome = pipelineResult.outcome,
                            packageName = pkgName,
                            appLabel = appLabel,
                            title = extractedTitle,
                            body = trimmedBody,
                            parsedAmount = extractParsedAmount("$extractedTitle $trimmedBody"),
                            timestampMillis = messageTimestamp,
                        )
                    }
                    else -> Unit
                }
            }
            pipelineResult.autoParkedItem != null -> {
                Log.d(LOG_TAG, "Unhandled strong finance candidate auto-parked for pkg=$pkgName (id=${pipelineResult.autoParkedItem.id})")
                postAlertNotification(this, pipelineResult.autoParkedItem)
            }
            else -> {
                Log.d(LOG_TAG, "Recent recorded; no rule match for pkg=$pkgName (stage1=${pipelineResult.stage1Signal})")
            }
        }
    }

    private fun createAlertNotificationChannel() {
        createAlertNotificationChannel(this)
    }
}
