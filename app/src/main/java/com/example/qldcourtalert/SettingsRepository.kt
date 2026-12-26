package com.example.qldcourtalert

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "qld_court_settings")

/** Built-in Courtchkpro backend; users never need to type a server address. */
const val DEFAULT_BACKEND_URL = "https://courtchkpro-backend.onrender.com"

data class SavedSearch(
    val id: String = UUID.randomUUID().toString(),
    val fullName: String,
    val location: String,
    val enabled: Boolean = true
)

data class AppSettings(
    val fullName: String = "",
    val location: String = "",
    val savedSearches: List<SavedSearch> = emptyList(),
    val scheduleEnabled: Boolean = false,
    val notifyInApp: Boolean = true,
    val notifySms: Boolean = false,
    val phoneNumber: String = "",
    val notifyEmail: Boolean = false,
    val recipientEmail: String = "",
    // Backend email alerts: no email password/key is stored in the app.
    val backendUrl: String = DEFAULT_BACKEND_URL,
    val emailInstallId: String = "",
    val emailInstallToken: String = "",
    val emailConfirmed: Boolean = false,
    val lastStatus: String = "Add one or more searches (full name and court location) to begin.",
    val lastMatches: List<SearchMatch> = emptyList()
) {
    fun activeSearches(): List<SavedSearch> {
        val enabledList = savedSearches.filter {
            it.enabled && it.fullName.isNotBlank() && it.location.isNotBlank()
        }
        if (enabledList.isNotEmpty()) return enabledList
        return if (fullName.isNotBlank() && location.isNotBlank()) {
            listOf(
                SavedSearch(
                    id = "legacy",
                    fullName = fullName.trim(),
                    location = location.trim(),
                    enabled = true
                )
            )
        } else {
            emptyList()
        }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val FULL_NAME = stringPreferencesKey("full_name")
        val LOCATION = stringPreferencesKey("location")
        val SAVED_SEARCHES = stringPreferencesKey("saved_searches")
        val SCHEDULE_ENABLED = booleanPreferencesKey("schedule_enabled")
        val NOTIFY_IN_APP = booleanPreferencesKey("notify_in_app")
        val NOTIFY_SMS = booleanPreferencesKey("notify_sms")
        val PHONE_NUMBER = stringPreferencesKey("phone_number")
        val NOTIFY_EMAIL = booleanPreferencesKey("notify_email")
        val RECIPIENT_EMAIL = stringPreferencesKey("recipient_email")
        val BACKEND_URL = stringPreferencesKey("backend_url")
        val EMAIL_INSTALL_ID = stringPreferencesKey("email_install_id")
        val EMAIL_INSTALL_TOKEN = stringPreferencesKey("email_install_token")
        val EMAIL_CONFIRMED = booleanPreferencesKey("email_confirmed")
        // Legacy keys from the old in-app Gmail SMTP design. Removed on save
        // so any previously stored app password is wiped from the device.
        val LEGACY_SMTP_EMAIL = stringPreferencesKey("smtp_email")
        val LEGACY_SMTP_PASSWORD = stringPreferencesKey("smtp_password")
        val LAST_STATUS = stringPreferencesKey("last_status")
        val LAST_MATCHES = stringPreferencesKey("last_matches")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val legacyFullName = prefs[Keys.FULL_NAME] ?: ""
        val legacyLocation = prefs[Keys.LOCATION] ?: ""
        val storedSearches = decodeSavedSearches(prefs[Keys.SAVED_SEARCHES].orEmpty())
        val migratedSearches = if (storedSearches.isEmpty() &&
            legacyFullName.isNotBlank() &&
            legacyLocation.isNotBlank()
        ) {
            listOf(
                SavedSearch(
                    id = "migrated_default",
                    fullName = legacyFullName.trim(),
                    location = legacyLocation.trim(),
                    enabled = true
                )
            )
        } else {
            storedSearches
        }

        AppSettings(
            fullName = legacyFullName,
            location = legacyLocation,
            savedSearches = migratedSearches,
            scheduleEnabled = prefs[Keys.SCHEDULE_ENABLED] ?: false,
            notifyInApp = prefs[Keys.NOTIFY_IN_APP] ?: true,
            notifySms = prefs[Keys.NOTIFY_SMS] ?: false,
            phoneNumber = prefs[Keys.PHONE_NUMBER] ?: "",
            notifyEmail = prefs[Keys.NOTIFY_EMAIL] ?: false,
            recipientEmail = prefs[Keys.RECIPIENT_EMAIL] ?: "",
            backendUrl = prefs[Keys.BACKEND_URL]?.ifBlank { DEFAULT_BACKEND_URL }
                ?: DEFAULT_BACKEND_URL,
            emailInstallId = prefs[Keys.EMAIL_INSTALL_ID] ?: "",
            emailInstallToken = prefs[Keys.EMAIL_INSTALL_TOKEN] ?: "",
            emailConfirmed = prefs[Keys.EMAIL_CONFIRMED] ?: false,
            lastStatus = prefs[Keys.LAST_STATUS]
                ?: "Add one or more searches (full name and court location) to begin.",
            lastMatches = decodeMatches(prefs[Keys.LAST_MATCHES].orEmpty())
        )
    }

    suspend fun saveSettings(settings: AppSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FULL_NAME] = settings.fullName.trim()
            prefs[Keys.LOCATION] = settings.location.trim()
            prefs[Keys.SAVED_SEARCHES] = encodeSavedSearches(settings.savedSearches)
            prefs[Keys.SCHEDULE_ENABLED] = settings.scheduleEnabled
            prefs[Keys.NOTIFY_IN_APP] = settings.notifyInApp
            prefs[Keys.NOTIFY_SMS] = settings.notifySms
            prefs[Keys.PHONE_NUMBER] = settings.phoneNumber.trim()
            prefs[Keys.NOTIFY_EMAIL] = settings.notifyEmail
            prefs[Keys.RECIPIENT_EMAIL] = settings.recipientEmail.trim()
            prefs[Keys.BACKEND_URL] = settings.backendUrl.trim().trimEnd('/')
            prefs[Keys.EMAIL_INSTALL_ID] = settings.emailInstallId
            prefs[Keys.EMAIL_INSTALL_TOKEN] = settings.emailInstallToken
            prefs[Keys.EMAIL_CONFIRMED] = settings.emailConfirmed
            prefs.remove(Keys.LEGACY_SMTP_EMAIL)
            prefs.remove(Keys.LEGACY_SMTP_PASSWORD)
        }
    }

    suspend fun saveSearchesList(searches: List<SavedSearch>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SAVED_SEARCHES] = encodeSavedSearches(searches)
            val firstActive = searches.firstOrNull { it.enabled } ?: searches.firstOrNull()
            prefs[Keys.FULL_NAME] = firstActive?.fullName?.trim().orEmpty()
            prefs[Keys.LOCATION] = firstActive?.location?.trim().orEmpty()
        }
    }

    suspend fun updateLastStatus(status: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_STATUS] = status
        }
    }

    suspend fun updateLastScanResult(status: String, matches: List<SearchMatch>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_STATUS] = status
            prefs[Keys.LAST_MATCHES] = encodeMatches(matches)
        }
    }

    companion object {
        private const val FIELD_SEP = "\u001F"
        private const val RECORD_SEP = "\u001E"

        private fun sanitizeField(value: String): String =
            value.replace(FIELD_SEP, " ").replace(RECORD_SEP, " ")

        internal fun encodeSavedSearches(searches: List<SavedSearch>): String {
            if (searches.isEmpty()) return ""
            return searches.joinToString(RECORD_SEP) { item ->
                listOf(
                    item.id,
                    item.fullName.trim(),
                    item.location.trim(),
                    item.enabled.toString()
                ).joinToString(FIELD_SEP, transform = ::sanitizeField)
            }
        }

        internal fun decodeSavedSearches(encoded: String): List<SavedSearch> {
            if (encoded.isBlank()) return emptyList()
            return encoded.split(RECORD_SEP).mapNotNull { record ->
                val parts = record.split(FIELD_SEP)
                if (parts.size >= 4 && parts[1].isNotBlank() && parts[2].isNotBlank()) {
                    SavedSearch(
                        id = parts[0].ifBlank { UUID.randomUUID().toString() },
                        fullName = parts[1],
                        location = parts[2],
                        enabled = parts[3].toBooleanStrictOrNull() ?: true
                    )
                } else {
                    null
                }
            }
        }

        internal fun encodeMatches(matches: List<SearchMatch>): String {
            if (matches.isEmpty()) return ""
            return matches.joinToString(RECORD_SEP) { match ->
                listOf(
                    match.listTitle,
                    match.pdfUrl,
                    match.matchingLine,
                    match.matchedQuery,
                    match.matchedLocation
                ).joinToString(FIELD_SEP, transform = ::sanitizeField)
            }
        }

        internal fun decodeMatches(encoded: String): List<SearchMatch> {
            if (encoded.isBlank()) return emptyList()
            return encoded.split(RECORD_SEP).mapNotNull { record ->
                val parts = record.split(FIELD_SEP)
                if (parts.size >= 3) {
                    SearchMatch(
                        listTitle = parts[0],
                        pdfUrl = parts[1],
                        matchingLine = parts[2],
                        matchedQuery = parts.getOrNull(3).orEmpty(),
                        matchedLocation = parts.getOrNull(4).orEmpty()
                    )
                } else {
                    null
                }
            }
        }
    }
}
