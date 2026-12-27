@echo off
setlocal
pushd "%~dp0.."
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%CD%\build.ps1" -IndexOnly
if errorlevel 1 (
    echo Index refresh failed. Opening previous copy.
    pause
)
set "browser=%ProgramFiles%\Google\Chrome\Application\chrome.exe"
if exist "%browser%" (
    start "" "%browser%" --app="file:///%~dp0Lockdown.html"
) else (
    start "" "%~dp0Lockdown.html"
)
popd
