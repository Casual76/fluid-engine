/*
 * IL RISCALDAMENTO dei programmi del materiale `Liquid` (piano «iOS in Android», F1A.7, cancello C6), e la scelta
 * del modello contata nella diagnostica, che è il punto da cui parte.
 *
 * Perché esiste. Un programma AGSL nuovo costa, la prima volta che si disegna, la sua compilazione sul RenderThread:
 * sul Tab S9 i cinque programmi dei prototipi del materiale (corpo e luce a uno e a otto pezzi, la striscia del bordo)
 * a freddo costano 139–141 ms in tutto, a caldo 26–30 (S1-bis; gli shader definitivi non erano ancora scritti, e si
 * rimisurano sul dispositivo). Il primo
 * tasto, la prima capsula, il primo menu di un processo pagherebbero quello scatto nel fotogramma in cui compaiono.
 * Il cancello C6 ha deciso dove si paga invece: **non** nel percorso dell'avvio (è più di un fotogramma), ma dopo il
 * primo fotogramma, per famiglia, quando la finestra è ferma, con un disegno fuori schermo per programma che scalda
 * la GPU **e** il percorso del filo principale (ricetta, catena, pennello).
 *
 * Dove si aggancia: alla scelta del modello (`rememberFluidGlassModel`), cioè alla prima superficie di vetro che
 * entra in composizione in un albero che chiede `Liquid` su un dispositivo che lo può avere. Non al tema, per due
 * ragioni: il tema non sa se ci sarà del vetro, e un albero che chiede `Classic` (l'orologio) non deve compilare
 * programmi che non disegnerà mai. E non alla prima superficie `Liquid`: la barra in alto di ogni `FluidScreen` resta
 * `Classic` (la fascia, fino a F2.5) ma vive in un albero che chiede `Liquid`, ed è spesso l'unico vetro della prima
 * schermata; agganciarsi lì scalda la lastra prima del primo menu o della prima capsula. Le app non chiamano niente.
 *
 * Cosa non fa (misura del giro di correzione di F1A, Tab S9, avvii a freddo, tre per lato): **non protegge la prima
 * schermata**. Parte dopo il suo primo fotogramma, quindi un vetro che c'è già lì compila i suoi programmi in quel
 * fotogramma, acceso o spento (RenderThread del primo fotogramma 54–61 ms acceso, 54–55 spento). Nella galleria non
 * accorcia neanche la prima pagina aperta tre secondi dopo («Controlli» 45–50 ms di RenderThread acceso, 49–50 spento;
 * «Materiale» 13 e 12–13), e la causa non è isolata: la prima schermata della galleria ha già del vetro, che può aver
 * compilato gli stessi programmi. Il caso per cui esiste (una prima schermata senza lastre nuove, la prima che entra
 * dopo) sul dispositivo non è ancora misurato.
 *
 * **All'avvio (F7.4, leva 6 del piano).** Per quella prima schermata c'è un ramo in più, `GlassFieldLevers.earlyWarmUp`:
 * quando una lastra `Liquid` entra in composizione **prima** che la finestra sia mai stata disposta (cioè nel primo
 * passaggio della finestra, fra la composizione e la misura), i due programmi della lastra si registrano subito sul filo
 * principale (sono gli stessi shader condivisi che il nodo userà, e lì si scrivono i loro uniform) e il fotogramma fuori
 * schermo lo manda un filo a parte. Il RenderThread, che nel primo passaggio aspetta la sincronizzazione della finestra
 * senza fare niente, compila intanto che il principale misura, dispone e registra; il primo fotogramma trova i
 * programmi pronti. Il principale non aspetta mai il RenderThread (renderer e `syncAndDraw` stanno sull'altro filo), quindi
 * il primo fotogramma non parte più tardi; può partire più presto. Solo la lastra e solo quando una lastra `Liquid` c'è:
 * scaldare lì un programma che il primo fotogramma non disegna (i gruppi, la striscia a intensità zero, i menu)
 * occuperebbe il RenderThread proprio quando la finestra gli chiede il suo primo fotogramma. Il resto resta al giro di
 * F1A.7. Ogni ramo scrive in logcat quando è partito rispetto all'avvio del processo e quanto è durato.
 */
package dev.antigravity.fluidengine.ui.glass.field

import android.content.res.Resources
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.MessageQueue
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import androidx.compose.runtime.RememberObserver
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassLiquidMinSdk
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassFalloff
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.sanitized
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScopeImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassModelReason
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassWarmUpState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassWarmUpStatus
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShaderCacheImpl
import dev.antigravity.fluidengine.ui.glass.backdrop.asAndroidRuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.asComposeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.internal.RuntimeShaderEffect
import dev.antigravity.fluidengine.ui.glass.backdrop.isRuntimeShaderSupported
import dev.antigravity.fluidengine.ui.glass.backdrop.obtainEngineShader
import java.util.EnumMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

// ------------------------------------------------------------------------------------------------------------
// Che cosa si scalda
// ------------------------------------------------------------------------------------------------------------

/**
 * Un disegno fuori schermo: **un programma** (un corpo con la sua catena, o una luce nei suoi due modi di
 * comporre). Uno per volta, così una compilazione a freddo tiene il RenderThread al più per un programma (20–40 ms
 * sul Tab S9) e non per tutta la famiglia, se l'utente tocca proprio in quel momento.
 */
internal enum class GlassWarmStep {
  /**
   * Il corpo a un pezzo, **con la sua catena a monte** (saturazione, sfocatura, mescola): in S1-bis il primo corpo
   * che entra paga anche quei programmi (31–39 ms contro 19–20 del secondo). Costruito dalla stessa superficie che
   * disegna un tasto, quindi scalda anche ricetta e catena sul filo principale.
   */
  SlabBody,

  /** La luce a un pezzo, nei due disegni della lastra ferma: prima `Plus`, poi `SrcOver`. */
  SlabLight,

  /**
   * Il corpo a otto pezzi, sulla stessa catena a monte (già calda dopo [SlabBody]), nei suoi due disegni: come effetto
   * sulla cattura, e come pennello sull'ingresso trasparente di [GlassBodyFallback]. Il secondo è il fotogramma in cui
   * un vetro di Fluid-physics appena nato aspetta la lettura della memoria (la barra della pagina che entra, la card che
   * si apre): sul Galaxy S25 (Adreno, Vulkan) il driver compilava quel programma nel primo push o nel primo zoom dopo
   * l'installazione, 140–300 ms di RenderThread in un fotogramma solo (12/12/2026).
   */
  GroupBody,

  /** La variante del corpo che mescola più pellicole sullo stesso campo. */
  GroupFilms,

  /**
   * R40 · E2 · Il corpo con un raggio per coppia, nei due disegni di [GroupBody]: serve ai gruppi `restFused` con tre pezzi
   * o più, e il primo ponte che si rompe sotto il dito non deve pagarne la compilazione.
   */
  GroupPairs,

  /** La luce a otto pezzi, nei due modi di comporre. */
  GroupLight,

  /** Il corpo ad anello (F1B.1: la goccia in viaggio, le sagome libere), sulla stessa catena a monte. */
  RingBody,

  /** La striscia del bordo dello scorrimento (F2.4): le due passate in catena, come le costruisce il suo nodo. */
  EdgeBlur,

  /** Il campo del vetro applicato alla texture delle voci del menu, e le sue varianti col tiro dei lati (S4f, NO 2). */
  MenuContentSlab,
  MenuContentRing,
  MenuContentSlabOverflow,
  MenuContentRingOverflow,

