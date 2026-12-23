package com.creuzerm.ezsignprintdriver.security

import android.content.Context
import android.net.Uri

/**
 * Decides which URIs handed to the app by other apps may be opened.
 *
 * Share (`ACTION_SEND`) and Open with (`ACTION_VIEW`) intents come from
 * other apps, so their URIs are untrusted. A `file://` URI, or a `content://` URI served by
 * one of this app's own providers, would make the app open its own private files on another
 * app's behalf (a "confused deputy"). Only `content://` URIs served by other apps are allowed.
 *
 * Own providers are recognised by asking the package manager who serves the authority.
 *
 * URIs the app creates itself (staged print jobs) and system file-picker results never pass
 * through here.
 */
object IncomingUriPolicy {

    const val SCHEME_CONTENT = "content"

    fun isAllowedExternalUri(context: Context, uri: Uri?): Boolean {
        if (uri == null) return false
        val pm = context.packageManager
        val ownPackage = context.packageName
        return isAllowedExternalUri(uri.scheme, uri.authority) { authority ->
            authority == ownPackage ||
                runCatching { pm.resolveContentProvider(authority, 0)?.packageName == ownPackage }
                    .getOrDefault(false)
        }
    }

    fun isAllowedExternalUri(
        scheme: String?,
        authority: String?,
        isOwnAuthority: (String) -> Boolean
    ): Boolean {
        if (!SCHEME_CONTENT.equals(scheme, ignoreCase = true)) return false
        val authorities = authority
            // A cross-user content URI looks like "10@com.example.provider".
            ?.substringAfter('@')
            ?.split(';')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        if (authorities.isEmpty()) return false
        return authorities.none(isOwnAuthority)
    }
}
