<#
.SYNOPSIS
  Starts the AIDLC software factory POC: Workflow Manager API on :8080 and the UI on :4200.

.DESCRIPTION
  1. Checks the tools it needs (Java 21, Maven, Node, git) and shows which agent harnesses are installed.
  2. Creates the local git remote for the sample service the first time.
  3. Builds the backend when a jar is missing or the Java sources are newer than it (or with -Rebuild).
  4. Installs the UI packages when needed.
  5. Starts the API and the UI, each in its own window, waits until both answer, and opens the browser.

  Stop everything with .\stop.ps1 (or close the two windows).

.EXAMPLE
  .\start.ps1
.EXAMPLE
  .\start.ps1 -Rebuild -NoBrowser
#>
param(
    [switch]$Rebuild,     # build the backend even if the jars look up to date
    [switch]$NoBrowser    # do not open http://localhost:4200
)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$ui = Join-Path $root 'workflow-manager-ui'
$backend = Join-Path $root 'backend'
$apiJar = Join-Path $backend 'workflow-manager-api\target\workflow-manager-api.jar'
$cliJar = Join-Path $backend 'factory-cli\target\factory-cli.jar'

function Write-Step($text) { Write-Host "==> $text" -ForegroundColor Cyan }
function Test-Tool($name) { [bool](Get-Command $name -ErrorAction SilentlyContinue) }
function Test-Port($port) { [bool](Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) }
# Java processes running this factory's jars (the API, or a Factory CLI run). On Windows they keep
# the jar locked, and Maven then fails with "Unable to rename ... .jar to ... .jar.original".
function Get-FactoryJava {
    $backendDir = [regex]::Escape((Join-Path $PSScriptRoot 'backend'))
    Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandLine -match '(workflow-manager-api|factory-cli)\.jar' -and
                       ($_.CommandLine -match $backendDir -or $_.CommandLine -notmatch '[\\/]') }
}
function Wait-Url($url, $seconds) {
    $deadline = (Get-Date).AddSeconds($seconds)
    while ((Get-Date) -lt $deadline) {
        try { Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3 | Out-Null; return $true } catch { Start-Sleep -Seconds 2 }
    }
    return $false
}

# 1. Tools -----------------------------------------------------------------------------------
Write-Step 'Checking tools'
$missing = @('java', 'mvn', 'node', 'npm', 'git') | Where-Object { -not (Test-Tool $_) }
if ($missing) { throw "Missing on PATH: $($missing -join ', '). Install them and open a new terminal." }
$javaVersion = (cmd /c 'java -version 2>&1' | Select-Object -First 1)
if ($javaVersion -notmatch '"(2[1-9]|[3-9]\d)') { throw "Java 21 or newer is needed, found: $javaVersion" }
foreach ($h in @(@('opencode', 'OpenCode', 'npm i -g opencode-ai'),
                 @('claude', 'Claude Code', 'npm i -g @anthropic-ai/claude-code'),
                 @('cursor-agent', 'Cursor agent CLI', 'install the Cursor CLI'))) {
    if (Test-Tool $h[0]) { Write-Host "    $($h[1]): installed" -ForegroundColor Green }
    else { Write-Host "    $($h[1]): not installed ($($h[2]))" -ForegroundColor DarkGray }
}

if (Test-Port 8080) { throw 'Port 8080 is already in use. Is the factory already running? Stop it with .\stop.ps1' }
if (Test-Port 4200) { throw 'Port 4200 is already in use. Is the factory already running? Stop it with .\stop.ps1' }

# 2. Sample git remote --------------------------------------------------------------------
$missingRemote = Get-ChildItem -Directory (Join-Path $root 'samples') | Where-Object {
    $_.Name -ne 'remotes' -and ((Test-Path (Join-Path $_.FullName 'pom.xml')) -or (Test-Path (Join-Path $_.FullName 'package.json'))) -and
    -not (Test-Path (Join-Path $root ('samples\remotes\' + $_.Name + '.git')))
}
if ($missingRemote) {
    Write-Step 'Creating the local git remotes for the sample projects'
    & (Join-Path $root 'scripts\init-sample-repo.ps1')
}

# 3. Backend ------------------------------------------------------------------------------
$needsBuild = $Rebuild -or -not (Test-Path $apiJar) -or -not (Test-Path $cliJar)
if (-not $needsBuild) {
    $jarTime = @((Get-Item $apiJar).LastWriteTime, (Get-Item $cliJar).LastWriteTime) | Sort-Object | Select-Object -First 1
    $newer = Get-ChildItem $backend -Recurse -File -Include *.java, pom.xml, *.properties, *.xml |
        Where-Object { $_.FullName -notmatch '\\target\\' -and $_.LastWriteTime -gt $jarTime } | Select-Object -First 1
    if ($newer) { $needsBuild = $true; Write-Host "    $($newer.Name) changed since the last build" }
}
if ($needsBuild) {
    $locking = @(Get-FactoryJava)
    if ($locking) {
        Write-Step "Stopping $($locking.Count) leftover factory Java process(es) that lock the jars"
        $locking | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue; Write-Host "    stopped pid $($_.ProcessId)" }
        Start-Sleep -Seconds 2   # Windows releases the file handles a moment after the process exits
    }
    Write-Step 'Building the backend (Maven)'
    Push-Location $backend
    try {
        mvn -q package -DskipTests
        if ($LASTEXITCODE -ne 0) {
            throw 'Backend build failed. If it says "Unable to rename ... .jar", a program still has the jar open: run .\stop.ps1, close any IDE or terminal running it, and try again.'
        }
    } finally { Pop-Location }
} else {
    Write-Step 'Backend is up to date'
}

# 4. UI packages --------------------------------------------------------------------------
$installed = Join-Path $ui 'node_modules\.package-lock.json'   # npm rewrites this on every install
if (-not (Test-Path $installed) -or (Get-Item (Join-Path $ui 'package.json')).LastWriteTime -gt (Get-Item $installed).LastWriteTime) {
    Write-Step 'Installing UI packages (npm install)'
    Push-Location $ui
    try { npm install; if ($LASTEXITCODE -ne 0) { throw 'npm install failed' } } finally { Pop-Location }
}

# 5. Start --------------------------------------------------------------------------------
Write-Step 'Starting the Workflow Manager API on :8080'
Start-Process powershell -WorkingDirectory $root -ArgumentList '-NoExit', '-Command',
    "`$host.UI.RawUI.WindowTitle = 'AIDLC API :8080'; java -jar `"$apiJar`""
Write-Step 'Starting the UI on :4200'
Start-Process powershell -WorkingDirectory $ui -ArgumentList '-NoExit', '-Command',
    "`$host.UI.RawUI.WindowTitle = 'AIDLC UI :4200'; npm start"

Write-Step 'Waiting for both to answer'
if (-not (Wait-Url 'http://localhost:8080/api/health' 90)) { throw 'The API did not start within 90 s. Look at the "AIDLC API :8080" window.' }
Write-Host '    API is up' -ForegroundColor Green
if (-not (Wait-Url 'http://localhost:4200' 180)) { throw 'The UI did not start within 180 s. Look at the "AIDLC UI :4200" window.' }
Write-Host '    UI is up' -ForegroundColor Green

Write-Host ''
Write-Host 'AIDLC factory is running' -ForegroundColor Green
Write-Host '  UI   http://localhost:4200'
Write-Host '  API  http://localhost:8080/api/health'
Write-Host '  Stop .\stop.ps1'
if (-not $NoBrowser) { Start-Process 'http://localhost:4200' }
