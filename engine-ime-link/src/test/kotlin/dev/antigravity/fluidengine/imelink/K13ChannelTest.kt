package dev.antigravity.fluidengine.imelink

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager

/** Conta i `restartInput`: il cambio d'aspetto a campo aperto (§ 3.4) lo fa l'aiuto del modulo. */
@Implements(InputMethodManager::class)
class K13ShadowImm : ShadowInputMethodManager() {
  @Implementation
  public override fun restartInput(view: View) {
    restarts += view
  }

  companion object {
    val restarts = mutableListOf<View>()
  }
}

/** Un `InputConnection` finto: registra i comandi privati che la tastiera manda. */
class K13RecordingConnection(target: InputConnection? = null) : InputConnectionWrapper(target, false) {
  val sent = mutableListOf<Pair<String, Bundle?>>()
  override fun performPrivateCommand(action: String?, data: Bundle?): Boolean {
    sent += action.orEmpty() to data
    return true
  }
}

/** Chi riceve i comandi nell'app. */
class K13Listener : FluidVoiceLink.Listener {
  val calls = mutableListOf<String>()
  override fun onListen() {
    calls += "listen"
  }
  override fun onStop() {
    calls += "stop"
  }
  override fun onCancel() {
    calls += "cancel"
  }
  override fun onSettingsChanged(revision: Long) {
    calls += "settings:$revision"
  }
}

