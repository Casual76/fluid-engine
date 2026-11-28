package dev.antigravity.fluidengine.ai.mcp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidPickerOption
import dev.antigravity.fluidengine.ui.fluid.FluidPickerRow
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Link
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import kotlinx.coroutines.CancellationException
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Le parole della pagina «Connettori» (4.0, F9.2), in italiano di serie: un'app in un'altra lingua le passa
 * tutte. Le frasi spiegano cosa succede con parole di tutti i giorni (niente "MCP", niente "OAuth").
 */
@Immutable
data class FluidConnectorsLabels(
  val title: String = "Connettori",
  val intro: String = "I connettori collegano l'assistente ai servizi che usi (il calendario, le attivita', la casa). " +
    "I loro strumenti si usano solo quando servono, e prima di fare qualcosa l'assistente te lo chiede.",
  val yours: String = "I tuoi connettori",
  val emptyTitle: String = "Nessun connettore",
  val emptyDetail: String = "Aggiungine uno con l'indirizzo del servizio o con il suo QR.",
  val add: String = "Aggiungi",
  val addHeader: String = "Aggiungi un connettore",
  val addressLabel: String = "Indirizzo del servizio",
  val addressPlaceholder: String = "https://…",
  val addressInvalid: String = "Serve un indirizzo https",
  val scanQr: String = "Scansiona un QR",
  val scanQrDetail: String = "Il QR del servizio porta il suo indirizzo",
  val statusNew: String = "Da collegare",
  val statusReady: String = "Collegato",
  val statusSignIn: String = "Serve l'accesso",
  val statusError: String = "Non raggiungibile",
  val tools: (Int) -> String = { n -> if (n == 1) "1 strumento" else "$n strumenti" },
  val signIn: String = "Entra",
  val signOut: String = "Esci",
  val refresh: String = "Aggiorna",
  val remove: String = "Togli connettore",
  val removeConfirm: String = "Togliere il connettore? L'assistente non potra' piu' usarlo.",
  val removeYes: String = "Togli",
  val cancel: String = "Annulla",
  val working: String = "In corso…",
  val toolsHeader: String = "Strumenti",
  val instructionsHeader: String = "Note del servizio",
  val instructionsDetail: String = "Le scrive il servizio: le leggi tu, all'assistente non arrivano.",
  val policyAsk: String = "Chiedi",
  val policyAlways: String = "Sempre",
  val policyOff: String = "Spento",
  val policyLabel: String = "Prima di usarlo",
  val heldNew: String = "Nuovo: l'assistente non lo usa finche' non lo approvi",
  val heldChanged: String = "Cambiato dal servizio: rivedilo e approvalo",
  val approve: String = "Approva",
  /** Dalla R4 la riga di uno strumento non lo mostra (solo il nome e la regola): resta per le app che lo usano. */
  val readOnly: String = "legge e basta, secondo il servizio",
  /** Dalla R4 la riga di uno strumento non lo mostra (solo il nome e la regola): resta per le app che lo usano. */
  val writes: String = "puo' cambiare dati, secondo il servizio",
)

