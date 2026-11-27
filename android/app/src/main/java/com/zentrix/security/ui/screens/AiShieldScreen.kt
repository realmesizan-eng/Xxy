package com.zentrix.security.ui.screens

import android.content.ClipboardManager
import android.content.Context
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
import com.zentrix.security.domain.SecurityAnalyzer
import com.zentrix.security.ui.components.ZentrixGlassButton
import com.zentrix.security.ui.components.ZentrixProButton
import com.zentrix.security.ui.components.ZentrixTopHeader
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

    var selectedMode by remember { mutableStateOf("general") }
    var inputText by remember { mutableStateOf("") }
    var serverUrlInput by remember { mutableStateOf(repository.getServerBaseUrl()) }
    var serverStatusMsg by remember { mutableStateOf<String?>(null) }
    var showServerBox by remember { mutableStateOf(false) }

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
            .onFailure { aiError = it.message }
        aiBusy = false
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
            title = "ZENTRIX AI Shield",
            subtitle = "Hybrid On-Device + Gemini AI Engine",
            onBack = onBack
        )

        Text(
            "ফোন অডিট, সন্দেহজনক লিংক, বিকাশ/নগদ প্রতারণা SMS কিংবা যেকোনো নিরাপত্তা প্রশ্ন অফলাইন ও অনলাইন হাইব্রিড AI দিয়ে সাথে সাথে যাচাই করুন।",
            color = ZentrixSilverMuted,
            style = MaterialTheme.typography.bodyMedium
        )

        ZentrixProButton(
            text = if (aiBusy && selectedMode == "general") "AI পুরো ফোন পরীক্ষা করছে..." else "১-ট্যাপে পুরো ফোনের AI অডিট করুন",
            icon = Icons.Rounded.AutoAwesome,
            enabled = !aiBusy,
            modifier = Modifier.fillMaxWidth(),
            onClick = { scope.launch { runFullDeviceAiAudit() } }
        )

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
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    border = BorderStroke(1.dp, if (active) ZentrixNeonGreen else ZentrixBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (active) ZentrixGreenSoft else ZentrixSurface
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
            shape = RoundedCornerShape(14.dp),
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ZentrixGlassButton(
                text = "Paste",
                icon = Icons.Rounded.ContentPaste,
                modifier = Modifier.weight(0.75f),
                onClick = {
                    val clip = readClipboard()
                    if (clip != null) {
                        inputText = clip
                        aiError = null
                    } else {
                        aiError = "ক্লিপবোর্ডে কোনো লেখা পাওয়া যায়নি।"
                    }
                }
            )

            ZentrixProButton(
                text = if (aiBusy) "বিশ্লেষণ চলছে..." else "AI দিয়ে যাচাই করুন",
                icon = Icons.Rounded.Security,
                enabled = !aiBusy && inputText.isNotBlank(),
                modifier = Modifier.weight(1.25f),
                onClick = {
                    aiBusy = true
                    aiError = null
                    localNotes = emptyList()
                    scope.launch {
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
                            .onFailure { aiError = it.message }
                        aiBusy = false
                    }
                }
            )
        }

        if (localNotes.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
                border = BorderStroke(1.dp, ZentrixBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(err, color = ZentrixWarning, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        TextButton(onClick = { showServerBox = !showServerBox }) {
            Text(
                if (showServerBox) "Hide AI Backend Server Setup" else "Configure AI Backend Server URL (Optional)",
                color = ZentrixCyan
            )
        }

        if (showServerBox) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
                border = BorderStroke(1.dp, ZentrixBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("AI Backend Server URL (Optional Cloud Gemini)", color = ZentrixSilver, fontWeight = FontWeight.SemiBold)
                    Text(
                        "অফলাইনেও ZENTRIX AI কাজ করে। লাইভ ক্লাউড Gemini সার্ভার যোগ করতে Render বা পাবলিক HTTPS সার্ভার URL দিয়ে Test করুন।",
                        color = ZentrixSilverMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = serverUrlInput,
                        onValueChange = { serverUrlInput = it },
                        label = { Text("Server URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    ZentrixProButton(
                        text = "Save & Test Server",
                        icon = Icons.Rounded.NetworkCheck,
                        accentColor = ZentrixCyan,
                        onClick = {
                            repository.updateServerBaseUrl(serverUrlInput)
                                .onSuccess { saved ->
                                    serverUrlInput = saved
                                    scope.launch {
                                        repository.testServerConnection()
                                            .onSuccess { ok -> serverStatusMsg = ok }
                                            .onFailure { ex -> serverStatusMsg = ex.message }
                                    }
                                }
                                .onFailure { serverStatusMsg = it.message }
                        }
                    )
                    serverStatusMsg?.let { Text(it, color = ZentrixNeonGreen, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }

        aiResult?.let { ai ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
                border = BorderStroke(1.5.dp, ZentrixNeonGreen),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "AI Verdict: ${ai.verdict} · Risk ${ai.riskScore}/100",
                        color = if (ai.verdict == "HIGH_RISK") ZentrixDanger else if (ai.verdict == "SUSPICIOUS") ZentrixWarning else ZentrixNeonGreen,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Engine: ${ai.model}", color = ZentrixCyan, style = MaterialTheme.typography.labelMedium)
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
