package dev.antigravity.fluidengine.ai.mcp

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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationDialog
import dev.antigravity.fluidengine.ui.fluid.FluidPickerOption
import dev.antigravity.fluidengine.ui.fluid.FluidPickerRow
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import kotlinx.coroutines.CancellationException
import java.util.Locale
import kotlinx.coroutines.launch
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler

/**
 * Le parole della pagina «Connettori» (4.0, F9.2): un'app in un'altra lingua le passa tutte. Le frasi spiegano cosa
 * succede con parole di tutti i giorni (niente "MCP", niente "OAuth").
 *
 * **F8.53 · Di serie seguono la lingua del telefono**: italiano su un telefono (o un'app) in italiano, inglese in tutti
 * gli altri casi ([of]). `FluidConnectorsLabels()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidConnectorsLabels(
  val title: String = "Connettori",
  val intro: String = "I connettori collegano l'assistente ai servizi che usi (il calendario, le attività, la casa). " +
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
  val removeConfirm: String = "Togliere il connettore? L'assistente non potrà più usarlo.",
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
  val heldNew: String = "Nuovo: l'assistente non lo usa finché non lo approvi",
  val heldChanged: String = "Cambiato dal servizio: rivedilo e approvalo",
  val approve: String = "Approva",
  /** Dalla R4 la riga di uno strumento non lo mostra (solo il nome e la regola): resta per le app che lo usano. */
  val readOnly: String = "legge e basta, secondo il servizio",
  /** Dalla R4 la riga di uno strumento non lo mostra (solo il nome e la regola): resta per le app che lo usano. */
  val writes: String = "può cambiare dati, secondo il servizio",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidConnectorsLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidConnectorsLabels()` in italiano, [english] in inglese. Di serie la pagina usa quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidConnectorsLabels = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese, tutte: su un telefono che non è in italiano sono quelle di serie. */
    fun english(): FluidConnectorsLabels = FluidConnectorsLabels(
      title = "Connectors",
      intro = "Connectors link the assistant to the services you use (your calendar, your tasks, your home). " +
        "Their tools are used only when needed, and the assistant asks you before doing anything.",
      yours = "Your connectors",
      emptyTitle = "No connectors",
      emptyDetail = "Add one with the service's address or its QR code.",
      add = "Add",
      addHeader = "Add a connector",
      addressLabel = "Service address",
      addressPlaceholder = "https://…",
      addressInvalid = "An https address is needed",
      scanQr = "Scan a QR code",
      scanQrDetail = "The service's QR code carries its address",
      statusNew = "Not connected yet",
      statusReady = "Connected",
      statusSignIn = "Sign-in needed",
      statusError = "Can't be reached",
      tools = { n -> if (n == 1) "1 tool" else "$n tools" },
      signIn = "Sign in",
      signOut = "Sign out",
      refresh = "Refresh",
      remove = "Remove connector",
      removeConfirm = "Remove the connector? The assistant will no longer be able to use it.",
      removeYes = "Remove",
      cancel = "Cancel",
      working = "Working…",
      toolsHeader = "Tools",
      instructionsHeader = "Notes from the service",
      instructionsDetail = "Written by the service: you read them, the assistant never gets them.",
      policyAsk = "Ask",
      policyAlways = "Always",
      policyOff = "Off",
      policyLabel = "Before using it",
      heldNew = "New: the assistant won't use it until you approve it",
      heldChanged = "Changed by the service: review it and approve it",
      approve = "Approve",
      readOnly = "only reads, according to the service",
      writes = "can change data, according to the service",
    )
  }
}

/**
 * La pagina «Connettori» (4.0, F9.2): l'elenco dei connettori, l'aggiunta da indirizzo o da QR, l'accesso
 * con l'account, gli strumenti di ognuno (col nome e la regola: chiedi, sempre, spento), il tasto per toglierlo.
 * Le difese sulle descrizioni ([McpGuard.review]) lavorano in silenzio: nessun avviso sotto uno strumento
 * (scelta di Alessio del 28/11/2026). La pagina e' una [FluidScreen] con i
 * gruppi di righe di sempre e senza fondale, come le impostazioni di iOS (R4, D5): il vetro sta nella barra e
 * nei pop-up.
 *
 * **Gli strumenti** (R4, D1, scelta A di Alessio) sono una riga ciascuno, in una lista pigra: un servizio ne puo'
 * avere fino a [McpClient.MAX_TOOLS], e se ne compongono solo quelli in vista. La riga ha un nome breve e umano
 * ([mcpToolDisplayName]: il titolo del servizio o il nome tecnico reso leggibile), senza icona (R5, scelta B di Alessio
 * del 29/11: come le liste di interruttori di iOS), mai la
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
 *
 * **Dalla R5 (C3).** Finche' la lista non e' letta la pagina non dice «Nessun connettore» e, dopo una ricreazione, resta
 * nel connettore aperto (col suo nome). Le azioni del dettaglio sono righe allineate al testo delle card: «Entra» e
 * «Aggiorna» col colore dell'accento, «Esci» rosso come «Esci» dall'account in iOS (scelta B di Alessio del 29/11);
 * «Togli connettore» e' una riga di testo rosso in fondo, con la conferma che sopravvive alla ricreazione. Gli strumenti
 * non hanno icona. La regola di uno strumento e «Approva» si salvano anche mentre la pagina lavora: sono scritture locali.
 */
@Composable
fun FluidConnectorsPage(
  connectors: McpConnectors,
  onOpenUrl: (String) -> Unit,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  onScanQr: (suspend () -> String?)? = null,
  labels: FluidConnectorsLabels = FluidConnectorsLabels.of(fluidLanguage()),
) {
  // R5 C3 (W3 Opus 2): null finche' la lista non e' letta (il DataStore e i gettoni cifrati). Con un iniziale vuoto il
  // primo fotogramma diceva «Nessun connettore» prima della lista vera, e una ricreazione dentro un connettore passava
  // dalla lista. Finche' e' null la pagina non dice niente e non sceglie fra lista e dettaglio.
  val loaded by remember(connectors) { connectors.views }.collectAsState(initial = null)
  val views = loaded.orEmpty()
  val scope = rememberCoroutineScope()
  var selected by rememberSaveable { mutableStateOf<String?>(null) }
  // Il nome del connettore aperto: dopo una ricreazione il titolo e' gia' quello giusto mentre la lista si legge.
  var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf<String?>(null) }
  var address by rememberSaveable { mutableStateOf("") }
  var addressError by remember { mutableStateOf(false) }
  var message by remember { mutableStateOf<String?>(null) }
  // La conferma di «Togli connettore» e' un modale: sopravvive alla ricreazione, come vuole la regola dei modali.
  var confirmRemove by rememberSaveable { mutableStateOf(false) }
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

  // R5 C3 (W3 Opus 3): la regola di uno strumento e «Approva» sono scritture locali (il DataStore le mette in fila, e
  // l'aggiornamento della lista tiene le regole che trova): non passano dal cancello di [busy], che e' per la rete. Prima
  // una regola scelta mentre «Aggiorna» lavorava si perdeva in silenzio, e cosi' un secondo «Approva».
  fun write(block: suspend () -> Unit) {
    scope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        message = e.message ?: labels.statusError
      }
    }
  }

  val current = views.firstOrNull { it.connector.id == selected }
  // Dopo una ricreazione, con la lista non ancora letta: il dettaglio di prima, non la lista.
  val reopening = loaded == null && selected != null
  SideEffect { current?.connector?.name?.let { if (selectedName != it) selectedName = it } }
  fun close() {
    selected = null
    selectedName = null
    confirmRemove = false
  }
  FluidBackHandler(enabled = current != null || reopening) { close() }

  FluidScreen(
    title = current?.connector?.name ?: if (reopening) selectedName.orEmpty() else labels.title,
    modifier = modifier,
    subtitle = current?.let { statusLine(it, labels) },
    onBack = if (current != null || reopening) ({ close() }) else onBack,
  ) {
    if (reopening) {
      // Dopo una ricreazione, finche' la lista non e' letta: niente, ne' la lista al posto del dettaglio.
    } else if (current == null) {
      item(key = "intro") {
        Text(labels.intro, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
      }
      // Finche' la lista non e' letta c'e' solo la spiegazione: niente «Nessun connettore», e sotto non si sposta niente.
      if (loaded == null) return@FluidScreen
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
            // 16 dp come il testo delle righe delle card sorelle (R5 C3): una riga guida sola per tutta la pagina.
            Text(instructions, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(horizontal = ActionTextInset, vertical = 14.dp))
          }
        }
      }
      // Le azioni del dettaglio, che hanno bisogno di [connectors] e di [onOpenUrl].
      item(key = "actions") {
        DetailActions(current, connectors, labels, busy, onOpenUrl = onOpenUrl) { tag, block -> run(tag, block) }
        WorkingLine(busy, message, labels)
      }
      // Il numero degli strumenti sta gia' nel sottotitolo della pagina («Collegato · 3 strumenti»): qui solo il titolo.
      item(key = "tools-header") { FluidSectionHeader(labels.toolsHeader) }
      // Uno strumento per elemento della lista (R4, D1): con 100 strumenti se ne compongono quelli in vista, non 100.
      val tools = current.tools
      val keys = toolKeys(tools)
      fluidGroupedItems(count = tools.size, key = { index -> keys[index] }) { index ->
        ToolRow(current.connector.id, tools[index], connectors, labels) { block -> write(block) }
      }
      // «Togli connettore» in fondo, una riga di testo rosso nel suo gruppo, come «Rimuovi» nelle Impostazioni di iOS
      // (R5 C3, la scelta per Muse 4 e W4); la conferma e' un avviso al centro, con Annulla.
      item(key = "remove") {
        FluidListGroup(glass = true) {
          ActionRow(labels.remove, MaterialTheme.colorScheme.error, enabled = busy == null) { confirmRemove = true }
        }
      }
    }
  }
  FluidConfirmationDialog(
    visible = confirmRemove && (current != null || reopening),
    onDismissRequest = { confirmRemove = false },
    title = labels.removeConfirm,
    actions = listOf(
      FluidAlertAction(labels.removeYes, onClick = remove@{
        val id = selected ?: return@remove
        run("remove") {
          connectors.remove(id)
          close()
        }
      }, emphasis = FluidAlertAction.Emphasis.Destructive),
    ),
    cancelLabel = labels.cancel,
  )
}

/** Dove comincia il testo delle righe (azioni, strumenti) e delle note: 16 dp, come una [FluidListRow] senza icona. */
private val ActionTextInset = 16.dp

/**
 * Un'azione del dettaglio come riga della lista (R5 C3, Muse 4, W4 Opus 4, W4 Sol 6): il testo comincia dove comincia
 * quello delle card sorelle e tutta la riga si tocca, come «Rimuovi» o «Dimentica questa rete» nelle Impostazioni di iOS.
 * Prima era un `FluidButton` semplice dentro la card, con l'imbottitura del tasto in piu': «Aggiorna» rientrava di 19 dp.
 * Mentre la pagina lavora la riga e' spenta (non si tocca, e TalkBack lo dice).
 */
@Composable
private fun ActionRow(text: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
  FluidListRow(
    title = AnnotatedString(text, SpanStyle(color = if (enabled) color else MaterialTheme.colorScheme.onSurfaceVariant)),
    subtitle = "",
    disclosure = false,
    onClick = if (enabled) onClick else null,
    modifier = Modifier.semantics { if (!enabled) disabled() },
  )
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

/**
 * Le azioni del dettaglio: «Entra» e «Aggiorna» col testo dell'accento, «Esci» rosso (scelta B di Alessio del 29/11, come
 * «Esci» dall'account nelle Impostazioni di iOS), righe d'azione ([ActionRow]) allineate
 * al testo delle card sorelle (R5 C3). «Togli connettore» sta in fondo alla pagina, nel suo gruppo.
 */
@Composable
private fun DetailActions(
  view: McpConnectorView,
  connectors: McpConnectors,
  labels: FluidConnectorsLabels,
  busy: String?,
  onOpenUrl: (String) -> Unit,
  run: (String, suspend () -> Unit) -> Unit,
) {
  val id = view.connector.id
  val accent = MaterialTheme.colorScheme.primary
  val idle = busy == null
  FluidListGroup(glass = true) {
    if (view.signedIn) {
      ActionRow(labels.signOut, MaterialTheme.colorScheme.error, idle) { run("signout") { connectors.signOut(id) } }
      FluidListDivider()
    } else if (view.status == McpConnectorStatus.NEEDS_SIGN_IN) {
      ActionRow(labels.signIn, accent, idle) { run("signin") { onOpenUrl(connectors.beginSignIn(id)) } }
      FluidListDivider()
    }
    ActionRow(labels.refresh, accent, idle) { run("refresh") { connectors.refresh(id) } }
  }
}

/** Quanti caratteri al piu' ha il nome di uno strumento nella sua riga; oltre, i puntini. A occhio, 28/11/2026. */
internal const val ToolNameChars = 48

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
 * **Il catalogo delle frasi di Aria** (`AiStatusPhrases`, R4-pampai-stato) qui non entra (R5 C3): le sue frasi dicono
 * un'azione in corso («Guardo il calendario») e mettono sotto la stessa frase strumenti diversi (elencare, leggere,
 * cercare gli eventi), mentre qui la persona deve distinguerli e sceglierne la regola; e la riga non ha icona (scelta B
 * di Alessio del 29/11, come le liste di interruttori di iOS). Il nome resta quello del servizio, reso leggibile.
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
 * Uno strumento in una riga (R4, D1, scelta A di Alessio, e la risposta alla domanda 1): il nome breve e umano
 * ([mcpToolDisplayName]) e a destra la regola, **senza icona** (R5, scelta B di Alessio del 29/11: come le liste di
 * interruttori di iOS; prima il segno del collegamento, uguale per tutti); al tocco il pop-up con le scelte ([FluidPickerRow]), come le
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
  write: (suspend () -> Unit) -> Unit,
) {
  val title = mcpToolDisplayName(tool.info)
  Column(Modifier.fillMaxWidth()) {
    when (tool.held) {
      McpHeld.NEW, McpHeld.CHANGED -> {
        FluidListRow(
          title = title,
          subtitle = "",
          disclosure = false,
          badge = {
            FluidButton(
              labels.approve,
              onClick = { write { connectors.approve(connectorId, tool.info.name) } },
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
          modifier = Modifier.padding(start = ActionTextInset, end = 16.dp, bottom = 12.dp),
        )
      }
      else -> {
        val options = if (tool.info.annotations.readOnlyHint()) listOf(McpToolPolicy.ASK, McpToolPolicy.ALWAYS, McpToolPolicy.OFF) else listOf(McpToolPolicy.ASK, McpToolPolicy.OFF)
        val label: (McpToolPolicy) -> String = { p -> when (p) { McpToolPolicy.ASK -> labels.policyAsk; McpToolPolicy.ALWAYS -> labels.policyAlways; McpToolPolicy.OFF -> labels.policyOff } }
        FluidPickerRow(
          title = title,
          selectedKey = tool.policy,
          options = options.map { FluidPickerOption(it, label(it)) },
          onSelected = { p -> write { connectors.setPolicy(connectorId, tool.info.name, p) } },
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
