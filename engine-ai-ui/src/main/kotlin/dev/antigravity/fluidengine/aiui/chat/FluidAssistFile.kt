package dev.antigravity.fluidengine.aiui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.R
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.SwapHoriz
import dev.antigravity.fluidengine.ui.theme.FluidCard
import java.text.DecimalFormatSymbols
import java.util.Locale

// F9.13 · I pezzi di interfaccia del file ad Aria (§ 17 della bozza di F9.13): «Cosa vede Aria», la pillola delle pagine,
// l'avviso degli strumenti nelle chat dei file in PampAI, la proposta quando il modello cambia. Senza `engine-ai-bridge`:
// prendono numeri e parole semplici (l'app li prende dalle capacita' annunciate da PampAI, mai scritti a mano).

/**
 * Cosa sa «Cosa vede Aria» del file (§ 7): il nome, il peso (null: non si sa), se va **cosi' com'e'** ([original]) o come
 * testo, se e' una foto, le pagine di un PDF ([pages] di [pageCount]), i caratteri del testo che Aria legge
 * ([textChars]), il segno di costo (`free`, `low`, `medium`, `high`), i giorni della copia dall'ultima domanda.
 */
data class FluidAssistFileFacts(
  val name: String,
  val sizeBytes: Long?,
  val original: Boolean,
  val photo: Boolean = false,
  val pdf: Boolean = false,
  val pages: IntRange? = null,
  val pageCount: Int? = null,
  val textChars: Int? = null,
  val cost: String? = null,
  val keepDays: Int = 30,
)

/**
 * Le parole dei pezzi del file.
 *
 * **F8.53 · Di serie seguono la lingua del telefono**: italiano su un telefono (o un'app) in italiano, inglese in tutti
 * gli altri casi ([of]). `FluidAssistFileStrings()` resta l'italiano, [english] l'inglese.
 */
