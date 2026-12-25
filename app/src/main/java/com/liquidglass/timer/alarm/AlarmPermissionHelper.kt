package com.liquidglass.timer.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

data class AlarmPermissionStatus(
    val fullScreenIntentGranted: Boolean,
    val overlayGranted: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val installPackagesGranted: Boolean,
    val isXiaomiHyperOs: Boolean,
    val cameraGranted: Boolean = false,
    val exactAlarmGranted: Boolean = true,
    val notificationsEnabled: Boolean = true
) {
    val coreAlarmGrantedCount: Int
        get() = listOf(
            fullScreenIntentGranted,
            overlayGranted,
            batteryOptimizationIgnored
        ).count { it }

    val coreAlarmTotalCount: Int = 3

    val missingAlarmPermissions: List<String>
        get() = buildList {
            if (!exactAlarmGranted) add("정확한 알람 예약")
            if (!notificationsEnabled) add("알림 표시")
            if (!fullScreenIntentGranted) add("잠금화면 알람")
            if (!overlayGranted) add("다른 앱 위에 표시")
            if (!batteryOptimizationIgnored) add("배터리 최적화 제외")
        }

    val allCoreAlarmPermissionsGranted: Boolean
        get() = coreAlarmGrantedCount == coreAlarmTotalCount && exactAlarmGranted && notificationsEnabled
}

/**
 * Checks and opens system settings for critical alarm wake & auto-update permissions,
 * including Xiaomi HyperOS proprietary popup / autostart permissions.
 */
object AlarmPermissionHelper {

    fun checkStatus(context: Context): AlarmPermissionStatus {
        val fullScreenOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.canUseFullScreenIntent() != false
        } else {
            true
        }

        val overlayOk = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

        val batteryOk = runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)

        val installOk = runCatching {
            context.packageManager.canRequestPackageInstalls()
        }.getOrDefault(false)

        val exactAlarmOk = runCatching {
            val am = context.getSystemService(AlarmManager::class.java)
            am?.canScheduleExactAlarms() != false
        }.getOrDefault(true)

        val notificationsOk = runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.areNotificationsEnabled() != false
        }.getOrDefault(true)

        return AlarmPermissionStatus(
            fullScreenIntentGranted = fullScreenOk,
            overlayGranted = overlayOk,
            batteryOptimizationIgnored = batteryOk,
            installPackagesGranted = installOk,
            isXiaomiHyperOs = isXiaomiDevice(),
            cameraGranted = FrontCameraWakeCapture.hasCameraPermission(context),
            exactAlarmGranted = exactAlarmOk,
            notificationsEnabled = notificationsOk
        )
    }

    fun isXiaomiDevice(): Boolean {
        val brand = Build.BRAND.orEmpty().lowercase()
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        return brand.contains("xiaomi") ||
            brand.contains("redmi") ||
            brand.contains("poco") ||
            manufacturer.contains("xiaomi")
    }

    fun openExactAlarmSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!launchSafely(context, intent)) {
            openAppDetails(context)
        }
    }

    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launchSafely(context, intent)) return
        }
        openAppDetails(context)
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!launchSafely(context, intent)) {
            openAppDetails(context)
        }
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context) {
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchSafely(context, directIntent)) return

        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!launchSafely(context, listIntent)) {
            openAppDetails(context)
        }
    }

    fun openUnknownAppSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!launchSafely(context, intent)) {
            openAppDetails(context)
        }
    }

    fun openHyperOsPopupPermissions(context: Context) {
        val miuiPermIntent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity"
            )
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchSafely(context, miuiPermIntent)) return

        val miuiPermFallback = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchSafely(context, miuiPermFallback)) return

        openAppDetails(context)
    }

    fun openHyperOsAutostartSettings(context: Context) {
        val autoStartIntent = Intent().apply {
            component = ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchSafely(context, autoStartIntent)) return
        openAppDetails(context)
    }

    fun openAppDetails(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        launchSafely(context, intent)
    }

    private fun launchSafely(context: Context, intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
