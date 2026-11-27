package com.zentrix.security.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zentrix.security.data.model.AiAnalyzeResponse
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.domain.FullDeviceAuditResult
import com.zentrix.security.domain.SecurityAnalyzer
import com.zentrix.security.ui.components.ZentrixGlassButton
import com.zentrix.security.ui.components.ZentrixProButton
import com.zentrix.security.ui.components.ZentrixTopHeader
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ScannerScreen(
    analyzer: SecurityAnalyzer,
    repository: ZentrixRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var audit by remember { mutableStateOf<FullDeviceAuditResult?>(null) }
    var scanning by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0.1f) }
    var stageLabel by remember { mutableStateOf("Starting full auto-scan...") }
    var aiLoadingPkg by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var aiResult by remember { mutableStateOf<Pair<String, AiAnalyzeResponse>?>(null) }

    suspend fun runFullScan() {
        scanning = true
        aiError = null
        progress = 0.2f
        stageLabel = "ইনস্টল করা অ্যাপ ও সিস্টেম প্যাকেজ স্ক্যান চলছে..."
        delay(180)
        progress = 0.55f
        stageLabel = "বিপজ্জনক পারমিশন ও bKash/Nagad ক্লোন যাচাই হচ্ছে..."
        delay(180)
        progress = 0.85f
        stageLabel = "ADB, Downloads APK, Wi-Fi, Private DNS ও Root অডিট..."
        val result = withContext(Dispatchers.Default) {
            analyzer.runFullSystemAudit()
        }
        progress = 1.0f
        audit = result
        stageLabel = "সম্পূর্ণ স্ক্যান শেষ · Score ${result.securityScore}/100"
        scanning = false
    }

    LaunchedEffect(Unit) {
        runFullScan()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ZentrixTopHeader(
            title = "Deep Auto-Scan",
            subtitle = "সব অ্যাপ, সিস্টেম ও ডাউনলোড APK অডিট",
            onBack = onBack
        )

        Text(
            stageLabel,
            color = if (scanning) ZentrixNeonGreen else ZentrixSilverMuted,
            style = MaterialTheme.typography.bodyMedium
        )

        if (scanning) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(6.dp)),
                color = ZentrixNeonGreen,
                trackColor = ZentrixBorder
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ZentrixProButton(
                text = if (scanning) "স্ক্যান হচ্ছে..." else "সবকিছু স্ক্যান করুন",
                icon = Icons.Rounded.Search,
                enabled = !scanning,
                modifier = Modifier.weight(1.3f),
                onClick = { scope.launch { runFullScan() } }
            )

            ZentrixGlassButton(
                text = if (aiLoadingPkg == "__FULL_DEVICE__") "AI..." else "AI অডিট",
                icon = Icons.Rounded.AutoAwesome,
                tint = ZentrixNeonGreen,
                borderColor = ZentrixNeonGreen.copy(alpha = 0.6f),
                enabled = !scanning && audit != null && aiLoadingPkg == null,
                modifier = Modifier.weight(1f),
                onClick = {
                    val current = audit ?: return@ZentrixGlassButton
                    aiLoadingPkg = "__FULL_DEVICE__"
                    aiError = null
                    scope.launch {
                        repository.analyzeWithAi("general", current.buildAiAuditPrompt(), "bn")
                            .onSuccess { resp -> aiResult = "Full Device Audit" to resp }
                            .onFailure { ex -> aiError = ex.message }
                        aiLoadingPkg = null
                    }
                }
            )
        }

        aiError?.let { Text(it, color = ZentrixWarning, style = MaterialTheme.typography.bodyMedium) }

        aiResult?.let { (pkgName, res) ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
                border = BorderStroke(1.dp, ZentrixNeonGreen),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("AI Threat Shield · $pkgName [${res.verdict} ${res.riskScore}/100]", color = ZentrixNeonGreen, fontWeight = FontWeight.Bold)
                    Text(res.banglaSummary, color = ZentrixSilver, style = MaterialTheme.typography.bodyMedium)
                    res.indicators.forEach { Text("• $it", color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium) }
                    res.recommendedActions.forEach { Text("✓ $it", color = ZentrixNeonGreen, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }

        audit?.let { res ->
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
                        border = BorderStroke(1.dp, ZentrixBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Security Score: ${res.securityScore}/100 · ${res.totalPackagesScanned} Packages Audited",
                                color = ZentrixNeonGreen,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "User Apps: ${res.userAppsCount} · Sideloaded: ${res.sideloadedCount} · High Risk: ${res.highRiskCount} · Overlay/Acc: ${res.overlayOrAccessibilityCount}",
                                color = ZentrixSilverMuted
                            )
                            HorizontalDivider(color = ZentrixBorder, modifier = Modifier.padding(vertical = 4.dp))
                            Text("System, Lock, Wi-Fi & Hardware Posture", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                            res.devicePosture.forEach { check ->
                                Text(
                                    "• ${check.title}: ${check.status} — ${check.detail}",
                                    color = if (check.safe) ZentrixSilverMuted else ZentrixWarning,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            HorizontalDivider(color = ZentrixBorder, modifier = Modifier.padding(vertical = 4.dp))
                            Text("Downloads APK Installers", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                            if (res.downloadApkFindings.isEmpty()) {
                                Text("• Downloads ফোল্ডারে কোনো সন্দেহজনক APK ফাইল পাওয়া যায়নি।", color = ZentrixNeonGreen, style = MaterialTheme.typography.bodyMedium)
                            } else {
                                res.downloadApkFindings.forEach { apk ->
                                    Text("• ${apk.fileName} (${apk.sizeBytes / 1024} KB) — ${apk.detail}", color = ZentrixWarning, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            HorizontalDivider(color = ZentrixBorder, modifier = Modifier.padding(vertical = 4.dp))
                            Text("Banking Integrity", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                            res.bankingAudits.forEach { b ->
                                Text(
                                    if (b.suspiciousLookalikePackages.isNotEmpty()) {
                                        "• ALERT ${b.brandName}: Clone detected -> ${b.suspiciousLookalikePackages.joinToString()}"
                                    } else {
                                        "• ${b.brandName}: No lookalike clones detected (${if (b.officialInstalled) "Official installed" else "Not installed"})"
                                    },
                                    color = if (b.suspiciousLookalikePackages.isNotEmpty()) ZentrixDanger else ZentrixNeonGreen,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                items(res.appReports, key = { it.packageName }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
                        border = BorderStroke(
                            1.dp,
                            if (item.severity == "HIGH") ZentrixDanger else ZentrixBorder
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "${item.appName} [${item.severity}]${if (item.isSystemApp) " · SYSTEM" else ""}",
                                color = ZentrixSilver,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(item.packageName, color = ZentrixSilverMuted, style = MaterialTheme.typography.labelMedium)
                            Text(
                                "Installer: ${item.installerPackage ?: if (item.isSystemApp) "System Preload" else "Unknown / Sideloaded"}",
                                color = if (item.isSideloaded) ZentrixWarning else ZentrixSilverMuted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (item.riskyPermissions.isNotEmpty()) {
                                Text(
                                    "Sensitive permissions: ${item.riskyPermissions.joinToString(", ")}",
                                    color = ZentrixSilverMuted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            item.riskReasons.forEach { reason ->
                                Text("• $reason", color = ZentrixDanger, style = MaterialTheme.typography.bodyMedium)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        aiLoadingPkg = item.packageName
                                        aiError = null
                                        scope.launch {
                                            val payload = "App: ${item.appName}, Package: ${item.packageName}, SystemApp: ${item.isSystemApp}, Sideloaded: ${item.isSideloaded}, Permissions: ${item.riskyPermissions.joinToString()}"
                                            repository.analyzeWithAi("app", payload, "bn")
                                                .onSuccess { resp -> aiResult = item.appName to resp }
                                                .onFailure { ex -> aiError = ex.message }
                                            aiLoadingPkg = null
                                        }
                                    },
                                    enabled = aiLoadingPkg == null,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ZentrixNeonGreen)
                                ) {
                                    Text(
                                        if (aiLoadingPkg == item.packageName) "AI Checking..." else "AI Audit",
                                        color = ZentrixNeonGreen
                                    )
                                }
                                OutlinedButton(
                                    onClick = { runCatching { context.startActivity(analyzer.createAppInfoIntent(item.packageName)) } },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ZentrixBorder)
                                ) {
                                    Text("App Info", color = ZentrixSilver)
                                }
                                if (!item.isSystemApp && item.severity != "LOW") {
                                    OutlinedButton(
                                        onClick = { context.startActivity(analyzer.createSafeUninstallIntent(item.packageName)) },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, ZentrixDanger)
                                    ) {
                                        Text("Uninstall", color = ZentrixDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