  /** Il corpo della goccia a pezzi (F9.15b): un pennello a shader su un rettangolo, come lo disegna la Perla di Aria. */
  PearlBody,

  /** La lente della goccia a pezzi: il suo programma sopra una sfocatura leggera, come nella catena del suo nodo. */
  PearlLens,

  VoiceGlow,

  /** L'onda rifrattiva e atmosferica AGSL di `FluidSweep` (F8.146b · P9): una singola passata `RenderEffect`. */
  SweepWave,
  DistortionLens,
  DistortionLight;

  /** La sorgente del programma che questo passo compila. */
  val source: GlassShaderSource
    get() = when (this) {
      SlabBody -> GlassShaderSources.Body1
      SlabLight -> GlassShaderSources.Light1
      GroupBody -> GlassShaderSources.Body8
      GroupFilms -> GlassShaderSources.BodyFilms8
      GroupPairs -> GlassShaderSources.BodyPairs8
      GroupLight -> GlassShaderSources.Light8
      RingBody -> GlassShaderSources.BodyRing
      EdgeBlur -> GlassShaderSources.EdgeBlur
      MenuContentSlab -> GlassShaderSources.MenuContentSlab
      MenuContentRing -> GlassShaderSources.MenuContentRing
      MenuContentSlabOverflow -> GlassShaderSources.MenuContentSlabOverflow
      MenuContentRingOverflow -> GlassShaderSources.MenuContentRingOverflow
      PearlBody -> GlassShaderSources.PearlBody
      PearlLens -> GlassShaderSources.PearlLens
      VoiceGlow -> GlassShaderSources.VoiceGlow
      SweepWave -> GlassShaderSources.SweepWave
      DistortionLens -> GlassShaderSources.DistortionLens
      DistortionLight -> GlassShaderSources.DistortionLight
    }

  val family: GlassWarmFamily get() = GlassWarmFamily.entries.first { this in it.steps }
}

/**
 * Una famiglia: i programmi che servono insieme a una cosa che può stare in scena. Si scalda per intero o per
 * niente: se il compilatore ne rifiuta uno, la cosa resta `Classic` e scaldare gli altri non serve.
 *
 * La **striscia del bordo dello scorrimento** (due passate, il programma più caro a freddo: 43–51 ms) è una
 * famiglia sua (F2.4): `GlassShaderSources.liquid` e `ShaderSourceLintTest` non lasciano registrare un programma
 * nuovo del materiale senza una famiglia.
 */
internal enum class GlassWarmFamily(val steps: List<GlassWarmStep>, val earlyEligible: Boolean = false) {
  /**
   * La lastra ferma: tasti, capsule, menu, pannelli. La chiede ogni albero che vuole `Liquid` (vedi sopra). È la sola
   * famiglia che può partire all'avvio (F7.4): è quella che una prima schermata `Liquid` disegna di sicuro.
   */
  Slab(listOf(GlassWarmStep.SlabBody, GlassWarmStep.SlabLight), earlyEligible = true),

  /**
   * I gruppi, i viaggi fra lastre e la goccia (`Body8`, `Light8`, `BodyRing`). La chiede una superficie di
   * Fluid-physics che si disegna col materiale nuovo, quando entra in composizione (F1B.1). Si scalda anche con
   * `FluidGlassDiagnostics.warmUpNow`, ed è così che il test strumentato la prova.
   */
  Group(listOf(GlassWarmStep.GroupBody, GlassWarmStep.GroupLight, GlassWarmStep.RingBody, GlassWarmStep.GroupFilms)),

  /**
   * R40 · E2 · I gruppi che restano fusi anche da fermi. La chiede una superficie di Fluid-physics appena la sua forma, o
   * la meta del suo viaggio, è un gruppo `restFused`, **anche con un pezzo solo**: chi ne aggiunge un terzo sotto il dito
   * trova il programma pronto. Chi non usa `restFused` non lo compila.
   */
  RestFused(listOf(GlassWarmStep.GroupPairs)),

  /**
   * La striscia del bordo dello scorrimento (F2.4): il programma più caro a freddo (43–51 ms in S1). La chiede
   * `FluidScrollEdge` quando entra in composizione e può disegnare.
   */
  ScrollEdge(listOf(GlassWarmStep.EdgeBlur)),

  /** I programmi delle voci in viaggio, scaldati quando compare il controllo che le può aprire. */
  MenuContent(
    listOf(
      GlassWarmStep.MenuContentSlab,
      GlassWarmStep.MenuContentRing,
      GlassWarmStep.MenuContentSlabOverflow,
      GlassWarmStep.MenuContentRingOverflow,
    ),
  ),

  /**
   * Il corpo della goccia a pezzi (F9.15b), cioè la Perla di Aria in ogni misura. La chiede `FluidAriaMark` quando
   * entra in composizione, e prima di lei chi sa che Aria arriverà (`FluidAriaWarmUp`): un albero senza assistente non
   * la chiede mai, e non compila un programma che non disegnerà.
   */
  Pearl(listOf(GlassWarmStep.PearlBody)),

  /**
   * La lente della goccia. Una famiglia sua, perché serve solo a una goccia da media in su con uno sfondo da piegare:
   * una pagina che ha solo Perle piccole (la pillola di stato, il tasto della barra) non la compila.
   */
  PearlLens(listOf(GlassWarmStep.PearlLens)),

  /** Richiesta solo da un FluidVoiceGlow attivo e visibile. */
  VoiceGlow(listOf(GlassWarmStep.VoiceGlow)),

  /**
   * L'onda rifrattiva di `FluidSweep` (F8.146b · P9). Si scalda su richiesta di `FluidSweepHost`, mai
   * all'avvio di pagine che non usano lo sweep.
   */
  Sweep(listOf(GlassWarmStep.SweepWave)),

  /** Solo su richiesta di FluidDistortionWave. */
  DistortionWave(listOf(GlassWarmStep.DistortionLens, GlassWarmStep.DistortionLight));

  val sources: List<GlassShaderSource> get() = steps.map { it.source }
}

// ------------------------------------------------------------------------------------------------------------
// La scelta del modello, contata, e il punto da cui parte il riscaldamento
// ------------------------------------------------------------------------------------------------------------

/**
 * Perché [model] è il modello che `resolveFluidGlassModel` ha dato con questi ingressi: il primo motivo che vale,
 * nello stesso ordine. Non rifà la domanda al compilatore: se nessun'altra ragione tiene il vetro di prima, è stato
 * lui. `GlassWarmUpTest` confronta le due funzioni su tutta la tabella.
 */
internal fun glassModelReason(
  model: FluidGlassModel,
  sdk: Int,
  requested: FluidGlassModel,
  falloff: GlassFalloff,
  genericShape: Boolean,
  flat: Boolean,
): FluidGlassModelReason = when {
  model == FluidGlassModel.Liquid -> FluidGlassModelReason.Liquid
  requested != FluidGlassModel.Liquid -> FluidGlassModelReason.ClassicRequested
  sdk < FluidGlassLiquidMinSdk -> FluidGlassModelReason.ApiLevel
  falloff == GlassFalloff.FadeDown -> FluidGlassModelReason.FadeDown
  genericShape -> FluidGlassModelReason.GenericShape
  flat -> FluidGlassModelReason.FlatVeil
  else -> FluidGlassModelReason.ShadersRefused
}

