<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-ui-fascio-della-voce.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Il fascio della voce (K-12, K-14, P-78, P-80)

`FluidDictationGlow` è la luce della dettatura di Aria: un fascio colorato e centrato che sale da un bordo
dell'elemento che avvolge, sboccia e si allarga con la voce. Con `processing` la luce si raccoglie in un fascio che va
da un lato all'altro. Sta in `engine-ai-ui`, pacchetto `dev.antigravity.fluidengine.aiui.voice`, ed è la stessa luce
di [`FluidVoiceGlow`](../componenti/voice-glow.md) di `engine-ui` con tre cose in più: i colori di Aria di serie, il
bordo da cui sale e la porta verso l'alone del campo dell'assistente. Lo shader AGSL, il ripiego, l'inviluppo e i temi
sono uno solo, in `engine-ui`: le regole degli shader vogliono le sorgenti lì, e al modulo che le usa una porta
(`FluidVoiceGlowBrush`). I valori di serie sono quelli scelti da Alessio col prototipo della tastiera (sotto, D-109).

L'engine non apre il microfono, non chiede permessi e non avvia servizi. Il fascio è decorativo: nessun nodo per
TalkBack, nessun tocco intercettato, nessuna stringa. Ciò che si legge (lo stato della dettatura) lo scrive l'app.

## I parametri

