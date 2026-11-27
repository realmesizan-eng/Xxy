package com.zentrix.security.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.domain.SecurityAnalyzer

/**
 * Inspects newly installed or updated apps in real time and posts a high-priority notification
 * if dangerous permission combinations or bKash/Nagad impersonation traits are detected.
 */
class ThreatPackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_PACKAGE_ADDED && action != Intent.ACTION_PACKAGE_REPLACED) return

        val repo = runCatching { ZentrixRepository(context) }.getOrNull()
        if (repo != null && !repo.isProtectionEnabled()) return

        val pkg = intent.data?.schemeSpecificPart ?: return
        if (pkg == context.packageName) return

        val analyzer = SecurityAnalyzer(context)
        val report = analyzer.inspectInstalledPackageByName(pkg) ?: return
        if (report.severity == "HIGH" || report.severity == "MEDIUM") {
            val summary = report.riskReasons.firstOrNull()
                ?: "Sideloaded বা সংবেদনশীল পারমিশন: ${report.riskyPermissions.joinToString(", ")}"
            ZentrixProtectionService.postThreatAlertNotification(
                context = context,
                notificationId = pkg.hashCode(),
                title = "⚠️ ঝুঁকিপূর্ণ অ্যাপ শনাক্ত: ${report.appName}",
                body = "[${report.severity}] $summary"
            )
        }
    }
}
