package dev.antigravity.fluidengine.feedback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.98 · In «Segnala un problema» ogni funzione accesa porta la sua **chiave** accanto al nome: il nome è nella lingua di
 * chi segnala, la chiave no. Nel file di testo, nella issue e nel JSON; il foglio continua a mostrare i nomi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "it")
class F8p98FeedbackKeysTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val config = FluidFeedbackConfig("Pampa Notes", FluidFeedbackGitHub("Casual76", "fluid-engine"))

  private fun collected(): FluidFeedbackInfo {
    val editor = FluidExperiment("nuovo-editor", "New editor", "The new editor.", titleItalian = "Nuovo editor")
    val lab = FluidLab(listOf(editor), FluidLabStore.inMemory()).apply { setEnabled(editor, true) }
    return FluidFeedbackInfo.collect(context, config, lab = lab, diagnostics = null, locale = Locale.ITALY)
  }

  @Test
  fun `il nome resta nel foglio e la chiave va nel rapporto`() {
    val info = collected()
    assertEquals(listOf("Nuovo editor"), info.experiments)
    assertEquals(listOf("nuovo-editor"), info.experimentKeys)
    val draft = FluidFeedbackDraft(description = "Non va")
    assertTrue(FluidFeedbackFile.readme(draft, info).contains("- Nuovo editor (nuovo-editor)\r\n"))
    assertTrue(FluidFeedbackText.issueBody(draft, info).contains("- Nuovo editor (`nuovo-editor`)"))
    val json = Json.parseToJsonElement(FluidFeedbackFile.json(draft, info, withScreenshot = false)).jsonObject
    assertEquals(listOf("Nuovo editor"), json.getValue("experiments").jsonArray.map { it.jsonPrimitive.content })
    assertEquals(listOf("nuovo-editor"), json.getValue("experimentKeys").jsonArray.map { it.jsonPrimitive.content })
  }

  @Test
  fun `con le funzioni spente non partono ne' nomi ne' chiavi`() {
    val info = collected()
    val draft = FluidFeedbackDraft(description = "Non va", includeExperiments = false)
    assertFalse(FluidFeedbackFile.readme(draft, info).contains("nuovo-editor"))
    assertFalse(FluidFeedbackText.issueBody(draft, info).contains("nuovo-editor"))
    val json = Json.parseToJsonElement(FluidFeedbackFile.json(draft, info, withScreenshot = false)).jsonObject
    assertFalse(json.containsKey("experiments"))
    assertFalse(json.containsKey("experimentKeys"))
  }
}
