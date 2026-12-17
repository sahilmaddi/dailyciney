@echo off
rem Stops DailyCiney from starting with Windows. DailyCiney itself keeps running if it is running.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0autostart.ps1" -Off
pause
