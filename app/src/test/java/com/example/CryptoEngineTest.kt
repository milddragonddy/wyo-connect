package com.example

import com.example.security.CryptoEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CryptoEngineTest {
    @Test
    fun phoneNormalizationHandlesMyanmarAndInternational() {
        assertEquals("+95912345678", CryptoEngine.normalizePhone("09 123-456-78"))
        assertEquals("+95912345678", CryptoEngine.normalizePhone("+95912345678"))
        assertEquals("+14155550199", CryptoEngine.normalizePhone("+1 (415) 555-0199"))
    }

    @Test
    fun sha256HashesNormalizeAndStayConsistent() {
        val hashA = CryptoEngine.phoneLookupHash("09 777 888 999")
        val hashB = CryptoEngine.phoneLookupHash("+959777888999")
        assertNotNull(hashA)
        assertEquals(64, hashA!!.length)
        assertEquals(hashA, hashB)
        assertNull(CryptoEngine.phoneLookupHash("123"))

        val emailA = CryptoEngine.emailLookupHash("  FamilyMember@GMAIL.com ")
        val emailB = CryptoEngine.emailLookupHash("familymember@gmail.com")
        assertNotNull(emailA)
        assertEquals(emailA, emailB)
        assertNotEquals(hashA, emailA)
    }

    @Test
    fun channelFingerprintIsDeterministicAndRedacted() {
        val fp1 = CryptoEngine.deriveChannelFingerprint("MyFamilySecret")
        val fp2 = CryptoEngine.deriveChannelFingerprint(" MyFamilySecret ")
        assertEquals(16, fp1.length)
        assertEquals(fp1, fp2)
        assertNotEquals("MyFamilySecret", fp1)
    }
}
