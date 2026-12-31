# AMPS-SM Android v3.5.5 (UX Polish, Auto-Hide Top Toast, OK Popups, FAT Auto-Advance, Full-Width 2"/4", USB-OTG Printers)

## What's New in v3.5.5 (Pairs Directly With ERP v2.3.1 — No Backend Changes Required)
- **Advances & Cattle Feed Form Reset:** Clears Member Code, Producer, balance, Bags/Amount, and Remarks automatically after every successful Save or Update; respects global Print/SMS defaults.
- **OK Confirmation Popups (`AmpsResultPopup`):** Save, Update, Delete, and SMS/WA actions show a crisp modal dialog with `OK` instead of stuck inline green/red text.
- **Top-Bar Auto-Hiding Notification Toast (`AmpsTopToastHost`):** Floating banner below the Navy header auto-hides after `3.2s` (with manual `×` dismiss), and switching tabs clears stale banners so Cattle Feed messages never leak into Milk Purchase.
- **Procurement FAT Shorthand Auto-Jump & Read-Only CLR/Water:** Typing `45` in `FAT %` immediately converts to `4.5` and focuses `SNF %`; `CLR / LR` and `Water %` are now non-editable display fields populated only by the Milk Analyser.
- **Keypad Auto-Hide:** Login, OTP, Demo Register, Demo OTP, PIN Unlock, and Save/Search buttons auto-dismiss the soft keyboard cleanly.
- **Real-Time Member Auto-Search:** Typing in Members filters instantly across code, name, father name, mobile, Aadhaar, PAN, RFID, and bank account without tapping `Go`.
- **Full-Width 2" & 4" Thermal Reports:** Tabular reports use exact `32`/`48`-column alignment and auto-scaled `MONOSPACE` rendering across ~97% of paper width (`384` / `576` / `832` dots).
- **Loading UI Everywhere:** `AmpsLoadingCard`, `AmpsRefreshBar`, and `AmpsBlockingLoader` across Login, Demo Register, Milk, Members, Advances, Feed, Dashboard, Reports, Rate Chart, SMS Logs, Sync, and A4 PDF generation.
- **USB-OTG Thermal Printer Support (`UsbThermalPrinterManager.kt` + `device_filter.xml`):** Detects native USB Printer Class (`Class 7`) and USB-Serial thermal printers, with `2"`/`4"` mapping, baud & dot-width controls, persistent `VID:PID` mapping, and unified `BT / OTG` Printer picker.

### v3.5.5 Clean Rebuild Fixes (All Features Preserved)
- Clean conflict-free archive (0 Git merge markers in any file, valid XML across all resources).
- Fixed `BluetoothThermalPrinter.kt` by moving `private data class RepDraw` out of `renderReportFullWidthBitmap()` to class scope (Kotlin 1.9 disallows local `data class`).
- Fixed `NativeLedgersScreens.kt` (`NativeCattleFeedScreen`) missing declarations (`keyboard`, `focusMgr`, `hideKeypad()`, `isLoading`, `busyText`, `popupMsg`) and aligned default `Print` / `SMS/WA` checkboxes with ERP settings.
- Fixed corrupted `.onSuccess { isLoading = false root ->` lambda headers in `NativeLedgersScreens.kt` (`Advances` & `Cattle Feed`) and `NativeRateSmsScreens.kt` (`Rate Chart` & `SMS Logs`).

### v3.5.5 Thermal Print Header Fix + Full Voice Readout (EN & Tamil)
- **Staged ESC/POS Printing (`EscPosJob`):** Sends `ESC @ + ESC 3 0` (`120 ms` settle), blank lead-in feed (`ESC J 48` default, `60 ms` settle), small **`24`-row raster bands** paced in `512`-byte chunks (`10–12 ms` per band), and tear-bar feed (`ESC 2` + `ESC J 112` + `2` LF).
- **Safe Tear-Bar Default (`Auto-Cut OFF`):** Removes unconditional `GS V 66 3` partial cut that stalled subsequent headers on tear-bar printers; toggleable in Printer Options / Diag.
- **Safe Margins & Density:** Top/bottom white guards (`28 px`), side margin `8 px` on 2" (`10–12 px` on 4"), thinner rules (`1.5–2.2 px`), and luminance threshold `128`.
- **Date & Header Sanitizer:** Normalizes raw RFC-2822 MySQL dates (`Fri, 25 Dec 2026 00:00:00 GMT` → `25-12-2026`) on slips and Milk Purchase cards, and inserts a fallback society header if missing.
- **Full Bilingual Voice Readout (Default `EN+TA`):** Speaks **Member Code + Name + Litres + Rate + Total** in English (`en-IN`), Tamil (`ta-IN`), or both sequentially using `UtteranceProgressListener` so English finishes before switching to the Tamil voice.

### v3.5.6 Hotfix (Build Fix)
- Fixed illegal Kotlin escape `Regex("\s+")` -> `Regex("\\s+")` at `NativeProcurementViewModel.kt:754` inside `cleanSpokenName()`.
- Preserves all `v3.5.5` features (staged 24-row thermal printing, Auto-Cut safe default, RFC-2822 date sanitizer, EN+TA full voice readout: Code + Name + Litres + Rate + Total).

