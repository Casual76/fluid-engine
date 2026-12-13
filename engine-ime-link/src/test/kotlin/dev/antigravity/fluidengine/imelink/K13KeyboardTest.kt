package dev.antigravity.fluidengine.imelink

import android.app.Application
import android.os.Bundle
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.imelink.FluidVoiceKeyboardSession.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · K-13 · Il lato tastiera: la macchina della sessione (§ 4.2, § 4.3) coi tempi limite (1 s per la risposta,
 * 500 ms per il livello) e le sessioni vecchie, e la decisione per il campo (§ 6.1, § 6.2).
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [K13ShadowSigningPackageManager::class])
class K13KeyboardTest {

  private val context: Application = ApplicationProvider.getApplicationContext()
  private var now = 5_000L
  private val ic = K13RecordingConnection()
  private val session = FluidVoiceKeyboardSession { now }

  private fun state(value: String, session: Int, error: String? = null) = Bundle().apply {
    putString("value", value)
    putInt("session", session)
    if (error != null) putString("error", error)
  }

  private fun level(value: Float, session: Int) = Bundle().apply {
    putFloat("value", value)
    putInt("session", session)
  }

  @Test
  fun `query all'inizio, incognito nei comandi`() {
    assertTrue(session.start(ic, incognito = false))
    assertEquals(FluidVoiceLinkContract.Query, ic.sent.single().first)
    assertNull(ic.sent.single().second)
    session.start(ic, incognito = true)
    session.listen(ic)
    session.stop(ic)
    session.cancel(ic)
    assertFalse(session.settingsChanged(ic, 4)) // in incognito niente settings
    val actions = ic.sent.drop(1).map { it.first }
    assertEquals(listOf(FluidVoiceLinkContract.Query, FluidVoiceLinkContract.Listen, FluidVoiceLinkContract.Stop, FluidVoiceLinkContract.Cancel), actions)
    assertTrue(ic.sent[1].second!!.getBoolean("incognito"))
    assertTrue(ic.sent[2].second!!.getBoolean("incognito"))
    assertNull(ic.sent[3].second)
    session.start(ic, incognito = false)
    assertTrue(session.settingsChanged(ic, 4))
    assertEquals(4L, ic.sent.last().second!!.getLong("revision"))
  }

