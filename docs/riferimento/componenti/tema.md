<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/tema.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Tema, forma, tipo

Questa famiglia e' il **punto da cui parte ogni colore, ogni angolo e ogni carattere** dell'app. Contiene `FluidTheme` (il
composable che si mette alla radice), la derivazione dell'intera palette da **un solo colore** (`AccentPreset`), i token di forma
(`FluidRadius`, `ContinuousCornerShape`, `FluidCapsuleShape`), la tipografia Inter (`fluidTypography`, `FluidTextStyles`), il
`FluidMotionScheme` che passa le molle dell'engine ai componenti Material, e `FluidComponents.kt`: le superfici e i pezzi di
contenuto «di base» (`FluidCard`, `FluidListGroup`, `FluidListRow`, `FluidToneTile`, `FluidInlineMessage`, gli indicatori di
sincronizzazione…) che vivono nel pacchetto `ui.theme` per ragioni storiche.

**Modello mentale.** `EngineSettings` (piccolo, lo possiede l'app) + un `brand` (due colori, chiaro e scuro) entrano in
`FluidTheme`; ne esce un `MaterialTheme` completo (colori, molle, forme, tipografia) piu' qualche `CompositionLocal` che il vetro e
le aptiche leggono. Tutto cio' che l'engine disegna, e tutto cio' che Material disegna sotto quel tema, si tinge da li'. **Niente
legge `isSystemInDarkTheme()` per conto proprio**: il tema sa da che parte sta e lo dice a tutti (vedi la regola trasversale).

Con le altre famiglie: il vetro ([vetro.md](vetro.md)) e i controlli ([controlli.md](controlli.md)) leggono `MaterialTheme.colorScheme` e `LocalFluidSurfaceSide`; le
righe e le card di questa scheda sono i mattoni di `FluidScreen` ([schermata.md](schermata.md)), il resto del contenuto sta in [contenuto.md](contenuto.md); la pagina «Aspetto» che scrive in
`EngineSettings` e' in [impostazioni.md](impostazioni.md); le pagine e `FluidNavHost` sono della famiglia pagine
([pagine.md](pagine.md), qui citate solo `Motion.kt` e `RouteMotion.kt`).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| vestire un'app intera | `FluidTheme(settings, brand = …)` alla radice, una volta |
| tingere **una pagina** coi colori della sua immagine (una copertina), leggibile in chiaro e in scuro | `FluidContentTheme(colors)` con `rememberFluidContentColors` → [colore.md](colore.md) |
| vestire un pezzo di schermata con un'altra «parte» (testata su una copertina scura) | `FluidTheme(settings, systemBars = false) { … }`: **non** rivendica le barre di sistema |
| un tema in una finestra che ha già il suo motore dell'aptica (una tastiera, un servizio) | `FluidTheme(settings, haptics = haptics)`: i componenti suonano **sullo stesso motore** dei tasti (F8.69, K-07.9) |
| i colori dell'app fuori da una composizione (widget Glance, notifiche) | `fluidColorScheme(settings, isDark, brand, presets, dynamicScheme)` |
| il colore dell'app (marchio) | `AccentPreset("nome", "Etichetta", chiaro, scuro)` e `brand = …`: tutto il resto si deriva |
| sapere se la superficie e' scura **senza** interrogare il sistema | `GlassDefaults.isDarkSurface()` (legge `LocalFluidSurfaceSide`, poi la palette) |
| un angolo da iOS | `ContinuousCornerShape(FluidRadius.Card)`; mai `RoundedCornerShape` |
| una pillola che si adatta all'altezza | `FluidCapsuleShape` (raggio = meta' del lato corto) |
| un angolo che segue quello del contenitore (un tasto in una capsula, una barra in un foglio) | `FluidConcentricShape(minimum)` sul pezzo e `Modifier.fluidContainerShape(forma)` sul contenitore (4.0); chi disegna da se' `rememberFluidConcentricRadii` + `Modifier.fluidConcentricRadii`; dentro il piano flottante: [piano-flottante.md](piano-flottante.md) |
| un angolo di un rettangolo piccolo (sotto ~256 px) | la stessa `ContinuousCornerShape`: da sola ripiega su un `Outline.Rounded` nativo |
| ritagliare un contenuto alla forma continua (un gruppo, una card, un foglio, un palco che scorre) | `Modifier.fluidClip(forma)` invece di `clip(forma)` (4.0): il ritaglio lo fa la GPU; la sagoma la disegna il fondo, `background(colore, forma)` **prima** del ritaglio. In una `Surface`: `shape = forma.fluidClipShape` e il fondo nel modificatore |
| il testo con la scala iOS | `MaterialTheme.typography.<slot>`: gli slot Material risolvono la rampa Apple (34/28/22/20/17/15/13/11) |
| cifre che non ballano (colonna di conteggi, date) | `FluidTextStyles.numeric` / `largeNumeric` (cifre tabulari) |
| intestazione di sezione in maiuscolo con tracking | `FluidTextStyles.uppercaseCaption` |
| muovere un componente Material sulle molle dell'engine | niente: `FluidTheme` imposta gia' `motionScheme = FluidMotionScheme` |
| un gruppo di righe in un pannello arrotondato | `FluidListGroup { FluidListRow(...); FluidListDivider(); … }` |
| un riquadro che dice una cosa | `FluidCard(highlighted = true)` o `FluidInlineMessage` (non `FluidHeroCard`, deprecata) |
| l'icona colorata in testa a una riga | `FluidToneTile` (il colore sta sulla piastrella, **mai** sullo sfondo della riga) |
| stato di sincronizzazione: nella barra / sulla pagina / con spiegazione | `FluidSyncIndicator` / `FluidSyncNotice` / `FluidSyncAction` |
| una pillola di stato non toccabile | `FluidStatusBadge` (non un chip: il chip e' un controllo); in un colore scelto dall'utente `FluidStatusBadge(label, color)` (il testo lo sceglie il contrasto) |
| un colore **stabile** per una persona, una materia, un'etichetta, la serie di un grafico | `FluidIdentityColors` / `fluidIdentityColor(key)`: la palette e' un **contratto** (sotto) |
| uno stato vuoto che dice perche' | `FluidEmptyState(title, detail, illustration)`; con un'azione («Riprova»): l'overload `FluidEmptyState(title, detail, actionLabel, onAction)` |
| un'intestazione di pagina di Material | **non** `FluidTopHeader` (deprecata): `FluidScreen`, o `FluidCollapsingTitle` + `FluidCollapsingTopBar` |
| ombra o spaziatura «a token» | **non esistono**: la spaziatura e' dentro i componenti, l'ombra e' del vetro (`glassShadow`) |
| i nomi «FluidAccentPreset» e «EngineThemeMode» (da vecchie guide) | non esistono: il codice ha `AccentPreset` e `ThemeMode` (vedi «Adottare il tema») |

## Regola trasversale: il tema sa da che parte sta

`FluidTheme` calcola `isDark` e lo pubblica come `LocalFluidSurfaceSide`. Chi ha bisogno di sapere «chiaro o scuro» chiama
`GlassDefaults.isDarkSurface()`. **Non** chiede `isSystemInDarkTheme()` (l'app puo' forzare Chiaro, Scuro o AMOLED
indipendentemente dal telefono) e **non** guarda la luminanza di `colorScheme.background`:

- con un'immagine dietro le pagine, `background` e' trasparente e ha luminanza zero, quindi «scuro» sempre; e' successo,
  e un'app chiara ebbe contenitori scuri con testo chiaro (`toneColors`) e le icone della barra di stato chiare su una pagina bianca;
- la luminanza ignora l'alpha: una pellicola traslucida in `colorScheme.surface` verrebbe letta come chiara sempre.

Per lo stesso motivo le icone delle barre di sistema seguono `isDark` del tema, non il flag del telefono. Lo stesso valore guida i
toni (`FluidTone`), il vetro, i pallini dell'accento e la scelta fra i due colori di un preset.

## FluidTheme

**Cos'e'.** Il tema dell'app: risolve il modo chiaro/scuro, sceglie la sorgente dell'accento, costruisce la palette e la passa a
`MaterialTheme` insieme a molle, forme e tipografia dell'engine. Il colore del marchio e' un parametro dal tempo in cui l'engine e' nato (`FluidTheme(settings, brand)`).

**Firma essenziale.**

```kotlin
@Composable
fun FluidTheme(
  settings: EngineSettings,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresets,
  systemBars: Boolean = true,
  haptics: FluidHaptics? = null, // F8.69 (K-07.9): il motore già creato da chi ospita il tema; null = il tema crea il suo
  content: @Composable () -> Unit,
)
```

Tutti i parametri: [`../api/tema.md`](../api/tema.md).

**Uso.** Alla radice dell'`Activity`, con le impostazioni sopra il tema (la galleria `sample` le tiene in uno `state` per far
cambiare l'aspetto dal vivo):

```kotlin
setContent {
  var settings by remember { mutableStateOf(EngineSettings()) }
  FluidTheme(settings = settings) {
    Gallery(settings = settings, onSettingsChange = { settings = it })
  }
}
```

**Comportamento.**

- **Modo.** `SYSTEM` segue `isSystemInDarkTheme()`; `LIGHT` e' chiaro; `DARK` e `AMOLED` sono scuri. `AMOLED` non e' un modo di
  scegliere ma un'altra tavolozza (vedi sotto).
- **Colore dinamico** solo se **tutte e tre** le condizioni: `settings.dynamicColorEnabled` e `settings.accentMode == AccentMode.DYNAMIC`
  e `Build.VERSION.SDK_INT >= S` (Android 12). Altrimenti `dynamicScheme = null` e si ripiega sul `brand`, senza errori.
- **Preset personalizzato.** `AccentMode.CUSTOM_PRESET` cerca `settings.customAccentName` in `presets` **ignorando le maiuscole**;
  se non c'e' (un preset tolto da un aggiornamento), usa **il primo** della lista; una lista vuota ricade su `fluidAccentPresets`.
- **Cosa fornisce.** Oltre a `MaterialTheme(colorScheme, motionScheme = FluidMotionScheme, shapes, typography = fluidTypography())`:
  `LocalFluidHaptics` (un solo motore aptico per tema, acceso/spento da `settings.hapticsEnabled`), `LocalFluidSurfaceSide`
  (da che parte sta) e `LocalFluidSystemContrast` (contrasto di sistema, Android 14+: il vetro si fa piu' denso e il bordo piu'
  netto; segue il cambio con l'app aperta).
- **Barre di sistema.** Con `systemBars = true` il tema imposta `isAppearanceLightStatusBars` e
  `isAppearanceLightNavigationBars` sulla finestra dell'`Activity` (`!isDark`), e le **rimette dopo ogni cambio di
  configurazione** (F6B.12, 22 novembre 2026): `enableEdgeToEdge()` di androidx.activity 1.13 aggiunge alla finestra una vista
  che a ogni cambio rimette lo stile delle barre secondo il tema del **sistema**, e in un'`Activity` che gestisce da sé la
  rotazione (`configChanges`) un'app scura su un sistema chiaro, ruotata, aveva l'ora scura sul fondo scuro finché non la si
  riapriva. Ora il tema legge la configurazione e rimette le barre, subito e ancora un attimo dopo (così non conta l'ordine
  in cui la finestra avvisa le sue viste). Lo prova `FluidSystemBarsConfigurationTest` (sample): rotazione e ricreazione,
  in chiaro e in scuro, su telefono, pieghevole e tablet. `enableEdgeToEdge()` riaccende anche il velo di contrasto sotto la
  barra di navigazione (`isNavigationBarContrastEnforced`): un'app che lo spegne lo rispegne dopo ogni cambio, come fa la
  galleria. Fuori da una `Activity` (finestre di dialogo) o in
  anteprima di Studio non fa niente. Dalla 4.0 le **icone della barra di stato seguono la barra in alto** di `FluidScreen`:
  dove il bordo dello scorrimento scurisce sopra un contenuto scuro (tema chiaro) e il titolo passa al bianco, anche orologio
  e icone passano al chiaro, e tornano scuri quando la barra torna chiara. Dalla 4.0 G1 nei **due versi**: sul tema scuro,
  dove la barra gira verso il chiaro sopra un contenuto chiaro, le icone passano allo scuro. Lo chiede solo la schermata davanti, e sopra di lei il visore di file a schermo intero (F7.33f: le icone seguono la barra del visore e all'uscita torna la richiesta della schermata); lo governa
  solo il tema con `systemBars = true` (un tema annidato passa quello di fuori). La barra di navigazione resta del tema,
  tranne sotto il visore di file (R5, `review/R5/w2/opus.md` 6): sopra una foto nera il visore vuole la maniglia dei gesti
  chiara anche in tema chiaro, e la copre nel tema come l'ora (`FluidStatusBarSide.coverNavigation`); il tema, rimettendo le
  barre dopo un cambio di configurazione, rimette la sua. All'uscita torna quella del tema.
- **Forme Material.** `extraSmall` = `FluidRadius.Small`, `small` = `Control`, `medium` = `Card`, `large` = `Group`,
  `extraLarge` = `Sheet`, tutte continue. Un componente Material che legge `MaterialTheme.shapes.*` ha gia' l'angolo giusto.
- **Costo.** Il tema non crea layer ne' registrazioni: ricostruisce lo schema colori a ogni cambio di `settings`/`isDark`.
- **L'aptica (F8.69, K-07.9).** Di serie il tema crea **il suo** motore (uno per tema), dietro `settings.hapticsEnabled` e
  `settings.hapticsStrength`. Con `haptics = …` usa quello che gli dai: lo mette in `LocalFluidHaptics` com'e', e l'interruttore
  e la forza sono quelli del motore passato (i lambda di `fluidHapticsFor`), non quelli di `settings`. Serve a chi ha gia' un
  motore nella finestra (una tastiera col suo `fluidHapticsFor`): due motori avrebbero due serie di reti antiraffica che non si
  parlano. Si passa lo stesso a ogni tema della finestra. Vedi [aptica.md](aptica.md).

**Trappole.**

- **`systemBars = false` per i temi annidati.** Lasciato `true`, vince il tema piu' interno che ha ricomposto per ultimo: un'app
  chiara che mostrava una testata scura su una copertina ebbe i glifi della barra di stato bianchi su una pagina bianca. Un tema
  applicato a un *pezzo* di schermata non ha titolo per decidere che aspetto ha l'orologio (2.4.0, CHANGELOG «theme: `FluidTheme`
  accetta `systemBars`»).
- **Un `FluidTheme` annidato rimette tutto.** Si porta dietro un'aptica nuova e toglie, per esempio, un registro aptico installato
  fuori: i decoratori vanno **dentro** il tema.
- **Il tema chiaro con `amoledEnabled = true` non cambia niente**: il nero esiste solo nel ramo scuro.
- **I due colori del marchio non sono intercambiabili.** `light` e `dark` sono scelti perche' lo stesso RGB raramente tiene
  carattere e contrasto su entrambi gli sfondi: non passare lo stesso colore a tutti e due a meno che sia davvero giusto.
- Il nome `fluid` identifica il **Blu iOS** in una scelta salvata (`CUSTOM_PRESET`) e il marchio **Pampa** in modalità
  `BRAND`. Se la scelta salvata non è valida, il tema usa il marchio e il selettore accende il suo pallino.

**Non usarlo quando.** Per un widget di Glance (non c'e' un `MaterialTheme` da leggere): `fluidColorScheme` o `EngineWidgetPalette`
(famiglia widget).

**Versione.** `presets` (e `AccentPoles`) dalla 1.10; `haptics` dalla 4.0 (F8.69); `systemBars` dalla 2.4; il lato via `LocalFluidSurfaceSide` dalla 2.0; il
contrasto di sistema (`LocalFluidSystemContrast`) dalla 3.0.

## La palette da un colore solo

**Cos'e'.** L'app non descrive 30 colori: dichiara **un accento** (due valori, chiaro e scuro) e l'engine ne deriva primario,
secondario, terziario, contenitori, la scala delle superfici e le coppie sfondo/contenuto. E' quello che fa restare riconoscibile
un'app dopo il cambio di tema: il colore del marchio e' il `primary` che aveva.

```kotlin
private val AppBrand = AccentPreset(
  name = "app", label = "App",
  light = Color(0xFF3B5BDB), dark = Color(0xFFB6C4FF),
)
```

`AccentPreset(name, label, light, dark, poles)`; `resolve(isDark)` sceglie il valore. `fluidBrandAccent(isDark, brand)` e'
la stessa cosa per chi ha solo il `Color`.

**Come si deriva (numeri veri da `FluidTheme.kt`).**

- **Accento effettivo** = `primary` del colore dinamico, se attivo; altrimenti `brand` (modi `BRAND` e `DYNAMIC` senza supporto) o
  il preset scelto (`CUSTOM_PRESET`). Senza un preset valido vale il marchio.
- **Secondario e terziario** fondono l'accento verso due «poli»: indaco iOS (`0xFF5856D6` chiaro, `0xFF5E5CE6` scuro) al **26%** e
  arancio iOS (`0xFFFF9500` chiaro, `0xFFFF9F0A` scuro) al **22%**. Per un accento blu-verde danno tre famiglie distinte
  gratis.
- **Contenitori**: `primaryContainer` = scala `low` verso l'accento al 17% (chiaro) / 28% (scuro); `secondaryContainer` = scala
  `container` verso il secondario al 14% / 22%; `tertiaryContainer` = scala `high` verso il terziario all'11% / 18%.
- **Contenuto** (`onPrimary`, `onXContainer`, `onError`…): `highestContrastContent` sceglie fra `0xFF121214` e `0xFFFDFDFF` quella
  col rapporto WCAG piu' alto. Una coppia sfondo/contenuto non e' mai separata.
- **Scala delle superfici**: un neutro (chiaro `0xFFF2F2F7` sfondo, `White` superficie; scuro `0xFF0D0D0F` / `0xFF1B1B1E`) con un
  *velo di tinta* dell'accento: `background` 1,2%, `surface` 1,4%, `lowest` 0,8%, `low` 2,4%, `container` 3,8%, `high` 5,5%,
  `highest` 7,5%. Le superfici grandi restano quiete; piu' sono piccole e alte, piu' portano il colore.
- **Errore**: `0xFFD70015` (chiaro) / `0xFFFF6961` (scuro); `errorContainer` = `container` verso l'errore al 14% / 24%.
- `surfaceTint` e' trasparente (niente tinta di elevazione di Material), `scrim` nero.
- **Colore dinamico**: contribuisce **tutte e tre le famiglie** con le loro coppie e contenitori (12 colori); si ricostruiscono solo
  le grandi superfici neutre, per tenere il carattere quieto dell'app, usando `dynamic.primary` come velo.

**`AccentPoles`.** Un accento che vive *vicino* a uno dei due poli (un viola vicino all'indaco) fa collassare l'anello: il
secondario diventa indistinguibile dal primario. Il preset allora dichiara i suoi poli:

```kotlin
AccentPreset(
  name = "amethyst", label = "Ametista",
  light = Color(0xFF9966CC), dark = Color(0xFFB88CE8),
  poles = AccentPoles(
    secondaryLight = Color(0xFF007AFF), secondaryDark = Color(0xFF0A84FF),
    tertiaryLight = Color(0xFFFF2D55), tertiaryDark = Color(0xFFFF375F),
    secondaryBlend = 0.45f, tertiaryBlend = 0.40f,
  ),
)
```

I `Blend` sono piu' alti dei default (0,26 / 0,22) perche' un polo scelto per **contrastare** vuole una spinta piu' forte di uno
scelto per armonizzare. Senza `poles` la derivazione e' quella storica **al bit** (un test lo blocca: un'app che non ne ha mai
chiesti non deve cambiare colore all'aggiornamento).

**Nero assoluto.** `amoled = isDark && (themeMode == AMOLED || amoledEnabled)`. Con il nero lo sfondo e' esattamente `Color.Black`
(test) e la tinta dello sfondo e' **zero**; le altre superfici salgono di pochi gradini (`0xFF0E0E10`, `0xFF121214`, `0xFF161618`,
`0xFF1B1B1E`, `0xFF222225`) e l'outline si scurisce (`0xFF343438`). Il vetro non usa `surface` come film proprio (una barra del
colore dello sfondo su AMOLED sparirebbe): vedi `GlassDefaults.glassFilm()` in `../regole.md`.

**I preset di serie.** `fluidAccentPresets` offre tre preset del sistema iOS con i nomi già usati nelle preferenze.

| `name` | `label` (italiano / altre lingue) | chiaro | scuro |
|---|---|---|---|
| `fluid` | Blu / Blue | `0xFF007AFF` | `0xFF0A84FF` |
| `ember` | Arancio / Orange | `0xFFFF9500` | `0xFFFF9F0A` |
| `jade` | Verde / Green | `0xFF34C759` | `0xFF30D158` |

**Le etichette seguono la lingua, i nomi no** (F8.53 · K-09.2). `label` e' quello che si legge sotto il selettore e che TalkBack
dice sui pallini: italiano su un telefono italiano, inglese in ogni altra lingua (la regola di `regole.md`, «La lingua di
ripiego e' l'inglese»). `name` e' quello che le impostazioni salvano e confrontano (`customAccentName`), e **non cambia mai**:
una scelta fatta in una lingua si ritrova nell'altra. `fluidAccentPresets` da' la lista della lingua del processo;
`fluidAccentPresetsOf(lingua)` quella di una lingua (in una composizione `fluidAccentPresetsOf(fluidLanguage())`, il valore di
serie di `FluidAccentPicker`). Un'app con preset suoi scrive le sue etichette: vincono, come tutte le parole date dall'app.

`FluidDefaultBrand` è il marchio di serie, «Iris» in italiano e in inglese (F8.91d, M-106). Il suo nome interno
resta `fluid`. La modalità `BRAND` indica il marchio, mentre un preset salvato come `fluid` indica il Blu storico.
Iris vale `#504CC7` in chiaro e `#8A89E2` in scuro. Il secondario lo mescola al 55% con `#8242D4` / `#B18AF0`.
Il terziario lo mescola al 50% con `#BE237C` / `#EF66BE`. Gli aloni dell'aurora in scuro restano più tenui con Iris di serie.

Le scelte salvate come `ocean`, `indigo` o `indaco`, e i colori iOS `#5856D6` / `#7D7AFF` ricevuti dallo Store,
ora scelgono Iris. Un marchio chiamato internamente `iris` o entro 22 unità RGB dal colore Iris in chiaro rappresenta
la stessa famiglia. Compare solo il marchio, nel primo pallino. Per gli altri marchi c'è un pallino Iris con il nome
salvato `iris` e i colori di serie.

Un'app con un'identità passa lo stesso `brand` a `FluidTheme` e a `fluidAppearanceSection`/`FluidAccentPicker`.
Se offre anche una sua lista di preset, la passa con `presets` al tema e alla sezione o al selettore. Così il
tema mostra la stessa scelta che si vede nei pallini.

**Per Pampa Mail.** Ometti `brand` in `FluidTheme` e in `fluidAppearanceSection`. Entrambi usano così
`FluidDefaultBrand` e Mail adotta l'Iris di famiglia, `#504CC7` in chiaro e `#8A89E2` in scuro. Iris è il primo
pallino e compare una volta sola. Le scelte salvate `BRAND` e `iris` continuano a scegliere Iris. Vale senza Store,
con «Il colore di ogni app» (D-78) e quando Mail torna a seguire lo Store che invia Iris.

**Trappole.**

- **Il marchio si prende dall'app, non si inventa.** Sono il `primary` del suo vecchio `lightColorScheme` e `darkColorScheme`.
- **Preset con nomi che cambiano** = preferenze orfane: un nome salvato che non c'è più porta al **marchio** (il `brand`
  passato a `FluidTheme`, di serie Iris), e `FluidAppearance.accentChoice` accende il pallino del marchio, quello che il
  tema disegna. Il pallino si decide con `accentChoice`, non con `FluidAppearance.presetName`: senza un nome valido
  `presetName` torna `fluid`, il nome interno del marchio, che è anche il nome del Blu storico, e un selettore che lo
  confronta coi nomi dei preset accende il Blu (vedi [impostazioni.md](impostazioni.md)). Fino alla R7 questa scheda
  diceva «il primo preset»: è il ripiego di prima della F8.91d (R7-C3).
