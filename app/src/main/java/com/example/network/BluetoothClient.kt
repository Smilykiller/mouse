package com.example.network

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.model.BluetoothDeviceInfo
import com.example.model.OutgoingDesktopFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.UUID

/**
 * Handles Bluetooth RFCOMM connection to the Windows desktop receiver.
 * Employs a multi-tier fallback architecture:
 * 1. Dedicated AirGlide custom UUID (insecure & secure)
 * 2. Standard Serial Port Profile (SPP) UUID (insecure & secure)
 * 3. Direct RFCOMM channel reflection scanning (channels 1 through 5)
 * Guarantees reliable zero-Wi-Fi low latency control of mouse and keyboard.
 */
class BluetoothClient(
    private val deviceId: String,
    private val deviceName: String,
    private val scope: CoroutineScope
) {
    private val tag = "AirGlideBluetooth"

    // Dedicated AirGlide RFCOMM service UUID (unblocked by Windows kernel COM drivers)
    private val airGlideUuid: UUID = UUID.fromString("4a9b0001-1234-4abc-8def-0123456789ab")

    // Standard Bluetooth Serial Port Profile (SPP) UUID
    private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @Volatile
    private var socket: BluetoothSocket? = null

    @Volatile
    private var pendingSocket: BluetoothSocket? = null

    @Volatile
    private var outputStream: OutputStream? = null

    @Volatile
    private var connectAttemptSeq = 0L

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _connectionStatus = MutableStateFlow("Disconnected")
    val connectionStatus: StateFlow<String> = _connectionStatus.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    val connectedDeviceName: StateFlow<String?> = _connectedDeviceName.asStateFlow()

    private val _packetsSent = MutableStateFlow(0L)
    val packetsSent: StateFlow<Long> = _packetsSent.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _telemetry = MutableStateFlow<com.example.model.LaptopTelemetry?>(null)
    val telemetry: StateFlow<com.example.model.LaptopTelemetry?> = _telemetry.asStateFlow()

    private val _mirrorFrame = MutableStateFlow<Pair<Long, ByteArray>?>(null)
    val mirrorFrame: StateFlow<Pair<Long, ByteArray>?> = _mirrorFrame.asStateFlow()

    @Volatile
    private var mirrorFrameSeq = 0L

    @Volatile
    var isConnecting: Boolean = false
        private set

    private val pendingUploads = java.util.concurrent.ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    @Volatile
    private var pendingClipboard: CompletableDeferred<String>? = null
    @Volatile
    private var pendingOutboxList: CompletableDeferred<List<OutgoingDesktopFile>>? = null
    @Volatile
    private var activeBtDownload: PendingBtIncomingFile? = null

    private class PendingBtIncomingFile(
        val id: String,
        val fileName: String,
        val deferred: CompletableDeferred<ByteArray?>,
        val buffer: ByteArrayOutputStream = ByteArrayOutputStream()
    )

    private val packetChannel = Channel<String>(capacity = 1024)

    private var connectJob: Job? = null
    private var sendJob: Job? = null
    private var receiveJob: Job? = null
    private var heartbeatJob: Job? = null

    init {
        startSendLoop()
    }

    /**
     * Retrieves all bonded (paired) Bluetooth devices on this Android phone.
     */
    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDeviceInfo> {
        val adapter = try {
            BluetoothAdapter.getDefaultAdapter()
        } catch (_: Exception) {
            null
        } ?: return emptyList()

        if (!adapter.isEnabled) return emptyList()

        return try {
            adapter.bondedDevices.map { device ->
                val majorClass = try { device.bluetoothClass?.majorDeviceClass } catch (_: Exception) { null }
                val isComp = majorClass == android.bluetooth.BluetoothClass.Device.Major.COMPUTER ||
                        (device.name?.contains("laptop", ignoreCase = true) == true) ||
                        (device.name?.contains("desktop", ignoreCase = true) == true) ||
                        (device.name?.contains("pc", ignoreCase = true) == true) ||
                        (device.name?.contains("surface", ignoreCase = true) == true) ||
                        (device.name?.contains("book", ignoreCase = true) == true)
                BluetoothDeviceInfo(
                    name = device.name ?: "Unknown Device",
                    address = device.address,
                    isPaired = true,
                    isComputer = isComp
                )
            }.sortedWith(compareByDescending<BluetoothDeviceInfo> { it.isComputer }.thenBy { it.name })
        } catch (e: Exception) {
            Log.w(tag, "Failed to query bonded devices: ${e.message}")
            emptyList()
        }
    }

    /**
     * Connect to a target Bluetooth device by its MAC address using multi-tier connection strategies.
     */
    @SuppressLint("MissingPermission")
    fun connect(deviceAddress: String, targetDeviceName: String) {
        val attemptId = ++connectAttemptSeq
        disconnect(sendBye = false)
        isConnecting = true

        connectJob = scope.launch(Dispatchers.IO) {
            _connectionStatus.value = "Connecting to $targetDeviceName..."
            _lastError.value = null
            Log.i(tag, "Starting Bluetooth connect to $targetDeviceName ($deviceAddress)")

            try {
                val adapter = BluetoothAdapter.getDefaultAdapter()
                if (adapter == null || !adapter.isEnabled) {
                    _connectionStatus.value = "Bluetooth is disabled"
                    _lastError.value = "Please turn on Bluetooth in device settings."
                    return@launch
                }

                // Cancel ongoing discovery before connecting to prevent RFCOMM bandwidth throttling
                try { adapter.cancelDiscovery() } catch (_: Exception) {}

                val device = adapter.getRemoteDevice(deviceAddress)
                val connectedSocket = establishSocket(device, attemptId)
                if (attemptId != connectAttemptSeq) {
                    try { connectedSocket.close() } catch (_: Exception) {}
                    return@launch
                }

                socket = connectedSocket
                outputStream = connectedSocket.outputStream
                while (packetChannel.tryReceive().isSuccess) { }
                if (sendJob?.isActive != true) {
                    startSendLoop()
                }
                _isConnected.value = true
                _connectedDeviceName.value = targetDeviceName
                _connectionStatus.value = "Connected to $targetDeviceName"
                _lastError.value = null

                // Send immediate presence handshake and maintain periodic telemetry heartbeat
                send("P:$deviceId:${deviceName.replace(":", "-")}")
                startHeartbeat()

                startReceiveLoop(connectedSocket)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attemptId == connectAttemptSeq) {
                    Log.e(tag, "Bluetooth connect failed: ${e.message}")
                    _isConnected.value = false
                    _connectionStatus.value = "Connection failed"
                    _lastError.value = e.localizedMessage ?: "Failed to connect to $targetDeviceName"
                    disconnect(sendBye = false)
                }
            } finally {
                if (attemptId == connectAttemptSeq) {
                    isConnecting = false
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun establishSocket(device: BluetoothDevice, attemptId: Long): BluetoothSocket {
        val errors = mutableListOf<String>()

        fun tryConnect(label: String, verifyHandshake: Boolean = false, creator: () -> BluetoothSocket): BluetoothSocket? {
            if (attemptId != connectAttemptSeq) throw IOException("Connection cancelled")
            var candidate: BluetoothSocket? = null
            return try {
                candidate = creator()
                pendingSocket = candidate
                candidate.connect()
                pendingSocket = null
                if (verifyHandshake && !confirmAirGlideHandshake(candidate)) {
                    errors.add("$label: peer did not answer AIRGLIDE_ACK")
                    try { candidate.close() } catch (_: Exception) {}
                    return null
                }
                Log.i(tag, "Connected via $label")
                candidate
            } catch (e: Exception) {
                pendingSocket = null
                try { candidate?.close() } catch (_: Exception) {}
                errors.add("$label: ${e.message}")
                Log.d(tag, "$label failed: ${e.message}")
                null
            }
        }

        // Secure first to match Windows SocketProtectionLevel.BluetoothEncryptionAllowNullAuthentication
        tryConnect("AirGlide Secure RFCOMM") { device.createRfcommSocketToServiceRecord(airGlideUuid) }?.let { return it }
        tryConnect("AirGlide Insecure RFCOMM") { device.createInsecureRfcommSocketToServiceRecord(airGlideUuid) }?.let { return it }
        tryConnect("SPP Secure RFCOMM", verifyHandshake = true) { device.createRfcommSocketToServiceRecord(sppUuid) }?.let { return it }
        tryConnect("SPP Insecure RFCOMM", verifyHandshake = true) { device.createInsecureRfcommSocketToServiceRecord(sppUuid) }?.let { return it }

        // Refresh SDP records on paired laptops whose Windows receiver opened after initial pairing
        val cachedUuids = try { device.uuids?.map { it.uuid } ?: emptyList() } catch (_: Exception) { emptyList() }
        if (airGlideUuid !in cachedUuids) {
            try {
                device.fetchUuidsWithSdp()
                Thread.sleep(450)
            } catch (_: Exception) {}
            tryConnect("AirGlide Secure (post-SDP)") { device.createRfcommSocketToServiceRecord(airGlideUuid) }?.let { return it }
            tryConnect("AirGlide Insecure (post-SDP)") { device.createInsecureRfcommSocketToServiceRecord(airGlideUuid) }?.let { return it }
        }

        // Reflection RFCOMM channel scan (channels 1..10) with AIRGLIDE_ACK verification so OS services on Channel 1 never spoof AirGlide
        for (port in 1..10) {
            tryConnect("Secure Channel $port", verifyHandshake = true) {
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                m.invoke(device, port) as BluetoothSocket
            }?.let { return it }
            tryConnect("Insecure Channel $port", verifyHandshake = true) {
                val m = device.javaClass.getMethod("createInsecureRfcommSocket", Int::class.javaPrimitiveType)
                m.invoke(device, port) as BluetoothSocket
            }?.let { return it }
        }

        throw IOException("Could not connect to ${device.name ?: device.address}. Ensure AirGlide receiver is open on laptop.\n" + errors.takeLast(4).joinToString("\n"))
    }

    private fun confirmAirGlideHandshake(candidate: BluetoothSocket): Boolean {
        return try {
            val out = candidate.outputStream
            out.write(("P:$deviceId:${deviceName.replace(":", "-")}\n").toByteArray(Charsets.UTF_8))
            out.flush()
            val inp = candidate.inputStream
            val deadline = System.currentTimeMillis() + 1200L
            val acc = StringBuilder()
            val buf = ByteArray(512)
            while (System.currentTimeMillis() < deadline) {
                if (inp.available() > 0) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    acc.append(String(buf, 0, n, Charsets.UTF_8))
                    val text = acc.toString()
                    if (text.contains("AIRGLIDE_ACK")) {
                        text.lineSequence().firstOrNull { it.startsWith("AIRGLIDE_ACK") }?.let {
                            NetworkUtils.parseTelemetryAck(it)?.let { t -> _telemetry.value = t }
                        }
                        return true
                    }
                } else {
                    Thread.sleep(25)
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Send command payload to Bluetooth host.
     */
    fun send(payload: String) {
        if (!_isConnected.value) return
        packetChannel.trySend(payload)
    }

    /** Requests a compact screen mirror frame over the active Bluetooth link. */
    fun requestMirrorFrame(displayIndex: Int = 1) {
        send("F:$displayIndex:$deviceId")
    }

    /** Pulls current desktop clipboard text over Bluetooth RFCOMM. */
    suspend fun requestClipboard(): String? {
        if (!_isConnected.value) return null
        val def = CompletableDeferred<String>()
        pendingClipboard = def
        send("CGET:$deviceId")
        return withTimeoutOrNull(3500L) { def.await() }.also { pendingClipboard = null }
    }

    /** Sends a file from the phone to Desktop Downloads/AirGlide_Drop over Bluetooth RFCOMM. */
    suspend fun sendFile(contentResolver: ContentResolver, uri: Uri, fileName: String): Result<String> {
        if (!_isConnected.value) return Result.failure(IllegalStateException("Bluetooth is not connected"))
        val transferId = UUID.randomUUID().toString().substring(0, 8)
        val completion = CompletableDeferred<Boolean>()
        pendingUploads[transferId] = completion
        return try {
            val encodedName = Base64.encodeToString(fileName.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            send("BFILE_START:$transferId:$encodedName:$deviceId")
            val input = contentResolver.openInputStream(uri)
                ?: return Result.failure(IllegalStateException("Selected file is unavailable"))
            input.use { stream ->
                val buf = ByteArray(8192)
                var read: Int
                while (stream.read(buf).also { read = it } != -1) {
                    val b64 = Base64.encodeToString(buf, 0, read, Base64.NO_WRAP)
                    send("BFILE_CHUNK:$transferId:$b64:$deviceId")
                    delay(4L)
                }
            }
            send("BFILE_END:$transferId:$deviceId")
            val ok = withTimeoutOrNull(15000L) { completion.await() } == true
            if (ok) Result.success("$fileName saved in Downloads/AirGlide_Drop")
            else Result.failure(IllegalStateException("Bluetooth file transfer timed out"))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            pendingUploads.remove(transferId)
        }
    }

    /** Lists files queued on the desktop for transfer to the phone over Bluetooth. */
    suspend fun fetchOutgoingFiles(): Result<List<OutgoingDesktopFile>> {
        if (!_isConnected.value) return Result.failure(IllegalStateException("Bluetooth is not connected"))
        val def = CompletableDeferred<List<OutgoingDesktopFile>>()
        pendingOutboxList = def
        send("BGET_LIST:$deviceId")
        val result = withTimeoutOrNull(4000L) { def.await() }
        pendingOutboxList = null
        return if (result != null) Result.success(result) else Result.failure(IllegalStateException("Timed out listing desktop files"))
    }

    /** Downloads a queued desktop file over Bluetooth RFCOMM into phone Downloads/AirGlide. */
    suspend fun downloadOutgoingFile(context: Context, fileId: String, fileName: String): Result<String> {
        if (!_isConnected.value) return Result.failure(IllegalStateException("Bluetooth is not connected"))
        val def = CompletableDeferred<ByteArray?>()
        activeBtDownload = PendingBtIncomingFile(fileId, fileName, def)
        send("BGET_FILE:$fileId:$deviceId")
        val bytes = withTimeoutOrNull(25000L) { def.await() }
        activeBtDownload = null
        if (bytes == null) return Result.failure(IllegalStateException("Bluetooth download failed or timed out"))
        val saved = NetworkUtils.saveStreamToDownloads(context, fileName) { out -> out.write(bytes) }
        return Result.success(saved)
    }

    private fun startSendLoop() {
        sendJob?.cancel()
        sendJob = scope.launch(Dispatchers.IO) {
            for (payload in packetChannel) {
                val out = outputStream ?: continue
                try {
                    val data = (payload + "\n").toByteArray(Charsets.UTF_8)
                    out.write(data)
                    out.flush()
                    _packetsSent.value += 1
                } catch (e: Exception) {
                    if (_isConnected.value) {
                        Log.w(tag, "Bluetooth send error: ${e.message}")
                        _lastError.value = "Send error: ${e.localizedMessage}"
                        disconnect(sendBye = false)
                    }
                    // Keep send loop alive so subsequent reconnects continue delivering packets!
                }
            }
        }
    }

    private fun startReceiveLoop(btSocket: BluetoothSocket) {
        receiveJob?.cancel()
        receiveJob = scope.launch(Dispatchers.IO) {
            try {
                val reader = BufferedReader(InputStreamReader(btSocket.inputStream, Charsets.UTF_8))
                while (isActive && btSocket.isConnected) {
                    val line = reader.readLine() ?: break
                    if (line.startsWith("AIRGLIDE_FRAME:")) {
                        try {
                            val b64 = line.substring("AIRGLIDE_FRAME:".length)
                            val jpegBytes = Base64.decode(b64, Base64.DEFAULT)
                            if (jpegBytes.isNotEmpty()) {
                                _mirrorFrame.value = (++mirrorFrameSeq) to jpegBytes
                            }
                        } catch (_: Exception) { }
                    } else if (line.startsWith("AIRGLIDE_ACK")) {
                        NetworkUtils.parseTelemetryAck(line)?.let { _telemetry.value = it }
                    } else if (line.startsWith("AIRGLIDE_CLIPBOARD:")) {
                        try {
                            val b64 = line.substring("AIRGLIDE_CLIPBOARD:".length)
                            val text = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                            pendingClipboard?.complete(text)
                        } catch (_: Exception) {
                            pendingClipboard?.complete("")
                        }
                    } else if (line.startsWith("AIRGLIDE_BFILE_OK:")) {
                        pendingUploads[line.substring("AIRGLIDE_BFILE_OK:".length).trim()]?.complete(true)
                    } else if (line.startsWith("AIRGLIDE_BFILE_ERR:")) {
                        pendingUploads[line.substring("AIRGLIDE_BFILE_ERR:".length).trim()]?.complete(false)
                    } else if (line.startsWith("AIRGLIDE_OUTBOX:")) {
                        try {
                            val b64 = line.substring("AIRGLIDE_OUTBOX:".length)
                            val json = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                            val arr = JSONArray(json)
                            val list = mutableListOf<OutgoingDesktopFile>()
                            for (i in 0 until arr.length()) {
                                val obj = arr.getJSONObject(i)
                                list.add(OutgoingDesktopFile(obj.getString("id"), obj.getString("name"), obj.optLong("size", 0L)))
                            }
                            pendingOutboxList?.complete(list)
                        } catch (_: Exception) {
                            pendingOutboxList?.complete(emptyList())
                        }
                    } else if (line.startsWith("AIRGLIDE_OFILE_CHUNK:")) {
                        val parts = line.split(":", limit = 3)
                        val active = activeBtDownload
                        if (parts.size == 3 && active != null && parts[1] == active.id) {
                            try {
                                val chunk = Base64.decode(parts[2], Base64.DEFAULT)
                                active.buffer.write(chunk)
                            } catch (_: Exception) { }
                        }
                    } else if (line.startsWith("AIRGLIDE_OFILE_END:")) {
                        val active = activeBtDownload
                        val id = line.substring("AIRGLIDE_OFILE_END:".length).trim()
                        if (active != null && active.id == id) {
                            active.deferred.complete(active.buffer.toByteArray())
                        }
                    } else if (line.startsWith("AIRGLIDE_OFILE_ERR:")) {
                        val active = activeBtDownload
                        val id = line.substring("AIRGLIDE_OFILE_ERR:".length).trim()
                        if (active != null && active.id == id) {
                            active.deferred.complete(null)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(tag, "Bluetooth reader ended: ${e.message}")
            } finally {
                if (_isConnected.value) {
                    disconnect()
                }
            }
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && _isConnected.value) {
                delay(2500)
                if (_isConnected.value) {
                    send("P:$deviceId:${deviceName.replace(":", "-")}")
                }
            }
        }
    }

    /**
     * Close the connection and reset status.
     */
    fun disconnect(sendBye: Boolean = true) {
        heartbeatJob?.cancel()
        if (sendBye && _isConnected.value) {
            try {
                outputStream?.let {
                    it.write(("X:bye:$deviceId\n").toByteArray(Charsets.UTF_8))
                    it.flush()
                }
            } catch (_: Exception) {}
        }

        val closingOut = outputStream
        val closingSock = socket
        val closingPending = pendingSocket
        outputStream = null
        socket = null
        pendingSocket = null

        try { closingPending?.close() } catch (_: Exception) {}
        try { closingSock?.close() } catch (_: Exception) {}
        try { closingOut?.close() } catch (_: Exception) {}

        while (packetChannel.tryReceive().isSuccess) { }

        isConnecting = false
        _isConnected.value = false
        _connectedDeviceName.value = null
        _mirrorFrame.value = null
        pendingClipboard?.cancel()
        pendingOutboxList?.cancel()
        activeBtDownload?.deferred?.cancel()
        pendingUploads.values.forEach { it.cancel() }
        pendingUploads.clear()
        if (_connectionStatus.value.startsWith("Connected")) {
            _connectionStatus.value = "Disconnected"
        }
        connectJob?.cancel()
        receiveJob?.cancel()
    }
}
