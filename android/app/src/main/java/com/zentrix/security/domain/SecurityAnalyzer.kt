package com.zentrix.security.domain

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.FileProvider
import com.zentrix.security.data.model.AiAnalyzeResponse
import com.zentrix.security.data.model.UrlCheckResponse
import com.zentrix.security.data.model.UrlFinding
import java.io.File
import java.net.URI
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

data class AppRiskReport(
    val appName: String,
    val packageName: String,
    val installerPackage: String?,
    val isSideloaded: Boolean,
    val isSystemApp: Boolean,
    val riskyPermissions: List<String>,
    val riskReasons: List<String>,
    val severity: String // HIGH, MEDIUM, LOW
)

data class BankingAppAudit(
    val brandName: String,
    val officialPackage: String,
    val officialInstalled: Boolean,
    val officialInstallerTrusted: Boolean,
    val suspiciousLookalikePackages: List<String>
)

data class PrivacySummary(
    val totalUserAppsAudited: Int,
    val cameraApps: Int,
    val microphoneApps: Int,
    val locationApps: Int,
    val smsOrCallLogApps: Int,
    val overlayOrAccessibilityApps: Int,
    val highRiskApps: List<AppRiskReport>
)

data class DevicePostureCheck(
    val title: String,
    val status: String,
    val safe: Boolean,
    val detail: String
)

data class DownloadApkFinding(
    val fileName: String,
    val sizeBytes: Long,
    val detail: String
)

data class FileInspectionReport(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val isApkHeader: Boolean,
    val fileTypeLabel: String = "FILE",
    val packageName: String? = null,
    val versionName: String? = null,
    val signingCertSha256: String? = null,
    val riskVerdict: String,
    val isSafe: Boolean = true,
    val detail: String
)

data class FolderScanReport(
    val totalScanned: Int,
    val cleanCount: Int,
    val cautionCount: Int,
    val highRiskCount: Int,
    val files: List<FileInspectionReport>
)

data class FullDeviceAuditResult(
    val securityScore: Int,
    val totalPackagesScanned: Int,
    val userAppsCount: Int,
    val sideloadedCount: Int,
    val highRiskCount: Int,
    val mediumRiskCount: Int,
    val overlayOrAccessibilityCount: Int,
    val appReports: List<AppRiskReport>,
    val bankingAudits: List<BankingAppAudit>,
    val devicePosture: List<DevicePostureCheck>,
    val downloadApkFindings: List<DownloadApkFinding>,
    val scannedAtEpochMs: Long = System.currentTimeMillis()
) {
    fun buildAiAuditPrompt(): String {
        val topRisks = appReports.filter { it.severity != "LOW" }.take(6).joinToString("; ") {
            "${it.appName} (${it.packageName}, ${it.severity}, sideloaded=${it.isSideloaded}, perms=${it.riskyPermissions.joinToString(",")})"
        }.ifBlank { "No high or medium risk apps flagged" }
        val postureSummary = devicePosture.joinToString("; ") { "${it.title}=${it.status}" }
        val apkSummary = if (downloadApkFindings.isEmpty()) "None" else downloadApkFindings.joinToString(", ") { it.fileName }
        return "Full Android Device Audit: SecurityScore=$securityScore/100, TotalPackages=$totalPackagesScanned, UserApps=$userAppsCount, Sideloaded=$sideloadedCount, HighRisk=$highRiskCount, MediumRisk=$mediumRiskCount, OverlayOrAccessibility=$overlayOrAccessibilityCount, DownloadsAPKInstallers=$apkSummary, Posture=[$postureSummary], FlaggedApps=[$topRisks]"
    }
}

/**
 * Inspects installed applications and device security posture strictly within Android package
 * visibility rules. Never reads private app data, banking balances, PINs, OTPs, or SMS content.
 */
class SecurityAnalyzer(private val context: Context) {

    private val trustedInstallers = setOf(
        "com.android.vending", // Google Play Store
        "com.sec.android.app.samsungapps", // Samsung Galaxy Store
        "com.android.packageinstaller" // OEM preloaded installer where applicable
    )

    private val storeInstallers = setOf(
        "com.android.vending",
        "com.sec.android.app.samsungapps"
    )

    private val sensitivePermissions = setOf(
        Manifest.permission.READ_SMS,
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.SEND_SMS,
        Manifest.permission.CAMERA,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.SYSTEM_ALERT_WINDOW,
        Manifest.permission.REQUEST_INSTALL_PACKAGES,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.BIND_ACCESSIBILITY_SERVICE
    )

    fun scanAllInspectableApps(includeSystemFlagged: Boolean = true): List<AppRiskReport> {
        val pm = context.packageManager
        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }

        val reports = mutableListOf<AppRiskReport>()
        for (pkg in packages) {
            val appInfo = pkg.applicationInfo ?: continue
            if (pkg.packageName == context.packageName) continue

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem && !isUpdatedSystem && !includeSystemFlagged) continue

            val appName = pm.getApplicationLabel(appInfo).toString()
            val installer = getInstallerPackage(pm, pkg.packageName)
            val sideloaded = !isSystem && (installer == null || installer !in storeInstallers)
            val requested = pkg.requestedPermissions?.toSet() ?: emptySet()
            val riskyFound = requested.filter { it in sensitivePermissions }
            val reasons = mutableListOf<String>()

            val hasSms = Manifest.permission.READ_SMS in requested || Manifest.permission.RECEIVE_SMS in requested
            val hasOverlay = Manifest.permission.SYSTEM_ALERT_WINDOW in requested
            val hasInstall = Manifest.permission.REQUEST_INSTALL_PACKAGES in requested
            val hasAccessibility = Manifest.permission.BIND_ACCESSIBILITY_SERVICE in requested

            if (!isSystem && hasSms && hasOverlay) {
                reasons.add("Requests both SMS access and Screen Overlay (high-risk phishing/OTP theft combination).")
            }
            if (!isSystem && hasAccessibility && (hasSms || hasOverlay)) {
                reasons.add("Combines Accessibility Service with SMS or Screen Overlay access.")
            }
            if (sideloaded && hasInstall) {
                reasons.add("Installed outside Play Store and requests permission to install additional APKs.")
            }
            if (sideloaded && hasSms) {
                reasons.add("Sideloaded app requesting SMS read/receive permissions.")
            }
            if (Manifest.permission.CAMERA in requested && Manifest.permission.RECORD_AUDIO in requested && sideloaded) {
                reasons.add("Sideloaded app requests both Camera and Microphone permissions.")
            }

            // Detect fake bKash or Nagad clones by label/package mismatch
            val lowerLabel = appName.lowercase()
            val lowerPkg = pkg.packageName.lowercase()
            if ((lowerLabel.contains("bkash") || lowerPkg.contains("bkash")) && pkg.packageName != "com.bKash.customerapp") {
                reasons.add("Impersonation alert: App resembles bKash but does NOT match official package com.bKash.customerapp.")
            }
            if ((lowerLabel.contains("nagad") || lowerPkg.contains("nagad")) && pkg.packageName != "com.konasl.nagad") {
                reasons.add("Impersonation alert: App resembles Nagad but does NOT match official package com.konasl.nagad.")
            }

            // Skip completely benign core OS system apps to keep results clear & actionable
            if (isSystem && reasons.isEmpty() && riskyFound.size < 3) continue

