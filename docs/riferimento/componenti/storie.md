<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/storie.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Le storie: `FluidStories` (4.0, F8.99)

Il visore di storie: una serie di pagine a tutto schermo, **sopra tutto** (la tab bar e il mini player compresi), che vanno
avanti da sole o col dito, come le storie di Instagram, il Wrapped di Spotify o «Ricordi» di Foto. Generico: il primo caso è
il Wrapped di Fluidify (FY-10), ma serve anche alle novità di un'app, al riepilogo del mese, all'anno in Pampa. Sta in
`engine-ui` (`ui/fluid/FluidStories.kt`), con due pezzi che usa e che servono anche da soli: lo sfondo vivo coi **colori
dati** (FY-11, [prima-volta.md](prima-volta.md), «Colori dati») e il testo **«manifesto»** (FY-12, [tema.md](tema.md),
«Il manifesto»). Firme: [api/menu-modali.md](../api/menu-modali.md) e [api/tema.md](../api/tema.md) (generati).

**Modello mentale in una frase.** L'app dà le storie (le parole, il fondo, i colori, la frase per TalkBack); il visore dà
tutto il resto: le barre, i gesti, i tempi, Indietro, le barre di sistema, TalkBack, il movimento ridotto.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| una serie di pagine a tutto schermo che vanno avanti da sole (un riepilogo, le novità, un anno) | `FluidStories(visible, stories, onDismissRequest)` con una lista di `FluidStory` |
| i colori di ogni storia sotto le parole, che cambiano piano | niente: con `ground` e `accent` della storia il fondo è lo sfondo vivo in quei colori (FY-11) |
| un fondo mio (una foto, un video, una tinta piatta) | `FluidStory(background = { … })`: scorre con la storia e copre lo sfondo vivo |
| un tasto in fondo a una storia («Ascolta la canzone») | `FluidStory(footer = { … })`: resta raggiungibile da TalkBack |
| un tasto mio in cima («Muto») | `FluidStories(actions = { story -> … })`, accanto alla pausa |
| sapere quale storia si legge, se è in pausa o sotto il dito (la musica della storia) | `rememberFluidStoriesState()` e `state.index`, `state.paused`, `state.held`, `state.progress` |
| un numero enorme o un titolo da storia che non esce dallo schermo | `FluidManifestoText(…, style = FluidTextStyles.manifestoNumeric, maxLines = 1)` ([tema.md](tema.md)) |
| **non così**: un `Dialog` a tutta finestra con i gesti scritti a mano | il ripiego di Fluidify prima di F8.99: niente host, niente Indietro predittivo, niente pagina sotto nascosta a TalkBack |
| **non così**: `FluidGlassModalPortal(presentation = FullScreen)` | ha la sua barra e un corpo che scorre: è per un compito, non per le storie |
| sapere quando l'ultima storia è finita senza chiudere il visore (un «Rivedi», un riepilogo dopo) | `FluidStories(…, onFinished = { … })` (MG-06, R36): arriva **una volta sola**, la barra resta piena e il visore aperto; senza, le storie si chiudono con `onDismissRequest`. La firma con `onFinished` non ha valore di serie: si sceglie solo scrivendolo, e le chiamate di prima restano sulla firma della R35 |

## Uso

```kotlin
var open by rememberSaveable { mutableStateOf(false) }
val state = rememberFluidStoriesState()
val stories = remember(feed) {
  feed.map { s ->
    FluidStory(
      key = s.id,
      description = s.spoken,          // quello che TalkBack legge, intero
      durationMillis = 7_000,          // di serie FluidStoriesDefaults.DurationMillis
      ground = s.ground, accent = s.accent,
      footer = s.song?.let { song -> { SongPill(song) } },
    ) { StoryWords(s) }                // le parole: mute per TalkBack
  }
}
FluidStories(
  visible = open,
  stories = stories,
  onDismissRequest = { open = false },
  state = state,
  title = "Wrapped 2026",
  actions = { MuteButton() },
)
```

Va **tenuto in composizione** e aperto e chiuso con `visible`: con un `if (open) FluidStories(…)` l'uscita è un taglio
(la regola dei portali, [menu-modali.md](menu-modali.md), «La trappola»). Serve un `FluidGlassModalHost` in scope: senza
non si apre, come ogni portale.

## Come si comporta

- **Dove sta.** È una voce dell'host dei modali, come la pagina intera e il visore di immagini, ma **senza la sua pagina**
  (`immersive`: niente maniglia, barra, scorrimento, margini o angoli). Sta sopra la tab bar e il mini player perché l'host
  sta sopra di loro; dall'host prende Indietro (anche predittivo: la storia arretra come la pagina intera), il fuoco, la
  pagina sotto nascosta a TalkBack (`fluidGlassModalObscured`) e lo stato salvato a una rotazione.
