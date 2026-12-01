package com.example.herdmanagementmobile.ui.screens.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAccount
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkLoginState
import com.example.herdmanagementmobile.data.settings.ThemeMode
import com.example.herdmanagementmobile.ui.common.openInCustomTab
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val appearance by viewModel.appearance.collectAsState()
    val jarmarkAccount by viewModel.jarmarkAccount.collectAsState()
    val jarmarkLogin by viewModel.jarmarkLogin.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val remindersEnabled by viewModel.remindersEnabled.collectAsState()

    // Zgoda na powiadomienia może się zmienić w ustawieniach systemu — odświeżana po powrocie.
    var notificationsAllowed by remember { mutableStateOf(viewModel.notificationsAllowed()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) notificationsAllowed = viewModel.notificationsAllowed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { notificationsAllowed = viewModel.notificationsAllowed() }
    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            (context as? Activity)?.shouldShowRequestPermissionRationale(
                Manifest.permission.POST_NOTIFICATIONS,
            ) != false
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // Po trwałej odmowie (albo wyłączeniu w systemie) zostają ustawienia aplikacji.
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }

    // Wynik logowania przychodzi po powrocie z przeglądarki (MainActivity.onNewIntent).
    LaunchedEffect(jarmarkLogin) {
        val message = when (val login = jarmarkLogin) {
            is JarmarkLoginState.Success ->
                "Połączono z jarmark.pl" + (login.email?.let { " jako $it" } ?: "") + "."
            is JarmarkLoginState.Failed -> login.message
            else -> null
        }
        if (message != null) {
            viewModel.acknowledgeJarmarkLogin()
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ustawienia") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Wróć")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FarmSection(
                state = state,
                onProducerChange = viewModel::onProducerChange,
                onHoldingChange = viewModel::onHoldingChange,
                onSave = {
                    viewModel.save {
                        scope.launch { snackbarHostState.showSnackbar("Zapisano dane gospodarstwa.") }
                    }
                },
            )

            MarketplaceSection(
                state = state,
                configured = viewModel.jarmarkConfigured,
                account = jarmarkAccount,
                loginInProgress = jarmarkLogin == JarmarkLoginState.InProgress,
                onLocationChange = viewModel::onLocationChange,
                onContactChange = viewModel::onContactChange,
                onSave = {
                    viewModel.saveMarketplace {
                        scope.launch { snackbarHostState.showSnackbar("Zapisano dane do ogłoszeń.") }
                    }
                },
                onConnect = {
                    scope.launch {
                        runCatching { viewModel.beginJarmarkLogin() }
                            .onSuccess { context.openInCustomTab(it) }
                            .onFailure { snackbarHostState.showSnackbar(it.message ?: "Nie można rozpocząć logowania.") }
                    }
                },
                onDisconnect = viewModel::logoutJarmark,
            )

            RemindersSection(
                enabled = remindersEnabled,
                allowed = notificationsAllowed,
                onEnabledChange = { on ->
                    viewModel.setRemindersEnabled(on)
                    if (on && !notificationsAllowed) requestNotifications()
                },
                onAllow = requestNotifications,
                onCheckNow = {
                    viewModel.checkRemindersNow { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
                },
            )

            AppearanceSection(
                themeMode = appearance.themeMode,
                highContrast = appearance.highContrast,
                dynamicColor = appearance.dynamicColor,
                onThemeMode = viewModel::onThemeMode,
                onHighContrast = viewModel::onHighContrast,
                onDynamicColor = viewModel::onDynamicColor,
            )

            AboutSection()
        }
    }
}

@Composable
private fun FarmSection(
    state: SettingsState,
    onProducerChange: (String) -> Unit,
    onHoldingChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    SettingsCard(title = "Gospodarstwo") {
        Text(
            text = "Te dwa numery identyfikują Cię wobec systemu IRZplus. " +
                "Aplikacja wysyła je z każdym zgłoszeniem zdarzenia.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = state.producerNumber,
            onValueChange = onProducerChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Numer producenta") },
            singleLine = true,
            isError = state.producerError != null,
        )

        OutlinedTextField(
            value = state.holdingNumber,
            onValueChange = onHoldingChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Numer siedziby stada") },
            singleLine = true,
            isError = state.holdingError != null,
        )

        Button(onClick = onSave, enabled = state.loaded, modifier = Modifier.fillMaxWidth()) {
            Text("Zapisz dane gospodarstwa")
        }
    }
}

/**
 * Dane do ogłoszeń sprzedażowych oraz połączenie z kontem jarmark.pl. Logowanie
 * odbywa się w przeglądarce — aplikacja nie przechowuje hasła rolnika.
 */
