@echo off
rem Double-click to start the DailyCiney backend and frontend (same as running start-dev.ps1).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-dev.ps1"
echo.
echo You can close this window. The backend and frontend keep running in their own windows.
pause