/**
 * La risposta di `rememberFluidGlassModel`, ricordata finché la superficie resta in composizione.
 *
 * È un [RememberObserver] per due cose che devono stare esattamente quanto la superficie: il conteggio nella
 * diagnostica (entra con la superficie, esce con lei, e non resta indietro se la composizione si abbandona), e la
 * richiesta del riscaldamento, che parte quando la scelta entra davvero in scena e non a ogni ricomposizione: la
 * risposta si ricorda con le sue chiavi, quindi una ricomposizione non la ricrea.
 *
 * @property warms vero se l'albero chiede `Liquid` dove può esistere e il compilatore non ha rifiutato la lastra:
 *   anche quando questa superficie resta `Classic` per la forma, la caduta o il velo (vedi il commento in testa).
 */
internal class GlassModelChoice(
  val model: FluidGlassModel,
  val reason: FluidGlassModelReason,
  val warms: Boolean,
  private val view: View?,
) : RememberObserver {

  private var counted = false

  override fun onRemembered() {
    if (FluidGlassDiagnostics.enabled) {
      counted = true
      FluidGlassDiagnostics.countChoice(reason, +1)
    }
    // All'avvio (F7.4) solo se questa superficie disegnerà davvero la lastra nuova: una barra che resta `Classic` in un
    // albero `Liquid` chiede il riscaldamento come prima, al giro dei momenti fermi.
    if (warms) GlassWarmUp.request(GlassWarmFamily.Slab, view, early = model == FluidGlassModel.Liquid)
  }

  override fun onForgotten() {
    if (counted) {
      counted = false
      FluidGlassDiagnostics.countChoice(reason, -1)
    }
  }

  // Mai ricordata: niente è stato contato, niente è stato chiesto.
  override fun onAbandoned() = Unit
}

/**
 * La scelta di una superficie, con il suo motivo e se deve far partire il riscaldamento. Pura, salvo [view] che
 * passa com'è.
 *
 * @param model la risposta di `resolveFluidGlassModel` con questi stessi ingressi.
 */
internal fun glassModelChoice(
  model: FluidGlassModel,
  sdk: Int,
  requested: FluidGlassModel,
  falloff: GlassFalloff,
  genericShape: Boolean,
  flat: Boolean,
  view: View?,
): GlassModelChoice {
  val reason = glassModelReason(model, sdk, requested, falloff, genericShape, flat)
  val warms = requested == FluidGlassModel.Liquid &&
    sdk >= FluidGlassLiquidMinSdk &&
    reason != FluidGlassModelReason.ShadersRefused
  return GlassModelChoice(model, reason, warms, view)
}

// ------------------------------------------------------------------------------------------------------------
// Lo stato del riscaldamento: puro
// ------------------------------------------------------------------------------------------------------------

/**
 * Lo stato del riscaldamento, famiglia per famiglia, senza la piattaforma: chi decide **quando** è [GlassWarmUp],
 * chi disegna è il `draw` passato a [run]. Così le regole (idempotente, una famiglia rifiutata si salta, un passo
 * fallito ferma la sua famiglia e non le altre, una finestra che se ne va non perde ciò che è già scaldato) si
 * provano sul JVM.
 *
 * @param agsl il dispositivo ha AGSL (il livello di API, vero o simulato).
 * @param usable il compilatore accetta la sorgente (la sonda: la prima volta può costruire il `RuntimeShader`).
 */
internal class GlassWarmUpCore(
  private val agsl: () -> Boolean,
  private val usable: (GlassShaderSource) -> Boolean,
  private val nanoTime: () -> Long = System::nanoTime,
) {

  private class Entry {
    var state = FluidGlassWarmUpState.Idle
    val warmed = ArrayList<GlassWarmStep>()
    var detail: String? = null
    var mainNanos = 0L

    /**
     * I passi che restavano sono stati presi da un disegno solo, fuori dal giro dei momenti fermi ([claim], l'avvio di
     * F7.4): finché non torna ([complete]) [next] non li dà a nessuno, così nessun programma si disegna due volte.
     */
    var claimed = false
  }

  private val entries = EnumMap<GlassWarmFamily, Entry>(GlassWarmFamily::class.java).apply {
    for (family in GlassWarmFamily.entries) put(family, Entry())
  }

  /**
   * Chiede di scaldare [family]. Vero se è entrata in attesa adesso; falso se c'era già (in attesa, a metà, fatta,
   * fallita: **non riparte**) o se qui non c'è niente da scaldare, e allora resta [FluidGlassWarmUpState.Skipped]
   * con il motivo. Una famiglia saltata si può richiedere: il motivo può non valere più (una simulazione tolta, una
   * finestra disegnata dalla GPU).
   *
   * @param gpuWindow la finestra che la chiede è disegnata dalla GPU: senza, non ci sono programmi da scaldare.
   */
  @Synchronized
  fun request(family: GlassWarmFamily, gpuWindow: Boolean): Boolean {
    val entry = entries.getValue(family)
    if (entry.state != FluidGlassWarmUpState.Idle && entry.state != FluidGlassWarmUpState.Skipped) return false
    if (!agsl()) return skip(entry, NoAgsl)
    if (!gpuWindow) return skip(entry, NoGpuWindow)
    entry.state = FluidGlassWarmUpState.Waiting
    entry.detail = null
    return true
  }

  /** Vero se qualche famiglia aspetta o è a metà. */
  val pending: Boolean
    @Synchronized get() = entries.values.any { it.isPending() }

  /**
   * Il prossimo passo da disegnare, o `null`. Prima del primo passo di una famiglia chiede i verdetti delle sue
   * sorgenti: una rifiutata salta tutta la famiglia, senza disegnare niente.
   */
  @Synchronized
  fun next(): GlassWarmStep? {
    for ((family, entry) in entries) {
      if (!entry.isPending() || entry.claimed) continue
      if (!agsl()) {
        skip(entry, NoAgsl)
        continue
      }
      if (entry.state == FluidGlassWarmUpState.Waiting) {
        val refused = family.sources.filterNot(usable)
        if (refused.isNotEmpty()) {
          skip(entry, "rifiutate dal compilatore: " + refused.joinToString { it.name })
          continue
        }
        entry.state = FluidGlassWarmUpState.Running
      }
      return family.steps.first { it !in entry.warmed }
    }
    return null
  }

  /**
   * Disegna [step] con [draw] e ne tiene il conto: fatto, o fallito con il motivo (un passo fallito ferma la sua
   * famiglia, per tutto il processo; le altre vanno avanti). Vero se il disegno è partito.
   */
  fun run(step: GlassWarmStep, draw: (GlassWarmStep) -> Unit): Boolean {
    val started = nanoTime()
    val error: Throwable? = try {
      draw(step)
      null
    } catch (e: Exception) {
      e
    } catch (e: LinkageError) {
      // Una piattaforma senza la libreria che serve (un ambiente di prova): come un disegno rifiutato.
      e
    }
    val spent = nanoTime() - started
    synchronized(this) {
      val entry = entries.getValue(step.family)
      entry.mainNanos += spent
      if (error != null) {
        entry.state = FluidGlassWarmUpState.Failed
        entry.detail = "${step.source.name}: $error"
        return false
      }
      if (step !in entry.warmed) entry.warmed += step
      if (entry.warmed.size == step.family.steps.size) {
        entry.state = FluidGlassWarmUpState.Done
        // Il motivo di un tentativo all'avvio non riuscito (F7.4) non vale più: la famiglia è fatta.
        entry.detail = null
      }
      return true
    }
  }

  /**
   * Prende **tutti** i passi che restano di [family] per un disegno solo, fatto altrove (l'avvio di F7.4): la lastra
   * intera in un fotogramma fuori schermo, prima del primo disegno della finestra. Come [next], prima chiede i verdetti
   * delle sue sorgenti, e una rifiutata salta la famiglia. Null se non c'è niente da prendere: la famiglia non aspetta, è
   * già presa, o è saltata adesso. Finché il disegno non torna con [complete], [next] non dà quei passi a nessuno.
   */
  @Synchronized
  fun claim(family: GlassWarmFamily): List<GlassWarmStep>? {
    val entry = entries.getValue(family)
    if (!entry.isPending() || entry.claimed) return null
    if (!agsl()) {
      skip(entry, NoAgsl)
      return null
    }
    if (entry.state == FluidGlassWarmUpState.Waiting) {
      val refused = family.sources.filterNot(usable)
      if (refused.isNotEmpty()) {
        skip(entry, "rifiutate dal compilatore: " + refused.joinToString { it.name })
        return null
      }
      entry.state = FluidGlassWarmUpState.Running
    }
    val steps = family.steps.filter { it !in entry.warmed }
    if (steps.isEmpty()) return null
    entry.claimed = true
    return steps
  }

  /**
   * Il disegno preso con [claim] è tornato. Riuscito ([error] null): i passi sono scaldati, e la famiglia è fatta se non
   * ne manca nessuno. Fallito: **non** ferma la famiglia (diversamente da [run]), perché all'avvio può mancare ciò che un
   * momento dopo c'è (il contesto della GPU, una superficie); i passi tornano al giro dei momenti fermi, che ci prova una
   * volta sua, e il motivo resta scritto. [mainNanos]: il tempo speso sul filo principale per registrarlo.
   */
  @Synchronized
  fun complete(family: GlassWarmFamily, steps: List<GlassWarmStep>, error: Throwable?, mainNanos: Long) {
    val entry = entries.getValue(family)
    // Un azzeramento nel frattempo (i test): il disegno appartiene a uno stato che non c'è più.
    if (!entry.claimed) return
    entry.claimed = false
    entry.mainNanos += mainNanos
    if (error != null) {
      entry.detail = "all'avvio: $error"
      return
    }
    for (step in steps) if (step !in entry.warmed) entry.warmed += step
    if (entry.warmed.size == family.steps.size) {
      entry.state = FluidGlassWarmUpState.Done
      entry.detail = null
    }
  }

  /**
   * La finestra che si aspettava se n'è andata, o il riscaldamento è stato spento: chi aspettava torna fermo. Ciò
   * che è già scaldato resta scaldato, e alla prossima richiesta si riparte dal passo che mancava. Un disegno preso con
   * [claim] e ancora in volo resta suo: lo chiude [complete].
   */
  @Synchronized
  fun cancel() {
    for (entry in entries.values) if (entry.isPending() && !entry.claimed) entry.state = FluidGlassWarmUpState.Idle
  }

  @Synchronized
  fun status(): List<FluidGlassWarmUpStatus> = entries.map { (family, entry) ->
    FluidGlassWarmUpStatus(
      family = family.name,
      programs = family.sources.map { it.name },
      state = entry.state,
      warmed = entry.warmed.map { it.source.name },
      detail = entry.detail,
      mainThreadMillis = entry.mainNanos / 1_000_000f,
    )
  }

  @Synchronized
  fun reset() {
    for (entry in entries.values) {
      entry.state = FluidGlassWarmUpState.Idle
      entry.warmed.clear()
      entry.detail = null
      entry.mainNanos = 0L
      entry.claimed = false
    }
  }

  private fun Entry.isPending() =
    state == FluidGlassWarmUpState.Waiting || state == FluidGlassWarmUpState.Running

  private fun skip(entry: Entry, why: String): Boolean {
    entry.state = FluidGlassWarmUpState.Skipped
    entry.detail = why
    return false
  }

  companion object {
    const val NoAgsl = "AGSL non c'è (sotto Android 13, vero o simulato)"
    const val NoGpuWindow = "la finestra non è disegnata dalla GPU: non ci sono programmi da scaldare"
  }
}

