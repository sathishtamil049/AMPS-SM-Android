@echo off
setlocal
title AMPS-SM Permanent Android Release Keystore Generator

echo ====================================================================
echo   AMPS-SM Permanent Android Release Keystore Generator (One-Time)
echo ====================================================================
echo.
echo This creates ONE permanent signing keystore OUTSIDE your Git folder:
echo   %USERPROFILE%\AMPS_SM_Keys\amps_sm_release.jks
echo.
echo Keep a private backup of the .jks file and password.
echo NEVER commit the .jks file or passwords to GitHub.
echo.

set "KEY_DIR=%USERPROFILE%\AMPS_SM_Keys"
set "JKS_FILE=%KEY_DIR%\amps_sm_release.jks"
set "B64_FILE=%KEY_DIR%\AMPS_KEYSTORE_BASE64.txt"
set "INFO_FILE=%KEY_DIR%\CERT_FINGERPRINT.txt"
set "KEY_ALIAS=amps_sm_release"

if not exist "%KEY_DIR%" mkdir "%KEY_DIR%"

if exist "%JKS_FILE%" goto :EXISTING_FOUND

set /p "STORE_PASS=Enter a strong Keystore Password [min 6 chars, remember it]: "
if "%STORE_PASS%"=="" goto :ERR_EMPTY_PASS

:: --- 1. Try JDK / Android Studio keytool.exe ---
set "KEYTOOL_CMD="
for /f "delims=" %%I in ('where keytool 2^>nul') do if not defined KEYTOOL_CMD set "KEYTOOL_CMD=%%I"
if not defined KEYTOOL_CMD if defined JAVA_HOME if exist "%JAVA_HOME%\bin\keytool.exe" set "KEYTOOL_CMD=%JAVA_HOME%\bin\keytool.exe"
if not defined KEYTOOL_CMD if exist "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" set "KEYTOOL_CMD=C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
if not defined KEYTOOL_CMD (
    for /d %%D in ("C:\Program Files\Eclipse Adoptium\jdk-*" "C:\Program Files\Java\jdk-*" "C:\Program Files\Microsoft\jdk-*") do (
        if exist "%%~D\bin\keytool.exe" set "KEYTOOL_CMD=%%~D\bin\keytool.exe"
    )
)
if defined KEYTOOL_CMD goto :USE_KEYTOOL

:: --- 2. Fallback: Use OpenSSL bundled with Git for Windows ---
set "OPENSSL_CMD="
for /f "delims=" %%I in ('where openssl 2^>nul') do if not defined OPENSSL_CMD set "OPENSSL_CMD=%%I"
if not defined OPENSSL_CMD if exist "C:\Program Files\Git\usr\bin\openssl.exe" set "OPENSSL_CMD=C:\Program Files\Git\usr\bin\openssl.exe"
if not defined OPENSSL_CMD if exist "C:\Program Files\Git\mingw64\bin\openssl.exe" set "OPENSSL_CMD=C:\Program Files\Git\mingw64\bin\openssl.exe"
if not defined OPENSSL_CMD if exist "C:\Program Files (x86)\Git\usr\bin\openssl.exe" set "OPENSSL_CMD=C:\Program Files (x86)\Git\usr\bin\openssl.exe"
if defined OPENSSL_CMD goto :USE_OPENSSL

:: --- 3. Fallback: Built-in Windows PowerShell PKI ---
goto :USE_POWERSHELL

:EXISTING_FOUND
echo [!] Existing keystore found at:
echo     %JKS_FILE%
echo     Keeping existing keystore intact and re-exporting Base64...
goto :EXPORT_B64

:USE_KEYTOOL
echo.
echo [1/2] Using keytool: %KEYTOOL_CMD%
echo Generating 25-year RSA-2048 release keystore...
"%KEYTOOL_CMD%" -genkeypair -v ^
  -keystore "%JKS_FILE%" ^
  -storetype PKCS12 ^
  -alias "%KEY_ALIAS%" ^
  -keyalg RSA -keysize 2048 -validity 9125 ^
  -storepass "%STORE_PASS%" -keypass "%STORE_PASS%" ^
  -dname "CN=SMITPARK AMPS-SM, OU=MPCS Mobile, O=VRPD-19 Koovadu MPCS, L=Tamil Nadu, ST=TN, C=IN"
if errorlevel 1 goto :ERR_GEN
"%KEYTOOL_CMD%" -list -v -keystore "%JKS_FILE%" -storepass "%STORE_PASS%" -alias "%KEY_ALIAS%" > "%INFO_FILE%" 2>&1
findstr /i "SHA256" "%INFO_FILE%"
goto :EXPORT_B64

