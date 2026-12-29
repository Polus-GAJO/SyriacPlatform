package org.syriacplatform.content.library

/** Narrow bridge for the real app's held internal check. No production owner,
 * enrollment, commerce, content, or persistent credentials. */
interface AndroidInternalAppIntegrityTokenSource {
    suspend fun prepare(): Boolean
    suspend fun requestToken(requestHash: String): String?
}