- **Con `presets = emptyList()`** il tema usa i preset di serie come ripiego. Il selettore lascia fuori Blu, Arancio e Verde.
  Passa la stessa lista non vuota al tema e al selettore se vuoi mostrare tutti i preset disponibili.
- **Success e Warning di `FluidTone` non seguono il marchio** (vedi «Il tono»): sono colori fissi.

**Versione.** `AccentPoles` e la lista `presets` dalla 1.10 (anche `fluidColorScheme` le accetta); `fluidColorScheme` e' la stessa
derivazione che usa il tema (la funzione interna `resolveFluidColorScheme`), cosi' widget e notifiche dipingono con gli stessi colori.

## I token di forma

**`FluidRadius`**: i raggi dell'app, **piu' grandi** degli equivalenti Material di proposito, perche' un angolo continuo dello
stesso numero sembra piu' stretto (la curva sta piu' a lungo vicino al bordo).

| token | dp | dove |
|---|---|---|
| `Small` | 10 | piastrelle d'icona, badge piccoli; `Shapes.extraSmall` |
| `Control` | 12 | campi, controlli; `Shapes.small` |
| `Card` | 18 | `FluidCard`, `FluidMetricTile`, `FluidStatChip`; `Shapes.medium` |
| `Group` | 22 | `FluidListGroup`, `FluidEditorialCard`; `Shapes.large` |
| `Sheet` | 38 | fogli; `Shapes.extraLarge` |

