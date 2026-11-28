package dev.antigravity.fluidengine.sample.bilanci

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.novita.NewElementSections
import java.util.Collections
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.MultipleFailureException
import org.junit.runners.model.Statement
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F7.32d (D5 della review R3) · Le scene che al PC non si misurano hanno nel loro frammento righe `NV` in ogni colonna, e
 * `F8BalanceTest` le salta. Fino a F7.32c le saltava **senza provare a montarle**: se un giorno Robolectric le avesse
 * sapute montare, sarebbero rimaste NV per sempre. Qui ognuna prova il copione intero, nella sua attività (una scena che
 * ferma la composizione, come la mappa con MapLibre, non tocca le altre: in `F8BalanceTest` fermava anche le cartoline
 * che venivano dopo, F7.29). Se il copione riesce senza nessun errore, e la composizione dopo è ancora viva, la prova
 * cade, «la scena ora si misura: togliere NV», e stampa le righe misurate da copiare nel frammento.
 *
 * Un errore della scena può arrivare in tre modi: dal copione (una composizione che lancia), da un altro filo (il PDF che
 * si prepara su IO), o dagli effetti della composizione, che la regola di Compose raccoglie e rilancia a prova finita
 * (PdfRenderer o MapLibre in un `LaunchedEffect`, che fermano anche il Recomposer). La regola [notMounting], fuori da
 * quella di Compose, li vede tutti. F7.32e (W1 sol 7 della review R4): la NV è confermata **solo dalla causa nota della
 * scena** ([NotVerifiableVerdict.KnownCauses]: il tipo, il messaggio e un fotogramma del suo lavoro); un errore del banco,
 * di `@After`, di un altro lavoro, o una composizione ferma senza la causa, tornano a galla, anche insieme a «ora si misura».
 * E il lavoro in sottofondo è sempre sull'orologio della prova (la barriera di `BackgroundWork`): nel lotto R5, col PC
 * carico, il PDF di `sfoglia-file` e di `leggi-testo-pdf` arrivava dopo il copione, e la scena sembrava montata.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w411dp-h891dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [
    GlassBenchHeap::class, CountingRenderNode::class, CountingBitmap::class, CountingRenderEffect::class,
    CountingRuntimeShader::class,
  ],
)
class BalanceNotVerifiableTest(private val pack: String, private val sceneId: String) {

  /**
   * Fuori dalla regola di Compose: l'errore della scena, anche quello rilanciato a prova finita, conferma la NV se è la
   * sua causa nota ([NotVerifiableVerdict]); una composizione ferma senza un errore fa cadere la prova.
   */
  @get:Rule(order = 0)
  val notMounting = TestRule { base, _ ->
    object : Statement() {
      override fun evaluate() {
        val error = runCatching { base.evaluate() }.exceptionOrNull()
        if (error == null) {
          if (stopped) {
            throw AssertionError("$sceneId: la composizione si è fermata senza la causa nota (${NotVerifiableVerdict.KnownCauses[sceneId]})")
          }
          return
        }
        when (val outcome = NotVerifiableVerdict.of(sceneId, error)) {
          is NotVerifiableVerdict.Confirmed -> confirmed(outcome.cause)
          is NotVerifiableVerdict.Rethrow -> throw outcome.error
        }
      }
    }
  }

  /** Il copione è finito ma la composizione si è fermata: la causa deve arrivare dalla regola di Compose. */
  private var stopped = false

  @get:Rule(order = 1)
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val harness = BalanceHarness(compose)
  private lateinit var restore: AutoCloseable

  @Before
  fun start() {
    compose.mainClock.autoAdvance = false
    restore = harness.install()
  }

  @After
  fun stop() = restore.close()

  @Test
  fun laScenaNonSiMontaAlPc() = attempt(loaded = false)

