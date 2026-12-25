<#
.SYNOPSIS
  Collega il Fluid Engine a un'app Android.

.DESCRIPTION
  Fa tre cose, e le dice tutte:
    1. inserisce nel settings.gradle dell'app il blocco che include i moduli dell'engine;
    2. scrive engine.properties con la versione agganciata;
    3. stampa le righe di dipendenza da incollare nei moduli che useranno l'engine.

  E' idempotente: rieseguirlo aggiorna il blocco esistente invece di aggiungerne un altro.

.PARAMETER AppRoot
  La cartella del progetto Gradle dell'app (quella con settings.gradle).

.PARAMETER EnginePath
  Dove sta l'engine, relativo ad AppRoot. Default: engine

.PARAMETER Modules
  Quali moduli includere. Default: tutti. Le dipendenze fra moduli si aggiungono da sole, quindi
  chiedere engine-update porta con se' engine-net e engine-foundation.
  Serve alle app che non possono ospitarli tutti: senza il plugin Compose nel build root dell'app,
  engine-ui non riesce nemmeno a configurarsi, e un modulo che non configura ferma tutto il build.
  L'elenco si scrive con le virgole, senza spazi: -Modules engine-ui,engine-feedback. Funziona sia con -Command sia
  con -File (F8.69): con -File PowerShell non riconosce la virgola come un elenco e passa "a,b,c" come un nome solo, e lo
  script lo spezza da se' (anche su punto e virgola e spazi, se l'elenco e' fra virgolette: "a, b").

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File engine\tools\engine-install.ps1 -AppRoot .

.EXAMPLE
  Un'app di sole View, che vuole solo l'aggiornamento in-app:

  powershell -ExecutionPolicy Bypass -File engine\tools\engine-install.ps1 -AppRoot . -Modules engine-update

.EXAMPLE
  Piu' moduli, con -File (l'elenco e' una stringa separata da virgole):

  powershell -ExecutionPolicy Bypass -File engine\tools\engine-install.ps1 -AppRoot . -Modules engine-ui,engine-storage,engine-feedback
#>
[CmdletBinding()]
param(
  [Parameter(Mandatory = $true)][string]$AppRoot,
  [string]$EnginePath = "engine",
  [ValidateSet("stable", "beta")][string]$Channel = "stable",
  [ValidateSet("submodule", "copy")][string]$Mode = "submodule",
  [string]$Source,
  # Quali moduli entrano nel build. Non e' un'ottimizzazione: un'app senza Compose non puo' nemmeno
  # *configurare* engine-ui, perche' quel modulo applica il plugin Compose che il build root dell'app
  # non dichiara. Includere tutto per default rendeva l'engine impossibile da ospitare per meta' delle
  # app. Le dipendenze fra moduli vengono aggiunte da sole: chiedere engine-update porta con se'
  # engine-net e engine-foundation.
  [string[]]$Modules
)

$ErrorActionPreference = "Stop"

# Set-Content -Encoding utf8 in PowerShell 5.1 scrive un BOM, e un BOM in testa a un settings.gradle
# che non ce l'aveva e' una modifica gratuita a un file dell'app (che Groovy, a volte, non digerisce).
# Get-Content -Raw in PowerShell 5.1 decodifica con la codepage ANSI del sistema, non UTF-8: leggere
# un file accentato e riscriverlo in UTF-8 lo corrompe un po' di piu' a ogni giro. E' successo
# davvero, al CHANGELOG, tagliando una release. Qui la decodifica e' esplicita.
function Read-TextFile($path) {
  return [System.IO.File]::ReadAllText($path, (New-Object System.Text.UTF8Encoding($false)))
}

function Write-TextFile($path, $text) {
  $encoding = New-Object System.Text.UTF8Encoding($false)
  [System.IO.File]::WriteAllText($path, $text, $encoding)
}


