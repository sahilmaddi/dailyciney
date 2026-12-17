# Adds or removes a shortcut in your Windows Startup folder that starts DailyCiney (without opening the browser)
# when you sign in. Used by autostart-on.cmd and autostart-off.cmd.
param([switch]$Off)
$ErrorActionPreference = "Stop"
$link = Join-Path ([Environment]::GetFolderPath("Startup")) "DailyCiney.lnk"

if ($Off) {
    if (Test-Path -LiteralPath $link) { Remove-Item -LiteralPath $link }
    Write-Host "DailyCiney won't start with Windows any more."
    exit 0
}

$shortcut = (New-Object -ComObject WScript.Shell).CreateShortcut($link)
$shortcut.TargetPath = Join-Path $env:SystemRoot "System32\WindowsPowerShell\v1.0\powershell.exe"
$shortcut.Arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Minimized -File `"$(Join-Path $PSScriptRoot 'start.ps1')`" -NoBrowser"
$shortcut.WorkingDirectory = $PSScriptRoot
$shortcut.WindowStyle = 7   # minimised
$shortcut.Description = "Start DailyCiney"
$shortcut.Save()
Write-Host "DailyCiney will now start when you sign in to Windows. Run autostart-off.cmd to undo this."
