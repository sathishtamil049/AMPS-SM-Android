package com.smitpark.ampssm.data

import com.smitpark.ampssm.BuildConfig
import java.net.URI
import java.util.Locale

/**
 * Central URL & origin validation policy for Server URL, JS Bridge, and APK Updates.
 */
object UrlPolicy {
    private val ALLOWED_SERVER_DOMAINS = setOf("smitpark.co.in")
    private val ALLOWED_APK_DOMAINS = setOf("smitpark.co.in", "github.com", "githubusercontent.com")
    private val DEBUG_LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    private fun hostMatches(host: String, allowlist: Set<String>): Boolean {
        val h = host.lowercase(Locale.US)
        return allowlist.any { domain -> h == domain || h.endsWith(".$domain") }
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
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Server URL cannot be empty."))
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
        if (!hostMatches(host, ALLOWED_SERVER_DOMAINS)) {
            return Result.failure(IllegalArgumentException("Server host must belong to smitpark.co.in."))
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
            host.isNotEmpty() &&
            hostMatches(host, ALLOWED_APK_DOMAINS)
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
