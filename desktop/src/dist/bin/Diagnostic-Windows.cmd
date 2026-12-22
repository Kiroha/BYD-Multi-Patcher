@echo off
setlocal
cd /d "%~dp0.."
"runtime\bin\java.exe" -Xmx2g -Dfile.encoding=UTF-8 -cp "lib\*" com.bydspotifymanager.app.DesktopMain
if errorlevel 1 pause