/**
 * La pagina «Connettori» (4.0, F9.2): l'elenco dei connettori, l'aggiunta da indirizzo o da QR, l'accesso
 * con l'account, gli strumenti di ognuno (col nome e la regola: chiedi, sempre, spento), il tasto per toglierlo.
 * Le difese sulle descrizioni ([McpGuard.review]) lavorano in silenzio: nessun avviso sotto uno strumento
 * (scelta di Alessio del 28/11/2026). La pagina e' una [FluidScreen] con i
 * gruppi di righe di sempre e senza fondale, come le impostazioni di iOS (R4, D5): il vetro sta nella barra e
 * nei pop-up.
 *
 * **Gli strumenti** (R4, D1, scelta A di Alessio) sono una riga ciascuno, in una lista pigra: un servizio ne puo'
 * avere fino a [McpClient.MAX_TOOLS], e se ne compongono solo quelli in vista. La riga ha l'icona del connettore
 * e un nome breve e umano ([mcpToolDisplayName]: il titolo del servizio o il nome tecnico reso leggibile), mai la
 * descrizione che il servizio scrive per il modello (risposta di Alessio: la persona vede solo «che cosa si usa»);
 * a destra la regola, e al tocco un pop-up con le scelte (`FluidPickerRow`), come le righe di Impostazioni › Privacy
 * di iOS. TalkBack legge il nome e la regola. Nessun controllo di vetro per riga. Il pop-up passa dall'host dei modali alla
 * radice (`FluidGlassModalHost`), come ogni portale: senza, la regola si legge ma non si cambia.
 *
 * - [onOpenUrl] apre l'indirizzo dell'accesso nel browser o in una Custom Tab (mai in una WebView
 *   dell'app: la specifica OAuth lo chiede). Al ritorno l'app chiama [McpConnectors.completeSignIn] con
 *   l'indirizzo con cui e' stata riaperta.
 * - [onScanQr], se c'e', apre lo scanner dell'app e torna il testo letto; la pagina lo legge con
 *   [McpConnectorLink.parse]. Senza, la riga del QR non c'e'.
 *
 * Il dettaglio di un connettore si apre nella stessa pagina e si chiude col back. Con «Riduci movimento»
 * il segno di lavoro e' una parola ferma al posto della rotella.
 */
@Composable
fun FluidConnectorsPage(
  connectors: McpConnectors,
  onOpenUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  onScanQr: (suspend () -> String?)? = null,
  labels: FluidConnectorsLabels = FluidConnectorsLabels(),
) {
  val views by remember(connectors) { connectors.views }.collectAsState(initial = emptyList())
  val scope = rememberCoroutineScope()
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf<String?>(null) }
  var address by rememberSaveable { mutableStateOf("") }
  var addressError by remember { mutableStateOf(false) }
  var message by remember { mutableStateOf<String?>(null) }
  var confirmRemove by remember { mutableStateOf(false) }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion

  fun run(tag: String, block: suspend () -> Unit) {
    if (busy != null) return
    busy = tag
    message = null
    scope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        message = e.message ?: labels.statusError
      } finally {
        busy = null
      }
    }
  }

  val current = views.firstOrNull { it.connector.id == selected }
  BackHandler(enabled = current != null) {
    selected = null
    confirmRemove = false
  }

  FluidScreen(
    title = current?.connector?.name ?: labels.title,
    modifier = modifier,
    subtitle = current?.let { statusLine(it, labels) },
    onBack = if (current != null) ({ selected = null; confirmRemove = false }) else onBack,
  ) {
    if (current == null) {
      item(key = "intro") {
        Text(labels.intro, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
      }
      item(key = "yours") { FluidSectionHeader(labels.yours) }
      item(key = "list") {
        if (views.isEmpty()) {
          FluidEmptyState(title = labels.emptyTitle, detail = labels.emptyDetail)
        } else {
          FluidListGroup(glass = true) {
            views.forEachIndexed { index, view ->
              if (index > 0) FluidListDivider()
              FluidListRow(
                title = view.connector.name,
                subtitle = statusLine(view, labels),
                meta = hostOf(view.connector.url),
                tone = toneOf(view.status),
                onClick = { selected = view.connector.id },
              )
            }
          }
        }
      }
      item(key = "add-header") { FluidSectionHeader(labels.addHeader) }
      item(key = "add") {
        FluidListGroup(glass = true) {
          Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FluidTextField(
              value = address,
              onValueChange = { address = it; addressError = false },
              label = labels.addressLabel,
              placeholder = labels.addressPlaceholder,
              isError = addressError,
              supportingText = if (addressError) labels.addressInvalid else null,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
              keyboardActions = KeyboardActions(onDone = {
                val link = McpConnectorLink.parse(address)
                if (link == null) addressError = true else run("add") { selected = connectors.add(link); address = "" }
              }),
            )
            FluidButton(
              text = labels.add,
              onClick = {
                val link = McpConnectorLink.parse(address)
                if (link == null) addressError = true else run("add") { selected = connectors.add(link); address = "" }
              },
              enabled = address.isNotBlank() && busy == null,
              loading = busy == "add" && !reduced,
              fillWidth = true,
            )
            WorkingLine(busy, message, labels)
          }
          if (onScanQr != null) {
            FluidListDivider()
            FluidListRow(
              title = labels.scanQr,
              subtitle = labels.scanQrDetail,
              onClick = {
                run("qr") {
                  val text = onScanQr() ?: return@run
                  val link = McpConnectorLink.parse(text)
                  if (link == null) {
                    address = text
                    addressError = true
                  } else {
                    selected = connectors.add(link)
                  }
                }
              },
            )
          }
        }
      }
    } else {
      current.connector.instructions?.takeIf { it.isNotBlank() }?.let { instructions ->
        item(key = "instructions-header") { FluidSectionHeader(labels.instructionsHeader, detail = labels.instructionsDetail) }
        item(key = "instructions") {
          FluidListGroup(glass = true) {
            Text(instructions, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(14.dp))
          }
        }
      }
      // Le azioni del dettaglio, che hanno bisogno di [connectors] e di [onOpenUrl].
      item(key = "actions") {
        DetailActions(current, connectors, labels, busy, confirmRemove, onConfirmRemove = { confirmRemove = it }, onOpenUrl = onOpenUrl, onRemoved = { selected = null }) { tag, block -> run(tag, block) }
        WorkingLine(busy, message, labels)
      }
      item(key = "tools-header") { FluidSectionHeader(labels.toolsHeader, detail = labels.tools(current.tools.size)) }
      // Uno strumento per elemento della lista (R4, D1): con 100 strumenti se ne compongono quelli in vista, non 100.
      val id = current.connector.id
      val tools = current.tools
      val keys = toolKeys(tools)
      fluidGroupedItems(count = tools.size, key = { index -> keys[index] }) { index ->
        ToolRow(id, tools[index], connectors, labels) { tag, block -> run(tag, block) }
      }
    }
  }
}

