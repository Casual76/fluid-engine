<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/tema.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · Tema, forma, tipo

_Generato sull'engine 4.0.0-dev da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-ui/ui/fluid/FluidConcentricShape.kt`

- `class FluidConcentricShape(val minimum: Dp = 0.dp, smoothing: Float = ContinuousCornerShape.IosSmoothing) : ContinuousCornerShape(CornerSize(minimum.coerceAtLeast(0.dp)), CornerSize(minimum.coerceAtLeast(0.dp)), CornerSize(minimum.coerceAtLeast(0.dp)), CornerSize(minimum.coerceAtLeast(0.dp)), smoothing)` — Una forma i cui angoli seguono quelli del contenitore: raggio = raggio del contenitore − distanza dal suo bordo, mai sotto [minimum] (4.0, piano «iOS in Android», F3.5; in SwiftUI `ConcentricRectangle` e `.concentric(minimum:)`).
- `fun Modifier.fluidContainerShape(shape: Shape): Modifier` — Questo nodo è un contenitore di forma [shape]: le [FluidConcentricShape] dei discendenti (e di ciò che segue nella stessa catena) si misurano sul riquadro di questo punto della catena, con gli angoli di [shape].
- `class FluidConcentricRadiiState internal constructor(val minimum: Dp, initial: FluidCornerRadii)` — I raggi concentrici di un nodo, per chi disegna da sé (in SwiftUI 27 `GeometryProxy.concentricCornerRadii`).
  - `var radii: FluidCornerRadii by mutableStateOf(initial)` — I quattro raggi in pixel, angoli fisici (sinistra e destra, non inizio e fine). Il [minimum] finché il nodo non è posato o se nessun contenitore è dichiarato sopra di lui.
- `@Composable fun rememberFluidConcentricRadii(minimum: Dp = 0.dp): FluidConcentricRadiiState` — Lo stato dei raggi concentrici per un nodo che disegna da sé; lo si lega al nodo con [fluidConcentricRadii].
- `fun Modifier.fluidConcentricRadii(state: FluidConcentricRadiiState): Modifier` — Lega [state] a questo nodo: al layout ci scrive i raggi concentrici del riquadro di questo punto della catena.

## `engine-ui/ui/fluid/FluidManifestoText.kt`

- `object FluidManifestoDefaults` — I numeri di [FluidManifestoText].
  - `const val MinScale: Float` — Fin dove si rimpicciolisce una scritta che non entra: **metà** della sua misura (un 72 sp scende fino a 36, un 40 fino a 20). Sotto la metà non è più un manifesto; se non entra nemmeno lì, l'ultima riga finisce coi puntini.
  - `val Step: TextUnit` — Il passo con cui si cerca la misura che entra: un sp.
- `@Composable fun FluidManifestoText(text: String, modifier: Modifier = Modifier, style: TextStyle = FluidTextStyles.manifesto, color: Color = Color.Unspecified, textAlign: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, minScale: Float = FluidManifestoDefaults.MinScale, onTextLayout: ((TextLayoutResult) -> Unit)? = null)` — F8.99 (FY-12) · Una scritta «manifesto» che **non esce mai dallo schermo**: la misura dello stile ([style], di serie [FluidTextStyles.manifesto]) se entra, altrimenti la più grande che entra, fino a metà ([minScale]), **a parole intere**.

## `engine-ui/ui/fluid/FluidMetrics.kt`

