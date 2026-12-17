# Puts DailyCiney on the internet through a Cloudflare Tunnel (https://dailyciney.dpdns.org).
# No ports are opened on your router: cloudflared connects out to Cloudflare, and Cloudflare sends visitors
# to http://localhost:8080 on this PC.
#   tunnel-setup.cmd  downloads cloudflared (once), asks for the tunnel token, then restarts DailyCiney.
#   tunnel-off.cmd    takes DailyCiney off the internet again.
#   start.cmd / stop.cmd start and stop the tunnel together with DailyCiney once it is set up.
# Everything it keeps is in the tunnel folder, which git ignores.
param([switch]$Setup, [switch]$Start, [switch]$Stop, [switch]$Off, [switch]$Address)
$ErrorActionPreference = "Stop"

$dir = Join-Path $PSScriptRoot "tunnel"
$exe = Join-Path $dir "cloudflared.exe"
$tokenFile = Join-Path $dir "token.txt"
$addressFile = Join-Path $dir "address.txt"
$logFile = Join-Path $dir "cloudflared.log"
$defaultAddress = "https://dailyciney.dpdns.org"

# A fixed release and the SHA-256 Cloudflare published for it, so a changed or damaged download is never run.
$version = "2026.12.0"
$downloadUrl = "https://github.com/cloudflare/cloudflared/releases/download/$version/cloudflared-windows-amd64.exe"
$sha256 = "d0e5ea55d46d0d28e5b55029f5a960b08751594634eb75e43652aeeb0082bcba"

function Test-Configured {
    return (Test-Path -LiteralPath $exe) -and (Test-Path -LiteralPath $tokenFile)
}

function Get-PublicAddress {
    if (Test-Path -LiteralPath $addressFile) {
        $saved = (Get-Content -LiteralPath $addressFile -Raw).Trim().TrimEnd('/')
        if ($saved -match '^https?://[^/\s]+$') { return $saved }
    }
    return $defaultAddress
}

# Only the cloudflared started from this folder, never another copy that may be running on this PC.
function Get-TunnelProcesses {
    $mine = [IO.Path]::GetFullPath($exe)
    return @(Get-Process -Name cloudflared -ErrorAction SilentlyContinue | Where-Object {
        try { $_.Path -and ([IO.Path]::GetFullPath($_.Path) -eq $mine) } catch { $false }
    })
}

# The token Cloudflare shows is base64 for {"a": account, "t": tunnel id, "s": secret}.
function Test-TunnelToken([string]$Token) {
    try {
        $padded = $Token.Replace('-', '+').Replace('_', '/')
        while ($padded.Length % 4) { $padded += '=' }
        $json = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($padded)) | ConvertFrom-Json
        return [bool]($json.a -and $json.t -and $json.s)
    } catch {
        return $false
    }
}

function Stop-Tunnel {
    $running = Get-TunnelProcesses
    foreach ($p in $running) { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue }
    if ($running.Count -gt 0) { Write-Host "DailyCiney is off the internet (the tunnel has stopped)." }
}

