package com.example.firebase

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

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HAS_INTENT_DEBUG_TOKEN_KEY = "com.example.appcheck.HAS_INTENT_DEBUG_TOKEN"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object AppCheckRuntimeState {
    @Volatile
    var activeProviderLabel: String = "غير مهيأ"
        internal set

    @Volatile
    var lastTokenError: String? = null
        internal set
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

        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )

        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        val siteKey = if (resId != 0) context.getString(resId).trim() else ""
        val appCheck = FirebaseAppCheck.getInstance()

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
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
                // debug token extra; use reCAPTCHA Enterprise instead of generating an
                // unregistered random UUID debug token that fails Firebase AI Logic attestation.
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
