<#
.SYNOPSIS
  Verifica che l'engine dentro un'app sia quello che l'app dice di usare.

.DESCRIPTION
  Controlla le quattro cose che possono divergere in silenzio:
    - engine.properties, ENGINE_VERSION e EngineBuild.VERSION dicono la stessa versione;
    - la cartella dell'engine e' agganciata al tag corrispondente, oppure, su un ramo senza tag (il 4.0 prima
      della 4.0.0), al commit che engine.properties scrive in `engine.commit` (F8.40);
    - il settings.gradle include davvero i moduli che engine.properties dichiara;
    - nessuno ha modificato l'engine in locale senza committare (il modo tipico in cui una copia
      condivisa smette di essere condivisa).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File engine\tools\engine-doctor.ps1 -AppRoot .
#>
[CmdletBinding()]
param(
  [Parameter(Mandatory = $true)][string]$AppRoot,
  [switch]$SkipAppAudit
)

$ErrorActionPreference = "Stop"
$problems = 0

# Get-Content -Raw in PowerShell 5.1 decodifica con la codepage ANSI del sistema, non UTF-8.
function Read-TextFile($path) {
  return [System.IO.File]::ReadAllText($path, (New-Object System.Text.UTF8Encoding($false)))
}

function Ok($message) { Write-Host "  ok    $message" -ForegroundColor Green }
function Warn($message) { Write-Host "  nota  $message" -ForegroundColor Yellow }
function Bad($message) {
  Write-Host "  KO    $message" -ForegroundColor Red
  $script:problems++
}

# git scrive su stderr anche quando non e' successo niente di grave, e con ErrorActionPreference a
# Stop PowerShell 5.1 tratta quello come un errore terminante. Le chiamate passano tutte da qui, che
# guarda il codice di uscita e ignora il resto.
function Invoke-Git {
  param([string[]]$Arguments)
  $previous = $ErrorActionPreference
  $ErrorActionPreference = "Continue"
  try {
    $output = & git @Arguments 2>&1 | ForEach-Object { $_.ToString() }
    return [pscustomobject]@{ Code = $LASTEXITCODE; Lines = @($output) }
  } finally {
    $ErrorActionPreference = $previous
  }
}

$appRootFull = (Resolve-Path -LiteralPath $AppRoot).Path
Write-Host "Fluid Engine - controllo di $appRootFull" -ForegroundColor Cyan
Write-Host ""

$propertiesPath = Join-Path $appRootFull "engine.properties"
if (-not (Test-Path -LiteralPath $propertiesPath)) {
  Bad "manca engine.properties: questa app non risulta collegata all'engine."
  exit 1
}

$properties = @{}
foreach ($line in Get-Content -LiteralPath $propertiesPath) {
  $trimmed = $line.Trim()
  if ($trimmed.Length -eq 0 -or $trimmed.StartsWith("#")) { continue }
  $index = $trimmed.IndexOf("=")
  if ($index -lt 1) { continue }
  $properties[$trimmed.Substring(0, $index).Trim()] = $trimmed.Substring($index + 1).Trim()
}

$pinned = $properties["engine.version"]
$enginePath = $properties["engine.path"]
if ([string]::IsNullOrWhiteSpace($enginePath)) { $enginePath = "engine" }
$engineFull = Join-Path $appRootFull $enginePath

