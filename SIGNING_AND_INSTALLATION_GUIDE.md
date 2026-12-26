# AMPS-SM Permanent Release Signing & Auto-Update Guide

## Why Signing Key Mismatch Happened
GitHub Actions previously ran `gradle assembleDebug` on fresh temporary Linux runners. Every run created a brand-new random debug certificate, so Android blocked in-place upgrades (`Signing key mismatch`).

## Permanent Solution (One Keystore Forever)
Once you add your permanent release keystore to GitHub Secrets, **every** future build (`v3.7.14`, `v3.7.15`, `v3.8.0`...) is signed with the exact same certificate and upgrades in-place via the in-app auto-updater without ever uninstalling or losing Room offline data.

### Step 1 — Generate Your Permanent Keystore (One-Time on Windows)
1. Double-click `scripts\generate_release_keystore.bat` (saves outside Git in `%USERPROFILE%\AMPS_SM_Keys\amps_sm_release.jks`).
2. Enter a strong password and save a private backup of `amps_sm_release.jks` + the password.
3. The script opens `AMPS_KEYSTORE_BASE64.txt` in Notepad.

### Step 2 — Add 4 GitHub Repository Secrets (One-Time)
Open **GitHub → `AMPS-SM-Android` → Settings → Secrets and variables → Actions → New repository secret**:
1. `AMPS_KEYSTORE_BASE64` — full single-line text from `AMPS_KEYSTORE_BASE64.txt`
2. `AMPS_STORE_PASSWORD` — your keystore password
3. `AMPS_KEY_ALIAS` — `amps_sm_release`
4. `AMPS_KEY_PASSWORD` — your keystore password

### Step 3 — Push `v3.7.14` & Verify Signed Release Build
1. Push the updated code to `main`.
2. Open **Actions → Build AMPS-SM Android APK**.
3. Confirm the job summary shows **AMPS-SM Signed Release APK Ready**, your permanent **Certificate SHA-256**, and downloads **`AMPS-SM-Release-APK`** (`AMPS_SM_v3.7.14_release.apk`).

### Step 4 — One-Time Switch from Old Debug Build to Signed Release Build
Because your phone currently has an old Debug-signed build installed, you must do **one** clean switchover:
1. Open the current app → **More → Sync** → verify **`0` pending offline entries** (export backup JSON if needed).
2. Uninstall the old Debug app from the phone.
3. Install `AMPS_SM_v3.7.14_release.apk`.
4. Open **More → Diag → System** and confirm it displays **`RELEASE (signed) · Cert ...`**.

### Step 5 — Seamless Future In-App Auto-Updates (`v3.7.15+`)
For every future version:
1. Push to GitHub → download `AMPS_SM_v3.7.XX_release.apk` from **AMPS-SM-Release-APK**.
2. Upload it in **Web ERP → Settings → 7. App Updates** (auto-fills URL, SHA-256, and file size), bump **Version Code** & **Version Name**, and click **Save Update Manifest**.
3. Phones running `v3.7.14+` will automatically detect, download, verify matching certificate + SHA-256, and update in-place with zero data loss.
