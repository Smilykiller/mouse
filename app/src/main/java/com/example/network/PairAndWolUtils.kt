package com.example.network

import com.example.model.DesktopOs
import com.example.model.PairDeepLink
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URLDecoder

/**
 * Pure local-network helpers for Instant Pair URI parsing (`airglide://pair?...`)
 * and Wake-on-LAN (UDP port 9 magic packets).
 */
object PairAndWolUtils {

    /**
     * Parses an `airglide://pair?ip=...&port=...&name=...&os=...&mac=...` URI or
     * a bare `IP:PORT` string, allowing ONLY private/local LAN addresses.
     */
    fun parsePairingInput(rawInput: String): PairDeepLink? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null

        if (!text.startsWith("airglide://", ignoreCase = true)) {
            val hostPort = text.split(":")
            val ip = hostPort[0].trim()
            if (!NetworkUtils.isPrivateLocalIp(ip)) return null
            val port = hostPort.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 5055
            return PairDeepLink(ip = ip, port = port, hostName = "Laptop ($ip)")
        }

        val queryIdx = text.indexOf('?')
        if (queryIdx < 0) return null
        val params = mutableMapOf<String, String>()
        for (pair in text.substring(queryIdx + 1).split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val k = pair.substring(0, eq).lowercase()
            val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
            params[k] = v
        }

        val ip = params["ip"]?.trim().orEmpty()
        if (!NetworkUtils.isPrivateLocalIp(ip)) return null
        val port = params["port"]?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 5055
        val name = params["name"]?.trim().orEmpty().ifBlank { "Laptop" }
        val os = DesktopOs.fromCode(params["os"])
        val mac = params["mac"]?.trim().orEmpty()
        return PairDeepLink(ip = ip, port = port, hostName = name, os = os, macAddress = mac)
    }

    /** Formats or normalizes a MAC address string to 12 uppercase hex chars, or null if invalid. */
    fun normalizeMacHex(macRaw: String): String? {
        val cleaned = macRaw.replace(":", "").replace("-", "").replace(".", "").trim().uppercase()
        if (cleaned.length != 12) return null
        if (!cleaned.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return cleaned
    }

    /** Builds a 102-byte IEEE Wake-on-LAN Magic Packet (`6x FF + 16x MAC`). */
    fun buildWakeOnLanPacket(macAddress: String): ByteArray? {
        val hex = normalizeMacHex(macAddress) ?: return null
        val macBytes = ByteArray(6) { idx ->
            hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) {
            packet[i] = 0xFF.toByte()
        }
        for (rep in 0 until 16) {
            System.arraycopy(macBytes, 0, packet, 6 + rep * 6, 6)
        }
        return packet
    }

    /** Broadcasts a Wake-on-LAN magic packet across local LAN interfaces on UDP port 9. */
    fun sendWakeOnLan(macAddress: String, targetHostIp: String? = null): Result<String> {
        val magic = buildWakeOnLanPacket(macAddress)
            ?: return Result.failure(IllegalArgumentException("Valid desktop MAC address not yet recorded"))
        return try {
            val targets = NetworkUtils.getBroadcastAddresses().toMutableSet()
            if (!targetHostIp.isNullOrBlank() && NetworkUtils.isPrivateLocalIp(targetHostIp)) {
                val dot = targetHostIp.lastIndexOf('.')
                if (dot > 0) {
                    runCatching { InetAddress.getByName(targetHostIp.substring(0, dot) + ".255") }.getOrNull()?.let { targets.add(it) }
                }
            }
            DatagramSocket().use { socket ->
                socket.broadcast = true
                for (dest in targets) {
                    runCatching { socket.send(DatagramPacket(magic, magic.size, dest, 9)) }
                }
            }
            Result.success("Wake signal sent (${normalizeMacHex(macAddress)})")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
