package com.example.network

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.example.model.BluetoothDeviceInfo
import com.example.model.ConnectionMode
import com.example.model.DesktopOs
import com.example.model.DiscoveredHost
import com.example.model.LaptopTelemetry
import com.example.model.OutgoingDesktopFile
import com.example.model.RemoteCommand
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Unified transport contract abstracting local Wi-Fi UDP/HTTP and Bluetooth RFCOMM/SPP
 * behind one consistent interface for coordinators and ViewModels.
 */
interface AirGlideTransport {
    val mode: ConnectionMode
    val packetsSent: StateFlow<Long>
    val telemetry: StateFlow<LaptopTelemetry?>
    val lastError: StateFlow<String?>

    fun send(command: RemoteCommand)
    fun requestMirrorFrame(displayIndex: Int)
}

/** High-frequency transport telemetry slice isolated so settings cards avoid unnecessary recomposition. */
data class TransportSnapshot(
    val mode: ConnectionMode = ConnectionMode.WIFI_UDP,
    val isLive: Boolean = false,
    val hostName: String = "Laptop",
    val desktopOs: DesktopOs = DesktopOs.UNKNOWN,
    val packetsSent: Long = 0L,
    val telemetry: LaptopTelemetry? = null,
    val bluetoothStatus: String = "Disconnected",
    val bluetoothError: String? = null
)

/**
 * Encapsulates dual-transport routing (`WifiUdpTransport` & `BluetoothRfcommTransport`),
 * two-way file/clipboard transfers, Wake-on-LAN, and seamless Wi-Fi <-> Bluetooth failover.
 */
