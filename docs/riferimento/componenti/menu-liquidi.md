<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/menu-liquidi.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Menu liquidi

Un menu dell'engine è una lista di voci (`FluidContextAction`) che **nasce da quello che l'ha aperto** e gli torna dentro al
congedo: un tasto, un gruppo di tasti della barra, una riga, una tessera. Gli ingressi sono tanti, il menu è uno: lo stesso
pannello, lo stesso viaggio, lo stesso materiale, la stessa aptica. Il modello mentale è una frase: **un menu si sceglie col dito
che l'ha aperto, e un rilascio altrove lo lascia aperto.** Tieni premuto, il menu si apre e prende il dito; trascina su una voce
e rilascia: scelta. Rilascia fermo, o fuori dalle voci: il menu resta e si sceglie con un tocco. Il perché di ogni scelta sta in
[regole.md](../regole.md) («Un menu si sceglie col dito che l'ha aperto»); qui c'è come si usa e cosa fa il codice.

Col vetro Liquid il menu dal tasto si muove come quello di iOS 26, in tre tempi: il tasto (o il gruppo intero) si raccoglie, sale
come una goccia verso il centro del menu e da lì si apre; le voci sono dentro dal primo fotogramma, piccole, sfocate e piegate
dalla lente, e si mettono a fuoco mentre il vetro si posa. Il menu contestuale solleva l'elemento tenuto premuto, scurisce la
pagina con una sfocatura leggera e fa nascere il menu accanto. Un menu sa avere una fila di simboli in cima, un sottomenu che si
apre nello stesso vetro, voci che lo lasciano aperto e un ordine che si capovolge quando si apre verso l'alto.

Il portale, l'host dei modali, l'avviso e i fogli stanno in [menu-modali.md](menu-modali.md). La superficie che viaggia
(`FluidPhysicsState`, la goccia, `driveExternally`) è di [fluid-physics.md](fluid-physics.md): qui si usa, non si spiega.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| un tasto che apre un menu **e basta** («Ordina», tre puntini) | nella barra in alto `toolbar { action(id, icon, label) { voci } }`; in pagina `FluidMorphMenuButton(opensOnTap = true)`. `FluidBarAction(actions = …, opensOn = FluidMenuOpensOn.Tap)` solo fuori da una barra dichiarata |
| un tasto con un'azione sua (il tocco) e un menu di varianti (il tenuto premuto) | nella barra `toolbar { action(id, icon, label, onClick = …) { voci } }`; in pagina `FluidMorphMenuButton` di serie |
| un menu che usa il vetro di **tutto il gruppo** di una barra dichiarata | `toolbar { group(…) { action(id, icon, label) { voci } } }` |
| un menu su una riga di lista | `FluidListRow(contextActions = { … })` (anche `FluidVividCard`, `FluidSidebarRow`) |
| un menu su una tessera, una card, una vista che non ha click propri | `Modifier.fluidContextMenu(actions = { … })` |
| un menu contestuale che solleva un'**anteprima** più grande, o con una **forma** sua | `Modifier.fluidContextMenu(…, preview = { … }, previewShape = …)` |
| un menu su un elemento che gestisce già i suoi click | `rememberFluidContextMenu` + `Modifier.fluidContextMenuAnchor`, e `open()` nel suo click lungo |
| una voce che dice la scelta di adesso («Ordina per…») | `FluidContextAction(selected = true)` |
| un gruppo di voci staccato dal resto («Elimina») | `FluidContextAction(startsSection = true)` (e `destructive = true`) |
| una voce che apre altre voci («Ordina ›») | `FluidContextAction(children = listOf(…))`: il sottomenu si apre dentro lo stesso vetro |
| una seconda riga sotto l'etichetta («Ordina» / «Per data») | `FluidContextAction(subtitle = …)` |
| un interruttore, o «+»/«−», che non chiude il menu | `FluidContextAction(keepsMenuOpen = true)` dentro `FluidMenuActions { … }` |
| una voce spenta che **dice perché** («Serve la connessione») | `FluidContextAction(enabled = false, disabledReason = …)` (R39, E-144) |
| un elemento il cui tocco apre il menu, che deve rispondere **subito** al dito | `Modifier.fluidContextMenuAnchor(menu, press = FluidContextAnchorPress.Immediate)` (R39, P-81) |
| un elemento che non deve **gonfiarsi** sotto il dito (un fumetto con la coda) | `Modifier.fluidContextMenuAnchor(menu, press = FluidContextAnchorPress.GlowOnly)` |
| la fila di simboli in cima («Condividi, Preferiti, Modifica») | `FluidMenuActions(elementSize = FluidMenuElementSize.Small)` (o `Medium`, con l'etichetta) |
| le prime voci vicino al dito quando il menu si apre verso l'alto | `FluidMenuActions(order = FluidMenuOrder.Priority)` |
| aprire il menu da una scorciatoia, senza un tasto | `FluidMorphMenuState.open(bounds, text, icon, items)` (si sceglie con un tocco) |
| spegnere il punto di luce della goccia | `CompositionLocalProvider(LocalFluidMenuPointOfLight provides false) { … }` |
| **non così**: `FluidGlassMenuButton` | deprecato: `FluidMorphMenuButton` + `FluidMorphMenuHost` |
| **non così**: un pannello di contenuto fatto con `FluidGlassModalPortal(presentation = ContextMenu)` per «fare un menu» | non ha il viaggio, la goccia né la scelta col dito |
| molte voci | il menu scorre se serve. Per scegliere fra molti valori si può usare un foglio o `FluidPickerRow` |

## Gli ingressi

| ingresso | come | si apre | host | scrim |
|---|---|---|---|---|
| il tasto che si trasforma | `FluidMorphMenuButton(state, actions, onClick, …, opensOnTap)` | tenuto premuto; con `opensOnTap` al tocco (e `onClick` non viene chiamato) | `FluidMorphMenuHost` | nessuno: la pagina resta a colori |
| l'azione della barra | `FluidBarAction(icon, contentDescription, onClick, …, actions, opensOn)` | tenuto premuto; con `opensOn = Tap` al tocco | `FluidGlassModalHost` | quello dei modali |
| l'azione di una barra dichiarata | `toolbar { group { action(id, icon, label, menu = { … }) } }` | al tocco e tenendo premuto | `FluidGlassModalHost` | quello dei modali |
| la riga | `FluidListRow(contextActions = { … })` | tenuto premuto: la riga si solleva, il menu cresce accanto | `FluidGlassModalHost` | quello del contestuale, più scuro |
| un elemento qualunque | `Modifier.fluidContextMenu(actions = { … })` | tenuto premuto | `FluidGlassModalHost` | quello del contestuale |

Il **tenuto premuto apre sempre**, anche con `Tap`: è lui che porta il dito sul menu e permette di scegliere trascinando. `Tap` è
per il tasto il cui *unico* mestiere è il menu; un tasto che ha un'azione sua la tiene al tocco, e il menu si scopre tenendo
premuto. Ogni ingresso accetta una `List<FluidContextAction>` restituita da una lambda: la lambda si valuta **all'apertura**, quindi
legge lo stato del momento, e una lista vuota vuol dire nessun menu (`open()` ritorna `false`, nessun `Open`, e il chiamante può
ripiegare sul suo click lungo).

## Le voci: `FluidContextAction`

**Cos'è.** Una voce: etichetta, icona facoltativa, e cosa fare. È la stessa classe per tutti gli ingressi.

```kotlin
class FluidContextAction(              // dalla R39 non più una data class: copy e componentN scritti a mano (sotto)
  val label: String,
  val icon: ImageVector? = null,
  val destructive: Boolean = false,    // colore d'errore, al più una per menu
  val enabled: Boolean = true,         // spenta: niente tick, non si sceglie
  val startsSection: Boolean = false,  // banda sopra di lei (sulla prima voce non conta)
  val selected: Boolean = false,       // spunta a destra, «selezionato» per TalkBack
  val subtitle: String? = null,        // seconda riga, più piccola e più tenue
  val children: List<FluidContextAction> = emptyList(), // sottomenu, un livello
  val keepsMenuOpen: Boolean = false,  // la scelta non chiude il menu
  val leading: FluidContextLeading? = null, // segno a inizio riga: icona, pallino di colore (F8.40) o avatar (F8.71)
  val disabledReason: String? = null,  // R39 (E-144): perché è spenta; il tocco lo mostra, TalkBack lo legge
  val onClick: () -> Unit,
) {
  // La firma della 3.x, sette argomenti: la chiamata per posizione resta valida.
  constructor(label: String, icon: ImageVector?, destructive: Boolean, enabled: Boolean,
    startsSection: Boolean, selected: Boolean, onClick: () -> Unit)
  // La firma della R38, undici argomenti coi valori di serie: la chiamata a undici per posizione resta valida.
  constructor(label: String, icon: ImageVector? = null, …, leading: FluidContextLeading? = null, onClick: () -> Unit)
}
```

**Uso** (da `MenusDemo`, le voci di prova della galleria):

```kotlin
private fun demoActions(pick: (String) -> Unit): List<FluidContextAction> = listOf(
  FluidContextAction(label = "Condividi", icon = FluidIcons.Share) { pick("Condividi") },
  FluidContextAction(label = "Aggiungi ai preferiti", icon = FluidIcons.Filled.Star) { pick("Aggiungi ai preferiti") },
  FluidContextAction(label = "Modifica (spenta)", icon = FluidIcons.Edit, enabled = false) { pick("Modifica") },
  FluidContextAction(label = "Elimina", icon = FluidIcons.Delete, destructive = true, startsSection = true) {
    pick("Elimina")
  },
)
```

**Comportamento.**

- **La scelta**: `Tap`, poi la richiesta di congedo e `onClick`, nello stesso istante. Se `onClick` apre un altro modale, questo sta
  **sopra** il menu che sta uscendo. Fanno eccezione la voce coi `children` (apre il sottomenu e non chiama il suo `onClick`) e la
  voce `keepsMenuOpen` (chiama `onClick` e il menu resta).
- **`selected`** è per i menu che scelgono fra alternative («Ordina per», «Vista»): la spunta va a destra, nel colore della voce, e
  TalkBack dice «selezionato». Il pannello si allarga per tenerla.
- **`subtitle`** è la seconda riga, `bodyMedium` al 60% dell'inchiostro della voce; la riga passa da 48 a 60 dp (segue il font).
  L'etichetta non si tronca per fargli posto: il pannello si allarga per il più largo dei due, fino al tetto di sempre.
- **`children`** fa della voce un sottomenu: il gallone a destra e, scelta, il menu **diventa** il sottomenu dentro lo stesso vetro
  (vedi «La struttura»). Un livello solo: i figli dei figli si mostrano come righe semplici.
- **`keepsMenuOpen`**: la scelta fa `Tap` e chiama `onClick`, e il menu resta com'è. Perché la voce mostri lo stato nuovo (la spunta
  di un interruttore) il menu va scritto con `FluidMenuActions { … }`, il cui contenuto si rilegge a ogni ridisegno: una
  `listOf(…)` resta la fotografia dell'apertura.
- **`leading`** (F8.40, richiesta M-06 di Pampa Mail) è il segno a inizio riga: `FluidContextLeading.Dot(color)`, un
  pallino pieno da 12 dp (il colore di un account nel menu dell'avatar, di un'etichetta, di un calendario), oppure
  `FluidContextLeading.Icon(icon, tint)`, un'icona nell'inchiostro della voce o nel `tint` dato. Sta nella colonna da
  22 dp a 16 dp dal bordo, 12 dp prima dell'etichetta; se una riga del livello ce l'ha, la colonna c'è per tutte e le
  etichette restano allineate (come in iOS); per la voce più lunga il pannello conta 34 dp in più, fino al tetto di
  sempre. Una voce spenta lo attenua con sé.
  Dalla F8.71 (richiesta M-81 di Pampa Mail) c'è anche `FluidContextLeading.Avatar(name, key, color)`: il
  `FluidAvatar` dell'engine alla misura della colonna (22 dp), con le iniziali di `name` sul colore che viene da `key`
  (`fluidIdentityColor`, lo stesso dell'avatar di quella persona altrove); un nome vuoto mostra il glifo di una persona.
  È il segno della voce «Account Pampa» quando si è entrati (`pampaAccountMenuAction` di `engine-account-ui`).
  `icon` resta a destra. Nelle tessere della fila in cima non si disegna. TalkBack non lo legge: il nome lo dice
  l'etichetta, e il colore da solo non basta mai. `onClick` diventa l'undicesimo componente della data class.

  ```kotlin
  FluidContextAction("mario@pampa.dev", leading = FluidContextLeading.Dot(account.color)) { switchTo(account) }
  FluidContextAction(profile.name, subtitle = "Account Pampa", leading = FluidContextLeading.Avatar(profile.name, key = profile.id)) { … }
  ```
- **`disabledReason`** (R39, E-144, Archive F8.6b) è il **perché** di una voce spenta, una frase breve già tradotta
  dall'app («Serve la connessione», «Solo il proprietario può eliminarla»). Conta solo con `enabled = false`:
  - la voce resta spenta e attenuata come ogni voce spenta: niente goccia, niente tick passandoci sopra;
  - TalkBack legge l'etichetta, il motivo (come `stateDescription`) e «disattivato»;
  - il **tocco** sulla voce e il **rilascio** del dito che ha aperto il menu sopra di lei mostrano il motivo in un fumetto
    dell'engine sopra la voce (sotto, se sopra non c'è posto), col colpo del rifiuto (`Reject`), e **non** chiamano mai
    `onClick`;
  - il menu **resta aperto**: chi tocca una voce spenta sta ancora scegliendo, e il motivo parla di una voce che ha sotto gli
    occhi. Il fumetto se ne va da solo dopo 4 s (di più per un motivo lungo, e quanto chiedono le impostazioni di
    accessibilità), al tocco dopo sul menu, al cambio di livello e quando il menu si chiude. Non prende né il dito né il
    fuoco: un tocco dove sta passa al menu sotto.
  Senza motivo (`null`, di serie) la voce spenta è quella di sempre, muta al tocco. Il fumetto lo mostra l'host dei modali
  (menu contestuale, `Expand`, azioni della barra); nel tasto che si trasforma (`FluidMorphMenuHost`) TalkBack legge il
  motivo ma il tocco non lo mostra ancora.

  ```kotlin
  FluidContextAction("Elimina", icon = FluidIcons.Delete, destructive = true, enabled = online,
    disabledReason = if (online) null else stringResource(R.string.needs_connection)) { delete() }
  ```
- **`destructive`** è un colore, non una conferma: l'azione parte alla scelta. Per una cosa che non si disfa, la voce apre un
  `FluidConfirmSheet` o un `FluidAlert`.
- **Il testo va a capo** (F8.71, richiesta M-80 di Pampa Mail), come nei menu di iOS. Il pannello prima si allarga fino al
  suo tetto (vedi «Il pannello»); quello che non ci sta ancora va a capo invece di finire coi puntini:
  - al testo di serie l'etichetta resta su **una** riga (una voce è una riga) e il sottotitolo, che è una frase, va a
    capo fino a **due** righe (al 100% in inglese «Theme, glass and icon with Pampa Store» si tagliava già);
  - col testo grande (`fontScale` da 1,3 in su, `FluidMenuLargeTextScale`) vanno a capo tutti e due, fino a **tre**
    righe; oltre, i puntini (TalkBack legge comunque il testo intero);
  - col testo **molto** grande (`fontScale` da 1,5 in su, `FluidMenuHugeTextScale`; F8.71b, richiesta M-98 di Pampa Mail)
    nessun tetto: la voce va a capo quanto serve, come le voci dei menu di iOS col testo d'accessibilità. Prima al 200%
    la frase di Mail senza Store finiva con «Tocca per i…».

  Le righe si misurano una volta per livello, quando il pannello sa la sua larghezza, con lo stesso tipo che le disegna
  (`FluidMenuTextWrap`); una riga che va a capo è alta quanto il testo misurato più il suo respiro (12 + 12 dp, 8 + 8 con
  il sottotitolo; F8.71b: prima si contava «una riga di `lineHeight` per ogni riga in più», che col testo grande sbagliava
  perché Android scala le lettere in modo non lineare) e disegna lo stesso massimo, quindi il testo non esce mai dalla sua
  cella e il dito sceglie la riga che vede. Una voce che sta su una riga ha l'altezza di prima **al bit**: i menu di sempre, le loro
  prove e i bilanci non cambiano. Il menu che cambia testo col pannello aperto (`FluidMenuActions`) si rimisura come
  prima; le tessere della fila non vanno a capo.

- **Il pannello che scorre e l'area sicura** (F8.71b, M-98; F8.129, M-124 e M-133). Ogni menu (`FluidMenuLayer`,
  sottomenu e `FluidMorphMenuHost`) legge `WindowInsets.safeDrawing` (barra di stato, barra di navigazione e ritagli;
  senza inset coincide al bit con l'intera finestra): il pannello non entra mai nella barra di stato né in quella di
  navigazione, nemmeno col testo al 200% su una riga alta. Un menu più alto dell'area sicura (testo molto grande, tante
  voci) non esce più dallo schermo: il pannello è alto al più l'area sicura meno i margini (`fluidMenuViewportHeight`) e
  le voci scorrono dentro di lui, ritagliate sul suo bordo. Si può trascinare la lista delle voci. Il **dito che sceglie**,
  passato al menu dal tasto o dalla riga di partenza e tenuto nei
  56 dp vicino al bordo alto o basso (ridotti al 35% dell'altezza sui pannelli bassi in orizzontale, fino a 112 dp), fa
  scorrere il menu (più veloce più è vicino, fino a ~900 dp al secondo; la goccia e il tick seguono la voce che passa
  sotto il dito fermo, e al rilascio si sceglie quella). **TalkBack** trova sul pannello l'azione di scorrimento e la sua
  misura. Un menu capovolto (aperto verso l'alto, la prima voce accanto al dito) parte dalla fine. Il dito sceglie solo
  le voci che si vedono.

  **R39 · E-162.** Quando entrano tutte le voci ma manca spazio per i due margini interni di 6 dp, il pannello
  riduce quei margini e centra le voci. Conserva l'altezza dei comandi, le separazioni e l'area sicura. Se occorre
  scorrere, una sfumatura sul vetro, alta al massimo 18 dp, indica dove continuano le voci. Arrivati in fondo,
  la sfumatura in basso sparisce e l'ultima voce ha tutto il suo spazio. L'app decide ancora le voci e il loro ordine.

  **Provarlo in Robolectric**: il testo che va a capo ha bisogno della grafica vera, `@GraphicsMode(GraphicsMode.Mode.NATIVE)`
  sulla classe di prova; senza, il testo non ha misure vere e una frase lunga «sta» su una riga. Il testo grande si dà
  con `CompositionLocalProvider(LocalDensity provides Density(densità, fontScale = 2f))` attorno al tema. Per dire se
  una voce è intera non usare `TextLayoutResult.hasVisualOverflow` (vale `true` anche per una riga coi puntini che ci
  sta): contano `multiParagraph.didExceedMaxLines`, `didOverflowHeight` e `isLineEllipsized(ultima)`. Esempi:
  `F8p71MenuWrapUiTest`, `F8p71bMenuScrollUiTest` e `R39E162MoreMenuTest` della galleria.

**La firma e la compatibilità.** Tutti i campi con un valore di serie stanno **prima** di `onClick`, perché la lambda in coda resti
l'azione. La chiamata della 3.x a sette argomenti per posizione (`FluidContextAction("X", null, false, true, false, false, {})`)
risolve sul costruttore secondario, e così quella con tutti e sette i nomi e quella con sei argomenti e la lambda in coda (Kotlin
preferisce il candidato che non usa valori di serie). Della data class cambiano tre cose rispetto alla 3.x: `copy` **per nome**
compila come prima e porta i campi nuovi (per posizione il settimo è `subtitle`); la destrutturazione a sette non è più l'azione
(`component7` è `subtitle`, `onClick` è `component10`); `equals` e `hashCode` contano i campi nuovi. Per la JVM cambia il
costruttore con i valori di serie: un modulo già compilato va ricompilato. Lo fissa `GlassCompatSignaturesTest`.

**R39 (E-144): non più una data class.** `disabledReason` sta anch'esso prima di `onClick`, e la classe tiene a mano quello che
il compilatore scriveva (come `FluidSearchSpec` in M-144): `component1`…`component11` sono quelli della R38 (`component11` è ancora
`onClick`, la destrutturazione a undici resta l'azione) e `disabledReason` è `component12`; `copy` ha il dodicesimo campo, e il
`copy` a undici della R38 resta nascosto per i binari di prima; `equals`, `hashCode` e `toString` contano anche il motivo. Il
costruttore a undici della R38 resta **visibile** coi suoi valori di serie: tiene viva la chiamata a undici per posizione con la
lambda dentro le parentesi (sul primario l'undicesimo ora è `disabledReason`), e Kotlin lo sceglie per ogni chiamata che non passa
il motivo (usa meno valori di serie): la voce che ne esce è identica. Per la JVM non cambia niente: tutte le firme della R38 ci
sono. Lo fissano `R39E144ContextActionSignatureTest` (riflessione) e `R39E144ContextActionSourceTest` (le chiamate).

## La struttura: `FluidMenuActions`, `FluidMenuOrder`, `FluidMenuElementSize`

**Cos'è.** Le regole di disposizione di un menu, da SwiftUI e UIKit: `menuOrder`, `preferredElementSize`,
`menuActionDismissBehavior`, i sottomenu. La struttura viaggia **dentro la lista**: `FluidMenuActions` *è* una lista di voci, quindi
va in ogni ingresso senza parametri nuovi, e chi non la conosce la legge come una lista.

```kotlin
class FluidMenuActions(
  val order: FluidMenuOrder = FluidMenuOrder.Automatic,
  val elementSize: FluidMenuElementSize = FluidMenuElementSize.Large,
  content: () -> List<FluidContextAction>,          // riletto a ogni ridisegno: può leggere stato
) : AbstractList<FluidContextAction>() {
  constructor(actions: List<FluidContextAction>, order: FluidMenuOrder = …, elementSize: FluidMenuElementSize = …)
  fun current(): List<FluidContextAction>
}
enum class FluidMenuOrder { Automatic, Priority, Fixed }
enum class FluidMenuElementSize { Small, Medium, Large }
```

**Uso** (da `MenusDemo`, la riga «Cartella Progetti»: la fila di simboli, un sottomenu col sottotitolo vivo, un interruttore che
lascia aperto):

```kotlin
var sort by remember { mutableStateOf("Per data") }
var previews by remember { mutableStateOf(true) }
FluidListRow(
  title = "Cartella Progetti",
  subtitle = "Ordine: $sort",
  onClick = {},
  contextActions = {
    FluidMenuActions(elementSize = FluidMenuElementSize.Small) {
      listOf(
        FluidContextAction(label = "Condividi", icon = FluidIcons.Share) {},
        FluidContextAction(label = "Preferiti", icon = FluidIcons.Filled.Star) {},
        FluidContextAction(label = "Modifica", icon = FluidIcons.Edit) {},
        FluidContextAction(
          label = "Ordina",
          subtitle = sort,
          startsSection = true,
          children = listOf("Per data", "Per nome", "Per dimensione").map { label ->
            FluidContextAction(label = label, selected = label == sort) { sort = label }
          },
        ) {},
        FluidContextAction(label = "Mostra anteprime", selected = previews, keepsMenuOpen = true) { previews = !previews },
        FluidContextAction(label = "Elimina", icon = FluidIcons.Delete, destructive = true, startsSection = true) {},
      )
    }
  },
)
```

L'ordine, su un tasto in basso (da `MenusDemo`, il palco «Priority e Fixed»):

```kotlin
FluidBarAction(
  icon = FluidIcons.MoreVert,
  contentDescription = "Priority",
  onClick = {},
  actions = { FluidMenuActions(actions = voci, order = FluidMenuOrder.Priority) },
  opensOn = FluidMenuOpensOn.Tap,
)
```

**Comportamento.**

| cosa | come |
|---|---|
| **ordine** | `Priority`: se il menu si apre verso l'alto (il pannello sta sopra l'ancora: un tasto in basso, una riga vicina al fondo) le sezioni vanno in ordine inverso e le voci di ogni sezione pure, così la prima voce scritta sta in fondo, vicino al dito; le bande seguono le sezioni. `Fixed`: sempre come scritto. **`Automatic`** usa `Priority` dal tasto (anche `FluidMorphMenuHost`) e `Fixed` dal contestuale. Per un tasto in un contenuto scorrevole che deve conservare l'ordine dichiarato si può scegliere `Fixed` |
| **fila di simboli** | `Small` e `Medium` mettono le prime voci della **prima sezione** su una fila in cima: `Small` fino a quattro simboli senza etichetta (che resta per TalkBack), alta quanto una riga; `Medium` fino a tre con l'etichetta corta sotto (`bodySmall`), alta 68 dp. Le tessere si dividono la larghezza del pannello e non la allargano; fra due tessere un filo verticale, sotto la fila una banda. Le voci della prima sezione che non ci stanno continuano nella lista. Capovolto, la fila va in fondo, con le tessere nell'ordine scritto |
| **sottomenu** | la voce coi `children` ha il gallone; scelta (col dito, anche quello che ha aperto, o con TalkBack) fa `Tap` e il menu **diventa** il sottomenu: in cima la voce madre in grassetto col gallone girato in giù, sotto i figli con le loro sezioni. Il vetro cambia forma restando dov'era (stesso centro orizzontale, stesso bordo da cui il menu era cresciuto) con la molla d'andata del menu (0,72 / 500); le voci di prima se ne vanno sfocandosi e quelle nuove arrivano sfocate e si mettono a fuoco nel tempo di un cambio di contenuto (T = 300 ms: due strati che si incrociano a ≈0,47 T con l'opacità complessiva ≈0,7, chi esce sparito a 0,66 T, chi entra nitido a T e pieno a 1,15 T): il vetro non resta mai vuoto. Sotto API 31, senza sfocatura, i due strati si passano il posto senza sovrapporsi. L'intestazione, o il **back**, torna indietro allo stesso modo; il secondo back congeda. Uno scrim toccato congeda tutto, e un congedo dentro il sottomenu riporta a casa la sagoma del sottomenu |
| **chiusura** | `keepsMenuOpen`: `Tap`, `onClick`, il menu resta; la goccia si posa e se ne va come dopo ogni rilascio |

**Dove vale.** Nei menu dell'host dei modali (azione della barra e contestuale) e in `FluidMorphMenuHost`.
La stessa dichiarazione porta la fila, l'ordine e il sottomenu anche al tasto che si trasforma.

**Non così**: un sottomenu dentro un sottomenu (Apple ne vuole uno: oltre, un menu a parte o un foglio); la fila per voci senza
simbolo (si vedrebbe l'etichetta stretta nella tessera); `keepsMenuOpen` su una `listOf(…)` fotografata, se la voce deve cambiare
aspetto.

## Il menu dal tasto e dal gruppo: la nascita di Apple

**Cosa si vede** (vetro Liquid, campo del vetro disponibile: dall'API 33, con gli shader in salute; altrimenti vedi «Senza il
campo»). Dalla sessione «contestuale» (fase tasto) i due menu nascono **come quelli di Apple**, ognuno sul suo riferimento: il tasto
singolo come il menu dal tasto del telefono (WWDC25 219 a 5:06, «B1 a»), il gruppo come la graffetta sulla foto (7:15, «B1 b»), la
stessa nascita del contestuale.

**I tempi (M6, scelta di Alessio del 28/11).** Fino ad allora ogni menu aveva l'orologio della sua clip: il tasto fermo a ~400 ms,
il gruppo, «Altro» della barra e il contestuale a ~870, i popover a 467: tre volte tanto per menu che in Apple sono lo stesso
(`UIContextMenuInteraction`). Ora **un menu che nasce da un tasto è fermo a 550 ms** (`FluidMotion.MenuBirthMillis`: il tasto, il
gruppo, «Altro», i popover, il campo con l'unità) e **il contestuale a 700 ms** (`FluidMotion.ContextMenuBirthMillis`); **le voci
si mettono a fuoco insieme in tutti i menu**, lineari in 270 ms. Ogni nascita resta la sua forma di Apple (il tasto B1 a, la
graffetta B1 b), letta a un passo diverso (`FluidMenuBirthPace`: ms della clip per ms veri, 0,73 il tasto, 1,58 il gruppo e
«Altro», 1,24 il contestuale). Le funzioni della nascita prendono ms **veri** (`pace = 1f` è la clip tal quale, per le prove della
forma); l'anticipo chiesto alla goccia resta in ms veri, perché compensa il ritardo fisico delle sue molle. Al passo più rapido la
goccia di serie (110 dp) restava indietro nella graffetta: il contestuale e il gruppo hanno una goccia più tesa, a 160 dp
(`FluidContextBirthProfile.DropReachDp`; il tasto resta a 300). Sul vetro disegnato delle tracce lo scarto da Apple allo stesso
passo è 0,02 sul bordo lontano e sulla larghezza (era 0,046 e 0,058 con la goccia di serie); la larghezza supera del 4–5% invece
del 3% di Apple (`TempiDeiMenuTracceTest`).

**La fine (M6b, dopo il Tab S9).** Il menu è fermo **del tutto** entro i tempi scelti, non solo il suo orologio. Nella
graffetta (il gruppo, «Altro», il contestuale) la coda dopo il picco del superamento (467 ms della clip, la posa a vista) arriva
a riposo `FluidMotion.MenuBirthSettleMillis` (150 ms) prima della fine dell'orologio: il gruppo e «Altro» a 400 ms, il contestuale
a 550 (`fluidContextBirthClipMillis`); la crescita, la goccia, il fagiolo, l'uovo e il superamento fino al picco sono quelli di
M6, e la goccia che insegue ha quei 150 ms per posarsi. Prima la coda finiva con l'orologio e la goccia si posava dopo: sul Tab S9
il gruppo e «Altro» erano fermi del tutto a ~650–690 ms, il contestuale a ~760–775, con movimenti sotto i 3 px. **Le voci non
saltano alla posa**: la mappa della lente segue il ritaglio della goccia finché questa si posa, e sotto un pixel di scarto
**dalla posa della goccia** (`FluidMenuLensRestPx`; la posa è `FluidMenuJourney.to`, il pannello vero, mentre il pannello delle
voci è posato all'intero) sfuma nell'identità, che raggiunge a 0,25 px (`FluidMotion.DropRestPx`, dove la goccia si dice posata).
Prima passava in un fotogramma dalla mappa del ritaglio all'identità, e in più le voci restavano spostate della frazione di
pixel fra il pannello vero e quello all'intero fino alla posa: le scritte di «Ordina», della stella e dei puntini si spostavano
di mezzo pixel tutte insieme a ~600–650 ms (`MenuFineNascitaTest`, `MenuFinePannelloInteroTest`, `FineNascitaTracceTest`,
`TempiDeiMenuLayerTest`).

Qui sotto i tempi sono
quelli **della clip di Apple**: da noi si dividono per il passo (B1 a: pieno a ~133 ms nella clip, ~183 da noi; la graffetta: pieno a
~334, ~212 nel gruppo e ~270 nel contestuale). «Altro» della barra (il trabocco, un menu contestuale aperto da un tasto) sceglie il
passo del tasto da `FluidContextLift.fromButton`, che `contextMenuAnchor` scrive per chi registra la faccia al sollevamento
(`captureOnLift`: la barra, l'unità di `FluidUnitField`).

**Dal tasto singolo** (B1 a, `FluidButtonBirthProfile`):

1. **Una goccia sul tasto.** Il tasto premuto diventa una goccia quasi quadrata, con gli angoli molto arrotondati (al 31% del lato
   corto a 33 ms, al 20% a 100 ms, poi verso il raggio del pannello): cresce dall'angolo del tasto, e il lato del tasto sul margine
   resta fermo. A 33 ms è al 58% del menu, a 67 ms all'80%.
2. **Pieno a ~133 ms, poi rilascia.** Il corpo arriva alla misura del pannello verso 110–133 ms e **sale** sopra la posa (il bordo
   lontano fino al 7–8%, il bordo vicino resta un 5% sopra il tasto) allargandosi del 3–4% a 167–200 ms; poi scende e si posa, fermo
   a ~367 ms. Nessun uovo: la sagoma è un rettangolo arrotondato che cresce.
3. **Le voci subito, ingrandite.** Entrano nei primi 33 ms (a 33 ms in Apple si legge già «Wis»), piegate e ingrandite dalla lente
   fino a 1,42×, e si mettono a fuoco in 270 ms (Apple: a fuoco a ~267 ms).

**I primi fotogrammi.** Il velo non va mai avanti alla goccia: nella nascita dal tasto e dal gruppo è la sua dissolvenza letta
sull'orologio della nascita, se questa è più indietro (`fluidMenuBirthFade`); l'animazione del velo parte infatti un fotogramma prima
dell'orologio della nascita. Velo e nascita corrono poi su un orologio costante (`FluidSteadyFrameClock`): un fotogramma lungo avanza
al più di 1/30 s, come la goccia («uno stallo non è un moto»). Fino a S4f il velo andava un fotogramma avanti e i primi fotogrammi
di un menu, i più cari e a 30 Hz a schermo fermo, facevano correre la nascita di nascosto. Sul Tab S9 «Altro» passava così dal quadrato stondato al pannello quasi pieno in 33,7 ms
(f0004 → f0005), dove B1 (a) cresce per ~133 ms.

**L'anticipo e la goccia in ritardo.** La sagoma chiesta alla goccia è quella di Apple qualche ms dopo (`FarLead`, `WidthLead`,
`NearLead`), perché la goccia la segue in ritardo; finché la goccia non ha un campione il vetro disegnato è proprio la sagoma
chiesta. L'anticipo è tarato al banco, dove la goccia campiona al secondo fotogramma a 60 Hz (`FluidMenuDropOnTimeMillis`, 33,4 ms):
sul dispositivo può partire più tardi (i primi fotogrammi lenti, uno stallo al suo primo disegno), e con l'anticipo letto
sull'orologio la sagoma disegnata nell'attesa, e quella su cui la goccia si posa, correvano avanti ad Apple, poi la goccia partiva
ferma dietro di lei. Il ritardo oltre quello del banco si sconta (`FluidMenuJourney.birthLeadAge`, `leadAge`,
`LiquidDrop.sampling`): nell'attesa l'anticipo resta quello del banco, dal primo campione conta dall'orologio meno il ritardo in
più. Al banco nulla cambia; con la goccia due fotogrammi in ritardo lo scarto da Apple da 67 ms scende da 0,12 a 0,06 (simulato
coi due bordi della goccia). Del superamento di Apple se ne chiedeva metà (`OvershootShare`): la goccia, anche tesa, ne aggiungeva
un altro 2–3%, e chiesto tutto la larghezza arrivava a 1,06 contro 1,036 di B1 (a), al banco e sul Tab S9. Da M6, al passo più
lento del tasto, la goccia ne aggiunge meno e se ne chiede l'80%: la simulazione dei due bordi dà 1,035 in larghezza e 1,073 sul
bordo lontano, quelli di Apple (con la metà 1,027 e 1,052).

**Dal gruppo** (un'azione con `menu` dentro un gruppo con lo sfondo condiviso di una barra dichiarata; B1 b, la graffetta):

1. **Le icone si sfocano ed escono** (sfocate al massimo a ~41 ms, via a ~54 ms, con le curve del cambio di contenuto della barra),
   mentre **la capsula si stringe in una goccia sul tasto premuto** (al 63–67% della sua larghezza a 33 ms, la goccia a 67 ms).
2. **La goccia sale con la lente**: limpida, ingrandisce ciò che ha sotto (67–117 ms); le voci minuscole entrano fra 67 e 117 ms.
3. **Fagiolo, poi uovo storto con la coda verso il tasto** (133–233 ms), che si stacca dalla barra (fino al 15% dell'altezza a ~234
   ms) e torna.
4. **Il corpo si allarga** a botte e **si posa nel rettangolo** col superamento di Apple (3% a 367–467 ms): pieno verso 334 ms,
   fermo verso 770–868 ms della clip. Da M6 al passo del tasto: pieno a ~212 ms, fermo a 550; voci a fuoco a 270 ms come tutti i
   menu (erano a ~334).

È la nascita del contestuale ([sotto](#la-nascita-del-contestuale-fluidcontextbirth-in-fluidcontextmenukt)) col seme sul tasto
premuto: `fluidGroupBirthSlab` raccoglie la capsula nella goccia e poi chiama `fluidContextBirthSlab`; il contorno è
`fluidContextBirthWarp` con la coda sul tasto.

**Al ritorno capsula e icone tornano insieme.** La bolla del ritorno avvolge la capsula: è la sorgente gonfiata dello stesso
margine su ogni lato (`fluidMenuReturnSlab(wrapSource = true)`), e il vetro ci si posa sopra come la goccia di B1 (a) sul tasto
(f9191–f9194). Per un tasto quadrato è il tondo di sempre; per la capsula del gruppo una pillola più larga di lei. Fino a S4g era un
tondo sul lato corto, più stretto delle icone: il ritorno passava da una pillola stretta e vuota alla capsula larga coi glifi in un
passo (scuro f0131 → f0132, chiaro f0058 → f0059). Le icone del gruppo restano spente mentre il vetro torna verso la capsula e si
riaccendono nell'ultimo tratto (`fluidMenuGroupFaceReturn`), e solo quando il
vetro le tiene già tutte e tre e non è più il menu: la copertura (`fluidMenuGroupFaceCover`) è zero finché il vetro non contiene
le icone, cresce col margine che ha attorno a loro ed è piena a 5 dp, due fotogrammi a 120 Hz dopo; è zero anche se il vetro
è più di 1,5–2 volte la capsula. Le icone si accendono intere e tutte e tre insieme (al ritorno la barra le registra senza il
ritaglio della goccia): mai a pezzi, mai la capsula vuota. Una prima regola di S4f, la capsula a 0,8 di intersezione su unione,
le teneva spente ~66 ms col vetro già attorno a loro nell'annullo. **Icone e voci non stanno mai insieme**: le voci sfumano mentre
il vetro comincia ad avvolgere la capsula, finché la fase delle icone scende da 1 a `FluidMenuGroupFaceVisiblePhase`
(`fluidMenuGroupReturnInk`, `fluidMenuGroupItemsGate`), e sono zero da lì, dove la curva d'uscita della barra comincia a rendere
visibili le icone. Da fermo a quel punto sono già quasi spente; nell'annullo sfumano in uno o due fotogrammi e le icone arrivano
dopo. La fase la scrive **un punto solo**, la superficie del menu che ha appena disegnato il vetro (`FluidMenuJourney.noteGroupGlass`,
nel suo disegno, prima del vetro): la barra, l'host e le voci la leggono e basta. La barra la vede al più un fotogramma dopo, le
voci in quello stesso, quindi le icone non sono mai avanti alle voci. E l'opacità delle icone la mette **l'host**, disegnando le
facce registrate dalla barra (`fluidMenuGroupFacesAlpha`, la curva d'uscita della barra sulla stessa fase); durante il ritorno la
barra le lascia piene. Sul Tab S9, coi marcatori `menu.group`, `menu.ink`, `menu.faces` e `toolbar.face`, lo strato delle icone della
barra non si ricalcola durante il ritorno (solo all'apertura, a fase 0 e opacità 1), e fino a S4g-ter l'host le disegnava così
com'erano appena la fase scendeva sotto lo span: icone piene sopra voci ancora vive (S4g-ter, chiaro f0129, scuro f0119), che al
banco, dove la curva della barra si ricalcolava a ogni fotogramma, non c'era. A gruppo consegnato (la capsula tolta all'ancora) le
voci sono zero, non l'inchiostro grezzo. **Da fermo le icone non aspettano il progresso** (`fluidMenuGroupFacePhase`, S4i): quando le
voci sono quasi spente (inchiostro fino a `FluidMenuGroupInkLow`, 0,2) e il vetro avvolge già la capsula (copertura da
`FluidMenuGroupCoverReady`, 0,4), la fase è quella del vetro (`fluidMenuGroupCoverPhase`). E il vetro porta le icone a piene già a
copertura `FluidMenuGroupCoverFull` (0,6), non a 1. Sul Tab S9 il vetro avvolgeva la capsula già a ~150 ms con le voci al 7–16%, ma
l'ultimo tratto del progresso teneva le icone spente fino a ~200 ms: la capsula restava quasi vuota per due campioni, ~22–23 ms (voto
S4h, chiaro f0090–f0091, scuro f0077–f0078). Rigiocati i fotogrammi veri di sedici ritorni del tablet, nessuno ha più il vetro
capsula con voci e icone tutte e due sotto 0,3.
In S4g le icone entravano col quadrato dell'inchiostro uscito, ma la curva d'uscita le dava già quasi piene a metà, e sul Tab S9
restavano voci sfocate dietro le tre icone piene (S4g-bis, chiaro f0361 e f0391–f0392). Fino a S4f tornavano col
progresso, ritagliate dalla bolla che si allargava (in scuro f0236 la stella sola, i glifi ai lati a metà), e nell'annullo a metà
nascita, col progresso già basso, comparivano sopra l'uovo e le righe (f0193–f0195). Le disegna l'host
**sopra** il suo vetro (`FluidMenuAnchor.groupFaces`, `groupFacesAbove`), e alla consegna sono già quelle della barra, che le legge
dallo stato vivo nel disegno. Fino a S4b le disegnava la barra, sotto il vetro del menu che era già capsula: 2–3 fotogrammi di
capsula vuota sul Tab S9. Una volta tornate, le icone non si spengono più in quel ritorno; nemmeno il glifo del tasto
(`FluidMenuJourney.faceAlpha`): nell'annullo la goccia arriva con la velocità della nascita e oscilla attorno al tasto, e i
puntini comparivano per un campione, sparivano sotto la goccia più piccola del tasto e tornavano (S4g, chiaro f0023–f0028). A
ritorno consegnato (`FluidMenuReturnFaceDelivered`) il glifo c'è anche se la goccia oscilla ancora, scalato su di lei.

**Le voci stanno nella lente**, sfocate (fino a 5 dp) e piegate dallo stesso campo che disegna la sagoma (la lente del contenuto,
`GlassContentLensShader.kt`: un `RenderEffect` sul solo layer delle voci); lo stesso campo ritaglia l'inchiostro anche sui fianchi
concavi. Quello che la lente ingrandisce oltre il vetro **entra schiacciato nel suo bordo**, mai tagliato: il tiro di ogni lato è
quanto le voci ne escono (`glassMenuLensOverflow`, l'uniform `lensOverflow`), così il bordo delle voci cade sul bordo del vetro, come
«Recents» e «Tracking» in B1 (a) a f9151–f9152. Fino a S4f il ritaglio della goccia tagliava a metà «Condividi» ed «Elimina» nella
nascita di «Altro» (f0007) e le icone a destra (f0009). A tiro zero la lente è quella di prima, al bit. **Le voci le ritaglia lo
shader** (`clipInk`), non un ritaglio sopra il loro strato: sotto un `clipPath` Skia rende per un `RenderEffect` solo la parte dello
strato dentro il ritaglio (uno shader della lente non dichiara quanto lontano legge), e la lente che prende le voci da fuori il vetro
trovava il bordo dello strato ripetuto o niente. Sul Tab S9 «Condividi» diventava un codice a barre al bordo alto ed «Elimina»
restava tagliata da una linea netta (S4g, chiaro f0008), mentre al banco lo strato era intero. La sagoma ritaglia per conto suo la
goccia della scelta e il livello che se ne va (`drawInMenuSilhouette`); le voci solo dove lo shader non c'è
(`GlassContentLensEffect.clips`). Per lo stesso motivo **lo strato delle voci sta sempre nella finestra**: ingrandite fino a 1,42× e
portate verso il tasto, le voci di «Altro» vicino al bordo destro dello schermo ne uscivano, e Skia dava alla lente solo la parte
dentro lo schermo: le icone di condivisione e della stella entravano tagliate (S4g-bis, chiaro f0010–f0012, scuro f0085–f0086; in
RTL, dove lo spostamento dell'inchiostro va verso l'interno, entravano intere). Il nodo delle voci porta la mappa del viaggio, per il
dito e la semantica; le celle hanno il loro layer, e l'opacità e la lente stanno su uno strato esplicito (`inkLens`) che si sposta
dentro la finestra (`fluidMenuInkOnScreen`, `fluidMenuInkFrame`) e che lo shader riporta al suo posto (l'uniform `inkShift`, zero
quando lo strato ci sta). **Lo strato della lente ha un limite** (`fluidMenuInkLimit`): le voci intere, spostate nella finestra, più
la sfocatura (`fluidMenuInkHaloPx`). Lo shader della lente può colorare anche il trasparente, e senza limite Skia alloca per il filtro
un intermedio grande quanto la finestra divisa per la scala delle voci: sul Tab S9 la prima apertura del gruppo arrivava a ~1 s
(S4g contro S4f, bisezione F7.3k; il costo era l'allocazione nel driver Adreno). La lente tira le voci verso l'esterno, quindi
quello che disegna sta dentro lo strato delle voci: il limite non toglie niente, e l'intermedio resta della misura del pannello. Il layout e le celle sono quelli del pannello a riposo, ma **il dito sceglie la voce che vede**: mentre il menu nasce le
voci stanno col corpo (staccate dalla sorgente, rimpicciolite nella goccia: nel gruppo e nel contestuale fino a ~23 dp dal loro
riquadro a 300 ms, ~45–50 dp a 200 ms, sotto i 5 dp da ~500 ms), e la selezione riporta il punto del dito attraverso la stessa
mappa con cui si disegnano (`FluidMenuSelection.pointerMap`, `fluidMenuPointerAtRest`: spostamento e scala, non la piega della
lente). Così il dito che ha aperto può scegliere durante il viaggio. Pannello, voci, faccia del tasto e card sollevata si posano
in coordinate della finestra come il vetro (`absoluteOffset`), dentro un contenitore che posa in alto a sinistra anche in RTL
(`AbsoluteAlignment.TopLeft`, nel livello dei menu e nell'host del menu che si trasforma): in RTL le voci restano nel vetro. Fino a
S4b `offset` le specchiava dall'altra parte dello schermo; fino a S4c il contenitore allineava all'inizio, che in RTL è a destra, e
`absoluteOffset` partiva da lì (x = larghezza dell'host − quella del pannello + la sua sinistra): «Altro» con le voci a destra e
tagliate, il gruppo e il contestuale col pannello vuoto (ripresa 24).

**Il congedo** da fermo: il bordo lontano cede nei primi 67 ms, poi il corpo si raccoglie in una bolla sulla colonna del tasto e si
posa in circa 233 ms. Le voci si sfocano subito (curva di 100 ms) ma **restano dentro il vetro fino a ~67 ms e se ne vanno entro
~167** (l'inchiostro di Apple, `fluidContextExitInkSpec`, lo stesso del contestuale): mai un vetro vuoto che si stringe; fino a
lì sono sfocate ma piene (`FluidMenuJourney.lensInkAlpha`). Dal tasto singolo la lente le ingrandisce anche mentre se ne vanno,
come in B1 (a): alla loro misura a 33 ms, ~1,35× a 100 ms, 1,42× a ~117 ms (`fluidMenuLensMap(returning = true)`). Quando la
bolla tocca casa, la capsula del gruppo e le sue icone tornano insieme. Le tracce del banco sono in `tools/glassbench/traces/tasto/`
e `f5a-corr/`.

**Un congedo a metà apertura torna indietro dalla sagoma che c'era**: la nascita si ferma nell'istante in cui si decide
(`retarget`) e il ritorno parte da lì, con la molla dei menu liquidi; nel gruppo l'uovo si spegne mentre il ritorno lascia la sagoma
fermata. Riaperto a metà chiusura, il menu riprende la nascita dall'istante del suo progresso.

**Il punto di luce** è acceso di serie (`LocalFluidMenuPointOfLight`, vero); dall'API 33. Un'app che non lo vuole lo spegne una volta
sola, attorno all'host:

```kotlin
CompositionLocalProvider(LocalFluidMenuPointOfLight provides false) {
  FluidGlassModalHost(state = modals, backdrop = backdrop)
}
```

**La sorgente.** Il viaggio parte dalla sagoma vera dell'elemento: il tasto come il dito lo sta gonfiando (`fluidPressedBounds`, mai
il rettangolo a riposo, che sarebbe un sussulto all'indietro proprio dove l'occhio guarda), o la capsula del gruppo letta dal
registro del piano della barra (`rememberFluidToolbarTransitionSource`, vedi [toolbar.md](toolbar.md)). Se il pezzo non c'è (una
barra scritta con `actions`, un tasto fuori da un contenitore) la sorgente è il tasto. Un'azione finita in «Altro» porta le sue voci
in quel menu.

**Senza il campo** (vetro Classic, API sotto la 33, shader del campo non sani) il menu dal tasto fa il viaggio di prima: la sagoma
cresce dal tasto con la molla d'andata (0,72 / 500), le voci arrivano fra il 40% e il 75% del viaggio ritagliate nel corpo, nessuna
lente né punto di luce, e il ritorno usa la molla lenta (rigidezza 158, ≈0,5 s).

## Il tasto che si trasforma: `FluidMorphMenuButton`, `FluidMorphMenuHost`, `FluidMorphMenuState`

**Cos'è.** Il tasto che *si espande* nel proprio menu: la capsula del tasto viaggia fino a essere il pannello e al congedo torna
capsula. Il viaggio è quello in tre tempi, con le voci nella lente e il punto di luce. Il predecessore (`FluidGlassMenuButton`) faceva
comparire il pannello *sopra* il tasto: due superfici e una staffetta. Qui la superficie è una.

```kotlin
@Composable
fun FluidMorphMenuButton(
  state: FluidMorphMenuState = LocalFluidMorphMenuState.current ?: rememberFluidMorphMenuState(),
  actions: () -> List<FluidContextAction>,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  text: String? = null,
  icon: ImageVector? = null,
  backdrop: GlassBackdropState,           // obbligatorio: il fondale del tasto
  enabled: Boolean = true,
  opensOnTap: Boolean = false,
)

@Composable
fun FluidMorphMenuHost(state: FluidMorphMenuState, backdrop: GlassBackdropState, modifier: Modifier = Modifier)

val LocalFluidMorphMenuState: ProvidableCompositionLocal<FluidMorphMenuState?>
```

Tutti i parametri: [api/fluid-physics.md](../api/fluid-physics.md).

**Uso** (da `MenusDemo`, il palco in cima alla pagina: «Azione» si tiene premuto, «Ordina» si apre al tocco):

```kotlin
val menu = rememberFluidMorphMenuState()
var order by remember { mutableStateOf("Per data") }
CompositionLocalProvider(LocalFluidMorphMenuState provides menu) {
  FluidMorphMenuButton(
    actions = {
      listOf("Per data", "Per nome", "Per dimensione").map { label ->
        FluidContextAction(label = label, selected = label == order) { order = label }
      }
    },
    onClick = {},
    text = "Ordina",
    backdrop = backdrop,
    opensOnTap = true,
  )
  FluidMorphMenuHost(state = menu, backdrop = backdrop)   // alla radice, o nel palco: il menu cresce dentro l'host
}
```

**Comportamento.**

- **L'ancora** è una capsula di vetro con i gesti dei tasti (`FluidPressFeedback.Expand`: cresce e si illumina sotto il dito, 46 dp
  di altezza, 20 dp di margine laterale). Tocco = `onClick` (un `PressClick` come ogni tasto), tenuto premuto = menu (un solo `Open`,
  e il dito passa al menu), `opensOnTap` = il tocco apre (con un `Open`, non un `Tap`).
- **Mentre il menu è in scena l'ancora non disegna niente**, e al suo posto, allo stesso pixel, sta la superficie dell'host: un
  cambio di proprietario, mai un alpha di un vetro sopra un altro vetro. Lo spazio resta riservato.
- **Il pannello sta sopra il tasto se ci sta, altrimenti sotto**, col centro il più vicino possibile al tasto e sempre dentro i
  margini dell'host (16 dp): un menu che nasce da un tasto in basso cresce verso l'alto.
- **L'apertura è sincrona.** `openFrom` risolve il pannello con le misure che l'host ha scritto al suo ultimo layout, installa il
  viaggio e nasconde il tasto *nello stesso istante del gesto*: il primo fotogramma dell'host è già la sagoma sul tasto.
- **Un tocco fuori, ovunque**, chiude (in silenzio): se l'host è in un palco, le quattro fasce attorno le disegna l'host dei modali,
  l'unico che vede tutto lo schermo. Il **back** chiude prima di qualunque pagina: l'host compone il suo `BackHandler` solo mentre il
  menu è aperto, quindi è il gestore registrato per ultimo anche sopra un `FluidPageHost` annidato. Il congedo lo toglie.
- **Riaprire dallo stesso tasto mentre si chiude è un'inversione**: il viaggio torna verso il pannello da dove si trova.
- Il colore del testo dentro l'host è `onSurface`.

**`FluidMorphMenuState`.** `isOpen` (dal gesto alla richiesta di congedo), `isOnScreen` (finché c'è qualcosa in scena, ritorno
compreso), `dismiss()`, e `open(bounds, text, icon, items, content)`: apre dalla sagoma di `bounds` (pixel della radice) **senza il
dito**, per un tasto tuo. Chi lo usa nasconde la propria ancora finché `isOnScreen` è vero. `LocalFluidMorphMenuState` evita di
passare lo stato livello per livello: l'app lo fornisce una volta e il tasto lo prende da solo.

**Trappole.**

- *Il tasto non apre niente e non vibra*: manca il `FluidMorphMenuHost` composto (l'apertura legge le sue misure). Con `opensOnTap`
  il tocco è morto (non chiama `onClick`).
- *Il tasto ha il proprio stato*: senza un `LocalFluidMorphMenuState` e senza `state`, il default è `rememberFluidMorphMenuState()`,
  uno stato che nessun host pilota. Il tasto fa `onClick` e il menu non si apre.
- *Un solo menu per stato*: se un menu è in scena e un secondo tasto prova ad aprire, la richiesta è ignorata (`openFrom` ritorna
  falso e `Open` non suona). Per due menu simultanei servono due stati.
- *Il tasto non riappare appena il menu si chiude*: è voluto. Il congedo aspetta che anche la coda della goccia
  (`physics.liquid.quiet`) si sia posata sulla sagoma del tasto, o il tasto vero comparirebbe sopra una goccia ancora in moto.

**Non usarlo quando** il tasto non è una capsula di vetro (nella barra c'è `FluidBarAction(actions)`) o non hai un punto in cui
montare l'host.

## L'azione della barra: `FluidBarAction(actions, opensOn)` e `action(menu = …)`

**Cos'è.** L'azione in una barra (una lente di vetro da 46 dp sul fondale condiviso della barra) con un menu facoltativo. Con
`actions` non nullo l'azione diventa l'**ancora di un menu** dell'host dei modali, con lo stesso viaggio in tre tempi del tasto che
si trasforma. Nella barra dichiarata (`toolbar { … }`) la stessa cosa è `action(id, icon, label, menu = { … })`, e dentro un gruppo
con lo sfondo condiviso il vetro che diventa il menu è quello del gruppo intero.

```kotlin
@Composable
fun FluidBarAction(
  icon: ImageVector,
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  actions: (() -> List<FluidContextAction>)? = null,
  opensOn: FluidMenuOpensOn = FluidMenuOpensOn.LongPress,
  tint: Color = Color.Unspecified,
)
// con un contenuto tuo (un avatar) al posto dell'icona: stesso menu, stessa regola
@Composable
fun FluidBarAction(contentDescription: String?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
  actions: (() -> List<FluidContextAction>)? = null, opensOn: FluidMenuOpensOn = FluidMenuOpensOn.LongPress,
  content: @Composable () -> Unit)

enum class FluidMenuOpensOn { LongPress, Tap }
```

**Uso** (da `MenusDemo`): la stella si tiene premuta, i tre puntini si aprono al tocco; poi il gruppo di una barra dichiarata.

```kotlin
FluidBarAction(icon = FluidIcons.Filled.Star, contentDescription = "Preferiti", onClick = {}, actions = { demoActions(pick) })
FluidBarAction(
  icon = FluidIcons.MoreVert,
  contentDescription = "Altro",
  onClick = {},
  actions = { demoActions(pick) },
  opensOn = FluidMenuOpensOn.Tap,
)

FluidScreen(
  title = "Foto",
  toolbar = {
    group(id = "photo-tools", placement = FluidToolbarPlacement.BottomBar) {
      button("share-photo", FluidIcons.Share, "Condividi foto", { pick("Condividi foto") })
      button("star-photo", FluidIcons.Filled.Star, "Preferiti foto", { pick("Preferiti foto") })
      action("photo-menu", FluidIcons.MoreVert, "Menu del gruppo") { demoActions(pick) }
    }
  },
) { /* contenuto */ }
```

**Comportamento.** Il pannello si posa **sull'ancora** (`OverAnchor`: il bordo da cui si allontana resta fermo, così il tasto non
salta nel fotogramma in cui si apre), verso il basso se ci sta, altrimenti verso l'alto dal bordo basso dell'ancora. La sagoma parte
dal tasto *premuto* (`FluidPressFeedback.ExpandRound`), con la pelle, la lente e l'inchiostro del tasto com'è adesso, anche a metà di
un giro sul nero; la faccia (l'icona) se ne va entro il 35% del viaggio. Con `Tap` il tocco apre senza il dito (il menu si sceglie
toccando) e suona `Open`; con `LongPress` il click lungo apre e passa il dito, suonando `Open` solo se il menu si apre.
`FluidMenuOpensOn` vale solo per questo ingresso: il tasto che si trasforma ha il booleano `opensOnTap`, l'azione della barra
dichiarata apre al tocco e tenendo premuto.

**Trappole.** *Senza `FluidGlassModalHost` il menu non si apre*; con `opensOn = Tap` e senza host il tasto è **morto** (il tocco
chiama l'apertura, non `onClick`). Con `actions = null` è il vecchio tasto della barra e nient'altro.

## Il menu contestuale: `Modifier.fluidContextMenu`, `rememberFluidContextMenu`, `fluidContextMenuAnchor`

**Cos'è.** Tieni premuta una riga o una tessera: l'elemento si **solleva** (diventa una card di vetro sorella della sua immagine, o
l'anteprima che gli dai), la pagina va **dietro uno scrim più scuro di quello dei menu, con una sfocatura leggera**, e il pannello
cresce accanto, da una goccia appesa al bordo della card, sotto il dito. Due forme e non una, e la divisione non è ordine: un
`detectTapGestures { onLongPress }` accanto al `combinedClickable` di una riga **non scatta mai** (il click consuma il gesto e il click
lungo viene mangiato in silenzio). Chi gestisce già i click apre il menu dal **proprio** click lungo con
`FluidContextMenuController.open()`; `Modifier.fluidContextMenu` è la forma comoda per gli elementi che *non* gestiscono click.

```kotlin
@Composable
fun Modifier.fluidContextMenu(
  actions: () -> List<FluidContextAction>,
  enabled: Boolean = true,
  previewShape: Shape? = null,                  // la forma del sollevamento: contentShape(.contextMenuPreview, _)
  preview: (@Composable () -> Unit)? = null,    // un'anteprima diversa dall'elemento: contextMenu(menuItems:preview:)
): Modifier

@Composable
fun rememberFluidContextMenu(
  actions: () -> List<FluidContextAction>,
  tint: Color? = null,
  previewShape: Shape? = null,
  preview: (@Composable () -> Unit)? = null,
): FluidContextMenuController

@Composable
fun Modifier.fluidContextMenuAnchor(
  controller: FluidContextMenuController,
  press: FluidContextAnchorPress = FluidContextAnchorPress.Delayed, // R39 (P-81): come risponde al dito prima del menu
): Modifier

class FluidContextAnchorPress { companion object { val Delayed; val Immediate; val GlowOnly } }

class FluidContextMenuController { val isOpen: Boolean; fun open(): Boolean; fun dismiss() }
```

**Uso.** Una tessera con la foto che, tenuta premuta, diventa la sua anteprima più grande (da `MenusDemo`, «Anteprima e forma»):

```kotlin
val photo = remember { generateMeasurePhoto() }       // nella tua app, la tua immagine
Box(
  modifier = Modifier
    .size(96.dp)
    .clip(ContinuousCornerShape(FluidRadius.Card))
    .fluidContextMenu(
      actions = {
        listOf(
          FluidContextAction(label = "Condividi", icon = FluidIcons.Share) {},
          FluidContextAction(label = "Mi piace", icon = FluidIcons.Filled.Favorite) {},
          FluidContextAction(label = "Elimina", icon = FluidIcons.Delete, destructive = true, startsSection = true) {},
        )
      },
      previewShape = ContinuousCornerShape(FluidRadius.Group),
      preview = {
        Box(modifier = Modifier.width(280.dp).height(180.dp)) {
          Image(bitmap = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
      },
    ),
) {
  Image(bitmap = photo, contentDescription = "Foto", contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
}
```

Un tondo che si solleva tondo (la sagoma del vetro e il ritaglio dell'immagine sono la stessa forma), e una card che non ha click
suoi, col sollevamento di serie:

```kotlin
Box(
  modifier = Modifier
    .size(64.dp)
    .clip(CircleShape)
    .fluidContextMenu(actions = { voci }, previewShape = CircleShape),
)
Box(
  modifier = Modifier
    .fillMaxWidth()
    .height(96.dp)
    .clip(ContinuousCornerShape(FluidRadius.Card))
    .fluidContextMenu(actions = { voci }),
)
```

Per un elemento con click propri (è quello che fa `FluidListRow` dietro `contextActions`):

```kotlin
val menu = rememberFluidContextMenu(actions = { voci })
Box(
  modifier = Modifier
    .fluidContextMenuAnchor(menu)
    .combinedClickable(onClick = { apri() }, onLongClick = { menu.open() }),
)
```

**Comportamento.**

- **L'ancora registra solo mentre un dito è giù.** `fluidContextMenuAnchor` osserva il tocco nel passaggio *Initial* senza consumare
  niente, e dipinge l'elemento in un `GraphicsLayer` fra il tocco e il rilascio: a riposo una lista di ancore non costa nulla. Mentre
  il dito è giù l'elemento si gonfia del 2% e accende la luce dei controlli di vetro (con il movimento ridotto non si gonfia).
- **Bagliore e gonfiore aspettano il dito fermo, su ogni ancora** (R39, P-81 di PampAI). Il modello è quello di iOS: un tocco
  breve o uno scorrimento non fanno gonfiare niente, la reazione arriva quando parte la pressione lunga. Di serie
  (`press = FluidContextAnchorPress.Delayed`) ogni ancora fa come le righe di lista (sotto): bagliore e gonfiore partono dopo
  `FluidContextRowHighlightDelayMillis` (80 ms) di dito fermo e non partono se il dito si alza o scorre prima. Prima di
  R39 un'ancora qualsiasi premeva al contatto: la risposta di Aria, un elemento grande, sobbalzava a ogni tocco e a ogni
  scorrimento che partiva dal testo. Il gonfiore ha anche un **tetto in dp**: il 2%, ma il lato lungo cresce al più di 6 dp
  (`FluidContextAnchorSwellCapDp`; fino a 300 dp vale il 2% di sempre, una risposta alta 800 dp cresce di 6 dp invece che di
  16). Per i casi particolari:
  - `FluidContextAnchorPress.Immediate`: bagliore e gonfiore al contatto, come prima, per un elemento il cui tocco apre il
    menu (i tasti della barra e l'unità di `FluidUnitField` lo usano già: registrano la faccia al sollevamento);
  - `FluidContextAnchorPress.GlowOnly`: solo il bagliore, dopo gli stessi 80 ms, e mai il gonfiore (un fumetto con la coda,
    una cella di una griglia fitta).
  Con il movimento ridotto nessun gonfiore, in tutti e tre. `Modifier.fluidContextMenu` usa il ritardato di serie. La firma
  di prima, senza `press`, resta nel bytecode (nascosta).
- **Quello che sporge resta nella card** (R39, N-E3). Un elemento che disegna un poco oltre il suo nodo (la puntina di
  1 × 4 dp della codina della domanda di `FluidQuestion`, P-83) sollevato perdeva la sporgenza: la registrazione la tiene (un
  `GraphicsLayer` non ritaglia ai suoi limiti), ma la card ritaglia l'immagine alla sua forma. Ora quello che sta **fuori dal
  rettangolo** dell'elemento, fino a 6 dp (`FluidLiftedPreviewBleed`), si disegna accanto alla card con la stessa mappa
  (`FluidLiftedPreviewOverflow`): cornice, forma e angoli della card non cambiano, e un elemento che non sporge è identico al
  pixel. Il limite: quello che sta dentro il rettangolo ma fuori dalla forma (l'angolo arrotondato) resta tagliato, perché è
  il ritaglio che arrotonda gli angoli di una riga; chi disegna una sporgenza su un angolo passa una `previewShape` che la
  comprende. Il primo pixel attorno al rettangolo resta alla card (`FluidLiftedPreviewEdgePx`): disegnato due volte, il
  bordo antialiasato faceva un filo lungo i lati, oltre gli angoli arrotondati.
- **Aperto senza un dito sull'ancora** (4.0, F8.67, richiesta M-76 di Pampa Mail): se `open()` arriva da un altro bersaglio
  (il tocco su un elemento della barra che sta sopra il contenuto, un tasto accanto) o da TalkBack, niente è stato registrato
  durante la pressione, e l'ancora registra la sua faccia **una volta al sollevamento**. Prima la card sollevata era vuota
  (il cerchio bianco dell'avatar di Mail nella barra dell'host). Aperto dal click lungo sull'ancora, niente cambia.
- **Il gesto preso da un antenato spegne la luce; su una riga di lista bagliore e gonfiore aspettano il dito fermo**
  (4.0, F8.39 M-03; F8.129 M-126 e M-138 di Pampa Mail). Su una riga di lista (`listRow = true`, `FluidListRow` con
  `contextActions`) bagliore e gonfiore del click lungo (`1,02×`) non partono più al contatto: aspettano
  `FluidContextRowHighlightDelayMillis` (80 ms) con il dito fermo entro il 20% dello slop (`FluidRowStillSlopFraction`) e
  usano `waitsForArrival = false`, così un tocco breve non accende il bagliore né gonfia la riga oltre i lati della card
  (M-138 sul tablet scuro) e uno scorrimento a 120 Hz che parte subito non la accende affatto (M-126). Quando invece un
  dito tenuto fermo ha già acceso la luce e poi la lista attorno prende il gesto per scorrere (o un gesto di lato, o un
  secondo dito, o supera lo slop) prima che il menu si apra, l'ancora lo vede nel passaggio *Final* e `cancel()` porta
  subito a zero luce e gonfiore senza aspettare l'arrivo della molla né fare la coda del ritorno; fino al rilascio
  l'elemento non si registra più. Vale per ogni ancora: dentro `FluidListGroup`, dentro `fluidGroupedItems` (la riga di
  Mail) e da sola. A menu aperto il dito è del menu e niente cambia.
- **Il sollevamento è continuo.** Al click lungo la card parte dalla scala che l'elemento ha **sotto il dito** (`fluidLiftStartFraction`:
  la riga gonfiata e la card sono lo stesso rettangolo) e cresce al 3% **attorno al centro** (`fluidLiftedFrame`) con la molla del
  menu, oltrepasso compreso. La partenza resta ferma per tutta l'andata e torna viva al ritorno: a dito alzato la card finisce
  esattamente sull'elemento a riposo, che ricompare nella pagina nello stesso fotogramma. L'immagine **segue la sagoma del vetro**
  (`fluidLiftContentMap`: centrata, una scala sola, il minore dei due rapporti dei lati). Aperto, l'elemento non si disegna più nel suo
  posto (lo spazio resta riservato) e torna alla pagina **solo a uscita finita**.
- **Un'azione che toglie l'elemento** (archivia, elimina: l'app lo toglie dalla lista nel suo `onClick`) non lascia un buco né
  un salto (4.0, F8.39, richiesta M-03 di Pampa Mail). In una lista con l'animazione degli elementi (`fluidGroupedItems`,
  `animateItem`) le righe sotto salgono con la loro molla mentre il menu si chiude; quando l'elemento esce dalla composizione
  con il menu ancora in scena o in uscita, la voce **si ritira** (`retire`, come un avviso): il menu e il velo finiscono la loro
  uscita, la card **si dissolve dov'è** in 180 ms (`FluidContextOrphanFadeMillis`; non c'è più una riga su cui posarsi) e
  l'immagine registrata resta viva finché lei la mostra. Prima la voce si toglieva dall'host nel fotogramma in cui l'elemento
  usciva, e menu, velo e card sparivano di colpo a metà uscita. Niente da cambiare nell'app; vale anche quando l'elemento esce
  per un'altra ragione (una pagina che cambia). Se l'app toglie l'elemento più tardi, a menu chiuso, la riga è già tornata e la
  lista la porta via con la sua animazione.
- **Col menu già chiuso la card se ne va subito** (4.0, F8.109, M-115 di Pampa Mail). Dopo che il menu si è chiuso la card
  sollevata resta nell'host ancora un po' (circa 320 ms) mentre torna sulla riga e si posa. Se l'app toglie la riga in
  quel momento (Mail archivia appena il menu si chiude), la card «a casa» faceva la dissolvenza orfana di 180 ms **sopra**
  le righe che salgono: per qualche fotogramma il testo della riga tolta stava sopra quello della riga sotto. Ora la
  dissolvenza c'è solo col menu ancora aperto (la card è sollevata e si vede che se ne va); col menu chiuso o che si
  chiude la card sparisce nel fotogramma in cui la riga esce, e la riga la porta via la lista, sotto le righe che salgono
  (la lista disegna le righe che escono sotto quelle vive). Niente da cambiare nell'app.- **Lo sfondo** (scelta di Alessio: «scurito con una sfocatura leggera») ha un livello suo, più scuro di quello dei menu dal tasto. Tre
  candidati: **A** 18% / 30% di nero (chiaro / scuro), sfocatura 3,75 dp; **B** 24% / 38%, 5 dp; **C** 32% / 48%, 6,5 dp. Di serie
  **C**, scelto sulle catture S10a. Nessuno passa i 7 dp di sfocatura: oltre ~8 dp uno scrim a tutto schermo
  trasmette la media della pagina. La pellicola della finestra del menu porta lo stesso nero, perché campiona la pagina cruda: un
  livello cambiato in un posto solo farebbe un menu più chiaro o più scuro della pagina attorno. iOS 26 scurisce soltanto: la
  sfocatura è la deroga voluta. Nelle build di debug e di misura il livello si cambia senza ricompilare, con la manopola
  `ctxscrim=a|b|c` della diagnostica (`--es gallery.tune ctxscrim=a`, o la riga «Sfondo del contestuale» della galleria): vale dal
  contestuale successivo.
- **L'anteprima personalizzata** (`preview`) è composta dall'host alla sua taglia (al più larga quanto lo schermo meno i margini e alta
  il 55% dello schermo), centrata sull'elemento e dentro i margini. La card va dall'elemento all'anteprima e i due contenuti si
  scambiano **attraverso la sfocatura** (l'elemento se ne va fra 0,05 e 0,45 del sollevamento, l'anteprima arriva fra 0,15 e 0,6,
  sfocati fino a 8 dp per la parte che manca, coi bordi tenuti: `Clamp`, non `Decal`). Il vetro della card, con un'anteprima
  personalizzata, è la piattaforma dell'anteprima: arriva e se ne va con lei (al cubo della sua opacità), così nello scambio, quando i
  contenuti sono in parte trasparenti, dietro non traspare la pellicola chiara né il filo di luce del vetro — il bordo bianco attorno
  alla foto che rientrava (S10a, ritrovato da S4 sul tablet). **Il contorno dello scambio è uno solo, quello del corpo**: le due
  immagini (l'elemento che se ne va e l'anteprima che arriva) lo riempiono con una scala sola, la maggiore dei due lati
  (`fluidLiftContentMap(fill = true)`), e un ritaglio comune sulla sagoma di adesso taglia quello che sporge; il vetro sta sotto di
  loro sulla stessa sagoma (`fluidLiftMaterialFrame`). Fino a S4c ogni immagine aveva la sua cornice, scalata per stare dentro: con
  proporzioni diverse (una tessera quadrata, una foto larga) nello scambio si vedevano due contorni, il filo chiaro attorno alla
  tessera al ritorno e, nel tema scuro, i suoi bordi colorati come secondo profilo (ripresa 22). Nel gonfiore dell'arrivo l'anteprima
  perde qualche punto ai fianchi invece di lasciare il vetro scoperto. Una riga senza anteprima non cambia: è lei stessa il vetro, e
  la sua immagine sta dentro la card. La taglia si misura al primo fotogramma, in cui card e goccia sono ancora spente.
- **La forma** (`previewShape`) è la sagoma del vetro e il ritaglio dell'immagine insieme. Una forma ad angoli (`RoundedCornerShape`,
  `CircleShape`, `ContinuousCornerShape`) dà i suoi raggi; un rettangolo, angoli vivi; una forma libera ritaglia l'immagine com'è, ma il
  vetro resta il rettangolo arrotondato dei pannelli (il campo di Fluid-physics è fatto di lastre). Senza forma: il raggio dei
  pannelli (22 dp).
- **Il menu nasce da una goccia** di 28 dp appesa al bordo della card che guarda il pannello, sotto il dito (o al centro), che entra
  nella card di 4 dp; il punto d'origine è fermato all'apertura. Sotto il dito anche fuori dalla colonna del pannello (dentro la card:
  fino a S4b era tenuta sopra il pannello, e col dito sul bordo della riga nasceva spostata): il corpo va verso il pannello
  inclinandosi, con la coda verso il dito. Il pannello sta **accanto, mai sopra** (`BesideAnchor`, sempre dentro
  `safeArea` di `WindowInsets.safeDrawing`): sotto la card se ci sta, altrimenti sopra, a 12 dp, centrato e dentro i
  margini. Dalla F8.129 (M-133), se il pannello intero non ci sta né sotto né sopra (telefono in orizzontale, schermo
  basso), prova prima di lato (a destra o a sinistra quando c'è spazio libero, per esempio accanto a una barra laterale,
  con la goccia sul bordo verticale della riga); se la riga è a tutta larghezza e lo spazio libero sopra o sotto ospita
  almeno due righe (`minScrollHeightPx`), il pannello si restringe lì e scorre senza coprire la riga sollevata. Solo se
  non resta spazio utile ripiega dentro l'area sicura.
- **La nascita è quella di Apple sulla foto** (WWDC25 219 a 7:15, il tasto graffetta che diventa menu: la clip che Alessio ha scelto
  come modello, letta fotogramma per fotogramma), con il campo Liquid. Un orologio in millisecondi suo (`FluidContextBirth`) guida
  la sagoma con i profili misurati (`FluidContextBirthProfile`, interpolati senza rimbalzi inventati): la goccia esce dalla card in 50
  ms; a 67 ms è una goccia piccola, a 100 ms un fagiolo con le voci minuscole dentro; poi cresce verso il lato lontano **staccandosi
  dalla card** (il bordo vicino si allontana fino al 15% dell'altezza a ~234 ms e poi torna), è larga quanto il pannello a ~334 ms,
  supera una volta sola del 3% (prima il bordo lontano, a 367–467 ms, poi la larghezza, a 400–534 ms) ed è ferma a ~770 ms (tempi
  della clip: da M6 il contestuale li percorre in 700 ms invece di 867,5, cioè ×0,81: pieno a ~270 ms, fermo a 700). Gli angoli
  restano quelli della goccia fino a ~200 ms e arrivano al raggio del pannello a ~367 ms (quelli verso la card più tardi: in viaggio è
  un uovo con la coda verso la card; mai oltre il 78% di mezzo lato, perché il ritaglio delle voci segua la goccia). Ogni lato va dal bordo del seme a quello del pannello: un seme sul bordo cresce dalla parte
  opposta, come la graffetta. La sagoma chiesta alla goccia è quella di Apple **qualche ms dopo** (l'anticipo misurato sul banco,
  18–51 ms), perché il corpo liquido insegue in ritardo: è il corpo che si vede a stare su Apple. **Il contorno non è un rettangolo
  che cambia misura**: la goccia insegue un contorno deformato (`FluidDropWarp`, dato a `driveExternally(travelWarp = …)`) lungo
  l'asse dal seme sotto il dito al lato lontano del pannello, e finché è piccola ha le **proporzioni della goccia di Apple** (tonda a
  67 ms, alta a 100–133 ms, larga 0,64 della sua altezza a 100 ms) e non quelle del pannello, che per un menu largo darebbero una
  pillola; fra 133 e 300 ms si allarga fino alla frazione del pannello. A 67 ms è una goccia grassa sulla card e più stretta in
  avanti, tutta lente (limpida, ingrandisce ciò che ha sotto, velo diradato); a 100 ms un fagiolo; a 133–200 ms un uovo con la testa lontana e la coda verso la
  card (un dito sul bordo della riga inclina l'asse, e l'uovo si piega verso il dito); a 234–300 ms un corpo a botte; da 400 ms
  nessuna deformazione. La stessa deformazione vale per la molla della goccia, l'anello disegnato, il ritaglio delle voci (che
  lascia fuori coda e punta) e la lente; la lente della goccia torna al vetro del profilo a ~200 ms. Le voci entrano nella goccia
  fra 67 e 117 ms (prima è solo lente), alla sua scala, piegate dalla lente e sfocate; nitide a 270 ms, con la messa a fuoco di tutti
  i menu (M6; fino ad allora a 334 ms con una curva sua). La card sollevata **non** rallenta col menu: ha la sua molla, quella di
  prima (`dropOpen`, posata a ~200 ms, prima del menu). Senza campo (o col movimento ridotto) il
  menu fa il viaggio dei menu di sempre.
- **Il congedo** è il ritorno del menu dal tasto (sul contorno, 233 ms: il corpo che crolla nella goccia e la goccia che rientra
  nella card) con l'inchiostro di Apple (B1 a, scelta di Alessio del 2026-11-19): le voci si sfocano subito ma restano piene dentro
  il vetro fino a ~67 ms e se ne vanno entro ~167 ms (`fluidContextExitInkSpec`), senza mai un vetro vuoto che si stringe. Dalla
  F8.128 (M-123 di Pampa Mail) **anche il vetro** se ne va con le voci: la sagoma crolla verso la riga e si spegne con il loro
  inchiostro, e a ~167 ms non resta niente. Fino ad allora il ritorno teneva il vetro acceso fino alla fine (233 ms): dopo
  l'inchiostro, un riquadro sfocato e vuoto sopra le righe già nitide e poi un disco scuro sopra il testo della riga accanto
  (la goccia che rientrava nel bordo della riga, sull'emulatore di Mail); sul Samsung S25, con la riga tolta ~150 ms dopo
  «Archivia», un pezzo di vetro fermo sopra la riga che sale. Una riga non è vetro: la goccia non ha dove posarsi. Il menu
  dal tasto e dal gruppo non cambiano (lì la goccia rientra nel vetro del tasto). I menu
  dal tasto e dal gruppo tengono i ~90 ms. Un congedo a nascita in corso parte dalla sagoma che c'era, senza salti.
  Al ritorno il materiale dell'anteprima cede il bordo all'elemento registrato durante lo scambio dei contenuti.
- **Il colore** di chi ha alzato il menu (`tint`, che `FluidVividCard` passa da sola) va sulla card sollevata, **non** sul pannello: il
  menu è chrome, e la chrome non prende il colore di ciò che l'ha chiamata.
- `open()` ritorna `false` senza host, con un menu già aperto o con zero voci: chi chiama suona `Open` **solo se ritorna vero**
  (`FluidListRow` altrimenti ripiega sul suo `onLongClick`). L'ancora usa `boundsInRoot` (ritagliati dagli antenati): una riga mezza
  fuori dal bordo di una lista alza la parte visibile. Il relè del dito consuma già nell'Initial: la `LazyColumn` attorno resta ferma
  mentre il dito scorre sul menu.

**Trappole.**

- *Il menu non parte mai da una riga cliccabile*: hai usato `Modifier.fluidContextMenu` su un elemento che consuma i click.
- *Non si apre e non vibra*: manca `FluidGlassModalHost` (`rememberFluidContextMenu` prende `LocalFluidGlassModalHostState`).
- *L'ancora esce dalla composizione a dito giù* (una riga di `LazyColumn` rimossa): il gesto si annulla, il menu **resta aperto** e
  nessuno sceglie.
- *Un `GraphicsLayer` rilasciato*: il pannello lo ridisegna dentro un `runCatching`; se la riga è sparita il pannello si apre comunque,
  senza immagine e con le sue azioni.

## `FluidGlassMenuButton` (deprecato)

Il tasto che fa comparire il pannello *sopra* il tasto (due superfici). Passa comunque dal pannello, dal viaggio e dal dito dei menu
nuovi, ma ha un'apertura sua. `shape` e `contentDescription` non hanno corrispondente nel nuovo. Migrazione: alla radice, accanto a
`FluidGlassModalHost`, `rememberFluidMorphMenuState()` + `FluidMorphMenuHost(state, backdrop)` sopra la tab bar; dove c'era
`FluidGlassMenuButton(actions, onClick, text, icon)`, ora `FluidMorphMenuButton(state, actions, onClick, text, icon, backdrop)`. Le
azioni della barra con `FluidBarAction(actions)` **non passano di qui** e non cambiano.

## Come funziona dentro

### Il viaggio (`FluidMenuJourney`)

Un progresso geometrico per i due versi (0 = l'ancora, 1 = il pannello, può superare 1) che guida la finestra di Fluid-physics con
`driveExternally`. Col campo del vetro i menu dal tasto e dal gruppo nascono come Apple (`prepare(appleBirth = true)`, che
`FluidMenuLayer` e `FluidMorphMenuHost` chiedono per i menu liquidi con un'ancora): un orologio in millisecondi
(`FluidMenuJourney.birthClock`) guida la sagoma (`fluidButtonBirthSlab`, `fluidGroupBirthSlab`) e il suo contorno (nel gruppo),
e il progresso del viaggio corre nello stesso fotogramma sul bordo lontano di Apple (`fluidMenuBirthProgress`): è il numero che
leggono gli altri pezzi (materiale, lente delle voci, punto di luce, verso della chiusura). Senza la nascita (le tracce storiche) il
menu dal tasto segue `fluidMenuButtonTravel` e quello dal gruppo `fluidMenuJourneySeed`. Il contestuale Liquid ha una nascita sua
(`FluidContextBirth`, sotto). Il viaggio senza campo interpola fra seme e pannello.

| la nascita dal tasto e dal gruppo | valore |
|---|---|
| modelli | il tasto: B1 (a), f9148 → f9160, contorni letti sul video HD (±6 px, la posa sui bordi di f9156–f9170); il gruppo: B1 (b), la graffetta, i profili del contestuale |
| orologio | lineare, in ms veri: 0 → 550 ms dal tasto e dal gruppo (`FluidMotion.MenuBirthMillis`, M6; erano 400,4 e 867,5); i profili si leggono a `ms × passo` (`FluidMenuBirthPace.Button` 0,728, `.Group` 1,577); 1 esatto alla fine |
| tasto: profili | bordo vicino, lontano, larghezza (`Near`, `Far`, `Width`); dal nostro tasto ad Apple in 67 ms (`BlendMillis`); angoli dal 31% al 12% del lato corto (`Corner`), al raggio del pannello fra 200 e 334 ms |
| tasto: la goccia | più tesa: l'ancora arriva a 300 dp invece di 110 (`DropReachDp`, `FluidPhysicsState.dropAnchorReachDp`), perché B1 (a) cresce del 22% del menu in un fotogramma e con la goccia di serie l'angolo lontano restava indietro di 60–70 ms; anticipo del lontano 11–30 ms, della larghezza 12–30 ms, del vicino 12–15 ms (`FarLead`, `WidthLead`, `NearLead`), tarato con la goccia che campiona a 33,4 ms (`FluidMenuDropOnTimeMillis`): il ritardo in più si sconta (`leadAge`); l'anticipo è in ms veri, la sagoma chiesta nel tempo della clip (`t + anticipo × passo`); superamento chiesto all'80% (`OvershootShare`, era la metà prima del passo di M6) |
| gruppo: raccolta | la capsula nella goccia sul tasto premuto in 67 ms della clip, ~42 veri (`FluidGroupGatherMillis`, `fluidGroupBirthDrop`), poi `fluidContextBirthSlab` col seme lì, al passo del gruppo |
| gruppo: contorno | `fluidGroupBirthWarp`: quello del contestuale con la coda sul tasto; mentre la capsula si raccoglie solo la lente |
| facce | via col tempo della nascita (`fluidMenuBirthFaceProgress`, 83 ms della clip, al passo della nascita): la faccia del tasto a ~29 ms della clip (~40 veri), le icone del gruppo a ~54 (~34 veri); al ritorno le icone del gruppo tornano nell'ultimo 36% del progresso (`fluidMenuGroupFaceReturn`), sopra il vetro |
| voci in entrata | il tasto nei primi 33 ms della clip (~46 veri), il gruppo da 67 a 117 ms della clip (~42–74 veri) (`fluidMenuBirthInk`) |
| messa a fuoco | lineare in 270 ms, il tasto e il gruppo (M6: il gruppo era in 334 ms con l'andamento del contestuale) |
| congedo | sempre sul contorno, con la goccia spenta: dal pannello fermo `fluidMenuReturnSlab` in 233 ms; a metà nascita dalla sagoma disegnata al congedo con la molla 900; inchiostro di B1 a (`fluidContextExitInkSpec`) |
| coppia lastra–contorno | la goccia disegna lastra **e** contorno del passo in cui ha integrato (`useSampledDropFrame`, S4) |

| cosa | valore |
|---|---|
| andata senza la nascita | molla `FluidMotion.dropOpen()`: smorzamento 0,72, rigidezza 500 |
| ritorno col campo da fermo | `fluidMenuReturnSlab`: bordo lontano, bolla sulla sorgente (nei menu dal tasto e dal gruppo la sorgente gonfiata, `wrapSource`), posa in 233 ms |
| ritorno senza campo | `FluidMotion.dropClose()`, smorzamento 0,72, rigidezza 158, ≈0,5 s |
| raccolta del gruppo | al 60% della larghezza (`MenuGroupGatherWidth`) |
| voci nella lente | alfa iniziale 0,28, sfocatura fino a 5 dp, messa a fuoco in 270 ms, curva di sfocatura d'uscita in 100 ms, ingrandimento dal tasto fino a 1,42×; inchiostro d'uscita di Apple con la nascita (pieno fino a 67 ms, via entro 167), in 90 ms senza |
| voci senza lente | fra 0,4 e 0,75 del viaggio (`LiquidContentOpenFrom/To`), all'uscita fra 0,94 e 0,62; scala `0,86 + 0,14·opacità` |
| la faccia del tasto | piena alla partenza, spenta entro 0,35 (`MenuFaceTo`) |
| il materiale | dal tasto al pannello con uno smoothstep fino al 60%: niente scalino di luminosità quando il viaggio si posa |
| oltrepasso Liquid | accento al bordo verticale lontano, larghezza limitata a 6 dp dai fianchi |
| scrim del layer | entra in 110 ms, esce in 280 ms (`MenuFadeOutMillis`) |
| movimento ridotto | `snapTo`: arriva senza viaggiare |

**Il ritaglio delle voci dura quanto la goccia.** `travelClipIn` fornisce il rettangolo interno usato per posare le voci.
Nel menu Liquid dal tasto o dal gruppo il campo dell’anello ritaglia l’inchiostro anche sui fianchi concavi. La molla
d'apertura supera l'1 verso 150 ms e ci resta fino a ≈355 ms mentre la goccia, che arriva dopo la molla, è ancora più stretta del
pannello: un ritaglio che si spegnesse all'1 lascerebbe testo, glifi e capi dei separatori sopra la pagina. Vale per tutti quelli che
ritagliano sulla goccia: il contestuale, il menu dal tasto, il menu che si trasforma, il pop-up ancorato.

### Il pannello (`FluidGlassMenuPanel`)

Uno per tutti, con le voci, i separatori e **una** goccia. Il pannello non è il vetro: il vetro è la superficie di Fluid-physics che
l'host fa viaggiare; qui c'è quello che sta sopra, in due fratelli, la goccia (che campiona la pagina con dentro il materiale del
pannello: vetro su vetro) e la colonna delle voci.

| misura | valore |
|---|---|
| altezza di una riga | `max(48 dp, lineHeight + 24 dp)`: segue il font; con il sottotitolo 60 dp; per ogni riga di testo in più (F8.71) una riga del suo tipo |
| tessere della fila | `Small` alta quanto una riga, `Medium` 68 dp |
| padding del pannello / banda di sezione | 6 dp / 8 dp |
| larghezza | 252 dp, o quanto serve alla voce più lunga (etichetta + icona 22 dp + spunta 22 dp + 12 dp fra i segni + 16 dp per lato) fino a **340 dp**, mai oltre lo schermo meno 16 dp per lato; oltre, il testo va a capo (F8.71: il sottotitolo fino a due righe, col testo grande tutti e due fino a tre) e poi i puntini |
| icona e spunta di una riga | `FluidIcon` da 22 dp, riga da 48 dp e testo da 17 sp |
| distanza dall'ancora / margine | 12 dp / 16 dp |
| raggio | `FluidRadius.Group` (22 dp) |
| separatori | linea da 0,5 dp al 12% di `onSurface`, rientrata di 16 dp; fra due sezioni una **banda** (5% sul chiaro, 8% sullo scuro) |
| materiale | `GlassDefaults.panelOptics(compact = true)` + `panelTint` |

I separatori sono **disegnati, non scatole**: una scatola da mezzo dp aggiungerebbe altezza che l'aritmetica delle celle non conta, e
il dito sceglierebbe la riga sopra quella che vede. Le **celle** (la geometria del hit-test) sono solo le voci: padding, banda e
separatori non sono mai sotto il dito; sono semiaperte (a un confine vince la riga sotto).

**La goccia della selezione** è la ricetta di `glassDrop` coi numeri del pomello dello slider: bianca a riposo, lente 10/14 dp sotto il
dito, capsula rientrata 4×2 dp dalla cella, crescita 4%. **Nasce sotto il dito**, segue la voce attraversata (fra una tessera e una
riga cambia misura scivolando), e al rilascio si posa bianca per un attimo (al più 140 ms) prima di andarsene: è la conferma della
scelta. La voce sotto la goccia si fa avanti del 5% dal bordo d'attacco e i due separatori accanto si spengono. Ha tutte le sue
trasformazioni nel proprio `layerBlock`, mai dentro il layer delle voci: un vetro scalato da un antenato rifrange quello che non c'è
più. Senza fondale (API sotto la 31) non c'è goccia: restano la scala della voce e i separatori che si spengono.

### La selezione col dito (`FluidMenuSelection` e il relè)

Interni, ma sono la regola dei menu: un proprietario del dito alla volta.

| chi ha il dito | come | cosa succede al rilascio |
|---|---|---|
| **HandOff**: il dito che ha aperto | l'ancora glielo passa (`FluidMenuHandOff.attach`); il pannello è comparso a dito giù e non ha mai visto quel down | sceglie **solo se «armato»**: il dito si è mosso oltre lo slop (`ViewConfiguration.touchSlop`) dal punto in cui il menu l'ha preso, e **resta armato** anche se torna dov'era |
| **Panel**: un dito sceso sul pannello | il pannello consuma il down nell'Initial | sceglie se si solleva su una voce abilitata |
| nessuno | | il menu resta com'è |

**Il dito fermo mentre il menu nasce** (S4f, NO 4). Le voci stanno col corpo che cresce e scivolano sotto un dito fermo: la voce
accesa resta quella che il dito ha acceso finché non si sposta lui oltre lo slop (`fluidMenuHoverHolds`), e al rilascio si sceglie
lei. Se sotto il dito non si vede nessuna voce (il menu è ancora piccolo), si sceglie la voce della posa che sta arrivando lì
(`fluidMenuReleaseCell`). A menu fermo non cambia niente. Fino a S4f la voce restava accesa e il rilascio cercava la cella con la mappa
nuova: il menu restava aperto (sul Tab S9 la riga in scuro, f0214–f0224) o sceglieva la voce accanto.

Un rilascio **fuori dalle voci, nel padding, su un separatore o su una voce spenta** lascia il menu aperto. Un rilascio veloce, lontano
dall'ultimo movimento, conta come mosso. Un puntatore che sparisce dall'evento senza un sollevamento è un annullo. Un secondo
proprietario non scavalca né annulla il primo. Se il dito si muove prima che il pannello abbia scritto la sua geometria, l'ultimo
`hover` resta in attesa e viene rigiocato quando la geometria arriva. Il dito che tiene su una voce madre non apre il sottomenu senza
staccare: si apre al rilascio o al tocco.

**Il relè** (`Modifier.fluidMenuPointerRelay`, in testa all'ancora) esiste perché Compose sceglie i nodi di un puntatore *al down*: un
pannello che compare a dito giù non vede mai quel dito, il percorso dell'ancora sì. Legge **ignorando il consumato**, consuma i cambi di
quel dito **già nel passaggio Initial** (o il tasto nascosto continuerebbe a seguire il dito sul menu e a suonare la sua grana) e consuma
anche il sollevamento che chiude l'hand-off, o `clickable` lo leggerebbe come un click sull'ancora.

### L'aptica

Un momento, un colpo: `Open` all'apertura (**uno solo, e solo se il menu si apre**: lo suona il gesto che apre, mai il layer), `Tick`
per ogni voce **abilitata** attraversata, `Tap` alla scelta (anche quella che apre un sottomenu o lascia il menu aperto), `Reject`
al tocco o al rilascio su una voce spenta col motivo (R39, E-144), **niente al congedo**. Sui tasti resta il `PressDown` al contatto: è del tasto, non del menu.

### Accessibilità

Ogni voce è un `clickable(role = Button)` per TalkBack e tastiera (dal dito il click non scatta mai: il pannello consuma il down prima,
e la scelta la fa la selezione, una volta sola); la voce `selected` dice «selezionato», la voce spenta lo dice (e col
`disabledReason` dice anche perché, R39), una tessera della fila dice la sua etichetta. L'ancora di fuoco da 1 dp in cima al menu
(da lì la tastiera entra nelle voci) è nascosta a TalkBack (`hideFromAccessibility`, R39, A11-E27): prima era un nodo
focalizzabile senza nome, muto, il primo del menu. Il fuoco della tastiera non cambia. Il pannello è un `isTraversalGroup` con `paneTitle` = il tuo, o `LocalFluidLabels.current.actions` («Azioni»).
Il **back** dentro un sottomenu torna al menu di prima, al primo livello congeda (col gesto predittivo). Durante il gesto **il vetro
segue il dito** verso la sua sorgente (`FluidMenuJourney.backPull`, `fluidMenuBackPullSlab`): la sagoma del primo tratto del congedo,
proporzionale al gesto addolcito, col bordo lontano che cede di `FluidMenuBackPullFarEdge` (0,13) dell'altezza ma almeno di
`FluidMenuBackPullMinFarDp` (24 dp) e al più di `FluidMenuBackPullMaxFar` (0,3), il bordo vicino fermo sulla sorgente e i fianchi
che stringono verso di lei; al rilascio il congedo parte dalla sagoma tirata (`backHome`), a gesto annullato il vetro torna al
pannello con la molla del menu. Fino a S4f si muoveva solo lo scrim (sul Tab S9 «Altro» fermo da f0084 a f0156). Fino a S4g-ter
il tiro era il ritorno stesso fino a 0,32 del cammino, che parte col quadrato del tempo e cede in proporzione all'altezza: al
gesto del Tab S9 (~0,4) il bordo lontano saliva del 5–6%, e sui pannelli corti del tondo e della foto di 10–16 px, a vista fermi. Con il movimento ridotto viaggio
e goccia sono `snapTo` e la riga tenuta premuta non si gonfia.

**Un menu che si chiude si riapre** con un tocco sulla sua sorgente: il viaggio riparte da dove si trova (`retarget`), come vuole
il principio delle interfacce fluide di Apple, interrompibili e reindirizzabili (WWDC18 «Designing Fluid Interfaces»). Per questo in
chiusura il pannello non prende il dito (`FluidGlassMenuPanel(interactive = entry.visible)`): il raccoglitore del dito e i clic delle
voci si tolgono, e il tocco passa alla pagina e al tasto. Fino a S4h «Altro», che si posa sul suo tasto (`OverAnchor`), lo copriva
fino alla fine dell'uscita: un tocco a 123–140 ms dal congedo non lo riapriva. Il menu del gruppo della barra resta escluso finché
la capsula non è consegnata (`FluidToolbarMenu.open` rifiuta un'ancora ancora nascosta).

**La riapertura riprende la nascita intera** (S4k): sagoma, goccia, lente e ritaglio dallo stesso istante dell'orologio. Un menu
nato come Apple che si riapre spegne il ritorno sul contorno (`retarget`), e la goccia riparte dalla sagoma di quell'istante come
in una nascita. E durante la nascita il ritaglio delle voci resta finché il vetro disegnato non contiene il pannello
(`FluidMenuJourney.clipProgress`, `fluidMenuBirthClipProgress`), anche senza la goccia: `travelClipIn` lo toglie dal progresso 1,
ma la nascita ci arriva a ~108 ms con il bordo vicino di «Altro» ancora 24 px dentro il pannello. Fino a S4i, riaperto dopo un
congedo da fermo, «Altro» restava senza goccia, e da ~225 ms dal tocco le voci si disegnavano a riposo e ingrandite dalla lente
fuori dal vetro (voto S4j: «Condividi» sopra il bordo, la condivisione e la stella a destra, chiaro f0505–f0512, scuro
f0561–f0571). Lo stesso ritaglio vale nel pannello, nella lente (`FluidMenuLens.contentMap`), in `FluidMorphMenu` e nelle tracce.

### Costi

A riposo niente da disegnare: l'host del tasto che si trasforma è un nodo vuoto che tiene le misure, quello dei modali tiene i
menu già aperti parcheggiati e senza vetro (sotto), l'ancora del contestuale non registra nulla senza un dito. In viaggio: una superficie di Fluid-physics (contorno di 48 punti integrati a
1/240 s) più la goccia; col campo, sul solo layer delle voci, una sfocatura e la lente (una lettura della texture),
finché il menu non è a fuoco. Lo scrim è la superficie più grande del sistema: la sua forza è un alpha sul pannello finito, mai
l'`intensity` del materiale (vedi [menu-modali.md](menu-modali.md)).

### Il menu tenuto pronto (F7.30)

Fino a F7.29 il contenuto di un menu dell'host (`FluidMenuLayer`) nasceva nel fotogramma dell'apertura e moriva a uscita
finita: a ogni apertura, anche a caldo, quel fotogramma componeva da capo struttura, voci, testo e vetro (al PC 467 funzioni,
21 nodi e 25 layer per il menu del gruppo in basso; sul Tab S9 27–34 ms del filo principale, F7.27). Ora:

- **dopo la prima apertura il contenuto resta composto, parcheggiato** (`FluidMenuParking`): misurato ma non posato, quindi
  niente disegno e niente tocchi, fuori dall'albero di TalkBack (`clearAndSetSemantics`) e dal giro del fuoco (il gruppo
  annulla l'ingresso; il fuoco che il menu aveva si lascia quando si parcheggia, come quando usciva dalla composizione);
- **parcheggiato non ha vetro né layer**: la finestra (`fluidPhysicsSurfaceInked`), il velo, la goccia, la card del
  contestuale, i due materiali (del velo e del pannello) e lo strato della lente delle voci non si compongono, e
  **rinascono freschi a ogni apertura**, col lato e l'inchiostro del tasto di adesso (la sonda, lo stato adattivo,
  l'adozione G1 e la goccia liquida nascono con l'apertura come prima). Restano la struttura, le celle, il testo misurato
  (il `TextMeasurer` delle larghezze resta, con la sua cache) e il pannello;
- **gli indietro** del menu (`PredictiveBackHandler`, `BackHandler` del sottomenu) si registrano di nuovo a ogni ritorno dal
  parcheggio, perché il distributore chiama per primo l'ultimo registrato;
- il **contenuto vivo** di `FluidMenuActions` si legge senza seguirlo mentre il menu è parcheggiato: un menu chiuso non si
  ricompone quando cambiano le sue voci;
- **un menu `Expand` mai aperto si prepara alla prima pressione della sua ancora**: il relè del dito
  (`FluidMenuHandOff.onPress`) accende `FluidGlassModalEntry.menuReady`, e l'host compone il corpo parcheggiato, senza voci
  (le dà l'apertura) e senza vetro. Il contestuale no: una riga si preme anche per scorrere; si tiene pronto dalla prima
  apertura;
- il punto unico: `FluidMenuReadiness.enabled` (acceso), letto da ogni layer quando nasce. Spento, il menu nasce e muore con
  ogni apertura come fino a F7.29 (le prove al bit di F7.30 confrontano le due strade).

Il costo: i nodi del corpo (una ventina per un menu di quattro voci) restano vivi finché vive l'ancora; nessun nodo di vetro,
nessun layer esplicito, nessuna cattura, nessun byte del vetro a riposo (le righe di posa dei bilanci e i tetti di
`GlassNodeCountTest` non cambiano). Nella nascita a caldo non nascono più i nodi del corpo (al PC 1 invece di 21) né le
bitmap delle icone (0 invece di 4); il resto (il vetro, la barra che cede il gruppo) nasce come prima. Prove: `F7p30MenuBirthTest`
(quanto si compone e nasce nel fotogramma della nascita) e `F7p30MenuPosesTest` (le finestre al bit con le due strade).

## Token, costanti, Defaults

Quasi tutto è interno: **non c'è un `object …Defaults`** per i menu. Le costanti che un'app può leggere sono i token di `FluidMotion`
(chi le legge si lega a numeri che cambiano).

| token | valore |
|---|---|
| `FluidMotion.DropOpenStiffness` / `DropCloseStiffness` / `DropJourneyDamping` | 500 / 158 / 0,72 |
| `FluidMotion.LiquidContentOpenFrom/To`, `LiquidContentCloseFrom/To` | 0,4–0,75 / 0,94–0,62 |
| `FluidMotion.LiquidContentMinScale` | 0,86 |
| `FluidMotion.DropInflationGain`, `DropPeakOvershoot` | 0,55, 0,0384 |
| `FluidMotion.MenuFaceTo`, `MenuFadeOutMillis` | 0,35, 280 ms |
| `FluidMotion.DropPoints`, `DropStiffnessNear/Far`, `DropDamping`, `DropEdgeTensionDefault` | 48, 1500 / 320, 0,72, 0,2 (la goccia della sagoma: di Fluid-physics) |
| `FluidMotion.LiftedSwellX` / `LiftedSwellY` | 0,25 / 0,6 (il gonfiore della card sollevata all'oltrepasso) |
| `FluidMotion.MenuOpenDamping`, `MenuOpenStiffness`, `menuOpen()`, `menuClose()` | 0,62, risposta 0,36 s: **non** la molla dei menu (sono i token di serie di `FluidPhysicsJourney`) |
| `FluidMotion.MenuContentOpenFrom/To`, `MenuContentCloseFrom/To` | `@Deprecated`: usa i `LiquidContent…` |

I numeri del viaggio in tre tempi (raccolta, risalita, espansione, lente, punto di luce, ritorno rapido) sono interni a `FluidMotion`
(«I menu Liquid»): si tarano guardando le tavole contro Apple, non dalle app.

### La nascita del contestuale (`FluidContextBirth`, in `FluidContextMenu.kt`)

| cosa | valore |
|---|---|
| modello | WWDC25 219 a 7:15 (f13046 → f13072), il menu sulla foto: contorni letti a mano sul 4K, ±0,4% dell'altezza |
| orologio | un `Animatable` in millisecondi veri, lineare, 0 → 700 ms il contestuale (`FluidMotion.ContextMenuBirthMillis`, M6; era 867,5, la fine della clip `FluidContextBirthProfile.EndMillis`), 0 → 550 ms un menu da un tasto come «Altro» della barra (`FluidContextBirth.pace`, `FluidContextLift.fromButton`); il progresso del viaggio corre nello stesso fotogramma sul bordo lontano di Apple (`fluidContextBirthProgress`), 1 esatto alla fine |
| profili | bordo vicino, bordo lontano, larghezza in frazioni del pannello (`Near`, `Far`, `Width`), cubica monotona fra i punti (`FluidMeasuredCurve`) |
| dal seme ad Apple | nei primi 100 ms (`BlendMillis`); la goccia si vede tutta a 50 ms (`fluidContextBirthPresence`) |
| anticipo per la goccia | il bordo lontano chiede Apple 18–51 ms dopo, la larghezza 10–41 ms, il vicino 4–12 ms (`FarLead`, `WidthLead`, `NearLead`); oltrepasso chiesto all'85% (`OvershootShare`): il resto lo aggiunge la goccia |
| angoli | della goccia (al più il 78% di mezzo lato, `RoundnessInTravel`) fino a 200 ms, al raggio del pannello a 367 ms i lontani e a 434 ms i vicini |
| contorno | `FluidDropWarp` da `fluidContextBirthWarp`: punta 0,35 a 67 ms, vita 0,15 a 100 ms, coda 0,50–0,55 a 133–167 ms (su 3/4–2/3 dell'asse) che si accorcia fino a 300 ms, pancia fino a 0,06 a 267 ms; niente da 400 ms (`TailTaper`, `TailReach`, `HeadTaper`, `Waist`, `Belly`, `WarpEndMillis`) |
| proporzioni | fino a 133 ms quelle della goccia di Apple (larghezza / altezza 1,10 a 67 ms, 0,64 a 100 ms, 0,68 a 133 ms, `Aspect`), poi verso la frazione del pannello fino a 300 ms (`AspectFrom`, `AspectTo`) |
| lente della goccia | soglia della lente in moto 1 a 33–100 ms, ingrandimento fino a 0,25 a 67 ms, limpidezza fino a 0,7 (velo diradato quanto la limpidezza; la pellicola resta, perché nel contestuale porta anche il nero dello sfondo); al profilo (0,035 e 0,25 in viaggio) a ~200 ms (`Lens`, `Magnify`, `Clarity`, `physicsDropLensRecipe`) |
| voci in entrata | da 67 a 117 ms (`fluidContextBirthInk`) |
| voci | messa a fuoco in 270 ms (`FluidContextFocusMillis`), lineare come tutti i menu (M6: era 334 ms con l'andamento 1 − √(1 − f)); anche i popover dalla sorgente e la loro dissolvenza leggono questi token |
| card sollevata | la sua molla, `dropOpen` all'andata e le molle del viaggio al ritorno (le stesse di prima) |
| congedo | `FluidMenuJourney.run` senza la sua lente, **sempre sul contorno** con la goccia spenta (`retarget(0f, onContour = true)`): in 233 ms da fermo, con la molla 900 a metà nascita. Fino a S4c a metà nascita il ritorno era liquido, e la goccia oscillava mentre si stringeva: la sagoma ricresceva di un decimo del pannello (sul Tab S9 la goccia piccola e poi il pannello all'80% con le voci sfocate). Parte dalla sagoma **disegnata** al congedo, letta dall'host prima di cambiare verso (`FluidContextBirth.noteDrawnAtDismiss`), già al primo fotogramma in chiusura (`FluidContextBirth.freeze`; fino a S4b un fotogramma dopo, dal pannello pieno; fino a S4c dalla sagoma calcolata della nascita, più grande della goccia che la seguiva); fuoco in 100 ms come i menu, inchiostro di B1 a (pieno fino a 67 ms, via entro 167 ms, `fluidContextExitInkSpec`); dalla F8.128 il vetro si spegne con l'inchiostro (`closingGlass` in `FluidMenuLayer`) |

## Cosa è verificato

Puri, in `engine-ui` (JVM):

- `TempiDeiMenuTest` (M6, orologio finto a 120 Hz): la nascita vera del tasto e del gruppo ferma a 550 ms, quella del contestuale a
  700, le voci a fuoco insieme a 270 ms in tutti e tre, il popover al passo del gruppo (296 ms, la meta' insieme al gruppo).
  `TempiDeiMenuTracceTest` stampa la tavola dei tempi dal vetro disegnato (meta', 90%, pieno, picco, fermo) contro Apple allo stesso
  passo, con la goccia di serie e piu' tesa. In `sample`, `TempiDeiMenuLayerTest` (Robolectric): gli stessi tempi nel layer vero dei
  menu, con «Altro» della barra (il trabocco) al passo del tasto.
- `FluidMenuSelectionTest`: il dito che decide, lo slop, l'armo che resta, la voce spenta, il rilascio che lascia aperto, l'hover che
  arriva prima della geometria, un proprietario alla volta.
- R39: `R39P81AnchorSwellTest` (il gonfiore col tetto in dp, i tre `FluidContextAnchorPress`, la firma di prima dell'ancora),
  `R39E144ContextActionSignatureTest` (le firme JVM della R38 di `FluidContextAction`) e `R39E144ContextActionSourceTest` (le
  chiamate di prima e quelle col motivo, `copy`, `componentN`, `equals`). In `sample` (Robolectric): `R39P81ContextMenuAnchorTest`
  (tocco breve e scorrimento senza gonfiore, la pressione lunga che gonfia dopo l'attesa, il tetto su un elemento alto, il moto
  ridotto), `R39P81ContextMenuAnchorPressTest` (`Immediate`, `GlowOnly`, `Delayed` coi pixel del bagliore), `R39NE3MenuPreviewTest`
  (un contenuto che sporge di 1 dp e 4 dp resta nella card sollevata, dal dito e da `open()`), `R39A11E27MenuAnchorTest` (l'ancora
  di fuoco nascosta a TalkBack, col fuoco) e `R39E144MenuReasonTest` (tocco, rilascio, TalkBack, il fumetto che se ne va, il
  pannello che scorre).
- `FluidMenuGeometryTest`: il hit-test (padding e separatore non sono celle, i confini vanno alla riga sotto), il centro della goccia.
- `FluidMenuRelayTest`: il consumo già nell'Initial, il click lungo che scatta durante un evento, il sollevamento consumato, il puntatore
  che sparisce = annullo.
- `FluidMenuPanelTest`, `FluidMenuPanelWidthTest`: la riga che segue il font, le sezioni, il pannello sopra/sotto/sull'ancora/accanto,
  il seme, la larghezza (252 → 340, mai oltre lo schermo) con l'icona da 22 dp.
- `FluidMenuJourneyTest` (orologio finto): l'apertura oltrepassa e si posa, la partenza dal tasto premuto, il gonfiore, l'inversione a
  100 ms, riaprire mentre si chiude; i tre tempi (raccolta, risalita verso il centro, espansione), la messa a fuoco delle voci. Con
  la nascita di Apple: il tasto sull'orologio di B1 (a) al passo del tasto (quasi pieno a ~144 ms, il superamento, 1 esatto alla
  fine, a 550 ms) e il congedo con
  l'inchiostro di Apple; il gruppo dalla capsula alla goccia sul tasto, le icone via entro 55 ms, l'uovo con la coda sul tasto; il
  congedo a metà nascita dalla sagoma che c'era; il movimento ridotto; senza la nascita il viaggio di prima.
- `FluidMenuBirthTest`: le funzioni pure della nascita dal tasto e dal gruppo: esatta sul tasto e sul pannello, la sagoma di Apple
  senza anticipo entro lo 0,2%, il lato sul margine fermo, gli angoli della goccia, il progresso e la sua inversa, le voci in
  entrata, la capsula che si raccoglie (63% a 33 ms), la coda sul tasto, l'uovo che si spegne al congedo, le facce; il dito
  riportato attraverso la mappa delle voci sceglie la riga che si vede, non quella che a riposo sta sotto il punto.
- `FluidMenuMotionTest`: le finestre di opacità e il loro verso, la mappa del contenuto, il gonfiore, i token.
- `FluidMenuStructureTest`: un menu di sempre ha le stesse celle al bit; `Priority` capovolge solo verso l'alto, e `Automatic` lo fa per i menu dei tasti; la
  fila `Small`/`Medium`; la goccia che cambia misura fra tessera e riga; la riga col sottotitolo; il sottomenu e il suo pannello dallo
  stesso bordo; le curve del cambio di livello; `FluidMenuActions` come lista e il contenuto vivo.
- `GlassCompatSignaturesTest`: la `FluidContextAction` a sette argomenti per posizione e per nome, le forme nuove con la lambda in coda,
  `copy`, `component7`/`component10`, `equals`.
- `FluidContextLiftTest`: al click lungo la card è la riga gonfiata, alla fine del ritorno è la riga a riposo, l'oltrepasso,
  l'anteprima centrata e dentro i margini, il tetto della sua taglia, i raggi di ogni forma (destra-sinistra compreso), lo scambio (e
  il vetro che dietro un'anteprima personalizzata non traspare: sotto l'11% nello scambio, sotto il 5% con la tessera davanti), i
  tre livelli dello sfondo (più scuri dei menu, in ordine, sotto il tetto della sfocatura), la manopola `ctxscrim`.
- `DropPlanTest`: con la molla vera del menu, nei fotogrammi oltre l'1 a goccia non posata il ritaglio c'è e sta dentro la goccia.
- `F8p39ContextMenuMailTest` (galleria, F8.39): lo scorrimento che spegne luce e gonfiore col dito ancora giù, dentro
  `fluidGroupedItems` e dentro `FluidListGroup`; «Archivia» che toglie la riga mentre il menu si chiude (la riga sotto sale con la
  molla della lista, il menu finisce la sua uscita, nessuna voce resta nell'host), col vetro liquido e con quello di prima. Rosse
  sulla base `155c65b`.
- `F8p109GroupedExitTest` (galleria, F8.109, M-115): una riga col segno rosso tolta da `fluidGroupedItems`, fotogramma per
  fotogramma, contando i pixel rossi dentro la riga che sale: senza menu, con «Archivia» nel momento della scelta e con la
  card ancora a casa a menu chiuso. Devono essere zero; sulla base, nel terzo caso, fino a 361 pixel per 8 fotogrammi.
- `F8p128MenuOrphanGlassTest` (galleria, F8.128, M-123): «Archivia» dal contestuale col vetro liquido, la sonda del layer
  del menu fotogramma per fotogramma (`window` il vetro, `inkAlpha` le voci). Con la riga tolta 144 ms dopo la scelta (i
  tempi di Mail sul telefono) e con la riga che resta, nessun fotogramma ha il vetro acceso (> 0,02) dopo quello in cui le
  voci se ne sono andate; con la riga che resta il vetro c'è finché le voci sono ferme. Sulla base le voci erano via a
  192 ms dalla scelta e il vetro restava acceso fino a 256 ms (0,53 a 208 ms); con F8.128 è spento a 208 ms.
- Le correzioni dopo S4f: `AltroNascitaPassoLungoTest` (la nascita vera di «Altro» sui fotogrammi del Tab S9, col passo lungo
  iniziale: prima e dopo l'orologio costante), `GruppoRitornoIconeTest` (le icone del gruppo al ritorno da fermo e nell'annullo:
  mai fuori dal vetro), `IndietroPredittivoMenuTest` (il vetro che segue il gesto, il congedo dalla sagoma tirata, il gesto
  annullato, il contestuale), `FluidMenuS4fRulesTest` (la voce accesa che tiene, la cella del rilascio, il tiro della lente).
- Le correzioni dopo S4g: `AltroGocciaInRitardoTest` (la nascita di «Altro» con la goccia che parte tardi, come sul Tab S9:
  fino al primo campione l'anticipo del banco, poi nessun salto oltre quello di Apple, il picco vicino al suo), `AnnulloAltroGlifoTest` (il glifo del tasto nel congedo anticipato: torna
  una volta sola e c'è sulla goccia consegnata), `GruppoRitornoIconeTest` (mai la pillola vuota più stretta delle icone),
  `FluidMenuEarlyPickS4fTest` (la scelta durante la crescita sul tondo e sulla foto, l'Indietro col dito che torna verso il bordo) e,
  al banco, `test_menu_lens_clip_input.py` (lo strato delle voci intero contro quello limitato al ritaglio, come lo dava Skia sul
  dispositivo).
- Le correzioni dopo S4g-bis: `VociDentroLaFinestraTest` (la nascita vera di «Altro» vicino al bordo destro del Tab S9: lo strato
  delle voci esce dalla finestra, spostato ci sta e copre ancora il vetro; in RTL esce meno), `GruppoRitornoIconeTest` (icone e voci
  mai insieme, da fermo e nell'annullo), `NascitaDopoLoStalloTest` (dopo un fotogramma da 93 ms la nascita riprende con la stessa
  curva) e, al banco, `test_menu_lens_window_input.py` (lo strato limitato alla finestra perde il ramo destro dell'icona; spostato e
  riportato dallo shader è come quello intero).
- Le correzioni S4g-ter: `VociDentroLaFinestraTest` (il limite della lente tiene tutte le voci e resta della misura del pannello
  nello spazio dello strato, in «Altro» e nel gruppo), `LenteVociLimiteTest` (PixelCopy: col limite gli stessi pixel che col limite
  allargato, a ogni scala da 0,04 a 1,35, e che senza limite da 0,72; il pannello delle voci vero, a metà nascita, disegna la
  lente nel limite, della misura del nodo).
- Le correzioni S4g-quater: `GruppoRitornoIconeTest` (con la barra un fotogramma indietro, come sul Tab S9, icone e voci mai
  insieme e la capsula vuota al più un fotogramma; nell'annullo le voci sfumano prima delle icone; l'opacità delle facce e quella
  delle voci non sono mai sopra zero alla stessa fase), `IndietroPredittivoMenuTest`
  (con le sorgenti e i pannelli misurati sul Tab S9, al gesto del tablet il tondo e la foto cedono come la riga, e seguono il dito
  da subito), `FluidMenuEarlyPickS4fTest` (l'Indietro vero dal dispatcher sul tondo e sulla foto: il vetro si accorcia col gesto).
- Le correzioni S4i: `GruppoRitornoIconeTest` (i fotogrammi veri del congedo da fermo sul Tab S9 rigiocati: con la regola di prima
  la capsula quasi vuota per più fotogrammi, con quella di adesso mai, e mai voci e icone insieme; nei ritorni del banco mai la
  capsula quasi vuota), `FluidMenuEarlyPickS4fTest` (un tocco su «Altro» mentre si chiude lo riapre).
- La correzione S4k: `RiaperturaVociNelVetroTest` («Altro» del Tab S9 riaperto a 110, 150 e 220 ms dal congedo da fermo, col
  viaggio vero e la goccia del banco: a ogni fotogramma le voci sono ritagliate sul vetro, o la loro sagoma vista dalla lente sta
  tutta nel vetro; con la regola di S4i escono, come nel voto S4j), `FluidMenuEarlyPickS4fTest` (lo stesso nel livello vero, dai
  fotogrammi della sonda).
- `FluidContextBirthTest` (anche su un orologio finto a 120 Hz): la nascita parte esatta sul seme e finisce esatta sul pannello; da
  100 ms la sagoma di Apple e' quella letta fotogramma per fotogramma (bordo vicino, lontano, larghezza entro lo 0,2%); il distacco
  dalla card (15% a ~234 ms) e il ritorno; un solo superamento per asse; il seme sul bordo che cresce dall'altra parte; il pannello
  sopra la card, specchiato; gli angoli; l'orologio (a meta' fra 134 e 167 ms, al 90% fra 234 e 300) e la ripresa a meta'; la
  sfocatura delle voci; il layer che apre con l'orologio suo e la card con la sua molla, e chiude col ritorno dei menu e l'inchiostro
  di B1 (a); un back a meta' che parte dalla sagoma che c'era; il contorno (goccia, fagiolo, uovo con la coda verso la card, botte,
  nessuna deformazione da 400 ms; un pannello sopra tiene la coda verso la card), la lente della goccia che torna al profilo entro
  234 ms senza scatti, e la deformazione che stringe soltanto verso l'asse e non esce mai dal rettangolo a riposo.

Nel `sample` (Robolectric, aptica registrata):

- `FluidMenuHandOffTest`: tieni-trascina-rilascia dà `Open` `Tick` `Tap` e nessuna grana; rilascio fermo, fuori dalle voci o su una voce
  spenta lascia aperto; una riga in `LazyColumn` resta ferma; `fluidContextMenu`; il back a metà apertura chiude in silenzio; l'azione
  della barra.
- `FluidMorphMenuBackOrderTest`: il back chiude prima il menu, poi la sottopagina di un `FluidPageHost` annidato, poi la pagina.
- `FluidMenuStructureBehaviourTest`: il sottomenu che si apre senza chiudere, il figlio che sceglie e chiude, l'intestazione e il back
  che tornano indietro, `keepsMenuOpen` con la spunta che si aggiorna, `Priority` su un tasto in basso, la fila `Small`.
- `FluidTransitionSourceTest`: la capsula del gruppo come sorgente, il gruppo che si consuma e ritorna, la scelta di una voce.
- `FluidMenuBirthPickTest`: il dito che tiene premuto e rilascia a metà nascita (~200 e ~300 ms) sopra una voce visibile sceglie
  quella voce, nel menu del gruppo e nel contestuale.
- `FluidMenuEarlyPickS4fTest` (S4f): il dito che arriva su «Condividi» durante la nascita e resta fermo la sceglie al rilascio, nel
  gruppo e nel contestuale, arrivando sulla voce che si vede, sul suo posto a riposo o con eventi ripetuti nello stesso punto; il
  velo e la nascita di «Altro» partono nello stesso fotogramma; l'Indietro predittivo vero (dal dispatcher dell'attività) tira il
  vetro col dito, chiude dalla sagoma tirata e, annullato, torna al pannello.
- `FluidContextMenuS4cTest`: i tre menu della pagina «Menù liquidi» montati come nella galleria (chrome, schermata, host che
  rifrange il fondale eletto). In RTL le voci di «Altro», del gruppo e del contestuale stanno dentro la sagoma che il menu
  disegna e sullo schermo, e il dito le sceglie. Dopo «Condividi», a menu fermo e durante la nascita (da 304 a 864 ms), il
  ritorno parte dalla sagoma che si vedeva, non ricresce e non cambia fondale. La sagoma la legge
  `FluidMenuLayerProbe`, una sonda solo per i test: fuori dai test è nulla e non compone niente.
- `FluidApiAdditionsTest`: `selected` per TalkBack, `opensOnTap` apre, una voce lunga si legge intera, il tasto prende lo stato dal
  fornitore. `FluidButtonDragTest`: il tocco sul tasto che si trasforma fa i tre colpi di un tasto e non apre.

Sul banco del movimento (`tools/glassbench/traces/`, scritte dal codice dei test `F5a*`):

- `f5a-5/`: le prove di chiusura della fase, accoppiate ad Apple sul `t0` di R4 (`F5a5MenuTraceTest`): `menu-apertura`,
  `menu-apertura-gruppo`, `menu-chiusura`, `menu-chiusura-gruppo`, `menu-interrotto` (il congedo a 133 ms), `contestuale-apre`.
- `f5a-2/scelta-*`: le scelte di Alessio sul viaggio (tasto, gruppo, chiusura, interruzione, punto di luce).
- `f5a-3/`: il sottomenu che si apre e torna, `Priority` e `Fixed` verso l'alto.
- `f5a-4/`: il contestuale coi tre livelli dello sfondo, chiaro e scuro, apertura e ritorno, con l'inchiostro misurato dentro il vetro
  (il viaggio senza campo: non cambia con la nascita nuova).
- `contestuale/` (`ContestualeTraceTest`): la nascita nuova dalla riga, chiaro e scuro (`apre-riga`, `apre-riga-scuro`, accoppiate al
  menu sulla foto di Apple, f13046), e il congedo con un tocco fuori (`chiude-tocco`, `chiude-tocco-scuro`, accoppiate al ritorno del
  menu dal tasto, f9187). Il test confronta la sagoma vera (l'anello della goccia) coi contorni di Apple fotogramma per fotogramma
  (entro il 5% sui bordi, il 4% sul bordo vicino), misura le voci dentro il vetro con la mappa della lente che si disegna, e tiene il
  costo: al più tre superfici, tre catture e una sola a tutto schermo per fotogramma. Le `f5a-corr/contestuale-*` seguono la stessa
  nascita.
- `tasto/` (`TastoTraceTest`): la nascita del menu dal tasto (`apre-tasto`, contro B1 a, f9148) e dal gruppo (`apre-gruppo`, e
  `apre-graffetta` col tasto a sinistra come la graffetta, contro B1 b, f13046), il congedo da fermo (`chiude-tasto`, `chiude-gruppo`,
  contro f9187) e a metà nascita (`interrotto-gruppo`), in chiaro e in scuro. Il test stampa la sagoma vera contro i contorni di
  Apple fotogramma per fotogramma (il tasto entro il 6% sui bordi, il 5% sul vicino) e tiene il costo: un solo elemento per
  fotogramma. Le `f5a-corr/menu-*` seguono la stessa nascita (il congedo a menu fermo ora a 900 ms).

**Non è provato** al PC: il vetro e la goccia sul vetro dentro i test Robolectric (gli host dei test non hanno fondale), il cambio di
proprietario fra tasto e finestra, il menu dal vero a 120 Hz, il costo della lente sul layer delle voci: sono del tablet.

## Dove guardare

| file (`engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/…`) | cosa c'è dentro |
|---|---|
| `fluid/FluidMenu.kt` | `FluidMenuOpensOn`; la selezione (`FluidMenuSelection`, `FluidMenuHandOff`, il relè); la struttura: `FluidMenuOrder`, `FluidMenuElementSize`, `FluidMenuActions`, le celle (`fluidMenuEntries`, `fluidMenuSubmenuEntries`, `FluidMenuStructure`), il pannello del sottomenu, le curve del cambio di livello |
| `fluid/FluidMenuJourney.kt` | il viaggio (`FluidMenuJourney`, `FluidMenuAnchor`), i tre tempi (`fluidMenuButtonTravel`, `fluidMenuJourneySeed`), le voci nella lente (`fluidMenuLensMap`, `fluidMenuLensAlpha`, `fluidMenuLensBlurDp`), il punto di luce (`LocalFluidMenuPointOfLight`), le finestre di opacità, il posto del pannello |
| `fluid/FluidMenuLayer.kt` | il layer dell'host per i menu dal tasto e contestuale (`FluidMenuLayer`), i livelli del sottomenu (`FluidMenuLevels`), e l'avviso |
| `fluid/FluidGlassMenuPanel.kt` | il pannello, le voci (righe, tessere della fila, intestazione del sottomenu), i separatori, la goccia, l'area dei gesti |
| `glass/field/GlassContentLensShader.kt` | la lente delle voci |
| `fluid/FluidGlassModalPortal.kt` | `FluidContextAction`, `FluidGlassModalPresentation` |
| `fluid/FluidContextMenu.kt` | `FluidContextMenuController`, `rememberFluidContextMenu`, `fluidContextMenuAnchor` e `FluidContextAnchorPress` (R39), `fluidContextMenu`; il sollevamento e la sua geometria, il gonfiore col tetto (`fluidContextAnchorScale`), la sporgenza della card (`FluidLiftedPreviewOverflow`) |
| `fluid/FluidDisabledReason.kt` | interno (R39, E-144): il fumetto che dice perché un comando è spento (`FluidDisabledReasonState`, `FluidDisabledReasonBubble`, `fluidDisabledReason`, `fluidDisabledReasonTap`), per le voci del menu e i tasti della barra |
| `fluid/FluidLiftedPreview.kt` | la card sollevata e l'anteprima personalizzata |
| `fluid/FluidGlassModalScrim.kt` | lo scrim e i livelli dello sfondo del contestuale |
| `fluid/FluidScreen.kt` | `FluidBarAction(actions, opensOn)` |
| `fluid/toolbar/FluidToolbar.kt` | `action(menu = …)` e il gruppo che diventa il menu |
| `fluid/FluidGlassMenuButton.kt` | il tasto deprecato |
| `fluidphysics/FluidMorphMenu.kt` | `FluidMorphMenuState`, `FluidMorphMenuButton`, `FluidMorphMenuHost`, `LocalFluidMorphMenuState` |
| `fluid/FluidMotion.kt` | i token (sezioni «Menus (3.0)», «La goccia», «I menu Liquid») |

**Galleria**: `sample/…/catalog/MenusDemo.kt`, pagina «Menù liquidi» (Chrome › Catalogo della 3.0), in quattro capitoli: il menu dal
tasto e dal gruppo (il tasto che si trasforma col punto di luce, le azioni della barra, il gruppo di una barra dichiarata sulla foto);
la struttura (la riga «Cartella Progetti», il palco «Priority e Fixed»); il contestuale (le righe, la tessera con la foto e la sua
anteprima, il tondo, la card); nelle build di debug la riga dello sfondo del contestuale. In fondo l'avviso.
