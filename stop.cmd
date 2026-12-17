@echo off
rem Double-click to stop DailyCiney (whether it was started with start.cmd or start-dev.cmd).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0stop.ps1"
timeout /t 5 >nul
