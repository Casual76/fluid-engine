<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/README.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Catalogo API (generato)

Generato da `scripts/gen_api_catalog.py` sull'engine **4.0.0-dev**. **Non si modifica a mano**: si rigenera a ogni release. Una riga per dichiarazione pubblica, con la firma com'e' nel codice (i valori predefiniti piu' lunghi sono accorciati con «…») e la prima frase del KDoc. Il perche' e le trappole stanno nelle schede in `../componenti/` e `../moduli/`.

Per cercare: `grep -rn "NomeComponente" references/api/`.

| famiglia | file | dichiarazioni |
|---|---|---|
| [Schermata e scheletro](schermata.md) | 19 | 217 |
| [Barre di navigazione e di azione](barre.md) | 27 | 429 |
| [Contenuto: righe, card, liste, identità, testo, file](contenuto.md) | 66 | 624 |
| [Contenuto web chiuso (FluidWebContent)](contenuto-web.md) | 1 | 23 |
| [Grafici: ciambella, barre, linea, legenda, scrubber e quadrante](grafici.md) | 5 | 91 |
| [Condivisione: foglio, copia preparata, immagine, PDF e stampa](condivisione.md) | 15 | 189 |
| [Controlli](controlli.md) | 32 | 445 |
| [Menu, pop-up, fogli, avvisi, notifiche](menu-modali.md) | 22 | 236 |
| [Prima volta: benvenuto e novità, permessi, sfondi vivi, primo fotogramma](prima-volta.md) | 5 | 73 |
| [Pressione, gesto e movimento](movimento.md) | 13 | 366 |
| [Luce della voce e testo dal vivo (FluidVoiceGlow, FluidLiveDictationText)](voice-glow.md) | 3 | 50 |
| [Vetro](vetro.md) | 37 | 291 |
| [Aspetto, aggiornamento in-app, parole, licenze](impostazioni.md) | 10 | 138 |
| [Tema, forma, tipo](tema.md) | 13 | 180 |
| [Icone (FluidIcons)](icone.md) | 5 | 232 |
| [Fluid-physics](fluid-physics.md) | 10 | 54 |
| [Pagine e navigazione](pagine.md) | 15 | 164 |
| [Aptica](aptica.md) | 4 | 78 |
| [Suggerimenti e tutorial](tutorial.md) | 3 | 31 |
| [engine-foundation](foundation.md) | 36 | 508 |
| [engine-storage](storage.md) | 4 | 47 |
| [engine-net](net.md) | 4 | 34 |
| [engine-config](config.md) | 2 | 11 |
| [engine-update](update.md) | 2 | 14 |
| [engine-widget](widget.md) | 8 | 107 |
| [engine-wear](wear.md) | 24 | 146 |
| [engine-wear-sync](wear-sync.md) | 8 | 92 |
| [engine-richtext](richtext.md) | 9 | 104 |
| [engine-vault](vault.md) | 11 | 135 |
| [engine-security](security.md) | 7 | 86 |
| [engine-viewer](viewer.md) | 65 | 523 |
| [engine-sync](sync.md) | 13 | 179 |
| [engine-revisions](revisions.md) | 2 | 18 |
| [engine-auth](auth.md) | 9 | 52 |
| [engine-auth-google](auth-google.md) | 2 | 17 |
| [engine-qr](qr.md) | 1 | 3 |
| [engine-share-in](share-in.md) | 3 | 88 |
| [engine-ime-link](ime-link.md) | 10 | 177 |
| [engine-media](media.md) | 14 | 190 |
| [engine-ink](ink.md) | 12 | 181 |
| [engine-editor](editor.md) | 15 | 213 |
| [engine-editor-select](editor-select.md) | 3 | 12 |
| [engine-notify](notify.md) | 9 | 69 |
| [engine-account](account.md) | 37 | 1198 |
| [engine-account-host](account-host.md) | 25 | 319 |
| [engine-account-ui](account-ui.md) | 3 | 27 |
| [engine-account-sync](account-sync.md) | 4 | 81 |
| [engine-people](people.md) | 40 | 883 |
| [engine-push-fcm](push-fcm.md) | 1 | 11 |
| [engine-transfer](transfer.md) | 8 | 83 |
| [engine-files](files.md) | 6 | 166 |
| [engine-audio](audio.md) | 5 | 52 |
| [engine-playback](playback.md) | 3 | 44 |
| [engine-transcript](transcript.md) | 2 | 28 |
| [engine-search](search.md) | 8 | 159 |
| [engine-search-semantic](search-semantic.md) | 2 | 9 |
| [engine-scan e engine-scan-core](scan.md) | 11 | 130 |
| [engine-map](map.md) | 17 | 229 |
| [engine-health](health.md) | 8 | 148 |
| [engine-diagnostics](diagnostics.md) | 12 | 127 |
| [engine-feedback](feedback.md) | 6 | 73 |
| [engine-ai: provider e modelli](ai-provider.md) | 19 | 215 |
| [engine-ai: orchestratore, router, tool](ai-orchestrator.md) | 19 | 303 |
| [engine-ai: chiavi, rete, voce](ai-chiavi-rete-voce.md) | 17 | 203 |
| [engine-ai-bridge](ai-bridge.md) | 47 | 1101 |
| [engine-ai-mcp](ai-mcp.md) | 10 | 159 |
| [engine-ai-memory e i ricordi di engine-ai](ai-memory.md) | 11 | 139 |
| [engine-ai-local](ai-local.md) | 12 | 121 |
| [engine-ai-live](ai-live.md) | 5 | 120 |
| [engine-ai-ui](ai-ui.md) | 50 | 505 |

Le icone fanno eccezione: in [icone.md](icone.md) il set è una tabella con una riga per icona (il nome, quello di Material Symbols, la variante piena), non una riga per dichiarazione.

Anche generato: [versioni.md](versioni.md) — una riga per versione dal CHANGELOG, con le voci BREAKING.
