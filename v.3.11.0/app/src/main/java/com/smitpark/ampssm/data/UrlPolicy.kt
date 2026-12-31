package com.smitpark.ampssm.data

import com.smitpark.ampssm.BuildConfig
import java.net.URI
import java.util.Locale

/**
 * Central URL & origin validation policy for Server URL, JS Bridge, and APK Updates.
 * Multi-domain ready: permits any valid HTTPS server/subdomain while preserving strict
 * HTTPS-only transport, same-origin JS bridge enforcement, and SHA-256 verification.
 */
object UrlPolicy {
    private val DEBUG_LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")
    private val HOST_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    private fun isValidPublicHost(host: String): Boolean {
        val h = host.lowercase(Locale.US).trim()
        return h.isNotEmpty() && h.length <= 253 && HOST_REGEX.matches(h)
    }

    private fun effectivePort(uri: URI): Int {
        if (uri.port != -1) return uri.port
        return when (uri.scheme?.lowercase(Locale.US)) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
    }

    fun validateServerUrl(raw: String, allowDebugLocal: Boolean = BuildConfig.DEBUG): Result<String> {
        val rawTrim = raw.trim().trimEnd('/')
        if (rawTrim.isEmpty()) return Result.failure(IllegalArgumentException("Server URL cannot be empty."))
        val trimmed = if (!rawTrim.contains("://")) "https://$rawTrim" else rawTrim
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return Result.failure(IllegalArgumentException("Invalid Server URL syntax."))
        }
        val scheme = uri.scheme?.lowercase(Locale.US) ?: ""
        val host = uri.host?.lowercase(Locale.US) ?: ""
        if (uri.userInfo != null) {
            return Result.failure(IllegalArgumentException("Server URL cannot contain embedded credentials."))
        }
        if (uri.rawQuery != null || uri.rawFragment != null) {
            return Result.failure(IllegalArgumentException("Server URL cannot contain query or fragment parameters."))
        }
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("Server URL must include a valid host."))
        }
        val isLocalDebug = allowDebugLocal && host in DEBUG_LOCAL_HOSTS
        if (isLocalDebug && (scheme == "http" || scheme == "https")) {
            return Result.success(trimmed)
        }
        if (scheme != "https") {
            return Result.failure(IllegalArgumentException("Only HTTPS server URLs are allowed."))
        }
        if (!isValidPublicHost(host)) {
            return Result.failure(IllegalArgumentException("Enter a valid HTTPS domain or subdomain (e.g. https://erp.yourdomain.com)."))
        }
        return Result.success(trimmed)
    }

    fun isAllowedApkUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        val uri = try { URI(trimmed) } catch (_: Exception) { return false }
        val scheme = uri.scheme?.lowercase(Locale.US) ?: ""
        val host = uri.host?.lowercase(Locale.US) ?: ""
        return scheme == "https" &&
            uri.userInfo == null &&
            isValidPublicHost(host)
    }

    fun isTrustedOrigin(currentUrl: String, baseUrl: String, allowDebugLocal: Boolean = BuildConfig.DEBUG): Boolean {
        if (currentUrl.isBlank() || baseUrl.isBlank()) return false
        val cur = try { URI(currentUrl.trim()) } catch (_: Exception) { return false }
        val base = try { URI(baseUrl.trim()) } catch (_: Exception) { return false }
        val curScheme = cur.scheme?.lowercase(Locale.US) ?: ""
        val baseScheme = base.scheme?.lowercase(Locale.US) ?: ""
        val curHost = cur.host?.lowercase(Locale.US) ?: ""
        val baseHost = base.host?.lowercase(Locale.US) ?: ""
        if (curHost.isEmpty() || baseHost.isEmpty() || cur.userInfo != null) return false
        val validScheme = if (allowDebugLocal && baseHost in DEBUG_LOCAL_HOSTS) {
            curScheme == baseScheme && (curScheme == "https" || curScheme == "http")
        } else {
            curScheme == "https" && baseScheme == "https"
        }
        if (!validScheme) return false
        return curHost == baseHost && effectivePort(cur) == effectivePort(base)
    }

    fun isSafeSha256Hex(raw: String): Boolean = SHA256_REGEX.matches(raw.trim().lowercase(Locale.US))
}
