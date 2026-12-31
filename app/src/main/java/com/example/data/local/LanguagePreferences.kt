package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.models.SupportedLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.medStaffDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "medstaff_preferences",
)

class LanguagePreferences(private val context: Context) {
    private val keyLanguageCode = stringPreferencesKey("preferred_language_code")

    val preferredLanguage: Flow<SupportedLanguage> =
        context.applicationContext.medStaffDataStore.data.map { prefs ->
            SupportedLanguage.fromCode(prefs[keyLanguageCode])
        }

    suspend fun setLanguage(language: SupportedLanguage) {
        context.applicationContext.medStaffDataStore.edit { prefs ->
            prefs[keyLanguageCode] = language.code
        }
    }
}
