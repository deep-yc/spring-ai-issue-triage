@echo off
REM One-click launcher for the triage service (Windows).
REM
REM   start.bat                    start the service on :8080
REM   start.bat -Eval              run the offline evaluation
REM   start.bat -Eval -Limit 5     evaluate only the first 5 items
REM   start.bat -Rebuild           force a Maven rebuild
REM
REM ASCII only on purpose: cmd.exe decodes .bat as the OEM code page.
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
if errorlevel 1 pause
endlocal