  /**
   * F7.32e · La stessa prova col PC carico: quando la scena entra, i fili di `Default` e `IO` restano occupati per
   * [LoadMillis] (`BackgroundWork.occupy`, come in `BalanceOrderTest`). Nel lotto R5 due scene il cui errore nasce in
   * sottofondo (`sfoglia-file`, `leggi-testo-pdf`) sono cadute «ora si misura» e nelle corse da sole no. Solo per le scene
   * la cui causa nota nasce in sottofondo.
   */
  @Test
  fun laScenaNonSiMontaAlPcNeancheColPcCarico() {
    assumeTrue("la causa nota non nasce in sottofondo", NotVerifiableVerdict.KnownCauses[sceneId].orEmpty().any { it.background })
    attempt(loaded = true)
  }

  private fun attempt(loaded: Boolean) {
    val file = GlassBalanceRegistry.require(GlassBalanceRegistry.fragmentName(pack))
    val scene = NewElementSections.single { it.pack == pack }.scenes.single { it.id == sceneId }
    val reason = file.rowsOf(sceneId).first().reason
    // Anche un errore su un altro filo (il PDF che si prepara in sottofondo) vuol dire che la scena al PC non si misura.
    val elsewhere = Collections.synchronizedList(ArrayList<Throwable>())
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { _, error -> elsewhere += error }
    val attempt = try {
      // F7.32e · Sempre col lavoro in sottofondo sull'orologio della prova: la causa nota che nasce lì arriva dentro il
      // copione a ogni corsa, anche col PC carico, invece che dopo (o mai).
      harness.awaitsBackground = true
      if (loaded) BackgroundWork.occupy(LoadMillis)
      runCatching { BalanceRuns.measureNewElement(harness, scene, file.margins[sceneId] ?: 0) }
    } finally {
      Thread.setDefaultUncaughtExceptionHandler(previous)
    }
    // Ogni errore, del copione o di un altro filo, va dalla regola esterna, che sa la causa nota della scena.
    val errors = listOfNotNull(attempt.exceptionOrNull()) + elsewhere.toList()
    if (errors.isNotEmpty()) throw errors.first().also { first -> errors.drop(1).forEach(first::addSuppressed) }
    // La composizione è ancora viva? Un effetto caduto ferma il Recomposer: la scena non se ne va, e niente si compone più.
    harness.show { Box(Modifier.size(1.dp).testTag(Probe)) }
    repeat(3) { harness.frame() }
    if (harness.semantics().none { it.config.getOrNull(SemanticsProperties.TestTag) == Probe }) {
      println("Bilancio $sceneId: al PC la composizione si ferma (il copione finisce, ma niente si compone più): la causa dalla regola di Compose")
      stopped = true
      return
    }
    attempt.getOrThrow().compare(file, sceneId, version = "F7.32d", proof = "F8BalanceTest")
    throw NowMeasurable(
      "$pack/$sceneId: la scena ora si misura al PC: togliere NV e scrivere le righe misurate qui sopra (motivo di oggi: $reason)",
    )
  }

  private fun confirmed(error: Throwable) {
    val where = error.stackTrace.take(6).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
    println("Bilancio $sceneId: NV confermata, al PC non si monta (${error.javaClass.simpleName}: ${error.message?.take(300)}; da $where)")
  }

  companion object {
    private const val Probe = "bilancio-sonda-viva"

    /** Quanto restano occupati i fili in sottofondo nella prova col PC carico. */
    const val LoadMillis = 8_000L

    /** Le scene con tutte le righe NV, per pacchetto. */
    @JvmStatic
    @ParameterizedRobolectricTestRunner.Parameters(name = "{1}")
    fun scenes(): List<Array<Any>> = NewElementSections.flatMap { section ->
      val file = GlassBalanceRegistry.load(GlassBalanceRegistry.fragmentName(section.pack)) ?: return@flatMap emptyList()
      section.scenes
        .filter { scene ->
          val rows = file.rowsOf(scene.id)
          rows.isNotEmpty() && rows.all { row -> row.values.values.all { it == BalanceValue.NotVerifiable } }
        }
        .map { arrayOf<Any>(section.pack, it.id) }
    }
  }
}

/** La scena si è misurata davvero: l'unico esito della prova NV che la fa cadere da solo. */
internal class NowMeasurable(message: String) : AssertionError(message)

