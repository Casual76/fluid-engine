<#
.SYNOPSIS
  Prova "app leggera" (F8.69, K-07.10 e K-07.11): il manifest unito e le dipendenze di un'app che non vuole la
  condivisione, la diagnostica e il disegno dell'engine (una tastiera).

.DESCRIPTION
  1. Costruisce i tre manifest uniti dell'app finta (piena, senza, senzaDettaglio) e scrive le dipendenze di esecuzione
     (`:app:dipendenzeLeggera`, un file per variante in appuild).
  2. Controlla che:
       - la variante "piena" abbia ancora le dichiarazioni di condivisione e apertura di engine-ui (le app di oggi non
         cambiano): le tre <queries>, il provider FluidShareFileProvider, il permesso VIBRATE;
       - la variante "senza" (`<queries tools:node="remove"/>` e il provider tolto) non abbia piu' ne' <queries> ne' il
         provider, ma tenga VIBRATE e il provider di avvio;
       - la variante "senzaDettaglio" abbia tolto le tre intenzioni di engine-ui e il provider, e tenuto le <queries> di
         engine-feedback (le due app di WhatsApp);
       - nessuna variante porti engine-diagnostics, engine-ink o androidx.ink fra le dipendenze di esecuzione.
  3. Con -ConProve gira anche la prova del codice (LeggeraTest, Robolectric): la segnalazione funziona davvero senza i
     due moduli facoltativi.

  Esce con 0 se tutto torna, 1 se un controllo cade.

.PARAMETER SoloControlli
  Non lancia Gradle: legge i manifest che una corsa precedente ha gia' scritto (serve quando Gradle gira da una coda).

.PARAMETER ConProve
  Lancia anche `:app:testPienaDebugUnitTest`.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\qa\app-leggera\verifica.ps1 -ConProve

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\qa\app-leggera\verifica.ps1 -SoloControlli
#>
[CmdletBinding()]
param(
  [switch]$SoloControlli,
  [switch]$ConProve
)

$ErrorActionPreference = "Stop"
$here = $PSScriptRoot
$engineRoot = (Resolve-Path (Join-Path $here "..\..\..")).Path
$wrapper = Join-Path $engineRoot "gradlew.bat"

$variants = @("piena", "senza", "senzaDettaglio")
function VariantTask($v) { return "$($v.Substring(0,1).ToUpper())$($v.Substring(1))" }

if (-not $SoloControlli) {
  $tasks = @()
  foreach ($v in $variants) { $tasks += ":app:process$(VariantTask $v)DebugMainManifest" }
  $tasks += ":app:dipendenzeLeggera"
  if ($ConProve) { $tasks += ":app:testPienaDebugUnitTest" }
  Write-Host "gradle $($tasks -join ' ')" -ForegroundColor Cyan
  & $wrapper -p $here --no-daemon --no-watch-fs --no-build-cache @tasks
  if ($LASTEXITCODE -ne 0) { Write-Host "ERRORE: Gradle ha fallito ($LASTEXITCODE)." -ForegroundColor Red; exit 1 }
}

$failures = New-Object System.Collections.Generic.List[string]
function Check($ok, $what) {
  if ($ok) { Write-Host "  ok    $what" -ForegroundColor Green }
  else { Write-Host "  CADE  $what" -ForegroundColor Red; $failures.Add($what) | Out-Null }
}

function Merged($variant) {
  # `process<Variante>DebugMainManifest` scrive in merged_manifest (singolare); merged_manifests (plurale) c'e' solo per le
  # varianti che un altro compito ha fatto fondere (la prova del codice). Si cerca prima il singolare.
  $file = $null
  foreach ($folder in @("merged_manifest", "merged_manifests")) {
    $dir = Join-Path $here "app\build\intermediates\$folder\${variant}Debug"
    $file = Get-ChildItem -LiteralPath $dir -Recurse -Filter AndroidManifest.xml -ErrorAction SilentlyContinue |
      Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($file) { break }
  }
  if (-not $file) { Fail "manca il manifest unito di $variant in app\build\intermediates\merged_manifest" }
  [xml]$xml = [System.IO.File]::ReadAllText($file.FullName)
  return $xml
}

function Fail($message) { Write-Host "ERRORE: $message" -ForegroundColor Red; exit 1 }

$androidNs = "http://schemas.android.com/apk/res/android"
function AndroidAttr($node, $name) { return $node.GetAttribute($name, $androidNs) }

