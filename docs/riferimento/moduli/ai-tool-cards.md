<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-tool-cards.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Le schede dei risultati di Aria (da F8.124 a F8.124c)

`ToolResultDetails.card` è una proposta facoltativa dell'app che espone lo strumento. Una `ToolCard` identifica la vista con `domain`, `view` e `version`. In `fields` mette i dati JSON della vista. `open`, quando ammesso, punta alla pagina dell'app che fornisce i dati.

**Nell'app che fornisce i dati.** Usa i valori da cui costruisci il testo dello strumento. Invia la scheda insieme al testo, usando gli stessi dati e lo stesso esito. Se mancano dati obbligatori, ometti `card`. Se manca un dato facoltativo, ometti il campo corrispondente. Una scheda con più righe, come le partenze del bus, resta un solo oggetto.

```kotlin
val card = ToolCard("weather", "day", 1, buildJsonObject {
  put("place", "Firenze")
  put("date", "2026-12-10")
  put("condition", "Nuvoloso")
  put("conditionCode", "cloudy")
  put("maxC", 14)
})
val output = ToolOutput(
  text = "Giovedì a Firenze: nuvoloso, massima 14 °C.",
  result = ToolResultDetails(ToolOutcome.COMPLETED, card = card),
)
```

**In PampAI.** Scegli al massimo una scheda per risposta. Usa l'oggetto restituito da `validated()` anche se lo strumento gira in locale. Mostralo se è disponibile e hai la vista per quella versione. Se la scheda scelta non si può disegnare, resta il testo. Con più strumenti, le altre fonti possono comparire come righe. Le ricevute delle azioni seguono l'esito tipizzato.

**Nel ponte.** Sul protocollo 2 il codec scrive `result.card` come un singolo oggetto, con `open` omesso quando assente. Applica `validated()` in scrittura e lettura. Un array e due chiavi `card` invalidano la proposta. Testo, parti e altri campi del risultato continuano a viaggiare. Un client con il vecchio codec del protocollo 2 ignora la chiave nuova. Il protocollo 1 porta il testo con la stessa busta di prima. Dalla R38 (FW-16 (1)) `ToolCard.supportedCapabilities` (`ToolCardCapabilities`: `views` e `openTargets` derivati da `cardFields` e dalle regole di `open`) viene esposto anche in negoziazione tramite la capacità `BridgeProtocol.CAP_CARD_VIEWS` (`"card_views"`).

## Domini e viste della versione 1

I limiti di testo sono in unità UTF-16. I testi contengono almeno un carattere non bianco e nessun carattere di controllo. Le date sono giorni reali in formato `AAAA-MM-GG` con anno 0001–9999, le ore locali in formato `HH:mm`. I numeri sono valori JSON e gli intervalli includono i due estremi. I nomi e i valori fissi rispettano maiuscole e minuscole. `validate()` controlla la forma esatta, compresi i limiti, i campi sconosciuti e i null. `validated()` può omettere una copertina fuori regola prima di applicare lo stesso controllo.

`conditionCode` ammette `clear`, `partly_cloudy`, `cloudy`, `fog`, `drizzle`, `rain`, `heavy_rain`, `snow`, `sleet`, `thunderstorm` e `wind`. Usa un codice che corrisponde alla condizione della fonte. I campioni di FluidWeather portano il vento come misura separata. `observedAt` nella vista `weather/now` è l'ora locale di riferimento del modello. Nelle allerte, `from` e `to` sono data e ora ISO con offset, per esempio `2026-12-08T09:00+01:00`. Il testo dell'ente resta nel risultato dello strumento.