**`ContinuousCornerShape`** (la sagoma da iOS). Un angolo circolare unisce un lato dritto a un arco, quindi la curvatura salta da 0 a
`1/r` in un punto: l'occhio lo legge come una piega. Quello continuo fa **salire e scendere** la curvatura (costruzione di Figma:
curva di raccordo, arco accorciato, curva speculare). `smoothing = 0` e' un angolo circolare; `IosSmoothing` = 0,6 (il 60% dello
slider di Figma) e' il default. Costruttori: `ContinuousCornerShape(radius)` e
`ContinuousCornerShape(topStart, topEnd, bottomEnd, bottomStart)` (tutti `Dp`, default 0), o i `CornerSize` per costruire
da `CornerBasedShape`; `RTL` scambia gli angoli iniziali e finali.

Comportamento che il nome non dice:

- **Sotto ~256 px sul lato maggiore diventa un `Outline.Rounded` nativo**, non un path. Non e' una ritirata di design: un path
  generico cosi' piccolo passa dall'atlante di maschere di Skia, rasterizzate sulla **CPU** e ricache'ate con la fase sub-pixel;
  una lista che scorre cambia la fase a ogni fotogramma, quindi ogni badge, pillola e piastrella ri-rasterizzava e ricaricava la
  sua maschera a ogni fotogramma. «Un centinaio di maschere a fotogramma» fece scorrere a cinque fotogrammi al secondo la
  bacheca su un tablet. A quella taglia lo smoothing che si perde sta dentro un pixel.
- **Il raggio ripiegato e' ridotto a 0,82×** (`roundedEquivalent`) per sembrare uguale: usare i raggi di `FluidRadius` tali e
  quali su un rettangolo arrotondato circolare gonfiava ogni angolo, e si vedeva su ogni badge. Una capsula non si riduce.
- **Quando due angoli si toccano cede lo smoothing, non il raggio.** L'angolo consuma `(1 + s) · r` per lato e ne e'
  disponibile solo mezzo: cedendo il raggio, un 50% si fermava al 62,5% del mezzo lato e una capsula veniva uno squircle con le
  estremita' piatte (corretto nella 1.4.0). Lo smoothing si esaurisce proprio quando l'angolo e' un semicerchio.
- E' una `CornerBasedShape`: **il vetro ne legge i raggi** (la lente segue la stessa sagoma), quindi vetro e superfici di pagina
  condividono la silhouette.
- **Una capsula e' un `Outline.Rounded` a ogni taglia** (4.0, F7.37), e cosi' ogni forma in cui nessun angolo ha piu' raccordo
  da spalmare (raggio a meta' del lato corto, o `smoothing = 0`): il path sarebbe un quarto di cerchio per angolo, lo stesso al
  pixel. Sopra i 256 px un `clip` a path e' una **maschera disegnata dalla CPU** per ogni disegno sotto di lui, a ogni
  fotogramma in cui sotto qualcosa si ridisegna (HWUI lo passa a Skia come `clipPath` antialias, e sui bersagli senza MSAA
  Skia lo fa in software): la pista lunga di uno scrubber o di un cursore era una maschera a ogni fotogramma dell'ascolto.
- **Per ritagliare, `Modifier.fluidClip(forma)`** (4.0, F7.37). `clip` con la forma continua sopra i 256 px e' un ritaglio a
  path, e sul Tab S9 erano da 6 a 53 maschere della CPU a fotogramma secondo la scena (la lezione, il cursore, il menu, i
  simboli, la mappa: tracce di F7.31 e R4). `fluidClip` ritaglia col rettangolo arrotondato ai **raggi nominali**, che Skia fa
  sulla GPU: contiene la forma continua, la tocca a meta' dell'angolo e se ne stacca al piu' di 0,6 px (gruppo da 22 dp a 2,1
  px per dp) o 1,3 px (foglio da 38 dp a 2,6). E' la regola che il vetro usa da sempre per il suo layer
  (`ShapeProvider.fastClipShape`). Per questo la sagoma che si vede la disegna chi ritaglia, con la forma continua: il fondo
  (`background(colore, forma)` prima del ritaglio, cosi' il suo bordo non prende un secondo antialias), il vetro, il bordo,
  l'ombra. Il ritaglio ferma solo il contenuto che arriva negli angoli (una foto a filo, la tinta di una riga premuta, il
  colore di un palco), e li' la differenza e' quel mezzo pixel. Lo usano `FluidCard`, `FluidListGroup`, `FluidEditorialCard`,
  `FluidMetricTile`, `FluidStatChip`, i pezzi di `FluidGroupedItems`, i fogli, il popover, il cassetto, la barra laterale,
  la barra delle schede, `FluidHero`, i campi di testo e i tasti grandi. Per una `Surface` (che ritaglia alla sua `shape`):
  `shape = forma.fluidClipShape`, `color = Color.Transparent` e il fondo `background(colore, forma)` nel modificatore.
  Restano a path, e quindi maschere se sotto si ridisegna qualcosa, i `clip` delle app e quelli dell'engine non ancora passati
  (l'elenco e' nel rapporto di F7.37): una prova lo dice, `F7p37PathClipTest` (galleria) conta i ritagli a percorso
  sull'albero dei RenderNode.

**`FluidCapsuleShape`.** Raggio sempre meta' del lato corto: interruttori, segmentati, pillole, badge. Non dare mai un raggio
fisso a una pillola: si vede appena il controllo cambia altezza.