# Un'app "porto" non ospita i moduli: ha una copia del look nel proprio codice, perche' i moduli non
# ci entrano. Il controllo che ha senso e' un altro, e sta tutto in un numero: quello scritto nel
# codice deve essere quello che engine.properties dichiara, altrimenti nessuno dei due dice il vero.
if ($properties["engine.mode"] -eq "port") {
  Ok "engine.properties: porto del look, allineato alla $pinned"
  $portFile = $properties["engine.portFile"]
  if ([string]::IsNullOrWhiteSpace($portFile)) {
    Warn "engine.portFile non e' indicato: non so quale file contiene il porto."
  } else {
    $portFull = Join-Path $appRootFull $portFile
    if (-not (Test-Path -LiteralPath $portFull)) {
      Bad "engine.portFile punta a $portFile, che non esiste."
    } else {
      $match = Select-String -LiteralPath $portFull -Pattern 'FLUID_PORT_OF: String = "([^"]+)"'
      if (-not $match) {
        Bad "in $portFile non trovo FLUID_PORT_OF."
      } elseif ($match.Matches.Groups[1].Value -ne $pinned) {
        Bad "FLUID_PORT_OF dice $($match.Matches.Groups[1].Value) ma engine.properties dice $pinned"
      } else {
        Ok "FLUID_PORT_OF: $pinned"
      }
    }
  }
  Write-Host ""
  Write-Host "Un porto non si aggiorna da solo: quando l'engine va avanti, va riportato a mano." -ForegroundColor Cyan
  if ($problems -eq 0) { Write-Host "Tutto a posto." -ForegroundColor Green; exit 0 }
  Write-Host "$problems problemi da sistemare." -ForegroundColor Red
  exit 1
}

Ok "engine.properties: versione $pinned, cartella $enginePath"

if (-not (Test-Path -LiteralPath $engineFull)) {
  Bad "la cartella $engineFull non esiste (submodule non inizializzato? git submodule update --init)"
  exit 1
}

$versionFilePath = Join-Path $engineFull "ENGINE_VERSION"
if (Test-Path -LiteralPath $versionFilePath) {
  $fileVersion = (Read-TextFile $versionFilePath).Trim()
  if ($fileVersion -eq $pinned) {
    Ok "ENGINE_VERSION: $fileVersion"
  } else {
    Bad "ENGINE_VERSION dice $fileVersion ma engine.properties dice $pinned"
  }
} else {
  Bad "manca ENGINE_VERSION in $engineFull"
}

$buildKt = Join-Path $engineFull "engine-foundation\src\main\kotlin\dev\antigravity\fluidengine\foundation\EngineVersion.kt"
if (Test-Path -LiteralPath $buildKt) {
  $match = Select-String -LiteralPath $buildKt -Pattern 'const val VERSION: String = "([^"]+)"'
  if ($match) {
    $constant = $match.Matches.Groups[1].Value
    if ($constant -eq $pinned) {
      Ok "EngineBuild.VERSION: $constant"
    } else {
      Bad "EngineBuild.VERSION dice ${constant}: il manifest remoto giudichera' questa app sulla versione sbagliata"
    }
  } else {
    Warn "non riesco a leggere EngineBuild.VERSION da EngineVersion.kt"
  }
} else {
  Bad "manca engine-foundation: $engineFull non sembra un Fluid Engine completo"
}