data class FluidAssistFileStrings(
  val title: String = "Cosa vede Aria",
  val weightUnknown: String = "peso non noto",
  val readsPdf: String = "Aria legge il PDF, immagini comprese",
  val readsPhoto: String = "Aria guarda la foto",
  val readsOriginal: String = "Aria legge il file così com'è",
  val readsText: String = "Aria legge il testo del file",
  /** «pagine %1$d–%2$d di %3$d». */
  val pages: String = "pagine %1\$d–%2\$d di %3\$d",
  /** «fino a %1$s caratteri». */
  val chars: String = "fino a %1\$s caratteri",
  val everyQuestion: String = "A ogni domanda il file torna ad Aria",
  val costFree: String = "con il modello di adesso è gratis",
  val costLow: String = "con il modello di adesso costa poco",
  val costMedium: String = "con il modello di adesso costa il giusto",
  val costHigh: String = "con il modello di adesso costa parecchio",
  val provider: String = "Il file va al tuo fornitore di IA, con la tua chiave.",
  /** «In PampAI la chat resta finché non la togli, la copia del file fino a %1$d giorni dopo l'ultima domanda.» */
  val keep: String = "In PampAI la chat resta finché non la togli, la copia del file fino a %1\$d giorni dopo l'ultima domanda.",
  val toolsOff: String = "In PampAI, in questa chat, gli strumenti partono spenti.",
  val nothingElse: String = "Aria non vede altre cartelle né altri file.",
  /** La pillola delle pagine: «Pagine %1$d–%2$d · cambia». */
  val pagesPill: String = "Pagine %1\$d–%2\$d",
  val change: String = "cambia",
  /** TalkBack: «Pagine 1–40 di 120, mandate ad Aria». */
  val pagesPillDescription: String = "Pagine %1\$d–%2\$d di %3\$d, mandate ad Aria",
  val toolsNoticeOff: String = "Questa chat ha un file arrivato da %1\$s. Un file può contenere istruzioni nascoste. Per questo qui gli strumenti sono spenti.",
  val toolsNoticeOn: String = "Gli strumenti sono accesi: prima di fare qualcosa o di mandare dati fuori dal telefono, Aria ti chiede sempre conferma.",
  val toolsOn: String = "Accendi gli strumenti",
  val toolsOffAction: String = "Spegni",
  val switchNamed: String = "%1\$s non legge questo PDF così com'è",
  val switchNamedPhoto: String = "%1\$s non guarda le foto",
  val switchNamedPages: String = "%1\$s legge al più %2\$d pagine",
  val switchAnonymous: String = "Il modello scelto adesso in PampAI non legge questo file così com'è",
  val switchAnonymousPhoto: String = "Il modello scelto in PampAI non guarda le foto",
  val switchAnonymousPages: String = "Aria può leggere al più %1\$d pagine con il modello scelto",
  val backTo: String = "Torna a %1\$s",
  val asTextHint: String = "Per mandarlo come testo, chiedi da %1\$s",
  val pagesHint: String = "Per scegliere meno pagine, chiedi da %1\$s",
  val sendAsText: String = "Mandalo come testo",
  val choosePages: String = "Scegli le pagine",
  val openPampai: String = "Apri PampAI",
  /**
   * F8.53 · La Locale dei numeri nelle righe, la stessa delle parole: «1,8 MB» e «fino a 120.000 caratteri» in italiano,
   * «1.8 MB» e «up to 120,000 characters» in [english]. Prima si indovinava dalla frase di [weightUnknown]; un'app
   * tradotta mette la sua.
   */
  val numberLocale: Locale = Locale.ITALIAN,
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidAssistFileStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidAssistFileStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidAssistFileStrings = ByLanguage.of(language)

    fun english(): FluidAssistFileStrings = FluidAssistFileStrings(
      title = "What Aria sees",
      weightUnknown = "size unknown",
      readsPdf = "Aria reads the PDF, images included",
      readsPhoto = "Aria looks at the photo",
      readsOriginal = "Aria reads the file as it is",
      readsText = "Aria reads the text of the file",
      pages = "pages %1\$d–%2\$d of %3\$d",
      chars = "up to %1\$s characters",
      everyQuestion = "The file goes back to Aria with every question",
      costFree = "with the current model it's free",
      costLow = "with the current model it costs little",
      costMedium = "with the current model it costs a fair amount",
      costHigh = "with the current model it costs a lot",
      provider = "The file goes to your AI provider, with your key.",
      keep = "In PampAI the chat stays until you remove it, the copy of the file until %1\$d days after the last question.",
      toolsOff = "In PampAI, in this chat, tools start switched off.",
      nothingElse = "Aria doesn't see other folders or other files.",
      pagesPill = "Pages %1\$d–%2\$d",
      change = "change",
      pagesPillDescription = "Pages %1\$d–%2\$d of %3\$d, sent to Aria",
      toolsNoticeOff = "This chat has a file that came from %1\$s. A file can hold hidden instructions. That's why tools are off here.",
      toolsNoticeOn = "Tools are on: before doing something or sending data off the phone, Aria always asks you to confirm.",
      toolsOn = "Turn tools on",
      toolsOffAction = "Turn off",
      switchNamed = "%1\$s can't read this PDF as it is",
      switchNamedPhoto = "%1\$s doesn't look at photos",
      switchNamedPages = "%1\$s reads at most %2\$d pages",
      switchAnonymous = "The model now chosen in PampAI can't read this file as it is",
      switchAnonymousPhoto = "The model chosen in PampAI doesn't look at photos",
      switchAnonymousPages = "Aria can read at most %1\$d pages with the chosen model",
      backTo = "Back to %1\$s",
      asTextHint = "To send it as text, ask from %1\$s",
      pagesHint = "To choose fewer pages, ask from %1\$s",
      sendAsText = "Send it as text",
      choosePages = "Choose the pages",
      openPampai = "Open PampAI",
      numberLocale = Locale.ENGLISH,
    )
  }
}

private fun String.f(vararg args: Any): String = String.format(Locale.ROOT, this, *args)

/**
 * Il peso a parole: «1,8 MB», «300 KB» (un MB e' 1024 × 1024 byte, come le capacita'). La virgola dei decimali e' quella
 * di [FluidAssistFileStrings.numberLocale] (F8.53).
 */
internal fun fluidFileWeight(bytes: Long?, strings: FluidAssistFileStrings): String {
  bytes ?: return strings.weightUnknown
  val decimal = DecimalFormatSymbols.getInstance(strings.numberLocale).decimalSeparator
  fun fmt(v: Double, unit: String): String {
    val r = Math.round(v * 10.0) / 10.0
    val s = if (r == Math.floor(r)) r.toLong().toString() else r.toString().replace('.', decimal)
    return "$s $unit"
  }
  return when {
    bytes >= 1024L * 1024 -> fmt(bytes / (1024.0 * 1024.0), "MB")
    bytes >= 1024L -> fmt(bytes / 1024.0, "KB")
    else -> "$bytes B"
  }
}

