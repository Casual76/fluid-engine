package dev.antigravity.fluidengine.sample.assistant

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.antigravity.fluidengine.ai.keys.SecretCipher
import dev.antigravity.fluidengine.ai.mcp.FluidConnectorsPage
import dev.antigravity.fluidengine.ai.mcp.McpConnectorLink
import dev.antigravity.fluidengine.ai.mcp.McpConnectorStore
import dev.antigravity.fluidengine.ai.mcp.McpConnectors
import dev.antigravity.fluidengine.ai.mcp.McpHttpJson
import dev.antigravity.fluidengine.ai.mcp.McpHttpReply
import dev.antigravity.fluidengine.ai.mcp.McpMemoryServer
import dev.antigravity.fluidengine.ai.mcp.McpMemoryTool
import dev.antigravity.fluidengine.ai.mcp.McpOAuth
import dev.antigravity.fluidengine.ai.mcp.McpTokenStore
import dev.antigravity.fluidengine.ai.mcp.McpToolAnnotations
import dev.antigravity.fluidengine.ai.mcp.McpToolInfo
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemoryExclusion
import dev.antigravity.fluidengine.ai.memory.AiMemoryNotice
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryActions
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPage
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPageTags
import dev.antigravity.fluidengine.aiui.settings.FluidOpenRouterList
import dev.antigravity.fluidengine.aiui.settings.FluidSimpleModelList
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.novita.F9p2Demo
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidPickerOption
import dev.antigravity.fluidengine.ui.fluid.FluidPickerRow
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 · W5 D2, D3 e D5 · Le pagine di impostazioni di PampAI con le liste lunghe, montate piene:
 *
 * - **«Cosa ricordo di te» con la memoria piena** (D2): 300 ricordi (il tetto di `AiMemoryBook`) e 30 domande «Da
 *   confermare» (il tetto delle domande in attesa). Si compongono solo le righe e le card in vista; prima ogni gruppo era
 *   un elemento solo della lista, con tutte le sue righe, e le 30 card un altro.
 * - **Il catalogo dei modelli** (D3): 200 modelli di OpenRouter (il tetto della sezione «Tutti») e 200 di Groq; prima la
 *   sezione era un elemento solo, 200 righe con «Riserva» composte nel primo fotogramma del foglio.
 * - **Il fondale** (D5, scelta A di Alessio): la pagina della memoria non ha piu' il bagliore colorato di serie, come
 *   le impostazioni di iOS e come «Connettori»: di serie e' uguale, pixel per pixel, a quella senza fondale.
 * - **Le catture** per il rapporto, prima e dopo (D1, D2, D3, D5): in fondo alla classe.
 *
 * Le prove a orologio fermo portano in vista per chiave e toccano con le azioni dei nodi, come `F9p3MemoryUiTest`.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class PampaiPagesR4Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val now = 1_795_000_000_000L
  private val you = AiMemorySource.chat(1L)
  private val mail = AiMemorySource.app("dev.pampa.mail", "Pampa Mail")

  @Composable
  private fun Themed(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun scrollToKey(key: String) {
    compose.onNode(hasScrollToKeyAction()).performScrollToKey(key)
    advance(96)
  }

  /** I nodi composti col tag che comincia per [prefix] (anche quelli fuori vista che una lista pigra tiene pronti). */
  private fun tagged(prefix: String): List<SemanticsNode> =
    compose.onAllNodes(SemanticsMatcher("tag $prefix…") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true }, useUnmergedTree = true)
      .fetchSemanticsNodes()

  private fun actions(): Pair<FluidMemoryActions, MutableList<String>> {
    val forgotten = ArrayList<String>()
    return FluidMemoryActions(
      add = {}, correct = { _, _ -> }, setPinned = { _, _ -> }, forget = { forgotten += it }, forgetAll = {},
      forgetFromApp = {}, setAppBlocked = { _, _ -> },
    ) to forgotten
  }

  // ---- D2 · la memoria piena -----------------------------------------------------------------------------------------

  @Test
  fun `la memoria piena - 300 ricordi e 30 domande, si compone solo quello che si vede`() {
    compose.mainClock.autoAdvance = false
    val memories = List(260) { i -> AiMemory(id = "te-$i", text = "ha visto il film numero $i al cinema Odeon", source = you, createdAtMillis = now - i * 3_600_000L) } +
      List(40) { i -> AiMemory(id = "mail-$i", text = "ha scritto alla persona numero $i", source = mail, createdAtMillis = now - i * 3_600_000L) }
    val pending = List(30) { i ->
      AiMemoryNotice(id = "domanda-$i", kind = AiMemoryNotice.KindAsk, memoryId = "proposta-$i", text = "ai professori scrive dando del lei ($i)", source = mail, atMillis = now)
    }
    val (actions, forgotten) = actions()
    compose.setContent {
      Themed {
        FluidMemoryPage(memories, actions, onBack = {}, nowMillis = now, zone = ZoneOffset.UTC, pending = pending, autoSave = false)
      }
    }
    advance(600)
    val cards = tagged("fluid-memory:da-confermare:")
    println("R4 D2 domande composte all'apertura=${cards.size} su ${pending.size}")
    assertTrue("si compongono ${cards.size} domande su 30: la sezione «Da confermare» non e' pigra", cards.size in 1..8)

    scrollToKey("gruppo-Da te")
    val rows = tagged("fluid-memory:ricordo:")
    println("R4 D2 ricordi composti col gruppo «Da te» in cima=${rows.size} su ${memories.size}")
    assertTrue("si compongono ${rows.size} ricordi su 300: il gruppo non e' pigro", rows.size in 1..25)
    assertTrue(compose.onAllNodes(hasText("DA TE", substring = false), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())

    // Un ricordo in fondo al gruppo si raggiunge e si dimentica con l'azione di TalkBack.
    scrollToKey("ricordo:te-200")
    val deep = compose.onNode(hasTestTag(FluidMemoryPageTags.row("te-200"))).fetchSemanticsNode()
    val forget = deep.customActions().first { it.label == "Dimentica" }
    compose.runOnIdle { forget.action() }
    advance(64)
    assertEquals(listOf("te-200"), forgotten)
    // E il primo del gruppo, lontano, non e' piu' composto.
    assertTrue(tagged(FluidMemoryPageTags.row("te-0")).isEmpty())
  }

  private fun SemanticsNode.customActions(): List<CustomAccessibilityAction> =
    config.getOrNull(SemanticsActions.CustomActions)?.takeIf { it.isNotEmpty() }
      ?: children.firstNotNullOfOrNull { c -> c.customActions().takeIf { it.isNotEmpty() } }.orEmpty()

  // ---- D3 · il catalogo dei modelli ----------------------------------------------------------------------------------

  private fun models(n: Int) = List(n) { i ->
    ModelInfo(id = "fornitore/modello-$i", displayName = "Modello $i", kind = ModelKind.CHAT, contextWindow = 32_000, pricePromptPerM = 0.5, priceCompletionPerM = 1.5)
  }

  @Test
  fun `il catalogo di OpenRouter - 200 modelli, si compongono solo le righe in vista`() {
    compose.mainClock.autoAdvance = false
    val catalogue = ModelCatalogue(chat = models(200), stt = emptyList())
    compose.setContent {
      Themed {
        FluidOpenRouterList(catalogue, primary = null, fallbacks = emptyList(), withFallbacks = true, onPrimary = {}, onFallbacks = {})
      }
    }
    advance(600)
    val reserves = compose.onAllNodes(hasText("Riserva", substring = false)).fetchSemanticsNodes().size
    val rows = compose.onAllNodes(hasText("Modello ", substring = true)).fetchSemanticsNodes().size
    println("R4 D3 OpenRouter: righe composte=$rows, «Riserva» composti=$reserves su 200")
    assertTrue("si compongono $rows righe su 200: la sezione non e' pigra", rows in 1..15)
    assertTrue("si compongono $reserves «Riserva» su 200", reserves in 1..15)
  }

  @Test
  fun `l'elenco semplice di Groq - 200 modelli, si compongono solo le righe in vista`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Themed { FluidSimpleModelList(models = models(200), selected = "fornitore/modello-0", onSelect = {}) }
    }
    advance(600)
    val rows = compose.onAllNodes(hasText("Modello ", substring = true)).fetchSemanticsNodes().size
    println("R4 D3 Groq: righe composte=$rows su 200")
    assertTrue("si compongono $rows righe su 200: l'elenco non e' pigro", rows in 1..15)
  }

  // ---- D1 · il pop-up chiuso non costa -------------------------------------------------------------------------------

  /**
   * Una riga-selettore (`FluidPickerRow`) registra il suo pop-up nell'host dei modali appena entra in composizione. Col
   * codice di prima l'host animava la dissolvenza di quella voce mai aperta da 0 a 0, e per tutta la durata (`isRunning`)
   * la considerava «in uscita»: il pannello intero, col velo, il vetro e le alternative, si componeva nascosto per un
   * centinaio di millisecondi. Con una riga per strumento succedeva a ogni riga che entra scorrendo.
   */
  @Test
  fun `una riga col pop-up mai aperto non compone il pannello nascosto`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Themed {
        FluidPickerRow(
          title = "Qualita'",
          selectedKey = "medio",
          options = listOf(FluidPickerOption("bassa", "Bassa"), FluidPickerOption("medio", "Media"), FluidPickerOption("alta", "Alta")),
          onSelected = {},
        )
      }
    }
    var hidden = 0
    repeat(30) {
      advance(16)
      // «Bassa» sta solo nel pop-up: la riga dice la scelta di adesso, «Media».
      if (compose.onAllNodes(hasText("Bassa", substring = false), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) hidden++
    }
    println("R4 D1 fotogrammi col pannello del pop-up chiuso composto: $hidden su 30")
    assertEquals("il pannello del pop-up chiuso si compone nascosto per $hidden fotogrammi su 30", 0, hidden)
  }

  // ---- D5 · il fondale -----------------------------------------------------------------------------------------------

  @Test
  fun `la pagina della memoria non ha un fondale di serie - uguale a quella senza, pixel per pixel`() {
    val memories = listOf(
      AiMemory(id = "a", text = "è vegetariana", source = you, createdAtMillis = now - 86_400_000L),
      AiMemory(id = "b", text = "preferisce risposte brevi", source = AiMemorySource.Manual, createdAtMillis = now - 2 * 86_400_000L),
      AiMemory(id = "c", text = "firma le mail con «Giulia»", source = mail, createdAtMillis = now - 3 * 86_400_000L),
    )
    val (actions, _) = actions()
    var explicit by mutableStateOf(false)
    compose.setContent {
      Themed {
        if (explicit) {
          FluidMemoryPage(memories, actions, onBack = {}, nowMillis = now, zone = ZoneOffset.UTC, ambient = null)
        } else {
          FluidMemoryPage(memories, actions, onBack = {}, nowMillis = now, zone = ZoneOffset.UTC)
        }
      }
    }
    // Revisione della R37: le due catture a vetro fermo ([settledPixels]). Subito dopo la composizione l'orlo del vetro della
    // «‹» può essere ancora in assestamento, e a che punto è dipende da cosa ha girato prima nella stessa JVM: in lotto la
    // prova cadeva con 1731 pixel diversi, tutti nel tondo della «‹», anche sulla base, e da sola passava.
    compose.waitForIdle()
    val byDefault = settledPixels()
    compose.runOnIdle { explicit = true }
    compose.waitForIdle()
    val without = settledPixels()
    var different = 0
    val total = byDefault.width * byDefault.height
    val a = IntArray(total).also { byDefault.getPixels(it, 0, byDefault.width, 0, 0, byDefault.width, byDefault.height) }
    val b = IntArray(total).also { without.getPixels(it, 0, without.width, 0, 0, without.width, without.height) }
    for (i in 0 until total) {
      val pa = a[i]
      val pb = b[i]
      val far = listOf(16, 8, 0).any { shift -> kotlin.math.abs(((pa shr shift) and 0xFF) - ((pb shr shift) and 0xFF)) > 2 }
      if (far) different++
    }
    println("R4 D5 pixel diversi fra la pagina di serie e quella senza fondale: $different su $total")
    assertTrue("la pagina di serie ha un fondale: $different pixel su $total diversi da quella senza", different * 1000 < total)
  }

  /**
   * Revisione della R37 · La cattura di una pagina ferma: cattura ogni 250 ms finché due catture di fila sono uguali al
   * pixel, al più per [SettleCapMillis] (poi tiene l'ultima: se la pagina non si ferma, il confronto dopo lo dice).
   */
  private fun settledPixels(): Bitmap {
    var last = pixels()
    var waited = 0L
    while (waited < SettleCapMillis) {
      advance(250)
      waited += 250
      val now = pixels()
      if (now.sameAs(last)) return now
      last = now
    }
    return last
  }

  private fun pixels(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  // ---- Le catture per il rapporto (D1, D2, D3, D5) ---------------------------------------------------------------
  //
  // Si salvano in `sample/build/r4-catture/` (o nella cartella della proprieta' `r4.catture`), nel formato telefono, in
  // chiaro e in scuro, e si confrontano a occhio fra prima e dopo: le pagine cambiano apposta, niente golden. Il dettaglio
  // del calendario finto della galleria (uno strumento che legge, uno che scrive, uno con la descrizione truccata) e
  // quello con 100 strumenti, dopo R4 anche col pop-up della regola aperto; «Cosa ricordo di te» coi gruppi, una domanda
  // e un'esclusione; il catalogo di OpenRouter (deve restare uguale: cambia solo la pigrizia della lista).

  private val out by lazy { File(System.getProperty("r4.catture") ?: "build/r4-catture").also { it.mkdirs() } }

  private class MemoryPreferences : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val lock = Mutex()
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = lock.withLock {
      transform(state.value).also { state.value = it }
    }
  }

  private object PlainCipher : SecretCipher {
    override fun encrypt(plain: String): String = "prova:$plain"
    override fun decrypt(blob: String): String? = blob.removePrefix("prova:")
  }

  private object NoAuth : McpHttpJson {
    override suspend fun get(url: String) = McpHttpReply(404, null)
    override suspend fun postForm(url: String, fields: Map<String, String>) = McpHttpReply(404, null)
    override suspend fun postJson(url: String, body: JsonObject) = McpHttpReply(404, null)
  }

  private val big = McpMemoryServer(
    List(100) { i ->
      McpMemoryTool(
        McpToolInfo(
          "strumento_$i", "Strumento $i",
          "Lo strumento numero $i del servizio: legge o cambia qualcosa, con una descrizione di una riga o due come quelle vere.",
          McpMemoryServer.schema("a" to "un valore"), McpToolAnnotations(readOnlyHint = i % 2 == 0),
        ),
      ) { McpMemoryServer.text("ok") }
    },
    name = "grande", title = "Grande",
  )

  private val connectors by lazy {
    McpConnectors(
      McpConnectorStore(MemoryPreferences()),
      McpTokenStore(MemoryPreferences(), PlainCipher),
      McpOAuth(NoAuth, redirectUri = "dev.antigravity.fluidglass:/mcp", clientName = "Prova"),
      transport = { url -> if ("cento" in url) big else F9p2Demo.calendar },
    ).also { c ->
      runBlocking {
        c.add(McpConnectorLink("https://calendario.finto/mcp", "Calendario"))
        c.add(McpConnectorLink("https://cento.finto/mcp", "Cento strumenti"))
      }
    }
  }

  private val day = 86_400_000L
  private val cv = AiMemorySource.app("dev.antigravity.classevivaexpressive", "ClasseViva")
  private val sampleMemories = listOf(
    AiMemory(id = "a", text = "è in 5F al liceo Galilei", source = you, createdAtMillis = now - 2 * day, previousText = "è in 4F al liceo Galilei"),
    AiMemory(id = "b", text = "è vegetariana", source = you, createdAtMillis = now - 5 * day, key = "cibo.dieta"),
    AiMemory(id = "c", text = "preferisce risposte brevi", source = AiMemorySource.Manual, createdAtMillis = now - 9 * day, always = true),
    AiMemory(id = "d", text = "ha la verifica di matematica venerdì", source = cv, createdAtMillis = now - day, expiresAtMillis = now + 3 * day),
    AiMemory(id = "e", text = "la prof di inglese è la Bianchi", source = cv, createdAtMillis = now - 20 * day),
    AiMemory(id = "f", text = "Sono allergica alle noci", source = AiMemorySource(AiMemorySource.KindImported), createdAtMillis = now - 90 * day, pinned = true),
  )
  private val samplePending = listOf(
    AiMemoryNotice(id = "q", kind = AiMemoryNotice.KindAsk, memoryId = "p", text = "ai professori scrive dando del lei", source = mail, atMillis = now),
  )
  private val sampleActions = FluidMemoryActions(
    add = {}, correct = { _, _ -> }, setPinned = { _, _ -> }, forget = {}, forgetAll = {}, forgetFromApp = {}, setAppBlocked = { _, _ -> },
  )

  private var scene by mutableStateOf("")
  private var dark by mutableStateOf(false)

  private fun showCaptures() {
    compose.setContent {
      key(scene, dark) {
        FluidTheme(settings = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              when (scene) {
                "connettori" -> FluidConnectorsPage(connectors, onOpenUrl = {})
                "ricordi" -> FluidMemoryPage(
                  sampleMemories, sampleActions, onBack = {}, nowMillis = now, zone = ZoneOffset.UTC, pending = samplePending, autoSave = false,
                  exclusions = listOf(AiMemoryExclusion(key = "salute")),
                )
                "modelli" -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
                  FluidOpenRouterList(
                    ModelCatalogue(
                      chat = List(30) { i ->
                        ModelInfo(
                          id = "fornitore/modello-$i", displayName = "Modello $i", kind = ModelKind.CHAT, contextWindow = 128_000,
                          free = i % 4 == 0, pricePromptPerM = if (i % 4 == 0) null else 0.5, priceCompletionPerM = if (i % 4 == 0) null else 1.5,
                          supportsReasoning = i % 3 == 0,
                        )
                      },
                      stt = emptyList(),
                    ),
                    primary = "fornitore/modello-1", fallbacks = listOf("fornitore/modello-2"), withFallbacks = true,
                    onPrimary = {}, onFallbacks = {},
                  )
                }
              }
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
  }

  private fun go(name: String, isDark: Boolean) {
    compose.runOnIdle {
      scene = name
      dark = isDark
    }
    compose.waitForIdle()
  }

  private fun openConnector(status: String) {
    compose.waitUntil(20_000) { compose.onAllNodesWithText(status).fetchSemanticsNodes().isNotEmpty() }
    compose.onAllNodesWithText(status)[0].performClick()
    compose.waitUntil(20_000) { compose.onAllNodesWithText("STRUMENTI").fetchSemanticsNodes().isNotEmpty() }
    compose.waitForIdle()
  }

  private fun saveCapture(name: String) {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, android.graphics.Rect(0, 0, view.width, view.height), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    FileOutputStream(File(out, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("R4 cattura ${File(out, "$name.png").absolutePath}")
  }

  @Test
  @Config(qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
  fun `le catture delle pagine di PampAI`() {
    scene = "connettori"
    showCaptures()
    for (isDark in listOf(false, true)) {
      val tone = if (isDark) "scuro" else "chiaro"
      go("connettori", isDark)
      openConnector("Collegato · 3 strumenti")
      saveCapture("connettori-calendario-$tone")
      // Dopo R4 la regola si sceglie da un pop-up: la cattura col pop-up aperto (prima non c'era).
      val crea = compose.onAllNodes(hasContentDescription("Prima di usarlo: Crea evento") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList), useUnmergedTree = true)
      if (crea.fetchSemanticsNodes().isNotEmpty()) {
        crea[0].performClick()
        compose.waitForIdle()
        saveCapture("connettori-calendario-popup-$tone")
      }
      go("ricordi", isDark)
      saveCapture("ricordi-$tone")
    }
    go("connettori", false)
    openConnector("Collegato · 100 strumenti")
    saveCapture("connettori-cento-chiaro")
    go("modelli", false)
    saveCapture("modelli-openrouter-chiaro")
    assertTrue(File(out, "ricordi-chiaro.png").length() > 0)
  }

  private companion object {
    /** Il tetto dell'attesa di una pagina ferma, in [settledPixels]. */
    const val SettleCapMillis = 4_000L
  }
}