function Start-Tunnel {
    if (-not (Test-Configured)) { return }
    $address = Get-PublicAddress
    if ((Get-TunnelProcesses).Count -gt 0) {
        Write-Host "DailyCiney is online at $address." -ForegroundColor Green
        return
    }
    $token = (Get-Content -LiteralPath $tokenFile -Raw).Trim()
    if (-not (Test-TunnelToken $token)) {
        Write-Host "The saved tunnel token isn't valid. Run tunnel-setup.cmd again." -ForegroundColor Yellow
        return
    }
    if ((Test-Path -LiteralPath $logFile) -and (Get-Item -LiteralPath $logFile).Length -gt 5MB) {
        Move-Item -LiteralPath $logFile -Destination "$logFile.old" -Force
    }
    $logStart = if (Test-Path -LiteralPath $logFile) { (Get-Item -LiteralPath $logFile).Length } else { 0 }

    # The token goes to cloudflared through its environment, so it never appears in the list of running programs.
    $env:TUNNEL_TOKEN = $token
    try {
        $proc = Start-Process -FilePath $exe -PassThru -WindowStyle Hidden -WorkingDirectory $dir `
            -ArgumentList @("tunnel", "--no-autoupdate", "--logfile", "`"$logFile`"", "run")
    } finally {
        Remove-Item Env:TUNNEL_TOKEN -ErrorAction SilentlyContinue
    }

    # Wait for the first connection to Cloudflare, so a wrong token or no internet is reported here.
    $deadline = (Get-Date).AddSeconds(30)
    $connected = $false
    while (-not $connected -and -not $proc.HasExited -and (Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 1
        if (Test-Path -LiteralPath $logFile) {
            $stream = [IO.File]::Open($logFile, 'Open', 'Read', 'ReadWrite')
            try {
                [void]$stream.Seek([Math]::Min($logStart, $stream.Length), 'Begin')
                $connected = (New-Object IO.StreamReader($stream)).ReadToEnd() -match 'Registered tunnel connection'
            } finally { $stream.Dispose() }
        }
    }
    if ($connected) {
        Write-Host "DailyCiney is online at $address." -ForegroundColor Green
    } elseif ($proc.HasExited) {
        Write-Host "The tunnel stopped straight away, so DailyCiney isn't online. The end of tunnel\cloudflared.log:" -ForegroundColor Yellow
        if (Test-Path -LiteralPath $logFile) { Get-Content -LiteralPath $logFile -Tail 8 | ForEach-Object { Write-Host "  $_" } }
    } else {
        Write-Host "The tunnel is still connecting to Cloudflare. If $address doesn't open in a minute, look at tunnel\cloudflared.log." -ForegroundColor Yellow
    }
}

function Restart-DailyCiney([switch]$NoBrowser) {
    & (Join-Path $PSScriptRoot "stop.ps1")
    if ($NoBrowser) { & (Join-Path $PSScriptRoot "start.ps1") -NoBrowser } else { & (Join-Path $PSScriptRoot "start.ps1") }
}

if ($Address) {
    if (Test-Configured) { Get-PublicAddress }
    exit 0
}
if ($Start) { Start-Tunnel; exit 0 }
if ($Stop) { Stop-Tunnel; exit 0 }

if ($Off) {
    Stop-Tunnel
    if (Test-Path -LiteralPath $tokenFile) { Remove-Item -LiteralPath $tokenFile -Force }
    Write-Host "DailyCiney won't go online any more. tunnel-setup.cmd puts it back." -ForegroundColor Green
    # Restart a running DailyCiney, so sign-in goes back to http://localhost:8080.
    $client = New-Object System.Net.Sockets.TcpClient
    $running = $false
    try { $running = $client.ConnectAsync("127.0.0.1", 8080).Wait(1500) -and $client.Connected } catch { } finally { $client.Dispose() }
    if ($running) {
        Write-Host "Restarting DailyCiney..."
        Restart-DailyCiney -NoBrowser
    }
    exit 0
}

if ($Setup) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null

    $haveExe = (Test-Path -LiteralPath $exe) -and ((Get-FileHash -LiteralPath $exe -Algorithm SHA256).Hash -eq $sha256)
    if (-not $haveExe) {
        Stop-Tunnel
        Write-Host "Downloading cloudflared $version from Cloudflare's GitHub releases (about 53 MB)..." -ForegroundColor Cyan
        $partial = "$exe.download"
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $ProgressPreference = "SilentlyContinue"   # Windows PowerShell downloads far more slowly while drawing progress
        Invoke-WebRequest -Uri $downloadUrl -OutFile $partial -UseBasicParsing
        if ((Get-FileHash -LiteralPath $partial -Algorithm SHA256).Hash -ne $sha256) {
            Remove-Item -LiteralPath $partial -Force
            throw "The download doesn't match the checksum Cloudflare published for cloudflared $version, so it wasn't used."
        }
        Move-Item -LiteralPath $partial -Destination $exe -Force
        Write-Host "cloudflared $version is ready (checksum matches Cloudflare's)." -ForegroundColor Green
    }

    # A valid saved token is used as it is (tunnel-off.cmd removes it, so the next setup asks again).
    $saved = if (Test-Path -LiteralPath $tokenFile) { (Get-Content -LiteralPath $tokenFile -Raw).Trim() } else { "" }
    if ($saved -and (Test-TunnelToken $saved)) {
        Write-Host "Using the tunnel token saved in tunnel\token.txt."
    } else {
        Write-Host ""
        Write-Host "In Cloudflare, open Networking > Tunnels > dailyciney and copy the tunnel token"
        Write-Host "(or the whole 'cloudflared.exe service install ...' line). Paste it here and press Enter."
    }
    while (-not ($saved -and (Test-TunnelToken $saved))) {
        $pasted = Read-Host "Tunnel token"
        $found = [regex]::Match($pasted, 'eyJ[A-Za-z0-9+/_\-]+={0,2}')
        if ($found.Success -and (Test-TunnelToken $found.Value)) {
            Set-Content -LiteralPath $tokenFile -Value $found.Value -NoNewline -Encoding Ascii
            Write-Host "Saved the token in tunnel\token.txt. Anyone with it can run this tunnel, so don't share that file." -ForegroundColor Green
            $saved = $found.Value
            continue
        }
        Write-Host "That isn't a tunnel token. It's the long text starting with eyJ that Cloudflare shows for the tunnel." -ForegroundColor Yellow
    }
    if (-not (Test-Path -LiteralPath $addressFile)) {
        Set-Content -LiteralPath $addressFile -Value $defaultAddress -Encoding Ascii
    }

    Write-Host ""
    Write-Host "Restarting DailyCiney with its public address $(Get-PublicAddress)..." -ForegroundColor Cyan
    Restart-DailyCiney
    exit 0
}

Write-Host "Use tunnel-setup.cmd to put DailyCiney online, or tunnel-off.cmd to take it off the internet."
