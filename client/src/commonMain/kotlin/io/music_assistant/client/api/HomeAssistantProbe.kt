package io.music_assistant.client.api

import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readString
import kotlin.time.Duration.Companion.seconds

/** The address of a failed connection serves the Home Assistant frontend, not a Music Assistant server. */
class HomeAssistantAddressException(cause: Throwable) :
    Exception("The address belongs to Home Assistant, not to Music Assistant", cause)

private val PROBE_TIMEOUT = 3.seconds

// The title is at the start of the page, and an unknown host can answer with a body of any size.
private const val PROBE_MAX_BYTES = 16L * 1024

private const val HOME_ASSISTANT_TITLE = "<title>Home Assistant</title>"

/**
 * True if [ConnectionInfo.webUrl] answers with the page of the Home Assistant frontend, which needs
 * no sign-in. It asks the exact address, base path included: a proxy can serve Home Assistant at the
 * root of a host and Music Assistant under a sub-path.
 */
internal suspend fun servesHomeAssistant(client: () -> HttpClient, info: ConnectionInfo): Boolean =
    try {
        withTimeoutOrNull(PROBE_TIMEOUT) {
            client().prepareGet(info.webUrl).execute { response ->
                HOME_ASSISTANT_TITLE in response.bodyAsChannel().readRemaining(PROBE_MAX_BYTES).readString()
            }
        } ?: false
    } catch (@Suppress("SwallowedException") e: CancellationException) {
        // The Darwin engine can end a request with a CancellationException of its own.
        currentCoroutineContext().ensureActive()
        false
    } catch (@Suppress("SwallowedException", "TooGenericExceptionCaught") e: Exception) {
        // No answer says nothing about the address, so the connection error stands.
        false
    }