class ConnectionCoordinator(
    private val context: Context,
    val deviceId: String,
    val deviceName: String,
    val udpClient: UdpClient,
    val bluetoothClient: BluetoothClient,
    val discoveryManager: NetworkDiscoveryManager
) {
    val wifiTransport: AirGlideTransport = object : AirGlideTransport {
        override val mode = ConnectionMode.WIFI_UDP
        override val packetsSent: StateFlow<Long> = udpClient.packetsSent
        override val telemetry: StateFlow<LaptopTelemetry?> = udpClient.telemetry
        override val lastError: StateFlow<String?> = udpClient.lastError
        override fun send(command: RemoteCommand) = udpClient.sendCommand(command)
        override fun requestMirrorFrame(displayIndex: Int) = Unit // Wi-Fi mirror pulls via MJPEG HTTP
    }

    val bluetoothTransport: AirGlideTransport = object : AirGlideTransport {
        override val mode = ConnectionMode.BLUETOOTH
        override val packetsSent: StateFlow<Long> = bluetoothClient.packetsSent
        override val telemetry: StateFlow<LaptopTelemetry?> = bluetoothClient.telemetry
        override val lastError: StateFlow<String?> = bluetoothClient.lastError
        override fun send(command: RemoteCommand) = bluetoothClient.send(command.toWireString(deviceId))
        override fun requestMirrorFrame(displayIndex: Int) = bluetoothClient.requestMirrorFrame(displayIndex)
    }

    fun activeTransport(mode: ConnectionMode): AirGlideTransport =
        if (mode == ConnectionMode.BLUETOOTH) bluetoothTransport else wifiTransport

    fun isWifiLive(targetIp: String, liveWindowMs: Long = 6000L): Boolean {
        val ack = udpClient.lastAckMs
        return targetIp.isNotBlank() && ack != 0L && (System.currentTimeMillis() - ack) < liveWindowMs
    }

    fun resolvePreferredBluetoothTarget(
        activeHostName: String,
        discoveredHosts: List<DiscoveredHost>,
        lastBtAddress: String?,
        lastBtName: String?
    ): Pair<List<BluetoothDeviceInfo>, BluetoothDeviceInfo?> {
        val paired = bluetoothClient.getPairedDevices()
        val hostNames = (listOf(activeHostName) + discoveredHosts.map { it.hostName })
            .filter {
                it.isNotBlank() &&
                    !it.equals("Laptop", true) &&
                    !it.equals("Disconnected", true) &&
                    !it.equals("PC Receiver", true) &&
                    !it.equals("Bluetooth Host", true)
            }
        for (name in hostNames) {
            paired.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return paired to it }
        }
        if (!lastBtAddress.isNullOrBlank()) {
            paired.firstOrNull { it.address.equals(lastBtAddress, ignoreCase = true) }?.let { return paired to it }
            if (!lastBtName.isNullOrBlank()) {
                return paired to BluetoothDeviceInfo(lastBtName, lastBtAddress, isPaired = true, isComputer = true)
            }
        }
        return paired to (paired.firstOrNull { it.isComputer } ?: paired.singleOrNull())
    }

    fun pullClipboard(mode: ConnectionMode, targetIp: String, udpPort: Int, onResult: (Result<String>) -> Unit) {
        if (mode == ConnectionMode.BLUETOOTH && bluetoothClient.isConnected.value) {
            kotlinx.coroutines.runBlocking {
                val text = bluetoothClient.requestClipboard()
                if (text != null) onResult(Result.success(text))
                else onResult(Result.failure(IllegalStateException("Timed out reading laptop clipboard over Bluetooth")))
            }
            return
        }
        try {
            val httpPort = udpPort + 1
            val url = URL("http://$targetIp:$httpPort/clipboard")
            val conn = NetworkUtils.openLocalConnection(context, url).apply {
                connectTimeout = 3000
                readTimeout = 3000
            }
            val code = conn.responseCode
            if (code == 200) {
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                onResult(Result.success(text))
            } else {
                onResult(Result.failure(IllegalStateException("HTTP $code")))
            }
        } catch (e: Exception) {
            onResult(Result.failure(e))
        }
    }

    fun uploadFileWifi(
        targetIp: String,
        udpPort: Int,
        resolver: ContentResolver,
        uri: Uri,
        fileName: String
    ): Result<String> {
        return try {
            val httpPort = udpPort + 1
            val encodedName = URLEncoder.encode(fileName, "UTF-8")
            val url = URL("http://$targetIp:$httpPort/upload?filename=$encodedName")
            val conn = NetworkUtils.openLocalConnection(context, url).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5000
                readTimeout = 15000
                setChunkedStreamingMode(65536)
                setRequestProperty("Content-Type", "application/octet-stream")
            }
            resolver.openInputStream(uri)?.use { input ->
                conn.outputStream.use { output -> input.copyTo(output, bufferSize = 65536) }
            } ?: return Result.failure(IllegalStateException("File stream unavailable"))

            val code = conn.responseCode
            val msg = runCatching { conn.inputStream.bufferedReader().readText() }.getOrDefault("")
            if (code == 200) {
                Result.success(msg.ifBlank { "$fileName saved in Downloads/AirGlide_Drop" })
            } else {
                Result.failure(IllegalStateException("Transfer error (HTTP $code)"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun fetchOutgoingFilesWifi(targetIp: String, udpPort: Int): Result<List<OutgoingDesktopFile>> {
        return try {
            val url = URL("http://$targetIp:${udpPort + 1}/outgoing/list")
            val conn = NetworkUtils.openLocalConnection(context, url).apply {
                connectTimeout = 3500
                readTimeout = 4000
            }
            val code = conn.responseCode
            if (code != 200) return Result.failure(IllegalStateException("HTTP $code"))
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
            val arr = org.json.JSONArray(body)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(OutgoingDesktopFile(obj.getString("id"), obj.getString("name"), obj.optLong("size", 0L)))
                }
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun downloadOutgoingFileWifi(targetIp: String, udpPort: Int, file: OutgoingDesktopFile): Result<String> {
        return try {
            val encodedId = URLEncoder.encode(file.id, "UTF-8")
            val url = URL("http://$targetIp:${udpPort + 1}/outgoing/file?id=$encodedId")
            val conn = NetworkUtils.openLocalConnection(context, url).apply {
                connectTimeout = 5000
                readTimeout = 20000
            }
            if (conn.responseCode != 200) {
                return Result.failure(IllegalStateException("HTTP ${conn.responseCode}"))
            }
            val saved = NetworkUtils.saveStreamToDownloads(context, file.name) { out ->
                conn.inputStream.use { input -> input.copyTo(out, bufferSize = 65536) }
            }
            Result.success(saved)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