$BeginMarker = "// --- fluid-engine (inizio) ---"
$EndMarker = "// --- fluid-engine (fine) ---"
# L'ordine e' quello in cui i moduli entrano nel settings.gradle; le liste sono le dipendenze
# dirette, che lo script chiude da solo.
$EngineModules = [ordered]@{
  "engine-foundation" = @()
  "engine-ui"         = @("engine-foundation")
  "engine-storage"    = @("engine-foundation")
  "engine-net"        = @("engine-foundation")
  "engine-config"     = @("engine-foundation", "engine-net", "engine-storage")
  "engine-update"     = @("engine-foundation", "engine-net")
  "engine-widget"     = @("engine-foundation", "engine-ui")
  "engine-vault"      = @("engine-foundation")
  "engine-security"   = @("engine-foundation", "engine-ui", "engine-vault")
  "engine-ai"         = @("engine-foundation", "engine-vault")
  "engine-ai-bridge"  = @("engine-foundation", "engine-ai")
  "engine-ai-ui"      = @("engine-foundation", "engine-ui", "engine-ai")
  "engine-ai-mcp"     = @("engine-foundation", "engine-ui", "engine-vault", "engine-ai")
  "engine-ai-live"    = @("engine-foundation", "engine-vault", "engine-ai")
  "engine-wear"       = @("engine-foundation", "engine-ui", "engine-wear-sync")
  "engine-wear-sync"  = @("engine-foundation")
  "engine-richtext"   = @("engine-foundation", "engine-ui")
  "engine-viewer"     = @("engine-foundation", "engine-ui")
  "engine-sync"       = @("engine-foundation", "engine-storage")
  "engine-revisions"  = @("engine-foundation", "engine-ui")
  "engine-auth"       = @("engine-foundation")
  "engine-auth-google" = @("engine-foundation", "engine-auth")
  "engine-qr"         = @("engine-foundation", "engine-ui")
  "engine-share-in"   = @("engine-foundation", "engine-ui")
  # R38 (K-13): la tastiera su misura. Puro Android e Compose: nessun modulo dell'engine, cosi' lo include anche la Fluid Keyboard.
  "engine-ime-link"   = @()
  "engine-notify"     = @("engine-foundation")
  "engine-account"    = @("engine-foundation", "engine-storage")
  "engine-account-host" = @("engine-foundation", "engine-storage", "engine-account", "engine-auth", "engine-vault", "engine-sync", "engine-account-sync")
  "engine-account-ui" = @("engine-foundation", "engine-ui", "engine-storage", "engine-account")
  "engine-account-testing" = @("engine-foundation", "engine-storage", "engine-account", "engine-sync", "engine-account-sync")
  "engine-account-sync" = @("engine-foundation", "engine-storage", "engine-account", "engine-sync")
  "engine-people"     = @("engine-foundation", "engine-storage", "engine-account", "engine-sync")
  "engine-push-fcm"   = @("engine-foundation")
  "engine-transfer"   = @("engine-foundation", "engine-net")
  "engine-files"      = @("engine-foundation", "engine-ui", "engine-viewer")
  "engine-media"      = @("engine-foundation", "engine-ui")
  "engine-audio"      = @("engine-foundation")
  "engine-playback"   = @("engine-foundation", "engine-ui")
  "engine-transcript" = @("engine-foundation", "engine-ui")
  "engine-ink"        = @("engine-foundation", "engine-ui")
  "engine-map"        = @("engine-foundation", "engine-ui")
  "engine-health"     = @("engine-foundation", "engine-ui", "engine-vault")
  "engine-search"     = @("engine-foundation", "engine-ui", "engine-vault", "engine-ai", "engine-ai-bridge")
  "engine-search-semantic" = @("engine-foundation", "engine-ui", "engine-vault", "engine-ai", "engine-ai-bridge", "engine-search")
  "engine-editor"     = @("engine-foundation", "engine-ui")
  # R38 - P-34: selezione automatica dei bordi con MagicTouch (MediaPipe Tasks Vision, Apache-2.0, zero rete).
  "engine-editor-select" = @("engine-foundation", "engine-ui", "engine-editor")
  "engine-scan-core"  = @()
  "engine-scan"       = @("engine-foundation", "engine-ui", "engine-scan-core")
  "engine-diagnostics" = @("engine-foundation", "engine-ui")
  # F8.69 (K-07.11) - engine-diagnostics ed engine-ink sono facoltativi: non si portano dietro. Se il progetto c'e' nel
  # settings.gradle, engine-feedback li usa (build.gradle); se non c'e', la segnalazione funziona senza. Per averli:
  # -Modules ...,engine-feedback,engine-diagnostics,engine-ink.
  "engine-feedback"   = @("engine-foundation", "engine-ui")
  "engine-ai-memory"  = @("engine-foundation", "engine-ui", "engine-vault", "engine-ai", "engine-ai-bridge", "engine-search")
  # R38 - P-38b: la voce sul telefono col nano e ONNX Runtime, sopra i pacchetti di risorse di engine-transfer.
  "engine-ai-local"   = @("engine-foundation", "engine-net", "engine-transfer")
}

