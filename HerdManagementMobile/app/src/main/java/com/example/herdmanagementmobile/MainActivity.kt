package com.example.herdmanagementmobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.herdmanagementmobile.data.reminders.ReminderService
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAuthManager
import com.example.herdmanagementmobile.data.settings.AppearanceRepository
import com.example.herdmanagementmobile.data.settings.AppearanceSettings
import com.example.herdmanagementmobile.data.settings.ReminderSettingsRepository
import com.example.herdmanagementmobile.data.sync.SyncManager
import com.example.herdmanagementmobile.ui.navigation.HerdShell
import com.example.herdmanagementmobile.ui.theme.HerdManagementMobileTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var syncManager: SyncManager

    @Inject
    lateinit var appearance: AppearanceRepository

    @Inject
    lateinit var jarmarkAuth: JarmarkAuthManager

    @Inject
    lateinit var reminders: ReminderService

    @Inject
    lateinit var reminderSettings: ReminderSettingsRepository

    /** Ekran wskazany przez dotknięte powiadomienie; powłoka otwiera go i zeruje. */
    private val openRoute = MutableStateFlow<String?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Odtworzenie po zmianie konfiguracji nie może drugi raz użyć jednorazowego kodu.
        if (savedInstanceState == null) {
            handleJarmarkRedirect(intent)
            handleOpenRoute(intent)
        }
        syncManager.scheduleSync()
        // Cykliczne pobieranie zmian wprowadzonych poza urządzeniem (np. przez asystenta LLM).
        syncManager.schedulePeriodicSync()
        reminders.scheduleDaily()
        askForNotificationsOnce()
        setContent {
            val look by appearance.settings.collectAsState(initial = AppearanceSettings())
            val route by openRoute.collectAsState()
            HerdManagementMobileTheme(
                darkTheme = look.darkTheme(isSystemInDarkTheme()),
                highContrast = look.highContrast,
                dynamicColor = look.dynamicColor,
            ) {
                HerdShell(
                    openRoute = route,
                    onRouteOpened = { openRoute.value = null },
                )
            }
        }
    }

    /** Aktywność ma tryb singleTask — powrót z przeglądarki trafia tutaj, a nie do nowej instancji. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleJarmarkRedirect(intent)
        handleOpenRoute(intent)
    }

    private fun handleOpenRoute(intent: Intent?) {
        val route = intent?.getStringExtra(EXTRA_OPEN_ROUTE) ?: return
        intent.removeExtra(EXTRA_OPEN_ROUTE)
        openRoute.value = route
    }

    /**
     * Android 13+ wymaga zgody na powiadomienia. Aplikacja pyta raz, przy pierwszym
     * uruchomieniu; później zgodę można dać w ustawieniach przypomnień.
     */
    private fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        lifecycleScope.launch {
            if (reminderSettings.current().permissionAsked) return@launch
            reminderSettings.markPermissionAsked()
            val granted = ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        const val EXTRA_OPEN_ROUTE = "open_route"
    }

    /** Kończy logowanie do jarmark.pl po przekierowaniu z my.soft.house. */
    private fun handleJarmarkRedirect(intent: Intent?) {
        val uri = intent?.data
        if (!jarmarkAuth.isRedirect(uri)) return
        intent?.data = null
        lifecycleScope.launch { jarmarkAuth.completeLogin(uri!!) }
    }
}
