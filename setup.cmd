@echo off
rem Sets up iQuantum2 on Windows (prerequisites, the bundled QPUTwin, the build and a check).
rem Double-click it, or run "setup.cmd -Yes" to install missing prerequisites without asking.
rem Runs setup.ps1 with Windows PowerShell; options: -Yes -WithTests -NoQPUTwin -NoCheck
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0setup.ps1" %*
set "RC=%ERRORLEVEL%"
if "%RC%"=="0" goto :eof
echo.
echo Setup did not finish. The log is in "%~dp0output\setup.log".
if "%~1"=="" pause
exit /b %RC%
