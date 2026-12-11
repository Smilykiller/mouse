package com.example

import com.example.domain.TrackpadPhysics
import com.example.model.AppContextCategory
import com.example.model.ClickButton
import com.example.model.DesktopOs
import com.example.model.GamepadPresets
import com.example.model.RemoteCommand
import com.example.network.NetworkUtils
import com.example.network.PairAndWolUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun wireFormat_isStable() {
        assertEquals("M:15,-8:dev1", RemoteCommand.Move(15f, -8f).toWireString("dev1"))
        assertEquals("C:L:dev1", RemoteCommand.Click(ClickButton.LEFT).toWireString("dev1"))
        assertEquals("S:3:dev1", RemoteCommand.Scroll(3f).toWireString("dev1"))
        assertEquals("K:ENTER:dev1", RemoteCommand.Key("ENTER").toWireString("dev1"))
        assertEquals("T:a\\:b:dev1", RemoteCommand.Text("a:b").toWireString("dev1"))
        assertEquals("P:dev1:Pixel", RemoteCommand.Presence("dev1", "Pixel").toWireString("dev1"))
        assertEquals("N:0.2500,0.5000:dev1", RemoteCommand.AbsoluteMove(0.25f, 0.5f, 1).toWireString("dev1"))
        assertEquals("N:0.2500,0.5000,2:dev1", RemoteCommand.AbsoluteMove(0.25f, 0.5f, 2).toWireString("dev1"))
        assertEquals("O:0.1000,0.9000,R:dev1", RemoteCommand.AbsoluteClick(0.1f, 0.9f, "R", 1).toWireString("dev1"))
        assertEquals("O:0.1000,0.9000,L,0:dev1", RemoteCommand.AbsoluteClick(0.1f, 0.9f, "L", 0).toWireString("dev1"))
    }

    @Test
    fun localIpGuard_blocksPublicHostsAndAllowsPrivateSubnets() {
        assertTrue(NetworkUtils.isPrivateLocalIp("192.168.1.42"))
        assertTrue(NetworkUtils.isPrivateLocalIp("10.71.71.9"))
        assertTrue(NetworkUtils.isPrivateLocalIp("172.16.5.1"))
        assertTrue(NetworkUtils.isPrivateLocalIp("172.31.255.254"))
        assertTrue(NetworkUtils.isPrivateLocalIp("169.254.10.2"))
        assertTrue(NetworkUtils.isPrivateLocalIp("127.0.0.1"))
        assertTrue(NetworkUtils.isPrivateLocalIp("100.64.0.2"))

        assertFalse(NetworkUtils.isPrivateLocalIp("8.8.8.8"))
        assertFalse(NetworkUtils.isPrivateLocalIp("1.1.1.1"))
        assertFalse(NetworkUtils.isPrivateLocalIp("172.32.0.1"))
        assertFalse(NetworkUtils.isPrivateLocalIp("example.com"))
        assertFalse(NetworkUtils.isPrivateLocalIp(""))
    }

    @Test
    fun telemetryAckParsing_extractsStatsDisplaysContextOsAndMac() {
        val parsed = NetworkUtils.parseTelemetryAck("AIRGLIDE_ACK:PHOENIX:5055:82:1:24:61:2560x1440:S2:CBROWSER:OWIN:MAABBCCDDEEFF")
        assertNotNull(parsed)
        assertEquals(82, parsed!!.batteryPct)
        assertTrue(parsed.isCharging)
        assertEquals(24, parsed.cpuPct)
        assertEquals(61, parsed.ramPct)
        assertEquals(2560, parsed.screenWidth)
        assertEquals(1440, parsed.screenHeight)
        assertEquals(2, parsed.displayCount)
        assertEquals(AppContextCategory.BROWSER, parsed.activeContext)
        assertEquals(DesktopOs.WIN, parsed.desktopOs)
        assertEquals("AABBCCDDEEFF", parsed.macAddress)

        val fallback = NetworkUtils.parseTelemetryAck("AIRGLIDE_ACK:LAPTOP:5055:50:0:10:40")
        assertNotNull(fallback)
        assertEquals(1920, fallback!!.screenWidth)
        assertEquals(1, fallback.displayCount)
        assertEquals(AppContextCategory.GENERAL, fallback.activeContext)
        assertEquals(DesktopOs.UNKNOWN, fallback.desktopOs)

        assertNull(NetworkUtils.parseTelemetryAck("PONG"))
    }

    @Test
    fun filenameSanitizer_stripsPathTraversalAndIllegalChars() {
        assertEquals("secret.txt", NetworkUtils.sanitizeFileName("../../etc/secret.txt"))
        assertEquals("photo_final_.png", NetworkUtils.sanitizeFileName("C:\\Users\\demo\\photo:final?.png"))
        assertTrue(NetworkUtils.sanitizeFileName("../..").startsWith("AirGlide_File_"))
    }

    @Test
    fun gamepadPresets_mapExpectedKeys() {
        assertEquals("W", GamepadPresets.PRESETS["WASD FPS"]?.get("UP"))
        assertEquals("SPACE", GamepadPresets.PRESETS["Racing"]?.get("A"))
        assertEquals("R", GamepadPresets.PRESETS["Racing"]?.get("B"))
        assertEquals("C", GamepadPresets.PRESETS["Racing"]?.get("X"))
        assertEquals("SPACE", GamepadPresets.PRESETS["Default"]?.get("A"))
    }

    @Test
    fun pairingUriParser_validatesLocalIpsAndRejectsUntrustedHosts() {
        val valid = PairAndWolUtils.parsePairingInput("airglide://pair?ip=192.168.1.24&port=5055&name=My%20Laptop&os=MAC&mac=001122334455")
        assertNotNull(valid)
        assertEquals("192.168.1.24", valid!!.ip)
        assertEquals(5055, valid.port)
        assertEquals("My Laptop", valid.hostName)
        assertEquals(DesktopOs.MAC, valid.os)
        assertEquals("001122334455", valid.macAddress)

        val rawHost = PairAndWolUtils.parsePairingInput("10.71.71.9:5055")
        assertNotNull(rawHost)
        assertEquals("10.71.71.9", rawHost!!.ip)

        assertNull(PairAndWolUtils.parsePairingInput("airglide://pair?ip=8.8.8.8&port=5055"))
        assertNull(PairAndWolUtils.parsePairingInput("evil.com:5055"))
        assertNull(PairAndWolUtils.parsePairingInput(""))
    }

    @Test
    fun wakeOnLan_builds102ByteMagicPacket() {
        val pkt = PairAndWolUtils.buildWakeOnLanPacket("AA:BB:CC:DD:EE:FF")
        assertNotNull(pkt)
        assertEquals(102, pkt!!.size)
        for (i in 0 until 6) assertEquals(0xFF.toByte(), pkt[i])
        assertEquals(0xAA.toByte(), pkt[6])
        assertEquals(0xFF.toByte(), pkt[11])
        assertEquals(0xAA.toByte(), pkt[96])

        assertNull(PairAndWolUtils.buildWakeOnLanPacket("not-a-mac"))
        assertNull(PairAndWolUtils.buildWakeOnLanPacket("AABBCC"))
    }

    @Test
    fun trackpadPhysics_accumulatesSubPixelAndDecaysInertialScroll() {
        val physics = TrackpadPhysics()
        assertNull(physics.accumulateMove(0.4f, 0.4f, 1.0f))
        assertNull(physics.accumulateMove(0.4f, 0.4f, 1.0f))
        val emitted = physics.accumulateMove(0.4f, 0.4f, 1.0f)
        assertEquals(1 to 1, emitted)

        assertEquals(0, physics.accumulateScroll(5f, 1.0f, invertScroll = false))
        assertEquals(1, physics.accumulateScroll(20f, 1.0f, invertScroll = false))
        assertEquals(-1, physics.accumulateScroll(25f, 1.0f, invertScroll = true))

        val (dy1, nextV1) = TrackpadPhysics.decayInertialStep(1000f)
        assertTrue(dy1 > 0f)
        assertTrue(nextV1 in 800f..900f)

        val (dyStop, vStop) = TrackpadPhysics.decayInertialStep(20f)
        assertEquals(0f, dyStop, 0.001f)
        assertEquals(0f, vStop, 0.001f)
    }

    @Test
    fun contextAndOsEnums_mapCleanlyWithFallbacks() {
        assertEquals(DesktopOs.WIN, DesktopOs.fromCode("win"))
        assertEquals(DesktopOs.MAC, DesktopOs.fromCode("Darwin"))
        assertEquals(DesktopOs.LINUX, DesktopOs.fromCode("LINUX"))
        assertEquals(DesktopOs.UNKNOWN, DesktopOs.fromCode("Other"))

        assertEquals(AppContextCategory.BROWSER, AppContextCategory.fromCode("browser"))
        assertEquals(AppContextCategory.SLIDES, AppContextCategory.fromCode("SLIDES"))
        assertEquals(AppContextCategory.MEDIA, AppContextCategory.fromCode("MEDIA"))
        assertEquals(AppContextCategory.EDITOR, AppContextCategory.fromCode("EDITOR"))
        assertEquals(AppContextCategory.GENERAL, AppContextCategory.fromCode(null))
    }
}