/**
 * F7.32e (W1 sol 7 della review R4) · Che cosa vuol dire l'esito di una prova NV ([BalanceNotVerifiableTest]): la NV è
 * confermata, oppure l'errore torna a galla.
 */
internal object NotVerifiableVerdict {
  sealed interface Outcome
  class Confirmed(val cause: Throwable) : Outcome
  class Rethrow(val error: Throwable) : Outcome

  /**
   * La causa nota di una scena: il tipo dell'errore, un pezzo del messaggio, e un pezzo di un fotogramma della pila
   * («classe.metodo») che lega l'errore al lavoro della scena; [background] se nasce in sottofondo (su IO, o sul filo del
   * documento).
   */
  class Cause(val type: Class<out Throwable>, val message: String, val frame: String, val background: Boolean = false) {
    fun matches(error: Throwable): Boolean = generateSequence(error) { it.cause }.any { e ->
      type.isInstance(e) && message in (e.message ?: "") &&
        e.stackTrace.any { frame in "${it.className}.${it.methodName}" }
    }

    override fun toString() = "${type.simpleName} «$message» da $frame"
  }

  private val Media = Cause(NullPointerException::class.java, "ComponentName.getPackageName()", "androidx.media3.session.MediaController")
  private val InkPdf = Cause(NoSuchMethodError::class.java, "FileDescriptor.getOwnerId", "fluidengine.ink.InkPdfRendererPages", background = true)
  private val ViewerPdf = Cause(NoSuchMethodError::class.java, "FileDescriptor.getOwnerId", "fluidengine.viewer.PdfRendererBackend", background = true)
  private val GiantPdf = Cause(IllegalStateException::class.java, "document is closed", "sample.novita.F8p18Files", background = true)
  private val MapLibre = Cause(UnsatisfiedLinkError::class.java, "org.maplibre.android.", "org.maplibre.android.")

  /** Le cause note, scena per scena: quelle scritte nel motivo delle sue righe NV. */
  val KnownCauses: Map<String, List<Cause>> = mapOf(
    "memo-vocali" to listOf(Media),
    "onda-audio" to listOf(Media),
    "riproduzione-sistema" to listOf(Media),
    "ascolto-paragrafo" to listOf(Media),
    "annota-pdf" to listOf(InkPdf),
    "leggi-testo-pdf" to listOf(ViewerPdf),
    "pdf-gigante" to listOf(GiantPdf, ViewerPdf),
    "sfoglia-file" to listOf(GiantPdf, ViewerPdf),
    "riprendi" to listOf(GiantPdf, ViewerPdf),
    "mappa" to listOf(MapLibre),
  )

  /**
   * L'esito di [error] (con quelli che porta con sé) per [sceneId]. Un errore che non è la causa nota della scena torna a
   * galla, con gli altri soppressi dentro; altrimenti la causa nota conferma la NV, anche insieme a [NowMeasurable] (la
   * regola di Compose rilancia l'errore degli effetti dopo il copione). Solo «ora si misura» fa cadere la prova da solo.
   * Fino a F7.32d confermava la NV il primo errore che non fosse [NowMeasurable], qualunque fosse.
   */
  fun of(sceneId: String, error: Throwable): Outcome {
    val all = flatten(error)
    val causes = KnownCauses[sceneId].orEmpty()
    val unexpected = all.filter { it !is NowMeasurable && causes.none { cause -> cause.matches(it) } }
    if (unexpected.isNotEmpty()) {
      val first = unexpected.first()
      for (other in all) if (other !== first && first.suppressed.none { it === other }) first.addSuppressed(other)
      return Rethrow(first)
    }
    val known = all.firstOrNull { it !is NowMeasurable } ?: return Rethrow(error)
    return Confirmed(known)
  }

  /** L'errore e quelli che porta con sé (soppressi, o raccolti da JUnit). */
  fun flatten(error: Throwable): List<Throwable> {
    val parts = if (error is MultipleFailureException) error.failures else listOf(error)
    return parts.flatMap { listOf(it) + it.suppressed }
  }
}