# Moduli che entrano solo se chiesti per nome. engine-wear porta con se' Material 3 per Wear, e
# un'app per telefono che lo ricevesse di default pagherebbe dipendenze e tempo di build per uno
# schermo che non ha. Un'app con una versione orologio lo chiede: -Modules ...,engine-wear.
# engine-ai-ui (l'interfaccia dell'assistente: aureola, card, impostazioni, kit della chat) e' lo
# stesso caso: un'app senza assistente non deve compilare un modulo che non usa, e chiederlo per
# nome porta con se' engine-ui, engine-ai e engine-foundation: -Modules ...,engine-ai-ui.
# engine-ai-mcp (F9.2, i connettori MCP: gli strumenti di un server come AiTool caricati solo quando servono,
# l'accesso con l'account, i gettoni cifrati, la pagina Connettori) idem: lo chiede solo un'app con un assistente
# che parla con dei servizi, e porta con se' engine-ai, engine-ui e engine-vault: -Modules ...,engine-ai-mcp.
# engine-ai-live (P-65a, la voce dal vivo: la sessione con Gemini Live sopra un WebSocket, il contratto dell'audio, il
# listino e il cancello DC-26) idem: lo chiede solo un'app che parla dal vivo, e porta con se' engine-ai e engine-vault,
# nessuna libreria: -Modules ...,engine-ai-live. Il microfono e il servizio in primo piano li dichiara l'app.
# engine-richtext (l'editor con formattazione: modello a intervalli, barra sopra la tastiera, lettori di
# HTML e Markdown) idem: lo chiede solo un'app che scrive testo formattato, e chiederlo per nome porta
# con se' engine-ui e engine-foundation: -Modules ...,engine-richtext.
# engine-viewer (i decodificatori dei visori di file: PDF, testo e colori di sintassi, GIF e WebP animate, il
# Player di Media3, il risolutore dal MIME al preset) idem: il telaio dei visori sta gia' in engine-ui e non
# decodifica niente; il modulo lo chiede solo un'app che apre file dal disco. Porta con se' engine-ui e
# engine-foundation, e non porta Media3: chi usa video e audio aggiunge il suo media3-exoplayer alla sua
# versione (il modulo lo compila come compileOnly): -Modules ...,engine-viewer.
# engine-sync (F8.21: il registro locale, l'invio una volta sola, l'unione, le pietre tombali; porta WorkManager) e
# engine-revisions (il foglio della scelta tra versioni) idem: li chiede solo un'app che sincronizza o che mostra
# versioni in conflitto, e sono indipendenti fra loro: -Modules ...,engine-sync,engine-revisions.
# engine-auth (F10.2: passkey e gestore delle password con Credential Manager, senza rete) idem: lo chiede solo chi
# entra con una passkey (Pampa Store). Porta engine-foundation e androidx.credentials, nient'altro.
# engine-auth-google (F10.2: "Continua con Google" e le concessioni Google, spente finche' non servono) idem, e in piu'
# porta le sole librerie Google non libere dell'engine (Play services, googleid): un'app che lo chiede lo fa sapendo
# che l'engine le permette solo col permesso della GPL-3.0 sezione 7 (LICENSES/Permesso-librerie-Google.md). Porta
# engine-auth ed engine-foundation: -Modules ...,engine-auth-google.
# engine-vault (F8.23, la cassaforte: valori, file e DataStore cifrati col Keystore) e engine-security (il blocco
# dell'app con l'impronta, lo schermo di vetro, il PIN dell'app) idem. engine-vault entra comunque con engine-ai, che
# cifra con lei le chiavi dei provider; engine-security porta con se' engine-ui e engine-vault:
# -Modules ...,engine-security.
# engine-qr (F8.10: il QR di "Mostra come QR", con ZXing core) e engine-share-in (F8.10: gli arrivi da altre app) idem:
# il foglio di condivisione sta gia' in engine-ui, e un'app che non vuole il QR o non riceve niente non li paga.
# engine-notify (F8.19: notifiche vere, Live Update, promemoria; nessuna libreria nuova) lo chiede un'app che avvisa fuori
# dall'app: -Modules ...,engine-notify. Le pagine e il ponte con la pillola sono gia' in engine-ui.
# engine-account, engine-account-host ed engine-account-ui (F10.4: l'Account Pampa) idem: engine-account per un'app che usa
# l'account (porta Bouncy Castle), engine-account-ui per la riga nelle impostazioni, engine-account-host solo per Pampa
# Store: -Modules ...,engine-account-ui. Con engine-account (F10.8) EngineSettingsStore prende da solo il tema comune
# di Pampa Store (ServiceLoader), e l'icona segue la famiglia comune se l'app ha gli activity-alias col meta-data
# dev.pampa.account.ICON_SET. engine-account-host porta anche engine-sync (i luoghi fra i dispositivi).
# Store: -Modules ...,engine-account-ui.
# engine-account-sync (F10.9) e' l'account per i dati di un'app: il relay e il sigillo di sync.data per engine-sync, il
# backup dell'app e il legame fra il registro e l'account (porta engine-account ed engine-sync; fa la rete verso il server
# dell'account col token dello Store). Pampa Archive: -Modules ...,engine-account-sync. Lo usa anche engine-account-host.
# engine-account-testing (M-47: il motore finto della Chat, la scena e il corredo del contratto) e' solo per le prove:
# Pampa Mail lo include (-Modules ...,engine-account-testing) e lo prende con testImplementation, mai in un APK.
# engine-people (F10.6: le persone, la crittografia di Codex, la casella, gli spazi; porta Bouncy Castle ed engine-sync) lo
# chiedono solo Pampa Store e Pampa Mail; engine-push-fcm (F10.6: il campanello, Firebase Messaging, permesso GPL-3.0 par. 7)
# solo Pampa Store: -Modules ...,engine-people,engine-push-fcm.
# engine-transfer (F8.20: la coda persistita degli scaricamenti e dei caricamenti lunghi; porta WorkManager e dichiara
# il servizio in primo piano di tipo dataSync) idem: lo chiede solo un'app che trasferisce file grandi
# (-Modules ...,engine-transfer); la pagina "Trasferimenti" e la pillola stanno gia' in engine-ui.
# engine-files (F8.18: lo sfoglia-file, sopra engine-viewer) idem: lo chiede un'app che fa sfogliare o scegliere file
# (-Modules ...,engine-files). Nessun permesso: le cartelle arrivano dal selettore di sistema.
$OptInModules = @("engine-wear", "engine-wear-sync", "engine-ai-ui", "engine-ai-mcp", "engine-ai-live", "engine-richtext", "engine-viewer", "engine-sync", "engine-revisions", "engine-auth", "engine-auth-google", "engine-vault", "engine-security", "engine-qr", "engine-share-in", "engine-notify", "engine-account", "engine-account-host", "engine-account-ui", "engine-account-sync", "engine-account-testing", "engine-people", "engine-push-fcm", "engine-transfer", "engine-files", "engine-media", "engine-audio", "engine-playback", "engine-transcript", "engine-ink", "engine-search", "engine-search-semantic", "engine-editor", "engine-editor-select", "engine-scan-core", "engine-scan", "engine-map", "engine-health", "engine-diagnostics", "engine-feedback", "engine-ai-memory", "engine-ai-local", "engine-ime-link")
# engine-ai-memory (F9.3: la memoria di PampAI, cifrata con engine-vault, la pertinenza con engine-search, l'estrattore
# dopo i turni, la revoca, i ricordi delle altre app, la memoria di prima di Room v7) idem: lo chiede solo PampAI
# (-Modules ...,engine-ai-memory). Le altre app propongono i ricordi col formato di engine-ai (ai.memory) e non lo
# includono. Nessun permesso, nessuna libreria nuova.
# engine-media (F8.14: il selettore di foto e video, il contratto delle sorgenti fra app, il pannello degli allegati;
# nessuna libreria nuova e nessun permesso dichiarato) idem: -Modules ...,engine-media. I permessi delle foto li scrive
# l'app nel suo manifest solo se usa la griglia del telefono (moduli/media.md della skill).
# engine-audio (F8.13: la cattura del registratore, pausa e ripresa, AAC o WAV, l'onda dal vivo, il taglio dei silenzi;
# nessuna libreria, dichiara RECORD_AUDIO), engine-playback (F8.13: la riproduzione di sistema con Media3, che porta
# l'app: notifica, schermata di blocco, cuffie, timer) ed engine-transcript (F8.13: l'ascolto dal paragrafo, i tempi per
# parola e il salto) idem: -Modules ...,engine-audio,engine-playback,engine-transcript. Il tasto rosso, il pannello e
# l'onda stanno gia' in engine-ui.
# engine-ink (F8.16: il disegno e le annotazioni, sopra androidx.ink, Apache-2.0; porta la libreria nativa libink.so per
# le ABI di Android, circa 1,3 MB per ABI) idem: lo chiede solo un'app che disegna o annota (-Modules ...,engine-ink).
# Nessun permesso. I crediti: FluidInkLicenses in fluidLicensesSection.
# engine-map (F8.26: la mappa con MapLibre Native, BSD-2-Clause, e le tessere di OpenStreetMap da OpenFreeMap, senza
# chiave; porta libmaplibre.so, circa 11 MB per ABI) idem: -Modules ...,engine-map. La posizione la dichiara l'app solo
# se la mostra (moduli/map.md della skill). Crediti: FluidMapLicenses in fluidLicensesSection.
# engine-health (F8.26: Health Connect, Apache-2.0, con Guava; porta engine-vault per la copia cifrata) idem:
# -Modules ...,engine-health. I permessi dei dati li dichiara l'app, solo quelli che usa (moduli/health.md della skill).
# engine-search (F8.22: l'indice sul telefono in SQLite FTS4, la ricerca con gli errori di battitura e i pezzi
# evidenziati, "Cerca in Pampa" col ponte firmato; porta engine-ui, engine-ai-bridge, engine-vault e WorkManager) idem:
# -Modules ...,engine-search. engine-search-semantic (il modello del significato con LiteRT-LM: 22 MB di libreria
# nativa in arm64-v8a; il modello di 157 MiB lo porta l'app) si chiede a parte: -Modules ...,engine-search-semantic.
# engine-ai-local (R38 - P-38b: il nano con ONNX Runtime, 36 MB di libreria nativa in arm64-v8a; il modello di 626 MB lo
# scarica PampAI col consenso, sopra engine-transfer) si chiede a parte, solo per PampAI: -Modules ...,engine-ai-local.
# engine-editor (F8.15: l'editor delle foto come Foto di iOS 26, ritaglia e regola, lo strumento "Modifica" del
# visore; nessuna libreria nuova, nessun permesso) idem: -Modules ...,engine-editor. Il confronto a tendina
# (FluidBeforeAfter) sta gia' in engine-ui.
# engine-editor-select (R38 - P-34: la selezione automatica dei bordi con MagicTouch / MediaPipe Tasks Vision,
# Apache-2.0; porta libmediapipe_tasks_jni.so, ~16,0 MB in arm64-v8a e ~19,8 MB in x86_64, allineata a 16 kB; il file
# del modello 30,5 MB lo scarica l'app al primo uso, zero codice di rete e nessun permesso nel modulo) si chiede a
# parte: -Modules ...,engine-editor-select. Crediti: FluidEditorSelectLicenses in fluidLicensesSection.
# engine-scan (F8.17: lo scanner di documenti, con CameraX; i bordi, i filtri e il PDF sono dell'engine) idem:
# -Modules ...,engine-scan. Il permesso CAMERA non lo dichiara il modulo: lo scrive l'app nel suo manifest se usa la
# fotocamera vera (moduli/scan.md della skill). engine-viewer-ocr ("Leggi testo", Tesseract) e' una famiglia dei
# visori: arriva dalla lista di engine-viewer/families.json qui sotto.
# engine-scan-core (F8.17d: i bordi, la prospettiva, il raddrizzamento e i filtri, senza fotocamera) non si chiede da
# solo: entra con engine-scan e con engine-viewer-ocr ("scansiona, poi leggi"), che lo hanno fra le dipendenze.
# engine-wear-sync (F8.25: il ponte fra telefono e orologio, cioe' lo stato pubblicato dal telefono e l'evento del
# polso con la ricevuta; nessuna libreria imposta) idem: lo chiede l'app del telefono che parla con l'orologio
# (-Modules ...,engine-wear-sync), e arriva da solo con engine-wear. Il Data Layer di Play services
# (play-services-wearable, gratuito ma non open source: permesso della GPL-3.0 par. 7) e' compileOnly: lo aggiunge
# l'app che usa l'adattatore. engine-wear porta ora anche le Tile e le complicazioni (Tiles chiede compileSdk 35 e
# AGP 8.6 all'app dell'orologio).
# engine-diagnostics (F8.24: crash, blocchi, chiusure decise dal sistema e fotogrammi lenti per pagina, col consenso
# chiesto una volta e la coda sul telefono; il registro circolare; le tracce dei tempi solo nella build di debug; porta
# JankStats, Apache-2.0) idem: -Modules ...,engine-diagnostics. Senza un indirizzo nella sua configurazione non apre mai
# la rete. engine-feedback (F8.24: "Segnala un problema", lo screenshot segnato col dito, lo ZIP per WhatsApp, la issue
# su GitHub nel browser): -Modules ...,engine-feedback. Nessun permesso. Dalla F8.69 (K-07.11) engine-diagnostics (gli arresti
# e il registro nello ZIP) ed engine-ink (segnare lo screenshot col dito) sono FACOLTATIVI e non si portano piu' dietro: chi li
# vuole li chiede per nome (-Modules ...,engine-feedback,engine-diagnostics,engine-ink), chi no ha la segnalazione senza (lo
# screenshot entra com'e', niente arresti e niente registro) e non paga ne' la libreria nativa di ink ne' un modulo che puo'
# mandare dati in rete. Un'app che li ha gia' nel suo settings.gradle (o in engine.modules) li ha ancora.

