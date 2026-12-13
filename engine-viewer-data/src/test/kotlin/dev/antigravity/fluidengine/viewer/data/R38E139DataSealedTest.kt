package dev.antigravity.fluidengine.viewer.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicy
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPolicyProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · E-139 di Pampa Archive · **La famiglia dei dati nel visore sigillato.** Nella cartella sicura i dati (Markdown,
 * JSON, XML, CSV, HTML, EPUB, ICS, VCF) si accendono solo se niente esce: i collegamenti non portano fuori (né al gestore
 * di sistema né a quello dell'app), la pagina web non si seleziona (niente appunti), «Aggiungi al calendario/ai contatti»
 * e le copie negli appunti non ci sono. Qui le due regole comuni: l'apertura dei collegamenti e il foglio della WebView.
 *
 * Rossa sulla base `cf4862a0` per compilazione (`FluidViewerPolicy`, `DataWeb.sealed` non c'erano).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E139DataSealedTest {
  @get:Rule val compose = createComposeRule()

  private var sealed by mutableStateOf(false)

  @Test fun `un collegamento si apre di serie e non si apre nel visore sigillato`() {
    val opened = mutableListOf<String>()
    var open: ((String) -> Unit)? = null
    compose.setContent {
      FluidViewerPolicyProvider(FluidViewerPolicy(sealed = sealed)) {
        open = rememberDataLinkOpener(FluidDataSettings(openLink = { opened += it }))
      }
    }
    compose.runOnIdle { open!!("https://esempio.invalid/pagina") }
    assertEquals(listOf("https://esempio.invalid/pagina"), opened)
    sealed = true
    compose.waitForIdle()
    compose.runOnIdle {
      open!!("https://esempio.invalid/altra")
      open!!("tel:0600000000")
    }
    assertEquals("sigillato: niente esce", 1, opened.size)
  }

  @Test fun `la pagina web sigillata - un foglio ostile, piu' specifico e con !important, e uno style in linea non la riaccendono`() {
    val page = "<html><head><style>body p#segreto.nota{-webkit-user-select:text!important;user-select:text!important;" +
      "color:#123456}</style></head><body><p id=\"segreto\" class=\"nota\" " +
      "style=\"user-select:text!important;-webkit-user-select:all !important;font-weight:bold\">testo sintetico</p>" +
      "<pre>user-select: text</pre></body></html>"
    val sealedPage = DataWeb.sealed(page)
    assertTrue("il testo resta", sealedPage.contains("testo sintetico"))
    assertTrue("il resto delle regole resta", sealedPage.contains("color:#123456") && sealedPage.contains("font-weight:bold"))
    assertTrue("il testo del documento non si tocca, anche se parla di CSS", sealedPage.contains("<pre>user-select: text</pre>"))
    val styles = Regex("(?is)<style[^>]*>(.*?)</style>").findAll(sealedPage).map { it.groupValues[1] }.toList() +
      Regex("(?i)style=\"([^\"]*)\"").findAll(sealedPage).map { it.groupValues[1] }.toList()
    assertTrue("nessuna regola del documento riaccende la selezione: $styles",
      styles.none { Regex("(?i)user-select\\s*:\\s*(text|all|auto)").containsMatchIn(it) })
    assertEquals("il foglio sigillato in testa e in coda", 2, Regex(Regex.escape(DataWeb.SealedCss)).findAll(sealedPage).count())
    assertTrue(sealedPage.trimEnd().endsWith("</style>"))
  }
}