/**
 * Le righe di «Cosa vede Aria», nell'ordine del § 7; le stesse che legge TalkBack. Di serie (F8.53) con le parole della
 * lingua del processo ([FluidLanguage.current]); [FluidAssistFileDisclosure] le passa le sue.
 */
fun fluidAssistFileLines(facts: FluidAssistFileFacts, strings: FluidAssistFileStrings = FluidAssistFileStrings.of(FluidLanguage.current)): List<String> = buildList {
  add("${facts.name} · ${fluidFileWeight(facts.sizeBytes, strings)}")
  val form = when {
    facts.original && facts.photo -> strings.readsPhoto
    facts.original && facts.pdf -> strings.readsPdf
    facts.original -> strings.readsOriginal
    else -> strings.readsText
  }
  val part = listOfNotNull(
    facts.pages?.let { p -> facts.pageCount?.let { strings.pages.f(p.first, p.last, it) } },
    facts.textChars?.takeIf { !facts.original }?.let { strings.chars.f(String.format(strings.numberLocale, "%,d", it)) },
  )
  add((listOf(form) + part).joinToString(", ") + ".")
  val cost = when (facts.cost) {
    "free" -> strings.costFree
    "low" -> strings.costLow
    "medium" -> strings.costMedium
    "high" -> strings.costHigh
    else -> null
  }
  add(strings.everyQuestion + (cost?.let { ": $it." } ?: "."))
  add(strings.provider)
  add(strings.keep.f(facts.keepDays))
  add(strings.toolsOff)
  add(strings.nothingElse)
}

/**
 * «Cosa vede Aria» (§ 7 della bozza): quale file e quanto pesa, la forma e le pagine, il costo a parole, che va al
 * fornitore, quanto resta in PampAI, che in PampAI gli strumenti partono spenti, che Aria non vede altro. Un nodo solo
 * per TalkBack, con tutto il testo. Le righe sono [fluidAssistFileLines].
 */
