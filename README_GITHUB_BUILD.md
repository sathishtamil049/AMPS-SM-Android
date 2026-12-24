# AMPS-SM Android v3.5.1 (Reports 2"/4"/A4, Continuity History, Rate Chart, SMS Logs, Leave Guard, Default HW)

## What's New in v3.5.1 (Pairs with ERP v2.3.0)
- **Global Quick-PIN Popup:** Tapping `Lock` without a PIN opens an inline 4–6 digit PIN setup popup on any tab.
- **Strict Procurement SMS/Print Respect:** Member `bill_mode` can opt-out, never force-enable SMS/Print when ERP global default is `No`.
- **Procurement 6 KPI Cards + T.Can + Leave Guard:** Shows `Bills`, `Litres`, `Amount`, `Avg FAT`, `Avg SNF`, `Avg Rate`, `T.Can`, live `next_can`, and a Leave Guard dialog checking unsaved inputs, pending queue, and connected Scale/Analyser hardware.
- **Default Hardware & Auto-Connect:** Save default Scale/Analyser/Printer (`★Def Scale` / `★Def Anal.`) in **Diag**, toggle **Auto-Connect**, and toggle **HW Guard**.
- **Advances Continuity History & A4 PDF:** Model 3 monthly roll-forward modal (year filter + txns + A4 PDF) plus full Advances KPI strip (`Vouchers`, `Given`, `Recovered`, `Net Due`) and Advances A4 PDF.
- **Cattle Feed Exact Paid / Free / Payment Split + PDFs:** Fixes row-vs-bag counts (`Paid`, `Free`, `Pay`), adds `Payment` entry mode, and adds `PDF All`, `PDF Paid`, and `PDF Free` buttons.
- **Native Reports Center (`2"` / `4"` Model 1 & Model 2 + `A4 PDF`):** Shift Summary (`T.Can`, `M.C`/`M.no`, `Ltr`, `F`, `S`, `R/L`, `Total`, `T.MC`, `Avg F/S`, `Avg R/L`), Single Producer Monthly, and Overall Period A4 PDF.
- **Native Rate Chart & TS Slabs (`rate_chart`) + SMS/WA Logs & Resend (`settings`/`procurement`/`reports`)**: Fully RBAC-gated inside the new **More** hub.
- **Clean 6-Item Bottom Bar:** `Milk | Mem | Adv | Feed | Dash | More` directly above `Web ERP | Scale | Analyser | BT Printer`.

### v3.5.1 Hotfix
- Restored `NativeRateSmsScreens.kt` (`NativeRateChartScreen` + `NativeSmsLogsScreen`) and all 10 extended `HardwareDiagActions` interface methods in `NativeSyncDiagScreens.kt`.