| Dominio / vista | Obbligatori | Facoltativi | Origine dei dati |
| --- | --- | --- | --- |
| `weather/day` | `place` 120, `date` data, `condition` 80 | `conditionCode`, `minC` e `maxC` −100…70 °C, minima ≤ massima quando presenti entrambe. `rainProbability` intero 0…100 % | FluidWeather `previsione_giorni` e `giorno_dettaglio`, aggregato giornaliero e dati orari |
| `weather/week` | `place` 120, `days` da 2 a 10 con `date`, `condition` 80, `conditionCode`, `minC` e `maxC` −100…70 °C con minima ≤ massima | Nei giorni, `rainProbability` intero 0…100 % | FluidWeather `previsione_giorni` |
| `weather/now` | `place` 120, `condition` 80, `conditionCode`, `temperatureC` −100…70 °C, `observedAt` ora | `feelsLikeC` −100…70 °C, `rainProbability` intero 0…100 % | FluidWeather `adesso` |
| `weather/hours` | `place` 120, `hours` da 2 a 24 con `time` ora, `conditionCode`, `temperatureC` −100…70 °C | Nelle ore, `rainProbability` intero 0…100 % | FluidWeather `previsione_oraria` e il dettaglio di `pioggia_prossime_ore` |
| `weather/alert` | `place` 120, `event` 160, `severity` fra `minor`, `moderate`, `severe`, `extreme`, `source` 120 | `from` e `to` data e ora con offset, `area` 160 | FluidWeather `allerte_ufficiali` |
| `weather/window` | `place` 120, `activity` 80, `date` data, `from` e `to` ora. Nello stesso giorno `from` viene prima di `to` | `endDate` data, non prima di `date`, per una finestra che passa la mezzanotte. `condition` 80, `conditionCode`, `temperatureC` −100…70 °C, `rainProbability` intero 0…100 %, `note` 160 | FluidWeather, i «Momenti»: la finestra migliore per un'attività |
| `weather/trip` | `legs` da 2 a 12 tappe nell'ordine del viaggio, con `place` 120, `time` ora di passaggio, `conditionCode` | `title` 120, `date` data di partenza. Nelle tappe, `condition` 80, `temperatureC` −100…70 °C, `rainProbability` intero 0…100 % | FluidWeather, il meteo lungo un viaggio |
| `weather/nowcast` | `place` 120, `from` ora del primo valore, `stepMinutes` intero 1…15, `rainMmH` da 2 a 180 intensità 0…500 mm/h. In tutto al più tre ore: `stepMinutes` × (valori − 1) ≤ 180 | `summary` 160 | FluidWeather, la pioggia minuto per minuto di `pioggia_prossime_ore` |
| `school/grade` | `subject` 120, `date` data, `valueLabel` 24 | `numericValue` 0…10, `description` 240, `kind` fra `written`, `oral`, `practical`, `other`, `countsInAverage` booleano | ClasseViva `registro_dati`, voti numerici e peso effettivo |
| `school/average` | `subject` 120, `average` 0…10 | `period` 60, `gradesCount` intero 0…20.000 | ClasseViva `registro_dati`, media ponderata delle righe filtrate e conteggio dei voti numerici |
| `school/agenda` | `date` data, `items` da 1 a 12 con `title` 160, `kind` fra `homework`, `test`, `event`, `other` | Nelle voci, `subject` 120, `time` ora | ClasseViva `registro_dati`, agenda |
| `school/timetable` | `date` data, `lessons` da 1 a 10 in ordine di `time` crescente, con `time` ora di inizio e `subject` 120. Sono ammesse lezioni con la stessa ora | Nelle lezioni, `teacher` 120, `room` 80, `planned` booleano, `hour` intero 1…12 quando si conosce il numero ufficiale | ClasseViva `cv_orario_giorno` fornisce già gli orari ordinati e indica quelli previsti |
| `school/notice` | `title` 240, `date` data | `sender` 120, `hasAttachment` e `read` booleani | ClasseViva `registro_dati`, comunicazioni |
| `bus/departures` | `stopName` 120, `departures` da 1 a 8 con `line` 24, `destination` 120, `minutes` intero 0…180 | Nelle partenze, `source` fra `live`, `estimated`, `scheduled`, `lineColor` in formato `#RRGGBB`, `delayMinutes` intero −1.440…1.440 | Fluid Transit `prossimi_passaggi` e dati del tabellone |
| `calendar/event` | `title` 160, `date` data di inizio | `time` ed `endTime` ora, `endDate` data, `place` 160, `id` 120 | Catalogo F9.2, `eventi_calendario` ed `evento_crea`. Per un evento di giornata intera basta la data |
| `calendar/day` | `date` data, `events` da 0 a 12 con `title` 160 | Negli eventi, `time` ed `endTime` ora, `place` 160 | `eventi_calendario` limitato a un giorno. L'elenco vuoto indica una lettura riuscita di una giornata libera |
| `clock/alarm` | `date` data, `time` ora | `label` 120, `repeatDays` da 1 a 7 valori distinti fra `monday`, `tuesday`, `wednesday`, `thursday`, `friday`, `saturday`, `sunday` | Catalogo F9.2, `sveglia_prossima` e `sveglia_crea`. I giorni si riportano quando noti, per esempio in creazione |
| `clock/timer` | `durationSeconds` intero 1…86.400 | `label` 120 | Catalogo F9.2, `timer_crea` |
| `music/track` | `name` 160, `artists` da 1 a 8 nomi di massimo 120 ciascuno | `album` 160, `durationMs` intero 1…86.400.000, `artworkUrl` HTTPS fino a 2.048 con host ammesso | Fluidify, brano restituito dal suo ponte e dati dei modelli musicali |
| `music/queue` | `nowPlaying` con la forma di `music/track`, `next` da 0 a 8 con `name` e `artists` con gli stessi limiti | Nel brano corrente, i facoltativi di `music/track` | Catalogo F9.2, `musica_adesso` e `musica_coda`. Brano e coda devono corrispondere allo stesso stato di riproduzione |
| `music/playlist` | `name` 160, `trackCount` intero 0…2.147.483.647 | `owner` 120 | Fluidify `playlist_details`, dettaglio della playlist scelta |
| `places/place` | `name` 120, `latitude` −90…90, `longitude` −180…180, coordinate in gradi | `region` 120 | FluidWeather `cerca_luogo` e `WeatherPlaceResolver`, valori prima dell'arrotondamento per il testo |
| `file/converted` | `name` 255, `format` 40 | `sizeBytes` intero 0…2⁵³−1, `operationId` 120 | Converter `converti_file` fornisce nome, formato, dimensione e id conversione |
| `store/app` | `name` 120, `packageName` fino a 255 con almeno due segmenti Android, `version` 64 | `channel` fra `stable` e `beta`, `status` fra `installed`, `update_available`, `downloading`, `installing`, `failed`, `not_installed`, `progress` 0…100 %, `state` 120 | Pampa Store `app` e `installa`. Il pacchetto identifica l'icona nel catalogo. La percentuale si usa quando il gestore fornisce l'avanzamento |
| `gallery/media` | `name` 255, `kind` fra `photo` e `video` | `takenAt` data e ora con offset, `width` e `height` interi 1…100.000 px, `durationMs` intero 1…86.400.000 solo con `video`, `place` 120, `album` 160, `favorite` booleano, `sizeBytes` intero 0…2⁵³−1 | MyCloud Gallery, la foto o il video trovati dai suoi strumenti. L'anteprima arriva fra le parti del risultato, mai come indirizzo remoto nella scheda |

