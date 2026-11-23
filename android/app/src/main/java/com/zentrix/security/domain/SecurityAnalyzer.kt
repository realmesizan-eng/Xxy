package com.zentrix.security.domain

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.zentrix.security.data.model.UrlCheckResponse
import com.zentrix.security.data.model.UrlFinding
import java.net.URI
import kotlin.math.min

data class AppRiskReport(
    val appName: String,
    val packageName: String,
    val installerPackage: String?,
    val isSideloaded: Boolean,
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

/**
 * Inspects installed applications strictly within Android package visibility boundaries.
 * Never reads private app data, banking balances, PINs, OTPs, or SMS content.
 */
class SecurityAnalyzer(private val context: Context) {

    private val trustedInstallers = setOf(
        "com.android.vending", // Google Play Store
        "com.sec.android.app.samsungapps" // Samsung Galaxy Store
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
        Manifest.permission.READ_CONTACTS
    )

    fun scanInstalledUserApps(): List<AppRiskReport> {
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
            // Focus on non-system / user-installed applications
            if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            if (pkg.packageName == context.packageName) continue

            val appName = pm.getApplicationLabel(appInfo).toString()
            val installer = getInstallerPackage(pm, pkg.packageName)
            val sideloaded = installer == null || installer !in trustedInstallers
            val requested = pkg.requestedPermissions?.toSet() ?: emptySet()
            val riskyFound = requested.filter { it in sensitivePermissions }
            val reasons = mutableListOf<String>()

            // Risky permission combinations commonly exploited by Android banking trojans
            val hasSms = Manifest.permission.READ_SMS in requested || Manifest.permission.RECEIVE_SMS in requested
            val hasOverlay = Manifest.permission.SYSTEM_ALERT_WINDOW in requested
            val hasInstall = Manifest.permission.REQUEST_INSTALL_PACKAGES in requested

            if (hasSms && hasOverlay) {
                reasons.add("Requests both SMS access and Screen Overlay (high-risk phishing/OTP theft combination).")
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

            val severity = when {
                reasons.any { it.startsWith("Impersonation") || it.contains("Screen Overlay") } -> "HIGH"
                reasons.isNotEmpty() || riskyFound.size >= 4 -> "MEDIUM"
                else -> "LOW"
            }

            reports.add(
                AppRiskReport(
                    appName = appName,
                    packageName = pkg.packageName,
                    installerPackage = installer,
                    isSideloaded = sideloaded,
                    riskyPermissions = riskyFound.map { it.substringAfterLast('.') },
                    riskReasons = reasons,
                    severity = severity
                )
            )
        }

        return reports.sortedBy {
            when (it.severity) {
                "HIGH" -> 0
                "MEDIUM" -> 1
                else -> 2
            }
        }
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
            overlayOrAccessibilityApps = reports.count { "SYSTEM_ALERT_WINDOW" in it.riskyPermissions },
            highRiskApps = reports.filter { it.severity == "HIGH" }
        )
    }

    /** Launches standard Android system uninstall confirmation dialog. Never silently uninstalls. */
    fun createSafeUninstallIntent(packageName: String): Intent =
        Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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
}
