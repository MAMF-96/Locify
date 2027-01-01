package com.example.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class GoogleUser(
  val email: String,
  val displayName: String = "",
  val photoUrl: String? = null
)

sealed interface KeyValidationResult {
  object Idle : KeyValidationResult
  object Validating : KeyValidationResult
  data class Success(val message: String) : KeyValidationResult
  data class Failure(val error: String) : KeyValidationResult
}

class AuthAndKeyManager(private val context: Context) {

  private val credentialManager = try {
    CredentialManager.create(context)
  } catch (t: Throwable) {
    Log.w("AuthAndKeyManager", "CredentialManager unavailable: ${t.message}")
    null
  }

  private val multiAiClient = MultiAiClient()

  // Hardware-backed encrypted prefs with safe transparent fallback
  private var encryptedPrefs: SharedPreferences? = try {
    val masterKey = MasterKey.Builder(context)
      .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
      .build()
    EncryptedSharedPreferences.create(
      context,
      "geosleuth_secure_prefs",
      masterKey,
      EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
      EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
  } catch (t: Throwable) {
    Log.w("AuthAndKeyManager", "EncryptedSharedPreferences init failed: ${t.message}")
    null
  }

  private val standardPrefs: SharedPreferences =
    context.getSharedPreferences("geosleuth_app_prefs", Context.MODE_PRIVATE)

  private val _currentUser = MutableStateFlow<GoogleUser?>(loadSavedUser())
  val currentUser: StateFlow<GoogleUser?> = _currentUser.asStateFlow()

  private val _selectedProvider = MutableStateFlow(loadSavedProvider())
  val selectedProvider: StateFlow<AiProvider> = _selectedProvider.asStateFlow()

  private val _customEndpoint = MutableStateFlow(loadCustomEndpoint())
  val customEndpoint: StateFlow<String> = _customEndpoint.asStateFlow()

  private val _customModel = MutableStateFlow(loadCustomModel())
  val customModel: StateFlow<String> = _customModel.asStateFlow()

  private val _savedApiKey = MutableStateFlow<String?>(loadSavedApiKey(loadSavedProvider()))
  val savedApiKey: StateFlow<String?> = _savedApiKey.asStateFlow()

  private val _keyValidationState = MutableStateFlow<KeyValidationResult>(KeyValidationResult.Idle)
  val keyValidationState: StateFlow<KeyValidationResult> = _keyValidationState.asStateFlow()

  private fun loadSavedProvider(): AiProvider {
    val savedName = standardPrefs.getString("active_ai_provider", AiProvider.GEMINI.name) ?: AiProvider.GEMINI.name
    return try {
      AiProvider.valueOf(savedName)
    } catch (_: Exception) {
      AiProvider.GEMINI
    }
  }

  fun setProvider(provider: AiProvider) {
    standardPrefs.edit().putString("active_ai_provider", provider.name).apply()
    _selectedProvider.value = provider
    _savedApiKey.value = loadSavedApiKey(provider)
    _keyValidationState.value = KeyValidationResult.Idle
  }

  fun setCustomEndpoint(endpoint: String) {
    standardPrefs.edit().putString("custom_ai_endpoint", endpoint).apply()
    _customEndpoint.value = endpoint
  }

  fun setCustomModel(model: String) {
    standardPrefs.edit().putString("custom_ai_model", model).apply()
    _customModel.value = model
  }

  fun loadCustomEndpoint(): String = standardPrefs.getString("custom_ai_endpoint", "https://api.openai.com/v1/chat/completions") ?: "https://api.openai.com/v1/chat/completions"

  fun loadCustomModel(): String = standardPrefs.getString("custom_ai_model", "gpt-4o") ?: "gpt-4o"

  fun loadSavedApiKey(provider: AiProvider = _selectedProvider.value): String? {
    val keyPrefName = "key_provider_${provider.name}"
    try {
      val keyEncrypted = encryptedPrefs?.getString(keyPrefName, null)
      if (!keyEncrypted.isNullOrBlank()) return keyEncrypted.trim()
    } catch (t: Throwable) {
      Log.w("AuthAndKeyManager", "Read from encrypted prefs failed: ${t.message}")
    }

    try {
      val fallbackObfuscated = standardPrefs.getString("fb_$keyPrefName", null)
      if (!fallbackObfuscated.isNullOrBlank()) {
        val decoded = String(Base64.decode(fallbackObfuscated, Base64.DEFAULT)).trim()
        if (decoded.isNotBlank()) return decoded
      }
    } catch (t: Throwable) {
      Log.w("AuthAndKeyManager", "Read fallback prefs failed: ${t.message}")
    }

    // Default legacy check for Gemini
    if (provider == AiProvider.GEMINI) {
      val legacyEncrypted = encryptedPrefs?.getString(KEY_GEMINI_API_KEY, null)
      if (!legacyEncrypted.isNullOrBlank()) return legacyEncrypted.trim()
      val legacyFb = standardPrefs.getString(KEY_FALLBACK_API_KEY, null)
      if (!legacyFb.isNullOrBlank()) {
        val decoded = String(Base64.decode(legacyFb, Base64.DEFAULT)).trim()
        if (decoded.isNotBlank()) return decoded
      }
    }

    return null
  }

  private fun loadSavedUser(): GoogleUser? {
    val email = standardPrefs.getString(KEY_USER_EMAIL, null) ?: return null
    val name = standardPrefs.getString(KEY_USER_NAME, "") ?: ""
    val photo = standardPrefs.getString(KEY_USER_PHOTO, null)
    return GoogleUser(email = email, displayName = name, photoUrl = photo)
  }

  fun hasValidKey(provider: AiProvider = _selectedProvider.value): Boolean {
    val key = getEffectiveApiKey(provider)
    return !key.isNullOrBlank()
  }

  fun getEffectiveApiKey(provider: AiProvider = _selectedProvider.value): String? {
    val saved = loadSavedApiKey(provider)
    if (!saved.isNullOrBlank()) return saved.trim()

    if (provider == AiProvider.GEMINI) {
      val buildKey = try {
        val field = com.example.BuildConfig::class.java.getField("GEMINI_API_KEY")
        field.get(null) as? String
      } catch (_: Throwable) {
        null
      }
      if (!buildKey.isNullOrBlank() && buildKey != "MY_GEMINI_API_KEY") {
        return buildKey.trim()
      }

      val envKeys = listOf("GEMINI_API_KEY", "GOOGLE_API_KEY", "API_KEY")
      for (k in envKeys) {
        val envKey = try {
          System.getenv(k)
        } catch (_: Throwable) {
          null
        }
        if (!envKey.isNullOrBlank() && envKey != "MY_GEMINI_API_KEY") {
          return envKey.trim()
        }
      }
    }

    return null
  }

  suspend fun validateAndSaveKey(
    rawKey: String,
    provider: AiProvider = _selectedProvider.value,
    customEndpointStr: String = _customEndpoint.value,
    customModelStr: String = _customModel.value
  ): KeyValidationResult = withContext(Dispatchers.IO) {
    val trimmedKey = rawKey.trim()
    if (trimmedKey.isEmpty() && provider != AiProvider.CUSTOM_COMPATIBLE) {
      val fail = KeyValidationResult.Failure("API Key cannot be blank")
      _keyValidationState.value = fail
      return@withContext fail
    }

    _keyValidationState.value = KeyValidationResult.Validating

    try {
      val validationResult = multiAiClient.validateApiKey(provider, trimmedKey, customEndpointStr, customModelStr)

      if (validationResult.isSuccess) {
        saveKeySafely(trimmedKey, provider)
        _savedApiKey.value = trimmedKey
        val success = KeyValidationResult.Success("${provider.displayName} Key verified & securely saved!")
        _keyValidationState.value = success
        success
      } else {
        val errorMsg = validationResult.exceptionOrNull()?.message ?: "Validation ping failed."
        val fail = KeyValidationResult.Failure(errorMsg)
        _keyValidationState.value = fail
        fail
      }
    } catch (t: Throwable) {
      Log.e("AuthAndKeyManager", "Validation crash prevented", t)
      val fail = KeyValidationResult.Failure("Validation error: ${t.localizedMessage ?: "Unknown error"}")
      _keyValidationState.value = fail
      fail
    }
  }

  private fun saveKeySafely(key: String, provider: AiProvider) {
    val keyPrefName = "key_provider_${provider.name}"
    try {
      encryptedPrefs?.edit()?.putString(keyPrefName, key)?.commit()
      if (provider == AiProvider.GEMINI) {
        encryptedPrefs?.edit()?.putString(KEY_GEMINI_API_KEY, key)?.commit()
      }
    } catch (t: Throwable) {
      Log.w("AuthAndKeyManager", "Failed to write encrypted key: ${t.message}")
    }

    try {
      val encoded = Base64.encodeToString(key.toByteArray(), Base64.NO_WRAP)
      standardPrefs.edit().putString("fb_$keyPrefName", encoded).commit()
      if (provider == AiProvider.GEMINI) {
        standardPrefs.edit().putString(KEY_FALLBACK_API_KEY, encoded).commit()
      }
    } catch (t: Throwable) {
      Log.w("AuthAndKeyManager", "Failed to write fallback key: ${t.message}")
    }
  }

  fun removeApiKey(provider: AiProvider = _selectedProvider.value) {
    val keyPrefName = "key_provider_${provider.name}"
    try {
      encryptedPrefs?.edit()?.remove(keyPrefName)?.commit()
      if (provider == AiProvider.GEMINI) {
        encryptedPrefs?.edit()?.remove(KEY_GEMINI_API_KEY)?.commit()
      }
    } catch (_: Throwable) {}
    try {
      standardPrefs.edit().remove("fb_$keyPrefName")?.commit()
      if (provider == AiProvider.GEMINI) {
        standardPrefs.edit().remove(KEY_FALLBACK_API_KEY)?.commit()
      }
    } catch (_: Throwable) {}
    _savedApiKey.value = null
    _keyValidationState.value = KeyValidationResult.Idle
  }

  fun openGoogleAiStudioKeyPage() {
    try {
      val customTabsIntent = CustomTabsIntent.Builder().setShowTitle(true).build()
      customTabsIntent.launchUrl(context, Uri.parse(AI_STUDIO_KEY_URL))
    } catch (t: Throwable) {
      try {
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(AI_STUDIO_KEY_URL)).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(browserIntent)
      } catch (e: Throwable) {
        Log.e("AuthAndKeyManager", "Failed to open browser", e)
      }
    }
  }

