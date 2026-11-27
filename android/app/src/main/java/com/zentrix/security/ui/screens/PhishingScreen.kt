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
import com.zentrix.security.data.model.UrlCheckResponse
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun PhishingScreen(repository: ZentrixRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var urlInput by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var aiLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<UrlCheckResponse?>(null) }
    var aiResult by remember { mutableStateOf<AiAnalyzeResponse?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("AI & Phishing Shield", style = MaterialTheme.typography.titleLarge, color = ZentrixSilver)
            TextButton(onClick = onBack) { Text("Back", color = ZentrixSilver) }
        }

        Text(
            "Inspect suspicious SMS, WhatsApp, or banking links using both on-device phishing detection and Gemini AI Threat Shield.",
            color = ZentrixSilverMuted,
            style = MaterialTheme.typography.bodyMedium
        )

        OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = { Text("Enter URL (e.g. https://bkash-bonus-verify.xyz)") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedButton(
            onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                if (!clip.isNullOrBlank()) {
                    urlInput = clip
                    error = null
                } else {
                    error = "ক্লিপবোর্ডে কোনো লিংক পাওয়া যায়নি।"
                }
            },
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, ZentrixBorder)
        ) {
            Text("ক্লিপবোর্ড থেকে লিংক পেস্ট করুন", color = ZentrixSilver)
        }

        Button(
            onClick = {
                loading = true
                error = null
                scope.launch {
                    repository.checkPhishingUrl(urlInput)
                        .onSuccess { result = it }
                        .onFailure { error = it.message ?: "URL check failed" }
                    loading = false
                }
            },
            enabled = !loading && urlInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack)
        ) {
            Text(if (loading) "Analyzing..." else "Inspect URL (Instant)", fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = {
                aiLoading = true
                aiError = null
                scope.launch {
                    repository.analyzeWithAi("url", urlInput, "bn")
                        .onSuccess { aiResult = it }
                        .onFailure { aiError = it.message ?: "AI analysis failed" }
                    aiLoading = false
                }
            },
            enabled = !aiLoading && urlInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            border = BorderStroke(1.dp, ZentrixNeonGreen)
        ) {
            Text(if (aiLoading) "Running AI Threat Shield..." else "Deep Analyze with Gemini AI", color = ZentrixNeonGreen)
        }

        error?.let { Text(it, color = ZentrixDanger) }
        aiError?.let { Text(it, color = ZentrixWarning) }

        result?.let { r ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurface),
                border = BorderStroke(1.dp, ZentrixBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Assessment: ${r.riskLevel} (Risk Index ${r.score}/100)",
                        color = if (r.riskLevel == "HIGH") ZentrixDanger else if (r.riskLevel == "SUSPICIOUS") ZentrixWarning else ZentrixNeonGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Host: ${r.hostname}", color = ZentrixSilver, style = MaterialTheme.typography.labelMedium)
                    Text("Engine: ${r.threatIntelSource}", color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
                    r.findings.forEach { f ->
                        Text("• [${f.severity}] ${f.title}: ${f.detail}", color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(r.limitationsNotice, color = ZentrixSilverMuted, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        aiResult?.let { ai ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
                border = BorderStroke(1.dp, ZentrixNeonGreen),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Gemini AI Verdict: ${ai.verdict} (${ai.riskScore}/100)",
                        color = if (ai.verdict == "HIGH_RISK") ZentrixDanger else if (ai.verdict == "SUSPICIOUS") ZentrixWarning else ZentrixNeonGreen,
                        fontWeight = FontWeight.Bold
                    )
                    Text(ai.banglaSummary, color = ZentrixSilver, style = MaterialTheme.typography.bodyMedium)
                    Text(ai.summary, color = ZentrixSilverMuted, style = MaterialTheme.typography.bodyMedium)
                    ai.indicators.forEach { ind ->
                        Text("• $ind", color = ZentrixWarning, style = MaterialTheme.typography.bodyMedium)
                    }
                    ai.recommendedActions.forEach { act ->
                        Text("✓ $act", color = ZentrixNeonGreen, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