- `object FluidMetrics` — Le misure dei tasti, delle barre e delle icone, in un posto solo (4.0, piano «iOS in Android», F1A.11).
  - `val GlassButtonLens: Dp` — Il vetro di un tasto tondo solo icona: 46 dp (scelta B di F6.4). La stessa misura guida la riga dei controlli e il passo dentro una capsula, così i tasti conservano le proporzioni in ogni barra.
  - `val TouchTarget: Dp` — Il bersaglio del tocco: mai sotto 48 dp, il minimo di Android (Apple ne documenta 44). Il vetro da 46 sta al centro di questo riquadro, con 1 dp d'aria per lato che conta nei margini qui sotto.
  - `val ScreenEdgeMargin: Dp` — Dal bordo dello schermo al **vetro** del primo tasto di una barra: 16 dp (prima 8). Apple ne lascia 20,1 pt su uno schermo da 440 pt in iOS 27 e 14-16 pt in iOS 26 (R6, media); 16 avvicina il tasto al margine del contenuto (20 dp) invece di farlo sporgere di 12, ed e' la meta' della ragione per cui i tasti sembravano piccoli.
  - `val GlassSpacing: Dp` — Fra il vetro di due tasti separati della stessa barra: 8 dp (prima 6). Apple ne misura 12,1 pt (R6, alta), ma con tre azioni sciolte 12 dp sono troppi su un telefono da 360 dp: i 12 restano per due **gruppi** ([GroupSpacing]).
  - `val GroupSpacing: Dp` — Fra due gruppi di tasti (una capsula di azioni e un tondo accanto): 12 dp, i 12,1 pt di Apple (R6, alta). Lo usa la barra dichiarata a gruppi (F4A.2); oggi nessun componente dell'engine ha gruppi.
  - `val GroupItemPitch: Dp` — Il passo delle icone dentro un gruppo (una capsula di azioni): 46 dp da centro a centro, quindi tre azioni occupano 138 dp più i margini. E' il passo di iOS 26, 1,0 volte l'altezza della capsula (R6, fiducia media, render), e sta su ogni larghezza di telefono.
  - `val CapsuleSideMargin: Dp` — Dal bordo laterale dello schermo al vetro della capsula flottante e della tab bar: 14 dp, il valore di sempre (`FluidFloatingTabBarDefaults.HorizontalMargin`). Apple ne lascia 18,7 pt (R6, iOS 27, +-0,7 pt); R6 propone di non toccarlo, e il cambio resta una scelta da portare ad Alessio. Qui sta perche' le barre e i fogli di F4B e F5B leggano il margine da un posto solo; un test lo tiene uguale a quello della tab bar.
  - `val CapsuleBottomMargin: Dp` — Dal fondo (sopra la barra di sistema) al vetro della capsula flottante e della tab bar: 16 dp, il valore di sempre (`FluidFloatingTabBarDefaults.BottomMargin`). Apple ne misura 20,9 pt dal fondo dello schermo (R6, iOS 27, +-0,7 pt), ma su Android sotto c'e' la barra dei gesti: i 16 dp si sommano a lei, e R6 li lascia invariati.
  - `const val IconLensRatio: Float` — Quanto riquadro d'icona sta in un vetro: 0,6 del lato. La sagoma di un'icona occupa circa 0,75 del suo riquadro da 24 (R6), quindi 0,6 dà una sagoma alta 0,44 del vetro: quella di Apple (0,44-0,48, alta). Prima era 0,5.
  - `val IconSize: Dp` — Un'icona fuori da ogni vetro, barra o menu: 24 dp, il riquadro in cui sono disegnate le icone Material e [dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons]. E' la taglia che `Icon` di Material dava gia' senza modificatore: una [FluidIcon] fuori dai componenti non cambia misura.
  - `val BarIconSize: Dp` — L'icona di un'azione della barra in alto ([FluidBarAction]): 28 dp, cioe' 0,6 del vetro da 46 arrotondato.
  - `val BackIconSize: Dp` — La freccia del tasto indietro: 25 dp. Mantiene la proporzione della freccia da 24 dp nel vetro da 44 di R6, un po' sotto le altre icone perché ha una sagoma stretta e alta.
  - `val CapsuleIconSize: Dp` — L'icona di un'azione della capsula flottante ([FluidCapsuleAction]): 28 dp, come in barra.
  - `val TabBarIconSize: Dp` — L'icona di una scheda della tab bar: 28 dp (prima 24, quella che l'app scriveva). Le icone della tab bar di iOS 27 hanno sagome di 21-31 pt (R6, alta); con le etichette a 11 sp l'icona torna a comandare la scheda, come in Apple (icona sulla maiuscola dell'etichetta: 3,2 in Apple, 1,8 prima nell'engine).
  - `val MenuIconSize: Dp` — L'icona di una voce di menu: 22 dp (prima 20); riga e testo invariati. In Apple le icone del menu sono quelle della barra divise per 1,3 (R6): 28 / 1,3 è circa 22, misura che tiene il peso senza toccare la riga da 48.
  - `fun iconSizeIn(lens: Dp): Dp` — Il riquadro dell'icona che sta bene in un vetro di lato [lens]: [IconLensRatio] del lato, al dp intero. 24, 28 e 32 dp per i vetri da 40, 46 e 54 dp ([FluidGlassSize]); un disco da 76 dp ne prende 46.
  - `val TabBarHeight: Dp` — L'altezza della tab bar flottante aperta: 62 dp (prima 60), i 62,6 pt di iOS 27 (R6, alta). E' un pavimento: col testo ingrandito la barra cresce.
  - `val TabBarLabelSize: TextUnit` — L'etichetta di una scheda: 11 sp (prima 13). Apple ne usa 10 pt (R6, alta); sotto gli 11 l'italiano («Aggiornamenti», «Impostazioni») non guadagna abbastanza da giustificare la lettura peggiore. Se in S2 si legge male, torna a 12 sp qui (piano, F1B).
  - `val TabBarLabelLineHeight: TextUnit` — L'interlinea dell'etichetta a 11 sp: quella di `labelSmall` del tipo dell'engine, una riga sola.
  - `val CompactTitleInset: Dp` — Il margine del titolo agganciato da ogni lato: 86 dp. Sono 16 dp fino al vetro, 46 di vetro e i 24 di respiro. Un titolo lungo si tronca 8 dp prima per lato.

## `engine-ui/ui/fluid/FluidShape.kt`

- `open class ContinuousCornerShape(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize, smoothing: Float = IosSmoothing) : CornerBasedShape(topStart, topEnd, bottomEnd, bottomStart)` — A rounded rectangle whose corners are *continuous* rather than circular.
  - `companion object`
    - `const val IosSmoothing: Float` — How far Apple pushes the curvature ramp. Figma's slider calls this 60%.
- `fun ContinuousCornerShape(radius: Dp, smoothing: Float = ContinuousCornerShape.IosSmoothing): ContinuousCornerShape`
- `fun ContinuousCornerShape(topStart: Dp = 0.dp, topEnd: Dp = 0.dp, bottomEnd: Dp = 0.dp, bottomStart: Dp = 0.dp, smoothing: Float = ContinuousCornerShape.IosSmoothing): ContinuousCornerShape`
- `val FluidCapsuleShape: Shape` — A capsule: the radius is always half the shorter side.
- `fun Modifier.fluidClip(shape: Shape): Modifier` — Ritaglia a [shape] come [clip], ma con un contorno che la GPU sa ritagliare da sola (4.0, F7.37).
- `val Shape.fluidClipShape: Shape` — La forma con cui ritagliare questa forma sulla GPU (F7.37): per una [ContinuousCornerShape] il rettangolo arrotondato ai suoi raggi nominali, quando il suo contorno è un path; per ogni altra forma sé stessa. Serve dove il ritaglio non si chiede con un modificatore (la `shape` di una `Surface`, di un `graphicsLayer`). Vedi [fluidClip].
- `object FluidRadius` — The radii the app uses.
  - `val Small: Dp`
  - `val Control: Dp`
  - `val Card: Dp`
  - `val Group: Dp`
  - `val Sheet: Dp`

