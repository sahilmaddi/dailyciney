@echo off
rem Double-click to take DailyCiney off the internet. It keeps running on http://localhost:8080.
rem tunnel-setup.cmd puts it back online.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tunnel.ps1" -Off
pause