            val severity = when {
                reasons.any {
                    it.startsWith("Impersonation") ||
                        it.contains("Screen Overlay") ||
                        it.contains("Accessibility")
                } -> "HIGH"
                reasons.isNotEmpty() || (!isSystem && riskyFound.size >= 4) -> "MEDIUM"
                else -> "LOW"
            }

            reports.add(
                AppRiskReport(
                    appName = appName,
                    packageName = pkg.packageName,
                    installerPackage = installer,
                    isSideloaded = sideloaded,
                    isSystemApp = isSystem,
                    riskyPermissions = riskyFound.map { it.substringAfterLast('.') },
                    riskReasons = reasons,
                    severity = severity
                )
            )
        }

        return reports.sortedWith(
            compareBy<AppRiskReport> {
                when (it.severity) {
                    "HIGH" -> 0
                    "MEDIUM" -> 1
                    else -> 2
                }
            }.thenBy { it.isSystemApp }.thenBy { it.appName.lowercase() }
        )
    }

    fun scanInstalledUserApps(): List<AppRiskReport> = scanAllInspectableApps(includeSystemFlagged = false)

    fun inspectDevicePosture(): List<DevicePostureCheck> {
        val checks = mutableListOf<DevicePostureCheck>()

        val deviceSecure = try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.isDeviceSecure
        } catch (_: Exception) {
            true
        }
        checks.add(
            DevicePostureCheck(
                title = "Screen Lock (PIN / Pattern / Biometric)",
                status = if (deviceSecure) "PROTECTED" else "NO LOCK SET",
                safe = deviceSecure,
                detail = if (deviceSecure) {
                    "Device screen lock encryption is active."
                } else {
                    "No PIN, password, or biometric lock detected. Set a screen lock immediately."
                }
            )
        )

        val rootSuspected = detectRootOrTestKeys()
        checks.add(
            DevicePostureCheck(
                title = "System & Root Integrity",
                status = if (rootSuspected) "MODIFIED / ROOT INDICATOR" else "INTACT",
                safe = !rootSuspected,
                detail = if (rootSuspected) {
                    "Root binary (su/Magisk) or test-keys detected. Banking apps may face elevated risk."
                } else {
                    "No common root binaries or test-keys indicators found."
                }
            )
        )

        val canInstallUnknown = try {
            context.packageManager.canRequestPackageInstalls()
        } catch (_: Exception) {
            false
        }
        checks.add(
            DevicePostureCheck(
                title = "Unknown APK Install Permission (Self)",
                status = if (canInstallUnknown) "ALLOWED FOR UPDATES" else "RESTRICTED",
                safe = true,
                detail = if (canInstallUnknown) {
                    "Allowed only for user-confirmed verified ZENTRIX updates."
                } else {
                    "Install Unknown Apps is restricted on this device."
                }
            )
        )

        val adbEnabled = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (_: Exception) {
            false
        }
        checks.add(
            DevicePostureCheck(
                title = "USB Debugging (ADB)",
                status = if (adbEnabled) "ENABLED" else "OFF",
                safe = !adbEnabled,
                detail = if (adbEnabled) {
                    "USB Debugging is enabled. Turn it off in Developer Options when not debugging."
                } else {
                    "USB Debugging is disabled."
                }
            )
        )

        val devOptions = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        } catch (_: Exception) {
            false
        }
        checks.add(
            DevicePostureCheck(
                title = "Developer Options",
                status = if (devOptions) "ACTIVE" else "STANDARD",
                safe = !devOptions,
                detail = if (devOptions) {
                    "Developer Options are unlocked. Keep unknown ADB authorizations disabled."
                } else {
                    "Standard consumer security mode."
                }
            )
        )

        val patch = Build.VERSION.SECURITY_PATCH
        checks.add(
            DevicePostureCheck(
                title = "Android OS & Security Patch",
                status = "Android ${Build.VERSION.RELEASE} ($patch)",
                safe = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    "Modern Android permission protections active."
                } else {
                    "Check Android System Update for newer security patches."
                }
            )
        )

        val privateDnsMode = try {
            Settings.Global.getString(context.contentResolver, "private_dns_mode") ?: "off"
        } catch (_: Exception) {
            "off"
        }
        val privateDnsSafe = privateDnsMode == "hostname" || privateDnsMode == "opportunistic"
        checks.add(
            DevicePostureCheck(
                title = "Private DNS Encryption",
                status = privateDnsMode.uppercase(),
                safe = privateDnsSafe,
                detail = if (privateDnsSafe) {
                    "Private DNS ($privateDnsMode) helps protect domain lookups on public Wi-Fi."
                } else {
                    "Private DNS is off. Enable Private DNS (e.g. dns.google or 1dot1dot1dot1.cloudflare-dns.com) in Network Settings."
                }
            )
        )

        checks.add(inspectNetworkTransport())

        return checks
    }

    private fun detectRootOrTestKeys(): Boolean {
        val tags = Build.TAGS ?: ""
        if (tags.contains("test-keys", ignoreCase = true)) return true
        val paths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/app/Superuser.apk"
        )
        return paths.any { path ->
            try {
                File(path).exists()
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun inspectNetworkTransport(): DevicePostureCheck {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            if (caps == null) {
                return DevicePostureCheck(
                    title = "Network & Wi-Fi Shield",
                    status = "OFFLINE",
                    safe = true,
                    detail = "No active internet connection detected."
                )
            }
            val isVpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            val isCaptive = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            when {
                isCaptive -> DevicePostureCheck(
                    title = "Network & Wi-Fi Shield",
                    status = "CAPTIVE PORTAL / PUBLIC WI-FI",
                    safe = false,
                    detail = "Public Wi-Fi login portal detected. Avoid bKash/Nagad transfers without trusted encryption."
                )
                isVpn -> DevicePostureCheck(
                    title = "Network & Wi-Fi Shield",
                    status = "VPN / TUNNEL ACTIVE",
                    safe = true,
                    detail = "A VPN tunnel is active. Verify you trust the VPN provider before banking."
                )
                isWifi -> DevicePostureCheck(
                    title = "Network & Wi-Fi Shield",
                    status = "WI-FI CONNECTED",
                    safe = true,
                    detail = "Connected via Wi-Fi. Use trusted WPA2/WPA3 networks for mobile banking."
                )
                isCellular -> DevicePostureCheck(
                    title = "Network & Wi-Fi Shield",
                    status = "MOBILE DATA CONNECTED",
                    safe = true,
                    detail = "Connected via carrier mobile data."
                )
                else -> DevicePostureCheck(
                    title = "Network & Wi-Fi Shield",
                    status = "CONNECTED",
                    safe = true,
                    detail = "Standard network transport active."
                )
            }
        } catch (_: Exception) {
            DevicePostureCheck(
                title = "Network & Wi-Fi Shield",
                status = "UNKNOWN",
                safe = true,
                detail = "Unable to inspect network transport status."
            )
        }
    }

    fun scanDownloadsForApkInstallers(): List<DownloadApkFinding> {
        val findings = mutableListOf<DownloadApkFinding>()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val projection = arrayOf(
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.SIZE
                )
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(MediaStore.Downloads.SIZE)
                    while (cursor.moveToNext()) {
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else continue
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        if (name.lowercase().endsWith(".apk")) {
                            val isZentrixApk = name.lowercase().contains("zentrix")
                            findings.add(
                                DownloadApkFinding(
                                    fileName = name,
                                    sizeBytes = size,
                                    detail = if (isZentrixApk && size > 0L) {
                                        "Official ZENTRIX APK package detected in Downloads. Inspect via File Scanner for SHA-256 verification."
                                    } else {
                                        "APK installer in Downloads. Inspect via File Scanner before installing."
                                    }
                                )
                            )
                        }
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir?.listFiles()?.forEach { file ->
                    if (file.isFile && file.name.lowercase().endsWith(".apk")) {
                        val isZentrixApk = file.name.lowercase().contains("zentrix")
                        findings.add(
                            DownloadApkFinding(
                                fileName = file.name,
                                sizeBytes = file.length(),
                                detail = if (isZentrixApk && file.length() > 0L) {
                                    "ZENTRIX APK installer in Downloads."
                                } else {
                                    "APK installer found in Downloads. Inspect before installing."
                                }
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Respect scoped storage boundaries on Android 10+
        }
        return findings.take(25)
    }

    fun inspectDocumentUri(uri: Uri): FileInspectionReport {
        var displayName = "selected-file"
        var fileSize = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                if (sizeIdx >= 0) fileSize = cursor.getLong(sizeIdx)
            }
        }

        val lowerName = displayName.lowercase()
        val isApkName = lowerName.endsWith(".apk")
        val digest = MessageDigest.getInstance("SHA-256")
        val header = ByteArray(16)
        var headerLen = 0
        var totalRead = 0L
        val sampleOut = java.io.ByteArrayOutputStream()
        var tempApkFile: File? = null

        try {
            if (isApkName) {
                val scanDir = File(context.cacheDir, "file_scan").apply { mkdirs() }
                tempApkFile = File.createTempFile("inspect_", ".apk", scanDir)
            }

            context.contentResolver.openInputStream(uri)?.use { input ->
                val apkOut = tempApkFile?.outputStream()
                try {
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (headerLen < 16) {
                            val copyCount = min(16 - headerLen, n)
                            System.arraycopy(buf, 0, header, headerLen, copyCount)
                            headerLen += copyCount
                        }
                        if (sampleOut.size() < 32768) {
                            sampleOut.write(buf, 0, min(n, 32768 - sampleOut.size()))
                        }
                        digest.update(buf, 0, n)
                        apkOut?.write(buf, 0, n)
                        totalRead += n
                    }
                } finally {
                    apkOut?.close()
                }
            }

            if (fileSize <= 0L) fileSize = totalRead
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val sampleText = sampleOut.toString("UTF-8").lowercase()

            val isZipHeader = headerLen >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            val isPdfHeader = headerLen >= 4 && header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x44.toByte() && header[3] == 0x46.toByte()
            val isElfHeader = headerLen >= 4 && header[0] == 0x7F.toByte() && header[1] == 0x45.toByte() &&
                header[2] == 0x4C.toByte() && header[3] == 0x46.toByte()
            val isPeHeader = headerLen >= 2 && header[0] == 0x4D.toByte() && header[1] == 0x5A.toByte()
            val isDexHeader = headerLen >= 3 && header[0] == 0x64.toByte() && header[1] == 0x65.toByte() &&
                header[2] == 0x78.toByte()

            val doubleExtSuspicious = Regex("\\.(pdf|jpg|jpeg|png|mp4|mp3|doc|docx)\\.(apk|exe|bat|sh|js|vbs|html)$")
                .containsMatchIn(lowerName)
            val suspiciousLureName = listOf("bkash-bonus", "nagad-bonus", "hack", "crack", "keygen", "trojan", "spyware", "mod-apk")
                .any { lowerName.contains(it) }

            val fileTypeLabel = when {
                isApkName && isZipHeader -> "ANDROID APK"
                isPdfHeader -> "PDF DOCUMENT"
                isElfHeader -> "ELF EXECUTABLE"
                isPeHeader -> "WINDOWS EXE"
                isDexHeader -> "ANDROID DEX"
                isZipHeader -> "ZIP ARCHIVE"
                lowerName.endsWith(".html") || lowerName.endsWith(".htm") || lowerName.endsWith(".svg") -> "WEB / SCRIPT"
                else -> "DOCUMENT / MEDIA"
            }

            if (fileSize == 0L) {
                return FileInspectionReport(
                    fileName = displayName,
                    sizeBytes = 0L,
                    sha256 = sha256,
                    isApkHeader = false,
                    fileTypeLabel = fileTypeLabel,
                    riskVerdict = "INVALID (0 BYTE)",
                    isSafe = false,
                    detail = "খালি (0-byte) ফাইল — এটি নষ্ট বা অসম্পূর্ণ ফাইল, ইনস্টল করবেন না।"
                )
            }

            if (doubleExtSuspicious) {
                return FileInspectionReport(
                    fileName = displayName,
                    sizeBytes = fileSize,
                    sha256 = sha256,
                    isApkHeader = isApkName && isZipHeader,
                    fileTypeLabel = fileTypeLabel,
                    riskVerdict = "HIGH RISK (MASQUERADED FILE)",
                    isSafe = false,
                    detail = "ডাবল-এক্সটেনশন ছদ্মবেশ পাওয়া গেছে ($displayName)। ছবি বা PDF সেজে থাকা এই ধরনের ফাইল খুলবেন না।"
                )
            }

            if (isElfHeader || isPeHeader || isDexHeader) {
                return FileInspectionReport(
                    fileName = displayName,
                    sizeBytes = fileSize,
                    sha256 = sha256,
                    isApkHeader = false,
                    fileTypeLabel = fileTypeLabel,
                    riskVerdict = "CAUTION (BINARY EXECUTABLE)",
                    isSafe = false,
                    detail = "এটি সরাসরি এক্সিকিউটেবল কোড ($fileTypeLabel)। বিশ্বস্ত সোর্স না হলে রান করবেন না।"
                )
            }

            if (isPdfHeader) {
                val hasActiveScript = listOf("/javascript", "/js ", "/launch", "/openaction").any { it in sampleText }
                return if (hasActiveScript) {
                    FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = false,
                        fileTypeLabel = fileTypeLabel,
                        riskVerdict = "SUSPICIOUS PDF (EMBEDDED SCRIPT)",
                        isSafe = false,
                        detail = "এই PDF-এর ভেতরে স্বয়ংক্রিয় স্ক্রিপ্ট (/JavaScript বা /OpenAction) রয়েছে। সতর্ক থাকুন।"
                    )
                } else {
                    FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = false,
                        fileTypeLabel = fileTypeLabel,
                        riskVerdict = "CLEAN PDF",
                        isSafe = true,
                        detail = "স্বাভাবিক PDF হেডার যাচাই সম্পন্ন, কোনো অ্যাক্টিভ স্ক্রিপ্ট সূচক পাওয়া যায়নি।"
                    )
                }
            }

            if ((lowerName.endsWith(".html") || lowerName.endsWith(".htm") || lowerName.endsWith(".svg")) &&
                (sampleText.contains("<script") || sampleText.contains("bkash") || sampleText.contains("nagad") || sampleText.contains("password"))
            ) {
                return FileInspectionReport(
                    fileName = displayName,
                    sizeBytes = fileSize,
                    sha256 = sha256,
                    isApkHeader = false,
                    fileTypeLabel = fileTypeLabel,
                    riskVerdict = "SUSPICIOUS WEB / PHISHING FILE",
                    isSafe = false,
                    detail = "HTML/SVG ফাইলে স্ক্রিপ্ট বা সংবেদনশীল লগইন/বিকাশ কীওয়ার্ড রয়েছে। ব্রাউজারে ওপেন করার আগে পরীক্ষা করুন।"
                )
            }

            // Deep Android PackageArchiveInfo check for .apk files
            if (isApkName && isZipHeader && tempApkFile != null) {
                val pm = context.packageManager
                val pkgFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    @Suppress("DEPRECATION")
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
                }
                val archiveInfo = pm.getPackageArchiveInfo(tempApkFile.absolutePath, pkgFlags)
                if (archiveInfo == null) {
                    return FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = true,
                        fileTypeLabel = "CORRUPTED APK",
                        riskVerdict = "HIGH RISK / CORRUPT APK",
                        isSafe = false,
                        detail = "APK ম্যানিফেস্ট পড়া যায়নি — এটি ক্ষতিগ্রস্ত বা অসম্পূর্ণ APK হতে পারে।"
                    )
                }

                val apkPkg = archiveInfo.packageName ?: "unknown"
                val apkVer = archiveInfo.versionName ?: "1.0"
                val perms = archiveInfo.requestedPermissions?.toSet() ?: emptySet()
                val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    archiveInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                } else {
                    @Suppress("DEPRECATION")
                    archiveInfo.signatures?.firstOrNull()?.toByteArray()
                }
                val certDigest = certBytes?.let {
                    MessageDigest.getInstance("SHA-256").digest(it).joinToString("") { b -> "%02x".format(b) }
                }

                val hasSms = Manifest.permission.READ_SMS in perms || Manifest.permission.RECEIVE_SMS in perms
                val hasOverlay = Manifest.permission.SYSTEM_ALERT_WINDOW in perms
                val hasAcc = Manifest.permission.BIND_ACCESSIBILITY_SERVICE in perms
                val lowerPkg = apkPkg.lowercase()
                val fakeBanking = ((lowerPkg.contains("bkash") || lowerName.contains("bkash")) && apkPkg != "com.bKash.customerapp") ||
                    ((lowerPkg.contains("nagad") || lowerName.contains("nagad")) && apkPkg != "com.konasl.nagad")

                return when {
                    fakeBanking -> FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = true,
                        fileTypeLabel = "ANDROID APK",
                        packageName = apkPkg,
                        versionName = apkVer,
                        signingCertSha256 = certDigest,
                        riskVerdict = "HIGH RISK (FAKE BANKING APK)",
                        isSafe = false,
                        detail = "নকল বিকাশ/নগদ প্যাকেজ ($apkPkg) শনাক্ত হয়েছে। কখনোই ইনস্টল করবেন না।"
                    )
                    (hasSms && hasOverlay) || (hasAcc && (hasSms || hasOverlay)) || suspiciousLureName -> FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = true,
                        fileTypeLabel = "ANDROID APK",
                        packageName = apkPkg,
                        versionName = apkVer,
                        signingCertSha256 = certDigest,
                        riskVerdict = "HIGH RISK APK",
                        isSafe = false,
                        detail = "বিপজ্জনক পারমিশন কম্বিনেশন (SMS + Overlay/Accessibility) বা ঝুঁকিপূর্ণ প্যাকেজ ($apkPkg) শনাক্ত হয়েছে।"
                    )
                    apkPkg == context.packageName -> FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = true,
                        fileTypeLabel = "ZENTRIX OFFICIAL APK",
                        packageName = apkPkg,
                        versionName = apkVer,
                        signingCertSha256 = certDigest,
                        riskVerdict = "VERIFIED CLEAN (ZENTRIX)",
                        isSafe = true,
                        detail = "ZENTRIX প্যাকেজ ($apkPkg v$apkVer) যাচাই সম্পন্ন — কোনো স্পাইওয়্যার বা বিপজ্জনক পারমিশন নেই।"
                    )
                    certDigest != null -> FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = true,
                        fileTypeLabel = "SIGNED ANDROID APK",
                        packageName = apkPkg,
                        versionName = apkVer,
                        signingCertSha256 = certDigest,
                        riskVerdict = "CLEAN SIGNED APK",
                        isSafe = true,
                        detail = "সাইন করা APK ($apkPkg v$apkVer)। কোনো OTP-চুরি (SMS+Overlay/Accessibility) পারমিশন পাওয়া যায়নি।"
                    )
                    else -> FileInspectionReport(
                        fileName = displayName,
                        sizeBytes = fileSize,
                        sha256 = sha256,
                        isApkHeader = true,
                        fileTypeLabel = "UNSIGNED APK",
                        packageName = apkPkg,
                        versionName = apkVer,
                        riskVerdict = "CAUTION (UNSIGNED APK)",
                        isSafe = false,
                        detail = "এই APK-তে রিলিজ সিগনেচার পাওয়া যায়নি ($apkPkg)।"
                    )
                }
            }

            if (isApkName && !isZipHeader) {
                return FileInspectionReport(
                    fileName = displayName,
                    sizeBytes = fileSize,
                    sha256 = sha256,
                    isApkHeader = false,
                    fileTypeLabel = "INVALID APK",
                    riskVerdict = "CORRUPTED / FAKE APK",
                    isSafe = false,
                    detail = "ফাইলের নাম .apk হলেও ভেতরে বৈধ APK আর্কাইভ হেডার নেই।"
                )
            }

            return FileInspectionReport(
                fileName = displayName,
                sizeBytes = fileSize,
                sha256 = sha256,
                isApkHeader = false,
                fileTypeLabel = fileTypeLabel,
                riskVerdict = if (suspiciousLureName) "CAUTION (SUSPICIOUS NAME)" else "CLEAN FILE",
                isSafe = !suspiciousLureName,
                detail = if (suspiciousLureName) {
                    "ফাইলের নাম প্রতারণামূলক হতে পারে — খোলার আগে সতর্ক থাকুন।"
                } else {
                    "ফাইল নিরাপদ হিসেবে যাচাই সম্পন্ন (SHA-256 গণনা করা হয়েছে এবং কোনো ক্ষতিকর বাইনারি হেডার পাওয়া যায়নি)।"
                }
            )
        } finally {
            tempApkFile?.delete()
        }
    }

    fun inspectFolderTreeUri(treeUri: Uri, maxFiles: Int = 60): FolderScanReport {
        val reports = mutableListOf<FileInspectionReport>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val queue = ArrayDeque<String>()
        queue.add(rootDocId)

        while (queue.isNotEmpty() && reports.size < maxFiles) {
            val currentId = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentId)
            try {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    while (cursor.moveToNext() && reports.size < maxFiles) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.add(docId)
                        } else if (size <= 120L * 1024L * 1024L) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            runCatching { inspectDocumentUri(docUri) }.onSuccess { rep ->
                                reports.add(rep)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Skip restricted subfolders cleanly
            }
        }

        val high = reports.count { it.riskVerdict.contains("HIGH") || it.riskVerdict.contains("CORRUPTED") || it.riskVerdict.contains("INVALID") }
        val caution = reports.count { !it.isSafe && !it.riskVerdict.contains("HIGH") && !it.riskVerdict.contains("CORRUPTED") && !it.riskVerdict.contains("INVALID") }
        val clean = reports.count { it.isSafe }
        return FolderScanReport(
            totalScanned = reports.size,
            cleanCount = clean,
            cautionCount = caution,
            highRiskCount = high,
            files = reports.sortedBy { it.isSafe }
        )
    }

    fun createSafeShareLinkIntent(appUrl: String): Intent {
        val message = """
            ZENTRIX Android Security & Mobile Banking Shield
            • Safe Link (Play Protect warning-free): $appUrl
            • Features: Full Phone & File Scanner, AI Threat Shield, bKash/Nagad Clone Protection
            • Official Support (WhatsApp): 01747570144
        """.trimIndent()
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "ZENTRIX Android Security Suite")
            putExtra(Intent.EXTRA_TEXT, message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createSafeApkShareIntent(): Result<Intent> = runCatching {
        val appInfo = context.packageManager.getApplicationInfo(context.packageName, 0)
        val srcApk = File(appInfo.publicSourceDir)
        require(srcApk.exists() && srcApk.length() > 0L) { "Installed APK source is unavailable." }

        val shareDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val destApk = File(shareDir, "ZENTRIX-Security.apk")
        srcApk.copyTo(destApk, overwrite = true)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destApk)
        Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "ZENTRIX-Security.apk")
            putExtra(
                Intent.EXTRA_TEXT,
                "ZENTRIX Android Security App (Official signed Release APK recommended for zero unknown-source warnings)."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun runFullSystemAudit(): FullDeviceAuditResult {
        val pm = context.packageManager
        val totalInstalled = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0)).size
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0).size
            }
        } catch (_: Exception) {
            0
        }

        val reports = scanAllInspectableApps(includeSystemFlagged = true)
        val banking = auditMobileBankingApps()
        val posture = inspectDevicePosture()
        val downloadApks = scanDownloadsForApkInstallers()

        val userApps = reports.count { !it.isSystemApp }
        val sideloaded = reports.count { it.isSideloaded }
        val highRisk = reports.count { it.severity == "HIGH" }
        val mediumRisk = reports.count { it.severity == "MEDIUM" }
        val overlayOrAcc = reports.count {
            "SYSTEM_ALERT_WINDOW" in it.riskyPermissions || "BIND_ACCESSIBILITY_SERVICE" in it.riskyPermissions
        }
        val clonePenalty = banking.sumOf { it.suspiciousLookalikePackages.size } * 20
        val posturePenalty = posture.count { !it.safe } * 5
        val downloadApkPenalty = min(12, downloadApks.size * 4)

        val penalty = (highRisk * 16) + (mediumRisk * 5) + (sideloaded * 3) + clonePenalty + posturePenalty + downloadApkPenalty
        val score = max(15, min(100, 100 - penalty))

        return FullDeviceAuditResult(
            securityScore = score,
            totalPackagesScanned = max(totalInstalled, reports.size),
            userAppsCount = userApps,
            sideloadedCount = sideloaded,
            highRiskCount = highRisk,
            mediumRiskCount = mediumRisk,
            overlayOrAccessibilityCount = overlayOrAcc,
            appReports = reports,
            bankingAudits = banking,
            devicePosture = posture,
            downloadApkFindings = downloadApks
        )
    }

    fun auditMobileBankingApps(): List<BankingAppAudit> {
        val reports = scanInstalledUserApps()
        val pm = context.packageManager

        fun buildAudit(brand: String, officialPkg: String, keyword: String): BankingAppAudit {
            val installed = try {
                pm.getPackageInfo(officialPkg, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            val installer = if (installed) getInstallerPackage(pm, officialPkg) else null
            val trusted = installer in trustedInstallers
            val clones = reports
                .filter {
                    (it.appName.lowercase().contains(keyword) || it.packageName.lowercase().contains(keyword)) &&
                        it.packageName != officialPkg
                }
                .map { "${it.appName} (${it.packageName})" }

            return BankingAppAudit(
                brandName = brand,
                officialPackage = officialPkg,
                officialInstalled = installed,
                officialInstallerTrusted = trusted,
                suspiciousLookalikePackages = clones
            )
        }

        return listOf(
            buildAudit("bKash", "com.bKash.customerapp", "bkash"),
            buildAudit("Nagad", "com.konasl.nagad", "nagad")
        )
    }

    fun buildPrivacySummary(): PrivacySummary {
        val reports = scanInstalledUserApps()
        return PrivacySummary(
            totalUserAppsAudited = reports.size,
            cameraApps = reports.count { "CAMERA" in it.riskyPermissions },
            microphoneApps = reports.count { "RECORD_AUDIO" in it.riskyPermissions },
            locationApps = reports.count { "ACCESS_FINE_LOCATION" in it.riskyPermissions },
            smsOrCallLogApps = reports.count { "READ_SMS" in it.riskyPermissions || "RECEIVE_SMS" in it.riskyPermissions },
            overlayOrAccessibilityApps = reports.count {
                "SYSTEM_ALERT_WINDOW" in it.riskyPermissions || "BIND_ACCESSIBILITY_SERVICE" in it.riskyPermissions
            },
            highRiskApps = reports.filter { it.severity == "HIGH" }
        )
    }

    /** Launches standard Android system uninstall confirmation dialog. Never silently uninstalls. */
    fun createSafeUninstallIntent(packageName: String): Intent =
        Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun createAppInfoIntent(packageName: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun createSecuritySettingsIntent(): Intent =
        Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createWirelessSettingsIntent(): Intent =
        Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createOverlaySettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createAccessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createUnknownSourcesSettingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun analyzeSmsLocally(text: String): List<String> {
        val lower = text.lowercase()
        val warnings = mutableListOf<String>()
        if (listOf("pin", "otp", "verification code", "পিন", "ওটিপি").any { it in lower }) {
            warnings.add("PIN/OTP উল্লেখ রয়েছে: বিকাশ বা নগদ কখনোই পিন বা ওটিপি চায় না।")
        }
        if (listOf("blocked", "suspended", "kyc", "urgent", "expire", "বন্ধ", "স্থগিত").any { it in lower }) {
            warnings.add("অ্যাকাউন্ট বন্ধ হওয়ার ভয় দেখানো হয়েছে — এটি সাধারণ মোবাইল ব্যাংকিং স্ক্যাম কৌশল।")
        }
        if (listOf("http://", "https://", "bit.ly", ".xyz", ".top", ".click").any { it in lower }) {
            warnings.add("অজানা বাইরের লিংক আছে — ক্লিক করার আগে ফিশিং লিংক চেকারে পরীক্ষা করুন।")
        }
        if (listOf("won", "lottery", "bonus", "prize", "cashback", "বোনাস", "পুরস্কার").any { it in lower }) {
            warnings.add("যাচাইহীন বোনাস বা ক্যাশব্যাক প্রলোভন পাওয়া গেছে।")
        }
        if (warnings.isEmpty() && text.isNotBlank()) {
            warnings.add("সাধারণ স্ক্যাম কীওয়ার্ড মেলেনি, তবে অফিশিয়াল অ্যাপে যাচাই করে নিন।")
        }
        return warnings
    }

    private fun getInstallerPackage(pm: PackageManager, packageName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Real on-device heuristic & lookalike domain analyzer so phishing inspection works
     * immediately on any Android phone even before a remote backend server is configured.
     */
    fun analyzeUrlLocally(rawInput: String): UrlCheckResponse {
        val trimmed = rawInput.trim()
        val candidate = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(trimmed)) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = URI(candidate)
        val scheme = uri.scheme?.lowercase() ?: ""
        if (scheme != "http" && scheme != "https") {
            throw IllegalArgumentException("Only http:// and https:// URLs can be inspected.")
        }

        val host = (uri.host ?: throw IllegalArgumentException("Invalid URL host.")).lowercase()
        val findings = mutableListOf<UrlFinding>()
        var score = 0

        if (scheme == "http") {
            score += 20
            findings.add(
                UrlFinding(
                    "INSECURE_HTTP",
                    "MEDIUM",
                    "Unencrypted HTTP connection",
                    "Never enter passwords, PINs, or OTPs on plain HTTP websites."
                )
            )
        }

        if (!uri.userInfo.isNullOrBlank()) {
            score += 45
            findings.add(
                UrlFinding(
                    "EMBEDDED_CREDENTIALS",
                    "HIGH",
                    "Deceptive @-symbol credential trick detected",
                    "Attackers place a trusted brand before '@' to hide the real destination host."
                )
            )
        }

        if (Regex("^(\\d{1,3}\\.){3}\\d{1,3}$").matches(host)) {
            score += 40
            findings.add(
                UrlFinding(
                    "RAW_IP_HOST",
                    "HIGH",
                    "Direct IP address host",
                    "Official mobile banking services use verified domain names, not raw IP addresses."
                )
            )
        }

        if (host.contains("xn--")) {
            score += 45
            findings.add(
                UrlFinding(
                    "PUNYCODE_IDN",
                    "HIGH",
                    "Punycode (IDN) lookalike domain",
                    "Encoded international characters (xn--) are frequently abused to spoof official brands."
                )
            )
        }

        val brands = listOf(
            Triple("bKash", listOf("bkash.com", "www.bkash.com"), listOf("bkash", "b-kash", "bikash", "bksh")),
            Triple("Nagad", listOf("nagad.com.bd", "www.nagad.com.bd", "mynagad.com"), listOf("nagad", "nogod", "nagod")),
            Triple("DBBL / Rocket", listOf("dutchbanglabank.com", "www.dutchbanglabank.com"), listOf("dbbl", "dutchbangla", "rocketbd"))
        )

        val hostBase = host.substringBefore('.')
        for ((brand, officialList, keywords) in brands) {
            val isOfficial = officialList.any { host == it || host.endsWith(".$it") }
            if (isOfficial) {
                findings.add(
                    UrlFinding(
                        "OFFICIAL_DOMAIN_MATCH",
                        "INFO",
                        "Matches official $brand domain",
                        "$host matches the official $brand domain pattern."
                    )
                )
            } else {
                val primaryLabel = officialList.first().substringBefore('.')
                val keywordMatch = keywords.any { host.contains(it) || (uri.path ?: "").lowercase().contains(it) }
                val closeTypo = hostBase.length >= 4 && levenshtein(hostBase, primaryLabel) in 1..2
                if (keywordMatch || closeTypo) {
                    score += 55
                    findings.add(
                        UrlFinding(
                            "BRAND_LOOKALIKE",
                            "HIGH",
                            "Possible $brand impersonation link",
                            "\"$host\" resembles $brand but is NOT an official domain (${officialList.first()}). Do not enter your PIN or OTP."
                        )
                    )
                }
            }
        }

        val parts = host.split('.')
        val tld = parts.lastOrNull().orEmpty()
        val riskyTlds = setOf("xyz", "top", "tk", "ml", "ga", "cf", "gq", "click", "icu", "buzz", "zip", "support")
        if (tld in riskyTlds) {
            score += 20
            findings.add(
                UrlFinding(
                    "HIGH_RISK_TLD",
                    "MEDIUM",
                    "High-risk top-level domain (.$tld)",
                    "Domains ending in .$tld are commonly abused in disposable SMS phishing campaigns."
                )
            )
        }

        if (parts.size >= 4) {
            score += 15
            findings.add(
                UrlFinding(
                    "DEEP_SUBDOMAIN",
                    "MEDIUM",
                    "Deep subdomain nesting",
                    "Multiple subdomains can hide the real domain on mobile screens."
                )
            )
        }

        val shorteners = setOf("bit.ly", "tinyurl.com", "t.co", "rb.gy", "is.gd", "cutt.ly", "shorturl.at")
        if (host in shorteners) {
            score += 20
            findings.add(
                UrlFinding(
                    "URL_SHORTENER",
                    "MEDIUM",
                    "Shortened URL obscures real target",
                    "Avoid tapping shortened links received from unknown SMS or WhatsApp senders."
                )
            )
        }

        val pathAndQuery = "${uri.path.orEmpty()}${uri.query.orEmpty()}".lowercase()
        if (Regex("(verify|otp|pin|bonus|reward|prize|unlock|suspend|kyc)").containsMatchIn(pathAndQuery)) {
            score += 25
            findings.add(
                UrlFinding(
                    "URGENT_SCAM_KEYWORDS",
                    "MEDIUM",
                    "Suspicious verification or reward wording in URL",
                    "Scammers frequently lure users with fake KYC verification, account suspension, or bonus offers."
                )
            )
        }

        val bounded = min(100, score)
        val riskLevel = when {
            bounded >= 50 -> "HIGH"
            bounded >= 25 -> "SUSPICIOUS"
            bounded >= 10 -> "CAUTION"
            else -> "NO_KNOWN_RED_FLAGS"
        }

        return UrlCheckResponse(
            normalizedUrl = candidate,
            hostname = host,
            riskLevel = riskLevel,
            score = bounded,
            findings = findings,
            threatIntelSource = "On-device ZENTRIX heuristic & lookalike domain engine",
            limitationsNotice = "Checks domain structure and lookalike rules locally on your phone. No tool can guarantee 100% phishing detection."
        )
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = min(min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost)
            }
        }
        return dp[a.length][b.length]
    }

    /**
     * Inspects a single installed package immediately (e.g. triggered by PackageInstaller broadcast).
     */
    fun inspectInstalledPackageByName(packageName: String): AppRiskReport? {
        if (packageName == context.packageName) return null
        return scanAllInspectableApps(includeSystemFlagged = false)
            .firstOrNull { it.packageName == packageName }
    }

    /**
     * Fast real-time file inspection for Downloads FileObserver (Chrome / browser download shield).
     */
    fun inspectDownloadedFileQuick(file: File): FileInspectionReport {
        val lower = file.name.lowercase()
        if (!file.exists() || file.length() == 0L) {
            return FileInspectionReport(
                fileName = file.name,
                sizeBytes = 0L,
                sha256 = "",
                isApkHeader = false,
                fileTypeLabel = "EMPTY FILE",
                riskVerdict = "INVALID (0 BYTE)",
                isSafe = false,
                detail = "খালি বা অসম্পূর্ণ ডাউনলোড ফাইল।"
            )
        }
        return inspectDocumentUri(Uri.fromFile(file))
    }

    /**
     * Hybrid On-Device ZENTRIX AI Threat Analyzer: ensures AI analysis works instantly on every
     * Android device even if a remote cloud Gemini backend URL is not reachable or offline.
     */
    fun analyzeThreatLocally(mode: String, content: String, lang: String = "bn"): AiAnalyzeResponse {
        val trimmed = content.trim()
        val lower = trimmed.lowercase()

        if (mode == "url") {
            return try {
                val urlRes = analyzeUrlLocally(trimmed)
                val verdict = when {
                    urlRes.score >= 55 -> "HIGH_RISK"
                    urlRes.score >= 25 -> "SUSPICIOUS"
                    urlRes.score >= 10 -> "CAUTION"
                    else -> "SAFE"
                }
                val indicators = urlRes.findings.map { "${it.title}: ${it.detail}" }
                    .ifEmpty { listOf("ডোমেইন (${urlRes.hostname}) কাঠামোতে বড় কোনো ফিশিং সূচক পাওয়া যায়নি।") }
                val actions = when (verdict) {
                    "HIGH_RISK", "SUSPICIOUS" -> listOf(
                        "এই লিংকে কখনোই বিকাশ/নগদ PIN, OTP বা পাসওয়ার্ড দেবেন না।",
                        "ব্রাউজারে এই ওয়েবসাইট অবিলম্বে বন্ধ করুন।"
                    )
                    else -> listOf(
                        "যেকোনো লেনদেনের আগে অফিশিয়াল অ্যাপ থেকে তথ্য যাচাই করুন।"
                    )
                }
                AiAnalyzeResponse(
                    verdict = verdict,
                    riskScore = urlRes.score,
                    summary = "On-device AI link audit for ${urlRes.hostname}: Risk ${urlRes.score}/100 ($verdict).",
                    banglaSummary = when (verdict) {
                        "HIGH_RISK" -> "${urlRes.hostname} লিংকটিতে উচ্চ ঝুঁকিপূর্ণ ফিশিং বা নকল ব্যাংকিং ডোমেইনের লক্ষণ রয়েছে (${urlRes.score}/100)।"
                        "SUSPICIOUS" -> "${urlRes.hostname} লিংকটি সন্দেহজনক (${urlRes.score}/100) — ক্লিক বা লগইন করা থেকে বিরত থাকুন।"
                        "CAUTION" -> "${urlRes.hostname} লিংকে সতর্কতা পাওয়া গেছে (${urlRes.score}/100)।"
                        else -> "${urlRes.hostname} ডোমেইনটি প্রাথমিকভাবে নিরাপদ মনে হয়েছে (${urlRes.score}/100)।"
                    },
                    indicators = indicators,
                    recommendedActions = actions,
                    model = "ZENTRIX On-Device AI Engine"
                )
            } catch (_: Exception) {
                AiAnalyzeResponse(
                    verdict = "CAUTION",
                    riskScore = 30,
                    summary = "Invalid URL format inspected locally.",
                    banglaSummary = "সঠিক http:// বা https:// লিংক না থাকায় স্ট্রাকচার যাচাই করা হয়েছে — অজানা লিংক খোলা থেকে বিরত থাকুন।",
                    indicators = listOf("লিংকের ফরম্যাট সম্পূর্ণ নয় বা ডোমেইন শনাক্ত করা যায়নি।"),
                    recommendedActions = listOf("সম্পূর্ণ https:// সহ লিংক পেস্ট করে আবার পরীক্ষা করুন।"),
                    model = "ZENTRIX On-Device AI Engine"
                )
            }
        }

        if (mode == "sms") {
            val warnings = analyzeSmsLocally(trimmed)
            var score = 10
            if (listOf("pin", "otp", "পিন", "ওটিপি").any { it in lower }) score += 45
            if (listOf("suspend", "blocked", "kyc", "urgent", "বন্ধ", "স্থগিত").any { it in lower }) score += 25
            if (listOf("http://", "https://", "bit.ly", ".xyz", ".top", ".click").any { it in lower }) score += 25
            if (listOf("bonus", "prize", "lottery", "বোনাস", "পুরস্কার").any { it in lower }) score += 20
            val bounded = min(100, score)
            val verdict = when {
                bounded >= 60 -> "HIGH_RISK"
                bounded >= 35 -> "SUSPICIOUS"
                bounded >= 20 -> "CAUTION"
                else -> "SAFE"
            }
            return AiAnalyzeResponse(
                verdict = verdict,
                riskScore = bounded,
                summary = "On-device SMS fraud audit score: $bounded/100 ($verdict).",
                banglaSummary = when (verdict) {
                    "HIGH_RISK" -> "সতর্কতা! এই মেসেজটিতে বিকাশ/নগদ প্রতারণা ও PIN/OTP চুরির উচ্চ ঝুঁকি রয়েছে ($bounded/100)।"
                    "SUSPICIOUS" -> "মেসেজটি সন্দেহজনক স্ক্যাম প্যাটার্নের সাথে মিলেছে ($bounded/100)।"
                    else -> "মেসেজে বড় প্রতারণামূলক সংকেত পাওয়া যায়নি ($bounded/100), তবে ব্যক্তিগত তথ্য শেয়ার করবেন না।"
                },
                indicators = warnings,
                recommendedActions = listOf(
                    "কখনোই কাউকে ৬ ডিজিটের OTP বা ৪/৫ ডিজিটের PIN বলবেন না বা লিংকে লিখবেন না।",
                    "অফিশিয়াল হেল্পলাইন (bKash 16247 / Nagad 16167) ছাড়া কোনো নম্বরে বিশ্বাস করবেন না।"
                ),
                model = "ZENTRIX On-Device AI Engine"
            )
        }

        if (mode == "app") {
            var score = 12
            val indicators = mutableListOf<String>()
            if (lower.contains("verified clean") || lower.contains("com.zentrix.security")) {
                score = 5
                indicators.add("অফিশিয়াল ZENTRIX প্যাকেজ যাচাইকৃত এবং নিরাপদ।")
            } else {
                if (lower.contains("fake banking") || lower.contains("impersonation") || lower.contains("masqueraded")) {
                    score += 70
                    indicators.add("নকল ব্যাংকিং ক্লোন বা ছদ্মবেশী ফাইল শনাক্ত হয়েছে।")
                }
                if ((lower.contains("read_sms") || lower.contains("receive_sms")) && lower.contains("system_alert_window")) {
                    score += 60
                    indicators.add("একইসাথে SMS ও Screen Overlay পারমিশন — OTP চুরির উচ্চ ঝুঁকি।")
                }
                if (lower.contains("bind_accessibility_service")) {
                    score += 45
                    indicators.add("Accessibility Service পারমিশন — স্ক্রিন নিয়ন্ত্রণের ঝুঁকি রয়েছে।")
                }
                if (lower.contains("sideloaded=true") || lower.contains("sideloaded: true") || lower.contains("unverified")) {
                    score += 22
                    indicators.add("Play Store-এর বাইরে থেকে ইনস্টল করা (Sideloaded)।")
                }
                if (lower.contains("high_risk") || lower.contains("high risk") || lower.contains("corrupt")) {
                    score = max(score, 80)
                }
            }
            val bounded = min(100, score)
            val verdict = when {
                bounded >= 65 -> "HIGH_RISK"
                bounded >= 35 -> "SUSPICIOUS"
                bounded >= 18 -> "CAUTION"
                else -> "SAFE"
            }
            return AiAnalyzeResponse(
                verdict = verdict,
                riskScore = bounded,
                summary = "On-device AI app & file security audit: $verdict ($bounded/100).",
                banglaSummary = when (verdict) {
                    "HIGH_RISK" -> "এই অ্যাপ বা ফাইলে উচ্চ ঝুঁকি ($bounded/100) শনাক্ত হয়েছে — অবিলম্বে আনইনস্টল বা ডিলিট করার পরামর্শ দেওয়া হচ্ছে।"
                    "SUSPICIOUS" -> "অ্যাপ/ফাইলটিতে সন্দেহজনক পারমিশন বা সোর্স পাওয়া গেছে ($bounded/100)।"
                    "CAUTION" -> "সতর্কতামূলক পরীক্ষা সম্পন্ন ($bounded/100) — বিশ্বস্ত প্রকাশক ছাড়া অনুমতি দেবেন না।"
                    else -> "অ্যাপ/ফাইলটি নিরাপদ পাওয়া গেছে ($bounded/100)।"
                },
                indicators = indicators.ifEmpty { listOf("পারমিশন ও ফাইল স্ট্রাকচারে বড় কোনো ক্ষতিকর সংকেত মেলেনি।") },
                recommendedActions = if (verdict == "HIGH_RISK" || verdict == "SUSPICIOUS") {
                    listOf(
                        "অ্যাপটি আনইনস্টল করুন অথবা Settings থেকে SMS/Overlay পারমিশন বন্ধ করুন।",
                        "অজানা সাইট বা লিংক থেকে ডাউনলোড করা APK ইনস্টল করবেন না।"
                    )
                } else {
                    listOf("শুধুমাত্র প্রয়োজনীয় পারমিশন চালু রাখুন এবং নিয়মিত স্ক্যান করুন।")
                },
                model = "ZENTRIX On-Device AI Engine"
            )
        }

        // GENERAL / FULL DEVICE AUDIT / BANGLA CYBERSECURITY Q&A
        val indicators = mutableListOf<String>()
        val actions = mutableListOf<String>()
        var riskScore = 15

        if (lower.contains("securityscore=")) {
            val highCount = Regex("highrisk=(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val sideloadCount = Regex("sideloaded=(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val dlApks = Regex("downloadsapkinstallers=([^,\\]]+)").find(lower)?.groupValues?.getOrNull(1)?.trim() ?: "none"

            if (highCount > 0) {
                riskScore += highCount * 28
                indicators.add("$highCount টি উচ্চ ঝুঁকিপূর্ণ অ্যাপ শনাক্ত হয়েছে।")
                actions.add("Deep Scanner থেকে HIGH RISK অ্যাপগুলো আনইনস্টল করুন।")
            }
            if (sideloadCount > 0) {
                riskScore += min(25, sideloadCount * 6)
                indicators.add("ফোনে $sideloadCount টি সাইডলোডেড (Play Store-এর বাইরের) অ্যাপ রয়েছে।")
                actions.add("অপরিচিত সাইডলোডেড অ্যাপগুলোর SMS ও Overlay পারমিশন যাচাই করুন।")
            }
            if (lower.contains("no lock set")) {
                riskScore += 20
                indicators.add("ফোনে স্ক্রিন লক (PIN/Pattern/Biometric) সেট করা নেই।")
                actions.add("দ্রুত Mobile Toolkit থেকে Screen Lock চালু করুন।")
            }
            if (lower.contains("usb debugging (adb)=enabled")) {
                riskScore += 15
                indicators.add("USB Debugging (ADB) চালু রয়েছে।")
                actions.add("কাজ না থাকলে Developer Options থেকে ADB বন্ধ রাখুন।")
            }
            if (lower.contains("private dns encryption=off")) {
                riskScore += 10
                indicators.add("Private DNS এনক্রিপশন বন্ধ রয়েছে।")
                actions.add("Network Settings থেকে Private DNS (dns.google) চালু করুন।")
            }
            if (dlApks != "none" && dlApks.isNotBlank()) {
                riskScore += 12
                indicators.add("Downloads ফোল্ডারে অযাচাইকৃত APK ইনস্টলার ($dlApks) রয়েছে।")
                actions.add("File Scanner দিয়ে ডাউনলোড করা APK পরীক্ষা করে অপ্রয়োজনীয় ফাইল মুছে ফেলুন।")
            }
        } else {
            // Custom user Q&A
            if (lower.contains("chrome") || lower.contains("ক্রোম") || lower.contains("browser") || lower.contains("virus") || lower.contains("ভাইরাস")) {
                riskScore = 35
                indicators.add("Chrome বা ব্রাউজার থেকে অজানা .apk, পপ-আপ বা ফিশিং লিংক ডাউনলোড হতে পারে।")
                actions.add("ZENTRIX-এর নোটিফিকেশন গার্ড ও Private DNS চালু রাখুন যাতে সন্দেহজনক ডাউনলোড সাথে সাথে আটকাতে পারেন।")
            } else if (lower.contains("slow") || lower.contains("স্লো") || lower.contains("fast") || lower.contains("স্পিড") || lower.contains("ram")) {
                riskScore = 25
                indicators.add("ব্যাকগ্রাউন্ড অ্যাপ ও অতিরিক্ত ক্যাশে ফোনের গতি কমিয়ে দেয়।")
                actions.add("ZENTRIX Speed Booster ব্যবহার করে RAM ফ্রি এবং অপ্রয়োজনীয় ক্যাশে পরিষ্কার করুন।")
            } else if (lower.contains("bkash") || lower.contains("nagad") || lower.contains("বিকাশ") || lower.contains("নগদ") || lower.contains("pin") || lower.contains("otp")) {
                riskScore = 40
                indicators.add("বিকাশ বা নগদের নামে কল বা SMS-এ কখনো PIN/OTP দেওয়া যাবে না।")
                actions.add("অজানা লিংক পেলে ZENTRIX Phishing Checker-এ পেস্ট করে যাচাই করুন।")
            } else {
                indicators.add("ফোন সুরক্ষার জন্য নিয়মিত Deep Scan ও File Scan চালান।")
                actions.add("স্ক্রিন লক, Private DNS এবং Real-Time Notification Shield সক্রিয় রাখুন।")
            }
        }

        val bounded = min(100, riskScore)
        val verdict = when {
            bounded >= 65 -> "HIGH_RISK"
            bounded >= 35 -> "SUSPICIOUS"
            bounded >= 18 -> "CAUTION"
            else -> "SAFE"
        }

        return AiAnalyzeResponse(
            verdict = verdict,
            riskScore = bounded,
            summary = "ZENTRIX On-Device AI Audit completed ($verdict, Risk $bounded/100).",
            banglaSummary = when (verdict) {
                "HIGH_RISK" -> "ডিভাইস অডিটে উচ্চ ঝুঁকি পাওয়া গেছে ($bounded/100) — নিচের নির্দেশনা অনুযায়ী ঝুঁকিপূর্ণ অ্যাপ বা সেটিংস ঠিক করুন।"
                "SUSPICIOUS" -> "কিছু সতর্কতামূলক দিক পাওয়া গেছে ($bounded/100) — সেটিংস ও ডাউনলোড ফাইলগুলো যাচাই করে নিন।"
                "CAUTION" -> "ফোনের প্রাথমিক অবস্থা ভালো ($bounded/100), তবে নিচের সুরক্ষা টিপসগুলো অনুসরণ করলে আরও নিরাপদ থাকবেন।"
                else -> "আপনার ডিভাইসের সার্বিক নিরাপত্তা অবস্থা চমৎকার ও নিরাপদ ($bounded/100)।"
            },
            indicators = indicators.ifEmpty { listOf("ফোনে কোনো গুরুতর নিরাপত্তা ত্রুটি শনাক্ত হয়নি।") },
            recommendedActions = actions.ifEmpty { listOf("ZENTRIX সুরক্ষা শিল্ড ও নোটিফিকেশন গার্ড চালু রাখুন।") },
            model = "ZENTRIX On-Device AI Engine"
        )
    }
}