## `engine-ui/ui/fluid/FluidType.kt`

- `val FluidFontFamily: FontFamily` — The text cut, for anything a person reads in a paragraph or a row.
- `val FluidDisplayFontFamily: FontFamily` — The display cut, for titles at 20sp and above.
- `fun fluidTypography(): Typography` — The iOS type scale, mapped onto Material's slots.
- `object FluidTextStyles` — Extra styles that have no Material slot.
  - `val uppercaseCaption: TextStyle`
  - `val numeric: TextStyle`
  - `val largeNumeric: TextStyle`
  - `val manifestoSmall: TextStyle` — F8.99 (FY-12) · Il «manifesto», il più piccolo della piccola scala dei titoli più grandi di `displayLarge` (34 sp): 40 sp. Per le parole di una storia, di un traguardo, di una pagina di benvenuto; non per le pagine di tutti i giorni. La scala: [manifestoSmall] 40, [manifesto] 52, [manifestoLarge] 64, [manifestoNumeric] 72 con le cifre tabulari.
  - `val manifesto: TextStyle` — F8.99 (FY-12) · Il «manifesto» di mezzo: 52 sp. Vedi [manifestoSmall].
  - `val manifestoLarge: TextStyle` — F8.99 (FY-12) · Il «manifesto» grande: 64 sp. Vedi [manifestoSmall].
  - `val manifestoNumeric: TextStyle` — F8.99 (FY-12) · Il numero enorme di una storia («12.345 minuti»): 72 sp con le cifre tabulari, che non ballano mentre il numero conta. Vedi [manifestoSmall]; di solito su una riga sola (`FluidManifestoText(…, maxLines = 1)`).

## `engine-ui/ui/theme/FluidComponents.kt`

