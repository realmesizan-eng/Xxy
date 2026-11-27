package com.zentrix.security.data.repository

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.zentrix.security.BuildConfig
import com.zentrix.security.data.model.*
import com.zentrix.security.data.network.ZentrixApiService
import com.zentrix.security.domain.SecurityAnalyzer
import java.security.MessageDigest

class ZentrixRepository(
    private val context: Context
) {
    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "zentrix_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private var api: ZentrixApiService = ZentrixApiService.create(getServerBaseUrl())

    fun getServerBaseUrl(): String =
        prefs.getString("server_base_url", BuildConfig.ZENTRIX_API_BASE_URL)
            ?: BuildConfig.ZENTRIX_API_BASE_URL

    fun updateServerBaseUrl(rawUrl: String): Result<String> = runCatching {
        val trimmed = rawUrl.trim()
        require(trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            "Server URL must start with https:// or http://"
        }
        val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        api = ZentrixApiService.create(normalized)
        prefs.edit().putString("server_base_url", normalized).apply()
        normalized
    }

    fun getSavedToken(): String? = prefs.getString("auth_token", null)
    fun getSavedEmail(): String? = prefs.getString("user_email", null)
    fun getSavedName(): String? = prefs.getString("user_name", null)
    fun getSavedPhone(): String? = prefs.getString("user_phone", null)
    fun isLocalProfileOnly(): Boolean = prefs.getBoolean("is_local_profile", false)

    fun isProtectionEnabled(): Boolean = prefs.getBoolean("protection_enabled", true)

    fun setProtectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("protection_enabled", enabled).apply()
    }

    fun hasCachedActiveLicense(): Boolean = prefs.getBoolean("license_active_cached", false)

    fun setCachedLicenseActive(active: Boolean) {
        prefs.edit().putBoolean("license_active_cached", active).apply()
    }

    fun ensureTrialStarted(): Long {
        val existing = prefs.getLong("trial_started_at_ms", 0L)
        if (existing > 0L) return existing
        val now = System.currentTimeMillis()
        prefs.edit().putLong("trial_started_at_ms", now).apply()
        return now
    }

    fun getTrialRemainingSeconds(): Long {
        if (hasCachedActiveLicense()) return 300L
        val started = ensureTrialStarted()
        val elapsedSec = ((System.currentTimeMillis() - started) / 1000L).coerceAtLeast(0L)
        return (300L - elapsedSec).coerceAtLeast(0L)
    }

    fun isTrialExpired(): Boolean {
        if (hasCachedActiveLicense()) return false
        return getTrialRemainingSeconds() <= 0L
    }

    fun saveSession(token: String, user: AuthUser) {
        prefs.edit()
            .putString("auth_token", token)
            .putString("user_email", user.email)
            .putString("user_name", user.fullName)
            .putString("user_phone", user.phone)
            .putBoolean("is_local_profile", false)
            .apply()
    }

    /**
     * Saves a local-only device profile so users on real phones can use all on-device security
     * tools immediately even before connecting a hosted backend server. Never grants a fake license.
     */
    fun saveLocalProfile(fullName: String, email: String, phone: String) {
        prefs.edit()
            .remove("auth_token")
            .putString("user_name", fullName.trim().ifBlank { "ZENTRIX User" })
            .putString("user_email", email.trim())
            .putString("user_phone", phone.trim())
            .putBoolean("is_local_profile", true)
            .apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove("auth_token")
            .remove("user_email")
            .remove("user_name")
            .remove("user_phone")
            .remove("is_local_profile")
            .apply()
    }

    /**
     * Generates a stable, privacy-preserving SHA-256 device identifier derived from ANDROID_ID
     * and app package namespace. Preserves license binding across APK updates without collecting IMEI.
     */
    @SuppressLint("HardwareIds")
    fun getDeviceIdentifier(): String {
        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        val raw = "${context.packageName}:$androidId:${Build.MANUFACTURER}:${Build.MODEL}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun getDeviceLabel(): String = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"

    private fun bearerHeader(): String = "Bearer ${getSavedToken().orEmpty()}"

    /**
     * Automatically establishes a device-bound session with the configured backend server
     * without requiring a Sign In screen. Returns null silently if no remote server is reachable.
     */
    suspend fun ensureDeviceSession(): String? {
        val existing = getSavedToken()
        if (!existing.isNullOrBlank()) return existing
        val server = getServerBaseUrl()
        if (server.contains(".example")) return null
        return try {
            val resp = api.createDeviceSession(DeviceSessionRequest(getDeviceIdentifier(), getDeviceLabel()))
            val body = resp.body()
            if (resp.isSuccessful && body != null) {
                saveSession(body.token, body.user)
                body.token
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun register(fullName: String, email: String, phone: String, password: String): Result<AuthResponse> =
        runCatching {
            val resp = api.register(RegisterRequest(fullName, email, phone, password))
            if (!resp.isSuccessful || resp.body() == null) {
                error("Registration failed (${resp.code()}): ${resp.errorBody()?.string().orEmpty()}")
            }
            val body = resp.body()!!
            saveSession(body.token, body.user)
            body
        }

    suspend fun login(email: String, password: String): Result<AuthResponse> =
        runCatching {
            val resp = api.login(LoginRequest(email, password))
            if (!resp.isSuccessful || resp.body() == null) {
                error("Sign in failed (${resp.code()}): Check email and password.")
            }
            val body = resp.body()!!
            saveSession(body.token, body.user)
            body
        }

    suspend fun fetchPlans(): Result<PlansResponse> = runCatching {
        try {
            val resp = api.getPlans()
            resp.body() ?: defaultOfflinePlans()
        } catch (_: Exception) {
            defaultOfflinePlans()
        }
    }

    private fun defaultOfflinePlans(): PlansResponse = PlansResponse(
        paymentNumber = "01747570144",
        paymentMethod = "Manual bKash Send Money",
        plans = listOf(
            SubscriptionPlan(
                id = 1,
                code = "MONTHLY_GUARD",
                name = "ZENTRIX Monthly Protection",
                billingType = "monthly",
                priceBdt = 50,
                durationDays = 30,
                deviceLimit = 1,
                description = "30-day renewable Android security license for 1 device (Admin configurable)."
            ),
            SubscriptionPlan(
                id = 2,
                code = "LIFETIME_GUARD",
                name = "ZENTRIX Lifetime License",
                billingType = "lifetime",
                priceBdt = 200,
                durationDays = null,
                deviceLimit = 1,
                description = "One-time BDT 200 manual bKash Send Money to 01747570144. Activates on 1 Android device only."
            )
        )
    )

    private fun <T> cleanHttpError(resp: retrofit2.Response<T>, fallback: String): String {
        val contentType = resp.headers()["Content-Type"].orEmpty().lowercase()
        if (contentType.contains("text/html") || resp.code() == 404) {
            return "সার্ভার কানেক্টেড নয় (HTTP ${resp.code()}) — অনুগ্রহ করে Settings-এ আপনার পাবলিক HTTPS / Render সার্ভার URL দিন।"
        }
        val raw = runCatching { resp.errorBody()?.string().orEmpty() }.getOrDefault("")
        if (raw.contains("<!DOCTYPE", ignoreCase = true) || raw.contains("<html", ignoreCase = true)) {
            return "সার্ভার থেকে সঠিক JSON পাওয়া যায়নি (HTTP ${resp.code()})।"
        }
        return raw.ifBlank { "$fallback (HTTP ${resp.code()})" }
    }

    suspend fun submitManualPayment(
        planId: Int,
        senderNumber: String,
        transactionId: String,
        note: String
    ): Result<PaymentSubmitResponse> = runCatching {
        val token = ensureDeviceSession()
            ?: error("লাইভ পেমেন্ট সার্ভার কানেক্টেড নয়। Settings -> Server URL থেকে আপনার Render HTTPS সার্ভার দিন অথবা WhatsApp 01747570144-এ TrxID পাঠান।")
        val resp = api.submitPayment(
            "Bearer $token",
            PaymentSubmitRequest(planId, senderNumber, transactionId, note)
        )
        if (!resp.isSuccessful || resp.body() == null) {
            error(cleanHttpError(resp, "Payment submission rejected"))
        }
        resp.body()!!
    }

    suspend fun fetchMyPayments(): Result<List<PaymentRecord>> = runCatching {
        val token = ensureDeviceSession() ?: return@runCatching emptyList()
        val resp = api.getMyPayments("Bearer $token")
        resp.body()?.payments ?: emptyList()
    }

    suspend fun activateLicense(licenseKey: String): Result<LicenseActivateResponse> = runCatching {
        val token = ensureDeviceSession()
            ?: error("লাইসেন্স যাচাই করতে Settings -> Backend Server URL-এ আপনার Render সার্ভার দিন।")
        val resp = api.activateLicense(
            "Bearer $token",
            LicenseActivateRequest(licenseKey, getDeviceIdentifier(), getDeviceLabel())
        )
        if (!resp.isSuccessful || resp.body() == null) {
            error(cleanHttpError(resp, "License activation failed"))
        }
        val body = resp.body()!!
        if (body.status == "ACTIVE") {
            setCachedLicenseActive(true)
        }
        body
    }

    suspend fun validateCurrentDeviceLicense(): Result<LicenseValidateResponse> = runCatching {
        val token = ensureDeviceSession()
        if (token.isNullOrBlank()) {
            return@runCatching LicenseValidateResponse(valid = false, status = "LOCAL_MODE", license = null)
        }
        val resp = api.validateLicense("Bearer $token", LicenseValidateRequest(getDeviceIdentifier()))
        val contentType = resp.headers()["Content-Type"].orEmpty().lowercase()
        if (!resp.isSuccessful || contentType.contains("text/html") || resp.body() == null) {
            return@runCatching LicenseValidateResponse(valid = false, status = "LOCAL_MODE", license = null)
        }
        val body = resp.body()!!
        setCachedLicenseActive(body.valid)
        body
    }

    suspend fun fetchLicenseStatus(): Result<List<LicenseDetail>> = runCatching {
        val token = ensureDeviceSession() ?: return@runCatching emptyList()
        val resp = api.getLicenseStatus("Bearer $token")
        resp.body()?.licenses ?: emptyList()
    }

    suspend fun checkPhishingUrl(url: String): Result<UrlCheckResponse> = runCatching {
        val server = getServerBaseUrl()
        val shouldTryRemote = !server.contains(".example")
        if (shouldTryRemote) {
            try {
                val resp = api.checkUrl(UrlCheckRequest(url))
                val contentType = resp.headers()["Content-Type"].orEmpty().lowercase()
                if (resp.isSuccessful && resp.body() != null && !contentType.contains("text/html")) {
                    return@runCatching resp.body()!!
                }
            } catch (_: Exception) {
                // Fall back seamlessly to on-device ZENTRIX heuristic & lookalike engine
            }
        }
        SecurityAnalyzer(context).analyzeUrlLocally(url)
    }

    suspend fun testServerConnection(): Result<String> = runCatching {
        val server = getServerBaseUrl()
        val resp = api.healthCheck()
        val contentType = resp.headers()["Content-Type"].orEmpty().lowercase()
        if (!resp.isSuccessful || contentType.contains("text/html")) {
            error("সার্ভার পাওয়া যায়নি (HTTP ${resp.code()}) — এটি প্রাইভেট প্রিভিউ লিংক হতে পারে। Render/পাবলিক HTTPS সার্ভার URL ব্যবহার করুন।")
        }
        "সার্ভার কানেক্টেড (200 OK): $server"
    }

    suspend fun analyzeWithAi(mode: String, content: String, lang: String = "bn"): Result<AiAnalyzeResponse> = runCatching {
        val server = getServerBaseUrl()
        val shouldTryRemote = !server.contains(".example")
        if (shouldTryRemote) {
            try {
                val resp = api.analyzeWithAi(AiAnalyzeRequest(mode = mode, content = content, lang = lang))
                val contentType = resp.headers()["Content-Type"].orEmpty().lowercase()
                if (resp.isSuccessful && resp.body() != null && !contentType.contains("text/html")) {
                    return@runCatching resp.body()!!
                }
            } catch (_: Exception) {
                // Fall back transparently to ZENTRIX On-Device AI Engine
            }
        }
        SecurityAnalyzer(context).analyzeThreatLocally(mode = mode, content = content, lang = lang)
    }

    suspend fun checkAppUpdate(): Result<LatestUpdateResponse> = runCatching {
        val resp = api.checkUpdates(BuildConfig.VERSION_CODE)
        val contentType = resp.headers()["Content-Type"].orEmpty().lowercase()
        if (!resp.isSuccessful || contentType.contains("text/html") || resp.body() == null) {
            error(cleanHttpError(resp, "Update server unavailable"))
        }
        resp.body()!!
    }

    suspend fun fetchSupportInfo(): Result<SupportInfoResponse> = runCatching {
        try {
            val resp = api.getSupportInfo()
            val contentType = resp.headers()["Content-Type"].orEmpty().lowercase()
            if (resp.isSuccessful && !contentType.contains("text/html") && resp.body() != null) {
                resp.body()!!
            } else {
                defaultOfflineSupportInfo()
            }
        } catch (_: Exception) {
            defaultOfflineSupportInfo()
        }
    }

    private fun defaultOfflineSupportInfo(): SupportInfoResponse = SupportInfoResponse(
        appName = "ZENTRIX",
        tagline = "Your Digital World. Our Protection.",
        supportNumber = "01747570144",
        whatsappUrl = "https://wa.me/8801747570144",
        paymentMethod = "Manual bKash Send Money",
        bkashReceiverNumber = "01747570144",
        affiliationDisclaimer = "ZENTRIX is an independent Android cybersecurity application and is not affiliated with bKash Limited or Nagad Limited.",
        securityDisclosure = "ZENTRIX never collects banking PINs, OTPs, or passwords, and never reads private banking app data.",
        helpTopics = listOf(
            SupportHelpTopic(
                id = "payment",
                title = "Manual bKash Payment Instructions",
                steps = listOf(
                    "Open the official bKash app and select Send Money.",
                    "Send BDT 200 (Lifetime) or Monthly plan amount to 01747570144.",
                    "Copy the official Transaction ID (TrxID) from your bKash confirmation SMS.",
                    "Submit your sender number and TrxID in Payment screen or WhatsApp 01747570144. Never share PIN/OTP."
                )
            ),
            SupportHelpTopic(
                id = "license",
                title = "Single-Device License Activation",
                steps = listOf(
                    "After manual TrxID approval, enter your ZTX license key in License Activation.",
                    "One lifetime license activates on one Android device only."
                )
            ),
            SupportHelpTopic(
                id = "updates",
                title = "Verified APK Updates",
                steps = listOf(
                    "Check Update Center for official SHA-256 verified APK builds.",
                    "ZENTRIX never silently installs APKs and preserves your license after updating."
                )
            )
        ),
        faqs = listOf(
            SupportFaq(
                q = "Can one Lifetime License be used on two phones?",
                a = "No. One BDT 200 lifetime license activates on one Android device only."
            ),
            SupportFaq(
                q = "Why are screenshots not accepted as payment proof?",
                a = "Screenshots can be forged. Only verified bKash Transaction IDs are approved."
            )
        )
    )
}