function Describe($xml) {
  $queries = @($xml.manifest.queries)
  $intents = @()
  $packages = @()
  foreach ($q in $queries) {
    if (-not $q) { continue }
    foreach ($i in @($q.intent)) {
      if (-not $i) { continue }
      $action = (@($i.action) | ForEach-Object { AndroidAttr $_ "name" }) -join ","
      $scheme = (@($i.data) | ForEach-Object { AndroidAttr $_ "scheme" } | Where-Object { $_ }) -join ","
      $intents += "$action|$scheme"
    }
    foreach ($p in @($q.package)) { if ($p) { $packages += (AndroidAttr $p "name") } }
  }
  $providers = @($xml.manifest.application.provider | Where-Object { $_ } | ForEach-Object { AndroidAttr $_ "name" })
  $permissions = @($xml.manifest."uses-permission" | Where-Object { $_ } | ForEach-Object { AndroidAttr $_ "name" })
  return [pscustomobject]@{
    HasQueries  = ($queries | Where-Object { $_ }).Count -gt 0
    Intents     = $intents
    Packages    = $packages
    Providers   = $providers
    Permissions = $permissions
  }
}

$shareProvider = "dev.antigravity.fluidengine.ui.fluid.share.FluidShareFileProvider"
$startup = "androidx.startup.InitializationProvider"
$send = "android.intent.action.SEND|"
$sendMany = "android.intent.action.SEND_MULTIPLE|"
$viewContent = "android.intent.action.VIEW|content"

Write-Host "piena (le app di oggi: niente di tolto)" -ForegroundColor Cyan
$piena = Describe (Merged "piena")
Check ($piena.Intents -contains $send) "la <queries> SEND di engine-ui c'e'"
Check ($piena.Intents -contains $sendMany) "la <queries> SEND_MULTIPLE di engine-ui c'e'"
Check ($piena.Intents -contains $viewContent) "la <queries> VIEW content:// di engine-ui c'e'"
Check ($piena.Providers -contains $shareProvider) "il FileProvider di engine-ui c'e'"
Check ($piena.Providers -contains $startup) "il provider di avvio c'e'"
Check ($piena.Permissions -contains "android.permission.VIBRATE") "il permesso VIBRATE c'e'"
Check ($piena.Packages -contains "com.whatsapp") "le <queries> di engine-feedback (WhatsApp) ci sono"

Write-Host "senza (<queries tools:node=remove/> e il provider tolti)" -ForegroundColor Cyan
$senza = Describe (Merged "senza")
Check (-not $senza.HasQueries) "nessuna <queries> nel manifest unito"
Check ($senza.Intents.Count -eq 0 -and $senza.Packages.Count -eq 0) "nessuna intenzione e nessun pacchetto dichiarati"
Check ($senza.Providers -notcontains $shareProvider) "il FileProvider di engine-ui non c'e' piu'"
Check ($senza.Providers -contains $startup) "il provider di avvio resta"
Check ($senza.Permissions -contains "android.permission.VIBRATE") "il permesso VIBRATE resta"

Write-Host "senzaDettaglio (le dichiarazioni di engine-ui tolte una per una)" -ForegroundColor Cyan
$detail = Describe (Merged "senzaDettaglio")
Check ($detail.Intents -notcontains $send) "SEND tolta"
Check ($detail.Intents -notcontains $sendMany) "SEND_MULTIPLE tolta"
Check ($detail.Intents -notcontains $viewContent) "VIEW content:// tolta"
Check ($detail.Providers -notcontains $shareProvider) "il FileProvider di engine-ui non c'e' piu'"
Check ($detail.Providers -contains $startup) "il provider di avvio resta"
Check ($detail.Permissions -contains "android.permission.VIBRATE") "il permesso VIBRATE resta"
Check ($detail.Packages -contains "com.whatsapp") "le <queries> di engine-feedback (WhatsApp) restano"

Write-Host "dipendenze di esecuzione (nessuna dei moduli facoltativi)" -ForegroundColor Cyan
foreach ($v in $variants) {
  $file = Join-Path $here "app\build\dipendenze-$v.txt"
  if (-not (Test-Path -LiteralPath $file)) { Fail "manca $file (rilancia senza -SoloControlli)" }
  $text = [System.IO.File]::ReadAllText($file)
  Check ($text -match "engine-ui") "$v : engine-ui c'e' (la prova legge l'albero giusto)"
  Check ($text -match "engine-feedback") "$v : engine-feedback c'e'"
  Check ($text -notmatch "engine-diagnostics") "$v : niente engine-diagnostics"
  Check ($text -notmatch "engine-ink") "$v : niente engine-ink"
  Check ($text -notmatch "androidx\.ink") "$v : niente androidx.ink (la libreria nativa del disegno)"
}

Write-Host ""
if ($failures.Count -gt 0) {
  Write-Host "$($failures.Count) controlli caduti." -ForegroundColor Red
  exit 1
}
Write-Host "Tutti i controlli sono andati a buon fine." -ForegroundColor Green
exit 0
