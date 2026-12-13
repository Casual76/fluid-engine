package dev.antigravity.fluidengine.imelink

import android.app.Application
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 · K-13 · L'aiuto Compose con un campo vero (`BasicTextField`): l'`EditorInfo` che la tastiera riceve, il comando
 * della tastiera che arriva all'app attraverso `InterceptPlatformTextInput`, lo stato che torna alla tastiera, il
 * cambio d'aspetto a campo aperto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [K13ShadowSigningPackageManager::class, K13ShadowImm::class])
class K13ComposeTest {

  @get:Rule
  val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val toKeyboard = mutableListOf<Pair<String, Bundle?>>()

  @Before
  fun setUp() {
    K13ShadowImm.restarts.clear()
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    shadowOf(context.getSystemService(InputMethodManager::class.java)).setAppPrivateCommandListener { _, action, data -> toKeyboard += action to data }
  }

  @Test
  fun `il comando della tastiera arriva da un campo Compose vero`() {
    val listener = K13Listener()
    val look = mutableStateOf(FluidKeyboardLook(id = "aria", bed = FluidKeyboardLook.Bed.Glass, glowBy = FluidKeyboardLook.GlowBy.App))
    lateinit var composeView: View
    lateinit var voice: FluidVoiceLink
    lateinit var link: FluidImeLink
    rule.setContent {
      composeView = LocalView.current
      voice = rememberFluidVoiceLink(listener)
      link = rememberFluidImeLink(look = look.value, voice = voice, noPersonalizedLearning = true)
      FluidImeLinkHost(link) {
        BasicTextField(
          state = rememberTextFieldState(),
          modifier = Modifier.testTag("campo"),
          keyboardOptions = link.keyboardOptions(
            KeyboardOptions(imeAction = ImeAction.Send, platformImeOptions = PlatformImeOptions("com.altra.tastiera.opzione")),
          ),
        )
      }
    }
    rule.onNodeWithTag("campo").performClick()
    rule.waitForIdle()

    // La tastiera apre il campo: la vista di Compose le dà l'EditorInfo e l'InputConnection.
    val info = EditorInfo()
    val ic = composeView.onCreateInputConnection(info)
    assertNotNull("il campo deve avere una sessione di scrittura", ic)
    assertEquals(
      "com.altra.tastiera.opzione,dev.pampa.keyboard.look=1;id:aria;bed:glass;glowBy:app,dev.pampa.voice=1",
      info.privateImeOptions,
    )
    assertTrue(info.fluidNoPersonalizedLearning())
    assertTrue(voice.incognito)

    // Il tasto microfono della tastiera.
    assertTrue(ic!!.performPrivateCommand(FluidVoiceLinkContract.Listen, null))
    assertEquals(listOf("listen"), listener.calls)
    // L'app risponde, e lo stato va alla tastiera dalla vista di Compose.
    voice.setState(FluidVoiceState.Listening)
    assertEquals(FluidVoiceLinkContract.State, toKeyboard.last().first)
    assertEquals("listening", toKeyboard.last().second!!.getString("value"))

    // L'aspetto cambia a campo aperto: il modulo fa ripartire il campo, e la tastiera legge quello nuovo.
    K13ShadowImm.restarts.clear()
    rule.runOnIdle { look.value = FluidKeyboardLook(id = "aria-pensa", bed = FluidKeyboardLook.Bed.Clear) }
    rule.waitForIdle()
    assertTrue("il campo deve ripartire", K13ShadowImm.restarts.contains(composeView))
    val info2 = EditorInfo()
    composeView.onCreateInputConnection(info2)
    assertEquals("aria-pensa", FluidKeyboardLook.read(info2.privateImeOptions).look!!.id)
    assertEquals(link.look, FluidKeyboardLook.read(info2.privateImeOptions).look)
  }

  @Test
  fun `il campo riparte anche quando le opzioni di Compose non cambiano`() {
    // L'app avvolge il campo ma non passa le opzioni del modulo: Compose non ha motivo di ripartire da solo, e il
    // cambio d'aspetto (§ 3.4) lo fa il modulo.
    val look = mutableStateOf(FluidKeyboardLook(id = "aria"))
    lateinit var composeView: View
    rule.setContent {
      composeView = LocalView.current
      val link = rememberFluidImeLink(look = look.value)
      FluidImeLinkHost(link) {
        BasicTextField(state = rememberTextFieldState(), modifier = Modifier.testTag("campo"))
      }
    }
    rule.onNodeWithTag("campo").performClick()
    rule.waitForIdle()
    val info = EditorInfo()
    assertNotNull(composeView.onCreateInputConnection(info))
    assertEquals("aria", FluidKeyboardLook.read(info.privateImeOptions).look!!.id)
    K13ShadowImm.restarts.clear()
    rule.runOnIdle { look.value = FluidKeyboardLook(id = "aria-scura", mode = FluidKeyboardLook.Mode.Dark) }
    rule.waitForIdle()
    assertEquals(listOf(composeView), K13ShadowImm.restarts)
    val info2 = EditorInfo()
    composeView.onCreateInputConnection(info2)
    assertEquals("aria-scura", FluidKeyboardLook.read(info2.privateImeOptions).look!!.id)
  }

  @Test
  fun `un campo password Compose non porta i gettoni`() {
    val link = FluidImeLink(context, FluidKeyboardLook(id = "aria"), FluidVoiceLink(context, K13Listener()))
    val options = link.keyboardOptions(KeyboardOptions(keyboardType = KeyboardType.Password, platformImeOptions = PlatformImeOptions("a.b")))
    assertEquals("a.b", options.platformImeOptions!!.privateImeOptions)
    for (type in listOf(KeyboardType.NumberPassword, KeyboardType.Number, KeyboardType.Phone, KeyboardType.Email, KeyboardType.Uri, KeyboardType.Decimal)) {
      assertEquals("", link.keyboardOptions(KeyboardOptions(keyboardType = type)).platformImeOptions!!.privateImeOptions)
    }
    assertEquals(
      "dev.pampa.keyboard.look=1;id:aria,dev.pampa.voice=1",
      link.keyboardOptions(KeyboardOptions(keyboardType = KeyboardType.Text)).platformImeOptions!!.privateImeOptions,
    )
  }
}
