<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/account-ui.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-account-ui

La faccia dell'Account Pampa in ogni app (F10.4 e F10.6), **di base e senza grafica finale**: la riga «Account Pampa»
per le impostazioni, la stessa come voce del menu dell'avatar (F8.71) e l'avatar, nei quattro stati di [account](account.md), e i componenti delle persone. Pacchetto `dev.antigravity.fluidengine.account.ui`.
**Opt-in**, sopra `engine-ui` ed `engine-account`.

Nessuna chiave e nessuna crittografia (progetto dell'account, T10): un'app che mostra solo chi sei non si porta dietro
la custodia. I componenti delle persone ricevono solo nomi, avatar e id che valgono per quell'app (`PampaPeople`); la
grafica finale arriva con F10.11.

Catalogo completo delle firme: [`../api/account-ui.md`](../api/account-ui.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| la riga nelle impostazioni, gia' collegata | `PampaAccountRow()` dentro un `FluidListGroup` (senza Store apre `PampaStoreLinks.DOWNLOAD_PAGE`; `onDownloadStore = { … }` per fare altro) |
| la riga con uno stato mio (anteprime, prove) | `PampaAccountRow(state, onAction = { … })` |
| la riga come voce del menu dell'avatar, gia' collegata (F8.71) | `val account = rememberPampaAccountMenuAction()` e `FluidMenuActions { listOf(account(), …) }` |
| la voce del menu con uno stato mio | `pampaAccountMenuAction(state, onAction = { … })` |
| fare quello che chiede un tocco (lo Store, o la pagina per scaricarlo) | `openPampaAccountAction(context, action)` |
| nascondere titolo, riquadro o tasto quando l'account è chiuso (R39.4) | `if (showAccount) { … }` con `PampaAccount.accountVisible(context)`, sotto |
| l'avatar dell'account altrove | `PampaAccountAvatar(state)` (neutro se nessuno è entrato, F8.79) |
| sapere se l'avatar è neutro, senza Compose | `pampaAccountRowModel(state).neutralAvatar` |
| le parole in un'altra lingua | `PampaAccountLabels(…)` |
| cosa mostra la riga, senza Compose | `pampaAccountRowModel(state)` |
| la fila delle persone nel foglio di condivisione | `FluidShareSheet(…, people = { item, dismiss -> FluidPeopleRow(rememberPampaPeopleRow(), onPick = { … PampaPeople.send(…); dismiss() }) })` |
| «Condivisi con te» (se vuota non compare) | `FluidSharedWithYou(items, onOpen = { … }, onAttribution = { item, azione -> … })`, con `PampaPeople.received` |
| «Da Alessio» sulla cosa, col menu delle quattro voci | `FluidAttribution(from, onAction = { … })` |
| «Rispondi» | `FluidQuickReply(visible, to, quoted, onSend = { PampaPeople.reply(…) }, onDismissRequest = { … })` |
| l'avviso delle parole cambiate dopo un rinnovo (Store, Pampa Mail) | `FluidWordsChangedNotice(nome, byThem, onCompare, onDismiss)` |
| i modelli senza Compose | `peopleRowModel`, `sharedSubtitle`, `attributionLabels`, `wordsChangedText`, con `PeopleLabels` |

## Come funziona

| stato | titolo | sottotitolo | al tocco |
|---|---|---|---|
| `NoStore` | Account Pampa | L'Account Pampa si usa con Pampa Store | la pagina da cui si scarica lo Store, `PampaStoreLinks.DOWNLOAD_PAGE` (o `onDownloadStore`) |
| `StoreTooOld` | Account Pampa | Aggiorna Pampa Store per usare l'account | lo Store |
| `SignedOut` | Account Pampa | Accedi con Pampa Store | lo Store sulla pagina d'accesso |
| `SignedIn` | il nome | Account Pampa (o «Entrato col codice di recupero») | lo Store sulla pagina dell'account |

**Con l'account chiuso** (R39.4: lo Store dice `accountOpen: false` e nessuno è entrato) non c'è nessun invito a entrare:

| pezzo | da chiuso |
|---|---|
| `PampaAccountRow()` e `PampaAccountRow(state, …)` | non ci sono, e tornano da sole quando lo Store riapre |
| `rememberPampaAccountMenuAction(…)` | la voce neutra «Pampa Store», che apre lo Store com'è e non passa da `onAction` |
| `PampaAccountAvatar(state)` | la sagoma neutra di sempre, senza parole e senza tocco |
| i componenti delle persone | invariati: senza account sono già vuoti |

La voce di menu non può sparire da sé, perché un menu aspetta una voce (`listOf(account(), …)`). Titolo, riquadro e tasto sono
dell'app: li toglie con `PampaAccount.accountVisible`, con gli esempi in [account](account.md), «L'account chiuso o aperto». Le
funzioni pure (`pampaAccountRowModel`, `pampaAccountMenuAction`) non lo guardano. Vale lo stesso, per chi è fuori, finché lo
Store non ha risposto in questo processo. Con uno `state` passato dall'app vale quello che sa il cliente del processo; se nessuno l'ha ancora creato (un'anteprima, una prova) la riga resta com'è. Chi è dentro
vede tutto come prima. Prove: `R394AccountClosedUiTest`, con le catture in `build/reports/r394-account/`.

La riga e' una `FluidListRow` dell'engine con un `FluidAvatar` davanti: le iniziali del nome su un colore che viene
dall'id dell'account, quindi uguale in ogni app; senza account, il glifo di una persona. La riga collegata legge
`PampaAccount.state`, lo rilegge quando compare, e al tocco fa `openPampaAccountAction`.

**Cosa apre un tocco** (`openPampaAccountAction`, F8.71): lo Store sulla pagina dell'azione (`PampaAccount.storeIntent`
con `PampaAccountAction.storeSection`); se lo Store e' vecchio e non conosce la pagina, lo Store com'e' (la sua
attivita' principale, dove si aggiorna); senza Store la pagina da cui si scarica, `PampaStoreLinks.DOWNLOAD_PAGE` di
`engine-account` (oggi i rilasci di Pampa Store su GitHub; quando nascera' la pagina su `pampa-apps.com` si cambia
li'). Se niente sul telefono sa aprirli il tocco non fa niente: mai un crash. **Nessuna rete e nessun login**.

### La voce del menu dell'avatar (F8.71, M-82)

Il menu dell'engine prende voci, non righe composte, e resta cosi': `pampaAccountMenuAction(state, onAction)` e' la
riga fatta voce, con le stesse regole e le stesse parole (`pampaAccountRowModel`) e il tocco che chiama `onAction` con
l'azione dello stato. Il segno a inizio riga e' l'avatar piccolo dell'account (`FluidContextLeading.Avatar`, M-81)
quando si e' entrati, il glifo di una persona nell'inchiostro del menu negli altri stati: discreta, nessun colore e
nessun avviso. Nessuna icona a destra, per lasciare il posto al testo; col testo grande va a capo (M-80).

`rememberPampaAccountMenuAction(labels, startsSection, onAction, state, storeIntent)` e' la voce gia' collegata: legge
`PampaAccount.state` dal vivo, lo rilegge quando compare, e di serie al tocco fa `openPampaAccountAction`. Restituisce la
voce di adesso (`() -> FluidContextAction`): letta dentro `FluidMenuActions { … }`, lo Store che arriva, se ne va o
cambia stato col menu aperto cambia la voce sotto gli occhi. Nella barra dichiarata (F8.67) sta in cima al menu
dell'avatar:

```kotlin
val account = rememberPampaAccountMenuAction()
val state by PampaAccount.state(context).collectAsState()
// nella barra dichiarata (FluidToolbarScope)
item("avatar", label = "Account", opensOn = FluidMenuOpensOn.Tap, menu = {
  FluidMenuActions { listOf(account(), FluidContextAction("Impostazioni", startsSection = true) { … }) }
}) { PampaAccountAvatar(state) }
```

**Sopra un altro stato** (F8.71b, richiesta M-99 di Pampa Mail): `state` (un `StateFlow<AccountState>`) e `storeIntent`
sono di serie quelli di `PampaAccount` (`null`). Un'app col suo collegamento, o una prova sopra lo Store finto di
`engine-account-testing`, passa i suoi; con uno `state` dato la voce non rilegge `PampaAccount` (lo fa chi possiede lo
stato):

```kotlin
val store = FakeChatStore()
val client = PampaAccountClient({ store.host }, store, elapsed = { store.clock.now })
val account = rememberPampaAccountMenuAction(state = client.state, storeIntent = client::storeIntent)
```

## Le persone (F10.6)

- **`FluidPeopleRow`**: «I tuoi dispositivi» per primi (scelta Q1), poi fino a otto persone e gruppi nell'ordine dello
  Store, e «Altri…». Senza voci non disegna niente (P1). Scorre col dito ed è nitida. **Il nome sotto l'avatar** (fino a due righe) e «Altri…»
  sono **centrati** sotto il cerchio (R39 · M-170: prima un nome che andava a capo restava allineato a sinistra, e la seconda riga
  sembrava slittata rispetto all'avatar).
- **`FluidSharedWithYou`**: la sezione, con l'avatar, «Da Alessio · ieri» e il titolo; le quattro voci anche dal tocco
  lungo della riga. Vuota non compare (scelta D8).
- **`FluidAttribution`**: il chip «Da Alessio» con l'avatar; un tocco apre il foglio di vetro con Rispondi, Apri la
  conversazione, Togli dai condivisi, Non mostrare più da Alessio in questa app.
- Nelle due liste le righe sono separate dal filo, come negli altri gruppi dell'engine, e «Non mostrare più» è in
  rosso sia nel menu della riga sia nel foglio (R4).
- **`FluidQuickReply`**: il foglio piccolo con la cosa citata, il campo e «Invia». Il testo scritto si salva (R5): se
  l'app tiene `visible` in un `rememberSaveable`, dopo una rotazione il foglio torna col testo; riparte vuoto a una nuova
  apertura e per un altro destinatario (`to`).
- **`FluidWordsChangedNotice`**: «Le parole con Marco sono cambiate perché Marco ha rinnovato le chiavi. Confrontatele
  di nuovo per tenere il segno «verificato».» Non è un allarme: le chiavi nuove sono firmate dalla stessa radice.
- `FluidShareSheet` di `engine-ui` ha lo slot `people`, in cima alle app: null di serie, come prima.

## Le prove

`PeopleComponentsModelTest`: la fila (dispositivi in cima, otto, «Altri…», vuota senza nessuno), «Da X · ieri», le
quattro voci, il testo delle parole cambiate. `PampaAccountRowModelTest`: i quattro stati con le frasi di `b/architettura.md` § 2.4, l'azione di ogni stato, la
sessione di recupero, le parole in un'altra lingua. `F8p71AccountMenuActionTest`: la voce del menu nei quattro stati, in
italiano e in inglese, col segno giusto e il tocco che chiama `onAction`. Nella galleria `F8p71AccountMenuTest`: la voce
nel menu vero (entrati l'avatar col colore dell'account, senza Store il tocco apre `PampaStoreLinks.DOWNLOAD_PAGE`);
`F8p71MenuWrapUiTest`: il menu dell'avatar al 200% in inglese e al 100%, coi testi interi. `F8p71bAccountStateTest`
(F8.71b): la voce collegata sopra lo Store finto, che cambia col menu aperto e apre lo Store finto sulla pagina giusta.

### L'avatar senza Store è neutro (F8.79, M-95)

Nei tre stati senza account (`NoStore`, `StoreTooOld`, `SignedOut`) la riga e `PampaAccountAvatar` non portano il colore
d'identità: prima era un tondo ocra pieno (il colore della chiave «pampa»), la sola cosa colorata di una riga che il menu
dell'avatar, nello stesso stato, mostra grigia e discreta. Ora è il glifo di una persona in `onSurfaceVariant` su un tondo
dello stesso inchiostro al 14%, decorativo; il colore d'identità (dall'id dell'account, lo stesso in ogni app) è di chi è
entrato, sessione di recupero compresa. `pampaAccountRowModel(state).neutralAvatar` lo dice senza Compose. La voce di menu
di F8.71 era già neutra (`FluidContextLeading.Icon(FluidIcons.Person)` nell'inchiostro del menu, senza tinta): non cambia.
Prove: `F8p79NeutralAvatarModelTest` (engine-account-ui) e `F8p79AccountAvatarTest` (galleria: i pixel della riga e
dell'avatar, chiaro e scuro, nei tre stati senza colore e da entrati con).

## File

`engine-account-ui/src/main/kotlin/dev/antigravity/fluidengine/account/ui/PampaAccountRow.kt`,
`engine-account-ui/src/main/kotlin/dev/antigravity/fluidengine/account/ui/PampaAccountMenu.kt`.
