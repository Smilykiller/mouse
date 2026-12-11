using AirGlideDesktop;
using System.Text;

int passed = 0;
void Check(bool condition, string name)
{
    if (!condition) throw new Exception(name);
    Console.WriteLine("PASS " + name);
    passed++;
}
void ExpectFailure(Action action, string name)
{
    try { action(); }
    catch (Exception error) when (error is IOException or InvalidDataException) { Check(true, name); return; }
    throw new Exception("Expected failure for " + name);
}

string header = "POST /upload?filename=test.bin HTTP/1.1\r\nContent-Length: 3\r\n\r\n";
using var request = new MemoryStream(Encoding.UTF8.GetBytes(header + "abcNEXT"));
Check(HttpTransfer.ReadHeader(request) == header, "Header is read to its terminator");
using var output = new MemoryStream();
HttpTransfer.CopyBody(request, output, 3);
Check(Encoding.UTF8.GetString(output.ToArray()) == "abc", "Body matches the declared length");
Check(request.ReadByte() == 'N', "Completion does not wait for connection close");

using var empty = new MemoryStream();
HttpTransfer.CopyBody(empty, output, 0);
Check(empty.Position == 0, "Empty files complete without reading");
ExpectFailure(() => HttpTransfer.ReadHeader(new MemoryStream(Encoding.UTF8.GetBytes("POST /"))), "Truncated headers fail");
ExpectFailure(() => HttpTransfer.ReadHeader(new MemoryStream(new byte[16385])), "Oversized headers fail");
ExpectFailure(() => HttpTransfer.CopyBody(new MemoryStream(new byte[2]), new MemoryStream(), 3), "Interrupted bodies fail");
ExpectFailure(() => HttpTransfer.CopyBody(empty, output, -1), "Negative lengths fail");

byte[] payload = new byte[200000];
new Random(42).NextBytes(payload);
using var fragmented = new FragmentedStream(payload);
using var copied = new MemoryStream();
HttpTransfer.CopyBody(fragmented, copied, payload.Length);
Check(payload.SequenceEqual(copied.ToArray()), "Fragmented large binary upload remains intact");

string partialCrHeader = "GET /outgoing/file?id=1\rHTTP/1.1\r\n\r\n";
using var partialCrStream = new MemoryStream(Encoding.UTF8.GetBytes(partialCrHeader + "TAIL"));
Check(HttpTransfer.ReadHeader(partialCrStream) == partialCrHeader, "Lone CR inside header does not prematurely terminate");
Check(partialCrStream.ReadByte() == 'T', "Stream position sits right after CRLFCRLF");

byte[] maxHeader = new byte[16384];
Array.Fill(maxHeader, (byte)'A');
maxHeader[16380] = (byte)'\r';
maxHeader[16381] = (byte)'\n';
maxHeader[16382] = (byte)'\r';
maxHeader[16383] = (byte)'\n';
Check(HttpTransfer.ReadHeader(new MemoryStream(maxHeader)).Length == 16384, "Max 16384-byte header is accepted");
Console.WriteLine($"{passed} checks passed");

sealed class FragmentedStream(byte[] bytes) : MemoryStream(bytes)
{
    public override int Read(byte[] buffer, int offset, int count) =>
        base.Read(buffer, offset, Math.Min(count, 7));
}
