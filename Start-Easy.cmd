@echo off
setlocal
cd /d "%~dp0"
powershell.exe -STA -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\launch-easy.ps1"
if errorlevel 1 pause