// ------------------------------------------------------------------------------------------------------------
// Quando: dopo il primo fotogramma, a finestra ferma
// ------------------------------------------------------------------------------------------------------------

/**
 * Quanto la finestra deve restare senza ridisegnarsi perché la si consideri ferma. Più di un fotogramma a 60 Hz per
 * sette, e meno del cursore che lampeggia (500 ms): un'animazione in corsa ridisegna ogni 8–16 ms e non lascia mai
 * passare tanto, una pagina ferma sì. Non è una durata del movimento ma una soglia di osservazione: per questo non
 * viene da `FluidMotion`.
 */
internal const val GlassWarmUpQuietMillis: Long = 120L

/**
 * Se dopo il legame la finestra non si ridisegna più (una pagina già ferma), il suo primo fotogramma c'è stato
 * comunque: dopo questa attesa lo si dà per avvenuto.
 */
internal const val GlassWarmUpFirstFrameFallbackMillis: Long = 4 * GlassWarmUpQuietMillis

/** Oltre questo, un fotogramma fuori schermo che non torna si rilascia lo stesso. */
internal const val GlassWarmUpReleaseTimeoutMillis: Long = 1_000L

/**
 * Il riscaldamento del processo: [GlassWarmUpCore] più il **quando**, sul filo principale.
 *
 * Una richiesta (da [GlassModelChoice]) lega il riscaldamento alla finestra della superficie: un ascoltatore dei suoi
 * disegni dice quando ha disegnato l'ultima volta. Il primo passo parte dopo che la finestra ha disegnato almeno una
 * volta (o dopo [GlassWarmUpFirstFrameFallbackMillis] se è già ferma), quando non ridisegna da
 * [GlassWarmUpQuietMillis], è visibile, e la coda del filo principale è vuota (`IdleHandler`); ogni passo successivo
 * aspetta di nuovo tutto questo, e il fotogramma fuori schermo del passo prima. Un'animazione, uno scorrimento, un
 * tocco rimandano il passo; una pagina che non si ferma mai non lo fa partire (il primo vetro della famiglia pagherà
 * la compilazione, com'era). Niente qui gira nel percorso dell'avvio.
 *
 * Senza effetti dove non c'è niente da scaldare: sotto Android 13, in un albero che chiede `Classic`, dove la sonda
 * ha rifiutato, in una finestra non disegnata dalla GPU, o con [enabled] spento. (Robolectric dichiara le sue finestre
 * accelerate e compila AGSL in modo grafico `NATIVE`: lì il riscaldamento si chiede e, se l'orologio avanza, gira;
 * `GlassPathSelectionTest` lo prova.)
 *
 * Ogni famiglia che finisce lo scrive in logcat (tag `FluidGlass`): fatta a livello informazione, fallita a livello
 * errore, perché un ripiego non deve passare in silenzio.
 */
internal object GlassWarmUp {

  /** Vedi `FluidGlassDiagnostics.warmUpEnabled`. */
  @Volatile
  var enabled: Boolean = true
    set(value) {
      field = value
      if (!value) mainHandler.post { stop() }
    }

  private val core = GlassWarmUpCore(agsl = ::isRuntimeShaderSupported, usable = GlassFieldHealth::usable)

  private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

  // Il legame con la finestra: tutto dal filo principale.
  private var view: View? = null
  private var observer: ViewTreeObserver? = null
  private var density = 0f
  private var boundAt = 0L
  private var lastDrawAt = 0L
  private var drawn = false
  private var inFlight = false
  private var idleArmed = false

  private val onDraw = ViewTreeObserver.OnDrawListener {
    lastDrawAt = SystemClock.uptimeMillis()
    drawn = true
    mainHandler.removeCallbacks(tick)
    mainHandler.postDelayed(tick, GlassWarmUpQuietMillis)
  }