# In un submodule .git e' un file, non una cartella: Test-Path va bene per entrambi.
if (Test-Path -LiteralPath (Join-Path $engineFull ".git")) {
  Push-Location $engineFull
  try {
    $status = Invoke-Git @("status", "--porcelain")
    if ($status.Code -ne 0) {
      Warn "git non risponde in ${engineFull}: salto i controlli sul repo."
    } else {
      $dirty = $status.Lines | Where-Object { $_.Trim().Length -gt 0 }
      if ($dirty) {
        Warn "l'engine ha modifiche locali non committate:"
        $dirty | ForEach-Object { Write-Host "        $_" -ForegroundColor Yellow }
        Warn "finche' restano qui, questa app non usa l'engine condiviso ma una sua variante."
      } else {
        Ok "nessuna modifica locale"
      }

      # Sullo stesso commit possono stare anche i tag delle beta della galleria (beta-fluid-glass-...,
      # annotati): `git describe` sceglieva quello e diceva che l'app era agganciata alla galleria. Contano
      # solo i tag dell'engine fra quelli che puntano qui.
      $pointing = Invoke-Git @("tag", "--points-at", "HEAD")
      $engineTags = @($pointing.Lines | ForEach-Object { $_.Trim() } | Where-Object { $_ -like "engine-*" })
      # F8.40 (M-02, Pampa Mail): un'app agganciata per commit a un ramo senza tag (il 4.0 prima della 4.0.0) lo
      # scrive in engine.properties come `engine.commit`. Allora il controllo e' sul commit: l'engine deve essere li'.
      # engine-update.ps1 riscrive engine.properties senza quella riga quando l'app torna su un tag.
      $pinnedCommit = $properties["engine.commit"]
      if ($pointing.Code -ne 0) {
        Warn "git non dice quali tag puntano qui: salto il controllo del tag."
      } elseif ($engineTags -contains "engine-$pinned") {
        Ok "agganciato al tag engine-$pinned"
      } elseif (-not [string]::IsNullOrWhiteSpace($pinnedCommit)) {
        $pinnedCommit = $pinnedCommit.Trim().ToLowerInvariant()
        $head = Invoke-Git @("rev-parse", "HEAD")
        $headSha = (@($head.Lines) | Select-Object -First 1)
        if ($pinnedCommit -notmatch '^[0-9a-f]{7,40}$') {
          Bad "engine.commit dice '$pinnedCommit', che non e' un commit (da 7 a 40 cifre esadecimali)"
        } elseif ($head.Code -ne 0 -or [string]::IsNullOrWhiteSpace($headSha)) {
          Warn "git non dice su che commit e' l'engine: salto il controllo di engine.commit."
        } elseif ($headSha.Trim().ToLowerInvariant().StartsWith($pinnedCommit)) {
          Ok "agganciato per commit a $($headSha.Trim().Substring(0, 7)) (ramo senza tag: va bene finche' la $(($pinned -split '-')[0]) non ha il suo tag)"
        } else {
          Bad "engine.commit dice $pinnedCommit ma l'engine e' su $($headSha.Trim().Substring(0, 7)): git -C $enginePath checkout $pinnedCommit"
        }
      } elseif ($engineTags.Count -gt 0) {
        Bad "agganciato a $($engineTags -join ', '), ma engine.properties dice $pinned"
      } else {
        Warn "non e' agganciato a un tag dell'engine (branch di lavoro?). Va bene mentre sviluppi, non per una release."
      }
    }
  } finally {
    Pop-Location
  }
} else {
  Warn "l'engine non e' un repo git: installazione in modalita' copia, aggiornabile solo ricopiando."
}

$settingsPath = Join-Path $appRootFull "settings.gradle"
if (-not (Test-Path -LiteralPath $settingsPath)) {
  $settingsPath = Join-Path $appRootFull "settings.gradle.kts"
}
if (Test-Path -LiteralPath $settingsPath) {
  $settings = Read-TextFile $settingsPath
  if ($settings -match "fluid-engine \(inizio\)") {
    Ok "settings.gradle include i moduli dell'engine"

    # Un modulo elencato in engine.properties ma non nel settings.gradle (o viceversa) e' il modo in
    # cui un'app si ritrova a compilare qualcosa che nessuno ha chiesto, o a non trovare un progetto
    # che una dipendenza si aspetta.
    $declared = $properties["engine.modules"]
    if ([string]::IsNullOrWhiteSpace($declared)) {
      Warn "engine.properties non elenca i moduli (installazione precedente alla 1.1.0): rilancia engine-install.ps1 per registrarli."
    } else {
      $expected = @($declared -split "," | ForEach-Object { $_.Trim() } | Where-Object { $_ })
      $missing = @($expected | Where-Object { $settings -notmatch [regex]::Escape($_) })
      if ($missing.Count -gt 0) {
        Bad "engine.properties elenca $($missing -join ', ') ma il settings.gradle non li include: rilancia engine-install.ps1"
      } else {
        Ok "moduli inclusi: $($expected -join ', ')"
      }
    }
  } else {
    Bad "settings.gradle non include l'engine: esegui engine-install.ps1"
  }
} else {
  Bad "nessun settings.gradle in $appRootFull"
}