**`FluidConcentricShape(minimum, smoothing)`** (4.0, F3.5; in SwiftUI `ConcentricRectangle` e `containerShape(_:)`). Un angolo
**concentrico**: raggio del contenitore meno la distanza dal suo bordo, mai sotto `minimum`, mai oltre mezzo lato corto. Ogni
angolo per conto suo: una barra posata in fondo a un foglio e' concentrica nei due angoli bassi e al minimo in alto; un pezzo
lontano dagli angoli del contenitore sta al minimo. Con margini diversi dai due lati conta il maggiore (e' l'unico che tiene
l'angolo interno dentro quello esterno). Il contenitore si dichiara con `Modifier.fluidContainerShape(forma)`: il riquadro e'
quello che vedono i modificatori alla sua destra, quindi in `Modifier.fluidContainerShape(s).padding(8.dp)` il contenuto prende
il raggio di `s` meno 8. Un contenitore puo' essere concentrico a sua volta (gruppo in una barra in un foglio).

Comportamento che il nome non dice:

- **Da sola vale il minimo.** Una `Shape` di Compose non sa dove sta: senza un contenitore, o passata a un modificatore che non la
  risolve (`clip`, `background` di Compose), e' una `ContinuousCornerShape` di raggio `minimum`, e cosi' la vedono lente, riflessi
  e campo del vetro. La risolvono al layout i modificatori dell'engine che ricevono una forma, in una `ContinuousCornerShape` con
  lo stesso `smoothing`. **Stato nella 4.0 in corso**: forma, contenitore e risoluzione ci sono (F3.5); i componenti che la
  risolvono arrivano con il contenitore del vetro (F3.2) e con barre, capsula, tab bar e fogli (F4A, F4B, F5B). Fino ad allora
  la risolve solo `Modifier.fluidConcentricRadii`.
- **Chi disegna da se'**: `val c = rememberFluidConcentricRadii(minimum = 8.dp)` e `Modifier.fluidConcentricRadii(c)` sul nodo che
  disegna; `c.radii` sono i quattro raggi in pixel (angoli fisici, `FluidCornerRadii`), aggiornati al layout. Vanno letti nel
  **disegno** (`drawBehind`, `drawWithCache`): letti in composizione il primo fotogramma vede il minimo. In SwiftUI 27 e'
  `GeometryProxy.concentricCornerRadii`; qui serve un modificatore perche' un composable non sa dove verra' posato.
- **Le misure dei gruppi** stanno in `FluidMetrics`: `GroupSpacing` 12 dp fra due gruppi, `GroupItemPitch` 44 dp fra le icone
  di un gruppo, `CapsuleSideMargin` 14 e `CapsuleBottomMargin` 16 dp dai bordi per la capsula flottante e la tab bar,
  `TouchTarget` 48 dp di bersaglio minimo.

**Non usarli quando.** `RoundedCornerShape` e `MaterialTheme.shapes.large` letti a mano come angolo di una superficie di
contenuto: sono circolari e violano la prima regola del design system (successe dentro l'engine stesso, in `FluidCard` e
`FluidListGroup`).

## La tipografia

**`fluidTypography()`** restituisce un `Typography` Material **con i nomi degli slot di sempre e la rampa Apple**: 34 / 28 / 22 /
20 / 17 / 15 / 13 / 11 sp invece di 57 / 45 / 36…, troppo grande per un telefono e l'altra meta' del perche' un'app sembrava un
esempio Material. Il carattere e' **Inter** (OFL: Roboto e' il primo segnale che un'app e' Android; Inter ha le proporzioni di San
Francisco e puo' essere distribuito).

| slot | sp / interlinea | peso |
|---|---|---|
| `displayLarge`, `displayMedium` | 34 / 41 | Bold |
| `displaySmall` | 30 / 36 | Bold |
| `headlineLarge` / `Medium` / `Small` | 28/34, 26/32, 22/28 | Bold |
| `titleLarge` | 20 / 25 | SemiBold |
| `titleMedium` | 17 / 22 | SemiBold (la riga di lista) |
| `titleSmall` | 15 / 20 | SemiBold |
| `bodyLarge` / `Medium` / `Small` | 17/23, 15/21, 13/18 | Normal |
| `labelLarge` / `Medium` / `Small` | 15/20 SemiBold, 13/17 Medium, 11/14 SemiBold (tracking 0,5 sp) | |

Due cose rendono il testo «SF» e non «un bel grottesco»:

- **Taglio ottico.** Dai 20 sp in su (`display = sizeSp >= 20f`) si usa `FluidDisplayFontFamily` (Inter Display: spaziatura piu'
  stretta, aperture piu' chiuse); sotto, `FluidFontFamily` (Inter Text). Apple cambia taglio a 20 pt.
- **Tracking per dimensione**, interpolato linearmente fra i punti ancora (sp → tracking sp): 11 → +0,30; 13 → 0; 15 → −0,15; 17 →
  −0,25; 20 → −0,35; 24 → −0,45; 28 → −0,55; 34 → −0,70; fuori dall'intervallo si fissa al valore estremo. Inter a 0 piatto
  sembra largo nei titoli e stretto nelle didascalie.
- L'interlinea e' **centrata** nella riga (`LineHeightStyle.Alignment.Center`, `Trim.None`) e `includeFontPadding = false`: un 17 sp in
  una riga da 22 non porta tutti i 5 sp di aria sopra, e un titolo in una riga di altezza fissa non sembra basso.

**`FluidTextStyles`**: stili senza slot Material. `uppercaseCaption` (12/16, SemiBold, tracking 0,6: le maiuscole non hanno
ascendenti e discendenti e vogliono molto piu' tracking di quello della curva), `numeric` (17/22 SemiBold con `tnum`) e
`largeNumeric` (34/38 Bold con `tnum`): le cifre tabulari tengono in colonna voti, date, conteggi senza «tremare» mentre cambiano.

### Il manifesto (F8.99, FY-12 di Fluidify)

I numeri e i titoli delle storie («48.213 minuti», «Il tuo 2026 in musica») sono più grandi di qualunque stile delle pagine
(34 sp al massimo). **Una piccola scala, non uno stile solo**, perché una storia ha un numero enorme, un titolo grande e un
titolo più lungo, e con uno stile solo l'app tornerebbe a fare copie di `displayLarge` con la sua misura (come il ripiego
del Wrapped, a 56, 46 e 38 sp):

| stile | sp | per cosa |
|---|---|---|
| `FluidTextStyles.manifestoSmall` | 40 (interlinea 1,10) | un titolo lungo di una storia |
| `FluidTextStyles.manifesto` | 52 (1,08) | il titolo di una storia |
| `FluidTextStyles.manifestoLarge` | 64 (1,06) | un titolo di poche parole |
| `FluidTextStyles.manifestoNumeric` | 72 (1,05), cifre tabulari | il numero enorme |

- **La stessa curva di tracking.** Taglio Display e Bold come i titoli; il tracking è quello della curva dell'engine, che
  oltre i 34 sp prima si fermava a −0,70 sp e ora continua tenendo circa il **−2,1% della misura** (40 → −0,85; 48 → −1,05;
  56 → −1,25; 64 → −1,40; 72 → −1,55), la stessa proporzione dei 34 sp, come il taglio Display di Apple nei corpi grandi.
  Sotto i 34 sp la curva non cambia, e nessuno stile di prima cambia.
- **Tracking e interlinea in `em`**, unica differenza dagli altri stili: sono proporzionali alla misura, così restano giusti
  quando la misura cambia (il testo grande di sistema, e la scritta che si rimpicciolisce per entrare).
- **Col testo grande di sistema non esce dallo schermo**, se lo si scrive con `FluidManifestoText(testo, style = …)`:
  - la scritta cresce come vuole Android: da Android 14 i corpi grandi crescono poco (un 72 sp al 200% è circa 75 dp, un
    40 sp circa 47), prima di Android 14 del doppio;
  - se non entra nella larghezza o nell'altezza che ha, si rimpicciolisce a passi di 1 sp fino a **metà** della sua misura
    (`FluidManifestoDefaults.MinScale`), e **a parole intere**: una parola non va mai a capo a metà (un numero come
    «1.234.567» è una parola sola e resta su una riga; si va a capo fra le parole, o dopo un trattino o una barra).
    `TextAutoSize.StepBased` di Compose guarda solo i limiti e lascia spezzare le parole: per questo l'engine ha la sua
    misura (`FluidManifestoAutoSize`);
  - se nemmeno a metà entra, resta a metà: un testo troppo lungo per le righe che ha finisce coi puntini (succede a un
    paragrafo, che non è un manifesto), e una parola sola più larga dello schermo anche a metà misura va a capo dentro di
    sé (una parola di venti lettere in 300 dp col testo al 200%).
- **Un numero su una riga**: `FluidManifestoText("48.213", style = FluidTextStyles.manifestoNumeric, maxLines = 1)`.

Provato da `F8p99ManifestoAndLiveColorsTest` (la scala, la curva, gli `em`, la regola delle parole) e
`F8p99TextAuroraLabUiTest` (al 200% in 300 dp: un `Text` con lo stesso stile esce dallo schermo e spezza «straordinarie», il
manifesto no; al 100% un numero che entra resta a 72 sp).

**Trappola.** I font sono risorse di `engine-ui` (`R.font.inter_*`): un'app che cambia `FluidFontFamily` sostituendolo altrove
perde l'ottica a 20 sp. Se ti serve un `TextStyle` a mano, parti da uno slot, non da `TextStyle()`: altrimenti perdi tracking,
interlinea centrata e carattere.

## Le molle: `FluidMotionScheme`

`FluidTheme` imposta `motionScheme = FluidMotionScheme`, quindi **ogni componente Material** che legge
`MaterialTheme.motionScheme` (interruttori, chip, fogli) si muove sugli stessi tempi del resto. Mappa (tutte da `FluidMotion`):

| slot Material | molla dell'engine | risposta / smorzamento |
|---|---|---|
| `defaultSpatialSpec` | `FluidMotion.standard()` | 0,38 s, 0,9 |
| `fastSpatialSpec` | `FluidMotion.snappy()` | 0,30 s, critico |
| `slowSpatialSpec` | `FluidMotion.smooth()` | 0,50 s, 0,9 |
| `defaultEffectsSpec` | `FluidMotion.snappy()` | 0,30 s, critico |
| `fastEffectsSpec` | `FluidMotion.instant()` | 0,20 s, critico |
| `slowEffectsSpec` | `FluidMotion.smooth()` | 0,50 s, 0,9 |

Le molle «effetto» (colore, alfa) non rimbalzano (smorzamento critico): una barra di navigazione che rimbalza e' il segnale piu'
forte che un'app non e' curata. Il resto del movimento (menu, gocce, pagine) e' in `FluidMotion` (famiglia movimento,
[movimento.md](movimento.md)). `Motion.kt` e `RouteMotion.kt` stanno nel pacchetto `ui.theme` ma sono della famiglia pagine: li' vivono
`FluidRouteMotion` e `FluidRouteMotionHost`, **deprecati dalla 3.0** (le pagine le muove `FluidNavHost`; il vecchio involucro non
sfoca piu' ne' arrotonda e dentro un `FluidNavHost` non si mette).

## Il tono: `FluidTone`

`FluidTone` = `Primary`, `Success`, `Warning`, `Danger`, `Info`, `Neutral`. E' la lingua con cui righe, badge, tessere e messaggi
dicono «che tipo di cosa sono» senza dipingersi da soli. Colori (contenitore → contenuto), da `toneColors`:

| tono | contenitore | contenuto |
|---|---|---|
| `Primary` | `primaryContainer` | `onPrimaryContainer` |
| `Success` | `0xFFE8F5E9` chiaro / `0xFF0F2D1D` scuro | `0xFF1B5E20` / `0xFF81C784` |
| `Warning` | `0xFFFFF3E0` / `0xFF332000` | `0xFFB64000` / `0xFFFFB74D` |
| `Danger` | `errorContainer` | **`error`** (non `onErrorContainer`: sul chiaro e' un bruno quasi nero) |
| `Info` | `secondaryContainer` | `onSecondaryContainer` |
| `Neutral` | `surfaceContainerHigh` | `onSurfaceVariant` |

**`Success` e `Warning` sono colori fissi**: non seguono il marchio ne' il colore dinamico (un verde e un arancio devono restare
verde e arancio). Gli altri quattro si tingono col tema.

**I colori dei toni sono pubblici** (R39 · M-157, `FluidToneColors.kt`). Prima li leggeva solo l'engine (`toneColors` era privata) e
un'app che voleva un avviso arancio nel suo grafico o un errore rosso in una sua pillola rifaceva i valori a occhio, quasi sempre
sbagliando il contrasto. Ora:

```kotlin
@Composable fun fluidToneColor(tone: FluidTone): FluidToneColor       // un tono, letto dal tema com'e' adesso
@Composable fun fluidToneColors(): FluidToneColors                      // tutti e sei; colors[FluidTone.Warning]
fun fluidToneColorsFor(colorScheme: ColorScheme, isDark: Boolean): FluidToneColors   // senza composizione (widget, prove)
// FluidToneColor(color, onColor, container, onContainer)
```

- **`color`** e' il «segno» (l'icona, il bordo, il valore: i valori della tabella sopra, **invariati**); **`container`** e' il fondo
  (la colonna «contenitore»); **`onColor`** e' il testo leggibile **sopra `color`** (il nero o il bianco col contrasto migliore, per
  una pillola piena); **`onContainer`** e' il testo leggibile **sopra `container`** e sulle superfici dove l'engine lo mette (card,
  fondo, gruppo): vale `color` dove arriva gia' a 4,5:1 e, solo per `Danger` (l'`error` del tema non arriva a 4,5:1 su almeno uno di quei fondi, nei tre temi: lo misura la prova), e' lo stesso rosso spinto verso il nero (chiaro) o il bianco (scuro) quanto basta. **Scrivi il testo in `onContainer`,
  il segno in `color`.**
- **Chiaro, scuro e AMOLED.** I valori dipendono dal lato **al momento della lettura** (`MaterialTheme.colorScheme` e il lato del vetro,
  `FluidContentTheme`), non da un colore messo in cima: un pannello di vetro che inverte il lato dentro una pagina chiara da' i toni
  scuri. L'AMOLED e' lo scuro con le superfici nere: stessi valori dello scuro.
- **Contrasto verificato** (`R39M157ToneColorsTest`, tutti gli accenti dell'engine piu' uno quasi nero, i tre temi): il testo
  (`onColor` su `color`, `onContainer` su contenitore, card, fondo e gruppo) **almeno 4,5:1**, i segni (`color` come icona sulle
  superfici e sulla piastrella del tono) **almeno 3:1**.
- Un'app **non puo' costruirli** (costruttori interni) ne' aggiungere un tono: sono il risultato, non un ingresso.

**Il contenuto di `Warning` in chiaro e' `#B64000`** (F8.40, richiesta M-11 di Pampa Mail; prima `#E65100`): la stessa tinta
arancio, piu' scura quanto basta per **4,5:1 su ogni superficie chiara che lo porta** (5,1:1 sul suo contenitore, da 4,5 a 5,6:1 su
card in evidenza, fondo e gruppi, anche con l'accento piu' scuro, che tinge le superfici). `#E65100` stava fra 3,0 e 3,8:1: un titolo
d'avviso o un badge «Attenzione» non arrivavano al minimo per il testo. **Cambia a vista** in tutte le app: badge, titoli degli avvisi,
piastrelle e valori col tono `Warning`, l'indicatore di sincronizzazione parziale; i widget (`warningTone` di `engine-widget`) seguono.
Lo scuro non cambia. `F8p40MailRequestsTest` misura il contrasto coi quattro accenti dell'engine e uno quasi nero.

## La palette d'identità: `FluidIdentityColors` (3.1.0)

