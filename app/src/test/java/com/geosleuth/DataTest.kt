package com.geosleuth

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.geosleuth.data.Answer
import com.geosleuth.data.Case
import com.geosleuth.data.CaseStore
import com.geosleuth.data.Check
import com.geosleuth.data.EndpointProblem
import com.geosleuth.data.Settings
import com.geosleuth.data.Status
import com.geosleuth.data.Step
import com.geosleuth.data.StepKind
import com.geosleuth.llm.Provider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class DataTest {
  @get:Rule val folder = TemporaryFolder()
  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test fun casesSurviveARestart() {
    val store = CaseStore(folder.root)
    val answer = Answer("Paris", 48.85, 2.29, 50.0, null, mapOf("city" to "high"), "", "because", "", "evidence.jpg", Check.PASSED, "Result: pass")
    val done = Case(store.newId(), 1, "photo.jpg", "hint", "m", Status.DONE, listOf(Step(StepKind.LOOK, "a", image = "b.jpg")), answer, tokens = 9)
    val running = Case(store.newId(), 2, "photo.jpg", "", "m", Status.RUNNING)
    store.save(done)
    store.save(running)
    val abandoned = store.newId()

    val reloaded = CaseStore(folder.root)
    assertEquals(done, reloaded[done.id])
    assertEquals(Status.FAILED, reloaded[running.id]!!.status)
    assertEquals(listOf(running.id, done.id), reloaded.cases.value.map { it.id })
    assertFalse(reloaded.dir(abandoned).exists())
    reloaded.delete(done.id)
    assertFalse(File(folder.root, done.id).exists())
  }

  @Test fun version1KeysMoveIntoTheVaultAndTheReadableCopiesGo() {
    fun b64(s: String) = Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP)
    val old = context.getSharedPreferences("geosleuth_app_prefs", Context.MODE_PRIVATE)
    old.edit {
      putString("fb_gemini_key", b64("AIza-1"))
      putString("fb_key_provider_CUSTOM_COMPATIBLE", b64("sk-2"))
      putString("fb_key_provider_OPENAI", "%%%")
      putString("custom_ai_endpoint", "https://a.example/v1")
      putString("active_ai_provider", "CUSTOM_COMPATIBLE")
      putString("google_user_email", "x@example.com")
    }
    val settings = Settings(context, PlainVault)
    assertEquals(setOf(Provider.GEMINI, Provider.CUSTOM), settings.preferences.value.hasKey)
    assertEquals("sk-2", settings.config().key)
    assertEquals("https://a.example/v1", settings.config().endpoint)
    settings.setProvider(Provider.GEMINI)
    assertEquals("AIza-1", settings.config().key)
    assertTrue(old.all.isEmpty())
  }

  @Test fun aKeyStaysWithTheServerItWasEnteredFor() {
    val settings = Settings(context, PlainVault)
    settings.setProvider(Provider.CUSTOM)
    settings.setEndpoint("https://a.example")
    settings.setKey(Provider.CUSTOM, "k")
    settings.setEndpoint("https://a.example")
    assertEquals("k", settings.config().key)
    settings.setEndpoint("https://b.example")
    assertEquals("", settings.config().key)
  }

  @Test fun onlyEncryptedOrLocalServersAreAccepted() {
    assertNull(Settings.endpointProblem("https://a.example/v1"))
    assertNull(Settings.endpointProblem("http://localhost:11434/v1"))
    assertEquals(EndpointProblem.NOT_ENCRYPTED, Settings.endpointProblem("http://a.example/v1"))
    assertEquals(EndpointProblem.NOT_A_URL, Settings.endpointProblem("a.example"))
  }
}