# F6C.8: i moduli di famiglia dei visori (Office, archivi, testi ricchi e dati, immagini speciali e font, 3D) e il
# visore universale engine-viewer-all. La lista, con il peso e le licenze, e' quella dell'engine stesso
# (engine-viewer/families.json, la stessa che controlla la build con checkViewerFamilies): qui non si ricopia.
# Ogni famiglia porta con se' engine-viewer; engine-viewer-all porta tutte le famiglie che esistono in questo
# engine. Sono tutte opt-in: un'app che non apre un tipo non ne paga il peso, e il tipo resta sconosciuto con
# "Apri con...". Una famiglia che l'engine non ha ancora (le scrivono F6C.11-F6C.14) si elenca, ma non si chiede.
$ViewerFamilies = @()
$familiesManifest = Join-Path $PSScriptRoot "..\engine-viewer\families.json"
if (Test-Path -LiteralPath $familiesManifest) {
  $parsedFamilies = (Read-TextFile $familiesManifest) | ConvertFrom-Json
  foreach ($family in $parsedFamilies.families) {
    if ($family.test -eq $true) { continue }
    $licenses = @(@($family.libraries | ForEach-Object { $_.license }) + @($family.assets | ForEach-Object { $_.license }) |
      Where-Object { $_ } | Select-Object -Unique) -join "; "
    $ViewerFamilies += [pscustomobject]@{
      Module   = [string]$family.module
      Label    = [string]$family.label
      Weight   = [string]$family.weight
      Licenses = $(if ($licenses) { $licenses } else { "nessuna libreria" })
      Requires = @($family.requires | Where-Object { $_ })
      Present  = (Test-Path -LiteralPath (Join-Path $PSScriptRoot "..\$($family.module)"))
    }
  }
}
$PresentViewerFamilies = @($ViewerFamilies | Where-Object { $_.Present } | ForEach-Object { $_.Module })
foreach ($family in ($ViewerFamilies | Where-Object { $_.Present })) {
  $EngineModules[$family.Module] = @("engine-foundation", "engine-ui", "engine-viewer") + $family.Requires
  $OptInModules += $family.Module
}
if (Test-Path -LiteralPath (Join-Path $PSScriptRoot "..\engine-viewer-all")) {
  $EngineModules["engine-viewer-all"] = @("engine-foundation", "engine-ui", "engine-viewer") + $PresentViewerFamilies
  $OptInModules += "engine-viewer-all"
}

