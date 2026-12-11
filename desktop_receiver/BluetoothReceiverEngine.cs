using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.IO;
using System.IO.Ports;
using System.Linq;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Windows.Devices.Bluetooth.Rfcomm;
using Windows.Networking.Sockets;
using Windows.Storage.Streams;

namespace AirGlideDesktop
{
    /// <summary>
    /// Listens for incoming Bluetooth connections from the AirGlide mobile app.
    /// Supports both RFCOMM StreamSockets (AirGlide custom UUID + standard SPP UUID)
    /// and Windows Bluetooth Virtual Serial COM ports.
    /// Provides 100% zero-Wi-Fi wireless control offline, during travel, or with mobile hotspot off.
    /// </summary>
    public class BluetoothReceiverEngine
    {
        // Custom AirGlide dedicated RFCOMM UUID (never blocked or claimed by Windows OS drivers)
        public static readonly Guid AirGlideUuid = new Guid("4a9b0001-1234-4abc-8def-0123456789ab");

        // Standard Serial Port Profile (SPP) UUID
        public static readonly Guid SppUuid = new Guid("00001101-0000-1000-8000-00805F9B34FB");

        private readonly List<RfcommServiceProvider> _providers = new();
        private readonly List<StreamSocketListener> _listeners = new();
        private readonly List<SerialPort> _serialPorts = new();

        private StreamSocket? _activeSocket;
        private DataWriter? _writer;
        private readonly SemaphoreSlim _writeLock = new(1, 1);
        private CancellationTokenSource? _cts;
        private bool _rfcommListenersStarted = false;

        public bool IsRunning { get; private set; } = false;
        public bool IsConnected { get; private set; } = false;
        public string ConnectedDeviceName { get; private set; } = "";

        public event Action<string>? OnLog;
        public event Action<string, string>? OnCommandReceived;
        public event Action<bool>? OnConnectionStateChanged;

        public Func<string>? OnGetOutgoingListJson;
        public Func<string, string?>? OnResolveOutgoingFilePath;

        private sealed class PendingBtUpload
        {
            public string TempPath = "";
            public string SafeName = "";
            public FileStream? Stream;
        }
        private readonly ConcurrentDictionary<string, PendingBtUpload> _btUploads = new();

        public async Task StartAsync()
        {
            if (IsRunning) return;

            _cts = new CancellationTokenSource();
            bool anyListenerStarted = false;

            // 1. Start Dedicated AirGlide RFCOMM Listener
            anyListenerStarted = await TryStartRfcommListenersAsync();

            // 3. Scan and start listening on Bluetooth Virtual Serial COM ports (if available)
            StartSerialPortsMonitor();

            IsRunning = anyListenerStarted || _serialPorts.Count > 0;
            if (IsRunning)
            {
                OnLog?.Invoke("Bluetooth receiver ready for phone connection.");
            }
            else
            {
                OnLog?.Invoke("Bluetooth notice: No Bluetooth radio detected or Bluetooth is turned off (will retry automatically).");
            }
        }

        private async Task<bool> TryStartRfcommListenersAsync()
        {
            if (_rfcommListenersStarted && _providers.Count > 0) return true;
            bool started = false;

            try
            {
                var airglideProvider = await RfcommServiceProvider.CreateAsync(RfcommServiceId.FromUuid(AirGlideUuid));
                SetSdpServiceName(airglideProvider, "AirGlide Remote (Direct)");

                var airglideListener = new StreamSocketListener();
                airglideListener.ConnectionReceived += OnSocketConnectionReceived;

                await airglideListener.BindServiceNameAsync(
                    airglideProvider.ServiceId.AsString(),
                    SocketProtectionLevel.BluetoothEncryptionAllowNullAuthentication);

                airglideProvider.StartAdvertising(airglideListener, true);

                _providers.Add(airglideProvider);
                _listeners.Add(airglideListener);
                started = true;
                OnLog?.Invoke("AirGlide direct Bluetooth RFCOMM listener active.");
            }
            catch (Exception ex)
            {
                OnLog?.Invoke($"Notice: Direct BT RFCOMM: {ex.Message}");
            }

            try
            {
                var sppProvider = await RfcommServiceProvider.CreateAsync(RfcommServiceId.FromUuid(SppUuid));
                SetSdpServiceName(sppProvider, "AirGlide SPP");

                var sppListener = new StreamSocketListener();
                sppListener.ConnectionReceived += OnSocketConnectionReceived;

                await sppListener.BindServiceNameAsync(
                    sppProvider.ServiceId.AsString(),
                    SocketProtectionLevel.BluetoothEncryptionAllowNullAuthentication);

                sppProvider.StartAdvertising(sppListener, true);

                _providers.Add(sppProvider);
                _listeners.Add(sppListener);
                started = true;
                OnLog?.Invoke("Standard Bluetooth SPP RFCOMM listener active.");
            }
            catch (Exception ex)
            {
                OnLog?.Invoke($"Notice: Standard SPP RFCOMM: {ex.Message}");
            }

            if (started)
            {
                _rfcommListenersStarted = true;
                IsRunning = true;
            }
            return started;
        }