### v3.6.0 Live Auto-Shift, Backdated Manual Entry & UI/Animation Upgrade
- **Live Auto-Detect Shift (`Auto (Live)`):** Checks device clock on launch, `onResume()`, every `30s`, and before saving so crossing noon or midnight automatically switches AM/PM & date. Configurable cutoff (`11:00 / 12:00 / 13:00 / 14:00`) inside **More → Diag**.
- **Procurement Manual Mode (`Today` / `Yesterday` / `Pick Date` / `AM` or `PM`):** Smoothly expands an amber backdate bar with Material 3 `DatePickerDialog` (blocking future dates), updates Shift KPIs/`Can #`/`Existing Entries`, stays in Manual mode for batch entry, and tags confirmations `[MANUAL]`.
- **Advances & Cattle Feed Custom Date Entry:** Added `AmpsDateSelectorRow` (`Today` / `Yesterday` / `Pick Date`) wired to `txn_date` in `ERP v2.3.1` (no backend redeploy needed), printed on vouchers & popups, resetting to Today after save.
- **UI & Animations Upgrade:** Gradient top bar with pill buttons, `AnimatedContent` tab/login/KPI transitions, spring bottom-nav indicator + icon scale, pulsing `AmpsLiveDot`, animated rising 7-day Dashboard bars, countdown progress bar in `AmpsTopToastHost`, and bouncy `AmpsResultPopup` status icon.

### v3.6.1 Hotfix (Build Fix)
- Added missing `import androidx.compose.foundation.layout.Box` in `NativeProcurementScreen.kt` (resolved all 8 `compileDebugKotlin` errors from `v3.6.0`).
- Preserves all `v3.6.0` features (live auto-detect shift, Manual backdate mode, Advances & Cattle Feed custom date entry, and UI/animation upgrades).

### v3.6.2 Native Demo Mode & Clipping Fixes (Pairs With ERP v2.3.2)
- **Full Native Demo Mode:** Log in directly on the Android login screen using `demo_xxxxxx` credentials! Routes all API traffic strictly to the isolated 48-hour SQLite sandbox (SMS/WA simulated externally).
- **Room Sandbox Isolation:** Clears cached catalog and queue when switching between Demo and Production accounts (and on Demo sign-out) so demo rows never mix with live data.
- **DEMO Badge & Reset Sandbox Bar:** Displays an amber `DEMO` badge, expiry banner, and one-tap **Reset** button (`POST /api/mobile/demo-reset`).
- **Direct App Demo Login:** Adds **Login to Demo in App** button right after Demo OTP + Email activation.
- **UI Clipping Fixes:** Fixes vertical clipping on **Request 2-Day Demo** button (`heightIn(min = 48.dp)`) and bottom hardware bar **`Analyser`** chip (`activity_main.xml`).

### v3.6.3 Responsive Header, Web-Parity Duplicate Check, EOF Retry & Pro Diagnostics (Pairs With ERP v2.3.3)
- **Responsive 2-Row Top Header:** Fixes vertical `A/D/M/I/N` pill wrapping on narrow screens and large font scales; polishes bottom hardware bar (`48dp`).
- **Full Procurement Web Parity & Duplicate Detection:** Normalizes RFC-2822 dates (`normalizeToIsoDate`), adds live member/duplicate lookup (`GET /api/mobile/procurement/lookup`) with instant red warning banner + beep, explicit **Allow Dup** checkbox, unknown-member guard, inactive producer warning, zero-rate guard, and can-capacity notice.
- **Network EOF Fix (`Connection: close` + Auto-Retry):** Eliminates raw `unexpected end of stream on com.android.okhttp.Address@...` popups with transient 1-time retry and friendly error messages.
- **Faster UI & Instant Members:** Lightweight `Crossfade` tab switching (zero double-screen lag), cache-first Room member loading, stable `LazyColumn` keys across lists, and crisp `tween` animations.
- **Professional Diagnostics Console:** Rebuilt into a gradient hero card, 2×2 live status grid, and 4 clean tabs (`Devices`, `Printers`, `Console`, `System`).

### v3.7.0 Light SaaS Theme, New App Icon, EN/TA/HI Voice, Live Shift Switch & ERP v2.4.8 Sync
- **Clean Light SaaS Theme & New App Icon:** Updated Compose light theme (`#F4F6F9` backdrop, `#2563EB` primary blue, `#0F766E` teal) and generated crisp modern milk-bottle launcher icons across all 5 mipmap densities.
- **Full Multilingual Voice Readout:** Speaks **Member Code + Name + Litres + Rate + Total** in **English (`en-IN`)**, **Tamil (`ta-IN`)**, **Hindi (`hi-IN`)**, **`EN+TA`**, and **`EN+HI`** sequentially.
- **Live Auto Shift Switching:** Operators can now switch **`AM` / `PM`** directly in **`Auto (Live)`** mode on today's date as well as in `Manual` mode.
- **One-Tap Milk Analyzer Presets & Binary BCD Support:** Added `HardwarePresets.kt` supporting `Lacto Scan`, `Lacto Advance`, `Eko / Eko Pro` (`1200` BCD 8-byte), `Eko Double (EMT)` (`1200` BCD stream), `Eko Continuous` (`2400` ASCII), and `Essec` (`9600` `((...))`), plus Scale Terminator & Zero Scale.
- **Milk Type (`C`/`B`/`M`), Bill Font Scale (`A-`/`A+`) & Member PDF (WA):** Added `Cow`/`Buffalo`/`Mixed` support, independent `2-inch` / `4-inch` thermal font scaling (`70%–145%`), and **Send PDF** via `/api/mobile/reports/send-member-pdf`.
