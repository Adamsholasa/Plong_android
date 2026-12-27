package com.plong.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reactive Preferences DataStore data source for `plong_prefs`.
 */
@Singleton
class PlongPreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    val preferencesFlow: Flow<PlongPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val rawThreshold = prefs[Keys.LARGE_FILE_THRESHOLD_MB]
                ?: PlongPreferences.DEFAULT_LARGE_FILE_THRESHOLD_MB
            val normalizedThreshold = if (rawThreshold in PlongPreferences.ALLOWED_LARGE_FILE_THRESHOLDS_MB) {
                rawThreshold
            } else {
                PlongPreferences.DEFAULT_LARGE_FILE_THRESHOLD_MB
            }

            val rawThemeMode = prefs[Keys.THEME_MODE]?.trim()?.uppercase()
                ?: PlongPreferences.DEFAULT_THEME_MODE
            val normalizedThemeMode = if (rawThemeMode in PlongPreferences.ALLOWED_THEME_MODES) {
                rawThemeMode
            } else {
                PlongPreferences.DEFAULT_THEME_MODE
            }

            val rawRetention = prefs[Keys.TRASH_RETENTION_DAYS]
                ?: PlongPreferences.DEFAULT_TRASH_RETENTION_DAYS
            val normalizedRetention = if (rawRetention in PlongPreferences.ALLOWED_TRASH_RETENTION_DAYS) {
                rawRetention
            } else {
                PlongPreferences.DEFAULT_TRASH_RETENTION_DAYS
            }

            PlongPreferences(
                isShizukuEnabled = prefs[Keys.IS_SHIZUKU_ENABLED]
                    ?: PlongPreferences.DEFAULT_SHIZUKU_ENABLED,
                largeFileThresholdMb = normalizedThreshold,
                whitelistUris = prefs[Keys.WHITELIST_URIS].orEmpty(),
                whitelistPackages = prefs[Keys.WHITELIST_PACKAGES].orEmpty(),
                waSafTreeUri = prefs[Keys.WA_SAF_TREE_URI],
                tgSafTreeUri = prefs[Keys.TG_SAF_TREE_URI],
                hasSeenOemTips = prefs[Keys.HAS_SEEN_OEM_TIPS]
                    ?: PlongPreferences.DEFAULT_HAS_SEEN_OEM_TIPS,
                hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING]
                    ?: PlongPreferences.DEFAULT_HAS_COMPLETED_ONBOARDING,
                themeMode = normalizedThemeMode,
                trashRetentionDays = normalizedRetention,
                updatedAt = prefs[Keys.UPDATED_AT] ?: 0L,
            )
        }

    suspend fun setShizukuEnabled(enabled: Boolean) {
        update { prefs ->
            prefs[Keys.IS_SHIZUKU_ENABLED] = enabled
        }
    }

    suspend fun setLargeFileThresholdMb(thresholdMb: Int) {
        require(thresholdMb in PlongPreferences.ALLOWED_LARGE_FILE_THRESHOLDS_MB) {
            "largeFileThresholdMb must be one of ${PlongPreferences.ALLOWED_LARGE_FILE_THRESHOLDS_MB}, got $thresholdMb"
        }
        update { prefs ->
            prefs[Keys.LARGE_FILE_THRESHOLD_MB] = thresholdMb
        }
    }

    suspend fun addWhitelistUri(uri: String) {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return
        update { prefs ->
            val current = prefs[Keys.WHITELIST_URIS].orEmpty()
            prefs[Keys.WHITELIST_URIS] = current + trimmed
        }
    }

    suspend fun removeWhitelistUri(uri: String) {
        update { prefs ->
            val current = prefs[Keys.WHITELIST_URIS].orEmpty()
            prefs[Keys.WHITELIST_URIS] = current - uri
        }
    }

    suspend fun addWhitelistPackage(packageName: String) {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty()) return
        update { prefs ->
            val current = prefs[Keys.WHITELIST_PACKAGES].orEmpty()
            prefs[Keys.WHITELIST_PACKAGES] = current + trimmed
        }
    }

    suspend fun removeWhitelistPackage(packageName: String) {
        update { prefs ->
            val current = prefs[Keys.WHITELIST_PACKAGES].orEmpty()
            prefs[Keys.WHITELIST_PACKAGES] = current - packageName
        }
    }

    suspend fun setWaSafTreeUri(uri: String?) {
        update { prefs ->
            val normalized = uri?.trim()?.takeIf { it.isNotEmpty() }
            if (normalized == null) {
                prefs.remove(Keys.WA_SAF_TREE_URI)
            } else {
                prefs[Keys.WA_SAF_TREE_URI] = normalized
            }
        }
    }

    suspend fun setTgSafTreeUri(uri: String?) {
        update { prefs ->
            val normalized = uri?.trim()?.takeIf { it.isNotEmpty() }
            if (normalized == null) {
                prefs.remove(Keys.TG_SAF_TREE_URI)
            } else {
                prefs[Keys.TG_SAF_TREE_URI] = normalized
            }
        }
    }

    suspend fun setHasSeenOemTips(seen: Boolean) {
        update { prefs ->
            prefs[Keys.HAS_SEEN_OEM_TIPS] = seen
        }
    }

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        update { prefs ->
            prefs[Keys.HAS_COMPLETED_ONBOARDING] = completed
        }
    }

    suspend fun setThemeMode(mode: String) {
        val normalized = mode.trim().uppercase()
        require(normalized in PlongPreferences.ALLOWED_THEME_MODES) {
            "themeMode must be one of ${PlongPreferences.ALLOWED_THEME_MODES}, got $mode"
        }
        update { prefs ->
            prefs[Keys.THEME_MODE] = normalized
        }
    }

    suspend fun setTrashRetentionDays(days: Int) {
        require(days in PlongPreferences.ALLOWED_TRASH_RETENTION_DAYS) {
            "trashRetentionDays must be one of ${PlongPreferences.ALLOWED_TRASH_RETENTION_DAYS}, got $days"
        }
        update { prefs ->
            prefs[Keys.TRASH_RETENTION_DAYS] = days
        }
    }

    private suspend fun update(transform: (MutablePreferences) -> Unit) {
        dataStore.edit { prefs ->
            transform(prefs)
            prefs[Keys.UPDATED_AT] = System.currentTimeMillis()
        }
    }

    internal object Keys {
        val IS_SHIZUKU_ENABLED = booleanPreferencesKey("isShizukuEnabled")
        val LARGE_FILE_THRESHOLD_MB = intPreferencesKey("largeFileThresholdMb")
        val WHITELIST_URIS = stringSetPreferencesKey("whitelistUris")
        val WHITELIST_PACKAGES = stringSetPreferencesKey("whitelistPackages")
        val WA_SAF_TREE_URI = stringPreferencesKey("waSafTreeUri")
        val TG_SAF_TREE_URI = stringPreferencesKey("tgSafTreeUri")
        val HAS_SEEN_OEM_TIPS = booleanPreferencesKey("hasSeenOemTips")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("hasCompletedOnboarding")
        val THEME_MODE = stringPreferencesKey("themeMode")
        val TRASH_RETENTION_DAYS = intPreferencesKey("trashRetentionDays")
        val UPDATED_AT = longPreferencesKey("updatedAt")
    }

    companion object {
        const val PREFERENCES_NAME = "plong_prefs"
    }
}
