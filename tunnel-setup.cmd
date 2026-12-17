@echo off
rem Double-click to put DailyCiney on the internet at https://dailyciney.dpdns.org through a Cloudflare Tunnel.
rem Downloads cloudflared once (about 53 MB), asks for the tunnel token from Cloudflare (unless one is saved), then restarts DailyCiney.
rem tunnel-off.cmd takes it off the internet again.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tunnel.ps1" -Setup
if errorlevel 1 (pause) else (timeout /t 30)
