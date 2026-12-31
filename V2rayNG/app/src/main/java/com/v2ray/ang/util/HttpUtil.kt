package com.v2ray.ang.util

import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.LOOPBACK
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.UrlContentRequest
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.MalformedURLException
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.util.concurrent.TimeUnit

object HttpUtil {
    fun toIdnUrl(str: String): String = HttpDnsUtil.toIdnUrl(str)
    fun toIdnDomain(domain: String): String = HttpDnsUtil.toIdnDomain(domain)
    fun resolveHostToIP(host: String, ipv6Preferred: Boolean = false): List<String>? =
        HttpDnsUtil.resolveHostToIP(host, ipv6Preferred)

    fun getUrlContent(request: UrlContentRequest): String? {
        val url = request.url?.toHttpUrlOrNull() ?: return null
        val client = buildOkHttpClient(request.timeout, request.httpPort, request.proxyUsername, request.proxyPassword, followRedirects = true)
        val requestBuilder = Request.Builder()
            .url(url)
            .get()
            .header("Connection", "close")
        if (request.httpPort != 0 && !request.proxyUsername.isNullOrBlank() && !request.proxyPassword.isNullOrBlank()) {
            requestBuilder.header("Proxy-Authorization", Credentials.basic(request.proxyUsername, request.proxyPassword))
        }
        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    LogUtil.w(AppConfig.TAG, "Failed to get URL content, code=${response.code}")
                    return null
                }
                response.body?.string()
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to get URL content", e)
            null
        }
    }

    @Throws(IOException::class)
    fun getUrlContentWithUserAgent(
        request: UrlContentRequest,
        onResponseHeaders: ((Headers) -> Unit)? = null
    ): String {
        // The origin is computed once: headers and credentials of the subscription must never leak
        // to a host the redirect lands on.
        var currentUrl = request.url?.toHttpUrlOrNull() ?: throw IOException("Invalid request URL")
        val originalUrl = currentUrl
        val headersMap = JsonUtil.parseHeadersToMap(request.requestHeaders)
        var redirects = 0
        val maxRedirects = 3
        while (redirects++ < maxRedirects) {
            val client = buildOkHttpClient(request.timeout, request.httpPort, request.proxyUsername, request.proxyPassword, followRedirects = false)
            val finalUserAgent = if (request.userAgent.isNullOrBlank()) "v2rayNG/${BuildConfig.VERSION_NAME}" else request.userAgent
            val requestBuilder = Request.Builder()
                .url(currentUrl)
                .get()
                .header("User-agent", finalUserAgent)
                .header("Connection", "close")
            if (isSameOrigin(originalUrl, currentUrl)) {
                applyEmbeddedBasicAuthHeader(currentUrl.toString(), requestBuilder)
                for ((key, value) in headersMap) {
                    LogUtil.d(AppConfig.TAG, "Adding custom header: $key")
                    try {
                        requestBuilder.header(key, value)
                    } catch (_: IllegalArgumentException) {}
                }
            }
            client.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.isRedirect -> {
                        val location = response.header("Location")
                        if (location.isNullOrEmpty()) {
                            throw IOException("Redirect location not found")
                        }
                        val nextUrl = resolveRedirectTarget(currentUrl, location)
                            ?: throw IOException("Failed to resolve redirect location")
                        if (isHttpsDowngrade(currentUrl, nextUrl)) {
                            throw IOException("HTTPS to HTTP redirect is not allowed")
                        }
                        currentUrl = nextUrl
                        return@use
                    }
                    response.isSuccessful -> {
                        onResponseHeaders?.invoke(response.headers)
                        return response.body?.string() ?: ""
                    }
                    else -> throw IOException("Request failed with status code ${response.code}")
                }
            }
        }
        throw IOException("Too many redirects")
    }

    /** True when both URLs point to the same scheme, host and port. */
    internal fun isSameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
        a.scheme == b.scheme && a.host == b.host && a.port == b.port

    /** True when following the redirect would drop TLS. */
    internal fun isHttpsDowngrade(from: HttpUrl, to: HttpUrl): Boolean = from.isHttps && !to.isHttps

    /** Resolves a redirect `Location` against [base]; null when the result is not a valid http(s) URL. */
    internal fun resolveRedirectTarget(base: HttpUrl, location: String): HttpUrl? =
        resolveLocation(base.toString(), location)?.toHttpUrlOrNull()

    private fun applyEmbeddedBasicAuthHeader(rawUrl: String, requestBuilder: Request.Builder) {
        val parsed = runCatching { URL(rawUrl) }.getOrNull() ?: return
        parsed.userInfo?.let { userInfo ->
            val colon = userInfo.indexOf(':')
            val user = runCatching {
                Utils.decodeURIComponent(if (colon >= 0) userInfo.substring(0, colon) else userInfo)
            }.getOrDefault(if (colon >= 0) userInfo.substring(0, colon) else userInfo)
            val pass = runCatching {
                Utils.decodeURIComponent(if (colon >= 0) userInfo.substring(colon + 1) else "")
            }.getOrDefault(if (colon >= 0) userInfo.substring(colon + 1) else "")
            requestBuilder.header("Authorization", Credentials.basic(user, pass))
        }
    }

    private fun buildOkHttpClient(timeout: Int, httpPort: Int, proxyUsername: String?, proxyPassword: String?, followRedirects: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(timeout.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeout.toLong(), TimeUnit.MILLISECONDS)
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
        if (httpPort != 0) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(LOOPBACK, httpPort)))
            if (!proxyUsername.isNullOrBlank() && !proxyPassword.isNullOrBlank()) {
                builder.proxyAuthenticator { _, response ->
                    if (response.request.header("Proxy-Authorization") != null) null
                    else response.request.newBuilder().header("Proxy-Authorization", Credentials.basic(proxyUsername, proxyPassword)).build()
                }
            }
        }
        return builder.build()
    }

    private fun resolveLocation(baseUrl: String, raw: String): String? {
        return try {
            val locUri = URI(raw)
            val baseUri = URI(baseUrl)
            val resolved = if (locUri.isAbsolute) locUri else baseUri.resolve(locUri)
            resolved.toURL().toString()
        } catch (_: Exception) {
            try {
                URL(raw).toString()
            } catch (_: MalformedURLException) {
                try {
                    URL(URL(baseUrl), raw).toString()
                } catch (_: MalformedURLException) {
                    null
                }
            }
        }
    }

    fun downloadToFile(request: UrlContentRequest, targetFile: File): Boolean {
        val url = request.url ?: return false
        val client = buildOkHttpClient(request.timeout, request.httpPort, request.proxyUsername, request.proxyPassword, followRedirects = true)
        val requestBuilder = Request.Builder().url(url).get().header("Connection", "close")
        if (request.httpPort != 0 && !request.proxyUsername.isNullOrBlank() && !request.proxyPassword.isNullOrBlank()) {
            requestBuilder.header("Proxy-Authorization", Credentials.basic(request.proxyUsername, request.proxyPassword))
        }
        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    LogUtil.w(AppConfig.TAG, "Failed to download file, code=${response.code}, url=$url")
                    return false
                }
                val body = response.body ?: return false
                body.byteStream().use { input -> targetFile.outputStream().use { output -> input.copyTo(output) } }
                true
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to download file: $url", e)
            false
        }
    }
}