# Controlli informativi sull'uso dell'engine nei sorgenti dell'app (A1-A8).
# Producono SOLO note informative (Warn): non incrementano mai $problems e non cambiano mai il codice di uscita.
# Escludono i test (src/test*, src/androidTest*), i file generati (build/) e la cartella dell'engine stesso.
# Rimuove commenti, stringhe ("..." / """...""") e letterali char ('...') sostituendoli con spazi (preservando \n),
# ma continua a scansionare il codice Kotlin dentro le espressioni template ${...}.
function Strip-KotlinNoise([string]$Source) {
  $sb = New-Object System.Text.StringBuilder($Source.Length)
  $stack = New-Object System.Collections.Generic.Stack[object]
  $n = $Source.Length
  $i = 0
  while ($i -lt $n) {
    $c = $Source[$i]
    $top = if ($stack.Count -gt 0) { $stack.Peek() } else { $null }
    if ($top -eq "str") {
      if ($c -eq '\' -and ($i + 1) -lt $n) {
        [void]$sb.Append(' ')
        if ($Source[$i + 1] -eq "`n") { [void]$sb.Append("`n") } else { [void]$sb.Append(' ') }
        $i += 2; continue
      }
      if ($c -eq '$' -and ($i + 1) -lt $n -and $Source[$i + 1] -eq '{') {
        [void]$sb.Append('  '); $stack.Push([pscustomobject]@{ Kind = "tpl"; Depth = 1 }); $i += 2; continue
      }
      if ($c -eq "`n") {
        [void]$sb.Append("`n"); [void]$stack.Pop(); $i++; continue
      }
      [void]$sb.Append(' ')
      if ($c -eq '"') { [void]$stack.Pop() }
      $i++; continue
    }
    if ($top -eq "raw") {
      if ($c -eq '$' -and ($i + 1) -lt $n -and $Source[$i + 1] -eq '{') {
        [void]$sb.Append('  '); $stack.Push([pscustomobject]@{ Kind = "tpl"; Depth = 1 }); $i += 2; continue
      }
      if ($c -eq '"' -and ($i + 2) -lt $n -and $Source[$i + 1] -eq '"' -and $Source[$i + 2] -eq '"') {
        while ($i -lt $n -and $Source[$i] -eq '"') { [void]$sb.Append(' '); $i++ }
        [void]$stack.Pop(); continue
      }
      if ($c -eq "`n") { [void]$sb.Append("`n") } else { [void]$sb.Append(' ') }
      $i++; continue
    }
    if ($c -eq '/' -and ($i + 1) -lt $n -and $Source[$i + 1] -eq '/') {
      while ($i -lt $n -and $Source[$i] -ne "`n") { [void]$sb.Append(' '); $i++ }
      continue
    }
    if ($c -eq '/' -and ($i + 1) -lt $n -and $Source[$i + 1] -eq '*') {
      $depth = 1; [void]$sb.Append('  '); $i += 2
      while ($i -lt $n -and $depth -gt 0) {
        if ($Source[$i] -eq '/' -and ($i + 1) -lt $n -and $Source[$i + 1] -eq '*') {
          $depth++; [void]$sb.Append('  '); $i += 2
        } elseif ($Source[$i] -eq '*' -and ($i + 1) -lt $n -and $Source[$i + 1] -eq '/') {
          $depth--; [void]$sb.Append('  '); $i += 2
        } else {
          if ($Source[$i] -eq "`n") { [void]$sb.Append("`n") } else { [void]$sb.Append(' ') }
          $i++
        }
      }
      continue
    }
    if ($c -eq '"' -and ($i + 2) -lt $n -and $Source[$i + 1] -eq '"' -and $Source[$i + 2] -eq '"') {
      [void]$sb.Append('   '); $stack.Push("raw"); $i += 3; continue
    }
    if ($c -eq '"') {
      [void]$sb.Append(' '); $stack.Push("str"); $i++; continue
    }
    if ($c -eq "'") {
      [void]$sb.Append(' '); $i++
      while ($i -lt $n) {
        $ch = $Source[$i]
        if ($ch -eq '\' -and ($i + 1) -lt $n) {
          [void]$sb.Append(' ')
          if ($Source[$i + 1] -eq "`n") { [void]$sb.Append("`n") } else { [void]$sb.Append(' ') }
          $i += 2; continue
        }
        if ($ch -eq "`n") { [void]$sb.Append("`n"); $i++; break }
        [void]$sb.Append(' '); $i++
        if ($ch -eq "'") { break }
      }
      continue
    }
    if ($null -ne $top -and $top.Kind -eq "tpl") {
      if ($c -eq '{') {
        $top.Depth++
        [void]$sb.Append($c); $i++; continue
      } elseif ($c -eq '}') {
        $top.Depth--
        if ($top.Depth -eq 0) {
          [void]$stack.Pop()
          [void]$sb.Append(' '); $i++; continue
        }
        [void]$sb.Append($c); $i++; continue
      }
    }
    [void]$sb.Append($c); $i++
  }
  return $sb.ToString()
}

