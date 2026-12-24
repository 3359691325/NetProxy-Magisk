package com.fanjv.netproxy.core.di

import android.content.Context
import androidx.core.content.edit
import com.fanjv.netproxy.core.api.androidConnectionStore
import com.fanjv.netproxy.core.api.LocalHttpTransport
import com.fanjv.netproxy.core.api.NetProxyApiClient
import com.fanjv.netproxy.core.api.ApiConnection
import com.fanjv.netproxy.core.module.LocalHostEnvironment
import com.fanjv.netproxy.feature.apps.data.AndroidLocalAppResolver
import com.fanjv.netproxy.feature.apps.data.AppSnapshotDiskCache
import com.fanjv.netproxy.feature.logs.data.LogRepository
import com.fanjv.netproxy.feature.proxy.data.PolicyDelayStore
import com.fanjv.netproxy.feature.proxy.presentation.PolicyDisplayPreferences
import com.fanjv.netproxy.feature.theme.presentation.storedTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.withContext

internal class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val connections = androidConnectionStore(appContext)
    private val api = NetProxyApiClient(LocalHttpTransport(connections))
    private val localAppResolver = AndroidLocalAppResolver(appContext)
    private val appSnapshotDiskCache = object : AppSnapshotDiskCache {
        private val file = File(appContext.cacheDir, "android_apps_snapshot_v1.json")
        override fun read(): String? = if (file.isFile) file.readText() else null
        override fun write(json: String) {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
        }
    }
    val moduleEnvironment = LocalHostEnvironment(api)
    val logRepository = LogRepository(api, appContext)
    val appearance = preferences("settings").let { store ->
        storedTheme(store.getString("appearance", null)) { store.edit { putString("appearance", it) } }
    }
    val display = preferences("node_display").let { store ->
        PolicyDisplayPreferences(store::getInt) { key, value -> store.edit { putInt(key, value) } }
    }
    val viewModelFactory = NetProxyViewModelFactory(
        api,
        scope = MainScope(),
        delays = preferences("policy_delays").let { store ->
            PolicyDelayStore(
                { store.getString("history", null) },
                { store.edit { putString("history", it) } },
            )
        },
        logs = logRepository,
        appSnapshotDiskCache = appSnapshotDiskCache,
        localAppResolver = localAppResolver,
    )
    val serviceRepository get() = viewModelFactory.service

    suspend fun readConnection() = withContext(Dispatchers.IO) { connections.read() ?: ApiConnection.Default }

    private fun preferences(name: String) = appContext.getSharedPreferences(name, Context.MODE_PRIVATE)
}
