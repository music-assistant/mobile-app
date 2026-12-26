package io.music_assistant.client.imageloader

import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.encodeURLPathPart
import io.ktor.http.encodeURLQueryComponent

/** Server schema that introduced the opaque `/imageproxy/{proxy_id}` endpoint. */
const val IMAGEPROXY_OPAQUE_SCHEMA = 31

/**
 * The one place the Music Assistant image-proxy URL is built, shared by the phone session
 * ([io.music_assistant.client.api.KtorServiceClient]) and the watch ([WatchServerConfig] in
 * `:watchShared`). [base] is a reachable origin — scheme, host, port and any reverse-proxy
 * prefix — with no trailing slash, so the endpoint path is appended as a string.
 *
 * A publicly reachable `https` image is returned directly. Everything else goes through the
 * server imageproxy: the opaque `proxy_id` endpoint on schema 31 and newer, the legacy
 * path/provider query otherwise. The imageproxy needs no token.
 */
fun httpServerImageUrl(
    base: String,
    path: String,
    provider: String,
    isRemotelyAccessible: Boolean,
    proxyId: String?,
    schemaVersion: Int?,
): String? {
    if (path.isEmpty()) return null
    if (isRemotelyAccessible && path.startsWith("https")) return path
    val opaque = proxyId?.takeIf { (schemaVersion ?: 0) >= IMAGEPROXY_OPAQUE_SCHEMA }
    return opaque?.let { buildHttpOpaqueProxyUrl(base, it) } ?: buildHttpImageProxyUrl(base, path, provider)
}

// `base` is a complete origin plus any reverse-proxy base path, with no trailing slash, so the
// endpoint path is appended as a string. Parsing a component-less base and calling
// appendPathSegments() would leave the leading slash up to Ktor's normalization.
fun buildHttpImageProxyUrl(base: String, path: String, provider: String): String =
    URLBuilder("$base/imageproxy").apply {
        parameters.apply {
            append("path", path.encodeURLQueryComponent())
            append("provider", provider)
            append("checksum", "")
        }
    }.buildString()

fun buildHttpOpaqueProxyUrl(base: String, proxyId: String): String =
    URLBuilder("$base/imageproxy/${proxyId.encodeURLPathPart()}").apply {
        parameters.apply {
            append("size", ARTWORK_DECODE_SIZE.toString())
            append("checksum", "")
        }
    }.buildString()

/**
 * Rebases a server-issued fully-qualified image URL (which embeds the server's self-view of its
 * origin, typically a LAN address) onto the reachable [base] (with reverse-proxy [basePath]). An
 * imageproxy URL is rebased onto [base]; an external `https` URL is kept; cleartext `http` the
 * client may not reach is fetched through the server imageproxy as a builtin image. Returns null
 * for an empty input.
 */
fun rebaseHttpServerImageUrl(rawUrl: String, base: String, basePath: String): String? {
    if (rawUrl.isEmpty()) return null
    val parsed = runCatching { Url(rawUrl) }.getOrNull() ?: return rawUrl
    val path = parsed.encodedPath
    if (!path.contains("imageproxy", ignoreCase = true)) {
        // Checked on the raw string: Ktor defaults a missing scheme to http, which must not count.
        return rawUrl.takeUnless { it.startsWith("http://", ignoreCase = true) }
            ?: buildHttpImageProxyUrl(base, rawUrl, provider = "builtin")
    }
    val tail = parsed.encodedQuery.let { if (it.isEmpty()) path else "$path?$it" }
    // [base] already carries the reverse-proxy prefix. If the server was configured with its
    // public URL it reports the prefix too, so strip it here instead of emitting "/ma/ma/...".
    val relative = if (basePath.isNotEmpty() && tail.startsWith("$basePath/")) {
        tail.removePrefix(basePath)
    } else {
        tail
    }
    return base.trimEnd('/') + relative
}
