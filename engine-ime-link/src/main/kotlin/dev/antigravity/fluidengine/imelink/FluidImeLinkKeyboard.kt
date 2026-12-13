package dev.antigravity.fluidengine.imelink

import android.app.KeyguardManager
import android.app.UiModeManager
import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.EditorInfo

/**
 * R38 · K-13 / K-14 · **Lato tastiera**: cosa vale nel campo che si apre (§ 3.3, § 3.6, § 4.4, § 6.1 e § 6.2 del
 * contratto v1.1). La tastiera lo chiede in `onStartInput` (e quando cambiano accessibilità, incognito, interruttore
 * o disposizione della tastiera) e tiene il risultato in memoria solo finché il campo è aperto (§ 6.4).
 *
 * Le regole, in quest'ordine:
 * 1. **campi password e speciali** (PIN, numeri, telefono, data, email, URL) e **schermo bloccato**: spento tutto;
 * 2. **la firma dell'app**: l'uid della binding deve possedere `EditorInfo.packageName`, e quel pacchetto deve avere
 *    la firma Pampa ([FluidImeLinkTrust.isTrustedClient]). Altrimenti i gettoni si ignorano e la tastiera resta normale;
 * 3. **l'incognito** (a mano, o `IME_FLAG_NO_PERSONALIZED_LEARNING` sul campo): niente aspetto e niente `settings`;
 *    **la sessione unica resta**, i comandi portano `incognito: true` e `canvas` è falso (tastiera coprente);
 * 4. **l'interruttore** «Lascia che le app Pampa cambino l'aspetto della tastiera» spento: niente aspetto e `canvas` falso;
 * 5. **l'accessibilità vince** (P1, § 3.3): i colori dell'aspetto restano sempre;
 *    - «Riduci movimento» toglie **solo** le animazioni (`lookAnimations = false`), le trasparenze restano;
 *    - contrasto elevato e «meno trasparenza» tolgono anche le trasparenze (`allowTransparency = false`, fondo
 *      coprente dal primo colore di `under` o `bedColors` via [Decision.opaqueBedColor]);
 * 6. **zona dei tasti dell'app (`canvas`, P2/P3) e fascio (P4)**: `canvas` vale solo in sessione unica, con aspetto
 *    traslucido (`clear`/`glass`) e `glowBy:app`, trasparenze attive e disposizione piena ([LayoutMode.Full]). In tutti
 *    gli altri casi (tastiera coprente, fluttuante, a una mano, divisa) `canvas` è falso e il fascio è della tastiera.
 */
object FluidImeLinkKeyboard {

  /** Perché il contratto vale o non vale nel campo. */
  enum class Reason {
    /** Il contratto vale (anche se il campo non chiede niente). */
    Linked,

    /** Campo password, speciale o senza tipo. */
    FieldOff,

    /** Schermo bloccato. */
    Locked,

    /** L'app collegata non è firmata Pampa, o l'uid non è il suo. */
    Untrusted,
  }

  /**
   * La disposizione della tastiera sullo schermo (§ 4.4, 1.1). Solo con [Full] la zona dei tasti è larga quanto lo
   * schermo e può diventare dell'app (`canvas: true`); con [Floating], [OneHanded] e [Split] `canvas` è sempre `false`.
   */
  enum class LayoutMode {
    /** Tastiera ancorata a tutta larghezza. */
    Full,

    /** Tastiera fluttuante: `canvas` sempre `false`. */
    Floating,

    /** Tastiera a una mano: `canvas` sempre `false`. */
    OneHanded,

    /** Tastiera divisa (es. su tablet): `canvas` sempre `false`. */
    Split,
  }

