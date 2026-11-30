package com.example.herdmanagementmobile.data.remote.jarmark

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PkceTest {

    @Test
    fun `challenge zgodny z przykladem z RFC 7636`() {
        // Dodatek B specyfikacji RFC 7636 — wektor testowy metody S256.
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Pkce.challengeOf(verifier))
    }

    @Test
    fun `weryfikator ma 43 znaki z alfabetu dozwolonego przez serwer`() {
        val verifier = Pkce.newVerifier()
        assertEquals(43, verifier.length)
        assertTrue(verifier.all { it.isLetterOrDigit() || it in "-._~" })
    }

    @Test
    fun `challenge nie zawiera dopelnienia`() {
        assertTrue('=' !in Pkce.challengeOf(Pkce.newVerifier()))
    }

    @Test
    fun `kolejne weryfikatory i state sa losowe`() {
        assertNotEquals(Pkce.newVerifier(), Pkce.newVerifier())
        assertNotEquals(Pkce.newState(), Pkce.newState())
    }
}
