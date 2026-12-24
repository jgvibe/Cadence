package com.example

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.alerts.DmzAlertCalculator
import com.example.alerts.DmzAlertContract
import com.example.alerts.DmzAlertKind
import com.example.alerts.DmzAlertReceiver
import com.example.alerts.DmzAlertScheduler
import com.example.data.BackupValidationResult
import com.example.data.LocalJsonRepository
import com.example.domain.DmzEngine
import com.example.model.Account
import com.example.model.AccountRole
import com.example.model.AppSettings
import com.example.model.BudgetData
import com.example.model.DmzIntervalUnit
import com.example.model.DmzItem
import com.example.model.DmzItemType
import com.example.model.StarterCategories
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DmzAlertsTest {

  private val zone: ZoneId = ZoneId.of("America/Vancouver")

  private fun sampleBill(
    id: String = "dmz_bill_rent",
    dueDate: LocalDate = LocalDate.of(2026, 5, 10),
    amountCents: Long = 150_000L,
  ): DmzItem = DmzEngine.createBillItem(
    id = id,
    name = "Rent",
    provider = "Landlord",
    accountId = "acc_needs",
    categoryId = "cat_needs_house",
    perBillAmountCents = amountCents,
    firstDueDate = dueDate,
    intervalCount = 1,
    intervalUnit = DmzIntervalUnit.MONTHS,
  )

  private fun sampleBudgetData(
    settings: AppSettings,
    dmzItems: List<DmzItem>,
    needsBalanceCents: Long = 500_000L,
  ): BudgetData = BudgetData(
    accounts = listOf(
      Account(
        id = "acc_needs",
        name = "Needs",
        role = AccountRole.NEEDS,
        currentBalanceCents = needsBalanceCents,
        startOfMonthBalanceCents = needsBalanceCents,
        monthInflowCents = needsBalanceCents,
      ),
    ),
    categories = TestCategoryFixtures.defaults(),
    transactions = emptyList(),
    settings = settings,
    dmzItems = dmzItems,
  )

  @Test
  fun computeScheduledAlerts_schedulesThreeDaysBeforeAndDayOfAt9AmDefault() {
    val item = sampleBill(dueDate = LocalDate.of(2026, 5, 10))
    val settings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = "2026-05",
      dmzAlertsEnabled = true,
      // Defaults: dmzAlertThreeDaysBefore = true, dmzAlertDayOf = true, 9:00 AM
    )
    val now = ZonedDateTime.of(LocalDateTime.of(2026, 5, 1, 8, 0), zone)

    val alerts = DmzAlertCalculator.computeScheduledAlerts(item, settings, now)
    assertEquals(2, alerts.size)

    val threeDay = alerts.first { it.kind == DmzAlertKind.THREE_DAYS_BEFORE }
    val expectedThreeDayMillis = ZonedDateTime.of(LocalDateTime.of(2026, 5, 7, 9, 0), zone)
      .toInstant().toEpochMilli()
    assertEquals(expectedThreeDayMillis, threeDay.triggerAtMillis)
    assertEquals("2026-05-10", threeDay.dueDateIso)

    val dayOf = alerts.first { it.kind == DmzAlertKind.DAY_OF }
    val expectedDayOfMillis = ZonedDateTime.of(LocalDateTime.of(2026, 5, 10, 9, 0), zone)
      .toInstant().toEpochMilli()
    assertEquals(expectedDayOfMillis, dayOf.triggerAtMillis)
    assertEquals("2026-05-10", dayOf.dueDateIso)
  }

  @Test
  fun computeScheduledAlerts_respectsMasterToggleSubTogglesAndPastCutoff() {
    val item = sampleBill(dueDate = LocalDate.of(2026, 5, 10))

    // Master disabled -> no alerts
    val disabledSettings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = "2026-05",
      dmzAlertsEnabled = false,
    )
    val earlyNow = ZonedDateTime.of(LocalDateTime.of(2026, 5, 1, 8, 0), zone)
    assertTrue(DmzAlertCalculator.computeScheduledAlerts(item, disabledSettings, earlyNow).isEmpty())

    // After 3-day-before trigger passed (May 8 at 10:00 AM), only Day-Of remains at custom time 14:30
    val customSettings = AppSettings(
      onboardingComplete = true,
      activeMonthKey = "2026-05",
      dmzAlertsEnabled = true,
      dmzAlertThreeDaysBefore = true,
      dmzAlertDayOf = true,
      dmzAlertHour = 14,
      dmzAlertMinute = 30,
    )
    val midNow = ZonedDateTime.of(LocalDateTime.of(2026, 5, 8, 10, 0), zone)
    val remaining = DmzAlertCalculator.computeScheduledAlerts(item, customSettings, midNow)
    assertEquals(1, remaining.size)
    assertEquals(DmzAlertKind.DAY_OF, remaining.first().kind)
    val expectedDayOfMillis = ZonedDateTime.of(LocalDateTime.of(2026, 5, 10, 14, 30), zone)
      .toInstant().toEpochMilli()
    assertEquals(expectedDayOfMillis, remaining.first().triggerAtMillis)

    // Only 3-day-before enabled, day-of disabled
    val threeDayOnlySettings = customSettings.copy(dmzAlertDayOf = false)
    val threeDayOnly = DmzAlertCalculator.computeScheduledAlerts(item, threeDayOnlySettings, earlyNow)
    assertEquals(1, threeDayOnly.size)
    assertEquals(DmzAlertKind.THREE_DAYS_BEFORE, threeDayOnly.first().kind)
  }

  @Test
  fun computeSnoozeTriggerMillis_schedulesExactlyThreeHoursLater() {
    val baseMillis = ZonedDateTime.of(LocalDateTime.of(2026, 5, 10, 9, 0), zone)
      .toInstant().toEpochMilli()
    val snoozeMillis = DmzAlertCalculator.computeSnoozeTriggerMillis(baseMillis)
    val expectedMillis = ZonedDateTime.of(LocalDateTime.of(2026, 5, 10, 12, 0), zone)
      .toInstant().toEpochMilli()
    assertEquals(expectedMillis, snoozeMillis)
    assertEquals(3L * 3_600_000L, snoozeMillis - baseMillis)
  }

  @Test
  fun notificationContent_usesCustomRegularPaymentCentsAndIncludesRequiredFields() {
    // BNPL with $100 remaining across 3 payments and custom regular payment of $40.00
    val bnplWithCustomSplit = DmzItem(
      id = "dmz_bnpl_custom",
      type = DmzItemType.BNPL,
      name = "Desk Lamp",
      provider = "Affirm",
      accountId = "acc_needs",
      categoryId = "cat_needs_bills",
      anchorDate = LocalDate.of(2026, 5, 10),
      nextDueDate = LocalDate.of(2026, 5, 10),
      intervalCount = 1,
      intervalUnit = DmzIntervalUnit.MONTHS,
      baseAmountCents = 3_333L, // stale even split; should reconcile to custom $40.00
      currentDueAmountCents = 3_333L,
      stackedCount = 1,
      remainingCount = 3,
      remainingTotalCents = 10_000L,
      customRegularPaymentCents = 4_000L,
    )

    val content = DmzAlertCalculator.buildNotificationContent(bnplWithCustomSplit, DmzAlertKind.DAY_OF)
    assertEquals("Desk Lamp", content.title)
    assertEquals(4_000L, content.amountDueCents)
    assertEquals("BNPL", content.typeLabel)
    assertTrue(content.body.contains("BNPL"))
    assertTrue(content.body.contains("$40.00"))
    assertTrue(content.body.contains("May 10, 2026"))
  }

  @Test
  fun jsonPersistence_legacySettingsOmitAlertFields_loadsSafeDefaultsAndRoundTrips() {
    val tempDir = File.createTempFile("dmz_alert_json_test", "").apply {
      delete()
      mkdirs()
    }
    try {
      val repo = LocalJsonRepository(tempDir)
      val legacyData = sampleBudgetData(
        settings = AppSettings(onboardingComplete = true, activeMonthKey = "2026-05"),
        dmzItems = listOf(sampleBill()),
      )
      val encoded = repo.encodeBudgetData(legacyData)
      val settingsObj = encoded.getJSONObject("settings")
      // Simulate legacy JSON before v1.10 by removing all DMZ alert keys
      settingsObj.remove("dmzAlertsEnabled")
      settingsObj.remove("dmzAlertThreeDaysBefore")
      settingsObj.remove("dmzAlertDayOf")
      settingsObj.remove("dmzAlertHour")
      settingsObj.remove("dmzAlertMinute")

      val decoded = repo.decodeBudgetData(JSONObject(encoded.toString()))
      assertFalse(decoded.settings.dmzAlertsEnabled)
      assertTrue(decoded.settings.dmzAlertThreeDaysBefore)
      assertTrue(decoded.settings.dmzAlertDayOf)
      assertEquals(9, decoded.settings.dmzAlertHour)
      assertEquals(0, decoded.settings.dmzAlertMinute)

      // Backup validation also accepts legacy JSON with safe defaults
      val backupResult = repo.parseAndValidateBackup(encoded.toString())
      assertTrue(backupResult is BackupValidationResult.Valid)
      val backupSettings = (backupResult as BackupValidationResult.Valid).data.settings
      assertFalse(backupSettings.dmzAlertsEnabled)
      assertTrue(backupSettings.dmzAlertThreeDaysBefore)
      assertTrue(backupSettings.dmzAlertDayOf)
      assertEquals(9, backupSettings.dmzAlertHour)
      assertEquals(0, backupSettings.dmzAlertMinute)

      // Customized settings round-trip cleanly
      val customized = legacyData.copy(
        settings = legacyData.settings.copy(
          dmzAlertsEnabled = true,
          dmzAlertThreeDaysBefore = false,
          dmzAlertDayOf = true,
          dmzAlertHour = 18,
          dmzAlertMinute = 45,
        ),
      )
      repo.saveSync(customized)
      val reloaded = repo.loadSync()
      assertTrue(reloaded.settings.dmzAlertsEnabled)
      assertFalse(reloaded.settings.dmzAlertThreeDaysBefore)
      assertTrue(reloaded.settings.dmzAlertDayOf)
      assertEquals(18, reloaded.settings.dmzAlertHour)
      assertEquals(45, reloaded.settings.dmzAlertMinute)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test
  fun receiver_snoozeAndPayAndLogAndBootReschedule_manageAlarmsAndPersistence() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val shadowAlarm = Shadows.shadowOf(alarmManager)
    val repo = LocalJsonRepository(app)

    val futureDue = LocalDate.now().plusDays(10)
    val bill = sampleBill(id = "dmz_rcvr_bill", dueDate = futureDue, amountCents = 8_000L)
    val data = sampleBudgetData(
      settings = AppSettings(
        onboardingComplete = true,
        activeMonthKey = "2026-12",
        dmzAlertsEnabled = true,
        dmzAlertThreeDaysBefore = true,
        dmzAlertDayOf = true,
        dmzAlertHour = 9,
        dmzAlertMinute = 0,
      ),
      dmzItems = listOf(bill),
      needsBalanceCents = 50_000L,
    )
    repo.saveSync(data)

    val receiver = DmzAlertReceiver()

    // 1. BOOT_COMPLETED reschedules 3-day-before + day-of alarms
    receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
    assertEquals(2, shadowAlarm.scheduledAlarms.size)

    // 2. Snooze 3h schedules one additional snooze alarm ~3h out
    val beforeSnooze = System.currentTimeMillis()
    receiver.onReceive(
      app,
      Intent(DmzAlertContract.ACTION_SNOOZE_3H).apply {
        putExtra(DmzAlertContract.EXTRA_ITEM_ID, bill.id)
        putExtra(DmzAlertContract.EXTRA_DUE_DATE, futureDue.toString())
      },
    )
    assertEquals(3, shadowAlarm.scheduledAlarms.size)
    val expectedMin = beforeSnooze + DmzAlertCalculator.SNOOZE_DURATION_MILLIS - 5_000L
    val expectedMax = System.currentTimeMillis() + DmzAlertCalculator.SNOOZE_DURATION_MILLIS + 5_000L
    val snoozeAlarm = shadowAlarm.scheduledAlarms.firstOrNull { alarm ->
      Shadows.shadowOf(alarm.operation).savedIntent.getStringExtra(DmzAlertContract.EXTRA_ALERT_KIND) ==
        DmzAlertKind.SNOOZE.name
    }
    assertNotNull(snoozeAlarm)
    assertTrue(snoozeAlarm!!.triggerAtMs in expectedMin..expectedMax)

    // 3. Pay & Log logs the $80 expense, advances recurring bill +1 month, cancels snooze, and reschedules next cycle
    receiver.onReceive(
      app,
      Intent(DmzAlertContract.ACTION_PAY_AND_LOG).apply {
        putExtra(DmzAlertContract.EXTRA_ITEM_ID, bill.id)
        putExtra(DmzAlertContract.EXTRA_DUE_DATE, futureDue.toString())
      },
    )

    val afterPay = repo.loadSync()
    assertEquals(1, afterPay.transactions.size)
    assertEquals(8_000L, afterPay.transactions.first().amountCents)
    assertEquals(42_000L, afterPay.accounts.first().currentBalanceCents)

    val advancedBill = afterPay.dmzItems.firstOrNull { it.id == bill.id }
    assertNotNull(advancedBill)
    val expectedNextDue = DmzEngine.advanceDate(futureDue, futureDue, 1, DmzIntervalUnit.MONTHS, 1)
    assertEquals(expectedNextDue, advancedBill!!.nextDueDate)

    // Snooze for old cycle was canceled; only the 2 alarms for the new cycle remain scheduled
    assertEquals(2, shadowAlarm.scheduledAlarms.size)

    // Clean up scheduled alarms so other Robolectric tests stay isolated
    DmzAlertScheduler.cancelAlertsForItem(app, bill.id)
  }
}
