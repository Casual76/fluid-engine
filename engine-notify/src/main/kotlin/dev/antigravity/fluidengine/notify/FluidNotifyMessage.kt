package dev.antigravity.fluidengine.notify

import androidx.core.graphics.drawable.IconCompat
import dev.antigravity.fluidengine.foundation.FluidLanguage

// F8.19 · `notifiche-di-sistema`: una notifica vera di Android, descritta con dati e non con un builder. Le azioni e le
// risposte non portano funzioni (una notifica sopravvive al processo dell'app): portano una chiave, e il tocco arriva
// all'app come [FluidNotifyEvent], al gestore dato in `FluidNotifyConfig.onEvent`.

/**
 * Un tasto di una notifica: [label] è la scritta e il nome per TalkBack, [key] arriva all'app nell'evento.
 *
 * @param opensApp vero se il tasto porta nell'app («Apri», «Rispondi» con l'app), falso se lavora in sottofondo
 *   («Segna come letto»).
 */
class FluidNotifyAction(val label: String, val key: String, val opensApp: Boolean = false) {
  override fun equals(other: Any?): Boolean =
    other is FluidNotifyAction && other.label == label && other.key == key && other.opensApp == opensApp
  override fun hashCode(): Int = 31 * label.hashCode() + key.hashCode()
  override fun toString(): String = "FluidNotifyAction($key)"
}

/**
 * La risposta rapida (`RemoteInput`): si scrive dalla notifica, senza aprire l'app. Il testo arriva all'app in
 * [FluidNotifyEvent.Reply]; poi la notifica se ne va, come su iOS dopo una risposta dal banner.
 *
 * @param label la scritta del tasto («Rispondi»).
 * @param hint il segnaposto del campo («Scrivi ad Alessio»).
 * @param choices le risposte pronte, o vuoto.
 *
 * Di serie (F8.53) [label] e [hint] seguono la lingua del processo ([FluidLanguage.current]): «Rispondi» e «Scrivi una
 * risposta» in italiano, «Reply» e «Write a reply» nelle altre lingue.
 */
class FluidNotifyReply(
  val label: String = FluidLanguage.current.pick("Rispondi", "Reply"),
  val hint: String = FluidLanguage.current.pick("Scrivi una risposta", "Write a reply"),
  val choices: List<String> = emptyList(),
) {
  override fun equals(other: Any?): Boolean =
    other is FluidNotifyReply && other.label == label && other.hint == hint && other.choices == choices
  override fun hashCode(): Int = 31 * (31 * label.hashCode() + hint.hashCode()) + choices.hashCode()
}

/**
 * Una notifica dell'app.
 *
 * @param id l'identità: la stessa `id` aggiorna la notifica invece di aggiungerne una.
 * @param channel l'id del canale (dichiarato in `FluidNotifyConfig.channels`).
 * @param title il titolo («Matematica: 8»).
 * @param text il testo, o null.
 * @param thread il filo: le notifiche dello stesso filo si raccolgono sotto una sola («3 nuovi voti», con la frase del
 *   canale), e le seguenti di una raffica arrivano in silenzio. Null: da sola.
 * @param open l'indirizzo da aprire al tocco (un indirizzo di pagina di F8.12, `https://…` o lo schema dell'app); di
 *   serie l'app. Un indirizzo che nessuna attività dell'app apre va al browser se è `http`/`https`, altrimenti apre l'app.
 * @param actions i tasti (Android ne mostra tre, la risposta compresa).
 * @param reply la risposta rapida, o null.
 * @param person chi la manda («Alessio»): diventa una **conversazione** di Android (`MessagingStyle`, `CATEGORY_MESSAGE` e
 *   una scorciatoia dinamica di lunga vita per quella persona, `setShortcutId`): sta nella sezione «Conversazioni» e
 *   l'utente la può rendere prioritaria, anche per Non disturbare. La persona compare anche nel menu dell'icona dell'app,
 *   finché la conversazione ha notifiche a schermo; al più `getMaxShortcutCountPerActivity` scorciatoie in tutto (esce la
 *   conversazione usata meno di recente, mai una scorciatoia dell'app).
 * @param timeMillis l'ora dell'evento (sull'orologio di parete).
 * @param urgent vero per farla arrivare subito anche col riepilogo acceso; null lo lascia al canale.
 * @param sensitive vero per nasconderne titolo e testo a telefono bloccato, quando l'utente ha scelto di nascondere i
 *   contenuti sensibili (in Android «Mostra contenuti sensibili solo da sbloccato», come «Mostra anteprime: Quando
 *   sbloccato» di iOS): si vede il nome del canale. Anche i riassunti del filo e del riepilogo non la ripetono.
 * @param personIcon l'immagine del mittente. Un [IconCompat] da bitmap, risorsa, Icon di Android o URI locale leggibile
 *   da Android. Senza [person] è l'icona grande della notifica. Null lascia il simbolo di serie di Android. Il riepilogo
 *   conserva l'immagine finché vive il processo.
 * @param conversationKey l'identificatore stabile e non vuoto della conversazione, unico nell'app. Usarlo con [person]
 *   e riusarlo anche quando cambia il nome o riparte l'app. Null conserva l'identità di serie, ricavata dal nome.
 * @param onlyAlertOnce vero per suonare o vibrare solo alla prima pubblicazione di questa notifica e non sugli
 *   aggiornamenti con la stessa [id] (`NotificationCompat.Builder.setOnlyAlertOnce(true)`).
 */
