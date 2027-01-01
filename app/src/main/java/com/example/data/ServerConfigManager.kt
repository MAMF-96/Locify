package com.example.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ServerConfigManager(context: Context) {
  private val prefs: SharedPreferences =
    context.getSharedPreferences("geosleuth_server_config", Context.MODE_PRIVATE)

  // Default to true so the app works out of the box in the browser emulator without needing a separate backend container running
  private val _useBuiltinEngine = MutableStateFlow(
    prefs.getBoolean(KEY_USE_BUILTIN, true)
  )
  val useBuiltinEngine: StateFlow<Boolean> = _useBuiltinEngine.asStateFlow()

  private val _backendUrl = MutableStateFlow(
    prefs.getString(KEY_BACKEND_URL, DEFAULT_URL) ?: DEFAULT_URL
  )
  val backendUrl: StateFlow<String> = _backendUrl.asStateFlow()

  fun setUseBuiltinEngine(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_USE_BUILTIN, enabled).apply()
    _useBuiltinEngine.value = enabled
  }

  fun setBackendUrl(url: String) {
    val cleanUrl = url.trim().trimEnd('/')
    prefs.edit().putString(KEY_BACKEND_URL, cleanUrl).apply()
    _backendUrl.value = cleanUrl
  }

  companion object {
    private const val KEY_USE_BUILTIN = "use_builtin_engine"
    private const val KEY_BACKEND_URL = "backend_url"
    // 10.0.2.2 connects from Android emulator to host machine port 8000
    const val DEFAULT_URL = "http://10.0.2.2:8000"
  }
}
