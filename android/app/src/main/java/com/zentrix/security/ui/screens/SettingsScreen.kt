package com.zentrix.security.ui.screens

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zentrix.security.BuildConfig
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.ui.components.ZentrixGlassButton
import com.zentrix.security.ui.components.ZentrixProButton
import com.zentrix.security.ui.components.ZentrixTopHeader
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    repository: ZentrixRepository,
    onToggleProtection: (Boolean) -> Unit,
    onOpenWhatsApp: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var protectionOn by remember { mutableStateOf(repository.isProtectionEnabled()) }
    var serverUrl by remember { mutableStateOf(repository.getServerBaseUrl()) }
    var serverMsg by remember { mutableStateOf<String?>(null) }
    var serverHealthy by remember { mutableStateOf<Boolean?>(null) }
    var testingServer by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ZentrixTopHeader(
            title = "Settings & Privacy",
            subtitle = "সার্ভার কানেকশন, শিল্ড ও প্রাইভেসি",
            onBack = onBack
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.2.dp, if (protectionOn) ZentrixNeonGreen.copy(alpha = 0.7f) else ZentrixBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("ZENTRIX Live Notification Shield", color = ZentrixSilver, fontWeight = FontWeight.Bold)
                    Text(
                        if (protectionOn) {
                            "ON — স্ট্যাটাস বার নোটিফিকেশন, Chrome ডাউনলোড ও নতুন অ্যাপ মনিটর সক্রিয়"
                        } else {
                            "OFF — রিয়েল-টাইম নোটিফিকেশন শিল্ড বন্ধ রয়েছে"
                        },
                        color = if (protectionOn) ZentrixNeonGreen else ZentrixDanger,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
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
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.dp, ZentrixBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Backend & Admin Server URL", color = ZentrixSilver, fontWeight = FontWeight.Bold)
                Text(
                    "নোট: আপনার অ্যাপের Deep Scan, Speed Booster ও On-Device AI অফলাইনেও কাজ করে। লাইভ লাইসেন্স ও পেমেন্ট সিঙ্ক করতে আপনার পাবলিক HTTPS / Render সার্ভার URL এখানে সেভ করুন (ওয়েব অ্যাডমিন প্যানেল খুলুন ব্রাউজারে /admin ঠিকানায়)।",
                    color = ZentrixSilverMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Public HTTPS or Render Server URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ZentrixProButton(
                        text = "Save URL",
                        icon = Icons.Rounded.Save,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            repository.updateServerBaseUrl(serverUrl)
                                .onSuccess {
                                    serverUrl = it
                                    serverHealthy = null
                                    serverMsg = "Saved URL: $it"
                                }
                                .onFailure {
                                    serverHealthy = false
                                    serverMsg = it.message
                                }
                        }
                    )
                    ZentrixGlassButton(
                        text = if (testingServer) "Testing..." else "Test Server",
                        icon = Icons.Rounded.NetworkCheck,
                        tint = ZentrixCyan,
                        borderColor = ZentrixCyan.copy(alpha = 0.6f),
                        enabled = !testingServer,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            repository.updateServerBaseUrl(serverUrl)
                                .onSuccess { saved ->
                                    serverUrl = saved
                                    testingServer = true
                                    scope.launch {
                                        repository.testServerConnection()
                                            .onSuccess { ok ->
                                                serverHealthy = true
                                                serverMsg = ok
                                            }
                                            .onFailure { ex ->
                                                serverHealthy = false
                                                serverMsg = ex.message
                                            }
                                        testingServer = false
                                    }
                                }
                                .onFailure {
                                    serverHealthy = false
                                    serverMsg = it.message
                                }
                        }
                    )
                }
                serverMsg?.let { msg ->
                    Text(
                        text = msg,
                        color = when (serverHealthy) {
                            true -> ZentrixNeonGreen
                            false -> ZentrixWarning
                            null -> ZentrixSilver
                        },
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.dp, ZentrixBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Device & Build Information", color = ZentrixSilver, fontWeight = FontWeight.Bold)
                Text("Device: ${repository.getDeviceLabel()}", color = ZentrixSilverMuted)
                Text("Device ID: ${repository.getDeviceIdentifier()}", color = ZentrixNeonGreen, style = MaterialTheme.typography.labelMedium)
                Text("App Version: ${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})", color = ZentrixSilverMuted)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.dp, ZentrixBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Privacy Policy & Scan Limitations", color = ZentrixSilver, fontWeight = FontWeight.Bold)
                Text(
                    "• ZENTRIX requests only essential Android permissions and follows Google Play data safety standards.",
                    color = ZentrixSilverMuted
                )
                Text(
                    "• ZENTRIX never collects or stores bKash/Nagad PINs, OTPs, passwords, or private banking app data.",
                    color = ZentrixSilverMuted
                )
                Text(
                    "• Security scans inspect package metadata, permission combinations, and URL structures. No cybersecurity app can guarantee 100% protection against zero-day threats.",
                    color = ZentrixSilverMuted
                )
                Text(
                    "• Terms of Service: One lifetime license (BDT 200) is valid for one Android device. Licenses may be revoked if obtained fraudulently.",
                    color = ZentrixSilverMuted
                )
            }
        }

        ZentrixProButton(
            text = "WhatsApp Support (01747570144)",
            icon = Icons.Rounded.SupportAgent,
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenWhatsApp
        )
    }
}
