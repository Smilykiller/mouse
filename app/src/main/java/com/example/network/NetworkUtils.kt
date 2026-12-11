package com.example.network

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.AppContextCategory
import com.example.model.DesktopOs
import com.example.model.LaptopTelemetry
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.util.Collections

object NetworkUtils {

    private var multicastLock: WifiManager.MulticastLock? = null

    fun acquireMulticastLock(context: Context) {
        try {
            if (multicastLock == null) {
                val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wifiManager?.createMulticastLock("AirGlideMulticastLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
        multicastLock = null
    }

    private class LocalAddress(
        val interfaceName: String,
        val address: Inet4Address,
        val broadcast: InetAddress?
    )

    private fun isCellularInterface(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("pdp") ||
            n.startsWith("v4-rmnet") || n.startsWith("tun") || n.startsWith("clat")
    }

    private fun isLanInterface(name: String): Boolean {
        val n = name.lowercase()
        return n.startsWith("wlan") || n.startsWith("swlan") || n.startsWith("ap") ||
            n.startsWith("eth") || n.startsWith("p2p")
    }

    /** All usable IPv4 addresses of this phone (Wi-Fi, hotspot, ethernet, ...). */
    private fun localIpv4Addresses(): List<LocalAddress> {
        val result = mutableListOf<LocalAddress>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return result
            for (intf in Collections.list(interfaces)) {
                if (intf.isLoopback || !intf.isUp) continue
                val name = intf.name ?: ""
                for (ia in intf.interfaceAddresses) {
                    val addr = ia.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        result.add(LocalAddress(name, addr, ia.broadcast))
                    }
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    /**
     * The phone's address on the local network. Prefers Wi-Fi / hotspot / ethernet
     * and skips mobile-data interfaces (their address is useless for a LAN).
     */
    fun getLocalIpAddress(): String {
        val all = localIpv4Addresses()
        val best = all.firstOrNull { isLanInterface(it.interfaceName) && it.address.isSiteLocalAddress }
            ?: all.firstOrNull { it.address.isSiteLocalAddress && !isCellularInterface(it.interfaceName) }
            ?: all.firstOrNull { !isCellularInterface(it.interfaceName) }
        return best?.address?.hostAddress ?: "127.0.0.1"
    }

    /** True when the phone has a private LAN address (joined to Wi-Fi OR hosting a hotspot). */
    fun hasLocalNetwork(): Boolean {
        return localIpv4Addresses().any {
            it.address.isSiteLocalAddress && !isCellularInterface(it.interfaceName)
        }
    }

    /**
     * Every broadcast address we should ping: the directed broadcast of each LAN
     * interface plus the limited broadcast 255.255.255.255.
     */
    fun getBroadcastAddresses(): List<InetAddress> {
        val result = LinkedHashSet<InetAddress>()
        for (local in localIpv4Addresses()) {
            if (isCellularInterface(local.interfaceName)) continue
            val b = local.broadcast
            if (b != null) result.add(b)
        }
        try {
            result.add(InetAddress.getByName("255.255.255.255"))
        } catch (_: Exception) {
        }
        return result.toList()
    }

    fun isWifiConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun isWifiHardwareEnabled(context: Context): Boolean {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiManager?.isWifiEnabled == true
        } catch (_: Exception) {
            true
        }
    }

    fun isBluetoothHardwareEnabled(context: Context): Boolean {
        return try {
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()
            adapter?.isEnabled == true
        } catch (_: Exception) {
            false
        }
    }

    /** Wi-Fi connected, OR this phone is hosting a hotspot / has a LAN address. */
    fun isWifiOrHotspotConnected(context: Context): Boolean {
        return isWifiConnected(context) || hasLocalNetwork()
    }

    fun suggestSubnetHostIp(localIp: String): String {
        val parts = localIp.split(".")
        return if (parts.size == 4) {
            "${parts[0]}.${parts[1]}.${parts[2]}.1"
        } else {
            "192.168.1.1"
        }
    }

    /**
     * Strictly accepts only local/private IPv4 literals (RFC1918, loopback, link-local,
     * or Android hotspot CGNAT 100.64/10) so remote control/mirroring never touches public internet / cellular data.
     */
    fun isPrivateLocalIp(host: String): Boolean {
        val clean = host.trim()
        val parts = clean.split(".")
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (i in 0..3) {
            val v = parts[i].toIntOrNull() ?: return false
            if (v !in 0..255) return false
            octets[i] = v
        }
        val a = octets[0]
        val b = octets[1]
        return a == 10 ||
            a == 127 ||
            (a == 192 && b == 168) ||
            (a == 172 && b in 16..31) ||
            (a == 169 && b == 254) ||
            (a == 100 && b in 64..127)
    }

    /** Returns an active local Wi-Fi [Network] (never cellular), if one exists. */
    fun findWifiNetwork(context: Context): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        @Suppress("DEPRECATION")
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            ) {
                return network
            }
        }
        return null
    }

    /**
     * Opens an [HttpURLConnection] guaranteed to target only a private/local IP and
     * bound to the Wi-Fi network when available so Android never routes it over mobile data.
     */
    fun openLocalConnection(context: Context, url: URL): HttpURLConnection {
        require(isPrivateLocalIp(url.host)) {
            "Blocked non-local host ${url.host} to protect mobile data."
        }
        val wifiNet = findWifiNetwork(context)
        val conn = wifiNet?.openConnection(url) ?: url.openConnection()
        return conn as HttpURLConnection
    }

    /** Binds a [DatagramSocket] to Wi-Fi when on a Wi-Fi network so UDP stays off cellular data. */
    fun bindSocketToWifiIfAvailable(context: Context, socket: DatagramSocket) {
        try {
            findWifiNetwork(context)?.bindSocket(socket)
        } catch (_: Exception) {
        }
    }

    /** Parses `AIRGLIDE_ACK:...` telemetry & display count frames uniformly for UDP and Bluetooth. */
    fun parseTelemetryAck(line: String): LaptopTelemetry? {
        if (!line.startsWith("AIRGLIDE_ACK")) return null
        val parts = line.split(":")
        if (parts.size < 7) return null
        val bat = parts[3].toIntOrNull() ?: 100
        val isChg = parts[4] == "1"
        val cpu = parts[5].toIntOrNull() ?: 0
        val ram = parts[6].toIntOrNull() ?: 0
        var screenW = 1920
        var screenH = 1080
        if (parts.size >= 8) {
            val dims = parts[7].split("x")
            screenW = dims[0].toIntOrNull() ?: 1920
            screenH = dims.getOrNull(1)?.toIntOrNull() ?: 1080
        }
        var displays = 1
        var context = AppContextCategory.GENERAL
        var os = DesktopOs.UNKNOWN
        var mac = ""
        for (i in 8 until parts.size) {
            val token = parts[i]
            when {
                token.startsWith("S") -> displays = token.substring(1).toIntOrNull()?.coerceAtLeast(1) ?: displays
                token.startsWith("C") -> context = AppContextCategory.fromCode(token.substring(1))
                token.startsWith("O") -> os = DesktopOs.fromCode(token.substring(1))
                token.startsWith("M") -> mac = token.substring(1).trim()
            }
        }
        return LaptopTelemetry(
            batteryPct = bat,
            isCharging = isChg,
            cpuPct = cpu,
            ramPct = ram,
            screenWidth = screenW,
            screenHeight = screenH,
            displayCount = displays,
            activeContext = context,
            desktopOs = os,
            macAddress = mac,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    /** Strips any path components or invalid characters from an untrusted incoming filename. */
    fun sanitizeFileName(rawName: String, fallbackPrefix: String = "AirGlide_File"): String {
        val base = rawName.replace('\\', '/').substringAfterLast('/').trim()
        val safe = base.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim('.')
        return safe.ifBlank { "${fallbackPrefix}_${System.currentTimeMillis()}.bin" }
    }

    /** Saves an incoming desktop file stream safely into the user's Downloads/AirGlide folder. */
    fun saveStreamToDownloads(
        context: Context,
        rawName: String,
        writer: (OutputStream) -> Unit
    ): String {
        val safeName = sanitizeFileName(rawName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AirGlide")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { writer(it) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return safeName
            }
        }
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AirGlide").apply {
            mkdirs()
        }
        var target = File(dir, safeName)
        if (target.exists()) {
            val stem = safeName.substringBeforeLast('.', safeName)
            val ext = safeName.substringAfterLast('.', "")
            target = File(dir, if (ext.isNotEmpty() && ext != safeName) "${stem}_${System.currentTimeMillis()}.$ext" else "${stem}_${System.currentTimeMillis()}")
        }
        FileOutputStream(target).use { writer(it) }
        return target.name
    }
}
