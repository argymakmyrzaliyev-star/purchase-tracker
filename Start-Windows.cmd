@echo off
setlocal
cd /d "%~dp0"
echo Checking the project with Maven, then starting the private development demo.
echo Requires JDK 21, Maven 3.9+ and Docker Desktop running Linux containers.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\start-demo.ps1" -Verify -WithBudgetStub
if errorlevel 1 pause
