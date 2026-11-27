package com.zentrix.security.domain

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import java.io.File
import kotlin.math.max

data class DeviceSpeedStats(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val usedRamPercent: Int,
    val isLowMemory: Boolean,
    val totalStorageGb: Float,
    val freeStorageGb: Float,
    val usedStoragePercent: Int,
    val cleanableCacheKb: Long,
    val heavyUserApps: List<Pair<String, String>> // AppName to PackageName
)

data class BoostExecutionResult(
    val clearedCacheKb: Long,
    val trimmedProcessesCount: Int,
    val freedRamMb: Long,
    val afterAvailableRamMb: Long,
    val afterUsedRamPercent: Int
)

/**
 * Reads genuine Android memory and storage telemetry via ActivityManager & StatFs, clears
 * ZENTRIX temporary scan/share caches, and safely trims idle background user processes.
 */
class PerformanceOptimizer(private val context: Context) {

    fun inspectDeviceStats(): DeviceSpeedStats {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamMb = max(1L, memInfo.totalMem / (1024L * 1024L))
        val availRamMb = max(0L, memInfo.availMem / (1024L * 1024L))
        val usedRamPct = (((totalRamMb - availRamMb).toFloat() / totalRamMb.toFloat()) * 100f)
            .toInt()
            .coerceIn(5, 99)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalBytes = stat.totalBytes
        val availBytes = stat.availableBytes
        val totalStorageGb = totalBytes.toFloat() / (1024f * 1024f * 1024f)
        val freeStorageGb = availBytes.toFloat() / (1024f * 1024f * 1024f)
        val usedStoragePct = if (totalBytes > 0L) {
            (((totalBytes - availBytes).toFloat() / totalBytes.toFloat()) * 100f).toInt().coerceIn(1, 99)
        } else {
            50
        }

        val cacheKb = calculateDirectoryBytes(context.cacheDir) / 1024L
        val heavyApps = listUserAppsForCacheCleanup()

        return DeviceSpeedStats(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            usedRamPercent = usedRamPct,
            isLowMemory = memInfo.lowMemory,
            totalStorageGb = totalStorageGb,
            freeStorageGb = freeStorageGb,
            usedStoragePercent = usedStoragePct,
            cleanableCacheKb = cacheKb,
            heavyUserApps = heavyApps
        )
    }

    fun runTurboBoost(): BoostExecutionResult {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val beforeMem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(beforeMem)
        val beforeAvailMb = beforeMem.availMem / (1024L * 1024L)

        // 1. Clean ZENTRIX temp scan, update, and shared APK caches
        val clearedBytes = clearCacheSubdir(File(context.cacheDir, "file_scan")) +
            clearCacheSubdir(File(context.cacheDir, "shared")) +
            clearCacheSubdir(File(context.cacheDir, "updates"))

        // 2. Ask Android ActivityManager to trim safe background cached user processes
        val pm = context.packageManager
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }

        var trimmedCount = 0
        for (app in packages) {
            val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem || app.packageName == context.packageName) continue
            if (app.packageName == "com.bKash.customerapp" || app.packageName == "com.konasl.nagad") continue
            try {
                am.killBackgroundProcesses(app.packageName)
                trimmedCount++
            } catch (_: Exception) {
                // Ignore protected packages cleanly
            }
        }

        System.gc()

        val afterMem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(afterMem)
        val afterTotalMb = max(1L, afterMem.totalMem / (1024L * 1024L))
        val afterAvailMb = max(0L, afterMem.availMem / (1024L * 1024L))
        val afterUsedPct = (((afterTotalMb - afterAvailMb).toFloat() / afterTotalMb.toFloat()) * 100f)
            .toInt()
            .coerceIn(5, 99)

        return BoostExecutionResult(
            clearedCacheKb = clearedBytes / 1024L,
            trimmedProcessesCount = trimmedCount,
            freedRamMb = max(0L, afterAvailMb - beforeAvailMb),
            afterAvailableRamMb = afterAvailMb,
            afterUsedRamPercent = afterUsedPct
        )
    }

    private fun listUserAppsForCacheCleanup(): List<Pair<String, String>> {
        val pm = context.packageManager
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(0)
        }
        val priorityKeywords = listOf("chrome", "facebook", "youtube", "tiktok", "instagram", "whatsapp", "telegram")
        return apps
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || it.packageName == "com.android.chrome" }
            .filter { it.packageName != context.packageName }
            .map { pm.getApplicationLabel(it).toString() to it.packageName }
            .sortedByDescending { (_, pkg) ->
                priorityKeywords.any { pkg.lowercase().contains(it) }
            }
            .take(10)
    }

    private fun calculateDirectoryBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { calculateDirectoryBytes(it) } ?: 0L
    }

    private fun clearCacheSubdir(dir: File): Long {
        if (!dir.exists()) return 0L
        val bytes = calculateDirectoryBytes(dir)
        dir.deleteRecursively()
        return bytes
    }

    fun createStorageSettingsIntent(): Intent =
        Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createAppDetailsIntent(packageName: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
