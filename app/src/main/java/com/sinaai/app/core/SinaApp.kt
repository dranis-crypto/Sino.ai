package com.sinaai.app.core

import android.app.Application
import androidx.room.Room
import com.sinaai.app.data.*
import com.sinaai.app.settings.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import com.sinaai.app.BuildConfig
import com.sinaai.app.ai.*
import com.sinaai.app.settings.AppSettings
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Manual dependency container; replaceable with Hilt later. */
class SinaApp : Application() {
    val settings by lazy { AppSettings(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** Null until loaded, without blocking the main thread. */
    val config: StateFlow<Settings?> by lazy { settings.flow.stateIn(scope, SharingStarted.Eagerly, null) }
    val history by lazy { RoomHistory(Room.databaseBuilder(this, ChatDatabase::class.java, "chat.db").build()) }
    val cloud by lazy {
        CloudAiProvider(
            url = { config.value?.endpoint?.ifBlank { null } ?: BuildConfig.PROXY_URL },
            token = { config.value?.token.orEmpty() },
            isOnline = ::isOnline)
    }
    val chat by lazy { ChatRepository(AiRouter(cloud, LocalAiProvider())) }
    private fun isOnline(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }
}