        private static void SetSdpServiceName(RfcommServiceProvider provider, string serviceName)
        {
            try
            {
                var writer = new DataWriter();
                // SDP string attribute header: 0x25 = text string with uint8 length
                byte[] nameBytes = Encoding.UTF8.GetBytes(serviceName);
                writer.WriteByte(0x25);
                writer.WriteByte((byte)nameBytes.Length);
                writer.WriteBytes(nameBytes);
                provider.SdpRawAttributes.Add(0x0100, writer.DetachBuffer());
            }
            catch { }
        }

        private async void OnSocketConnectionReceived(StreamSocketListener sender, StreamSocketListenerConnectionReceivedEventArgs args)
        {
            var clientSocket = args.Socket;
            try
            {
                var prior = _activeSocket;
                if (prior != null && !ReferenceEquals(prior, clientSocket))
                {
                    DisconnectClient(prior);
                }

                _activeSocket = clientSocket;
                _writer = new DataWriter(clientSocket.OutputStream)
                {
                    UnicodeEncoding = Windows.Storage.Streams.UnicodeEncoding.Utf8
                };

                string remoteHost = clientSocket.Information.RemoteHostName?.DisplayName ?? "Bluetooth Device";
                ConnectedDeviceName = remoteHost;
                IsConnected = true;
                OnConnectionStateChanged?.Invoke(true);
                OnLog?.Invoke($"Bluetooth phone connected: {remoteHost}");

                using var reader = new DataReader(clientSocket.InputStream)
                {
                    InputStreamOptions = InputStreamOptions.Partial
                };

                using var lineBuffer = new MemoryStream();

                while (_cts?.IsCancellationRequested != true && ReferenceEquals(_activeSocket, clientSocket))
                {
                    uint bytesLoaded = await reader.LoadAsync(4096);
                    if (bytesLoaded == 0) break; // Client disconnected

                    byte[] chunk = new byte[bytesLoaded];
                    reader.ReadBytes(chunk);
                    for (int i = 0; i < chunk.Length; i++)
                    {
                        byte b = chunk[i];
                        if (b == (byte)'\n')
                        {
                            string line = Encoding.UTF8.GetString(lineBuffer.ToArray()).Trim();
                            lineBuffer.SetLength(0);
                            if (!string.IsNullOrEmpty(line))
                            {
                                OnCommandReceived?.Invoke(line, ConnectedDeviceName);
                                _ = DispatchBluetoothControlAsync(line, SendLineAsync);
                            }
                        }
                        else if (b != (byte)'\r')
                        {
                            lineBuffer.WriteByte(b);
                        }
                    }
                }
            }
            catch (Exception ex)
            {
                OnLog?.Invoke($"Bluetooth connection ended: {ex.Message}");
            }
            finally
            {
                DisconnectClient(clientSocket);
            }
        }

        private void StartSerialPortsMonitor()
        {
            CancellationToken token = _cts?.Token ?? CancellationToken.None;
            Task.Run(async () =>
            {
                while (!token.IsCancellationRequested)
                {
                    try
                    {
                        if (!_rfcommListenersStarted)
                        {
                            await TryStartRfcommListenersAsync();
                        }

                        string[] portNames = SerialPort.GetPortNames();
                        foreach (string port in portNames)
                        {
                            // Avoid re-opening ports already managed
                            if (_serialPorts.Exists(p => p.PortName.Equals(port, StringComparison.OrdinalIgnoreCase)))
                                continue;

                            TryOpenSerialPort(port);
                        }
                    }
                    catch { }

                    try { await Task.Delay(5000, token); }
                    catch (OperationCanceledException) { break; }
                }
            }, token);
        }

