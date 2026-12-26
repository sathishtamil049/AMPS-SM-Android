# SIGNING AND INSTALLATION GUIDE

- Keep `applicationId = com.smitpark.ampssm` identical across releases.
- Always sign production updates with the same release keystore; never distribute debug-signed APKs for in-place upgrades.
- If a signing conflict occurs, sync/export Room and JSON offline queues first before uninstalling and reinstalling.
