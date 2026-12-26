# SERVER UPDATE GUIDE (Self-Hosted APK Manifest)

Expose `GET /api/mobile/app-update` returning JSON:

```json
{
  "success": true,
  "version_code": 34,
  "version_name": "3.7.6",
  "minimum_supported_version": 32,
  "force_update": false,
  "release_title": "AMPS-SM Android 3.7.6",
  "release_notes": [
    "OTP login enforcement",
    "USB OTG detection",
    "First login onboarding",
    "Automatic update support"
  ],
  "apk_url": "https://aavin.smitpark.co.in/releases/AMPS_SM_v3.7.6.apk",
  "sha256": "<compute with sha256sum>",
  "file_size": 0
}
```

Store APKs outside public writable upload folders where possible, serve with `application/vnd.android.package-archive`, and compute `sha256` and `file_size` from the actual signed APK artifact.
