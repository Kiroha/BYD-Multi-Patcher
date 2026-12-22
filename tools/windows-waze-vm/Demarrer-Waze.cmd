@echo off
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0Start-WazeVm.ps1"
if errorlevel 1 (
  echo.
  echo Le lancement a echoue. Lire le message ci-dessus.
  pause
  exit /b 1
)
