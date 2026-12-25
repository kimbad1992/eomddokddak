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
        assertTrue(status.missingAlarmPermissions.isEmpty())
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
        assertEquals(listOf("다른 앱 위에 표시", "배터리 최적화 제외"), status.missingAlarmPermissions)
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
        assertEquals(listOf("정확한 알람 예약"), revokedExact.missingAlarmPermissions)

        val blockedNotif = revokedExact.copy(exactAlarmGranted = true, notificationsEnabled = false)
        assertFalse(blockedNotif.allCoreAlarmPermissionsGranted)
        assertEquals(listOf("알림 표시"), blockedNotif.missingAlarmPermissions)
    }
}
