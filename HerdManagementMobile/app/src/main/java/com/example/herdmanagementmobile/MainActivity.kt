package com.example.herdmanagementmobile

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAuthManager
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.herdmanagementmobile.data.settings.AppearanceRepository
import com.example.herdmanagementmobile.data.settings.AppearanceSettings
import com.example.herdmanagementmobile.data.sync.SyncManager
import com.example.herdmanagementmobile.ui.navigation.HerdShell
import com.example.herdmanagementmobile.ui.theme.HerdManagementMobileTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var syncManager: SyncManager

    @Inject
    lateinit var appearance: AppearanceRepository

    @Inject
    lateinit var jarmarkAuth: JarmarkAuthManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Odtworzenie po zmianie konfiguracji nie może drugi raz użyć jednorazowego kodu.
        if (savedInstanceState == null) handleJarmarkRedirect(intent)
        syncManager.scheduleSync()
        // Cykliczne pobieranie zmian wprowadzonych poza urządzeniem (np. przez asystenta LLM).
        syncManager.schedulePeriodicSync()
        setContent {
            val look by appearance.settings.collectAsState(initial = AppearanceSettings())
            HerdManagementMobileTheme(
                darkTheme = look.darkTheme(isSystemInDarkTheme()),
                highContrast = look.highContrast,
                dynamicColor = look.dynamicColor,
            ) {
                HerdShell()
            }
        }
    }

    /** Aktywność ma tryb singleTask — powrót z przeglądarki trafia tutaj, a nie do nowej instancji. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleJarmarkRedirect(intent)
    }

    /** Kończy logowanie do jarmark.pl po przekierowaniu z my.soft.house. */
    private fun handleJarmarkRedirect(intent: Intent?) {
        val uri = intent?.data
        if (!jarmarkAuth.isRedirect(uri)) return
        intent?.data = null
        lifecycleScope.launch { jarmarkAuth.completeLogin(uri!!) }
    }
}
