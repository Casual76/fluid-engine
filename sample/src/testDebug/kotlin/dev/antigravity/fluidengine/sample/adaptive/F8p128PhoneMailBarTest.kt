@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.128 · M-122 di Pampa Mail (= M-103/M-105, che F8.103b aveva chiuso sul tablet e sull'emulatore largo): sul Samsung S25
 * aprendo una mail «Cerca nella posta», l'avatar e il «!» del sync spariscono con la lista ancora tutta davanti; con la
 * lista scorsa il titolo piccolo della Posta affiora nella barra (prima col disco «⌄», poi senza) e sfuma sopra la mail;
 * tornando, un fotogramma con la barra vuota (`B1-cima-e-scorsa.mp4` 28,683 s, 128,317–128,483 s e 131,267 s,
 * `B1-errore-sync.mp4` 63,417 s, `A3-apertura.mp4` 2,250 s).
 *
 * **Perché al PC no**: tutte le prove di M-103 erano a due colonne (il Tab S9, l'emulatore a 1280 × 800 dp), dove la mail si
 * apre accanto alla lista e la pagina della barra non cambia. Sul telefono Mail apre la mail **come pagina** sopra le zone,
 * nello stesso host (`openConversation`, una colonna): la pagina della barra diventa quella della mail nel fotogramma del
 * push. Qui il guscio di F8.103b ha la mail come pagina ([MailJourneyHarness] con `mailAsPage`), su un telefono in
 * verticale (412 × 915 dp come il guscio di F8.107; l'S25 ha 411 × 891).
 *
 * 1. **Aprendo**: finché la pagina della mail copre meno di un quinto della finestra l'avatar della Posta si vede (i pixel
 *    scuri del suo disco, col vetro di riserva, almeno il 40% di quelli a riposo). Alla fine se n'è andato.
 * 2. **Aprendo con la lista scorsa**: il titolo agganciato della Posta non mostra mai una lettera (a riposo non ne mostra:
 *    il campo largo 320 dp gli prende il posto, F8.107).
 * 3. **Tornando**, col vetro sano come sull'S25: dal primo fotogramma del pop il campo e l'avatar della Posta hanno vetro e
 *    contenuto (le misure di F8.103b, [barLooks]). Fermi, il campo prende il tocco e apre la ricerca: la riga che ferma i
 *    tocchi è solo del campo della pagina che esce.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-mdpi")
class F8p128PhoneMailBarTest : F8p103bShellTest() {
  private val harness = MailJourneyHarness(mailAsPage = true)
  override val shell: MailJourneyHarness get() = harness
  private val out = File("build/f8-128/barra").apply { mkdirs() }

  /** Il guscio col vetro di riserva: Robolectric lo disegna, e la copia della finestra mostra quello che si vede. */
  private fun showFallback() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        shell.Content()
      }
    }
    settle(1_500)
  }

  private fun copy(): Bitmap? = runCatching {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    image.takeIf { result == PixelCopy.SUCCESS }
  }.getOrNull()

  /** Un fotogramma come in F8.103, con la copia della finestra dopo composizione e disegno. */
  private fun frameCopy(): Bitmap? {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    val image = copy()
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
    return image
  }

  /** I pixel scuri (luminosità sotto 215) in [rect]: il disco grigio dell'avatar, a piena opacità ~159 sul vetro chiaro. */
  private fun dark(image: Bitmap, rect: Rect): Int {
    val box = android.graphics.Rect(
      rect.left.roundToInt().coerceIn(0, image.width), rect.top.roundToInt().coerceIn(0, image.height),
      rect.right.roundToInt().coerceIn(0, image.width), rect.bottom.roundToInt().coerceIn(0, image.height),
    )
    if (box.width() <= 0 || box.height() <= 0) return 0
    val px = IntArray(box.width() * box.height())
    image.getPixels(px, 0, box.width(), box.left, box.top, box.width(), box.height())
    return px.count { c ->
      val lum = (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 +
        android.graphics.Color.blue(c) * 114) / 1000
      lum < 215
    }
  }

  /** Quanto della finestra copre la pagina della mail: dal bordo sinistro della sua prima riga (0 se non c'è). */
  private fun coverage(): Float {
    val width = compose.activity.window.decorView.width.toFloat()
    val row = nodes(hasText("Riga della mail 0")).firstOrNull()?.boundsInRoot ?: return 0f
    return ((width - row.left) / width).coerceIn(0f, 1f)
  }

  private val barBottom get() = FluidScreenDefaults.ControlRowHeight.value * compose.activity.resources.displayMetrics.density

  /**
   * Se il titolo agganciato della Posta mostra almeno una lettera nella riga della barra (la regola di F8.103 e F8.107:
   * più largo dei soli puntini di 0,15 della taglia). Null se il suo nodo non c'è.
   */
  private fun postaTitleLetter(): Boolean? {
    val node = nodes(hasText("Posta in arrivo")).firstOrNull {
      val b = it.boundsInRoot
      b.center.y in 0f..barBottom && b.width > 0f
    } ?: return null
    val results = mutableListOf<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    val layout = results.firstOrNull() ?: return null
    if (layout.lineCount == 0) return false
    val input = layout.layoutInput
    val dots = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
      .measure("…", input.style, maxLines = 1, softWrap = false).let { it.getLineRight(0) - it.getLineLeft(0) }
    val em = with(input.density) { input.style.fontSize.toPx() }
    return !layout.isLineEllipsized(0) || layout.getLineRight(0) - layout.getLineLeft(0) > dots + 0.15f * em
  }

  @Test fun `aprendo una mail sul telefono l'avatar della Posta resta finche la lista e davanti`() {
    showFallback()
    val avatar = inBar(hasContentDescription("Account"))
    assertTrue("a riposo l'avatar della Posta sta nella barra", avatar != null)
    val rest = dark(copy()!!, avatar!!)
    assertTrue("a riposo l'avatar si vede ($rest pixel scuri)", rest > 40)
    assertTrue("a riposo TalkBack legge il campo della Posta",
      compose.onAllNodes(hasText("Cerca nella posta", substring = true)).fetchSemanticsNodes().isNotEmpty())
    compose.runOnUiThread { shell.openAsPage("mail-1") }
    val log = StringBuilder("a riposo: $rest pixel scuri in $avatar\n")
    val wrong = mutableListOf<String>()
    var talkBack = 0
    for (i in 1..36) {
      val image = frameCopy() ?: continue
      val cover = coverage()
      val seen = dark(image, avatar)
      // Quello che legge TalkBack: l'albero unito (il non unito vede anche i nodi sotto `clearAndSetSemantics`).
      if (compose.onAllNodes(hasText("Cerca nella posta", substring = true)).fetchSemanticsNodes().isNotEmpty() && i > 1) talkBack++
      log.appendLine("f%02d pagina della mail %.2f avatar %d".format(i, cover, seen))
      if (cover < 0.2f && seen < rest * 0.4f) {
        wrong += "f%02d: la mail copre il %.0f%% della finestra e l'avatar della Posta non si vede (%d pixel su %d)"
          .format(i, cover * 100f, seen, rest)
      }
    }
    settle(800)
    val after = dark(copy()!!, avatar)
    log.appendLine("a pagina posata: avatar $after")
    File(out, "apertura.txt").writeText(log.toString())
    println("F8p128PhoneMailBar apertura\n$log")
    assertTrue("aperta la mail l'avatar della Posta se n'è andato ($after pixel su $rest)", after < rest * 0.2f)
    assertTrue("TalkBack legge ancora il campo della Posta durante l'apertura ($talkBack fotogrammi)", talkBack == 0)
    assertTrue("${wrong.size} fotogrammi senza l'avatar con la lista davanti:\n${wrong.joinToString("\n")}\n$log",
      wrong.isEmpty())
  }

  @Test fun `aprendo una mail con la lista scorsa il titolo piccolo della Posta non affiora`() {
    showFallback()
    scroll()
    settle(600)
    val atRest = postaTitleLetter()
    assertTrue("a riposo, lista scorsa, il titolo agganciato non mostra lettere (F8.107): $atRest", atRest != true)
    compose.runOnUiThread { shell.openAsPage("mail-1") }
    val log = StringBuilder("a riposo: lettera $atRest\n")
    val wrong = mutableListOf<String>()
    for (i in 1..40) {
      frame()
      val letter = postaTitleLetter()
      log.appendLine("f%02d pagina della mail %.2f titolo della Posta %s".format(i, coverage(),
        when (letter) { null -> "assente"; true -> "CON LETTERE"; false -> "senza lettere" }))
      if (letter == true) wrong += "f%02d: il titolo agganciato della Posta mostra le lettere".format(i)
    }
    File(out, "titolo.txt").writeText(log.toString())
    println("F8p128PhoneMailBar titolo\n$log")
    assertTrue("${wrong.size} fotogrammi col titolo della Posta che affiora:\n${wrong.joinToString("\n")}\n$log", wrong.isEmpty())
  }

  @Test fun `tornando dalla mail sul telefono il campo e l'avatar ci sono dal primo fotogramma`() {
    show()
    val before = barLooks()
    assertTrue("a riposo la barra della Posta ha i suoi pezzi: $before", before.size >= 2)
    compose.runOnUiThread { shell.openAsPage("mail-1") }
    settle(1_200)
    compose.runOnUiThread { shell.closePage() }
    val log = StringBuilder()
    val wrong = mutableListOf<String>()
    for (i in 1..6) {
      frame()
      val looks = barLooks()
      log.appendLine("f%02d %s".format(i, looks.joinToString(" ")))
      if (looks.size < 2) wrong += "f%02d: la barra della Posta ha %d pezzi (%s)".format(i, looks.size, looks)
      for (look in looks) {
        if (look.glass == null || look.content == null) wrong += "f%02d %s: il pezzo non si vede (%s)".format(i, look.id, look)
      }
    }
    File(out, "ritorno.txt").writeText(log.toString())
    println("F8p128PhoneMailBar ritorno\n$log")
    assertTrue("${wrong.size} fotogrammi sbagliati tornando:\n${wrong.joinToString("\n")}\n$log", wrong.isEmpty())
    // Fermi, il campo della Posta prende il tocco (nella prima stesura la riga che ferma i tocchi del campo che esce li
    // fermava in ogni campo, e la ricerca non si apriva più).
    // A riposo il campo è un tasto («Cerca nella posta»): il tocco apre la ricerca.
    settle(600)
    val prompts = compose.onAllNodes(hasText("Cerca nella posta", substring = true))
    val inBar = prompts.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.top < 200f }
    assertTrue("tornati, il campo della Posta non è nella barra", inBar >= 0)
    prompts[inBar].performClick()
    settle(400)
    assertTrue("tornati, il tocco sul campo della Posta non apre la ricerca", shell.searching)
  }

  /**
   * Un fotogramma lento, come sull'emulatore di Mail (4–5 al secondo, `v-m103-cambio-zona-tablet-scuro.mp4`): [steps] passi
   * d'orologio (animazioni, composizione e l'orologio dei contenitori del vetro) senza layout né disegno, poi il layout e il
   * disegno una volta sola, col salto intero.
   */
  private fun slowFrame(steps: Int) {
    repeat(steps) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
    }
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
  }

  /** I fotogrammi lenti dopo [change]: quelli in cui un pezzo della barra della lista ha il vetro senza contenuto o viceversa, o staccati. */
  private fun slowRun(name: String, change: () -> Unit, log: StringBuilder): List<String> {
    val wrong = mutableListOf<String>()
    compose.runOnUiThread(change)
    for ((i, steps) in SlowSteps.withIndex()) {
      slowFrame(steps)
      val looks = barLooks()
      log.appendLine("$name f%02d (+%d passi) %s".format(i + 1, steps, looks.joinToString(" ")))
      for (look in looks) {
        val gap = look.gap
        when {
          look.glass == null && look.content != null -> wrong += "$name f%02d %s: il contenuto senza vetro (%s)".format(i + 1, look.id, look)
          look.glass != null && look.content == null && !look.travelling ->
            wrong += "$name f%02d %s: il vetro fermo senza contenuto (%s)".format(i + 1, look.id, look)
          gap != null && kotlin.math.abs(gap) > 2f ->
            wrong += "$name f%02d %s: il contenuto staccato dal vetro di %.0f px (%s)".format(i + 1, look.id, gap, look)
        }
      }
    }
    return wrong
  }

  /**
   * F8.128 · Il resto di M-103 sull'emulatore di Mail (tablet, a due colonne, aggiornamento dell'orchestratore): con i
   * fotogrammi lenti dell'emulatore, aprendo e chiudendo una mail, in un fotogramma per passaggio il vetro del campo e
   * dell'avatar resta indietro (una capsula e un cerchio vuoti sopra la mail), o l'avatar è senza disco. Le prove di F8.103b
   * guardano ogni fotogramma a 60 Hz; qui un fotogramma visibile ogni ~250 ms, come nel video.
   */
  @Test @Config(qualifiers = "it-w1280dp-h800dp-land-xhdpi")
  fun `a fotogrammi lenti aprendo e chiudendo una mail a due colonne i vetri della barra restano coi loro pezzi`() {
    show()
    val log = StringBuilder()
    val wrong = mutableListOf<String>()
    wrong += slowRun("apertura", { shell.open = "mail-1" }, log)
    settle(1_500)
    wrong += slowRun("chiusura", { shell.open = null }, log)
    File(out, "lenti.txt").writeText(log.toString())
    println("F8p128PhoneMailBar lenti\n$log")
    assertTrue("${wrong.size} fotogrammi sbagliati:\n${wrong.joinToString("\n")}\n$log", wrong.isEmpty())
  }

  private companion object {
    /** I passi di 16 ms fra un fotogramma e l'altro, come i tempi del video (13,436 → 13,608 → 13,794 → 14,017 → 14,297 s). */
    val SlowSteps = intArrayOf(1, 11, 12, 14, 17, 15, 15, 8, 3)
  }
}