function Find-BalancedEnd([string]$Text, [int]$OpenIndex, [char]$OpenChar, [char]$CloseChar) {
  $depth = 0
  $n = $Text.Length
  for ($i = $OpenIndex; $i -lt $n; $i++) {
    $c = $Text[$i]
    if ($c -eq $OpenChar) {
      $depth++
    } elseif ($c -eq $CloseChar) {
      $depth--
      if ($depth -eq 0) { return $i }
    }
  }
  return -1
}

function Test-FluidScreenLegacyActions([string]$Code) {
  $matches = [regex]::Matches($Code, '\bFluidScreen\s*\(')
  foreach ($m in $matches) {
    $openParen = $m.Index + $m.Length - 1
    $closeParen = Find-BalancedEnd $Code $openParen '(' ')'
    if ($closeParen -lt 0) { continue }
    # Cerca `actions = {` solo al primo livello di parentesi della chiamata FluidScreen(...) (fuori da lambda annidate).
    $paren = 0
    $brace = 0
    $topLevel = New-Object System.Text.StringBuilder
    for ($i = $openParen + 1; $i -lt $closeParen; $i++) {
      $c = $Code[$i]
      if ($c -eq '(') { $paren++; continue }
      if ($c -eq ')') { $paren--; continue }
      if ($c -eq '{') {
        if ($paren -eq 0 -and $brace -eq 0) { [void]$topLevel.Append('{') }
        $brace++
        continue
      }
      if ($c -eq '}') { $brace--; continue }
      if ($paren -eq 0 -and $brace -eq 0) { [void]$topLevel.Append($c) }
    }
    if ($topLevel.ToString() -match '\bactions\s*=\s*\{') { return $true }
  }
  return $false
}

function Test-AnimatedVisibilityBarButton([string]$Code) {
  $barButtonRegex = '\b(FluidBarAction|FluidGlassIconButton|FluidGlassButton|FluidCapsuleAction|FluidToolbarBar|FluidToolbarButton|FluidToolbarIconButton|IconButton)\s*\('
  $matches = [regex]::Matches($Code, '\bAnimatedVisibility\s*\(')
  foreach ($m in $matches) {
    $openParen = $m.Index + $m.Length - 1
    $closeParen = Find-BalancedEnd $Code $openParen '(' ')'
    if ($closeParen -lt 0) { continue }
    $j = $closeParen + 1
    while ($j -lt $Code.Length -and [char]::IsWhiteSpace($Code[$j])) { $j++ }
    if ($j -ge $Code.Length -or $Code[$j] -ne '{') { continue }
    $closeBrace = Find-BalancedEnd $Code $j '{' '}'
    if ($closeBrace -lt 0) { continue }
    $body = $Code.Substring($j + 1, $closeBrace - $j - 1)
    if ($body -match $barButtonRegex) { return $true }
  }
  return $false
}

