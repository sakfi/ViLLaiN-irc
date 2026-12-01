package com.villain.mirc.core.irc.dcc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DccProtocolTest {

    @Test
    fun parsesStandardQuotedAndPassiveDccSendOffers() {
        // 192.168.1.10 == 3232235786
        val standard = DccProtocol.parseDccSend("SEND \"my photo.png\" 3232235786 45001 1048576")
        assertNotNull(standard)
        standard!!
        assertEquals("my photo.png", standard.safeFileName)
        assertEquals("192.168.1.10", standard.ipAddress)
        assertEquals(45001, standard.port)
        assertEquals(1048576L, standard.fileSize)
        assertFalse(standard.isPassive)

        val passive = DccProtocol.parseDccSend("SEND ../../archive.zip 0 0 2048 991")
        assertNotNull(passive)
        passive!!
        assertEquals("archive.zip", passive.safeFileName)
        assertTrue(passive.isPassive)
        assertEquals("991", passive.passiveToken)
    }

    @Test
    fun enforcesDangerousExtensionBlocklist() {
        assertTrue(DccExtensionBlocklist.isBlocked("payload.exe"))
        assertTrue(DccExtensionBlocklist.isBlocked("payload.exe."))
        assertTrue(DccExtensionBlocklist.isBlocked("payload.bat "))
        assertTrue(DccExtensionBlocklist.isBlocked("installer.APK"))
        assertTrue(DccExtensionBlocklist.isBlocked("script.ps1"))
        assertTrue(DccExtensionBlocklist.isBlocked("macro.vbs"))
        assertTrue(DccExtensionBlocklist.isBlocked("remote.mrc"))
        assertFalse(DccExtensionBlocklist.isBlocked("screenshot.png"))
        assertFalse(DccExtensionBlocklist.isBlocked("logs.zip"))
        assertFalse(DccExtensionBlocklist.isBlocked("notes.txt"))
    }

    @Test
    fun sanitizesPathTraversalAndValidatesIpv4RoundTrip() {
        assertEquals("dcc_file.bin", DccExtensionBlocklist.sanitizeFileName(".."))
        assertEquals("secret.txt", DccExtensionBlocklist.sanitizeFileName("../../../.secret.txt."))
        assertEquals(2130706433L, DccProtocol.ipv4ToUint32("127.0.0.1"))
        assertEquals("127.0.0.1", DccProtocol.uint32ToIpv4(2130706433L))
        assertEquals(null, DccProtocol.parseDccSend("SEND file.txt 999999999999 45001 100"))
    }
}