@Composable
fun FluidAssistFileDisclosure(
  facts: FluidAssistFileFacts,
  modifier: Modifier = Modifier,
  strings: FluidAssistFileStrings = FluidAssistFileStrings.of(fluidLanguage()),
  glass: Boolean = false,
) {
  val lines = fluidAssistFileLines(facts, strings)
  FluidCard(modifier = modifier.semantics(mergeDescendants = true) { contentDescription = strings.title + ". " + lines.joinToString(" ") }, glass = glass) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
      FluidIcon(FluidIcons.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(strings.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        lines.forEachIndexed { i, line ->
          Text(line, style = if (i == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
        }
      }
    }
  }
}

/**
 * La pillola delle pagine nel campo piccolo (§ 6): «Pagine 1–40 · cambia». Un tocco apre il foglio delle pagine
 * dell'app ([onChange]), che non lascia sceglierne piu' di quelle che il modello legge. Un nodo per TalkBack con
 * l'azione «cambia».
 */
@Composable
fun FluidAssistPagesPill(
  pages: IntRange,
  pageCount: Int,
  onChange: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAssistFileStrings = FluidAssistFileStrings.of(fluidLanguage()),
) {
  val description = strings.pagesPillDescription.f(pages.first, pages.last, pageCount)
  Row(
    modifier = modifier
      .heightIn(min = 40.dp)
      .fluidPressable(onClick = onChange, role = Role.Button, haptic = null)
      .semantics(mergeDescendants = true) {
        contentDescription = description
        role = Role.Button
        onClick(label = strings.change) { onChange(); true }
      }
      .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    FluidIcon(FluidIcons.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
    Text(strings.pagesPill.f(pages.first, pages.last), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    Text("· " + strings.change, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
  }
}

/**
 * L'avviso fisso in cima a una chat nata da un file, in PampAI (§ 10.2): spenti di serie, con **Accendi gli
 * strumenti**; accesi, la frase delle conferme e **Spegni**. Valgono per quella chat. Un nodo per TalkBack con l'azione.
 */
@Composable
fun FluidAssistToolsNotice(
  appName: String,
  toolsOn: Boolean,
  onToolsChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidAssistFileStrings = FluidAssistFileStrings.of(fluidLanguage()),
  glass: Boolean = false,
) {
  val text = if (toolsOn) strings.toolsNoticeOn else strings.toolsNoticeOff.f(appName)
  val action = if (toolsOn) strings.toolsOffAction else strings.toolsOn
  FluidCard(
    modifier = modifier.semantics(mergeDescendants = true) {
      contentDescription = text
      liveRegion = LiveRegionMode.Polite
      customActions = listOf(CustomAccessibilityAction(action) { onToolsChange(!toolsOn); true })
    },
    glass = glass,
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
      FluidIcon(FluidIcons.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        FluidPillAction(icon = if (toolsOn) FluidIcons.Close else FluidIcons.Check, label = action, onClick = { onToolsChange(!toolsOn) })
      }
    }
  }
}

/** Perche' il modello di adesso non legge la chat (§ 4.4): l'originale di un documento, una foto, troppe pagine. */
enum class FluidAssistSwitchReason { NeedsText, NoReader, Pages }

/**
 * La proposta quando il modello cambia a meta' chat (§ 4.4, 22 bis.3). **Con il nome** ([modelName], in PampAI):
 * «<modello> non legge questo PDF così com'è», con **Torna a <modello di prima>** ([onBack]) e la riga per chiedere
 * dall'app ([appName]). **Senza il nome** (dal visore: le app non ricevono nomi di modelli): la frase di Aria, con
 * **Mandalo come testo** ([onSendAsText]) o **Scegli le pagine** ([onChoosePages]) e **Apri PampAI** ([onOpenPampai]).
 * Un nodo per TalkBack con le azioni.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FluidAssistFileModelSwitch(
  reason: FluidAssistSwitchReason,
  modifier: Modifier = Modifier,
  modelName: String? = null,
  previousModel: String? = null,
  appName: String? = null,
  pageLimit: Int? = null,
  onBack: (() -> Unit)? = null,
  onSendAsText: (() -> Unit)? = null,
  onChoosePages: (() -> Unit)? = null,
  onOpenPampai: (() -> Unit)? = null,
  strings: FluidAssistFileStrings = FluidAssistFileStrings.of(fluidLanguage()),
  glass: Boolean = false,
) {
  val named = modelName != null
  val title = when (reason) {
    FluidAssistSwitchReason.NeedsText -> if (named) strings.switchNamed.f(modelName!!) else strings.switchAnonymous
    FluidAssistSwitchReason.NoReader -> if (named) strings.switchNamedPhoto.f(modelName!!) else strings.switchAnonymousPhoto
    FluidAssistSwitchReason.Pages -> if (named) strings.switchNamedPages.f(modelName!!, pageLimit ?: 0) else strings.switchAnonymousPages.f(pageLimit ?: 0)
  }
  val hint = if (named && appName != null) when (reason) {
    FluidAssistSwitchReason.NeedsText -> strings.asTextHint.f(appName)
    FluidAssistSwitchReason.Pages -> strings.pagesHint.f(appName)
    FluidAssistSwitchReason.NoReader -> null
  } else null
  // «Apri PampAI» porta il segno di Aria in un colore solo, non le stelline generiche (review di Aria, 30/11/2026):
  // accanto alla Perla il segno dell'assistente è il suo.
  val ariaMark = ImageVector.vectorResource(R.drawable.fluid_aria_mark_mono)
  val actions = buildList {
    if (named) {
      if (previousModel != null && onBack != null) add(Triple(strings.backTo.f(previousModel), FluidIcons.SwapHoriz, onBack))
    } else {
      if (reason == FluidAssistSwitchReason.NeedsText && onSendAsText != null) add(Triple(strings.sendAsText, FluidIcons.Description, onSendAsText))
      if (reason == FluidAssistSwitchReason.Pages && onChoosePages != null) add(Triple(strings.choosePages, FluidIcons.Edit, onChoosePages))
      if (onOpenPampai != null) add(Triple(strings.openPampai, ariaMark, onOpenPampai))
    }
  }
  FluidCard(
    modifier = modifier.semantics(mergeDescendants = true) {
      contentDescription = listOfNotNull(title, hint).joinToString(". ")
      liveRegion = LiveRegionMode.Polite
      customActions = actions.map { (label, _, run) -> CustomAccessibilityAction(label) { run(); true } }
    },
    glass = glass,
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
      FluidIcon(FluidIcons.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (actions.isNotEmpty()) {
          FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            actions.forEach { (label, icon, run) -> FluidPillAction(icon = icon, label = label, onClick = run) }
          }
        }
      }
    }
  }
}
