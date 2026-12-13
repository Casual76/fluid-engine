package dev.antigravity.fluidengine.imelink

import android.app.Application
import android.app.KeyguardManager
import android.app.UiModeManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 · K-14 (fase 2) · Contratto «Tastiera su misura» v1.1 (P1…P7):
 * - versione 1.1 e copia di riferimento byte-per-byte;
 * - P1 (§ 3.3): Riduci movimento toglie solo le animazioni, contrasto elevato e meno trasparenza tolgono le trasparenze,
 *   i colori restano;
 * - P2 / P3 (§ 4.4): `dev.pampa.voice.canvas`, misure da `WindowInsets.ime` e fondo schermo, `false` per tastiera
 *   fluttuante / una mano / divisa / finestra non coprente, sicurezza `CN=Pampa`, zero testo utente nel canale,
 *   ✕ che rimette subito i tasti e timeout di 10 s di silenzio dell'app durante `listening`;
 * - P4 (§ 3.6): con tastiera coprente il fascio è della tastiera;
 * - P5 (§ 4.2): `state` direttamente da `listening` (o `processing`) a `done`;
 * - P6 (§ 4.3, § 4.4): TalkBack (annunci di stato solo dell'app, etichette «Fine: Aria sistema il testo»,
 *   «Annulla la dettatura», «inserire così com'è»);
 * - compatibilità binaria JVM con le firme v1.0.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it", shadows = [K13ShadowSigningPackageManager::class, K13ShadowImm::class])
class K13V11ContractTest {

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val imm get() = context.getSystemService(InputMethodManager::class.java)
  private val toKeyboard = mutableListOf<Pair<String, Bundle?>>()
  private var now = 10_000L
  private val view by lazy { View(context) }

  private val ariaLook = FluidKeyboardLook(
    id = "aria",
    mode = FluidKeyboardLook.Mode.Light,
    bed = FluidKeyboardLook.Bed.Clear,
    bar = FluidKeyboardLook.Bar.Clear,
    pearl = false,
    tools = false,
    top = 0,
    seam = FluidKeyboardLook.Seam.None,
    glowBy = FluidKeyboardLook.GlowBy.App,
    colors = FluidKeyboardLook.Palette(
      under = listOf(0xFFE4DFF4.toInt(), 0xFF9774F2.toInt()),
      key = 0xD9FFFFFF.toInt(),
      ink = 0xFF141925.toInt(),
      accent = 0xFF6A4DF5.toInt(),
      glow = FluidKeyboardLook.Glow.Aurora,
    ),
    darkColors = FluidKeyboardLook.Palette(
      under = listOf(0xFF16141F.toInt(), 0xFF5F449A.toInt()),
      key = 0xB82A2C38.toInt(),
      ink = 0xFFFFFFFF.toInt(),
      accent = 0xFF7E66FF.toInt(),
    ),
  )

  private val ariaTokens = FluidKeyboardLook.privateImeOptions(ariaLook, voice = true)

  private class RecordingListener : FluidVoiceLink.Listener {
    val calls = mutableListOf<String>()
    val canvases = mutableListOf<FluidVoiceCanvas>()
    override fun onListen() { calls += "listen" }
    override fun onStop() { calls += "stop" }
    override fun onCancel() { calls += "cancel" }
    override fun onSettingsChanged(revision: Long) { calls += "settings:$revision" }
    override fun onCanvasChanged(canvas: FluidVoiceCanvas) {
      calls += if (canvas.available) "canvas:true:${canvas.topPx}:${canvas.bottomPx}" else "canvas:false"
      canvases += canvas
    }
  }

  private val listener = RecordingListener()

  @Before
  fun setUp() {
    toKeyboard.clear()
    K13ShadowImm.restarts.clear()
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.install("com.altra.tastiera", K13Certs.debug)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    shadowOf(imm).setAppPrivateCommandListener { _, action, data -> toKeyboard += action to data }
  }

  private fun open(link: FluidImeLink, inputType: Int = InputType.TYPE_CLASS_TEXT): Pair<EditorInfo, InputConnection> {
    val info = EditorInfo().apply { this.inputType = inputType }
    val ic = link.onCreateInputConnection(info, BaseInputConnection(view, false), view)!!
    return info to ic
  }

  private fun field(options: String? = ariaTokens, pkg: String = "dev.pampa.pampai", noLearning: Boolean = false) =
    EditorInfo().apply {
      privateImeOptions = options
      inputType = InputType.TYPE_CLASS_TEXT
      packageName = pkg
      if (noLearning) imeOptions = imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }

  private fun stateBundle(value: String, session: Int, error: String? = null) = Bundle().apply {
    putString("value", value)
    putInt("session", session)
    if (error != null) putString("error", error)
  }

  private fun levelBundle(value: Float, session: Int) = Bundle().apply {
    putFloat("value", value)
    putInt("session", session)
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Versione 1.1 e copia di riferimento del contratto
  // ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `versione 1_1, costanti del canale e copia di riferimento identica byte per byte`() {
    assertEquals(1, FluidImeLinkContract.ContractVersion)
    assertEquals("1.1", FluidImeLinkContract.ModuleVersion)
    assertEquals("dev.pampa.voice.canvas", FluidVoiceLinkContract.Canvas)
    assertEquals("top", FluidVoiceLinkContract.ExtraTop)
    assertEquals("bottom", FluidVoiceLinkContract.ExtraBottom)
    assertEquals(10_000L, FluidVoiceLinkContract.ListeningSilenceTimeoutMillis)
    assertEquals(FluidVoiceCommand.Canvas, FluidVoiceLinkContract.commandOf("dev.pampa.voice.canvas"))

    val name = "skill/fluid-engine/references/contratti/k13-tastiera-su-misura-v1.1.md"
    val file = listOf(File("../$name"), File(name)).first { it.exists() }
    val bytes = file.readBytes()
    val header = "-->\n".toByteArray()
    val start = (0..bytes.size - header.size).first { i -> header.indices.all { bytes[i + it] == header[it] } } + header.size
    val text = bytes.copyOfRange(start, bytes.size)
    assertEquals(37_503, text.size)
    assertEquals(
      "f72d5c8b3d19b9cc5c8fce4d5847f1e30c9d81242608d5d2f11e9a3ae31da30d",
      MessageDigest.getInstance("SHA-256").digest(text).joinToString("") { "%02x".format(it) },
    )
  }

  // ---------------------------------------------------------------------------------------------------------------
  // P1 (§ 3.3): accessibilità (Riduci movimento vs contrasto elevato / meno trasparenza) + P4
  // ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `P1 - Riduci movimento toglie solo le animazioni, le trasparenze e i colori restano`() {
    val uid = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    val d = FluidImeLinkKeyboard.decide(
      context = context,
      editorInfo = field(),
      bindingUid = uid,
      screenLocked = false,
      reducedMotion = true,
      highContrast = false,
      reducedTransparency = false,
    )
    assertEquals(FluidImeLinkKeyboard.Reason.Linked, d.reason)
    assertEquals(ariaLook, d.look)
    assertFalse("Riduci movimento toglie le animazioni", d.lookAnimations)
    assertTrue("Riduci movimento lascia le trasparenze", d.allowTransparency)
    assertTrue("con trasparenze attive la zona dei tasti puo' essere dell'app", d.canvasAllowed)
    assertFalse("con canvas attivo il fascio resta dell'app", d.keyboardDrawsGlow)
    assertNull("con trasparenze attive non serve fondo coprente", d.opaqueBedColor(darkTheme = false))
    assertEquals(FluidVoiceCanvas.available(120, 48), d.canvasFor(120, 48))
  }

  @Test
  fun `P1 e P4 - contrasto elevato e meno trasparenza tolgono le trasparenze ma tengono i colori, e il fascio e' della tastiera`() {
    val uid = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    for ((highContrast, reducedTransparency) in listOf(true to false, false to true, true to true)) {
      val d = FluidImeLinkKeyboard.decide(
        context = context,
        editorInfo = field(),
        bindingUid = uid,
        screenLocked = false,
        reducedMotion = false,
        highContrast = highContrast,
        reducedTransparency = reducedTransparency,
      )
      assertEquals(ariaLook, d.look)
      assertTrue("senza Riduci movimento le animazioni restano", d.lookAnimations)
      assertFalse("le trasparenze vanno tolte", d.allowTransparency)
      assertFalse("con tastiera coprente canvas e' false", d.canvasAllowed)
      assertTrue("P4: con tastiera coprente il fascio e' della tastiera", d.keyboardDrawsGlow)
      assertEquals(0xFFE4DFF4.toInt(), d.opaqueBedColor(darkTheme = false))
      assertEquals(0xFF16141F.toInt(), d.opaqueBedColor(darkTheme = true))
      assertEquals(FluidVoiceCanvas.Unavailable, d.canvasFor(120, 48))
    }

    // Senza `under`, il fondo coprente prende il primo colore di `bedColors`, reso opaco (§ 3.3).
    val glassLook = FluidKeyboardLook(
      id = "vetro",
      bed = FluidKeyboardLook.Bed.Glass,
      glowBy = FluidKeyboardLook.GlowBy.App,
      colors = FluidKeyboardLook.Palette(bedColors = listOf(0x40F4F1FA)),
    )
    val glassDecision = FluidImeLinkKeyboard.decide(
      context = context,
      editorInfo = field(FluidKeyboardLook.privateImeOptions(glassLook, voice = true)),
      bindingUid = uid,
      screenLocked = false,
      highContrast = true,
    )
    assertEquals(0xFFF4F1FA.toInt(), glassDecision.opaqueBedColor(darkTheme = false))
  }

  @Test
  fun `P1 - lettori di sistema per movimento ridotto, contrasto e meno trasparenza`() {
    Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    assertTrue(FluidImeLinkKeyboard.isReducedMotion(context))
    Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    assertFalse(FluidImeLinkKeyboard.isReducedMotion(context))

    Settings.Global.putInt(context.contentResolver, "disable_window_blurs", 1)
    assertTrue(FluidImeLinkKeyboard.isReducedTransparency(context))
    Settings.Global.putInt(context.contentResolver, "disable_window_blurs", 0)
    assertFalse(FluidImeLinkKeyboard.isReducedTransparency(context))

    if (Build.VERSION.SDK_INT >= 34) {
      val uiMode = context.getSystemService(UiModeManager::class.java)
      shadowOf(uiMode).setContrast(1f)
      assertTrue(FluidImeLinkKeyboard.isHighContrast(context))
      shadowOf(uiMode).setContrast(0f)
      assertFalse(FluidImeLinkKeyboard.isHighContrast(context))
    }
  }

  // ---------------------------------------------------------------------------------------------------------------
  // P2 / P3 (§ 4.4): canvas false per layout non pieni, incognito, interruttore, finestra non coprente, misure
  // ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `P2 P3 - canvas e' false per tastiera fluttuante, a una mano, divisa, incognito, interruttore spento o bed opaco`() {
    val uid = K13Packages.install("dev.pampa.pampai", K13Certs.pampa)
    for (mode in listOf(
      FluidImeLinkKeyboard.LayoutMode.Floating,
      FluidImeLinkKeyboard.LayoutMode.OneHanded,
      FluidImeLinkKeyboard.LayoutMode.Split,
    )) {
      val d = FluidImeLinkKeyboard.decide(
        context = context,
        editorInfo = field(),
        bindingUid = uid,
        screenLocked = false,
        layoutMode = mode,
      )
      assertFalse("layout $mode: canvasAllowed deve essere false", d.canvasAllowed)
      assertTrue("layout $mode: il fascio e' della tastiera (P4)", d.keyboardDrawsGlow)
      assertEquals(FluidVoiceCanvas.Unavailable, d.canvasFor(120, 48))
    }

    // Incognito (manuale o dal campo) e interruttore spento.
    val manualIncognito = FluidImeLinkKeyboard.decide(context, field(), uid, manualIncognito = true, screenLocked = false)
    val fieldIncognito = FluidImeLinkKeyboard.decide(context, field(noLearning = true), uid, screenLocked = false)
    val stylingOff = FluidImeLinkKeyboard.decide(context, field(), uid, appsMayStyle = false, screenLocked = false)
    for (d in listOf(manualIncognito, fieldIncognito, stylingOff)) {
      assertFalse(d.canvasAllowed)
      assertTrue(d.keyboardDrawsGlow)
      assertEquals(FluidVoiceCanvas.Unavailable, d.canvasFor(120, 48))
    }

    // Fondo opaco (`solid`) o `glowBy:keyboard`: canvas false, fascio della tastiera.
    val solidLook = FluidKeyboardLook(id = "solido", bed = FluidKeyboardLook.Bed.Solid)
    val kbGlowLook = ariaLook.copy(glowBy = FluidKeyboardLook.GlowBy.Keyboard)
    for (look in listOf(solidLook, kbGlowLook)) {
      val d = FluidImeLinkKeyboard.decide(context, field(FluidKeyboardLook.privateImeOptions(look, voice = true)), uid, screenLocked = false)
      assertFalse(d.canvasAllowed)
      assertTrue(d.keyboardDrawsGlow)
    }
  }

  @Test
  fun `P3 - misure di canvas da WindowInsets_ime, tetto della luce P7 e finestra non coprente`() {
    val canvas = FluidVoiceCanvas.available(topPx = 144, bottomPx = 48)
    // Schermo 1080 x 2400, IME alta 800 px -> keyboardTop = 1600, zona = [1744, 2352].
    val screenZone = canvas.zoneInScreen(screenHeightPx = 2400, imeBottomPx = 800)!!
    assertEquals(1744, screenZone.topPx)
    assertEquals(2352, screenZone.bottomPx)
    assertEquals(608, screenZone.heightPx)
    assertEquals(1744, canvas.glowCeilingInScreen(screenHeightPx = 2400, imeBottomPx = 800))

    // Mentre la tastiera sale (imeBottom = 400 -> keyboardTop = 2000): la zona segue l'inset animato.
    val rising = canvas.zoneInScreen(screenHeightPx = 2400, imeBottomPx = 400)!!
    assertEquals(2144, rising.topPx)
    assertEquals(2352, rising.bottomPx)

    // Finestra edge-to-edge a schermo intero: copre la zona -> true.
    assertTrue(canvas.isCoveredBy(0, 0, 1080, 2400, 1080, 2400, 800))
    assertEquals(canvas, canvas.effectiveForWindow(0, 0, 1080, 2400, 1080, 2400, 800))
    assertEquals(FluidVoiceCanvas.Zone(1744, 2352), canvas.zoneInWindow(0, 0, 1080, 2400, 1080, 2400, 800))

    // Pop-up a tutta larghezza ancorato in basso (es. Aria da y = 900 a 2400): copre la zona -> true, coordinate nella finestra.
    assertTrue(canvas.isCoveredBy(0, 900, 1080, 2400, 1080, 2400, 800))
    assertEquals(FluidVoiceCanvas.Zone(844, 1452), canvas.zoneInWindow(0, 900, 1080, 2400, 1080, 2400, 800))

    // Multi-finestra (metà superiore 0..1200): NON copre -> false (Unavailable).
    assertFalse(canvas.isCoveredBy(0, 0, 1080, 1200, 1080, 2400, 800))
    assertEquals(FluidVoiceCanvas.Unavailable, canvas.effectiveForWindow(0, 0, 1080, 1200, 1080, 2400, 800))

    // Finestra libera (più stretta dello schermo 100..980): NON copre -> false.
    assertFalse(canvas.isCoveredBy(100, 0, 980, 2400, 1080, 2400, 800))
    assertEquals(FluidVoiceCanvas.Unavailable, canvas.effectiveForWindow(100, 0, 980, 2400, 1080, 2400, 800))

    // Pop-up non edge-to-edge fermo sopra la tastiera (0..1600): NON copre -> false.
    assertFalse(canvas.isCoveredBy(0, 400, 1080, 1600, 1080, 2400, 800))
    assertEquals(FluidVoiceCanvas.Unavailable, canvas.effectiveForWindow(0, 400, 1080, 1600, 1080, 2400, 800))

    // IME chiusa (imeBottom = 0): nessuna zona.
    assertNull(canvas.zoneInScreen(screenHeightPx = 2400, imeBottomPx = 0))
    assertEquals(FluidVoiceCanvas.Unavailable, canvas.effectiveForWindow(0, 0, 1080, 2400, 1080, 2400, 0))
  }

  @Test
  fun `P3 e sicurezza - canvasData non porta testo utente e readCanvas chiude in sicurezza su dati ostili`() {
    val on = FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(120, 36))
    assertEquals(setOf("value", "top", "bottom"), on.keySet())
    assertTrue(on.getBoolean("value"))
    assertEquals(120, on.getInt("top"))
    assertEquals(36, on.getInt("bottom"))
    assertEquals(FluidVoiceCanvas.available(120, 36), FluidVoiceLinkContract.readCanvas(on))

    val off = FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.Unavailable)
    assertEquals(setOf("value"), off.keySet())
    assertFalse(off.getBoolean("value"))
    assertEquals(FluidVoiceCanvas.Unavailable, FluidVoiceLinkContract.readCanvas(off))

    // Dati mancanti, negativi o del tipo sbagliato -> sempre Unavailable.
    assertEquals(FluidVoiceCanvas.Unavailable, FluidVoiceLinkContract.readCanvas(null))
    assertEquals(FluidVoiceCanvas.Unavailable, FluidVoiceLinkContract.readCanvas(Bundle().apply { putBoolean("value", true) }))
    assertEquals(
      FluidVoiceCanvas.Unavailable,
      FluidVoiceLinkContract.readCanvas(Bundle().apply { putBoolean("value", true); putInt("top", -1); putInt("bottom", 10) }),
    )
    assertEquals(
      FluidVoiceCanvas.Unavailable,
      FluidVoiceLinkContract.readCanvas(Bundle().apply { putBoolean("value", true); putString("top", "testo"); putInt("bottom", 10) }),
    )
  }

  @Test
  fun `P3 e sicurezza CN=Pampa - solo una tastiera Pampa affidabile puo' impostare canvas, mai in incognito o su connessione vecchia`() {
    val voice = FluidVoiceLink(context, listener) { now }
    val link = FluidImeLink(context, ariaLook, voice)
    val (_, ic) = open(link)

    // Senza segnale (tastiera vecchia 1.0): Unavailable.
    assertEquals(FluidVoiceCanvas.Unavailable, voice.canvas)
    assertFalse(voice.appDrawsKeyboardGlow)

    // Tastiera Pampa affidabile manda canvas true -> aggiornato.
    assertTrue(ic.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(128, 32))))
    assertEquals(FluidVoiceCanvas.available(128, 32), voice.canvas)
    assertTrue(voice.appDrawsKeyboardGlow)
    assertEquals(listOf("canvas:true:128:32"), listener.calls)

    // Tastiera estranea non puo' cambiare canvas.
    K13Packages.setActiveIme(context, "com.altra.tastiera")
    ic.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(10, 10)))
    assertEquals(FluidVoiceCanvas.available(128, 32), voice.canvas)

    // .debug firmata con chiave debug nemmeno.
    K13Packages.install("dev.pampa.keyboard.debug", K13Certs.debug)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard.debug")
    ic.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(10, 10)))
    assertEquals(FluidVoiceCanvas.available(128, 32), voice.canvas)

    // Schermo bloccato: ignorato.
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
    ic.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.Unavailable))
    assertEquals(FluidVoiceCanvas.available(128, 32), voice.canvas)
    shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)

    // Incognito acceso da Query -> forza canvas = Unavailable anche senza comando canvas esplicito.
    ic.performPrivateCommand(FluidVoiceLinkContract.Query, Bundle().apply { putBoolean("incognito", true) })
    assertEquals(FluidVoiceCanvas.Unavailable, voice.canvas)
    assertFalse(voice.appDrawsKeyboardGlow)
    // Anche se in incognito arrivasse canvas true, resta Unavailable (§ 6.1).
    ic.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(128, 32)))
    assertEquals(FluidVoiceCanvas.Unavailable, voice.canvas)

    // Nuova connessione nata con tastiera estranea resta muta anche se poi si passa a Fluid Keyboard.
    K13Packages.setActiveIme(context, "com.altra.tastiera")
    val (_, foreignIc) = open(link)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
    foreignIc.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(100, 20)))
    assertEquals(FluidVoiceCanvas.Unavailable, voice.canvas)

    // Nuova connessione buona (fuori incognito: query poi canvas come da § 4.4), poi connessione vecchia non puo' piu' cambiare canvas.
    val (_, freshIc) = open(link)
    freshIc.performPrivateCommand(FluidVoiceLinkContract.Query, null)
    freshIc.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(96, 16)))
    assertEquals(FluidVoiceCanvas.available(96, 16), voice.canvas)
    ic.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.Unavailable))
    assertEquals(FluidVoiceCanvas.available(96, 16), voice.canvas)
  }

  // ---------------------------------------------------------------------------------------------------------------
  // P2 / § 4.4: ✕ rimette subito i tasti e timeout 10 s di silenzio dell'app in listening
  // ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `P2 - la X rimette subito i tasti lato tastiera senza aspettare l'app, in listening e in processing`() {
    val ic = K13RecordingConnection()
    val session = FluidVoiceKeyboardSession { now }
    val c = FluidVoiceCanvas.available(120, 40)
    assertTrue(session.start(ic, incognito = false, canvas = c))
    assertEquals(listOf(FluidVoiceLinkContract.Query, FluidVoiceLinkContract.Canvas), ic.sent.map { it.first })
    assertEquals(c, session.canvas)

    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 1))
    session.onAppPrivateCommand(FluidVoiceLinkContract.Level, levelBundle(0.7f, 1))
    assertTrue(session.appOwnsKeyZone)
    assertFalse(session.keyboardDrawsGlow)
    assertTrue(session.suggestionsPaused)

    // L'utente tocca ✕ mentre l'app è bloccata: i tasti tornano SUBITO lato tastiera, poi parte cancel.
    assertTrue(session.cancel(ic))
    assertEquals(FluidVoiceState.Idle, session.state)
    assertFalse(session.appOwnsKeyZone)
    assertFalse(session.suggestionsPaused)
    assertEquals(0f, session.level, 0f)
    assertNull(session.nextDeadline())
    assertEquals(FluidVoiceLinkContract.Cancel, ic.sent.last().first)

    // Lo stesso durante processing (anche se la connessione fosse già caduta/null).
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 2))
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("processing", 2))
    assertTrue(session.appOwnsKeyZone)
    assertFalse(session.cancel(null)) // connessione morta, ma i tasti tornano subito lo stesso!
    assertEquals(FluidVoiceState.Idle, session.state)
    assertFalse(session.appOwnsKeyZone)
    assertFalse(session.suggestionsPaused)
  }

  @Test
  fun `P2 - ritorno automatico ai tasti dopo 10 s di silenzio dell'app in listening, mai in processing`() {
    val ic = K13RecordingConnection()
    val session = FluidVoiceKeyboardSession { now }
    session.start(ic, incognito = false, canvas = FluidVoiceCanvas.available(120, 40))
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 1))
    assertTrue(session.appOwnsKeyZone)

    // Dopo 500 ms il fascio scende a riposo, ma lo stato resta listening.
    now += 500
    assertTrue(session.tick())
    assertEquals(FluidVoiceState.Listening, session.state)
    assertFalse(session.appNotResponding)
    assertEquals(now + 9_500, session.nextDeadline())

    // A 9 999 ms dall'inizio ancora listening.
    now += 9_499
    assertFalse(session.tick())
    assertEquals(FluidVoiceState.Listening, session.state)
    assertFalse(session.appNotResponding)

    // A 10 000 ms esatti senza né state né level: torna ai tasti con «L'app non risponde».
    now += 1
    assertTrue(session.tick())
    assertEquals(FluidVoiceState.Idle, session.state)
    assertTrue(session.appNotResponding)
    assertFalse(session.appOwnsKeyZone)
    assertFalse(session.suggestionsPaused)
    assertNull(session.nextDeadline())

    // Un level o uno state durante listening azzera il conto dei 10 s.
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 2))
    assertFalse(session.appNotResponding)
    now += 6_000
    session.onAppPrivateCommand(FluidVoiceLinkContract.Level, levelBundle(0.3f, 2))
    now += 6_000 // 12 s dall'inizio, ma solo 6 s dall'ultimo level -> ancora vivo!
    session.tick()
    assertEquals(FluidVoiceState.Listening, session.state)
    assertFalse(session.appNotResponding)
    now += 4_000 // 10 s dall'ultimo level -> ora scade!
    assertTrue(session.tick())
    assertEquals(FluidVoiceState.Idle, session.state)
    assertTrue(session.appNotResponding)

    // Anche uno state("listening") senza level azzera i 10 s.
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 3))
    now += 6_000
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 3))
    now += 6_000
    session.tick()
    assertEquals(FluidVoiceState.Listening, session.state)
    now += 4_000
    assertTrue(session.tick())
    assertTrue(session.appNotResponding)

    // In processing il timeout dei 10 s NON scatta mai (Aria puo' elaborare oltre 10 s; la X resta disponibile).
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 4))
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("processing", 4))
    assertNull(session.nextDeadline())
    now += 60_000
    assertFalse(session.tick())
    assertEquals(FluidVoiceState.Processing, session.state)
    assertFalse(session.appNotResponding)
  }

  @Test
  fun `P2 - state stale in volo della stessa sessione dopo X o timeout 10 s non rinasconde i tasti`() {
    val ic = K13RecordingConnection()
    val session = FluidVoiceKeyboardSession { now }
    val c = FluidVoiceCanvas.available(120, 40)
    session.start(ic, incognito = false, canvas = c)

    // 1. Dopo ✕ (cancel) su sessione 3, uno state("processing"|"listening", 3) già in volo su Binder va ignorato.
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 3))
    assertTrue(session.appOwnsKeyZone)
    assertTrue(session.cancel(ic))
    assertEquals(FluidVoiceState.Idle, session.state)
    assertFalse(session.appOwnsKeyZone)

    assertEquals(
      FluidVoiceKeyboardSession.Outcome.Ignored,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("processing", 3)),
    )
    assertEquals(FluidVoiceState.Idle, session.state)
    assertFalse("processing stale dopo X non deve rinascondere i tasti", session.appOwnsKeyZone)
    assertFalse(session.suggestionsPaused)

    assertEquals(
      FluidVoiceKeyboardSession.Outcome.Ignored,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 3)),
    )
    assertEquals(FluidVoiceState.Idle, session.state)
    assertFalse("listening stale dopo X non deve rinascondere i tasti", session.appOwnsKeyZone)
    assertNull(session.nextDeadline())

    // Gli stati di chiusura (idle/done/error) della stessa sessione restano accettati ma non riaprono la zona tasti.
    assertEquals(
      FluidVoiceKeyboardSession.Outcome.Updated,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("idle", 3)),
    )
    assertFalse(session.appOwnsKeyZone)
    assertEquals(
      FluidVoiceKeyboardSession.Outcome.Ignored,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("processing", 3)),
    )

    // Una nuova sessione (4) o un nuovo tocco esplicito su microfono (listen) riparte normalmente.
    assertEquals(
      FluidVoiceKeyboardSession.Outcome.StartedListening,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 4)),
    )
    assertTrue(session.appOwnsKeyZone)
    assertTrue(session.cancel(ic))
    assertFalse(session.appOwnsKeyZone)
    assertTrue(session.listen(ic))
    assertEquals(
      FluidVoiceKeyboardSession.Outcome.StartedListening,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 4)),
    )
    assertTrue(session.appOwnsKeyZone)

    // 2. Lo stesso dopo il timeout di 10 s in listening: state("listening"|"processing") stale della stessa sessione ignorati.
    session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 5))
    assertTrue(session.appOwnsKeyZone)
    now += 10_000
    assertTrue(session.tick())
    assertEquals(FluidVoiceState.Idle, session.state)
    assertTrue(session.appNotResponding)
    assertFalse(session.appOwnsKeyZone)

    assertEquals(
      FluidVoiceKeyboardSession.Outcome.Ignored,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 5)),
    )
    assertEquals(
      FluidVoiceKeyboardSession.Outcome.Ignored,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("processing", 5)),
    )
    assertEquals(FluidVoiceState.Idle, session.state)
    assertTrue(session.appNotResponding)
    assertFalse("state stale dopo timeout 10 s non deve rinascondere i tasti", session.appOwnsKeyZone)
    assertFalse(session.suggestionsPaused)

    // Una sessione successiva (6) viene accettata e pulisce appNotResponding.
    assertEquals(
      FluidVoiceKeyboardSession.Outcome.StartedListening,
      session.onAppPrivateCommand(FluidVoiceLinkContract.State, stateBundle("listening", 6)),
    )
    assertFalse(session.appNotResponding)
    assertTrue(session.appOwnsKeyZone)
  }

  // ---------------------------------------------------------------------------------------------------------------
  // P4 & P5: passaggio diretto listening -> done (senza processing) + cambio dinamico canvas
  // ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `P5 e P4 - passaggio diretto da listening a done senza processing e cambio canvas a campo aperto`() {
    val app = FluidVoiceLink(context, listener) { now }
    val (_, appIc) = open(FluidImeLink(context, ariaLook, app))
    val keyboard = FluidVoiceKeyboardSession { now }
    val deliver = {
      while (toKeyboard.isNotEmpty()) {
        val (action, data) = toKeyboard.removeAt(0)
        keyboard.onAppPrivateCommand(action, data)
      }
    }

    keyboard.start(appIc, incognito = false, canvas = FluidVoiceCanvas.available(120, 40))
    deliver()
    assertEquals(FluidVoiceCanvas.available(120, 40), app.canvas)
    assertTrue(app.appDrawsKeyboardGlow)

    app.setState(FluidVoiceState.Listening)
    deliver()
    assertTrue(keyboard.appOwnsKeyZone)
    assertFalse(keyboard.keyboardDrawsGlow)

    // Cambio di stato a campo aperto (es. l'utente accende meno trasparenza): tastiera manda canvas = false -> fascio suo.
    keyboard.sendCanvas(appIc, FluidVoiceCanvas.Unavailable)
    assertEquals(FluidVoiceCanvas.Unavailable, app.canvas)
    assertFalse(app.appDrawsKeyboardGlow)
    assertFalse(keyboard.appOwnsKeyZone)
    assertTrue(keyboard.keyboardDrawsGlow)

    // L'utente tocca le parole: l'app passa da listening direttamente a done, senza processing (P5).
    val sessionBefore = app.session
    app.setState(FluidVoiceState.Done)
    deliver()
    assertEquals(FluidVoiceState.Done, keyboard.state)
    assertEquals(sessionBefore, keyboard.session)
    assertFalse(keyboard.suggestionsPaused)
    assertFalse(keyboard.appOwnsKeyZone)
    assertFalse(keyboard.keyboardDrawsGlow)
    assertNull(keyboard.nextDeadline())
    assertFalse(app.sendLevel(0.5f))
  }

  // ---------------------------------------------------------------------------------------------------------------
  // P6 (§ 4.3, § 4.4): TalkBack / accessibilità
  // ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `P6 - TalkBack etichette del contratto e annunci di stato solo dall'app`() {
    val ic = K13RecordingConnection()
    val session = FluidVoiceKeyboardSession { now }
    assertFalse(session.appAnnouncesState)
    session.start(ic, incognito = false)
    assertTrue("in sessione unica gli stati li annuncia solo l'app", session.appAnnouncesState)
    session.end()
    assertFalse(session.appAnnouncesState)

    assertEquals("Fine: Aria sistema il testo", FluidVoiceLinkContract.doneButtonDescription(context))
    assertEquals("Annulla la dettatura", FluidVoiceLinkContract.cancelButtonDescription(context))
    assertEquals("inserire così com'è", FluidVoiceLinkContract.liveTextCommitAction(context))

    // Anche le risorse inglesi di fallback ci sono.
    val enXml = listOf(
      File("src/main/res/values/fluid_voice_accessibility.xml"),
      File("engine-ime-link/src/main/res/values/fluid_voice_accessibility.xml"),
    ).first { it.exists() }.readText()
    assertTrue(enXml.contains("fluid_ime_link_done_aria"))
    assertTrue(enXml.contains("fluid_ime_link_cancel_dictation"))
    assertTrue(enXml.contains("fluid_ime_link_commit_live_text"))
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Compatibilità binaria JVM delle firme v1.0
  // ---------------------------------------------------------------------------------------------------------------

  @Test
  fun `compatibilita' binaria JVM - le firme v1_0 restano nel bytecode`() {
    // FluidImeLinkKeyboard.decide (6 argomenti v1.0) e decide(InputMethodService, boolean, boolean) (3 argomenti v1.0).
    FluidImeLinkKeyboard::class.java.getDeclaredMethod(
      "decide",
      android.content.Context::class.java,
      EditorInfo::class.java,
      Integer::class.java,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType,
    )
    FluidImeLinkKeyboard::class.java.getDeclaredMethod(
      "decide",
      android.inputmethodservice.InputMethodService::class.java,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType,
    )
    // Decision costruttore a 6 argomenti v1.0.
    FluidImeLinkKeyboard.Decision::class.java.getDeclaredConstructor(
      FluidKeyboardLook::class.java,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType,
      FluidImeLinkKeyboard.Reason::class.java,
      FluidKeyboardLook.Reading::class.java,
    )
    // FluidVoiceKeyboardSession.start (2 argomenti v1.0).
    FluidVoiceKeyboardSession::class.java.getMethod(
      "start",
      InputConnection::class.java,
      Boolean::class.javaPrimitiveType,
    )
    // FluidVoiceLinkContract.commandData (3 argomenti v1.0).
    FluidVoiceLinkContract::class.java.getMethod(
      "commandData",
      FluidVoiceCommand::class.java,
      Boolean::class.javaPrimitiveType,
      java.lang.Long::class.java,
    )
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [K13ShadowSigningPackageManager::class, K13ShadowImm::class])
class K13V11ComposeCanvasTest {
  @get:Rule
  val rule = createComposeRule()

