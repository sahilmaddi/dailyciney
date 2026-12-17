@echo off
rem Double-click to copy DailyCiney's database from this PC into Neon (for the cloud version on Render).
rem It asks for Neon's connection string, stops DailyCiney while it copies, then starts it again.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0move-to-neon.ps1"
pause
