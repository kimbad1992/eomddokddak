package com.liquidglass.timer.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPermissionStatusTest {

    @Test
    fun allCoreAlarmPermissionsGrantedWhenAllThreeEnabled() {
        val status = AlarmPermissionStatus(
            fullScreenIntentGranted = true,
            overlayGranted = true,
            batteryOptimizationIgnored = true,
            installPackagesGranted = false,
            isXiaomiHyperOs = true
        )
        assertEquals(3, status.coreAlarmGrantedCount)
        assertEquals(3, status.coreAlarmTotalCount)
        assertTrue(status.allCoreAlarmPermissionsGranted)
    }

    @Test
    fun partialCoreAlarmPermissionsCountedAccurately() {
        val status = AlarmPermissionStatus(
            fullScreenIntentGranted = true,
            overlayGranted = false,
            batteryOptimizationIgnored = false,
            installPackagesGranted = true,
            isXiaomiHyperOs = false
        )
        assertEquals(1, status.coreAlarmGrantedCount)
        assertFalse(status.allCoreAlarmPermissionsGranted)
    }

    @Test
    fun revokedExactAlarmOrNotificationsMarksCorePermissionsIncomplete() {
        val revokedExact = AlarmPermissionStatus(
            fullScreenIntentGranted = true,
            overlayGranted = true,
            batteryOptimizationIgnored = true,
            installPackagesGranted = true,
            isXiaomiHyperOs = false,
            exactAlarmGranted = false,
            notificationsEnabled = true
        )
        assertFalse(revokedExact.allCoreAlarmPermissionsGranted)

        val blockedNotif = revokedExact.copy(exactAlarmGranted = true, notificationsEnabled = false)
        assertFalse(blockedNotif.allCoreAlarmPermissionsGranted)
    }
}