- `enum class FluidTone`
- `@Composable fun FluidTopHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null, scrollBehavior: TopAppBarScrollBehavior? = null, titleTrailing: (@Composable () -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {})` — **DEPRECATO: È una LargeTopAppBar di Material, senza vetro e col titolo che si ripiega nella barra ** — L'intestazione di Material, rimasta nel design system dal tempo in cui non ce n'era un'altra.
- `@Composable fun FluidAccentLabel(text: String, modifier: Modifier = Modifier)`
- `@Composable fun FluidPillTabs(options: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier)`
- `@Composable fun FluidEditorialCard(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor: Color = MaterialTheme.colorScheme.onSurface, content: @Composable ColumnScope.() -> Unit)`
- `@Composable fun FluidMiniChart(points: List<Float>, color: Color, modifier: Modifier = Modifier, fillAlpha: Float = 0.28f, threshold: Float? = null)`
- `@Composable fun FluidStatusBadge(label: String, modifier: Modifier = Modifier, tone: FluidTone = FluidTone.Neutral)`
- `@Composable fun FluidStatusBadge(label: String, color: Color, modifier: Modifier = Modifier)` — La pillola di stato in un colore qualunque: quello di un'etichetta scelto dall'utente, di una cartella, di una materia. I sei toni dell'engine non bastano quando il colore e' un dato.
- `@Composable fun FluidMetricTile(label: String, value: String, detail: String? = null, modifier: Modifier = Modifier, tone: FluidTone = FluidTone.Neutral, onClick: (() -> Unit)? = null, animatePress: Boolean = true, glass: Boolean = false, locale: Locale = fluidFormatLocale())` — Un numero con la sua etichetta, su un riquadro nel colore del tono.
- `@Composable fun FluidMetricTile(label: String, value: String, detail: String, modifier: Modifier = Modifier, tone: FluidTone = FluidTone.Neutral, onClick: (() -> Unit)? = null, animatePress: Boolean = true, glass: Boolean = false)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La firma della R38, senza `locale` e con `detail` obbligatorio: resta nel bytecode per chi è già compilato contro la R38.
- `@Composable fun FluidCard(modifier: Modifier = Modifier, highlighted: Boolean = false, onClick: (() -> Unit)? = null, animateContent: Boolean = true, animatePress: Boolean = true, glass: Boolean = false, enabled: Boolean = true, sampleOnce: Boolean = true, resampleIntervalMillis: Long = 0L, content: @Composable ColumnScope.() -> Unit)`
- `@Composable fun FluidSyncIndicator(status: SyncStatus, modifier: Modifier = Modifier)` — Sync state as a bar control rather than as a mark on the page.
- `fun SyncStatus.noticeMessage(): String?` — The sentence [FluidSyncNotice] would show, or null when there is nothing to say.
- `@Composable fun FluidSyncNotice(status: SyncStatus, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null)` — The one thing the sync knows that the page cannot say for itself, said on the page.
- `@Composable fun FluidSyncAction(status: SyncStatus, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null)` — The sync indicator, and the explanation behind it.
- `@Composable fun FluidSyncDetailsSheet(status: SyncStatus?, onDismiss: () -> Unit, onRetry: (() -> Unit)? = null)` — **Il dettaglio della sincronizzazione**, aperto finché [status] non è null: lo stesso foglio di [FluidSyncAction] e di `sync` della barra dichiarata, per chi disegna l'indicatore da sé. Il titolo e quando si è aggiornato sono un'intestazione centrata, il resto parte dal bordo del contenuto della scheda: la piastrella del tono se c'è, il testo se non c'è; «Riprova adesso» c'è con [onRetry] (chiude e poi la chiama).
- `@Composable fun FluidInlineMessage(message: String, modifier: Modifier = Modifier, title: String? = null, tone: FluidTone = FluidTone.Info, onDismiss: (() -> Unit)? = null, onClick: (() -> Unit)? = null, action: String? = null, leading: (@Composable () -> Unit)? = null, glass: Boolean = false, statusIcon: Boolean = true)` — Un messaggio dentro la pagina: una frase, se serve un titolo, e se serve qualcosa da toccare.
- `@Composable fun FluidInlineMessage(message: String, modifier: Modifier = Modifier, title: String? = null, tone: FluidTone = FluidTone.Info, onDismiss: (() -> Unit)? = null, onClick: (() -> Unit)? = null, action: String? = null, leading: (@Composable () -> Unit)? = null, glass: Boolean = false)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.** — La firma della R38, senza `statusIcon`: resta nel bytecode per chi è già compilato contro la R38.
- `fun SyncStatus.lastSyncLabel(nowEpochMillis: Long = System.currentTimeMillis(), strings: FluidSyncStrings = FluidSyncStrings.of(FluidLanguage.current), locale: Locale = FluidLanguage.current.formatLocale(Locale.getDe…): String`
- `@Composable fun FluidQuickAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit)` — **DEPRECATO: Era una AssistChip di Material; adesso è un FluidChip di azione. Usa FluidChip con selectable = false ** — Il pulsante a pillola di prima, sotto il nome che le app già chiamano.
- `val FluidGroupOpenEdge: Dp` — Quanto ritaglia un lato aperto di [FluidListGroup], e quanto devono sovrapporsi due pezzi.
- `enum class FluidGroupSegment`
- `@Composable fun FluidListGroup(modifier: Modifier = Modifier, glass: Boolean = false, segment: FluidGroupSegment = FluidGroupSegment.Whole, content: @Composable ColumnScope.() -> Unit)` — A grouped list: rows share one rounded container, the way an inset-grouped table view does.
- `@Composable fun FluidListDivider(modifier: Modifier = Modifier)` — Separator between rows of a group, inset so it starts where the row's text does.
- `@Composable fun FluidListRow(title: String, subtitle: String, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList(), leadingAlignment: Alignment.Vertical = Alignment.CenterVertically, trailingAlignment: Alignment.Vertical = Alignment.CenterVertically)`
- `@Composable fun FluidListRow(title: AnnotatedString, subtitle: String, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList(), leadingAlignment: Alignment.Vertical = Alignment.CenterVertically, trailingAlignment: Alignment.Vertical = Alignment.CenterVertically)` — La riga di un gruppo, con un titolo che puo' portare stili propri — per esempio le parole che sono cambiate dall'ultima volta.
- `@Composable fun FluidListRow(title: AnnotatedString, subtitle: AnnotatedString, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList(), leadingAlignment: Alignment.Vertical = Alignment.CenterVertically, trailingAlignment: Alignment.Vertical = Alignment.CenterVertically)` — La riga di un gruppo con titolo **e sottotitolo** che portano stili propri (F8.22): i risultati di una ricerca, con le parole trovate in evidenza nel titolo e nel pezzo di testo (`engine-search`). Per il resto e' la stessa riga.
- `@Composable fun FluidListRow(title: String, subtitle: String, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList())` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.**
- `@Composable fun FluidListRow(title: AnnotatedString, subtitle: String, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList())` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.**
- `@Composable fun FluidListRow(title: AnnotatedString, subtitle: AnnotatedString, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList())` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.**
- `@Composable fun FluidListRow(title: String, subtitle: String, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList(), leadingAlignment: Alignment.Vertical = Alignment.CenterVertically)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.**
- `@Composable fun FluidListRow(title: AnnotatedString, subtitle: String, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList(), leadingAlignment: Alignment.Vertical = Alignment.CenterVertically)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.**
- `@Composable fun FluidListRow(title: AnnotatedString, subtitle: AnnotatedString, modifier: Modifier = Modifier, eyebrow: String? = null, meta: String? = null, tone: FluidTone = FluidTone.Neutral, badge: (@Composable () -> Unit)? = null, labels: (@Composable () -> Unit)? = null, titleMaxLines: Int = Int.MAX_VALUE, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, contextActions: (() -> List<FluidContextAction>)? = null, animatePress: Boolean = true, animateContent: Boolean = false, selected: Boolean = false, disclosure: Boolean = true, leadingTile: Boolean = true, subtitleMaxLines: Int = Int.MAX_VALUE, customActions: List<CustomAccessibilityAction> = emptyList(), leadingAlignment: Alignment.Vertical = Alignment.CenterVertically)` — **DEPRECATO: Firma mantenuta per la compatibilita' binaria.**
- `const val FluidSelectionWashAlpha: Float` — Quanto dell'accento sta nel **velo di un elemento scelto**: il dodici per cento. Lo disegnano uguale `FluidListRow` (`selected`), `FluidFileRow` e `FluidFileTile` (F8.80, E-53 di Pampa Archive), così una lista di file e una lista qualunque si vedono uguali; un'app che disegna un elemento suo scelto lo usa per essere uguale anche lei: `MaterialTheme.colorScheme.primary.copy(alpha = FluidSelectionWashAlpha)`.
- `val FluidToneTileSize: Dp` — Il lato della piastrella di un'icona ([FluidToneTile]): il contenuto sta in 19 dp al centro.
- `@Composable fun FluidToneTile(tone: FluidTone, modifier: Modifier = Modifier, size: Dp = FluidToneTileSize, content: @Composable () -> Unit)` — The rounded, filled square an icon sits in at the head of a list row.
- `@Composable fun FluidToneTile(color: Color, modifier: Modifier = Modifier, size: Dp = FluidToneTileSize, veil: Color = color.copy(alpha = FluidToneTileVeilAlpha), content: @Composable () -> Unit)` — La piastrella con un colore qualunque: l'icona (e il testo, via `LocalContentColor`) nel [color], e dietro un velo.
- `@Composable fun FluidHeroCard(title: String, subtitle: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null)` — **DEPRECATO: Surface di Material con l'angolo circolare e un'icona di default da scuola. Usa FluidHero ** — La scheda in evidenza di prima: un titolo, una frase e un'icona su un contenitore tinto.
- `@Composable fun FluidSectionTitle(eyebrow: String, title: String, modifier: Modifier = Modifier)`
- `@Composable fun FluidStatChip(label: String, value: String, modifier: Modifier = Modifier)`
- `@Composable fun FluidEmptyState(title: String, detail: String? = null, modifier: Modifier = Modifier, illustration: (@Composable () -> Unit)? = null)` — Uno stato vuoto: dice **perche'** non c'e' niente e cosa si puo' fare.
- `@Composable fun FluidEmptyState(title: String, detail: String? = null, modifier: Modifier = Modifier, centered: Boolean = false, illustration: (@Composable () -> Unit)? = null)` — [FluidEmptyState] con la scelta di centrare il testo anche senza illustrazione (R39 · FY-76).
- `@Composable fun FluidEmptyState(title: String, detail: String? = null, actionLabel: String, onAction: () -> Unit, modifier: Modifier = Modifier, illustration: (@Composable () -> Unit)? = null)` — Uno stato vuoto o d'errore **con un'azione**: «Riprova», «Aggiungi un account», «Collega». Un vuoto che dice perche' ma non lascia fare niente costringe a cercare il tasto altrove, e lo stato d'errore e' il posto dove l'utente lo cerca.
- `@Composable fun FluidEmptyState(title: String, detail: String? = null, actionLabel: String, onAction: () -> Unit, modifier: Modifier = Modifier, centered: Boolean = false, illustration: (@Composable () -> Unit)? = null)` — [FluidEmptyState] con l'azione e la scelta di centrare il testo anche senza illustrazione (R39 · FY-76): `centered` come nella forma senza azione, prima dell'illustrazione, che resta l'ultima.
- `@Composable fun FluidLoading(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary)`
- `@Composable fun FluidListItem(title: String, subtitle: String, supporting: String? = null, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null)` — **DEPRECATO: Era una ListItem di Material con una gerarchia sua; adesso è una FluidListRow. Usa ** — La riga semplice di prima, sotto il nome che le app già chiamano.