- **Come entra ed esce: dal basso.** Sale dal basso e scende in basso, sulla molla dell'host della pagina intera, e
  mentre si muove è una carta con gli angoli del foglio. Il perché: si chiude **trascinando giù**, e una cosa che si chiude
  verso il basso viene dal basso (la regola M1 dei fogli: «sale e scende sempre dal basso»); non nasce da un tasto (le storie
  si aprono da una riga, da un tasto, da una notifica: non c'è una sorgente che diventa la storia), e non sfuma perché è
  opaca come una pagina. Col movimento ridotto c'è o non c'è, come ogni modale dell'host.
- **In cima**: una barra di avanzamento per storia (piene quelle lette, a metà quella che si legge, vuote le altre; si
  riempiono dal lato d'inizio anche da destra a sinistra), il titolo, i tasti dell'app, la pausa e la chiusura. I tasti
  sono tondi da 48 dp con un velo dell'inchiostro, **non di vetro**: sopra un fondo che si muove e cambia colore un vetro
  costerebbe una cattura a ogni passo dello sfondo, e il velo si legge su ogni colore.
- **I gesti.** Un tocco nei due terzi dal lato della fine va avanti, nel terzo d'inizio torna indietro
  (`FluidStoriesDefaults.BackTapFraction`); **da destra a sinistra (arabo, ebraico) si rovescia**. Il dito tenuto fermo
  ferma la storia subito, e dopo una pressione lunga nasconde le barre (tornano quando il dito si alza, e alzarlo non
  cambia storia). Trascinare giù segue il dito pari pari e chiude oltre 110 dp o con una spinta da 900 dp/s (i numeri del
  foglio); meno di così la storia torna su con la molla del foglio, dalla velocità del dito. In su cede solo un poco, come
  un elastico (al più `FluidStoriesDefaults.RubberBand`). Un tocco preso da un tasto della storia non è un tocco delle
  storie. Indietro chiude, con l'anteprima predittiva che segue il dito (la storia arretra fino al 6%; annullato, torna
  intera), anche dichiarato in una pagina di `FluidNavHost` e anche dopo un gesto annullato.
- **La chiusura è sempre quella di adesso** (F8.116, FY-52 di Fluidify). Indietro e il velo chiamano l'ultimo
  `onDismissRequest` passato, anche quando è un riferimento a una funzione locale (`onDismissRequest = ::closeViewer`) che
  controlla di essere dell'apertura in corso. Fino alla R31 l'host teneva quello della prima composizione, a visore chiuso:
  Indietro lo chiamava, la guardia dell'app lo trovava scaduto e il visore restava aperto (la X invece chiudeva).
- **Fra una storia e l'altra** le due storie scorrono accanto, opache, senza sovrapporsi (una pagina in arrivo non sfuma),
  sulla molla `FluidMotion.storyTravel` (critica, 0,38 s); tocchi veloci ripartono da dove sono. Lo sfondo vivo resta fermo
  e cambia colore piano. **Col movimento ridotto** niente scorre: la nuova prende il posto della vecchia con una
  dissolvenza breve (`FluidMotion.StoryFadeMillis`, 150 ms). Con le animazioni di sistema a zero Compose fa anche quella in
  un fotogramma.
- **I tempi.** Ogni storia dura `durationMillis`, **allungata dal «Tempo per agire»** di Android (Accessibilità → «Tempo
  per agire», `getRecommendedTimeoutMillis`, da Android 10): mai accorciata. L'orologio è quello dei fotogrammi, quindi la
  pausa ferma la storia dov'è e la scala delle animazioni non cambia quanto si legge. Si ferma in pausa, sotto il dito,
  mentre la si trascina, e quando l'app non è in primo piano (la tendina delle notifiche, un'altra app). Dopo l'ultima le
  storie si chiudono (`onDismissRequest`). A ogni apertura si riparte da `initialIndex`; dopo una rotazione no.
- **TalkBack.** Con TalkBack acceso le storie **non vanno avanti da sole**, e in fondo compaiono «Precedente» e
  «Successiva» (i tocchi sui lati non si trovano). La storia è un nodo solo, stabile, con la `description` della storia
  (riletta quando la storia cambia: regione viva cortese), lo stato («Storia 2 di 5», o «In pausa») e le azioni
  «Successiva», «Precedente», «Pausa» o «Riprendi», «Chiudi». Le parole e il fondo disegnati sono muti; il `footer` no.