  private val onAttach = object : View.OnAttachStateChangeListener {
    override fun onViewAttachedToWindow(v: View) = Unit

    override fun onViewDetachedFromWindow(v: View) {
      unbind()
      core.cancel()
    }
  }

  private val tick = Runnable { armIdle() }

  private val idle = MessageQueue.IdleHandler {
    idleArmed = false
    step()
    false
  }

  private val released: () -> Unit = {
    inFlight = false
    if (view != null) mainHandler.postDelayed(tick, GlassWarmUpQuietMillis)
  }

  /**
   * Chiede di scaldare [family] per la finestra di [view]. Idempotente: una famiglia già chiesta, a metà o fatta non
   * riparte, e la finestra legata resta quella finché è attaccata.
   *
   * [early] (F7.4): chi chiede disegnerà questa famiglia nel suo primo fotogramma (una lastra `Liquid`, non una barra
   * rimasta `Classic`). Se la finestra non è ancora stata disposta, cioè siamo nel suo primo passaggio, la famiglia parte
   * subito fuori schermo invece di aspettare il primo fotogramma ([startEarly]); altrimenti non cambia niente.
   */
  fun request(family: GlassWarmFamily, view: View?, early: Boolean = false) {
    if (!enabled) return
    if (Looper.myLooper() !== Looper.getMainLooper()) {
      mainHandler.post { request(family, view, early) }
      return
    }
    if (view != null && view.isHardwareAccelerated) {
      if (core.request(family, gpuWindow = true)) noteRequested(family)
      if (early && family.earlyEligible && earlyAllowed(view)) startEarly(family, view)
      if (core.pending) bind(view)
    } else {
      core.request(family, gpuWindow = false)
    }
  }

  // ---- All'avvio (F7.4, leva 6) --------------------------------------------------------------------------------

  /**
   * Il ramo all'avvio vale qui: la leva accesa, una piattaforma vera (Robolectric fa girare i fili in tempo reale mentre
   * il suo orologio è finto, e i test che seguono il riscaldamento ne leggerebbero uno a metà), e una finestra mai disposta.
   * `isLaidOut` della vista radice è falso esattamente fino alla fine del primo passaggio: composizione e misura (anche
   * quella degli elementi di una lista) ci stanno dentro.
   */
  private fun earlyAllowed(view: View): Boolean =
    GlassFieldLevers.earlyWarmUp && !onRobolectric && !view.rootView.isLaidOut

  private val onRobolectric: Boolean by lazy { Build.FINGERPRINT == "robolectric" }

  /**
   * Il primo passaggio della finestra: registra qui i passi che restano di [family] in un fotogramma solo (gli shader sono
   * condivisi col nodo e i loro uniform si scrivono su questo filo: vedi `RuntimeShaderCacheImpl`), e lo manda da un filo
   * a parte. Il principale non tocca il RenderThread: creare un `HardwareRenderer` aspetta il RenderThread, e
   * `syncAndDraw` anche; tutti e due stanno sull'altro filo. Il ritorno torna sul principale ([finishEarly]).
   */
  private fun startEarly(family: GlassWarmFamily, view: View) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val steps = core.claim(family) ?: return
    val askedAt = SystemClock.uptimeMillis()
    noteStarted(family, askedAt)
    val density = view.resources.displayMetrics.density
    val target = java.lang.ref.WeakReference(view)
    val recordStart = System.nanoTime()
    val frame = try {
      GlassOffscreenWarmer.record(steps, density)
    } catch (t: Throwable) {
      finishEarly(family, steps, t, System.nanoTime() - recordStart, askedAt, 0L, target)
      return
    }
    val mainNanos = System.nanoTime() - recordStart
    val worker = HandlerThread("FluidGlass.riscaldamento").also { it.start() }
    val handler = Handler(worker.looper)
    handler.post {
      val submittedAt = SystemClock.uptimeMillis()
      val done: (Throwable?) -> Unit = { error ->
        val drawMillis = SystemClock.uptimeMillis() - submittedAt
        worker.quitSafely()
        mainHandler.post { finishEarly(family, steps, error, mainNanos, askedAt, drawMillis, target) }
      }
      try {
        frame.submit(blocking = false, handler = handler, onReleased = { done(null) })
      } catch (t: Throwable) {
        done(t)
      }
    }
  }

  private fun finishEarly(
    family: GlassWarmFamily,
    steps: List<GlassWarmStep>,
    error: Throwable?,
    mainNanos: Long,
    askedAt: Long,
    drawMillis: Long,
    target: java.lang.ref.WeakReference<View>,
  ) {
    core.complete(family, steps, error, mainNanos)
    val since = processStart()
    val line = "Riscaldamento del vetro all'avvio: ${family.name} ${steps.joinToString { it.source.name }}, " +
      "chiesto a +${askedAt - since} ms dall'avvio del processo, principale " +
      "%.1f".format(java.util.Locale.ROOT, mainNanos / 1_000_000f) +
      " ms, fuori schermo fino all'immagine $drawMillis ms, finito a +${SystemClock.uptimeMillis() - since} ms"
    if (error == null) {
      Log.i(LogTag, line)
      noteFinished(family)
    } else {
      Log.w(LogTag, "$line, non riuscito ($error): ci riprova il giro dei momenti fermi")
    }
    // Ciò che resta (un ritorno fallito, un'altra famiglia chiesta nel frattempo) lo prende il giro di F1A.7.
    val view = target.get()
    if (core.pending && view != null && view.isAttachedToWindow) bind(view)
  }

  // ---- Quando, rispetto all'avvio del processo: per le righe di logcat che la sessione sul tablet legge ----------

  private val requestedAt = EnumMap<GlassWarmFamily, Long>(GlassWarmFamily::class.java)
  private val startedAt = EnumMap<GlassWarmFamily, Long>(GlassWarmFamily::class.java)

  private fun processStart(): Long = android.os.Process.getStartUptimeMillis()

  private fun noteRequested(family: GlassWarmFamily) {
    requestedAt[family] = SystemClock.uptimeMillis()
  }

  private fun noteStarted(family: GlassWarmFamily, at: Long) {
    if (family !in startedAt) startedAt[family] = at
  }

  private fun noteFinished(family: GlassWarmFamily) {
    requestedAt.remove(family)
    startedAt.remove(family)
  }

  /** Il tratto «chiesta, partita, finita» di una famiglia, in ms dall'avvio del processo. */
  private fun timeline(family: GlassWarmFamily): String {
    val since = processStart()
    val asked = requestedAt[family]?.let { "+${it - since}" } ?: "?"
    val started = startedAt[family]?.let { "+${it - since}" } ?: "?"
    return "chiesta a $asked ms, partita a $started ms, finita a +${SystemClock.uptimeMillis() - since} ms dall'avvio del processo"
  }

  fun status(): List<FluidGlassWarmUpStatus> = core.status()

  /** Vedi `FluidGlassDiagnostics.warmUpNow`: tutto, adesso, aspettando ogni fotogramma, anche a interruttore spento. */
  @MainThread
  fun runNow(): List<FluidGlassWarmUpStatus> {
    check(Looper.myLooper() === Looper.getMainLooper()) { "Il riscaldamento registra nodi di resa: solo dal filo principale." }
    val screen = Resources.getSystem().displayMetrics.density
    for (family in GlassWarmFamily.entries) core.request(family, gpuWindow = true)
    while (true) {
      val next = core.next() ?: break
      noteStarted(next.family, SystemClock.uptimeMillis())
      core.run(next) { step -> drawOffscreen(step, screen, blocking = true, onReleased = {}) }
      log(next.family)
    }
    return core.status()
  }

  /** Una riga quando una famiglia arriva in fondo: fatta (informazione) o fallita (errore). */
  private fun log(family: GlassWarmFamily) {
    val status = core.status().firstOrNull { it.family == family.name } ?: return
    when (status.state) {
      FluidGlassWarmUpState.Done -> {
        Log.i(LogTag, "Riscaldamento del vetro: $status; ${timeline(family)}")
        noteFinished(family)
      }
      FluidGlassWarmUpState.Failed -> {
        Log.e(
          LogTag,
          "Riscaldamento del vetro fallito, il primo vetro della famiglia pagherà la compilazione: $status; " +
            timeline(family),
        )
        noteFinished(family)
      }
      else -> Unit
    }
  }

  private const val LogTag = "FluidGlass"

  /** Solo per i test: niente legato, niente chiesto, interruttore acceso. */
  fun resetForTesting() {
    val reset = Runnable {
      stop()
      core.reset()
      inFlight = false
      requestedAt.clear()
      startedAt.clear()
    }
    if (Looper.myLooper() === Looper.getMainLooper()) reset.run() else mainHandler.post(reset)
    enabled = true
  }

  private fun stop() {
    unbind()
    core.cancel()
  }

  private fun bind(target: View) {
    val current = view
    if (current === target) return
    if (current != null && current.isAttachedToWindow) return
    unbind()
    val vto = target.viewTreeObserver
    if (!vto.isAlive) return
    view = target
    observer = vto
    density = target.resources.displayMetrics.density
    boundAt = SystemClock.uptimeMillis()
    lastDrawAt = boundAt
    drawn = false
    vto.addOnDrawListener(onDraw)
    target.addOnAttachStateChangeListener(onAttach)
    mainHandler.postDelayed(tick, GlassWarmUpFirstFrameFallbackMillis)
  }

  private fun unbind() {
    mainHandler.removeCallbacks(tick)
    if (idleArmed) {
      Looper.getMainLooper().queue.removeIdleHandler(idle)
      idleArmed = false
    }
    observer?.let { if (it.isAlive) it.removeOnDrawListener(onDraw) }
    view?.removeOnAttachStateChangeListener(onAttach)
    observer = null
    view = null
  }

  private fun armIdle() {
    if (idleArmed) return
    idleArmed = true
    Looper.getMainLooper().queue.addIdleHandler(idle)
  }

  /** Un passo, se è il momento. Ogni uscita senza passo lascia a un evento futuro il compito di riprovare. */
  private fun step() {
    val target = view ?: return
    if (!enabled) {
      stop()
      return
    }
    if (!core.pending) {
      unbind()
      return
    }
    // Il fotogramma fuori schermo di prima non è ancora tornato: lo rilascia `released`, che riarma.
    if (inFlight) return
    val now = SystemClock.uptimeMillis()
    // Il primo fotogramma: la finestra ha disegnato dopo il legame, o è ferma da abbastanza da averlo già fatto.
    if (!drawn && now - boundAt < GlassWarmUpFirstFrameFallbackMillis) return
    // In secondo piano non si scalda: al ritorno la finestra ridisegna, e il prossimo disegno riarma.
    if (!target.isShown || target.windowVisibility != View.VISIBLE) return
    val quietFor = now - lastDrawAt
    if (drawn && quietFor < GlassWarmUpQuietMillis) {
      mainHandler.postDelayed(tick, GlassWarmUpQuietMillis - quietFor)
      return
    }
    val next = core.next()
    if (next == null) {
      unbind()
      return
    }
    inFlight = true
    noteStarted(next.family, now)
    val started = core.run(next) { s -> drawOffscreen(s, density, blocking = false, onReleased = released) }
    log(next.family)
    if (!started) {
      inFlight = false
      mainHandler.postDelayed(tick, GlassWarmUpQuietMillis)
    }
  }

  private fun drawOffscreen(step: GlassWarmStep, density: Float, blocking: Boolean, onReleased: () -> Unit) {
    if (!isRuntimeShaderSupported()) throw IllegalStateException(GlassWarmUpCore.NoAgsl)
    GlassOffscreenWarmer.draw(step, density, blocking, mainHandler, onReleased)
  }
}

