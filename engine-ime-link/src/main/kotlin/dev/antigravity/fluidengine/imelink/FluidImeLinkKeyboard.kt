package dev.antigravity.fluidengine.imelink

import android.app.KeyguardManager
import android.content.Context
import android.inputmethodservice.InputMethodService
import android.view.inputmethod.EditorInfo

/**
 * R38 · K-13 · **Lato tastiera**: cosa vale nel campo che si apre (§ 3.3, § 6.1 e § 6.2 del contratto v1). La tastiera
 * lo chiede in `onStartInput` e tiene il risultato in memoria solo finché il campo è aperto (§ 6.4).
 *
 * Le regole, in quest'ordine:
 * 1. **campi password e speciali** (PIN, numeri, telefono, data, email, URL) e **schermo bloccato**: spento tutto;
 * 2. **la firma dell'app**: l'uid della binding deve possedere `EditorInfo.packageName`, e quel pacchetto deve avere
 *    la firma Pampa ([FluidImeLinkTrust.isTrustedClient]). Altrimenti i gettoni si ignorano e la tastiera resta normale;
 * 3. **l'incognito** (a mano, o `IME_FLAG_NO_PERSONALIZED_LEARNING` sul campo): niente aspetto e niente `settings`;
 *    **la sessione unica resta**, e i comandi portano `incognito: true`;
 * 4. **l'interruttore** «Lascia che le app Pampa cambino l'aspetto della tastiera» spento: niente aspetto.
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
   * Cosa la tastiera fa nel campo.
   *
   * @property look l'aspetto da applicare; null per la tastiera normale.
   * @property voiceSession la sessione unica: il microfono è dell'app, il tasto della tastiera la comanda
   *   ([FluidVoiceKeyboardSession]).
   * @property settingsSignal la tastiera può mandare `dev.pampa.voice.settings` (all'inizio e a ogni cambio).
   * @property incognito i comandi portano `incognito: true`.
   * @property reading cosa c'era scritto nel campo, per i registri di prova ([FluidKeyboardLook.Reading.logLine]).
   */
  data class Decision(
    val look: FluidKeyboardLook?,
    val voiceSession: Boolean,
    val settingsSignal: Boolean,
    val incognito: Boolean,
    val reason: Reason,
    val reading: FluidKeyboardLook.Reading,
  )

  /**
   * La decisione per [editorInfo]. [bindingUid] è `getCurrentInputBinding().uid`; [manualIncognito] l'incognito acceso
   * a mano; [appsMayStyle] l'interruttore delle impostazioni (acceso di serie); [screenLocked] di serie da
   * `KeyguardManager.isKeyguardLocked`.
   */
  fun decide(
    context: Context,
    editorInfo: EditorInfo?,
    bindingUid: Int?,
    manualIncognito: Boolean = false,
    appsMayStyle: Boolean = true,
    screenLocked: Boolean = isScreenLocked(context),
  ): Decision {
    val reading = FluidKeyboardLook.read(editorInfo?.privateImeOptions)
    val incognito = manualIncognito || editorInfo?.fluidNoPersonalizedLearning() == true
    fun off(reason: Reason) = Decision(null, voiceSession = false, settingsSignal = false, incognito = incognito, reason = reason, reading = reading)
    if (editorInfo == null || !FluidImeFieldKind.of(editorInfo).linkable) return off(Reason.FieldOff)
    if (screenLocked) return off(Reason.Locked)
    if (reading.look == null && !reading.voice) {
      // Il campo non chiede niente: niente da controllare, e nessuna chiamata al PackageManager per ogni campo.
      return Decision(null, voiceSession = false, settingsSignal = false, incognito = incognito, reason = Reason.Linked, reading = reading)
    }
    if (!FluidImeLinkTrust.isTrustedClient(context.packageManager, bindingUid, editorInfo.packageName)) return off(Reason.Untrusted)
    return Decision(
      look = reading.look.takeIf { !incognito && appsMayStyle },
      voiceSession = reading.voice,
      settingsSignal = reading.voice && !incognito,
      incognito = incognito,
      reason = Reason.Linked,
      reading = reading,
    )
  }

  /** La decisione per il campo attuale di [service] (`currentInputEditorInfo`, `currentInputBinding`). */
  fun decide(service: InputMethodService, manualIncognito: Boolean = false, appsMayStyle: Boolean = true): Decision =
    decide(service, service.currentInputEditorInfo, service.currentInputBinding?.uid, manualIncognito, appsMayStyle)

  /** Lo schermo è bloccato? Se non si sa, sì: il contratto resta spento. */
  fun isScreenLocked(context: Context): Boolean =
    runCatching { context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true }.getOrDefault(true)
}
