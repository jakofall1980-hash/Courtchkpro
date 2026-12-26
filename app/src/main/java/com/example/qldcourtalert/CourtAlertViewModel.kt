package com.example.qldcourtalert

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val QLD_COURT_LOCATIONS = listOf(
    "All Queensland Courts",
    "Brisbane",
    "Southport",
    "Beenleigh",
    "Ipswich",
    "Maroochydore",
    "Toowoomba",
    "Cairns",
    "Townsville",
    "Rockhampton",
    "Mackay",
    "Bundaberg",
    "Hervey Bay",
    "Maryborough",
    "Richlands",
    "Cleveland",
    "Sandgate",
    "Pine Rivers",
    "Caboolture",
    "Redcliffe",
    "Caloundra",
    "Noosa",
    "Gympie",
    "Gladstone",
    "Mount Isa",
    "Emerald",
    "Warwick",
    "Roma"
)

val QUICK_LOCATIONS = listOf(
    "Brisbane",
    "Southport",
    "Maroochydore",
    "All Queensland Courts"
)

data class CourtAlertUiState(
    val fullName: String = "",
    val location: String = "",
    val savedSearches: List<SavedSearch> = emptyList(),
    val scheduleEnabled: Boolean = false,
    val notifyInApp: Boolean = true,
    val notifySms: Boolean = false,
    val phoneNumber: String = "",
    val notifyEmail: Boolean = false,
    val recipientEmail: String = "",
    val backendUrl: String = DEFAULT_BACKEND_URL,
    val emailInstallId: String = "",
    val emailInstallToken: String = "",
    val emailConfirmed: Boolean = false,
    val emailConfirmationCode: String = "",
    val isRegisteringEmail: Boolean = false,
    val lastStatus: String = "Add one or more searches (full name and court location) to begin.",
    val lastMatches: List<SearchMatch> = emptyList(),
    val showValidationErrors: Boolean = false,
    val isScanning: Boolean = false,
    val isSendingTestEmail: Boolean = false,
    val initialized: Boolean = false
) {
    val nameParts: List<String>
        get() = fullName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }

    val fullNameError: String?
        get() = when {
            fullName.isBlank() -> "Full name is required."
            nameParts.size < 2 -> "Please enter both first and last name (e.g., Jane Smith)."
            else -> null
        }

    val locationError: String?
        get() = if (location.isBlank()) "Court location is required." else null

    val isFormValid: Boolean
        get() = fullNameError == null && locationError == null

    val activeSavedSearchCount: Int
        get() = savedSearches.count { it.enabled }

    val hasRunnableTarget: Boolean
        get() = activeSavedSearchCount > 0 || isFormValid

    val filteredLocations: List<String>
        get() = if (location.isBlank()) {
            QLD_COURT_LOCATIONS
        } else {
            QLD_COURT_LOCATIONS.filter { it.contains(location.trim(), ignoreCase = true) }
        }
}

class CourtAlertViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SettingsRepository(application.applicationContext)
    private val _uiState = MutableStateFlow(CourtAlertUiState())
    val uiState: StateFlow<CourtAlertUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repo.settingsFlow.collect { saved ->
                _uiState.update { current ->
                    if (!current.initialized) {
                        val mergedSearches = current.savedSearches.fold(saved.savedSearches) { acc, localItem ->
                            val exists = acc.any {
                                it.id == localItem.id ||
                                    (it.fullName.equals(localItem.fullName, ignoreCase = true) &&
                                        it.location.equals(localItem.location, ignoreCase = true))
                            }
                            if (exists) acc else acc + localItem
                        }
                        current.copy(
                            savedSearches = mergedSearches,
                            scheduleEnabled = current.scheduleEnabled || saved.scheduleEnabled,
                            notifyInApp = saved.notifyInApp,
                            notifySms = saved.notifySms,
                            phoneNumber = current.phoneNumber.ifBlank { saved.phoneNumber },
                            notifyEmail = saved.notifyEmail,
                            recipientEmail = current.recipientEmail.ifBlank { saved.recipientEmail },
                            backendUrl = current.backendUrl.ifBlank { saved.backendUrl },
                            emailInstallId = saved.emailInstallId,
                            emailInstallToken = saved.emailInstallToken,
                            emailConfirmed = saved.emailConfirmed,
                            lastStatus = saved.lastStatus,
                            lastMatches = saved.lastMatches,
                            initialized = true
                        )
                    } else {
                        current.copy(
                            lastStatus = saved.lastStatus,
                            lastMatches = saved.lastMatches
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            AlarmScheduler.observeImmediateSearch(application.applicationContext).collect { infos ->
                val active = infos.any {
                    it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
                }
                _uiState.update { it.copy(isScanning = active) }
            }
        }
    }

    fun onFullNameChange(value: String) {
        _uiState.update { it.copy(fullName = value) }
    }

    fun onLocationChange(value: String) {
        _uiState.update { it.copy(location = value) }
    }

    fun addSearch(onAdded: (name: String, location: String) -> Unit) {
        val current = _uiState.value
        if (!current.isFormValid) {
            _uiState.update { it.copy(showValidationErrors = true) }
            return
        }

        val trimmedName = current.fullName.trim()
        val trimmedLocation = current.location.trim()
        val updatedList = mergeSearchIntoList(current.savedSearches, trimmedName, trimmedLocation)

        _uiState.update {
            it.copy(
                fullName = "",
                location = "",
                savedSearches = updatedList,
                showValidationErrors = false
            )
        }

        viewModelScope.launch {
            repo.saveSearchesList(updatedList)
            onAdded(trimmedName, trimmedLocation)
        }
    }

    fun toggleSavedSearch(id: String, enabled: Boolean) {
        val updatedList = _uiState.value.savedSearches.map { item ->
            if (item.id == id) item.copy(enabled = enabled) else item
        }
        _uiState.update { it.copy(savedSearches = updatedList) }
        viewModelScope.launch {
            repo.saveSearchesList(updatedList)
        }
    }

    fun deleteSavedSearch(id: String, onRemoved: (name: String) -> Unit) {
        val target = _uiState.value.savedSearches.firstOrNull { it.id == id } ?: return
        val updatedList = _uiState.value.savedSearches.filterNot { it.id == id }
        _uiState.update { it.copy(savedSearches = updatedList) }
        viewModelScope.launch {
            repo.saveSearchesList(updatedList)
            onRemoved(target.fullName)
        }
    }

    fun onScheduleToggle(checked: Boolean) {
        _uiState.update { state ->
            if (checked && !state.hasRunnableTarget) {
                state.copy(showValidationErrors = true)
            } else {
                state.copy(scheduleEnabled = checked)
            }
        }
    }

    fun onNotifyInAppChange(checked: Boolean) {
        _uiState.update { it.copy(notifyInApp = checked) }
    }

    fun onNotifySmsChange(checked: Boolean) {
        _uiState.update { it.copy(notifySms = checked) }
    }

    fun onPhoneNumberChange(value: String) {
        _uiState.update { it.copy(phoneNumber = value) }
    }

    fun onNotifyEmailChange(checked: Boolean) {
        _uiState.update { it.copy(notifyEmail = checked) }
    }

    fun onRecipientEmailChange(value: String) {
        _uiState.update { it.copy(recipientEmail = value) }
    }

    fun onBackendUrlChange(value: String) {
        _uiState.update { it.copy(backendUrl = value) }
    }

    fun onEmailConfirmationCodeChange(value: String) {
        _uiState.update { it.copy(emailConfirmationCode = value.filter { c -> c.isDigit() }.take(6)) }
    }

    /** Ask the backend to email a confirmation code to the entered address. */
    fun registerEmail(onResult: (Result<String>) -> Unit) {
        val current = _uiState.value
        if (current.isRegisteringEmail) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRegisteringEmail = true) }
            val result = BackendEmailClient.register(current.backendUrl, current.recipientEmail)
            result.onSuccess { registration ->
                val next = _uiState.value.copy(
                    emailInstallId = registration.installId,
                    emailInstallToken = registration.token,
                    emailConfirmed = false,
                    emailConfirmationCode = ""
                )
                _uiState.value = next
                repo.saveSettings(next.toAppSettings())
            }
            _uiState.update { it.copy(isRegisteringEmail = false) }
            onResult(result.map { current.recipientEmail.trim() })
        }
    }

    /** Confirm the emailed code, turning email alerts on for this install. */
    fun confirmEmail(onResult: (Result<String>) -> Unit) {
        val current = _uiState.value
        if (current.isRegisteringEmail) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRegisteringEmail = true) }
            val result = BackendEmailClient.confirm(current.toAppSettings(), current.emailConfirmationCode)
            result.onSuccess {
                val next = _uiState.value.copy(emailConfirmed = true, emailConfirmationCode = "")
                _uiState.value = next
                repo.saveSettings(next.toAppSettings())
            }
            _uiState.update { it.copy(isRegisteringEmail = false) }
            onResult(result.map { current.recipientEmail.trim() })
        }
    }

    fun saveSettings(onSaved: (scheduleActive: Boolean) -> Unit) {
        val current = _uiState.value
        val hasDraftText = current.fullName.isNotBlank() || current.location.isNotBlank()
        if (hasDraftText && !current.isFormValid) {
            _uiState.update { it.copy(showValidationErrors = true) }
            return
        }
        if (!current.hasRunnableTarget) {
            _uiState.update { it.copy(showValidationErrors = true) }
            return
        }

        val mergedSearches = if (current.isFormValid) {
            mergeSearchIntoList(current.savedSearches, current.fullName.trim(), current.location.trim())
        } else {
            current.savedSearches
        }

        val nextState = current.copy(
            fullName = if (current.isFormValid) "" else current.fullName,
            location = if (current.isFormValid) "" else current.location,
            savedSearches = mergedSearches,
            showValidationErrors = false
        )
        _uiState.value = nextState

        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val updated = nextState.toAppSettings()
            repo.saveSettings(updated)
            if (updated.scheduleEnabled && updated.activeSearches().isNotEmpty()) {
                AlarmScheduler.scheduleDaily6AM(appContext)
            } else {
                AlarmScheduler.cancelDaily6AM(appContext)
            }
            onSaved(updated.scheduleEnabled && updated.activeSearches().isNotEmpty())
        }
    }

    fun searchNow(onStarted: () -> Unit) {
        val current = _uiState.value
        val hasDraftText = current.fullName.isNotBlank() || current.location.isNotBlank()
        if (hasDraftText && !current.isFormValid) {
            _uiState.update { it.copy(showValidationErrors = true) }
            return
        }
        if (!current.hasRunnableTarget) {
            _uiState.update { it.copy(showValidationErrors = true) }
            return
        }

        val mergedSearches = if (current.isFormValid) {
            mergeSearchIntoList(current.savedSearches, current.fullName.trim(), current.location.trim())
        } else {
            current.savedSearches
        }

        val nextState = current.copy(
            fullName = if (current.isFormValid) "" else current.fullName,
            location = if (current.isFormValid) "" else current.location,
            savedSearches = mergedSearches,
            showValidationErrors = false
        )
        _uiState.value = nextState

        val activeCount = mergedSearches.count { it.enabled }
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val updated = nextState.toAppSettings()
            repo.saveSettings(updated)
            val label = if (activeCount == 1) "1 saved search" else "$activeCount saved searches"
            repo.updateLastStatus("Scanning Queensland Courts Daily Law Lists for $label…")
            AlarmScheduler.enqueueImmediateSearch(appContext)
            onStarted()
        }
    }

    fun sendTestEmail(onResult: (Result<String>) -> Unit) {
        val current = _uiState.value
        if (current.isSendingTestEmail) return
        val appContext = getApplication<Application>().applicationContext

        viewModelScope.launch {
            _uiState.update { it.copy(isSendingTestEmail = true) }
            val result = NotificationDispatcher(appContext).sendTestEmail(current.toAppSettings())
            _uiState.update { it.copy(isSendingTestEmail = false) }
            onResult(result)
        }
    }

    private fun mergeSearchIntoList(
        existing: List<SavedSearch>,
        fullName: String,
        location: String
    ): List<SavedSearch> {
        val matchIndex = existing.indexOfFirst {
            it.fullName.equals(fullName, ignoreCase = true) &&
                it.location.equals(location, ignoreCase = true)
        }
        return if (matchIndex >= 0) {
            existing.mapIndexed { index, item ->
                if (index == matchIndex) item.copy(enabled = true) else item
            }
        } else {
            existing + SavedSearch(fullName = fullName, location = location, enabled = true)
        }
    }

    private fun CourtAlertUiState.toAppSettings(): AppSettings {
        val firstActive = savedSearches.firstOrNull { it.enabled } ?: savedSearches.firstOrNull()
        return AppSettings(
            fullName = firstActive?.fullName ?: fullName,
            location = firstActive?.location ?: location,
            savedSearches = savedSearches,
            scheduleEnabled = scheduleEnabled,
            notifyInApp = notifyInApp,
            notifySms = notifySms,
            phoneNumber = phoneNumber,
            notifyEmail = notifyEmail,
            recipientEmail = recipientEmail,
            backendUrl = backendUrl,
            emailInstallId = emailInstallId,
            emailInstallToken = emailInstallToken,
            emailConfirmed = emailConfirmed,
            lastStatus = lastStatus,
            lastMatches = lastMatches
        )
    }
}
