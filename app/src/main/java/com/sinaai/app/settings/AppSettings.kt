package com.sinaai.app.settings

import android.content.Context
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.sinaai.app.domain.AiMode
import com.sinaai.app.security.SecretBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

private val Context.store by preferencesDataStore("app_settings",
    produceMigrations = { listOf(SharedPreferencesMigration(it, "settings")) })

data class Settings(val mode: AiMode, val language: String, val endpoint: String, val token: String)

class AppSettings(private val context: Context) {
    private val mode = stringPreferencesKey("mode")
    private val language = stringPreferencesKey("language")
    private val endpoint = stringPreferencesKey("endpoint")
    private val token = stringPreferencesKey("token_encrypted")

    val flow = context.store.data.map { p ->
        Settings(AiMode.entries.find { it.name == p[mode] } ?: AiMode.AUTO, p[language] ?: "ar",
            p[endpoint] ?: "", p[token]?.let(SecretBox::open) ?: "")
    }.flowOn(Dispatchers.IO)
    suspend fun setMode(value: AiMode) { context.store.edit { it[mode] = value.name } }
    suspend fun setLanguage(value: String) { context.store.edit { it[language] = value } }
    suspend fun setCloud(url: String, secret: String) {
        context.store.edit { it[endpoint] = url; it[token] = SecretBox.seal(secret) }
    }
}
