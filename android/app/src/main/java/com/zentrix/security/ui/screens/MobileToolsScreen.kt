package com.zentrix.security.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zentrix.security.data.model.AiAnalyzeResponse
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.domain.FileInspectionReport
import com.zentrix.security.domain.FolderScanReport
import com.zentrix.security.domain.FullDeviceAuditResult
import com.zentrix.security.domain.SecurityAnalyzer
import com.zentrix.security.ui.components.ZentrixGlassButton
import com.zentrix.security.ui.components.ZentrixProButton
import com.zentrix.security.ui.components.ZentrixTopHeader
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MobileToolsScreen(
    analyzer: SecurityAnalyzer,
    repository: ZentrixRepository,
    initialSharedFileUri: Uri? = null,
    onConsumeSharedFileUri: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var audit by remember { mutableStateOf<FullDeviceAuditResult?>(null) }
    var inspectingFile by remember { mutableStateOf(false) }
    var fileReports by remember { mutableStateOf<List<FileInspectionReport>>(emptyList()) }
    var folderSummary by remember { mutableStateOf<FolderScanReport?>(null) }
    var fileError by remember { mutableStateOf<String?>(null) }

    var aiBusyFile by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var aiFileResult by remember { mutableStateOf<Pair<String, AiAnalyzeResponse>?>(null) }
    var shareMessage by remember { mutableStateOf<String?>(null) }

    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            inspectingFile = true
            fileError = null
            folderSummary = null
            aiFileResult = null
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        uris.map { uri -> analyzer.inspectDocumentUri(uri) }
                    }
                }.onSuccess { reports ->
                    fileReports = reports.sortedBy { it.isSafe }
                }.onFailure { ex ->
                    fileError = ex.message ?: "ফাইল পড়া যায়নি।"
                }
                inspectingFile = false
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            inspectingFile = true
            fileError = null
            aiFileResult = null
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        analyzer.inspectFolderTreeUri(treeUri)
                    }
                }.onSuccess { summary ->
                    folderSummary = summary
                    fileReports = summary.files
                }.onFailure { ex ->
                    fileError = ex.message ?: "ফোল্ডার স্ক্যান করা যায়নি।"
                }
                inspectingFile = false
            }
        }
    }

    LaunchedEffect(initialSharedFileUri) {
        if (initialSharedFileUri != null) {
            inspectingFile = true
            fileError = null
            runCatching {
                withContext(Dispatchers.IO) {
                    analyzer.inspectDocumentUri(initialSharedFileUri)
                }
            }.onSuccess { rep ->
                fileReports = listOf(rep)
            }.onFailure { ex ->
                fileError = ex.message ?: "শেয়ার করা ফাইল পড়া যায়নি।"
            }
            inspectingFile = false
            onConsumeSharedFileUri()
        }
    }

    LaunchedEffect(Unit) {
        audit = withContext(Dispatchers.Default) {
            analyzer.runFullSystemAudit()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ZentrixTopHeader(
            title = "File Scan & Mobile Toolkit",
            subtitle = "ফাইল, ফোল্ডার, APK স্ক্যান ও Safe Share",
            onBack = onBack
        )

        Text(
            "ফোনের যেকোনো ফাইল, পুরো Downloads/WhatsApp ফোল্ডার, .apk, PDF বা ZIP স্ক্যান করুন এবং নিরাপদে ZENTRIX শেয়ার করুন।",
            color = ZentrixSilverMuted,
            style = MaterialTheme.typography.bodyMedium
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
            border = BorderStroke(1.5.dp, ZentrixNeonGreen.copy(alpha = 0.75f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("File & Folder Scanner (APK · PDF · ZIP · EXE)", color = ZentrixSilver, fontWeight = FontWeight.Bold)
                Text(
                    "Android ৮ থেকে ১৫ পর্যন্ত সব ফোনে আলাদা পারমিশন ছাড়াই ১টি/একাধিক ফাইল বা পুরো ফোল্ডার স্ক্যান করুন। APK-র আসল প্যাকেজ, সিগনেচার ও বিপজ্জনক পারমিশন পরীক্ষা হবে।",
                    color = ZentrixSilverMuted,
                    style = MaterialTheme.typography.bodyMedium
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ZentrixProButton(
                        text = if (inspectingFile) "স্ক্যান চলছে..." else "ফাইল সিলেক্ট",
                        icon = Icons.Rounded.InsertDriveFile,
                        enabled = !inspectingFile,
                        modifier = Modifier.weight(1f),
                        onClick = { multiFilePicker.launch(arrayOf("*/*")) }
                    )
                    ZentrixGlassButton(
                        text = "পুরো ফোল্ডার",
                        icon = Icons.Rounded.FolderOpen,
                        tint = ZentrixNeonGreen,
                        borderColor = ZentrixNeonGreen.copy(alpha = 0.6f),
                        enabled = !inspectingFile,
                        modifier = Modifier.weight(1f),
                        onClick = { folderPicker.launch(null) }
                    )
                }

                fileError?.let { Text(it, color = ZentrixDanger, style = MaterialTheme.typography.bodyMedium) }

                folderSummary?.let { fs ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ZentrixSurface),
                        border = BorderStroke(1.dp, if (fs.highRiskCount > 0) ZentrixDanger else ZentrixNeonGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Folder Scan Complete: ${fs.totalScanned} Files Scanned",
                                color = ZentrixSilver,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Clean: ${fs.cleanCount} · Caution: ${fs.cautionCount} · High Risk: ${fs.highRiskCount}",
                                color = if (fs.highRiskCount > 0) ZentrixDanger else ZentrixNeonGreen,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                fileReports.forEach { rep ->
                    HorizontalDivider(color = ZentrixBorder)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${rep.fileName} · [${rep.riskVerdict}]",
                            color = if (rep.isSafe) ZentrixNeonGreen else ZentrixDanger,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Type: ${rep.fileTypeLabel} · Size: ${rep.sizeBytes} bytes",
                            color = ZentrixSilverMuted,
                            style = MaterialTheme.typography.labelMedium
                        )
                        rep.packageName?.let { pkg ->
                            Text(
                                "Package: $pkg (v${rep.versionName ?: "1.0"})",
                                color = ZentrixSilver,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        Text("SHA-256: ${rep.sha256}", color = ZentrixSilver, style = MaterialTheme.typography.labelMedium)
                        rep.signingCertSha256?.let { cert ->
                            Text("Signer Cert SHA-256: ${cert.take(24)}...", color = ZentrixSilverMuted, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(rep.detail, color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)

                        ZentrixGlassButton(
                            text = if (aiBusyFile == rep.sha256) "AI বিশ্লেষণ করছে..." else "AI দিয়ে ফাইল বিশ্লেষণ করুন",
                            icon = Icons.Rounded.AutoAwesome,
                            tint = ZentrixNeonGreen,
                            borderColor = ZentrixNeonGreen.copy(alpha = 0.6f),
                            enabled = aiBusyFile == null,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                aiBusyFile = rep.sha256
                                aiError = null
                                scope.launch {
                                    val payload = "File Scan Report: Name=${rep.fileName}, Type=${rep.fileTypeLabel}, Size=${rep.sizeBytes}, Package=${rep.packageName ?: "N/A"}, Verdict=${rep.riskVerdict}, SHA256=${rep.sha256}, Detail=${rep.detail}"
                                    repository.analyzeWithAi("app", payload, "bn")
                                        .onSuccess { res -> aiFileResult = rep.fileName to res }
                                        .onFailure { ex -> aiError = ex.message }
                                    aiBusyFile = null
                                }
                            }
                        )
                    }
                }

                aiError?.let { Text(it, color = ZentrixWarning, style = MaterialTheme.typography.bodyMedium) }

                aiFileResult?.let { (fname, res) ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ZentrixSurface),
                        border = BorderStroke(1.dp, ZentrixNeonGreen),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("AI File Verdict ($fname): ${res.verdict} (${res.riskScore}/100)", color = ZentrixNeonGreen, fontWeight = FontWeight.Bold)
                            Text(res.banglaSummary, color = ZentrixSilver, style = MaterialTheme.typography.bodyMedium)
                            res.recommendedActions.forEach { act ->
                                Text("✓ $act", color = ZentrixNeonGreen, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.dp, ZentrixNeonGreen.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("রিস্ক ছাড়া ZENTRIX শেয়ার করুন (Safe Share)", color = ZentrixSilver, fontWeight = FontWeight.Bold)
                Text(
                    "অন্য ফোনে ZENTRIX শেয়ার করতে চাইলে প্রথমে অফিসিয়াল HTTPS লিংক শেয়ার করুন — এতে Play Protect বা অজানা অ্যাপের কোনো সতর্কতা দেখাবে না। চাইলে সাইন করা APK ও সরাসরি পাঠাতে পারবেন।",
                    color = ZentrixSilverMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ZentrixProButton(
                        text = "Safe Link",
                        icon = Icons.Rounded.Share,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            runCatching {
                                val chooser = Intent.createChooser(
                                    analyzer.createSafeShareLinkIntent(repository.getServerBaseUrl()),
                                    "Share Safe ZENTRIX Link"
                                )
                                context.startActivity(chooser)
                            }.onFailure { ex -> shareMessage = ex.message }
                        }
                    )
                    ZentrixGlassButton(
                        text = "APK শেয়ার",
                        icon = Icons.Rounded.Android,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            analyzer.createSafeApkShareIntent()
                                .onSuccess { sendIntent ->
                                    context.startActivity(Intent.createChooser(sendIntent, "Share ZENTRIX.apk"))
                                }
                                .onFailure { ex -> shareMessage = ex.message }
                        }
                    )
                }
                shareMessage?.let { Text(it, color = ZentrixWarning, style = MaterialTheme.typography.labelMedium) }
            }
        }

        audit?.let { res ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
                border = BorderStroke(1.dp, if (res.downloadApkFindings.isNotEmpty()) ZentrixWarning else ZentrixBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Downloads Folder APK Check", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                    if (res.downloadApkFindings.isEmpty()) {
                        Text("Downloads ফোল্ডারে কোনো অজানা .apk ইনস্টলার পাওয়া যায়নি (সম্পূর্ণ ফোল্ডার দেখতে উপরে 'পুরো ফোল্ডার' ব্যবহার করুন)।", color = ZentrixNeonGreen)
                    } else {
                        res.downloadApkFindings.forEach { apk ->
                            Text("• ${apk.fileName} (${apk.sizeBytes / 1024} KB)", color = ZentrixWarning, fontWeight = FontWeight.Medium)
                            Text("  ${apk.detail}", color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
                border = BorderStroke(1.dp, ZentrixBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Device Lock, Root, Wi-Fi & Private DNS", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                    res.devicePosture.forEach { check ->
                        Text(
                            "${check.title}: ${check.status}",
                            color = if (check.safe) ZentrixNeonGreen else ZentrixWarning,
                            fontWeight = FontWeight.Medium
                        )
                        Text(check.detail, color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.dp, ZentrixBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Android Security Controls", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                Text(
                    "সরাসরি ফোনের সেটিংস খুলে স্ক্রিন লক, Private DNS, Overlay বা Accessibility ঝুঁকি বন্ধ করুন:",
                    color = ZentrixSilverMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZentrixGlassButton(
                        text = "Screen Lock",
                        icon = Icons.Rounded.Lock,
                        modifier = Modifier.weight(1f),
                        onClick = { runCatching { context.startActivity(analyzer.createSecuritySettingsIntent()) } }
                    )
                    ZentrixGlassButton(
                        text = "Wi-Fi / DNS",
                        icon = Icons.Rounded.WifiLock,
                        modifier = Modifier.weight(1f),
                        onClick = { runCatching { context.startActivity(analyzer.createWirelessSettingsIntent()) } }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZentrixGlassButton(
                        text = "Overlay Apps",
                        icon = Icons.Rounded.Layers,
                        modifier = Modifier.weight(1f),
                        onClick = { runCatching { context.startActivity(analyzer.createOverlaySettingsIntent()) } }
                    )
                    ZentrixGlassButton(
                        text = "Accessibility",
                        icon = Icons.Rounded.AccessibilityNew,
                        modifier = Modifier.weight(1f),
                        onClick = { runCatching { context.startActivity(analyzer.createAccessibilitySettingsIntent()) } }
                    )
                }
                ZentrixGlassButton(
                    text = "Unknown App Install Sources",
                    icon = Icons.Rounded.AppSettingsAlt,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { runCatching { context.startActivity(analyzer.createUnknownSourcesSettingsIntent()) } }
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.dp, ZentrixBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Bangladesh Emergency & Fraud Response", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                Text("• bKash Official Helpline: 16247 · USSD: *247#", color = ZentrixSilverMuted)
                Text("• Nagad Official Helpline: 16167 · USSD: *167#", color = ZentrixSilverMuted)
                Text("• National Emergency / Cyber Crime Help: 999", color = ZentrixSilverMuted)
                Text("• সন্দেহজনক কল বা স্ক্যাম লিংকে পড়লে দ্রুত PIN পরিবর্তন করুন (কখনো কাউকে PIN/OTP দেবেন না)।", color = ZentrixNeonGreen)
            }
        }
    }
}
