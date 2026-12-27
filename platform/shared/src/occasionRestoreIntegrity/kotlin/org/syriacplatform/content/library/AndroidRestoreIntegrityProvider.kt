package org.syriacplatform.content.library

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import com.google.android.gms.tasks.Task
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Public Cloud project number, not a credential or a user-selectable input. */
private const val RESTORE_TEST_PROJECT = 686953482788L

internal fun permitsNativeRestoreIntegrityHost(packageName: String, debuggable: Boolean,
    reviewedInternalHost: Boolean, playInstaller: Boolean): Boolean =
    packageName == OCCASION_COMMERCE_NETWORK_TEST_APP && !debuggable && reviewedInternalHost && playInstaller

/** One warmed provider, scoped to the isolated Play-distributed test process.
 * The native handle is not an entitlement, proof or serializable credential. */
internal fun interface NativeRestoreIntegrityHandle {
    suspend fun request(requestHash: String): String?
}

/** Small testable lifecycle around the native SDK. No repeated warm-up in the
 * same minute, no automatic retry or fallback token, no token caching. A
 * failed/expired handle is discarded; the next explicit operation may prepare
 * another after cooldown. The server's challenge is issued AFTER prepare. */
internal class AndroidRestoreIntegrityLifecycle(
    private val admitted: () -> Boolean,
    private val elapsedMs: () -> Long,
    private val prepareNative: suspend () -> NativeRestoreIntegrityHandle?
) : OccasionRestoreIntegrityTokenProvider {
    private val mutex = Mutex()
    private var handle: NativeRestoreIntegrityHandle? = null
    private var lastPrepare: Long? = null

    override suspend fun prepare(): Boolean = mutex.withLock {
        if (!admitted()) {
            handle = null
            return@withLock false
        }
        if (handle != null) return@withLock true
        val now = elapsedMs()
        if (now < 0 || lastPrepare?.let { now < it || now - it < 60_000L } == true)
            return@withLock false
        lastPrepare = now
        try {
            handle = withTimeoutOrNull(60_000L) { prepareNative() }
            if (!admitted()) handle = null
            handle != null
        } catch (cancelled: CancellationException) {
            handle = null
            throw cancelled
        } catch (_: Exception) {
            handle = null
            false
        }
    }

    override suspend fun requestToken(requestHash: String): String? = mutex.withLock {
        if (!admitted()) {
            handle = null
            return@withLock null
        }
        if (!Regex("[a-f0-9]{64}").matches(requestHash)) return@withLock null
        val current = handle ?: return@withLock null
        try {
            val token = withTimeoutOrNull(15_000L) { current.request(requestHash) }
            if (!admitted() || token == null || token.length !in 1..32768 || token.any { it !in '!'..'~' }) {
                handle = null
                null
            } else token
        } catch (cancelled: CancellationException) {
            handle = null
            throw cancelled
        } catch (_: Exception) {
            handle = null
            null
        }
    }
}

private suspend fun <T> Task<T>.awaitRestoreResult(): T? {
    val result = CompletableDeferred<T?>()
    // The deferred is local, so late callbacks after timeout/cancellation can
    // neither publish a verdict nor modify the retained native handle.
    addOnCompleteListener { task ->
        try { result.complete(if (task.isSuccessful) task.result else null) }
        catch (_: Exception) { result.complete(null) }
    }
    return try { result.await() } finally { result.cancel() }
}

/** Only an explicit reviewed restore test host may instantiate this adapter.
 * The ordinary v3 test and regular applications never call this factory.
 * Installer attribution here is merely a local gate; Google signs the
 * verdict and the server independently verifies it. */
@Suppress("DEPRECATION")
internal fun createNativeRestoreIntegrityProvider(context: Context): OccasionRestoreIntegrityTokenProvider {
    val app = requireNotNull(context.applicationContext)
    fun admitted(): Boolean = try {
        permitsNativeRestoreIntegrityHost(app.packageName,
            app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
            isNetworkCommerceFixtureHost(app),
            app.packageManager.getInstallerPackageName(app.packageName) == "com.android.vending")
    } catch (_: Exception) { false }
    require(admitted())
    return AndroidRestoreIntegrityLifecycle(::admitted, SystemClock::elapsedRealtime) {
        val manager = IntegrityManagerFactory.createStandard(app)
        val provider = manager.prepareIntegrityToken(
            StandardIntegrityManager.PrepareIntegrityTokenRequest.builder()
                .setCloudProjectNumber(RESTORE_TEST_PROJECT).build()).awaitRestoreResult()
        provider?.let { prepared ->
            NativeRestoreIntegrityHandle { hash ->
                prepared.request(StandardIntegrityManager.StandardIntegrityTokenRequest.builder()
                    .setRequestHash(hash).build()).awaitRestoreResult()?.token()
            }
        }
    }
}
