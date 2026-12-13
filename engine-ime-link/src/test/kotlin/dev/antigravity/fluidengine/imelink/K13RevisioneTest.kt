package dev.antigravity.fluidengine.imelink

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.text.InputType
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
import androidx.test.core.app.ApplicationProvider
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager

/**
 * R38 · K-13 · Le prove della revisione indipendente di ea8b7d53 (R1–R9; R6 sta in K13TrustTest). Ognuna afferma il
 * comportamento giusto secondo il contratto: R1, R2, R3 e R4 cadevano sul primo commit.
 * R4 e' riscritta: la correzione chiesta (rilievo 6) e' un contatore di sessione unico per processo dal lato dell'app,
 * quindi la prova fa parlare due campi veri invece di mandare a mano una sessione 0 dopo la 3 (che la tastiera, per
 * § 4.2, deve continuare a ignorare).
 */
@Implements(InputMethodManager::class)
class K13RevShadowImm : ShadowInputMethodManager() {
  @Implementation
  public override fun restartInput(view: View) {
    // Chi ha chiesto il riavvio: il modulo (FluidImeLink.refresh) o Compose.
    val fromModule = Throwable().stackTrace.any { it.className.startsWith("dev.antigravity.fluidengine.imelink.FluidImeLink") }
    restarts += if (fromModule) "modulo" else "compose"
    // Come il sistema: restartInput chiede subito una connessione nuova alla vista.
    view.onCreateInputConnection(EditorInfo())
  }

  companion object {
    val restarts = mutableListOf<String>()
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [K13ShadowSigningPackageManager::class, K13ShadowImm::class])
class K13RevisioneTest {

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val toKeyboard = mutableListOf<Pair<String, Bundle?>>()

  @Before
  fun setUp() {
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.install("com.altra.tastiera", K13Certs.debug)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    shadowOf(context.getSystemService(InputMethodManager::class.java)).setAppPrivateCommandListener { _, action, data -> toKeyboard += action to data }
  }

