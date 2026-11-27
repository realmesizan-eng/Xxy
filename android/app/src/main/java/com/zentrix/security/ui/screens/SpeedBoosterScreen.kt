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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zentrix.security.domain.BoostExecutionResult
import com.zentrix.security.domain.DeviceSpeedStats
import com.zentrix.security.domain.PerformanceOptimizer
import com.zentrix.security.ui.components.SecurityScoreGauge
import com.zentrix.security.ui.components.ZentrixGlassButton
import com.zentrix.security.ui.components.ZentrixProButton
import com.zentrix.security.ui.components.ZentrixTopHeader
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SpeedBoosterScreen(
    optimizer: PerformanceOptimizer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var stats by remember { mutableStateOf<DeviceSpeedStats?>(null) }
    var boosting by remember { mutableStateOf(false) }
    var boostResult by remember { mutableStateOf<BoostExecutionResult?>(null) }

    suspend fun refreshStats() {
        stats = withContext(Dispatchers.Default) {
            optimizer.inspectDeviceStats()
        }
    }

    LaunchedEffect(Unit) {
        refreshStats()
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
            title = "Turbo Speed Booster",
            subtitle = "RAM অপটিমাইজার ও স্টোরেজ ক্লিনার",
            onBack = onBack
        )

        // Hero RAM & Storage Gauge Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixSurfaceElevated),
            border = BorderStroke(1.5.dp, ZentrixCyan),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val freePercent = stats?.let { 100 - it.usedRamPercent } ?: 75
                    SecurityScoreGauge(
                        score = freePercent,
                        protectionOn = true,
                        scanning = boosting,
                        size = 104.dp
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (boosting) "ফোন সুপারফাস্ট হচ্ছে..." else "সিস্টেম স্পিড স্ট্যাটাস",
                            style = MaterialTheme.typography.titleMedium,
                            color = ZentrixCyan
                        )
                        stats?.let { st ->
                            Text(
                                text = "RAM ফ্রি: ${st.availableRamMb} MB / ${st.totalRamMb} MB (${st.usedRamPercent}% ব্যবহৃত)",
                                color = ZentrixSilver,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "স্টোরেজ ফ্রি: ${java.lang.String.format(java.util.Locale.US, "%.1f", st.freeStorageGb)} GB / ${java.lang.String.format(java.util.Locale.US, "%.1f", st.totalStorageGb)} GB",
                                color = ZentrixSilverMuted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "অস্থায়ী স্ক্যান ক্যাশে: ${st.cleanableCacheKb} KB",
                                color = ZentrixNeonGreen,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                ZentrixProButton(
                    text = if (boosting) "Turbo Boost চলছে..." else "১-ট্যাপে মোবাইল সুপারফাস্ট করুন (Boost)",
                    icon = Icons.Rounded.Bolt,
                    accentColor = ZentrixCyan,
                    enabled = !boosting,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        boosting = true
                        scope.launch {
                            delay(400)
                            val res = withContext(Dispatchers.Default) {
                                optimizer.runTurboBoost()
                            }
                            boostResult = res
                            refreshStats()
                            boosting = false
                        }
                    }
                )

                boostResult?.let { res ->
                    Surface(
                        color = ZentrixGreenSoft,
                        border = BorderStroke(1.dp, ZentrixNeonGreen.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Turbo Boost সম্পন্ন হয়েছে!",
                                color = ZentrixNeonGreen,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "• ব্যাকগ্রাউন্ড প্রসেস পরিষ্কার: ${res.trimmedProcessesCount}টি অ্যাপ",
                                color = ZentrixSilver,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "• ক্যাশে মুক্ত: ${res.clearedCacheKb} KB · বর্তমান ফ্রি RAM: ${res.afterAvailableRamMb} MB (+${res.freedRamMb} MB ফ্রি)",
                                color = ZentrixSilver,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        // System Storage Settings Shortcut
        ZentrixGlassButton(
            text = "Android সিস্টেম স্টোরেজ ম্যানেজার খুলুন",
            icon = Icons.Rounded.Storage,
            tint = ZentrixSilver,
            borderColor = ZentrixBorder,
            modifier = Modifier.fillMaxWidth(),
            onClick = { runCatching { context.startActivity(optimizer.createStorageSettingsIntent()) } }
        )

        // Heavy Apps Quick Cache & Background Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = ZentrixCardGlass),
            border = BorderStroke(1.dp, ZentrixBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "বড় অ্যাপের ক্যাশে ও ব্যাকগ্রাউন্ড ক্লিনআপ",
                    color = ZentrixSilver,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Chrome, Facebook বা TikTok-এর জমা হওয়া শত শত MB ক্যাশে পরিষ্কার করতে সরাসরি App Info -> Storage -> Clear Cache ব্যবহার করুন:",
                    color = ZentrixSilverMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
                stats?.heavyUserApps?.forEach { (appName, pkgName) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(appName, color = ZentrixSilver, fontWeight = FontWeight.Medium)
                            Text(pkgName, color = ZentrixSilverMuted, style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(optimizer.createAppDetailsIntent(pkgName)) }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ZentrixBorder),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Clear Cache", color = ZentrixCyan, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    HorizontalDivider(color = ZentrixBorder.copy(alpha = 0.6f))
                }
            }
        }
    }
}
