package com.v2ray.ang.util

import com.v2ray.ang.dto.UrlContentRequest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

/**
 * Guards the redirect handling of [HttpUtil]: the subscription headers and the embedded Basic Auth
 * must stay on the original origin, HTTPS must not drop to HTTP, and a malformed URL is rejected
 * before any request is built. No network is touched here.
 */
class HttpRedirectGuardTest {

    @Test
    fun sameSchemeHostAndPortIsTheSameOrigin() {
        assertTrue(
            HttpUtil.isSameOrigin(
                "https://sub.example.com/sub?token=1".toHttpUrl(),
                "https://sub.example.com:443/other/path".toHttpUrl()
            )
        )
        assertTrue(
            HttpUtil.isSameOrigin(
                "http://sub.example.com:8080/a".toHttpUrl(),
                "http://SUB.example.com:8080/b".toHttpUrl()
            )
        )
    }

    @Test
    fun anotherHostSubdomainOrPortIsAnotherOrigin() {
        val origin = "https://sub.example.com/sub".toHttpUrl()
        assertFalse(HttpUtil.isSameOrigin(origin, "https://evil.example.com/sub".toHttpUrl()))
        assertFalse(HttpUtil.isSameOrigin(origin, "https://a.sub.example.com/sub".toHttpUrl()))
        assertFalse(HttpUtil.isSameOrigin(origin, "https://sub.example.com:8443/sub".toHttpUrl()))
        assertFalse(HttpUtil.isSameOrigin(origin, "http://sub.example.com/sub".toHttpUrl()))
    }

    @Test
    fun httpsToHttpRedirectIsADowngrade() {
        val https = "https://sub.example.com/sub".toHttpUrl()
        assertTrue(HttpUtil.isHttpsDowngrade(https, "http://sub.example.com/sub".toHttpUrl()))
        assertFalse(HttpUtil.isHttpsDowngrade(https, "https://sub.example.com/next".toHttpUrl()))
        assertFalse(
            HttpUtil.isHttpsDowngrade(
                "http://sub.example.com/sub".toHttpUrl(),
                "https://sub.example.com/next".toHttpUrl()
            )
        )
    }

    @Test
    fun redirectLocationIsResolvedAgainstTheCurrentUrl() {
        val base = "https://sub.example.com/dir/file".toHttpUrl()

        assertEquals(
            "https://sub.example.com/dir/next".toHttpUrl(),
            HttpUtil.resolveRedirectTarget(base, "next")
        )
        assertEquals(
            "https://other.example.com/x".toHttpUrl(),
            HttpUtil.resolveRedirectTarget(base, "https://other.example.com/x")
        )
        assertEquals(
            "https://other.example.com/x".toHttpUrl(),
            HttpUtil.resolveRedirectTarget(base, "//other.example.com/x")
        )
    }

    @Test
    fun nonHttpAndMalformedRedirectLocationsAreRejected() {
        val base = "https://sub.example.com/dir/file".toHttpUrl()

        assertNull(HttpUtil.resolveRedirectTarget(base, "ftp://files.example.com/x"))
        assertNull(HttpUtil.resolveRedirectTarget(base, "file:///etc/passwd"))
        assertNull(HttpUtil.resolveRedirectTarget(base, "javascript:alert(1)"))
        assertNull(HttpUtil.resolveRedirectTarget(base, "http://"))
    }

    @Test
    fun malformedUrlIsRejectedBeforeAnyRequestIsBuilt() {
        val request = UrlContentRequest(url = "not a url", requestHeaders = "X-Token: secret")

        assertNull(HttpUtil.getUrlContent(request))
        assertThrows<IOException> { HttpUtil.getUrlContentWithUserAgent(request) }
    }

    @Test
    fun missingUrlIsRejectedBeforeAnyRequestIsBuilt() {
        assertNull(HttpUtil.getUrlContent(UrlContentRequest(url = null)))
        assertThrows<IOException> { HttpUtil.getUrlContentWithUserAgent(UrlContentRequest(url = null)) }
    }

    @Test
    fun validUrlParsesToAnHttpUrl() {
        val parsed = "https://sub.example.com/sub".toHttpUrl()
        assertNotNull(parsed)
        assertEquals("https", parsed.scheme)
        assertEquals("sub.example.com", parsed.host)
        assertEquals(443, parsed.port)
    }
}
