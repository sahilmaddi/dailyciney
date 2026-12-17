@echo off
rem Makes DailyCiney start (without opening the browser) when you sign in to Windows. autostart-off.cmd undoes it.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0autostart.ps1"
pause
