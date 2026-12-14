package com.autopoweroff.app.ui.main

import android.app.Application
import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.InactivityMode
import com.autopoweroff.app.data.PowerOffMode
import com.autopoweroff.app.data.SettingsRepositoryTest.FakeSettingsRepository
import com.autopoweroff.app.domain.Scheduling
import com.autopoweroff.app.util.RootExecutor
import java.time.DayOfWeek
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainScreenViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakePermissionHelper(
        var accessibility: Boolean = true,
        var batteryOpt: Boolean = true,
        var root: Boolean = false,
        var notifications: Boolean = true
    ) : PermissionHelper {
        override fun isAccessibilityGranted() = accessibility
        override fun isIgnoringBatteryOptimizations() = batteryOpt
        override suspend fun isRootAvailable() = root
        override fun areNotificationsEnabled() = notifications
    }

    private fun vm(repo: FakeSettingsRepository = FakeSettingsRepository(), perms: FakePermissionHelper = FakePermissionHelper()) =
        MainScreenViewModel(Application(), repo, perms, eventLog = null)

    @Before
    fun setUp() = Dispatchers.setMain(testDispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun init_readsPermissions() = runTest(testDispatcher) {
        val viewModel = vm(perms = FakePermissionHelper(accessibility = true, batteryOpt = false, notifications = false))
        advanceUntilIdle()
        val p = viewModel.permissions.value
        assertTrue(p.accessibility)
        assertFalse(p.batteryUnrestricted)
        assertFalse(p.notifications)
        assertFalse(p.rootAvailable)
        assertEquals(RootExecutor.RootStatus.NotAvailable, viewModel.rootStatus.value)
    }

    @Test
    fun actions_updateSettings() = runTest(testDispatcher) {
        val viewModel = vm()
        viewModel.setIdleTimeoutMinutes(45)
        viewModel.setWarningCountdownSeconds(15)
        viewModel.setInactivityMode(InactivityMode.ALWAYS)
        viewModel.setLowBatteryAutoOffEnabled(true)
        viewModel.setLowBatteryThresholdPercent(10)
        viewModel.setScheduledAutoOffEnabled(true)
        viewModel.setScheduledTime(23, 15)
        viewModel.toggleScheduledDay(Scheduling.dayBit(DayOfWeek.SUNDAY))
        viewModel.setWarningSoundEnabled(false)
        viewModel.setPauseDuringMediaOrCall(false)

        val s = viewModel.settings.value
        assertEquals(45, s.idleTimeoutMinutes)
        assertEquals(15, s.warningCountdownSeconds)
        assertEquals(InactivityMode.ALWAYS, s.inactivityMode)
        assertTrue(s.lowBatteryAutoOffEnabled)
        assertEquals(10, s.lowBatteryThresholdPercent)
        assertTrue(s.scheduledAutoOffEnabled)
        assertEquals(23, s.scheduledHour)
        assertEquals(15, s.scheduledMinute)
        assertEquals(AppSettings.ALL_DAYS_MASK xor Scheduling.dayBit(DayOfWeek.SUNDAY), s.scheduledDaysMask)
        assertFalse(s.warningSoundEnabled)
        assertFalse(s.pauseDuringMediaOrCall)
    }

    @Test
    fun blockingIssues_reflectModeRequirements() = runTest(testDispatcher) {
        val viewModel = vm()
        val noAccess = PermissionState(accessibility = false, notifications = true)
        assertEquals(1, viewModel.blockingIssues(AppSettings(), noAccess, RootExecutor.RootStatus.Unknown).size)

        val rootMode = AppSettings(powerOffMode = PowerOffMode.ROOT_SHUTDOWN)
        assertEquals(1, viewModel.blockingIssues(rootMode, noAccess, RootExecutor.RootStatus.Denied("no")).size)
        assertTrue(viewModel.blockingIssues(rootMode, noAccess, RootExecutor.RootStatus.Granted("uid=0")).isEmpty())

        val allGood = PermissionState(accessibility = true, notifications = true)
        assertTrue(viewModel.blockingIssues(AppSettings(), allGood, RootExecutor.RootStatus.Unknown).isEmpty())
        assertEquals(1, viewModel.blockingIssues(AppSettings(), allGood.copy(notifications = false), RootExecutor.RootStatus.Unknown).size)
    }
}