- **Le barre di sistema** (l'ora e la maniglia dei gesti) seguono **l'inchiostro** della storia (R7-C4): chiare con un
  inchiostro chiaro, scure con uno scuro, anche quando l'inchiostro lo dà l'app (`ink`). Le scrive **solo il tema** che
  governa la finestra (la copertura, come il visore di file), e alla chiusura tornano quelle della pagina sotto, anche dopo
  una rotazione a storie aperte. Un'app non le scrive da sé sopra le storie: due scrittori si rincorrono. Fino alla R7
  l'ora seguiva una soglia sul fondo (sul verde con l'inchiostro scuro restava bianca) e la maniglia non cambiava mai,
  o dopo una rotazione restava quella delle storie anche a storie chiuse.
- **L'inchiostro di serie** (senza `ink`, con un `ground`) è il bianco o il nero all'87%, **quello col contrasto più alto**
  sul fondo (R7-C4, FY-51 di Fluidify). Fino alla R7 una soglia di luminanza a 0,5 sceglieva il bianco sui fondi
  intermedi: 3,54:1 su `#888888` (il nero 5,92:1), 1,92:1 sul verde `#1ED760`. Sui fondi chiari e scuri non cambia niente.
- **L'aptica.** Di serie niente al cambio di storia (il tocco ha già il suo momento); con `hapticOnChange = true` un `Tick`
  leggero a ogni cambio, anche quello che arriva da solo.
- **Schermi larghi.** Il fondo resta a tutto schermo; barre e parole stanno in una colonna di al più 560 dp
  (`FluidStoriesDefaults.ContentMaxWidth`).
- **Le parole** del visore (`FluidStoriesLabels`) seguono la lingua come tutte quelle dell'engine (F8.53): italiano o
  inglese; un'app ne dà altre con `labels`.

## Ricetta: il Wrapped di Fluidify (FY-10, FY-11, FY-12)

