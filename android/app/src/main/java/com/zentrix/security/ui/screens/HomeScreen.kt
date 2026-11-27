package com.zentrix.security.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zentrix.security.ZentrixRoutes
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.domain.FullDeviceAuditResult
import com.zentrix.security.domain.SecurityAnalyzer
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    repository: ZentrixRepository,
    analyzer: SecurityAnalyzer,
    trialRemainingSec: Long,
    isLicenseActive: Boolean,
    onPromptUpgrade: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenWhatsApp: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var protectionOn by remember { mutableStateOf(repository.isProtectionEnabled()) }
    var licenseStatus by remember { mutableStateOf("Checking license...") }
    var audit by remember { mutableStateOf<FullDeviceAuditResult?>(null) }
    var autoScanning by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableFloatStateOf(0f) }
    var scanStageText by remember { mutableStateOf("Initializing ZENTRIX Shield...") }

    suspend fun performAutoScan() {
        autoScanning = true
        scanProgress = 0.14f
        scanStageText = "১/৪: ইনস্টল করা ও সাইডলোডেড অ্যাপ স্ক্যান চলছে..."
        delay(200)
        scanProgress = 0.42f
        scanStageText = "২/৪: Downloads APK ও বিপজ্জনক পারমিশন পরীক্ষা চলছে..."
        delay(200)
        scanProgress = 0.72f
        scanStageText = "৩/৪: বিকাশ/নগদ ক্লোন, Wi-Fi, Private DNS ও Root যাচাই..."
        val result = withContext(Dispatchers.Default) {
            analyzer.runFullSystemAudit()
        }
        scanProgress = 1.0f
        audit = result
        scanStageText = "সবকিছু স্ক্যান সম্পন্ন · ${result.totalPackagesScanned} প্যাকেজ ও সিস্টেম পরীক্ষিত"
        delay(160)
        autoScanning = false
    }

    LaunchedEffect(protectionOn) {
        if (protectionOn) {
            performAutoScan()
        } else {
            scanStageText = "Protection OFF — Auto-Scan paused"
        }
    }

    LaunchedEffect(Unit) {
        repository.validateCurrentDeviceLicense()
            .onSuccess { resp ->
                licenseStatus = when {
                    resp.valid -> "PRO ACTIVE (${resp.license?.planType?.uppercase() ?: "VERIFIED"})"
                    resp.status == "LOCAL_MODE" -> "5-Min Trial / Local Mode"
                    else -> "Unlicensed — Activate or subscribe"
                }
            }
            .onFailure {
                licenseStatus = if (isLicenseActive) "PRO ACTIVE" else "Direct Device Mode"
            }
    }

    val mins = trialRemainingSec / 60L
    val secs = trialRemainingSec % 60L
    val trialFormatted = "%02d:%02d".format(mins, secs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("ZENTRIX SHIELD", style = MaterialTheme.typography.headlineLarge, color = ZentrixSilver)
                Text("Your Digital World. Our Protection.", color = ZentrixNeonGreen, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = { onNavigate(ZentrixRoutes.SETTINGS) }) {
                Text("Settings", color = ZentrixSilver)
            }
        }

        // Trial / License Status Strip
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isLicenseActive) ZentrixSurfaceElevated else ZentrixSurface
            ),
            border = BorderStroke(
                1.dp,
                when {
                    isLicenseActive -> ZentrixNeonGreen
                    trialRemainingSec <= 0L -> ZentrixDanger
                    else -> ZentrixWarning
                }
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isLicenseActive -> "PRO LICENSE ACTIVE"
                            trialRemainingSec > 0L -> "Free Evaluation: $trialFormatted remaining"
                            else -> "5-Minute Trial Finished — Buy License"
                        },
                        color = when {
                            isLicenseActive -> ZentrixNeonGreen
                            trialRemainingSec <= 0L -> ZentrixDanger
                            else -> ZentrixWarning
                        },
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isLicenseActive) {
                            licenseStatus
                        } else {
                            "Lifetime License: BDT 200 · bKash 01747570144 (1 Device)"
                        },
                        color = ZentrixSilverMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (!isLicenseActive) {
                    Button(
                        onClick = onPromptUpgrade,
                        colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(if (trialRemainingSec <= 0L) "Buy Now" else "Upgrade", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // AVG-Style Master Shield + Live Auto-Scan Hero Card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (protectionOn) ZentrixSurfaceElevated else ZentrixSurface
            ),
            border = BorderStroke(
                width = 1.5.dp,
                color = if (protectionOn) ZentrixNeonGreen else ZentrixDanger
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (protectionOn) "PROTECTION: ON" else "PROTECTION: OFF",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (protectionOn) ZentrixNeonGreen else ZentrixDanger,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = scanStageText,
                            color = ZentrixSilverMuted,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = protectionOn,
                        onCheckedChange = { next ->
                            protectionOn = next
                            repository.setProtectionEnabled(next)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ZentrixBlack,
                            checkedTrackColor = ZentrixNeonGreen,
                            uncheckedThumbColor = ZentrixSilver,
                            uncheckedTrackColor = ZentrixBorder
                        )
                    )
                }

                if (autoScanning) {
                    LinearProgressIndicator(
                        progress = { scanProgress },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = ZentrixNeonGreen,
                        trackColor = ZentrixBorder
                    )
                }

                audit?.let { res ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Security Index", color = ZentrixSilverMuted, style = MaterialTheme.typography.labelMedium)
                            Text(
                                "${res.securityScore}/100",
                                style = MaterialTheme.typography.headlineLarge,
                                color = if (res.securityScore >= 80) ZentrixNeonGreen else if (res.securityScore >= 55) ZentrixWarning else ZentrixDanger
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Packages: ${res.totalPackagesScanned} · DL APKs: ${res.downloadApkFindings.size}", color = ZentrixSilver, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "High Risk: ${res.highRiskCount} · Sideloaded: ${res.sideloadedCount}",
                                color = if (res.highRiskCount > 0) ZentrixDanger else ZentrixNeonGreen,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (!protectionOn) {
                                protectionOn = true
                                repository.setProtectionEnabled(true)
                            } else {
                                scope.launch { performAutoScan() }
                            }
                        },
                        enabled = !autoScanning,
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack)
                    ) {
                        Text(if (autoScanning) "Scanning..." else "সবকিছু স্ক্যান করুন", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { onNavigate(ZentrixRoutes.AI_SHIELD) },
                        modifier = Modifier.height(48.dp),
                        border = BorderStroke(1.dp, ZentrixNeonGreen)
                    ) {
                        Text("AI Shield", color = ZentrixNeonGreen, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = {
                            val next = !protectionOn
                            protectionOn = next
                            repository.setProtectionEnabled(next)
                        },
                        modifier = Modifier.height(48.dp),
                        border = BorderStroke(1.dp, if (protectionOn) ZentrixDanger else ZentrixNeonGreen)
                    ) {
                        Text(
                            if (protectionOn) "OFF" else "ON",
                            color = if (protectionOn) ZentrixDanger else ZentrixNeonGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { onNavigate(ZentrixRoutes.MOBILE_TOOLS) },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, ZentrixBorder)
                    ) {
                        Text("ফাইল / ফোল্ডার স্ক্যান", color = ZentrixSilver)
                    }
                    OutlinedButton(
                        onClick = { onNavigate(ZentrixRoutes.MOBILE_TOOLS) },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, ZentrixBorder)
                    ) {
                        Text("Safe Share App", color = ZentrixNeonGreen)
                    }
                }
            }
        }

        DashboardActionTile("Deep Scan Everything (সবকিছু একসাথে স্ক্যান)", "Apps, System Flags, Downloads APKs, Wi-Fi/DNS, Screen Lock & Root") {
            onNavigate(ZentrixRoutes.SCANNER)
        }
        DashboardActionTile("ZENTRIX AI Threat Shield (Gemini 4)", "১-ট্যাপে পুরো ফোন AI অডিট, লিংক, SMS ও যেকোনো নিরাপত্তা প্রশ্ন") {
            onNavigate(ZentrixRoutes.AI_SHIELD)
        }
        DashboardActionTile("File Scan & Mobile Toolkit (ফাইল স্ক্যান ও শেয়ার)", "১টি/অনেক ফাইল বা পুরো ফোল্ডার স্ক্যান, SHA-256, Safe Share ও Settings শর্টকাট") {
            onNavigate(ZentrixRoutes.MOBILE_TOOLS)
        }
        DashboardActionTile("Mobile Banking Protection", "bKash & Nagad fake-app checks, PIN/OTP safety, and verification guide") {
            onNavigate(ZentrixRoutes.BANKING)
        }
        DashboardActionTile("Phishing Link Checker", "Instant local + Gemini AI link & domain threat inspection") {
            onNavigate(ZentrixRoutes.PHISHING)
        }
        DashboardActionTile("AI SMS Scam & Privacy Audit", "Camera, mic, location, overlay audit + clipboard SMS scam analysis") {
            onNavigate(ZentrixRoutes.SECURITY)
        }
        DashboardActionTile("Subscription & bKash Payment", "Monthly and BDT 200 Lifetime plans via manual bKash (01747570144)") {
            onNavigate(ZentrixRoutes.SUBSCRIPTION)
        }
        DashboardActionTile("License Activation", "Bind your verified ZTX license key to this Android device") {
            onNavigate(ZentrixRoutes.LICENSE)
        }
        DashboardActionTile("Update Center", "Check official server for SHA-256 verified APK updates") {
            onNavigate(ZentrixRoutes.UPDATE)
        }
        DashboardActionTile("Help & FAQ Center", "Payment help, activation instructions, and troubleshooting") {
            onNavigate(ZentrixRoutes.SUPPORT)
        }

        Button(
            onClick = onOpenWhatsApp,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack)
        ) {
            Text("WhatsApp Support (01747570144)", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DashboardActionTile(title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ZentrixSurface),
        border = BorderStroke(1.dp, ZentrixBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = ZentrixSilver, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