Una proposta delle viste precedenti può omettere i campi aggiunti da F8.124b. Per una vista meteo nuova con `conditionCode` obbligatorio, se manca una condizione riconosciuta resta il testo. Vale lo stesso se per la playlist manca il conteggio.

## Copertina musicale

`artworkUrl` è facoltativo nel brano e nel brano corrente della coda. Gli host esatti ammessi sono `i.scdn.co` e `mosaic.scdn.co`. L'indirizzo usa HTTPS su porta implicita o 443, senza credenziali. Il ponte e `validated()` omettono il solo campo se l'indirizzo è fuori regola, lasciando titolo, artisti e gli altri dati validi. Chi carica la copertina applica la stessa regola a eventuali destinazioni di reindirizzamento.

Per estendere l'elenco, aggiungi il nome esatto dell'host di immagini ad `artworkHosts` in `ToolCard.kt`, insieme a prove JVM con l'host ammesso e un dominio che gli somiglia. L'elenco fa parte dell'engine distribuito alle app.

## Apertura al tocco

Per `bus/departures` è ammesso `fluidtransit://stop/<hash>`, con hash esadecimale minuscolo da 1 a 16 cifre. È la forma canonica F8.12 della pagina fermata.

Per tutte le viste `weather/*` (R36, esteso in R38 · FW-16 (3)) è ammesso l'indirizzo canonico F8.12 di FluidWeather, `fluidweather://open/<id>` con `?placeId=<n|gps>` facoltativo. `<id>` è una di queste pagine, in minuscolo: `home`, `nowcast`, `hourly`, `daily`, `precipitation`, `pressure`, `air-quality`, `sun`, `moon`, `details`, `radar`, `benchmark`, `report`, `settings`, `settings-ai`, `settings-engine`. L'unica interrogazione ammessa è `placeId`: un intero positivo che sta in un `Long`, scritto in cifre senza zeri davanti, oppure il valore riservato esatto in minuscolo `gps` (`ToolCard.WEATHER_PLACE_GPS`) per la posizione corrente. Si rifiutano altri schemi e host, percorsi diversi, altre chiavi, varianti maiuscole di `gps`, frammenti, credenziali, porte, codifiche percentuali e spazi.

Per `gallery/media` (R36) è ammesso `mycloudgallery://media/<id>`. `<id>` ha da 1 a 128 caratteri fra lettere ASCII, cifre, `-` e `_`, con un punto solo fra due di questi: `IMG_2041.jpg` sì, `..`, `.nascosto` e `nome.` no. Niente barre, spazi, codifiche percentuali, interrogazioni o frammenti.

Per le altre viste della versione 1 si omette `open` in attesa di una destinazione verificata. Quando l'indirizzo è presente e la scheda è valida, l'app che disegna dirige il tocco al pacchetto previsto. L'app che riceve l'indirizzo controlla l'accesso e risolve la pagina come per gli altri ingressi F8.12.

I riferimenti alle fonti continuano a stare in `ToolEntityRef` e `ToolSourceRef`. I file si consegnano attraverso le parti del risultato. Per l'icona Store si usa il pacchetto per localizzarla nel catalogo.
