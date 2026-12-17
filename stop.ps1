# Stops DailyCiney (and its tunnel, when it's online). The backend is asked to shut down cleanly first (so the database is closed properly);
# only if it doesn't answer is its process ended. Also stops the development website server (port 5173).
$ErrorActionPreference = "SilentlyContinue"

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

function Get-Listener([int]$Port, [string]$ProcessName) {
    Get-ListenerPids $Port | Where-Object { (Get-Process -Id $_ -ErrorAction SilentlyContinue).ProcessName -like $ProcessName }
}

# Says what is on a port that isn't DailyCiney, instead of quietly doing nothing.
function Show-Others([int]$Port, [string]$ProcessName) {
    $pids = @(Get-ListenerPids $Port)
    if ($pids.Count -eq 0) {
        Write-Host "No program on this PC is listening on port $Port."
        $lines = @(netstat -ano | Select-String -SimpleMatch ":$Port ")
        if ($lines.Count -gt 0) { Write-Host "netstat shows:"; $lines | ForEach-Object { Write-Host "  $($_.Line.Trim())" } }
        return
    }
    foreach ($id in $pids) {
        $proc = Get-Process -Id $id -ErrorAction SilentlyContinue
        $name = if ($proc) { $proc.ProcessName } else { "a program Windows won't name" }
        if (-not $proc -or -not ($proc.ProcessName -like $ProcessName)) {
            Write-Host "Port $Port is used by $name (process $id), which isn't DailyCiney, so it was left alone."
        }
    }
}

# Take DailyCiney off the internet first (only if tunnel-setup.cmd set it up), so visitors get Cloudflare's
# "can't reach" page rather than a half-stopped site.
& (Join-Path $PSScriptRoot "tunnel.ps1") -Stop

# Checked by connecting to the port as well as by asking Windows, because Windows' own lists can miss it.
$tokenFile = Join-Path $PSScriptRoot "backend\data\shutdown.token"
$running = (Test-PortOpen 8080) -or (@(Get-Listener 8080 "java*").Count -gt 0)
if ($running) {
    if (Test-Path $tokenFile) {
        $token = (Get-Content $tokenFile -Raw).Trim()
        try {
            Invoke-WebRequest -Uri "http://127.0.0.1:8080/api/admin/shutdown" -Method Post -UseBasicParsing `
                -Headers @{ "X-Shutdown-Token" = $token } -TimeoutSec 10 -ErrorAction Stop | Out-Null
            Write-Host "Stopping DailyCiney..."
        } catch {
            Write-Host "DailyCiney didn't answer the stop request."
        }
    }
    $deadline = (Get-Date).AddSeconds(25)
    while ((Test-PortOpen 8080) -and ((Get-Date) -lt $deadline)) { Start-Sleep -Milliseconds 500 }
    if (Test-PortOpen 8080) {
        $left = @(Get-Listener 8080 "java*")
        if ($left.Count -gt 0) {
            $left | ForEach-Object { Stop-Process -Id $_ -Force }
            $deadline = (Get-Date).AddSeconds(10)
            while ((Test-PortOpen 8080) -and ((Get-Date) -lt $deadline)) { Start-Sleep -Milliseconds 500 }
            Write-Host "Ended the DailyCiney backend process."
        }
    }
    if (Test-PortOpen 8080) {
        Write-Host "Port 8080 is still in use, so DailyCiney couldn't be stopped." -ForegroundColor Yellow
        Show-Others 8080 "java*"
        Write-Host "Close the window named DailyCiney on the taskbar, then run start.cmd." -ForegroundColor Yellow
        Start-Sleep -Seconds 20
    } else {
        Write-Host "DailyCiney has stopped." -ForegroundColor Green
    }
} else {
    Write-Host "DailyCiney isn't running."
}

$devSite = Get-Listener 5173 "node*"
if ($devSite) {
    $devSite | ForEach-Object { Stop-Process -Id $_ -Force }
    Write-Host "Stopped the development website server."
}