function Fail($message) {
  Write-Host "ERRORE: $message" -ForegroundColor Red
  exit 1
}

# Chiude la selezione sulle dipendenze: un modulo incluso il cui `api project(...)` punta a un
# progetto assente non e' un errore di runtime, e' un settings.gradle che non configura.
function Resolve-Modules {
  param([string[]]$Requested)
  $selected = New-Object System.Collections.Generic.HashSet[string]
  $queue = New-Object System.Collections.Queue
  foreach ($name in $Requested) { $queue.Enqueue($name) }
  while ($queue.Count -gt 0) {
    $name = $queue.Dequeue()
    if (-not $EngineModules.Contains($name)) {
      if (@($ViewerFamilies | Where-Object { $_.Module -eq $name }).Count -gt 0) {
        Fail "il modulo di famiglia $name non c'e' ancora in questo engine (engine-viewer/families.json lo annuncia). Quelli presenti: $(if ($PresentViewerFamilies.Count -gt 0) { $PresentViewerFamilies -join ', ' } else { 'nessuno' })"
      }
      Fail "modulo sconosciuto: $name. Quelli veri sono: $($EngineModules.Keys -join ', ')"
    }
    if (-not $selected.Add($name)) { continue }
    foreach ($dependency in $EngineModules[$name]) { $queue.Enqueue($dependency) }
  }
  # Riordinati come in $EngineModules, cosi' il blocco nel settings.gradle e' stabile fra due
  # esecuzioni e un rilancio non produce un diff fatto di sole righe spostate.
  return @($EngineModules.Keys | Where-Object { $selected.Contains($_) })
}

# F8.69 (K-07.13) - Con `powershell -File engine-install.ps1 -Modules a,b,c` PowerShell non costruisce l'array: la riga
# di comando di -File e' testo, e "a,b,c" arriva come UN nome solo (con -Command l'elenco e' un vero array). Qui ogni
# voce si spezza su virgola, punto e virgola e spazi, cosi' le due forme danno lo stesso elenco; le voci vuote (una
# virgola in fondo) si ignorano e i doppioni spariscono. Un nome sbagliato resta un errore, detto per nome.
if ($Modules) {
  $Modules = @($Modules | ForEach-Object { "$_" -split '[,;\s]+' } | Where-Object { $_ } | Select-Object -Unique)
}

if (-not $Modules -or $Modules.Count -eq 0) {
  $Modules = @($EngineModules.Keys | Where-Object { $OptInModules -notcontains $_ })
}
$Modules = Resolve-Modules -Requested $Modules

$appRootFull = (Resolve-Path -LiteralPath $AppRoot).Path
$engineFull = Join-Path $appRootFull $EnginePath

if ($Mode -eq "copy") {
  if ([string]::IsNullOrWhiteSpace($Source)) { Fail "-Mode copy vuole anche -Source." }
  $sourceFull = (Resolve-Path -LiteralPath $Source).Path
  if (-not (Test-Path -LiteralPath (Join-Path $sourceFull "ENGINE_VERSION"))) {
    Fail "$sourceFull non sembra un Fluid Engine: manca ENGINE_VERSION."
  }
  Write-Host "Copio l'engine da $sourceFull ..." -ForegroundColor Cyan
  if (Test-Path -LiteralPath $engineFull) { Remove-Item -Recurse -Force $engineFull }
  New-Item -ItemType Directory -Path $engineFull | Out-Null
  # robocopy invece di Copy-Item perche' /XD esclude le cartelle a *ogni* profondita': un filtro sui
  # soli figli di primo livello si porterebbe dietro engine-ui/build, che sono centinaia di MB di
  # prodotti di compilazione e percorsi abbastanza lunghi da far fallire la copia stessa.
  $excluded = @("build", ".gradle", ".kotlin", ".git", ".idea")
  $robocopyArgs = @($sourceFull, $engineFull, "/MIR", "/NFL", "/NDL", "/NJH", "/NJS", "/NP",
    "/XF", "local.properties", "/XD") + $excluded
  & robocopy @robocopyArgs | Out-Null
  # robocopy usa i codici di uscita come bitmask: sotto 8 ha copiato, da 8 in su e' un errore.
  if ($LASTEXITCODE -ge 8) { Fail "copia non riuscita (robocopy $LASTEXITCODE)." }
  $global:LASTEXITCODE = 0
} elseif (-not (Test-Path -LiteralPath $engineFull)) {
  Fail @"
l'engine non e' in $engineFull. Aggiungilo prima:

  git submodule add https://github.com/Casual76/fluid-engine $EnginePath
  git -C $EnginePath checkout engine-<versione>
  git add $EnginePath

Si aggancia il tag di una versione, mai main: main va avanti anche dopo il rilascio.

Se il repo dell'engine e' ancora una cartella locale, git rifiuta il trasporto 'file' e serve:

  git -c protocol.file.allow=always submodule add "C:\percorso\fluid-engine" $EnginePath

In alternativa, senza git: -Mode copy -Source <cartella dell'engine>
"@
}