@Composable
private fun MarketplaceSection(
    state: SettingsState,
    configured: Boolean,
    account: JarmarkAccount?,
    loginInProgress: Boolean,
    onLocationChange: (String) -> Unit,
    onContactChange: (String) -> Unit,
    onSave: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    SettingsCard(title = "Ogłoszenia i jarmark.pl") {
        Text(
            text = "Lokalizacja i kontakt trafiają do każdego ogłoszenia wystawionego " +
                "w jarmark.pl. Kontakt widzi tylko portal — nie jest publikowany.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = state.locationLabel,
            onValueChange = onLocationChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Lokalizacja") },
            placeholder = { Text("np. gm. Sejny, woj. podlaskie") },
            singleLine = true,
        )

        OutlinedTextField(
            value = state.contactRoute,
            onValueChange = onContactChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Kontakt dla kupujących") },
            placeholder = { Text("np. telefon 600 100 200") },
            singleLine = true,
        )

        Button(onClick = onSave, enabled = state.loaded, modifier = Modifier.fillMaxWidth()) {
            Text("Zapisz dane do ogłoszeń")
        }

        HorizontalDivider()

        when {
            !configured -> Text(
                text = "Integracja z jarmark.pl nie jest skonfigurowana w tej kompilacji " +
                    "(brak jarmark.clientId w local.properties).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )

            account != null -> {
                InfoRow("Konto jarmark.pl", account.email ?: "połączone")
                OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
                    Text("Wyloguj z jarmark.pl")
                }
            }

            else -> {
                Text(
                    text = "Połącz konto, aby wystawiać ogłoszenia w portalu jarmark.pl " +
                        "jednym przyciskiem. Zalogujesz się na stronie my.soft.house.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Przycisk pozostaje aktywny: rolnik mógł zamknąć kartę przeglądarki bez logowania.
                Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loginInProgress) "Zaloguj ponownie" else "Połącz konto jarmark.pl")
                }
            }
        }
    }
}

@Composable
private fun AppearanceSection(
    themeMode: ThemeMode,
    highContrast: Boolean,
    dynamicColor: Boolean,
    onThemeMode: (ThemeMode) -> Unit,
    onHighContrast: (Boolean) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
) {
    SettingsCard(title = "Wygląd") {
        Text(
            text = "Motyw",
            style = MaterialTheme.typography.titleSmall,
        )
        Column(modifier = Modifier.selectableGroup()) {
            ThemeMode.entries.forEach { mode ->
                ChoiceRow(
                    label = mode.label,
                    selected = themeMode == mode,
                    onSelect = { onThemeMode(mode) },
                )
            }
        }

        HorizontalDivider()

        SwitchRow(
            title = "Wysoki kontrast (czarno-biały)",
            description = "Usuwa kolory i zostawia samą różnicę jasności. " +
                "W pełnym słońcu ekran jest wtedy czytelniejszy.",
            checked = highContrast,
            onChange = onHighContrast,
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SwitchRow(
                title = "Kolory z tapety systemu",
                description = "Dopasowuje barwy aplikacji do motywu Androida. " +
                    "Wyłączone przy wysokim kontraście.",
                checked = dynamicColor,
                enabled = !highContrast,
                onChange = onDynamicColor,
            )
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                onClick = onSelect,
                role = Role.RadioButton,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Codzienne przypomnienia: termin zgłoszenia do IRZplus i koniec karencji. „Sprawdź
 * teraz” pokazuje dzisiejsze przypomnienia od razu, bez czekania na poranne sprawdzenie.
 */
@Composable
private fun RemindersSection(
    enabled: Boolean,
    allowed: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onAllow: () -> Unit,
    onCheckNow: () -> Unit,
) {
    SettingsCard(title = "Przypomnienia") {
        SwitchRow(
            title = "Codzienne przypomnienia",
            description = "Codziennie o 7:00 — zgłoszenia do IRZplus, którym kończy się termin " +
                "albo które rejestr odrzucił, oraz ostatni dzień karencji po leczeniu.",
            checked = enabled,
            onChange = onEnabledChange,
        )

        if (enabled && !allowed) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.NotificationsOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = "Telefon blokuje powiadomienia z aplikacji — przypomnienia nie dotrą.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
            }
            Button(onClick = onAllow, modifier = Modifier.fillMaxWidth()) {
                Text("Zezwól na powiadomienia")
            }
        }

        OutlinedButton(
            onClick = onCheckNow,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Sprawdź teraz")
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun AboutSection() {
    SettingsCard(title = "O aplikacji") {
        InfoRow("Nazwa", "Inteligentny asystent hodowcy bydła")
        InfoRow("Przeznaczenie", "Ewidencja stada i zgłoszenia do IRZplus (ARiMR)")
        Text(
            text = "Aplikacja nie zastępuje Portalu IRZplus — pomaga przygotować " +
                "i wysłać zgłoszenia w ustawowym terminie 7 dni.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(0.dp))
            content()
        }
    }
}