Il tema dà **un** colore al marchio e ne deriva il resto; non dice però «di che colore è Anna» o «di che colore è la materia Storia». Per tutto ciò che deve **riconoscersi** senza dire un numero (il fondo di un monogramma, il colore di
un account, un'etichetta, la serie di un grafico) c'è `FluidIdentityColors`: **dodici tinte scelte a mano**, ognuna una **coppia chiaro/scuro** (`FluidIdentityColor(light, dark)`, un blu che si legge su carta è quasi invisibile sul nero),
con il contrasto **provato da un test** su tutta la palette (monogramma a 4,5:1 sulla tinta, tinta a 3:1 dalle superfici). La scheda completa, con l'avatar, il badge e la selezione, è in
[`contenuto-testo-e-media.md`](contenuto-testo-e-media.md) («Identità e selezione»).

**La palette è un contratto, e non fa parte del tema.** `FluidIdentityColors.indexFor(key)` è un hash definito (FNV-1a a 32 bit sui byte UTF-8, modulo la dimensione): lo stesso testo dà lo stesso indice **per sempre**, su ogni
telefono e in ogni versione. Perché è di prodotto: la persona ha imparato che «Anna» è verde. **Cambiare l'ordine, il numero di tinte, anche una sola tonalità vistosa, o l'hash sposta i colori a tutti gli utenti** al primo avvio dopo
l'aggiornamento: un cambio visivo breaking, che si fa solo in una versione maggiore e va nel changelog; anche **aggiungere** una tinta in coda cambia `indice % dimensione` per tutte le chiavi. Un'app che vuole un colore *suo* per una
cosa (un account scelto dall'utente) passa il colore (`FluidAvatar(color = …)`) o l'indice scelto (`colorAt(index)`, con giro). Non è fatta per **testo** colorato su una superficie: per quello c'è il colore del testo del tema. Un'app che
**cambia il proprio marchio** (`brand`) non sposta la palette d'identità: sono due cose, e va bene così.

## Adottare il tema in un'app che ne ha gia' uno

**Non cambiare i punti di chiamata.** Si tiene la funzione di tema che l'app ha gia' (stesso nome, stessa firma) e se ne riscrive
il **corpo**: i call-site non si toccano e il diff resta in un solo file (se non convince, `git checkout` di quel file).

```kotlin
import dev.antigravity.fluidengine.foundation.ThemeMode as EngineThemeMode

private val AppBrand = AccentPreset("app", "App", Color(0xFF3B5BDB), Color(0xFFB6C4FF))

@Composable
fun MioTemaApp(themeMode: ThemeMode, dynamicColor: Boolean, content: @Composable () -> Unit) {
  FluidTheme(
    settings = EngineSettings(
      themeMode = themeMode.toEngine(),
      accentMode = if (dynamicColor) AccentMode.DYNAMIC else AccentMode.BRAND,
      dynamicColorEnabled = dynamicColor,
    ),
    brand = AppBrand,
    content = content,
  )
}

private fun ThemeMode.toEngine(): EngineThemeMode = when (this) {
  ThemeMode.System -> EngineThemeMode.SYSTEM
  ThemeMode.Light -> EngineThemeMode.LIGHT
  ThemeMode.Dark -> EngineThemeMode.DARK
}
```

**Il nome vero del modo e' `ThemeMode`** (in `dev.antigravity.fluidengine.foundation`, con `SYSTEM`, `LIGHT`, `DARK`, `AMOLED`). Non
esiste nessun tipo chiamato `EngineThemeMode`: nella documentazione di integrazione e' un **alias d'importazione** (`import …
as EngineThemeMode`), necessario perche' un'app ha quasi sempre un suo `ThemeMode`. Chi cerca `EngineThemeMode` nel codice non lo
trova. Stessa cosa per «FluidAccentPreset»: la classe si chiama `AccentPreset`.

Tre cose che fanno la differenza:

1. **I colori del marchio si prendono dall'app** (il `primary` dei suoi vecchi schemi chiaro e scuro), non si inventano.
2. **Mappa al bordo, non allargare `EngineSettings`**: se l'app ha un suo modello di impostazioni, un `map { }` sul flow che gia'
   esiste; `EngineSettings` e' piccolo apposta e non accoglie campi di una sola app.
3. **Cancella le vecchie `lightColorScheme`/`darkColorScheme`/`Shapes`** nello stesso commit: resterebbero codice morto a far
   credere che siano ancora loro a decidere.

Verifica sempre nell'ordine: `engine-doctor.ps1`, poi `:app:assembleDebug :app:testDebugUnitTest`
(procedura completa: `../integrazione.md`).

## `EngineSettings` → tema

`EngineSettings` (in `engine-foundation`, quindi niente Android UI) e' **tutto cio' che l'engine deve sapere per dipingere**:

| campo | default | effetto sul tema |
|---|---|---|
| `themeMode: ThemeMode` | `SYSTEM` | `SYSTEM` segue il telefono; `LIGHT`; `DARK`; `AMOLED` = scuro + nero |
| `accentMode: AccentMode` | `BRAND` | `BRAND` = marchio dell'app; `DYNAMIC` = colori di sistema (Android 12+, altrimenti `BRAND`); `CUSTOM_PRESET` = un preset per nome |
| `customAccentName: String` | `"fluid"` | il preset per `CUSTOM_PRESET`; nome ignoto → marchio |
| `dynamicColorEnabled: Boolean` | `true` | serve **insieme** ad `accentMode = DYNAMIC` |
| `amoledEnabled: Boolean` | `false` | nero assoluto sotto il tema scuro (stessa tavolozza del modo `AMOLED`) |
| `hapticsEnabled: Boolean` | `true` | accende il motore aptico di `LocalFluidHaptics` (default acceso: un'impostazione che compare non deve cambiare quello che un telefono faceva) |
| `glassPreference: Float?` | `null` | F10.8: il cursore del vetro (`LocalFluidGlassPreference`, 0 trasparente … 0,5 di serie; dalla F10.8c un valore più alto si legge di serie). `null`: il tema non lo tocca, e vale quello che l'app fornisce |
| `textScale: Float` | `1` | F10.8: la grandezza del testo comune, **moltiplicata** per quella del sistema (`LocalDensity.fontScale`) |
| `highContrast: Boolean` | `false` | F10.8: vale come il contrasto alto di Android (`LocalFluidSystemContrast`, vince il piu' alto) |
| `reducedMotion: Boolean` | `false` | F10.8: vale come l'animazione spenta del sistema (`LocalFluidMotionPolicy`) |
| `hapticsStrength: Float` | `1` | F8.66 (K-04): la forza dell'aptica, accanto a `hapticsEnabled`: un moltiplicatore della forza di ogni colpo composto, da `EngineHapticsStrength.Min` (0,5) a `Max` (2), riportato nei limiti. 1 non cambia niente; dove il telefono non sa regolarla il colpo resta a forza fissa (scheda [aptica](aptica.md)). Non fa parte dell'aspetto comune di Pampa Store |

`ThemeMode.AMOLED` e `amoledEnabled` producono la **stessa** tavolozza: il secondo esiste per offrire il nero come interruttore
sotto «Scuro» invece che come quarto pulsante. `EngineSettingsStore` (`engine-storage`) salva e rilegge i sei campi con DataStore
e un valore salvato che non nomina piu' niente (una voce di enum tolta da un aggiornamento) torna al default invece di lanciare.
Con i valori di serie dei quattro campi di F10.8 il tema e' quello di prima, al bit.

**Cambiare il tema non ricompone l'app (F8.82).** Qualunque campo cambi (chiaro e scuro, accento, vetro, grandezza del
testo, contrasto), `FluidTheme` cambia solo i colori e i valori che fornisce: il contenuto resta lo stesso, con tutto il suo
stato, e un menu, un foglio o un avviso aperto **resta aperto** e cambia colori sul posto, come in iOS quando cambia
l'aspetto. Fino alla F8.82, quando il vetro o il testo passavano da «di serie» a «scelto» o indietro (Pampa Store che arriva
o se ne va), il tema ricomponeva da capo tutta l'app: sul Tab S9 il menu dell'avatar di Pampa Mail si chiudeva da solo
disinstallando lo Store. Prova: `F8p82ThemeChangeModalsTest` (galleria).

**L'aspetto comune di Pampa Store (F10.8).** Con `engine-account` fra le dipendenze, `EngineSettingsStore.settings` mette
sopra le impostazioni dell'app quelle comuni dello Store (`EngineSharedAppearance`, trovata con `ServiceLoader`): per ogni
campo **l'eccezione dell'app, poi il tema comune, poi il valore dell'app** (`EngineAppearanceLayer.applyTo`). Le
impostazioni dell'app sole sono `ownSettings`. Senza Store `settings` e' quello di sempre.

**L'eccezione locale (F8.78, M-92 di Pampa Mail, D-81).** Con lo Store, toccare tema, accento o vetro nella sezione Aspetto
dell'app cambia **solo quell'app**: `EngineSettingsStore.updateFromApp(shown, next)` scrive il valore nelle impostazioni
dell'app e segna la voce come **eccezione locale** (`EngineAppearanceItem`, nel file dell'engine), che vince sullo Store; le
voci non toccate seguono lo Store; `followShared()` le toglie («Torna a seguire Pampa Store»). Lo Store non si apre e non si
scrive. La regola completa, voce per voce: **eccezione locale, poi eccezione dell'app nello Store, poi tema comune, poi valori
dell'app** (`EngineLocalAppearance.shown`). `settings` e `lastKnown()` hanno già le eccezioni: dal primo fotogramma il tema è
quello giusto, senza lavoro in più all'avvio. `appearanceOrigin` dice alla sezione chi decide ogni voce. Come cablarla:
[impostazioni.md](impostazioni.md), «Con Pampa Store». `setSharedException` (l'eccezione tenuta nello Store, F10.8) resta per
chi la scrive apposta. L'accento comune arriva come colore `#rrggbb`. Dalla F8.91c il tema confronta quel colore
con i preset e con il marchio effettivo dell'app. Cerca prima un colore esatto, in chiaro o in scuro. Poi cerca il più
vicino in RGB fra i colori in chiaro. A parità vince il preset. Da F8.91d i colori dell'Iris di serie e quelli del vecchio
Indaco selezionano tutti Iris. I colori dello Store che prima erano più vicini al preset Indaco confluiscono nello stesso
pallino. Se il marchio dell'app è già Iris, come in Mail, vale la sua palette. Vedi [Account Pampa](../moduli/account.md).
Per un'app con un suo store basta mappare. La traduzione fra quello che mostra una pagina «Aspetto» e questi campi (`AMOLED`
= «Scuro» + nero, `DYNAMIC` senza supporto = marchio) e' **in** `FluidAppearance`, descritta in
[impostazioni.md](impostazioni.md): non riscriverla.

## Direct Boot: cosa sì e cosa no

Un componente che parte **prima del primo sblocco dopo l'accensione** (una tastiera marcata `directBootAware`, R38 ·
K-08, la domanda di Fluid Keyboard) vede solo la **memoria protetta dal dispositivo** (DE,
`createDeviceProtectedStorageContext()`). La memoria normale dell'app (CE: `filesDir`, `noBackupFilesDir`, `cacheDir`,
le `SharedPreferences`, i DataStore e i database di un `Context` normale) non c'è ancora: `getSharedPreferences` lancia
`IllegalStateException`, un file che c'è sembra mancare (`exists()` falso), le scritture falliscono. Lo si sa con
`UserManager.isUserUnlocked()`.

**Una trappola per tutti:** quasi ogni API dell'engine prende un `Context` e usa il suo `applicationContext`, che è
l'`Application`, cioè la memoria normale anche se si è passato un contesto DE. Passare un contesto DE non sposta niente:
servono le API che lo dicono (`FluidLab.create(…, deviceProtected = true)`).

Per la tastiera **minima** (lettere e numeri, senza apprendimento, senza Aria, senza appunti):

