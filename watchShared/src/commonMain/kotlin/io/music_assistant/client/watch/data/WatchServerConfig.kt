package io.music_assistant.client.watch.data

import io.music_assistant.client.data.model.server.ServerMediaItemImage
import io.music_assistant.client.imageloader.httpServerImageUrl
import io.music_assistant.client.imageloader.rebaseHttpServerImageUrl

/**
 * Where the watch finds Music Assistant, and how it authenticates.
 *
 * The phone app sends the values through the platform link ([PhoneLink]). The token is the
 * token of the phone session, so a sign-out on the phone signs the watch out too.
 */
data class WatchServerConfig(
    val host: String,
    val port: Int,
    val isTls: Boolean,
    /** "" or "/seg[/seg]": the path of a server behind a reverse proxy. */
    val basePath: String = "",
    val token: String,
) {
    private val path = basePath.trim().trim('/').takeIf { it.isNotEmpty() }?.let { "/$it" } ?: ""

    val webUrl: String = "${if (isTls) "https" else "http"}://$host:$port$path"
    val wsUrl: String = "${if (isTls) "wss" else "ws"}://$host:$port$path/ws"

    /**
     * The URL the watch fetches artwork from, built through the shared `:client` image-proxy
     * logic ([httpServerImageUrl]) so the watch and the phone resolve artwork the same way: a
     * publicly reachable `https` image direct, everything else through the server imageproxy.
     */
    internal fun artworkUrl(image: ServerMediaItemImage, schemaVersion: Int?): String? =
        httpServerImageUrl(
            base = webUrl,
            path = image.path,
            provider = image.provider,
            isRemotelyAccessible = image.remotelyAccessible,
            proxyId = image.proxyId,
            schemaVersion = schemaVersion,
        )

    /**
     * Rebases a fully-qualified image URL the server pushed with a player's current media,
     * through the shared `:client` logic ([rebaseHttpServerImageUrl]): the server embeds its own
     * view of its origin there, which the watch may not reach, and a cleartext `http` image is
     * fetched through the server imageproxy.
     */
    internal fun rebaseImageUrl(rawUrl: String): String? =
        rebaseHttpServerImageUrl(rawUrl, base = webUrl, basePath = path)
}