$versionFile = Join-Path $engineFull "ENGINE_VERSION"
if (-not (Test-Path -LiteralPath $versionFile)) {
  Fail "$engineFull non sembra un Fluid Engine: manca ENGINE_VERSION."
}
$engineVersion = (Read-TextFile $versionFile).Trim()

$settingsPath = Join-Path $appRootFull "settings.gradle"
$settingsKts = Join-Path $appRootFull "settings.gradle.kts"
$isKotlinDsl = $false
if (-not (Test-Path -LiteralPath $settingsPath)) {
  if (Test-Path -LiteralPath $settingsKts) {
    $settingsPath = $settingsKts
    $isKotlinDsl = $true
  } else {
    Fail "in $appRootFull non c'e' ne' settings.gradle ne' settings.gradle.kts."
  }
}

# Il blocco elenca i moduli per nome invece di scandire la cartella: cosi' il file dell'app dice
# esattamente cosa entra nel build, e aggiungere un modulo all'engine non lo cambia di nascosto.
if ($isKotlinDsl) {
  $moduleLines = ($Modules | ForEach-Object { "  `"$_`"" }) -join ",`r`n"
  $block = @"
$BeginMarker
val engineDir = file("$EnginePath")
if (engineDir.exists()) {
  listOf(
$moduleLines
  ).forEach { name ->
    include(":`$name")
    project(":`$name").projectDir = engineDir.resolve(name)
  }
}
$EndMarker
"@
} else {
  $moduleLines = ($Modules | ForEach-Object { "   '$_'" }) -join ",`r`n"
  $block = @"
$BeginMarker
def engineDir = file('$EnginePath')
if (engineDir.exists()) {
  [
$moduleLines
  ].each { name ->
    include ":`$name"
    project(":`$name").projectDir = new File(engineDir, name)
  }
}
$EndMarker
"@
}

$settings = Read-TextFile $settingsPath
if ($settings -match [regex]::Escape($BeginMarker)) {
  $pattern = [regex]::Escape($BeginMarker) + "(?s).*?" + [regex]::Escape($EndMarker)
  $settings = [regex]::Replace($settings, $pattern, [System.Text.RegularExpressions.MatchEvaluator] { param($m) $block })
  Write-Host "settings.gradle: blocco engine aggiornato." -ForegroundColor Green
} else {
  $settings = $settings.TrimEnd() + "`r`n`r`n" + $block + "`r`n"
  Write-Host "settings.gradle: blocco engine aggiunto." -ForegroundColor Green
}
Write-TextFile $settingsPath $settings

$propertiesPath = Join-Path $appRootFull "engine.properties"
$today = Get-Date -Format "yyyy-MM-dd"
$properties = @"
# Quale Fluid Engine usa questa app. Aggiornato da engine-update.ps1, verificato da engine-doctor.ps1.
engine.version=$engineVersion
engine.channel=$Channel
engine.path=$EnginePath
engine.modules=$($Modules -join ",")
engine.updatedAt=$today
"@
Write-TextFile $propertiesPath $properties
Write-Host "engine.properties: agganciato a $engineVersion (canale $Channel)." -ForegroundColor Green

# `git submodule add` porta su main, che dopo un rilascio va avanti: chi salta il checkout della versione resta li'.
# Si avvisa e non si sposta niente, perche' un'app puo' stare apposta su un commit.
if ($Mode -eq "submodule" -and (Test-Path -LiteralPath (Join-Path $engineFull ".git"))) {
  $previousPreference = $ErrorActionPreference
  $ErrorActionPreference = "Continue"
  $tagsHere = @()
  $tagCode = 1
  try {
    $tagsHere = @(& git -C $engineFull tag --points-at HEAD 2>$null)
    $tagCode = $LASTEXITCODE
  } catch { $tagCode = 1 }
  $ErrorActionPreference = $previousPreference
  $global:LASTEXITCODE = 0
  if ($tagCode -eq 0 -and @($tagsHere | Where-Object { $_ -like "engine-*" }).Count -eq 0) {
    Write-Host ""
    Write-Host "Attenzione: l'engine non e' su una versione pubblicata. Main va avanti anche dopo il rilascio." -ForegroundColor Yellow
    Write-Host "Per agganciare l'ultima versione:" -ForegroundColor Yellow
    Write-Host "  powershell -ExecutionPolicy Bypass -File $EnginePath/tools/engine-update.ps1 -AppRoot . -Latest" -ForegroundColor Yellow
    Write-Host "  git add $EnginePath engine.properties" -ForegroundColor Yellow
    Write-Host ""
  }
}
Write-Host "moduli inclusi: $($Modules -join ', ')" -ForegroundColor Green
$excludedModules = @($EngineModules.Keys | Where-Object { $Modules -notcontains $_ })
if ($excludedModules.Count -gt 0) {
  Write-Host "moduli esclusi: $($excludedModules -join ', ')" -ForegroundColor DarkGray
}
# F8.69 (K-07.11) - engine-feedback non porta piu' con se' i due moduli facoltativi: lo si dice, perche' prima li portava.
if ($Modules -contains "engine-feedback") {
  $feedbackWithout = @("engine-diagnostics", "engine-ink") | Where-Object { $Modules -notcontains $_ }
  if (@($feedbackWithout).Count -gt 0) {
    Write-Host "engine-feedback senza: $(@($feedbackWithout) -join ', ') (facoltativi: senza engine-diagnostics niente arresti e registro nello ZIP, senza engine-ink lo screenshot entra senza segnatura). Per averli: -Modules ...,engine-feedback,$(@($feedbackWithout) -join ',')" -ForegroundColor Yellow
  }
}

