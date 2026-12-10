package com.mag7pulse.tracker

import com.mag7pulse.tracker.alpaca.AlpacaCredentialManager
import com.mag7pulse.tracker.alpaca.AlpacaCredentials
import com.mag7pulse.tracker.alpaca.SessionCredentialVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialManagerTest {
    @Test fun credentialsNeverPrintSecret() {
        val c = AlpacaCredentials("PK123456789", "super-secret-value")
        assertFalse(c.toString().contains("super-secret-value"))
        assertTrue(c.toString().contains("[redacted]"))
        assertTrue(c.keyHint.contains("••••"))
    }

    @Test fun sessionOnlyIsDefaultAndClearRemovesIt() {
        val manager = AlpacaCredentialManager(SessionCredentialVault())
        manager.save("PK123456789", "secret", remember = false)
        assertTrue(manager.isConfigured())
        assertFalse(manager.isPersistent)
        assertEquals("PK123456789", manager.current()!!.keyId)
        manager.clear()
        assertFalse(manager.isConfigured())
        assertNull(manager.current())
    }

    @Test fun rememberUsesPersistentVault() {
        val vault = SessionCredentialVault()
        val manager = AlpacaCredentialManager(vault)
        manager.save("PK123456789", "secret", remember = true)
        assertTrue(manager.isConfigured())
        assertTrue(manager.isPersistent)
        assertEquals("PK123456789", vault.load()!!.keyId)
        manager.clear()
        assertNull(vault.load())
        assertFalse(manager.isPersistent)
    }

    @Test fun blankCredentialsAreRejected() {
        val manager = AlpacaCredentialManager(SessionCredentialVault())
        try {
            manager.save(" ", "secret", remember = false)
            throw AssertionError("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            assertFalse(manager.isConfigured())
        }
    }
}
