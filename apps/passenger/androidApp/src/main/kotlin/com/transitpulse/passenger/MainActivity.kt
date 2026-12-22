package com.transitpulse.passenger

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.transitpulse.core.di.initStellarKoin
import com.transitpulse.core.update.AppBuildInfo

class PassengerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initStellarKoin()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { PassengerApp(AppBuildInfo(BuildConfig.UPDATE_KEY, BuildConfig.VERSION_CODE)) }
    }
}