Il ripiego di Fluidify (`app/.../ui/wrapped/WrappedStories.kt`: un `Dialog` a tutta finestra con i gesti, i tempi, la
pausa, TalkBack e il trascinamento scritti a mano, e un `MaterialTheme` finto attorno all'aurora) diventa:

```kotlin
@Composable
fun WrappedStories(offer: WrappedOffer, open: Boolean, onPlaySong: (WrappedFeed.Song) -> Unit, onDismiss: () -> Unit) {
  val state = rememberFluidStoriesState()
  val numbers = remember { NumberFormat.getIntegerInstance() }
  val stories = remember(offer) {
    offer.stories.map { s ->
      FluidStory(
        key = s.id,
        description = WrappedFeed.spoken(s) { numbers.format(it) },
        ground = Color(s.ground ?: 0xFF121212),
        accent = s.accent?.let(::Color),
        footer = s.song?.let { song -> { SongPill(song, ink, onPlay = { onPlaySong(song); onDismiss() }) } },
      ) { StoryPage(s, accent, ground, reducedMotion) }
    }
  }
  val audio = rememberWrappedAudio()
  LaunchedEffect(state.index) { audio.play(offer.stories[state.index].audio) }
  LaunchedEffect(state.paused) { audio.setPaused(state.paused) }   // sotto il dito la musica continua
  FluidStories(
    visible = open,
    stories = stories,
    onDismissRequest = onDismiss,
    state = state,
    title = stringResource(R.string.wrapped_title, offer.year),
    labels = wrappedStoriesLabels(),                                  // le 8 lingue, dalle risorse dell'app
    actions = { MuteButton(muted, onMute) },
  )
}
```

- Il numero dei minuti: `FluidManifestoText(numbers.format(n), style = FluidTextStyles.manifestoNumeric, maxLines = 1)`
  (il conteggio da 0 resta dell'app; con `reducedMotion` del `FluidStoryScope` va al valore). I titoli: gli stili
  `manifestoSmall` … `manifestoLarge` al posto delle copie di `displayLarge` a 56, 46, 38 sp.
- Quello che Fluidify può togliere: il `Dialog`, la finestra e le sue barre di sistema, l'orologio, `getRecommendedTimeoutMillis`,
  l'ascolto di TalkBack, le azioni di TalkBack, i tasti «Precedente» e «Successiva», la pausa, la chiusura, il
  trascinamento e il suo `NestedScrollConnection`, il tocco a destra e a sinistra col rovescio da destra a sinistra, le barre
  di avanzamento, `StoryGround` col `MaterialTheme` finto, `readableOn` per l'inchiostro (c'è `ink`, o il bianco e il nero
  che si leggono), le copie degli stili.
- Quello che resta a Fluidify: le parole e le copertine delle storie, il conteggio, la musica e il suo fuoco audio, la
  scelta «chiudere quando l'app va in sottofondo» (il visore lì si ferma e basta), la pillola della canzone e cosa fa.
- Dopo F8.116 Fluidify può togliere il ripiego della R30 (`FluidBackHandler(enabled = visible && prepared == null, onBack
  = ::closeViewer)` in `actions`): Indietro dell'host chiama `closeViewer` dell'apertura di adesso e torna l'anteprima che
  segue il dito. Il foglio Condividi aperto sopra il visore ha già il suo Indietro (è un modale dell'host aperto dopo).
- Le parole del visore nelle 8 lingue: `FluidStoriesLabels(next = stringResource(…), …)` dalle sue risorse.

## Trappole

- **Un `if` attorno**: l'uscita diventa un taglio. Si tiene composto e si passa `visible`.
- **Niente host, niente storie** (come ogni portale): l'host va sopra la tab bar e il mini player.
- **La `description` è tutto quello che TalkBack sa** della storia: le parole disegnate sono mute. Va scritta intera, coi
  numeri come si dicono.
- **Un tasto nel `content` non si raggiunge con TalkBack**: i tasti vanno nel `footer` o in `actions`.
- **Il `key` della storia** tiene lo stato del suo contenuto mentre scorre: una chiave che cambia rifà la storia.
- **`state.progress` cambia a ogni fotogramma**: si legge nel disegno, non in composizione.

## Cosa è verificato dai test

- `F8p99StoriesRulesTest` (engine-ui): il terzo d'inizio e il rovescio da destra a sinistra, l'elastico in su, quando un
  trascinamento chiude, il «Tempo per agire» che allunga e non accorcia, lo stato (avanti, indietro, la fine che chiude,
  la pausa, la nuova apertura), l'inchiostro, le parole nelle due lingue.
- `F8p99StoriesUiTest` (sample, un albero vero con l'host e una tab bar finta): tocco avanti e indietro, rovesciato da
  destra a sinistra, il dito tenuto che ferma e nasconde le barre, il trascinamento che segue, torna o chiude, il tempo che
  avanza e chiude dopo l'ultima, il «Tempo per agire» a 20 s, fermo con TalkBack (e i due tasti), le azioni di TalkBack e
  lo stato, lo scorrere di serie e la dissolvenza col movimento ridotto, Indietro, l'aptica solo se chiesta, a tutto
  schermo sopra la tab bar e la ripartenza alla riapertura.
- `F8BalanceTest.f8p99`: il bilancio del vetro della scena «storie» (`f8p99.bilancio`).
- F8.116: `F8p116StoriesBackAppTest` (sample, regola v1 come `WrappedBackTest` di Fluidify: una copia del Wrapped con la
  guardia dell'apertura in `FluidNavHost`, un gesto annullato e poi Indietro a tasto e a gesto, in verticale, in
  orizzontale e fuori da `FluidNavHost`, l'anteprima dopo l'annullo, la X, tre aperture di fila) e `F8p116StoriesBackTest`
  (sample: dentro e fuori da `FluidNavHost`, la pagina sotto che non torna indietro al posto del visore, Indietro che a
  visore chiuso torna alla pagina); `F8p116ModalEntryCallbacksTest` (engine-ui: la voce tiene l'ultima chiusura e l'ultima
  origine anche quando Kotlin le dice uguali alle precedenti).
- R7-C4: `R7c4StoriesInkTest` (engine-ui: l'inchiostro col contrasto più alto su `#888888`, `#1ED760`, `#A0A0A0` e una scala
  di grigi; le icone di sistema che seguono l'inchiostro) e `R7c4StoriesBarsUiTest` (sample, col tema che governa la
  finestra: icone e maniglia sul grigio, sul verde con l'inchiostro dell'app, sul blu; la rotazione a storie aperte e il
  ritorno al tema alla chiusura).
- Quello che nessun test dice: com'è in mano sul telefono (la molla del passo, il trascinamento, le barre di sistema su One
  UI), e TalkBack ascoltato davvero.

## Dove guardare

- `engine-ui/.../ui/fluid/FluidStories.kt` — il visore, lo stato, le parole, i numeri, i gesti.
- `engine-ui/.../ui/fluid/FluidGlassModalSheet.kt` — `FluidImmersivePane`, la pagina intera senza la sua pagina.
- `engine-ui/.../ui/fluid/FluidLiveBackground.kt`, `FluidManifestoText.kt`, `FluidType.kt` — FY-11 e FY-12.
- `sample/.../novita/F8p99Scenes.kt` — la scena «storie» della galleria (`--es gallery.page NewElements --es novita.scene storie`).
