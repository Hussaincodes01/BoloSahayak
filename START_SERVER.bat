@echo off
REM Double-click to run the BoloSahayak server on this PC and reach it from your phone.
title BoloSahayak server
cd /d "%~dp0backend"
where py >nul 2>nul
if %errorlevel%==0 (py -3 run_server.py %*) else (python run_server.py %*)
echo.
pause