        private void TryOpenSerialPort(string portName)
        {
            try
            {
                var sp = new SerialPort(portName, 115200, Parity.None, 8, StopBits.One)
                {
                    ReadTimeout = 500,
                    WriteTimeout = 500,
                    NewLine = "\n"
                };

                sp.DataReceived += (s, e) =>
                {
                    try
                    {
                        while (sp.IsOpen && sp.BytesToRead > 0)
                        {
                            string line = sp.ReadLine().Trim();
                            if (!string.IsNullOrEmpty(line))
                            {
                                if (!IsConnected)
                                {
                                    IsConnected = true;
                                    ConnectedDeviceName = portName;
                                    OnConnectionStateChanged?.Invoke(true);
                                    OnLog?.Invoke($"Serial Bluetooth port connected: {portName}");
                                }

                                OnCommandReceived?.Invoke(line, portName);
                                _ = DispatchBluetoothControlAsync(line, msg =>
                                {
                                    lock (_serialWriteLock)
                                    {
                                        if (sp.IsOpen) sp.Write(msg);
                                    }
                                    return Task.CompletedTask;
                                });
                            }
                        }
                    }
                    catch { }
                };

                sp.Open();
                _serialPorts.Add(sp);
                OnLog?.Invoke($"Listening on serial port {portName} for Bluetooth link.");
            }
            catch
            {
                // Port might be in use by another device or not accessible; ignore
            }
        }

        private readonly object _serialWriteLock = new();

