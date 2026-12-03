package com.stellarelite.driver

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.stellarelite.core.di.initStellarKoin
import com.stellarelite.core.update.AppBuildInfo

class DriverApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initStellarKoin()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { DriverApp(AppBuildInfo(BuildConfig.UPDATE_KEY, BuildConfig.VERSION_CODE)) }
    }
}