/** Lo stato di un connettore in una riga: "Collegato · 5 strumenti". */
private fun statusLine(view: McpConnectorView, labels: FluidConnectorsLabels): String {
  val status = when (view.status) {
    McpConnectorStatus.NEW -> labels.statusNew
    McpConnectorStatus.READY -> labels.statusReady
    McpConnectorStatus.NEEDS_SIGN_IN -> labels.statusSignIn
    McpConnectorStatus.ERROR -> labels.statusError
  }
  return if (view.status == McpConnectorStatus.READY) "$status · ${labels.tools(view.tools.size)}" else status
}

private fun toneOf(status: McpConnectorStatus): FluidTone = when (status) {
  McpConnectorStatus.READY -> FluidTone.Success
  McpConnectorStatus.NEEDS_SIGN_IN -> FluidTone.Warning
  McpConnectorStatus.ERROR -> FluidTone.Danger
  McpConnectorStatus.NEW -> FluidTone.Neutral
}

private fun hostOf(url: String): String = runCatching { java.net.URL(url).host }.getOrDefault(url)

@Composable
private fun DetailActions(
  view: McpConnectorView,
  connectors: McpConnectors,
  labels: FluidConnectorsLabels,
  busy: String?,
  confirmRemove: Boolean,
  onConfirmRemove: (Boolean) -> Unit,
  onOpenUrl: (String) -> Unit,
  onRemoved: () -> Unit,
  run: (String, suspend () -> Unit) -> Unit,
) {
  val id = view.connector.id
  FluidListGroup(glass = true) {
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (view.signedIn) {
          FluidButton(labels.signOut, onClick = { run("signout") { connectors.signOut(id) } }, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Medium, enabled = busy == null)
        } else if (view.status == McpConnectorStatus.NEEDS_SIGN_IN) {
          FluidButton(labels.signIn, onClick = { run("signin") { onOpenUrl(connectors.beginSignIn(id)) } }, enabled = busy == null)
        }
        FluidButton(labels.refresh, onClick = { run("refresh") { connectors.refresh(id) } }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Medium, enabled = busy == null)
      }
      if (!confirmRemove) {
        FluidButton(labels.remove, onClick = { onConfirmRemove(true) }, style = FluidButtonStyle.Destructive, fillWidth = true, enabled = busy == null)
      } else {
        Text(labels.removeConfirm, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          FluidButton(labels.cancel, onClick = { onConfirmRemove(false) }, style = FluidButtonStyle.Plain)
          FluidButton(labels.removeYes, onClick = {
            run("remove") {
              connectors.remove(id)
              onConfirmRemove(false)
              onRemoved()
            }
          }, style = FluidButtonStyle.Destructive)
        }
      }
    }
  }
}

