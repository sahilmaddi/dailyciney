# Copies everything in this PC's DailyCiney database (backend\data) into a Neon Postgres database, so DailyCiney can
# run in the cloud (Render) with the same films, members, reviews, lists and data-source settings.
# Run it with move-to-neon.cmd. It stops DailyCiney while it copies and starts it again afterwards.
# The copy replaces whatever the Neon database held. The PC's own database is only read, never changed.
$ErrorActionPreference = "Stop"
$backend = Join-Path $PSScriptRoot "backend"

if (-not $env:JAVA_HOME -and (Test-Path "C:\Program Files\Android\Android Studio\jbr\bin\java.exe")) {
    $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
}
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin\java.exe" } else { "java" }

if (-not (Test-Path (Join-Path $backend "data\dailyciney.mv.db"))) {
    throw "There's no DailyCiney database in backend\data, so there's nothing to copy."
}

Write-Host "In Neon, open your dailyciney project > Connect, and copy the connection string"
Write-Host "(it starts with postgresql://). Paste it here and press Enter."
$url = ""
while ($true) {
    $url = (Read-Host "Neon connection string").Trim().Trim("'").Trim('"')
    if ($url -match '^postgres(ql)?://[^@\s]+@[^/\s]+/\S+$') { break }
    Write-Host "That isn't a Postgres connection string. It looks like postgresql://user:password@host/neondb?sslmode=require" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "Your DailyCiney username, so you can change data sources on the website (press Enter to skip):"
$admin = ""
while ($true) {
    $admin = (Read-Host "Username").Trim().TrimStart('@')
    if (-not $admin -or $admin -match '^[A-Za-z0-9_.-]{1,40}$') { break }
    Write-Host "Usernames only have letters, numbers, dots, dashes and underscores." -ForegroundColor Yellow
}

Write-Host ""
Write-Host "Building DailyCiney..." -ForegroundColor Cyan
Push-Location $backend
try {
    & .\gradlew.bat --no-daemon -q bootJar -x test
    if ($LASTEXITCODE -ne 0) { throw "The build failed (exit code $LASTEXITCODE)." }
} finally { Pop-Location }
$jar = Join-Path $backend "build\libs\dailyciney-backend.jar"

# The database file can only be open in one program at a time.
Write-Host "Stopping DailyCiney while the database is copied..." -ForegroundColor Cyan
& (Join-Path $PSScriptRoot "stop.ps1")

Write-Host ""
Write-Host "Copying to Neon..." -ForegroundColor Cyan
$env:DATABASE_URL = $url
$copyArgs = @("-Xmx512m", "-jar", $jar, "--spring.main.web-application-type=none",
    "--dailyciney.copy.from-h2=./data/dailyciney", "--logging.level.root=WARN",
    "--logging.level.org.hibernate.engine.jdbc.spi.SqlExceptionHelper=ERROR")
if ($admin) { $copyArgs += "--dailyciney.copy.make-admin=$admin" }
Push-Location $backend
try {
    & $java @copyArgs
    $code = $LASTEXITCODE
} finally {
    Pop-Location
    Remove-Item Env:DATABASE_URL -ErrorAction SilentlyContinue
}

Write-Host ""
if ($code -eq 0) {
    Write-Host "Done: Neon now has DailyCiney's data." -ForegroundColor Green
} else {
    Write-Host "The copy didn't finish (see above). Nothing on this PC was changed." -ForegroundColor Yellow
}

Write-Host "Starting DailyCiney on this PC again..." -ForegroundColor Cyan
& (Join-Path $PSScriptRoot "start.ps1") -NoBrowser
if ($code -ne 0) { exit 1 }
