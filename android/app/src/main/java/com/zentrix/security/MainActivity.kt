package com.zentrix.security

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                        updater = updater
                    )
                }
            }
        }
    }
}

@Composable
fun ZentrixAppNavHost(
    repository: ZentrixRepository,
    analyzer: SecurityAnalyzer,
    updater: ApkUpdater,
    navController: NavHostController = rememberNavController()
) {
    var selectedPlanId by remember { mutableIntStateOf(2) }
    val context = LocalContext.current
    val openWhatsApp: () -> Unit = {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/8801747570144"))
        context.startActivity(intent)
    }

    NavHost(navController = navController, startDestination = ZentrixRoutes.SPLASH) {
        composable(ZentrixRoutes.SPLASH) {
            SplashScreen {
                navController.navigate(ZentrixRoutes.HOME) {
                    popUpTo(ZentrixRoutes.SPLASH) { inclusive = true }
                }
            }
        }
        composable(ZentrixRoutes.HOME) {
            HomeScreen(
                repository = repository,
                analyzer = analyzer,
                onNavigate = { route -> navController.navigate(route) },
                onOpenWhatsApp = openWhatsApp
            )
        }
        composable(ZentrixRoutes.SCANNER) {
            ScannerScreen(analyzer = analyzer, onBack = { navController.popBackStack() })
        }
        composable(ZentrixRoutes.BANKING) {
            BankingScreen(analyzer = analyzer, onBack = { navController.popBackStack() })
        }
        composable(ZentrixRoutes.PHISHING) {
            PhishingScreen(repository = repository, onBack = { navController.popBackStack() })
        }
        composable(ZentrixRoutes.SECURITY) {
            SecurityScreen(analyzer = analyzer, onBack = { navController.popBackStack() })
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
}

@Composable
private fun SplashScreen(onDone: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(900)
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
