package com.jss.bitchat.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

data class LocalUserProfile(
    val displayName: String = "JSS Student",
    val department: String = "ISE · Year 2",
    val role: String = "Student",
    val campus: String = "JSSATE Bengaluru"
)

/**
 * Persists the local student/faculty profile and first-run sample seed flag.
 */
class UserProfileStore(private val dataStore: DataStore<Preferences>) {

    val profile: Flow<LocalUserProfile> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
            LocalUserProfile(
                displayName = prefs[KEY_DISPLAY_NAME]?.takeIf { it.isNotBlank() } ?: "JSS Student",
                department = prefs[KEY_DEPARTMENT]?.takeIf { it.isNotBlank() } ?: "ISE · Year 2",
                role = prefs[KEY_ROLE]?.takeIf { it.isNotBlank() } ?: "Student",
                campus = prefs[KEY_CAMPUS]?.takeIf { it.isNotBlank() } ?: "JSSATE Bengaluru"
            )
        }

    suspend fun currentProfile(): LocalUserProfile = profile.first()

    suspend fun updateProfile(
        displayName: String,
        department: String,
        role: String,
        campus: String = "JSSATE Bengaluru"
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_DISPLAY_NAME] = displayName.trim().ifBlank { "JSS Student" }
            prefs[KEY_DEPARTMENT] = department.trim().ifBlank { "ISE · Year 2" }
            prefs[KEY_ROLE] = role.trim().ifBlank { "Student" }
            prefs[KEY_CAMPUS] = campus.trim().ifBlank { "JSSATE Bengaluru" }
        }
    }

    suspend fun isSampleSeeded(): Boolean {
        return dataStore.data
            .catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }
            .first()[KEY_SAMPLE_SEEDED] == true
    }

    suspend fun markSampleSeeded() {
        dataStore.edit { prefs ->
            prefs[KEY_SAMPLE_SEEDED] = true
        }
    }

    companion object {
        private val KEY_DISPLAY_NAME = stringPreferencesKey("display_name")
        private val KEY_DEPARTMENT = stringPreferencesKey("department")
        private val KEY_ROLE = stringPreferencesKey("role")
        private val KEY_CAMPUS = stringPreferencesKey("campus")
        private val KEY_SAMPLE_SEEDED = booleanPreferencesKey("sample_seeded")
    }
}

internal val Context.userProfileDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_profile",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)
