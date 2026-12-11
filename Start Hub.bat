@echo off
title Universal Hub
cd /d "%~dp0"

where py >nul 2>nul
if %errorlevel%==0 (
    py -3 hub.py
    goto end
)
where python >nul 2>nul
if %errorlevel%==0 (
    python hub.py
    goto end
)

echo.
echo   Python isn't installed yet.
echo   Install it from https://www.python.org/downloads/
echo   (tick "Add python.exe to PATH" during setup), then run this again.
echo.

:end
pause
