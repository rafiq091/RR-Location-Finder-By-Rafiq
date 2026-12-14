package com.example.data

import android.content.Context
import android.os.Bundle
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.analytics

/**
 * Privacy-respecting Firebase Analytics wrapper.
 * Tracks anonymous app opens, screen views, and non-PII feature counts so the developer
 * can monitor installs and active usage in Firebase Console without collecting GPS coordinates
 * or personal data.
 */
object AnalyticsTracker {

    @Volatile
    private var cachedAnalytics: FirebaseAnalytics? = null

    private fun getAnalytics(context: Context): FirebaseAnalytics? {
        cachedAnalytics?.let { return it }
        return runCatching {
            val appContext = context.applicationContext
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            Firebase.analytics.also { cachedAnalytics = it }
        }.getOrNull()
    }

    fun logAppOpen(context: Context) {
        runCatching {
            getAnalytics(context)?.logEvent(FirebaseAnalytics.Event.APP_OPEN, null)
        }
    }

    fun logScreenView(context: Context, screenName: String) {
        runCatching {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.SCREEN_NAME, screenName)
                putString(FirebaseAnalytics.Param.SCREEN_CLASS, "SigLinkTacApp")
            }
            getAnalytics(context)?.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle)
        }
    }

    fun logFeatureUsed(context: Context, featureName: String) {
        runCatching {
            val bundle = Bundle().apply {
                putString("feature_name", featureName)
            }
            getAnalytics(context)?.logEvent("feature_used", bundle)
        }
    }
}
