# AMPS-SM Android v3.4.0 (TS Slab Fix, KGS Toggle, Tamil/English Voice, Bottom Tabs, Native Demo Register)

## What's New in v3.4.0 (Pairs with ERP v2.2.9)
- **Fixed TS Slab Rate Calculation:** Strictly follows server `rate_mode` (`ts_slab`, `matrix_table`, `ts_formula`, `auto`) and computes `round(ts_sum * (ts_rate / 100.0), 2)` matching `app.py`, with live rate-source label (`TS Slab`, `Matrix`, `TS Formula`).
- **Local Queue Sync on Delete:** Deleting a synced bill on server immediately clears its matching row from Room `procurement_queue`.
- **KG Checkbox Toggle:** Syncs `show_kgs_default` & `kgs_factor` from ERP Settings; check `KG` to reveal bidirectional `KGS` input, uncheck to hide.
- **Tamil & English Voice Readout:** Select `EN`, `தமிழ்`, or `EN+TA` right on Milk Purchase (or test inside **Diag**) with graceful fallback if the Tamil voice pack is missing.
- **Bottom Navigation Bar:** Moved `Milk | Mem | Adv | Feed | Dash | Sync | Diag` to an ergonomic bottom bar directly above the hardware strip.
- **Native 2-Day Demo Registration:** Built right into the Login screen (Form → WhatsApp OTP + Email Link verification → active credentials + `Open Demo in Web ERP`).
