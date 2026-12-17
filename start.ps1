# Starts DailyCiney as one program on http://localhost:8080 (the backend also serves the built website).
# -NoBrowser: don't open the browser (used when it starts with Windows).
param([switch]$NoBrowser)
$ErrorActionPreference = "Stop"

$url = "http://localhost:8080"

# Auto-detect JDK (supports Android Studio JBR if system JAVA_HOME is not set)
if (-not $env:JAVA_HOME -and (Test-Path "C:\Program Files\Android\Android Studio\jbr\bin\java.exe")) {
    $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
}

# Processes listening on a TCP port. Get-NetTCPConnection doesn't work on every PC, so netstat is the fallback.
function Get-ListenerPids([int]$Port) {
    $found = @()
    try {
        $found = @(Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction Stop |
            Select-Object -ExpandProperty OwningProcess -Unique)
    } catch { $found = @() }
    if ($found.Count -eq 0) {
        $found = @(netstat -ano | ForEach-Object {
            if ($_ -match '^\s*TCP\s+(\S+):(\d+)\s+\S+\s+LISTENING\s+(\d+)\s*$' -and [int]$Matches[2] -eq $Port) { [int]$Matches[3] }
        } | Select-Object -Unique)
    }
    return $found
}

# True when something accepts connections on the port. This works even on PCs where Get-NetTCPConnection and
# netstat don't report the port (seen on Windows Insider builds).
function Test-PortOpen([int]$Port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $task = $client.ConnectAsync("127.0.0.1", $Port)
        return ($task.Wait(1500) -and $client.Connected)
    } catch {
        return $false
    } finally {
        $client.Dispose()
    }
}

function Test-PortInUse([int]$Port) {
    return (Test-PortOpen $Port) -or (@(Get-ListenerPids $Port).Count -gt 0)
}

# Set up with tunnel-setup.cmd: DailyCiney also goes online at this address (nothing when it isn't set up).
$tunnelScript = Join-Path $PSScriptRoot "tunnel.ps1"
$publicUrl = & $tunnelScript -Address

if (Test-PortInUse 8080) {
    # Only this version serves the website from :8080. Anything else on the port (an older DailyCiney, or one
    # started with start-dev.cmd) has to be stopped first, or the browser would show "not found".
    $servesSite = $false
    try {
        $page = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 10 -ErrorAction Stop
        $servesSite = $page.StatusCode -eq 200 -and $page.Content -match 'id="root"'
    } catch { $servesSite = $false }
    if ($servesSite) {
        Write-Host "DailyCiney is already running at $url." -ForegroundColor Green
        if ($publicUrl) { & $tunnelScript -Start }
        if (-not $NoBrowser) { Start-Process $url }
        exit 0
    }
    Write-Host "Something else is using port 8080: probably an older DailyCiney, or one started with start-dev.cmd." -ForegroundColor Yellow
    Write-Host "Run stop.cmd, then start.cmd again." -ForegroundColor Yellow
    exit 1
}

# --- Website: install packages and build when the source is newer than the last build ----------------------
$frontendDir = Join-Path $PSScriptRoot "frontend"
$installedMarker = Join-Path $frontendDir "node_modules\.package-lock.json"
$lockFile = Join-Path $frontendDir "package-lock.json"
if ((-not (Test-Path $installedMarker)) -or
    ((Get-Item $lockFile).LastWriteTime -gt (Get-Item $installedMarker).LastWriteTime)) {
    Write-Host "Installing website packages..." -ForegroundColor Cyan
    Push-Location $frontendDir
    try {
        npm install
        if ($LASTEXITCODE -ne 0) { throw "npm install failed (exit code $LASTEXITCODE)" }
    } finally { Pop-Location }
}

$builtIndex = Join-Path $frontendDir "dist\index.html"
$sources = @(Get-ChildItem -Path (Join-Path $frontendDir "src") -Recurse -File) +
    @(Get-Item (Join-Path $frontendDir "index.html"), $lockFile)
$newest = ($sources | Sort-Object LastWriteTime -Descending | Select-Object -First 1).LastWriteTime
if ((-not (Test-Path $builtIndex)) -or ($newest -gt (Get-Item $builtIndex).LastWriteTime)) {
    Write-Host "Building the website (about half a minute)..." -ForegroundColor Cyan
    Push-Location $frontendDir
    try {
        npm run build
        if ($LASTEXITCODE -ne 0) { throw "The website build failed (exit code $LASTEXITCODE)" }
    } finally { Pop-Location }
}

# --- Backend (serves the website too) ------------------------------------------------------------------------
# Sign-in providers send people back to this address. A value set in backend/config/application.yml wins,
# except while DailyCiney is online: then sign-in, cookies and calendar links always use the public address.
if ($publicUrl) {
    $env:DAILYCINEY_PUBLIC_URL = $publicUrl
    $env:DAILYCINEY_AUTH_PUBLICURL = $publicUrl
} elseif (-not $env:DAILYCINEY_PUBLIC_URL) {
    $env:DAILYCINEY_PUBLIC_URL = $url
}
Write-Host "Starting DailyCiney..." -ForegroundColor Yellow
# The window closes by itself when DailyCiney stops normally, and stays open to show the error if it fails.
Start-Process -FilePath "cmd.exe" -ArgumentList "/c title DailyCiney && gradlew.bat bootRun || pause" `
    -WorkingDirectory (Join-Path $PSScriptRoot "backend") -WindowStyle Minimized
# Visitors see Cloudflare's "can't reach" page for the minute or so until the backend is up.
if ($publicUrl) { & $tunnelScript -Start }

$deadline = (Get-Date).AddMinutes(4)
while (-not (Test-PortInUse 8080)) {
    if ((Get-Date) -gt $deadline) {
        Write-Host "DailyCiney is taking a while to start. Check the DailyCiney window on the taskbar." -ForegroundColor Yellow
        exit 0
    }
    Start-Sleep -Seconds 2
}
Write-Host "DailyCiney is running at $url. Run stop.cmd to stop it." -ForegroundColor Green
if (-not $NoBrowser) { Start-Process $url }