| modulo / API | verdetto | perché, in una riga |
|---|---|---|
| **`engine-foundation`** | | |
| `EngineSettings`, `ThemeMode`, `AccentMode`, `EngineHapticsStrength` | **sicuro** | classi pure, niente memoria |
| `FluidLanguage.of(context)`, `FluidFormat`, `FluidDates`, `FluidUnits` | **sicuro** | risorse e ICU di sistema |
| `FluidFirstUseMemory.inMemory()` | **sicuro** | in memoria |
| `FluidLab.create(context, esperimenti, deviceProtected = true)` (R38) | **sicuro** | le scelte nelle preferenze della memoria protetta dell'app |
| `FluidLab.create(context, esperimenti)` (di serie) | **non sicuro** | `getSharedPreferences` della memoria normale: `IllegalStateException` |
| **`engine-ui`** | | |
| `FluidTheme` (con `EngineSettings` passate dall'app) | **sicuro con accorgimenti** | non legge niente; le impostazioni le legge l'app dalla memoria protetta (non `EngineSettingsStore`, che sta nella memoria normale) |
| `FluidGlassResources`, `GlassStartup`, `ObserveGlassWindow` | **sicuro** (R38) | il segno dell'OOM sta nella memoria protetta: né la prima lettura né la scrittura toccano la memoria normale |
| `InitializationProvider` (App Startup) | **sicuro con accorgimenti** | non marcarlo `directBootAware`: `FluidGlassResources` nasce al primo uso; gli altri inizializzatori AndroidX vanno visti nel manifest unito dell'app |
| vibrazioni (`fluidHapticsFor`), `FluidArrivingText`, `FluidTextMotion`, font Inter, shader del vetro | **sicuro** | servizi di sistema, Compose, costanti, risorse dell'APK, stringhe AGSL |
| `FluidShareFileProvider`, `FluidShareFiles`, `FluidPdf`, stampa | **non sicuro** | la cache della memoria normale |
| `FluidShareTargets` (foglio di condivisione), `FluidFirstFrameHints` | **non sicuro** | `getSharedPreferences` della memoria normale |
| **`engine-ai-ui`** | | |
| la Perla (`AriaPearl`), `FluidAssistantHalo`, `FluidHaloField`, `FluidAssistantFieldGlow` | **sicuro** | solo disegno; il modulo però porta nell'APK anche `engine-ai` e `engine-vault` |
| pagine delle impostazioni e della memoria dell'IA, `FluidAiKeySetup` | **non sicuro** | DataStore e Keystore dell'app |
| **`engine-ai-bridge`** | | |
| `AiAssistClient`, `AiToolClient` (crearli) | **sicuro** | niente memoria al costruttore |
| `AiAssistClient.check()`, `ask()`, `start()` | **sicuro con accorgimenti** | da bloccato PampAI non si vede: un esito «non c'è» o un errore, non un crash; va gestito |
| allegati e dettatura (`AiAssistAttachments`, `AiAssistDictationAudio`) | **non sicuro** | file nella memoria normale |
| **`engine-vault`** | | |
| `FluidVault.get(context)`, `vault.section()` | **sicuro** (solo crearli) | nessun accesso al disco: la cartella si chiede al primo uso (R38) |
| valori, file, DataStore, `seal`/`open`, `unlock`, `reset` | **non disponibile, senza danni** (R38) | `VaultException.UserLocked` prima di guardare la scheda: nessuna chiave creata o tolta, dopo lo sblocco i dati ci sono |
| `VaultAccess.Biometric` | **non disponibile** (per scelta) | serve un dialogo |
| `FluidKeystoreKey.android(alias, context)` | **non disponibile, senza danni** (R38) | `seal` e `open` danno `UserLocked` senza chiedere niente al Keystore |
| `FluidKeystoreKey(alias, keystore)` senza `Context` (anche `KeystoreCipher` di `engine-ai`) | **da non usare** | non sa se il telefono è bloccato: come risponda il Keystore a quell'ora non è verificato |

Quello che fa l'app (l'engine non lo può fare per lei):

1. `directBootAware="true"` **solo sul servizio** (e su una sua pagina leggera, se serve), mai sull'`<application>` né
   sull'`InitializationProvider`.
2. Le impostazioni che servono a disegnare i tasti (tema, lingua, aptica) in una copia nelle preferenze della memoria
   protetta; `EngineSettings` si costruisce da lì.
3. Un controllo solo all'ingresso, `UserManager.isUserUnlocked()`: da falso, «modo minimo» (niente cassaforte, niente
   Laboratorio della memoria normale, niente foglio di condivisione, niente file).
4. Dopo lo sblocco (`ACTION_USER_UNLOCKED`) riaccendere quello che si era spento.
5. Provarlo sul telefono vero: riavviato e **mai sbloccato**. Il Keystore a quell'ora, gli inizializzatori AndroidX del
   manifest unito e PampAI che non si vede non si provano sul computer.

Le prove: `R38K08GlassSignalsTest` (`engine-ui`, la prima lettura e la scrittura del segno senza toccare la memoria
normale), `R38K08LabTest` (`engine-foundation`), `R38K08VaultLockedTest` (`engine-vault`). La cassaforte da bloccata:
[vault.md](../moduli/vault.md), «Direct Boot: cosa sì e cosa no».

## Le superfici e i pezzi di contenuto (`FluidComponents.kt`)

**Cos'e'.** Il file non «ridefinisce componenti Material»: l'unico modo in cui il tema ridefinisce Material e' passare
`colorScheme`, `motionScheme`, `shapes` e `typography` a `MaterialTheme` (quindi uno `Switch`, un `Chip` o un `AlertDialog` Material
presi nudi prendono colori, molle, angoli e carattere dell'engine). `FluidComponents.kt` contiene invece i **componenti Fluid di
contenuto**, costruiti su pochi mattoni Material (`Surface`, `ListItem`, `HorizontalDivider`) e, in coda, i **vecchi nomi** che
prima erano wrapper di Material e oggi sono deprecati e delegano. Tutti sono nel pacchetto `dev.antigravity.fluidengine.ui.theme`
(i controlli, `FluidButton`, `FluidChip`… stanno in `ui.fluid`).

**La regola del vetro, che questi componenti applicano.** `glass = true` e' una **richiesta**, non un'istruzione: ha effetto solo
dove `FluidScreen(ambient = …)` ha registrato un canvas (`LocalFluidCanvasBackdrop`) **e** c'e' `RenderEffect` (API 31+); senza,
il componente disegna la superficie opaca di sempre. Per questo `glass = true` si puo' aggiungere ovunque. Il vetro va sul
**contenitore, mai sulla riga**: un gruppo di dodici righe e' un nodo, non dodici (ogni pannello costa una registrazione di layer e
una catena di `RenderEffect` sulla sua area). Testo e icone sopra il vetro restano opachi. Se il fondale e' gia' un pannello (foglio,
pop-up), il contenuto diventa **vetro impilato** (`stackedContentTint`/`stackedContentOptics`).

### FluidCard

**Cos'e'.** La card di contenuto: angolo `FluidRadius.Card`, `surfaceContainerLow` (`surfaceContainerHigh` se `highlighted`),
padding 16 dp, colonna con 10 dp fra i figli. Non e' `Card` di Material: niente elevazione.

```kotlin
FluidCard(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  onClick: (() -> Unit)? = null,
  animateContent: Boolean = true,
  animatePress: Boolean = true,
  glass: Boolean = false,
  enabled: Boolean = true,
  sampleOnce: Boolean = true,
  resampleIntervalMillis: Long = 0L,
  content: @Composable ColumnScope.() -> Unit,
)
```

**Uso.**

```kotlin
FluidCard(highlighted = true, onClick = { /* apri */ }) {
  Text("Titolo", style = MaterialTheme.typography.titleMedium)
  Text("Una frase che spiega.", color = MaterialTheme.colorScheme.onSurfaceVariant)
}
```

**Comportamento.**

- Con `onClick` cede sotto il dito (`fluidPressable`, scala 0,974 se `animatePress`); senza, non e' un bersaglio.
- `animateContent` fa crescere/rimpicciolire l'altezza con la molla `FluidMotion.intSize()` quando il contenuto cambia.
- `highlighted` su vetro **sopravvive come velo** (`surfaceContainerHigh` al 28%), non come riempimento: una card in evidenza che
  diventasse opaca sarebbe l'unica della pagina fatta di un altro materiale e si leggerebbe come un errore.
- `enabled = false` (3.0.1): la card non risponde e il **contenuto** sfuma a metà (alfa 0,5), non la card: un alfa sul vetro farebbe
  sfumare anche cio' che il vetro rifrange. Per TalkBack e' «disattivato». Si spegne senza un fotogramma vuoto (F8.85,
  [`controlli.md`](controlli.md), «Stato disattivato»).
- `sampleOnce` / `resampleIntervalMillis` (3.0.4) sono i controlli del vetro di livello piu' basso: campiona il fondale **una
  volta** e tiene la cattura finche' la card si muove (di serie, perche' il fondale di una pagina e' una lavata ferma); `false` per una card sopra un fondale
  che cambia da solo (canvas animato, immagine che scorre), altrimenti porta in giro una cattura vecchia.

**Trappole.** Il rischio e' `glass = true` su molte card in una lista che scorre: una registrazione ciascuna (per le liste lunghe
`FluidListGroup` o `fluidGlassGroups`). Su un fondale animato, ricordati `sampleOnce = false`.

**Non usarla quando.** Una riga di lista (usa `FluidListRow` in un `FluidListGroup`) o un numero con un'etichetta (`FluidMetricTile`).

### FluidListGroup, FluidListDivider, FluidListRow

**Cos'e'.** Il trio della **lista raggruppata** (stile iOS inset-grouped): un contenitore con angolo `FluidRadius.Group`, righe che lo
condividono, un separatore rientrato.

```kotlin
FluidListGroup(modifier = Modifier, glass = false, segment = FluidGroupSegment.Whole) { /* righe */ }

FluidListRow(
  title: String, subtitle: String,
  eyebrow: String? = null, meta: String? = null,
  tone: FluidTone = FluidTone.Neutral,
  badge: (@Composable () -> Unit)? = null,
  labels: (@Composable () -> Unit)? = null,
  titleMaxLines: Int = Int.MAX_VALUE,
  leading: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onLongClick: (() -> Unit)? = null,
  contextActions: (() -> List<FluidContextAction>)? = null,
  selected: Boolean = false,
  disclosure: Boolean = true,
  leadingTile: Boolean = true,
  subtitleMaxLines: Int = Int.MAX_VALUE,
  customActions: List<CustomAccessibilityAction> = emptyList(),   // 3.1.0: azioni di TalkBack sul nodo della riga
  /* animatePress, animateContent: vedi api/tema.md */
)
```

Esiste anche l'overload con `title: AnnotatedString` (stili propri nel titolo, per esempio le parole cambiate dall'ultima volta);
quello con `String` delega a lui. Tutti i parametri: [`../api/tema.md`](../api/tema.md).

**Uso** (schema della galleria):

```kotlin
FluidListGroup(glass = true) {
  FluidListRow(
    title = "Conferma semplice",
    subtitle = "Foglio dal basso con icona, frase e due tasti.",
    tone = FluidTone.Primary,
    leading = { Icon(Icons.Rounded.Speed, contentDescription = null) },
    onClick = { /* … */ },
  )
  FluidListDivider()
  FluidListRow(title = "Archivio", subtitle = "Restano", disclosure = false)
}
```

**Comportamento (la riga).**

- **Un nodo semantico solo**, per costruzione. Il `ListItem` di Material fonde da se' la propria semantica e Compose non fonde dentro
  un nodo che fonde un figlio che a sua volta fonde: con un `clickable` su un contenitore la riga erano **due nodi** (uno col clic e
  senza nome, uno col nome e senza clic). Qui il modificatore (clic, ruolo, stato, velo) sta sul `ListItem` stesso, dove nome
  (titolo, sottotitolo, pillole, badge), ruolo, stato e clic coesistono. `Role.Button` solo se c'e' `onClick`: senza e' una etichetta.
- **Layout dei testi**: `eyebrow` (sopra, nel colore del tono, `labelMedium`), `title` (`titleMedium` SemiBold), `subtitle`
  (`bodyMedium`, `onSurfaceVariant`), `meta` (`bodySmall`). Un `subtitle` vuoto **e** un `meta` vuoto non riservano la riga di sostegno
  (altrimenti una voce con solo titolo sembrerebbe avere un buco sotto).
- **`leading`** sta nella `FluidToneTile` del `tone`; con `leadingTile = false` sta com'e' e il colore lo sceglie l'app con una
  `FluidToneTile` sua (un colore per cartella, per conto) (3.0).
- **A destra**: `badge` (un valore, un interruttore; prende la sua larghezza per primo, tienilo stretto) e, se c'e' `onClick` e
  `disclosure`, la chevron (18 dp, `onSurfaceVariant` al 55%). `disclosure = false` in un elenco+dettaglio: la riga sceglie cosa
  mostrare accanto, non apre una pagina.
- **`labels`** (pillole di stato) sta accanto al titolo se c'e' posto e **sotto** se ruberebbe la riga: accanto quando il titolo ci sta
  intero su una riga nello spazio che resta, o quando le etichette prendono al massimo **un quarto** della larghezza
  (`FluidRowLabelsMaxShare`); altrimenti sotto. Il quarto e' misurato su un tablet a tre colonne: con i quattro decimi di prima il
  titolo restava una striscia di due parole per riga. Allineate alla prima linea di base del titolo, non centrate sul blocco.
- **`selected`**: velo dell'accento (12%) dietro la riga, come la barra laterale; serve nello schermo largo dove l'elenco resta
  visibile accanto al dettaglio (`FluidListDetailScaffold`).
- **Pressione**: la riga **vira di tinta**, non scala (`fluidRowPressable`): rimpicciolire una riga di una pila rompe la sagoma del
  gruppo. Il tono sta sulla piastrella e sull'eyebrow, **mai sullo sfondo della riga**: tingerlo trasformava un gruppo ordinato in un
  patchwork di blocchi colorati.