// ------------------------------------------------------------------------------------------------------------
// Come: un disegno fuori schermo per programma
// ------------------------------------------------------------------------------------------------------------

/** Il lato della lastra che si scalda: un tasto tondo di vetro, il vetro più comune (44 dp, R6). */
internal const val GlassWarmSlabSideDp: Float = 44f

/**
 * La superficie che si scalda: un tasto di vetro a riposo sul lato chiaro, con l'ottica e la forma di serie. È la
 * stessa classe che disegna ogni lastra `Liquid` ([GlassLiquidSurface]), quindi il disegno fuori schermo passa per
 * la stessa ricetta, la stessa catena e gli stessi due disegni della luce. Il lato chiaro perché lì la luce fa
 * **tutti e due** i disegni (sul lato scuro il filo non c'è, e il suo modo di comporre resterebbe freddo).
 */
internal fun glassWarmSlabSurface(density: Float): GlassLiquidSurface = GlassLiquidSurface(
  role = GlassRole.Interactive,
  optics = GlassDefaults.buttonOptics().sanitized(),
  shape = FluidCapsuleShape,
  darkSide = false,
  screenDensity = density,
  intensity = { 1f },
  opticalDepth = { 1f },
  pressed = { 0f },
  quality = { 1f },
  film = { Color.Unspecified },
  tint = { Color.Unspecified },
  touch = { null },
)

