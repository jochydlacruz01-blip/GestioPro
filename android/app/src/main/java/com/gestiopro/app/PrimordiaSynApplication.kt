package com.gestiopro.app

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Installs the Play Integrity App Check provider before Firebase callable requests.
 * Enforcement stays disabled until the Android app and provider are registered
 * and verified in Firebase Console. Debug/sideloaded builds may not receive
 * Play Integrity tokens; they remain usable while server enforcement is disabled.
 */
class PrimordiaSynApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)?.let {
            val appCheck = FirebaseAppCheck.getInstance(it)
            appCheck.installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance()
            )
        }
    }
}
