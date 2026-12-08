<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/search.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-search ed engine-search-semantic

**La ricerca** (4.0, F8.22, `indice-ricerca` e `ricerca-in-tutte-le-app`): l'indice sul telefono per cercare nei dati
di un'app, come **Core Spotlight** (`CSSearchableIndex`, la ricerca di Note, Mail e Foto), e **«Cerca in Pampa»**, la
stessa domanda a tutte le app Pampa del telefono col ponte firmato che le app usano gia' con PampAI, coi risultati per
app come Spotlight. Pacchetti `dev.antigravity.fluidengine.search` e `dev.antigravity.fluidengine.search.semantic`.

Due moduli **opt-in**:

- **`engine-search`**: l'indice (SQLite **FTS4** del telefono, nessuna libreria nativa), l'italiano dell'engine, gli
  errori di battitura, gli inizi di parola, l'ordine per pertinenza, i pezzi di testo con le parole evidenziate, la
  cifratura con la cassaforte, l'aggiornamento a pezzi e il lavoro pesante in carica, l'aggancio al campo di ricerca che
  c'e' gia' (`FluidSearchSpec`), «Cerca in Pampa» e i vettori del significato (il confronto, non il modello). Porta
  `engine-ui`, `engine-ai-bridge`, `engine-vault` e WorkManager.
- **`engine-search-semantic`**: il **modello del significato** sul telefono, EmbeddingGemma 2 Text 270M con **LiteRT-LM**
  (`FluidLiteRtEmbedder`), lo stesso motore e lo stesso modello di MyCloud Gallery 2. A parte perche' pesa (sotto,
  «Il peso»). Il modello (157 MiB) **non** sta nel modulo: lo porta l'app, o lo presta un'altra app Pampa.

