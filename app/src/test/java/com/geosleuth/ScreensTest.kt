package com.geosleuth

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.geosleuth.data.Answer
import com.geosleuth.data.Case
import com.geosleuth.data.Check
import com.geosleuth.data.Preferences
import com.geosleuth.data.Settings
import com.geosleuth.data.Status
import com.geosleuth.data.Step
import com.geosleuth.data.StepKind
import com.geosleuth.llm.Provider
import com.geosleuth.ui.CaseScreen
import com.geosleuth.ui.GeoSleuthTheme
import com.geosleuth.ui.HomeScreen
import com.geosleuth.ui.NewCaseScreen
import com.geosleuth.ui.SettingsScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pass -Dscreenshots=<folder> (see build.gradle.kts) to keep a picture of every screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h860dp-xhdpi")
class ScreensTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val prefs = Preferences(Provider.ANTHROPIC, Provider.entries.associateWith { it.defaultModel }, "", setOf(Provider.ANTHROPIC), 80)
  private val answer = Answer("Camera at the corner of Rue de Buenos Aires, Paris, looking north-east at the Eiffel Tower", 48.85612, 2.29377, 40.0, 38.0,
    mapOf("city" to "high", "area" to "high", "road" to "medium", "building" to "low"), "June, about 18:40",
    "The tower's two visible faces fix the bearing (geo.py). Shadow direction puts the sun in the west (sun.py). Street view panorama matches the railings.",
    "Exact floor of the camera. No reverse image search was done.", null, Check.PASSED, "ok   main answer: 4 pieces of evidence, 3 verified\nResult: pass")
  private val case = Case("1", 1_790_000_000_000, "photo.jpg", "", "m", Status.DONE,
    listOf(Step(StepKind.NOTE, "The lattice and the railings suggest Paris."), Step(StepKind.SCRIPT, "sun.py solve", "solve --at 48.85,2.29")), answer, tokens = 184_220)

  private fun show(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
    compose.setContent { GeoSleuthTheme(content) }
    picture(name)
  }

  private fun picture(name: String) {
    val folder = System.getProperty("screenshots")?.ifEmpty { null } ?: return
    File(folder).mkdirs()
    compose.runOnIdle {
      val view = compose.activity.window.decorView
      val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
      view.draw(android.graphics.Canvas(bitmap)) // captureToImage() times out under Robolectric
      File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
  }

  private fun caseScreen(c: Case, onMap: (Answer) -> Unit = {}, onStop: () -> Unit = {}, onContinue: (String, Boolean) -> Unit = { _, _ -> }) = @androidx.compose.runtime.Composable {
    CaseScreen(c, File("."), true, {}, onStop, onContinue, onMap, {}, {})
  }

  @Test fun answerShowsPositionCheckAndConfidence() {
    var map: Answer? = null
    show("case", caseScreen(case, onMap = { map = it }))
    compose.onNodeWithText("48.85612, 2.29377").assertIsDisplayed()
    compose.onNodeWithText("Board check passed").assertIsDisplayed()
    compose.onNodeWithText("Open in maps").performClick()
    assertEquals(answer, map)
  }

  @Test @Config(qualifiers = "+night") fun failedCheckIsNotShownAsAFinding() {
    show("case_dark", caseScreen(case.copy(answer = answer.copy(check = Check.FAILED, lat = null, lon = null, radiusM = null))))
    compose.onNodeWithText("No exact point").assertIsDisplayed()
    compose.onNodeWithText("Treat this answer as a lead, not as a finding.").assertIsDisplayed()
    compose.onNodeWithText("Open in maps").assertDoesNotExist()
  }

  @Test fun aQuickAnswerSaysThatItIsNotChecked() {
    show("quick", caseScreen(case.copy(quick = true, answer = answer.copy(check = Check.NOT_RUN))))
    compose.onNodeWithText("Quick answer, not checked").assertIsDisplayed()
    compose.onNodeWithText("Board check", substring = true).assertDoesNotExist()
  }

  @Test fun aFailedInvestigationOffersAQuickAnswer() {
    var quick: Boolean? = null
    show("failed", caseScreen(case.copy(status = Status.FAILED, error = "limit", answer = null), onContinue = { _, q -> quick = q }))
    compose.onNodeWithText("Quick answer").performScrollTo().performClick()
    assertEquals(true, quick)
  }

  @Test fun aRunningCaseCanBeStopped() {
    var stopped = false
    show("running", caseScreen(case.copy(status = Status.RUNNING, answer = null), onStop = { stopped = true }))
    compose.onNodeWithText("Stop").performClick()
    assertEquals(true, stopped)
  }

  @Test fun deletingCanBeUndone() {
    var deleted: Case? = null
    show("home") { HomeScreen(listOf(case, case.copy(id = "2", status = Status.FAILED, answer = null)), true, { File(".") }, {}, {}, { deleted = it }, {}) }
    compose.onNodeWithContentDescription("New case").assertIsDisplayed()
    compose.onNodeWithContentDescription("Delete case: ${answer.conclusion}").performClick()
    compose.onNodeWithText(answer.conclusion).assertDoesNotExist()
    compose.onNodeWithText("Undo").performClick()
    compose.onNodeWithText(answer.conclusion).assertIsDisplayed()
    assertNull(deleted)
  }

  @Test fun firstStart() {
    show("home_empty") { HomeScreen(emptyList(), false, { File(".") }, {}, {}, {}, {}) }
    compose.onNodeWithContentDescription("New case").assertDoesNotExist()
    compose.onNodeWithText("Set up model").assertIsDisplayed()
  }

  @Test @Config(fontScale = 2f) fun startNeedsPermissionEvenWithLargeText() {
    var started: Boolean? = null
    show("new_large_text") { NewCaseScreen(Draft("1", "photo.jpg"), prefs, false, { File(".") }, {}, {}, { _, quick -> started = quick }) }
    compose.onNodeWithText("Quick answer").performScrollTo().assertIsNotEnabled()
    compose.onNodeWithText("Full investigation").performScrollTo().assertIsNotEnabled()
    compose.onNodeWithText("I took this photo", substring = true).performScrollTo().performClick()
    compose.onNodeWithText("Full investigation").performScrollTo().assertIsEnabled()
    compose.onNodeWithText("Quick answer").performScrollTo().performClick()
    assertEquals(true, started)
    picture("new_large_text_end")
  }

  @Test fun settings() {
    val settings = Settings(compose.activity, PlainVault)
    show("settings") { SettingsScreen(settings, prefs, onBack = {}) }
    compose.onNodeWithText("Save and test").performScrollTo().assertIsEnabled()
    compose.onNodeWithText("Locify runs the GeoSleuth skill", substring = true).performScrollTo().assertIsDisplayed()
    picture("settings_about")
  }
}