- **`contextActions`** (lambda che restituisce `FluidContextAction`): la riga registra la propria immagine, si solleva dalla pagina
  sfocata e appende il menu; **un parametro solo e' tutta l'iscrizione**. Un click lungo suona `Open` se il menu si apre (e il dito
  passa al menu: si sceglie trascinando e rilasciando), altrimenti `GestureStart` e poi `onLongClick`. Preferiscilo a `onLongClick`
  da solo: un click lungo che fa una sola cosa senza dirlo non lo scopre nessuno.
- **Gruppo**: `Surface` con `surfaceContainerLow` (trasparente su vetro), `Surface` ritaglia gia' sull'angolo (un secondo clip
  creava un layer offscreen enorme per tutto il gruppo, e costava in liste lunghe di catalogo). `FluidListDivider` e' una
  `HorizontalDivider` da 0,5 dp, 10% di `onSurface`, rientrata di 16 dp (comincia dove comincia il testo).
- **`FluidGroupSegment`** (`Whole`/`First`/`Middle`/`Last`) esiste per **tagliare una lista lunga in piu' pannelli**: un pannello e' un
  `GraphicsLayer`, e oltre il tetto di texture la registrazione torna vuota e il pannello disegna **nero**. `fluidGlassGroups` (famiglia
  contenuto) lo usa da solo; un lato aperto non ha angoli tondi e viene **ritagliato di `FluidGroupOpenEdge` = 2 dp** per togliere di mezzo
  il bordo speculare del vetro (due bordi a filo mettevano una banda bianca di sei pixel); chi taglia sovrappone i pezzi di 2 dp.

**Trappole.**

- **Non passare `segment` se non sei il codice che taglia**: un gruppo con due angoli tondi sembrera' rotto il giorno in cui la lista
  sopra o sotto cambia lunghezza.
- **`FluidListRow` non e' un pulsante con un bordo**: `badge` + chevron + `labels` si litigano la riga stretta; per piu' di una pillola
  usa `labels`, non `badge`.
- Il titolo ha `maxLines` infinito di serie: una riga con titolo lungo cresce; `titleMaxLines`/`subtitleMaxLines` mettono i puntini
  (il testo intero vive nel dettaglio).
- Il `ListItem` di Material ha gia' 16 dp di margine orizzontale e 56 dp di altezza minima: in un gruppo di sole etichette
  l'altezza non scende sotto quella.

