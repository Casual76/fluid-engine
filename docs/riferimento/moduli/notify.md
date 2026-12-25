<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/notify.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-notify

Notifiche, promemoria e attività fuori dall'app (F8.19, idee `attivita-fuori-dall-app`, `notifiche-di-sistema`,
`promemoria-affidabili`). Pacchetto `dev.antigravity.fluidengine.notify`. **Opt-in**, senza interfaccia Compose, sopra
`engine-foundation` e `androidx.core` (niente WorkManager: riepilogo e promemoria passano da `AlarmManager`). Le pagine
(impostazioni delle notifiche, «Cosa succederà», «Le notifiche non arrivano?») e il ponte con la pillola di attività stanno
in `engine-ui`; i due moduli si parlano coi tipi puri di `engine-foundation` (`foundation.live`, `foundation.notify`).

Le notifiche **dentro** l'app (la card che scende) sono un'altra cosa: `FluidNotificationHost`, scheda
[notifiche](../componenti/notifiche.md). Qui ci sono le notifiche **vere** di Android.

Riferimenti Apple: ActivityKit (Live Activity e Dynamic Island), il livello d'interruzione di `UNNotificationContent`, il
Riepilogo programmato e le Full immersion, `UNCalendarNotificationTrigger`.

Catalogo completo delle firme: [`../api/notify.md`](../api/notify.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| installare il modulo (canali, gestore dei tocchi) | `FluidNotify.install(this, FluidNotifyConfig(channels = …, onEvent = …))` nell'`Application.onCreate` |
| un canale con parole comuni | `FluidNotifyChannel("voti", "Voti nuovi", "Quando la scuola pubblica un voto", FluidNotifyImportance.Urgent, summary = { "$it nuovi voti" })` |
| togliere il gruppo di canali di un account | `FluidNotify.get(context).removeChannelGroup(groupId)` |
| una notifica | `FluidNotify.get(context).post(FluidNotifyMessage(id, canale, titolo, testo))`, da un filo qualsiasi |
| sapere se un messaggio è ancora a schermo (per non rimettere un avviso che l'utente ha tolto) | `FluidNotify.get(context).isShowing(messageId)` (R37 · FT-03): vero se `post` l'ha pubblicato e nessuno l'ha tolto; falso se l'ha tolto `cancel`, l'utente o Android |
| una notifica che a telefono bloccato non si legge | `sensitive = true`: vale quando l'utente nasconde i contenuti sensibili, come «Mostra anteprime: Quando sbloccato» di iOS |
| raccogliere più notifiche («3 nuovi voti» invece di tre sveglie) | lo stesso `thread`: suona la prima, le altre della raffica arrivano in silenzio sotto il riassunto |
| la risposta rapida | `reply = FluidNotifyReply(hint = "Scrivi ad Alessio")`; il testo arriva in `FluidNotifyEvent.Reply` |
| una notifica da una persona («Alessio ti ha condiviso una lista») | `person = "Alessio"`, sul canale delle persone (`category = CATEGORY_MESSAGE`). Facoltativi `personIcon` e `conversationKey` |
| il riepilogo a orari scelti | lo accende l'utente nella pagina delle impostazioni: **di serie tutto arriva subito** |
| un'attività lunga che continua fuori dall'app (la pillola) | `activities.mirrorOutside(FluidNotify.get(this).liveUpdates.whenOutside, MainScope())` di engine-ui, una volta; poi solo la pillola |
| il Live Update di un servizio in primo piano (Transit) | `startForeground(id, live.foreground(update, id))`, poi `live.publish(update)` e `live.finish(id, esito)` |
| un promemoria | `FluidReminders.get(context).schedule(id, FluidReminderTime.local(…), FluidReminderContent(…))`, anche a ogni avvio dell'app: ciò che è già arrivato non suona di nuovo |
| un promemoria ogni giorno | `repeat = FluidRecurrenceRule(FluidRecurrenceFrequency.Daily)` (la regola di F8.8) |
| la pagina delle impostazioni, «Cosa succederà», «Le notifiche non arrivano?» | `FluidNotificationSettingsPage`, `FluidUpcomingRemindersPage`, `FluidNotificationHealthPage` di engine-ui con `FluidNotify.get(context).center` |
| chiedere il permesso delle notifiche | dal tasto che ne ha bisogno: `rememberFluidPermission(FluidPermission.Notifications, …)` (F8.11); le pagine lo fanno da sole |
| provare | `testing.FluidNotifyTesting` (`reset`, `setOutside`, `postCount`) |

## Installare e i permessi

```kotlin
class App : Application() {
  val activities = FluidActivityHostState()

  override fun onCreate() {
    super.onCreate()
    FluidNotify.install(this, FluidNotifyConfig(channels = listOf(Voti, Circolari, DaPersone), smallIcon = R.drawable.ic_stat, onEvent = ::onNotify))
    activities.mirrorOutside(FluidNotify.get(this).liveUpdates.whenOutside, MainScope())
  }
}
```

`install` va fatto nell'`Application`: un tocco su un tasto o un promemoria che scade possono far ripartire l'app, e il
gestore deve esserci. Crea i canali, rimette promemoria e riepilogo, e comincia a seguire l'app dentro e fuori.

Il manifest del modulo porta solo permessi **normali**: `RECEIVE_BOOT_COMPLETED` (il ricevitore del ripristino è spento
finché non c'è un promemoria o un riepilogo in attesa) e `POST_PROMOTED_NOTIFICATIONS` (i Live Update; l'utente li spegne nelle impostazioni). L'app
dichiara quelli che l'utente concede, quando li usa:

| permesso | quando | se manca |
|---|---|---|
| `POST_NOTIFICATIONS` | da Android 13, si chiede dal tasto (`rememberFluidPermission`) | niente notifiche; `post` dice `NotificationsOff`; la pagina lo dice |
| `SCHEDULE_EXACT_ALARM` | i promemoria al minuto, da Android 12 (da Android 13 non è concesso di serie) | il promemoria arriva entro 10 minuti; «Cosa succederà» lo dice; «Le notifiche non arrivano?» porta a «Sveglie e promemoria» |
| `USE_EXACT_ALARM` | solo per sveglie e calendari (politica di Google Play) | — |

## Canali e notifiche

**I canali** hanno parole comuni: il nome dice cosa arriva («Voti nuovi»), la descrizione quando. L'importanza
(`FluidNotifyImportance`) vale alla prima creazione; dopo decide l'utente, e l'engine non la cambia mai:

| importanza | Android | come iOS |
|---|---|---|
| `Urgent` | `IMPORTANCE_HIGH`: in alto e suona | time-sensitive |
| `Normal` | `IMPORTANCE_DEFAULT`: suona | active |
| `Quiet` | `IMPORTANCE_LOW`: in silenzio, icona nella barra | passive |
| `Silent` | `IMPORTANCE_MIN`: solo nel centro notifiche (mai per un Live Update) | — |

L'engine aggiunge di serie tre canali suoi: «Attività in corso» (`fluid.live`, in silenzio, senza pallino), «Promemoria»
(`fluid.reminders`, urgente) e «Riepilogo» (`fluid.digest`). Con `FluidNotifyConfig(..., liveOnly = true)` (R38 · MG-14,
spento di serie; costruttore precedente a 6 parametri conservato `@Deprecated(HIDDEN)`) l'installazione crea **solo** il
canale Live (`fluid.live`), senza «Promemoria» né «Riepilogo», e la diagnostica del centro esclude automaticamente i
canali non dichiarati. In `FluidLiveUpdates.canPromote()` il controllo `notify.sdk >= 36` resta invariato con
`@SuppressLint("NewApi")` per evitare falsi positivi Lint nelle app con `checkDependencies = true` (R38 · M-158).

**Togliere un account.** `removeChannelGroup(id)` toglie il gruppo Android, i suoi canali e le notifiche a schermo
o ancora in attesa. Vale anche per i messaggi in attesa del riepilogo. La rimozione avviene sul thread principale.
L'app conserva la lista degli account e lascia fuori i canali rimossi quando prepara la prossima configurazione per
`install`. Gli altri account mantengono i propri canali.

**Raccolte per filo.** Le notifiche con lo stesso `thread` stanno sotto un riassunto («3 nuovi voti», la frase
`summary` del canale) da due in su. Suona la prima; quelle che arrivano entro **2 minuti** dall'ultima che ha suonato
tacciono (`GROUP_ALERT_SUMMARY`) e il riassunto non suona mai (`GROUP_ALERT_CHILDREN`). È l'idea del «notification
cooldown» di Android 15, per filo. Sul passaggio `2 → 1` (R38 · M-165), il riassunto **non viene mai cancellato**
(cancellarlo su Android provoca il cascade-delete del figlio superstite): se è già attivo viene aggiornato in silenzio
(`onlyAlertOnce`) e viene rimosso solo quando il filo torna a `0` figli; con un solo figlio iniziale il riassunto non
viene pubblicato.

Se l'utente ha già tolto tutto il filo, la notifica dopo suona di nuovo anche dentro i 2 minuti: la raffica si decide al
turno della porta del ritmo, guardando cosa c'è a schermo.

**Il pallino** conta solo le notifiche da leggere dei canali col pallino, messaggi e promemoria: i riassunti e le attività
in corso no (`badgeCount()`).

**Le modalità di concentrazione** non si scavalcano mai: nessuna richiesta di passare sopra a Non disturbare.

**Le conversazioni** (R2, la scelta di Alessio del 26/11/2026). Una notifica con `person` è una conversazione vera di
Android: `MessagingStyle`, `CATEGORY_MESSAGE`, la `Person` con la sua chiave (`setKey`) e una **scorciatoia dinamica di
lunga vita** per quella persona (`setLongLived`, `setShortcutId`), pubblicata prima della notifica
(developer.android.com, «People and conversations», fiducia alta). Così sta nella sezione «Conversazioni» della tendina e
l'utente la può rendere **prioritaria**, anche per Non disturbare: è lui a sceglierlo, l'engine non scavalca niente.
**Le persone compaiono anche nel menu dell'icona dell'app** (la pressione lunga sull'icona), e per questo le scorciatoie
restano pulite:
- al più `getMaxShortcutCountPerActivity` in tutto; a tetto pieno esce la conversazione usata meno di recente, **mai una
  scorciatoia dell'app** (se il menu è pieno di quelle, la notifica resta un messaggio senza conversazione);
- una conversazione senza più notifiche a schermo (letta e tolta dall'app con `cancel`/`cancelThread`, o tolta
  dall'utente) esce dal menu. L'engine ricontrolla anche all'avvio e poco dopo che una pagina dell'app torna in primo
  piano, per il tocco che apre la notifica e la fa sparire dalla tendina. Esce la scorciatoia dinamica
  (`removeDynamicShortcuts`): la copia che Android tiene per la conversazione resta, e con lei la scelta «prioritaria»
  dell'utente per il messaggio dopo (da vedere sul telefono);
- `conversationKey` è l'identificatore stabile della conversazione nell'app, per esempio il `cid` di Pampa Mail.
  Va riusato a ogni messaggio, anche se il nome cambia o il processo riparte. L'engine ne ricava sia lo
  `shortcutId` sia la chiave della `Person`. Senza il campo vale il nome (`person`, senza maiuscole e spazi ai lati),
  come nelle app che usano già il modulo. `thread` decide invece quali notifiche stanno sotto lo stesso riassunto.

**L'immagine** (`personIcon`) è un `IconCompat`. L'app può passare una miniatura con `createWithBitmap(bitmap)`,
un'icona Android con `createFromIcon(context, icon)` o una URI locale leggibile da Android con `createWithContentUri(uri)`.
L'immagine arriva alla persona nel messaggio. Nelle notifiche senza `person` è l'icona grande. Con un campo vuoto
Android usa il suo simbolo di serie, per esempio l'iniziale. La coda del riepilogo salva l'identificatore della
conversazione e conserva l'immagine in memoria fino alla pubblicazione o alla chiusura del processo. Dopo un
riavvio la notifica rimasta in coda usa il simbolo di serie.

**A telefono bloccato.** Una notifica con `sensitive = true` è `VISIBILITY_PRIVATE` con una versione pubblica (il nome del
canale): Android la mostra quando l'utente ha scelto di nascondere i contenuti sensibili. **I riassunti** (del filo e del
riepilogo) non ripetono un messaggio sensibile: la sua riga è il nome del canale, e il riassunto ha la sua versione
pubblica senza contenuto. **Le attività vive** sono anch'esse private, con una versione pubblica senza dettagli:
«Attività in corso», la barra e il cronometro; niente titolo, riga e tasti (il nome di un file, una destinazione, la
risposta dell'assistente). Chi mostra tutti i contenuti vede tutto, come per ogni notifica di Android (R2).

**I tasti e la risposta** portano una chiave, non una funzione (una notifica sopravvive al processo): il tocco arriva al
gestore `onEvent` come `FluidNotifyEvent.Action`, `Reply`, `ReminderAction`, `Unfollowed`, `LiveDismissed`, sul thread
principale. Un tasto che apre l'app (`opensApp = true`) usa un `PendingIntent` immutabile diretto a un'attività
dell'app. L'attività chiama `FluidNotify.get(this).handleIntent(intent)` da `onCreate` e `onNewIntent`: la chiamata
accetta solo i dati firmati con una chiave privata dell'app e toglie quei dati dall'intent dopo la verifica. La chiave
resta valida se il processo riparte. I tasti delle notifiche pubblicate prima di questo aggiornamento possono
ancora aprire l'app. L'azione torna disponibile quando la notifica viene ripubblicata. I ricevitori interni sono
privati. La risposta rapida usa un `PendingIntent` esplicito e mutabile per permettere ad Android di allegare il testo.
Dopo una risposta rapida o un tasto di un promemoria, la notifica se ne va. Se il tocco fa ripartire il processo prima
di `install`, l'evento aspetta e arriva al gestore all'`install`. Possono aspettare fino a 32 eventi in memoria.
Una chiusura del processo prima dell'installazione li perde.

**Ricevitori protetti con `goAsync()` e callback `onEventAsync` (R38 · M-160).** `FluidNotifyReceiver` protegge con
`goAsync()` (timeout di sicurezza `8 s`, `pending.finish()` garantito una sola volta anche in caso di eccezione) tutte
le azioni utente (`ActionMessageAction`, `ActionReply`, `ActionMessageDismissed`, `ActionReminderAction`,
`ActionLiveAction`, `ActionLiveDismissed`). Chi deve completare scritture asincrone su Room o clipboard a processo freddo
può impostare `FluidNotifyConfig(..., onEventAsync = { event -> … })`: il ricevitore attende il completamento prima di
chiamare `finish()`, mantenendo `onEvent` sincrono invariato.

**Hook prima delle impostazioni di sistema (R38 · M-161).** `FluidNotifyConfig(..., onBeforeOpenSettings = { … })` viene
invocato da `FluidNotifyCenter.open(fix)` una sola volta subito prima del ciclo `startActivity(...)` (es. per chiamare
`appLock.allowLeaving()`), preservando l'intera catena di fallback degli intent anche su Android 11+ senza `<queries>`.
I costruttori JVM precedenti di `FluidNotifyConfig` (6, 7 e 9 parametri) restano nel bytecode come `@Deprecated(HIDDEN)`.

**L'app che non usa i Live Update (R39 · M-163).** Su Android 16+ la pagina delle impostazioni mostrava sempre la riga «Live
Update» e «Le notifiche non arrivano?» il controllo «live», anche per un'app che non li pubblica mai.
`FluidNotifyConfig(..., usesLiveUpdates = false)` (in coda, di serie `true`: l'aspetto di oggi) li toglie tutti e due: il
centro dice che i Live Update non ci sono (`center.settings.value.live.supported == false`), e le pagine di engine-ui non
disegnano né la riga né il controllo. Non cambia niente per chi li pubblica: `FluidLiveUpdates` funziona come prima.
Le pagine hanno in più i gruppi di canali, `ambient`/`glass`, `footer` e `contentMaxWidth`
([../componenti/impostazioni.md](../componenti/impostazioni.md)).

**L'indirizzo** (`open`) si apre nell'app se una sua attività lo apre. Toccando il corpo, un `http`/`https` che
l'app non apre va al browser. Un tasto che apre l'app usa l'attività di avvio quando l'indirizzo è esterno.

**Il riepilogo** (`center.setDigest`, `center.setChannelInDigest`) è **spento di serie**. Acceso, le notifiche non urgenti
dei canali scelti aspettano gli orari (di serie 8:00 e 18:00, come il Riepilogo programmato di iOS) e arrivano raccolte,
con un riassunto che suona una volta. Un canale `Urgent`, o una notifica con `urgent = true`, arriva sempre subito.
Spegnerlo consegna subito ciò che aspettava. Dalla coda esce solo ciò che è stato pubblicato, una notifica alla volta.
Al proprio turno si ricontrollano il permesso, il canale del messaggio e, col riepilogo acceso, quello del riepilogo. Le
attese restano per il riepilogo dopo se una di queste impostazioni è spenta. Il riassunto mostra solo i messaggi
pubblicati nel giro. **Col riepilogo spento il canale «Riepilogo» non conta più** (R5): se l'utente l'ha spento in
Android, ciò che aspettava esce lo stesso sul canale del messaggio, in silenzio e senza riassunto. **E col canale acceso
è lo stesso** (R6 · C2): spento il riepilogo, niente «Riepilogo · N notifiche» e niente gruppo del riepilogo; ogni attesa
esce nel suo filo (col riassunto del filo, che non suona) o da sola, in silenzio. Lo stato del riepilogo si legge al turno
di ogni pubblicazione: spento a metà giro, il riassunto non esce. Prove: `R6c2DigestOffTest`. Resta in coda solo
la notifica col proprio canale spento o col permesso negato, e riprova quando l'app torna in primo piano o la pagina si
rilegge. Un processo che muore a metà lascia in coda quelle in attesa. In coda ne aspettano al più 50, le più recenti.
`cancelThread` toglie quelle del filo dalla coda del riepilogo, dalla fila per il ritmo e dalla tendina, **anche quelle
già consegnate col riepilogo** (R5): il filo resta scritto negli extra della notifica, così vale anche in un processo
nuovo. Il riassunto del riepilogo si rifà con le notifiche rimaste, senza suonare, e se ne va con l'ultima; lo stesso
quando `cancel`, un tasto o una risposta tolgono una notifica arrivata col riepilogo. La pagina mostra un selettore per
ogni orario salvato e cambiare una riga conserva gli altri orari. **Ogni orario sceglie fra le ore dopo quello sopra e
prima di quello sotto** (R5): due orari non diventano uno, e la scelta resta nella sua riga.

**`isShowing(messageId)` dice se un messaggio è a schermo** (R37 · FT-03): vero se `post` l'ha pubblicato (anche se è
arrivato col riepilogo) e nessuno l'ha tolto; falso se l'hanno tolto `cancel`, l'utente o Android, se aspetta ancora nel
riepilogo o nella porta del ritmo, se l'id è un altro (`a/m1` non è `m1`) e se la lettura delle notifiche fallisce. Serve a
chi non deve rimettere un avviso che l'utente ha tolto, come la rifinitura di Fluid Transit: niente più ricerca nel
`NotificationManager` di un tag che finisce con `/<id>`, e niente dipendenza dal prefisso interno. Parla solo dei messaggi di
`post`, non dei promemoria né delle attività, e dice com'è **adesso**: subito dopo `post` (che pubblica dal principale, dopo la
porta del ritmo, che può rimandare l'uscita anche chiamato dal principale con la coda vuota) può rispondere ancora «no», e
subito dopo un `cancel` (da un filo di sottofondo, o dal principale con altro
già in coda) può rispondere ancora «sì»: è la risposta di prima (lo dice anche il KDoc). Si può chiamare da un filo qualsiasi.

## Le attività fuori dall'app (Live Update)

`FluidLiveUpdate` (in `engine-foundation`, `foundation.live`) è la stessa descrizione dentro e fuori: titolo, riga,
avanzamento, tappe e punti, tempo, gettone, pausa, comandi, indirizzo, origine. **Si pubblica una volta.**

**L'ordine delle chiamate** (R37 · FW-14). `publish`, `finish` e `remove` (e `post` e `cancel` dei messaggi) si possono
chiamare da un filo qualsiasi, e hanno effetto **nell'ordine in cui arrivano**: una `publish` da un filo di sottofondo
seguita da una `remove` (o una `finish` senza esito) dal principale non lascia più la notifica orfana a schermo. Il
conto vale quando la prima chiamata è già tornata prima che parta la seconda; due chiamate davvero contemporanee da fili
diversi non hanno un ordine. Dal principale, senza niente in coda, l'effetto resta immediato, e una chiamata dentro un
altro blocco anche (`FluidNotify.onMain`, interna: tiene il conto dei blocchi in coda). Chi prima accodava tutto con un
`Handler.post` per questo motivo (FluidWeather) può smettere.

**Le tre generazioni** (`FluidNotifyGeneration`):

| Android | cosa diventa |
|---|---|
| 8–12 (`Classic`) | la notifica con la barra (`setProgress`), in corso, senza permesso da chiedere |
| 13–15 (`Permission`) | la stessa, col permesso `POST_NOTIFICATIONS`; da Android 14 l'utente può toglierla anche se è in corso |
| 16 (`Live`) | il Live Update promosso: `Notification.ProgressStyle` (le tappe e le fermate), il gettone nella barra di stato (`setShortCriticalText`, intero sotto i 7 caratteri; o il cronometro), la schermata di blocco |

**Le regole di Android** (developer.android.com, «Live Updates», fiducia alta), rispettate per costruzione: in corso, col
titolo, senza viste su misura, mai il riassunto di un gruppo, uno stile fra standard e `ProgressStyle`, un canale sopra
`IMPORTANCE_MIN`, la promozione chiesta (`setRequestPromotedOngoing`). **Solo ciò che l'utente ha avviato**:
`FluidLiveKind.Sync` non è mai promosso; `FluidLiveOrigin.Others` (avviato da altri) nemmeno; `FluidLiveOrigin.Followed`
(un'attività di un'altra persona che l'utente ha scelto di seguire, «Avvisa quando arrivo») sì, e l'engine aggiunge
«Smetti di seguire». **Una notifica tolta dall'utente non torna** finché l'attività dura (`deleteIntent`), salvo un esito
non riuscito.

**Android 16 ha due regole.** La prima uscita (API 36.0) promuove solo una notifica col colore chiesto
(`hasPromotableCharacteristics`, letto nel codice dell'immagine di Robolectric 16); la QPR1 (36.1) e la documentazione di
oggi vogliono la richiesta esplicita e **niente** colore. L'engine scrive la notifica come vuole la documentazione e chiede
al telefono (`hasPromotableCharacteristics()`); se dice di no, riprova con la regola della prima uscita. Decide il telefono.

**Visto sul Tab S9** (One UI 8.5, Android 16 QPR, 25 novembre 2026). La conversione e il viaggio sono promossi
(`PROMOTED_ONGOING`) senza colore. One UI li mette in cima alla tendina, con la barra a tappe, la freccia che avanza e i
tasti. Il gettone nella barra di stato **non** c'è: One UI mostra solo l'icona dell'attività. Un gruppo («3 nuovi voti»)
One UI lo mostra chiuso con l'ultima notifica e il numero, non col titolo del riassunto.

**Il ritmo.** Android scarta gli aggiornamenti di un'app che ne manda più di 5 al secondo (AOSP,
`DEFAULT_MAX_NOTIFICATION_ENQUEUE_RATE`): la barra resterebbe ferma su un valore vecchio. Tutto ciò che l'engine pubblica
passa da una porta sola, **al più 4 al secondo** per l'app intera, e un aggiornamento che aspetta il turno viene sostituito
dal successivo: arriva sempre l'ultimo valore. Un cambio del solo avanzamento aspetta almeno **1 s** dal precedente; un
cambio di stato (la riga, la pausa, le tappe) passa subito. Meno dell'1% non cambia la notifica.

**La fine** (`finish`): la notifica dell'esito («Video pronto», «Non riuscito: rete assente») non è più in corso né
promossa, si chiude al tocco e resta **4 ore**, come una Live Activity finita sulla schermata di blocco. `FluidLiveOutcome.Silent`
la toglie. L'esito non ascolta chi lo toglie, e ogni attività (anche una nuova con lo stesso `id`) ha il suo numero nei
tasti e nel `deleteIntent`: un tocco su una notifica di un'attività finita non comanda quella nuova (R2).

**Il permesso che torna.** Un'attività ancora in corso compare da sola quando le notifiche tornano (la pagina si
rilegge, `center.refresh()`, o l'app torna in primo piano). Se nel frattempo è finita, il suo esito non ricompare
quando si riaccendono le notifiche (scelta di Alessio). Un timer messo in pausa si ferma all'istante della pausa,
anche se in quel momento l'app è aperta o le notifiche sono spente.

**Dentro e fuori.** `liveUpdates` è il modo **diretto** (la notifica si vede sempre: un servizio in primo piano).
`liveUpdates.whenOutside` è lo **specchio della pillola**: la notifica si vede solo quando l'app non è in primo piano
(l'uscita si dichiara dopo 700 ms, come `ProcessLifecycleOwner`, così una rotazione non la fa lampeggiare); al rientro se
ne va e la pillola riprende il posto; l'esito di un'attività finita fuori resta. Il ponte è in engine-ui:
`FluidActivityHostState.mirrorOutside(sink, scope)` (per un host nell'`Application`) o `FluidActivityOutside(state, sink)`
(dentro la composizione). L'avanzamento, che fuori nessuno disegna, lo rilegge lo specchio una volta al secondo **solo
mentre l'app è fuori**.

**Un lavoro che aspetta la persona** («Da controllare», o in coda dietro a un esito) non è in pausa e non lavora:
`FluidLiveUpdate(attention = true)` (R39 · E-170) toglie la barra che gira quando non c'è una misura, e il testo dice cosa
aspetta. Lo mettono da sé lo specchio della pillola e `FluidTransferOverview.toLiveUpdate`.

**I comandi** della notifica (Pausa, Annulla, Termina) chiamano la stessa funzione della pillola finché il processo è
vivo; un tasto di un processo morto toglie la notifica vecchia.

**Un servizio in primo piano** (Fluid Transit):

```kotlin
val live = FluidNotify.get(this).liveUpdates
startForeground(NOTIFICATION_ID, live.foreground(trip(state), NOTIFICATION_ID))
// a ogni fermata, o quando l'arrivo cambia di 2 minuti:
live.publish(trip(state))
// all'arrivo:
live.finish("viaggio", FluidLiveOutcome.succeeded("Sei arrivato"))
stopForeground(STOP_FOREGROUND_REMOVE)

fun trip(s: NavState) = FluidLiveUpdate(
  id = "viaggio", kind = FluidLiveKind.Navigation, title = s.headline, text = "${s.detail} · arrivo ${hm(s.etaEpoch)}",
  progress = s.journeyDone / s.journeyStops.toFloat(),
  stages = s.legs.map { FluidLiveStage(it.stops, it.color) }, points = s.stops.map { FluidLivePoint(it.index) },
  chip = hm(s.etaEpoch), actions = listOf(FluidLiveAction("Termina", ::stop)), open = Deeplink.nav(),
)
```

## I promemoria

`FluidReminders.schedule(id, quando, contenuto)` salva il promemoria (`noBackupFilesDir/fluid_notify.json`), sceglie
l'allarme e lo rimette dopo riavvio, aggiornamento dell'app, cambio d'ora e di fuso e cambio del permesso degli allarmi
esatti (il ricevitore `FluidNotifyRestoreReceiver`, acceso quando ci sono promemoria o un riepilogo in attesa). Si può
chiamare a ogni avvio dell'app con gli stessi promemoria (ciò che è già arrivato non arriva di nuovo) e da un filo qualsiasi.

**Le notifiche spente** (R2, la scelta di Alessio del 26/11/2026). Un promemoria che scade con le notifiche o il suo
canale spenti è **perso**: il registro lo segna «non mostrato» (`FluidReminderDelivery.shown` falso, «Le notifiche erano
spente»; in «Cosa succederà» il segno «Non mostrato»), e quando le notifiche tornano non arriva niente di vecchio. Una
ripetizione suona di nuovo alla sua occorrenza dopo. `FluidNotifyEvent.ReminderDelivered` arriva solo per un promemoria
mostrato.

**«Mostrato» vuol dire uscito** (R4, 27/11/2026). Un promemoria passa dalla porta del ritmo come tutto il resto (al più
quattro al secondo per l'app intera): il registro, `ReminderDelivered` e il prossimo appuntamento arrivano quando la
notifica esce davvero, e al turno si ricontrolla il canale (spento nel frattempo: «non mostrato»). Chi lo toglie mentre
aspetta non lo vede e non lo trova nel registro. Se il processo muore in attesa, il promemoria resta in programma e il
prossimo avvio dell'app (o il ripristino dopo un riavvio) lo consegna in ritardo.

Il ricevitore tiene attivo il processo mentre il filo in sottofondo gestisce le scritture già richieste dall'allarme o
dal ripristino. Quando l'app mette un promemoria nuovo in programma, la scrittura parte in sottofondo: una chiusura
del processo prima che finisca può ancora far perdere quell'ultima modifica.

**Un allarme che fa ripartire l'app** (R4, 27/11/2026). A processo morto l'allarme riavvia l'app: l'avvio consegna
l'occorrenza di oggi e arma quella dopo, poi arriva il ricevitore dell'allarme. Non sapendo l'ora e trovando solo un
appuntamento futuro, riarma e basta: la ripetizione di domani suona domani.

**Dopo un riavvio, al primo sblocco.** La memoria sta nello spazio dell'app che Android apre solo al primo sblocco, e il
ricevitore del ripristino non è `directBootAware`: un promemoria (anche una sveglia, `alarm = true`) che cade fra
l'accensione e il primo sblocco arriva allo sblocco, segnato in ritardo. Non è la sveglia del telefono.

| quando | cosa usa |
|---|---|
| allarme esatto concesso (sempre prima di Android 12) | `setExactAndAllowWhileIdle`: al minuto anche a telefono fermo |
| senza | `setWindow` di 10 minuti (Android 12 e oltre allargano a 10 minuti le finestre più strette) |
| `alarm = true` e allarme esatto | `setAlarmClock`: la sveglia che il sistema non sposta mai, con l'icona nella barra |
| il permesso tolto fra il controllo e la richiesta | la finestra di 10 minuti (Android lancerebbe `SecurityException`) |

**L'ora.** `FluidReminderTime.local(…)` è un'ora dell'orologio: resta alle 8:00 anche cambiando fuso o con l'ora legale
(nell'ora che manca va avanti, come `ZonedDateTime.of`), come `UNCalendarNotificationTrigger`. `FluidReminderTime.at(…)`
è un istante. Una ripetizione conta sempre i giorni sull'orologio.

**Il registro.** Ogni promemoria arrivato si segna con l'ora prevista e quella vera, e il perché del ritardo oltre un
minuto, dal più preciso: «Era già passato quando l'app l'ha messo in programma», «Il telefono
era spento o appena riavviato» (anche se l'app parte prima dell'annuncio del riavvio: il telefono acceso dopo l'ora del
promemoria), «Senza l'allarme esatto Android può spostarlo di qualche minuto», «Il sistema l'ha ritardato per risparmiare
batteria». Gli ultimi 50 sono in `center.deliveries`. Un promemoria scaduto mentre
il telefono era spento arriva subito, segnato in ritardo; di una ripetizione persa per giorni arriva solo la più recente.

## «Le notifiche non arrivano?»

`center.health` controlla, prima ciò che non va: la **memoria** (solo quando qualcosa non va: una scrittura fallita, col
disco pieno, o un file rovinato, copiato in `fluid_notify.json.bak`), le notifiche dell'app, l'app **messa a dormire** (One
UI «App in sospensione»: il secchio di standby «raro» o «limitato», o le restrizioni in sottofondo), ogni canale spento
(anche «Promemoria», «Attività in corso» e, col riepilogo acceso, «Riepilogo»), il permesso degli allarmi esatti (se ci
sono promemoria), Non disturbare, i Live Update. Ogni riga porta nel punto giusto
(`center.open(fix)`): la pagina del canale, «Sveglie e promemoria», la pagina dell'app con «Batteria» (su One UI «Senza
restrizioni»), i Live Update dell'app, Non disturbare; se una pagina non c'è, quella delle notifiche dell'app o la pagina
dell'app. Un tocco che non apre nessuna pagina (`open` falso) lo dice la pagina stessa, con la strada a mano, anche
dopo una rotazione (R4).

**La memoria** (`fluid_notify.json`) si scrive su un filo suo subito dopo ogni cambio, in un file nuovo rinominato in un
colpo solo; la copia in memoria resta la verità del processo anche se il disco rifiuta. La riga «Memoria dei
promemoria» si spegne alla prima scrittura riuscita, che riscrive tutto: per una scrittura fallita, la prossima; per un
file rovinato, la prima di un cambio venuto dopo l'avvio (R4: le scritture che l'avvio fa da sé, rimettendo i
promemoria, non la spengono, se no la pagina non avrebbe il tempo di dirlo). La copia `.bak` resta nello spazio
privato dell'app senza scadenza. Se all'avvio il disco non risponde (R39.5, IA-1) la memoria non si crede vuota: un cambio
chiesto intanto aspetta, e si rifà sopra i promemoria veri appena si leggono. Fino ad allora il file non si tocca, e la riga
«Memoria dei promemoria» è accesa. Se non si legge per un minuto intero si riparte, e il file va accanto (`.bak`).

## I numeri

| numero | valore | fonte |
|---|---|---|
| pubblicazioni al secondo | 4 | AOSP, `DEFAULT_MAX_NOTIFICATION_ENQUEUE_RATE = 5f` meno uno (fiducia media-alta, letto a memoria) |
| passo dell'avanzamento | 1 s | a occhio, 25/11/2026; Apple: «Update a Live Activity only when new content is available» (HIG) |
| raffica di un filo | 2 min | a occhio, 25/11/2026 |
| l'esito resta | 4 h | HIG Live Activities e `ActivityUIDismissalPolicy` (fiducia alta) |
| uscita dall'app | 700 ms | `ProcessLifecycleOwner.TIMEOUT_MS` (fiducia alta) |
| finestra senza allarme esatto | 10 min | developer.android.com, «Schedule alarms» (fiducia alta) |
| ritardo che si segna | 1 min | a occhio, 25/11/2026 |
| orari del riepilogo | 8:00 e 18:00 | iOS, Riepilogo programmato (fiducia alta) |
| notifiche in attesa del riepilogo | al più 50 | AOSP, `MAX_PACKAGE_NOTIFICATIONS = 50` (fiducia media-alta, letto a memoria) |
| gettone intero | < 7 caratteri | developer.android.com, «Live Updates» (fiducia alta) |

## Cosa è verificato dai test

- **JVM** (`FluidLivePlanTest`, `FluidNotifyPureTest`): il piano della notifica per le tre generazioni (barra, tappe,
  punti, gettone, cronometro, pausa, categoria, origini, tre tasti, esito, quattro ore), la porta del ritmo (mai più di 4
  al secondo, l'ultimo valore arriva sempre, «non prima di»), i promemoria nel tempo (ora locale e fuso, istante, ora
  legale, ripetizioni, giorni persi, fine), il riepilogo, la memoria su disco, i controlli.
- **Robolectric, Android 11 e 14** (`FluidNotifyAndroidTest`, `ShadowNotificationManager` e `ShadowAlarmManager`): i
  canali, le due generazioni, il permesso negato, il canale spento, tre voti in raffica con una sveglia sola e il riassunto,
  la risposta rapida, i tasti, il riepilogo, cento aggiornamenti in un secondo (al più tre pubblicazioni, l'ultimo valore),
  dieci secondi di avanzamento, lo specchio dentro e fuori, la notifica tolta, «Smetti di seguire» che non torna anche se
  l'app continua a pubblicare, il tasto della pillola e quello vecchio, il
  servizio in primo piano, il promemoria al minuto, senza allarme esatto, dopo un riavvio, dopo un cambio di fuso, ogni
  giorno, la sveglia, il ripristino acceso e spento, i punti giusti delle impostazioni, l'app sospesa.
- **Robolectric, Android 16** (`FluidNotifyAndroid16Test`, sdk 36 su Java 21): `hasPromotableCharacteristics()` vero per
  trasferimento, viaggio e timer, `ProgressStyle` con tappe e punti, il gettone, il cronometro, niente promozione per la
  sincronizzazione e per chi non ha scelto, «Smetti di seguire», l'esito non più promosso.
- **Galleria** (`F8p19NotifyUiTest`): pillola → notifica → pillola con la pillola vera, le pagine con TalkBack e «Riduci
  movimento», tre voti dalla scena.
- **R2** (`FluidNotifyR2Test`, `FluidNotifyR2PureTest`, `F8p19NotifyR2UiTest`, `FluidActivityOutsideKindTest`): un difetto
  della review `muse-f8-prime` per prova, ognuna caduta sul codice di prima: il promemoria con le notifiche spente (perso
  e segnato «non mostrato»), le conversazioni (la scorciatoia, il tetto, l'uscita dal menu), i
  riassunti sensibili, i promemoria rimessi, la scrittura fallita e il file rovinato, il riepilogo con le notifiche spente e
  col processo morto a metà, `schedule` da un filo di sottofondo, le attività private, il pallino, i motivi del ritardo, il
  canale sparito o non dichiarato, il permesso esatto tolto in corsa, la coda del riepilogo, il filo scartato, i controlli,
  il permesso che torna, il tasto del promemoria, l'indirizzo esterno, la risposta prima dell'install, l'install tardivo,
  l'esito e i tasti di un'attività finita, le tappe e la pausa, la pillola «Offline», gli orari del riepilogo, le
  impostazioni che non si aprono. Non provati al PC: il Direct Boot e la schermata di blocco vera (si vedono sul telefono).
- **R5** (`FluidNotifyR5C5Test`, `R5C5DigestTimesUiTest`), cadute sul codice di prima: la chat letta dopo la consegna
  del riepilogo (anche in un processo nuovo), una notifica tolta dal riepilogo consegnato senza un secondo riassunto,
  il riepilogo spento col suo canale spento (esce ciò che aspettava, aspetta solo quella col proprio canale spento), e
  gli orari del riepilogo che non si fondono e non si scavalcano.
- **R37** (`R37IsShowingTest`, Robolectric): `isShowing` per un messaggio pubblicato (anche in un filo), tolto con `cancel`,
  tolto dall'utente, un id con lo stesso suffisso, un promemoria con lo stesso id e `active()` che lancia.
- **R38** (`R38MG14LiveOnlyTest`, `R38M165SummaryCascadeTest`, `R38M160NotifyGoAsyncTest`, `R38M161NotifyBeforeOpenSettingsTest`,
  Robolectric): canale solo Live `liveOnly`, passaggio `2 → 1 → 0` del riassunto senza cascade-delete, `goAsync()` con
  attesa di `onEventAsync`, timeout di sicurezza `8 s` ed eccezioni, hook `onBeforeOpenSettings` prima di `startActivity`
  e compatibilità binaria dei costruttori precedenti di `FluidNotifyConfig`.
- **R39** (`R39M163NotifyConfigTest`, Robolectric con Android 14): `usesLiveUpdates` di serie `true`, il flag che resta dopo
  `removeChannelGroup` e i costruttori di prima nel bytecode (6, 7 e 9 parametri). `R39M163NotifyLiveUpdatesAndroid16Test`
  (Android 16, come `FluidNotifyAndroid16Test`: gira solo dove c'è un JDK 21, `-Pnotify.testJdk=<cartella del JDK 21>`): di
  serie la riga e il controllo «live» ci sono, con `false` né l'una né l'altro.
- **F8.112** (`FluidNotifyConversationTest`, Robolectric): due omonimi con identificatori diversi, la stessa
  conversazione dopo la ricreazione del modulo, i canali di un gruppo rimossi e l'immagine nella `Person`.
