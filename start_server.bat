@echo off
setlocal
cd /d "%~dp0"
title VANIE AI Backend Server
color 0A
echo.
echo ========================================
echo    VANIE AI Backend Server Startup
echo ========================================
echo.
echo [1/5] Checking Python installation...
set "PYTHON_CMD="
py -3.11 --version >nul 2>&1
if not errorlevel 1 set "PYTHON_CMD=py -3.11"

if not defined PYTHON_CMD (
    py -3 --version >nul 2>&1
    if not errorlevel 1 set "PYTHON_CMD=py -3"
)

if not defined PYTHON_CMD (
    python --version >nul 2>&1
    if not errorlevel 1 set "PYTHON_CMD=python"
)

if not defined PYTHON_CMD (
    python3 --version >nul 2>&1
    if not errorlevel 1 set "PYTHON_CMD=python3"
)

if not defined PYTHON_CMD (
    echo ERROR: No usable Python 3 interpreter was found.
    echo Install Python 3.11 from https://www.python.org/downloads/
    echo During setup, enable "Add python.exe to PATH", then restart this window.
    echo If Python is already installed, make sure the Python Launcher is available.
    pause
    exit /b 1
)
echo Using Python: %PYTHON_CMD%
%PYTHON_CMD% --version

if not exist "VANIE.py" (
    echo ERROR: VANIE.py file not found in %CD%.
    pause
    exit /b 1
)

echo.
echo [2/5] Installing required packages...
if not exist "requirements.txt" (
    echo ERROR: requirements.txt file not found in %CD%.
    pause
    exit /b 1
)

if not exist "venv\Scripts\python.exe" (
    echo Creating a local Python environment...
    %PYTHON_CMD% -m venv venv
    if errorlevel 1 (
        echo ERROR: Failed to create the Python environment.
        pause
        exit /b 1
    )
)

set "VANIE_PYTHON=venv\Scripts\python.exe"
echo Installing project requirements...
"%VANIE_PYTHON%" -m pip install -r requirements.txt
if errorlevel 1 (
    echo ERROR: Failed to install project requirements.
    pause
    exit /b 1
)

echo.
echo [3/5] Checking if port 5000 is available...
netstat -an | findstr ":5000" >nul 2>&1
if not errorlevel 1 (
    echo WARNING: Port 5000 is already in use!
    echo Trying to stop any existing process...
    taskkill /f /im python.exe >nul 2>&1
    timeout /t 2 >nul
)

echo.
echo [4/5] Checking VANIE.py file...
echo VANIE.py found.

echo.
echo [5/5] Starting VANIE AI Backend Server...
echo.
echo Server will start at: http://localhost:5000
echo API Endpoint: http://localhost:5000/chat
echo Health Check: http://localhost:5000/health
echo.
echo Press Ctrl+C to stop the server
echo ========================================
echo.

"%VANIE_PYTHON%" VANIE.py

if errorlevel 1 (
    echo.
    echo ERROR: Server failed to start!
    echo.
    echo Troubleshooting steps:
    echo 1. Confirm the selected Python interpreter works
    echo 2. Check if all required packages are installed
    echo 3. Verify VANIE.py file is not corrupted
    echo 4. Try running: "%VANIE_PYTHON%" VANIE.py
    echo.
)

pause
endlocal
