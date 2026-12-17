@echo off
rem Double-click to start DailyCiney: builds the website if needed, starts it in one (minimised) window
rem and opens http://localhost:8080. Run stop.cmd to stop it.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
if errorlevel 1 pause
