package com.example.core

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp

class MedStaffApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        runCatching {
            FirebaseApp.initializeApp(this)
        }.onFailure { err ->
            Log.e(TAG, "Firebase initialization warning: ${err.message}", err)
        }
        // Initializes named Firestore database + 100MB PersistentCacheSettings before first query
        container = AppContainer(this)
    }

    companion object {
        private const val TAG = "MedStaffApp"
    }
}