/**
 * Il disegno fuori schermo: un `HardwareRenderer` suo, su un `ImageReader` grande quanto un tasto, che rende **una
 * volta** e si distrugge.
 *
 * Perché così: il programma di un effetto si compila la prima volta che la GPU lo esegue, quindi costruire il
 * `RuntimeShader` (meno di un millisecondo) non basta; ci vuole un disegno vero. Tutti i renderer di un processo
 * condividono il RenderThread e il suo contesto di Skia, quindi un programma compilato qui è compilato per la
 * finestra; e HWUI lo scrive anche nella cache su disco, 4 s dopo (S1-bis). Ma questo renderer ha la sua superficie:
 * niente di ciò che disegna arriva allo schermo, e niente di ciò che è a schermo viene toccato o ri-registrato.
 *
 * Non restano risorse: nodi, renderer e lettore si rilasciano appena il fotogramma è tornato (o dopo
 * [GlassWarmUpReleaseTimeoutMillis]). Restano solo ciò che è il punto (i programmi nella cache di Skia) e ciò che
 * qualunque disegno lascia (le texture di appoggio della sfocatura, che Skia riusa e libera da sé).
 *
 * Gli uniform delle varianti a otto pezzi non si impostano: il programma non dipende dai loro valori, e l'istanza
 * dello shader, che è una per processo, resta com'era.
 *
 * Da sapere: la finestra dell'app è sRGB in quasi tutti i casi, e questo renderer anche; una finestra in gamma
 * larga potrebbe chiedere un programma con la conversione di colore in più (voce per il dispositivo).
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object GlassOffscreenWarmer {

  private const val RefusedSync = HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND or
    HardwareRenderer.SYNC_CONTEXT_IS_STOPPED or
    HardwareRenderer.SYNC_FRAME_DROPPED

  /** Il fondale della cattura finta: opaco, perché un'immagine vuota potrebbe far saltare la catena. */
  private const val BackdropArgb = android.graphics.Color.GRAY

  fun draw(step: GlassWarmStep, density: Float, blocking: Boolean, handler: Handler, onReleased: () -> Unit) {
    val frame = record(listOf(step), density)
    try {
      frame.submit(blocking, handler, onReleased)
    } catch (t: Throwable) {
      frame.release()
      throw t
    }
  }

  /**
   * Registra [steps] in un fotogramma solo, uno dopo l'altro sulla stessa superficie, sul filo che chiama: deve essere
   * il principale, perché gli shader sono le istanze condivise del processo e i loro uniform si scrivono e si
   * fotografano sul filo che disegna (vedi `RuntimeShaderCacheImpl`). Non tocca il RenderThread: renderer e lettore
   * nascono in [Frame.submit], che si può chiamare da un altro filo (l'avvio di F7.4).
   */
  fun record(steps: List<GlassWarmStep>, density: Float): Frame {
    val d = if (density > 0f && density.isFinite()) density else 1f
    val side = max(1, (GlassWarmSlabSideDp * d).roundToInt())
    val surface = glassWarmSlabSurface(d)
    val nodeSize = Size(side.toFloat(), side.toFloat())
    val scale = surface.effectiveCaptureScale(nodeSize)
    val frame = Frame(side, side)
    try {
      for (step in steps) recordStep(frame, step, surface, nodeSize, scale, d, side)
      frame.finishRecording()
    } catch (t: Throwable) {
      frame.release()
      throw t
    }
    return frame
  }

  private fun recordStep(
    frame: Frame,
    step: GlassWarmStep,
    surface: GlassLiquidSurface,
    nodeSize: Size,
    scale: Float,
    d: Float,
    side: Int,
  ) {
    when (step) {
      GlassWarmStep.SlabBody -> {
        val scope = WarmEffectScope(d * scale, Size(side * scale, side * scale))
        scope.apply(surface.effects)
        val effect = scope.renderEffect ?: error("la catena del corpo è vuota")
        frame.recordBody(effect.asAndroidRenderEffect(), scope.padding, scale)
      }
      GlassWarmStep.SlabLight -> frame.recordLight(d) { surface.onDrawLight(this) }
      GlassWarmStep.GroupBody, GlassWarmStep.GroupFilms, GlassWarmStep.GroupPairs -> {
        val inputs = surface.drawInputs(nodeSize, scale = scale)
        val upstream = GlassBodyChain().upstream(inputs.saturation, inputs.blurPx, inputs.mix)
        val body = RuntimeShaderCacheImpl().obtainEngineShader(step.source.name, step.source)
          ?: error("${step.source.name} non è disponibile")
        val effect = RuntimeShaderEffect(body, "content").asAndroidRenderEffect()
        val chain = if (upstream == null) effect else android.graphics.RenderEffect.createChainEffect(effect, upstream)
        frame.recordBody(chain, inputs.paddingPx, scale)
        // L'effetto qui sopra ha già fotografato lo shader: cambiargli l'ingresso adesso non lo tocca.
        if (step != GlassWarmStep.GroupFilms) frame.recordWaitingBody(body, inputs.paddingPx, d)
      }
      GlassWarmStep.RingBody -> {
        val inputs = surface.drawInputs(nodeSize, scale = scale)
        val upstream = GlassBodyChain().upstream(inputs.saturation, inputs.blurPx, inputs.mix)
        val body = RuntimeShaderCacheImpl().obtainEngineShader("GlassBodyRing", GlassShaderSources.BodyRing)
          ?: error("${GlassShaderSources.BodyRing.name} non è disponibile")
        val effect = RuntimeShaderEffect(body, "content").asAndroidRenderEffect()
        val chain = if (upstream == null) effect else android.graphics.RenderEffect.createChainEffect(effect, upstream)
        frame.recordBody(chain, inputs.paddingPx, scale)
      }
      GlassWarmStep.GroupLight -> {
        val light = RuntimeShaderCacheImpl().obtainEngineShader("GlassLight8", GlassShaderSources.Light8)
          ?: error("${GlassShaderSources.Light8.name} non è disponibile")
        val brush = ShaderBrush(light.asComposeShader())
        frame.recordLight(d) {
          // I due modi di comporre della luce a riposo: prima la parte che somma, poi il filo.
          drawRect(brush = brush, blendMode = BlendMode.Plus)
          drawRect(brush = brush)
        }
      }
      GlassWarmStep.EdgeBlur -> frame.recordBody(
        glassScrollEdgeWarmEffect(d, side) ?: error("${GlassShaderSources.EdgeBlur.name} non è disponibile"),
        0f,
        1f,
      )
      GlassWarmStep.MenuContentSlab, GlassWarmStep.MenuContentRing,
      GlassWarmStep.MenuContentSlabOverflow, GlassWarmStep.MenuContentRingOverflow -> {
        val shader = RuntimeShaderCacheImpl().obtainEngineShader(step.source.name, step.source)
          ?: error("${step.source.name} non è disponibile")
        shader.setFloatUniform("menuScale", 1f)
        shader.setFloatUniform("lensDepth", d)
        val lens = RuntimeShaderEffect(shader, "content").asAndroidRenderEffect()
        val blur = android.graphics.RenderEffect.createBlurEffect(2f * d, 2f * d, android.graphics.Shader.TileMode.DECAL)
        frame.recordBody(android.graphics.RenderEffect.createChainEffect(lens, blur), 0f, 1f)
      }
      GlassWarmStep.PearlBody -> {
        val body = RuntimeShaderCacheImpl().obtainEngineShader("GlassPearlBody", GlassShaderSources.PearlBody)
          ?: error("${GlassShaderSources.PearlBody.name} non è disponibile")
        val brush = ShaderBrush(body.asComposeShader())
        // Com'è nel disegno della Perla: un rettangolo solo, composto sopra quello che c'è. Gli uniform non si
        // impostano, come per le varianti a otto pezzi: il programma non dipende dai loro valori.
        frame.recordLight(d) { drawRect(brush = brush) }
      }
      GlassWarmStep.VoiceGlow -> frame.recordLight(d) {
        VoiceGlowShader().warm(drawContext.canvas.nativeCanvas, side.toFloat())
      }
      GlassWarmStep.PearlLens -> {
        val shader = RuntimeShaderCacheImpl().obtainEngineShader("GlassPearlLens", GlassShaderSources.PearlLens)
          ?: error("${GlassShaderSources.PearlLens.name} non è disponibile")
        val lens = RuntimeShaderEffect(shader, "content").asAndroidRenderEffect()
        // La stessa catena del nodo della lente: una sfocatura leggera, poi il programma.
        val blur = android.graphics.RenderEffect.createBlurEffect(1.5f * d, 1.5f * d, android.graphics.Shader.TileMode.DECAL)
        frame.recordBody(android.graphics.RenderEffect.createChainEffect(lens, blur), 0f, 1f)
      }
      GlassWarmStep.DistortionLens -> {
        val shader = RuntimeShaderCacheImpl().obtainEngineShader("DistortionLens", GlassShaderSources.DistortionLens)
          ?: error("DistortionLens")
        val sample = distortionWaveWarmFrame(side)
        DistortionWaveRenderer(sample.geometry).bindLens(shader, sample, 1f)
        frame.recordBody(RuntimeShaderEffect(shader, "content").asAndroidRenderEffect(), 0f, 1f)
      }
      GlassWarmStep.DistortionLight -> {
        val shader = RuntimeShaderCacheImpl().obtainEngineShader("DistortionLight", GlassShaderSources.DistortionLight)
          ?: error("DistortionLight")
        val sample = distortionWaveWarmFrame(side)
        frame.recordLight(d) {
          DistortionWaveRenderer(sample.geometry).bindLight(shader, sample)
          drawRect(ShaderBrush(shader.asComposeShader()))
        }
      }
      GlassWarmStep.SweepWave -> {
        val shader = RuntimeShaderCacheImpl().obtainEngineShader("FluidSweepWave", GlassShaderSources.SweepWave)
          ?: error("${GlassShaderSources.SweepWave.name} non è disponibile")
        FluidSweepShaderBridge.applyUniforms(
          shader = shader,
          widthPx = side.toFloat(),
          heightPx = side.toFloat(),
          progress = 0.45f,
          intensity = 1f,
          originKind = 5,
          originCenterX = 0.5f,
          originCenterY = 0.88f,
          originRectLeft = 0.12f,
          originRectTop = 0.84f,
          originRectRight = 0.88f,
          originRectBottom = 0.92f,
          originRadius = 0.5f,
          buttonPulse = 0.5f,
          refractionPx = 18f * d,
          dispersionPx = 2.5f * d,
          isDark = false,
          colorCore = Color.White,
          colorMid = Color(0xFF4F7CFF),
          colorAhead = Color(0xFF7DD3FC),
          colorBehind = Color(0xFF8B5CF6),
          colorEdge = Color(0xFF38BDF8),
        )
        frame.recordBody(RuntimeShaderEffect(shader, "content").asAndroidRenderEffect(), 0f, 1f)
      }
    }
  }

  /** Uno scope degli effetti senza nodo: taglia e densità della cattura di un tasto. */
  private class WarmEffectScope(density: Float, size: Size) : BackdropEffectScopeImpl() {
    override val shape: Shape = FluidCapsuleShape

    init {
      this.density = density
      this.size = size
    }
  }

  /**
   * Un fotogramma fuori schermo: radice, un nodo per passo (con la sua cattura finta per un corpo), e al momento
   * dell'invio renderer e lettore, rilasciati insieme. La registrazione e l'invio possono stare su fili diversi (F7.4):
   * i nodi si registrano prima e non si toccano più, e renderer e lettore nascono in [submit], sul filo che lo chiama.
   */
  internal class Frame(private val width: Int, private val height: Int) {
    // Non `apply`: lì dentro `width` e `height` sarebbero quelli del nodo, cioè zero (lo stesso tranello di
    // `ProbeReader` nella pagina «Misure»).
    private val root = RenderNode("FluidGlassWarmUp").also { it.setPosition(0, 0, width, height) }
    private val steps = ArrayList<RenderNode>()
    private val captures = ArrayList<RenderNode>()
    private var reader: ImageReader? = null
    private var renderer: HardwareRenderer? = null
    private var released = false

    /** Quanti disegni ha registrato il fotogramma (per le prove). */
    internal val drawings: Int get() = steps.size

    /** Un nodo nuovo per un passo, grande quanto il fotogramma: la radice li disegna uno dopo l'altro. */
    private fun stepNode(): RenderNode =
      RenderNode("FluidGlassWarmUp.passo").also {
        it.setPosition(0, 0, width, height)
        steps += it
      }

    /**
     * Il corpo come lo disegna il nodo del vetro: la cattura (qui un fondale pieno) con la catena come
     * `RenderEffect`, rimpicciolita della frazione di risoluzione e posata al suo margine.
     */
    fun recordBody(effect: android.graphics.RenderEffect, padding: Float, scale: Float) {
      val capturePx = max(1, ceil(width * scale + 2f * padding).toInt())
      val capture = RenderNode("FluidGlassWarmUp.cattura").also { captures += it }
      capture.setPosition(0, 0, capturePx, capturePx)
      val inside = capture.beginRecording()
      try {
        inside.drawColor(BackdropArgb)
      } finally {
        capture.endRecording()
      }
      capture.setRenderEffect(effect)
      val step = stepNode()
      val canvas = step.beginRecording()
      try {
        canvas.save()
        canvas.scale(1f / scale, 1f / scale)
        canvas.translate(-padding, -padding)
        canvas.drawRenderNode(capture)
        canvas.restore()
      } finally {
        step.endRecording()
      }
    }

    /** La luce come la disegna il nodo: sul rettangolo della lastra, a risoluzione piena. */
    fun recordLight(density: Float, block: DrawScope.() -> Unit) {
      val step = stepNode()
      val canvas = step.beginRecording()
      try {
        CanvasDrawScope().draw(
          Density(density),
          LayoutDirection.Ltr,
          androidx.compose.ui.graphics.Canvas(canvas),
          Size(width.toFloat(), height.toFloat()),
        ) { block() }
      } finally {
        step.endRecording()
      }
    }

    /**
     * Il corpo nel fotogramma in cui la cattura aspetta la lettura, come lo disegna `GlassBodyFallback.draw`: lo stesso
     * programma come pennello, sull'ingresso trasparente del nodo, dritto sulla superficie e sulla griglia dei pixel (la
     * pagina che entra è ferma al suo primo fotogramma). Il nodo riscrive l'ingresso dello shader a ogni suo disegno.
     */
    fun recordWaitingBody(body: dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader, padding: Float, density: Float) {
      body.asAndroidRuntimeShader().setInputShader("content", GlassBodyFallback.transparentInput)
      val brush = ShaderBrush(body.asComposeShader())
      val margin = padding.toInt().toFloat()
      recordLight(density) {
        translate(-margin, -margin) {
          drawRect(brush, size = Size(width + 2f * margin, height + 2f * margin))
        }
      }
    }

    /** La radice: i passi registrati, nell'ordine. */
    fun finishRecording() {
      val canvas = root.beginRecording()
      try {
        for (step in steps) canvas.drawRenderNode(step)
      } finally {
        root.endRecording()
      }
    }

    /**
     * Manda il fotogramma: crea lettore e renderer sul filo che chiama (creare un `HardwareRenderer` aspetta il
     * RenderThread, come `syncAndDraw`), e con [blocking] falso rilascia tutto quando l'immagine arriva su [handler] (o
     * dopo [GlassWarmUpReleaseTimeoutMillis]) e chiama [onReleased].
     */
    fun submit(blocking: Boolean, handler: Handler, onReleased: () -> Unit) {
      val image = ImageReader.newInstance(
        width,
        height,
        PixelFormat.RGBA_8888,
        1,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
      )
      reader = image
      val target = HardwareRenderer()
      renderer = target
      target.setName("FluidGlassWarmUp")
      target.setContentRoot(root)
      target.setSurface(image.surface)
      target.isOpaque = false
      target.start()
      if (!blocking) {
        image.setOnImageAvailableListener({ source ->
          try {
            source.acquireLatestImage()?.close()
          } catch (_: IllegalStateException) {
            // Il lettore si è chiuso mentre l'avviso era in coda: niente da prendere.
          }
          if (release()) onReleased()
        }, handler)
        handler.postDelayed({ if (release()) onReleased() }, GlassWarmUpReleaseTimeoutMillis)
      }
      val result = target.createRenderRequest()
        .setVsyncTime(System.nanoTime())
        .setWaitForPresent(blocking)
        .syncAndDraw()
      if (result and RefusedSync != 0) {
        release()
        throw IllegalStateException("fotogramma fuori schermo rifiutato (syncAndDraw = $result)")
      }
      if (blocking && release()) onReleased()
    }

    /** Vero se ha rilasciato adesso; falso se era già fatto. */
    fun release(): Boolean {
      if (released) return false
      released = true
      reader?.setOnImageAvailableListener(null, null)
      renderer?.stop()
      renderer?.destroy()
      reader?.close()
      root.discardDisplayList()
      for (step in steps) step.discardDisplayList()
      for (capture in captures) capture.discardDisplayList()
      return true
    }
  }
}
