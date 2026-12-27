package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID
import kotlin.system.exitProcess

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HAS_INTENT_DEBUG_TOKEN_KEY = "com.example.appcheck.HAS_INTENT_DEBUG_TOKEN"
private const val MANUAL_DEBUG_MODE_KEY = "com.example.appcheck.MANUAL_DEBUG_MODE_ENABLED"
private const val MANUAL_DEBUG_TOKEN_KEY = "com.example.appcheck.MANUAL_DEBUG_TOKEN"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private val UUID_REGEX = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)

object AppCheckRuntimeState {
    @Volatile
    var activeProviderLabel: String = "غير مهيأ"
        internal set

    @Volatile
    var lastTokenError: String? = null
        internal set

    @Volatile
    var isManualDebugActive: Boolean = false
        internal set
}

private fun appCheckPrefs(context: Context) = run {
    if (FirebaseApp.getApps(context).isEmpty()) {
        FirebaseApp.initializeApp(context)
    }
    val persistenceKey = FirebaseApp.getInstance().persistenceKey
    context.getSharedPreferences(
        "$DEBUG_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE
    )
}

fun getManualAppCheckConfig(context: Context): Pair<Boolean, String> {
    if (!BuildConfig.DEBUG) return false to ""
    return try {
        val prefs = appCheckPrefs(context)
        val enabled = prefs.getBoolean(MANUAL_DEBUG_MODE_KEY, false)
        val token = prefs.getString(MANUAL_DEBUG_TOKEN_KEY, "").orEmpty()
        enabled to token
    } catch (e: Exception) {
        Log.e(TAG, "Failed reading manual App Check config", e)
        false to ""
    }
}

fun isValidDebugTokenUuid(token: String): Boolean =
    UUID_REGEX.matches(token.trim())

/**
 * Enables manual DebugAppCheckProviderFactory mode for sideloaded debug APKs.
 * Writes synchronously with commit() so the next process launch picks up the exact token.
 */
fun enableManualDebugToken(context: Context, customToken: String? = null): Result<String> = try {
    val prefs = appCheckPrefs(context)
    val existing = prefs.getString(MANUAL_DEBUG_TOKEN_KEY, "").orEmpty().trim()
    val candidate = customToken?.trim().orEmpty()
    val finalToken = when {
        candidate.isNotEmpty() -> {
            if (!isValidDebugTokenUuid(candidate)) {
                return Result.failure(
                    IllegalArgumentException("صيغة التوكن غير صحيحة. يجب أن يكون بصيغة UUID مثل xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx")
                )
            }
            candidate.lowercase()
        }
        isValidDebugTokenUuid(existing) -> existing.lowercase()
        else -> UUID.randomUUID().toString().lowercase()
    }
    prefs.edit()
        .putBoolean(MANUAL_DEBUG_MODE_KEY, true)
        .putString(MANUAL_DEBUG_TOKEN_KEY, finalToken)
        .putString(DEBUG_SECRET_KEY, finalToken)
        .commit()
    Result.success(finalToken)
} catch (e: Exception) {
    Log.e(TAG, "Failed enabling manual debug token", e)
    Result.failure(e)
}

fun disableManualDebugToken(context: Context) {
    try {
        val prefs = appCheckPrefs(context)
        prefs.edit()
            .putBoolean(MANUAL_DEBUG_MODE_KEY, false)
            .commit()
    } catch (e: Exception) {
        Log.e(TAG, "Failed disabling manual debug token", e)
    }
}

fun restartAppProcess(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: return
    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(launchIntent)
    (context as? Activity)?.finishAffinity()
    exitProcess(0)
}

/**
 * Forces Firebase App Check to mint a fresh token so stale/expired cached tokens
 * are cleared before retrying AI Logic requests or running Settings diagnostics.
 */
suspend fun forceRefreshAppCheckToken(): Result<Long> = try {
    val result = FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
    AppCheckRuntimeState.lastTokenError = null
    Result.success(result.expireTimeMillis)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
    AppCheckRuntimeState.lastTokenError = msg
    Log.e(TAG, "Failed to force-refresh App Check token", e)
    Result.failure(e)
}

/**
 * Configures Firebase App Check before any UI or ViewModel touches Firebase AI Logic.
 * Must be called inside MainActivity.onCreate() with the launch intent.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val prefs = appCheckPrefs(context)

        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        val siteKey = if (resId != 0) context.getString(resId).trim() else ""
        val appCheck = FirebaseAppCheck.getInstance()
        AppCheckRuntimeState.isManualDebugActive = false

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val manualEnabled = prefs.getBoolean(MANUAL_DEBUG_MODE_KEY, false)
            val manualToken = prefs.getString(MANUAL_DEBUG_TOKEN_KEY, "").orEmpty().trim()

            if (!debugToken.isNullOrEmpty()) {
                // Synchronous commit() avoids race with DebugAppCheckProviderFactory initialization.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .putBoolean(HAS_INTENT_DEBUG_TOKEN_KEY, true)
                    .commit()
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckRuntimeState.activeProviderLabel = "Debug Token (Emulator)"
                Log.d(TAG, "DebugAppCheckProviderFactory installed with intent debug token.")
            } else if (manualEnabled && isValidDebugTokenUuid(manualToken)) {
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, manualToken)
                    .commit()
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckRuntimeState.isManualDebugActive = true
                AppCheckRuntimeState.activeProviderLabel = "Debug Token (Manual)"
                Log.d(TAG, "DebugAppCheckProviderFactory installed with manual debug token.")
            } else if (
                prefs.getBoolean(HAS_INTENT_DEBUG_TOKEN_KEY, false) &&
                !prefs.getString(DEBUG_SECRET_KEY, null).isNullOrEmpty()
            ) {
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckRuntimeState.activeProviderLabel = "Debug Token (Cached)"
                Log.d(TAG, "DebugAppCheckProviderFactory installed with cached intent debug token.")
            } else if (siteKey.isNotEmpty()) {
                // Standalone debug APK installed directly on a physical phone has no launch
                // debug token extra; default to reCAPTCHA Enterprise unless the user enables
                // Manual Debug Token mode in Settings.
                appCheck.installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                AppCheckRuntimeState.activeProviderLabel = "reCAPTCHA Enterprise"
                Log.d(TAG, "No intent debug token; RecaptchaAppCheckProviderFactory installed.")
            } else {
                Log.w(TAG, "No debug token or recaptcha_site_key found; installing DebugAppCheckProviderFactory.")
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckRuntimeState.activeProviderLabel = "Debug Token (Unregistered)"
            }
        } else {
            if (siteKey.isNotEmpty()) {
                appCheck.installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                AppCheckRuntimeState.activeProviderLabel = "reCAPTCHA Enterprise"
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                AppCheckRuntimeState.activeProviderLabel = "مفقود (recaptcha_site_key)"
                Log.e(TAG, "recaptcha_site_key string resource is missing or blank.")
            }
        }
        appCheck.setTokenAutoRefreshEnabled(true)
        AppCheckRuntimeState.lastTokenError = null
    } catch (e: Exception) {
        AppCheckRuntimeState.lastTokenError = e.localizedMessage ?: e.javaClass.simpleName
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
