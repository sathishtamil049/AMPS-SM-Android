# ANDROID UPDATE GUIDE (v3.7.6)

1. Ensure the APK is signed with the same release keystore as the installed build (`com.smitpark.ampssm`).
2. When `AppUpdateManager` detects `version_code > currentVersionCode`, prompt the user (`Update Now` / `Later` or mandatory notice).
3. Request `REQUEST_INSTALL_PACKAGES` settings approval if `canRequestPackageInstalls()` is false.
4. Download to `cacheDir/updates`, verify SHA-256 and `PackageArchiveInfo`, and launch the native installer via `FileProvider`.
