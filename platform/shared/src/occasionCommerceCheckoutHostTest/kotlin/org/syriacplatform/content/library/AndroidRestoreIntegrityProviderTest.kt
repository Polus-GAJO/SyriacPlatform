package org.syriacplatform.content.library

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AndroidRestoreIntegrityProviderTest {
    @Test
    fun onlyNonDebugPlayInstalledMarkedSandboxIsLocallyAdmitted() {
        val testApp = "org.syriacplatform.sandbox.commerce"
        assertTrue(permitsNativeRestoreIntegrityHost(testApp, false, true, true))
        assertFalse(permitsNativeRestoreIntegrityHost(testApp, true, true, true))
        assertFalse(permitsNativeRestoreIntegrityHost(testApp, false, false, true))
        assertFalse(permitsNativeRestoreIntegrityHost(testApp, false, true, false))
        assertFalse(permitsNativeRestoreIntegrityHost("org.syriacplatform.commerce.fixture", false, true, true))
        assertFalse(permitsNativeRestoreIntegrityHost("org.syriacplatform.shhimo", false, true, true))
    }

    @Test
    fun providerPreparesOnceBindsExactHashAndNeverCachesTokenOrRetries() = runTest {
        var now = 0L
        var admitted = true
        var prepares = 0
        var requests = 0
        var fail = false
        val hash = "a".repeat(64)
        val provider = AndroidRestoreIntegrityLifecycle({ admitted }, { now }) {
            prepares++
            NativeRestoreIntegrityHandle {
                assertEquals(hash, it)
                requests++
                if (fail) null else "mock-opaque-token-$requests"
            }
        }
        assertNull(provider.requestToken(hash))
        assertTrue(provider.prepare())
        assertTrue(provider.prepare())
        assertEquals(1, prepares)
        assertNull(provider.requestToken("bad"))
        assertEquals(0, requests)
        assertEquals("mock-opaque-token-1", provider.requestToken(hash))
        assertEquals("mock-opaque-token-2", provider.requestToken(hash))
        fail = true
        assertNull(provider.requestToken(hash))
        assertFalse(provider.prepare())
        assertNull(provider.requestToken(hash))
        assertEquals(3, requests)
        now = 60_000
        assertTrue(provider.prepare())
        assertEquals(2, prepares)
        admitted = false
        assertNull(provider.requestToken(hash))
        assertFalse(provider.prepare())
        assertEquals(3, requests)
    }

    @Test
    fun preparationAndRequestTimeoutsFailClosedRatherThanRetry() = runTest {
        var now = 0L
        var slowPrepare = true
        var prepares = 0
        var requests = 0
        val provider = AndroidRestoreIntegrityLifecycle({ true }, { now }) {
            prepares++
            if (slowPrepare) delay(61_000)
            NativeRestoreIntegrityHandle {
                requests++
                delay(16_000)
                "not usable after timeout"
            }
        }
        val hash = "b".repeat(64)
        assertFalse(provider.prepare())
        assertNull(provider.requestToken(hash))
        assertEquals(1, prepares)
        now = 60_000
        slowPrepare = false
        assertTrue(provider.prepare())
        assertNull(provider.requestToken(hash))
        assertNull(provider.requestToken(hash))
        assertFalse(provider.prepare())
        assertEquals(2, prepares)
        assertEquals(1, requests)
    }
}
