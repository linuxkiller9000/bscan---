package com.scanfi.app.feature.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkSignerTest {

    @Test
    fun `the same certificate gives the same digest`() {
        val cert = ByteArray(64) { it.toByte() }
        assertEquals(ApkSigner.digest(cert), ApkSigner.digest(cert.copyOf()))
        assertEquals(64, ApkSigner.digest(cert).length)
    }

    @Test
    fun `a different certificate gives a different digest`() {
        val a = ApkSigner.digest(ByteArray(64) { it.toByte() })
        val b = ApkSigner.digest(ByteArray(64) { (it + 1).toByte() })
        assertTrue(a != b)
    }

    @Test
    fun `an empty signer set never matches`() {
        assertFalse(ApkSigner.sameSigners(emptySet(), emptySet()))
        assertTrue(ApkSigner.sameSigners(setOf("abc"), setOf("abc")))
        assertFalse(ApkSigner.sameSigners(setOf("abc"), setOf("def")))
    }
}