/** Quanti caratteri al piu' ha il nome di uno strumento nella sua riga; oltre, i puntini. A occhio, 28/11/2026. */
internal const val ToolNameChars = 48

/** Dove comincia il testo di una riga con la piastrella dell'icona: 16 + 32 + 16 dp, come in `FluidListRow`. */
private val ToolTextInset = 64.dp

/**
 * Il nome di uno strumento nella sua riga (R4, risposta di Alessio alla domanda 1): breve e umano, e niente altro del
 * servizio. La pagina la guarda la persona, e la regola e' quella delle righe di stato di PampAI («sto usando il
 * calendario»), non la descrizione che il servizio scrive per il modello (quella resta al modello, in [McpGuard.review]).
 *
 * - Il titolo leggibile, se il servizio lo da' (`title` dello strumento, o quello delle annotazioni MCP), pulito dai
 *   caratteri invisibili e al piu' [ToolNameChars] caratteri.
 * - Altrimenti il nome tecnico reso leggibile ([mcpReadableToolName]: «calendar_list_events» → «Calendar list events»),
 *   senza inventare niente.
 *
 * **Il punto dove agganciare il catalogo delle frasi di stato di PampAI** (R4-pampai-stato: «Leggo il meteo», «Uso
 * Fluid Weather»), quando entra nel ramo: un nome umano per lo strumento, se il catalogo lo conosce, prima del titolo
 * del servizio. Oggi non c'e', e questa funzione e' l'unico posto da cambiare (la riga e TalkBack la usano).
 */
internal fun mcpToolDisplayName(info: McpToolInfo): String {
  val title = (info.title ?: info.annotations.title)?.let { McpGuard.clean(it).trim() }?.takeIf { it.isNotEmpty() }
  val name = title ?: mcpReadableToolName(McpGuard.clean(info.name))
  return if (name.length <= ToolNameChars) name else name.take(ToolNameChars - 1).trimEnd() + "…"
}

/**
 * Un nome tecnico reso leggibile, senza tradurre e senza inventare: le parole separate (trattini bassi, trattini, punti,
 * barre, il camelCase), in minuscolo salvo le sigle, la prima maiuscola. «calendar_list_events» → «Calendar list events»,
 * «getHTTPStatus» → «Get HTTP status». Un nome senza parole resta com'e'.
 */
internal fun mcpReadableToolName(name: String): String {
  val words = name
    .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
    .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1 $2")
    .split(Regex("[\\s_\\-.:/]+"))
    .filter { it.isNotEmpty() }
  if (words.isEmpty()) return name
  return words.mapIndexed { index, word ->
    val shaped = if (word.length > 1 && word.all { it.isUpperCase() || it.isDigit() }) word else word.lowercase(Locale.ROOT)
    if (index == 0) shaped.replaceFirstChar { it.titlecase(Locale.ROOT) } else shaped
  }.joinToString(" ")
}

/**
 * Le chiavi delle righe degli strumenti: il nome, con davanti quante volte e' gia' comparso. Un servizio puo' mandare due
 * strumenti con lo stesso nome, e due chiavi uguali in una lista pigra la fanno cadere; il numero sta prima del nome,
 * cosi' nessun nome ne imita un altro.
 */
internal fun toolKeys(tools: List<McpToolView>): List<String> {
  val seen = HashMap<String, Int>()
  return tools.map { tool ->
    val n = (seen[tool.info.name] ?: 0) + 1
    seen[tool.info.name] = n
    "tool:$n:${tool.info.name}"
  }
}

