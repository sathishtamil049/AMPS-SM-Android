# AMPS-SM Android v3.3.1 (Role-Based UI Permissions + Full Native Business Rules)

## What's New in v3.3.1 (Works Directly With ERP v2.2.8 — No Backend Redeploy Needed)
- **Full Role-Based UI (RBAC):** Saves & refreshes `role`, `allowed_modules`, `can_add`, `can_edit`, and `can_delete` via `POST /api/mobile/token/refresh`; hides unauthorized tabs and Add/Edit/Delete buttons across Milk, Members, Advances, Cattle Feed, and Sync.
- **Non-Destructive Room Migration (`v2 → v3`):** Adds `allowDuplicate` column without clearing unsynced offline entries.
- **Milk Purchase Rules:** Auto-toggles `Print` & `SMS/WA` from each member's `bill_mode` / `want_bill`, checks duplicate shift entries locally & on server before saving, and warns on inactive producers.
- **Cattle Feed Rules:** Live Free Scheme eligibility (`eligible_mem_codes`), `max_qty_per_member` issued quota tracking, low-stock warnings, and credit-limit check on paid issues.
- **Advances Rules:** Live per-producer Advance balance, inactive-member alert, and `credit_limit` override dialog.
- **5-Minute Inactivity Auto-Lock / Auto-Logout:** Configurable (`Off / 2m / 5m / 10m / 15m / 30m`) inside **BT Diag** with a 30s warning dialog; preserves offline Room queue.