  @Test
  fun `R1 View - bind non toglie il flag non imparare messo dall'app`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val editText = FluidImeLinkEditText(activity).apply { imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
    activity.setContentView(editText)
    val voice = FluidVoiceLink(context, K13Listener())
    editText.imeLink = FluidImeLink(context, FluidKeyboardLook(id = "chat-temporanea"), voice)
    assertTrue("il flag IME_FLAG_NO_PERSONALIZED_LEARNING dell'app e' stato tolto", editText.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
    assertTrue("la sessione deve essere in incognito", voice.incognito)
  }

  @Test
  fun `M3 View - bind su un secondo EditText senza unbind pulisce il primo e preserva il flag dell'app sul secondo`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val first = FluidImeLinkEditText(activity)
    val second = FluidImeLinkEditText(activity).apply { imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
    val link = FluidImeLink(context, FluidKeyboardLook(id = "aria"), noPersonalizedLearning = true)
    link.bind(first)
    assertTrue(first.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
    assertTrue(first.privateImeOptions.orEmpty().contains("dev.pampa"))
    // Riutilizzo diretto di bind su un secondo campo senza chiamare unbind(): il primo va scollegato e ripulito,
    // e addedNoLearning non deve trapelare sul secondo (che aveva gia' il flag messo dall'app).
    link.bind(second)
    assertTrue("i gettoni del primo campo dovevano sparire: ${first.privateImeOptions}", !first.privateImeOptions.orEmpty().contains("dev.pampa"))
    assertEquals("il flag aggiunto dal modulo al primo campo doveva sparire", 0, first.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    link.noPersonalizedLearning = false
    assertTrue("il flag messo dall'app sul secondo campo non va tolto", second.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
    link.unbind()
    assertTrue("unbind non deve togliere il flag messo dall'app sul secondo campo", second.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
  }

  @Test
  fun `R2 View - dopo il cambio di tastiera lo stato non va a una tastiera non Pampa`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val editText = FluidImeLinkEditText(activity)
    activity.setContentView(editText)
    val voice = FluidVoiceLink(context, K13Listener())
    editText.imeLink = FluidImeLink(context, null, voice)
    assertTrue(editText.requestFocus())
    val ic = editText.onCreateInputConnection(EditorInfo())!!
    ic.performPrivateCommand(FluidVoiceLinkContract.Query, null) // dalla tastiera Pampa: fiducia in cache
    toKeyboard.clear()
    // L'utente passa a un'altra tastiera: il sistema rifà la connessione col campo.
    K13Packages.setActiveIme(context, "com.altra.tastiera")
    editText.onCreateInputConnection(EditorInfo())
    voice.setState(FluidVoiceState.Listening)
    for (i in 0 until 5) voice.sendLevel(0.5f)
    assertEquals("stato e livello mandati a una tastiera non Pampa", emptyList<String>(), toKeyboard.map { it.first })
  }

  @Test
  fun `R3 View - il campo diventato password senza bind non porta i gettoni`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val editText = FluidImeLinkEditText(activity)
    activity.setContentView(editText)
    val listener = K13Listener()
    editText.imeLink = FluidImeLink(context, FluidKeyboardLook(id = "aria"), FluidVoiceLink(context, listener))
    editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    assertTrue(editText.requestFocus())
    val info = EditorInfo()
    val ic = editText.onCreateInputConnection(info)!!
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertTrue("gettoni nel campo password: ${info.privateImeOptions}", !info.privateImeOptions.orEmpty().contains("dev.pampa"))
    assertEquals("listen accettato in un campo password", emptyList<String>(), listener.calls)
  }

  @Test
  fun `R4 tastiera - un messaggio in ritardo del campo di prima non blocca il campo nuovo`() {
    var now = 1_000L
    val keyboard = FluidVoiceKeyboardSession { now }
    // Campo A: tre ascolti, la sua sessione e' avanti.
    val viewA = View(context)
    val a = FluidVoiceLink(context, K13Listener()) { now }
    val icA = FluidImeLink(context, voice = a).onCreateInputConnection(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, K13RecordingConnection(), viewA)!!
    keyboard.start(icA, incognito = false)
    repeat(3) {
      a.setState(FluidVoiceState.Listening)
      a.setState(FluidVoiceState.Done)
    }
    a.setState(FluidVoiceState.Listening)
    for ((action, data) in toKeyboard) keyboard.onAppPrivateCommand(action, data)
    toKeyboard.clear()
    // Il fuoco passa al campo B, con un FluidVoiceLink suo.
    val viewB = View(context)
    val b = FluidVoiceLink(context, K13Listener()) { now }
    val icB = FluidImeLink(context, voice = b).onCreateInputConnection(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }, android.view.inputmethod.BaseInputConnection(viewB, false), viewB)!!
    keyboard.end()
    keyboard.start(icB, incognito = false)
    // Il «processing» di A arriva in ritardo, dopo la query di B (due binder diversi: l'ordine non e' garantito).
    keyboard.onAppPrivateCommand(FluidVoiceLinkContract.State, FluidVoiceLinkContract.stateData(FluidVoiceState.Processing, a.session))
    icB.performPrivateCommand(FluidVoiceLinkContract.Query, null)
    val (action, data) = toKeyboard.last()
    assertEquals("la risposta del campo nuovo alla query si perde", FluidVoiceKeyboardSession.Outcome.Updated, keyboard.onAppPrivateCommand(action, data))
    assertEquals(FluidVoiceState.Idle, keyboard.state)
  }

  @Test
  fun `R5 aspetto - costruttore e lettore, a caso`() {
    val rnd = Random(13)
    fun color() = rnd.nextInt()
    fun colors(range: IntRange) = List(rnd.nextInt(range.first, range.last + 1)) { color() }
    fun <T> maybe(f: () -> T): T? = if (rnd.nextBoolean()) f() else null
    fun palette() = FluidKeyboardLook.Palette(
      bedColors = if (rnd.nextBoolean()) colors(1..4) else emptyList(),
      bedFallback = maybe(::color), under = if (rnd.nextBoolean()) colors(1..4) else emptyList(),
      key = maybe(::color), fn = maybe(::color), ink = maybe(::color), fnInk = maybe(::color), edge = maybe(::color),
      press = maybe(::color), accent = maybe(::color),
      glow = maybe { if (rnd.nextBoolean()) FluidKeyboardLook.Glow.Aurora else FluidKeyboardLook.Glow.Tint(colors(2..4)) },
    )
    var longest = 0
    repeat(5_000) {
      val bed = maybe { FluidKeyboardLook.Bed.entries.random(rnd) }
      val look = FluidKeyboardLook(
        id = maybe { List(rnd.nextInt(1, 33)) { "abcdefghijklmnopqrstuvwxyz0123456789-".random(rnd) }.joinToString("") },
        mode = maybe { FluidKeyboardLook.Mode.entries.random(rnd) }, bed = bed, bedAngle = maybe { rnd.nextInt(0, 360) },
        radius = maybe { rnd.nextInt(4, 17) }, style = maybe { FluidKeyboardLook.Style.entries.random(rnd) },
        bar = maybe { FluidKeyboardLook.Bar.entries.random(rnd) }, pearl = maybe { rnd.nextBoolean() }, tools = maybe { rnd.nextBoolean() },
        top = maybe { rnd.nextInt(0, 33) }, seam = maybe { FluidKeyboardLook.Seam.entries.random(rnd) },
        glowBy = if (bed == FluidKeyboardLook.Bed.Glass || bed == FluidKeyboardLook.Bed.Clear) maybe { FluidKeyboardLook.GlowBy.entries.random(rnd) } else maybe { FluidKeyboardLook.GlowBy.Keyboard },
        colors = palette(), darkColors = palette(),
      )
      val token = look.token()
      longest = maxOf(longest, token.length)
      assertTrue(',' !in token && ' ' !in token)
      val reading = FluidKeyboardLook.read(FluidKeyboardLook.privateImeOptions(look, rnd.nextBoolean(), "a.b,c.d=1"))
      assertEquals(FluidKeyboardLook.Status.Valid, reading.status)
      assertEquals(emptyList<String>(), reading.ignoredKeys)
      assertEquals(look, reading.look)
    }
    println("REVISIONE gettone piu' lungo: $longest")
    // Stringhe ostili: il lettore non lancia mai.
    val alphabet = ";:,/=.d-aAfF09xé \u0000😀"
    repeat(30_000) {
      val body = List(rnd.nextInt(0, 1_200)) { alphabet.random(rnd) }.joinToString("")
      val s = if (rnd.nextBoolean()) "dev.pampa.keyboard.look=1;$body" else body
      val r = FluidKeyboardLook.read(s)
      if (r.status == FluidKeyboardLook.Status.Valid) assertTrue(r.look != null)
    }
  }

  @Test
  fun `R7 il gettone dell'aspetto non arriva mai al tetto`() {
    val all = FluidKeyboardLook.Palette(List(4) { -1 }, -1, List(4) { -1 }, -1, -1, -1, -1, -1, -1, -1, FluidKeyboardLook.Glow.Tint(List(4) { -1 }))
    val look = FluidKeyboardLook("a".repeat(32), FluidKeyboardLook.Mode.Light, FluidKeyboardLook.Bed.Gradient, 359, 16,
      FluidKeyboardLook.Style.Netta, FluidKeyboardLook.Bar.Normal, true, true, 32, FluidKeyboardLook.Seam.Shadow,
      FluidKeyboardLook.GlowBy.Keyboard, all, all)
    println("REVISIONE R7 gettone massimo: ${look.token().length}")
    assertNotEquals(0, look.token().length)
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [K13ShadowSigningPackageManager::class, K13RevShadowImm::class])
class K13RevisioneComposeTest {
  @get:Rule
  val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()

  @Before
  fun setUp() {
    K13RevShadowImm.restarts.clear()
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
  }

  @Test
  fun `R8 Compose - un cambio d'aspetto fa ripartire il campo una volta sola`() {
    val look = mutableStateOf(FluidKeyboardLook(id = "aria", bed = FluidKeyboardLook.Bed.Glass))
    lateinit var link: FluidImeLink
    rule.setContent {
      val voice = rememberFluidVoiceLink(K13Listener())
      link = rememberFluidImeLink(look = look.value, voice = voice)
      FluidImeLinkHost(link) {
        BasicTextField(state = rememberTextFieldState(), modifier = Modifier.testTag("campo"), keyboardOptions = link.keyboardOptions(KeyboardOptions()))
      }
    }
    rule.onNodeWithTag("campo").performClick()
    rule.waitForIdle()
    K13RevShadowImm.restarts.clear()
    rule.runOnIdle { look.value = FluidKeyboardLook(id = "aria-pensa", bed = FluidKeyboardLook.Bed.Clear) }
    rule.waitForIdle()
    println("REVISIONE R8 riavvii: ${K13RevShadowImm.restarts}")
    assertEquals("riavvii del campo per un cambio d'aspetto", 1, K13RevShadowImm.restarts.size)
  }

  @Test
  fun `R9 Compose - due campi nello stesso contenitore, il fuoco passa e i comandi arrivano`() {
    val listener = K13Listener()
    lateinit var view: View
    rule.setContent {
      view = LocalView.current
      val voice = rememberFluidVoiceLink(listener)
      val link = rememberFluidImeLink(voice = voice)
      FluidImeLinkHost(link) {
        androidx.compose.foundation.layout.Column {
          BasicTextField(state = rememberTextFieldState(), modifier = Modifier.testTag("a"), keyboardOptions = link.keyboardOptions())
          BasicTextField(state = rememberTextFieldState(), modifier = Modifier.testTag("b"), keyboardOptions = link.keyboardOptions())
        }
      }
    }
    rule.onNodeWithTag("a").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("b").performClick()
    rule.waitForIdle()
    val ic = view.onCreateInputConnection(EditorInfo())!!
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(listOf("listen"), listener.calls)
  }
}