  /**
   * Cosa la tastiera fa nel campo.
   *
   * @property look l'aspetto da applicare; null per la tastiera normale.
   * @property voiceSession la sessione unica: il microfono è dell'app, il tasto della tastiera la comanda
   *   ([FluidVoiceKeyboardSession]).
   * @property settingsSignal la tastiera può mandare `dev.pampa.voice.settings` (all'inizio e a ogni cambio).
   * @property incognito i comandi portano `incognito: true`.
   * @property reading cosa c'era scritto nel campo, per i registri di prova ([FluidKeyboardLook.Reading.logLine]).
   * @property lookAnimations animazioni dell'aspetto attive (P1, § 3.3: falso con «Riduci movimento»).
   * @property allowTransparency trasparenze dell'aspetto attive (P1, § 3.3: falso con contrasto elevato o «meno
   *   trasparenza»; resta vero con solo «Riduci movimento»).
   * @property canvasAllowed in dettatura la zona dei tasti può diventare dell'app (`dev.pampa.voice.canvas` `true`,
   *   § 4.4). Usa [canvasFor] per costruire il segnale con le misure della finestra.
   * @property keyboardDrawsGlow in dettatura il fascio (`FluidDictationGlow`) lo disegna la tastiera (P4, § 3.6:
   *   sempre vero quando la tastiera è coprente o `canvas` è falso).
   */
  data class Decision(
    val look: FluidKeyboardLook?,
    val voiceSession: Boolean,
    val settingsSignal: Boolean,
    val incognito: Boolean,
    val reason: Reason,
    val reading: FluidKeyboardLook.Reading,
    val lookAnimations: Boolean = true,
    val allowTransparency: Boolean = true,
    val canvasAllowed: Boolean = false,
    val keyboardDrawsGlow: Boolean = true,
  ) {
    @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
    constructor(
      look: FluidKeyboardLook?,
      voiceSession: Boolean,
      settingsSignal: Boolean,
      incognito: Boolean,
      reason: Reason,
      reading: FluidKeyboardLook.Reading,
    ) : this(
      look = look,
      voiceSession = voiceSession,
      settingsSignal = settingsSignal,
      incognito = incognito,
      reason = reason,
      reading = reading,
      lookAnimations = true,
      allowTransparency = true,
      canvasAllowed = false,
      keyboardDrawsGlow = true,
    )

    @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
    fun copy(
      look: FluidKeyboardLook? = this.look,
      voiceSession: Boolean = this.voiceSession,
      settingsSignal: Boolean = this.settingsSignal,
      incognito: Boolean = this.incognito,
      reason: Reason = this.reason,
      reading: FluidKeyboardLook.Reading = this.reading,
    ): Decision = Decision(
      look = look,
      voiceSession = voiceSession,
      settingsSignal = settingsSignal,
      incognito = incognito,
      reason = reason,
      reading = reading,
      lookAnimations = lookAnimations,
      allowTransparency = allowTransparency,
      canvasAllowed = canvasAllowed,
      keyboardDrawsGlow = keyboardDrawsGlow,
    )

    /**
     * P1 (§ 3.3): quando le trasparenze sono tolte ([allowTransparency] falso) e c'è un aspetto, il colore coprente
     * per il fondo della tastiera: il primo colore di `under` (o di `bedColors`), reso pienamente opaco (`FFxxxxxx`),
     * così i colori dell'aspetto restano e i tasti si compongono sopra. `null` se le trasparenze restano o non c'è
     * aspetto (o né `under` né `bedColors`).
     */
    fun opaqueBedColor(darkTheme: Boolean): Int? {
      if (allowTransparency) return null
      val l = look ?: return null
      val primary = if (darkTheme) l.darkColors else l.colors
      val raw = primary.under.firstOrNull()
        ?: primary.bedColors.firstOrNull()
        ?: if (darkTheme && l.darkColors.isEmpty && l.mode == FluidKeyboardLook.Mode.Dark) {
          l.colors.under.firstOrNull() ?: l.colors.bedColors.firstOrNull()
        } else {
          null
        }
      return raw?.let { it or 0xFF000000.toInt() }
    }

    /**
     * P3 (§ 4.4): il segnale `dev.pampa.voice.canvas` da mandare all'app date le misure della zona dei tasti ([topPx]
     * dal bordo alto della tastiera in `WindowInsets.ime`, [bottomPx] dal bordo basso dello schermo). Restituisce
     * [FluidVoiceCanvas.Unavailable] se [canvasAllowed] è falso.
     */
    fun canvasFor(topPx: Int, bottomPx: Int): FluidVoiceCanvas =
      if (canvasAllowed) FluidVoiceCanvas.available(topPx, bottomPx) else FluidVoiceCanvas.Unavailable
  }