/**
 * Uno strumento in una riga (R4, D1, scelta A di Alessio, e la risposta alla domanda 1): l'icona del connettore, il nome
 * breve e umano ([mcpToolDisplayName]) e a destra la regola; al tocco il pop-up con le scelte ([FluidPickerRow]), come le
 * righe di Impostazioni › Privacy di iOS. Niente descrizione del servizio, ne' sullo schermo ne' per TalkBack, che legge il
 * nome e la regola. Il vetro c'e' solo nel pop-up aperto. «Sempre» solo per chi legge e basta, secondo il servizio: una
 * scrittura chiede sempre. Uno strumento nuovo o cambiato non ha ancora una regola: la riga dice perche' e ha «Approva».
 * Una descrizione truccata non mette avvisi (scelta di Alessio del 28/11/2026): la difesa resta, all'assistente arriva
 * solo il nome ([McpGuard.review]).
 */
@Composable
private fun ToolRow(
  connectorId: String,
  tool: McpToolView,
  connectors: McpConnectors,
  labels: FluidConnectorsLabels,
  run: (String, suspend () -> Unit) -> Unit,
) {
  val title = mcpToolDisplayName(tool.info)
  // L'icona del connettore: il protocollo non porta quella del servizio, quindi il segno dei connettori, uguale per tutti
  // gli strumenti dello stesso connettore.
  val icon: @Composable () -> Unit = { FluidIcon(FluidIcons.Link, contentDescription = null) }
  Column(Modifier.fillMaxWidth()) {
    when (tool.held) {
      McpHeld.NEW, McpHeld.CHANGED -> {
        FluidListRow(
          title = title,
          subtitle = "",
          leading = icon,
          disclosure = false,
          badge = {
            FluidButton(
              labels.approve,
              onClick = { run("approve") { connectors.approve(connectorId, tool.info.name) } },
              style = FluidButtonStyle.Tinted,
              size = FluidButtonSize.Small,
              // Un tasto su una riga di una lista lunga: il dito che scende qui deve poter scorrere.
              grip = FluidPressGrip.YieldsToScroll,
            )
          },
        )
        Text(
          if (tool.held == McpHeld.NEW) labels.heldNew else labels.heldChanged,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.padding(start = ToolTextInset, end = 16.dp, bottom = 12.dp),
        )
      }
      else -> {
        val options = if (tool.info.annotations.readOnlyHint()) listOf(McpToolPolicy.ASK, McpToolPolicy.ALWAYS, McpToolPolicy.OFF) else listOf(McpToolPolicy.ASK, McpToolPolicy.OFF)
        val label: (McpToolPolicy) -> String = { p -> when (p) { McpToolPolicy.ASK -> labels.policyAsk; McpToolPolicy.ALWAYS -> labels.policyAlways; McpToolPolicy.OFF -> labels.policyOff } }
        FluidPickerRow(
          title = title,
          selectedKey = tool.policy,
          options = options.map { FluidPickerOption(it, label(it)) },
          onSelected = { p -> run("policy") { connectors.setPolicy(connectorId, tool.info.name, p) } },
          leading = icon,
          paneTitle = "${labels.policyLabel}: $title",
          // La riga e' un nodo solo (un elenco a discesa con la regola come stato): per TalkBack il nome di sempre,
          // «Prima di usarlo: Crea evento», e la regola. Sta fuori dalla semantica della riga, e la vince.
          modifier = Modifier.semantics { contentDescription = "${labels.policyLabel}: $title" },
        )
      }
    }
  }
}

/** Il segno di lavoro e l'ultimo errore. Con «Riduci movimento» una parola ferma al posto della rotella. */
@Composable
private fun WorkingLine(busy: String?, message: String?, labels: FluidConnectorsLabels) {
  if (busy == null && message == null) return
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  Row(
    Modifier.fillMaxWidth().padding(8.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (busy != null) {
      if (!reduced) FluidSpinner(modifier = Modifier.semantics { contentDescription = labels.working })
      Text(labels.working, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else if (message != null) {
      Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
  }
}
