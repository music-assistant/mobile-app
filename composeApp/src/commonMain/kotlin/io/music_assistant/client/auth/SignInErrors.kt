package io.music_assistant.client.auth

import io.music_assistant.client.ui.utils.DisplayString
import io.music_assistant.client.ui.utils.toDisplayString
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_error_home_assistant_link_refused
import musicassistantclient.composeapp.generated.resources.auth_error_https_external_url_required
import musicassistantclient.composeapp.generated.resources.auth_error_id_token_invalid
import musicassistantclient.composeapp.generated.resources.auth_error_idp_iss_mismatch
import musicassistantclient.composeapp.generated.resources.auth_error_idp_misconfigured
import musicassistantclient.composeapp.generated.resources.auth_error_idp_refused
import musicassistantclient.composeapp.generated.resources.auth_error_idp_unreachable
import musicassistantclient.composeapp.generated.resources.auth_error_login_admin_not_linked
import musicassistantclient.composeapp.generated.resources.auth_error_login_email_linked_elsewhere
import musicassistantclient.composeapp.generated.resources.auth_error_login_identity_linked_elsewhere
import musicassistantclient.composeapp.generated.resources.auth_error_login_no_account
import musicassistantclient.composeapp.generated.resources.auth_error_login_role_unavailable
import musicassistantclient.composeapp.generated.resources.auth_error_passkey_sign_in_failed
import musicassistantclient.composeapp.generated.resources.auth_error_rate_limited
import musicassistantclient.composeapp.generated.resources.auth_error_self_registration_disabled
import musicassistantclient.composeapp.generated.resources.auth_error_sign_in_expired
import musicassistantclient.composeapp.generated.resources.auth_error_token_exchange_failed
import musicassistantclient.composeapp.generated.resources.auth_error_user_account_disabled
import musicassistantclient.composeapp.generated.resources.auth_error_userinfo_failed

/**
 * Why a sign-in with an identity provider failed, for the user. [key] is the translation key that
 * the server gives. [reason] is the text for a key that the app does not know.
 */
internal fun signInErrorText(key: String?, reason: String?): DisplayString? = when (key) {
    "home_assistant_link_refused" -> Res.string.auth_error_home_assistant_link_refused
    "https_external_url_required" -> Res.string.auth_error_https_external_url_required
    "id_token_invalid" -> Res.string.auth_error_id_token_invalid
    "idp_iss_mismatch" -> Res.string.auth_error_idp_iss_mismatch
    "idp_misconfigured" -> Res.string.auth_error_idp_misconfigured
    "idp_refused" -> Res.string.auth_error_idp_refused
    "idp_unreachable" -> Res.string.auth_error_idp_unreachable
    "login_admin_not_linked" -> Res.string.auth_error_login_admin_not_linked
    "login_email_linked_elsewhere" -> Res.string.auth_error_login_email_linked_elsewhere
    "login_identity_linked_elsewhere" -> Res.string.auth_error_login_identity_linked_elsewhere
    "login_no_account" -> Res.string.auth_error_login_no_account
    "login_role_unavailable" -> Res.string.auth_error_login_role_unavailable
    "passkey_sign_in_failed" -> Res.string.auth_error_passkey_sign_in_failed
    "rate_limited" -> Res.string.auth_error_rate_limited
    "self_registration_disabled" -> Res.string.auth_error_self_registration_disabled
    "sign_in_expired" -> Res.string.auth_error_sign_in_expired
    "token_exchange_failed" -> Res.string.auth_error_token_exchange_failed
    "user_account_disabled" -> Res.string.auth_error_user_account_disabled
    "userinfo_failed" -> Res.string.auth_error_userinfo_failed
    else -> null
}?.toDisplayString() ?: reason?.takeIf { it.isNotBlank() }?.toDisplayString()

/** Why the browser returned without a code. A callback without a known reason is a plain refusal. */
internal fun refusedSignInText(refusal: OAuthCallbackResult.Failed): DisplayString =
    signInErrorText(refusal.error, refusal.description)
        ?: Res.string.auth_error_idp_refused.toDisplayString()