## `engine-ui/ui/theme/FluidContentColor.kt`

- `data class FluidContentColors(val seed: Color, val dominant: Color, val vibrant: Color, val swatches: List<Color>, val monochrome: Boolean, val vivid: Color = vibrant)` — I colori letti da un'immagine: il seme per il tema della pagina e due o tre colori distinti per chi si muove fra piu' tinte (un'aura, un fondo animato), tutti dalla stessa immagine.
- `object FluidContentColorDefaults` — Le misure dell'estrattore e della transizione del tema della pagina.
  - `const val SampleSize: Int` — Il lato massimo dell'immagine campionata: **96 px**, come Pampa Widgets e Fluidify (decodificano a 96).
  - `const val SampleStep: Int` — Un pixel ogni **2** su entrambi i lati, come Pampa Widgets: 48 x 48 campioni bastano per le proporzioni.
  - `const val MinAlpha: Int` — Sotto quest'alfa (su 255) un pixel non conta: **160**, come Pampa Widgets (bordi sfumati, fondi trasparenti).
  - `const val MonochromeShare: Float` — La quota di pixel colorati sotto cui l'immagine e' «monocroma»: **4 %**. A occhio, 24 novembre 2026: un logo rosso su una copertina bianca (piu' del 4 % dei pixel) tinge la pagina, un fondo grigio con qualche pixel di rumore no.
  - `const val CacheSize: Int` — Quante voci tiene la cache per chiave: **64**, come la cache dei colori di Fluidify.
  - `const val TransitionMillis: Int` — La durata del passaggio fra il tema normale e quello tinto, e fra due tinte: **450 ms**, sulla curva dei colori dell'engine (`FluidMotion.color`). A occhio, 24 novembre 2026, sul cambio di brano di Apple Music (fiducia bassa: il fondo sfuma in circa mezzo secondo). E' un cambio guidato dall'app, quindi sfuma; col movimento ridotto e' immediato.
- `fun fluidContentColorsOf(bitmap: Bitmap): FluidContentColors?` — Legge i colori da un'immagine gia' in memoria. **Fuori dal thread principale**: ridimensiona a [FluidContentColorDefaults.SampleSize] e campiona. Null se l'immagine non ha pixel abbastanza opachi (tutta trasparente): li' non c'e' un colore da prendere, e il tema resta quello normale.
- `fun fluidContentColorsOf(image: ImageBitmap): FluidContentColors?` — [fluidContentColorsOf] per un'immagine di Compose.
- `fun fluidContentColorsOf(pixels: IntArray, width: Int, height: Int): FluidContentColors?` — Il cuore dell'estrattore, sui pixel ARGB (`0xAARRGGBB`) di un'immagine gia' piccola ([width] x [height]): pura, cosi' si prova sulla JVM. Null se nessun pixel e' abbastanza opaco.
- `object FluidContentColorCache` — La cache dei colori letti, per chiave (l'indirizzo della copertina, l'id della foto): la stessa copertina la chiedono il mini player, la pagina del brano e il widget insieme, e leggerla tre volte a ogni cambio di brano e' uno spreco (Fluidify). Tiene [FluidContentColorDefaults.CacheSize] voci, l'ultima usata davanti.
  - `operator fun get(key: Any): FluidContentColors?` — I colori gia' letti per [key], o null.
  - `operator fun set(key: Any, colors: FluidContentColors)` — Conserva i colori letti per [key].
  - `fun clear()` — Dimentica tutto (per esempio quando l'app svuota le sue copertine).
  - `val size: Int` — Quante voci tiene adesso.
- `@Composable fun rememberFluidContentColors(key: Any?, load: suspend () -> Bitmap?): State<FluidContentColors?>` — I colori dell'immagine che [key] identifica, letti una volta sola: dalla cache se ci sono, altrimenti [load] e [fluidContentColorsOf] su `Dispatchers.Default`, mai sul thread principale.
- `@Composable fun rememberFluidContentColors(image: ImageBitmap?, key: Any? = image): State<FluidContentColors?>` — [rememberFluidContentColors] per un'immagine gia' in memoria; la chiave di serie e' l'immagine stessa, tenuta **in modo debole** nella cache (R2): la cache tiene i colori, non l'immagine, e un'immagine che l'app lascia andare non resta appesa fra le 64 voci. Una chiave data ([key], l'indirizzo della copertina) resta com'e'.

## `engine-ui/ui/theme/FluidContentTheme.kt`

- `data class FluidContentRoles(val isDark: Boolean, val pageTint: Color, val onPage: Color, val onPageVariant: Color, val barGlass: Color, val onBar: Color, val accent: Color, val onAccent: Color)` — I ruoli di una pagina tinta dal suo contenuto, per un lato del tema ([isDark]). Ogni colore di fondo viaggia col suo inchiostro, e ogni coppia fa **almeno 4,5:1** (WCAG 1.4.3, il testo), provato da un test su tutta la ruota dei colori, sui grigi, sul nero, sul bianco e sui colori «tossici».
  - `@Composable fun barTint(): GlassTint` — La tinta per un vetro di barra che l'app vuole del colore della pagina: la pellicola [barGlass] come tinta di Apple (`GlassTintMode.Colored`), col filetto del suo inchiostro. Va con `fluidGlassPanel` o con i vetri che accettano una `GlassTint`.
- `fun fluidContentRoles(colors: FluidContentColors, isDark: Boolean): FluidContentRoles` — I ruoli di una pagina tinta da [colors], per il lato [isDark]. Pura: si prova sulla JVM su tutta la ruota dei colori.
- `enum class FluidContentSide` — Da che parte sta la pagina tinta.
- `fun fluidContentRoles(colors: FluidContentColors, isDark: Boolean, side: FluidContentSide): FluidContentRoles` — I ruoli di una pagina tinta da [colors], dalla parte [side]: [FluidContentSide.Theme] e' [fluidContentRoles] col lato del tema ([isDark]); [FluidContentSide.Content] e' il lato della copertina, come Apple Music, e non dipende dal tema. Ogni coppia fa almeno 4,5:1 in tutti e due i casi.
- `val LocalFluidContentRoles` — I ruoli della pagina tinta in cui ci si trova, mentre `FluidContentTheme` la tinge (anche a meta' del passaggio), o null fuori da una pagina tinta o a tema normale. Per i pezzi che l'app disegna da se': il vetro di una barra ([FluidContentRoles.barTint]), un'aura, un fondo che sfuma nella copertina.
- `@Composable fun FluidContentTheme(colors: FluidContentColors?, enabled: Boolean = true, page: Boolean = true, accent: Boolean = true, side: FluidContentSide = FluidContentSide.Content, content: @Composable () -> Unit)` — Tinge **la sola pagina** che avvolge coi colori del suo contenuto, e torna al tema normale quando [colors] diventa null (o [enabled] falso), sfumando in [FluidContentColorDefaults.TransitionMillis]. Anche il cambio da una tinta all'altra (un brano dopo l'altro) sfuma: e' un cambio guidato dall'app, quindi puo' sfumare. Col movimento ridotto e' immediato.

## `engine-ui/ui/theme/FluidEmptyStatePresets.kt`

- `sealed class FluidEmptyPreset` — I casi pronti di una pagina senza contenuto (F8.1, `stati-pronti`), come `ContentUnavailableView` di SwiftUI (iOS 17) e il suo preset `.search(text:)`: ognuno ha l'icona, le parole e l'azione di serie, e l'app dice solo in che stato è e cosa fa «Riprova». Una classe chiusa e non un enum: un caso nuovo si aggiunge senza rompere chi usa questi.
  - `data class NoResults(val query: String? = null) : FluidEmptyPreset()` — Una ricerca senza risultati: «Nessun risultato per «cena»», «Controlla come l'hai scritto…».
  - `data object Offline : FluidEmptyPreset()` — Senza rete: la pagina riprova da sola quando torna (`online` di [FluidEmptyState]).
  - `data class Error(val detail: String? = null) : FluidEmptyPreset()` — Un errore, con «Riprova» come tasto con esito. [detail] è la frase dell'app, se ne ha una.
  - `data class Permission(val detail: String? = null) : FluidEmptyPreset()` — Un permesso spento, con «Apri le impostazioni». [detail] dice quale e perché.
  - `data object Empty : FluidEmptyPreset()` — Non c'è ancora niente («Ancora niente qui»): una casella vuota, un album senza foto.
- `@Composable fun FluidEmptyState(preset: FluidEmptyPreset, modifier: Modifier = Modifier, title: String? = null, detail: String? = null, onRetry: (suspend () -> Unit)? = null, online: Boolean? = null, onAction: (() -> Unit)? = null, actionLabel: String? = null)` — Uno stato vuoto **già pronto** (F8.1): [FluidEmptyState] con l'icona, il titolo e la frase del caso ([preset]), nelle parole di `FluidLabels.contentStates` (in italiano di serie). Le parole dell'app vincono ([title], [detail]).
- `object FluidEmptyStateDefaults` — Le misure e i tempi degli stati pronti.
  - `val IconSize` — L'icona: 48 dp, il simbolo grande di `ContentUnavailableView` (`.largeTitle` ingrandito), a occhio sul confronto.
  - `const val AutoRetryGapMillis: Long` — Il tempo minimo fra due tentativi automatici quando torna la rete: **5 s**, a occhio il 23 novembre 2026. Una rete che va e viene (un treno in galleria) non deve far partire un tentativo a ogni passaggio.
- `sealed interface FluidLoadState<out T>` — Lo stato del contenuto di una pagina, per [FluidContentState]: carica, è pronto col suo valore, o non c'è (con il caso pronto da mostrare).
  - `data object Loading : FluidLoadState<Nothing>` — Sta caricando: lo scheletro.
  - `data class Ready<T>(val value: T) : FluidLoadState<T>` — Il contenuto.
  - `data class Unavailable(val preset: FluidEmptyPreset) : FluidLoadState<Nothing>` — Niente da mostrare: uno degli stati pronti.
- `@Composable fun <T> FluidContentState(state: FluidLoadState<T>, modifier: Modifier = Modifier, loading: @Composable () -> Unit = { FluidSkeletonList() }, unavailable: @Composable (FluidEmptyPreset) -> Unit = { FluidEmptyState(it) }, content: @Composable (T) -> Unit)` — Il contenuto di una pagina che passa **fra caricamento, vuoto, errore e contenuto senza salti** (F8.1, `stati-pronti`): lo scheletro ([loading], di serie [FluidSkeletonList]), lo stato pronto ([unavailable], di serie [FluidEmptyState] col preset) o il contenuto.

## `engine-ui/ui/theme/FluidTheme.kt`

- `data class AccentPreset(val name: String, val label: String, val light: Color, val dark: Color, val poles: AccentPoles? = null)` — The seed of an app palette.
  - `fun resolve(isDark: Boolean): Color`
- `data class AccentPoles(val secondaryLight: Color, val secondaryDark: Color, val tertiaryLight: Color, val tertiaryDark: Color, val secondaryBlend: Float = 0.26f, val tertiaryBlend: Float = 0.22f)` — Where an accent's secondary and tertiary families are pulled towards.
- `val fluidAccentPresets: List<AccentPreset>` — Names are kept from the previous palette so a stored preference still resolves; the colours are the iOS system set, which is tuned for exactly this job.
- `fun fluidAccentPresetsOf(language: FluidLanguage): List<AccentPreset>` — I tre preset di serie con le etichette di [language] (F8.53 · K-09.2): stessi nomi e stessi colori in ogni lingua, sempre la stessa lista per la stessa lingua.
- `val FluidDefaultBrand: AccentPreset` — Iris (F8.91 and F8.91d), the family accent and the default for an app without its own brand.
- `fun fluidBrandAccent(isDark: Boolean, brand: AccentPreset = FluidDefaultBrand): Color`
- `@Composable fun FluidTheme(settings: EngineSettings, brand: AccentPreset = FluidDefaultBrand, presets: List<AccentPreset> = fluidAccentPresets, systemBars: Boolean = true, followSystemAnimationScale: Boolean = true, haptics: FluidHaptics? = null, content: @Composable () -> Unit)`
- `fun fluidColorScheme(settings: EngineSettings, isDark: Boolean, brand: AccentPreset = FluidDefaultBrand, presets: List<AccentPreset> = fluidAccentPresets, dynamicScheme: ColorScheme? = null): ColorScheme` — The app palette, resolved outside a composition.
- `@Composable fun FluidScreenSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit)`

## `engine-ui/ui/theme/FluidToneColors.kt`

- `class FluidToneColor internal constructor(val color: Color, val onColor: Color, val container: Color, val onContainer: Color)` — Il colore di un tono e quello che gli sta sopra e sotto. Si legge da [fluidToneColors] o da [FluidToneColors.get].
- `class FluidToneColors internal constructor(val primary: FluidToneColor, val success: FluidToneColor, val warning: FluidToneColor, val danger: FluidToneColor, val info: FluidToneColor, val neutral: FluidToneColor)` — I colori dei sei toni di [FluidTone], come li disegnano i componenti dell'engine nel tema in cui sono letti (chiaro, scuro o AMOLED: il lato lo decide il tema, come per il resto del vetro). I quattro dei messaggi sono [info] (informazione), [warning] (avviso), [danger] (errore) e [success] (successo); [primary] segue l'accento e [neutral] la superficie.
  - `operator fun get(tone: FluidTone): FluidToneColor` — I colori di un tono.
- `@Composable fun fluidToneColors(): FluidToneColors` — I colori dei toni nel tema in scope: [MaterialTheme.colorScheme] e il lato (chiaro o scuro) che il tema ha scelto per questo punto della composizione, come [GlassDefaults.isDarkSurface]. Il tema AMOLED è un lato scuro con le superfici nere: ha i colori dello scuro.
- `@Composable fun fluidToneColor(tone: FluidTone): FluidToneColor` — I colori di un solo tono nel tema in scope: lo stesso di `fluidToneColors()[tone]`, senza calcolare gli altri cinque.
- `fun fluidToneColorsFor(colorScheme: ColorScheme, isDark: Boolean): FluidToneColors` — I colori dei toni di un [colorScheme] e del suo lato ([isDark]), senza composizione: per chi non ha un tema in scope (un widget con `fluidColorScheme(settings, isDark)`, una prova). È la stessa regola di [fluidToneColors].
- `data class FluidToneStrings(val information: String = "Informazione", val warning: String = "Avviso", val error: String = "Errore", val success: String = "Successo")` — R39 · M-153 · I nomi dei toni, che TalkBack legge sull'icona di serie di [FluidInlineMessage] («Avviso, Rete lenta, …»). Di serie (F8.53) seguono la lingua del telefono come il resto delle parole dell'engine: italiano se è italiano, altrimenti inglese.
  - `companion object`
    - `fun of(language: FluidLanguage): FluidToneStrings` — Le parole di una lingua: `FluidToneStrings()` in italiano, [english] in inglese.
    - `fun english(): FluidToneStrings` — Le stesse parole in inglese.
    - `fun fromResources(resources: Resources): FluidToneStrings` — Le parole nelle risorse Android (`fluid_tone_information`, `fluid_tone_warning`, `fluid_tone_error`, `fluid_tone_success`).

## `engine-ui/ui/theme/Motion.kt`

- `object FluidMotionScheme : MotionScheme` — Feeds the app's springs to every Material 3 component that reads `MaterialTheme.motionScheme`, so built-in components (switches, chips, sheets) move on the same timings as the custom chrome.

## `engine-ui/ui/theme/RouteMotion.kt`

- `data class MotionOrigin(val fractionX: Float, val fractionY: Float)` — Where a destination grows from, as a fraction of the navigation host.
  - `fun toTransformOrigin(): TransformOrigin`
  - `companion object`
    - `val Center` — Used by deep links, notifications and restored back stacks, which have no gesture behind them.
- `class FluidTouchOriginState internal constructor()` — Tracks where the finger last went down, so the next navigation knows what the user touched.
  - `var origin by mutableStateOf(MotionOrigin.Center)`
- `@Composable fun rememberFluidTouchOrigin(): FluidTouchOriginState`
- `fun Modifier.fluidTouchOriginTracker(state: FluidTouchOriginState): Modifier` — Records press positions without taking part in the gesture.
- `object FluidRouteMotion`
  - `const val ExpandInitialScale` — **DEPRECATO: Dalla 3.0: FluidPageMotion.ExpandInitialScale (e FluidPageTransition.Expand).** — How small an arriving destination starts.
  - `const val ExpandParentScale` — **DEPRECATO: Dalla 3.0 la pagina coperta non si scala: arretra di un terzo (FluidNavHost).** — How far the page being covered recedes. It is going *under* the new one, not away from it.
  - `val ExpandCornerRadius: Dp` — **DEPRECATO: Dalla 3.0 la pagina in movimento ha gli angoli del telefono (FluidNavHost), non 30 dp.** — The radius a hierarchical page carries while it is not yet the whole screen.
  - `val ExitBlur: Dp` — **DEPRECATO: Dalla 3.0 nessuna pagina si sfoca: FluidRouteMotionHost non la applica piu'.** — Defocus applied to whatever is leaving. One blurred surface at a time, never two.
- `class RouteMotionSignals internal constructor()` — Whether the movement on screen right now is a hierarchical open or close.
  - `var hierarchical: Boolean` — **DEPRECATO: Dalla 3.0 non fa piu' niente: FluidRouteMotionHost non ha piu' angoli ne' sfocatura da spegnere.**
  - `val glassQuality: Float` — Quanta ottica concede il movimento fra pagine, adesso.
- `val LocalRouteMotionSignals: ProvidableCompositionLocal<RouteMotionSignals>`
- `@Composable fun rememberRouteMotionSignals(): RouteMotionSignals`
- `val LocalFluidRouteFront: ProvidableCompositionLocal<State<Boolean>>` — Se questa schermata e' quella che occupa davvero lo schermo, adesso.
- `@Composable fun FluidRouteMotionHost(animatedVisibilityScope: AnimatedVisibilityScope, content: @Composable () -> Unit)` — **DEPRECATO: Dalla 3.0 le pagine le muove FluidNavHost (dev.antigravity.fluidengine.ui.navigation): opache, **
- `@Composable fun FluidRouteMotionHost(@Suppress("UNUSED_PARAMETER") scope: FluidPageScope, content: @Composable () -> Unit)` — **DEPRECATO: Con FluidNavHost l'involucro non serve: togli FluidRouteMotionHost e lascia il contenuto.** — Per un grafo migrato a FluidNavHost che chiama ancora l'involucro con `this@composable`: il movimento lo fa l'host, e questo non fa piu' niente.