  @Test
  fun `l'app non risponde entro 1 s - a riposo e «L'app non risponde»`() {
    session.start(ic, false)
    session.listen(ic)
    assertEquals(now + 1_000, session.nextDeadline())
    now += 999
    assertFalse(session.tick())
    assertFalse(session.appNotResponding)
    now += 1
    assertTrue(session.tick())
    assertTrue(session.appNotResponding)
    assertEquals(FluidVoiceState.Idle, session.state)
    assertNull(session.nextDeadline())
    // Uno stato che arriva dopo spegne l'avviso.
    assertEquals(Outcome.StartedListening, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 1)))
    assertFalse(session.appNotResponding)
  }

  @Test
  fun `un listen senza risposta mentre l'app ascolta gia' - la tastiera non torna a riposo`() {
    session.start(ic, false)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 1))
    session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(0.5f, 1))
    session.listen(ic) // «continua»: l'app ascolta gia'
    now += 1_000
    session.tick()
    assertEquals(FluidVoiceState.Listening, session.state)
    assertFalse(session.appNotResponding)
    assertNull(session.nextDeadline()?.takeIf { it <= now })
    // I livelli continuano ad arrivare.
    assertEquals(Outcome.Updated, session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(0.7f, 1)))
    assertEquals(0.7f, session.level, 0f)
  }

  @Test
  fun `una risposta in tempo ferma il conto alla rovescia`() {
    session.start(ic, false)
    session.listen(ic)
    now += 300
    assertEquals(Outcome.StartedListening, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 1)))
    now += 5_000
    session.tick()
    assertFalse(session.appNotResponding)
    assertEquals(FluidVoiceState.Listening, session.state)
  }

  @Test
  fun `il livello - 500 ms senza e il fascio scende a riposo, poi torna su`() {
    session.start(ic, false)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 2))
    assertEquals(Outcome.Updated, session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(0.8f, 2)))
    assertEquals(0.8f, session.level, 0f)
    assertEquals(now + 500, session.nextDeadline())
    now += 499
    assertFalse(session.tick())
    assertEquals(0.8f, session.level, 0f)
    now += 1
    assertTrue(session.tick())
    assertEquals(0f, session.level, 0f)
    assertEquals(FluidVoiceState.Listening, session.state) // lo stato resta: solo il fascio a riposo
    session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(0.4f, 2))
    assertEquals(0.4f, session.level, 0f)
    // Valori fuori misura si stringono; un double va bene; NaN no.
    session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(3f, 2))
    assertEquals(1f, session.level, 0f)
    session.onAppPrivateCommand(FluidVoiceLinkContract.Level, Bundle().apply { putDouble("value", 0.25); putInt("session", 2) })
    assertEquals(0.25f, session.level, 0f)
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(Float.NaN, 2)))
  }

  @Test
  fun `sessioni vecchie e messaggi sbagliati si ignorano`() {
    session.start(ic, false)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 3))
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("done", 2)))
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(0.5f, 2)))
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.Level, level(0.5f, 4))) // prima dello stato
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("ascolta", 3)))
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.State, Bundle().apply { putString("value", "done") }))
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand("dev.pampa.voice.futura", state("done", 3)))
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.State, null))
    assertEquals(FluidVoiceState.Listening, session.state)
    assertEquals(3, session.session)
    // La stessa sessione continua; una piu' nuova vince.
    assertEquals(Outcome.Updated, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("processing", 3)))
    assertEquals(Outcome.StartedListening, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 4)))
  }

  @Test
  fun `pausa dei suggerimenti, errori e fine del campo`() {
    session.start(ic, false)
    assertFalse(session.suggestionsPaused)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 1))
    assertTrue(session.suggestionsPaused)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("processing", 1))
    assertTrue(session.suggestionsPaused)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("error", 1, "no_speech"))
    assertFalse(session.suggestionsPaused)
    assertEquals(FluidVoiceError.NoSpeech, session.error)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("error", 1, "nuovo_codice"))
    assertEquals(FluidVoiceError.Unavailable, session.error)
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("idle", 1))
    assertNull(session.error)
    // Il campo perde il fuoco: la sessione si dimentica, e i messaggi dopo non contano.
    session.end()
    assertFalse(session.active)
    assertEquals(Outcome.Ignored, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 9)))
    assertFalse(session.listen(ic))
    assertFalse(session.tick())
    // Un campo nuovo riparte da capo: anche la sessione 1 vale di nuovo.
    session.start(ic, false)
    assertEquals(Outcome.StartedListening, session.onAppPrivateCommand(FluidVoiceLinkContract.State, state("listening", 1)))
  }

  // La decisione per il campo.

  private fun field(options: String?, type: Int = InputType.TYPE_CLASS_TEXT, pkg: String = "dev.pampa.pampai", noLearning: Boolean = false) =
    EditorInfo().apply {
      privateImeOptions = options
      inputType = type
      packageName = pkg
      if (noLearning) imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }

  private val tokens = FluidKeyboardLook.privateImeOptions(FluidKeyboardLook(id = "aria"), voice = true, others = "com.altra=1")

  @Test
  fun `l'app firmata Pampa - aspetto, sessione unica e settings`() {
    val uid = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    val d = FluidImeLinkKeyboard.decide(context, field(tokens), uid, screenLocked = false)
    assertEquals(FluidImeLinkKeyboard.Reason.Linked, d.reason)
    assertEquals("aria", d.look!!.id)
    assertTrue(d.voiceSession)
    assertTrue(d.settingsSignal)
    assertFalse(d.incognito)
    assertEquals("campo aria: aspetto valido", d.reading.logLine())
  }

  @Test
  fun `password, campi speciali e schermo bloccato - spento tutto`() {
    val uid = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    for (type in listOf(
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
      InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
      InputType.TYPE_CLASS_PHONE,
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
      InputType.TYPE_CLASS_DATETIME,
      InputType.TYPE_CLASS_NUMBER,
    )) {
      val d = FluidImeLinkKeyboard.decide(context, field(tokens, type), uid, screenLocked = false)
      assertEquals(FluidImeLinkKeyboard.Reason.FieldOff, d.reason)
      assertNull(d.look)
      assertFalse(d.voiceSession)
      assertFalse(d.settingsSignal)
    }
    val locked = FluidImeLinkKeyboard.decide(context, field(tokens), uid, screenLocked = true)
    assertEquals(FluidImeLinkKeyboard.Reason.Locked, locked.reason)
    assertNull(locked.look)
    assertFalse(locked.voiceSession || locked.settingsSignal)
    assertEquals(FluidImeLinkKeyboard.Reason.FieldOff, FluidImeLinkKeyboard.decide(context, null, uid, screenLocked = false).reason)
  }

  @Test
  fun `firma sbagliata, chiave di debug, uid che non torna - la tastiera resta normale`() {
    val debug = K13Packages.install("dev.pampa.pampai.debug", K13Certs.debug)
    val pampai = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    for ((pkg, uid) in listOf("dev.pampa.pampai.debug" to debug, "dev.pampa.pampai" to debug, "dev.pampa.pampai" to null)) {
      val d = FluidImeLinkKeyboard.decide(context, field(tokens, pkg = pkg), uid, screenLocked = false)
      assertEquals(FluidImeLinkKeyboard.Reason.Untrusted, d.reason)
      assertNull(d.look)
      assertFalse(d.voiceSession || d.settingsSignal)
    }
    assertNotNull(FluidImeLinkKeyboard.decide(context, field(tokens), pampai, screenLocked = false).look)
  }

  @Test
  fun `incognito - niente aspetto e niente settings, la sessione unica resta`() {
    val uid = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    for (d in listOf(
      FluidImeLinkKeyboard.decide(context, field(tokens, noLearning = true), uid, screenLocked = false),
      FluidImeLinkKeyboard.decide(context, field(tokens), uid, manualIncognito = true, screenLocked = false),
    )) {
      assertTrue(d.incognito)
      assertNull(d.look)
      assertTrue(d.voiceSession)
      assertFalse(d.settingsSignal)
    }
    // L'interruttore «Lascia che le app Pampa cambino l'aspetto» spento: solo l'aspetto via.
    val off = FluidImeLinkKeyboard.decide(context, field(tokens), uid, appsMayStyle = false, screenLocked = false)
    assertNull(off.look)
    assertTrue(off.voiceSession && off.settingsSignal)
  }

  @Test
  fun `un campo che non chiede niente non costa niente`() {
    val d = FluidImeLinkKeyboard.decide(context, field("com.altra=1"), bindingUid = 12345, screenLocked = false)
    assertEquals(FluidImeLinkKeyboard.Reason.Linked, d.reason)
    assertNull(d.look)
    assertFalse(d.voiceSession)
    assertEquals(FluidKeyboardLook.Status.Absent, d.reading.status)
    // Un aspetto di una versione che non si conosce: la tastiera normale, ma la sessione unica vale.
    val uid = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    val v2 = FluidImeLinkKeyboard.decide(context, field("dev.pampa.keyboard.look=2;id:aria,dev.pampa.voice=1"), uid, screenLocked = false)
    assertNull(v2.look)
    assertTrue(v2.voiceSession)
    assertEquals("aspetto non valido", v2.reading.logLine())
  }
}