data class FluidNotifyMessage(
  val id: String,
  val channel: String,
  val title: String,
  val text: String? = null,
  val thread: String? = null,
  val open: String? = null,
  val actions: List<FluidNotifyAction> = emptyList(),
  val reply: FluidNotifyReply? = null,
  val person: String? = null,
  val timeMillis: Long = System.currentTimeMillis(),
  val urgent: Boolean? = null,
  val sensitive: Boolean = false,
  val personIcon: IconCompat? = null,
  val conversationKey: String? = null,
  val onlyAlertOnce: Boolean = false,
) {
  init {
    require(id.isNotBlank()) { "una notifica ha un id" }
    require(title.isNotBlank()) { "una notifica ha un titolo" }
    require(conversationKey == null || conversationKey.isNotBlank()) { "la chiave della conversazione non può essere vuota" }
  }

  // Mantiene le firme JVM già usate dalle app compilate prima dei campi nuovi.
  @Deprecated("Usa il costruttore con personIcon, conversationKey e onlyAlertOnce.", level = DeprecationLevel.HIDDEN)
  constructor(
    id: String,
    channel: String,
    title: String,
    text: String? = null,
    thread: String? = null,
    open: String? = null,
    actions: List<FluidNotifyAction> = emptyList(),
    reply: FluidNotifyReply? = null,
    person: String? = null,
    timeMillis: Long = System.currentTimeMillis(),
    urgent: Boolean? = null,
    sensitive: Boolean = false,
  ) : this(id, channel, title, text, thread, open, actions, reply, person, timeMillis, urgent, sensitive, null, null, false)

  @Deprecated("Usa il costruttore con onlyAlertOnce.", level = DeprecationLevel.HIDDEN)
  constructor(
    id: String,
    channel: String,
    title: String,
    text: String? = null,
    thread: String? = null,
    open: String? = null,
    actions: List<FluidNotifyAction> = emptyList(),
    reply: FluidNotifyReply? = null,
    person: String? = null,
    timeMillis: Long = System.currentTimeMillis(),
    urgent: Boolean? = null,
    sensitive: Boolean = false,
    personIcon: IconCompat? = null,
    conversationKey: String? = null,
  ) : this(id, channel, title, text, thread, open, actions, reply, person, timeMillis, urgent, sensitive, personIcon, conversationKey, false)

  @Deprecated("Usa copy con personIcon, conversationKey e onlyAlertOnce.", level = DeprecationLevel.HIDDEN)
  fun copy(
    id: String = this.id,
    channel: String = this.channel,
    title: String = this.title,
    text: String? = this.text,
    thread: String? = this.thread,
    open: String? = this.open,
    actions: List<FluidNotifyAction> = this.actions,
    reply: FluidNotifyReply? = this.reply,
    person: String? = this.person,
    timeMillis: Long = this.timeMillis,
    urgent: Boolean? = this.urgent,
    sensitive: Boolean = this.sensitive,
  ): FluidNotifyMessage = FluidNotifyMessage(
    id, channel, title, text, thread, open, actions, reply, person, timeMillis, urgent, sensitive, personIcon, conversationKey, onlyAlertOnce,
  )

  @Deprecated("Usa copy con onlyAlertOnce.", level = DeprecationLevel.HIDDEN)
  fun copy(
    id: String = this.id,
    channel: String = this.channel,
    title: String = this.title,
    text: String? = this.text,
    thread: String? = this.thread,
    open: String? = this.open,
    actions: List<FluidNotifyAction> = this.actions,
    reply: FluidNotifyReply? = this.reply,
    person: String? = this.person,
    timeMillis: Long = this.timeMillis,
    urgent: Boolean? = this.urgent,
    sensitive: Boolean = this.sensitive,
    personIcon: IconCompat? = this.personIcon,
    conversationKey: String? = this.conversationKey,
  ): FluidNotifyMessage = FluidNotifyMessage(
    id, channel, title, text, thread, open, actions, reply, person, timeMillis, urgent, sensitive, personIcon, conversationKey, onlyAlertOnce,
  )
}

/**
 * Cosa ha fatto l'utente con una notifica dell'engine. Arriva al gestore `FluidNotifyConfig.onEvent`, sul thread
 * principale, anche quando il tocco fa ripartire l'app (il gestore si dichiara nell'`Application`).
 *
 * Non è una classe `sealed` di proposito (regola 3.11): gli eventi nuovi non romperanno i `when` delle app, che finiscono
 * con un `else`.
 */
abstract class FluidNotifyEvent internal constructor() {
  /** Un tasto [key] della notifica [messageId]. */
  class Action(val messageId: String, val key: String) : FluidNotifyEvent() {
    override fun toString(): String = "Action($messageId, $key)"
  }

  /** La risposta rapida [text] alla notifica [messageId]. */
  class Reply(val messageId: String, val text: String) : FluidNotifyEvent() {
    override fun toString(): String = "Reply($messageId, ${text.length} caratteri)"
  }

  /** Il promemoria [reminderId] è arrivato ed è stato mostrato. */
  class ReminderDelivered(val reminderId: String, val scheduledMillis: Long, val deliveredMillis: Long) : FluidNotifyEvent() {
    override fun toString(): String = "ReminderDelivered($reminderId)"
  }

  /** Il tasto [key] del promemoria [reminderId]. */
  class ReminderAction(val reminderId: String, val key: String) : FluidNotifyEvent() {
    override fun toString(): String = "ReminderAction($reminderId, $key)"
  }

  /** L'utente ha smesso di seguire l'attività [liveId] di un'altra persona («Smetti di seguire»). */
  class Unfollowed(val liveId: String) : FluidNotifyEvent() {
    override fun toString(): String = "Unfollowed($liveId)"
  }

  /** L'utente ha tolto la notifica dell'attività [liveId]: l'engine non la ripropone finché l'attività dura. */
  class LiveDismissed(val liveId: String) : FluidNotifyEvent() {
    override fun toString(): String = "LiveDismissed($liveId)"
  }
}