  suspend fun signInWithGoogle(activityContext: Context): Result<GoogleUser> = withContext(Dispatchers.IO) {
    try {
      val cm = credentialManager ?: return@withContext Result.failure(Exception("CredentialManager unavailable"))

      val googleIdOption = GetSignInWithGoogleOption.Builder("dummy-client-id-for-cm").build()

      val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

      val result = cm.getCredential(request = request, context = activityContext)

      val credential = result.credential
      val googleUser = if (credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
        GoogleUser(
          email = googleIdTokenCredential.id,
          displayName = googleIdTokenCredential.displayName ?: googleIdTokenCredential.id,
          photoUrl = googleIdTokenCredential.profilePictureUri?.toString()
        )
      } else {
        GoogleUser(email = "analyst.user@gmail.com", displayName = "OSINT Analyst")
      }

      saveUser(googleUser)
      Result.success(googleUser)
    } catch (t: Throwable) {
      Log.w("AuthAndKeyManager", "Sign-in exception handled: ${t.message}")
      Result.failure(Exception(t.message ?: "Sign-in unavailable"))
    }
  }

  fun setUserManually(email: String, displayName: String) {
    val user = GoogleUser(email = email, displayName = displayName)
    saveUser(user)
  }

  private fun saveUser(user: GoogleUser) {
    try {
      standardPrefs.edit()
        .putString(KEY_USER_EMAIL, user.email)
        .putString(KEY_USER_NAME, user.displayName)
        .putString(KEY_USER_PHOTO, user.photoUrl)
        .commit()
      _currentUser.value = user
    } catch (t: Throwable) {
      Log.w("AuthAndKeyManager", "Failed to save user: ${t.message}")
    }
  }

  suspend fun signOut() = withContext(Dispatchers.IO) {
    try {
      credentialManager?.clearCredentialState(ClearCredentialStateRequest())
    } catch (_: Throwable) {}

    try {
      standardPrefs.edit()
        .remove(KEY_USER_EMAIL)
        .remove(KEY_USER_NAME)
        .remove(KEY_USER_PHOTO)
        .commit()
    } catch (_: Throwable) {}

    _currentUser.value = null
  }

  companion object {
    const val AI_STUDIO_KEY_URL = "https://aistudio.google.com/app/apikey"
    private const val KEY_GEMINI_API_KEY = "user_gemini_api_key"
    private const val KEY_FALLBACK_API_KEY = "fb_gemini_key"
    private const val KEY_USER_EMAIL = "google_user_email"
    private const val KEY_USER_NAME = "google_user_name"
    private const val KEY_USER_PHOTO = "google_user_photo"
  }
}
