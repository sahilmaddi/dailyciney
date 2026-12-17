$ErrorActionPreference = "Stop"

# Auto-detect JDK (supports Android Studio JBR if system JAVA_HOME is not set)
if (-not $env:JAVA_HOME -and (Test-Path "C:\Program Files\Android\Android Studio\jbr\bin\java.exe")) {
    $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
}

function Test-PortInUse([int]$Port) {
    return [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)
}

# --- Backend ---------------------------------------------------------------
# Only one backend may run at a time: a second one fails on port 8080 and on the H2 file lock
# ("The file is locked: ...\data\dailyciney.mv.db").
$backendJob = $null
if (Test-PortInUse 8080) {
    Write-Host "Port 8080 is already in use - a DailyCiney backend is probably still running, so a second one was not started." -ForegroundColor Yellow
    Write-Host "Stop the old one first (close its window or Ctrl+C) if you want a fresh backend." -ForegroundColor Yellow
} else {
    Write-Host "Starting DailyCiney Java Backend on http://localhost:8080 ..." -ForegroundColor Yellow
    # /k keeps the window open so startup errors stay readable.
    $backendJob = Start-Process -FilePath "cmd.exe" -ArgumentList "/k gradlew.bat bootRun" -WorkingDirectory "$PSScriptRoot\backend" -PassThru
}

# --- Frontend --------------------------------------------------------------
$frontendDir = Join-Path $PSScriptRoot "frontend"
$installedMarker = Join-Path $frontendDir "node_modules\.package-lock.json"
$lockFile = Join-Path $frontendDir "package-lock.json"
# Install on first run, and again whenever package-lock.json changed (e.g. new fonts were added).
$needsInstall = (-not (Test-Path $installedMarker)) -or
    ((Get-Item $lockFile).LastWriteTime -gt (Get-Item $installedMarker).LastWriteTime)
if ($needsInstall) {
    Write-Host "Installing frontend dependencies..." -ForegroundColor Cyan
    Push-Location $frontendDir
    try {
        npm install
        if ($LASTEXITCODE -ne 0) { throw "npm install failed (exit code $LASTEXITCODE)" }
    } finally {
        Pop-Location
    }
}

$frontendJob = $null
if (Test-PortInUse 5173) {
    Write-Host "Port 5173 is already in use - the frontend dev server is probably still running." -ForegroundColor Yellow
} else {
    Write-Host "Starting DailyCiney React + Tailwind Frontend on http://localhost:5173 ..." -ForegroundColor Cyan
    $frontendJob = Start-Process -FilePath "cmd.exe" -ArgumentList "/k npm run dev" -WorkingDirectory $frontendDir -PassThru
}

$started = @()
if ($backendJob) { $started += "Backend PID: $($backendJob.Id)" }
if ($frontendJob) { $started += "Frontend PID: $($frontendJob.Id)" }
if ($started.Count -gt 0) { Write-Host ("Started (" + ($started -join ", ") + ").") }
Write-Host "Open http://localhost:5173 in your browser. The first live sync takes about a minute." -ForegroundColor Green
