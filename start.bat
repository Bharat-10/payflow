@echo off
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\start-services.ps1"
echo Opening the dashboard in 40 seconds...
timeout /t 40 /nobreak >nul
start http://localhost:5173