Write-Host ""
$buildFileName = if ($isKotlinDsl) { "build.gradle.kts" } else { "build.gradle" }
Write-Host "Da incollare nel $buildFileName dei moduli che useranno l'engine:" -ForegroundColor Cyan
Write-Host ""
# La sintassi segue il DSL dell'app: nessuno vuole tradurre a mano cinque righe che lo script
# conosce gia'.
$notes = @(
  @("engine-ui", "design system (porta con se' Compose e engine-foundation)"),
  @("engine-storage", "impostazioni su DataStore"),
  @("engine-config", "feature flag remoti"),
  @("engine-update", "aggiornamento in-app"),
  @("engine-widget", "widget Glance"),
  @("engine-vault", "cassaforte: valori, file e DataStore cifrati col Keystore, sezioni all'impronta (opt-in; entra con engine-ai)"),
  @("engine-security", "blocco dell'app con l'impronta, contenuto protetto, PIN dell'app (opt-in)"),
  @("engine-ai", "assistente IA: provider, chiavi, orchestratore"),
  @("engine-ai-bridge", "tool federati: esporre i tool a un assistente esterno, o chiamarli"),
  @("engine-ai-ui", "interfaccia dell'assistente: aureola, card, impostazioni, kit della chat (opt-in)"),
  @("engine-ai-mcp", "connettori MCP: strumenti di un server come AiTool, accesso con account, pagina Connettori (opt-in)"),
  @("engine-ai-live", "voce dal vivo: sessione Gemini Live, interruzione, strumenti, ripresa, consumi, listino, cancello DC-26 (opt-in)"),
  @("engine-wear", "design system su Wear OS, Tile e complicazioni Fluid (solo nel modulo dell'orologio)"),
  @("engine-wear-sync", "ponte telefono-orologio: stato pubblicato, evento del polso con ricevuta; Data Layer dell'app (opt-in)"),
  @("engine-richtext", "editor con formattazione: grassetto, elenchi, link, HTML/Markdown (opt-in)"),
  @("engine-viewer", "decodificatori dei visori: PDF, testo, GIF/WebP animate, Media3 (opt-in)"),
  @("engine-sync", "sincronizzazione: registro locale, invio una volta sola, unione, verso il relay dell'account (opt-in)"),
  @("engine-revisions", "il foglio della scelta tra versioni in conflitto (opt-in)"),
  @("engine-auth", "passkey e gestore delle password, senza rete; il PRF lo scrive il modulo (opt-in)"),
  @("engine-auth-google", "Continua con Google e concessioni Google spente; librerie Google non libere (opt-in)"),
  @("engine-qr", "il QR di 'Mostra come QR' nel foglio di condivisione, ZXing core (opt-in)"),
  @("engine-share-in", "arrivi da altre app: lettura, copia con tetto, foglio sopra l'app di partenza (opt-in)"),
  @("engine-ime-link", "tastiera su misura: aspetto del campo, dettatura in sincronia, impostazioni della voce con la Fluid Keyboard (opt-in)"),
  @("engine-notify", "notifiche vere, Live Update di Android 16, promemoria che arrivano davvero (opt-in)"),
  @("engine-account", "l'Account Pampa visto da un'app, attraverso Pampa Store e mai la rete (opt-in)"),
  @("engine-account-host", "il motore dell'account dentro Pampa Store: custodia delle chiavi, sessione (opt-in, solo lo Store)"),
  @("engine-account-ui", "la riga Account Pampa, l'avatar e i componenti delle persone (opt-in)"),
  @("engine-account-sync", "l'Account Pampa per i dati di un'app: relay e sigillo di sync.data, backup e ripristino, il registro che segue l'account (opt-in; fa la rete col token dello Store)"),
  @("engine-account-testing", "lo Store finto (della Chat e per le app senza Chat), il server finto di sync e backup, il corredo del contratto, solo per le prove (opt-in, testImplementation)"),
  @("engine-people", "le persone: crittografia di Codex, persona, casella, coda in uscita, spazi (opt-in, Store e Pampa Mail)"),
  @("engine-push-fcm", "il campanello di FCM, spento fino all'accesso (opt-in, solo lo Store)"),
  @("engine-transfer", "centro trasferimenti: coda persistita, pausa e ripresa con Range, WorkManager e dataSync (opt-in)"),
  @("engine-files", "sfoglia-file: posizioni, cartelle in griglia o elenco, ricerca, recenti, apertura nei visori (opt-in)"),
  @("engine-media", "foto e allegati: selettore di foto e video, sorgenti di altre app (MyCloud Gallery), pannello del + (opt-in)"),
  @("engine-audio", "registratore: microfono, pausa e ripresa, AAC o WAV, onda dal vivo, taglio dei silenzi (opt-in)"),
  @("engine-playback", "riproduzione di sistema con Media3: notifica, schermata di blocco, cuffie, timer (opt-in)"),
  @("engine-transcript", "ascolto dal paragrafo: tempi per parola e paragrafo, salto, la pagina che segue la voce (opt-in)"),
  @("engine-ink", "disegno e annotazioni: foglio, tavolozza di vetro, penna dello stilo, forme, foto e PDF annotati (opt-in)"),
  @("engine-map", "mappa: MapLibre e OpenStreetMap, comandi di vetro, segnaposto a grappolo, foglio, cartolina (opt-in; peso: 11 MB nativi per ABI)"),
  @("engine-health", "salute con Health Connect: permessi per misura, fonti, unione senza doppioni, copia cifrata, anelli e card (opt-in)"),
  @("engine-search", "ricerca: indice sul telefono (FTS4, errori di battitura, pezzi evidenziati, cassaforte), Cerca in Pampa col ponte (opt-in)"),
  @("engine-search-semantic", "ricerca per significato: EmbeddingGemma 2 con LiteRT-LM, il modello lo porta l'app (opt-in; peso: 22 MB nativi arm64)"),
  @("engine-editor", "modifica delle foto: ritaglio, raddrizza, regolazioni con la ruota, Auto, selezione manuale, originale sempre recuperabile (opt-in)"),
  @("engine-editor-select", "selezione automatica dei bordi nell'editor: MagicTouch con MediaPipe Tasks Vision (Apache-2.0), il modello (30,5 MB) lo scarica l'app, zero rete (opt-in; peso: 16 MB nativi arm64)"),
  @("engine-scan", "scanner di documenti: fotocamera di vetro, bordi dal vivo, filtri, fila delle pagine, PDF per URI (opt-in)"),
  @("engine-diagnostics", "diagnostica dal campo: crash, blocchi, chiusure di sistema, scatti per pagina, col consenso; tracce solo in debug (opt-in)"),
  @("engine-feedback", "Segnala un problema: screenshot, ZIP per WhatsApp, issue su GitHub; arresti e registro con engine-diagnostics, screenshot segnato con engine-ink, entrambi facoltativi (opt-in)"),
  @("engine-ai-memory", "memoria di PampAI: ricordi cifrati, estrattore dopo i turni, pertinenza, revoca, ricordi delle app (opt-in, solo PampAI)"),
  @("engine-ai-local", "voce riconosciuta sul telefono: il nano con ONNX Runtime, gestore dei modelli, taglio, cancello (opt-in, solo PampAI; peso: 36 MB nativi arm64)")
)
foreach ($family in $ViewerFamilies) {
  if ($family.Present) { $notes += , @($family.Module, "$($family.Label) (opt-in; peso: $($family.Weight))") }
}
$notes += , @("engine-viewer-all", "il visore universale: engine-viewer e tutte le famiglie di questo engine (opt-in; peso: la somma)")
foreach ($note in $notes) {
  $module = $note[0]
  $comment = $note[1]
  if ($Modules -notcontains $module) { continue }
  if ($isKotlinDsl) {
    $line = "  implementation(project(`":$module`"))"
  } else {
    $line = "  implementation project(':$module')"
  }
  Write-Host ("{0,-46}// {1}" -f $line, $comment)
}
if ($Modules -contains "engine-viewer") {
  # Media3 non arriva col modulo (compileOnly): senza, video e audio vanno allo sconosciuto con "Apri con...".
  if ($isKotlinDsl) {
    $media3 = "  implementation(`"androidx.media3:media3-exoplayer:<la versione dell'app>`")"
  } else {
    $media3 = "  implementation `"androidx.media3:media3-exoplayer:<la versione dell'app>`""
  }
  Write-Host ("{0,-46}// {1}" -f $media3, "solo per video e audio nel visore (engine-viewer)")
}
if ($Modules -contains "engine-playback") {
  # F8.13: come engine-viewer, Media3 e' dell'app (compileOnly, almeno la 1.5.1): senza session ed exoplayer il servizio
  # di riproduzione non parte.
  foreach ($artifact in @("media3-session", "media3-exoplayer")) {
    if ($isKotlinDsl) {
      $media3 = "  implementation(`"androidx.media3:${artifact}:<la versione dell'app>`")"
    } else {
      $media3 = "  implementation `"androidx.media3:${artifact}:<la versione dell'app>`""
    }
    Write-Host ("{0,-46}// {1}" -f $media3, "per engine-playback (la stessa versione per tutti e due)")
  }
}
if ($Modules -contains "engine-viewer" -and $ViewerFamilies.Count -gt 0) {
  # F6C.8: le famiglie dei visori, una per tipo di file. Si includono con -Modules; chi vuole il visore universale
  # (come Universal Converter) chiede engine-viewer-all, che le porta tutte.
  Write-Host ""
  Write-Host "Visori, i moduli di famiglia (opt-in; tutti insieme: -Modules ...,engine-viewer-all):" -ForegroundColor Cyan
  foreach ($family in $ViewerFamilies) {
    if ($Modules -contains $family.Module) {
      $state = "incluso"
    } elseif ($family.Present) {
      $state = "da includere con -Modules ...,$($family.Module)"
    } else {
      $state = "non ancora in questo engine"
    }
    if ($isKotlinDsl) {
      $line = "  implementation(project(`":$($family.Module)`"))"
    } else {
      $line = "  implementation project(':$($family.Module)')"
    }
    Write-Host ("  {0,-24}{1}" -f $family.Module, $family.Label)
    Write-Host ("  {0,-24}peso: {1}; licenze: {2}" -f "", $family.Weight, $family.Licenses) -ForegroundColor DarkGray
    Write-Host ("  {0,-24}{1}" -f "", $state) -ForegroundColor DarkGray
    if ($family.Present) { Write-Host ("  {0,-24}riga: {1}" -f "", $line.Trim()) -ForegroundColor DarkGray }
  }
}
Write-Host ""
Write-Host "Poi: docs/01-integrazione.md per il tema e il collegamento della DI." -ForegroundColor Cyan

# Esplicito: senza, il codice di uscita dello script resta quello dell'ultimo comando nativo
# eseguito (robocopy ne usa uno diverso da zero anche quando ha copiato tutto), e chi automatizza
# l'installazione lo leggerebbe come un fallimento.
exit 0