| parametro | di serie | cosa fa |
|---|---|---|
| `level` | — | `() -> Float` fra 0 e 1, letto **solo dall'orologio del disegno**: un microfono a 60 Hz non ricompone niente |
| `processing` | `false` | la luce si raccoglie e va da un lato all'altro (Aria elabora) |
| `active` | `true` | acceso o spento, con l'ingresso di 600 ms e l'uscita di 500 ms; spento e uscito non resta niente |
| `paused` | `false` | trattiene il fotogramma |
| `colours` | `FluidDictationGlowColours.Aria` | «Aurora di Aria», un colore per tema; `FluidDictationGlowColours.Originals` sono le otto palette dell'originale (colorful, mono, ocean, sunset, forest, candy, ice, gold); `FluidDictationGlowColours.fromHalo` prende i quattro colori di un alone; null lascia quelli di `style` |
| `edge` | `Bottom` | il bordo da cui sale: `Top`, `Start` e `End` seguono la direzione del testo |
| `style` | `FluidDictationGlowDefaults.Style` | ingresso (`sensitivity`, `threshold`, `attackMillis`, `releaseMillis`, `idle`), forma (`preset`, `reach`, `spread`, `flow`, `bend`, `scale`, `cornerRadius`, `strength`) e fascio dell'elaborazione (`sweep`, un `FluidVoiceGlowSweep`) |
| `layer` | `Over` | sopra il contenuto, come l'originale; `Under` dietro, visibile dove il contenuto è trasparente |
| `darkTheme` | dal tema Fluid | chiaro o scuro, dalla superficie di `MaterialTheme` |
| `reducedMotion` | `false` | anche la politica del tema: una posa fissa e centrata al livello 0,62, leggibile anche se la dettatura parte in silenzio, senza orologio |
| `ceiling` | `Dp.Unspecified` | **K-14 / P7** (contratto «Tastiera su misura» v1.1 § 3.6): tetto della luce dal bordo opposto a `edge` (dall'alto con `Bottom`). Quando è dato, il fascio è spento fino a `ceiling` (es. il bordo basso della barra della tastiera, il `top` di `canvas`) e si riaccende sfumando nei `FluidDictationGlowDefaults.CeilingFade` (**64 dp**) sotto, senza tagli dritti, a qualunque livello, in elaborazione e col movimento ridotto. Maschera solo il fascio, mai `content`. La firma JVM senza `ceiling` resta nel bytecode come `@Deprecated(level = HIDDEN)` |

`cornerRadius` va dato uguale a quello della sagoma: la luce ne segue gli angoli. `sensitivity` vale 1 perché il
livello arriva già fra 0 e 1, come il `level` dell'originale, che non applica il guadagno. Per l'audio grezzo c'è
`FluidVoiceMeter` (sotto).

L'orologio gira solo quando serve: niente fotogrammi da spento, in pausa, fuori dalla finestra, sotto `STARTED` o con
il movimento ridotto. L'alone del campo, che non ha una finestra sua, si accorge da solo di non essere disegnato: dopo
tre passi chiesti e non disegnati (campo nascosto, spec senza il fascio) si ferma, e il primo disegno lo riaccende. In
silenzio chiede un disegno ogni mezzo secondo per saperlo. In ascolto, nel silenzio, il fascio respira a 30 Hz dove il vetro concede il moto d'ambiente.

## I valori di serie (D-109)

Fonte: **D-109 della Fluid Keyboard, prototipo T14.2** (12/12/2026), che porta voice-glow 0.5.0 (9194b0e2) in
JavaScript. Valgono per tutte le app.

**«Aurora di Aria»** (`FluidDictationGlowColours.Aria`), sette colori dal centro verso fuori, poi la riga di luce:

| tema | lobi | centro | sopra | in mezzo | sotto |
|---|---|---|---|---|---|
| scuro | #5A7DFF #9A6BFF #2FD6C3 #5AA9FF #B07FFF #3F63FF #35E0B8 | #FFFFFF | #B48CFF | #4FF0D0 | #5C8CFF |
| chiaro | #2F55F0 #7B4DF0 #12B3A1 #3D8EF0 #9466F0 #2948E0 #10BD9E | #8C7BFF | #B08CFF | #6CC0FF | #2FD9B0 |

La tinta ruota piano come nell'originale (non è ferma); col movimento ridotto si ferma.

**Parametri** (`FluidDictationGlowDefaults.Style`): il preset mobile dell'originale, look glow.

| D-109 | valore | nel port |
|---|---|---|
| scale, reach, spread | 1,25 · 3 · 0,45 | `FluidVoiceGlowPreset.Mobile` (`scale` 1 nello stile vale 1,25 del preset) |
| flow, bend | 60 · 70 | idem, in dp |
| attack, release | 0,325 s · 0,86 s | `attackMillis` 325, `releaseMillis` 860 |
| idle, breatheDuration | 0,18 · 5,2 s | `idle` 0,18; il respiro di 5,2 s è fisso nel port |
| bandStrength | 1,8 al buio, 1,7 al chiaro | dal preset mobile, per tema |
| bandOffset | −50 | 50 dp dal preset mobile: il port misura le quote verso l'alto, il segno è già compreso |
| distortion | 0,62 | lo spostamento della distorsione del preset (0,62 × 120 dp a voce piena) |
| strength | 1 | 1 in entrambi i temi col preset mobile |
| coreLight | 1,8 al chiaro | non è un parametro a sé: è la velatura bianca centrale del tema chiaro, già tarata sui pixel dell'originale |
| sensitivity, threshold | 3,1 · 0,015 | in `FluidVoiceMeter`, per il livello dal microfono; il fascio riceve un livello già fra 0 e 1 (`sensitivity` 1) |

**L'elaborazione** (`FluidVoiceGlowSweep`, di serie nel fascio di Aria): i colori si raccolgono in un fascio stretto in
0,45 s con una curva che rallenta alla fine (una cubica, come un ease-out CSS); poi il fascio va da un lato all'altro,
un giro in 1,8 s, con lo scostamento 0,78 × seno del tempo e l'allungamento che vale 1 al centro e 0 ai lati. Intanto
tiene il livello 0,62; finita l'elaborazione torna al livello vero con la stessa curva, che anche al ritorno rallenta
alla fine (a metà ritorno la raccolta vale 1/8). **Da confermare col prototipo T14.2**: il ritorno «con la stessa curva»
è una lettura di D-109; se il prototipo usa la transizione in un altro modo, si cambia qui. Un cambio di verso a metà
riparte dalla posa in corso, senza salti. Il tempo del fascio parte con la
raccolta: un'elaborazione interrotta e ripresa riparte dalla posa in corso. `FluidVoiceGlow` di `engine-ui`, senza
`sweep`, tiene la sua regia di prima (600 ms, un giro in 2 s, livello 0,78).

**Movimento ridotto:** fascio fermo al centro, senza scorrimento dei colori né respiro, in una posa fissa al livello
0,62 (quello tenuto in elaborazione), che non dipende dal primo campione: leggibile anche se la dettatura parte in
silenzio, e uguale finché dura. In elaborazione un fascio stretto e fermo al centro. Vale col fascio di D-109
(`sweep`); `FluidVoiceGlow` senza `sweep` tiene la posa del livello letto all'accensione.

Per il campo dell'assistente `FluidDictationGlowDefaults.FieldStyle` tiene la taglia della capsula
(`FluidVoiceGlowPreset.Pill`) con lo stesso fascio dell'elaborazione: il preset mobile in un campo di 52 dp uscirebbe
dalla sagoma.

## Ricetta: la tastiera (K-12)

Al posto di `FluidHaloField` con `FluidHaloColours.aurora()` dietro la barra. Il fascio sale dal bordo basso e prende
tutta la zona dei tasti durante la dettatura; mentre Aria elabora scorre con `processing`. Il livello viene dal modulo
`:voice` dell'app.

```kotlin
FluidDictationGlow(
  level = { voce.livello },                        // 0–1 dal modulo :voice, letto solo nel disegno
  modifier = Modifier.fillMaxWidth().height(altezzaDeiTasti),
  active = dettatura.ascolta || dettatura.elabora,
  processing = dettatura.elabora,
  layer = FluidDictationGlowLayer.Under,           // i tasti, o la riga della dettatura, restano sopra la luce
  ceiling = altezzaDellaBarra,                     // P7: spento nella barra, sfuma nei 64 dp sotto (0.dp se il Box è la sola zona tasti)
  style = FluidDictationGlowDefaults.Style.copy(cornerRadius = raggioDellaTastiera),
) {
  RigaDellaDettatura()                             // con lo sfondo trasparente dove deve vedersi la luce
}
```

- Se `:voice` dà l'RMS grezzo del microfono, `sensitivity = 15.5f` (5 × 3,1) riproduce il guadagno dell'originale.
  Se dà i campioni PCM, passali a `FluidVoiceMeter` e dai al fascio `{ meter.drive }`.
- Di serie il preset mobile (D-109): apertura larga e luce profonda. Per una barra bassa
  `FluidVoiceGlowPreset.Field` è più contenuto.
- Il testo sopra la luce ha bisogno di un velo locale del colore del fondo, come in [voice-glow](../componenti/voice-glow.md).

## Ricetta: il pop-up di Aria (P-78)

**Il campo.** `fluidAssistantField` dà uno `FluidSearchSpec` che la barra disegna; il fascio entra dalla porta che la
barra già ha per «ciò che si disegna attorno al vetro», `FluidComposerHalo`. La barra lo chiama con la sagoma del vetro
dov'è adesso: il fascio sale dal bordo basso del vetro e ne segue gli angoli anche mentre il campo cresce. L'alone di
prima resta, sotto (`under`), e continua a sapere se il campo è aperto. Senza fascio il campo e il suo alone sono
quelli di sempre.

```kotlin
val spec = fluidAssistantField(state, action, onSend, onVoice = …, level = { meter.level })
val fascio = rememberFluidDictationGlowHalo(
  level = { meter.drive },
  active = ascolta || elabora,
  processing = elabora,
  under = spec.composer?.halo,
)
FluidScreen(…, search = spec.withComposerHalo(fascio))
```

Il fascio del campo usa di serie `FluidDictationGlowDefaults.FieldStyle`. Se la barra smette di disegnarlo si ferma da
solo dopo tre passi; comunque il suo orologio gira finché è
acceso o sta uscendo: alla chiusura del pop-up si spegne con `active = false` o esce dalla composizione insieme al
pop-up. La Perla non c'entra: i suoi stati restano quelli di `FluidAriaMark`.

**Il bordo basso dello schermo.** Lo stesso componente a tutta pagina: il preset mobile di serie è la variante
dell'originale per lo schermo, ad angoli retti finché l'app non dà il raggio del display.

```kotlin
FluidDictationGlow(
  level = { meter.drive }, modifier = Modifier.fillMaxSize(),
  active = ascolta || elabora, processing = elabora, layer = FluidDictationGlowLayer.Under,
) { ContenutoDelPopUp() }
```

**Un solo microfono alla volta.** Lo decide l'app: un `AudioRecord` e un `FluidVoiceMeter` per sessione di ascolto,
condivisi da campo, bordo e Perla. L'engine non sa quante luci leggono lo stesso misuratore e non apre niente.

## Ricetta: la luce dietro la tastiera (P-80)

Nel pop-up di Aria il fascio dal bordo basso dello schermo può stare dietro la tastiera: l'app lo posa in uno strato a
tutta altezza che ignora gli inset dell'IME, e la tastiera trasparente lo lascia vedere sfocato.

```kotlin
Box(Modifier.fillMaxSize()) {
  // Lo strato della luce: nessun imePadding, nessun inset. Arriva fino al bordo fisico dello schermo.
  // Con `canvas` (contratto v1.1, P7): `ceiling` ferma il fascio sotto la barra della tastiera sfumando nei 64 dp sotto.
  FluidDictationGlow(
    level = { meter.drive }, modifier = Modifier.matchParentSize(),
    active = ascolta || elabora, processing = elabora,
    ceiling = tettoSottoLaBarra,
  )
  // Il contenuto del pop-up, lui sì sopra la tastiera.
  ContenutoDelPopUp(Modifier.fillMaxSize().imePadding())
}
```

Il fascio non legge inset e non ritaglia al bordo della tastiera: la misura è quella che gli dà l'app, e la luce arriva
all'ultima riga di pixel. Lo prova `K12DictationGlowUiTest.noInsetIsReadSoTheBeamCanSitBehindTheKeyboard`. Due istanze in
finestre diverse hanno ciascuna il proprio orologio: per ora non restano in fase.

## Il livello dal microfono: `FluidVoiceMeter`

La porta di `audio.ts` e di `VoiceMeter.swift`: riceve fotogrammi PCM a 16 bit, mono, alla frequenza data, e
restituisce il livello. A ogni sessantesimo di secondo d'audio misura l'RMS degli ultimi 1024 campioni (zeri prima che
l'audio arrivi, come l'`AnalyserNode` dell'originale, che divide sempre per 1024), lo moltiplica
per 5 e per `sensitivity` (3,1): è `drive`. Poi soglia (0,015) con saturazione morbida e inviluppo (325 e 860 ms): è
`level`. Il tempo è quello dell'audio, quindi due flussi uguali danno gli stessi numeri, a blocchi di qualunque misura.

```kotlin
val meter = FluidVoiceMeter(sampleRate = 16_000)
// sul filo che legge il microfono
val letti = record.read(buffer, 0, buffer.size)
if (letti > 0) meter.write(buffer, 0, letti)
```

Al fascio va `{ meter.drive }`: soglia e inviluppo li fa lui, con gli stessi numeri, come l'originale con un microfono.
A chi vuole un livello già pronto (un indicatore, la Perla in ascolto) basta `{ meter.level }`. `write` da un filo
solo; `rms`, `drive` e `level` si leggono da qualunque filo. Le tre bande di frequenza dell'originale non ci sono: il
fascio le ricava dal livello, come l'originale quando riceve un livello invece di un flusso.

## Verifica

- `K12DictationGlowLogicTest`: i bordi in entrambe le direzioni, i colori D-109 e le otto palette, i valori di serie
  D-109, `withComposerHalo` che non perde campi, la superficie pubblica e la firma JVM legacy `@Deprecated(HIDDEN)`.
- `K12DictationGlowUiTest`: il livello letto senza ricomposizioni, nessun fotogramma da spento, in pausa, fuori dalla
  finestra e dopo l'uscita, il movimento ridotto fermo e leggibile, i quattro bordi a pixel, il ripiego a API 32, il
  fascio nel vetro del campo con l'alone di prima, nessun inset.
- `K14DictationGlowCeilingTest`: `ceiling` e `CeilingFade = 64.dp` a pixel (0 pixel accesi sopra `ceiling`, sfumatura
  progressiva nei 64 dp sotto, pieno sotto `ceiling + 64 dp`) in ascolto, in elaborazione, con `reducedMotion`, su API
  32, con `ceiling = 0.dp`, con `edge = Top`, contenuto sopra `ceiling` mai mascherato, zero fotogrammi a riposo.
- `P78DictationGlowBarTest` (nella sample): il fascio nella barra vera col movimento pieno, un disegno per fotogramma;
  fuori dalla barra e da spento l'orologio è fermo.
- `P78VoiceMeterTest`: silenzio, tono, rumore sotto e sopra la soglia, un picco, impostazioni dell'app e blocchi di misure
  diverse, contro i numeri di `shape` e `follow` dell'originale.
- `K12VoiceGlowEnvelopeTest` (in `engine-ui`): l'inviluppo contro l'originale con fotogrammi irregolari.
- `K12D109DefaultsTest` (in `engine-ui`): le misure D-109 del preset mobile, la raccolta, il viaggio, il livello tenuto, il
  ritorno e il movimento ridotto; senza `sweep` la regia di `FluidVoiceGlow` resta quella di prima.
- In galleria: «Elementi nuovi» → «Luce della voce» → «Il fascio della voce» (`novita.scene = voice-beam`).

Fonte e licenza MIT: [LibrariesDev-VoiceGlow](../../../LICENSES/LibrariesDev-VoiceGlow.md).