        private async Task DispatchBluetoothControlAsync(string line, Func<string, Task> sendLine)
        {
            try
            {
                if (line.StartsWith("P:", StringComparison.Ordinal))
                {
                    var telem = NativeInput.GetLaptopTelemetry();
                    var res = NativeInput.GetScreenResolution();
                    int displays = NativeInput.GetDisplayCount();
                    string ctx = NativeInput.GetActiveAppContext();
                    string mac = UdpReceiverEngine.GetActiveLanMac();
                    await sendLine($"AIRGLIDE_ACK:Bluetooth:5055:{telem.batPct}:{(telem.isCharging ? 1 : 0)}:{telem.cpuPct}:{telem.ramPct}:{res.width}x{res.height}:S{displays}:C{ctx}:OWIN:M{mac}\n");
                }
                else if (line.StartsWith("F:", StringComparison.Ordinal))
                {
                    string[] parts = line.Split(':');
                    int displayIndex = (parts.Length >= 2 && int.TryParse(parts[1], out int d)) ? d : 1;
                    byte[]? frame = NativeInput.CaptureScreenJpeg(38, 720, displayIndex);
                    if (frame != null && frame.Length > 0)
                    {
                        await sendLine($"AIRGLIDE_FRAME:{Convert.ToBase64String(frame)}\n");
                    }
                }
                else if (line.StartsWith("CGET:", StringComparison.Ordinal))
                {
                    string text = NativeInput.GetClipboard();
                    string b64 = Convert.ToBase64String(Encoding.UTF8.GetBytes(text));
                    await sendLine($"AIRGLIDE_CLIPBOARD:{b64}\n");
                }
                else if (line.StartsWith("BGET_LIST:", StringComparison.Ordinal))
                {
                    string json = OnGetOutgoingListJson?.Invoke() ?? "[]";
                    string b64 = Convert.ToBase64String(Encoding.UTF8.GetBytes(json));
                    await sendLine($"AIRGLIDE_OUTBOX:{b64}\n");
                }
                else if (line.StartsWith("BGET_FILE:", StringComparison.Ordinal))
                {
                    string[] parts = line.Split(':');
                    if (parts.Length < 2) return;
                    string id = parts[1].Trim();
                    string? path = OnResolveOutgoingFilePath?.Invoke(id);
                    if (path == null || !File.Exists(path))
                    {
                        await sendLine($"AIRGLIDE_OFILE_ERR:{id}\n");
                        return;
                    }
                    var fi = new FileInfo(path);
                    string b64Name = Convert.ToBase64String(Encoding.UTF8.GetBytes(fi.Name));
                    await sendLine($"AIRGLIDE_OFILE_START:{id}:{b64Name}:{fi.Length}\n");
                    using var fs = new FileStream(path, FileMode.Open, FileAccess.Read, FileShare.Read);
                    byte[] buf = new byte[12288];
                    int read;
                    while ((read = fs.Read(buf, 0, buf.Length)) > 0)
                    {
                        await sendLine($"AIRGLIDE_OFILE_CHUNK:{id}:{Convert.ToBase64String(buf, 0, read)}\n");
                    }
                    await sendLine($"AIRGLIDE_OFILE_END:{id}\n");
                }
                else if (line.StartsWith("BFILE_START:", StringComparison.Ordinal))
                {
                    // BFILE_START:<id>:<b64Name>:<devId>
                    string[] parts = line.Split(':');
                    if (parts.Length < 3) return;
                    string id = parts[1].Trim();
                    string decodedName = Encoding.UTF8.GetString(Convert.FromBase64String(parts[2]));
                    string safeName = Path.GetFileName(decodedName);
                    if (string.IsNullOrWhiteSpace(safeName) || safeName.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0)
                        safeName = $"AirGlide_BT_{DateTime.Now:yyyyMMdd_HHmmss}.bin";
                    string dropDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "AirGlide_Drop");
                    Directory.CreateDirectory(dropDir);
                    string tempPath = Path.Combine(dropDir, Guid.NewGuid().ToString("N") + ".partial");
                    _btUploads[id] = new PendingBtUpload
                    {
                        TempPath = tempPath,
                        SafeName = safeName,
                        Stream = new FileStream(tempPath, FileMode.CreateNew, FileAccess.Write)
                    };
                }
                else if (line.StartsWith("BFILE_CHUNK:", StringComparison.Ordinal))
                {
                    string[] parts = line.Split(':');
                    if (parts.Length >= 3 && _btUploads.TryGetValue(parts[1].Trim(), out var upload) && upload.Stream != null)
                    {
                        byte[] chunk = Convert.FromBase64String(parts[2]);
                        upload.Stream.Write(chunk, 0, chunk.Length);
                    }
                }
                else if (line.StartsWith("BFILE_END:", StringComparison.Ordinal))
                {
                    string[] parts = line.Split(':');
                    if (parts.Length < 2) return;
                    string id = parts[1].Trim();
                    if (_btUploads.TryRemove(id, out var upload))
                    {
                        try
                        {
                            upload.Stream?.Dispose();
                            string dropDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "AirGlide_Drop");
                            string dest = Path.Combine(dropDir, upload.SafeName);
                            while (true)
                            {
                                try { File.Move(upload.TempPath, dest, false); break; }
                                catch (IOException) when (File.Exists(dest))
                                {
                                    dest = Path.Combine(dropDir, Path.GetFileNameWithoutExtension(upload.SafeName) + "_" + Guid.NewGuid().ToString("N")[..6] + Path.GetExtension(upload.SafeName));
                                }
                            }
                            OnLog?.Invoke($"Bluetooth file saved to Downloads/AirGlide_Drop/{Path.GetFileName(dest)}");
                            await sendLine($"AIRGLIDE_BFILE_OK:{id}\n");
                        }
                        catch (Exception ex)
                        {
                            try { upload.Stream?.Dispose(); } catch { }
                            try { if (File.Exists(upload.TempPath)) File.Delete(upload.TempPath); } catch { }
                            OnLog?.Invoke($"Bluetooth file save error: {ex.Message}");
                            await sendLine($"AIRGLIDE_BFILE_ERR:{id}\n");
                        }
                    }
                }
            }
            catch { }
        }

        private async Task SendLineAsync(string line)
        {
            await _writeLock.WaitAsync();
            try
            {
                if (_writer == null) return;
                _writer.WriteString(line);
                await _writer.StoreAsync();
            }
            finally
            {
                _writeLock.Release();
            }
        }

        public void DisconnectClient(StreamSocket? targetSocket = null)
        {
            if (targetSocket != null && !ReferenceEquals(_activeSocket, targetSocket))
            {
                try { targetSocket.Dispose(); } catch { }
                return;
            }
            try { _writer?.DetachStream(); } catch { }
            try { _activeSocket?.Dispose(); } catch { }
            _writer = null;
            _activeSocket = null;
            IsConnected = false;
            ConnectedDeviceName = "";
            OnConnectionStateChanged?.Invoke(false);
        }

        public void Stop()
        {
            _rfcommListenersStarted = false;
            try { _cts?.Cancel(); } catch { }
            try { _cts?.Dispose(); } catch { }
            _cts = null;
            DisconnectClient();

            foreach (var sp in _serialPorts)
            {
                try { if (sp.IsOpen) sp.Close(); sp.Dispose(); } catch { }
            }
            _serialPorts.Clear();

            foreach (var provider in _providers)
            {
                try { provider.StopAdvertising(); } catch { }
            }
            _providers.Clear();

            foreach (var listener in _listeners)
            {
                try { listener.Dispose(); } catch { }
            }
            _listeners.Clear();

            IsRunning = false;
            OnLog?.Invoke("Bluetooth receiver stopped.");
        }
    }
}
