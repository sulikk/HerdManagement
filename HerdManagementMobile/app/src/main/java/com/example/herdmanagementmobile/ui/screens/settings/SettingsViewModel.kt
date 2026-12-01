package com.example.herdmanagementmobile.ui.screens.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.herdmanagementmobile.data.reminders.ReminderNotifier
import com.example.herdmanagementmobile.data.reminders.ReminderService
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAccount
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkAuthManager
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkLoginState
import com.example.herdmanagementmobile.data.settings.AppearanceRepository
import com.example.herdmanagementmobile.data.settings.AppearanceSettings
import com.example.herdmanagementmobile.data.settings.FarmSettingsRepository
import com.example.herdmanagementmobile.data.settings.ReminderSettingsRepository
import com.example.herdmanagementmobile.data.settings.ThemeMode
import com.example.herdmanagementmobile.domain.validation.HoldingNumber
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsState(
    val producerNumber: String = "",
    val holdingNumber: String = "",
    val producerError: String? = null,
    val holdingError: String? = null,
    val locationLabel: String = "",
    val contactRoute: String = "",
    val loaded: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: FarmSettingsRepository,
    private val appearanceRepository: AppearanceRepository,
    private val jarmarkAuth: JarmarkAuthManager,
    private val reminderSettings: ReminderSettingsRepository,
    private val reminders: ReminderService,
    private val notifier: ReminderNotifier,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    val remindersEnabled: StateFlow<Boolean> = reminderSettings.settings
        .map { it.enabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** Czy system pozwala pokazywać powiadomienia (zgoda mogła zmienić się poza aplikacją). */
    fun notificationsAllowed(): Boolean = notifier.canNotify()

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch { reminderSettings.setEnabled(enabled) }
    }

    fun checkRemindersNow(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val today = reminders.today()
            val message = when {
                !remindersEnabled.value -> "Przypomnienia są wyłączone."
                today.isEmpty -> "Dziś nic nie wymaga przypomnienia."
                !notifier.canNotify() -> "Brak zgody na powiadomienia — włącz ją poniżej."
                else -> {
                    reminders.notifyNow()
                    val parts = listOfNotNull(
                        today.deadlines.size.takeIf { it > 0 }?.let { "zgłoszenia: $it" },
                        today.withdrawalEnds.size.takeIf { it > 0 }?.let { "koniec karencji: $it" },
                    )
                    "Wysłano przypomnienie (${parts.joinToString(", ")})."
                }
            }
            onResult(message)
        }
    }

    val appearance: StateFlow<AppearanceSettings> = appearanceRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppearanceSettings())

    val jarmarkConfigured: Boolean get() = jarmarkAuth.isConfigured

    val jarmarkAccount: StateFlow<JarmarkAccount?> = jarmarkAuth.account
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val jarmarkLogin: StateFlow<JarmarkLoginState> = jarmarkAuth.loginState

    init {
        viewModelScope.launch {
            val s = repository.current()
            _state.update {
                it.copy(
                    producerNumber = s.producerNumber,
                    holdingNumber = s.holdingNumber,
                    locationLabel = s.locationLabel,
                    contactRoute = s.contactRoute,
                    loaded = true,
                )
            }
        }
    }

    fun onLocationChange(value: String) = _state.update { it.copy(locationLabel = value) }

    fun onContactChange(value: String) = _state.update { it.copy(contactRoute = value) }

    fun saveMarketplace(onSaved: () -> Unit) {
        val s = _state.value
        viewModelScope.launch {
            repository.updateMarketplace(s.locationLabel.trim(), s.contactRoute.trim())
            onSaved()
        }
    }

    suspend fun beginJarmarkLogin(): Uri = jarmarkAuth.beginLogin()

    fun acknowledgeJarmarkLogin() = jarmarkAuth.acknowledgeLoginState()

    fun logoutJarmark() = viewModelScope.launch { jarmarkAuth.logout() }

    fun onProducerChange(value: String) =
        _state.update { it.copy(producerNumber = value.trim(), producerError = null) }

    fun onHoldingChange(value: String) =
        _state.update { it.copy(holdingNumber = value.trim().uppercase(), holdingError = null) }

    fun onThemeMode(mode: ThemeMode) = viewModelScope.launch {
        appearanceRepository.setThemeMode(mode)
    }

    fun onHighContrast(enabled: Boolean) = viewModelScope.launch {
        appearanceRepository.setHighContrast(enabled)
    }

    fun onDynamicColor(enabled: Boolean) = viewModelScope.launch {
        appearanceRepository.setDynamicColor(enabled)
    }

    fun save(onSaved: () -> Unit) {
        val s = _state.value
        val producerError = if (!HoldingNumber.isValidProducer(s.producerNumber)) {
            "Numer producenta: dokładnie 9 cyfr"
        } else {
            null
        }
        val holdingError = if (!HoldingNumber.isValidHolding(s.holdingNumber)) {
            "Numer siedziby stada: PL + 9 cyfr (np. PL000111222)"
        } else {
            null
        }
        if (producerError != null || holdingError != null) {
            _state.update { it.copy(producerError = producerError, holdingError = holdingError) }
            return
        }
        viewModelScope.launch {
            repository.update(s.producerNumber, s.holdingNumber)
            onSaved()
        }
    }
}