  /**
   * La decisione per [editorInfo]. [bindingUid] è `getCurrentInputBinding().uid`; [manualIncognito] l'incognito acceso
   * a mano; [appsMayStyle] l'interruttore delle impostazioni (acceso di serie); [screenLocked] di serie da
   * `KeyguardManager.isKeyguardLocked`; [reducedMotion], [highContrast] e [reducedTransparency] di serie dalle
   * impostazioni del sistema; [layoutMode] la disposizione della tastiera sullo schermo.
   */
  fun decide(
    context: Context,
    editorInfo: EditorInfo?,
    bindingUid: Int?,
    manualIncognito: Boolean = false,
    appsMayStyle: Boolean = true,
    screenLocked: Boolean = isScreenLocked(context),
    reducedMotion: Boolean = isReducedMotion(context),
    highContrast: Boolean = isHighContrast(context),
    reducedTransparency: Boolean = isReducedTransparency(context),
    layoutMode: LayoutMode = LayoutMode.Full,
  ): Decision {
    val reading = FluidKeyboardLook.read(editorInfo?.privateImeOptions)
    val incognito = manualIncognito || editorInfo?.fluidNoPersonalizedLearning() == true
    val lookAnimations = !reducedMotion
    val allowTransparency = !highContrast && !reducedTransparency
    fun off(reason: Reason) = Decision(
      look = null,
      voiceSession = false,
      settingsSignal = false,
      incognito = incognito,
      reason = reason,
      reading = reading,
      lookAnimations = lookAnimations,
      allowTransparency = allowTransparency,
      canvasAllowed = false,
      keyboardDrawsGlow = true,
    )
    if (editorInfo == null || !FluidImeFieldKind.of(editorInfo).linkable) return off(Reason.FieldOff)
    if (screenLocked) return off(Reason.Locked)
    if (reading.look == null && !reading.voice) {
      // Il campo non chiede niente: niente da controllare, e nessuna chiamata al PackageManager per ogni campo.
      return Decision(
        look = null,
        voiceSession = false,
        settingsSignal = false,
        incognito = incognito,
        reason = Reason.Linked,
        reading = reading,
        lookAnimations = lookAnimations,
        allowTransparency = allowTransparency,
        canvasAllowed = false,
        keyboardDrawsGlow = true,
      )
    }
    if (!FluidImeLinkTrust.isTrustedClient(context.packageManager, bindingUid, editorInfo.packageName)) return off(Reason.Untrusted)
    val look = reading.look.takeIf { !incognito && appsMayStyle }
    val translucentBed = look != null && (look.bed == FluidKeyboardLook.Bed.Clear || look.bed == FluidKeyboardLook.Bed.Glass)
    val canvasAllowed = reading.voice && translucentBed && look?.glowBy == FluidKeyboardLook.GlowBy.App &&
      allowTransparency && layoutMode == LayoutMode.Full
    return Decision(
      look = look,
      voiceSession = reading.voice,
      settingsSignal = reading.voice && !incognito,
      incognito = incognito,
      reason = Reason.Linked,
      reading = reading,
      lookAnimations = lookAnimations,
      allowTransparency = allowTransparency,
      canvasAllowed = canvasAllowed,
      keyboardDrawsGlow = !canvasAllowed,
    )
  }

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun decide(
    context: Context,
    editorInfo: EditorInfo?,
    bindingUid: Int?,
    manualIncognito: Boolean = false,
    appsMayStyle: Boolean = true,
    screenLocked: Boolean = isScreenLocked(context),
  ): Decision = decide(
    context = context,
    editorInfo = editorInfo,
    bindingUid = bindingUid,
    manualIncognito = manualIncognito,
    appsMayStyle = appsMayStyle,
    screenLocked = screenLocked,
    reducedMotion = isReducedMotion(context),
    highContrast = isHighContrast(context),
    reducedTransparency = isReducedTransparency(context),
    layoutMode = LayoutMode.Full,
  )

  /** La decisione per il campo attuale di [service] (`currentInputEditorInfo`, `currentInputBinding`). */
  fun decide(
    service: InputMethodService,
    manualIncognito: Boolean = false,
    appsMayStyle: Boolean = true,
    reducedMotion: Boolean = isReducedMotion(service),
    highContrast: Boolean = isHighContrast(service),
    reducedTransparency: Boolean = isReducedTransparency(service),
    layoutMode: LayoutMode = LayoutMode.Full,
  ): Decision = decide(
    context = service,
    editorInfo = service.currentInputEditorInfo,
    bindingUid = service.currentInputBinding?.uid,
    manualIncognito = manualIncognito,
    appsMayStyle = appsMayStyle,
    reducedMotion = reducedMotion,
    highContrast = highContrast,
    reducedTransparency = reducedTransparency,
    layoutMode = layoutMode,
  )

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun decide(
    service: InputMethodService,
    manualIncognito: Boolean = false,
    appsMayStyle: Boolean = true,
  ): Decision = decide(
    service = service,
    manualIncognito = manualIncognito,
    appsMayStyle = appsMayStyle,
    reducedMotion = isReducedMotion(service),
    highContrast = isHighContrast(service),
    reducedTransparency = isReducedTransparency(service),
    layoutMode = LayoutMode.Full,
  )

  /** Lo schermo è bloccato? Se non si sa, sì: il contratto resta spento. */
  fun isScreenLocked(context: Context): Boolean =
    runCatching { context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true }.getOrDefault(true)

  /** «Riduci movimento» del sistema (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`). Falso se non si legge. */
  fun isReducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
  }.getOrDefault(false)

  /** Contrasto elevato del sistema (`UiModeManager.getContrast() >= 1f` da Android 14, § 3.3). Falso sotto API 34 o se non si legge. */
  fun isHighContrast(context: Context): Boolean =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) false
    else runCatching { (context.getSystemService(UiModeManager::class.java)?.contrast ?: 0f) >= HighContrastThreshold }.getOrDefault(false)

  /**
   * «Meno trasparenza» del sistema (§ 3.3): `disable_window_blurs` (AOSP da Android 12) e, su Samsung One UI,
   * `accessibility_reduce_transparency`. Solo lettura, con ripiego a `false` se la chiave non esiste o non è leggibile.
   */
  fun isReducedTransparency(context: Context): Boolean {
    val resolver = runCatching { context.contentResolver }.getOrNull() ?: return false
    val aospOff = Build.VERSION.SDK_INT >= 31 &&
      runCatching { Settings.Global.getInt(resolver, KeyDisableWindowBlurs, 0) == 1 }.getOrDefault(false)
    if (aospOff) return true
    return Build.MANUFACTURER.equals("samsung", ignoreCase = true) &&
      runCatching { Settings.Global.getInt(resolver, KeySamsungReduceTransparency, 0) == 1 }.getOrDefault(false)
  }

  private const val HighContrastThreshold = 1f
  private const val KeyDisableWindowBlurs = "disable_window_blurs"
  private const val KeySamsungReduceTransparency = "accessibility_reduce_transparency"
}