/**
 * R38 · K-13 · Il canale della dettatura (§ 4) e dove si spegne (§ 6.1), con `InputConnection` e
 * `InputMethodManager` finti: comandi della tastiera, stati e livelli dell'app, limite di frequenza, sessioni vecchie,
 * tempi limite, incognito, campi password e speciali.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [K13ShadowSigningPackageManager::class, K13ShadowImm::class])
class K13ChannelTest {

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val imm get() = context.getSystemService(InputMethodManager::class.java)
  private val toKeyboard = mutableListOf<Pair<String, Bundle?>>()
  private var now = 1_000L
  private val listener = K13Listener()
  private val view by lazy { View(context) }

  @Before
  fun setUp() {
    K13ShadowImm.restarts.clear()
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.install("com.altra.tastiera", K13Certs.debug)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    shadowOf(imm).setAppPrivateCommandListener { _, action, data -> toKeyboard += action to data }
  }

  private fun voice() = FluidVoiceLink(context, listener) { now }

  /** Un campo collegato, come lo apre il sistema: [inputType] e una connessione dell'app. */
  private fun open(link: FluidImeLink, inputType: Int = InputType.TYPE_CLASS_TEXT): Pair<EditorInfo, InputConnection> {
    val info = EditorInfo().apply {
      this.inputType = inputType
      privateImeOptions = "com.altra.tastiera.opzione"
    }
    val ic = link.onCreateInputConnection(info, BaseInputConnection(view, false), view)!!
    return info to ic
  }

  private fun states() = toKeyboard.filter { it.first == FluidVoiceLinkContract.State }
  private fun levels() = toKeyboard.filter { it.first == FluidVoiceLinkContract.Level }

  @Test
  fun `il campo si dichiara e i comandi arrivano all'app`() {
    val voice = voice()
    val link = FluidImeLink(context, FluidKeyboardLook(id = "aria"), voice)
    val (info, ic) = open(link)
    assertEquals("com.altra.tastiera.opzione,dev.pampa.keyboard.look=1;id:aria,dev.pampa.voice=1", info.privateImeOptions)
    assertTrue(ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null))
    assertTrue(ic.performPrivateCommand(FluidVoiceLinkContract.Stop, null))
    assertTrue(ic.performPrivateCommand(FluidVoiceLinkContract.Cancel, null))
    assertTrue(ic.performPrivateCommand(FluidVoiceLinkContract.Settings, Bundle().apply { putLong("revision", 7) }))
    assertEquals(listOf("listen", "stop", "cancel", "settings:7"), listener.calls)
    // Un'azione nuova del canale si ignora; quelle di altri vanno avanti come prima.
    assertTrue(ic.performPrivateCommand("dev.pampa.voice.futura", null))
    assertFalse(ic.performPrivateCommand("com.altra.tastiera.comando", null))
    assertEquals(4, listener.calls.size)
  }

  @Test
  fun `query - l'app risponde da sola con lo stato e la sessione`() {
    val voice = voice()
    val (_, ic) = open(FluidImeLink(context, voice = voice))
    // Il contatore e' unico per processo: un campo nuovo non parte mai sotto uno vecchio (rilievo 6).
    val base = voice.session
    ic.performPrivateCommand(FluidVoiceLinkContract.Query, null)
    assertEquals("idle", states().single().second!!.getString("value"))
    assertEquals(base, states().single().second!!.getInt("session"))
    voice.setState(FluidVoiceState.Listening)
    ic.performPrivateCommand(FluidVoiceLinkContract.Query, null)
    val last = states().last().second!!
    assertEquals("listening", last.getString("value"))
    assertEquals(base + 1, last.getInt("session"))
  }

  @Test
  fun `stati, sessioni ed errori verso la tastiera`() {
    val voice = voice()
    open(FluidImeLink(context, voice = voice))
    val b = voice.session
    voice.setState(FluidVoiceState.Listening)
    voice.setState(FluidVoiceState.Listening) // continua: stessa sessione
    voice.setState(FluidVoiceState.Processing)
    voice.setState(FluidVoiceState.Done)
    voice.setState(FluidVoiceState.Listening) // un ascolto nuovo
    voice.setState(FluidVoiceState.Error, FluidVoiceError.MicDenied)
    val sent = states().map { it.second!!.getString("value") to it.second!!.getInt("session") }
    assertEquals(listOf("listening" to b + 1, "listening" to b + 1, "processing" to b + 1, "done" to b + 1, "listening" to b + 2, "error" to b + 2), sent)
    assertEquals("mic_denied", states().last().second!!.getString("error"))
    assertNull(states().first().second!!.getString("error"))
    assertEquals(FluidVoiceError.MicDenied, voice.error)
  }

  @Test
  fun `il livello - solo in ascolto, al piu' 20 al secondo`() {
    val voice = voice()
    open(FluidImeLink(context, voice = voice))
    assertFalse(voice.sendLevel(0.5f)) // a riposo no
    voice.setState(FluidVoiceState.Listening)
    var sent = 0
    for (i in 0 until 100) { // un secondo, un livello ogni 10 ms
      now = 10_000L + i * 10
      if (voice.sendLevel(i / 100f)) sent++
    }
    assertEquals(FluidVoiceLinkContract.MaxLevelsPerSecond, sent)
    assertEquals(sent, levels().size)
    now = 20_000
    assertTrue(voice.sendLevel(2f))
    assertEquals(1f, levels().last().second!!.getFloat("value"))
    assertEquals(voice.session, levels().last().second!!.getInt("session"))
    voice.setState(FluidVoiceState.Processing)
    now += 1_000
    assertFalse(voice.sendLevel(0.3f))
  }

  @Test
  fun `una tastiera che non e' Pampa non comanda e non riceve niente`() {
    val voice = voice()
    val (_, ic) = open(FluidImeLink(context, voice = voice))
    K13Packages.setActiveIme(context, "com.altra.tastiera")
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    ic.performPrivateCommand(FluidVoiceLinkContract.Settings, Bundle().apply { putLong("revision", 3) })
    ic.performPrivateCommand(FluidVoiceLinkContract.Query, null)
    assertEquals(emptyList<String>(), listener.calls)
    voice.setState(FluidVoiceState.Listening)
    assertFalse(voice.sendLevel(0.4f))
    assertEquals(emptyList<Pair<String, Bundle?>>(), toKeyboard)
    // La .debug firmata con la chiave di debug nemmeno.
    K13Packages.install("dev.pampa.keyboard.debug", K13Certs.debug)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard.debug")
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(emptyList<String>(), listener.calls)
  }

  @Test
  fun `password e campi speciali - spento tutto`() {
    val kinds = listOf(
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
      InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
      InputType.TYPE_CLASS_NUMBER,
      InputType.TYPE_CLASS_PHONE,
      InputType.TYPE_CLASS_DATETIME,
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
      InputType.TYPE_NULL,
    )
    for (type in kinds) {
      val voice = voice()
      val (info, ic) = open(FluidImeLink(context, FluidKeyboardLook(id = "aria"), voice), type)
      assertEquals("tipo $type", "com.altra.tastiera.opzione", info.privateImeOptions)
      ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
      voice.setState(FluidVoiceState.Listening)
      assertFalse(voice.sendLevel(0.5f))
    }
    assertEquals(emptyList<String>(), listener.calls)
    assertEquals(emptyList<Pair<String, Bundle?>>(), toKeyboard)
    // Un campo di testo con le parole suggerite spente resta un campo di testo.
    assertEquals(FluidImeFieldKind.Text, FluidImeFieldKind.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
  }

  @Test
  fun `schermo bloccato - niente comandi e niente invii`() {
    val voice = voice()
    val (_, ic) = open(FluidImeLink(context, voice = voice))
    shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    voice.setState(FluidVoiceState.Listening)
    assertEquals(emptyList<String>(), listener.calls)
    assertEquals(emptyList<Pair<String, Bundle?>>(), toKeyboard)
    shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(listOf("listen"), listener.calls)
  }

  @Test
  fun `incognito - dalla tastiera o dal campo, e niente settings`() {
    val voice = voice()
    val (_, ic) = open(FluidImeLink(context, voice = voice))
    assertFalse(voice.incognito)
    ic.performPrivateCommand(FluidVoiceLinkContract.Query, Bundle().apply { putBoolean("incognito", true) })
    assertTrue(voice.incognito)
    ic.performPrivateCommand(FluidVoiceLinkContract.Settings, Bundle().apply { putLong("revision", 9) })
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, Bundle().apply { putBoolean("incognito", true) })
    assertEquals(listOf("listen"), listener.calls) // la sessione unica resta, il segnale settings no
    ic.performPrivateCommand(FluidVoiceLinkContract.Query, null)
    assertFalse(voice.incognito)

    // Il campo chiede «non imparare»: il segnale di Android, e la proprieta' della sessione.
    val voice2 = voice()
    val link2 = FluidImeLink(context, FluidKeyboardLook(id = "temporanea"), voice2, noPersonalizedLearning = true)
    val (info2, _) = open(link2)
    assertTrue(info2.fluidNoPersonalizedLearning())
    assertTrue(voice2.incognito)
  }

  @Test
  fun `giro completo - la tastiera e l'app in una sessione sola`() {
    // L'app: il tasto della tastiera comanda la sua dettatura.
    lateinit var app: FluidVoiceLink
    app = FluidVoiceLink(
      context,
      object : FluidVoiceLink.Listener {
        override fun onListen() = app.setState(FluidVoiceState.Listening)
        override fun onStop() = app.setState(FluidVoiceState.Processing)
        override fun onCancel() = app.setState(FluidVoiceState.Idle)
      },
    ) { now }
    val (info, appConnection) = open(FluidImeLink(context, FluidKeyboardLook(id = "aria"), app))
    val decision = FluidImeLinkKeyboard.decide(context, info.apply { packageName = context.packageName }, null, screenLocked = false)
    assertEquals(FluidImeLinkKeyboard.Reason.Untrusted, decision.reason) // la prova non e' firmata Pampa: la tastiera direbbe no
    assertTrue(decision.reading.voice)

    // La tastiera: le due direzioni passano dai finti (l'InputConnection dell'app e l'InputMethodManager).
    val keyboard = FluidVoiceKeyboardSession { now }
    var finishComposing = 0
    val deliver = {
      while (toKeyboard.isNotEmpty()) {
        val (action, data) = toKeyboard.removeAt(0)
        if (keyboard.onAppPrivateCommand(action, data) == FluidVoiceKeyboardSession.Outcome.StartedListening) finishComposing++
      }
    }
    keyboard.start(appConnection, incognito = false)
    deliver()
    assertEquals(FluidVoiceState.Idle, keyboard.state)
    val base = app.session
    assertEquals(base, keyboard.session)

    keyboard.listen(appConnection)
    deliver()
    assertEquals(FluidVoiceState.Listening, keyboard.state)
    assertEquals(base + 1, keyboard.session)
    assertEquals(1, finishComposing)
    assertTrue(keyboard.suggestionsPaused)
    now += 30
    assertTrue(app.sendLevel(0.6f))
    deliver()
    assertEquals(0.6f, keyboard.level, 0.0001f)
    // Un messaggio della sessione di prima arriva in ritardo: si ignora.
    assertEquals(
      FluidVoiceKeyboardSession.Outcome.Ignored,
      keyboard.onAppPrivateCommand(FluidVoiceLinkContract.State, FluidVoiceLinkContract.stateData(FluidVoiceState.Done, base)),
    )
    keyboard.stop(appConnection)
    deliver()
    assertEquals(FluidVoiceState.Processing, keyboard.state)
    assertTrue(keyboard.suggestionsPaused)
    app.setState(FluidVoiceState.Done)
    deliver()
    assertFalse(keyboard.suggestionsPaused)
    // Un ascolto nuovo e' una sessione nuova.
    keyboard.listen(appConnection)
    deliver()
    assertEquals(base + 2, keyboard.session)
    assertEquals(2, finishComposing)
  }

  @Test
  fun `corsa al cambio di tastiera - una connessione nata con una tastiera estranea non apre mai il microfono`() {
    val voice = voice()
    val link = FluidImeLink(context, voice = voice)
    // Il campo si apre mentre l'IME attivo e' un'altra tastiera.
    K13Packages.setActiveIme(context, "com.altra.tastiera")
    val (_, foreign) = open(link)
    // L'utente passa alla Fluid Keyboard: il sistema scrive prima l'impostazione, e solo dopo rifa' la connessione. In
    // quella finestra la tastiera di prima manda ancora listen sulla sua connessione.
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    foreign.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    foreign.performPrivateCommand(FluidVoiceLinkContract.Settings, Bundle().apply { putLong("revision", 5) })
    assertEquals(emptyList<String>(), listener.calls)
    // La connessione nuova, nata con la Fluid Keyboard, vale.
    val (_, fluid) = open(link)
    fluid.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(listOf("listen"), listener.calls)
    // E la connessione vecchia resta muta anche adesso.
    foreign.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(listOf("listen"), listener.calls)
  }

  @Test
  fun `una connessione vecchia dello stesso campo non comanda piu'`() {
    val voice = voice()
    val link = FluidImeLink(context, voice = voice)
    val (_, old) = open(link)
    val (_, current) = open(link)
    old.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(emptyList<String>(), listener.calls)
    current.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(listOf("listen"), listener.calls)
  }

  @Test
  fun `listen mentre l'app ascolta gia' - il modulo rimanda lo stato da solo`() {
    val voice = voice()
    val (_, ic) = open(FluidImeLink(context, voice = voice))
    voice.setState(FluidVoiceState.Listening)
    toKeyboard.clear()
    // Il Listener «continua» e non dice niente: la tastiera deve sapere comunque che l'app ascolta.
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(listOf("listen"), listener.calls)
    assertEquals(listOf("listening" to voice.session), states().map { it.second!!.getString("value") to it.second!!.getInt("session") })
    // Un Listener che risponde da se' non fa partire un secondo stato.
    toKeyboard.clear()
    lateinit var answering: FluidVoiceLink
    answering = FluidVoiceLink(
      context,
      object : FluidVoiceLink.Listener {
        override fun onListen() = answering.setState(FluidVoiceState.Listening)
        override fun onStop() {}
        override fun onCancel() {}
      },
    ) { now }
    val (_, ic2) = open(FluidImeLink(context, voice = answering))
    ic2.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(1, states().size)
  }

  @Test
  fun `View - EditText collegato, comandi e cambio d'aspetto a campo aperto`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val voice = voice()
    val editText = FluidImeLinkEditText(activity).apply { privateImeOptions = "com.altra.tastiera.opzione" }
    activity.setContentView(editText)
    val link = FluidImeLink(context, FluidKeyboardLook(id = "aria"), voice, noPersonalizedLearning = true)
    editText.imeLink = link
    assertEquals("com.altra.tastiera.opzione,dev.pampa.keyboard.look=1;id:aria,dev.pampa.voice=1", editText.privateImeOptions)
    assertTrue(editText.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
    // L'InputConnection vera dell'EditText porta il comando a onPrivateIMECommand.
    assertTrue(editText.requestFocus())
    val ic = editText.onCreateInputConnection(EditorInfo())!!
    ic.performPrivateCommand(FluidVoiceLinkContract.Listen, null)
    assertEquals(listOf("listen"), listener.calls)
    // Il cambio d'aspetto: la stringa nuova e il campo che riparte.
    K13ShadowImm.restarts.clear()
    link.look = FluidKeyboardLook(id = "aria-scura", mode = FluidKeyboardLook.Mode.Dark)
    assertEquals("com.altra.tastiera.opzione,dev.pampa.keyboard.look=1;id:aria-scura;mode:dark,dev.pampa.voice=1", editText.privateImeOptions)
    assertEquals(listOf<View>(editText), K13ShadowImm.restarts)
    val info = EditorInfo()
    editText.onCreateInputConnection(info)
    assertEquals("aria-scura", FluidKeyboardLook.read(info.privateImeOptions).look!!.id)
    // Lo stesso aspetto non fa ripartire niente.
    link.look = FluidKeyboardLook(id = "aria-scura", mode = FluidKeyboardLook.Mode.Dark)
    assertEquals(1, K13ShadowImm.restarts.size)
    // Diventa password: i gettoni via.
    editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    link.bind(editText)
    assertEquals("com.altra.tastiera.opzione", editText.privateImeOptions)
    editText.imeLink = null
    assertEquals("com.altra.tastiera.opzione", editText.privateImeOptions)
  }
}
