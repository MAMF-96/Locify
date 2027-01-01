package com.geosleuth.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.geosleuth.llm.LlmConfig
import com.geosleuth.llm.Provider
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Encrypts text with a key that never leaves the device's Keystore. */
interface Vault {
  fun seal(text: String): String
  fun open(sealed: String): String?
}

class KeystoreVault : Vault {
  private fun key(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
      init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
      generateKey()
    }
  }

  override fun seal(text: String): String {
    val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
    return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
  }

  override fun open(sealed: String): String? = try {
    val data = Base64.decode(sealed, Base64.NO_WRAP)
    Cipher.getInstance(TRANSFORM).run {
      init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, IV))
      doFinal(data, IV, data.size - IV).decodeToString()
    }
  } catch (_: GeneralSecurityException) {
    null // the Keystore was reset; the user has to enter the key again
  } catch (_: IllegalArgumentException) {
    null
  }

  private companion object {
    const val ALIAS = "geosleuth_api_keys"
    const val TRANSFORM = "AES/GCM/NoPadding"
    const val IV = 12
  }
}

data class Preferences(val provider: Provider, val models: Map<Provider, String>, val endpoint: String, val hasKey: Set<Provider>, val maxSteps: Int) {
  val model get() = models.getValue(provider)
  val ready get() = model.isNotBlank() && if (provider == Provider.CUSTOM) endpoint.isNotBlank() else provider in hasKey
}

class Settings(context: Context, private val vault: Vault = KeystoreVault()) {
  private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
  private val state: MutableStateFlow<Preferences>
  val preferences: StateFlow<Preferences> get() = state

  init {
    importVersion1(context)
    state = MutableStateFlow(read())
  }

  private fun read() = Preferences(
    provider = Provider.entries.firstOrNull { it.name == prefs.getString("provider", null) } ?: Provider.ANTHROPIC,
    models = Provider.entries.associateWith { prefs.getString("model_${it.name}", null) ?: it.defaultModel },
    endpoint = prefs.getString("endpoint", "").orEmpty(),
    hasKey = Provider.entries.filter { prefs.contains("key_${it.name}") }.toSet(),
    maxSteps = prefs.getInt("max_steps", 80),
  )

  private fun change(block: android.content.SharedPreferences.Editor.() -> Unit) {
    prefs.edit(action = block)
    state.value = read()
  }

  fun setProvider(p: Provider) = change { putString("provider", p.name) }
  fun setModel(p: Provider, model: String) = change { putString("model_${p.name}", model.trim()) }
  fun setMaxSteps(n: Int) = change { putInt("max_steps", n) }
  fun setKey(p: Provider, key: String) = change { putString("key_${p.name}", vault.seal(key.trim())) }
  fun removeKey(p: Provider) = change { remove("key_${p.name}") }

  /** A new server never gets the key that was stored for the old one. */
  fun setEndpoint(url: String) {
    if (url.trim() == state.value.endpoint) return
    change {
      putString("endpoint", url.trim())
      remove("key_${Provider.CUSTOM.name}")
    }
  }

  fun config(): LlmConfig = state.value.let { p ->
    LlmConfig(p.provider, prefs.getString("key_${p.provider.name}", null)?.let(vault::open).orEmpty(), p.model, p.endpoint)
  }

  /** Version 1 kept a readable Base64 copy of every API key. Move the keys into the vault and erase the old files. */
  private fun importVersion1(context: Context) {
    val old = context.getSharedPreferences("geosleuth_app_prefs", Context.MODE_PRIVATE)
    if (old.all.isEmpty()) return
    prefs.edit(commit = true) {
      val names = mapOf("GEMINI" to Provider.GEMINI, "OPENAI" to Provider.OPENAI, "ANTHROPIC" to Provider.ANTHROPIC, "CUSTOM_COMPATIBLE" to Provider.CUSTOM)
      for ((name, provider) in names) {
        val key = try {
          (old.getString("fb_key_provider_$name", null) ?: old.getString("fb_gemini_key", null).takeIf { name == "GEMINI" })
            ?.let { Base64.decode(it, Base64.DEFAULT).decodeToString().trim() }
        } catch (_: IllegalArgumentException) {
          null
        }
        if (key.isNullOrEmpty()) continue
        putString("key_${provider.name}", vault.seal(key))
        if (provider == Provider.CUSTOM) putString("endpoint", old.getString("custom_ai_endpoint", ""))
        if (name == old.getString("active_ai_provider", "GEMINI")) putString("provider", provider.name)
      }
    }
    for (name in listOf("geosleuth_app_prefs", "geosleuth_secure_prefs", "geosleuth_server_config")) {
      context.getSharedPreferences(name, Context.MODE_PRIVATE).edit(commit = true) { clear() }
    }
  }

  companion object {
    /** Null if [url] is acceptable for a custom server, otherwise what is wrong with it. */
    fun endpointProblem(url: String): EndpointProblem? {
      val u = android.net.Uri.parse(url.trim())
      return when {
        u.host.isNullOrBlank() || u.scheme !in listOf("https", "http") -> EndpointProblem.NOT_A_URL
        u.scheme == "http" && u.host !in listOf("localhost", "127.0.0.1") -> EndpointProblem.NOT_ENCRYPTED
        else -> null
      }
    }
  }
}

enum class EndpointProblem { NOT_A_URL, NOT_ENCRYPTED }
