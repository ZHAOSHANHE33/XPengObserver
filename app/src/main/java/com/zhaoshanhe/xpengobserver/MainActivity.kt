package com.zhaoshanhe.xpengobserver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.zhaoshanhe.xpengobserver.data.CarRepository
import com.zhaoshanhe.xpengobserver.ui.MyAppTheme
import com.zhaoshanhe.xpengobserver.ui.RootScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CarRepository.init(this)
        setContent {
            val themeMode by CarRepository.settings.themeMode.collectAsState()
            val dynamicColor by CarRepository.settings.dynamicColor.collectAsState()
            MyAppTheme(
                dark = when (themeMode) {
                    1 -> false
                    2 -> true
                    else -> androidx.compose.foundation.isSystemInDarkTheme()
                },
                dynamicColor = dynamicColor,
            ) {
                RootScreen()
            }
        }
    }
}