if (-not $SkipAppAudit) {
  $enginePrefix = ([System.IO.Path]::GetFullPath($engineFull).TrimEnd('\', '/') + '\')
  $appPrefix = ([System.IO.Path]::GetFullPath($appRootFull).TrimEnd('\', '/') + '\')
  $appKotlinFiles = @(Get-ChildItem -LiteralPath $appRootFull -Recurse -File -Filter "*.kt" -ErrorAction SilentlyContinue | Where-Object {
    $full = [System.IO.Path]::GetFullPath($_.FullName)
    if ($full.StartsWith($enginePrefix, [System.StringComparison]::OrdinalIgnoreCase)) { return $false }
    if ($full -match '(?i)[\\/](build|\.gradle|\.git)[\\/]') { return $false }
    return ($full -match '(?i)[\\/]src[\\/]main[\\/]')
  })

  if ($appKotlinFiles.Count -gt 0) {
    $auditNotes = 0
    $navHostsByModule = @{}
    foreach ($file in $appKotlinFiles) {
      $full = [System.IO.Path]::GetFullPath($file.FullName)
      $rel = if ($full.StartsWith($appPrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
        $full.Substring($appPrefix.Length)
      } else {
        $file.Name
      }
      $code = Strip-KotlinNoise (Read-TextFile $full)

      if (Test-FluidScreenLegacyActions $code) {
        Warn "uso app ($rel): actions = { ... } dentro FluidScreen - usa toolbar = { ... } per il morph tra schermate."
        $auditNotes++
      }
      if ($code -match '\bToast\s*\.\s*makeText\s*\(') {
        Warn "uso app ($rel): Toast.makeText trovato - usa le notifiche o il feedback dell'engine (FluidNotificationHost / FluidBanner)."
        $auditNotes++
      }
      if ($code -match '\bCircularProgressIndicator\s*\(') {
        Warn "uso app ($rel): CircularProgressIndicator trovato - usa FluidSpinner o FluidProgressBar / FluidIndeterminateBar."
        $auditNotes++
      }
      if (Test-AnimatedVisibilityBarButton $code) {
        Warn "uso app ($rel): AnimatedVisibility attorno a un tasto di barra - usa toolbar = { ... } o FluidGlassContainer per la comparsa del vetro."
        $auditNotes++
      }

      $navCount = ([regex]::Matches($code, '\bFluidNavHost\s*\(')).Count
      if ($navCount -gt 0) {
        $srcIdx = $full.IndexOf("\src\main\", [System.StringComparison]::OrdinalIgnoreCase)
        $moduleDir = if ($srcIdx -gt 0) { $full.Substring(0, $srcIdx) } else { $appRootFull }
        $moduleRel = if ($moduleDir.Length -gt $appPrefix.Length -and $moduleDir.StartsWith($appPrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
          $moduleDir.Substring($appPrefix.Length)
        } elseif ($moduleDir.Equals($appRootFull, [System.StringComparison]::OrdinalIgnoreCase)) {
          "."
        } else {
          Split-Path -Leaf $moduleDir
        }
        if (-not $navHostsByModule.ContainsKey($moduleRel)) { $navHostsByModule[$moduleRel] = 0 }
        $navHostsByModule[$moduleRel] += $navCount
      }
    }
    foreach ($moduleRel in ($navHostsByModule.Keys | Sort-Object)) {
      $count = $navHostsByModule[$moduleRel]
      if ($count -gt 1) {
        Warn "uso app (modulo $moduleRel): trovati $count FluidNavHost nello stesso modulo - tieni un solo host per il morph fra schede."
        $auditNotes++
      }
    }
    if ($auditNotes -eq 0) {
      Ok "controlli d'uso app: nessuna nota"
    }
  }
}

Write-Host ""
if ($problems -eq 0) {
  Write-Host "Tutto a posto." -ForegroundColor Green
  exit 0
} else {
  Write-Host "$problems problemi da sistemare." -ForegroundColor Red
  exit 1
}
