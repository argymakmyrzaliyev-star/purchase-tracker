@echo off
setlocal
cd /d "%~dp0"
echo Stop the dev app first. This builds a local prod image with a synthetic budget provider.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\start-demo.ps1" -Container -WithBudgetStub
if errorlevel 1 pause
