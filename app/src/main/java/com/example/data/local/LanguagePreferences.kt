package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cropDoctorDataStore by preferencesDataStore(name = "crop_doctor_prefs")

class LanguagePreferences(private val context: Context) {
    private val languageKey = stringPreferencesKey("selected_language")

    val languageFlow: Flow<AppLanguage> = context.cropDoctorDataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[languageKey])
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.cropDoctorDataStore.edit { prefs ->
            prefs[languageKey] = language.code
        }
    }
}
