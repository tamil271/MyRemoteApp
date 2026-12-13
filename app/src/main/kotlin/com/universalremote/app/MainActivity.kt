package com.universalremote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universalremote.app.ui.navigation.RemoteNavHost
import com.universalremote.app.ui.theme.UniversalRemoteTheme
import com.universalremote.core.security.UserPreferences
import com.universalremote.core.security.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferencesRepository: UserPreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences()
            )
            UniversalRemoteTheme(themePreference = prefs.themePreference) {
                RemoteNavHost(onboardingCompleted = prefs.onboardingCompleted)
            }
        }
    }
}