:USE_OPENSSL
echo.
echo [1/2] JDK keytool not found; using Git OpenSSL: %OPENSSL_CMD%
echo Generating 25-year RSA-2048 PKCS12 release keystore...
set "TMP_KEY=%KEY_DIR%\_tmp_key.pem"
set "TMP_CRT=%KEY_DIR%\_tmp_crt.pem"
"%OPENSSL_CMD%" req -x509 -newkey rsa:2048 -nodes ^
  -keyout "%TMP_KEY%" -out "%TMP_CRT%" ^
  -days 9125 -sha256 ^
  -subj "/CN=SMITPARK AMPS-SM/OU=MPCS Mobile/O=VRPD-19 Koovadu MPCS/L=Tamil Nadu/ST=TN/C=IN"
if errorlevel 1 goto :ERR_GEN_CLEAN
"%OPENSSL_CMD%" pkcs12 -export ^
  -in "%TMP_CRT%" -inkey "%TMP_KEY%" ^
  -out "%JKS_FILE%" ^
  -name "%KEY_ALIAS%" ^
  -passout "pass:%STORE_PASS%"
if errorlevel 1 goto :ERR_GEN_CLEAN
"%OPENSSL_CMD%" x509 -in "%TMP_CRT%" -noout -subject -dates -fingerprint -sha256 > "%INFO_FILE%" 2>&1
type "%INFO_FILE%"
del /f /q "%TMP_KEY%" "%TMP_CRT%" >nul 2>&1
goto :EXPORT_B64

:USE_POWERSHELL
echo.
echo [1/2] Using Windows PowerShell certificate generator...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$sec = ConvertTo-SecureString -String $env:STORE_PASS -Force -AsPlainText; " ^
  "$c = New-SelfSignedCertificate -Subject 'CN=SMITPARK AMPS-SM, OU=MPCS Mobile, O=VRPD-19 Koovadu MPCS, L=Tamil Nadu, ST=TN, C=IN' -KeyAlgorithm RSA -KeyLength 2048 -HashAlgorithm SHA256 -KeyExportPolicy Exportable -NotAfter (Get-Date).AddYears(25) -FriendlyName $env:KEY_ALIAS -CertStoreLocation 'Cert:\CurrentUser\My'; " ^
  "Export-PfxCertificate -Cert $c -FilePath $env:JKS_FILE -Password $sec | Out-Null; " ^
  "Remove-Item -Path ('Cert:\CurrentUser\My\' + $c.Thumbprint) -Force; " ^
  "('Thumbprint: ' + $c.Thumbprint) | Set-Content -Path $env:INFO_FILE"
if errorlevel 1 goto :ERR_GEN
type "%INFO_FILE%"
goto :EXPORT_B64

:EXPORT_B64
if not exist "%JKS_FILE%" goto :ERR_GEN
echo.
echo [2/2] Exporting single-line Base64 for GitHub Secret AMPS_KEYSTORE_BASE64...
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "[Convert]::ToBase64String([IO.File]::ReadAllBytes($env:JKS_FILE)) | Set-Content -NoNewline -Path $env:B64_FILE"
if errorlevel 1 goto :ERR_B64

echo.
echo ====================================================================
echo   SUCCESS! Files saved in: %KEY_DIR%
echo ====================================================================
echo   Keystore : %JKS_FILE%
echo   Base64   : %B64_FILE%
echo.
echo   Add these 4 Repository Secrets on GitHub:
echo   GitHub Repo -^> Settings -^> Secrets and variables -^> Actions
echo --------------------------------------------------------------------
echo   1. AMPS_KEYSTORE_BASE64 = paste ALL text from Notepad window
echo   2. AMPS_STORE_PASSWORD  = your keystore password
echo   3. AMPS_KEY_ALIAS       = %KEY_ALIAS%
echo   4. AMPS_KEY_PASSWORD    = your keystore password
echo ====================================================================
echo.
start "" notepad "%B64_FILE%"
pause
exit /b 0

:ERR_EMPTY_PASS
echo.
echo [ERROR] Password cannot be empty.
pause
exit /b 1

:ERR_GEN_CLEAN
del /f /q "%TMP_KEY%" "%TMP_CRT%" >nul 2>&1
:ERR_GEN
echo.
echo [ERROR] Failed to generate keystore. Check password length [min 6 chars] and retry.
pause
exit /b 1

:ERR_B64
echo.
echo [ERROR] PowerShell Base64 export failed.
pause
exit /b 1
