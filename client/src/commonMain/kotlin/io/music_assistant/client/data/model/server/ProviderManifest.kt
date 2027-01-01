package io.music_assistant.client.data.model.server

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The parts of a provider manifest the app reads. A manifest may declare `menu_actions`, entries
 * a provider instance adds to the menu of a media item (server 2.11 and newer).
 */
@Serializable
data class ServerProviderManifest(
    val domain: String = "",
    val name: String = "",
    @SerialName("menu_actions") val menuActions: List<ProviderMenuAction> = emptyList(),
)

/** One entry a provider declares in its manifest for the menu of a media item. */
@Serializable
data class ProviderMenuAction(
    val id: String = "",
    val label: String = "",
    @SerialName("media_types") val mediaTypes: List<String> = emptyList(),
    val scope: String = "",
    val icon: String? = null,
    @SerialName("requires_player") val requiresPlayer: Boolean = false,
)

/** The outcome a one-shot action answers: a message and/or a web address to open once. */
@Serializable
data class ConfigActionResult(
    val message: String? = null,
    @SerialName("open_url") val openUrl: String? = null,
)

/**
 * From server 2.11 provider manifests declare menu actions (`menu_actions`) and the server
 * answers `providers/invoke_menu_action`. An older server has neither.
 */
fun supportsProviderMenuActions(schemaVersion: Int?): Boolean =
    schemaVersion != null && schemaVersion >= SERVER_2_11_SCHEMA
