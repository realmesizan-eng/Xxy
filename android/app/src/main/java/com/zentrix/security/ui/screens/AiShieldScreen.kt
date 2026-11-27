package com.zentrix.security.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zentrix.security.data.model.AiAnalyzeResponse
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.domain.SecurityAnalyzer
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiShieldScreen(
    analyzer: SecurityAnalyzer,
    repository: ZentrixRepository,
    initialSharedText: String? = null,
    onConsumeSharedText: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedMode by remember { mutableStateOf("general") } // general (full audit), url, sms, app
    var inputText by remember { mutableStateOf("") }
    var serverUrlInput by remember { mutableStateOf(repository.getServerBaseUrl()) }
    var serverStatusMsg by remember { mutableStateOf<String?>(null) }
    var showServerBox by remember { mutableStateOf(repository.getServerBaseUrl().contains(".example")) }

    var aiBusy by remember { mutableStateOf(false) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var aiResult by remember { mutableStateOf<AiAnalyzeResponse?>(null) }
    var localNotes by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(initialSharedText) {
        if (!initialSharedText.isNullOrBlank()) {
            val trimmed = initialSharedText.trim()
            selectedMode = if (trimmed.contains("http://") || trimmed.contains("https://")) "url" else "sms"
            inputText = trimmed
            onConsumeSharedText()
        }
    }

    fun readClipboard(): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotBlank() }
    }

    suspend fun runFullDeviceAiAudit() {
        selectedMode = "general"
        aiBusy = true
        aiError = null
        localNotes = emptyList()
        val auditSummary = withContext(Dispatchers.Default) {
            analyzer.runFullSystemAudit().buildAiAuditPrompt()
        }
        inputText = auditSummary
        repository.analyzeWithAi("general", auditSummary, "bn")
            .onSuccess { aiResult = it }
            .onFailure {
                aiError = it.message
                showServerBox = true
            }
        aiBusy = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("ZENTRIX AI Shield", style = MaterialTheme.typography.titleLarge, color = ZentrixSilver)
            TextButton(onClick = onBack) { Text("Back", color = ZentrixSilver) }
        }

        Text(
            "ফোন স্ক্যান, সন্দেহজনক লিংক, বিকাশ/নগদ প্রতারণা SMS কিংবা যেকোনো নিরাপত্তা প্রশ্ন Gemini 4 AI দিয়ে সাথে সাথে যাচাই করুন।",
            color = ZentrixSilverMuted,
            style = MaterialTheme.typography.bodyMedium
        )

        // 1-Tap Full Device AI Audit CTA
        Button(
            onClick = { scope.launch { runFullDeviceAiAudit() } },
            enabled = !aiBusy,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack)
        ) {
            Text(
                if (aiBusy && selectedMode == "general") "AI পুরো ফোন পরীক্ষা করছে..." else "১-ট্যাপে পুরো ফোনের AI অডিট করুন",
                fontWeight = FontWeight.Bold
            )
        }

        // Mode Tabs
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "general" to "Full / Q&A",
                "url" to "Link",
                "sms" to "SMS",
                "app" to "App"
            ).forEach { (mode, label) ->
                val active = selectedMode == mode
                OutlinedButton(
                    onClick = {
                        selectedMode = mode
                        aiError = null
                        if (mode == "url" && inputText.isBlank()) {
                            inputText = "https://bkash-bonus-verify.xyz/claim-otp"
                        } else if (mode == "sms" && inputText.isBlank()) {
                            inputText = "আপনার বিকাশ অ্যাকাউন্ট বন্ধ হয়ে যাবে। ৬ ডিজিটের OTP শেয়ার করুন।"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, if (active) ZentrixNeonGreen else ZentrixBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (active) ZentrixSurfaceElevated else ZentrixSurface
                    )
                ) {
                    Text(
                        label,
                        color = if (active) ZentrixNeonGreen else ZentrixSilver,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            label = {
                Text(
                    when (selectedMode) {
                        "url" -> "লিংক বা ডোমেইন লিখুন"
                        "sms" -> "সন্দেহজনক SMS বা মেসেজ পেস্ট করুন"
                        "app" -> "অ্যাপের নাম, প্যাকেজ বা পারমিশন লিখুন"
                        else -> "ফোনের রিপোর্ট বা আপনার নিরাপত্তা প্রশ্ন লিখুন"
                    }
                )
            },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val clip = readClipboard()
                    if (clip != null) {
                        inputText = clip
                        aiError = null
                    } else {
                        aiError = "ক্লিপবোর্ডে কোনো লেখা পাওয়া যায়নি।"
                    }
                },
                border = BorderStroke(1.dp, ZentrixBorder)
            ) {
                Text("Paste Clipboard", color = ZentrixSilver)
            }

            Button(
                onClick = {
                    aiBusy = true
                    aiError = null
                    localNotes = emptyList()
                    scope.launch {
                        // Also run fast local check when relevant
                        if (selectedMode == "sms") {
                            localNotes = analyzer.analyzeSmsLocally(inputText)
                        } else if (selectedMode == "url") {
                            runCatching { analyzer.analyzeUrlLocally(inputText) }.onSuccess { res ->
                                localNotes = listOf("Local Check: ${res.riskLevel} (${res.score}/100)") +
                                    res.findings.map { "${it.title}: ${it.detail}" }
                            }
                        }

                        repository.analyzeWithAi(selectedMode, inputText, "bn")
                            .onSuccess { aiResult = it }
                            .onFailure {
                                aiError = it.message
                                showServerBox = true
                            }
                        aiBusy = false
                    }
                },
                enabled = !aiBusy && inputText.isNotBlank(),
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack)
            ) {
                Text(if (aiBusy) "AI বিশ্লেষণ চলছে..." else "Gemini AI দিয়ে যাচাই করুন", fontWeight = FontWeight.Bold)
            }
        }

        if (localNotes.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurface),
                border = BorderStroke(1.dp, ZentrixBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("On-Device Instant Check", color = ZentrixWarning, fontWeight = FontWeight.SemiBold)
                    localNotes.forEach { n ->
                        Text("• $n", color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        aiError?.let { err ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurface),
                border = BorderStroke(1.dp, ZentrixWarning),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(err, color = ZentrixWarning, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { showServerBox = !showServerBox }) {
                        Text(
                            if (showServerBox) "Hide Server Setup" else "Configure AI Backend Server URL",
                            color = ZentrixNeonGreen
                        )
                    }
                }
            }
        }

        if (showServerBox) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
                border = BorderStroke(1.dp, ZentrixBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AI Backend Server URL (Phone Connection)", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                    Text(
                        "ফোনে লাইভ Gemini AI ব্যবহার করতে আপনার হোস্ট করা HTTPS সার্ভার URL অথবা একই Wi-Fi তে থাকা পিসির IP দিন (যেমন http://192.168.1.5:3000)।",
                        color = ZentrixSilverMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = serverUrlInput,
                        onValueChange = { serverUrlInput = it },
                        label = { Text("Server URL") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                repository.updateServerBaseUrl(serverUrlInput)
                                    .onSuccess { saved ->
                                        serverUrlInput = saved
                                        scope.launch {
                                            repository.testServerConnection()
                                                .onSuccess { ok ->
                                                    serverStatusMsg = ok
                                                    aiError = null
                                                }
                                                .onFailure { ex -> serverStatusMsg = "Saved, but unreachable: ${ex.message}" }
                                        }
                                    }
                                    .onFailure { serverStatusMsg = it.message }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack)
                        ) {
                            Text("Save & Test")
                        }
                    }
                    serverStatusMsg?.let { Text(it, color = ZentrixNeonGreen, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }

        aiResult?.let { ai ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
                border = BorderStroke(1.5.dp, ZentrixNeonGreen),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Gemini AI Verdict: ${ai.verdict} · Risk ${ai.riskScore}/100",
                        color = if (ai.verdict == "HIGH_RISK") ZentrixDanger else if (ai.verdict == "SUSPICIOUS") ZentrixWarning else ZentrixNeonGreen,
                        fontWeight = FontWeight.Bold
                    )
                    Text(ai.banglaSummary, color = ZentrixSilver, style = MaterialTheme.typography.bodyMedium)
                    Text(ai.summary, color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
                    if (ai.indicators.isNotEmpty()) {
                        HorizontalDivider(color = ZentrixBorder)
                        ai.indicators.forEach { ind ->
                            Text("• $ind", color = ZentrixWarning, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (ai.recommendedActions.isNotEmpty()) {
                        HorizontalDivider(color = ZentrixBorder)
                        ai.recommendedActions.forEach { act ->
                            Text("✓ $act", color = ZentrixNeonGreen, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
