using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace AirGlideDesktop
{
    public class ConnectedDevice
    {
        public string Id { get; set; } = "";
        public string Name { get; set; } = "";
        public string IpAddress { get; set; } = "";
        public DateTime LastSeen { get; set; } = DateTime.Now;
        public long PacketCount { get; set; } = 0;
    }

    /// <summary>
    /// Receives UDP packets from the AirGlide phone app and turns them into mouse / keyboard input.
    ///
    /// Fixes compared to the old engine:
    ///  * The beacon is sent to the DISCOVERY port (5056) only. It used to be sent to our own port
    ///    5055, so we received our own beacon and treated it as a phone.
    ///  * Anything starting with "AIRGLIDE_" is discovery traffic, never input.
    ///  * Beacons go out of every real network adapter (not just one via 255.255.255.255).
    ///  * The advertised IP is the adapter with the default route, not the first (often virtual) adapter.
    ///  * Presence packets are answered with AIRGLIDE_ACK so the phone can show a truthful "Live" state.
    ///  * One phone controls the PC at a time; the lock is released after 10 s of silence.
    /// </summary>
    public class UdpReceiverEngine
    {
        public const int DefaultPort = 5055;
        public const int DiscoveryPort = 5056;
        private const double ControllerTimeoutSeconds = 10.0;

        private UdpClient? _listener;
        private CancellationTokenSource? _cts;
        private Thread? _listenThread;
        private readonly object _lock = new object();
        private bool _lockOnDisconnect;
        private DateTime _lastSeenUtc = DateTime.MinValue;
        private DateTime _lastBlockedLogUtc = DateTime.MinValue;

        private string _localIp = "127.0.0.1";
        private DateTime _localIpAtUtc = DateTime.MinValue;

        private TcpListener? _fileServer;
        public const int FileDropPort = 5056;

        public int Port { get; private set; } = DefaultPort;
        public bool IsRunning { get; private set; } = false;
        public string HostName { get; private set; }

        public string LocalIp
        {
            get
            {
                if ((DateTime.UtcNow - _localIpAtUtc).TotalSeconds > 5)
                {
                    _localIp = DetectBestLocalIp(null);
                    _localIpAtUtc = DateTime.UtcNow;
                }
                return _localIp;
            }
        }

        public long TotalPackets { get; private set; } = 0;
        public long BlockedPackets { get; private set; } = 0;
        public string? ActiveDeviceId { get; private set; } = null;
        public ConcurrentDictionary<string, ConnectedDevice> Devices { get; } = new ConcurrentDictionary<string, ConnectedDevice>();

        public event Action<string>? OnLog;
        public event Action<string, string>? OnPacketProcessed;
        public event Action<ConnectedDevice>? OnDeviceUpdated;
        public event Action<bool>? OnRunningStateChanged;

        public UdpReceiverEngine(int port = DefaultPort)
        {
            Port = port;
            HostName = Environment.MachineName.Replace(":", "-");
        }

        public void Start()
        {
            if (IsRunning) return;

            try
            {
                _cts = new CancellationTokenSource();

                _listener = new UdpClient(AddressFamily.InterNetwork);
                _listener.Client.Bind(new IPEndPoint(IPAddress.Any, Port));
                try
                {
                    // Windows: stop "connection reset" errors when a phone closes its socket.
                    const int SIO_UDP_CONNRESET = -1744830452;
                    _listener.Client.IOControl((IOControlCode)SIO_UDP_CONNRESET, new byte[] { 0, 0, 0, 0 }, null);
                }
                catch { }

                IsRunning = true;
                OnRunningStateChanged?.Invoke(true);
                OnLog?.Invoke($"Listening on UDP port {Port} (laptop IP {LocalIp})");

                _listenThread = new Thread(ListenLoop)
                {
                    IsBackground = true,
                    Name = "AirGlideListenThread"
                };
                _listenThread.Start();

                CancellationToken token = _cts.Token;
                Task.Run(() => BeaconLoop(token));

                try
                {
                    _fileServer = new TcpListener(IPAddress.Any, FileDropPort);
                    _fileServer.Start();
                    Task.Run(() => FileServerLoop(token));
                    OnLog?.Invoke($"File drop server ready on TCP port {FileDropPort}");
                }
                catch (Exception ex)
                {
                    OnLog?.Invoke($"File drop server notice: {ex.Message}");
                }
            }
            catch (Exception ex)
            {
                IsRunning = false;
                try { _listener?.Close(); } catch { }
                _listener = null;
                OnRunningStateChanged?.Invoke(false);
                OnLog?.Invoke($"Cannot listen on port {Port}: {ex.Message} (is another AirGlide receiver already running?)");
            }
        }

        public void Stop()
        {
            if (!IsRunning) return;

            IsRunning = false;
            try { _cts?.Cancel(); } catch { }
            try { _cts?.Dispose(); } catch { }
            _cts = null;
            try { _listener?.Close(); } catch { }
            try { _fileServer?.Stop(); } catch { }
            _listener = null;
            _fileServer = null;

            ReleaseController();

            OnRunningStateChanged?.Invoke(false);
            OnLog?.Invoke("Receiver stopped.");
        }

        /// <summary>Lets a different phone take over immediately.</summary>
        public void ReleaseController()
        {
            lock (_lock)
            {
                _lockOnDisconnect = false;
                ActiveDeviceId = null;
                Devices.Clear();
            }
            NativeInput.ReleaseAllHeldInputs();
            OnLog?.Invoke("Phone released - the next phone that connects takes control.");
        }

        // ------------------------------------------------------------------ receive

        private void ListenLoop()
        {
            NativeInput.EnsureInputDesktop();
            while (IsRunning)
            {
                UdpClient? listener = _listener;
                if (listener == null) break;

                try
                {
                    IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
                    byte[] bytes = listener.Receive(ref remote);
                    HandleDatagram(Encoding.UTF8.GetString(bytes), remote);
                }
                catch (SocketException)
                {
                    if (!IsRunning) break;
                }
                catch (ObjectDisposedException)
                {
                    break;
                }
                catch (Exception ex)
                {
                    if (IsRunning) OnLog?.Invoke($"Error handling packet: {ex.Message}");
                }
            }
        }

        private void HandleDatagram(string rawMsg, IPEndPoint sender)
        {
            string msg = rawMsg.Trim();
            if (msg.Length == 0) return;

            if (msg.StartsWith("AIRGLIDE_DISCOVERY_PING", StringComparison.Ordinal))
            {
                string ip = DetectBestLocalIp(sender.Address.ToString());
                Reply($"AIRGLIDE_SERVER_OFFER:{HostName}:{ip}:{Port}:OWIN:M{GetActiveLanMac()}", sender);
                OnLog?.Invoke($"Discovery ping from {sender.Address} answered");
                return;
            }

            if (!TryParse(msg, out string cmd, out string payload, out string devId, out string name)) return;
            TotalPackets++;

            if (!Accept(devId, sender.Address.ToString(), name)) return;

            if (cmd == "P")
            {
                var telem = NativeInput.GetLaptopTelemetry();
                var res = NativeInput.GetScreenResolution();
                int displays = NativeInput.GetDisplayCount();
                string ctx = NativeInput.GetActiveAppContext();
                string mac = GetActiveLanMac();
                Reply($"AIRGLIDE_ACK:{HostName}:{Port}:{telem.batPct}:{(telem.isCharging ? 1 : 0)}:{telem.cpuPct}:{telem.ramPct}:{res.width}x{res.height}:S{displays}:C{ctx}:OWIN:M{mac}", sender);
                return;
            }

            if (cmd == "X")
            {
                if (_lockOnDisconnect) NativeInput.LockWorkStation();
                ReleaseController();
                Reply($"AIRGLIDE_DISCONNECTED:{HostName}", sender);
                OnLog?.Invoke($"Phone disconnected ({sender.Address})");
                return;
            }

            Dispatch(cmd, payload);
        }

        public void ProcessExternalCommand(string msg, string source = "Bluetooth")
        {
            msg = msg.Trim();
            if (string.IsNullOrEmpty(msg)) return;

            if (!TryParse(msg, out string cmd, out string payload, out string devId, out string name)) return;
            TotalPackets++;

            if (!Accept(devId, source, name)) return;

            if (cmd == "P")
            {
                OnLog?.Invoke($"Bluetooth ping from {name} acknowledged");
                return;
            }

            if (cmd == "X")
            {
                if (_lockOnDisconnect) NativeInput.LockWorkStation();
                ReleaseController();
                OnLog?.Invoke($"Bluetooth client disconnected ({name})");
                return;
            }

            Dispatch(cmd, payload);
        }

        private static bool TryParse(string msg, out string cmd, out string payload, out string devId, out string name)
        {
            cmd = "";
            payload = "";
            devId = "";
            name = "";

            // Discovery traffic is never input (this was the bug: our own beacon looked like a phone).
            if (msg.StartsWith("AIRGLIDE_", StringComparison.Ordinal)) return false;

            int first = msg.IndexOf(':');
            if (first != 1) return false;                 // commands are exactly one letter
            cmd = msg.Substring(0, 1);
            if ("MCDUSKTPXAJBWNOQ".IndexOf(cmd[0]) < 0) return false;

            string rest = msg.Substring(first + 1);

            if (cmd == "P")
            {
                int c = rest.IndexOf(':');
                devId = c < 0 ? rest : rest.Substring(0, c);
                name = c < 0 ? "Phone" : rest.Substring(c + 1);
                if (name.Length == 0) name = "Phone";
                return devId.Length > 0;
            }

            int last = rest.LastIndexOf(':');
            if (last < 0) return false;
            payload = rest.Substring(0, last);
            devId = rest.Substring(last + 1);
            return devId.Length > 0;
        }

        private bool Accept(string devId, string ip, string name)
        {
            ConnectedDevice? updated = null;
            string? logLine = null;
            bool accepted = false;
            DateTime now = DateTime.UtcNow;

            lock (_lock)
            {
                bool free = ActiveDeviceId == null || (now - _lastSeenUtc).TotalSeconds > ControllerTimeoutSeconds;
                if (free || devId == ActiveDeviceId)
                {
                    if (devId != ActiveDeviceId)
                    {
                        _lockOnDisconnect = false;
                        NativeInput.ReleaseAllHeldInputs();
                        ActiveDeviceId = devId;
                        Devices.Clear();
                    }
                    _lastSeenUtc = now;

                    ConnectedDevice dev = Devices.GetOrAdd(devId, id => new ConnectedDevice
                    {
                        Id = id,
                        Name = $"Phone ({ip})",
                        IpAddress = ip
                    });
                    dev.IpAddress = ip;
                    dev.LastSeen = DateTime.Now;
                    dev.PacketCount++;
                    if (name.Length > 0 && dev.Name != name)
                    {
                        dev.Name = name;
                        logLine = $"Phone connected: {name} ({ip})";
                    }
                    updated = dev;
                    accepted = true;
                }
                else
                {
                    BlockedPackets++;
                    if ((now - _lastBlockedLogUtc).TotalSeconds > 5)
                    {
                        _lastBlockedLogUtc = now;
                        logLine = $"Ignored phone {devId} ({ip}): locked to another phone. Press 'Release Phone' to switch.";
                    }
                }
            }

            if (logLine != null) OnLog?.Invoke(logLine);
            if (updated != null) OnDeviceUpdated?.Invoke(updated);
            return accepted;
        }

        private void Reply(string text, IPEndPoint target)
        {
            try
            {
                byte[] bytes = Encoding.UTF8.GetBytes(text);
                _listener?.Send(bytes, bytes.Length, target);
            }
            catch { }
        }

        private static bool TryNumber(string s, out double value)
        {
            return double.TryParse(s, NumberStyles.Float, CultureInfo.InvariantCulture, out value);
        }

        private static string UnescapeText(string s)
        {
            StringBuilder sb = new StringBuilder(s.Length);
            for (int i = 0; i < s.Length; i++)
            {
                char c = s[i];
                if (c == '\\' && i + 1 < s.Length)
                {
                    i++;
                    sb.Append(s[i] == 'n' ? '\n' : s[i]);
                }
                else
                {
                    sb.Append(c);
                }
            }
            return sb.ToString();
        }

        private void Dispatch(string cmd, string payload)
        {
            switch (cmd)
            {
                case "M":
                {
                    string[] xy = payload.Split(',');
                    if (xy.Length == 2 && TryNumber(xy[0], out double dx) && TryNumber(xy[1], out double dy))
                    {
                        NativeInput.Move((int)Math.Round(dx), (int)Math.Round(dy));
                        OnPacketProcessed?.Invoke("MOVE", $"{dx},{dy}");
                    }
                    break;
                }
                case "C":
                    if (payload == "R") NativeInput.RightClick();
                    else if (payload == "M") NativeInput.MiddleClick();
                    else NativeInput.LeftClick();
                    OnPacketProcessed?.Invoke("CLICK", payload);
                    break;
                case "D":
                    NativeInput.MouseDown(payload);
                    OnPacketProcessed?.Invoke("DOWN", payload);
                    break;
                case "U":
                    NativeInput.MouseUp(payload);
                    OnPacketProcessed?.Invoke("UP", payload);
                    break;
                case "S":
                {
                    if (TryNumber(payload, out double scroll))
                    {
                        int notches = (int)Math.Round(scroll);
                        if (notches != 0)
                        {
                            NativeInput.Scroll(notches);
                            OnPacketProcessed?.Invoke("SCROLL", notches.ToString());
                        }
                    }
                    break;
                }
                case "K":
                    NativeInput.KeyPress(payload);
                    OnPacketProcessed?.Invoke("KEY", payload);
                    break;
                case "T":
                {
                    string text = UnescapeText(payload);
                    NativeInput.TypeText(text);
                    OnPacketProcessed?.Invoke("TEXT", text);
                    break;
                }
                case "A":
                    if (payload == "GUARD_ON" || payload == "GUARD_OFF")
                    {
                        lock (_lock) { _lockOnDisconnect = payload == "GUARD_ON"; }
                        break;
                    }
                    NativeInput.ExecuteAction(payload);
                    OnPacketProcessed?.Invoke("ACTION", payload);
                    break;
                case "J":
                    NativeInput.DisplayJump();
                    OnPacketProcessed?.Invoke("DISPLAY_JUMP", payload);
                    break;
                case "B":
                    try
                    {
                        byte[] b = Convert.FromBase64String(payload);
                        string text = Encoding.UTF8.GetString(b);
                        NativeInput.SetClipboard(text);
                        OnPacketProcessed?.Invoke("CLIPBOARD", $"{text.Length} chars");
                    }
                    catch { }
                    break;
                case "W":
                    if (int.TryParse(payload, out int dir))
                    {
                        NativeInput.SwitchBrowserTab(dir);
                        OnPacketProcessed?.Invoke("TAB_SWITCH", dir.ToString());
                    }
                    break;
                case "N": // Absolute Move: N:<u_norm>,<v_norm>[,<display>]:<devId>
                {
                    string[] uv = payload.Split(',');
                    if (uv.Length >= 2 && TryNumber(uv[0], out double u) && TryNumber(uv[1], out double v))
                    {
                        int disp = (uv.Length >= 3 && int.TryParse(uv[2], out int d)) ? d : 1;
                        NativeInput.MoveAbsolute((float)u, (float)v, disp);
                        OnPacketProcessed?.Invoke("ABS_MOVE", $"{u:F3},{v:F3}");
                    }
                    break;
                }
                case "O": // Absolute Click: O:<u_norm>,<v_norm>,<btn>[,<display>]:<devId>
                {
                    string[] uvb = payload.Split(',');
                    if (uvb.Length >= 2 && TryNumber(uvb[0], out double u) && TryNumber(uvb[1], out double v))
                    {
                        string btn = uvb.Length > 2 ? uvb[2] : "L";
                        int disp = (uvb.Length >= 4 && int.TryParse(uvb[3], out int d)) ? d : 1;
                        NativeInput.ClickAbsolute((float)u, (float)v, btn, disp);
                        OnPacketProcessed?.Invoke("ABS_CLICK", $"{u:F3},{v:F3},{btn}");
                    }
                    break;
                }
                case "Q": // Safety Clear
                    NativeInput.ReleaseAllHeldInputs();
                    OnPacketProcessed?.Invoke("SAFETY_CLEAR", "");
                    break;
            }
        }

        // ------------------------------------------------------------------ file drop (HTTP TCP)

        private static readonly byte[] NewLineBytes = Encoding.ASCII.GetBytes("\r\n");
        private readonly ConcurrentDictionary<string, string> _outgoingFiles = new ConcurrentDictionary<string, string>();

        public string AddOutgoingFile(string filePath)
        {
            if (string.IsNullOrWhiteSpace(filePath) || !File.Exists(filePath)) return "";
            string id = Guid.NewGuid().ToString("N")[..10];
            _outgoingFiles[id] = filePath;
            OnLog?.Invoke($"Queued file for phone: {Path.GetFileName(filePath)}");
            return id;
        }

        public int OutgoingFileCount
        {
            get
            {
                PruneMissingOutgoingFiles();
                return _outgoingFiles.Count;
            }
        }

        private void PruneMissingOutgoingFiles()
        {
            foreach (var kv in _outgoingFiles)
            {
                if (!File.Exists(kv.Value))
                {
                    _outgoingFiles.TryRemove(kv.Key, out _);
                }
            }
        }

        public string GetOutgoingFilesJson()
        {
            PruneMissingOutgoingFiles();
            var sb = new StringBuilder("[");
            bool first = true;
            foreach (var kv in _outgoingFiles)
            {
                try
                {
                    var fi = new FileInfo(kv.Value);
                    if (!fi.Exists) continue;
                    if (!first) sb.Append(',');
                    first = false;
                    string escapedName = fi.Name.Replace("\\", "\\\\").Replace("\"", "\\\"");
                    sb.Append($"{{\"id\":\"{kv.Key}\",\"name\":\"{escapedName}\",\"size\":{fi.Length}}}");
                }
                catch { }
            }
            sb.Append(']');
            return sb.ToString();
        }

        public string? ResolveOutgoingFilePath(string id)
        {
            if (string.IsNullOrWhiteSpace(id)) return null;
            if (_outgoingFiles.TryGetValue(id, out string? path) && File.Exists(path))
            {
                return path;
            }
            return null;
        }

        private static int ParseDisplayParam(string header)
        {
            try
            {
                string firstLine = header.Split("\r\n")[0];
                string target = firstLine.Split(' ')[1];
                int qIdx = target.IndexOf('?');
                if (qIdx < 0) return 1;
                foreach (string part in target.Substring(qIdx + 1).Split('&'))
                {
                    if (part.StartsWith("display=", StringComparison.OrdinalIgnoreCase) &&
                        int.TryParse(part.Substring(8), out int disp))
                    {
                        return disp;
                    }
                }
            }
            catch { }
            return 1;
        }

        private static void WriteHttpError(NetworkStream stream, string statusLine)
        {
            byte[] bytes = Encoding.UTF8.GetBytes($"HTTP/1.1 {statusLine}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
            stream.Write(bytes, 0, bytes.Length);
        }

        private bool IsScreenClientAuthorized(TcpClient client)
        {
            IPAddress? remoteAddr = (client.Client.RemoteEndPoint as IPEndPoint)?.Address;
            if (remoteAddr != null && remoteAddr.IsIPv4MappedToIPv6)
            {
                remoteAddr = remoteAddr.MapToIPv4();
            }
            if (remoteAddr == null) return false;
            if (IPAddress.IsLoopback(remoteAddr)) return true;
            string remoteIp = remoteAddr.ToString();
            if (!string.IsNullOrEmpty(ActiveDeviceId) &&
                Devices.TryGetValue(ActiveDeviceId, out var dev) &&
                dev.IpAddress == remoteIp)
            {
                return true;
            }
            return false;
        }

        private async Task FileServerLoop(CancellationToken token)
        {
            while (!token.IsCancellationRequested && _fileServer != null)
            {
                try
                {
                    TcpClient client = await _fileServer.AcceptTcpClientAsync(token);
                    _ = Task.Run(() => HandleFileDropClient(client, token));
                }
                catch (OperationCanceledException) { break; }
                catch { }
            }
        }

        private void HandleFileDropClient(TcpClient client, CancellationToken token)
        {
            using (client)
            using (NetworkStream stream = client.GetStream())
            {
                try
                {
                    client.NoDelay = true;
                    stream.ReadTimeout = 40000;
                    stream.WriteTimeout = 8000;
                    string header = HttpTransfer.ReadHeader(stream);

                    if (header.StartsWith("GET /screen/stream", StringComparison.OrdinalIgnoreCase))
                    {
                        if (!IsScreenClientAuthorized(client))
                        {
                            WriteHttpError(stream, "403 Forbidden");
                            return;
                        }
                        int displayIndex = ParseDisplayParam(header);

                        byte[] streamHdr = Encoding.UTF8.GetBytes(
                            "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: multipart/x-mixed-replace; boundary=frame\r\n" +
                            "Cache-Control: no-store, no-cache\r\n" +
                            "Access-Control-Allow-Origin: *\r\n" +
                            "Connection: keep-alive\r\n\r\n");
                        stream.Write(streamHdr, 0, streamHdr.Length);

                        var frameWatch = System.Diagnostics.Stopwatch.StartNew();
                        while (IsRunning && !token.IsCancellationRequested)
                        {
                            frameWatch.Restart();
                            byte[]? frame = NativeInput.CaptureScreenJpeg(55, 1280, displayIndex);
                            if (frame == null || frame.Length == 0)
                            {
                                Thread.Sleep(100);
                                continue;
                            }
                            byte[] partHdr = Encoding.UTF8.GetBytes(
                                $"--frame\r\nContent-Type: image/jpeg\r\nContent-Length: {frame.Length}\r\n\r\n");
                            stream.Write(partHdr, 0, partHdr.Length);
                            stream.Write(frame, 0, frame.Length);
                            stream.Write(NewLineBytes, 0, NewLineBytes.Length);
                            stream.Flush();

                            int elapsedMs = (int)frameWatch.ElapsedMilliseconds;
                            if (elapsedMs < 24)
                            {
                                Thread.Sleep(24 - elapsedMs);
                            }
                        }
                        return;
                    }

                    if (header.StartsWith("GET /screen", StringComparison.OrdinalIgnoreCase))
                    {
                        if (!IsScreenClientAuthorized(client))
                        {
                            WriteHttpError(stream, "403 Forbidden");
                            return;
                        }
                        int displayIndex = ParseDisplayParam(header);

                        byte[]? frame = NativeInput.CaptureScreenJpeg(60, 1280, displayIndex);
                        if (frame != null && frame.Length > 0)
                        {
                            string respHdr = $"HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: {frame.Length}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n";
                            byte[] hdrBytes = Encoding.UTF8.GetBytes(respHdr);
                            stream.Write(hdrBytes, 0, hdrBytes.Length);
                            stream.Write(frame, 0, frame.Length);
                        }
                        else
                        {
                            WriteHttpError(stream, "500 Internal Server Error");
                        }
                        return;
                    }

                    if (header.StartsWith("GET /clipboard", StringComparison.OrdinalIgnoreCase))
                    {
                        if (!IsScreenClientAuthorized(client))
                        {
                            WriteHttpError(stream, "403 Forbidden");
                            return;
                        }
                        byte[] clipBytes = Encoding.UTF8.GetBytes(NativeInput.GetClipboard());
                        byte[] hdrBytes = Encoding.UTF8.GetBytes($"HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: {clipBytes.Length}\r\nConnection: close\r\n\r\n");
                        stream.Write(hdrBytes, 0, hdrBytes.Length);
                        if (clipBytes.Length > 0) stream.Write(clipBytes, 0, clipBytes.Length);
                        return;
                    }

                    if (header.StartsWith("GET /outgoing/list", StringComparison.OrdinalIgnoreCase))
                    {
                        if (!IsScreenClientAuthorized(client))
                        {
                            WriteHttpError(stream, "403 Forbidden");
                            return;
                        }
                        byte[] jsonBytes = Encoding.UTF8.GetBytes(GetOutgoingFilesJson());
                        byte[] hdrBytes = Encoding.UTF8.GetBytes($"HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: {jsonBytes.Length}\r\nConnection: close\r\n\r\n");
                        stream.Write(hdrBytes, 0, hdrBytes.Length);
                        stream.Write(jsonBytes, 0, jsonBytes.Length);
                        return;
                    }

                    if (header.StartsWith("GET /outgoing/file?", StringComparison.OrdinalIgnoreCase))
                    {
                        if (!IsScreenClientAuthorized(client))
                        {
                            WriteHttpError(stream, "403 Forbidden");
                            return;
                        }
                        string reqTarget = header.Split("\r\n")[0].Split(' ')[1];
                        string rawId = reqTarget.Split("id=", 2).Last().Split('&')[0];
                        string fileId = Uri.UnescapeDataString(rawId).Trim();
                        string? resolvedPath = ResolveOutgoingFilePath(fileId);
                        if (resolvedPath == null)
                        {
                            WriteHttpError(stream, "404 Not Found");
                            return;
                        }
                        var fi = new FileInfo(resolvedPath);
                        string safeFileName = Uri.EscapeDataString(fi.Name);
                        byte[] hdrBytes = Encoding.UTF8.GetBytes(
                            $"HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Disposition: attachment; filename=\"{safeFileName}\"\r\nContent-Length: {fi.Length}\r\nConnection: close\r\n\r\n");
                        stream.Write(hdrBytes, 0, hdrBytes.Length);
                        using FileStream fs = new FileStream(resolvedPath, FileMode.Open, FileAccess.Read, FileShare.Read);
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = fs.Read(buf, 0, buf.Length)) > 0)
                        {
                            stream.Write(buf, 0, n);
                        }
                        return;
                    }

                    if (!header.StartsWith("POST /upload?", StringComparison.OrdinalIgnoreCase))
                        throw new InvalidDataException("Unsupported request");
                    if (!IsScreenClientAuthorized(client))
                    {
                        WriteHttpError(stream, "403 Forbidden");
                        return;
                    }
                    string? lengthHeader = header.Split("\r\n").FirstOrDefault(line => line.StartsWith("Content-Length:", StringComparison.OrdinalIgnoreCase));
                    if (lengthHeader == null || !long.TryParse(lengthHeader.Split(':', 2)[1].Trim(), out long remaining) || remaining < 0)
                        throw new InvalidDataException("A valid Content-Length is required");
                    string requestTarget = header.Split(' ')[1];
                    string rawName = requestTarget.Split("filename=", 2).Last().Split('&')[0];
                    string filename = Uri.UnescapeDataString(rawName.Replace("+", " "));
                    string safeName = Path.GetFileName(filename);
                    if (string.IsNullOrWhiteSpace(safeName) || safeName.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0)
                        safeName = "AirGlide_Drop_" + DateTime.Now.ToString("yyyyMMdd_HHmmss") + ".bin";
                    string dropDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "AirGlide_Drop");
                    Directory.CreateDirectory(dropDir);
                    string temporaryPath = Path.Combine(dropDir, Guid.NewGuid().ToString("N") + ".partial");
                    try
                    {
                        using (var file = new FileStream(temporaryPath, FileMode.CreateNew, FileAccess.Write))
                        {
                            HttpTransfer.CopyBody(stream, file, remaining);
                        }
                        // Keep existing downloads intact, including simultaneous transfers.
                        string destination = Path.Combine(dropDir, safeName);
                        while (true)
                        {
                            try
                    { File.Move(temporaryPath, destination, false); break; }
                            catch (IOException) when (File.Exists(destination))
                            {
                                destination = Path.Combine(dropDir, Path.GetFileNameWithoutExtension(safeName) + "_" + Guid.NewGuid().ToString("N")[..8] + Path.GetExtension(safeName));
                            }
                        }
                    }
                    finally
                    {
                        if (File.Exists(temporaryPath)) File.Delete(temporaryPath);
                    }
                    byte[] response = Encoding.UTF8.GetBytes("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK");
                    stream.Write(response, 0, response.Length);
                    OnLog?.Invoke($"File saved to Downloads/AirGlide_Drop/{safeName}");
                }
                catch (Exception ex)
                {
                    OnLog?.Invoke($"File drop error: {ex.Message}");
                }
            }
        }

        // ------------------------------------------------------------------ beacon

        private async Task BeaconLoop(CancellationToken token)
        {
            while (!token.IsCancellationRequested)
            {
                lock (_lock)
                {
                    if (ActiveDeviceId != null && (DateTime.UtcNow - _lastSeenUtc).TotalSeconds > ControllerTimeoutSeconds)
                    {
                        if (_lockOnDisconnect) NativeInput.LockWorkStation();
                        _lockOnDisconnect = false;
                        ActiveDeviceId = null;
                        Devices.Clear();
                        NativeInput.ReleaseAllHeldInputs();
                    }
                }
                try { SendBeacons(); } catch { }

                try { await Task.Delay(1500, token); }
                catch (OperationCanceledException) { break; }
            }
        }

        private void SendBeacons()
        {
            foreach ((IPAddress ip, IPAddress mask) in GetLanAddresses())
            {
                try
                {
                    byte[] bytes = Encoding.UTF8.GetBytes($"AIRGLIDE_BEACON:{HostName}:{ip}:{Port}");

                    // Bind to this adapter's address so the packet really leaves through THIS network.
                    using (UdpClient udp = new UdpClient(new IPEndPoint(ip, 0)))
                    {
                        udp.EnableBroadcast = true;
                        // Discovery port only. Never our own listening port.
                        udp.Send(bytes, bytes.Length, new IPEndPoint(IPAddress.Broadcast, DiscoveryPort));
                        udp.Send(bytes, bytes.Length, new IPEndPoint(DirectedBroadcast(ip, mask), DiscoveryPort));
                    }
                }
                catch { }
            }
        }

        private static IPAddress DirectedBroadcast(IPAddress ip, IPAddress mask)
        {
            byte[] a = ip.GetAddressBytes();
            byte[] m = mask.GetAddressBytes();
            byte[] b = new byte[4];
            for (int i = 0; i < 4; i++)
            {
                b[i] = (byte)((a[i] | (~m[i] & 0xFF)) & 0xFF);
            }
            return new IPAddress(b);
        }

        private static List<(IPAddress Ip, IPAddress Mask)> GetLanAddresses()
        {
            List<(IPAddress Ip, IPAddress Mask)> list = new List<(IPAddress Ip, IPAddress Mask)>();
            try
            {
                foreach (NetworkInterface ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback ||
                        ni.NetworkInterfaceType == NetworkInterfaceType.Tunnel) continue;

                    foreach (UnicastIPAddressInformation ua in ni.GetIPProperties().UnicastAddresses)
                    {
                        if (ua.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                        if (IPAddress.IsLoopback(ua.Address)) continue;
                        if (ua.Address.ToString().StartsWith("169.254.", StringComparison.Ordinal)) continue;
                        if (ua.IPv4Mask == null) continue;
                        list.Add((ua.Address, ua.IPv4Mask));
                    }
                }
            }
            catch { }
            return list;
        }

        /// <summary>
        /// The laptop address that really reaches the network: the adapter with the default route
        /// (or the one that routes to <paramref name="peer"/>), NOT simply the first adapter.
        /// </summary>
        public static string DetectBestLocalIp(string? peer)
        {
            List<string> probes = new List<string>();
            if (!string.IsNullOrEmpty(peer)) probes.Add(peer!);
            probes.AddRange(new[] { "8.8.8.8", "192.168.0.1", "192.168.43.1", "10.0.0.1", "172.20.10.1" });

            foreach (string probe in probes)
            {
                try
                {
                    using (Socket s = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp))
                    {
                        s.Connect(IPAddress.Parse(probe), 9);   // UDP connect sends nothing; it only picks the route
                        if (s.LocalEndPoint is IPEndPoint ep)
                        {
                            string ip = ep.Address.ToString();
                            if (!ip.StartsWith("127.", StringComparison.Ordinal) &&
                                !ip.StartsWith("169.254.", StringComparison.Ordinal))
                            {
                                return ip;
                            }
                        }
                    }
                }
                catch { }
            }

            List<(IPAddress Ip, IPAddress Mask)> lan = GetLanAddresses();
            if (lan.Count > 0) return lan[0].Ip.ToString();
            return "127.0.0.1";
        }

        public static string GetActiveLanMac()
        {
            try
            {
                foreach (NetworkInterface ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up) continue;
                    if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback ||
                        ni.NetworkInterfaceType == NetworkInterfaceType.Tunnel) continue;
                    byte[] bytes = ni.GetPhysicalAddress().GetAddressBytes();
                    if (bytes.Length == 6)
                    {
                        return BitConverter.ToString(bytes).Replace("-", "");
                    }
                }
            }
            catch { }
            return "";
        }
    }
}