Catalogo delle firme: [`../api/search.md`](../api/search.md) e [`../api/search-semantic.md`](../api/search-semantic.md)
(generati). Il campo di ricerca e i suggerimenti sono in [`../componenti/barre.md`](../componenti/barre.md); il ponte
firmato in [`ai-bridge.md`](ai-bridge.md); la cassaforte in [`vault.md`](vault.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| un indice delle mie note (o mail, comunicazioni, foto) | `FluidSearchIndex.open(context, FluidSearchSchema.titleAndBody("note"))`, poi `index.put(documenti)` |
| campi coi pesi (titolo 3, mittente 2, corpo 1) | `FluidSearchSchema(name, version, listOf(FluidSearchField("title", weight = 3f), …))` |
| cercare | `index.search(FluidSearchQuery(testo, kinds = setOf("nota")))` → `FluidSearchResults` (titolo e pezzo coi `highlights`) |
| filtrare per data, dimensione, etichetta, sorgente **prima** del limite (F8.30) | i documenti con `size` e `attributes = mapOf("etichetta" to setOf("lavoro"))`; la domanda con `time = da..a`, `size = min..max`, `attributes = mapOf("etichetta" to setOf("lavoro"))` |
| le pagine dopo i primi risultati, coi conti giusti | `FluidSearchQuery(testo, limit = 100, offset = 100)`; `results.total` (tutti i filtrati) e `results.hasMore` |
| sfogliare coi soli filtri, senza parole («tutti i PDF di ottobre», «più grandi di 100 MB»; F8.30b) | `FluidSearchQuery("", kinds = setOf("pdf"), time = ottobre)`: i filtrati, dal più recente |
| il campo di ricerca della pagina gia' agganciato, coi gettoni dei tipi, le recenti e le parole che completano | `val state = rememberFluidSearchState(index)`, `FluidScreen(search = state.spec(prompt, kinds))` e `fluidSearchResults(state, kinds, onOpen)` nel contenuto |
| un dato da non lasciare leggibile sul disco (una password, un referto) | `FluidSearchField("secret", sensitive = true)` e `FluidSearchIndex.open(…, cipher = FluidSearchCipher.vault(section))` |
| tenere l'indice allineato ai dati, a pezzi | la mia `FluidSearchSource` e `FluidSearchIndexer(index, source).update()`; il resto in carica con `FluidSearchWork.schedule(context)` |
| far trovare i miei dati a «Cerca in Pampa» (e a PampAI) | `FluidSearchBridge.searchTool(index, FluidSearchExposure(…))` nel registry del mio `AiToolHostProvider`, e l'intent-filter `FluidSearchBridge.ActionSearch` sul provider (sotto) |
| la pagina «Cerca in Pampa» | `FluidPampaSearch.create(context)`, `rememberFluidPampaSearchState(search)`, `fluidPampaResults(state, onOpen)` |
| cercare per significato («la mail del dentista» → «Studio Odontoiatrico Rossi») | `engine-search-semantic`: `FluidLiteRtEmbedder(modello, cache)`, `FluidSemanticIndexer(index, embedder).update()` in carica, `rememberFluidSearchState(index, embedder)` |
| il significato senza il modello nella mia app | `FluidSearchBridge.remoteEmbedder(calls, authority)` verso l'app che lo tiene, che espone `FluidSearchBridge.embedTool(embedder)` |
| dati di prova (le pagine di prova, le prove) | `FluidSearchSamples` |

## Perche' SQLite FTS4 e non AppSearch

Le due strade erano AppSearch di androidx (`appsearch-local-storage` 1.1.0, il motore Icing di Google) e SQLite FTS
(FTS5 non e' garantito nel SQLite di Android; FTS4 c'e' su ogni telefono). La scelta e' **FTS4 con l'analisi e l'ordine
dell'engine**, per quattro motivi misurati:

| | SQLite FTS4 (scelto) | AppSearch, archivio locale |
|---|---|---|
| peso nell'APK | **0**: e' il SQLite del telefono | `libicing.so` 3,4 MiB in arm64-v8a, 3,6 MiB in x86_64, piu' 0,6 MB di classi (AAR 1.1.0, misurato il 25/11/2026) |
| l'italiano | l'analisi e' nostra: «l'indirizzo» sono due parole, «perché» = «perche», «riunioni» = «riunione» | le parole le taglia ICU (UAX #29): l'apostrofo fra due lettere **non** separa (WB6/WB7, «l'indirizzo» e' una parola sola; la prova `IcuWordsTest` scrive come le taglia), nessuna radice per i plurali |
| errori di battitura | il vocabolario dell'indice e la distanza di Damerau-Levenshtein | non ci sono (solo i suggerimenti per inizio, `searchSuggestion`) |
| cifratura | il testo conservato chiuso con la cassaforte, i campi riservati come impronte con chiave | nessuna: i dati stanno in chiaro nella cartella di Icing |
| ordine | BM25F coi pesi dei campi e delle varianti, calcolato in Kotlin da `matchinfo` | punteggio di Icing coi pesi delle proprieta' |
| API | `suspend`, una transazione per pezzo col suo segno | `ListenableFuture`, schemi e migrazioni di Icing |

Il vantaggio vero di AppSearch, **l'indice di sistema** (Android 12+, la ricerca del launcher), resta fuori: oggi solo i
Pixel lo leggono, e su Samsung no. Se un giorno servira', l'indice puo' copiare i suoi documenti anche li' senza cambiare
il resto (Domande di F8.22).

## L'indice

**Lo schema** ([`FluidSearchSchema`](../api/search.md)) dice i campi, il titolo e i campi dei pezzi. Ogni campo ha un
**peso** (`FluidSearchField.weight`: il titolo 3, il resto 1, a occhio dalle prove), puo' essere **non conservato**
(`stored = false`: si cerca ma non si mostra) o **riservato** (`sensitive`, sotto). **La versione** dello schema e' dell'app:
cambiandola (o cambiando i campi) l'indice si butta e si rifa' vuoto, e `rebuilt` lo dice. L'indice e' una copia: rifarlo
costa tempo, non dati.

**I documenti** ([`FluidSearchDocument`](../api/search.md)) hanno un `id` (lo stesso sostituisce), un tipo (`kind`, per i
gruppi e i gettoni: «nota», «allegato»), i campi, l'ora (`timestamp`: a parita' viene prima il piu' recente), una spinta
(`boost`) e l'indirizzo che li apre (`link`, un deep link di F8.12: lo usa «Cerca in Pampa»). Per i filtri (F8.30, sotto)
anche la dimensione in byte (`size`) e i **metadati esatti** (`attributes`: per ogni nome i suoi valori, «etichetta» →
{«lavoro», «fatture»}, «sorgente» → {«nas-casa»}).

**L'italiano** (`SearchAnalyzer`, interno):
- **accenti**: «perché», «perche'» e «perche» sono la stessa parola (NFD e via i segni; anche «ß» → «ss»);
- **apostrofi**: «l'indirizzo» sono «l» e «indirizzo»; vale per `'`, `’`, `ʼ`, `` ` `` e `´`; la parte elisa e' una parola
  vuota;
- **plurali e generi**: la radice leggera di Savoy (quella di Lucene `ItalianLightStemmer`) da 4 lettere: «riunione» e
  «riunioni» → «riunion», «amica» e «amiche» → «amic», «voto» e «voti» → «vot»;
- **parole vuote**: articoli, preposizioni semplici e articolate, «e», «o», «ma», «che». La domanda le toglie, tranne
  l'ultima parola che si sta scrivendo («la» puo' diventare «lavoro»).

**La domanda** diventa un piano: per ogni parola la radice esatta (peso 1), l'**inizio di parola** (0,9 l'ultima, che
si sta scrivendo; 0,75 le altre, come Spotlight che cerca ogni parola come inizio), e se la parola **non c'e'** le
**parole vicine** del vocabolario (un errore fino a 6 lettere, due da 7; peso 0,6 e 0,42): «riunone» trova «riunione», e
`FluidSearchResults.corrected` la dice («Risultati per riunione · cercato anche «riunone»», come nell'anteprima del
banco). Una parola che c'e' non si corregge: «rossi» non diventa «rosso». Chi scrive «verifich» sta scrivendo
«verifiche»: la radice e' piu' corta di cio' che e' scritto, e il piano la prova.

**L'ordine**: tutte le varianti vanno in un'espressione FTS4 piatta (in OR) e l'ordine si calcola in Kotlin con
**BM25F** (k1 1,2, b 0,75) sui numeri di `matchinfo`, col peso di ogni campo e di ogni variante; le lunghezze medie
sono quelle dei documenti che hanno il campo (la media di FTS4 conta le righe vuote, e un campo raro sembrerebbe
lunghissimo). Servono tutte le parole della domanda; se nessun documento le ha, vengono quelli a cui ne manca una, a
mezzo punteggio.

**I pezzi** (`FluidSearchSnippet`): il titolo intero e, sotto, il pezzo di 120 caratteri con piu' parole trovate,
cominciato a una frase vicina o a una parola, con «…» ai tagli; `highlights` dice dove sono le parole. Un inizio di
parola si evidenzia solo per la parte scritta («Riun» in «Riunione»). Nella pagina le parole trovate sono
**semibold e col colore pieno del testo** sul grigio del pezzo (`fluidSearchHighlight`), come Mail di iOS: non solo il
colore.

**Le recenti** (`addRecent`, `recents`, `removeRecent`) stanno nell'indice, chiuse con lui: si cancellano con lui
(`destroy`).

## I filtri e le pagine

**I filtri valgono prima del limite** (F8.30, E-09 di Pampa Archive). Una domanda ha al piu' 500 risultati
(`FluidSearchQuery.MaxLimit`): un filtro che l'app applicava ai risultati arrivati poteva dare zero, quando i documenti
giusti stavano dopo i primi 500 (le fatture di lavoro, recenti ma meno pertinenti). Ora i filtri li applica l'indice
mentre cerca, nella stessa query SQLite delle parole e prima della scelta per significato; poi vengono l'ordine, la
pagina e il limite:

| filtro | sulla domanda | sul documento | regola |
|---|---|---|---|
| tipi | `kinds = setOf("pdf")` | `kind` | uno dei tipi (come prima) |
| data | `time = da..a` (millisecondi, estremi compresi; «da ieri» e' `ieri..Long.MAX_VALUE`) | `timestamp` | senza data non passa |
| dimensione | `size = min..max` (byte, estremi compresi) | `size` | senza dimensione non passa |
| metadati esatti | `attributes = mapOf("etichetta" to setOf("lavoro", "casa"), "sorgente" to setOf("nas-casa"))` | `attributes` | dentro un nome basta uno dei valori; i nomi valgono tutti insieme; un nome con l'insieme vuoto non filtra |

I metadati si confrontano **interi** (maiuscole comprese), non si cercano per parola e non vanno alle altre app
(«Cerca in Pampa» non li manda). Stanno **in chiaro** nel file dell'indice, come `kind` e `link`: un'etichetta che dice
troppo va nei campi riservati, non qui. Tornano nei risultati (`FluidSearchHit.size` e `attributes`), per la riga.

**Le pagine**: `offset` salta i primi risultati (la seconda pagina da 100 e' `offset = 100`). `FluidSearchResults.total`
conta **tutti** i risultati filtrati, uguale in ogni pagina; `offset` dice da dove parte la pagina e `hasMore` se ce
n'e' un'altra. A parita' di punteggio e di data l'ordine e' quello d'ingresso nell'indice: nessun risultato si ripete o
si perde fra due pagine, finche' l'indice non cambia (`generation`).

**Senza parole, coi soli filtri** (F8.30b): una domanda col testo vuoto (o di soli spazi) e almeno un filtro (`kinds`,
`time`, `size` o un metadato con dei valori) **sfoglia**: dà tutti i documenti che passano i filtri, con lo stesso
totale vero e le stesse pagine. Non ci sono parole che dicano cosa è più pertinente, quindi l'ordine è **dal più
recente** (`timestamp` decrescente, come Recenti di File e come la ricerca di Mail a campo vuoto), poi quelli **senza
data**, e a parità l'ordine d'ingresso nell'indice. Il conto e la pagina li fa SQLite (`COUNT`, `LIMIT` e `OFFSET`):
sfogliare migliaia di file costa una pagina, non tutto l'indice. I risultati hanno punteggio 0, `byWords` e `byMeaning`
falsi, titolo e pezzo senza evidenze; il significato non c'entra (`meaning` si ignora). Un testo vuoto **senza** filtri
resta senza risultati, come prima, e il campo di ricerca di serie (`rememberFluidSearchState`) cerca solo quando c'è
scritto qualcosa: lo sfogliare lo chiama l'app (la pagina di un'etichetta, «I PDF», «I file grandi»). «Cerca in Pampa»
non sfoglia: il ponte rifiuta una domanda vuota, quindi un'altra app non può elencare i documenti.

```kotlin
val ottobre = inizioOttobre..fineOttobre
val pdf = index.search(FluidSearchQuery("", kinds = setOf("pdf"), time = ottobre, limit = 100))
val grandi = index.search(FluidSearchQuery("", size = 100L * 1024 * 1024..Long.MAX_VALUE))
```

**Un indice di prima** si apre **senza rifarsi**: all'apertura prende la colonna della dimensione e la tabella dei
metadati (`rebuilt` resta falso). I documenti di prima non hanno dimensione ne' metadati finche' l'app non li rimanda:
un'app che vuole i filtri su tutto rimanda i suoi documenti una volta (per esempio azzerando il segno delle sorgenti).

```kotlin
index.put(FluidSearchDocument("f42", mapOf("title" to "Fattura Enel", "body" to testo), kind = "pdf",
  timestamp = modificato, size = byte, attributes = mapOf("etichetta" to setOf("lavoro"), "sorgente" to setOf("nas-casa"))))
val pagina = index.search(FluidSearchQuery("fattura", limit = 100, offset = 0,
  time = trentaGiorniFa..Long.MAX_VALUE, attributes = mapOf("etichetta" to setOf("lavoro"))))
// pagina.total = tutte le fatture di lavoro dell'ultimo mese; pagina.hasMore = ce ne sono altre dopo queste 100
```

## Le API della R36: togliere per filtro, leggere per id, sfogliare senza contare

Per gli indici grandi (200 000 documenti nella prova `FluidSearch200kBenchmark`):

| ho bisogno di… | uso |
|---|---|
| togliere tutti i documenti di una sorgente o di un tipo (un NAS scollegato, un account tolto) | `index.deleteMatching(kinds = setOf("pdf"), attributes = mapOf("sorgente" to setOf("nas-casa")))` → quanti ne ha tolti |
| i campi conservati di alcuni documenti, per id | `index.get(ids)` → `Map<id, campi>`; `index.get(ids, includeSensitive = false)` senza i campi riservati |
| sfogliare per pagine senza contare tutto (una lista lunga che scorre) | `index.search(query, includeTotal = false)`: `hasMore` esatto, `total` = righe raggiunte |

**`deleteMatching(kinds, attributes)`** toglie in una transazione i documenti che passano i filtri, con le stesse regole
di `FluidSearchQuery` (un tipo fra `kinds`; per ogni nome di `attributes` con dei valori, almeno uno; un nome con
l'insieme vuoto non filtra), senza leggere il testo conservato: aggiorna le parole del vocabolario, le lunghezze dei
campi, i vettori e i metadati. Dà quanti documenti ha tolto. I **segni delle sorgenti restano** quelli di prima.
- **Serve almeno un filtro** (R36-B): con `kinds` vuoto e nessun metadato con dei valori lancia
  `IllegalArgumentException` e non tocca niente. Svuotare l'indice per sbaglio lasciando i segni avanti vorrebbe dire
  che le sorgenti non rimandano più i documenti tolti; per svuotare tutto c'è `deleteAll()`, che fa ripartire anche i
  segni.
- **Liste lunghe** di valori (o di tipi) vanno bene: si leggono a blocchi di 500, sotto il tetto di **999 argomenti** di
  una domanda SQLite sui telefoni da Android 8 ad Android 11 (API 26–30, SQLite prima della 3.32). Ogni domanda di
  `deleteMatching` è controllata contro quel tetto anche dove SQLite ne accetterebbe di più.

**`get(ids, includeSensitive = true)`** legge i campi conservati (quelli con `stored`) dei documenti chiesti, a blocchi:
gli id assenti non ci sono nella mappa, i doppi si leggono una volta, un documento senza campi conservati ha la mappa
vuota. Con la cassaforte apre il testo come la ricerca.

**`search(query, includeTotal)`** con `includeTotal = false`, per lo sfogliare **senza parole** (solo i filtri), non
conta tutte le righe che passano i filtri: legge la pagina e una riga in più. `hasMore` resta esatto, `total` dice le
righe raggiunte (`offset` + la pagina, più quella dopo se c'è; zero con la pagina vuota). Le ricerche per parole o per
significato danno sempre il totale esatto. `search(query)` è sempre il conto intero (R36-B: `includeTotal` non ha un
valore di serie, che non si usava mai: `search(query)` va all'altra funzione).

**Sotto, senza cambiare le API.** Le ricerche per parole tengono solo i migliori `offset + limit` (un mucchio, non
tutta la lista ordinata), e il totale resta quello vero; la fusione con il significato usa il rango per parole anche dei
documenti fuori dalla pagina. I filtri per metadato usano l'indice coprente `attrs(key, value, rid)` (un indice di prima
si aggiorna all'apertura, senza rifarsi). Il vocabolario per gli errori di battitura resta in memoria fra le scritture e
si aggiorna solo nelle parole toccate; una domanda con `typos = false` non lo carica.

## I dati sensibili

Con un [`FluidSearchCipher`](../api/search.md) (di solito `FluidSearchCipher.vault(section)` di una sezione
`VaultAccess.Device()`):
- **il testo conservato** (titoli e pezzi), le **recenti** e i **vettori** si chiudono sul disco, legati al documento;
- **i campi riservati** (`sensitive = true`) entrano nell'indice come **impronte** HMAC-SHA256 con una chiave dell'indice
  (64 bit; la chiave sta chiusa nella cassaforte): il file non contiene ne' il testo ne' le parole. Si trovano per parola
  intera e per inizio (da 3 lettere), **non** con gli errori di battitura; non vanno mai nel modello del significato e
  mai alle altre app (`FluidSearchQuery.includeSensitive` falso nel tool del ponte).

Cosa resta leggibile: le radici delle parole dei campi **non** riservati (l'indice delle parole e' fatto di loro) e
quanti documenti ci sono, come Core Spotlight, che protegge l'indice con la classe dei file e non parola per parola.
Una chiave che non apre piu' (telefono nuovo, Keystore azzerato) rifa' l'indice vuoto (`rebuilt`); una sezione solo
chiusa (all'impronta) no: l'errore arriva all'app, che la apre e riprova (`FluidSearchCipher.isLost`).

## L'aggiornamento a pezzi e il lavoro in carica

L'app dice da dove vengono i documenti con una [`FluidSearchSource`](../api/search.md): `changes(cursor, limit)` da' le
nuove, le cambiate e le tolte da un segno in poi. [`FluidSearchIndexer`](../api/search.md) le applica **a pezzi**
(`FluidSearchIndexPolicy.chunk`, 100): ogni pezzo entra **col suo segno in una transazione sola**, cosi' un'app chiusa a
meta' riparte dal pezzo dopo (`FluidSearchIndexingTest`).

- **Con l'app aperta** (`update()`) si fa il lavoro leggero, fino a `foregroundDocs` (300).
- **Una sorgente che non va avanti** (`hasMore` vero, niente modifiche e lo stesso segno) ferma il giro con
  `FluidSearchProgress.error` e `hasMore` falso (R3): la stessa domanda darebbe la stessa pagina, e in primo piano non
  c'e' una scadenza. Una pagina vuota col segno nuovo (una sorgente che salta cio' che non indicizza) va bene.
- **Il resto e' pesante**: `FluidSearchWork.schedule(context)` lo mette in coda per WorkManager **solo in carica e con la
  batteria non scarica** (e solo in Wi-Fi con `heavyNeedsWifi`, per una sorgente che scarica). Il lavoro
  (`FluidSearchWorker`) chiede alla `Application` dell'app (`FluidSearchHost.fluidSearchJobs`) cosa far girare, un giro
  fino a 8 minuti, e si rimette in coda se resta lavoro. `FluidSearchWork.heavyAllowedNow` dice se lo si puo' fare
  adesso in primo piano (in carica, senza risparmio energetico ne' caldo).
- **I vettori** ([`FluidSemanticIndexer`](../api/search.md)) sono sempre lavoro pesante: il modello costa decine di
  millisecondi per pezzo di testo.

## L'aggancio al campo di ricerca

**La lingua** (F8.52, F8.53): di serie le parole delle pagine del modulo sono quelle della lingua del telefono
(`FluidSearchLabels.of(FluidLanguage.current)` in `state.spec`, `fluidSearchResults` e, per «Cerca in Pampa», in `spec` e
`fluidPampaResults`; `FluidSearchResultRow` quella della composizione). Parole proprie si passano: `labels =
FluidSearchLabels.english()` o una copia. Le parole del campo (la X, le frecce, il contatore) sono di engine-ui e arrivano
da `LocalFluidLabels`.

[`rememberFluidSearchState`](../api/search.md) da' lo stato di una ricerca: il testo, i gettoni, i risultati (un valore
intero, scritto dal filo principale: regola F7.21), le recenti e le parole che completano. `state.spec(prompt, kinds)` e'
il campo di serie (`FluidSearchSpec.search`) gia' agganciato:
- **i gettoni dei tipi**: la fila delle pillole (`fluidSearchKindFilters`) che, scelte, diventano gettoni nel campo
  (F6B.8b) e tengono solo quel tipo;
- **i suggerimenti** sopra i risultati: a campo vuoto le **recenti** con la ✕ (`FluidSearchSuggestions`), scrivendo le
  **parole dell'indice che completano** quella che si scrive (al piu' 3);
- **l'invio** ricorda la domanda fra le recenti; anche aprire un risultato;
- **la rotazione** (R4): il testo, i gettoni e il campo aperto stanno nel `Bundle`, e restano gli stessi anche quando
  l'indice cambia (null mentre si apre, poi aperto). I risultati non si salvano: si rifanno dalla domanda. Lo stesso per
  `rememberFluidPampaSearchState` (il testo e il campo aperto).

Nel contenuto della pagina `fluidSearchResults(state, kinds, onOpen, meta)` mette i **gruppi per tipo** («NOTE · 2»,
«TRASCRIZIONI · 1»), una riga per risultato col titolo e il pezzo evidenziati (la `FluidListRow` col sottotitolo
annotato, F8.22), la riga «Risultati per … · cercato anche …» quando la parola e' corretta e «Nessun risultato per …»
solo dopo una ricerca finita. **Un indice che non risponde** (la cassaforte chiusa, un file illeggibile, un indice chiuso
dall'app) non e' «nessun risultato»: `state.failure` ha l'errore, i risultati sono vuoti per la domanda di adesso (non
restano quelli di prima) e la pagina dice «Impossibile cercare adesso» (`FluidSearchLabels.failed`); la domanda dopo
riprova (R3). Un modello del significato che non parte invece non e' un errore: restano i risultati per parole. Si cerca **60 ms** dopo l'ultima lettera (`FluidSearchDefaults.DebounceMillis`); il
significato **300 ms** dopo (come il selettore di foto), da 4 lettere.

**Il movimento.** I risultati che cambiano mentre si scrive cambiano **nitidi e subito**, come Spotlight: li muove il
dito. Cio' che l'app aggiunge da sola dopo (il significato, un'app che risponde piu' tardi in «Cerca in Pampa») **arriva
sfocato** in 300 ms (`fluidSearchArrival`, R7); con «Riduci movimento» arriva fermo. Il valore si legge nel layer:
nessuna ricomposizione per fotogramma.

**TalkBack**: ogni riga e' un pulsante col titolo e il pezzo; le intestazioni dei gruppi sono titoli; quanti risultati ci
sono lo dice un'area viva («3 risultati»). «Nessun risultato per …» l'area viva lo dice solo a ricerca finita, come la
riga scritta (R4: prima lo annunciava alla prima domanda, mentre la ricerca era ancora in corso).

## «Cerca in Pampa»

La domanda va a tutte le app Pampa che la sanno ricevere, **col ponte firmato** di `engine-ai-bridge` (nota del piano):
una chiamata Binder fra app con la stessa firma, mai la rete.

**Chi risponde** (ogni app con un indice) aggiunge il tool della ricerca al registry che il suo `AiToolHostProvider`
espone gia' a PampAI, **coi tipi da mostrare** (`FluidSearchExposure.kinds`: di serie nessuno, R3, come Spotlight che
trova solo cio' che l'app gli dona; `null` li mostra tutti, anche quelli futuri), e l'azione `FluidSearchBridge.ActionSearch` al suo provider, che lo rende visibile a chi cerca
(Android 11+; i `<queries>` li dichiara il modulo):

```kotlin
override fun registry() = ToolRegistry(
  graph().tools + FluidSearchBridge.searchTool(graph().searchIndex, FluidSearchExposure(
    kinds = setOf("nota", "allegato"),                 // le note private restano fuori
    kindLabels = mapOf("nota" to "Note", "allegato" to "Allegati"),
    locked = { graph().appLock.isLocked },             // engine-security: bloccata, non risponde coi dati
  )),
  graph().groups + FluidSearchBridge.Group,
)
```

```xml
<provider android:name=".bridge.NotesToolHostProvider" android:authorities="${applicationId}.ai.tools" android:exported="true">
  <meta-data android:name="dev.antigravity.fluidengine.ai.TOOL_HOST" android:value="1" />
  <intent-filter><action android:name="dev.antigravity.fluidengine.search.SEARCH" /></intent-filter>
</provider>
```

Il tool si chiama `cerca_in_pampa` (`FluidSearchBridge.ToolName`): risponde coi **risultati tipizzati** del protocollo 2
(titolo, pezzo e dove sono le parole, tipo, ora, indirizzo) e col testo per un modello, cosi' **anche PampAI** puo'
cercare nelle note e nella posta senza un tool scritto a mano per ogni app. Legge e basta: nessuna conferma. I campi
riservati non si cercano e non escono mai; un'app bloccata risponde «bloccata» senza dati. Il blocco (`locked`) si
rilegge prima di interrogare l'indice e prima di consegnare (R1): se la persona blocca l'app mentre il modello calcola il
vettore, la risposta è «bloccata» e vuota.

**Chi cerca**: [`FluidPampaSearch`](../api/search.md) trova le app (`discoverApps`: il catalogo di ogni ospite del ponte,
che stabilisce anche il protocollo 2), le chiama **insieme** (2,5 s al piu' per app) e restituisce un valore a ogni
risposta: i gruppi restano **nell'ordine delle app**, niente salti mentre si legge. La domanda porta la lingua di chi
cerca (`FluidPampaSearch(language = "en")`, `create(context, embedder, language)`; di serie «it», R3). Con un modello del significato il
vettore della domanda si calcola **una volta** e va a tutte: chi ha i vettori dello stesso spazio li confronta (MyCloud
Gallery compresa, che usa lo stesso modello). `fluidPampaResults` mostra «Cercato sul telefono, in 5 app» (o «Cerco in 2
app…»), un gruppo per app («PAMPA MAIL · 2») e la riga di un'app bloccata, che la apre. `FluidPampaSearch.open` apre un
risultato nella sua app (solo in quella).

## Il significato: `engine-search-semantic`

**Il modello** e' **EmbeddingGemma 2 Text 270M** per LiteRT-LM (`FluidEmbeddingModels.EmbeddingGemma2Text270M`:
litert-community, Apache-2.0, non «gated», 164 626 432 byte, SHA-256 `2d079ee2…`), lo stesso file delle domande di MyCloud
Gallery 2: piu' di cento lingue, l'italiano compreso, 768 dimensioni (Matrjoska fino a 128), **senza prefissi** (la scelta
di MyCloud: con i prefissi di EmbeddingGemma i risultati sulle dieci domande di prova non migliorano). I vettori si
salvano a 8 bit con la scala: l'errore sul coseno sta sotto 0,002 (misurato).

**Il confronto** sta in `engine-search` (`FluidSearchQuery.meaning`): il coseno con tutti i pezzi, e passano quelli a
**1,75 scarti tipo sopra la media** (`FluidSearchIndex.MeaningMinZ`) e quelli a 0,03 dal migliore (`NearTop`: le due mail
dello stesso studio in un indice piccolo). Parole e significato si uniscono **per rango** (k = 10; le parole pesano 1, il
significato 0,8): chi ha la parola esatta resta in cima.

**Le misure** (le prove le rifanno sul tablet; i numeri del Tab S9 sono nel rapporto di F8.22):

| | valore | fonte |
|---|---|---|
| modello | 157 MiB sul disco | il file |
| libreria nativa | `liblitertlm_jni.so` 22,2 MB arm64-v8a, 26,4 MB x86_64, **non compressa nell'APK** (allineamento a 16 KB) | AAR 0.18.1 |
| avvio del motore | 0,48–0,57 s sul PC (CPU); 0,39 s sull'S25 col modello per percorso | sonda sul PC, MyCloud Gallery P4 |
| un vettore | 43–50 ms sul PC (CPU); 53–58 ms sull'S25; 27 ms sul S26 Ultra | sonda, MyCloud, scheda del modello |
| memoria del motore | ~330 MB mentre e' acceso | Google (S26 Ultra), MyCloud |
| le dieci domande di prova | 9 su 10 col documento giusto fra i primi tre (l'altra: «quando scade la luce» per la bolletta) | `FluidSemanticSearchTest` |

**Dove sta il modello.** 157 MiB per ogni app che cerca per significato sono troppi: e' una delle Domande di F8.22. Il
contratto e' pronto per tenerlo **una volta sola** sul telefono: l'app che lo ha espone `FluidSearchBridge.embedTool` e
le altre chiedono i vettori con `FluidSearchBridge.remoteEmbedder` (fino a 32 testi per chiamata). Il tool impone il
tetto (R3): oltre `MaxEmbedTexts` testi risponde con un errore senza calcolarne nessuno (fra due app l'ospite del ponte
lo ferma gia' con lo schema; dentro l'app, nell'orchestratore di PampAI, no), e un testo oltre 4 096 caratteri arriva al
modello tagliato (ne legge comunque 256 parti di parola). Il motore va acceso
quando si apre la ricerca e spento quando si chiude (`release`).

**LiteRT-LM e il build.** `litertlm-android` 0.18.1 e' compilata con Kotlin 2.4: il modulo la legge con
`-Xskip-metadata-version-check` e toglie kotlin-reflect e le coroutine che porta (come MyCloud Gallery 2); le regole R8
tengono il pacchetto `com.google.ai.edge.litertlm` (la parte nativa chiama per nome). Le classi della libreria sono
bytecode Java 21: sulla JVM delle prove (Java 17) non si caricano, quindi le prove usano i **vettori veri** calcolati una
volta sul PC (`fluid-search/meaning-embeddinggemma2-270m.tsv`) e il motore si prova sul tablet.

## L'API per le app Pampa

| app | cosa indicizza | come |
|---|---|---|
| **Pampa Notes** | note, trascrizioni (per paragrafo), PDF allegati (il testo dai visori di `engine-viewer`) | uno schema `title`/`body`/`folder`, `kind` «nota», «trascrizione», «allegato»; la sorgente dal `updatedAt` di Room; risponde a «Cerca in Pampa» |
| **Pampa Mail** | i messaggi salvati: oggetto, mittente (peso 2), corpo | `FluidSearchField("from", 2f)`; i corpi lunghi con `stored = false` e il pezzo dal riassunto; la cassaforte per le caselle protette; il significato per «la mail del dentista» |
| **MyCloud Gallery** | nomi, album, luoghi, il testo letto nelle foto | l'indice delle parole qui; i vettori delle foto restano i suoi (stesso spazio): risponde a «Cerca in Pampa» col vettore della domanda che arriva |
| **PampAI** | le conversazioni passate | e' anche il cliente: cerca nelle altre app con lo stesso tool (`cerca_in_pampa`), e puo' tenere il modello per tutti |
| **ClasseViva** | voti, comunicazioni, agenda | `kind` «voto», «comunicazione», «compito»; il blocco dell'app in `locked` |

## Trappole

- **L'indice e' una copia**: la verita' sta nei dati dell'app. Dopo `rebuilt` l'app rimanda tutto (i segni delle
  sorgenti ripartono da soli).
- **Le transazioni di SQLite sono del filo che le apre**: l'indice ha un filo suo, e una scrittura che sospende (la
  cassaforte che cifra) riprende su quello. Non chiamare il `SQLiteDatabase` dell'indice da fuori.
- **`close()` con un'operazione in corso** chiude il database appena l'operazione finisce, sul filo dell'indice (R3:
  prima una scrittura che aspettava la cassaforte restava a meta' e il file restava bloccato, «database is locked» alla
  riapertura). Dopo `close()` ogni chiamata lancia `IllegalStateException` («e' chiuso»). Per cancellare anche il
  file, `destroy()`, che aspetta.
- **Un campo riservato non si trova con gli errori di battitura** e non da' pezzi alle altre app: e' voluto.
- **`deleteMatching()` senza filtri lancia** (R36-B): non e' un modo di svuotare l'indice. Per quello `deleteAll()`, che
  fa ripartire anche i segni delle sorgenti.
- **`searchTool(index)` senza tipi non mostra niente** alle altre app (R3): elenca `kinds` (o `null` per tutti). Un
  `maxHits` fuori da 1..500 si ferma quando nasce l'esposizione.
- **Il significato vuole i vettori dello stesso spazio**: `useMeaningSpace` butta quelli di un modello diverso, e
  `usesMeaningSpace` dice se una domanda per significato ha senso.
- **Un'app che risponde a «Cerca in Pampa» senza l'intent-filter** non si vede dalle altre app su Android 11+ (si vede
  solo da chi ha `QUERY_ALL_PACKAGES`, come PampAI).
- **Il modello non va nell'APK di serie**: si scarica col consenso, o lo presta l'app che lo tiene.

## Prove

- `engine-search/src/test` (JVM e Robolectric, col SQLite FTS4 vero): `SearchTextTest` (accenti, apostrofi, radici,
  distanza, il piano, i pezzi, BM25F), `FluidSearchIndexTest` (il corpus italiano: errori, accenti, apostrofi, plurali,
  inizi, pertinenza, pezzi, tipi, cambi, recenti, schema nuovo), `FluidSearchCipherTest` (il file non contiene testo,
  parole riservate e recenti; la chiave persa), `FluidSearchIndexingTest` (i pezzi col segno, l'errore a meta', il lavoro
  in carica coi vincoli), `FluidSemanticSearchTest` (i vettori veri: «la mail del dentista», le dieci domande, parole e
  significato insieme), `FluidPampaSearchTest` (due app finte e il ponte vero: per app, la firma diversa, l'app bloccata,
  il significato una volta sola, i campi riservati), `IcuWordsTest` (le parole di ICU e le nostre). R3: `R3SearchTest`
  (il tetto del tool dei vettori dentro l'app e alla porta del ponte, la sorgente che non va avanti, i tipi di serie, il
  tetto dei risultati) e `R3SearchStateTest` (l'errore dell'indice nello stato, il modello che non parte, la lingua).
  F8.30: `F8p30SearchFiltersTest` (700 fatture, le 100 giuste oltre i primi 500: data, dimensione, etichetta e
  sorgente le trovano tutte e il totale le conta; le pagine non si sovrappongono; senza data o dimensione non si passa;
  i metadati tornano nei risultati e cambiano col documento; il significato rispetta i filtri; un indice di prima si
  apre senza rifarsi). F8.30b: `F8p30bSearchBrowseTest` (senza parole: tutti i PDF dal più recente col totale vero, i
  PDF di un periodo, i file grandi, le pagine senza doppioni, quelli senza data in fondo, il testo vuoto senza filtri
  che resta vuoto). R36: `FluidSearchScaleTest` (il piano di SQLite con FTS4 in testa e l'indice coprente dopo la
  migrazione, il vocabolario caldo che segue le scritture e una scrittura fallita che non lo cambia, lo sfogliare senza
  conteggio, i migliori in cima col totale giusto anche col ripiego, la fusione col rango oltre la pagina, `get` a
  blocchi, `deleteMatching` che aggiorna vocabolario, filtri e vettori), `R36SearchDeleteMatchingTest` (sul SQLite
  LEGACY di Robolectric, con il tetto di 999 argomenti come su API 26–30: `deleteMatching` senza filtri lancia e non
  tocca niente, oltre mille valori e mille tipi a blocchi) e `FluidSearch200kBenchmark` (200 000 documenti, con
  `-Dfluid.search.benchmark=true`).
- `sample/src/testDebug/.../novita/F8p22SearchUiTest.kt` (Compose): i gruppi e la parola corretta, TalkBack, il
  significato che arriva sfocato e fermo con «Riduci movimento», «Cerca in Pampa» con le cinque app della galleria.
  `R3m3FilesSearchTest.kt`: la cassaforte chiusa sotto la ricerca non dice «Nessun risultato», non lascia i risultati di
  prima e ricordare la domanda non fa cadere l'app. R4: `sample/.../r4/R4MuseRicercaDiagnosticaUiTest.kt` (TalkBack non
  dice «Nessun risultato» mentre cerca; dopo una ricreazione restano testo, gettoni e campo aperto, anche con l'indice
  che si riapre, e la ricerca di «Cerca in Pampa» e dello sfoglia-file).

## Dove guardare

- `engine-search/src/main/kotlin/dev/antigravity/fluidengine/search/FluidSearchIndex.kt` — l'indice, le tabelle, la
  cifratura, i vettori.
- `.../SearchAnalyzer.kt` — l'italiano; `.../SearchRanking.kt` — il piano, BM25F, i pezzi.
- `.../FluidSearchIndexing.kt` — la sorgente, l'aggiornamento a pezzi, il lavoro in carica, il contratto del modello.
- `.../FluidSearchUi.kt` — lo stato, il campo, i risultati; `.../FluidSearchBridge.kt` e `.../FluidPampaSearch.kt` — «Cerca
  in Pampa».
- `engine-search-semantic/.../FluidLiteRtEmbedder.kt` — il motore e il modello.
- `sample/.../novita/F8p22Scenes.kt` — le quattro scene della galleria.
