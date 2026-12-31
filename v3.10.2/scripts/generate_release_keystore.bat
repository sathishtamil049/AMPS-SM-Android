@echo off
setlocal EnableDelayedExpansion
title AMPS-SM Permanent Android Release Keystore Generator

echo ====================================================================
echo   AMPS-SM Permanent Android Release Keystore Generator (One-Time)
echo ====================================================================
echo.
echo This creates ONE permanent signing keystore OUTSIDE your Git folder:
echo   %USERPROFILE%\AMPS_SM_Keys\amps_sm_release.jks
echo.
echo Keep a safe offline backup (Google Drive private / USB).
echo NEVER commit the .jks file or passwords to GitHub!
echo.

set "KEY_DIR=%USERPROFILE%\AMPS_SM_Keys"
set "JKS_FILE=%KEY_DIR%\amps_sm_release.jks"
set "B64_FILE=%KEY_DIR%\AMPS_KEYSTORE_BASE64.txt"
set "INFO_FILE=%KEY_DIR%\CERT_FINGERPRINT.txt"
set "KEY_ALIAS=amps_sm_release"

if not exist "%KEY_DIR%" mkdir "%KEY_DIR%"

if exist "%JKS_FILE%" (
    echo [!] Existing keystore found at:
    echo     %JKS_FILE%
    echo     Do NOT overwrite it if you already released signed APKs!
    echo     Re-exporting Base64 and printing fingerprint from existing keystore...
    goto :EXPORT_B64
)

:: Locate keytool.exe
set "KEYTOOL_CMD="
where keytool >nul 2>&1 && set "KEYTOOL_CMD=keytool"
if "%KEYTOOL_CMD%"=="" if exist "%JAVA_HOME%\bin\keytool.exe" set "KEYTOOL_CMD=%JAVA_HOME%\bin\keytool.exe"
if "%KEYTOOL_CMD%"=="" if exist "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" set "KEYTOOL_CMD=C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
if "%KEYTOOL_CMD%"=="" (
    for /d %%D in ("C:\Program Files\Eclipse Adoptium\jdk-*" "C:\Program Files\Java\jdk-*") do (
        if exist "%%D\bin\keytool.exe" set "KEYTOOL_CMD=%%D\bin\keytool.exe"
    )
)
if "%KEYTOOL_CMD%"=="" (
    echo [ERROR] keytool.exe not found!
    echo Install JDK 17 (Temurin) or Android Studio, then re-run this script.
    pause
    exit /b 1
)

set /p "STORE_PASS=Enter a strong Keystore Password (remember this!): "
if "%STORE_PASS%"=="" (
    echo [ERROR] Password cannot be empty.
    pause
    exit /b 1
)

echo.
echo Generating 25-year RSA-2048 release keystore...
"%KEYTOOL_CMD%" -genkeypair -v ^
  -keystore "%JKS_FILE%" ^
  -storetype PKCS12 ^
  -alias "%KEY_ALIAS%" ^
  -keyalg RSA -keysize 2048 -validity 9125 ^
  -storepass "%STORE_PASS%" -keypass "%STORE_PASS%" ^
  -dname "CN=SMITPARK AMPS-SM, OU=MPCS Mobile, O=VRPD-19 Koovadu MPCS, L=Tamil Nadu, ST=TN, C=IN"

if errorlevel 1 (
    echo [ERROR] keytool failed to create keystore.
    pause
    exit /b 1
)

echo.
echo Exporting certificate fingerprint to %INFO_FILE% ...
"%KEYTOOL_CMD%" -list -v -keystore "%JKS_FILE%" -storepass "%STORE_PASS%" -alias "%KEY_ALIAS%" > "%INFO_FILE%"
findstr /i "SHA256" "%INFO_FILE%"

:EXPORT_B64
echo.
echo Exporting single-line Base64 for GitHub Secret (AMPS_KEYSTORE_BASE64)...
powershell -NoProfile -Command "[Convert]::ToBase64String([IO.File]::ReadAllBytes('%JKS_FILE%')) | Set-Content -NoNewline -Path '%B64_FILE%'"

if errorlevel 1 (
    echo [ERROR] PowerShell Base64 export failed.
    pause
    exit /b 1
)

echo.
echo ====================================================================
echo   SUCCESS! Next: Add these 4 Repository Secrets on GitHub:
echo   GitHub Repo -^> Settings -^> Secrets and variables -^> Actions
echo ====================================================================
echo   1. AMPS_KEYSTORE_BASE64  = paste ALL text from: %B64_FILE%
echo   2. AMPS_STORE_PASSWORD   = your keystore password
echo   3. AMPS_KEY_ALIAS        = %KEY_ALIAS%
echo   4. AMPS_KEY_PASSWORD     = your keystore password
echo ====================================================================
echo.
notepad "%B64_FILE%"
pause