**Non usarli quando.** Righe di impostazioni con interruttore o scelta (`FluidToggleRow`, `FluidChoiceRow`, famiglia controlli: la riga *e'*
l'interruttore, un bersaglio solo) o righe di riordino (`fluidReorderable`).

**Versione.** `FluidGroupSegment` dalla 1.9.11 (un primo tentativo fu ritirato nella 1.9.8: un pannello con angoli misti disegnava
due sagome e il bordo speculare restava staccato); `FluidGroupOpenEdge` e' il rimedio al bordo doppio. `leadingTile` 3.0;
`subtitleMaxLines` 3.0.1; con la 3.0 `contextActions` solleva la riga e fa crescere il pannello accanto a lei.

### FluidToneTile

**Cos'e'.** Il quadrato arrotondato e colmo in cui sta l'icona in testa a una riga. Dalla 3.0 e' **pubblica** (era `ToneIconTile`,
privata): le app la riscrivevano a 30 dp con un velo diverso e i colori del tono mappati a mano.

```kotlin
FluidToneTile(tone = FluidTone.Success) { Icon(Icons.Rounded.Folder, contentDescription = null) }
FluidToneTile(color = Color(0xFFE91E63)) { Icon(Icons.Rounded.Mic, contentDescription = null) }
FluidToneTile(color = Color(0xFF3949AB), veil = Color(0xFF3949AB).copy(alpha = 0.30f), size = 48.dp) { /* … */ }
```

**Comportamento.** Lato di serie `FluidToneTileSize` = 32 dp; il contenuto sta in **19 dp al centro**; angolo `FluidRadius.Small`
(10 dp a 32) e contenuto **scalano col lato** (un 10 dp fisso su una piastrella da 56 e' un quadrato). Il velo e' il colore al 16% (costante
interna); `veil` separato perche' non sempre coincide col colore (un riempimento e un inchiostro scelti per leggersi l'uno
sull'altro: il 16% dell'inchiostro non e' il suo riempimento). Il contenuto riceve `LocalContentColor` = colore.

**Non usarla quando.** Un'icona senza riquadro in una barra (`FluidBarAction`) o un indicatore di stato (`FluidStatusBadge`).

### FluidInlineMessage

**Cos'e'.** Un messaggio dentro la pagina: una frase, se serve un titolo, e se serve qualcosa da toccare. E' una `FluidCard(highlighted = tone != Neutral)`.

```kotlin
FluidInlineMessage(
  message: String, modifier: Modifier = Modifier,
  title: String? = null, tone: FluidTone = FluidTone.Info,
  onDismiss: (() -> Unit)? = null, onClick: (() -> Unit)? = null,
  action: String? = null, leading: (@Composable () -> Unit)? = null, glass: Boolean = false,
  statusIcon: Boolean = true,   // R39 · M-153
)
```

**Comportamento.**

- **L'icona di serie del tono** (R39 · M-153). Senza `leading`, il messaggio mette davanti un'icona nella piastrella del tono:
  `Info` → informazione, `Warning` → avviso, `Danger` → errore, `Success` → spunta; `Neutral` e `Primary` nessuna. TalkBack legge il
  **nome del tono** («Informazione», «Avviso», «Errore», «Successo») prima del titolo e della frase: un errore non si distingue piu'
  da un avviso solo per il colore. I nomi sono le parole del componente (`FluidToneStrings`: `values/` e `values-it/` come
  `fluid_tones.xml`, `of(lingua)`, **non** `FluidLabels`). **Cambia a vista** per ogni `FluidInlineMessage` che non passa `leading`
  (il tono di serie e' `Info`, che ora ha l'icona): chi vuole il messaggio com'era passa `statusIcon = false`; chi passa `leading` vede
  quello che passa, come prima.
- Con `onClick` **tutto il messaggio e' un bersaglio** (cede sotto il dito, ruolo pulsante, chevron a destra): un avviso toccabile
  senza un segno e' una promessa che nessuno scopre. `action` («Apri le impostazioni») e' una riga nel colore del tono, e **conta solo con
  `onClick`**: da sola sarebbe una riga di testo che finge di essere cliccabile.
- `onDismiss` sostituisce la chevron (un messaggio che si puo' chiudere e toccare tiene la chiusura: l'azione che non si puo' sbagliare);
  la X ha il nome `LocalFluidLabels.hide` («Nascondi»).
- **Senza `title` si vede solo la frase** (R4, scelta di Alessio del 27/11/2026), come gli avvisi in linea delle Impostazioni di
  iOS: l'icona, la chevron e la X stanno al centro della frase. Prima compariva la parola di ripiego «Messaggio», che non
  diceva niente: dove serve un titolo lo si scrive.
- `leading` e' una `FluidToneTile` del tono (distingue un avviso da un errore senza leggere); `glass` come `FluidCard` (3.0.1, era
  l'unico gruppo opaco di una pagina di vetro).

### Sincronizzazione: FluidSyncIndicator, FluidSyncNotice, FluidSyncAction, `SyncStatus.lastSyncLabel`

**Cos'e'.** Lo stato dell'ultimo aggiornamento dati (`SyncStatus` di `engine-foundation`) in tre gradi di volume: un glifo nella barra
(`FluidSyncIndicator`), una frase sulla pagina (`FluidSyncNotice`), il glifo toccabile con la spiegazione dietro (`FluidSyncAction`).

**Il perche'.** Un pallino colorato accanto al titolo grande non significa niente senza la vista dei colori, e finisce **sotto** il
titolo appena questo viaggia al centro della barra. Un rosso che non si puo' interrogare «e' una voce, non uno stato».

**Comportamento.**

- **Tono** (stesso per i tre): se c'e' `notice` → `Info`; `IDLE` → `Warning` se mai completata, altrimenti `Success`; `SYNCING` →
  `Info`; `PARTIAL` → `Warning`; **`OFFLINE` → `Neutral`** (F8.20: senza rete non e' un guasto, le modifiche aspettano e partono da
  sole); `ERROR` → `Danger`. Un anno che la fonte non ha ancora aperto non e' un guasto: nessuno puo' ripararlo e riportarlo in rosso
  come una sessione scaduta insegna a ignorare il rosso.
- **Offline con modifiche in attesa** (F8.20): con `SyncStatus.pending > 0` il nome dell'indicatore e il titolo dell'avviso dicono
  «Offline · 3 modifiche in attesa» (`FluidSyncStrings.offlinePending` col segnaposto `%1$d`, e `offlinePendingOne`; il numero in cifre latine anche su un telefono in arabo, R2); l'avviso ha la nuvola sbarrata invece del punto esclamativo.
  Per dirlo sopra il contenuto, con il ritorno in linea, c'e' la capsula della rete (`FluidConnectionCapsule`,
  [elementi-dinamici.md](elementi-dinamici.md)).
- **Glifo** di `FluidSyncIndicator` (26 dp): `notice` → `Info`; `SYNCING` → `FluidSpinner` da 14 dp; `OFFLINE` → nuvola barrata (13 dp);
  `ERROR`/`PARTIAL` → punto esclamativo (13 dp); `IDLE` → un punto (8 dp, 7 se mai completata). **Forma e colore**: dice quale delle quattro
  cose succede anche a chi non distingue i colori. Il nome per TalkBack e' la frase di `FluidLabels.sync`.
- **Nella barra e' un tasto di vetro** (3.0): `glassControlSurface` sul fondale della barra con il tono nel materiale al **55%**
  (`SyncIndicatorToneShare`: il vetro resta vetro, il glifo sopra resta leggibile). Fuori da una barra, o senza `RenderEffect` (API <31), e' il
  cerchio colorato di prima.
- **`FluidSyncNotice`**: non disegna niente se `noticeMessage()` e' nullo (`SYNCING`, oppure `message` vuoto). Il titolo e' `notice`
  (o «Nessuna connessione» / «Aggiornamento non riuscito» / «Dati non disponibili»); il **retry compare solo per i fallimenti che
  ritentare puo' risolvere** (`PARTIAL`, `ERROR`, `OFFLINE`) **e solo se passi `onRetry`**. Con `notice` si dice la frase della fonte piu' una guida su cosa
  si puo' fare («ritentare darebbe la stessa risposta»).
- **`FluidSyncAction`**: il dettaglio si apre come **foglio di vetro dentro la composizione** (`FluidGlassModalPortal`, variante a
  `item`: il pannello esce intero col testo che aveva) **se c'e' un `FluidGlassModalHost` alla radice**; senza, il foglio di piattaforma
  (`FluidSheet`, deprecato). L'app non aggiunge niente per l'uno o l'altro: aggiornare l'engine basta. Il dettaglio dice quando, il
  messaggio, le sezioni non arrivate e «Riprova adesso». **«Tutti i dati risultano aggiornati» solo dopo un aggiornamento riuscito**
  (F8.40, richiesta M-05 di Pampa Mail): `IDLE`, almeno una volta completato, senza messaggio e senza sezioni mancanti. Prima bastava
  non avere un messaggio, e la frase compariva anche offline, a meta', in errore e quando non si era mai aggiornato. Il messaggio
  del dettaglio offline ha il tono `Neutral` come l'indicatore e l'avviso, non piu' il rosso di `Danger`.
- **Nella barra dichiarata** (4.0, F8.67, richiesta M-72 di Pampa Mail): `toolbar { sync(status, onRetry) }` è
  l'indicatore come elemento della barra, col bersaglio di 48 dp, il nome dello stato per TalkBack e lo stesso dettaglio
  di `FluidSyncAction` (anche dal menu «Altro»); vedi [toolbar.md](toolbar.md). Un `FluidSyncAction` dentro un `item`
  senza nome, tocco e menu ora si legge e si tocca anche lui: la barra non ne cancella più la semantica.
- **`FluidSyncDetailsSheet(status, onDismiss, onRetry)`** (4.0, F8.67): il foglio del dettaglio da solo, aperto finché
  `status` non è null, per chi disegna l'indicatore da sé (Pampa Mail ne aveva una copia). È lo stesso di
  `FluidSyncAction` e di `sync` della barra: vetro dell'host dei modali o foglio di piattaforma, «Riprova adesso» con
  `onRetry` (chiude e poi la chiama), uscita intera col testo che aveva.
- **Gli allineamenti del dettaglio** (4.0, F8.67, richiesta M-77 di Pampa Mail), come nei fogli di iOS: il titolo e la riga
  «Aggiornato …» sono un'**intestazione centrata** (il sottotitolo sotto il titolo); la scheda del messaggio sta a 20 dp
  dai bordi col contenuto a 36, e le frasi sotto di lei («Non aggiornate: …», l'anno non aperto, «Tutti i dati risultano
  aggiornati») partono **dal bordo del contenuto della scheda**, come le note sotto una sezione: la piastrella del tono
  se c'è (R39, M-153: il testo della scheda comincia dopo, a 80 dp), il testo se non c'è. «Riprova adesso» è largo
  quanto la scheda. Prima la riga «Aggiornato …» e quelle frasi stavano a 20 dp, sotto un titolo centrato e 16 dp prima
  del testo della scheda. Lo misura `F8p67SyncDetailsAlignmentTest` (sample: dove il testo è disegnato davvero).
- **`SyncStatus.lastSyncLabel(now, strings, locale)`**: `SYNCING` → «in corso»; mai → «Mai aggiornato»; sotto il minuto «adesso»; sotto l'ora «N min fa»;
  sotto il giorno «N h fa»; poi la data nel fuso del telefono: in italiano `dd/MM HH:mm` («24/11 14:32», come sempre), nelle altre lingue la data e
  l'ora brevi della Locale («11/24/26, 2:32 PM» in en-US; F8.53, M-63 di Pampa Mail: prima `dd/MM HH:mm` anche in inglese). Le frasi vengono da
  `FluidSyncStrings` (vedi [impostazioni.md](impostazioni.md)); di serie quelle della lingua del processo, e i componenti passano
  `LocalFluidLabels.current.sync` e `fluidFormatLocale()`.

**Trappole.**

- **`notice` non basta per `FluidSyncNotice`**: serve anche `message` (la card disegna `notice` come titolo e `message` come corpo): con solo
  `notice` l'indicatore dice «info» e la card non compare. Controlla con `noticeMessage()`: esiste apposta, perche' un item che non
  disegna niente prende comunque la sua parte di spaziatura dell'arrangiamento (un buco in cima alla pagina senza spiegazione).
- Due frasi di `FluidSyncStrings` (`noticeGuidance`, `yearNotOpen`) parlano del dominio dell'app da cui l'engine e' nato: un'app con
  un'altra fonte le riscrive.
- `FluidSyncAction` come tasto non e' dentro un `fluidPressable` di vetro se non c'e' `LocalGlassBackdrop`: fuori da una barra e'
  un cerchio pieno che cresce (`ExpandRound`).

### Piccoli pezzi

| componente | cosa fa e cosa non dice il nome |
|---|---|
| `FluidStatusBadge(label, color)` (3.1.0) | la stessa pillola in un **colore qualunque** (l'etichetta scelta dall'utente, la cartella): il fondo e' il colore pieno composto sulla superficie e **il testo lo sceglie il contrasto** (almeno 4,5:1: il quasi-nero o il quasi-bianco, e nei grigi medi nero o bianco puri). Vedi [`contenuto-righe-liste.md`](contenuto-righe-liste.md) |
| `FluidStatusBadge(label, tone)` | pillola `FluidCapsuleShape`, `labelMedium` SemiBold, padding 10×4, **una riga**. Non e' un chip disabilitato: il chip e' un controllo e uno spento e' disegnato per sembrare non disponibile, segnale sbagliato per un'etichetta mai pensata per essere toccata |
| `FluidMetricTile(label, value, detail, tone, onClick, glass)` | etichetta in maiuscolo + valore `headlineSmall` + dettaglio; contenitore del **tono** (su vetro al 34%, perche' una tessera `Warning` resti riconoscibile e non diventi lo stesso pannello delle vicine); angolo `Card`; con `onClick` scala 0,968; l'altezza anima con la molla |
| `FluidStatChip(label, value)` | etichetta in maiuscolo nell'accento (dalla R7-C3 portato a 4,5:1 sul fondo dove serve: il Blu in scuro, l'Arancio e il Verde in chiaro) + valore `titleLarge`, su `surfaceContainerHigh`, angolo `Card` (non e' un chip interattivo: nome storico) |
| `FluidEditorialCard(color, contentColor)` | **un riempimento, non una card**: niente elevazione (e' un'idea di Material: un'ombra sotto ogni blocco e una tinta per profondita' fanno sembrare le schermate una pila di lastre); angolo `Group`, padding 20, 12 dp fra i figli; fornisce `LocalContentColor`, e dalla R7-C3 il suo fondo ai testi in accento dell'engine che contiene (`FluidAccentLabel`, l'occhiello di `FluidSectionTitle`), che ci si leggono a 4,5:1 anche con `color = surfaceContainerHighest` |
| `FluidMiniChart(points, color, fillAlpha, threshold)` | grafico a linea in un `Canvas` **alto 136 dp** (il `modifier` del chiamante vince perche' e' applicato dopo); cinque righe guida, linea 2,5 dp, punti da 4 dp, soglia opzionale; **la scala parte da 0 e arriva ad almeno 1** (`max(maxPoint, 1)`): una serie in 0,2…0,4 appare piatta in basso |
| `FluidSectionTitle(eyebrow, title)` / `FluidAccentLabel(text)` | `eyebrow` maiuscolo in accento (`labelLarge` Bold) sopra un titolo `titleLarge`; `FluidAccentLabel` e' solo l'etichetta. Dentro una `FluidEditorialCard` l'accento e' portato a 4,5:1 sul fondo della card (R7-C3); sulla pagina e' `primary`. Apre una sezione *di pagina*; per la didascalia quieta sopra un gruppo e' `FluidSectionHeader` (famiglia contenuto) |
| `FluidPillTabs(options, selected, onSelect)` | **e' un `FluidSegmentedControl`** con le etichette uguali alle opzioni: il nome resta perche' e' quello che le app chiamano. Era una pastiglia con un'ombra sotto, la sola superficie a fingere il rilievo; ora il segmento scelto e' *visto attraverso* il vetro ed e' trascinabile |
| `FluidEmptyState(title, detail, actionLabel, onAction, modifier, illustration)` (3.1.0) | lo stesso con un `FluidButton` tinto sotto il testo (alto almeno 48 dp, a capo a testo grande): un **overload** perche' l'ultimo parametro e' una lambda e non deve finire su un `onAction` |
| `FluidEmptyState(title, detail, illustration)` | dice **perche'** non c'e' niente e cosa si puo' fare. Senza illustrazione: allineato a sinistra come una riga; con (3.0): colonna centrata, 24 dp di aria, l'illustrazione in `onSurfaceVariant` e **muta per TalkBack** (decorazione). L'engine non puo' decidere cosa disegnare, ma da' un posto |
| `FluidLoading(color)` | un `FluidSpinner` da 24 dp |
| `FluidScreenSurface` (in `FluidTheme.kt`) | una `Surface` col colore `background` del tema: lo sfondo della finestra |

### Deprecati (restano per tutta la 3.x)

| nome vecchio | cosa e' adesso |
|---|---|
| `FluidTopHeader` | ancora una `LargeTopAppBar` di Material, senza vetro e col titolo che si ripiega nella barra invece che nella pagina. **Non delega.** → `FluidScreen`, o `FluidCollapsingTitle` + `FluidCollapsingTopBar` |
| `FluidQuickAction(label, onClick)` | delega a `FluidChip(selected = false, selectable = false)`: pillola quieta alta ≥ 48 dp, una riga sola (una `AssistChip` ne disegnava 32 in un bersaglio da 48). Per un'azione che deve spiccare: `FluidButton(style = Tinted)` |
| `FluidHeroCard` | **non delega**: una `Surface` col `MaterialTheme.shapes.extraLarge` (circolare) e un'icona di default da laureato (un'idea di dominio che l'engine non dovrebbe avere). → `FluidHero`, o `FluidCard(highlighted = true)` |
| `FluidListItem(title, subtitle, supporting, trailing)` | delega a `FluidListRow`: il vecchio `subtitle` e' l'`eyebrow`, `supporting` e' il `subtitle`, `trailing` e' il `badge` (e **sostituisce** la chevron: `disclosure = trailing == null`) |

## Cosa e' verificato dai test

- `FluidThemeColorSchemeTest.kt` (la classe dentro si chiama `AppThemeColorSchemeTest`): il colore dinamico conserva **ogni** coppia di
  sistema (le tre famiglie) e ricostruisce solo le superfici; le palette fisse tingono i contenitori e tengono **≥ 4,5:1** fra contenuto
  e sfondo; con il dinamico spento si ricade sul marchio; un preset **senza poli** tiene la derivazione storica *al bit*; un viola con
  poli tiene le tre famiglie distanti (distanza per canale, non solo disuguaglianza); un preset si risolve nella lista **iniettata**; il
  modo `AMOLED` ha lo sfondo `Color.Black`.
- `FluidListRowLabelsTest`: dove stanno le etichette di una riga (accanto, sotto, la soglia a un quarto con lo spazio compreso, etichette piu'
  larghe della riga sempre sotto).
- `FluidMatrixTest` (sample, Robolectric): una riga che apre qualcosa e' **un nodo** con nome, ruolo e stato; una senza `onClick` e'
  un'etichetta, non un pulsante.
- `FluidHostContentColorTest` (sample): il testo nei pannelli dei modali e nelle card ha il colore della superficie.
- `FluidSystemContrastTest`, `FluidVividColorsTest`, `FluidContrastTest`, `FluidFillContrastTest`: contrasto di sistema, coppie leggibili
  agli estremi dei gradienti, riempimenti ≥ 3:1.
- **Non verificato dai test**: com'e' il vetro (gli host dei test non hanno fondale), l'angolo continuo a occhio, il tracking dei caratteri, le
  barre di sistema su un telefono vero. `docs/10-coerenza.md` tiene le celle visive a «?» finche' qualcuno non le guarda in mano.

## Dove guardare

| percorso | cosa c'e' dentro |
|---|---|
| `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/theme/FluidTheme.kt` | `FluidTheme`, `AccentPreset`, `AccentPoles`, `fluidAccentPresets`, `FluidDefaultBrand`, la derivazione (`resolveFluidColorScheme`), `fluidColorScheme`, `FluidScreenSurface` |
| `…/ui/theme/FluidComponents.kt` | `FluidTone`, card, gruppo/riga/divisore, piastrella, messaggio, sincronizzazione, pezzi piccoli e deprecati |
| `…/ui/theme/FluidListRowHeadline.kt` | il titolo di una riga con le sue etichette (interno: la regola del quarto) |
| `…/ui/theme/Motion.kt` | `FluidMotionScheme` |
| `…/ui/theme/RouteMotion.kt` | (pagine) `FluidRouteMotion`, `FluidRouteMotionHost`, `MotionOrigin`, `RouteMotionSignals`: citato, non descritto qui |
| `…/ui/fluid/FluidShape.kt` | `ContinuousCornerShape`, `FluidCapsuleShape`, `FluidRadius` e il costruttore del path continuo |
| `…/ui/fluid/FluidType.kt` | `FluidFontFamily`, `FluidDisplayFontFamily`, `fluidTypography`, `FluidTextStyles`, il tracking |
| `engine-foundation/…/EngineSettings.kt` | `EngineSettings`, `ThemeMode`, `AccentMode` |
| `engine-storage/…/EngineStore.kt` | `EngineSettingsStore` (con le eccezioni locali di F8.78: `updateFromApp`, `followShared`, `appearanceOrigin`) |
| `engine-storage/…/EngineSharedAppearance.kt` | `EngineAppearanceLayer`, `EngineLocalAppearance` (F8.78), `EngineSharedAppearance` |
| `sample/…/GalleryActivity.kt`, `SettingsTab.kt` | il tema alla radice e la pagina che lo cambia dal vivo |
| `../api/tema.md` | tutte le firme di questa scheda |
