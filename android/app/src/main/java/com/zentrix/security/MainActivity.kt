package com.zentrix.security

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.zentrix.security.data.repository.ZentrixRepository
import com.zentrix.security.domain.ApkUpdater
import com.zentrix.security.domain.SecurityAnalyzer
import com.zentrix.security.ui.screens.*
import com.zentrix.security.ui.theme.*
import kotlinx.coroutines.delay

object ZentrixRoutes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val SCANNER = "scanner"
    const val AI_SHIELD = "ai_shield"
    const val MOBILE_TOOLS = "mobile_tools"
    const val BANKING = "banking"
    const val PHISHING = "phishing"
    const val SECURITY = "security"
    const val SUBSCRIPTION = "subscription"
    const val PAYMENT = "payment"
    const val LICENSE = "license"
    const val UPDATE = "update"
    const val SUPPORT = "support"
    const val SETTINGS = "settings"
}

class MainActivity : ComponentActivity() {
    private var incomingSharedFileUri by mutableStateOf<Uri?>(null)
    private var incomingSharedText by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingShareIntent(intent)
        val repository = ZentrixRepository(applicationContext)
        val analyzer = SecurityAnalyzer(applicationContext)
        val updater = ApkUpdater(applicationContext, repository)

        setContent {
            ZentrixTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = ZentrixBlack
                ) {
                    ZentrixAppNavHost(
                        repository = repository,
                        analyzer = analyzer,
                        updater = updater,
                        incomingSharedFileUri = incomingSharedFileUri,
                        onConsumeSharedFileUri = { incomingSharedFileUri = null },
                        incomingSharedText = incomingSharedText,
                        onConsumeSharedText = { incomingSharedText = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val streamUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        if (streamUri != null) {
            incomingSharedFileUri = streamUri
            return
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (!text.isNullOrBlank()) {
            incomingSharedText = text
        }
    }
}

@Composable
fun ZentrixAppNavHost(
    repository: ZentrixRepository,
    analyzer: SecurityAnalyzer,
    updater: ApkUpdater,
    incomingSharedFileUri: Uri? = null,
    onConsumeSharedFileUri: () -> Unit = {},
    incomingSharedText: String? = null,
    onConsumeSharedText: () -> Unit = {},
    navController: NavHostController = rememberNavController()
) {
    var selectedPlanId by remember { mutableIntStateOf(2) }
    var trialRemainingSec by remember { mutableLongStateOf(repository.getTrialRemainingSeconds()) }
    var licenseActive by remember { mutableStateOf(repository.hasCachedActiveLicense()) }
    var showUpgradeModal by remember { mutableStateOf(false) }
    var promptShownAfterExpiry by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val openWhatsApp: () -> Unit = {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/8801747570144"))
        context.startActivity(intent)
    }

    // 5-Minute (300s) free evaluation countdown & server license sync
    LaunchedEffect(Unit) {
        repository.ensureTrialStarted()
        repository.validateCurrentDeviceLicense().onSuccess { resp ->
            licenseActive = resp.valid
        }
        while (true) {
            licenseActive = repository.hasCachedActiveLicense()
            trialRemainingSec = repository.getTrialRemainingSeconds()
            if (!licenseActive && trialRemainingSec <= 0L && !promptShownAfterExpiry && currentRoute != ZentrixRoutes.SPLASH) {
                showUpgradeModal = true
                promptShownAfterExpiry = true
            }
            delay(1000L)
        }
    }

    val exemptFromModal = currentRoute in setOf(
        ZentrixRoutes.SPLASH,
        ZentrixRoutes.SUBSCRIPTION,
        ZentrixRoutes.PAYMENT,
        ZentrixRoutes.LICENSE,
        ZentrixRoutes.SUPPORT,
        ZentrixRoutes.SETTINGS
    )

    LaunchedEffect(incomingSharedFileUri, incomingSharedText) {
        if (incomingSharedFileUri != null) {
            navController.navigate(ZentrixRoutes.MOBILE_TOOLS) {
                launchSingleTop = true
            }
        } else if (!incomingSharedText.isNullOrBlank()) {
            navController.navigate(ZentrixRoutes.AI_SHIELD) {
                launchSingleTop = true
            }
        }
    }

    NavHost(navController = navController, startDestination = ZentrixRoutes.SPLASH) {
        composable(ZentrixRoutes.SPLASH) {
            SplashScreen {
                if (incomingSharedFileUri != null) {
                    navController.navigate(ZentrixRoutes.MOBILE_TOOLS) {
                        popUpTo(ZentrixRoutes.SPLASH) { inclusive = true }
                    }
                } else if (!incomingSharedText.isNullOrBlank()) {
                    navController.navigate(ZentrixRoutes.AI_SHIELD) {
                        popUpTo(ZentrixRoutes.SPLASH) { inclusive = true }
                    }
                } else {
                    navController.navigate(ZentrixRoutes.HOME) {
                        popUpTo(ZentrixRoutes.SPLASH) { inclusive = true }
                    }
                }
            }
        }
        composable(ZentrixRoutes.HOME) {
            HomeScreen(
                repository = repository,
                analyzer = analyzer,
                trialRemainingSec = trialRemainingSec,
                isLicenseActive = licenseActive,
                onPromptUpgrade = { showUpgradeModal = true },
                onNavigate = { route ->
                    if (!licenseActive && trialRemainingSec <= 0L && route !in setOf(
                            ZentrixRoutes.SUBSCRIPTION,
                            ZentrixRoutes.PAYMENT,
                            ZentrixRoutes.LICENSE,
                            ZentrixRoutes.SUPPORT,
                            ZentrixRoutes.SETTINGS
                        )
                    ) {
                        showUpgradeModal = true
                    } else {
                        navController.navigate(route)
                    }
                },
                onOpenWhatsApp = openWhatsApp
            )
        }
        composable(ZentrixRoutes.SCANNER) {
            ScannerScreen(
                analyzer = analyzer,
                repository = repository,
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.AI_SHIELD) {
            AiShieldScreen(
                analyzer = analyzer,
                repository = repository,
                initialSharedText = incomingSharedText,
                onConsumeSharedText = onConsumeSharedText,
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.MOBILE_TOOLS) {
            MobileToolsScreen(
                analyzer = analyzer,
                repository = repository,
                initialSharedFileUri = incomingSharedFileUri,
                onConsumeSharedFileUri = onConsumeSharedFileUri,
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.BANKING) {
            BankingScreen(analyzer = analyzer, onBack = { navController.popBackStack() })
        }
        composable(ZentrixRoutes.PHISHING) {
            PhishingScreen(repository = repository, onBack = { navController.popBackStack() })
        }
        composable(ZentrixRoutes.SECURITY) {
            SecurityScreen(
                analyzer = analyzer,
                repository = repository,
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.SUBSCRIPTION) {
            SubscriptionScreen(
                repository = repository,
                onSelectPlan = { planId ->
                    selectedPlanId = planId
                    navController.navigate(ZentrixRoutes.PAYMENT)
                },
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.PAYMENT) {
            PaymentScreen(
                repository = repository,
                selectedPlanId = selectedPlanId,
                onGoToLicense = { navController.navigate(ZentrixRoutes.LICENSE) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.LICENSE) {
            LicenseScreen(repository = repository, onBack = { navController.popBackStack() })
        }
        composable(ZentrixRoutes.UPDATE) {
            UpdateScreen(
                repository = repository,
                updater = updater,
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.SUPPORT) {
            SupportScreen(
                repository = repository,
                onOpenWhatsApp = openWhatsApp,
                onBack = { navController.popBackStack() }
            )
        }
        composable(ZentrixRoutes.SETTINGS) {
            SettingsScreen(
                repository = repository,
                onOpenWhatsApp = openWhatsApp,
                onBack = { navController.popBackStack() }
            )
        }
    }

    if (showUpgradeModal && !licenseActive && !exemptFromModal) {
        AlertDialog(
            onDismissRequest = { showUpgradeModal = false },
            containerColor = ZentrixSurface,
            title = {
                Text(
                    "৫ মিনিটের ফ্রি ট্রায়াল শেষ — লাইসেন্স কিনুন",
                    color = ZentrixNeonGreen,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "আপনি ৫ মিনিট ধরে ZENTRIX সুরক্ষা ব্যবহার করেছেন। সব অটো-স্ক্যান, AI থ্রেট শিল্ড ও রিয়েল-টাইম ব্যাংকিং সুরক্ষা চালু রাখতে লাইসেন্স অ্যাক্টিভ করুন।",
                        color = ZentrixSilver,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "• Lifetime License: BDT 200 (১টি Android ডিভাইস)\n• bKash Send Money: 01747570144\n• TrxID জমা দিয়ে ZTX লাইসেন্স কী নিন",
                        color = ZentrixSilverMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUpgradeModal = false
                        navController.navigate(ZentrixRoutes.SUBSCRIPTION)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ZentrixNeonGreen, contentColor = ZentrixBlack)
                ) {
                    Text("লাইসেন্স কিনুন (BDT 200)", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            showUpgradeModal = false
                            navController.navigate(ZentrixRoutes.LICENSE)
                        },
                        border = BorderStroke(1.dp, ZentrixBorder)
                    ) {
                        Text("Key দিন", color = ZentrixSilver)
                    }
                    TextButton(onClick = openWhatsApp) {
                        Text("WhatsApp", color = ZentrixNeonGreen)
                    }
                }
            }
        )
    }
}

@Composable
private fun SplashScreen(onDone: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(800)
        onDone()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ZentrixBlack),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "ZENTRIX",
                style = MaterialTheme.typography.headlineLarge,
                color = ZentrixSilver
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Your Digital World. Our Protection.",
                style = MaterialTheme.typography.bodyMedium,
                color = ZentrixNeonGreen
            )
        }
    }
}
