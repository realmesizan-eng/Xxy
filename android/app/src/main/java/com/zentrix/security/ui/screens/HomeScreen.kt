package com.zentrix.security.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zentrix.security.ZentrixRoutes
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.domain.FullDeviceAuditResult
import com.zentrix.security.domain.SecurityAnalyzer
import com.zentrix.security.ui.components.SecurityScoreGauge
import com.zentrix.security.ui.components.ZentrixFeatureGridCard
import com.zentrix.security.ui.components.ZentrixGlassButton
import com.zentrix.security.ui.components.ZentrixProButton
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
    onToggleProtection: (Boolean) -> Unit,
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
        scanProgress = 0.16f
        scanStageText = "১/৪: ইনস্টল করা ও সাইডলোডেড অ্যাপ স্ক্যান চলছে..."
        delay(180)
        scanProgress = 0.45f
        scanStageText = "২/৪: Chrome Downloads APK ও বিপজ্জনক পারমিশন পরীক্ষা..."
        delay(180)
        scanProgress = 0.76f
        scanStageText = "৩/৪: বিকাশ/নগদ ক্লোন, Wi-Fi, Private DNS ও Root যাচাই..."
        val result = withContext(Dispatchers.Default) {
            analyzer.runFullSystemAudit()
        }
        scanProgress = 1.0f
        audit = result
        scanStageText = "সবকিছু স্ক্যান সম্পন্ন · ${result.totalPackagesScanned} প্যাকেজ ও সিস্টেম পরীক্ষিত"
        delay(140)
        autoScanning = false
    }

    LaunchedEffect(protectionOn) {
        if (protectionOn) {
            performAutoScan()
        } else {
            scanStageText = "Protection OFF — Chrome ও অ্যাপ ভাইরাস গার্ড বিরতিতে"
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
    val score = audit?.securityScore ?: if (protectionOn) 92 else 35

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Flagship Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(ZentrixNeonGreen.copy(alpha = 0.28f), ZentrixCyan.copy(alpha = 0.18f))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = ZentrixNeonGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text("ZENTRIX PRO", style = MaterialTheme.typography.titleLarge, color = ZentrixSilver)
                    Text("Your Digital World. Our Protection.", color = ZentrixNeonGreen, style = MaterialTheme.typography.labelMedium)
                }
            }
            Surface(
                onClick = { onNavigate(ZentrixRoutes.SETTINGS) },
                shape = CircleShape,
                color = ZentrixSurfaceElevated,
                border = BorderStroke(1.dp, ZentrixBorder),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = ZentrixSilver, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Trial / License Status Strip
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isLicenseActive) ZentrixGreenSoft else ZentrixSurfaceElevated
            ),
            border = BorderStroke(
                1.dp,
                when {
                    isLicenseActive -> ZentrixNeonGreen.copy(alpha = 0.7f)
                    trialRemainingSec <= 0L -> ZentrixDanger
                    else -> ZentrixWarning.copy(alpha = 0.85f)
                }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            isLicenseActive -> "PRO LICENSE ACTIVE"
                            trialRemainingSec > 0L -> "Free Evaluation: $trialFormatted বাকি"
                            else -> "৫-মিনিট ট্রায়াল শেষ — লাইসেন্স নিন"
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
                            "Lifetime BDT 200 · bKash 01747570144 (1 Device)"
                        },
                        color = ZentrixSilverMuted,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isLicenseActive) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onPromptUpgrade,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(if (trialRemainingSec <= 0L) "Buy Now" else "Upgrade", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Master Security Score & Live Notification Guard Hero Card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (protectionOn) ZentrixCardGlass else ZentrixSurface
            ),
            border = BorderStroke(
                width = 1.5.dp,
                color = if (protectionOn) ZentrixNeonGreen.copy(alpha = 0.75f) else ZentrixDanger
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SecurityScoreGauge(
                        score = score,
                        protectionOn = protectionOn,
                        scanning = autoScanning,
                        size = 104.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (protectionOn) "SHIELD: ON" else "SHIELD: OFF",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (protectionOn) ZentrixNeonGreen else ZentrixDanger,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Switch(
                                checked = protectionOn,
                                onCheckedChange = { next ->
                                    protectionOn = next
                                    onToggleProtection(next)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ZentrixBlack,
                                    checkedTrackColor = ZentrixNeonGreen,
                                    uncheckedThumbColor = ZentrixSilver,
                                    uncheckedTrackColor = ZentrixBorder
                                )
                            )
                        }
                        Text(
                            text = scanStageText,
                            color = ZentrixSilverMuted,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = if (protectionOn) ZentrixGreenSoft else ZentrixSurfaceElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                0.8.dp,
                                if (protectionOn) ZentrixNeonGreen.copy(alpha = 0.5f) else ZentrixDanger.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = if (protectionOn) ZentrixNeonGreen else ZentrixDanger,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (protectionOn) "Chrome ও নতুন অ্যাপ গার্ড চালু" else "নোটিফিকেশন গার্ড বন্ধ",
                                    color = if (protectionOn) ZentrixNeonGreen else ZentrixDanger,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                if (autoScanning) {
                    LinearProgressIndicator(
                        progress = { scanProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(6.dp)),
                        color = ZentrixNeonGreen,
                        trackColor = ZentrixBorder
                    )
                }

                audit?.let { res ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Packages: ${res.totalPackagesScanned} · DL APKs: ${res.downloadApkFindings.size}",
                            color = ZentrixSilver,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Text(
                            "High Risk: ${res.highRiskCount} · Sideloaded: ${res.sideloadedCount}",
                            color = if (res.highRiskCount > 0) ZentrixDanger else ZentrixNeonGreen,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                // Primary Pro CTA Buttons
                ZentrixProButton(
                    text = if (autoScanning) "স্ক্যান চলছে..." else "সবকিছু স্ক্যান করুন (Deep Auto-Scan)",
                    icon = Icons.Rounded.Search,
                    enabled = !autoScanning,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (!protectionOn) {
                            protectionOn = true
                            onToggleProtection(true)
                        } else {
                            scope.launch { performAutoScan() }
                        }
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ZentrixProButton(
                        text = "স্পিড বুস্ট",
                        icon = Icons.Rounded.Bolt,
                        accentColor = ZentrixCyan,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(ZentrixRoutes.BOOSTER) }
                    )
                    ZentrixGlassButton(
                        text = "AI Shield",
                        icon = Icons.Rounded.AutoAwesome,
                        tint = ZentrixNeonGreen,
                        borderColor = ZentrixNeonGreen.copy(alpha = 0.6f),
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(ZentrixRoutes.AI_SHIELD) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ZentrixGlassButton(
                        text = "ফাইল স্ক্যান",
                        icon = Icons.Rounded.FolderOpen,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(ZentrixRoutes.MOBILE_TOOLS) }
                    )
                    ZentrixGlassButton(
                        text = if (protectionOn) "Shield OFF" else "Shield ON",
                        icon = Icons.Rounded.PowerSettingsNew,
                        tint = if (protectionOn) ZentrixDanger else ZentrixNeonGreen,
                        borderColor = if (protectionOn) ZentrixDanger.copy(alpha = 0.6f) else ZentrixNeonGreen.copy(alpha = 0.6f),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val next = !protectionOn
                            protectionOn = next
                            onToggleProtection(next)
                        }
                    )
                }
            }
        }

        // 2-Column Flagship Pro Module Grid
        Text(
            text = "SECURITY & PERFORMANCE SUITE",
            color = ZentrixSilverMuted,
            style = MaterialTheme.typography.labelMedium
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ZentrixFeatureGridCard(
                title = "Deep Scanner",
                subtitle = "অ্যাপ, APK, Root, Wi-Fi ও সিস্টেম স্ক্যান",
                icon = Icons.Rounded.Search,
                accent = ZentrixNeonGreen,
                badge = "AUTO",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.SCANNER) }
            )
            ZentrixFeatureGridCard(
                title = "Speed Booster",
                subtitle = "RAM ফ্রি ও ফোন সুপারফাস্ট করুন",
                icon = Icons.Rounded.Bolt,
                accent = ZentrixCyan,
                badge = "TURBO",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.BOOSTER) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ZentrixFeatureGridCard(
                title = "AI Threat Shield",
                subtitle = "হাইব্রিড Gemini AI অডিট ও প্রশ্নোত্তর",
                icon = Icons.Rounded.AutoAwesome,
                accent = ZentrixNeonGreen,
                badge = "HYBRID",
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.AI_SHIELD) }
            )
            ZentrixFeatureGridCard(
                title = "File & Safe Share",
                subtitle = "ফাইল/ফোল্ডার স্ক্যান ও রিস্কহীন শেয়ার",
                icon = Icons.Rounded.FolderOpen,
                accent = ZentrixCyan,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.MOBILE_TOOLS) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ZentrixFeatureGridCard(
                title = "Banking Guard",
                subtitle = "bKash ও Nagad নকল অ্যাপ ও OTP সুরক্ষা",
                icon = Icons.Rounded.AccountBalanceWallet,
                accent = ZentrixNeonGreen,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.BANKING) }
            )
            ZentrixFeatureGridCard(
                title = "Phishing Checker",
                subtitle = "ভুয়া ওয়েব লিংক ও ডোমেইন পরীক্ষা",
                icon = Icons.Rounded.Link,
                accent = ZentrixWarning,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.PHISHING) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ZentrixFeatureGridCard(
                title = "Privacy & SMS",
                subtitle = "ক্যামেরা, মাইক, Overlay ও SMS স্ক্যাম অডিট",
                icon = Icons.Rounded.VisibilityOff,
                accent = ZentrixCyan,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.SECURITY) }
            )
            ZentrixFeatureGridCard(
                title = "Subscription",
                subtitle = "BDT 200 Lifetime · bKash 01747570144",
                icon = Icons.Rounded.VerifiedUser,
                accent = ZentrixNeonGreen,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.SUBSCRIPTION) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ZentrixFeatureGridCard(
                title = "License Key",
                subtitle = "ZTX লাইসেন্স কী অ্যাক্টিভ করুন",
                icon = Icons.Rounded.Key,
                accent = ZentrixSilver,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.LICENSE) }
            )
            ZentrixFeatureGridCard(
                title = "Update & Support",
                subtitle = "SHA-256 আপডেট এবং সাহায্য কেন্দ্র",
                icon = Icons.Rounded.SystemUpdate,
                accent = ZentrixSilver,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.UPDATE) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ZentrixGlassButton(
                text = "Help & FAQ",
                icon = Icons.Rounded.HelpOutline,
                modifier = Modifier.weight(1f),
                onClick = { onNavigate(ZentrixRoutes.SUPPORT) }
            )
            ZentrixProButton(
                text = "WhatsApp 01747570144",
                icon = Icons.Rounded.SupportAgent,
                modifier = Modifier.weight(1.3f),
                onClick = onOpenWhatsApp
            )
        }
    }
}