  private val context: Application = ApplicationProvider.getApplicationContext()

  @Before
  fun setUp() {
    K13Packages.install("dev.pampa.keyboard", K13Certs.pampa)
    K13Packages.setActiveIme(context, "dev.pampa.keyboard")
  }

  @Test
  fun `rememberFluidVoiceLink inoltra onCanvasChanged da un BasicTextField vero`() {
    val received = mutableListOf<FluidVoiceCanvas>()
    lateinit var composeView: View
    lateinit var voice: FluidVoiceLink
    rule.setContent {
      composeView = LocalView.current
      voice = rememberFluidVoiceLink(
        object : FluidVoiceLink.Listener {
          override fun onListen() {}
          override fun onStop() {}
          override fun onCancel() {}
          override fun onCanvasChanged(canvas: FluidVoiceCanvas) {
            received += canvas
          }
        },
      )
      val link = rememberFluidImeLink(voice = voice)
      FluidImeLinkHost(link) {
        BasicTextField(state = rememberTextFieldState(), modifier = Modifier.testTag("campo"), keyboardOptions = link.keyboardOptions())
      }
    }
    rule.onNodeWithTag("campo").performClick()
    rule.waitForIdle()
    val ic = composeView.onCreateInputConnection(EditorInfo())
    assertNotNull(ic)
    ic!!.performPrivateCommand(FluidVoiceLinkContract.Canvas, FluidVoiceLinkContract.canvasData(FluidVoiceCanvas.available(140, 44)))
    assertEquals(listOf(FluidVoiceCanvas.available(140, 44)), received)
    assertEquals(FluidVoiceCanvas.available(140, 44), voice.canvas)
  }
}
